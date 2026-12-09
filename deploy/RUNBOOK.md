# Production runbook

Finance Tracker runs at <https://app.finance-nl.com> on the Hetzner server that runs the auth
server (Keycloak at <https://auth.finance-nl.com>). This runbook sets it up once (steps 1–10),
then covers updates ([Deploying with deploy.sh](#deploying-with-deploysh)), rollback, restores and regular checks. Do the steps in order. Every step says
what you should see; if you see something else, stop and look it up under
[Troubleshooting](#troubleshooting).

The auth server's rules for projects behind its Caddy apply throughout (its `PRODUCTION.md`,
"Hosting another project behind this Caddy"):

- Nothing of this project goes into `/opt/auth`: no site block in its Caddyfile, no compose file,
  no volume.
- The site file goes live only with `caddy-site install`, and leaves only with `caddy-site remove`.
- Only the containers Caddy proxies to join the Docker network `edge`, under names that start with
  `finance-`. The database never joins it.

## How to read this

- Every code block starts with a comment saying where it runs: `# On the laptop` or
  `# On the server`. Paste one block at a time, and wait for it to finish.
- "On the server" means a root shell on the server. To open one, **on the laptop**:

  ```bash
  # On the laptop
  ssh root@2.28.108.199
  ```

- "On the laptop" means a shell in `~/dev/finance-tracker`, unless the block changes directory.
- A server block starts with `cd /opt/finance-tracker &&` (or is wrapped in `cd /opt/finance-tracker && {` … `}`), so
  that pasted on the laptop it does nothing; since D-330 a new laptop block starts with `cd ~/dev/finance-tracker &&`
  (or another folder that only the laptop has), or is wrapped in `cd ~/dev/finance-tracker && {` … `}` (D-334), so
  that pasted on the server it does nothing. Older checklists stay as they were written.
- No block needs editing. Where a value must be looked up, the block prints it or asks for it.
- A block that starts with a `read` prompt: paste the block once, then type the answer at the
  prompt and press Enter. Don't paste the block again as the answer: `read` would take the block's
  first line as the value, and the block would run with it.
- `docker compose exec -T` passes its input on to the container, so without `</dev/null` it can
  swallow the commands that follow it in the same block, and they never run. That happened in
  step 6 on 2026-09-28, with the block fed to `bash` through SSH. Every such line here whose
  input isn't a file or a pipe ends with `</dev/null`, and so does `pg-restore-test` wherever
  another command follows it, since it runs `docker compose exec -T` itself.
- **Secrets never appear on screen, in the shell history or in a chat.** You paste them at a
  `read -rs` prompt, which shows nothing, and `printf`, a shell builtin, writes them to the file, so
  they don't show up in the process list either. Paste a secret only at such a prompt.

## What runs where

```text
Internet ──:443──▶ caddy                                    stack /opt/auth (the auth server)
                    ├─ auth.finance-nl.com ──▶ auth-keycloak ──▶ postgres (Keycloak's own)
                    └─ app.finance-nl.com                   /opt/caddy-sites/finance.caddy
                         ├─ /api, /api/*, /oauth2/*, /login/oauth2/*, /logout
                         │     ──edge──▶ finance-tracker-api ──▶ finance-tracker-postgres
                         └─ every other path
                               ──edge──▶ finance-tracker-web (nginx, the built frontend)

finance-tracker-api ──▶ https://auth.finance-nl.com (through the server's public address)
                    ──▶ https://www.ecb.europa.eu (exchange rates)
```

| What | Where |
| --- | --- |
| The auth server: Keycloak, its PostgreSQL, Caddy, `caddy-site`, `pg-backup` | `/opt/auth` and `/usr/local/sbin` on the server; `~/dev/auth_server` on the laptop |
| Finance Tracker's code | `/opt/finance-tracker` on the server, a clone of <https://github.com/sergeyzoloto/finance-tracker> |
| Its stack, compose project `finance-tracker-prod` | `/opt/finance-tracker/deploy/app`: services `postgres`, `api` and `web`, containers `finance-tracker-postgres`, `finance-tracker-api` and `finance-tracker-web` |
| Its secrets | `/opt/finance-tracker/deploy/app/.env` (root, mode 600), on the server only |
| The database | Docker volume `finance-tracker-prod_postgres-data`: database `finance`, owned by the login `finance`, which is no superuser |
| The site file | `/opt/caddy-sites/finance.caddy`, installed from `/root/finance.caddy`, a copy of `deploy/finance.caddy` |
| The network between Caddy and the app | `edge`: created by the auth stack, owned by no stack. On it: Caddy, `finance-tracker-api` and `finance-tracker-web` |
| Backups | `/var/backups/pg/finance/` on the server (14 days), pulled daily to `~/backups/finance-nl-server/finance/` on the laptop (60 days); since OPS-3 also Hetzner's 7 daily backups of the whole server ([Hetzner's backups of the server](#hetzners-backups-of-the-server)) |
| Backup settings | `/etc/pg-backup/finance.conf`, from `deploy/pg-backup/finance.conf`; timer `pg-backup@finance.timer` |
| Logs | the host's journal, 14 days, since OPS-3 for every container of both stacks ([Logs](#logs)) |
| The external monitor | `.github/workflows/monitor.yml` in this repository, on GitHub, scheduled every 15 minutes, run by GitHub every 3 to 10 hours (D-332, [Monitoring](#monitoring)): the certificates, `/api/me`'s 401, the realm's issuer |
| The uptime monitor | since D4c (D-335), configured on 2026-11-17, UptimeRobot's free plan, under the owner's own account, outside this repository: HTTP(S) monitors of the site and the realm's discovery document every 5 minutes, alerts by email to the owner ([Monitoring](#monitoring)) |

Docker Compose also gives each container its service name on every network it joins, so `api` and
`web` are names on `edge` too. The site file uses only the `finance-` names, as the auth server's
rules require.

## Routing

[`deploy/finance.caddy`](finance.caddy), checked on the laptop with `deploy/check-site.sh`:

| Path | Goes to | What it is |
| --- | --- | --- |
| `/api`, `/api/*` | `finance-tracker-api:8080` | The REST API, with `/api/me` and `/api/openapi`. Uploads (POST `/api/import`) up to 20 MiB. |
| `/oauth2/*` | `finance-tracker-api:8080` | The login's start: `/oauth2/authorization/keycloak` redirects to Keycloak, with PKCE S256. |
| `/login/oauth2/*` | `finance-tracker-api:8080` | Keycloak's callback, `/login/oauth2/code/keycloak`. |
| `/logout` | `finance-tracker-api:8080` | The logout form's POST; the backend then redirects to Keycloak's end-session endpoint. |
| `/assets/*` | `finance-tracker-web:8080` | The build's hashed files: `Cache-Control: public, max-age=31536000, immutable`. A missing file is a 404. |
| every other path | `finance-tracker-web:8080` | The single-page app: the file if it exists, else `index.html` (deep links such as `/entries/42`), with `Cache-Control: no-cache`. |

- Every response gets the app's security headers from Caddy: `Strict-Transport-Security`,
  `Content-Security-Policy`, `X-Content-Type-Options` and `Referrer-Policy`. `Server` and `Via` are
  removed. Caddy compresses with zstd or gzip.
- The backend's `/actuator/health` is for the container's health check only. From outside,
  `/actuator/health` is just another path of the app and gets `index.html`.

## Memory budget

The server has 3.7 GiB of RAM (`free -h`) and 2 GB of swap. Only the app's containers get a limit
from this repository; Keycloak's limit, and whether the auth stack's other containers get one,
belong to the auth repository.

| Container | Stack | Limit | Measured on the server, 2026-09-28 |
| --- | --- | ---: | ---: |
| `keycloak` (`auth-keycloak`) | `/opt/auth` | 1280 MiB, set in the auth repo; heap up to 70%, 896 MiB | 559 MiB |
| `postgres` (Keycloak's) | `/opt/auth` | none | 59 MiB |
| `caddy` | `/opt/auth` | none | 16 MiB |
| `finance-tracker-api` | `finance-tracker-prod` | 768 MiB; heap up to 60%, 460 MiB | 351 MiB |
| `finance-tracker-postgres` | `finance-tracker-prod` | 384 MiB | 77 MiB |
| `finance-tracker-web` | `finance-tracker-prod` | 64 MiB | 5 MiB |
| **Always running** | | **2496 MiB of limits, plus the two without one** | **1066 MiB** |

The measurements are `docker stats` about an hour after the first deploy, after the ECB's history
was loaded, two users signed in and the demo was loaded and deleted once.

- **With every limit reached**, the containers take about 2.5 GiB, and about 1.1 GiB is left for
  the system, Docker and the page cache. After the first deploy, `free -h` showed 1.7 GiB used and
  2.0 GiB available, and 64 KiB of swap in use.
- **Building the images on the server** needs more for a while: Maven's heap is at most 512 MiB
  (`backend/Dockerfile`), and Vite's build is smaller. On 2026-09-28 the used memory rose from
  1155 MiB to at most 1515 MiB (sampled every 5 seconds), and no swap was used. The runbook builds
  one image after the other, and the swap covers a peak.
- **The restore test** starts a throwaway PostgreSQL container without a limit for a minute, and
  the nightly `pg_dump` runs inside `finance-tracker-postgres`, within its 384 MiB.
- Tmpfs files count toward a container's limit: the api's `/tmp` (at most 64 MiB, for uploads) and
  the web container's (8 MiB).

## Before you start

- On the laptop, all changes are committed. Step 4 pushes them.
- The laptop's address is on the auth server's admin allowlist, and you have its OTP at hand, for
  the admin console in step 5.
- You can sign in to Squarespace, where finance-nl.com's DNS is, for step 2.

---

## 1. Check the server

```bash
# On the server
free -h
df -h /
docker --version && docker compose version
cd /opt/auth && docker compose ps --format 'table {{.Service}}\t{{.Status}}'
docker network inspect edge -f 'edge: {{range .Containers}}{{.Name}} {{end}}'
ls -ld /opt/caddy-sites && ls /opt/caddy-sites
command -v caddy-site pg-backup pg-restore-test
systemctl list-timers --no-pager 'pg-backup@*'
ls /opt/auth | grep -E 'compose' ; test -e /opt/finance-tracker && echo "STOP: /opt/finance-tracker exists"
```

You should see:

- `free -h`: about `3.7Gi` in the `Mem:` row and `2.0Gi` in the `Swap:` row.
- `df -h /`: at least `10G` under `Avail`.
- Docker 27 or newer, and Docker Compose v2 or newer.
- `postgres`, `keycloak` and `caddy`, each `Up … (healthy)` (Caddy has no health check: `Up`).
- `edge: auth-caddy-1`, and nothing else from other projects.
- `/opt/caddy-sites` owned by root with `drwxr-xr-x`, and no `finance.caddy` in it.
- `/usr/local/sbin/caddy-site`, `/usr/local/sbin/pg-backup` and `/usr/local/sbin/pg-restore-test`.
- `pg-backup@auth.timer` with its next run.
- Only `docker-compose.yml` in `/opt/auth`, and no `STOP` line.

If `caddy-site` or `edge` is missing, the auth server's D1.1 deploy hasn't reached the server:
**on the laptop**, `cd ~/dev/auth_server && deploy/sync.sh`. If `pg-backup` is missing: **on the
laptop**, `cd ~/dev/auth_server && deploy/backup/install.sh server`.

## 2. DNS: point app.finance-nl.com at the server

```bash
# On the laptop
dig +short auth.finance-nl.com
dig +short app.finance-nl.com
```

You should see `2.28.108.199`, then nothing.

In the browser, sign in to Squarespace and open
**Domains → finance-nl.com → DNS → DNS Settings**. Under **Custom records**, add a record:

| Host | Type | TTL | Data |
| --- | --- | --- | --- |
| `app` | `A` | leave the default | `2.28.108.199` |

Save. Leave every other record as it is. No AAAA record: auth.finance-nl.com has none either, and
the auth server's Caddy network is IPv4-only.

```bash
# On the laptop
dig +short app.finance-nl.com @1.1.1.1
dig +short app.finance-nl.com @8.8.8.8
```

Both should print `2.28.108.199`. That usually takes minutes, sometimes a few hours. Steps 3 to 6
don't need it; step 7 does, because Caddy asks Let's Encrypt for the certificate as soon as the
site is installed.

## 3. Keycloak: check the client finance-tracker

The client `finance-tracker`, its role `user` and its audience mapper exist since the auth
server's stage 5 (2026-09-27). This step only reads them; it changes nothing. The reference for
every value is the auth server's `PRODUCTION.md`, "Client `finance-tracker`"; if something
differs, fix it there, with the auth repository, not here.

Sign in with the auth server's admin CLI (its `PRODUCTION.md`, "Admin CLI"). The commands never read
the client's secret: every read passes `--fields`.

```bash
# On the server
kc() { docker compose -f /opt/auth/docker-compose.yml exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config </dev/null; }
kc config credentials --server http://localhost:8080 --realm myapps --client automation-cli --secret "$(cat /root/automation-cli.secret)"
cid=$(kc get clients -r myapps -q clientId=finance-tracker --fields id --format csv --noquotes); echo "$cid"
```

You should see a line about logging in, then the client's id, 36 characters with dashes. Keep this
shell open for 3.1 to 3.3: they use `kc` and `cid`.

**3.1 The client's settings.**

```bash
# On the server, in the shell of step 3
kc get clients/$cid -r myapps --fields 'clientId,enabled,publicClient,clientAuthenticatorType,standardFlowEnabled,implicitFlowEnabled,directAccessGrantsEnabled,serviceAccountsEnabled,consentRequired,fullScopeAllowed,frontchannelLogout,baseUrl,redirectUris,webOrigins,attributes(*)'
```

You should see:

| Field | Value |
| --- | --- |
| `enabled` | `true` |
| `publicClient` | `false`, with `clientAuthenticatorType` `client-secret` |
| `standardFlowEnabled` | `true` |
| `implicitFlowEnabled`, `directAccessGrantsEnabled`, `serviceAccountsEnabled`, `consentRequired` | `false` |
| `fullScopeAllowed`, `frontchannelLogout` | `false` |
| `baseUrl` | `https://app.finance-nl.com/` |
| `redirectUris` | only `https://app.finance-nl.com/login/oauth2/code/keycloak` |
| `webOrigins` | empty |
| `attributes` | `pkce.code.challenge.method` `S256`, `post.logout.redirect.uris` `https://app.finance-nl.com/` |

Then check what Keycloak's authorization endpoint accepts. The challenge is the S256 example of
RFC 7636:

```bash
# On the laptop
auth=https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/auth
q='client_id=finance-tracker&response_type=code&scope=openid&state=test&nonce=test'
ok='redirect_uri=https%3A%2F%2Fapp.finance-nl.com%2Flogin%2Foauth2%2Fcode%2Fkeycloak'
bad='redirect_uri=https%3A%2F%2Fevil.example%2Flogin%2Foauth2%2Fcode%2Fkeycloak'
pkce='code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256'
curl -s -o /dev/null -w '%{http_code}\n' "$auth?$q&$ok&$pkce"
curl -s -o /dev/null -w '%{http_code}\n' "$auth?$q&$bad&$pkce"
```

You should see `200` (the login page) and `400` (`Invalid parameter: redirect_uri`). The second
request leaves a `LOGIN_ERROR` event in the realm; that is expected.

**3.2 The role `user`, a default role.** Every user gets it, so nobody assigns it by hand.

```bash
# On the server, in the shell of step 3
kc get clients/$cid/roles -r myapps --fields name
kc get roles/default-roles-myapps/composites/clients/$cid -r myapps --fields name
```

You should see `"name" : "user"` twice: the client has the role, and the realm's default role
`default-roles-myapps` includes it.

**3.3 The audience mapper, and a token as the app will get it.**

```bash
# On the server, in the shell of step 3
kc get clients/$cid/protocol-mappers/models -r myapps --fields 'name,protocolMapper,config(*)'
kc get clients/$cid/evaluate-scopes/generate-example-access-token -r myapps -q 'scope=openid profile email' -q userId=7df2283a-b1c7-4959-a9ac-e88f71859ba6 | python3 -c 'import json, sys; t = json.load(sys.stdin); print(json.dumps({k: t.get(k) for k in ("iss", "aud", "azp", "resource_access")}, indent=1)); print("sub:", "present" if t.get("sub") else "MISSING")'
docker compose -f /opt/auth/docker-compose.yml exec -T keycloak rm -f /tmp/kcadm.config </dev/null
```

The second command prints only the claims the backend checks, not the user's name or email.
You should see:

- the mapper `finance-tracker audience`, type `oidc-audience-mapper`, with
  `included.client.audience` `finance-tracker`, `access.token.claim` `true` and
  `id.token.claim` `false`;
- `"iss": "https://auth.finance-nl.com/realms/myapps"`, `"aud": "finance-tracker"`,
  `"azp": "finance-tracker"`, `"resource_access": {"finance-tracker": {"roles": ["user"]}}`, and
  `sub: present`.

The last line deletes kcadm's session. Close the shell, or run `unset -f kc; unset cid`.

## 4. Put the code on the server

Push the commit that contains this runbook, and wait until CI is green
(<https://github.com/sergeyzoloto/finance-tracker/actions>):

```bash
# On the laptop
git push
git log -1 --oneline
```

```bash
# On the server
git clone https://github.com/sergeyzoloto/finance-tracker.git /opt/finance-tracker
git -C /opt/finance-tracker log -1 --oneline
ls /opt/finance-tracker/deploy
```

The commit should be the one the laptop printed, and `deploy` should list
`app  check-site.sh  finance.caddy  pg-backup  RUNBOOK.md`.

## 5. Write the secrets

Two database passwords, generated on the server and never shown:

```bash
# On the server
cd /opt/finance-tracker/deploy/app
test -e .env && echo "STOP: .env exists already. Keep it and go on with the next block." || (umask 077 && printf 'POSTGRES_PASSWORD=%s\nAPP_DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" > .env && echo "Database passwords written.")
```

You should see `Database passwords written.`

The client secret comes from the admin console. In the browser, open
<https://auth.finance-nl.com/admin/> and sign in as your admin (realm `master`, with OTP). Choose
the realm **myapps**, then **Clients → finance-tracker → Credentials**, and click the copy icon
next to **Client Secret**. Don't paste it anywhere but at the prompt below. Run this, paste the
secret when it asks (nothing is shown), and press Enter:

```bash
# On the server
cd /opt/finance-tracker/deploy/app
IFS= read -rs -p 'Client secret of finance-tracker: ' secret; echo
sed -i '/^KEYCLOAK_CLIENT_SECRET=/d' .env && printf 'KEYCLOAK_CLIENT_SECRET=%s\n' "$secret" >> .env; unset secret
```

Check it without printing the secrets:

```bash
# On the server
cd /opt/finance-tracker/deploy/app
ls -l .env
awk -F= '{ print $1, length($2), "characters" }' .env
```

You should see `-rw------- 1 root root`, then `POSTGRES_PASSWORD 48 characters`,
`APP_DB_PASSWORD 48 characters` and `KEYCLOAK_CLIENT_SECRET 86 characters`: Keycloak 26 generates
client secrets of 86 letters and digits, 512 bits. Afterwards, copy something harmless on the
laptop, so the secret leaves its clipboard.

Then let Keycloak check the secret. The block asks its token endpoint for a service-account token,
once with the secret from `.env` and once with a wrong one. The secret reaches curl through a pipe,
so it shows up neither on the screen nor in the process list, and only the error is printed:

```bash
# On the server
cd /opt/finance-tracker/deploy/app
token=https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/token
check() { curl -s -w '\n%{http_code}' "$token" -d grant_type=client_credentials -d client_id=finance-tracker --data-urlencode client_secret@- | python3 -c 'import json, sys; *body, code = sys.stdin.read().split("\n"); r = json.loads("\n".join(body) or "{}"); print(code, r.get("error"), "-", r.get("error_description"))'; }
sed -n 's/^KEYCLOAK_CLIENT_SECRET=//p' .env | tr -d '\n' | check
printf '%s' wrong-secret | check
unset -f check; unset token
```

You should see:

- `401 unauthorized_client - Client not enabled to retrieve service account`: Keycloak accepted the
  secret, then refused the grant, since the client has no service account.
- `401 unauthorized_client - Invalid client or Invalid client credentials`: what a wrong secret
  gets.

Keycloak 26 answers both with 401 and the same `error`; only the description tells them apart. If
the first line reads like the second, the secret in `.env` is wrong: run the `read -rs` block
above again. Each check leaves a `CLIENT_LOGIN_ERROR` in Keycloak's log, which is expected: with
`error="invalid_client"` and the reason `Client not enabled to retrieve service account` for the
right secret, and with `error="invalid_client_credentials"` for the wrong one.

Nothing in `.env` has to be kept anywhere else. A restore creates the database logins anew from
`.env`, and the client secret can be copied from the admin console again, or regenerated there.

## 6. Build and start the app

```bash
# On the server
cd /opt/finance-tracker/deploy/app
docker compose build api && docker compose build web
```

Maven and npm download everything once. On 2026-09-28 the first build took 51 seconds for both
images, Maven's `package` 25 of them; allow a few minutes on a slower day. One image after the
other, so the two builds never need memory at the same time. It should end with
`Image finance-tracker-api Built`, then `Image finance-tracker-web Built`.

```bash
# On the server
cd /opt/finance-tracker/deploy/app
docker compose up -d
for i in $(seq 60); do s=$(docker inspect -f '{{.State.Health.Status}}' finance-tracker-api); [ "$s" = healthy ] && break; sleep 5; done; echo "api: $s"
docker compose ps --format 'table {{.Name}}\t{{.Status}}'
docker compose logs api | grep -E 'Successfully applied|Started FinanceTrackerApplication|ECB rates'
```

You should see:

- `api: healthy`, within about a minute.
- `finance-tracker-postgres`, `finance-tracker-api` and `finance-tracker-web`, each
  `Up … (healthy)`.
- `Successfully applied 4 migrations to schema "app", now at version v4`,
  `Started FinanceTrackerApplication`, and
  `Loaded … ECB rates for … day(s) … from the history`.

Check the networks and the way to Keycloak:

```bash
# On the server
docker network inspect edge -f 'edge: {{range .Containers}}{{.Name}} {{end}}'
cd /opt/auth && for n in finance-tracker-api finance-tracker-web finance-tracker-postgres; do echo "$n: $(docker compose exec -T caddy getent ahostsv4 $n </dev/null | awk '{print $1}' | sort -u | tr '\n' ' ')"; done
docker exec finance-tracker-api curl -s -o /dev/null -w '%{http_code} %{remote_ip}\n' https://auth.finance-nl.com/realms/myapps
```

You should see:

- `edge:` with `auth-caddy-1`, `finance-tracker-api` and `finance-tracker-web`, in any order, and
  not `finance-tracker-postgres`.
- One address after `finance-tracker-api:` and one after `finance-tracker-web:`; nothing after
  `finance-tracker-postgres:`, since the database is not on `edge`. Two addresses for a name mean
  another container uses it: stop, and find it with the `docker network inspect` line.
- `200 2.28.108.199`: the api reaches Keycloak through the server's public address.

The app isn't reachable from outside yet; step 7 connects it.

## 7. Put the site live

Wait for DNS (step 2):

```bash
# On the server
getent ahostsv4 app.finance-nl.com | head -n 1
```

This should print `2.28.108.199    STREAM app.finance-nl.com`. If it prints nothing, wait and try
again.

Copy the site file to `/root` under the site's name, and install it:

```bash
# On the server
cp /opt/finance-tracker/deploy/finance.caddy /root/finance.caddy
caddy-site install /root/finance.caddy
```

You should see `== Validating /opt/auth/Caddyfile with finance.caddy …`, `Valid.`,
`== Reloading Caddy` and `✅ /opt/caddy-sites/finance.caddy installed and live`. If it says
`❌ … is not valid: nothing was changed`, Caddy's error above it names the line; nothing changed.
Fix `deploy/finance.caddy` on the laptop (check it there with `deploy/check-site.sh`), push, and
follow [Update the app](#update-the-app).

```bash
# On the server
sleep 30
cd /opt/auth && docker compose logs --since 10m caddy | grep -v '"http.log.access' | grep -E 'error|app.finance-nl.com' | tail -n 5
```

You should see `certificate obtained successfully` for `app.finance-nl.com`, and no line with
`error`. If there is no line yet, run the block again a minute later.

## 8. Check it from outside

```bash
# On the laptop
curl -sI https://app.finance-nl.com/ | grep -iE '^(HTTP/|(cache-control|content-security-policy|strict-transport-security|server|via):)'
curl -s -o /dev/null -w '%{http_code} %{content_type}\n' https://app.finance-nl.com/entries/new
curl -s https://app.finance-nl.com/privacy | grep -o '<h1>.*</h1>\|Last updated: [^<]*'
curl -sI https://app.finance-nl.com/favicon.ico | grep -iE '^(HTTP/|(content-type|cache-control):)'
curl -s -o /dev/null -w '%{http_code}\n' https://app.finance-nl.com/assets/missing.js
curl -s -o /dev/null -w '%{http_code}\n' https://app.finance-nl.com/api/me
curl -s https://app.finance-nl.com/actuator/health | head -c 15; echo
curl -s -o /dev/null -w '%{redirect_url}\n' https://app.finance-nl.com/oauth2/authorization/keycloak | tr '?&' '\n\n' | grep -E '^https|^client_id|^redirect_uri|^code_challenge_method'
cd ~/dev/auth_server && deploy/smoke-test.sh | tail -n 1
```

You should see:

- `HTTP/2 200`, `cache-control: no-cache`, the `content-security-policy` and
  `strict-transport-security` lines, and no `server` or `via` line.
- `200 text/html`: a deep link of the single-page app gets `index.html`.
- `<h1>Privacy policy</h1>` and its `Last updated` date: the static policy, which needs neither
  JavaScript nor the backend.
- `HTTP/2 200`, `content-type: image/x-icon` and `cache-control: public, max-age=86400`: the
  icon, which browsers keep for a day.
- `404`: a missing build file is not the app.
- `401`: the API answers, and wants a login.
- `<!doctype html>`: `/actuator/health` is the app's page, not the backend's status.
- `https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/auth`,
  `client_id=finance-tracker`, `redirect_uri=https://app.finance-nl.com/login/oauth2/code/keycloak`
  and `code_challenge_method=S256`.
- `== Summary: 11 ok, 0 fail ==`: the auth server is as before.

In a private browser window, open <https://app.finance-nl.com>. It shows the landing page, whose
**Sign in or create an account** leads to Keycloak's login page, which offers **Register**,
**Forgot password?**, **Google** and **GitHub**. Sign in as yourself. You land on the dashboard of
an empty ledger, which offers **Load demo data**, and **Accounts** lists the starter accounts, such
as Cash and Current account. In the admin console, realm `myapps` → **Events → User events** shows
`LOGIN` and `CODE_TO_TOKEN` with client `finance-tracker`. Don't load the demo into the ledger you
will import your own data into: the import would add to the demo's entries. To try it, load it,
then **Settings → Delete all my data**.

- **A new account** registers with its email address only. The password is set after the link in
  the verification email, in the tab the link opens. The tab of the registration then carries on
  by itself and lands in the app too: `authorization_request_not_found` under
  [Troubleshooting](#troubleshooting).
- **Delete all my data** leaves the user signed in, and the app's next request, from the empty
  dashboard it shows, gives them a new starter ledger, with their email address and name in
  `users`. To remove a test account completely, [delete the user](#delete-a-user).

Google's OAuth consent screen needs a public home page and privacy policy before Google login can
leave test mode: they are <https://app.finance-nl.com/> and <https://app.finance-nl.com/privacy>.

## 9. Backups

The auth server's `pg-backup` and `pg-restore-test` already run for Keycloak's database. The
finance database needs only its settings file and its timer: every night at 02:30 UTC (plus up to
10 minutes) `pg-backup@finance.timer` writes a `pg_dump` into `/var/backups/pg/finance/`, checks
it, and keeps 14 days, always the newest 3. The laptop already pulls everything under
`/var/backups/pg/`.

```bash
# On the server
install -o root -g root -m 600 /opt/finance-tracker/deploy/pg-backup/finance.conf /etc/pg-backup/finance.conf
systemctl enable --now pg-backup@finance.timer
systemctl list-timers --no-pager 'pg-backup@*'
```

You should see two timers, `pg-backup@auth.timer` and `pg-backup@finance.timer`, both next due at
02:30 UTC plus a few minutes, in the server's time zone.

The auth server's `deploy/backup/install.sh server` installs only that repository's `*.conf`; it
neither removes nor overwrites `/etc/pg-backup/finance.conf`.

**The first backup:**

```bash
# On the server
systemctl start pg-backup@finance.service
journalctl -u pg-backup@finance.service -n 5 --no-pager
cat /var/backups/pg/finance/last-success
ls -la /var/backups/pg/finance/
```

You should see `Wrote /var/backups/pg/finance/finance-….dump: … bytes, … archive entries` and
`OK: 1 dumps in /var/backups/pg/finance`. The directory is `drwx------` and the dump `-rw-------`.

**The restore test** restores the newest dump into a throwaway container without a network, from
the image production runs, and compares it with the live database. It always runs right after a
fresh backup, in the same block, so that the newest dump is the live database as it is:

```bash
# On the server
systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null
```

You should see `Restored in …s`, then a table in which every line ends with `ok`: `tables` 19 and
`migration` 9 (since V9, F5; 18 and 8 since V8, 18 and 7 since V7, 14 and 5 since V5, 12 and 4
before), and the numbers of users, settings, ledgers, members, accounts, categories,
counterparties, entries and postings, the sum of all posted amounts, `unbalanced` 0, the manual
rates, the family records, shares, links and journal rows, and the invites (`family_invites`, since
V9). Then
`No test container left` and `PASS`. A `MISMATCH` right after a sign-in or a new entry means the
database changed between the backup and the test: run the block again.

**A restore test against an older dump fails** after any change in production since that dump: a
sign-in that provisions a user, a new entry, the demo, "Delete all my data". It compares the
restored copy with the live database, so it passes only against a dump taken just before it. On
2026-09-30 the checklist of F4c's deploy ran it against the previous evening's dump, after the test
account had loaded the demo, and it failed with mismatches; after a fresh backup it passed. Every
restore test in this runbook therefore comes right after `systemctl start pg-backup@finance.service`,
except step 1 of [Restore from a backup](#restore-from-a-backup), which checks a dump you chose and
expects the numbers to differ.

**The laptop's copy:**

```bash
# On the laptop
systemctl --user start finance-nl-backup-pull.service
ls -la ~/backups/finance-nl-server/finance/
cat ~/backups/finance-nl-server/finance/last-success
```

You should see the same dump file and the same `last-success`, and no desktop notification. From
now on the daily pull also warns when the finance database's newest dump is older than 36 hours.

## 10. Import the Excel ledger

**D3b-run** (D-137): a task of its own, after D3b's deploy is accepted, never part of a deploy. It imports the owner's
Excel ledger into his personal ledger, and his family rows, his rows on the family debt and the partner's family rows
into the family budget, the partner's rows into his seat, a member without an account (D-82, D-136, D-141). The import
runs in the browser, as the signed-in owner; the partner's transactions file is filtered there, and only his family rows
leave the laptop (D-140). Nothing is copied onto the server's disk. A dry run reconciles the owner's balances with his
daily balance file before anything is saved (D-63 to D-69, D-146, D-147). Since D3b-accept it imports **up to 31 August
2026** (D-165): rows of either file dated after it are left out, neither imported nor missing, and the reconciliation
stops there; a later import with a later date adds the newer rows through the usual sync (D-139).

**Done on 2026-10-13** with `export-2026-10-13` up to 2026-08-31, on `1d3b811` ("Deployed revisions" has each step's
result). A later import follows the same steps with a later export and date; 10.3 and 10.4 then find the ledger and the
budget that this one made, and 10.3's counts are no longer 0. After the partner takes his seat with an account (D3c,
step 11), each member imports only his own file (D-175): the owner's import takes no partner's file any more, and the
partner imports his own files himself.

**The order (D-185).** "Delete all my data" deletes the user's family budgets too, so the check that the ledger holds no
demo or test data (10.3) comes before the family budget is created (10.4). D3b-run ran them the other way round (its
10.3 created the budget, its 10.4 checked the ledger), which is why its row in "Deployed revisions" names them so.

**10.1 The export.** Export the workbooks' sheets as CSV (semicolons, `dd.MM.yyyy`) into a new dated folder
`~/dev/finance-tracker/data/private/export-YYYY-MM-DD/` on the laptop (D-61): the owner's accounts, categories,
transactions, daily balance and daily change files, and the partner's transactions file. The partner's daily files stay
there and are never chosen. `data/private/` is git-ignored; never commit it. The export must be the one whose local run
passed D-144 locally: `export-2026-10-13` up to 2026-08-31 (D-166, D-167; data/private/reports/D3b-accept.md, D3b-accept-fix's
run with D-169), or a later one that passes it the same way. Its daily files hold no value in scientific notation with an exponent of zero or more; the
import refuses such a file (D-168), naming the columns: format them as numbers in Excel and export again.

**10.2 A backup with its restore test**, before anything else.

```bash
# On the server
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null
```

You should see the dump written and the restore test's `PASS`. Note the dump's name: it is the way back (10.10).

**10.3 The owner's ledger holds no demo or test data** (D-185: before the family budget is created), read only; type the owner's email for `<owner email>`:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT 'entries ' || count(*) FROM app.journal_entry e JOIN app.ledger_member m ON m.ledger_id = e.ledger_id AND m.ledger_type = 'PERSONAL' JOIN app.users u ON u.keycloak_id = m.user_sub WHERE u.email = '<owner email>' UNION ALL SELECT 'counterparties ' || count(*) FROM app.counterparty c JOIN app.users u ON u.keycloak_id = c.user_id WHERE u.email = '<owner email>' UNION ALL SELECT 'family budgets ' || count(*) FROM app.ledger_member m JOIN app.users u ON u.keycloak_id = m.user_sub WHERE m.ledger_type = 'SHARED' AND m.status = 'ACTIVE' AND u.email = '<owner email>' UNION ALL SELECT 'family records ' || count(*) FROM app.family_record r JOIN app.ledger_member m ON m.ledger_id = r.ledger_id AND m.ledger_type = 'SHARED' JOIN app.users u ON u.keycloak_id = m.user_sub WHERE u.email = '<owner email>'" </dev/null
```

You should see `entries 0`, `counterparties 0`, `family budgets 0` and `family records 0` for a first import. Anything
else is earlier data (the demo, a test): **the owner decides** what to do with it before going on (Settings → "Delete
all my data" deletes everything of his, his family budgets too, which is why this check comes before 10.4 creates one).
A later import of the same ledger finds its own data here (D3b-run's: the counts of "Deployed revisions" and 1 family
budget) and goes on to 10.5.

**10.4 The family budget and the partner's place** (D-141), in the browser as the owner, once, after 10.3: **New family
budget…**, its name, base currency EUR, the start date **1 November 2017** (D-70; the first family row is later),
no category brought (the import makes the family categories it needs and merges the owner's personal ones of the same
code, D-11), equal shares; then on its **Members** page his name in **Add a member without an account**, and **Add**: a
member without an account. The names are data and are never written into the repository.

**The seat check (D-163).** On the budget's **Members** page, the partner's place is listed, **without an account**,
next to the owner. If it is missing (a member typed on `/family/new` right after a first sign-in was reported as not
created with the budget, D-163, which is why he is added on the Members page here), add him there as above and look
again. Go on only once it is listed; the
import page's "The partner's place" offers only such members.

**10.5 The dry run.** First make sure the browser is signed in as the owner himself, not as an end-to-end test account
(`e2e-a`, `e2e-b`): the import goes into the signed-in account's ledger (D-173). A private window, signed in fresh, is
the safe way; the header shows the signed-in name. Then open <https://app.finance-nl.com/import> and choose the owner's five files, the family budget of
10.4, the partner's place, and the partner's transactions file. The page says how many of his rows are family rows and
will be uploaded. Type **2026-08-31** into **Import up to** (D-165). Click **Check (dry run)**: it takes several minutes; leave the page
open. Read the report:

- **Imported up to 2026-08-31**, and per file the rows after it, "neither imported nor missing": 41 of the owner's 7013
  rows and 136 of the partner's 7957, as D3b-accept-fix's local run had them (the page's filter: 7957 of his 12651 rows).
- With that export, the local run's numbers: 14754 to create, 0 to update, 17 skipped, 50 not imported (D-84).
- **No errors.** With errors, nothing can be committed: fix the rows in Excel (the report names them by Excel ID),
  export again, check again.
- The counts by source and kind; **Not imported** are the owner's EUR incomes on the family debt that the partner's
  rows carry (D-84); **Skipped** the rows with Sum 0 (D-72).
- **The reconciliation: Passed.** Every month-end up to the last compared one, per account and currency, with only
  explained differences (D-68: shares, rounding; D-169: the owner's hand-rounded halves, `OWNER_HALF`, every month
  explained), up to 2026-08-31, the date: every month-end up to it counts, since
  D-69's last month (September 2026) is after it. In a currency without family rows the family debt and the equity are
  one sum, and the app's family debt there is 0 (D-147). Failed: don't commit; send the report's failing lines to the
  PM.

**10.6 The owner's go.** Send the dry run's totals and the reconciliation's verdict to the PM; the owner says "go".

**10.7 Commit.** With the same files, choices and date still on the page, click **Commit import** and confirm (the
button works only for exactly what the dry run read: change anything, the date included, and it asks for a check
again). You should
see **Imported: N created**, with the dry run's N, and the reconciliation again **Passed**.

**10.8 The integrity check**, in the browser as the owner: <https://app.finance-nl.com/api/reports/integrity> shows
`[]`. The family budget's balances and the owner's accounts show the ledger.

**10.9 The same import again** (D-139, D-144): click **Check (dry run)** once more with the same files and the same
date. You should see **0 created, 0 updated**, no conflicts and no missing rows: everything is recognised by its Excel
ID.

**10.10 A fresh backup with its restore test**, the block of 10.2. If something turns out wrong later, restore the dump
of 10.2 ([Restore from a backup](#restore-from-a-backup)). A later export imports again safely: unchanged rows stay,
edited ones are written over unless changed in the app (D-139), rows gone from Excel are reported, never deleted (D-138),
and rows deleted in the app stay deleted (D-113, D-150); with a later "Import up to" it adds the rows up to that date.

**After D3b-run, the way back below V14 is only a dump restore.** The import writes settlement sides on accounts that
require a counterparty and on FX_EXCHANGE alone (D-148, D-71), and `rollback.sh` refuses to go below V14 while one exists
(`fe35e26`'s code can't post them again). A rollback to `694fa3f` or later (V14) isn't affected; going further back
means restoring 10.2's dump, which also loses the import and everything written after it.

## 11. The partner takes his place and imports his own Excel

**D3c-run**: a task of its own, after D3c's deploy is accepted, never part of a deploy, **with the owner present**. The
partner signs in with his own account, takes his place in the family budget by the owner's invite **from 1 December
2019** (D-174), and imports his own export (D-175 to D-181): his personal rows into his ledger, his payment side on the
records of his family rows, his side on the settlements his settlement rows match (D-178), his benefit rows checked
(D-179). From then on each of them imports only his own file (D-175). Nothing is copied onto the server's disk; his files
are uploaded from his browser as the owner's were (the import page takes them by role, never by name, D-143).

**After 11.5 the way back is only a dump restore** (11.2's): the claim gives the place an account, makes the records of
his file his (D-176) and posts some nineteen thousand entries into his ledger (11.1's run: 11378 records), and the steps
after it attach his sides; no deploy script undoes any of that. `rollback.sh` to D3c's rollback target is unaffected (that code reads all of it), but
it doesn't take the claim back.

**11.1 The local run** (D-189, D-191), a task of its own before this step: on the laptop, never production, the local
run of D3c's item 7, in this step's order: the replay of every import production has had (today D3b-run:
`export-2026-10-13` up to 2026-08-31), 11.2a, the claim from 2019-12-01, the partner's dry run, commit and the same
again, the integrity checks, the owner's dry run; with **0 refused rows**. D3c-accept2 (2026-10-21, `e90c735`, the
report data/private/reports/D3c-accept2.md) passed it on `export-2026-10-21` (the Excel fixes of D-197's list,
data/private/reports/D3c-fixes.md, as D-197's amendment records them), **Import up to** 2026-08-31. The files, by role
(the import page takes them by role, D-143), with their SHA-256:

| File | SHA-256 |
|---|---|
| The owner's accounts, `Balance sheet items.csv` | `db0e19bca106e70ca29acc81a2c6c75cd2d4ba4be35d0b41f26bb43f39b3dbfa` |
| The categories, `CashFlowItems.csv` (both members) | `f8b9dd1728afd94809790e90cd1f0da512875547bd39afd0a6ec37cc305c0d77` |
| The owner's transactions, `Transactions.csv` | `8e11861b9aa96a60529534afd2d037c15c6fd714429e3fe49b9fa45713e89b54` |
| The owner's daily balance, `dailyBalance.csv` | `fce1047c6623b82d204141cc97fbd7b3b5ac3005be011e332e07ac618520e81e` |
| The owner's daily change, `dailyChangeBalance.csv` | `b6985ad071a74e7a3c164d31be58f741c24a8b0b7defefac7f2e13bf89764aa9` |
| The partner's accounts (`BalanceSheetItems…`) | `b5d728e988325307030b685ee6e767c406c5cab5fa1b7d0705e9c8392b3e1905` |
| The partner's transactions (`Transactions…`) | `5cecb9ce7c6e163d14716f63c0d7bd3d45a3b0bfce6811c6c133741ecb94a7c7` |
| The partner's daily balance (`dailyBalance…`) | `dd433dc08164b531b961ff98ccf1096288e7cf1171c900ad7909266019e33a87` |
| The partner's daily change (`dailyChangeBalance…`) | `5e518c05dfac71fbecc402810bbf9778fb008bb78c7a9b590484920119f876b9` |

`sha256sum` on the laptop, read only, shows whether the files to upload are these. The numbers 11.2a to 11.11 expect
are 11.1's, as each step says; another export (or another cutoff) needs 11.1 again first.

**11.2 A backup with its restore test**, before anything else: the block of 10.2. Note the dump's name: it is the way
back.

**11.2a The owner's corrected file first** (D-201), before the invite, in the owner's own browser, when his export
corrects his own rows (`export-2026-10-21` does). The import never deletes (D-139), and once the partner's sides are on
his accounts D-28 locks the date, amount and deletion of a settlement, so the owner's settlements are made final here:

1. **His dry run** at <https://app.finance-nl.com/import>: his five files of the corrected export, the family budget, the
   partner's place and the partner's transactions file of the same export (the place has no account yet), **Import up
   to** 2026-08-31. Before **Check (dry run)** (D-206), under the partner's file the page should say "8033 of his 12762
   rows are family rows and will be uploaded"; after it, the report's line "Imported up to 2026-08-31. After it,
   neither imported nor missing: 93 rows of 7068 of yours, 212 rows of 8033 of the partner's". Other numbers mean other
   files (on 2026-10-24 a first dry run took `export-2026-10-13`'s transactions, 7013 and 12651 rows): stop, choose the
   files again; a dry run saved nothing. You should see no errors, created 6, updated 14, unchanged 14734, skipped 20, not imported 50, and
   under **Missing** 6: the records of his rows that the correction no longer makes, his Excel IDs 2888, 3610, 4238,
   4239, 5246 and 5792 (11.1's report gives each one's type, date, currency, amount and direction). The
   reconciliation fails here, as those records still count; it passes once they are gone. Any other missing row or
   any error: stop and tell the PM.
2. **He deletes each of those records** in the family budget's **Activity**, found by its date, amount and direction,
   with **Delete** on its page: the income received by the place and the five settlements, none other.
3. **The dry run again**: **Missing** 0, no errors, created 6, updated 14 (6 of his settlements and 8 of the place's records,
   from the partner's file of the same export), the reconciliation **Passed** (3210 points). Then **Commit import**, confirm: **Imported** with
   the same numbers. Then **Check (dry run)** once more: 0 created, 0 updated, unchanged 14754.

**11.3 The partner's account, empty** (D-173, D-185), before he accepts anything. He signs in at
<https://app.finance-nl.com> with his own account, in a private window, signed in fresh; the header shows his name. Then,
read only, type his email for `<partner email>`:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT line FROM (SELECT 0 AS n, 'users with this email ' || count(*) AS line FROM app.users u WHERE lower(u.email) = lower('<partner email>') UNION ALL SELECT 1, 'entries ' || count(*) FROM app.journal_entry e JOIN app.ledger_member m ON m.ledger_id = e.ledger_id AND m.ledger_type = 'PERSONAL' JOIN app.users u ON u.keycloak_id = m.user_sub WHERE lower(u.email) = lower('<partner email>') UNION ALL SELECT 2, 'counterparties ' || count(*) FROM app.counterparty c JOIN app.users u ON u.keycloak_id = c.user_id WHERE lower(u.email) = lower('<partner email>') UNION ALL SELECT 3, 'family budgets ' || count(*) FROM app.ledger_member m JOIN app.users u ON u.keycloak_id = m.user_sub WHERE m.ledger_type = 'SHARED' AND m.status = 'ACTIVE' AND lower(u.email) = lower('<partner email>')) AS lines ORDER BY n" </dev/null
```

You should see `users with this email 1` first (D-205: 0 means a mistyped email or an account the app hasn't seen yet,
so the zeros after it say nothing; stop and check), then `entries 0`, `counterparties 0` and `family budgets 0`.
Anything else (the demo, a test): he decides with the owner, before 11.4; "Delete all my data" in his Settings clears
it. The email is compared without regard to case (Keycloak stores it in lower case).

Then D-184's query, read only: whose rows beyond the starter ledger the database holds, by user id and creation day,
with no name, e-mail address or amount (the same query as `deploy/checks/D184.sql`, typed here because nothing read
from a file runs on the server):

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "WITH person AS ( SELECT m.user_sub AS sub, m.ledger_id, l.created_at::date AS ledger_created, EXISTS (SELECT FROM app.users u WHERE u.keycloak_id = m.user_sub) AS users_row, coalesce((SELECT lower(u.email) LIKE 'e2e-%@finance-nl.com' FROM app.users u WHERE u.keycloak_id = m.user_sub), false) AS e2e FROM app.ledger_member m JOIN app.ledger l ON l.id = m.ledger_id WHERE m.ledger_type = 'PERSONAL' ), starter_account (code) AS (VALUES ('CASH'), ('CREDITOR_DEBT'), ('CURRENT_ACCOUNT'), ('FAMILY_DEBT'), ('FX_EXCHANGE'), ('LOANS_ASSET'), ('OPENING_BALANCE'), ('RESERVE'), ('SAVINGS_ACCOUNT'), ('UNALLOCATED')), starter_category (code) AS (VALUES ('BANK_FEES'), ('CLOTHING'), ('EATING_OUT'), ('GIFTS'), ('GIFTS_RECEIVED'), ('GROCERIES'), ('HEALTH'), ('HOUSING'), ('INTEREST'), ('LEISURE'), ('OTHER_EXPENSES'), ('OTHER_INCOME'), ('SALARY'), ('TRANSPORT'), ('UTILITIES')), added_account AS ( SELECT a.ledger_id, a.code, a.created_at FROM app.account a WHERE a.family_ledger_id IS NULL AND a.code NOT IN (SELECT code FROM starter_account) ), per_day AS ( SELECT p.sub, p.e2e, d.day, (SELECT count(*) FROM app.journal_entry e WHERE e.ledger_id = p.ledger_id AND e.created_at::date = d.day) AS entries, (SELECT count(*) FROM added_account a WHERE a.ledger_id = p.ledger_id AND a.created_at::date = d.day) AS accounts FROM person p JOIN LATERAL (SELECT e.created_at::date AS day FROM app.journal_entry e WHERE e.ledger_id = p.ledger_id UNION SELECT a.created_at::date FROM added_account a WHERE a.ledger_id = p.ledger_id) AS d ON true ) SELECT line FROM ( SELECT p.sub AS sub, 0 AS part, d.day AS day, 'user ' || p.sub || ' e2e ' || p.e2e || ' created ' || d.day || ': entries ' || d.entries || ', accounts beyond the starter ones ' || d.accounts AS line FROM per_day d JOIN person p ON p.sub = d.sub UNION ALL SELECT p.sub, 1, NULL, 'user ' || p.sub || ' e2e ' || p.e2e || ' totals: personal ledger created ' || p.ledger_created || ', users row ' || p.users_row || ', entries ' || (SELECT count(*) FROM app.journal_entry e WHERE e.ledger_id = p.ledger_id) || ', counterparties ' || (SELECT count(*) FROM app.counterparty c WHERE c.ledger_id = p.ledger_id) || ', accounts beyond the starter ones ' || (SELECT count(*) FROM added_account a WHERE a.ledger_id = p.ledger_id) || ' (the demo''s CREDIT_CARD and USD_ACCOUNT among them: ' || (SELECT count(*) FROM added_account a WHERE a.ledger_id = p.ledger_id AND a.code IN ('CREDIT_CARD', 'USD_ACCOUNT')) || ')' || ', categories beyond the starter ones ' || (SELECT count(*) FROM app.category c WHERE c.ledger_id = p.ledger_id AND c.code NOT IN (SELECT code FROM starter_category)) || ', import batches ' || (SELECT count(*) FROM app.import_batch b WHERE b.ledger_id = p.ledger_id) || coalesce(' (the first ' || (SELECT min(b.started_at)::date FROM app.import_batch b WHERE b.ledger_id = p.ledger_id) || ')', '') FROM person p ) AS lines ORDER BY sub, part, day;" </dev/null
```

Read it per user (the ids are Keycloak subs; the owner and the partner know theirs from 11.3 and step 10):

- **The current demo** ("Load demo data" in an empty ledger): one creation day with entries 164 and accounts beyond the
  starter ones 2 (`CREDIT_CARD` and `USD_ACCOUNT` among them: 2), and in the totals counterparties 10 and categories
  beyond the starter ones 2 (the demo's third one goes into its family budget "Demo household"; 3 with family budgets
  off), no import batch. Another user's demo is that user's business: nothing to do.
- **An older demo version**: the demo's two accounts, but other counts (D-184's 296 entries and 107 counterparties would
  be one): the same, a user's own data.
- **End-to-end leftovers**: `e2e true`. The suite's cleanup deletes both accounts' data, `users` row and personal
  ledger included, through the API, so after a finished run e2e-a and e2e-b have no line here at all (D3c-doc tried
  it locally with two accounts shaped like them). Rows there mean a run that didn't finish its cleanup: the owner
  runs the suite again or deletes them in the app as that account.
- **A user with only the starter ledger** (`e2e false`): an account that signed in and holds nothing. The totals line's
  `personal ledger created` is the day it was provisioned (or the first request after its "Delete all my data"), and
  `users row` says whether the app has its email at all (`false`: a ledger without a users row, e.g. a command-line
  import's, which e2e can't name). D3c-run's 11.3 (2026-10-24) found two such users. They aren't e2e-a and e2e-b:
  every run of the suite since 2026-10-05 deleted both of those accounts' rows by their own subs, yet production had 3
  users before and after each run (2026-10-04's OPS-2 numbers already 3, D3c's `verify` 3), so these two survived
  every cleanup; `e2e false` was right for them (D-184).
- **An import**: import batches above 0, accounts beyond the starter ones from an accounts file. The owner's own (step
  10) and, after 11.8, the partner's.

Send the output to the PM before 11.4; it changes nothing.

**11.4 The owner's invite to the place, from 1 December 2019** (D-174, D-183), in the browser as the owner: the family
budget's **Members** page, **Invite to take this place** on the partner's place, the date **2019-12-01**, **Create the
link**. The page shows the link once; send it to the partner. The owner's list of invites shows it "pending", "from Dec 1,
2019".

**11.5 The partner accepts**, in his private window: he opens the link; the page names the family budget, the owner, the
place, the date **Dec 1, 2019**, how many records will be attached (11.1's: **11378**) and his opening balance per
currency (11.1's: in RUB only, what the place owed before that day). He types his name and clicks **Accept** once: the
page says it is taking the place and waits, a few minutes (11.1's: 168 s on the laptop); everything is posted together or nothing is (D-182). Leave the
page open. It opens the family budget when done. Then check the opening, read only, type his email:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT line FROM (SELECT 0 AS n, 'users with this email ' || count(*) AS line FROM app.users u WHERE lower(u.email) = lower('<partner email>') UNION ALL SELECT 1, e.kind || ' ' || count(*) FROM app.journal_entry e JOIN app.ledger_member m ON m.ledger_id = e.ledger_id AND m.ledger_type = 'PERSONAL' JOIN app.users u ON u.keycloak_id = m.user_sub WHERE lower(u.email) = lower('<partner email>') GROUP BY e.kind UNION ALL SELECT 2, 'opening ' || e.entry_date || ' ' || p.currency || ' ' || -sum(p.amount) FROM app.journal_entry e JOIN app.posting p ON p.entry_id = e.id JOIN app.account a ON a.id = p.account_id JOIN app.ledger_member m ON m.ledger_id = e.ledger_id AND m.ledger_type = 'PERSONAL' JOIN app.users u ON u.keycloak_id = m.user_sub WHERE lower(u.email) = lower('<partner email>') AND e.kind = 'FAMILY_OPENING' AND a.family_ledger_id IS NOT NULL GROUP BY e.entry_date, p.currency) AS lines ORDER BY n, line" </dev/null
```

You should see `users with this email 1` first (D-205), then 11.1's counts, `FAMILY_OPENING 1`, `FAMILY_PAYMENT 7819`,
`FAMILY_SETTLEMENT 535` and `FAMILY_SHARE 10838`, and one line `opening 2019-12-01 RUB …` with the amount the accept
page showed (D3c-run: `opening 2019-12-01 RUB 1708.2300`). A failed or interrupted accept leaves the place unclaimed and nothing posted
(D-182): open the link again. Anything else: stop and tell the PM.

**11.6 His dry run**, in his private window: <https://app.finance-nl.com/import>, his five files (his accounts, the
categories file, his transactions, his daily balance and his daily change files), the family budget (the page asks for no
place and no partner's file: his own place), **Import up to** 2026-08-31 (or the date 11.1 used), **Check (dry run)**,
several minutes (11.1's: 8 minutes). First the report's line (D-206): "Imported up to 2026-08-31. After it, neither
imported nor missing: 284 rows of 12762 of yours"; other numbers mean another file: stop. You should see 11.1's numbers: no errors; created 3881, updated 8332, unchanged
7819, missing 0, conflicts 0, skipped 79 (76 of them `SAME_ACCOUNT_NOOP`, D-192), not imported 187; his family records
7819 as imported before, 0 changed (11.2a's import already took his file's changes), his payment side attached to 7819; settlement rows 511:
465 by date and amount, 22 against several on the date, 15 within 7 days, 4 settlements matched by several of his
rows (D-198), 5 rows matched by their date as a whole (D-202), 0 ambiguous; conversions 2 of 2; rows without a
counterpart 0, the owner's settlements without his side 0; 187 benefit rows, 66 months, none differing; the
reconciliation **Passed** (2788 points, the family debt up to 2026-08-31). Errors or another number: stop, nothing is
committed.

**11.7 The owner's go.** Send the dry run's totals and the reconciliation's verdict to the PM; the owner says "go".

**11.8 Commit**, with the same files and date still on the page: **Commit import**, confirm. You should see **Imported**
with 11.6's numbers, and the reconciliation again **Passed**.

**11.9 The integrity check**, in the browser as the partner and then as the owner:
<https://app.finance-nl.com/api/reports/integrity> shows `[]` for each.

**11.10 The same import again**, as the partner: **Check (dry run)** with the same files and date. You should see **0
created, 0 updated**, unchanged 20032, no conflicts and no missing rows.

**11.11 The owner's dry run of his last export**, in the owner's own browser (D-173): his five files of the last export
he imported (11.2a's), the family budget and the partner's place (now with an account: the page takes no partner's
file), the same **Import up to**. The report's line (D-206): "Imported up to 2026-08-31. After it, neither imported nor
missing: 93 rows of 7068 of yours"; other numbers: stop. You should see **no errors, 0 created, 0 updated** (unchanged 6935, skipped 18, not
imported 50) and the reconciliation **Passed** (3210 points), the family debt compared up to the partner's cutoff
(D-175). Don't commit.

**11.12 A fresh backup with its restore test**, the block of 10.2. If something turns out wrong later, restore 11.2's dump
([Restore from a backup](#restore-from-a-backup)), which also loses everything written after it.

## 12. Monthly import, two participants

**What it is.** After D3c-run (step 11) each participant imports only his own Excel (D-175): since D4b one file each,
his transactions file with D-235's 32 columns (the owner's `Transactions.csv`, the partner's named after him), each in
his own browser session, each with the same later **Import up to**; the accounts, categories and daily files are no
input any more (D-228, D-232, D-233). Step 12 is that monthly import. It is a task of its own, never part of a deploy, with both participants present. The procedure (12.0 to
12.12) is the same every month; the numbers it expects are in [Step 12's figures](#step-12s-figures-2026-11-30),
valid for one export and one date only (D-212). The first run was September 2026: `export-2026-10-21`, **Import up to
2026-09-30**; the second October 2026, on 2026-11-05: `export-2026-11-05`, **Import up to 2026-10-31** (D-319). The
third, rehearsed by R-NOV on 2026-11-14 on `388c90a`: `export-2026-11-14`, **Import up to 2026-11-13** for both, mid-month
(D-750), both files from 2026-10-01, so October is imported again (D-751); the partner's file is the PM's rebuild of his
export (D-752); it ran on 2026-11-14 and matched the figures in every phase (D-766, "Deployed revisions"). The fourth,
November 2026 (the December monthly import), ran on 2026-12-02 on `b66115f`: `export-2026-12-02`, **Import up to
2026-11-30** for both ([its figures](#step-12s-figures-2026-11-30), "Deployed revisions"). The next run is rehearsed
first on production's code of that day; its figures replace these.

**The files (D-1444, a decision).** A monthly file holds only the new month: its "from" is the first day of that month.
The import compares only the file's own period, so the month before is not imported again (as D-751 did on 2026-11-14)
and its records are not reported as "No longer in the files" (rehearsal and production of 2026-12-02 showed 0 for both
members). A mid-month run, as D-750's, is the exception.

**The order is fixed (D-204, D-258): (1) the owner's import, (2) the partner's import.** Since D4b neither's check
depends on the other's records (D-255: another member's records move one's family debt and equity together by 0), so the
owner's closing dry run of before (D-175's waiting points) is gone (D-258). The partner's settlement rows are matched to
the owner's settlements (D-178), which exist only once the owner's import has committed them. **If the partner imports
first, his settlement rows of the new month are refused** ("no counterpart", D-178; October 2026: 6 rows), and with a
refused row his import saves nothing. Nothing is damaged, but nothing is imported either: stop, and wait for the owner's
go. The owner gives it in words, **"go for your import"**, only at 12.5, after his own import is committed and the
backup after it has passed its restore test. Until then the partner doesn't open the import page.

**Rules for the whole step.**

- **Not between 03:30 and 04:30 UTC** (D-125), when the host may reboot by itself. Start at a time when 12.1 to 12.10
  fit before 03:30 UTC; a stop for that hour is not a failure, and the next block waits for 04:30.
- **Production changes only through the imports and the backups**, with one named exception: a member's own deletion in
  the app under the next rule (D-1445). Every other block is read only. Server blocks start with `# On the server`,
  laptop blocks with `# On the laptop`; read-only blocks say so in their first comment.
- **A row deleted in Excel after it was imported (D-1445, a decision).** The import reports it under "No longer in the
  files" and deletes nothing, and the check against the file fails by exactly that row's amount, so the commit is refused
  (D4c, D-336; no override). The way out: the member who deleted the row deletes that record in the app themselves, after
  B2 and before their own dry run. This is the only write to production besides the imports and the backups. First
  applied on 2026-12-02, to the partner's Excel ID 12874.
- **No block needs editing.** Two values are typed, never pasted: the confirmation `E2E PROD` of the end-to-end suite
  (12.12), and a dump's name in a restore (12.13), which [Restore from a backup](#restore-from-a-backup) takes as it
  always has. No block here holds an answer to a question.
- Git on the laptop runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status --porcelain)"`,
  D-127). The laptop's free disk space is not a gate (D-120).
- **A dry run saves nothing.** A commit saves everything or nothing: any refused row (error) and nothing is saved. A
  failing check does **not** hold a commit back (D-271), which is why it is a STOP before every commit. Since D4b no
  check has an expected failure (D-255, D-258): the owner's and the partner's both pass, or it is a STOP; D-208's and
  D-209's expected lists are history.
- **A file refused as a whole** (422, before anything is written: another header than D-235's, or accounts and
  categories that don't fit together, D-229) is no data problem of production's: STOP and send the message to the PM.
- **Every phase has STOP conditions.** STOP means: no further block, no commit; send the page's report (or the block's
  output) to the PM; [12.13](#1213-where-to-go-back-to) says which backup, if any, is the way back.
- **Pasted, never told (D-222).** A checkpoint closes only with the page's text or the command's output pasted into the
  chat: the report's header, totals, groups and reconciliation, or the block's whole output. "As expected" in words closes
  none. On step 12's first run three presses of **Commit** went down as checks (D-218): only the import batches showed it.
- **The check decides with the totals.** A run whose check differs from the figures (a failing line or row, another
  count of points or rows) stops even when every total matches: so it was at 12.4 on 2026-10-24, where the totals were
  the rehearsed ones and a third line failed. The figures' amounts are the page's (D-213).
- **The report's sync groups (D-219, D-223; since D3e).** Below the totals the page lists, by Excel ID: **Changed in the
  app, the file unchanged** (left as they are; a personal entry's balance effect is explained in the reconciliation as
  APP_EDITED, with its amounts), **Re-planned** (written over: the current code maps them differently), **the hash stored
  again** (the ledger holds what the row maps to), **Can't be re-planned after the claim** (the owner's D-73 rows, never
  written), **rows the app made** (D-259: as the ledger holds them, or listed and never written), the personal
  categories merged into the family budget's, and above them the accounts and categories created and renamed (D-228,
  D-254). None of them stops a run by itself; **any difference from the figures' lists** (a row more or less in any
  group, another APP_EDITED amount, other merged codes, another rename) is a STOP: send the page's report to the PM.

**The local rehearsal (D-204, D-220), before any month.** A later **Import up to**, or any other export, is rehearsed
first on the laptop, never production, **from production's latest dump** (D-220), with the code production runs:

1. The daily pull brings the dump (`systemctl --user start finance-nl-backup-pull.service`, read only for the server:
   its key runs only `rrsync -ro`); take the newest `~/backups/finance-nl-server/finance/finance-*.dump`.
2. `scripts/rehearsal-db.sh <dump>` (D-214), with the dev Keycloak up (`../auth_server`, `docker compose up -d`): it
   restores the dump into `finance-tracker-rehearsal-db`, its data on tmpfs (127.0.0.1:5434, database `finance`, user
   `postgres`, password `rehearsal`), maps the two participants' subs onto the dev users `testuser` (the owner) and
   `testuser2` (the partner) and nothing else, checks that no column holds their subs any more, and prints the restore
   test's numbers, which must equal the dump's (its restore test, as 12.2 printed it). The participants are the active
   members with an account of the one family budget whose members with an account are an owner and one other; a demo
   family of another user doesn't count (REH-1, D-899). If the dump holds none or several such budgets it stops and
   names them by id and creation time, and `--family <id>` chooses one.
   The choice is tried by `deploy/tests/rehearsal-db-test.sh` (D-916; Docker and the pinned postgres image, a source
   database made for it, on the laptop only, not in CI's "Deploy scripts" job, which uses no containers): the real
   budget picked beside a demo household, two candidates refused with both named, `--family` with a candidate, with a
   non-candidate and with a bad value, and a dump with one budget. A restored dump has no planner statistics until it is
   analyzed, which production keeps through autovacuum: run `docker exec finance-tracker-rehearsal-db vacuumdb -U
   postgres -d finance --analyze-only` before timing anything on it (D-915).
3. Stop `./dev.sh`'s backend container first (`docker stop finance-tracker-backend-1`: it holds port 8081 and its own database), then the api of the deployed commit on the host against it (`SERVER_PORT=8081`, `FAMILY_LEDGERS_ENABLED=true`,
   `ECB_RATES_ENABLED=false`, `CBR_RATES_ENABLED=false` (from FX-1's code on, D-863), the `KEYCLOAK_*` of `.env`, `SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5434/finance`),
   and Vite (`npx vite` in `frontend/`); then 12.3 to 12.7 in the browser, signed in as `testuser` and `testuser2`, with
   both participants' transactions files, and the integrity check for both; the backups are the database's own (`pg_dump` in its
   container), the restore drill B2's over it.
4. `scripts/rehearsal-db.sh --remove` at the end.

Its figures replace [Step 12's figures](#step-12s-figures-2026-11-30) before step 12 runs. D3d-doc rehearsed
September 2026 from a replay (data/private/reports/D3d-doc.md); D3e from B3, production's dump after step 12, with D3e's
code ([D3e's rehearsal from B3](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#d3es-rehearsal-from-b3-september-again)).

**12.0 The gate (D-212, D-206)**, on the laptop, read only, before anything else: are both participants' transactions
files the rehearsed ones, and how many rows do they hold?

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker/data/private/export-2026-12-02 && python3 -I - <<'EOF'
import csv, datetime, glob, hashlib
expected = [
    ("the owner's transactions", "Transactions-nov26.csv", "8c636e77e0ca20778d891d038cb424128925cf51eebcd702a4972b10254340a1", 56, 56, 7153, "2026-11-01", "2026-11-27"),
    ("the partner's transactions", "*_nov26.csv", "20a440f5e6e226c399e77c2bb23097e3e4fc3dc9b365da949b4bdd1e3af1103a", 236, 236, 13095, "2026-11-01", "2026-11-30"),
]
def day(text):
    for form in ("%Y-%m-%d", "%d.%m.%Y", "%d.%m.%y", "%m/%d/%Y", "%b %d, %Y"):
        try:
            return datetime.datetime.strptime(text.strip(), form).date().isoformat()
        except ValueError:
            pass
    return "unread"
bad = 0
for role, pattern, digest, rows, ids, highest, first, last in expected:
    files = glob.glob(pattern)
    if len(files) != 1:
        print(f"{role}: {len(files)} files match, not 1: STOP"); bad += 1; continue
    data = open(files[0], "rb").read()
    same = hashlib.sha256(data).hexdigest() == digest
    with open(files[0], encoding="utf-8-sig", newline="") as f:
        table = [r for r in csv.reader(f, delimiter=";") if any(c.strip() for c in r)]
    head, body = [h.strip().upper() for h in table[0]], table[1:]
    id_at = head.index("ID")
    date_at = next(n for n, h in enumerate(head) if "DATE" in h)
    numbers = {int(r[id_at]) for r in body if r[id_at].strip().isdigit()}
    days = [day(r[date_at]) for r in body]
    found = (len(body), len(numbers), max(numbers, default=0), min(days, default="unread"), max(days, default="unread"))
    print(f"{role}: {'same' if same else 'DIFFERENT'}, rows {found[0]} (expected {rows}), "
          f"distinct numeric IDs {found[1]} (expected {ids}), highest ID {found[2]} (expected {highest}), "
          f"dated {found[3]} to {found[4]} (expected {first} to {last})")
    bad += 0 if same and found == (rows, ids, highest, first, last) else 1
print("GATE: export-2026-12-02 as checked" if bad == 0 else f"GATE: STOP, {bad} difference(s)")
EOF
```

You should see two lines, each with `same` and every value as expected (the owner: rows 56, distinct numeric IDs 56,
highest ID 7153, dated 2026-11-01 to 2026-11-27; the partner: 236, 236, 13095, 2026-11-01 to 2026-11-30), and last
`GATE: export-2026-12-02 as checked`. The partner's file is found by a pattern (its name carries theirs), never by name.
**STOP** on any `DIFFERENT`, any `STOP` or another value: these files are not the rehearsed ones, so none of the figures
below holds. Rehearse with them first (D-212) and replace the figures.

**12.1 The pre-flight**, on the server, read only, three blocks, each alone.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
git log -1 --format='Clone: %H %s'
cat /var/lib/finance-deploy/last-good
}
```

You should see `Now:` outside 03:30 to 04:30 UTC; `Scheduled shutdown: cat: …: No such file or directory`, or a
scheduled reboot (`USEC=… MODE=reboot`) more than 2 hours after `Now:` that leaves 12.1 to 12.12 clear of 03:30 UTC:
neither is a stop (D-764, D-131's window, as `deploy.sh run` reads it; on 2026-11-14 a reboot 12h 40m away). **STOP** on
a reboot 2 hours away or less, one whose time has passed, one that 12.12 wouldn't finish before 03:30 UTC, or a file
without `USEC`: start after the reboot has happened; the clone and `last-good` at the
commit [Production now](#production-now) names, in full, the code the month's figures were rehearsed on (D-220; for
the run of 2026-11-13, as of UX-17's deploy, `388c90a1a5aaafd80cd58754e22e787cb357d103`, D-753; since IMP-1's deploy
`0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0`, D-775; since UX-18's deploy `6296e69ff9c66c824fc15764fedc403fd1c1e2a6`,
D-811; since UX-19's deploy `d9cf51f69e9f81420485355a719f91ccd7c8f2f0`, D-840; for the run of 2026-12-02, as of HIST-3's
deploy, `b66115f1d88989a8c2beb44a46c700d18b909022`; since the HIST-4 deploy
`17d584fd6c97366ea875f1992328e98ac38bc75e`), `finish=passed`, except that after the HIST-4 deploy `last-good` was written
by `deploy.sh adopt` (D-1452): `source=adopt` and no `finish` line, which is expected.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify HIST-4
```

You should see `verify HIST-4 at …` and the numbers of the figures' **before** list. Until the next deploy it does not
end `OK`: it prints the one known difference described at 12.10, which alone is no stop (`verify HIST-3` for the run of
2026-12-02; before it `verify UX-19`, D-840, UX-18's, D-811, IMP-1's, D-775, and UX-17's). **STOP** on any other number:
either participant has written in the app since the rehearsed state, and the rehearsal's figures no longer hold (rehearse
again from production's current state).

The participants (D-205), by the family budget's members with an account, so that no email is typed or stored here:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT line FROM (SELECT 0 AS n, '' AS r, 'family budgets ' || count(*) AS line FROM app.ledger WHERE type = 'SHARED' UNION ALL SELECT 1, m.role, m.role || ' ' || m.status || ', users with this email ' || (SELECT count(*) FROM app.users o WHERE lower(o.email) = lower(u.email)) || ', personal entries ' || (SELECT count(*) FROM app.journal_entry e JOIN app.ledger_member p ON p.ledger_id = e.ledger_id AND p.ledger_type = 'PERSONAL' WHERE p.user_sub = m.user_sub) FROM app.ledger_member m LEFT JOIN app.users u ON u.keycloak_id = m.user_sub WHERE m.ledger_type = 'SHARED' AND m.user_sub IS NOT NULL) AS lines ORDER BY n, r DESC" </dev/null
```

You should see the figures' **participants before** lines: `family budgets 2`, then each member of a budget with `users
with this email 1` and their personal entries: the owner, the test account's owner and the partner. The second budget is
the demo household of the owner's own test account (`family_ledgers=2` since 2026-11-15), not an end-to-end run in
progress (D-1446, a decision). **STOP** on `users with this email` other than 1 (no users row, or two accounts with one
email), on any other count of family budgets (an end-to-end run in progress leaves one more: wait for its cleanup), or
on other entries.

**12.2 Backup B1, before the owner's import** (D-210), the block of 10.2:

```bash
# On the server
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null && ls -l /var/backups/pg/finance/ | tail -n 3
```

You should see the dump written, the restore test's table with every line `ok` and the figures' **B1** numbers, and
`PASS`. **Note the newest dump's name as B1** (`finance-<date>T<hhmm>Z.dump`, the time in UTC): the way back if the
owner's import goes wrong. A `MISMATCH`: run the block again (someone wrote between the dump and the test); twice:
STOP.

**12.3 The owner's dry run**, in the owner's own browser: a private window, signed in fresh as the owner (the header
shows his name on his menu's button, never `e2e-a` or `e2e-b`, D-173). Open Settings, then Import, from his name's menu
(<https://app.finance-nl.com/settings/import> since UX-7, D-438; `/import` leads there; on code before UX-7 the header's
Import, `/import`); choose his transactions
file of the export of 12.0 **by its whole path**: in the file picker press Ctrl+L and paste the path from `/home/` to
`export-<the date of 12.0>/Transactions.csv` (the picker opens the folder it opened last: on 2026-11-05 the owner's
first dry run took `export-2026-10-21`'s file, 7068 rows, 34 to create), and read "Your transactions file: N rows, …"
against the figures before going on. Then the family budget and the partner's place (the page takes no partner's
file: the place has an account); type the figures' **Import up to** date, 13 November 2026, in the format his field shows (D-304, D-750); click **Check (dry run)** and read the
report against the figures' **phase 1** block:

- before the check, as soon as the file is chosen, "Your transactions file: 75 rows, counted as the import counts
  them; highest ID …; last row dated …." (D-221, D-257, since D4b);
- the report's header, **"Check (dry run): nothing was saved"**, and the line under the totals, "Imported up to …. After
  it, neither imported nor missing: … of 75 of yours" (D-206);
- the totals: created, updated, unchanged, missing, conflicts, errors, skipped, not imported;
- the check against the file: its first line, "Passed: N month-end balances compared, from … to …, as movements since
  the day before the file's first row; R rows checked, 0 failing." (D-231, D-255, D-256);
- the sync groups, the categories merged and the accounts and categories renamed, against the figures' lists.

**STOP** (nothing is saved) on: any error (a refused row), any conflict or missing row, a count that differs, a file
count that differs, or a check that doesn't pass. Since D4b the owner's check has no expected failure: his shares of
the partner's records of the new month, which only the partner's import writes, move his family debt and equity
together by 0 (D-255, D-258); D-208's and D-209's lists are history.

**12.4 The owner's commit**, with the same file and date still on the page: **Commit import**, confirm. Since D4c
(D-336) the page refuses a commit that the check fails: after a dry run whose check doesn't pass, **Commit import** stays
off, with the line "The check against your file doesn’t pass, so nothing can be committed. Fix what it lists, in Excel
or in the app, export again and check again.", and the server itself refuses one ("Commit refused: nothing was saved:
the check against your file doesn’t pass (D-336)"); 12.3's STOP comes first anyway. The first commit on D4c's code also
stores the owner's sides of his family records (D-337): the sync groups' line "Your sides of your family records, as your
ledger holds them, stored for the first time: N", with the figures' N; the check again has no such line. You should see
the header **"Commit: the import was saved"** and **Imported** with 12.3's totals, the check **Passed**. Then **Check
(dry run)** once more, never **Commit** again (since D3e Commit stays off for files just committed): the header
"Check (dry run): nothing was saved", 0 created, 0 updated, no rename and no category merged, the check **Passed**. Then
<https://app.finance-nl.com/api/reports/integrity> in his window: `[]`. **STOP** on another total, a check that doesn't
pass, the check again creating or updating anything, or an integrity line; the way back is B1 (12.13).

**12.5 Backup B2, after the owner's import, before the partner's** (D-210): the block of 12.2.

```bash
# On the server
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null && ls -l /var/backups/pg/finance/ | tail -n 3
```

You should see `PASS` with the figures' **B2** numbers. **Note the newest dump's name as B2.** Then, and only then, **the
owner tells the partner "go for your import"**.

**12.6 The partner's dry run**, in his own private window, signed in fresh as the partner (the header shows his name):
Settings, then Import, from his name's menu (<https://app.finance-nl.com/settings/import> since UX-7, D-438; on code
before UX-7 `/import`), his transactions file (the page asks for no place and no partner's file: his own
place), the family budget, the same **Import up to**, 13 November 2026 typed in the format his field shows (D-304), **Check (dry run)**. Compare with the figures' **phase 2** block:
the lines "Your transactions file: 290 rows …" (D-221, D-257) and "… of 290 of yours" (D-206), the totals, the
table "Your family rows", and the check **Passed**. **STOP** on any error, conflict or missing row, a count that
differs, or a check that doesn't pass. Errors "no counterpart: no settlement of … matches it
(D-178)" mean the owner's import of the month isn't in: STOP and check 12.4 and 12.5.

**12.7 The partner's commit**, the same file and date: **Commit import**, confirm: **Imported** with 12.6's totals, the
check **Passed**. As in 12.4, the page refuses a commit that the check fails (D-336): **Commit import** stays off after
such a dry run, with its line, and 12.6's STOP comes first. Then **Check (dry run)** once more: 0 created, 0 updated. Then the integrity check in his
window and in the owner's: `[]` for both. **STOP** on any difference; the way back is B2 (12.13).

**12.8 (none since D4b).** The owner's final dry run of before waited for the partner's import (D-175); his check no
longer does (D-258), so step 12 goes on at 12.9. ([D4b's rehearsal](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#d4bs-rehearsal-from-d-251s-dump-september-again-one-file) ran it once more, as evidence: 0 created, 0 updated,
**Passed**.)

**12.9 Backup B3, after the partner's import** (D-210): the block of 12.2. You should see `PASS` with the figures' **B3**
numbers. **Note its name as B3.**

```bash
# On the server
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null && ls -l /var/backups/pg/finance/ | tail -n 3
```

**12.10 The numbers after**, on the server, read only, two blocks, each alone:

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify HIST-4
```

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT line FROM (SELECT 0 AS n, '' AS r, 'family budgets ' || count(*) AS line FROM app.ledger WHERE type = 'SHARED' UNION ALL SELECT 1, m.role, m.role || ' ' || m.status || ', users with this email ' || (SELECT count(*) FROM app.users o WHERE lower(o.email) = lower(u.email)) || ', personal entries ' || (SELECT count(*) FROM app.journal_entry e JOIN app.ledger_member p ON p.ledger_id = e.ledger_id AND p.ledger_type = 'PERSONAL' WHERE p.user_sub = m.user_sub) FROM app.ledger_member m LEFT JOIN app.users u ON u.keycloak_id = m.user_sub WHERE m.ledger_type = 'SHARED' AND m.user_sub IS NOT NULL) AS lines ORDER BY n, r DESC" </dev/null
```

You should see `verify HIST-4 at …` with the figures' **after** numbers, and the **participants after** lines. **STOP**
on any other number.

**The one known difference of `verify HIST-4` (D-1453).** Until the next deploy the server's clone stays at `17d584f`,
whose `HIST-4.expected` still expects Flyway 24. So `verify HIST-4` prints, at line `1c1`, expected
`flyway latest 24 book snapshots true` and got `flyway latest 26 import stamp versions to the importer true`, then
`PROBLEM: the stage's checks differ`. That alone is no stop; any other differing line or any other problem is.

**12.11 The end-to-end suite's checkout**, on the laptop: a clean detached checkout of `last-good`'s commit (D-765),
never `main`, which may be ahead of it by documents-only commits (on 2026-11-14 by two). The block names the commit of
the run's figures, the one 12.1's `last-good` names (for the run of 2026-11-13, `388c90a`; since IMP-1's deploy `0c1bfb6`, D-775; since UX-18's
deploy `6296e69`, D-811; since UX-19's deploy `d9cf51f`, D-840; for the run of 2026-12-02, `b66115f`; since the HIST-4
deploy `17d584f`); the rehearsal of each run
puts its own here with its figures.

```bash
# On the laptop
cd ~/dev/finance-tracker && test -z "$(git status --porcelain)" && git --no-pager branch --show-current && git checkout --detach 17d584fd6c97366ea875f1992328e98ac38bc75e && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see the branch you were on (note it: 12.12's last block goes back to it), then git's note that you are in
"detached HEAD" state, and last `17d584fd6c97366ea875f1992328e98ac38bc75e` with the subject
`docs: shrink the runbook, archive deployed stages' checklists and old history, D-1447–D-1449`, the commit 12.1's
`last-good` named, in full. Nothing after a line: the tree is dirty, STOP. Another commit: STOP.

**12.12 The end-to-end suite against production** (D-51), on the laptop, alone in its block, last. Read its banner (the
target https://app.finance-nl.com, `e2e-a (e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, the
commit and "clean tree"), then type `E2E PROD` after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to `=======================`. You should see `E2E_FAMILY:
on`, every spec passed but `new-family` (skipped by design, D-171), `cleanup passed` with both accounts' data deleted,
`Password search over the artifacts: 0 hits` and `Result: PASSED`. The suite works only in its own two accounts and
deletes their data at the end, so it changes nothing of the participants'. A failure: STOP and send the summary to the
PM; it is no reason to restore (12.13). Nothing is left to check by hand.

Then, after the summary, back to the branch 12.11 noted (D-765), on the laptop:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout - && git --no-pager branch --show-current && git status --porcelain
```

You should see the branch 12.11 printed, and nothing from `git status --porcelain`.

### 12.13 Where to go back to

Each restore is [Restore from a backup](#restore-from-a-backup), with the dump named by its noted name
(`dump=/var/backups/pg/finance/<B1, B2 or B3's name>`), and it also loses whatever else anyone wrote after that dump.
Restore only once the PM has read the STOP's output and said so; a dry run never needs a restore.

| Where it stopped | Restore | What it takes back |
| --- | --- | --- |
| 12.0 to 12.3, 12.6 (gate, pre-flight, dry runs) | nothing | nothing was written |
| 12.2, 12.5, 12.9 `MISMATCH` twice | nothing | the backup is taken again later; ask the PM |
| 12.4 (the owner's commit or its check again) | B1 | the owner's import of the new month |
| 12.7 (the partner's commit, its check again, an integrity line) | B2 | the partner's import; the owner's stays |
| 12.10 (the numbers after differ) | none until the PM has compared them; then B2, or B1 if the PM finds the owner's import at fault | the partner's import (B2), or both (B1) |
| 12.12 (the suite) | none | nothing of the participants' |
| later (something found wrong after step 12) | B3 is the state step 12 left | anything written since B3 |

After a restore, step 12 starts again at the phase after that dump: from B1 at 12.3, from B2 at 12.6 (the owner's go
stays given), with the same figures; a cause that the rehearsal didn't show means rehearsing again first.

### Step 12's figures: 2026-11-30

**The current figures**, for step 12's fourth run, on `b66115f1d88989a8c2beb44a46c700d18b909022` (HIST-3 parts 1 to 4,
Flyway V21, acceptance off). Valid only for `export-2026-12-02`'s two files (12.0's hashes) and **Import up to
2026-11-30** for both (D-212), on production as **before** below shows it. The run was on 2026-12-02.
These are `verify HIST-3`'s figures, from before the HIST-4 deploy: the next rehearsal replaces them with
`verify HIST-4`'s, which also print `snapshots`, `snapshot_ledgers`, `restore_runs` and `restore_items`.

**The files (D-1444).**

- The owner's `Transactions-nov26.csv`: 56 rows, IDs 7098 to 7153 contiguous, dated 2026-11-01 to 2026-11-27, highest ID
  7153.
- The partner's file: 236 rows, IDs 12856 to 13095 with gaps 12874 and 12883 to 12885, dated 2026-11-01 to 2026-11-30,
  highest ID 13095.
- Compared with `export-2026-11-14`: no ID missing, duplicated or renumbered; all 17 (owner) and 93 (partner) rows
  present in both exports are identical in every column; new rows: the owner 39 (7115 to 7153), the partner 143 (12953
  to 13095), all dated 2026-11-14 or later. The partner's 12874 (03.11) was in the old export and is absent from the new
  one (deleted in Excel). The owner's 7114 (14.11, not imported on 2026-11-14) is now in range.
- No row dated 2026-12-01 or later in either file. The owner's two app-edited rows (Excel IDs 211 and 2839) lie outside
  the files' period and appear in no group.

**Before** (`verify HIST-3`, 2026-12-02T15:25Z; the numbers of 2026-11-25 except `activity_events` 5 to 9):
`accounts=75`, `activity_events=9`, `categories=93`, `counterparties=1416`, `entries=43029`, `family_accounts=3`,
`family_import_cutoffs=2`, `family_invites=1`, `family_journal=12648`, `family_ledgers=2`, `family_links=36430`,
`family_members=4`, `family_members_active=4`, `family_members_former=0`, `family_members_left=0`,
`family_records=12635`, `family_shares=24000`, `history_pending=0`, `import_batches=12`, `imported_entries_deleted=0`,
`imported_family_sides=8784`, `notifications=0`, `outside_their_ledger=0`, `personal_ledgers=4`, `personal_members=4`,
`record_versions=20815`, `settings=4`, `users=4`.

**Participants before:** `family budgets 2`; the owner `ACTIVE`, personal entries 19027; the test account's owner
`ACTIVE`, 5; the partner `MEMBER ACTIVE`, 23997; users with this email 1 each.

**B1** (12.2's restore test, `finance-2026-12-02T1638Z.dump`): tables 26, migration 21, users 4, settings 4, ledgers 6,
members 8, accounts 75, categories 93, counterparties 1416, entries 43029, postings 86429, posted_amounts
72138552.8394, unbalanced 0, manual_rates 0, family_records 12635, family_shares 24000, family_links 36430,
family_journal 12648, family_invites 1, record_versions 20815, activity_events 9, notifications 0.

**Phase 1, the owner's import (12.3, 12.4):**

- The file line: "56 rows, highest ID 7153, last row dated 2026-11-27".
- Dry run: created 39, updated 0, unchanged 16, no longer in the files 0, conflicts 0, not imported 1 (7153, an income on
  FAMILY_DEBT that the partner's family rows carry, D-84), skipped 0, errors 0, warnings none, "0 rows of 56 of yours".
- By kind, created: family rows 17 expenses, 1 income, 7 refunds; personal rows 1 income, 5 transfers; settlements 8.
  Unchanged: family rows 6 expenses, 6 refunds; personal rows 3 transfers; settlements 1.
- Accounts 0 new, 0 renamed; categories 0; payees 0 new. No ID-gap line (the IDs are contiguous); every sync group
  empty.
- The check: Passed, 4 month-end balances from 2026-11-01 to 2026-11-27, 56 rows, 0 failing; CREDITOR_DEBT EUR 0.00,
  EQUITY+FAMILY_DEBT EUR -72.06, ING_DEBIT EUR -56.04, REVOLUT EUR -16.02, every Explained 0.00.
- The commit: 39 created, 0 updated. The check again: 0 created, 0 updated, unchanged 55, not imported 1, Passed.
  Integrity `[]`.

**B2** (12.5, `finance-2026-12-02T1642Z.dump`, 6297034 bytes): as B1 but entries 43125, postings 86621, posted_amounts
72145252.7994, family_records 12668, family_shares 24050, family_links 36520, family_journal 12681, record_versions
20854, activity_events 11, notifications 1.

**Phase 2, the partner's import (12.6, 12.7)**, after the partner deleted 12874 in the app (D-1445):

- The file line: "236 rows, highest ID 13095, last row dated Nov 30, 2026".
- Dry run: created 137, updated 5, unchanged 162, no longer in the files 0, conflicts 0, not imported 1 (a benefit row,
  D-179), skipped 0, errors 0, "0 rows of 236 of yours". Warnings 1: the file's two ID gaps, 12874 and 12883-12885
  (12883 to 12885 are October rows, outside the period).
- By kind, created: family rows 96 expenses, 2 incomes, 5 refunds; personal rows 1 currency exchange, 3 incomes, 30
  transfers. Updated: settlements 5. Unchanged: family rows 61 expenses, 69 payment sides, 8 refunds; personal rows 1
  income, 22 transfers; settlements 1.
- "Payees and people: 1 new"; accounts and categories 0.
- "Your family rows": records as imported before 69, changed 0, new 103, payment side attached 103; settlements matched:
  same date and amount 2, several on the date 3, every other way 0; conversions 0 of 0; rows without a counterpart 0;
  the other member's settlements without your side 0; benefit rows checked 1.
- "Benefit months: 1 compared, none differs" (the 67 warnings of 2026-11-14 are gone: the file starts in the month).
- The check: Passed, 7 month-end balances from 2026-11-01 to 2026-11-30, 236 rows, 0 failing; CREDITOR_DEBT EUR -37.60,
  EQUITY+FAMILY_DEBT EUR 65.01, EQUITY+FAMILY_DEBT RUB -2193.48, GEMEENTE_R_FUND EUR 101.39, ING_DEBIT_CARD EUR 900.02,
  ING_DEPOSIT EUR -1024.00, TINKOFF_DEPOSIT RUB 2306.52, every Explained 0.00.
- The commit: 137 created, 5 updated. The check again: 0 created, 0 updated, unchanged 407 (304 plus the 103 payment
  sides attached by the commit), not imported 1, Passed. Integrity `[]` in both windows.

**B3** (12.9, `finance-2026-12-02T1647Z.dump`, 6338607 bytes): as B1 but counterparties 1417, entries 43464, postings
87301, posted_amounts 72188805.7594, family_records 12771, family_shares 24256, family_links 36825, family_journal
12785, record_versions 20993, activity_events 14, notifications 3.

**After** (`verify HIST-3` OK, 2026-12-02T16:49Z): as **before** but `activity_events=14`, `counterparties=1417`,
`entries=43464`, `family_journal=12785`, `family_links=36825`, `family_records=12771`, `family_shares=24256`,
`import_batches=14`, `imported_family_sides=8928`, `notifications=3`, `record_versions=20993`. **Participants after:**
personal entries: the owner 19192, the test account's owner 5, the partner 24267. `imported_entries_deleted` stays 0
after the deletion of 12874 (a family record, no tombstone). Notifications by kind (the rehearsal): FAMILY_IMPORTED 2,
FAMILY_CHANGES 1 (informational; acceptance is off).

**The end-to-end suite** (12.12, `b66115f`, clean tree, 2026-12-02T16:53:31Z to 16:58:32Z, `E2E_FAMILY` on): PASSED;
`new-family`, `apex` and `new-account` skipped; cleanup passed for both accounts; password search 0 hits.

**The rehearsal** (before the run): `finance-2026-12-02T0236Z.dump` restored by `scripts/rehearsal-db.sh` into a scratch
worktree's database, the api and Vite from a worktree at `b66115f`. The restore's numbers equal `verify`'s (users 4,
ledgers 6, members 8, accounts 75, categories 93, counterparties 1416, entries 43029, postings 86429, family_records
12635, family_shares 24000, family_links 36430, family_journal 12648, family_invites 1). Both members' rehearsed reports
equal production's above in every total and balance. The one difference is the partner's first dry run, before the
deletion of 12874, the source of D-1445: check Failed, CREDITOR_DEBT EUR file -37.60 against app -34.11,
EQUITY+FAMILY_DEBT EUR 65.01 against 61.52, both by 3.49 (12874: 03.11, 3.49 EUR, a family row, deleted deliberately).
After the deletion: Passed, 0 in "No longer in the files".

Earlier figures and rehearsals: [the archive](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md) (D-1448).

## Deployed revisions

What runs on the server, newest first. The server's clone may be newer when only documentation
changed since: `git -C /opt/finance-tracker log -1 --oneline` on the server. Since OPS-1, `deploy/deploy.sh finish`
prints a row's text (no pipe character in it).

| Date | Commit the images were built from | What |
| --- | --- | --- |
| 2026-12-08 | `11727e26af996c0d48ffaefa547b503193e229a8` (feat(history-ui): record history, version restore and deleted records (SNAP-UI-2, D-1531–D-1536)), the stage SNAP-UI-2 | SNAP-UI-2, one deploy over `c9a2610` to `11727e2`, **no migrations** (Flyway stays V27), the switch on, acceptance on. Recorded by UX-18a's first commit (D-1540). `deploy.sh run`: the numbers the same before and after; HIST-5's checks as expected. Step 3, `e2e:prod`: Result: PASSED, apex 3/3 passed (the first time since 2026-11-18). `deploy.sh finish`: Done. Image digests, run folder, dumps and times of the steps: not recorded here. |
| 2026-12-08 | `c9a2610e47fee8b5aaeb575d25607ee861e7f603` (test(history): random-run expectations after D-1499 = B; tasks run CI's Maven command (CI-FIX-1, D-1525–D-1526)); the images not changed | **Not a deploy: ACC-ON.** `deploy/deploy.sh acceptance on` at 2026-12-08T09:23:21Z, after HIST-5's deploy and its `finish` (D-1527). Its pre-check: `acceptance members=0 links=0 pending=0`. The api logged `Family acceptance: on`. `verify HIST-5` at 13:13Z: OK. The way back is `deploy/deploy.sh acceptance off`, which needs pending 0. |
| 2026-12-08 | `c9a2610e47fee8b5aaeb575d25607ee861e7f603` (test(history): random-run expectations after D-1499 = B; tasks run CI's Maven command (CI-FIX-1, D-1525–D-1526)), the stage HIST-5 | HIST-5, one deploy over `17d584f` to `c9a2610`, **Flyway V27**, the switch on, acceptance **off** during the deploy (D-1527). Recorded by OPS-DOC-1 from `finish`'s final summary. `deploy.sh run`: the numbers the same before and after; the stage's checks (HIST-5, 141 lines) as expected; the before and after dumps, each restore test PASS. Image digests, run folder and times of the steps: not recorded here. Step 3, `e2e:prod`: Result: PASSED; apex skipped (no `E2E_APEX_LIVE=1`, D-1528); other skipped specs not recorded here. **`finish` ran twice.** The first ended `finish-failed` on the family numbers: the owner had created a family budget on his test account during the deploy window. It was deleted, and the second `finish` passed (browser checks and smoke test yes); `last-good` names `c9a2610` by `finish`. |
| 2026-12-02 | `17d584fd6c97366ea875f1992328e98ac38bc75e` (docs: shrink the runbook, archive deployed stages' checklists and old history, D-1447–D-1449), the batch HIST-4; both images new | HIST-4, one deploy over `b66115f1d88989a8c2beb44a46c700d18b909022`: the 21 commits `b9c581c` to `17d584f`, **five migrations, V22 to V26** (D-1450), the switch on, acceptance **off** (`FAMILY_ACCEPTANCE_ENABLED` absent). Recorded by the next batch's first commit from the owner's pasted output. **Pre-flight** (19:15Z): no scheduled shutdown, no reboot required, Docker 29.10.0, `last-good` `b66115f`. CI #212 on `17d584f`: 5 check runs, all success. Read-only pre-checks: entries without kind 0, of them without a version 0; versions V26 attributes to the importer 0, records not drifted yet 136 (ledger 229). **`deploy.sh run`**, run folder `/var/lib/finance-deploy/runs/2026-12-02T192103Z-17d584f`. Steps 1.1 to 3.7 passed: pages 5 of 5, build cache pruned 243MB. Flyway applied them in one start, 19:23:36Z to 19:23:37Z: `Successfully applied 5 migrations to schema "app", now at version v26 (execution time 00:00.076s)`; api `Started FinanceTrackerApplication in 8.596 seconds` at 19:23:40Z; `Family ledgers (D-25): on`; `Family acceptance: off`. Steps 4.1 and 4.2 passed. **Step 4.3 stopped the run** ("the numbers differ from preflight's"): `record_versions` 20993 to 21129 (+136), the versions the history baseline job writes at the new image's first start for the 136 family records an import created without a history version (D-1412). No other number changed apart from four new keys at 0 (`snapshots`, `snapshot_ledgers`, `restore_runs`, `restore_items`). The read-only count afterwards: 0 and 0. Judged harmless, no rollback (D-1451). Steps 4.4, 4.5, 4.6 and the summary were not reached by the script; `finish` was not run (D-1452). **By hand:** `verify HIST-4` (19:26:31Z) printed one difference, line `1c1` (expected Flyway 24, got `26 import stamp versions to the importer true`), every other line of the stage's checks matching (D-1453). Dumps, restore tests PASS: before (B1) `finance-2026-12-02T1921Z.dump`, 6338623 bytes, SHA-256 `c85c9cffd96a3563ea0f07856e1de75888f16a9bfc040f0835b1ae383c1924f8`, preserved in the run folder, migration 21, tables 26; after `finance-2026-12-02T1928Z.dump`, 6359861 bytes, SHA-256 not recorded, migration 26, tables 30, `record_versions` 21129, entries 43464, `family_records` 12771, notifications 3. `e2e:prod` 19:29:36Z to 19:35:06Z from `17d584f`, clean tree, `E2E_FAMILY` on: PASSED; skipped `new-family`, `apex`, `new-account`, `acceptance`; cleanup passed for both accounts; password search 0 hits; artifacts `prod-20261202T192936Z`. **`deploy.sh adopt`**, run folder `/var/lib/finance-deploy/runs/2026-12-02T193646Z-adopt-17d584f`: `17d584f` recorded as the last good deploy at 2026-12-02T19:37:19Z (before it `b66115f`, the last run `failed`). Images: api `sha256:c8a7f9e19b159dc756fa0cff9763a065da857c92de36eb2bdce3e25192eb0707` (content `sha256:32c24458bfebc1f39703053bb36905550392c9a8599d6db1c0ae75b319ab2c09`), web `sha256:d9ac1b816171e66ec808d4b417b0fc6355eb8e9f94a4178c7b13085097485748` (content `sha256:ce379a5a3b2a17c71f44558e4a300d95b2050470b36a41b9c6cfcc9eabc17bd5`). |
| 2026-12-02 | `b66115f1d88989a8c2beb44a46c700d18b909022`; the database: November 2026 imported by both participants | **Not a deploy: step 12's fourth run on b66115f**, [step 12](#12-monthly-import-two-participants), `export-2026-12-02`, **Import up to 2026-11-30** for both, by [its figures](#step-12s-figures-2026-11-30). The owner: 39 created, 0 updated, check Passed. The partner, after deleting their record of Excel ID 12874 in the app (D-1445): 137 created, 5 updated, check Passed. Integrity `[]`. `verify HIST-3` OK before (15:25Z) and after (16:49Z): entries 43029 to 43464, family_records 12635 to 12771. Dumps, all restore tests PASS: B1 `finance-2026-12-02T1638Z.dump` (6283724 bytes), B2 `finance-2026-12-02T1642Z.dump` (6297034 bytes), B3 `finance-2026-12-02T1647Z.dump` (6338607 bytes). e2e:prod 16:53:31Z to 16:58:32Z from b66115f, clean tree, `E2E_FAMILY` on: PASSED; new-family, apex and new-account skipped; cleanup passed for both accounts; password search 0 hits. D-1412 (family records created by the import have an import reference without a history version) was accepted for this run, not worked around; V26 repairs it at the HIST-4 deploy. The HIST-4 batch deploys after this import (the deploy freeze ends with it). |
| 2026-11-25 | `b66115f1d88989a8c2beb44a46c700d18b909022` (test: keep the shared test database under its connection limit in any class order), the batch HIST-3 parts 1 to 4: 4d3067e (docs), c99e972 (V21 counters and the acceptance switch), 5eab7d9 (deferred family posting and the author rule), 2dba22b (the Accept action, the pending summary, the integrity report), 14e6f3e (the acceptance switch, the stage checks, the reconcile, D-1173's dry run note); stage HIST-3; **migration V21 (family record counters)**; dark: acceptance **off**, no UI. Not deployed: 14e6f3e itself. CI run 195 failed on 2026-11-24 with "too many clients already" (seed 195), so the deploy refused at its step 1.5; b66115f (D-1182: max_connections 300 for the shared test database) turned CI green (run 196) and was deployed instead. Deploy 2026-11-25 06:46Z to 06:50Z by run folder `2026-11-25T064628Z-b66115f`; the server had rebooted at 04:00Z before it. Before: dump `finance-2026-11-25T0646Z.dump` 6279550 bytes, SHA-256 `bc71ca7a652c021a8fa6fc192c093cd09e114eae893debe9c1a73096bc8b419c`, restore PASS, migration 20. After: dump `finance-2026-11-25T0650Z.dump` 6282538 bytes, SHA-256 `add272adbeb31f808e43e8751177aa8939972e0e27ed7a82a9b49ddbf6283a62`, restore PASS, migration 21. Flyway V21 applied in 79 ms; api started in 7.991 s; "Family ledgers (D-25): on"; "Family acceptance: off". Numbers the same before and after: `family_records=12635`, `family_links=36430`, `record_versions=20815`, `family_journal=12648`, `family_shares=24000`. HIST-3 stage checks as expected (68 lines). e2e:prod 2026-11-25T06:53Z to 06:58Z PASSED (e2e-a and e2e-b deleted, password search 0 hits; new-family, new-account and apex skipped). Finish passed at 07:00:38Z and 07:00:40Z, pages 5 of 5, family numbers as before. Images: api `sha256:74c245018b3c9e7f145d6911e621e24fa3d97202b0ef0b1ce0740ac2923af2be`, web `sha256:bbcc6d21f81dadebf2f461114f0466744a4551ea5b54d573bfd12b445be67653`. No manual browser checks: D-1183. Recorded by the HIST-3 part 5 commits (D-1183, D-1182). |
| 2026-11-23 | `d1c3c1f944e0016795226f901adf14f13443ac28` (feat(accounts): base currency first in the new account form; privacy draft matches privacy.html) | HIST-2 deployed as part of the batch's deploy: the commits from `412b76d` to `d1c3c1f` (accounts: create an account from the Accounts page; owner decisions D-1149, D-1150; the base currency first in the new account form). No migration (Flyway stays at V20). The stage name HIST-2 is reused for the batch's deploy (D-1152). Production run PASSED, with the account spec skipped in production (D-1149) and the new-family check skipped by design. `deploy.sh finish` first failed on the family numbers, because a demo budget was loaded in the owner's test account; the owner then recorded the state with `deploy.sh adopt` and `verify HIST-2` passed. CI on Ubuntu 26.04 run 44 success. |
| 2026-11-23 | `412b76dcaad96b764e9326f3e6c058abb34119bc` (feat: privacy text, deploy checks and the e2e spec for HIST-2 (HIST-2 part 2, step 4)) | HIST-2 (parts 1 and 2: the notification table, V20, the History panel, the Activity page, the badge and list, the privacy text; D-1077 to D-1145), **migration V20 (`notification`)**. Run folder `2026-11-23T114741Z-412b76d`; status deployed; finish done; verify HIST-2 OK; training rollback to `2ba4902` answered "no", nothing changed. Superseded as last good by `d1c3c1f` (the row above), recorded by `adopt` and `verify HIST-2` OK on 2026-11-23. |
| 2026-11-18 | `2ba4902bd4b7347dfbc4e271cea0341c199dc46c` (HIST-1's fourth commit: record versions and the activity log, V19, the backstop, the baseline job, erasure, the restore test's two new counts, ANALYZE after the demo load, D-989 to D-1071), M; both images new | HIST-1, one stage, **one migration (V19)**, the switch on, by ["HIST-1's deploy checklist with the suite"](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#hist-1s-deploy-checklist-with-the-suite), recorded by the maintenance package's first commit (D-1072 onwards) from the owner's outputs as the PM read them, **Commits** over `d44df66`: `f8349ac` (docs), `5c06b3a` (V19, CI #179), `8630df4` (CI #180), `2ba4902` (M, CI #181), every CI run 5 jobs success; one migration, V19 (Flyway V18 to V19). **Pre-flight** (20:52Z): `last-good` `d44df66` (`finish=passed` 12:05:13Z), postgres 17.12 healthy, entries 43,030, family records 12,635, 6 ledgers, disk 45%, 20 GB free. **`deploy.sh run 2ba4902 HIST-1`**, run folder `2026-11-18T205317Z-2ba4902`, started 20:53:17Z; before-dump `finance-2026-11-18T2053Z.dump` (4,851,727 bytes, SHA-256 `387ffcc4f725e2f6bcc08ceceb23ed06b09e02cb2995b8ea738edfbf7032762f`), restore test PASS (19 lines, 22 tables); `d44df66`'s images kept as `:d44df667…` and `:previous`, `132670e`'s tags removed. Built images: api content `sha256:88560e5c6967129e4018426b33cf77bb46d7162c652c048eaeca3837efb7d18e` (list `sha256:c1c997e4825ed315d26df37be10291a69b9eab35ffefa354a43d7992ee63f130`), web content `sha256:8495790a7c7540fb703ecafa6e29962f440c6b3c6eb9955469b55fc6adbde255` (list `sha256:30335a5a93fe1fb6dda77a49ba878626aefe1490ea10012e2b48d49fd7b00431`); pages 5 of 5, cache pruned 127.5 MB. Step 4.1: Flyway applied 1 migration, now at v19, 20:54:17Z; api started 20:54:19Z (7.984 s); 4.3 the 24 numbers unchanged; 4.4 `HIST-1.expected` as expected (pending marks left 0). **The baseline job** ran 20:54:19Z to 20:54:36Z: 6 ledgers, **20,815 baseline versions**, 0 reconciled, 0 deleted records, 0 failed chunks, **16,837 ms**. **`run` ended `failed` at step 4.6, and nothing was wrong with the database:** the dump `finance-2026-11-18T2054Z.dump` (5,667,447 bytes, written 20:54:30Z, SHA-256 `011b0bb089c414f0b59cd205a417bef6b734260d8e6de45346b660a56b2aed93`) was taken 6 s before the baseline ended, so the restore test's `record_versions` read 20,815 in production and 11,992 restored, every other line ok; the run was recorded `failed` and `finish` refused ("is failed, not deployed"). Repeated by hand after the baseline's line: dump `finance-2026-11-18T2057Z.dump` (6,272,385 bytes, 20:57:26Z), restore test PASS with all 21 lines (tables 25, migration 19, `record_versions` 20,815 = 20,815, `activity_events` 0). Step A3: unversioned entries, accounts, categories, counterparties and family records all 0; versions 20,815, events 0, pending 0. **The suite** `e2e:prod` 21:04:31Z to 21:09:33Z from `2ba4902` (clean tree): 22 passed, 1 skipped (`new-family`), apex 3 passed, cleanup passed for e2e-a and e2e-b, 0 password hits, PASSED; after it pending marks 0, versions 20,815, events 2, both SIGN_OUT (the two accounts signing out after delete-all; the behaviour changed in `44a6f2b`, so this was the last time). **No `finish`: `deploy.sh adopt`**, run folder `2026-11-18T211419Z-adopt-2ba4902`, at 21:14:33Z, `last-good` `2ba4902` with api image `sha256:c1c997e4…` and web image `sha256:30335a5a…` (the finish answers were not recorded; the suite was the browser checks and the smoke test); `verify HIST-1` OK at 21:15:31Z. Flyway now at V19. **The baseline job** (`History baseline`, written to the api's log) wrote **20,815 versions in 16,837 ms** after the api started. **`run` ended `failed` at step 4.6, and nothing was wrong with the database:** the postflight dump raced the baseline job, so the restore test's `record_versions` check read 20,815 in production and 11,992 in the dump (the dump had been taken while the job was still writing) and the test did not PASS; `run` stops there, writes the run's status `failed` and prints the rollback command. `deploy.sh finish` refuses a `failed` run, so the way out was **`deploy/deploy.sh adopt`**, which recorded the running revision `2ba4902` as the last good deploy (`last-good` set via `adopt`), and then `deploy/deploy.sh verify HIST-1`, which printed **OK**. **The lesson (D-1073):** after a failed run, `adopt` comes first and `verify` second, because `verify` compares the running images with `last-good` and, before `adopt`, `last-good` still names the previous deploy. Since D-1073 step 4.6's restore test is tried twice: a first FAIL is followed, after `DEPLOY_RESTORE_RETRY_WAIT` seconds (90), by a fresh dump and one more attempt, so this race alone no longer fails a run. **CI:** "CI on Ubuntu 26.04" #43 (`workflow_dispatch` on `main`, `2ba4902`), success (Deploy scripts, Frontend, Backend, Web image). **The rollback drill**, 2026-11-19T05:22:23Z, run folder `2026-11-19T052223Z-rollback-d44df66`: target `d44df66` (status good) with images api `sha256:12dafa36…` and web `sha256:d8dff9aa…`; "Flyway's latest row: 19 … the target's highest migration: V18", no refusal for V19; answered `no`: "REFUSED at 5. Confirmation: not confirmed. Nothing changed." **The end-to-end flake before the deploy** (HIST-1's fourth commit, D-1069 to D-1071): `d44df66` failed 0 of 4 runs of `e2e:local` and `8630df4` 4 of 6; the cause was the freshly loaded demo's unanalyzed tables (the Entries monthly chart's statement planned nested loops, statements of 99 to 132 s, no connection pool wait), the fix `ANALYZE` after the demo load, and three runs after it passed (3 of 3). **Sign-in events:** the end-to-end suite's sign-ins are erased by its "Delete all my data" (the accounts' events go with their data); a SIGN_OUT written for the same session after that erasure (the cleanup signs out after deleting) is not erased by it, which is why two SIGN_OUT events remain after the suite: they come from after the cleanup. D-1072 and the maintenance package's fourth commit stop the app writing an event for the end of a session whose user has just deleted all their data, so after it none remains; the note above is true of `2ba4902` and, once that commit is deployed, no such events remain. |
| 2026-11-18 | `d44df66` (WEB-1: the author's link in the footers, the landing page on finance-nl.com, the sign-in hint, D-979 to D-988), M, on PERF-1's `12d51d2` (the Entries summary's planner workaround only where needed, D-969 to D-978); api content `sha256:c879669949844240b65b1456da04c052aff1e1b52ce33f6db9a7cd7447e8aa48`, web content `sha256:0f256f8e27236b2682521dd9cba1fb66081ac9841e567c57f3d3869f3a850f10` | PERF-1 and WEB-1, one deploy (D-879), **no migration** (Flyway V18), the switch on, by ["PERF-1 and WEB-1's deploy checklist with the suite"](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#perf-1-and-web-1s-deploy-checklist-with-the-suite), recorded by HIST-1's first commit from the owner's outputs as the PM read them. Commits over `4445627`: `12d51d2` (CI #177, attempt 2, success) and `d44df66` (CI #178, success, 5 jobs). **Part A:** `deploy.sh run d44df66 WEB-1`, run folder `2026-11-18T112449Z-d44df66`, started 11:24:49Z; before dump `finance-2026-11-18T1124Z.dump` (4851547 bytes, SHA-256 `04ea945ec8907beb181405fc9150bf34a51a12e2ebac9ccd96eaaa3c97ed1d4c`), after dump `finance-2026-11-18T1126Z.dump` (4851543 bytes, SHA-256 `d08c64ba52e48a9140d2dceffc833d95e059c05c09830833a175e32abf68969b`), both restore tests PASS, the 24 numbers equal before and after. **DNS** (the owner, Squarespace, about 10:34Z): the "Squarespace Defaults" preset deleted (four A records on `@`, the CNAME `www`, the HTTPS record); A `@` and A `www` to 2.28.108.199 and CAA `@` for letsencrypt.org and sectigo.com added; mail, app, auth and `_domainconnect` untouched; TTL 4 hours. **Part B:** `caddy-site install` of `deploy/finance-apex.caddy` at about 11:28Z; the Let's Encrypt certificate for finance-nl.com valid to 2027-02-16; step B3's outside checks as expected. **The suite:** the runs at 11:33Z and 11:39Z failed only in `apex` (3 tests) because the owner's router still cached the old Squarespace records; the third run (11:49:40Z to 11:54:21Z, the laptop on 1.1.1.1 and 8.8.8.8): 22 passed, 1 skipped (`new-family`), 0 password hits, PASSED. The hand check of `ft_session` across app. and the apex passed. `finish` 12:05:11Z, `last-good` `d44df66` 12:05:13Z, `verify WEB-1` OK 12:05:24Z. "CI on Ubuntu 26.04" #42 success. After it: UptimeRobot's third monitor, https://finance-nl.com/ (app, auth, apex). Production's timing of the All-time summary: 597 ms in total, 576 ms on the server (902 ms on 2026-11-16). For later checklists: after a DNS change, check the laptop's own resolver (`resolvectl dns wlp4s0`) before `e2e:prod`; `nmcli device reapply wlp4s0` restores it. |
| 2026-11-17 | `87b758d` (C, db-image reads the real postgres version formats, OPS-6's part A recorded, D-959 to D-968, OPS-6b's checklist) and `4445627` (B', the app database's pin: postgres:17.12 by digest); neither image recreated, the database container recreated on `postgres:17.12` | OPS-6b (D-959 to D-968), recorded by HIST-1's first commit from the owner's outputs as the PM read them. **Part A:** `deploy.sh run 87b758d OPS-6b`, run 2026-11-17 about 21:51Z, `finish` 21:59:58Z. **Part B:** `deploy.sh db-image 4445627`, 22:00:37Z, the database's downtime 0.822 s, `finish` 22:21:55Z. **Part C:** the old images removed after a read-only listing (D-948, D-966). "CI on Ubuntu 26.04" #41 success. Also: the end-to-end race in `07-dashboard.spec.ts` line 806 (D-959); two fixes of the checklist's text (the login page check needs PKCE, `code_challenge`, since the client requires it; step A0's wrong count of commits). |
| 2026-11-17 | `d6f6f3664694ba6dbe7b1ad0dacafd8e480c85b2` (deploy.sh db-image, run's guard for an applied postgres pin, the index query, OPS-6's checklist, D-945 to D-958 (OPS-6)), A; neither image recreated, the database container still `postgres:17.11@sha256:d74eeac9…` | OPS-6 part A, recorded by OPS-6b's commit C from the owner's outputs as the PM read them. **Step 0** (laptop, about 16:25Z): `HEAD` = `origin/main` = `618ba4d` (B), commits `7e385e4`, `d6f6f36`, `618ba4d`. **CI:** the three commits were pushed together, so CI ran only on B (#171 push, success) and A had 0 runs (D-960: the branch `ops-6-a` at A, CI dispatched on it, #172 `workflow_dispatch` `d6f6f36` success at 18:28Z; the branch stays on GitHub until OPS-6b's last step). **Pre-flight 18:43:11Z:** no shutdown, no reboot required, Docker 29.10.0 (containerd), clone `132670e` clean, `last-good` `132670e` (`finish` passed 11:37:56Z), postgres created from `postgres:17.11@sha256:d74eeac9…`, healthy, started 2026-11-16T16:32:47Z, `PostgreSQL 17.11 (Debian 17.11-1.pgdg13+2)`, the index query nothing (exit 0), `/` 19G free. **Images on the host (for part C):** postgres `<none>` `dd2bf3ce` (16.16, the auth stack's), postgres `<none>` `d74eeac9` (17.11, kept: the way back), `postgres:16` `a3b7f434`, `quay.io/keycloak/keycloak` `<none>` `c68e286c` (26.8.2, the auth stack's), `keycloak:26.7` `82a77884`, caddy `<none>` `4e2425f6` (2.11.9, the auth stack's), `caddy:2` `14a9c00d`, `hello-world:latest` `5e230903`; **there is no `postgres:16.15` and no `caddy:2.11.4`** (OPS-6's C2 and C3 named them wrongly); 16 images, 4.321GB, 1.608GB reclaimable. **First A1 at 18:44:27Z:** REFUSED at 1.3, `d6f6f36 is not origin/main (618ba4d)` (`run` deploys only origin/main, D-961, PM): main was moved back to A with `git push --force-with-lease=main:618ba4d origin d6f6f36:main`, CI #173 push `main` `d6f6f36` success. **A1 at 19:09:55Z**, run folder `2026-11-17T190955Z-d6f6f36`: commits `7e385e4` and `d6f6f36`, no migration, 9 files under `deploy/`, `finance.caddy and the postgres service unchanged`, CI 10 check runs success, the 24 numbers OPS-4's baseline, before-dump `finance-2026-11-17T1910Z.dump` (4851395 bytes, SHA-256 `3f50605eab9a3be13de49431f1c5443488647bd041d4ce8a562caca7cbb7b0ef`) PASS and preserved; `132670e`'s images kept as `:132670e…` and `:previous`, `d9cf51f`'s tags removed; api and web built from cache with the same content and neither recreated; pages 5/5; step 3.7 pruned 127.4MB; Flyway V18 up to date; D-25 on; the same numbers; `OPS-6.expected` 18 lines; after-dump `finance-2026-11-17T1911Z.dump` (4851395 bytes, SHA-256 `d95edd62f9a133f83596ff77717244a8658827b0f166a36dd1e0e4dbd770ea29`) PASS. B was pushed back to main (fast-forward `d6f6f36..618ba4d`) at about 19:12Z, CI #174 success. **A2** `e2e:prod` 19:12:55Z to 19:17:47Z from `d6f6f36` (clean tree, `E2E_FAMILY=on`): 19 passed, `new-family` skipped, cleanup passed, 0 password hits, PASSED. **A3** `finish`: answers 19:18:31Z and 19:18:32Z, family numbers as before; `last-good` `d6f6f36` at 19:18:33Z. **A4** `verify OPS-6` at 19:18:40Z OK (`postgres:17.11`, `PostgreSQL 17.11`, same as the last run). **Part B was REFUSED** at B1, 19:20:50Z, run folder `2026-11-17T192050Z-618ba4d-db-image`: 1.2 and 1.3 as expected (only the postgres image line; the old image on the host), 1.4 CI waited about 4 minutes then 10 check runs success, 1.5 pulled `postgres:17.12@sha256:0d938e97…` and `postgres --version` printed `postgres (PostgreSQL) 17.12 (Debian 17.12-1.pgdg13+1)`, which `db-image`'s check for `PostgreSQL 17.12 ` refused (D-963); nothing changed, the 17.12 image stays on the host, unused. |
| 2026-11-17 | `132670ec0a9241955f9f5e05c9a37b3d0b479adc` (ops: build cache bound, prune-cache, verify's comparison, OPS-5's checklist, D-938 to D-944 (OPS-5)), M; the api rebuilt and recreated, the web the running content and not recreated; auth_server `b809f9d09e7f340ff34782db4488008adfebc786` (Postgres 16.16, Caddy 2.11.9) | OPS-5 (D-936 to D-944), recorded by OPS-6's first commit from the owner's outputs as the PM read them. **Gate:** `pg-restore-test finance` on the fresh dump `finance-2026-11-17T0759Z.dump` (4851204 bytes, 07:59:01Z) PASS, all 19 lines ok (entries 43029, postings 86429, posted_amounts 72138552.8394); it also closes OPS-4's pending re-run. **Part A, the auth window (08:54Z to 10:03Z, outside the proposed 13:00Z to 15:00Z and outside every forbidden window).** A0: finance `HEAD` = `origin/main` = `132670e`, clean, and four commits since `7fae522` (`0ed597e`, `5edec79`, `54c9a3e`, `132670e`; the checklist said three, a miscount in its prose, now printed by `git` in the template); auth `HEAD` = `origin/main` = `b809f9d` (`4c652fa`, `b809f9d`), clean. A1 at 08:08:59Z: no scheduled shutdown, no reboot required; `auth deployed: 3c7b6ba 20261116T161042Z`; Docker 29.10.0; postgres 16.15, keycloak 26.8.2, caddy 2.11.4, all started 2026-11-16T16:32:47Z; upgradable only distro-info, python3-distro-info, python3-software-properties and software-properties-common (phased); auth `last-success` 2026-11-17T02:31:44Z; `migration_model` 26.7.4 and 26.8.2. **A1b at 08:09:09Z (D-944):** `/` 38G, 22G used, 15G free (60%); `du`: `/var/lib/containerd` 16G, `/var/lib/docker` 341M, `/var/log` 184M, `/var/backups/pg` 318M, `/var/lib/finance-deploy` 111M, `/root/auth-sync-backups` 216K, `/opt` 84M; journal 157.1M; images 14 (3.563GB, 996.6MB reclaimable: keycloak:26.7 756MB, untagged postgres and keycloak, hello-world); build cache 442 records, 13.63GB (Private 12.83GB, Shared 797.8MB), the Maven cache mount one record of 124.5MB used 24 hours before; `docker buildx du --filter until=…` counted all 442 records for 72, 168 and 336 hours (`du` does not apply the filter, so those age counts are not usable); `docker builder prune --help` lists `--filter`, `--force`, `--reserved-space`, `--max-used-space`, `--min-free-space`. **D-944's hypothesis is confirmed: the build cache is the bulk of the disk.** A2: pulled `postgres:16.16@sha256:dd2bf3ce…` (661045846) and `caddy:2.11.9@sha256:4e2425f6…` (91673747); `/` 14G free. A3: dumps `auth-2026-11-17T0854Z.dump` (297234) and `finance-2026-11-17T0854Z.dump` (4851204), both restore tests PASS (auth: tables 101, realms 2, users 6, clients 9). A4: `sync.sh --dry-run` at `b809f9d` sent exactly `docker-compose.yml`, the two image lines; `.env` OK; Caddyfile valid (the `srv1` warning). A5: backup `/root/auth-sync-backups/20261117T085513Z/`; postgres and caddy recreated, keycloak **not** recreated (Running, then Healthy); "All 3 services are up. Deployed revision b809f9d." A6 at 08:57:50Z: `auth deployed: b809f9d 20261117T085513Z`; postgres 16.16 started 08:55:15.565Z, healthy; caddy 2.11.9 started 08:55:21.260Z; keycloak unchanged (started 2026-11-16T16:32:47Z); `PostgreSQL 16.16 (Debian 16.16-1.pgdg13+1)`, `v2.11.9`; `migration_model` 26.7.4 and 26.8.2; postgres `ERROR`/`FATAL`/`PANIC` lines none; caddy error 0, certificate requests 0; keycloak `ERROR` 0. A7: the smoke test 11 ok, 0 fail; `monitor.sh` every check passed (app certificate ends 2026-12-27, auth's 2026-12-21); valid host 200, invalid host (`Host: ..`) 400; **the checklist's sign-in page curl had no PKCE parameters and printed nothing** (the client requires `code_challenge`; the template in CLAUDE.md now says so); re-run with PKCE: title `Sign in to Finance Tracker`, `login-3.css`, `social-github`, `social-google`. A8: the owner signed in with Google (the page "Finance Tracker", "New entry", his name). A9: `verify BATCH-1` at 10:03:01Z OK (the numbers are OPS-4's baseline); `pg-backup@auth` exit 0, `auth-2026-11-17T1003Z.dump` (299596) restored by 16.16: PASS. A10 not used. **Part B, the finance deploy.** B0: CI #170 (push, `main`, attempt 1) success (Backend, Web image, Dependency updates, Frontend, Deploy scripts) and Monitor #87. B1 at 10:04:25Z as expected: clone `7fae522` clean, previous file `3a59219`, `last-good` `7fae522` (`finish` passed 2026-11-16T13:12:17Z), containers started 2026-11-16T16:32:47Z, Flyway up to date 16:33:02Z, D-25 on, `/` 14G free, images 16 (4.323GB, 1.61GB reclaimable). B2: run folder `2026-11-17T113032Z-132670e`; typed `132670e`; fast-forward `7fae522..132670e` (13 files); before-dump `finance-2026-11-17T1130Z.dump`, 4851204 bytes, SHA-256 `76aba51876531bff28e8865d7f60667600b44b2676eb3c5255dbadb21aa36c62`, PASS, preserved; `7fae522`'s images kept as `:7fae522…` and `:previous`, `6296e69`'s tags removed; api rebuilt (content `sha256:c8b68ed7…`, image `sha256:35efe359536ad0ece70e13c111efad1dec7b3597a9bac9c525ddb005be376c91`), web the same content (`sha256:ad3c147b…`, image `sha256:6fc2258e…`); api recreated, web kept; healthy; pages 5/5; Flyway up to date 11:31:08Z, api started 11:31:11Z (7.872 s), D-25 on; the same numbers; `OPS-5.expected` 18 lines; after-dump `finance-2026-11-17T1131Z.dump`, 4851205 bytes, SHA-256 `47434d82f641f2354dc41913b9ab8390d15a85c107c13a61a16a173672459a1a`, PASS. B3: `e2e:prod` 11:31:53Z to 11:37:11Z from `132670e` (clean tree, `E2E_FAMILY=on`), 19 passed, `new-family` skipped, cleanup passed, 0 password hits, PASSED. B4: `finish`: browser checks yes 11:37:55Z, smoke test yes 11:37:56Z, pages 5/5, family numbers as before; `last-good` `132670e` at 2026-11-17T11:37:56Z. B5: `verify OPS-5` at 11:38:02Z OK; "Compared with the numbers after 2026-11-17T113032Z-132670e: same as the last run". **B6, `prune-cache` (D-940) at 11:38:15Z:** "Build cache: pruned (used more than 72h ago, 3GB kept): Total: 5.55GB"; disk before 22G used, 14G free (62%), after **17G used, 19G free (48%)**; build cache 445 records 13.71GB to 272 records 8.159GB (Private 7.363GB, Shared 796.4MB); the rest is cache used within 72 hours, and from the next deploy step 3.7 prunes it by itself. B7: "CI on Ubuntu 26.04" #40 (id 44076109649, `workflow_dispatch`, `main` at `132670e`, attempt 1) success (Web image, Backend, Frontend, Deploy scripts). B8 not used. The 24 numbers are unchanged from OPS-4's baseline (`entries=43029` and the rest). |
| 2026-11-16 | Not an app deploy: OPS-4, auth_server `3c7b6bab43b3a4a906573640e1b426d6b7943ed9` (Keycloak 26.8.2); finance `5edec79fbe4c092dac8e74b1e58402c15219b8df` is the checklist's commit, the app stays on `7fae522` | OPS-4 (D-921 to D-935), recorded by OPS-5's first commit from the owner's outputs as the PM read them. The app is not deployed: `last-good` stays `7fae522` (2026-11-16T13:12:17Z), the server's clone `7fae522`. Step 0: both repositories' HEAD = `origin/main`, clean (auth_server `8d6bcd2..3c7b6ba` pushed by the owner before it). Step 1, pre-flight at 2026-11-16T16:05:10Z: no scheduled shutdown; `auth deployed: 8b19e36 20261115T103055Z`; `/` 38G, 21G used, 16G available (58%); `docker system df`: images 13 (2.813GB, 240.4MB reclaimable), containers 6 (181.2MB), local volumes 4 (291.9MB), build cache 442 (13.63GB, 12.83GB reclaimable); postgres 16.15 `sha256:a3b7f434…`, keycloak 26.7.4 `sha256:82a77884…`, caddy 2.11.4 `sha256:14a9c00d…` (all three started 2026-11-15T04:00:21Z, keycloak 10:30:58Z); auth `last-success` 2026-11-16T02:39:46Z, `auth-2026-11-16T0239Z.dump`, 286947 bytes; REGISTER events in the last 30 days 1 (2026-10-24, form, D-927); `migration_model` 26.7.4. Step 2: upgradable docker-ce, docker-ce-cli and docker-ce-rootless-extras 5:29.9.3 to 5:29.10.0, distro-info and python3-distro-info 1.15 to 1.15ubuntu0.1, python3-software-properties and software-properties-common 0.120.1 to 0.120.2; `apt list` opened a pager (apt 3), so the checklists pipe it through `cat`. Step 3: pulled `quay.io/keycloak/keycloak:26.8.2@sha256:c68e286cacd87b942ac1939a0a1481461109d6acd3a57dc496969a319a76bbf0` (the digest as pinned; image id `sha256:c68e286c…`, size 750101353 in the containerd store); `/` 22G used, 15G available. Step 4, the rollback point: `auth-2026-11-16T1609Z.dump`, 289003 bytes, `last_success` 16:09:12Z, `pg-restore-test auth` PASS (tables 100, realms 2, myapps_users 6, myapps_clients 9). Step 5: `sync.sh --dry-run` at 3c7b6ba sent exactly the five files (plus the `css/` directory's time); the `.env` check OK; the Caddyfile valid (Caddy's warning on `srv1` as before). Step 6: `sync.sh`, backup `/root/auth-sync-backups/20261116T161042Z/`, `caddy-site` installed (every run); `docker compose up -d` recreated `auth-keycloak-1` only; healthy; "Deployed revision 3c7b6ba". Step 7 at 16:12:08Z: `auth deployed: 3c7b6ba 20261116T161042Z`; keycloak 26.8.2 `sha256:c68e286c…`, started 2026-11-16T16:10:45.860680069Z, healthy; postgres and caddy not restarted; "Keycloak 26.8.2 on JVM (powered by Quarkus 3.40.1.1) started in 7.883s" at 16:11:15,585, "Updating database" 16:11:17,431, the model migrated to 26.8.0 (myapps and master 16:11:23,900) and to 26.8.2 (myapps 16:11:24,176, master 16:11:24,417); 0 `ERROR` lines; `migration_model` 26.7.4 and 26.8.2; theme files not 644: 0, directories not 755: 0; sign-in unavailable for under a minute (16:10:45 to about 16:11:25). Step 8: the smoke test 11 ok, 0 fail (the two negative answers unchanged); the sign-in page `Sign in to Finance Tracker` with `patternfly.min.css`, `patternfly-addons.css`, `styles.css`, `tokens.css` and `login-3.css` (no `login-2.css`), `social-github` and `social-google`. Step 9: `e2e:prod` 16:17:08Z to 16:22:51Z from `5edec79` (clean tree, `E2E_FAMILY=on`), 19 passed, `new-family` skipped, cleanup passed, 0 password hits, PASSED. Step 10, the owner: signed in with Google and with GitHub; the password-reset email arrived at 16:25Z (subject "Reset your Finance Tracker password", from "Finance Tracker <noreply@finance-nl.com>", footer "Finance Tracker · app.finance-nl.com"; Brevo over STARTTLS works on 26.8.2, D-934). Step 11: after-dump `auth-2026-11-16T1631Z.dump`, 298098 bytes, 16:31:45Z, `pg-restore-test auth` PASS (tables 101, realms 2, myapps_users 6, myapps_clients 9); `verify BATCH-1` at 16:32:21Z OK. Step 12 (D-925): `apt-get upgrade` installed docker-ce, docker-ce-cli and docker-ce-rootless-extras **29.10.0**, the other four packages deferred by Ubuntu's phasing; needrestart found nothing to restart, no reboot needed; the daemon's restart restarted every container (all "Up 6 seconds"; the api's Flyway "up to date" 16:33:02Z, the D-25 line on 16:33:10Z); `pg-restore-test auth` PASS on the 16:31Z dump; `pg-restore-test finance` **FAIL** against the 08:35Z dump because production had changed since (the numbers below), its re-run on a fresh dump PENDING (OPS-5's gate); the smoke test 11 ok, 0 fail; `verify BATCH-1` at 16:34:29Z OK (api and web healthy, images = `last-good`, pages 5 of 5, `BATCH-1.expected`). Step 13 (D-926): `/root/keycloak-2026-09-27.sql` (355766 bytes) and `/root/auth-config-2026-09-27/` deleted; the two firewall-rule copies stay. Step 14, the rollback: not used. **The 24 numbers changed between 13:13Z and 16:32Z, not by a deploy:** accounts 77 to 75, categories 95 to 93, counterparties 1425 to 1416, entries 43919 to 43029, family_journal 12740 to 12648, family_links 36562 to 36430, family_records 12728 to 12635, family_shares 24156 to 24000; unchanged: family_accounts=3, family_import_cutoffs=2, family_invites=1, family_ledgers=2, family_members=4 (active 4, former 0, left 0), import_batches=12, imported_entries_deleted=0, imported_family_sides=8784, outside_their_ledger=0, personal_ledgers=4, personal_members=4, settings=4, users=4. Cause: the owner exploring the app in his second (test) account with the demo household (he said so at 16:37Z); the imported ledgers' counters are unchanged. **These 24 numbers are the baseline since 2026-11-16 16:32Z**; `verify` prints them without comparing them with a record (OPS-5 adds an informational comparison with the latest run's). Docker 29.10.0 on the host since 16:33Z. |
| 2026-11-16 | `7fae5223d89babb92db4987d1cf35a7b9d885fb4` (docs: BATCH-1's checklist from FX-1 on V18, BATCH-1.sql without constraint text, REH-1's tests, the workaround measured again, D-914 to D-920 (BATCH-1b)), M; both images new | BATCH-1, recorded by D-928 from the owner's outputs as the PM read them: the commits `3a59219..7fae522`, ENT-1 `9b53332`, ENT-2 `5f2b5b1`, ENT-3 `fb59451`, ENT-3b `1ddce05`, REH-1 `e639681`, ENT-4 `49d8ead` and BATCH-1b `7fae522`, **no migration** (Flyway V18), the switch on, by ["BATCH-1's deploy checklist with the suite"](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#batch-1s-deploy-checklist-with-the-suite). CI #168, a push on `main`, 5 check runs success (Backend, Dependency updates, Deploy scripts, Frontend, Web image). Pre-flight 2026-11-16T08:19:23Z: Docker 29.9.3, the containerd store, clone `3a59219`, the previous-commit file `d9cf51f`, `last-good` `3a59219` `finish=passed`; RUB rates CBR 1168 (2022-03-02 to 2026-11-14) and ECB 4333 (2005-04-01 to 2022-03-01). `deploy/deploy.sh run`, run folder `2026-11-16T083434Z-7fae522`, `7fae522` typed; fast-forward `3a59219..7fae522` (54 files); `3a59219`'s images kept as `:3a59219…` and `:previous`; `0c1bfb6`'s tags removed (older than the last three). Before-dump `finance-2026-11-16T0834Z.dump` (4895902 bytes, SHA-256 `2f7c10faa93219fa46680131551f4161ef219f4f331b131248900b63bc24730b`), restore test PASS, preserved in the run folder; after-dump `finance-2026-11-16T0835Z.dump` (4895905 bytes, SHA-256 `f6c530598d479966c34c308bcd570040013591bd923ee28401ed2a98290623ae`), restore test PASS. Flyway `Schema "app" is up to date` at 08:35:27Z, the api started 08:35:30Z (7.819 s), the D-25 line on, the same 24 numbers as before, `BATCH-1.expected` 18 lines. Images: api `sha256:3cdc2d5ae6989fc483f9dadfe356db092160bb7239748c1b3aaf9f1f6e28ae7f` (content `sha256:e7be308846808b5ee39916fa3303e635f7dfa512a1bb57c0ceed0c7d6bcaadc2`), web `sha256:6fc2258ed5ceef99411b31a6c0e3b4ccb2bc58e040422c36d9aebc0a4078c2a3` (content `sha256:ad3c147bc14858325af5d1c1800e2ad2071b77ffc9eb467696e0e2545d0986bb`). The end-to-end suite from `7fae522` (2026-11-16T08:36:14Z to 08:41:20Z, clean tree, `E2E_FAMILY=on`): 19 passed (`entries` 29.6 s), `new-family` skipped by design, cleanup passed, 0 password hits, `Result: PASSED`. The PM's check by hand before `finish`, in the built-in browser on the owner's account: Entries with no query opens on "Month of the latest entry" (Nov 1 to 13, 2026, 98 entries), no "Clear filters", the panel unfolded at 745 px with the amount table, the three breakdown tabs and the monthly chart Dec 2025 to Nov 2026; request times in the default view: list 105 ms, summary 392 ms, breakdown 120 ms, monthly 114 ms; All time (19,027 entries): list 282 ms, summary 902 ms, category breakdown 478 ms (on the server; the laptop's restored dump took 664 ms for the summary: within D-898's 1 s, to watch as the ledger grows). `finish`: browser checks yes 13:12:14Z, smoke test yes 13:12:17Z, pages 5 of 5, the family numbers as before; `last-good` `7fae522` at 2026-11-16T13:12:17Z; `verify BATCH-1` at 13:13:00Z OK. The rollback drill `2026-11-16T131309Z-rollback-3a59219` (target `3a59219`, V18 to V18, no condition): "bo" typed in place of "no", refused with "not confirmed", nothing changed. "CI on Ubuntu 26.04" #39 (id `43873769623`), `workflow_dispatch` on `main`, attempt 1, success (Backend, Frontend, Web image, Deploy scripts). The 24 numbers, the same before and after the checks of 2026-11-16: `accounts=77`, `categories=95`, `counterparties=1425`, `entries=43919`, `family_accounts=3`, `family_import_cutoffs=2`, `family_invites=1`, `family_journal=12740`, `family_ledgers=2`, `family_links=36562`, `family_members=4`, `family_members_active=4`, `family_members_former=0`, `family_members_left=0`, `family_records=12728`, `family_shares=24156`, `import_batches=12`, `imported_entries_deleted=0`, `imported_family_sides=8784`, `outside_their_ledger=0`, `personal_ledgers=4`, `personal_members=4`, `settings=4`, `users=4`; `family_ledgers=2` is the demo household of the owner's own second account, created 2026-11-15 at 15:14Z by loading the demo, not the end-to-end suite's and not a bug (D-916). Not recorded: the run's and `finish`'s own full outputs. |
| 2026-11-15 | Not a deploy: OPS-3's open checks (D-846) | The owner's output of 2026-11-15, the server read at 11:14:20Z and Hetzner Console's Backups tab of `auth-1` read the same hour; it closes OPS-3's four open checks (its row of 2026-10-27). **The restore line (D-279)** in the nightly timer runs of both databases: auth `auth-2026-11-13T0231Z.dump` (2026-11-13T02:31:21Z, 276086 bytes), `auth-2026-11-14T0236Z.dump` (2026-11-14T02:36:21Z, 279061 bytes) and `auth-2026-11-15T0233Z.dump` (2026-11-15T02:33:09Z, 283294 bytes), each followed by `Restore test of this dump: pg-restore-test auth /var/backups/pg/auth/` and its file, and `OK: 15 dumps in /var/backups/pg/auth (4.0M)`, `OK: 15 dumps … (4.0M)` and `OK: 14 dumps … (3.7M)`; finance `finance-2026-11-15T0233Z.dump` (2026-11-15T02:33:09Z, 4859717 bytes, 278 archive entries), its restore line and `OK: 61 dumps in /var/backups/pg/finance (280M)`, and the two manual runs of UX-19's deploy day, 10:34:34Z and 10:35:51Z, both with the restore line. **The daily log rotation (D-284)**: `logrotate.timer` last 2026-11-15 00:22:21 UTC, next 2026-11-16 00:24:11 UTC; `logrotate.service` "Deactivated successfully" at 00:22:22Z; `syslog`, `auth.log` and `fail2ban.log` 13 old files each, the oldest dated 2026-11-03. **Hetzner's backups (D-275, D-847)**, newest first: 2026-11-15T10:49:09Z (0 GB, being created), 2026-11-14T10:49:07Z 11.84 GB, 2026-11-13T10:49:13Z 11.27 GB, 2026-11-12T10:49:15Z 10.77 GB, 2026-11-11T10:49:21Z 9.44 GB, 2026-11-10T10:53:18Z 9.43 GB, 2026-11-09T10:49:15Z 9.27 GB, 2026-11-08T10:49:10Z 9.89 GB; all but the first "Available". The growth of about 2.5 GB in a week is in "Later" (D-848). **The journal (D-277)**: the oldest line 2026-11-01T11:21:21Z, 14 days before the read (the bound is 15); "Archived and active journals take up 151.3M" (`SystemMaxUse=1G`). Not recorded: anything else of that output. |
| 2026-11-14 | `388c90a`; the database: 2026-10-01 to 2026-11-13 imported again and further by both participants | Step 12's third run, [step 12](#12-monthly-import-two-participants), `export-2026-11-14`, **Import up to 2026-11-13** for both, in the browser, the owner and the partner, by [the figures of 2026-11-13](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#step-12s-figures-2026-11-13), which it matched in every phase; recorded by D-766 from the operator's pasted output. 12.0: both files `same`, rows 75 and 290; the gate's last line was lost in the paste, both checks passed. 12.1 at 2026-11-14T15:19:13Z: a reboot scheduled, `USEC=1794715200000000 MODE=reboot` (2026-11-15T04:00:00Z, 12h 40m away), no stop by the PM's D-764; the clone and `last-good` at `388c90a`, `finish=passed 2026-11-14T10:32:58Z`; `verify UX-17` OK at 15:19:20Z with the figures' **before** numbers; the participants' personal entries 18927 and 23816. 12.2: B1 `finance-2026-11-14T1520Z.dump` (4812020 bytes, 15:20:26Z), PASS, B1's numbers. 12.3: the owner's dry run as the figures, to the letter. 12.4: the owner's commit; its page's text wasn't saved, so D-222 isn't met for that page; his check again (pasted): created 0, updated 0, unchanged 73, Passed; integrity `[]` for both, reported in words, not pasted. 12.5: B2 `finance-2026-11-14T1526Z.dump` (4819722 bytes, 15:26:40Z), PASS, B2's numbers. 12.6: the partner's dry run as the figures, with the 67 benefit warnings 2021-03 to 2026-09 (D-757); Import up to shown as "Nov 13, 2026". 12.7: "Imported: 96 created, 1 updated."; the check again: unchanged 504, family records as imported before 215, new 0, Passed; integrity `[]` for both, in words. 12.9: B3 `finance-2026-11-14T1530Z.dump` (4841049 bytes, 15:30:38Z), PASS, B3's numbers. 12.10: `verify UX-17` OK at 15:30:53Z with the figures' **after** numbers; the participants' personal entries 19027 and 23997. 12.12: from `388c90a`, a clean detached checkout (D-765: `main` was two documents-only commits ahead of it), 15:32:48Z to 15:37:34Z, `E2E_FAMILY` on, 19 passed, `new-family` skipped by design (D-171), cleanup passed for both, password search 0 hits, `Result: PASSED`; artifacts `prod-20261114T153248Z`. Not recorded: the gate's last line, the owner's commit page (12.4), the text of the four integrity answers, B1's, B2's and B3's SHA-256, 12.11's output, and whether the reboot of 2026-11-15T04:00:00Z happened. |
| 2026-10-13 | `1d3b811`; the database: the owner's history imported | D3b-run (D-137), [step 10](#10-import-the-excel-ledger), in the browser as the owner. 10.2: dump `finance-2026-10-13T2054Z.dump`, 1458602 bytes, restore test PASS: the way back below the import. 10.3: the family budget (base currency EUR, start date 2017-11-01) and the partner's place, a member without an account, listed on its Members page. 10.4: `entries 0`, `counterparties 0`, `family budgets 1`, `family records 0`. 10.5: the dry run on `export-2026-10-13` up to 2026-08-31: created 14754, updated 0, not imported 50 (D-84), skipped 17, errors 0; after the cutoff 41 of the owner's 7013 rows and 136 of the partner's 7957; the reconciliation Passed (3210 month-ends, per account and currency); 18 warnings: 2 rows with an empty `LOAN_CA` given 'Unassigned', 16 amounts rounded to 4 decimals. 10.7: the commit, 14754 created, the reconciliation Passed. 10.8: the integrity check `[]`. 10.9: the same import again: 0 created, 0 updated, 14754 unchanged, 0 conflicts, 0 missing. 10.10: dump `finance-2026-10-13T2122Z.dump`, 3172073 bytes, restore test PASS: ledgers 4, members 5, accounts 45, categories 74, counterparties 833, entries 18446, postings 37035, unbalanced 0, family_records 12167, family_shares 23096, family_links 15859, family_journal 12167. Those are the import's rows (a local run of the same import, D3b-doc, gives exactly 25 accounts, 44 categories, 833 counterparties, 18446 entries, 37035 postings and the same family counts) and two personal ledgers with only the starter rows (10 accounts and 15 categories each). The import report's "Accounts: 14 new, 6 updated" counts the owner's accounts file against his ledger (6 starter accounts renamed); his family debt account, which the posting service makes, is the 25th. The restore tests before it had counted 44 accounts and 107 counterparties: rows beyond the starter ones that were gone by 10.10 (the owner's ledger held no entry and no counterparty at 10.4); the import deletes nothing (D-138). D-184 (the owner, 2026-10-14) first called them his demo data, deleted with "Delete all my data" during 10.3; corrected by the owner on 2026-10-16: he doesn't recognise the 296 entries, 107 counterparties and 14 accounts, and they aren't his. D3c's check: "Load demo data" adds 164 entries, 10 counterparties and 3 accounts, not those. Whose they were is open; D3c-run's step 11.3 runs `deploy/checks/D184.sql`'s query to see whose such rows the database holds now. |
| 2026-10-08 | `05397a7`; nothing of this app changed, the host rebooted | The host's automatic reboot (D-125; "Automatic reboots" below). On 2026-10-07 at 06:10:34 UTC unattended-upgrades found `/var/run/reboot-required` and scheduled a reboot for 2026-10-08 04:00:00 UTC (`Unattended-Upgrade::Automatic-Reboot "true"`, `Automatic-Reboot-Time "04:00"`). It was scheduled during F8c's and F8d's deploys of 2026-10-07; nothing overlapped. Kernel 7.0.0-34 to 7.0.0-38-generic. The previous boot ended cleanly at 04:00:02; the new one started at 04:00:08. All six containers (finance api, web and postgres; the auth server's keycloak, caddy and postgres) came back by their restart policy, healthy where they have a health check; this app's at 04:00:19Z. The nightly dumps ran before it (finance 02:35:26, auth 02:39:26, OK). Afterwards: `verify F8d` OK, the auth server's smoke test 11 ok 0 fail, and F8e's before-dump restore test PASS. |
| 2026-10-02 | `f0425c0` (ops: deploy.sh switch) | F7: family budgets ready to switch on (E3's check by D-40, the privacy policy without "aren't available yet", CI's job "Web image"), `deploy.sh switch`, Flyway V10, switch off during the deploy. Deployed by F6c's script (the clone's `8ede02e`), run folder `/var/lib/finance-deploy/runs/2026-10-02T211023Z-f0425c0`. CI's 10 check runs completed with success (Backend, Dependency updates, Deploy scripts, Frontend, Web image). Before: a fresh backup, then the restore test: PASS (dump `finance-2026-10-02T2114Z.dump`, 1446570 bytes, written 21:14:28Z; 19 tables, migration 10, family counts 0). `8ede02e`'s images (api `sha256:5bd35f99…`, web `sha256:ddf2a902…`) kept as `:8ede02e…` and `:previous`; built and healthy; Flyway V10, "Schema "app" is up to date. No migration necessary." at 21:15:25Z; "Started FinanceTrackerApplication in 7.821 seconds" at 21:15:27Z; the D-25 line off at 21:15:27Z; the same numbers before and after; F7's stage checks as expected. After: a fresh backup, then the restore test: PASS (dump `finance-2026-10-02T2115Z.dump`, 1446579 bytes, written 21:15:36Z). Images api `sha256:6d6f35b8…`, web `sha256:a01f9202…`. **The browser checks failed**: nginx answered `GET /privacy` with 403 at 21:17:07Z, and `/privacy.html` the same, before `finish`; `finish` recorded the browser checks as passed at 21:20:03Z, answered yes by mistake, and the smoke test as passed at 21:20:06Z; the family numbers after the smoke test as before. `history` isn't corrected: it says `good f0425c0`, as written. `deploy/deploy.sh verify F7` at 21:20:27Z: OK. The cause, confirmed on the server: `deploy.sh` sets `umask 077` (`deploy/deploy.sh:970` at `f0425c0`; F6c's script, which ran this deploy, at its line 785), so step 3.1's `git merge --ff-only` rewrote `frontend/public/privacy.html`, which F7 changed, with mode 600 at 21:14:55Z, while the files of `frontend/public` it didn't touch (`favicon.ico`, `favicon.svg`, `privacy.css`, unchanged since 2026-09-28) stayed 644; the build carried the mode into the image (`/usr/share/nginx/html/privacy.html` `-rw------- root root`, 20328 bytes, while `index.html`, written inside the build container, is `-rw-r--r--`); nginx runs as uid 101: `open() "/usr/share/nginx/html/privacy.html" failed (13: Permission denied)`, so `/privacy` and `/privacy.html` answer 403, `/` and `/favicon.svg` 200. CI's and the laptop's checkouts give 644 or 664, so neither could see it. A fix by hand, `docker exec -u 0 finance-tracker-web chmod 644 /usr/share/nginx/html/privacy.html`, failed with "Read-only file system" (the container's root is read-only, and stays so); nothing changed. F7b fixes the image and the scripts. |

Older rows, but those a section above or below refers to: [the archive](../docs/runbook-archive/deployed-revisions-2026-09-28-to-2026-11-15.md) and [FX-1's row](../docs/runbook-archive/deployed-revisions-fx-1-2026-11-15.md) (D-1448).


### Production now

**Updated by UX-18a (2026-12-09):** the app runs `11727e26af996c0d48ffaefa547b503193e229a8` (SNAP-UI-2, deployed 2026-12-08 over HIST-5's `c9a2610`, `finish` Done), Flyway **V27**, the family switch on, family acceptance **ON** since 2026-12-08T09:23:21Z (the way back: `deploy/deploy.sh acceptance off`, which needs pending 0). `last-good` names `11727e2` by `finish`; HIST-5's checks as expected at that deploy (the rows of 2026-12-08).

- **Rollback.** `rollback.sh`'s target now is `c9a2610`; after the next deploy it is `11727e2`. Turn acceptance off before any rollback to an image older than V21, as [Family acceptance (HIST-3)](#family-acceptance-hist-3) says. Going below V25 is refused while a
  `FAMILY_RESTORED` notification exists (HIST-5's restores can create them now), and the way below V22 is the
  preserved dump `finance-2026-12-02T1921Z.dump` (the HIST-4 block's Rollback bullet, below in this section).

**Added by the record of the HIST-4 deploy (2026-12-02), superseded where it states current state by OPS-DOC-1's block above:** the app ran `17d584fd6c97366ea875f1992328e98ac38bc75e` (the batch HIST-4), Flyway **V26**, the family switch on, acceptance **off**. `last-good` names it since 2026-12-02T19:37:19Z **by `deploy.sh adopt`** (D-1452), api image `sha256:c8a7f9e1…` and web image `sha256:d9ac1b81…` (full values in the row of 2026-12-02). Both members' histories are imported up to 2026-11-30.

- (Superseded 2026-12-08: the target is now `c9a2610`, see OPS-DOC-1's block.) **Rollback.** The next deploy's rollback target is `17d584fd6c97366ea875f1992328e98ac38bc75e`: going back to it has no condition of its own for V25, since V25 and V26 are applied. Going back below it is another matter: `rollback.sh` refuses a target below V25 while a `FAMILY_RESTORED` notification exists (none could exist before this deploy), and the way below V22 is the dump taken before this deploy, `finance-2026-12-02T1921Z.dump`, preserved in the run folder `2026-12-02T192103Z-17d584f` (D-1450). Going below V26 and upgrading again may need [V26 by hand](#re-running-v26-by-hand-after-a-rollback-below-it-hist-4-round-e-3-d-1428-2026-12-01).
- (Superseded 2026-12-08: HIST-5 is deployed; `verify HIST-5` OK.) **`verify HIST-4` prints one known difference until the next deploy** (D-1453): the server's clone is at `17d584f`, whose `HIST-4.expected` expects Flyway 24 while production is at 26. The repository's file is corrected.
- (Superseded 2026-12-08: production runs `c9a2610`; the next step 12 runs on production's code of its day.) **The next step 12** runs on `17d584f` with `verify HIST-4` (12.1, 12.10, 12.11), and is rehearsed first on production's code of that day (D-220). This bullet replaces the older "next step 12" bullets, now in [the archive](../docs/runbook-archive/production-now-to-2026-11-17.md#production-now).
- (Superseded 2026-12-08: it took effect from HIST-5's deploy.) **Step 4.3 and `record_versions` (D-1455):** built after this deploy. A `run` executes the script the clone had before its merge, so it takes effect from the deploy after the one that brings it.

**Added by the maintenance package's first commit (after HIST-1's deploy; D-1072 onwards):** the app runs `2ba4902` (HIST-1, M; V19), `last-good` naming `2ba4902` **by `deploy.sh adopt`**, not by `finish` (`run` ended `failed` at step 4.6, the restore test racing the baseline job: 20,815 against 11,992 `record_versions`, D-1073; `finish` refuses a failed run; after `adopt`, `verify HIST-1` OK). Flyway V19; the baseline wrote 20,815 versions in 16,837 ms; "CI on Ubuntu 26.04" #43 success; the rollback drill (`rollback.sh d44df66…`) was refused at its confirmation prompt, as meant. The rollback state is `rollback.sh d44df66…`, unconditional (images only; V19 stays and the previous image ignores it, D-1040). Deployed 2026-11-18 (`run` folder `2026-11-18T205317Z-2ba4902`, `adopt` 21:14:33Z, `verify HIST-1` OK 21:15:31Z), api image `sha256:c1c997e4…` and web image `sha256:30335a5a…` (full values and the dumps' SHA-256s in HIST-1's row of "Deployed revisions"). **After a failed `run`, `adopt` first, then `verify`** (D-1073).

**Added by HIST-1's first commit (2026-11-18, after PERF-1 and WEB-1's deploy):** the app runs `d44df66` (WEB-1, M, on PERF-1's `12d51d2`; no migration, Flyway V18), `last-good` naming `d44df66` (`finish` passed 2026-11-18T12:05:11Z, recorded 12:05:13Z; `verify WEB-1` OK 12:05:24Z), api content `sha256:c8799…` and web content `sha256:0f256…` (full values in the row of 2026-11-18). The apex finance-nl.com and www are served by `/opt/caddy-sites/finance-apex.caddy` (installed about 11:28Z, certificate to 2027-02-16; its way back is `caddy-site remove finance-apex`). The app's database is `postgres:17.12` since OPS-6b's part B (2026-11-17T22:00:37Z, downtime 0.822 s). The rollback state is `rollback.sh 4445627`, unconditional (images only, V18 to V18). The end-to-end suite from the deployed commit passed on its third run (11:49:40Z to 11:54:21Z, 22 passed, 1 skipped). "CI on Ubuntu 26.04" #42 success.

Older blocks: [the archive](../docs/runbook-archive/production-now-to-2026-11-17.md) (D-1448).

### Automatic reboots

The host runs unattended-upgrades with `Unattended-Upgrade::Automatic-Reboot "true"` and `Automatic-Reboot-Time
"04:00"`: when an update leaves `/var/run/reboot-required`, its next run schedules a reboot for 04:00 UTC, which
systemd records in `/run/systemd/shutdown/scheduled` (key=value lines: `USEC`, microseconds since the epoch, and `MODE`,
`reboot`) until it happens or `shutdown -c` cancels it. The containers come back by their restart policy. The first
was on 2026-10-08 (scheduled 2026-10-07T06:10:34Z, during F8c's and F8d's deploys of that day, which it didn't overlap;
"Deployed revisions" has the row).

- D-125 (the PM): the automatic reboots stay on. No deploy, rollback acceptance or `e2e:prod` between 03:30 and 04:30
  UTC. A rollback for a site that is down is the exception: it never waits.
- D-126 (the PM, built in F8f): a scheduled shutdown stops a deploy. `deploy.sh run` refuses in its step 1.1, before
  anything else, while `/run/systemd/shutdown/scheduled` exists, naming the time and the mode it holds, and also when
  the file exists but holds no `USEC` it can read; `verify` and `finish` print a line about it (`Scheduled shutdown: a
  reboot at …`, or `none`); `rollback.sh` prints a warning in its step 1 and goes on. Each checklist's server pre-flight
  prints the file (`cat /run/systemd/shutdown/scheduled 2>&1`), and a scheduled reboot stops the deploy there too (D-127).
  What to do then: deploy after the reboot, or, if the PM agrees, cancel it with `shutdown -c` and let the next run of
  unattended-upgrades schedule it again.
- D-131 (the PM, built in F8f-fix), D-126's window: `run` refuses only when the scheduled shutdown is less than 2 hours
  away, when its time has passed, or when the file can't be parsed (D-128: no `USEC` it can read; a `USEC` without
  `MODE` is a shutdown). Otherwise it prints `Scheduled shutdown: a reboot at …, in 21h 49m (…)` and goes on, since
  unattended-upgrades schedules its reboot right after installing updates, about 22 hours ahead (2026-10-07 06:10Z for
  2026-10-08 04:00Z), and the strict rule would block deploys for most of that day. `verify` and `finish` print the line
  with the distance and never refuse; `rollback.sh` only warns. A checklist whose `run` is still an older script applies
  the window by hand in its pre-flight ([F8f's checklist](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#f8fs-deploy-checklist-with-the-suite) does).

## Read-only check the HIST-4 deploy ran: entries without a kind (HIST-4 part d-2, 2026-12-01)

The HIST-4 deploy ran this in its server pre-flight on 2026-12-02, read only, and printed
`entries without kind 0, of them without a version 0`. It counts the journal entries that have no kind
(`journal_entry.kind` is nullable since V2), per ledger: the ledger's id and type only, no name, and how many of them
have no version (`record_version`). Production's image before HIST-4 part d-1 left such entries out of the baseline job
and the restore's plan (ADR 0006, 15.14, "Finding (fixed in review)"); the image of part d-1 and later includes them.
The first line is the total, also when it is 0; then one line per ledger that has any. Tried on a throwaway local
database migrated by the repository's migrations (V1 to V25), as `finance_checks` with
`default_transaction_read_only = on`: it printed `entries without kind 2, of them without a version 1` and
`ledger 3 PERSONAL: entries without kind 2, of them without a version 1` for two such entries, one with a version.

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT line FROM (SELECT 0 AS n, 0 AS l, 'entries without kind ' || count(*) || ', of them without a version ' || count(*) FILTER (WHERE NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = e.ledger_id AND v.record_type = 'ENTRY' AND v.record_id = e.id)) AS line FROM app.journal_entry e WHERE e.kind IS NULL UNION ALL SELECT 1, e.ledger_id, 'ledger ' || e.ledger_id || ' ' || l.type || ': entries without kind ' || count(*) || ', of them without a version ' || count(*) FILTER (WHERE NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = e.ledger_id AND v.record_type = 'ENTRY' AND v.record_id = e.id)) FROM app.journal_entry e JOIN app.ledger l ON l.id = e.ledger_id WHERE e.kind IS NULL GROUP BY e.ledger_id, l.type) AS lines ORDER BY n, l" </dev/null
```

What the new image's history baseline job (`HistoryJobs.baseline`, at the api's first start, in the background, in
chunks of 250 records per transaction) does with each such entry, which it now lists (`liveIds`: `kind IS NULL OR kind
NOT LIKE 'FAMILY\_%'`):

- **no version** ("without a version" above): one BASELINE version (op BASELINE, cause BASELINE, actor SYSTEM, at the
  ledger's current revision; no revision taken, no event), its content the live entry with `kind` null;
- **a latest version whose content equals the live entry**: nothing is written;
- **a latest version whose content differs** (a write of an older image without a version): one version of op
  BASELINE with cause RECONCILE, as for any drifted record;
- **family-derived entries** have a `FAMILY_*` kind, never null, so none is counted here, and the job still skips them;
- **deleted entries** (a version whose row is gone) are handled as before, by kind or not: a DELETE version (cause
  RECONCILE) when their latest version isn't a DELETE or ARCHIVE (`goneIds` reads the row by id, whatever its kind).

A chunk that fails (a user's change raced it) is logged and left for the next start; the lazy baseline covers the gap.

## Read-only check the HIST-4 deploy ran: the versions V26 attributes (HIST-4 round e-2, D-1417, 2026-12-01)

The HIST-4 deploy ran this on 2026-12-02, read only. Before the deploy, on the schema without V26: `versions V26
attributes to the importer 0, records not drifted yet 136`, all 136 in ledger 229. After it: 0 and 0. It counts what D-1417 repairs, per ledger (the ledger's id and type only, no name):
the versions V26 attributes to the importing member (a family record's second version, op BASELINE, cause RECONCILE,
no actor, whose content is its first version's, a CREATE by an import without a reference, plus the reference and
nothing else; one per record), and the records not drifted yet (a family record that holds a reference while its only
version is such a CREATE), whose drift the new image versions as the importer's at their next write or the baseline
job at its first start (`HistoryService.importDrift`, which also compares the contents, so the second number is an
upper bound). That second number stays non-zero after V26 (and after its manual re-run below) by design: those records
have no drift version to attribute until they are written. The first line is the totals, also when they are 0; then
one line per ledger that has any. Tried on a
throwaway local `postgres:17-alpine` migrated by the repository's migrations (V1 to V25), as `finance_checks` with
`default_transaction_read_only = on`, seeded with three such versions in two ledgers and six look-alikes (a record made
by hand, a drift with a date change too, a V19 baseline first, a reference changed, a drift after a later version): it
printed `versions V26 attributes to the importer 3, records not drifted yet 0`, `ledger 101 SHARED: versions V26
attributes 2, records not drifted yet 0` and `ledger 102 SHARED: versions V26 attributes 1, records not drifted yet 0`,
and V26 applied there answered `UPDATE 3`, the same three versions and nothing else. Tried again in round e-3
(2026-12-01) on a fresh throwaway `postgres:17-alpine` migrated V1 to V25 (the files applied in order with `psql`), as
`finance_checks` with `default_transaction_read_only = on`, seeded in two family budgets (ids 2 and 3) with one
version V26 attributes (budget 2), two records not drifted yet (one per budget: an import's CREATE without the
reference its only version, the live row holding the reference), and look-alikes that count in neither: a record made
by hand (CREATE, cause EDIT) holding a reference with no second version, an import's record whose drift changes the
date too, and an archived import's record (reference NULL). It printed:

```text
versions V26 attributes to the importer 1, records not drifted yet 2
ledger 2 SHARED: versions V26 attributes 1, records not drifted yet 1
ledger 3 SHARED: versions V26 attributes 0, records not drifted yet 1
```

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "WITH v26 AS (SELECT v.ledger_id FROM app.record_version v JOIN app.record_version c ON c.ledger_id = v.ledger_id AND c.record_type = 'FAMILY_RECORD' AND c.record_id = v.record_id AND c.seq = 1 AND c.op = 'CREATE' AND c.cause = 'IMPORT' AND c.actor_member IS NOT NULL AND c.content -> 'externalRef' IS NULL WHERE v.record_type = 'FAMILY_RECORD' AND v.seq = 2 AND v.op = 'BASELINE' AND v.cause = 'RECONCILE' AND v.actor_member IS NULL AND jsonb_typeof(v.content -> 'externalRef') = 'string' AND v.content - 'externalRef' = c.content), later AS (SELECT r.ledger_id FROM app.family_record r JOIN app.record_version c ON c.ledger_id = r.ledger_id AND c.record_type = 'FAMILY_RECORD' AND c.record_id = r.id AND c.seq = 1 AND c.op = 'CREATE' AND c.cause = 'IMPORT' AND c.actor_member IS NOT NULL AND c.content -> 'externalRef' IS NULL WHERE r.external_ref IS NOT NULL AND NOT EXISTS (SELECT 1 FROM app.record_version x WHERE x.ledger_id = r.ledger_id AND x.record_type = 'FAMILY_RECORD' AND x.record_id = r.id AND x.seq > 1)) SELECT line FROM (SELECT 0 AS n, 0 AS l, 'versions V26 attributes to the importer ' || (SELECT count(*) FROM v26) || ', records not drifted yet ' || (SELECT count(*) FROM later) AS line UNION ALL SELECT 1, g.ledger_id, 'ledger ' || g.ledger_id || ' ' || l.type || ': versions V26 attributes ' || count(*) FILTER (WHERE g.k = 'v') || ', records not drifted yet ' || count(*) FILTER (WHERE g.k = 'r') FROM (SELECT ledger_id, 'v' AS k FROM v26 UNION ALL SELECT ledger_id, 'r' FROM later) AS g JOIN app.ledger l ON l.id = g.ledger_id GROUP BY g.ledger_id, l.type) AS lines ORDER BY n, l" </dev/null
```

## Re-running V26 by hand after a rollback below it (HIST-4 round e-3, D-1428, 2026-12-01)

**When.** Only if production was rolled back below V26 (to an image before HIST-4 round e-2) and later upgraded again,
and the read-only count of the section above, run after that upgrade, prints a non-zero "versions V26 attributes"
figure. Flyway runs V26 once: an image before it, running in between, versions the drift of a record imported before
D-1413 as nobody's again (op BASELINE, cause RECONCILE, no actor), at that record's next write or at its baseline job,
and the new upgrade doesn't run V26 again. Such a version reads as another member's change (D-1308, D-1386), so that
record's version restore is refused with `FAMILY_CHANGED_BY_OTHER`, and a book restore keeps it as KEPT_OTHER_MEMBER.

**What it repairs.** Exactly what V26 repaired, with V26's own statement: a family record's second version, op BASELINE,
cause RECONCILE, no actor, whose first version is a CREATE by an import (cause IMPORT, an actor) without a reference, and
whose content is that CREATE's plus the reference and nothing else. That covers records not drifted yet at the first
upgrade whose drift the old image wrote meanwhile, and records the old image imported meanwhile (its import creates
them without the reference and stamps it without a version) once their drift is written. **What it doesn't.** A drift
written as a version other than the second (a later version came first), a drift with any other difference (a write
of the old image that changed a field too), a record whose content format changed between its two versions (15.17),
and records not drifted yet: those need nothing here, the new image's `HistoryService.importDrift` attributes their
drift when it is written. It changes no content, hash, revision or time, only `actor_kind`, `actor_member`, `cause`
and `cause_batch`, and matches nothing a second time.

**Who.** The operator, on the server, as the database role `finance` (the owner of `app.record_version`: disabling a
trigger needs the table's owner; `finance_checks` is read only and can't). It changes state: never run as a test; it
was checked only on a throwaway local container (below).

Step 1, a fresh backup and its restore test (the block of 10.2 and 12.2, with `last-success` as in OPS-6's B5):

```bash
# On the server: a fresh dump and its restore test first
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && cat /var/backups/pg/finance/last-success && pg-restore-test finance </dev/null && ls -l /var/backups/pg/finance/ | tail -n 3
```

You should see `last_success=` a time just now, the restore test's table with every line `ok`, `PASS`, and the newest
dumps. **Note the newest dump's name** (`finance-<date>T<hhmm>Z.dump`, the time in UTC): it is the way back if step 3
goes wrong (the runbook's "Restore from a backup"). A `MISMATCH`: run the block again (someone wrote between the dump
and the test); twice, or any other failure (no `PASS`, a failed unit): STOP, change nothing, send the output to the PM.

Step 2, the count before: run the read-only block of the section above ("Read-only check the HIST-4 deploy ran: the versions V26 attributes") and keep its output. Step 3, the statement: one transaction (`-1`), stopped at the
first error (`ON_ERROR_STOP`), so it fails as a whole and leaves the trigger enabled if anything fails. Its first
statement, `SET LOCAL lock_timeout = '5s'`, bounds the wait for the table's lock: `ALTER TABLE … DISABLE TRIGGER` waits
for every open write of `record_version` and, while it waits, queues every later read and write of it behind it. It
prints `SET`, `ALTER TABLE`, `UPDATE <n>`, `ALTER TABLE`, where `<n>` must equal the "versions V26 attributes to the
importer" figure of step 2:

```bash
# On the server: changes state (attributes the versions to the importer)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -1 -U finance -d finance -c "SET LOCAL lock_timeout = '5s'" -c "ALTER TABLE app.record_version DISABLE TRIGGER record_version_immutable" -c "UPDATE app.record_version v SET actor_kind = 'IMPORT', actor_member = c.actor_member, cause = 'IMPORT', cause_batch = c.cause_batch FROM app.record_version c WHERE v.record_type = 'FAMILY_RECORD' AND v.seq = 2 AND v.op = 'BASELINE' AND v.cause = 'RECONCILE' AND v.actor_member IS NULL AND c.ledger_id = v.ledger_id AND c.record_type = 'FAMILY_RECORD' AND c.record_id = v.record_id AND c.seq = 1 AND c.op = 'CREATE' AND c.cause = 'IMPORT' AND c.actor_member IS NOT NULL AND NOT c.content ? 'externalRef' AND jsonb_typeof(v.content -> 'externalRef') = 'string' AND v.content - 'externalRef' = c.content" -c "ALTER TABLE app.record_version ENABLE TRIGGER record_version_immutable" </dev/null
```

`SET LOCAL` lasts only to the end of its transaction, so the timeout covers the `ALTER TABLE` only because `-1` runs
all four statements in one transaction: without `-1` psql runs each `-c` in a transaction of its own, PostgreSQL
answers `WARNING:  SET LOCAL can only be used in transaction blocks`, and the `ALTER TABLE` waits without a limit.
Never drop `-1`. (Checked in a throwaway `postgres:17-alpine`: without `-1`, `SET LOCAL lock_timeout = '5s'` then
`SHOW lock_timeout` printed that warning and `0`; with `-1`, `5s`.)

`ERROR:  canceling statement due to lock timeout`: a write held the table for more than 5 seconds; nothing changed
(the transaction rolled back), and step 3 may be run again later, with step 2 first. Any other error: nothing changed
either; send the output to the PM.

Step 4, the count after: the same read-only block again; "versions V26 attributes" must be 0. "Records not drifted yet"
stays as it was, by design: this statement doesn't touch them (they have no drift version yet), and the new image
attributes each one's drift when it is written (`HistoryService.importDrift`); the figure falls only as those records
are written or the baseline job runs. Then check the trigger is back, read only:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT tgname, tgenabled FROM pg_trigger WHERE tgname = 'record_version_immutable'" </dev/null
```

It must print `record_version_immutable|O`. Checked on throwaway local `postgres:17-alpine` containers (V1 to V25):
- on the seed of the section above, the three statements with a failing `SELECT 1/0` before the last printed
  `UPDATE 1`, `ERROR:  division by zero`, exit 1, and left 0 versions changed and the trigger `O`; the command
  without `lock_timeout` printed `ALTER TABLE`, `UPDATE 1`, `ALTER TABLE`, exit 0, and the count after it printed
  `versions V26 attributes to the importer 0, records not drifted yet 2` (per budget `0, 1` and `0, 1`);
- with one such version and a second session holding `ROW EXCLUSIVE` on `app.record_version` (as an open write does),
  the command as written printed `SET`, `ERROR:  canceling statement due to lock timeout`, exit 1, the version still
  `RECONCILE` and the trigger `O`; after that session ended, the same command printed `SET`, `ALTER TABLE`,
  `UPDATE 1`, `ALTER TABLE`, exit 0, the version `IMPORT` and the trigger `O`. (A session that only reads,
  `ACCESS SHARE`, doesn't block `DISABLE TRIGGER`.)

## Archived deploy checklists and history

Deployed stages' records live in [docs/runbook-archive/](../docs/runbook-archive/), moved verbatim (D-1447). What stays here is set by D-1448; `deploy/tests/runbook-test.sh` keeps this file under its size limit and checks its links (D-1449). With each recorded deploy, the stage's checklist and any row beyond the newest 12 move there, and a step 12 run replaces its figures and archives the old ones.

| Stage or section | Date | Commit | Archive |
| --- | --- | --- | --- |
| HIST-1's deploy checklist with the suite | 2026-11-18 | `2ba4902` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#hist-1s-deploy-checklist-with-the-suite) |
| PERF-1 and WEB-1's deploy checklist with the suite | 2026-11-18 | `d44df66` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#perf-1-and-web-1s-deploy-checklist-with-the-suite) |
| OPS-6b's deploy checklist with the suite | 2026-11-17 | `87b758d` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ops-6bs-deploy-checklist-with-the-suite) |
| OPS-6's deploy checklist with the suite | 2026-11-17 | `d6f6f36` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ops-6s-deploy-checklist-with-the-suite) |
| OPS-5's deploy checklist with the suite | 2026-11-17 | `132670e` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ops-5s-deploy-checklist-with-the-suite) |
| OPS-4's deploy checklist | 2026-11-16 | `auth_server 3c7b6ba` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ops-4s-deploy-checklist) |
| BATCH-1's deploy checklist with the suite | 2026-11-16 | `7fae522` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#batch-1s-deploy-checklist-with-the-suite) |
| UX-19's deploy checklist with the suite | 2026-11-15 | `d9cf51f` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ux-19s-deploy-checklist-with-the-suite) |
| UX-18's deploy checklist with the suite | 2026-11-14 | `6296e69` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ux-18s-deploy-checklist-with-the-suite) |
| IMP-1's deploy checklist with the suite | 2026-11-14 | `0c1bfb6` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#imp-1s-deploy-checklist-with-the-suite) |
| UX-17's deploy checklist with the suite | 2026-11-14 | `388c90a` | [checklists-UX-17-to-HIST-1.md](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ux-17s-deploy-checklist-with-the-suite) |
| UX-16's deploy checklist with the suite | 2026-11-13 | `28c0cee` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-16s-deploy-checklist-with-the-suite) |
| UX-15's deploy checklist with the suite | 2026-11-13 | `56c51bb` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-15s-deploy-checklist-with-the-suite) |
| UX-13's deploy checklist with the suite | 2026-11-12 | `a406090` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-13s-deploy-checklist-with-the-suite) |
| UX-12's deploy checklist with the suite | 2026-11-12 | `79125a8` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-12s-deploy-checklist-with-the-suite) |
| UX-11's deploy checklist with the suite | 2026-11-12 | `136e5c2` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-11s-deploy-checklist-with-the-suite) |
| UX-10's deploy checklist with the suite | 2026-11-12 | `1edc62c` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-10s-deploy-checklist-with-the-suite) |
| UX-9's deploy checklist with the suite | 2026-11-11 | `1417b8f` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-9s-deploy-checklist-with-the-suite) |
| UX-8's deploy checklist with the suite | 2026-11-11 | `2e34237` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-8s-deploy-checklist-with-the-suite) |
| UX-7's deploy checklist with the suite | 2026-11-10 | `3d1fcb0` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-7s-deploy-checklist-with-the-suite) |
| UX-6's deploy checklist with the suite | 2026-11-09 | `628a255` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-6s-deploy-checklist-with-the-suite) |
| UX-5's deploy checklist with the suite | 2026-11-09 | `18b86d0` | [checklists-UX-5-to-UX-16.md](../docs/runbook-archive/checklists-UX-5-to-UX-16.md#ux-5s-deploy-checklist-with-the-suite) |
| UX-4's deploy checklist with the suite | 2026-11-08 | `737af9d` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ux-4s-deploy-checklist-with-the-suite) |
| UX-3's deploy checklist with the suite | 2026-11-08 | `7bacaf0` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ux-3s-deploy-checklist-with-the-suite) |
| UX-2's deploy checklist with the suite | 2026-11-07 | `3b2206a` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ux-2s-deploy-checklist-with-the-suite) |
| D4c's deploy checklist with the suite | 2026-11-07 | `df402d0` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#d4cs-deploy-checklist-with-the-suite) |
| UX-1's deploy checklist with the suite | 2026-11-05 | `9e7aa87` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ux-1s-deploy-checklist-with-the-suite) |
| OPS-3's deploy checklist | 2026-10-27 | `b899e3a` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ops-3s-deploy-checklist) |
| D4b's deploy checklist with the suite | 2026-10-26 | `9af167d` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#d4bs-deploy-checklist-with-the-suite) |
| D4a's deploy checklist with the suite | 2026-10-25 | `1fa5043` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#d4as-deploy-checklist-with-the-suite) |
| D3e's deploy checklist with the suite | 2026-10-25 | `b3013d2` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#d3es-deploy-checklist-with-the-suite) |
| D3c's deploy checklist with the suite | 2026-10-24 | `2cfeec0` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#d3cs-deploy-checklist-with-the-suite) |
| D3b-accept's deploy checklist with the suite | 2026-10-13 | `1d3b811` | [checklists-D3b-accept-to-UX-4.md](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#d3b-accepts-deploy-checklist-with-the-suite) |
| D3b's deploy checklist with the suite | 2026-10-12 | `694fa3f` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#d3bs-deploy-checklist-with-the-suite) |
| F8f's deploy checklist with the suite | 2026-10-12 | `fe35e26` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#f8fs-deploy-checklist-with-the-suite) |
| F8e's deploy checklist with the suite | 2026-10-08 | `39e6e61` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#f8es-deploy-checklist-with-the-suite) |
| F8d's deploy checklist with the suite | 2026-10-07 | `05397a7` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#f8ds-deploy-checklist-with-the-suite) |
| F8c's deploy checklist with the suite | 2026-10-07 | `b6258f6` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#f8cs-deploy-checklist-with-the-suite) |
| F8's deploy checklist with the suite | 2026-10-06 | `bfb8cc6` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#f8s-deploy-checklist-with-the-suite) |
| OPS-2b's deploy checklist with the suite | 2026-10-05 | `8d75f83` | [checklists-OPS-2b-to-D3b.md](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#ops-2bs-deploy-checklist-with-the-suite) |
| "Deployed revisions": older rows | 2026-09-28 to 2026-11-15 | in each row | [deployed-revisions-2026-09-28-to-2026-11-15.md](../docs/runbook-archive/deployed-revisions-2026-09-28-to-2026-11-15.md#deployed-revisions) |
| "Deployed revisions": FX-1's row | 2026-11-15 | `3a59219` | [deployed-revisions-fx-1-2026-11-15.md](../docs/runbook-archive/deployed-revisions-fx-1-2026-11-15.md#deployed-revisions) |
| "Production now": older blocks | to 2026-11-17 | in each block | [production-now-to-2026-11-17.md](../docs/runbook-archive/production-now-to-2026-11-17.md#production-now) |
| Step 12's figures: 2026-11-13 | 2026-11-13 | `388c90a` | [step-12-figures-2026-09-to-2026-11-13.md](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#step-12s-figures-2026-11-13) |
| Step 12's figures: October 2026 | 2026-11-05 | `b899e3a` | [step-12-figures-2026-09-to-2026-11-13.md](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#step-12s-figures-october-2026) |
| Step 12's figures: September 2026 | 2026-10-24 | `2cfeec0` | [step-12-figures-2026-09-to-2026-11-13.md](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#step-12s-figures-september-2026) |
| D3e's rehearsal from B3 (September again) | 2026-10-24 | - | [step-12-figures-2026-09-to-2026-11-13.md](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#d3es-rehearsal-from-b3-september-again) |
| D4b's rehearsal from D-251's dump (September again, one file) | - | - | [step-12-figures-2026-09-to-2026-11-13.md](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#d4bs-rehearsal-from-d-251s-dump-september-again-one-file) |
| D4c's rehearsal from production's dump (October again) | 2026-11-07 | - | [step-12-figures-2026-09-to-2026-11-13.md](../docs/runbook-archive/step-12-figures-2026-09-to-2026-11-13.md#d4cs-rehearsal-from-productions-dump-october-again) |

## Deploying with deploy.sh

Since OPS-1 (2026-10-02), a deploy is one command on the server, `deploy/deploy.sh run <commit> <stage>`. It does
what the F5 and F6a checklists did by hand, in their order and mostly with their commands, prints every step, keeps
everything it printed in a run folder, and stops at the first check that fails. It never rolls back by itself: after
a failure it prints the command of [Roll back with rollback.sh](#roll-back-with-rollbacksh), and you decide.
[Update the app](#update-the-app), by hand, stays as the fallback for when the script itself is at fault.

Each stage's deploy checklist (CLAUDE.md, "Deploy checklists") names the commit and the stage, and since QA-1 runs
the end-to-end suite in place of browser checks and a smoke test by hand (step 3), naming anything it couldn't
automate. The stage's `deploy/checks/<stage>.sql` and `<stage>.expected` are in the commit.

**1. On the laptop: check main.** It changes nothing on the server or on GitHub (the pull only fast-forwards the
laptop's `main`); the owner works on `main` only (D-1529), and CI starts with his push of `main`:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && git pull --ff-only && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s' && test "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" && echo HEAD-IS-ORIGIN-MAIN
```

You should see: on `main`, the pull fast-forwarded or `Already up to date.`, then HEAD's hash and subject, the hash
being the commit the checklist names, then `HEAD-IS-ORIGIN-MAIN`. A failing test (a dirty tree, HEAD not
`origin/main`) prints nothing and ends the chain: no `HEAD-IS-ORIGIN-MAIN`. Then, or if the hash isn't the
checklist's, stop and ask. `deploy.sh` waits for CI, up to 20 minutes, so there's no need to wait here.

`run` deploys only `origin/main` exactly, so the commit the checklist names must be `origin/main` when it runs. No
pull request is merged on GitHub (D-57): its merge commit is a commit no checklist could name before it existed.

**2. On the server: the deploy.** In a root shell on the server with a terminal (a plain `ssh root@2.28.108.199`):
the confirmation is read from the terminal. Paste this block alone, and type each answer after its question: since
F6c, lines that wait at the terminal before a question (a block pasted ahead) are discarded, never taken as answers;
the script of F6b and before took them. The block asks for the commit and the stage, as the checklist names them:

```bash
# On the server
cd /opt/finance-tracker && IFS= read -r -p 'Commit to deploy: ' commit && IFS= read -r -p 'Stage: ' stage && deploy/deploy.sh run "$commit" "$stage"
```

It prints each step under a `==` heading:

| Step | What it does | You should see |
| --- | --- | --- |
| 1.1 | The tools it needs, and the terminal; since F8f (D-126) and F8f-fix (D-128, D-131) a scheduled shutdown (`/run/systemd/shutdown/scheduled`) less than 2 hours away, or whose time has passed, REFUSES the run here, as does that file when it can't be parsed; one at least 2 hours away is named with its distance and the run goes on | `Tools present: …`, then `Scheduled shutdown: none (/run/systemd/shutdown/scheduled doesn't exist)`, or `Scheduled shutdown: a reboot at …, in 21h 49m (…)` and `The scheduled shutdown is at least 2 hours away: the deploy goes on (D-131)` |
| 1.2 | The clone on `main` without changes, `.env` present, the running images, the last good deploy (from F6c with its status, its newest line in `history`), and (from F6b) the read-only role of the checks. Since OPS-2 (defect 4) the image store, the platform and each image's content identity, compared with the last good deploy's by content: the same ID, or `INFO` for another ID with the same content (a rebuild); a content that can't be read is REFUSED, with nothing changed | `HEAD: …`, `Running images: …`, `Image store: containerd, platform linux/amd64; content: …`, `Last good deploy: …`, `Its status, its newest line in the history: …`, `api: the recorded image, …` (or `INFO api: another image ID with the recorded content: …`), `The running images are the last good deploy's content`, `The checks run as finance_checks: superuser=false read_all_data=true writes=0 read_only=true` |
| 1.3 | `git fetch`; the commit must be `origin/main` and a fast-forward of `HEAD`; a commit the clone doesn't have says to push it from the laptop first. Since OPS-2 (D-42) the commit that already runs, after its clean finish, is REFUSED here, before CI, any backup and any image, naming `verify` and `switch`; after a stop or a finish that didn't pass it may run again, and step 3.2 then leaves `:previous` and `/root/finance-tracker.previous` as they are | the commits (`git log --oneline HEAD..<commit>`), the migrations added and the files changed under `deploy/`, as the checklist names them |
| 1.4 | `deploy/finance.caddy`, the postgres service (since OPS-3 with the compose file's extension blocks, `x-logging`, which it merges in, D-281) and `postgres-init.sh` unchanged | `deploy/finance.caddy and the postgres service unchanged` |
| 1.5 | CI's check runs of the commit, through GitHub's API: since OPS-3 (D-280) only those of the runs of `.github/workflows/ci.yml` (its list of runs of the commit, then each run's check suite), never the monitor's or "CI on Ubuntu 26.04"'s | one line per check run, then `CI: N check runs, every one completed with success (…)`; while CI runs, `CI still runs; checking again in 60 s` |
| 1.6 | The stage's check files in the commit | `deploy/checks/<stage>.sql and <stage>.expected are in …` |
| 1.7 | The numbers before (`deploy/checks/numbers.sql` of the running commit) | one `key=count` line per table, as before the last deploy unless users signed up or wrote since |
| 1.8 | A fresh backup, then the restore test; since OPS-2 (D-43) a copy of that dump in the run folder, mode 600, its name, size and SHA-256 in the run's `meta` | `Dump finance-….dump, … bytes, written at …, SHA-256 …`, the restore test's table, `PASS`, `The before-dump preserved as /var/lib/finance-deploy/runs/…/finance-….dump (mode 600, … bytes, SHA-256 …)` |
| 2 | The confirmation | the commit and its commits; type the commit's first 7 characters, or anything else to stop with nothing changed |
| 3.1 | `git merge --ff-only <commit>`, under `umask 022` since F7b, so the files it writes are 644 | `Fast-forward` and the files |
| 3.2 | The running images, if they are the last good deploy's content (since OPS-2: by content, from whichever image still holds it, since the containerd store deletes a manifest list no tag names), tagged with its commit and as `:previous`; tags older than the last three revisions removed | `kept as :<commit> and :previous` |
| 3.3, 3.4 | `docker compose build api`, `build web`, `up -d --no-deps api web` | `Image … Built`, the containers started (a container whose image is the same stays as it is) |
| 3.5 | Health, 60 × 5 s, as before | `api: healthy, web: healthy`, then `docker compose ps` and the prune |
| 3.6 | (F7b) The pages through the public address, as users reach them, Caddy included: `/` with `<div id="root">`, `/privacy` and `/privacy.html` with `<h1>Privacy policy</h1>`, both favicons, each 200 (the list is `PAGES` in `deploy/common.sh`, the host the site block's of `deploy/finance.caddy`) | one line per page, then `Pages: 5 of 5 as expected through https://app.finance-nl.com` |
| 3.7 | (OPS-5, D-940) The build cache's bound, once 3.6's pages passed, best effort: `timeout 300 docker builder prune -f --filter until=72h --reserved-space 3GB`, with `df -h /` before and after; a failure or a timeout only warns, and a failed deploy never reaches it. It takes effect from the deploy after the one that brings it (a run executes the script the clone had before its merge); `deploy/deploy.sh prune-cache` does the same by hand | `Disk before: …`, `Build cache: pruned (used more than 72h ago, 3GB kept): Total: <size>`, `Disk after: …`; the summary's `Build cache:` line |
| 4.1 | Flyway's latest row against the commit's highest migration, and its log line | `Latest row: 9 family invites true; the highest migration …: V9`, the line `Schema "app" is up to date…` (or `Migrating schema`, `Successfully applied`), and `Started: …` |
| 4.2 | The D-25 line against `FAMILY_LEDGERS_ENABLED` as production sets it (absent means off) | `Logged: "Family ledgers (D-25): off; the family endpoints answer 404" at …` |
| 4.3 | The numbers after, the same text as before. One exception (D-1455): `record_versions` alone may have grown, which the api's history baseline job does after its start; a decrease, or a difference in any other number, stops | `The same numbers`, or the diff and `record_versions grew by <n>, every other number the same: information, not a stop (D-1455)` |
| 4.4 | The stage's checks against `<stage>.expected` | the check's lines, `The stage's checks as expected` |
| 4.5 | `deploy/pg-backup/finance.conf`, installed if it changed | `finance.conf: not installed (unchanged)`, or `installed …` |
| 4.6 | A fresh backup, then the restore test; since OPS-2 (D-43) first a wait while a dump written now would get the before-dump's name (pg-backup names dumps by the UTC minute), then a check that the names differ and the preserved copy still has its SHA-256 | perhaps `Waiting for the next minute: …`, then `PASS` and `The dumps: before …, after …; the preserved copy as recorded (SHA-256 …)` |
| 5 | The summary | the text for [Deployed revisions](#deployed-revisions), then `Left for you: …` |

**3. The browser checks and the smoke test: the end-to-end suite** (QA-1, D-51; [e2e/README.md](../e2e/README.md)).
Since QA-1 they are `npm run e2e:prod`, on the laptop, from `main` at the deployed commit (D-1529), with the family
switch as it is after the deploy (`on` or `off`); type `E2E PROD` at its question:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && test "$(git rev-parse HEAD)" = <the deployed commit, in full> && cd e2e && nvm use && npm ci && E2E_FAMILY=<on|off> E2E_APEX_LIVE=1 npm run e2e:prod
```

The two tests print nothing when they pass. If the tree isn't clean or HEAD isn't the deployed commit, one fails and
the chain ends there: `nvm` and the suite never start. Then stop and ask (also when `main` has moved past it); don't check out the commit detached (if that is ever
needed, `git checkout main` afterwards, so the next task doesn't start on a detached HEAD).

`E2E_APEX_LIVE=1` (D-1528): without it the apex spec (15, 3 tests) skips. The DNS of finance-nl.com and www is live
since WEB-1 (2026-11-18); HIST-1's run of 2026-11-18 had it and apex passed 3, but the command written since lacked
it, so HIST-2's, HIST-3's, HIST-4's and HIST-5's runs skipped apex.

Paste the summary it ends with, from `===== E2E summary =====` to the password search's line, into the chat. Then go
to step 4. Checks by hand the stage's checklist names as not automated come in step 5, after `finish`; only
read-only looks that don't sign in may come before it.

Family acceptance (HIST-3) needs no setting of its own (D-1523): the run finds it out from the app, as the pages do, by
asking each budget it creates for its pending summary (`GET /api/family-ledgers/<id>/pending`: 200 on, 404 off), and
where it is on the family specs accept the other account's changes before the next one (`catchUp` in
`e2e/family-steps.ts`). The same command passes with acceptance off and on, so `deploy/deploy.sh acceptance on|off`
changes nothing in it. The acceptance spec and the snapshots spec never run in production (D-1149): the stage's
checklist covers them by a check by hand on a test account, in step 5, after `finish`.

**4. On the server: finish**, right after the suite, before any check that signs in (D-1530). Answer both questions
(the browser checks, the smoke test) `yes` only if the summary says `Result: PASSED`: every spec passed, both
accounts' cleanup `deleted`, and the password search 0 hits; otherwise `no`. Paste the block alone, then type the
two answers after their questions. Since F7b it checks the pages first, as step 3.6 does: if one fails, it records
the browser checks as not passed without asking (there is no way to answer yes), and asks only about the smoke test.

```bash
# On the server: only after the end-to-end suite (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

It finishes the latest deployed run (refused runs, refused adopts included, don't count), asks whether the browser
checks and the smoke test passed (only `yes` or `no` counts; anything else asks again), compares the family numbers
with those before the deploy, and prints the final summary with your answers and their times: add it as the row of
[Deployed revisions](#deployed-revisions). It may run again for the same run (an answer was wrong, or the cause is
fixed): the latest answers count in the summary, in `last-good` (`finish=passed …` or `finish=not passed …`) and in
`history` (`good` or `finish-failed`). Not passed ends with `NOT PASSED: …`, exit status 3, and the rollback command.

**5. After finish: the checks by hand** (D-1530). Only once `finish` passed, check by hand what the stage's
checklist names as not automated, each with its reason, and nothing else: those that sign in to production with a
test account (the acceptance and snapshots specs' ground among them, D-1149) and anything that writes. Before
`finish` they would move the numbers `finish` compares (HIST-5's first `finish` failed so, on a family budget created
on a test account during the deploy window). A check that fails goes to the PM, who decides; `finish` isn't run again
for it.

**A page that fails is a `no`** (the lesson of F7's deploy, 2026-10-02). A 403, a 404 or wrong text on any page of
the checklist's browser checks means `no` to the browser checks in `finish`, however well everything else works; and
`deploy.sh switch on` runs only after a `finish` that passed cleanly. F7's `finish` recorded yes while `/privacy`
answered 403, and the switch went on with the published privacy policy unreachable (D-41).

**When it stops.**

- `REFUSED at "<step>": <why>`, then `Nothing changed`: preflight or the confirmation stopped it, before the merge.
  Only the fresh backup of 1.8 may have been taken. Fix the cause, then run the block of step 2 again:
  - `CI for … still runs after 20 minutes` or `GitHub has no check run`: wait for CI, or push. `did not succeed`:
    fix the commit; a cancelled run counts as not succeeded, so run it again on GitHub.
  - `is not origin/main` or `is not a fast-forward of HEAD`: the commit isn't the pushed `main`, or the server's clone
    has a commit of its own (`git log origin/main..HEAD`).
  - `runs already, deployed and finished cleanly` (D-42): there is nothing to deploy. Check what runs with
    `deploy/deploy.sh verify <stage>`; switch the family budget with `deploy/deploy.sh switch on|off`. Before OPS-2
    such a run went through as "Commits: none" and made the running commit its own rollback target.
  - `deploy/finance.caddy changes` or `the postgres service changes`: those stay manual; deploy with
    [Update the app](#update-the-app) and [Change the site file](#change-the-site-file).
  - `has no deploy/checks/<stage>.sql and <stage>.expected`: the commit lacks the stage's checks; add them on the
    laptop.
  - `the restore test did not PASS`: a `MISMATCH` right after someone signed in or wrote; run the block again.
  - `missing on this server: …`, `can't read /dev/tty` (ssh without a terminal), `another deploy.sh or rollback.sh
    holds …`, or `the clone isn't on main` (after a rollback: `git checkout main`): fix that, and run it again.
  - `the read-only role finance_checks is missing or cannot log in`, `finance_checks is a superuser`, `may insert,
    update or delete in …` or `is not as the runbook makes it`: see
    [A read-only role for the deploy checks](#a-read-only-role-for-the-deploy-checks), then run it again.
- `FAILED at "<step>": <why>`, after the merge: the deploy is half done, and the last lines are the exact rollback
  command. Nothing was rolled back. Since F7b it also says that the site may still work, but the deploy isn't good:
  don't run `finish`, and send the output (the run folder's `log` holds it). Judge first:
  - The pages (3.6): a page answers another status or lacks its text. Open it in a browser, and look at
    `cd /opt/finance-tracker/deploy/app && docker compose logs --tail 50 web`; a `403` with `Permission denied` is a
    file nginx can't read ([Troubleshooting](#troubleshooting)). The web container can't be fixed by hand: roll back,
    or deploy a fix.
  - Health, Flyway, the D-25 line: the new release doesn't run as it should. Look at
    `cd /opt/finance-tracker/deploy/app && docker compose logs --tail 100 api`, then roll back.
  - The numbers differ: the diff is printed and kept as `numbers.diff` in the run folder. (A growth of `record_versions`
    alone doesn't stop `run`, D-1455; the script can't tell the baseline job's versions from a user's. To check, compare
    the amount with the counts of the api log's `History baseline` line.) Someone signing up or writing
    during the deploy shows up here too; if that explains every line, the release is fine: check it with
    `deploy/deploy.sh verify <stage>`, run the end-to-end suite (step 3), then record it with
    [Adopt the running revision](#adopt-the-running-revision), and note it in the row. Otherwise roll back.
  - The stage's checks differ (`stage.diff`): roll back, unless `<stage>.expected` is what's wrong.
  - The restore test after the deploy: run `systemctl start pg-backup@finance.service && pg-restore-test finance
    </dev/null` again; a `MISMATCH` after activity passes the second time.
  - After fixing the cause, run the deploy again, with the same commit or a newer one. A failed or repeated run never
    replaces the last good deploy's images or its record: the summary then counts the commits from the last good
    deploy.
- `finish` with a `no` or different family numbers: `NOT PASSED`, and the rollback command; judge as above, and run
  `finish` again once the answers are right.

**Where things are.** `/var/lib/finance-deploy/` (mode 700, created by the first run):

- `runs/<UTC time>-<commit>/`, one folder per run: `log` (everything it printed), `meta`, `status` (`refused`,
  `deploying`, `failed`, `deployed`, `finished`, `finish-failed`), `numbers.sql` (the text it ran before and after),
  `numbers-before.txt`, `numbers-after.txt`, `numbers-finish.txt`, `numbers.diff`, `stage-<stage>.sql`,
  `stage-<stage>.expected`, `stage-<stage>.txt`, `stage.diff`, `restore-test-before.txt`, `restore-test-after.txt`,
  `summary.txt`, and since OPS-2 (D-43) the before-dump's copy, `finance-<UTC minute>.dump`, mode 600, whose name,
  size, SHA-256 and path `meta` holds (`before_dump`, `before_dump_size`, `before_dump_sha256`,
  `before_dump_copy`). A run refused at its confirmation keeps its copy too. A rollback's folder is `<UTC time>-rollback-<commit>/`, an adoption's `<UTC time>-adopt-<commit>/`
  (status `adopted`, or `refused`), and (F7) a switch's `<UTC time>-switch-on/` or
  `<UTC time>-switch-off/` (status `switch-on`, `switch-off`, `switching`, `failed` or `refused`; no
  `stage-*` or restore-test files, since it changes no migration and takes no backup).
- `last-good`: the commit, time and image IDs of the last good deploy, and how it became one (`source`: `baseline`,
  `deploy`, `rollback`, `adopt`), and since F6c `finish`, its finish's latest answer. `history`: one line per event
  (`baseline`, `good`, `finish-failed`, `rolled-back-from`, `rollback-to`, `adopted`, and since F7 `switch-on`,
  `switch-off`); a commit's status is its newest line (F6c), and a finish that passes adds `good`. Both are written by
  the scripts only; F6b's scripts read what OPS-1's wrote, F6c's what F6b's wrote.
- `contents` (OPS-2): one line per image ID the scripts have seen, `<image ID> <content identity>`, so that an ID's
  content is known after the image store deleted it; `last-good` also holds `api_content` and `web_content` since
  OPS-2 (a `last-good` without them, as `4510003`'s scripts wrote it, gets them worked out from the image, or from the
  container that runs it).
- The images: `finance-tracker-api:<commit>` and `finance-tracker-web:<commit>` for the last three revisions, and
  `:previous` for the last good deploy's, whose commit `/root/finance-tracker.previous` names, as
  [Update the app](#update-the-app) did. The lock: `/run/lock/finance-deploy.lock`.

**The preserved dumps** (D-43, decided by the PM after 2026-10-03, when the after-dump of 09:23:38Z replaced the
before-dump of 09:23:18Z: pg-backup names a dump by its UTC minute). Each run past step 1.8 keeps a copy of its
before-dump, about 1.5 MB today, which `rollback.sh` names when it refuses to go back below V7 (D-22): that copy is
the dump to restore. Nothing prunes them. Prune by hand, keeping at least the copies of the last three deploys and
of every deploy that added a migration. List them first, oldest first:

```bash
# On the server (read only)
ls -ltr --time-style=+%FT%TZ /var/lib/finance-deploy/runs/*/finance-*.dump; du -sh /var/lib/finance-deploy/runs
```

Then remove one copy at a time with `rm -i` and its full path, typed from that list, never a pattern; the run folder
and its other files stay.

**Image identity** (OPS-2, defect 4). In Docker's containerd image store, which production uses, an image's ID is the
digest of a manifest list, and BuildKit's attestations make a new one at every build, also of the same content
(api `6d6f35b8…`, `4517bb90…`, `a4e0c660…`, `bb3bdef3…`, all with the config `03ecad3b…`); the list that a tag no
longer names is deleted, even while a container runs it, and `docker tag` of its ID fails. Compose recreates a
container only when its manifest changed, so a rebuild of the same content leaves it running, while anything that
recreates it (a `switch`) starts it from the newer `:latest`. Since OPS-2 the scripts compare images by their content
identity: the platform manifest's digest in the containerd store (it names the config digest and every layer's), the
image ID, which is the config digest, in the classic store, read as `docker image inspect --platform <os/arch>` and a
container's `ImageManifestDescriptor`. Another ID with the same content is `INFO`; a content that can't be read is
never taken as the same.

**Checking at any time, read only:** `cd /opt/finance-tracker && deploy/deploy.sh verify <stage>` prints whether the
read-only role is as this runbook makes it (without it, a problem, and the database's checks below are skipped), the
images (since OPS-2: the store, each running image's ID and content identity against `last-good`'s; other content or
an unknown one is a problem, another ID with the same content `INFO`), the health of api and web, the pages of step 3.6 (since F7b; a page that fails is a problem), Flyway's latest row against the highest migration, the stage's checks against `<stage>.expected`, the
D-25 line (a warning if it is no longer in the retained log), and the numbers, then `verify <stage>: OK` or the
problems. Since OPS-5 (D-941) the numbers are followed by a comparison with the numbers after the newest run in
`/var/lib/finance-deploy/runs` that left any (`same as the last run`, or `key: was X, now Y` for each that differs): it is
information, never a problem and never a stop, since the users' own use changes the numbers. It takes no backup and changes nothing.

**What the server needs:** `git`, `docker` with its Compose plugin, `flock`, `curl`, `python3`, `systemctl`,
`pg-restore-test` (the auth server's `deploy/backup/install.sh server`), `install`, `diff` and `paste`, which step 1.1
checks and names when one is missing; a terminal; HTTPS to `api.github.com` (unauthenticated: 60 requests an hour
from the server's address, one a minute while CI runs) and, since F7b, to the site itself (`https://app.finance-nl.com`,
through the server's public address, as the api reaches Keycloak); `/var/lib` for the state folder and `/run/lock`; and from F6b
the database role `finance_checks` ([A read-only role for the deploy checks](#a-read-only-role-for-the-deploy-checks)).
Every check, the numbers and Flyway's row are read as that role, through `docker compose exec -T postgres psql -U
finance_checks`, with read-only transactions asked for by `PGOPTIONS` too, as before F6b; `deploy.sh`, `finish`,
`verify` and `rollback.sh` stop without it (before F6b they read as `finance`).

**File modes** (F7b). The scripts run under `umask 077`, which keeps the state folder, the run folders and the copies
of `.env` to root; only the git commands that write the working tree (the merge, and `rollback.sh`'s checkout) run
under `umask 022`, so the files they write are 644, as an interactive root shell's checkout gives. Before F7b they wrote
the files a deploy changed as 600, and F7's web image held `privacy.html` that way (403). The web image no longer
depends on the clone's modes either (`frontend/Dockerfile`). A deploy runs the script of the commit the clone is at
when it starts (bash reads it before the merge): F7b's own deploy runs `f0425c0`'s, whose merge still writes F7b's
changed files as 600 and which has no page step; F7b's `finish`, `verify` and `rollback.sh` are F7b's own, and the
next deploy after F7b is the first whose merge writes 644.

**The first run** finds no `last-good`: it says so, and once you confirm, it records `HEAD` with the running images as
the last good deploy (`baseline` in `history`). For F6b that is OPS-1's commit with the images built from `c26cff6`,
the same application code.

**After a manual deploy** with [Update the app](#update-the-app), `deploy.sh`'s record is behind: its next run would
take the running images for a failed run's and tag nothing, and `rollback.sh` would offer the last deploy that
`deploy.sh` made. Once the manual deploy has passed its checks, record it with
[Adopt the running revision](#adopt-the-running-revision) (F6b).

**Decided after OPS-1's review** (2026-10-02, by the PM; built in F6b, as the sections below say):

- The exception in CLAUDE.md's "Production safety" for these scripts stays. Read-only becomes a property of a database
  role rather than of `PGOPTIONS`: the checks and the numbers run as the role `finance_checks` (no superuser, a member
  of `pg_read_all_data`, `default_transaction_read_only` set on the role, no password), created once by a command of
  this runbook; preflight and `verify` refuse without it.
- A cancelled CI run refuses the deploy, as built: it counts as not succeeded.
- A stop the owner judges harmless (for example numbers changed by users' activity during the deploy) and a manual
  deploy are both closed with `deploy.sh adopt`, which records the running revision as the last good deploy and
  changes nothing else.

## Apply a new Postgres image with db-image (OPS-6, D-939, D-945 to D-947)

`deploy.sh run` refuses any change of the `postgres` service: its container holds the database and both stacks'
volumes live on this host. A new **minor** release of the same major (17.11 to 17.12) is applied by its own command, in
its own window:

```bash
# On the server (the checklist alone says when)
cd /opt/finance-tracker && deploy/deploy.sh db-image <commit>
```

**What the commit may hold.** In `deploy/app/` only `docker-compose.yml`, and in it only the postgres service's image
line, `postgres:<major>.<minor>@sha256:<digest>`, a newer minor release of the same major (a new major needs a dump and a
restore). Outside `deploy/app/` only what is never deployed: `docs/`, `e2e/`, `scripts/`, `.github/`, `deploy/tests/`,
`deploy/checks/` (but not `numbers.sql`, which `run` reads from the clone), `deploy/RUNBOOK.md`, the root compose files,
`change_log.mdx` and a `*.md` of the root. `backend/` and `frontend/` (what the api and the web are built from),
`deploy/*.sh`, `deploy/finance.caddy` and `deploy/pg-backup/` are deployed or installed, so a commit that changes them is
refused: the api and the web are neither rebuilt nor recreated.

**What it does** (each refusal before the merge changes nothing and says why): the clone must be clean at the last good
deploy, with a clean finish and no unfinished run, postgres, api and web healthy, the commit `origin/main` and a
fast-forward, CI passed, the old image on the host (it is never removed, D-947). Then it pulls the new image by digest and
runs `postgres --version` from it (free disk shown), refuses while the index query `deploy/checks/db-image-indexes.sql`
prints a line (the 17.12 release notes advise a `REINDEX` for B-tree indexes on `bpchar` without a length, GIN indexes
and `pg_trgm` GiST indexes), takes the numbers, a fresh dump and its restore test (the dump is preserved in the run
folder), and asks for the commit's 7 characters at the terminal. After it: the merge, `docker compose up -d --no-deps
postgres` (never `down`, the volume untouched), a probe every 0.2 s for the database and the api's health (it prints
the seconds), Docker's health of all three, `SELECT version()`, postgres's log since its start (no `ERROR`, `FATAL` or
`PANIC` but the startup's "the database system is starting up"), Flyway, the pages, the numbers, a second dump restored
by the new version, and `last-good` (source `db-image`, the same images). The run folder's status is `deployed`: the
end-to-end suite and `deploy.sh finish` follow, as after a deploy.

**The api reconnects by itself** (its connection pool drops the dead connections and opens new ones; the rehearsal of
OPS-6): the command measures it and never restarts the api; if it doesn't answer within the probes, the command fails.

**It never rolls back (D-946).** A failure after the merge prints the way back written out: `git checkout --detach
<the commit before>` in the clone, then `docker compose up -d --no-deps postgres` from `deploy/app/` (the compose file of
that commit pins the old image), then the image and the version checked and `verify`. The clone is then detached and
`main` stays at the upgrade's commit; the next `deploy.sh run` refuses a `main` whose postgres image line the running
container doesn't have, so the PM decides first. The restore of the before-dump ("Restore from a backup") is the last
resort. `rollback.sh` is not the way back from `db-image`: it goes back by images, and it names no deploy run of it.

**The next ordinary `run` needs no flag.** Its guard (step 1.4) accepts a change of the postgres service only if
nothing differs but the image line and that line is exactly the image the running container was created from
(`docker inspect -f '{{.Config.Image}}'`); every other change of the block, of the extension blocks, the volumes or
`postgres-init.sh` still stops it.

## A read-only role for the deploy checks

Since F6b, `deploy.sh` and `rollback.sh` read the database as the role `finance_checks`: a login without a password
(the container's socket trusts local logins, as it does for `finance`), no superuser, a member of `pg_read_all_data`
(SELECT on every table, nothing else), allowed to connect to `finance`, and `default_transaction_read_only = on` set on
the role. A check can't write even if it turns that setting off, since the role has no privilege to write, and it
can't run a program (`COPY … TO PROGRAM`). Roles aren't part of `pg_dump`'s dump of the database, so the nightly
backup and `pg-restore-test` don't change. The app's own login `finance` owns the database and is no superuser
(`deploy/app/postgres-init.sh`); `postgres` is the container's superuser, for maintenance only.

**Once, before the first deploy that needs it (F6b):** create it, as the superuser. Then the read-only proof: the
first two commands must each answer `ERROR:  permission denied …`; the third
`finance_checks|f|t|on`; the fourth `0`, no proof row anywhere.

```bash
# On the server
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d finance -c "CREATE ROLE finance_checks LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS; GRANT pg_read_all_data TO finance_checks; GRANT CONNECT ON DATABASE finance TO finance_checks; ALTER ROLE finance_checks SET default_transaction_read_only = on" </dev/null
```

```bash
# On the server (read only: every write here is refused, and the transaction rolls back anyway)
cd /opt/finance-tracker/deploy/app
docker compose exec -T postgres psql -X -U finance_checks -d finance -c "BEGIN READ WRITE; INSERT INTO app.users (keycloak_id, email, display_name) VALUES ('read-only-proof', 'proof@example.invalid', 'proof'); ROLLBACK" </dev/null
docker compose exec -T postgres psql -X -U finance_checks -d finance -c "COPY (SELECT 1) TO PROGRAM 'true'" </dev/null
docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT current_user, rolsuper, pg_has_role(oid, 'pg_read_all_data', 'MEMBER'), current_setting('default_transaction_read_only') FROM pg_roles WHERE rolname = current_user" </dev/null
docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT count(*) FROM app.users WHERE keycloak_id = 'read-only-proof'" </dev/null
```

**If `deploy.sh` says the role is wrong** (a superuser, a privilege to write, not read-only): drop it, then create it
again with the first block above.

```bash
# On the server: only if deploy.sh or verify said finance_checks is wrong
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d finance -c "DROP OWNED BY finance_checks; DROP ROLE finance_checks" </dev/null
```

## Adopt the running revision

`deploy/deploy.sh adopt` (F6b) records the revision that runs, `HEAD` with the running images, as the last good
deploy: after a manual deploy with [Update the app](#update-the-app), or after a run that stopped for a reason you
judged harmless (numbers changed by users during the deploy, for example) and whose `verify`, browser checks and smoke
test passed. It shows the commit, the running images with their health, the last run's status and the last good
deploy, asks you to type `ADOPT` and the commit's first 7 characters, and then writes `last-good` and an `adopted` line
in `history`. It changes no git, image or container, and reads no database. Since F6c it goes by HEAD's status, its
newest line in `history`: it adopts HEAD after a `finish-failed`, and has nothing to adopt only when that line is
`good`, `adopted` or `baseline` and `last-good` names HEAD with the running images. The next `deploy.sh run` keeps its images under its commit's tag and `:previous`, and
`rollback.sh` can go back to it.

```bash
# On the server: only after a manual deploy, or a stopped run you judged harmless and checked
cd /opt/finance-tracker && deploy/deploy.sh adopt
```

## Switch the family budget on or off

`deploy/deploy.sh switch on|off` (F7) is the only way to change `FAMILY_LEDGERS_ENABLED` (D-25) in
`/opt/finance-tracker/deploy/app/.env`: never edit the file by hand. Preflight is `verify`'s (the
read-only role, health, the numbers before) plus HEAD must be the last good deploy and the latest
run that isn't refused must be finished, rolled back, adopted or a completed switch, never
mid-flight (since OPS-2, defect 1: a refused run, switch, adopt or rollback changed nothing and
never counts; on 2026-10-03 a switch refused at its confirmation blocked the next one, and on
2026-10-04 one refused as already on would have blocked `switch off`). Only real unfinished work
blocks `switch on`, and its refusal names the command that resolves it: a deploy without its
`finish` (`deploy/deploy.sh finish`), a deploy that stopped or failed its finish (judge it; roll
back, run it again, `finish` again or `adopt`), or a switch that changed `.env` or restarted api and
didn't complete (`deploy/deploy.sh switch off`). **`switch off` never refuses for any of these**,
nor for health, a HEAD that isn't the last good deploy, or images that aren't its content: it prints
each as a WARNING and goes on, since the way back must always work; it still needs a terminal and
`.env`. Nor (since OPS-2b, D-50) does it refuse because the numbers can't be read through the read-only role
`finance_checks` (the role missing or wrong, `numbers.sql` failing): it prints a WARNING, its summary's "Numbers"
line says they weren't read, and it goes on; numbers that are read and differ still stop it, and `switch on` refuses
in that case, before its question. "Nothing to switch" (REFUSED at 1.5) only when `.env`
and the running api both already have the value; after a switch that changed `.env` but stopped
before the restart, the same switch again restarts api. And (since F7b's
fourth commit, D-41) the pages of `PAGES` in `deploy/common.sh` through the public address, as
`verify` checks them: `switch on` refuses, changing nothing and before its question, while any page
fails ("REFUSED at "1.7 Preflight: the pages": a page isn't as expected (FAILED through
https://app.finance-nl.com: /privacy 403): family budgets aren't switched on while a page of the
list fails (D-41)"); `switch off` prints the same lines and a WARNING, and goes on, since the way
back must always work. Either way the summary has a line "Pages before the switch". It shows the
current line (never the rest of the file, so no secret of `.env` is shown), what it will become and
(since F7b) the numbers before, says the family endpoints will answer 200 to their members (or 404),
asks you to type `SWITCH ON` or `SWITCH OFF`, then: copies `.env` beside itself with a timestamp
(mode 600), changes or adds only that one line (never another, even on a bug: it refuses first),
restarts `api` alone with `docker compose up -d --no-deps api` (`web` keeps running), checks health
and the D-25 line against the new value, checks the numbers are the same before and after (nothing in
the database changes), prints api's and web's image ID and content identity before and after (since
OPS-2, defect 4: "unchanged" only for the same content; a container recreated with the same content
under another ID, as `:latest` rebuilt gives, makes `last-good` name the new ID; other content, or one
that can't be read, fails `switch on` after the change and is a WARNING for `switch off`), and writes
a `switch-on` or `switch-off` line in `history` and a summary for
[Deployed revisions](#deployed-revisions). It takes no backup and runs no restore test, since nothing
in the database changes. On a failure after the change it prints the exact way back
(since OPS-2 always `deploy/deploy.sh switch off`: back after a failed `switch on`, again after a
failed `switch off`) and stops: it never switches back by itself.

```bash
# On the server: only once the stage's deploy has finished (deploy.sh finish), never mid-deploy
cd /opt/finance-tracker && deploy/deploy.sh switch on
```

The way back, once real family records exist in production, is the same command the other way:

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh switch off
```

`switch off` leaves every family row in the database as it is; only the family endpoints answer 404
again (D-25), exactly as before F7.

Family budgets don't stay switched on while the published privacy policy (`/privacy`) is unreachable in production
(D-41, decided by the PM after F7's deploy): the way back is `switch off`, and switching on again waits for a deploy
whose `finish` shows the policy, with the browser checks passed. Extended after F7b's refused deploy (2026-10-03,
decided by the PM): they aren't switched on while any page of the list fails, which `switch on`'s preflight enforces;
`switch off` never refuses because of a page.

## Family acceptance (HIST-3)

**Turned on 2026-12-08T09:23:21Z after HIST-5's deploy (D-1527); see [Deployed revisions](#deployed-revisions).**
The text below describes how it was deployed dark, and how to turn it off or on.

HIST-3 (ADR 0006, sections 7 and 13; D-1154 to D-1181) deploys **dark**: production's `.env` has no
`FAMILY_ACCEPTANCE_ENABLED` line (or has it `false`), and the api logs `Family acceptance: off` at each start. Either
way the app keeps the counters (`ledger_member.accepted_revision`, `family_record.last_revision`,
`family_entry_link.posted_revision`, V21): with acceptance off, a family change posts at once, as before, and every
member's counter moves with the ledger's revision. With acceptance on, a family change posts to a member's own ledger
only once that member accepts it, and a member with pending changes can't change a family record or commit a family
import until they accept (409 `FAMILY_PENDING_CHANGES`). Since HIST-3 part 5 a member accepts in the app: the
budget's banner "… change(s) by others is waiting for you" with Accept, the Accept button on the notification, and on
the History page a restore's pending changes with Accept (the API, `POST /api/family-ledgers/<id>/accept`, stays).

**The command.** `deploy/deploy.sh acceptance on|off` is the only way to change the line, modelled on
[`switch`](#switch-the-family-budget-on-or-off): the lock, a terminal, the read-only role, health, HEAD the last good
deploy with no unfinished run, then the current `.env` line and the api's, a typed `ACCEPTANCE ON` or
`ACCEPTANCE OFF`, a copy of `.env` (mode 600), that one line changed or added, `api` alone restarted, its health, the
api's `Family acceptance: on|off` line checked against the new value, the images before and after, a line
`acceptance-on` or `acceptance-off` in `history`, a summary, and the way back printed. It never switches back by
itself; a failure after the change prints `deploy/deploy.sh acceptance off`.

- **The pre-check** (step 1.6), `deploy/checks/acceptance.sql` as `finance_checks`, prints one line,
  `acceptance members=<m> links=<l> pending=<p>`: the ACTIVE members with an account not at their ledger's revision,
  the attached links (`detached_at` null) not posted at their record's last revision, and the records pending for someone. `acceptance on` goes on
  only with all three 0 and with the family switch on (in `.env` and in the running api); with `m` or `l` above 0 it
  says to run the reconcile below. `acceptance off` goes on only with `p` 0: otherwise it prints the count and says
  "accept first" (each member accepts with the Accept button in the app), and it refuses too when the count can't be
  read (D-1177). Where `switch off` only warns (health, HEAD, images, unfinished run), `acceptance off` warns the same
  way (D-1175).
- `verify` and `finish` print one more line, for information only: `Family acceptance: …` with the `.env` line and
  the api's logged line (D-1178).

```bash
# On the server: done 2026-12-08T09:23:21Z (the "turn on" stage, D-1527); only after a finish that passed, never mid-deploy
cd /opt/finance-tracker && deploy/deploy.sh acceptance on
```

```bash
# On the server: the way back
cd /opt/finance-tracker && deploy/deploy.sh acceptance off
```

**The reconcile** (D-1160, D-1165, D-1176). An image older than V21 takes revisions without moving the counters, so
after a rollback to such an image (and the deploy forward again) the members' counters are behind and the pre-check
refuses `acceptance on`. The reconcile is V21's backfill again (`deploy/manual/reconcile-acceptance.sql`, the same
statements as `ledger.history.AcceptanceCounters`): it prints the counters that differ, takes every family ledger's row
lock, **refuses while anything is pending by the counters as stored** (it would mark it accepted without posting it),
recomputes, and prints the same counts after (`records 0 links 0 members 0`). It is rerunnable: a second run changes
nothing. Run it only with acceptance **off**: the SQL can't read `.env`, so the block's first lines are the guard,
which stops when `.env` is missing or unreadable and unless `FAMILY_ACCEPTANCE_ENABLED` in it is absent or `false`. Before the block, run `deploy/deploy.sh verify <stage>` and read its `Family acceptance:` line: both the `.env` line and the api's logged line must say off. Then a fresh backup, then the SQL as the
app's login, the way [Delete a user](#delete-a-user) runs its SQL. When: after a rollback to an image older than V21,
once the newer image runs again, and before `acceptance on`. `deploy/tests/run.sh`
(`manual_reconcile_matches_the_runbook`) checks that the block below is the file byte for byte.

```bash
# On the server: only after a rollback to an image older than V21, before acceptance on; never as a test
cd /opt/finance-tracker && {
if [ ! -r deploy/app/.env ]; then
  echo "STOP: deploy/app/.env is missing or unreadable"
elif grep -q '^FAMILY_ACCEPTANCE_ENABLED=' deploy/app/.env && ! grep -qx 'FAMILY_ACCEPTANCE_ENABLED=false' deploy/app/.env; then
  echo "STOP: FAMILY_ACCEPTANCE_ENABLED in .env is not false: run deploy/deploy.sh acceptance off first"
else
  systemctl start pg-backup@finance.service && cd deploy/app && docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U finance -d finance <<'SQL'
-- The reconcile of the family acceptance counters (HIST-3, ADR 0006 section 13, D-1160, D-1165, D-1176): V21's
-- backfill again, as ledger.history.AcceptanceCounters does it, for after an image older than V21 ran (a rollback) and
-- took revisions without keeping the counters, and before "deploy/deploy.sh acceptance on". Run by hand only through
-- deploy/RUNBOOK.md, "Family acceptance (HIST-3)", whose block holds this text and whose guard step stops first unless
-- FAMILY_ACCEPTANCE_ENABLED in .env is absent or false: this file can't read .env. As the app's login (finance), the
-- way "Delete a user" runs its SQL. deploy/tests/run.sh (manual_reconcile_matches_the_runbook) checks that the
-- runbook's block is this file byte for byte.
--
-- D-1181: the counts before and after are of attached links only (detached_at IS NULL), the only links the app stamps;
-- the UPDATE of the links is V21's own, over every link, detached ones included, as V21 and AcceptanceCounters do: it
-- sets a detached link's posted_revision to its record's last_revision, which nothing reads.
--
-- Rerunnable: a second run changes nothing (after: 0 0 0). It refuses, changing nothing, while a member has a pending
-- record by the counters as they are, which a reconcile would mark accepted without posting it.
\set ON_ERROR_STOP on
\echo 'Before: records, attached links and members whose counter differs from the backfill'
SELECT 'records ' || (SELECT count(*) FROM app.family_record r
                      WHERE r.last_revision <> coalesce((SELECT max(v.revision) FROM app.record_version v
                                                         WHERE v.ledger_id = r.ledger_id AND v.record_id = r.id
                                                           AND v.record_type = 'FAMILY_RECORD' AND v.revision > 0), 0))
       || ' links ' || (SELECT count(*) FROM app.family_entry_link l
                        JOIN app.family_record r ON r.id = l.record_id AND r.ledger_id = l.family_ledger_id
                        WHERE l.detached_at IS NULL AND l.posted_revision <> r.last_revision)
       || ' members ' || (SELECT count(*) FROM app.ledger_member m JOIN app.ledger g ON g.id = m.ledger_id
                          WHERE m.ledger_type = 'SHARED' AND m.status = 'ACTIVE' AND m.user_sub IS NOT NULL
                            AND m.accepted_revision IS DISTINCT FROM g.revision);
BEGIN;
SELECT 'family ledgers locked ' || count(*)
FROM (SELECT id FROM app.ledger WHERE type = 'SHARED' ORDER BY id FOR NO KEY UPDATE) AS locked;
DO $$
DECLARE
    pending bigint;
BEGIN
    SELECT count(*) INTO pending FROM app.family_record r
    JOIN app.ledger_member m ON m.ledger_id = r.ledger_id AND m.ledger_type = 'SHARED' AND m.status = 'ACTIVE'
                            AND m.user_sub IS NOT NULL
    WHERE r.last_revision > m.accepted_revision
       OR EXISTS (SELECT FROM app.family_entry_link l
                  WHERE l.record_id = r.id AND l.family_ledger_id = r.ledger_id AND l.member_id = m.id
                    AND l.detached_at IS NULL AND l.posted_revision < r.last_revision);
    IF pending > 0 THEN
        RAISE EXCEPTION 'STOP: % pending record changes: the members accept them first; nothing changed', pending;
    END IF;
END
$$;
UPDATE app.family_record r SET last_revision = coalesce(v.revision, 0)
FROM app.family_record x
LEFT JOIN (SELECT ledger_id, record_id, max(revision) AS revision FROM app.record_version
           WHERE record_type = 'FAMILY_RECORD' AND revision > 0 GROUP BY ledger_id, record_id) v
    ON v.ledger_id = x.ledger_id AND v.record_id = x.id
WHERE x.id = r.id AND r.last_revision <> coalesce(v.revision, 0);
SELECT 'writer ' || set_config('app.writer', 'family-posting', true);
UPDATE app.family_entry_link l SET posted_revision = r.last_revision
FROM app.family_record r
WHERE r.id = l.record_id AND r.ledger_id = l.family_ledger_id AND l.posted_revision <> r.last_revision;
SELECT 'writer ' || set_config('app.writer', '', true);
UPDATE app.ledger_member m SET accepted_revision = l.revision
FROM app.ledger l
WHERE l.id = m.ledger_id AND m.ledger_type = 'SHARED' AND m.status = 'ACTIVE' AND m.user_sub IS NOT NULL
  AND m.accepted_revision IS DISTINCT FROM l.revision;
COMMIT;
\echo 'After (0 0 0 expected): the same counts'
SELECT 'records ' || (SELECT count(*) FROM app.family_record r
                      WHERE r.last_revision <> coalesce((SELECT max(v.revision) FROM app.record_version v
                                                         WHERE v.ledger_id = r.ledger_id AND v.record_id = r.id
                                                           AND v.record_type = 'FAMILY_RECORD' AND v.revision > 0), 0))
       || ' links ' || (SELECT count(*) FROM app.family_entry_link l
                        JOIN app.family_record r ON r.id = l.record_id AND r.ledger_id = l.family_ledger_id
                        WHERE l.detached_at IS NULL AND l.posted_revision <> r.last_revision)
       || ' members ' || (SELECT count(*) FROM app.ledger_member m JOIN app.ledger g ON g.id = m.ledger_id
                          WHERE m.ledger_type = 'SHARED' AND m.status = 'ACTIVE' AND m.user_sub IS NOT NULL
                            AND m.accepted_revision IS DISTINCT FROM g.revision);
SQL
fi
}
```

A `STOP: … pending record changes` from it changed nothing: the members accept first, then run it again.

**Rollback.** `deploy/rollback.sh` to an image older than V21 needs no step of its own: V21 is additive and the older
image ignores the counters (it writes none). Turn acceptance off before such a rollback, and run the reconcile above
before turning it on again.

**Don't:**

- use a test account in production during a deploy window (its changes move the counters and the numbers); checks by
  hand on a test account come after `finish` passed, in [step 5 of a deploy](#deploying-with-deploysh) (D-1530);
- run `acceptance on` in the middle of a deploy: since the "turn on" stage (done 2026-12-08, D-1527) a deploy runs
  with acceptance as it is, and turning it on or off is a separate step after `finish` (that stage adapted the
  end-to-end specs 03, 04, 05, 07 and 09 and added the acceptance screens, D-1166, D-1174).

## Roll back with rollback.sh

> **Only for a deploy that failed its checks**, in a block of its own, never in one with a deploy. After a deploy that
> passed its checks, a rollback repairs nothing: it puts the previous commit and images back into production (as on
> 2026-09-29, after F3a). Before the block, make sure the deploy failed.

`deploy/rollback.sh <commit>` goes one step back: to the commit that HEAD's deploy replaced, as that run of `deploy.sh`
recorded it and printed it after the failure, and only while its images are still there under their commit's tag
(F6c, decided by the PM; OPS-1's rule skipped a commit whose `finish` failed: a deploy on top of a commit means you
accepted it). The block asks for the commit:

```bash
# On the server: only for a deploy that failed its checks
cd /opt/finance-tracker && IFS= read -r -p 'Commit to roll back to, as deploy.sh printed it: ' commit && deploy/rollback.sh "$commit"
```

It refuses, changing nothing, a commit the clone doesn't know, any commit but the one HEAD's deploy replaced (it names
that one), a commit whose images are missing or aren't the recorded ones (since OPS-2 by content: another ID with the
recorded content is `INFO`), without the read-only role (then it names
[Roll an update back](#roll-an-update-back), the manual way), and, by D-22, a commit below
V7 while production holds family records: the code before F4a can't read the entry kinds the family budget posts, so
that needs [Restore from a backup](#restore-from-a-backup) of the dump taken before the deploy. Since F8a it also
refuses, from a database at V11 or later, a commit below V11 while a family record is in another currency than its
family budget's main currency (`family_record.currency` other than `ledger.base_currency`, deleted records included):
the code before V11 reads a record's amount and shares as amounts in the main currency, so it would misread those
records in its balances, report, posting and integrity check (ADR 0004, "The rollback condition"). That too needs a
restore, of a dump taken before the first such record. It refuses in the same way a commit below V13 or V14 while
production holds what those older images can't post (F8d, D3b), and since HIST-4 part c (D-1370) a commit below V25,
from a database at V25 or later, while a notification of kind FAMILY_RESTORED exists: the code before V25 can't build
its text, so its recipient's notification list would answer 500. Otherwise every migration is additive (D-22): the previous
image runs on the newer schema, and Flyway in it ignores the migrations it doesn't know.

It shows what it will do and asks you to type `ROLLBACK` and the commit's first 7 characters. Then it checks out the
commit (detached; under `umask 022` since F7b), tags its images as the ones to run, starts api and web
(`up -d --no-deps api web`) and checks their health, then (F7b) the pages of step 3.6, which it reports without
stopping: the commit gone back to may hold the fault, as F7's web image answers `/privacy` with 403. It leaves the
database and `/etc/pg-backup/finance.conf` as they are. `last-good` names that commit again,
`history` records the rollback, and the summary is in the run folder `<UTC time>-rollback-<commit>/`.

To go forward again: `cd /opt/finance-tracker && git checkout main`, then [Deploying with deploy.sh](#deploying-with-deploysh).

## Update the app

> **The manual procedure**, the fallback for when `deploy.sh` itself is at fault, and how OPS-1, which brought the
> script, was deployed. Normally use [Deploying with deploy.sh](#deploying-with-deploysh).

Push, and wait until CI is green (<https://github.com/sergeyzoloto/finance-tracker/actions>):

```bash
# On the laptop
git push
```

Back up first, since database migrations only go forward, and note the running commit for a
rollback:

```bash
# On the server
systemctl start pg-backup@finance.service
cd /opt/finance-tracker && git rev-parse HEAD > /root/finance-tracker.previous && git pull --ff-only
previous=$(cat /root/finance-tracker.previous); echo "previous: $(git log -1 --oneline "$previous")"
git log --oneline "$previous"..HEAD
git diff --stat "$previous" HEAD -- deploy/finance.caddy deploy/pg-backup
```

The second line prints the commit that ran before, as `/root/finance-tracker.previous` now holds it
for a rollback: the one in the first row of [Deployed revisions](#deployed-revisions). The next lists
the update's commits. The last command lists `deploy/finance.caddy` or
`deploy/pg-backup/finance.conf` if the update changed them; then also do the matching part below.

Keep the running images as `:previous`, then build and restart:

```bash
# On the server
cd /opt/finance-tracker/deploy/app
docker tag finance-tracker-api finance-tracker-api:previous && docker tag finance-tracker-web finance-tracker-web:previous
docker compose build api && docker compose build web && docker compose up -d
for i in $(seq 60); do s=$(docker inspect -f '{{.State.Health.Status}}' finance-tracker-api); [ "$s" = healthy ] && break; sleep 5; done; echo "api: $s"
docker compose ps --format 'table {{.Name}}\t{{.Status}}'
docker image prune -f
```

You should see `api: healthy` and all three containers `Up … (healthy)`. If the update didn't change
the frontend, `finance-tracker-web` keeps its earlier `Up` time: its rebuilt image has the same
layers under a new ID, and Compose leaves the container as it is. Everyone signs in again
after an update, since sessions live in the api's memory; while the Keycloak session lasts, that
is a redirect without a password prompt. A tab that was open during the update and loads a page it
hasn't loaded yet may need a reload: the old build's files are gone.

Add a row to [Deployed revisions](#deployed-revisions), with the commit `git log -1 --oneline`
printed on the server.

**If `deploy/finance.caddy` changed:**

```bash
# On the server
cp /opt/finance-tracker/deploy/finance.caddy /root/finance.caddy
caddy-site install /root/finance.caddy
```

You should see `✅ /opt/caddy-sites/finance.caddy replaced and live. The previous version is kept
as /root/caddy-sites-removed/…/finance.caddy`. Then do the checks of step 8.

**If `deploy/pg-backup/finance.conf` changed:**

```bash
# On the server
install -o root -g root -m 600 /opt/finance-tracker/deploy/pg-backup/finance.conf /etc/pg-backup/finance.conf
systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null
```

You should see `PASS`. The new backup comes first: the dump taken before the update has the old
schema, which the new checks may not fit (V5's ledgers, for one; V7's family tables, for another).
Since F4a's parts 5 and 6 the checks also count the family records, shares, links and journal rows
(`family_records`, `family_shares`, `family_links`, `family_journal`), and since F5 the invites
(`family_invites`, V9's `ledger_invite`); in production they read 0 until the switch goes on (F7).
Install the version with `family_invites` only once the api that migrates to V9 runs.

## Deploy a release whose only change is a migration

Manual, from F2a's deploy; `deploy.sh` covers such a release too ([Deploying with deploy.sh](#deploying-with-deploysh)).

For a release that changes the database and nothing the app does, such as F2a's V5 (ADR 0003,
topic J): the steps of [Update the app](#update-the-app), written out here as step 5, with checks
before and after. Follow the section from top to bottom. The code is the same as before, so the
previous image runs on the new schema, and a rollback needs no restore.

**1. On the laptop:** check `main`, as in [step 1 of a deploy](#deploying-with-deploysh) (the owner works on
`main` only, D-1529), and wait until CI is green (<https://github.com/sergeyzoloto/finance-tracker/actions>):

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && git pull --ff-only && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s' && test "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" && echo HEAD-IS-ORIGIN-MAIN
```

You should see `main` up to date, HEAD's hash and subject (the release's last commit), then `HEAD-IS-ORIGIN-MAIN`.
A failing test prints nothing and ends the chain, without that line; then stop and ask.

**2. On the laptop:** check that the release changes no application code but the migration. Take
the running commit from [Deployed revisions](#deployed-revisions); for F2a it is `9287f0e`:

```bash
# On the laptop
git diff --stat 9287f0e origin/main -- backend/src/main frontend/src
```

You should see only the new `backend/src/main/resources/db/migration/V….sql`. It prints nothing
when step 1 was skipped, because `origin/main` is then still the running commit: do step 1 first.

**3. On the server:** the numbers before, read only, to compare afterwards:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -U finance -d finance -c 'SET default_transaction_read_only = on' -c "SELECT version, description, success FROM app.flyway_schema_history ORDER BY installed_rank DESC LIMIT 1" -c "SELECT (SELECT count(*) FROM app.users) AS users, (SELECT count(*) FROM app.user_settings) AS settings, (SELECT count(*) FROM app.account) AS accounts, (SELECT count(*) FROM app.category) AS categories, (SELECT count(*) FROM app.counterparty) AS counterparties, (SELECT count(*) FROM app.journal_entry) AS entries, (SELECT count(*) FROM app.import_batch) AS import_batches" </dev/null
```

Before F2a, on 2026-09-29: version `4`, and `1|1|10|15|0|0|0`.

**4. On the server:** a backup, and a restore test of it with the settings file still installed:

```bash
# On the server
systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null
```

You should see `PASS`, with the migration before the release (`4` before F2a).

**5. On the server:** the update itself, the blocks of [Update the app](#update-the-app). Back up,
note the running commit for a rollback, and pull:

```bash
# On the server
systemctl start pg-backup@finance.service
cd /opt/finance-tracker && git rev-parse HEAD > /root/finance-tracker.previous && git pull --ff-only
previous=$(cat /root/finance-tracker.previous); echo "previous: $(git log -1 --oneline "$previous")"
git log --oneline "$previous"..HEAD
git diff --stat "$previous" HEAD -- deploy/finance.caddy deploy/pg-backup
```

You should see the commit that ran before (`previous: …`, as in [Deployed
revisions](#deployed-revisions)), the release's commits, and the last command may list
`deploy/pg-backup/finance.conf` (step 7 installs it). If it lists `deploy/finance.caddy`, the
release is more than a migration: stop, and follow [Update the app](#update-the-app) instead.

Keep the running images as `:previous`, then build and restart:

```bash
# On the server
cd /opt/finance-tracker/deploy/app
docker tag finance-tracker-api finance-tracker-api:previous && docker tag finance-tracker-web finance-tracker-web:previous
docker compose build api && docker compose build web && docker compose up -d
for i in $(seq 60); do s=$(docker inspect -f '{{.State.Health.Status}}' finance-tracker-api); [ "$s" = healthy ] && break; sleep 5; done; echo "api: $s"
docker compose ps --format 'table {{.Name}}\t{{.Status}}'
docker image prune -f
```

You should see `api: healthy` and all three containers `Up … (healthy)`. The frontend didn't
change, so `finance-tracker-web` keeps its earlier `Up` time: its rebuilt image has the same layers.

Then Flyway's lines:

```bash
# On the server
cd /opt/finance-tracker/deploy/app && docker compose logs api | grep -E 'Migrating schema|Successfully applied|Started FinanceTrackerApplication'
```

For F2a: `Migrating schema "app" to version "5 - ledgers and membership"`,
`Successfully applied 1 migration to schema "app", now at version v5`, and
`Started FinanceTrackerApplication`.

**6. On the server:** the migration's own checks, read only. For F2a:

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -U finance -d finance -c 'SET default_transaction_read_only = on' -c "SELECT version, description, success FROM app.flyway_schema_history ORDER BY installed_rank DESC LIMIT 1" -c "SELECT l.type, count(DISTINCT l.id) AS ledgers, count(m.id) AS members, count(m.id) FILTER (WHERE m.role = 'OWNER' AND m.status = 'ACTIVE') AS active_owners FROM app.ledger l LEFT JOIN app.ledger_member m ON m.ledger_id = l.id GROUP BY l.type" -c "SELECT count(*) AS subs_without_ledger FROM (SELECT keycloak_id FROM app.users UNION SELECT user_id FROM app.user_settings UNION SELECT user_id FROM app.account UNION SELECT user_id FROM app.category UNION SELECT user_id FROM app.counterparty UNION SELECT user_id FROM app.journal_entry UNION SELECT user_id FROM app.import_batch UNION SELECT user_id FROM app.exchange_rate WHERE user_id IS NOT NULL) AS s (sub) WHERE NOT EXISTS (SELECT FROM app.ledger_member m WHERE m.user_sub = s.sub AND m.ledger_type = 'PERSONAL')" -c "SELECT (SELECT count(*) FROM app.account) AS accounts, (SELECT count(*) FROM app.category) AS categories, (SELECT count(*) FROM app.counterparty) AS counterparties, (SELECT count(*) FROM app.journal_entry) AS entries, (SELECT count(*) FROM app.import_batch) AS import_batches" -c "SELECT (SELECT count(*) FROM app.account WHERE ledger_id IS NULL) + (SELECT count(*) FROM app.category WHERE ledger_id IS NULL) + (SELECT count(*) FROM app.counterparty WHERE ledger_id IS NULL) + (SELECT count(*) FROM app.journal_entry WHERE ledger_id IS NULL) + (SELECT count(*) FROM app.import_batch WHERE ledger_id IS NULL) AS rows_without_ledger" -c "SELECT count(*) AS rows_outside_their_users_ledger FROM (SELECT ledger_id, user_id FROM app.account UNION ALL SELECT ledger_id, user_id FROM app.category UNION ALL SELECT ledger_id, user_id FROM app.counterparty UNION ALL SELECT ledger_id, user_id FROM app.journal_entry UNION ALL SELECT ledger_id, user_id FROM app.import_batch) AS r WHERE NOT EXISTS (SELECT FROM app.ledger_member m WHERE m.ledger_id = r.ledger_id AND m.user_sub = r.user_id AND m.ledger_type = 'PERSONAL')" </dev/null
```

You should see, for production as on 2026-09-29:

- `5|ledgers and membership|t`;
- `PERSONAL|1|1|1`: one ledger per sub, each with its one member, an active owner;
- `subs_without_ledger` 0;
- the counts of step 3 (`10|15|0|0|0`);
- `rows_without_ledger` 0 and `rows_outside_their_users_ledger` 0.

The queries were tried on 2026-09-29 against V1 to V5 in a throwaway local container, with the
owner's 10 accounts and 15 categories written before V5.

**7. On the server:** if the release changed `deploy/pg-backup/finance.conf`, as F2a does, install
it now, after the migration, and test it with a new backup:

```bash
# On the server
install -o root -g root -m 600 /opt/finance-tracker/deploy/pg-backup/finance.conf /etc/pg-backup/finance.conf
systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null
```

You should see `PASS`, with `tables` 14 and `migration` 5 for F2a. `ledgers` and `members` each
equal the number of `users` in the same table at that moment, since every user has one personal
ledger with one member: 2 on 2026-09-29, the owner's and a test account's.

**8. A smoke test with a test account**, never your own: sign in with it in a private window, and on
its empty dashboard click **Load demo data**. Then, **on the server**, read only, with the test
account's email address:

```bash
# On the server (read only)
IFS= read -r -p 'Email address of the test account: ' email
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -t -v ON_ERROR_STOP=1 -U finance -d finance -v email="$email" <<'SQL'
SET default_transaction_read_only = on;
SELECT keycloak_id AS sub FROM app.users WHERE email = :'email' \gset
SELECT 'its ledger ' || ledger_id || ', ' || role || ' ' || status FROM app.ledger_member WHERE user_sub = :'sub';
SELECT 'its rows: ' || string_agg(t || ' ' || n || ' (' || in_ledger || ' in its ledger)', ', ' ORDER BY t) FROM (SELECT t, count(*) AS n, count(*) FILTER (WHERE r.ledger_id = m.ledger_id) AS in_ledger FROM (SELECT 'accounts' AS t, ledger_id FROM app.account WHERE user_id = :'sub' UNION ALL SELECT 'categories', ledger_id FROM app.category WHERE user_id = :'sub' UNION ALL SELECT 'counterparties', ledger_id FROM app.counterparty WHERE user_id = :'sub' UNION ALL SELECT 'entries', ledger_id FROM app.journal_entry WHERE user_id = :'sub') AS r JOIN app.ledger_member m ON m.user_sub = :'sub' AND m.ledger_type = 'PERSONAL' GROUP BY t) AS counts;
SELECT 'everyone else: ledgers ' || (SELECT count(*) FROM app.ledger_member WHERE user_sub <> :'sub') || ', accounts ' || (SELECT count(*) FROM app.account WHERE user_id <> :'sub') || ', categories ' || (SELECT count(*) FROM app.category WHERE user_id <> :'sub') || ', counterparties ' || (SELECT count(*) FROM app.counterparty WHERE user_id <> :'sub') || ', entries ' || (SELECT count(*) FROM app.journal_entry WHERE user_id <> :'sub');
SELECT 'ledgers in all ' || count(*) || ', without a member ' || count(*) FILTER (WHERE NOT EXISTS (SELECT FROM app.ledger_member m WHERE m.ledger_id = l.id)) FROM app.ledger l;
SQL
```

You should see `its ledger N, OWNER ACTIVE`; each of its tables with all its rows in its ledger
(`accounts 12 (12 in its ledger)`, `categories 18 (18 …)`, `counterparties 10 (10 …)` and the
demo's 138 entries); `everyone else: ledgers 1, accounts 10, categories 15, counterparties 0,
entries 0`, which are your rows when nobody else has any; and `ledgers in all 2, without a member
0`. Note N.

Then, in the test account's window, **Settings → Delete all my data**. The empty dashboard it shows
provisions the account again. Paste the block again, and type the address at its prompt again. You
should see `its ledger M` with M greater than N: ledger N and its member are gone, and the new
ledger holds only the starter rows (`accounts 10`, `categories 15`; tables without rows are left
out). The `everyone else` line is unchanged, and `ledgers in all 2, without a member 0`. To remove
the test account too, [delete the user](#delete-a-user); afterwards `ledgers in all 1`.

**9.** Add the row to [Deployed revisions](#deployed-revisions), with the commit
`git log -1 --oneline` prints on the server.

**Rolling back** is [Roll an update back](#roll-an-update-back) without a restore: the previous
image runs on the new schema, and Flyway in it ignores the migration it doesn't know. For V5 the
whole test suite of the code before it passed on V5, which is the evidence. A restore of the dump
from step 4 is needed only if the migration damaged data, or left the database in a state that
neither image can work with; it loses everything written since the dump. A migration that fails
leaves nothing behind: Flyway runs it in one transaction, the api doesn't start, and the previous
image runs on the schema as it was.

## Roll an update back

The manual rollback of [Update the app](#update-the-app), the fallback for when `rollback.sh` itself is at fault.
After a deploy with `deploy.sh`, use [Roll back with rollback.sh](#roll-back-with-rollbacksh).

> **Only for an update that failed its checks.** After an update that passed them, this section
> repairs nothing: it undoes the release, putting the previous commit and images back into
> production. On 2026-09-29 it ran by mistake after F3a's successful deploy, and F3a had to be
> deployed again. Before pasting the block below, make sure the update failed.

First the commit that ran before the last update, as the update wrote it down, read only:

```bash
# On the server (read only)
cd /opt/finance-tracker && git log -1 --oneline "$(cat /root/finance-tracker.previous)"
```

It must be the commit that ran before the failed update: the newest row of [Deployed
revisions](#deployed-revisions) that isn't that update. If it isn't, stop: the file is from another
update. Then back to that commit and the images that ran with it:

```bash
# On the server
cd /opt/finance-tracker && previous=$(cat /root/finance-tracker.previous); echo "previous: $previous"
git checkout --detach "$previous" && git log -1 --oneline
cd /opt/finance-tracker/deploy/app
docker tag finance-tracker-api:previous finance-tracker-api && docker tag finance-tracker-web:previous finance-tracker-web
docker compose up -d
for i in $(seq 60); do s=$(docker inspect -f '{{.State.Health.Status}}' finance-tracker-api); [ "$s" = healthy ] && break; sleep 5; done; echo "api: $s"
```

- `docker compose up -d` builds nothing: the images exist, so it starts the `:previous` ones.
- The older code starts even if the update migrated the database: Flyway ignores migrations it
  doesn't know. If it can't work with the newer tables, restore the dump taken before the update
  ([Restore from a backup](#restore-from-a-backup)).
- If the update changed `deploy/finance.caddy`, install the old one too: the block "If
  `deploy/finance.caddy` changed" above, which now copies the older file.
- **Past V7, only while production holds no family record.** The images before F4a (`5a7e490` and
  older) can't read the entry kinds the family budget posts (`FAMILY_SHARE`, `FAMILY_PAYMENT` and
  the others): an entry list with one of them fails. While the switch is off in production (until
  F7) there are none, and the rollback needs no restore. Once the switch is on, going back past V7
  means restoring the dump taken before the update ([Restore from a backup](#restore-from-a-backup)).
  Check it before the block above; it must print `0`:

  ```bash
  # On the server (read only)
  cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -t -U finance -d finance -c "SELECT count(*) FROM app.family_record" </dev/null
  ```
- **Past V11, only while no family record is in another currency than its budget's main currency** (F8a; ADR 0004,
  "The rollback condition"). The images before V11 read a record's amount and shares as amounts in the family
  budget's main currency. Check it before the block above, on a database at V11 or later; it must print `0`, else going
  back means restoring a dump taken before the first such record:

  ```bash
  # On the server (read only)
  cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -t -U finance -d finance -c "SELECT count(*) FROM app.family_record r JOIN app.ledger l ON l.id = r.ledger_id WHERE r.currency <> l.base_currency" </dev/null
  ```
- **Past V25, only while no notification is of kind FAMILY_RESTORED** (HIST-4 part c, D-1370). The images before V25
  build a notification's text from its kind and refuse one they don't know, so each recipient's notification list
  would answer 500. Check it before the block above, on a database at V25 or later; it must print `0`, else going back
  means restoring a dump taken before the first such notification:

  ```bash
  # On the server (read only)
  cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -t -U finance -d finance -c "SELECT count(*) FROM app.notification WHERE kind = 'FAMILY_RESTORED'" </dev/null
  ```

To go forward again, leave the detached checkout first, **on the server**:
`cd /opt/finance-tracker && git checkout main`, then [Update the app](#update-the-app).

## Restore from a backup

This replaces the live database with a dump. Choose the dump:

```bash
# On the server
ls -l /var/backups/pg/finance/
dump=$(ls -1 /var/backups/pg/finance/finance-*.dump | tail -n 1); echo "$dump"
```

That picks the newest. For an older one, set it from the list, for example
`dump=/var/backups/pg/finance/finance-2026-10-01T0232Z.dump`. The names are UTC times.

Then, **on the server** in the same shell:

```bash
# On the server, in the same shell
# 1. Dump the current state first, and pause the nightly backup until step 6
systemctl start pg-backup@finance.service
systemctl stop pg-backup@finance.timer
# 2. Check that the chosen dump restores, without touching production
pg-restore-test finance "$dump" </dev/null
# 3. Stop the api (the site answers 502 meanwhile)
cd /opt/finance-tracker/deploy/app && docker compose stop api
# 4. Keep the current database under another name, and create an empty one
docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres -c 'ALTER DATABASE finance RENAME TO finance_before_restore' -c 'CREATE DATABASE finance OWNER finance' -c 'REVOKE ALL ON DATABASE finance FROM PUBLIC' </dev/null
# 5. Restore in one transaction, as the app's own login, stopping at the first error
docker compose exec -T postgres pg_restore -U finance -d finance --exit-on-error --single-transaction < "$dump" && echo restored
# 6. Start the api, and resume the nightly backup
docker compose start api
for i in $(seq 60); do s=$(docker inspect -f '{{.State.Health.Status}}' finance-tracker-api); [ "$s" = healthy ] && break; sleep 5; done; echo "api: $s"
systemctl start pg-backup@finance.timer
```

- Step 2 compares the restored copy of the dump you chose with the live database. It is the one
  restore test here that doesn't come right after its own dump: for an older dump, or after
  activity since the dump, the numbers differ, and what counts is `Restored in …s`.
- You should see `restored` and `api: healthy`. Sign in and check **Accounts**, and that
  <https://app.finance-nl.com/api/reports/integrity> shows `[]`.
- Steps 4 and 5 were tried on 2026-09-27 in a throwaway container of the production image, with
  the same logins as production: the restore ran as `finance`, which is no superuser, and the
  ledger's triggers worked afterwards.

Step 4 fails if `finance_before_restore` is left from an earlier restore; drop it first (below).
If step 5 or 6 fails, go back to the previous database:

```bash
# On the server
cd /opt/finance-tracker/deploy/app && docker compose stop api
docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres -c 'DROP DATABASE IF EXISTS finance' -c 'ALTER DATABASE finance_before_restore RENAME TO finance' </dev/null
docker compose start api
systemctl start pg-backup@finance.timer
```

Once the restored state has worked for a few days:

```bash
# On the server
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -U postgres -d postgres -c 'DROP DATABASE finance_before_restore' </dev/null
```

**If the server or the volume is lost**, the dump comes from the laptop. Set up the auth server
first (its `PRODUCTION.md`); Keycloak's own database comes back from its own backup, and every
ledger row is keyed by a Keycloak user's `sub`, so the realm must be the restored one. Then do steps
2 and 4 to 6 here: new database passwords in `.env` are fine, because a dump holds the database
but not the logins, which `postgres-init.sh` creates. Copy the newest dump up:

```bash
# On the laptop
scp "$(ls -1 ~/backups/finance-nl-server/finance/finance-*.dump | tail -n 1)" root@2.28.108.199:/root/
```

Then restore it as above with `dump=$(ls -1 /root/finance-*.dump | tail -n 1)`; step 2's comparison
fails there, because the live database is new and empty. Then steps 7 and 9.

## Change the site file

1. **On the laptop**: edit `deploy/finance.caddy`, then check it the way `caddy-site` will, with
   the auth server's Caddyfile and the Caddy image it pins, without a network:

   ```bash
   # On the laptop
   deploy/check-site.sh
   ```

   You should see `Valid configuration`, `Formatted as caddy fmt formats it.` and
   `✅ deploy/finance.caddy is valid`.
2. Commit, then [Update the app](#update-the-app). Its diff lists `deploy/finance.caddy`, and the
   block "If `deploy/finance.caddy` changed" installs it.

Since WEB-1 (D-983) the apex and www are a second site file, `deploy/finance-apex.caddy`, installed the same way
(`cp /opt/finance-tracker/deploy/finance-apex.caddy /root/finance-apex.caddy`, then
`caddy-site install /root/finance-apex.caddy`) and taken offline with `caddy-site remove finance-apex`;
`deploy/check-site.sh` checks both files together. `deploy.sh run` refuses a commit that changes
`deploy/finance.caddy`, so the apex's changes go in this file, and the app's headers, copied there, stay equal
(`check-site.sh` warns when they don't).

To take the site offline, **on the server**: `caddy-site remove finance`. It keeps the file in
`/root/caddy-sites-removed/`; the auth server's `PRODUCTION.md`, "Remove a site", has the rest.

## Delete a user

For someone who asks for their account to be deleted (the privacy policy: "your login account is
deleted on request"), or a test account. This deletes the user in Keycloak and every row the app
keeps for them. It can't be undone, except by restoring a backup.

**Keycloak's side needs the service client `automation-cli`**, which has been disabled since the
auth server's D4. Either enable it for this section: in the admin console, realm `myapps` →
**Clients** → `automation-cli` → **Enabled** on, and off again at the end. Or leave it disabled,
and do the Keycloak part in the admin console instead: the block "Without `automation-cli`" below
in place of the first one, and the user's deletion there at the end.

The first block only looks: it asks for the email address and prints the user's id, linked
providers, Keycloak sessions and the app's rows. It stops with a `STOP` line if kcadm can't sign in
or Keycloak has no user with that address.

```bash
# On the server
IFS= read -r -p 'Email address of the user: ' email
kc() { docker compose -f /opt/auth/docker-compose.yml exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config </dev/null; }
sub=""
if ! kc config credentials --server http://localhost:8080 --realm myapps --client automation-cli --secret "$(cat /root/automation-cli.secret)"; then
  echo "STOP: kcadm could not sign in. Is automation-cli enabled?"
else
  sub=$(kc get users -r myapps -q email="$email" -q exact=true --fields id --format csv --noquotes)
  if [ -z "$sub" ]; then
    echo "STOP: Keycloak has no user with this email address."
  else
    echo "user: $sub"
    kc get users/$sub/federated-identity -r myapps --fields identityProvider
    echo "sessions: $(kc get users/$sub/sessions -r myapps --fields id --format csv --noquotes | grep -c .)"
    cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -t -U finance -d finance -v sub="$sub" <<'SQL'
SELECT 'users ' || count(*) FROM app.users WHERE keycloak_id = :'sub';
SELECT 'accounts ' || count(*) || ', categories ' || (SELECT count(*) FROM app.category WHERE user_id = :'sub') || ', entries ' || (SELECT count(*) FROM app.journal_entry WHERE user_id = :'sub') FROM app.account WHERE user_id = :'sub';
SELECT 'ledgers ' || count(*) FROM app.ledger_member WHERE user_sub = :'sub';
SELECT 'family ledgers ' || count(*) || ', owned ' || count(*) FILTER (WHERE role = 'OWNER') FROM app.ledger_member WHERE user_sub = :'sub' AND ledger_type = 'SHARED';
SQL
  fi
fi
```

You should see a line about logging in, the user's id (36 characters), then their linked providers
(`[ ]` for none), `sessions: 0`, and the numbers of rows. If `sessions` isn't 0, sign them out in
the admin console (realm `myapps` → **Users** → the user → **Sessions** → **Sign out**), wait 5
minutes, the lifetime of an access token, and run the block again.

**Without `automation-cli`**, look the user up in the admin console instead: realm `myapps` →
**Users**, search for the email address, open the user, and copy the **ID** field. Check their
**Sessions** tab as above. Then this block asks for the id and prints the app's rows:

```bash
# On the server
IFS= read -r -p 'ID of the user, from the admin console: ' sub
if [ -z "$sub" ]; then
  echo "STOP: no user id."
else
  cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -A -t -U finance -d finance -v sub="$sub" <<'SQL'
SELECT 'users ' || count(*) FROM app.users WHERE keycloak_id = :'sub';
SELECT 'accounts ' || count(*) || ', categories ' || (SELECT count(*) FROM app.category WHERE user_id = :'sub') || ', entries ' || (SELECT count(*) FROM app.journal_entry WHERE user_id = :'sub') FROM app.account WHERE user_id = :'sub';
SELECT 'ledgers ' || count(*) FROM app.ledger_member WHERE user_sub = :'sub';
SELECT 'family ledgers ' || count(*) || ', owned ' || count(*) FILTER (WHERE role = 'OWNER') FROM app.ledger_member WHERE user_sub = :'sub' AND ledger_type = 'SHARED';
SQL
fi
```

Then, in the same shell: a backup, and the app's rows in one transaction, as the app's own "Delete
all my data" deletes them (`UserDataService.deleteAll`). The block refuses to run without a user id:

```bash
# On the server, in the shell of the block above
if [ -z "$sub" ]; then
  echo "STOP: no user id. Run the block above again."
else
  systemctl start pg-backup@finance.service
  cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -1 -v ON_ERROR_STOP=1 -U finance -d finance -v sub="$sub" <<'SQL'
SELECT 'writer ' || set_config('app.writer', 'delete-all', true);
DELETE FROM app.user_settings WHERE user_id = :'sub';
DELETE FROM app.journal_entry WHERE user_id = :'sub';
DELETE FROM app.import_batch WHERE user_id = :'sub';
DELETE FROM app.account WHERE user_id = :'sub';
DELETE FROM app.category WHERE user_id = :'sub';
DELETE FROM app.counterparty WHERE user_id = :'sub';
DELETE FROM app.exchange_rate WHERE user_id = :'sub';
DELETE FROM app.transactions WHERE user_id IN (SELECT id FROM app.users WHERE keycloak_id = :'sub');
DELETE FROM app.categories WHERE user_id IN (SELECT id FROM app.users WHERE keycloak_id = :'sub');
SELECT 'family memberships released ' || app.release_family_memberships(:'sub');
DELETE FROM app.ledger WHERE id IN (SELECT ledger_id FROM app.ledger_member WHERE user_sub = :'sub' AND ledger_type = 'PERSONAL');
DELETE FROM app.users WHERE keycloak_id = :'sub';
SELECT 'ledgers left ' || count(*) FROM app.ledger_member WHERE user_sub = :'sub';
SQL
fi
```

You should see `writer delete-all`, one `DELETE n` per statement, with the numbers of the first
block, `family memberships released n`, with the `family ledgers` of the first block, `DELETE 1` for
the ledger, and `ledgers left 0`. The first statement lets the entries that a family budget posted
into the user's ledger go with the rest (V7's guard; `UserDataService.deleteAll` sets the same), for
this transaction only. The statement after the entries is the membership part of "Delete all my
data" (D-20), the database function `release_family_memberships` (V6, V7, V9) that
`UserDataService.deleteAll` calls too, after the user's entries, so that none of their postings uses
a family category any more: in each family ledger the user becomes a FORMER member without a sub,
named "Former member", their comments are erased from the records and the journal, their links
to records are detached, and their invites that are still pending are revoked (V9, F5); a family
ledger without another ACTIVE member with an account is deleted with its records, categories,
invites and members; otherwise its records and the others' balances stay, if
the user was its last owner, the ACTIVE member with an account who joined earliest becomes owner,
and a custom share of the user's above 0 turns the split rule into EQUAL, which the family's journal
shows. Deleting the personal ledger deletes its member with it (`ON
DELETE CASCADE`), and the statement finds the ledger by the member's sub, so it also removes the
ledger of a sub without a `users` row: the command-line importer (CLAUDE.md, "How to run the
importer") writes rows without one. A ledger that still holds a row of theirs makes the statement
fail, and the transaction with it. Deleting the `users` row would also delete the personal ledger,
by V5's trigger, but only for a sub that has that row.

Since V19 (HIST-1, D-1052) the same statements also remove the history: `release_family_memberships` deletes the user's activity events and erases their comments from the versions of the family records, a family ledger that goes takes its versions with it (`delete_family_ledger`), and deleting the personal ledger deletes its versions by the cascade; the guard of V19 lets these deletes through because the first statement sets `app.writer` to `delete-all`. Nothing else is needed in this section.

Since V22 (HIST-4 part 1) the personal ledger's snapshots (`app.snapshot`) go the same way: deleting the personal ledger deletes them by the cascade (`ON DELETE CASCADE`), which their guard allows like the versions'. No statement is added to this section.

Last, the Keycloak user. With `automation-cli`, in the shell of the first block:

```bash
# On the server, in the shell of the first block
if [ -z "$sub" ]; then
  echo "STOP: no user id. Run the first block again."
else
  kc delete users/$sub -r myapps && echo "deleted in Keycloak"
fi
docker compose -f /opt/auth/docker-compose.yml exec -T keycloak rm -f /tmp/kcadm.config </dev/null
```

You should see `deleted in Keycloak`; the last line deletes kcadm's session. Then disable
`automation-cli` again in the admin console. Without it: in the admin console, the user's page →
**Action** → **Delete**.

The dump taken first holds the user until it ages out, 14 days on the server and 60 on the laptop,
as the privacy policy says. On 2026-09-28 the test account of the first deploy was deleted with
these statements, as they were then, run in a `DO` block that also checked the total: 27 rows
(settings 1, accounts 10, categories 15, users 1), then the Keycloak user. Afterwards both blocks
were tried as they were written then, for an address and a `sub` nobody has: the first printed
`user: none`, and the second's `psql`, with a failing statement added at the end, ran its ten
`DELETE 0` and rolled back. `UserDataApiTests` runs the statements of the deleting block as they
are written here.

## Logs

Since OPS-3 (D-277) everything on the host that keeps an IP address or a user's data keeps it for at most 15 days, or
for the period listed here. The privacy policy (`frontend/public/privacy.html`, "How long it is kept") states these
periods as upper bounds, the copies in backups included.

| What | Where | Kept |
| --- | --- | --- |
| Every container's output: Caddy's access log (auth.finance-nl.com's requests with the client's address), nginx's (the app's pages, with `X-Forwarded-For`), the api's, Keycloak's (its error events with addresses), both PostgreSQLs' | the journal, `/var/log/journal`; driver `journald`, tag the container's name | 14 days (`MaxRetentionSec=14day`, files of one day, `MaxFileSec=1day`): nothing older than 15 days |
| sshd (the address of every SSH attempt), fail2ban's sshd jail (it reads the journal), the kernel (ufw's blocked packets), every unit | the journal | the same |
| rsyslog's copy of the journal (`ForwardToSyslog=yes`, the rsyslog package's setting): `/var/log/syslog`, `auth.log`, `kern.log`, `mail.log`, `user.log`, `cron.log` | `/var/log` | rotated daily, 13 old files, `maxage 14` (D-284): at most 14 days and the hour of logrotate's random delay |
| fail2ban's own log (bans, with addresses) | `/var/log/fail2ban.log` | the same |
| Failed and successful logins (`lastb`, `last`; SSH addresses) | `/var/log/btmp`, `/var/log/wtmp` | the same |
| fail2ban's database (bans and the lines that caused them) | `/var/lib/fail2ban/fail2ban.sqlite3` | 1 day (`dbpurgeage`, the package's default; OPS-3's inventory reads it) |
| The last login of each account (root: the admin's address) | `lastlog2`'s database, `/var/lib/lastlog/` | until the next login replaces it (D-287: listed, not changed) |
| Keycloak's user events (sign-ins, registrations, with addresses) and admin events | Keycloak's database, realm `myapps` | 30 and 90 days (D-287: unchanged; D-278's look at registrations reads 30 days); in the dumps up to 61 days longer |
| The deploys' copies of their before-dumps (D-43): whole databases | `/var/lib/finance-deploy/runs/*/finance-*.dump` | 14 days after their run (D-285: `finance-deploy-dumps.timer`, daily at 05:15 UTC); the run folders' other files hold no user data and stay |
| The nightly dumps of both databases | `/var/backups/pg/{finance,auth}` | 14 days, deleted by the next night's run; on the laptop 60 days, deleted by its daily pull |
| Hetzner's backups of the whole disk, all of the above included | Hetzner, the server's location | 7 daily backups, each at most about 8 days ([Hetzner's backups of the server](#hetzners-backups-of-the-server)) |
| One-off copies from the auth server's setup: `/root/keycloak-2026-09-27.sql` (the realm on 2026-09-27, before any user but the owner) and `/root/auth-config-2026-09-27/` (its old `.env`) | `/root` | until deleted by hand (D-287: listed; the PM decides) |

So the bounds the privacy policy states (D-289): logs 15 days on the server, 23 with Hetzner's backups; deleted data 23
days on the server and in its backups, 61 on the laptop; Keycloak's events 91 and 151 days. Logs written before OPS-3's
host settings are gone 15 days after them at the latest: the journal's and rsyslog's older files age out, and the
containers' old `json-file` logs went with their recreation.

**The files**, as [OPS-3's checklist](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ops-3s-deploy-checklist) writes them (its step 4); each package's original is kept in `/root/ops3-before/`:

- `/etc/systemd/journald.conf.d/60-retention.conf`:

  ```text
  # OPS-3 (D-277, D-282): the journal keeps 14 days, in files of one day each, so nothing older than 15 days stays;
  # the size is a safety limit only (finance-tracker deploy/RUNBOOK.md, "Logs").
  [Journal]
  Storage=persistent
  MaxRetentionSec=14day
  MaxFileSec=1day
  SystemMaxUse=1G
  ```

  `SystemMaxUse=1G` is a safety limit only: OPS-3's inventory (step 1) measures today's volume, and 15 days of it stay
  under half of it.
- `/etc/logrotate.d/rsyslog`, `fail2ban`, `btmp` and `wtmp`: the packages' files with `daily`, `rotate 13` and
  `maxage 14` in place of `weekly` or `monthly` and `rotate 4` or `rotate 1`, and without `notifempty` and `minsize`,
  so that an empty or small file still rotates and ages out.
- `/etc/systemd/system/finance-deploy-dumps.service` and `.timer`: `find /var/lib/finance-deploy/runs -mindepth 2
  -maxdepth 2 -type f -name finance-*.dump -mtime +13 -print -delete`, daily at 05:15 UTC, `Persistent=true`. For a
  deploy whose copy is gone, `rollback.sh` says "which is gone: look in /var/backups/pg/finance"; after 14 days the
  dump is the laptop's.

**Reading logs.** `docker compose logs` and `docker logs` read the journal as before: `deploy.sh` and `rollback.sh`
(Flyway, the D-25 line, `Started`), the auth server's commands and this runbook's; OPS-3 ran each of them against
containers with the `journald` driver. They read only the current container's lines; the journal keeps those of a
container that was recreated, for the same 14 days:

```bash
# On the server
journalctl -t finance-tracker-api --since -1h --no-pager
journalctl CONTAINER_NAME=finance-tracker-web -o cat --since today --no-pager
journalctl -t auth-caddy-1 -o cat --since -10min --no-pager
```

**A container takes its logging driver when it is created.** `deploy.sh run` recreates the api and web every time; the
finance `postgres` and the auth stack's three containers only a planned step ([OPS-3's checklist](../docs/runbook-archive/checklists-D3b-accept-to-UX-4.md#ops-3s-deploy-checklist), step 9). `deploy.sh`'s
preflight treats a change of `x-logging` as a change of the postgres service, which stays manual (D-281). After
`rollback.sh` to a commit before OPS-3 (`9af167d`), api and web run with `json-file` again, `postgres` keeps `journald`
until something recreates it, and a plain `docker compose up -d` in `deploy/app` would: so the monthly routine runs
`up -d --no-deps api web` (D-291).

**The way back from the host's log settings**, alone in its block:

```bash
# On the server: only to undo OPS-3's log settings
cd /opt/finance-tracker && {
rm -f /etc/systemd/journald.conf.d/60-retention.conf && systemctl restart systemd-journald
cp /root/ops3-before/rsyslog /root/ops3-before/fail2ban /root/ops3-before/btmp /root/ops3-before/wtmp /etc/logrotate.d/
systemctl disable --now finance-deploy-dumps.timer && rm -f /etc/systemd/system/finance-deploy-dumps.service /etc/systemd/system/finance-deploy-dumps.timer && systemctl daemon-reload
}
```

## Hetzner's backups of the server

Since OPS-3 (D-275) Hetzner's Backups are on for the server `auth-1`. What Hetzner's documentation says (read on
2026-10-26):

- "Backups are automatic copies of a server's disk"; once enabled, daily backups run automatically, and each server has
  seven slots: "If all slots are full, the oldest Backup will be deleted"
  ([Enabling Backups](https://docs.hetzner.com/cloud/servers/getting-started/enabling-backups/),
  [Backups and Snapshots, overview](https://docs.hetzner.com/cloud/servers/backups-snapshots/overview/)). So a backup
  lives about 7 days; the privacy policy counts 8.
- The time: "Our system will automatically select a timeframe in which the Backups will be created"; a user can no
  longer choose it ([Backups and Snapshots, FAQ](https://docs.hetzner.com/cloud/servers/backups-snapshots/faq/)).
- Consistency: Hetzner recommends powering the server off for a consistent disk; for backups "from a running system"
  it can't guarantee data consistency (the FAQ). This server keeps running, so a backup is crash-consistent at best:
  its databases are as after a power cut, which PostgreSQL recovers from by replaying its write-ahead log. **A database
  is restored from its nightly dump** ([Restore from a backup](#restore-from-a-backup); the auth server's
  `PRODUCTION.md`), which `pg-restore-test` checks; a Hetzner backup is for a lost or broken server.
- What it holds: the server's disk; "Backups and Snapshots do not include any Volumes which are attached to your server"
  (the overview; this server has none).
- Where: "in the same location as the cloud server they were created from, but usually in a different data center"
  (the FAQ): Falkenstein, in the EU. Backups are bound to their server and deleted with it; one can be converted into
  a snapshot, which is never deleted automatically (the FAQ).
- The price: about 20% of the server's price, as OPS-3's task states it; the documentation pages read don't give it,
  and the console shows it when Backups are enabled ("Enable & Buy now"): OPS-3's step 3 records it.

The time of day, read in the console's Backups tab of `auth-1` on 2026-11-15 (D-846, D-847; the eight backups are
listed in "Deployed revisions", the row "Not a deploy: OPS-3's open checks" of 2026-11-15): daily at about 10:49 UTC
(one at 10:53 UTC). So no backup overlaps the nightly dumps (02:30 UTC plus up to 10 minutes) or the reboot window
(03:30 to 04:30 UTC, D-125). A daytime deploy may overlap one; that is harmless (a database is restored from its
nightly dump, and a Hetzner backup is crash-consistent at best and is for a lost or broken server), and no rule
follows from it (D-847).

Not confirmed by the documentation: whether a backup runs while the server reboots; how long one takes; and what
happens to the backups when Backups are switched off. An overlap with the dumps, should Hetzner move the time, would be
harmless: a dump being written is a temporary file that `pg-backup` deletes at its next run, and the night before's
dump is complete. One with a reboot is Hetzner's to handle, and the next day's backup replaces it.

**To restore the server from one** (only for a lost or broken server; it overwrites the disk, and everything written
since that backup is lost): Hetzner Console → the project → the server `auth-1` → Backups → the backup's menu → rebuild
the server from it (its disk replaced, its address kept), or create a new server from it (a copy with another address,
to look without touching production; the FAQ). After a rebuild the containers start by their restart policy: check
both stacks (`docker compose ps` in `/opt/auth` and in `/opt/finance-tracker/deploy/app`), run `pg-restore-test auth`
and `pg-restore-test finance`, the auth server's smoke test and the end-to-end suite, and compare with the newest dumps
on the laptop: data written after the backup is only in a newer dump, restored by
[Restore from a backup](#restore-from-a-backup).

## The server's disk and Docker (OPS-5, D-940, D-944)

What grows is the build cache (13.63 GB, 12.83 GB reclaimable on 2026-11-16, against 2.8 GB of images): every deploy builds
both images on the server, and `docker image prune -f` of step 3.5 never touches build cache. Since OPS-5 step 3.7 of
`deploy.sh run` bounds it after each deploy (what a build used within 72 hours stays, 3 GB of the rest is kept), and
`deploy/deploy.sh prune-cache` does the same by hand, alone and under the deploy lock. Measure, read only, **on the server**
(each line's meaning is in [OPS-5's checklist](../docs/runbook-archive/checklists-UX-17-to-HIST-1.md#ops-5s-deploy-checklist-with-the-suite), step A1b):

```bash
# On the server (read only)
cd /opt/finance-tracker && { df -h / /var/lib/docker; du -xsh /var/lib/docker /var/lib/containerd /var/log /var/backups/pg /var/lib/finance-deploy /root/auth-sync-backups 2>&1; docker system df; docker buildx du | tail -n 4; }
```

**The rule for prune on the server (D-940):** only the deploy scripts' own `docker image prune -f` (step 3.5) and `docker builder prune -f --filter until=72h --reserved-space 3GB` (step 3.7 and `prune-cache`) run there, and they touch dangling images and build cache only. Never `docker system prune`, `docker volume prune`, `docker container prune`, `docker network prune`, `-a` or `--volumes`, by hand or in a checklist: both stacks' Postgres volumes live on that host (the app's `postgres` data and Keycloak's), and a volume prune removes every volume no running container holds. The laptop's rule stays (CLAUDE.md): no prune of any kind. The alternative, BuildKit's garbage collection in `/etc/docker/daemon.json`, is not set (no `daemon.json` exists, the step "Check the server" says STOP on one, and a daemon restart restarts both stacks); D-940 has the plus and minus.

## Monitoring

Since OPS-3 (D-276) `.github/workflows/monitor.yml` checks production from outside every 15 minutes (cron
`7,22,37,52 * * * *`), with `.github/scripts/monitor.sh`: `https://app.finance-nl.com/` answers 200 with
`<div id="root">`; `/api/me` without a session answers 401, which only the api container gives (Caddy's 502, 503 or 504
mean the api is down); the realm's discovery document answers 200 with the issuer
`https://auth.finance-nl.com/realms/myapps`; both hosts' certificates verify and have at least 14 days left. Each check
has a timeout (10 s to connect, 20 s in all) and one retry after 10 s. It holds no secret, reaches the server only as a
browser does, and writes nothing.

- **GitHub's schedule is best effort**: a run may start late, or be dropped when GitHub is busy, so an outage shorter
  than the gap between two runs may go unseen.
- **As GitHub ran it** (D-332, read from GitHub's API on 2026-11-05): after #1 and #2 by hand on 2026-10-27, scheduled
  runs #3 (2026-10-27T16:43:48Z) to #42 (2026-11-05T17:36:56Z), 40 in 9 days, 3 to 10 hours apart (about 5½ on
  average), every one `success`. So the monitor sees an outage that lasts some hours, not one of minutes; whether to
  keep it so is open.
- **Who gets the email.** A failed run is notified by GitHub's notification settings: for a scheduled run, to the user
  who created the workflow, later the user who last changed its `cron` line, or the user who enabled a disabled
  schedule again; for a run started by hand, to the user who started it
  ([Notifications for workflow runs](https://docs.github.com/en/actions/concepts/workflows-and-actions/notifications-for-workflow-runs)).
  Here that is the account that pushes this repository, the owner's. That account must have, under GitHub → Settings →
  Notifications → "System" → "Actions", **Email** on ("Only notify for failed workflows" if only failures should
  arrive), and a verified address as its default for notifications
  ([Managing GitHub Actions notifications](https://docs.github.com/en/subscriptions-and-notifications/how-tos/managing-github-actions-notifications)).
  OPS-3's step 16 checks that the email arrives, with a run started by hand that fails on purpose.
- **60 days.** "In a public repository, scheduled workflows are automatically disabled when no repository activity has
  occurred in 60 days"
  ([Disabling and enabling a workflow](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/disable-and-enable-workflows)).
  This repository is public. The weekly check under [Regular checks](#regular-checks) reads the workflow's state
  (`active`, or `disabled_inactivity`). To enable it again: GitHub → the repository → Actions → "Monitor" → "Enable
  workflow"; whoever does it gets the emails from then on. Whether GitHub emails a warning before it disables a
  schedule isn't in the documentation read.
- **The deploy gate.** Scheduled runs attach to `main`'s head, the deployed commit. Since OPS-3 (D-280) `deploy.sh`'s
  gate counts only the check runs of the workflow CI's runs (`.github/workflows/ci.yml`), read from GitHub's list of
  that workflow's runs of the commit and each run's check suite: no monitor run, failed or still running, holds up or
  refuses a deploy, and their number never pushes CI's check runs past one page. OPS-3's own deploy runs `9af167d`'s
  gate, which counts every check run of the commit: there `main` reaches M only in its step 6, shortly before `run`
  (D-283).
- By hand: GitHub → Actions → "Monitor" → "Run workflow"; or on the laptop, read only, `.github/scripts/monitor.sh`
  (exit status 0, or 1 with the failed check named).

### UptimeRobot (D-335)

D-332's question (an outage of minutes goes unseen) is closed by D-335: the GitHub monitor stays as it is, for the
certificates, `/api/me`'s 401 and the realm's issuer, whenever GitHub runs it; and the owner adds **UptimeRobot's free
plan**, under his own account, outside the repository (nothing of it is in this repository, the server or the deploy
scripts):

| Monitor | Type | URL | Interval | Alert |
| --- | --- | --- | --- | --- |
| The site | HTTP(S) | <https://app.finance-nl.com/> | 5 minutes | email to the owner |
| The login service | HTTP(S) | <https://auth.finance-nl.com/realms/myapps/.well-known/openid-configuration> | 5 minutes | email to the owner |

- **What it sees.** Both answer 200 while the web container (through Caddy) and Keycloak are up; anything else, or no
  answer, is "down" and emailed. UptimeRobot counts a 401 as down, so `/api/me` (whose 401 proves the api is up) stays
  the GitHub monitor's alone; an api that is down while the site's page still loads shows only there, within GitHub's
  3 to 10 hours.
- **What it receives.** Only the answers of two public pages, as any browser gets them without signing in: no
  visitor's data, no cookie, no secret. So the privacy policy needs no word for it (D-341): its "Who else processes your
  data" names those who process a user's data, and UptimeRobot processes none.
- **Set up once**, by the owner at <https://uptimerobot.com> (his own account; not a step for an agent): New monitor →
  HTTP(S), the URL, a friendly name, interval 5 minutes, the owner's email as alert contact; the same for the second.
  Then a test: pause and resume one, or point a third, temporary one at a URL that fails (such as
  `https://app.finance-nl.com/api/me`, a 401) and wait for its email, then delete it.
- **Configured on 2026-11-17** (about 11:50Z to 11:56Z, by the PM in the owner's browser, the owner signed in): free plan, the owner's own account, email alerts to the owner with no delay and no repeat, the default location (Europe), a 5-minute interval, the two monitors of the table above; the first checks were Up (the site's in 43 ms). A duplicate of the site's monitor ("app.finance-nl.com", the same URL) was made while the account was being created; the owner decides which one to delete. **The api isn't covered**: UptimeRobot counts `/api/me`'s 401 as down, so an api-only outage is still caught only by the GitHub monitor, hours late. No test of an alert email was made.
- **Planned downtime.** A deploy's restart of `api` and `web` lasts seconds, below one 5-minute check; the host's
  reboots at 04:00 UTC (D-125) may give one "down" and one "up" email. Pause both monitors in UptimeRobot only for longer
  work, and resume them after.

## Regular checks

Weekly:

```bash
# On the server
systemctl list-timers --no-pager 'pg-backup@*' finance-deploy-dumps.timer
cat /var/backups/pg/finance/last-success
journalctl -u pg-backup@finance.service -p err --since -8d --no-pager
df -h /
docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}'
journalctl --disk-usage; journalctl -q --no-pager -o short-iso | head -n 1
```

You should see a next run tonight for each timer, a `last_success` from last night, no error
lines, free disk space, every container below its limit, the journal well under its 1 GB, and its
oldest line at most 15 days old ([Logs](#logs)). The laptop's daily pull raises a desktop
notification by itself when a dump is older than 36 hours.

The monitor and Hetzner's backups, weekly too:

```bash
# On the laptop
curl -fsS -H 'Accept: application/vnd.github+json' https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/workflows/monitor.yml | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["name"], d["state"])'
curl -fsS -H 'Accept: application/vnd.github+json' 'https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/workflows/monitor.yml/runs?per_page=5' | python3 -c 'import json, sys; [print(r["created_at"], r["event"], r["status"], r["conclusion"]) for r in json.load(sys.stdin)["workflow_runs"]]'
```

You should see `Monitor active` and runs of the last day, `schedule`, `completed success` (GitHub starts one every
3 to 10 hours, D-332, not four an hour). In UptimeRobot's dashboard (D-335), the owner's account: both monitors
**Up** and not paused, each with its 5-minute interval, the last day's uptime, and any down period matched by the alert
email it sent.
`disabled_inactivity` means GitHub stopped the schedule after 60 days without activity in the
repository ([Monitoring](#monitoring)). In the Hetzner Console, the server's Backups tab lists 7
backups, the newest from the last day.

Monthly, with the auth server's monthly routine (its `PRODUCTION.md`), which updates the Docker
packages:

```bash
# On the server
systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null
cd /opt/finance-tracker/deploy/app && docker compose build --pull api && docker compose build web && docker compose up -d --no-deps api web
```

You should see `PASS`, then the api rebuilt on the newest Java 21 runtime and `api` and `web`
restarted. `--no-deps api web` since OPS-3 (D-291): a plain `up -d` would also recreate `postgres`
whenever its settings in the compose file differ from the running container's (after a rollback
past OPS-3, its logging driver), which is a planned step of its own ([Logs](#logs)).

`postgres` and the nginx of `web` are pinned to an exact version and build
(`deploy/app/docker-compose.yml`, `frontend/Dockerfile`), so `--pull` doesn't change them. For a
new patch release, **on the laptop**, `docker pull postgres:17.12` or
`docker pull nginxinc/nginx-unprivileged:1.30.6-alpine-slim` prints the new
`Digest: sha256:…`; put the version and digest into the file, commit, and
[update](#update-the-app). A new PostgreSQL
major version needs a dump and a restore, which this runbook doesn't cover.

## Troubleshooting

| What you see | Cause and fix |
| --- | --- |
| The browser warns about the certificate of app.finance-nl.com | Caddy has no certificate yet. On the server, `cd /opt/auth && docker compose logs caddy \| grep app.finance-nl.com` says why; nearly always DNS (step 2). Caddy keeps retrying by itself. |
| `502 Bad Gateway` | The api (for `/api` and the login) or the web container (for pages) is down, or not on `edge`. On the server: `cd /opt/finance-tracker/deploy/app && docker compose ps -a && docker compose logs --tail 50 api`, and the network checks of step 6. |
| Keycloak says `Invalid parameter: redirect_uri` | Step 3.1: the client's redirect URI. |
| The app says "Your account has no access to Finance Tracker" | The user lacks `finance-tracker` → `user`: step 3.2, the default role. Sign out and in again after fixing it in the auth server. |
| After signing in, the app says the login failed | On the server, `cd /opt/finance-tracker/deploy/app && docker compose logs api \| grep 'Login failed'`. `401 Unauthorized`, `invalid_client` or `Invalid client or Invalid client credentials` (Keycloak 26 sends that one as `unauthorized_client`): the client secret in `.env` is wrong. Check it with step 5's token check, write it again with the `read -rs` block of step 5, then `docker compose up -d api`. `Connect timed out` or `UnknownHost`: the api can't reach Keycloak; see the last check of step 6. `authorization_request_not_found`: the next row. |
| The api logs `A late callback of a finished sign-in` or `Login failed: [authorization_request_not_found]`, and Keycloak, in the same second, `RESTART_AUTHENTICATION_ERROR` with `already_logged_in` | A second tab of the same sign-in came back after the first had finished it: typically the tab of a registration, after the verification link signed the user in, in a new tab. Harmless; seen on 2026-09-28. Since D3a (the change log, 2026-09-28), that tab lands in the app when the browser's session is signed in (the first message). The login-failed notice (the second) remains for a session that isn't, as when the link was opened in another browser. |
| Keycloak logs `IDENTITY_PROVIDER_LOGIN_ERROR` with `cookie_not_found` seconds after a successful Google or GitHub sign-in | A second callback of the same sign-in reached Keycloak after the first had finished it, for example after a double click in the provider's account chooser. Harmless; seen on 2026-09-28. |
| Users are sent through Keycloak again while they work, and Keycloak logs `REFRESH_TOKEN_ERROR` with `Maximum allowed refresh token reuse exceeded` | A bug of the app found in D3 and fixed in D3a (the change log, 2026-09-28). Parallel requests each refreshed an expiring access token with the same refresh token; the realm accepts each refresh token once, so the second refresh failed, and the api then ended its session. Now one request of a session refreshes at a time, and the others use its new token ([docs/auth.md](../docs/auth.md), "How a browser session works"). If it shows up again, check that exactly one api instance runs, since the lock is in its memory. To see it: `cd /opt/auth && docker compose logs --since 24h keycloak \| grep REFRESH_TOKEN_ERROR`, and the api's side: `cd /opt/finance-tracker/deploy/app && docker compose logs --since 24h api \| grep 'Keycloak refused'`. The realm doesn't store `REFRESH_TOKEN` events; the api's refreshes and code exchanges are the token endpoint's `POST`s with a `Java/…` user agent in Caddy's access log (`docker compose logs caddy` in `/opt/auth`), and Keycloak's stored `CODE_TO_TOKEN` events tell the code exchanges apart. |
| Someone signed in with Google or GitHub and sees an empty ledger | They used an address that differs from their account's: Keycloak made a separate user. [docs/auth.md](../docs/auth.md), "One person, several users". |
| `finance-tracker-api` is `unhealthy`, and its log says `password authentication failed for user "finance"` | `APP_DB_PASSWORD` in `.env` changed after the database was created. On the server: `cd /opt/finance-tracker/deploy/app && printf "ALTER ROLE finance PASSWORD '%s';\n" "$(sed -n 's/^APP_DB_PASSWORD=//p' .env)" \| docker compose exec -T postgres psql -X -q -U postgres -d postgres && docker compose up -d api`. `printf` and the pipe keep the password out of the process list. |
| `caddy-site install` says `is not valid: nothing was changed` | Caddy's error above it names the line. Fix it on the laptop with `deploy/check-site.sh` ([Change the site file](#change-the-site-file)). |
| `caddy-site` says the running Caddy has an older Caddyfile | On the server, `cd /opt/auth && docker compose restart caddy` (logins pause for seconds), then run the install again. |
| A container restarts again and again | On the server, `docker inspect -f '{{.State.OOMKilled}}' finance-tracker-api` (or another container's name) prints `true` when it ran out of memory. Compare with the [memory budget](#memory-budget). |
| `pg-backup@finance.service` failed | On the server, `journalctl -u pg-backup@finance.service -n 30 --no-pager`. `COMPOSE_DIR … is not a directory`: step 4. `required variable … is missing a value`: `.env` is missing (step 5). `database not ready`: the stack is down (step 6). |
| `pg-restore-test finance` shows `MISMATCH` | The database changed after the dump: the test ran against an older dump, or something changed between the backup and the test. Run `systemctl start pg-backup@finance.service && pg-restore-test finance </dev/null` again. |
| `/privacy` (or another file of the web image) answers `403`, while `/` answers `200`; the web container logs `open() "/usr/share/nginx/html/…" failed (13: Permission denied)` | nginx, as uid 101, can't read that file: it is in the image with a mode only root may read, as after F7's deploy (`umask 077` in the deploy scripts' merge; see its row in [Deployed revisions](#deployed-revisions)). The web container can't be fixed by hand: its root filesystem is read-only, so `docker exec -u 0 finance-tracker-web chmod …` fails with "Read-only file system", and it stays read-only. Only a deploy fixes it (since F7b the image sets its own modes, whatever the clone's). If family budgets are on, switch them off first (D-41). |
| The import fails with `413` | A file is over 20 MiB, the limit in Caddy and in the backend. |

## Not covered

- **No copy beyond the laptop and Hetzner.** Since OPS-3 Hetzner keeps 7 daily backups of the
  whole server, in the same location as the server; if both the server and its backups are lost,
  everything since the laptop's last pull is lost too.
- **Few alerts.** The external monitor ([Monitoring](#monitoring)) emails a failed check of the site,
  the api, the realm or a certificate; the laptop pull notifies an old dump. A failed backup shows up
  only as a failed unit and in the journal, and nothing watches the disk or the memory.
- **One server and one api instance.** Sessions live in the api's memory, so a restart signs
  everyone out.
- **No access log for app.finance-nl.com in Caddy**: the auth server's log block applies to its own
  site only. `docker compose logs web` shows the page requests nginx served, with Caddy's address
  and the client's in `X-Forwarded-For`, for 14 days ([Logs](#logs)).
- **Open registration.** Anyone can sign up, and a new user's first request gives them a starter
  ledger. Nothing removes the ledgers of users who never come back, and there is no rate limit or
  captcha (the auth server's `PRODUCTION.md`, "Spam registrations").
- **Docker's own packages are not in unattended-upgrades** (D-825, after D-812's host update): `docker-ce`,
  `docker-ce-cli`, `containerd.io` and the compose plugin come from Docker's apt repository, which the host's
  unattended-upgrades doesn't take. They are checked monthly by hand, on the day of step 12, after it
  (`apt list --upgradable`; an upgrade restarts every container of both stacks, as on 2026-11-14), and the next
  checklist's pre-flight then expects the new versions.
- **PostgreSQL major upgrades.**
