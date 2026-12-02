#!/usr/bin/env bash
# D-1449: deploy/RUNBOOK.md stays small, and the links of it and of its archive (docs/runbook-archive/) resolve.
#
#   deploy/tests/runbook-test.sh
#
# Checks the size of deploy/RUNBOOK.md and every relative link and "#anchor" in it and in docs/runbook-archive/*.md
# (GitHub's heading slugs, repeated headings get -1, -2; fenced code and code spans are ignored; links with a scheme,
# such as https:, are not followed). Then it shows that the check fails on temporary copies with an oversized runbook,
# a missing file and a missing anchor. Needs bash and python3; reads the repository, writes only in its temp folder.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
LIMIT=350000
TMP=$(mktemp -d)
trap 'rm -rf "${TMP:?}"' EXIT

# check_tree DIR: the checks on the repository (or a copy of it) at DIR.
check_tree() {
  python3 -I - "$1" "$LIMIT" <<'PY'
import glob, os, re, sys
from urllib.parse import unquote

root, limit = sys.argv[1], int(sys.argv[2])
runbook = os.path.join(root, "deploy/RUNBOOK.md")
archive = sorted(glob.glob(os.path.join(root, "docs/runbook-archive/*.md")))
failures = []

size = os.path.getsize(runbook)
if size > limit:
    failures.append(f"deploy/RUNBOOK.md is {size} bytes, over the limit of {limit} (D-1449): move deployed stages' "
                    "checklists and old rows and blocks to docs/runbook-archive/ (D-1447, D-1448)")
if not archive:
    failures.append("docs/runbook-archive/ holds no .md file")

def unfenced(path):
    fence = None
    with open(path, encoding="utf-8") as f:
        for number, line in enumerate(f, 1):
            mark = re.match(r"\s*(```+|~~~+)", line)
            if fence:
                if mark and mark[1].startswith(fence):
                    fence = None
                yield number, ""
            elif mark:
                fence = mark[1]
                yield number, ""
            else:
                yield number, line.rstrip("\n")

cache = {}

def anchors(path):
    if path not in cache:
        seen, found = {}, set()
        for _, line in unfenced(path):
            heading = re.match(r"#{1,6} +(.*?)\s*$", line)
            if not heading:
                continue
            text = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", heading[1]).lower()
            base = re.sub(r"[^\w\- ]", "", text).replace(" ", "-")
            slug = base
            while slug in seen:
                seen[base] += 1
                slug = f"{base}-{seen[base]}"
            seen[slug] = 0
            found.add(slug)
        cache[path] = found
    return cache[path]

links = 0
for path in [runbook] + archive:
    # A code span may wrap over lines, but not over a paragraph's end or a table's row.
    chunks, current = [], []
    for number, line in unfenced(path):
        alone = not line.strip() or line.startswith(("|", "#"))
        if alone or re.match(r"\s*([-*]|\d+\.) ", line):
            chunks.append(current)
            current = []
        current.append((number, line))
        if alone:
            chunks.append(current)
            current = []
    chunks.append(current)
    for chunk in chunks:
        if not chunk:
            continue
        text = "\n".join(line for _, line in chunk)
        text = re.sub(r"(?<!`)(`+)(?!`)(.+?)(?<!`)\1(?!`)", lambda m: re.sub(r"[^\n]", " ", m[0]), text, flags=re.S)
        found = list(re.finditer(r"\]\(\s*([^)\s]+)(?:\s+\"[^\"]*\")?\s*\)", text))
        found += list(re.finditer(r"^\[[^\]]+\]:\s+(\S+)", text, flags=re.M))
        for match in found:
            target = match[1]
            if re.match(r"[a-zA-Z][a-zA-Z0-9+.-]*:", target):
                continue
            links += 1
            where = f"{os.path.relpath(path, root)}:{chunk[0][0] + text.count(chr(10), 0, match.start())}"
            name, _, anchor = target.partition("#")
            dest = os.path.normpath(os.path.join(os.path.dirname(path), unquote(name))) if name else path
            if not os.path.exists(dest):
                failures.append(f"{where}: broken link, no such file: {target}")
            elif anchor and dest.endswith(".md") and unquote(anchor) not in anchors(dest):
                failures.append(f"{where}: broken link, no such anchor: {target}")

for failure in failures:
    print(failure)
print(f"deploy/RUNBOOK.md: {size} bytes (limit {limit}); {len(archive)} archive files; "
      f"{links} relative links checked; {len(failures)} failures")
sys.exit(1 if failures else 0)
PY
}

# copy_tree DIR: copies of the runbook and the archive; everything else is a link to the repository's own.
copy_tree() {
  local dir=${1:?} entry
  mkdir -p "${dir:?}/deploy" "${dir:?}/docs"
  for entry in "$ROOT"/* "$ROOT"/.[!.]* "$ROOT"/deploy/* "$ROOT"/docs/*; do
    case ${entry#"$ROOT"/} in
      deploy | docs | deploy/RUNBOOK.md | docs/runbook-archive) ;;
      *) ln -s "$entry" "${dir:?}/${entry#"$ROOT"/}" ;;
    esac
  done
  cp "$ROOT/deploy/RUNBOOK.md" "${dir:?}/deploy/RUNBOOK.md"
  cp -R "$ROOT/docs/runbook-archive" "${dir:?}/docs/runbook-archive"
}

failed=0

# fails_on NAME TEXT FILE ADDED: on a copy with ADDED appended to FILE, the check exits 1 and says TEXT.
fails_on() {
  local name=$1 text=$2 file=$3 added=$4 dir out status=0
  dir="${TMP:?}/$name"
  copy_tree "$dir"
  printf '\n%s\n' "$added" >>"${dir:?}/$file"
  out=$(check_tree "$dir") || status=$?
  if [ "$status" -eq 1 ] && [[ $out == *"$text"* ]]; then
    echo "ok: fails on $name"
  else
    echo "FAIL: on $name expected exit status 1 and \"$text\", got $status:"
    echo "$out"
    failed=1
  fi
}

if check_tree "$ROOT"; then
  echo "ok: the repository"
else
  echo "FAIL: the repository"
  failed=1
fi

archive_file=$(cd "$ROOT" && printf '%s\n' docs/runbook-archive/*.md)
archive_file=${archive_file%%$'\n'*}
fails_on an-oversized-runbook "(D-1449)" deploy/RUNBOOK.md "$(head -c "$LIMIT" /dev/zero | tr '\0' x)"
fails_on a-missing-file "no such file: no-such-file.md" deploy/RUNBOOK.md "[x](no-such-file.md)"
fails_on a-missing-anchor "no such anchor: #no-such-anchor" deploy/RUNBOOK.md "[x](#no-such-anchor)"
fails_on a-broken-archive-link "no such anchor: ../../deploy/RUNBOOK.md#gone" "$archive_file" \
  "[x](../../deploy/RUNBOOK.md#gone)"

if [ "$failed" -ne 0 ]; then
  echo "runbook-test: FAILED"
  exit 1
fi
echo "runbook-test: all passed"
