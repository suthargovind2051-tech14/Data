#!/usr/bin/env bash
# Runs vps.sh on a clean Ubuntu machine that already has "Odoo" on it: a website, a database and its own user. For the automatic tests only.
set -Eeuo pipefail
trap 'echo "FAIL at line $LINENO"' ERR
D=cricfy.example.test; HERE=$(cd "$(dirname "$0")" && pwd)
t() { printf 'ok  %s\n' "$*"; }; no() { echo "FAIL $*"; exit 1; }
sudo systemctl start postgresql nginx || { sudo apt-get update -qq; sudo apt-get install -y -qq nginx postgresql >/dev/null; sudo systemctl start postgresql nginx; }
sudo -u postgres psql -qc "create role odoo login createdb password 'odoo-pass'" -c "create database odoo owner odoo"; sudo -u postgres psql -q odoo -c "create table res_partner(id int, name text); insert into res_partner values (1,'A customer'); alter table res_partner owner to odoo"
mkdir -p /tmp/odoo/web && echo '<title>Odoo</title>' > /tmp/odoo/index.html && echo login > /tmp/odoo/web/login; (cd /tmp/odoo && nohup python3 -m http.server 8069 >/dev/null 2>&1 &)
python3 -m http.server 8787 --bind 127.0.0.1 -d /tmp/odoo >/dev/null 2>&1 & # something already sits on CricFy's usual port
sudo openssl req -x509 -newkey rsa:2048 -nodes -days 3 -subj /CN=example.test -keyout /etc/ssl/odoo.key -out /etc/ssl/odoo.crt 2>/dev/null
printf 'server { listen 80; server_name example.test; return 301 https://$host$request_uri; }\nserver { listen 443 ssl; server_name example.test; ssl_certificate /etc/ssl/odoo.crt; ssl_certificate_key /etc/ssl/odoo.key; location / { proxy_pass http://127.0.0.1:8069; } }\n' | sudo tee /etc/nginx/sites-available/odoo >/dev/null
sudo ln -sf /etc/nginx/sites-available/odoo /etc/nginx/sites-enabled/odoo; sudo rm -f /etc/nginx/sites-enabled/default; sudo nginx -t -q; sudo systemctl reload nginx; sleep 1
has() { local want=$1 got; shift; got=$("$@"); [[ $got == *"$want"* ]] || no "expected $want, got: ${got:0:300}"; }
state() { sudo find /etc/nginx /etc/postgresql -type f ! -name '*cricfy*' -exec sha256sum {} + | sort -k2; sudo -u postgres pg_dump odoo | grep -v '^\\\(un\)\?restrict'; sudo -u postgres psql -Atc "select rolname,rolsuper,rolcreatedb from pg_roles where rolname<>'cricfy' order by 1"; which -a node; node -v; }
odoo() { [[ $(curl -fsSk --resolve example.test:443:127.0.0.1 https://example.test/) == *Odoo* ]]; [ "$(curl -sSk --resolve other.test:443:127.0.0.1 https://other.test/ | grep -c Odoo)" = 1 ]; }
api() { curl -sSk --resolve $D:443:127.0.0.1 "https://$D$1" "${@:2}"; }
odoo; state > /tmp/before

sudo bash "$HERE/vps.sh" "not an address" >/dev/null 2>&1 && no "accepted a wrong address"; t "refuses a wrong address"
sudo CRICFY_CERT=self CRICFY_SRC="$HERE/.." bash "$HERE/vps.sh" $D; t "installs"
has '"ok":true' api /v1/health; t "answers over https"
grep -q '^PORT=8788' <(sudo cat /etc/cricfy/env); t "steps aside when its port is taken"
has recovery_code api /v1/auth/signup -H 'content-type: application/json' -d '{"name":"Test Person","username":"test_p","age":30,"phone":"9876543210","upi_id":"tt@okbank","password":"cover-drive-77"}'; t "a sign-up works"
odoo; state > /tmp/after; diff /tmp/before /tmp/after; t "Odoo's site, settings, database and Node.js are exactly as before"
U=$(sudo sed -n 's/^DATABASE_URL=//p' /etc/cricfy/env); psql "${U%/cricfy}/odoo" -Atc 'select * from res_partner' >/dev/null 2>&1 && no "CricFy can read Odoo's data"; t "CricFy can't read Odoo's data"
psql "postgres://odoo:odoo-pass@127.0.0.1/cricfy" -c 'select 1' >/dev/null 2>&1 && no "Odoo's user can open CricFy's database"; t "Odoo's user can't open CricFy's database"
[ "$(sudo stat -c %a:%U /etc/cricfy/env)" = 600:root ]; [[ $(ss -Hltn 'sport = :8788') == *127.0.0.1:8788* ]]; t "secrets are root's alone, and the port isn't open to the internet"
sudo systemctl kill -s KILL cricfy; sleep 9; has '"ok":true' api /v1/health; t "comes back after a crash"
sudo systemctl show cricfy -p MemoryCurrent; sudo sha256sum /etc/cricfy/env > /tmp/env; sudo CRICFY_CERT=self CRICFY_SRC="$HERE/.." bash "$HERE/vps.sh" $D >/dev/null; sudo sha256sum -c --quiet /tmp/env
has '"token"' api /v1/auth/login -H 'content-type: application/json' -d '{"username":"test_p","password":"cover-drive-77"}'; t "an update keeps the people and the secrets"
F=$(sudo find /var/backups/cricfy -name '*.dump' | sort | tail -1); sudo -u postgres createdb restored; sudo cat "$F" | sudo -u postgres pg_restore -d restored; [ "$(sudo -u postgres psql -At restored -c "select count(*) from users where username='test_p'")" = 1 ]; t "the backup can be restored"
sudo bash "$HERE/vps.sh" --remove >/dev/null; odoo; state > /tmp/after; diff /tmp/before /tmp/after; [ ! -e /opt/cricfy ]; t "can be removed, and Odoo is still the same"
