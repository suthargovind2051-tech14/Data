#!/usr/bin/env bash
# Puts the CricFy server on an Ubuntu or Debian machine that may already run something else, such as Odoo.
#   sudo bash vps.sh cricfy.example.com     install, or update
#   sudo bash vps.sh --remove               take it away again (the database and backups stay)
#
# What it adds:   a user "cricfy", /opt/cricfy, /etc/cricfy, a service "cricfy", a database "cricfy",
#                 one nginx site file, one certificate, a nightly backup in /var/backups/cricfy
# What it never touches: any other site, service, database or program. It changes no existing file.
set -Eeuo pipefail
main() {
REPO=suthargovind2051-tech14/Data; REF=${CRICFY_REF:-claude/wizardly-hamilton-s04gyn}
# "zz" loads it last, so that it never becomes the site for unknown addresses.
NODE=22; SITE=/etc/nginx/sites-available/zz-cricfy; LINK=/etc/nginx/sites-enabled/zz-cricfy; ENV=/etc/cricfy/env; APP=/opt/cricfy
say() { printf '\n\033[1m%s\033[0m\n' "$*"; }; ok() { printf '  ✓ %s\n' "$*"; }; die() { printf '\n\033[31mStopped: %s\033[0m\n' "$*" >&2; exit 1; }
trap 'printf "\n\033[31mSomething went wrong at line %s. Nothing else on this server was changed. Send Claude the last 20 lines.\033[0m\n" $LINENO >&2' ERR
[ "$(id -u)" = 0 ] || die "run this with sudo."
command -v apt-get >/dev/null || die "this needs Ubuntu or Debian."
reload_nginx() { nginx -t -q 2>/tmp/cricfy-nginx || { cat /tmp/cricfy-nginx >&2; return 1; }; systemctl reload nginx; }

if [ "${1:-}" = --remove ]; then
  systemctl disable --now cricfy cricfy-backup.timer 2>/dev/null || true
  rm -f $LINK $SITE /etc/systemd/system/cricfy.service /etc/systemd/system/cricfy-backup.{service,timer}; systemctl daemon-reload; reload_nginx || true; rm -rf $APP
  say "CricFy is removed. Its database, /etc/cricfy and /var/backups/cricfy are still here."; exit 0
fi

DOMAIN=${1:-}; [[ $DOMAIN =~ ^([a-z0-9-]+\.)+[a-z]{2,}$ ]] || die "give the address, like: sudo bash vps.sh cricfy.example.com"

say "1. Looking at this server"
. /etc/os-release; ok "$PRETTY_NAME, $(free -m | awk '/^Mem/{print $2}') MB memory, $(df -Pm / | awk 'NR==2{print $4}') MB free disk"
[ "$(df -Pm / | awk 'NR==2{print $4}')" -gt 1500 ] || die "it needs 1.5 GB of free disk."
[ "$(free -m | awk '/^Mem/{print $7}')" -gt 300 ] || die "it needs 300 MB of free memory."
systemctl is-active -q nginx || die "nginx isn't running as a normal service here. Tell Claude, and it will adapt this."
grep -qE '^\s*include\s+/etc/nginx/sites-enabled/' /etc/nginx/nginx.conf || die "nginx is set up in an unusual way here. Tell Claude, and it will adapt this."
nginx -t -q 2>/dev/null || die "nginx already has a mistake in its settings. Fix that first: sudo nginx -t"
for f in /etc/nginx/sites-enabled/*; do [ "$f" = $LINK ] || ! [ -e "$f" ] || ! grep -qwF "$DOMAIN" "$f" || die "$DOMAIN is already used by $f"; done
if [ "${CRICFY_CERT:-}" != self ]; then
  IP=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1{print $1}') || true; [ -n "${IP:-}" ] || die "$DOMAIN doesn't exist yet. Add the DNS record first, wait 5 minutes, and run this again."
  ME=$(curl -4 -fsS -m 15 https://api.ipify.org || true); [ -z "$ME" ] || [ "$ME" = "$IP" ] || die "$DOMAIN points to $IP, but this server is $ME. Correct the DNS record."
  ok "$DOMAIN points here"
fi

say "2. Installing what's missing"
need=(); command -v curl >/dev/null || need+=(curl); command -v xz >/dev/null || need+=(xz-utils); command -v openssl >/dev/null || need+=(openssl); command -v pg_lsclusters >/dev/null && [ -n "$(pg_lsclusters -h)" ] || need+=(postgresql)
[ "${CRICFY_CERT:-}" = self ] || command -v certbot >/dev/null || need+=(certbot)
if [ ${#need[@]} -gt 0 ]; then apt-get update -qq; DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get install -y -qq --no-upgrade "${need[@]}" >/dev/null; fi
id cricfy >/dev/null 2>&1 || useradd --system --home-dir $APP --shell /usr/sbin/nologin cricfy
install -d -m 755 $APP; install -d -m 700 /etc/cricfy /var/backups/cricfy
# Its own copy of Node.js, so that the one Odoo may use stays as it is.
case $(uname -m) in x86_64) A=x64;; aarch64) A=arm64;; *) die "this kind of processor isn't supported.";; esac
if [ ! -x $APP/node/bin/node ]; then
  T=$(mktemp -d); curl -fsS -m 60 "https://nodejs.org/dist/latest-v$NODE.x/SHASUMS256.txt" -o "$T/sums"; F=$(awk '{print $2}' "$T/sums" | grep "linux-$A.tar.xz$")
  curl -fsS -m 300 "https://nodejs.org/dist/latest-v$NODE.x/$F" -o "$T/$F"; (cd "$T" && grep " $F$" sums | sha256sum -c --quiet) || die "the Node.js download was damaged. Run this again."
  mkdir -p $APP/node && tar -xJf "$T/$F" -C $APP/node --strip-components=1; rm -rf "$T"
fi
ok "Node.js $($APP/node/bin/node -v), only for CricFy"

say "3. A database of its own"
# The newest running cluster on this machine, next to any other database. No other database is opened.
read -r VER PORT <<<"$(pg_lsclusters -h | awk '$4 ~ /^online/{print $1,$3}' | sort -V | tail -1)"; [ -n "${PORT:-}" ] || die "PostgreSQL isn't running."
[ "${VER%%.*}" -ge 14 ] || die "PostgreSQL $VER is too old. It needs 14 or newer."
pg() { (cd /tmp && runuser -u postgres -- psql -p "$PORT" -qAtX -v ON_ERROR_STOP=1 "$@"); }
if [ ! -f $ENV ]; then
  PW=$(openssl rand -hex 24); [ -z "$(pg -c "select 1 from pg_roles where rolname='cricfy'")" ] && pg -c "create role cricfy login nosuperuser nocreatedb nocreaterole"
  pg <<<"alter role cricfy password '$PW';"
  [ -n "$(pg -c "select 1 from pg_database where datname='cricfy'")" ] || pg -c "create database cricfy owner cricfy encoding 'UTF8' template template0"
  pg -c "revoke connect on database cricfy from public"
  WEB=8787; while [ -n "$(ss -Hltn "sport = :$WEB")" ]; do WEB=$((WEB + 1)); done
  (umask 077; cat > $ENV <<X
DATABASE_URL=postgres://cricfy:$PW@127.0.0.1:$PORT/cricfy
APP_SECRET=$(openssl rand -hex 32)
JOB_SECRET=$(openssl rand -hex 32)
HOST=127.0.0.1
PORT=$WEB
TRUST_PROXY=1
FILES=db
X
  )
fi
WEB=$(sed -n 's/^PORT=//p' $ENV); ok "PostgreSQL $VER, database \"cricfy\""

say "4. The CricFy server"
T=$(mktemp -d); if [ -n "${CRICFY_SRC:-}" ]; then cp -R "$CRICFY_SRC" "$T/server"; else curl -fsSL -m 120 "https://codeload.github.com/$REPO/tar.gz/$REF" | tar -xz -C "$T" --strip-components=2 --wildcards '*/cricfy/server'; fi
rm -rf "$T/server/node_modules" $APP/new; mv "$T/server" $APP/new; rm -rf "$T"; chown -R cricfy:cricfy $APP/new
(cd $APP/new && runuser -u cricfy -- env HOME=$APP/new npm_config_update_notifier=false PATH=$APP/node/bin:/usr/bin:/bin bash -c 'npm ci --no-audit --no-fund --loglevel=error && npm run -s build && npm prune --omit=dev --no-audit --no-fund --loglevel=error && rm -rf .npm') || die "building the server failed."
rm -rf $APP/old; [ ! -d $APP/server ] || mv $APP/server $APP/old; mv $APP/new $APP/server; chown -R root:root $APP/server
cat > /etc/systemd/system/cricfy.service <<X
[Unit]
Description=CricFy server
After=network-online.target postgresql.service
Wants=network-online.target
[Service]
User=cricfy
EnvironmentFile=$ENV
WorkingDirectory=$APP/server
ExecStart=$APP/node/bin/node --max-old-space-size=200 dist/node.js
Restart=always
RestartSec=5
# It can't take what other programs need, and it can't write anywhere.
MemoryMax=400M
CPUWeight=50
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=yes
PrivateTmp=yes
PrivateDevices=yes
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
[Install]
WantedBy=multi-user.target
X
systemctl daemon-reload; systemctl enable -q cricfy; systemctl restart cricfy
for _ in $(seq 40); do curl -fsS -m 3 "http://127.0.0.1:$WEB/v1/health" >/dev/null 2>&1 && break; sleep .5; done
curl -fsS -m 3 "http://127.0.0.1:$WEB/v1/health" >/dev/null || { journalctl -u cricfy -n 20 --no-pager >&2; die "the server didn't start."; }; ok "running, and it starts again by itself after a restart"

say "5. The address, with https"
web() { cat <<X
# CricFy. Made by vps.sh. Other sites are in files of their own.
server {
    listen 80;
    server_name $DOMAIN;
    location /.well-known/acme-challenge/ { root /var/www/cricfy; }
    location / { return 301 https://\$host\$request_uri; }
}
X
[ "$1" = 80 ] || cat <<X
server {
    listen 443 ssl;
    server_name $DOMAIN;
    ssl_certificate $CRT;
    ssl_certificate_key $KEY;
    ssl_protocols TLSv1.2 TLSv1.3;
    client_max_body_size 6m;
    access_log off;
    location / {
        proxy_pass http://127.0.0.1:$WEB;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-For \$remote_addr;
        proxy_set_header CF-Connecting-IP "";
        proxy_read_timeout 60s;
    }
}
X
}
put() { web "$1" > $SITE; ln -sfn $SITE $LINK; reload_nginx || { rm -f $LINK $SITE; die "nginx refused the new site, so it was taken out again. Your other sites are not affected."; }; }
install -d /var/www/cricfy
if [ "${CRICFY_CERT:-}" = self ]; then CRT=/etc/cricfy/tls.crt KEY=/etc/cricfy/tls.key; [ -f $CRT ] || openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj "/CN=$DOMAIN" -addext "subjectAltName=DNS:$DOMAIN" -keyout $KEY -out $CRT 2>/dev/null
else
  CRT=/etc/letsencrypt/live/$DOMAIN/fullchain.pem KEY=/etc/letsencrypt/live/$DOMAIN/privkey.pem
  if [ ! -f "$CRT" ]; then put 80; echo "  Let's Encrypt gives the free certificate. If it asks something, answer it."
    certbot certonly --webroot -w /var/www/cricfy -d "$DOMAIN" --cert-name "$DOMAIN" --deploy-hook "systemctl reload nginx" </dev/tty || { rm -f $LINK $SITE; reload_nginx; die "no certificate. Your other sites are not affected."; }; fi
fi
put 443; ok "https://$DOMAIN"

say "6. A backup every night, kept for 14 days"
cat > $APP/backup.sh <<X
#!/bin/sh
set -e; umask 077; cd /tmp; F=/var/backups/cricfy/\$(date +%F).dump
runuser -u postgres -- pg_dump -p $PORT -Fc cricfy > "\$F.part"; mv "\$F.part" "\$F"; find /var/backups/cricfy -name '*.dump' -mtime +14 -delete
X
chmod 700 $APP/backup.sh
printf '[Unit]\nDescription=CricFy backup\n[Service]\nType=oneshot\nExecStart=%s/backup.sh\n' $APP > /etc/systemd/system/cricfy-backup.service
printf '[Unit]\nDescription=CricFy backup every night\n[Timer]\nOnCalendar=*-*-* 22:15:00 UTC\nPersistent=true\n[Install]\nWantedBy=timers.target\n' > /etc/systemd/system/cricfy-backup.timer
systemctl daemon-reload; systemctl enable -q --now cricfy-backup.timer; systemctl start cricfy-backup; ok "the first one is saved"

K=(); [ "${CRICFY_CERT:-}" = self ] && K=(-k)
sleep 1; [[ $(curl -fsS -m 15 "${K[@]}" --resolve "$DOMAIN:443:127.0.0.1" "https://$DOMAIN/v1/health") == *'"ok":true'* ]] || die "the address doesn't answer yet. Tell Claude."
printf '\n\033[32m\033[1mDone. CricFy is online at https://%s\033[0m\nTell Claude: "it says done".\n' "$DOMAIN"
}
# Read the whole file before doing anything, so that a broken download never runs half of it.
main "$@"
