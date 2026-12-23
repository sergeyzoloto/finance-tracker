#!/usr/bin/env bash
# Checks this project's site files the way caddy-site install checks them on the server: the auth server's Caddyfile,
# which imports them, validated by the Caddy image the auth stack pins, without a network. DOM-1b: four states of the
# move to zettelkast.com, with the Caddyfile's KC_DOMAIN and KC_DOMAIN_ALT (auth server, DOM-1a):
#   a. KC_DOMAIN=auth.finance-nl.com, KC_DOMAIN_ALT=auth.zettelkast.com: finance, finance-apex, finance-zettelkast;
#   b. the two names swapped (Keycloak moved), the same files;
#   c. swapped, legacy/finance.caddy in place of finance.caddy;
#   d. swapped, both legacy files in place of the live ones.
# Also shows where a file differs from caddy fmt's layout, and compares the headers of
# the copies with finance.caddy's. Runs on the laptop, from anywhere in this repository:
#   deploy/check-site.sh
# Needs Docker and the auth server's repository in ~/dev/auth_server (or AUTH_SERVER_DIR), at DOM-1a or later. Exit
# code 0 means every state is valid.
set -euo pipefail

repo=$(cd "$(dirname "$0")/.." && pwd)
auth=${AUTH_SERVER_DIR:-$HOME/dev/auth_server}
compose=$auth/deploy/docker-compose.yml
[ -r "$compose" ] && [ -r "$auth/deploy/Caddyfile" ] || { echo "❌ No auth server in $auth; set AUTH_SERVER_DIR" >&2; exit 1; }

# The caddy service's image line, such as caddy:2.11.4@sha256:...
image=$(awk '/^  caddy:/ { found = 1 } found && $1 == "image:" { print $2; exit }' "$compose")
[ -n "$image" ] || { echo "❌ No image for caddy in $compose" >&2; exit 1; }

old=auth.finance-nl.com
new=auth.zettelkast.com
grep -q 'KC_DOMAIN_ALT' "$auth/deploy/Caddyfile" || { echo "❌ $auth/deploy/Caddyfile has no KC_DOMAIN_ALT: the auth server before DOM-1a" >&2; exit 1; }

sites=$(mktemp -d)
trap 'rm -rf "$sites"' EXIT
chmod 755 "$sites"

# validate STATE KC_DOMAIN KC_DOMAIN_ALT SOURCE...: the Caddyfile with exactly these files (deploy/SOURCE, installed
# under its base name, as caddy-site install does).
validate() {
  local state=$1 kc=$2 alt=$3 f out valid=1
  shift 3
  rm -f "${sites:?}"/*.caddy
  for f in "$@"; do
    cp "$repo/deploy/$f" "$sites/$(basename "$f")"
    chmod 644 "$sites/$(basename "$f")"
  done
  echo "== $state: KC_DOMAIN=$kc KC_DOMAIN_ALT=$alt, $* (caddy validate, $image)"
  # Stand-ins for the variables of the auth server's .env that its Caddyfile reads. 192.0.2.1 is a documentation address.
  out=$(docker run --rm --network none -e "KC_DOMAIN=$kc" -e "KC_DOMAIN_ALT=$alt" -e ADMIN_ALLOWED_IPS=192.0.2.1 \
    -v "$auth/deploy/Caddyfile:/etc/caddy/Caddyfile:ro" -v "$sites:/etc/caddy/sites:ro" \
    "$image" caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile 2>&1) || valid=0
  grep -v '"level":"info"' <<<"$out" || true
  [ "$valid" -eq 1 ] || { echo "❌ $state: the site files are not valid" >&2; exit 1; }
  echo "$state: valid"
}

validate "a. before the move" "$old" "$new" finance.caddy finance-apex.caddy finance-zettelkast.caddy
validate "b. Keycloak moved" "$new" "$old" finance.caddy finance-apex.caddy finance-zettelkast.caddy
validate "c. the old app host redirects" "$new" "$old" legacy/finance.caddy finance-apex.caddy finance-zettelkast.caddy
validate "d. every old host redirects" "$new" "$old" legacy/finance.caddy legacy/finance-apex.caddy finance-zettelkast.caddy

echo "== caddy fmt"
files="finance.caddy finance-apex.caddy finance-zettelkast.caddy legacy/finance.caddy legacy/finance-apex.caddy"
rm -f "${sites:?}"/*.caddy
for f in $files; do
  if docker run --rm --network none -v "$repo/deploy/$f:/tmp/site.caddy:ro" "$image" caddy fmt /tmp/site.caddy \
      | diff -u --label "deploy/$f" --label "caddy fmt" "$repo/deploy/$f" -; then
    echo "deploy/$f: formatted as caddy fmt formats it."
  else
    echo "⚠️  deploy/$f: not formatted as caddy fmt would; Caddy accepts it anyway."
  fi
done

# The apex's headers are finance.caddy's (a copy, see finance-apex.caddy): they must stay equal.
directives=$'^\t\t(Strict-Transport-Security|X-Content-Type-Options|Referrer-Policy|Content-Security-Policy) '
if diff <(grep -E "$directives" "$repo/deploy/finance.caddy") <(grep -E "$directives" "$repo/deploy/finance-apex.caddy" | head -n 4) >/dev/null; then
  echo "The apex's headers equal the app's."
else
  echo "⚠️  The apex's header block differs from finance.caddy's: keep them equal."
fi
# DOM-1b: finance-zettelkast.caddy's whole header block is finance.caddy's, but for the CSP's form-action, which names
# both Keycloak hosts there. A difference fails the check.
header_block() { sed -n '/^\theader {$/,/^\t}$/p' "$1" | sed -E "s/ form-action [^\"]*\"\$/ form-action <both>\"/"; }
if ! diff -u --label deploy/finance.caddy --label deploy/finance-zettelkast.caddy \
    <(header_block "$repo/deploy/finance.caddy") <(header_block "$repo/deploy/finance-zettelkast.caddy"); then
  echo "❌ finance-zettelkast.caddy's headers differ from finance.caddy's beyond the CSP's form-action" >&2
  exit 1
fi
grep -qF "form-action 'self' https://auth.finance-nl.com https://auth.zettelkast.com\"" "$repo/deploy/finance-zettelkast.caddy" \
  || { echo "❌ finance-zettelkast.caddy's form-action doesn't name both Keycloak hosts" >&2; exit 1; }
echo "finance-zettelkast.caddy's headers equal finance.caddy's, but for the CSP's form-action."
echo "✅ the site files are valid in all four states"
