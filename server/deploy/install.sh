#!/usr/bin/env bash
# Money Manager server: one-command install / update on Ubuntu, Debian or Oracle Linux
# (made for an Oracle Cloud "Always Free" VM, works on any VPS).
#
#   sudo bash install.sh --domain money.example.com      # with HTTPS (recommended)
#   sudo bash install.sh                                 # no domain: plain http on port 8080
#   sudo bash install.sh --update                        # pull the latest code and restart
#
# What it does: installs Node.js 24 (if needed), puts the code in /opt/money-manager, keeps data in
# /var/lib/money-manager, settings in /etc/money-manager.env, runs it as a systemd service under its
# own user, adds Caddy for automatic HTTPS when you give a domain, opens the firewall on the VM,
# and sets up a daily database backup. Safe to run again.
set -euo pipefail

REPO="${REPO:-https://github.com/minjarul1/money-management.git}"
BRANCH="${BRANCH:-main}"
APP_DIR=/opt/money-manager
DATA_DIR=/var/lib/money-manager
ENV_FILE=/etc/money-manager.env
SVC_USER=moneymgr
PORT=8080
DOMAIN=""
UPDATE=0

while [ $# -gt 0 ]; do
  case "$1" in
    --domain) DOMAIN="$2"; shift 2 ;;
    --update) UPDATE=1; shift ;;
    --port) PORT="$2"; shift 2 ;;
    -h|--help) sed -n '2,14p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1"; exit 1 ;;
  esac
done

[ "$(id -u)" -eq 0 ] || { echo "Run with sudo."; exit 1; }
say() { printf '\n\033[1;35m==> %s\033[0m\n' "$*"; }

if command -v apt-get >/dev/null; then PM=apt; elif command -v dnf >/dev/null; then PM=dnf; else echo "Needs apt or dnf."; exit 1; fi
pkg() { if [ $PM = apt ]; then DEBIAN_FRONTEND=noninteractive apt-get install -y -q "$@"; else dnf install -y -q "$@"; fi; }

# ---------------------------------------------------------------- code
say "Getting the code"
[ $PM = apt ] && apt-get update -q
pkg git curl sqlite3 >/dev/null || pkg git curl sqlite >/dev/null
if [ -d "$APP_DIR/.git" ]; then
  git -C "$APP_DIR" fetch -q --depth 1 origin "$BRANCH"
  git -C "$APP_DIR" reset -q --hard "origin/$BRANCH"
else
  git clone -q --depth 1 --branch "$BRANCH" "$REPO" "$APP_DIR"
fi

# ---------------------------------------------------------------- Node.js
need_node=1
if command -v node >/dev/null; then
  v=$(node -p 'process.versions.node.split(".").map(Number).reduce((a,b,i)=>a+b*[1e6,1e3,1][i],0)')
  [ "$v" -ge 22013000 ] && need_node=0
fi
if [ $need_node = 1 ]; then
  say "Installing Node.js 24"
  if [ $PM = apt ]; then curl -fsSL https://deb.nodesource.com/setup_24.x | bash - >/dev/null; else curl -fsSL https://rpm.nodesource.com/setup_24.x | bash - >/dev/null; fi
  pkg nodejs >/dev/null
fi
echo "Node $(node -v)"

if [ $UPDATE = 1 ] && systemctl list-unit-files | grep -q '^money-manager.service'; then
  say "Restarting with the new code"
  systemctl restart money-manager
  sleep 1; systemctl --no-pager --lines=5 status money-manager || true
  exit 0
fi

# ---------------------------------------------------------------- user, data, settings
say "Service user, data folder and settings"
id "$SVC_USER" >/dev/null 2>&1 || useradd --system --home "$DATA_DIR" --shell /usr/sbin/nologin "$SVC_USER"
mkdir -p "$DATA_DIR" "$DATA_DIR/backups"
chown -R "$SVC_USER:$SVC_USER" "$DATA_DIR"
chmod 700 "$DATA_DIR"
if [ ! -f "$ENV_FILE" ]; then
  cp "$APP_DIR/server/.env.example" "$ENV_FILE"
  {
    echo ""
    echo "# --- set by install.sh ---"
    echo "DATA_DIR=$DATA_DIR"
    echo "PORT=$PORT"
    [ -n "$DOMAIN" ] && echo "HOST=127.0.0.1" || echo "HOST=0.0.0.0"
  } >> "$ENV_FILE"
  chmod 600 "$ENV_FILE"
  echo "Created $ENV_FILE (edit it for email codes, then: sudo systemctl restart money-manager)"
fi

# ---------------------------------------------------------------- systemd
say "Background service"
cat > /etc/systemd/system/money-manager.service <<UNIT
[Unit]
Description=Money Manager sync server
After=network-online.target
Wants=network-online.target

[Service]
User=$SVC_USER
EnvironmentFile=$ENV_FILE
WorkingDirectory=$APP_DIR/server
ExecStart=$(command -v node) $APP_DIR/server/server.mjs
Restart=always
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=$DATA_DIR

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable --now money-manager >/dev/null
systemctl restart money-manager

# ---------------------------------------------------------------- HTTPS with Caddy
if [ -n "$DOMAIN" ]; then
  say "HTTPS for $DOMAIN (Caddy)"
  if ! command -v caddy >/dev/null; then
    arch=$(uname -m); case "$arch" in aarch64|arm64) a=arm64 ;; x86_64) a=amd64 ;; *) echo "Unsupported CPU $arch"; exit 1 ;; esac
    curl -fsSL "https://caddyserver.com/api/download?os=linux&arch=$a" -o /usr/local/bin/caddy
    chmod 755 /usr/local/bin/caddy
    id caddy >/dev/null 2>&1 || useradd --system --home /var/lib/caddy --create-home --shell /usr/sbin/nologin caddy
    command -v setcap >/dev/null || pkg libcap2-bin >/dev/null 2>&1 || pkg libcap >/dev/null 2>&1 || true
    setcap cap_net_bind_service=+ep /usr/local/bin/caddy
  fi
  mkdir -p /etc/caddy
  cat > /etc/caddy/Caddyfile <<CADDY
$DOMAIN {
	encode gzip
	reverse_proxy 127.0.0.1:$PORT
}
CADDY
  cat > /etc/systemd/system/caddy.service <<UNIT
[Unit]
Description=Caddy (HTTPS for Money Manager)
After=network-online.target
Wants=network-online.target

[Service]
User=caddy
ExecStart=/usr/local/bin/caddy run --config /etc/caddy/Caddyfile --adapter caddyfile
ExecReload=/usr/local/bin/caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile
Restart=always
AmbientCapabilities=CAP_NET_BIND_SERVICE

[Install]
WantedBy=multi-user.target
UNIT
  systemctl daemon-reload
  systemctl enable --now caddy >/dev/null
  systemctl restart caddy
fi

# ---------------------------------------------------------------- firewall on the VM
say "Opening the firewall on this machine"
PORTS="80 443"; [ -z "$DOMAIN" ] && PORTS="$PORT"
if command -v firewall-cmd >/dev/null && systemctl is-active -q firewalld; then
  for p in $PORTS; do firewall-cmd -q --permanent --add-port="$p/tcp"; done
  firewall-cmd -q --reload
elif command -v iptables >/dev/null; then
  # Oracle's Ubuntu images end the INPUT chain with a REJECT rule: insert ours before it.
  for p in $PORTS; do
    if ! iptables -C INPUT -p tcp --dport "$p" -m state --state NEW -j ACCEPT 2>/dev/null; then
      pos=$(iptables -L INPUT --line-numbers -n | awk '$2=="REJECT"{print $1; exit}')
      if [ -n "$pos" ]; then iptables -I INPUT "$pos" -p tcp --dport "$p" -m state --state NEW -j ACCEPT
      else iptables -A INPUT -p tcp --dport "$p" -m state --state NEW -j ACCEPT; fi
    fi
  done
  if command -v netfilter-persistent >/dev/null; then netfilter-persistent save >/dev/null 2>&1 || true
  else pkg iptables-persistent >/dev/null 2>&1 && netfilter-persistent save >/dev/null 2>&1 || true; fi
fi
echo "Opened: $PORTS (also open them in Oracle Cloud: VCN > Security List > Ingress rules)"

# ---------------------------------------------------------------- daily backup
say "Daily backup (keeps 14 days in $DATA_DIR/backups)"
cat > /etc/cron.daily/money-manager-backup <<CRON
#!/bin/sh
f=$DATA_DIR/backups/money-manager-\$(date +%F).db
sqlite3 $DATA_DIR/money-manager.db ".backup '\$f'" && chown $SVC_USER:$SVC_USER "\$f" && chmod 600 "\$f"
find $DATA_DIR/backups -name 'money-manager-*.db' -mtime +14 -delete
CRON
chmod 755 /etc/cron.daily/money-manager-backup

# ---------------------------------------------------------------- done
sleep 2
if curl -fsS "http://127.0.0.1:$PORT/api/health" >/dev/null; then ok="running"; else ok="NOT answering (see: journalctl -u money-manager -n 50)"; fi
IP=$(curl -fsS -4 https://ifconfig.me 2>/dev/null || hostname -I | awk '{print $1}')
say "Done: the server is $ok"
if [ -n "$DOMAIN" ]; then
  echo "  Address for the app and the browser:  https://$DOMAIN"
  echo "  (DNS for $DOMAIN must point to $IP; the certificate arrives within a minute)"
else
  echo "  Address for the app and the browser:  http://$IP:$PORT"
  echo "  Without a domain this is not encrypted. Re-run with --domain for HTTPS."
fi
echo "  Settings: sudo nano $ENV_FILE   then  sudo systemctl restart money-manager"
echo "  Logs:     journalctl -u money-manager -f"
echo "  Update:   sudo bash $APP_DIR/server/deploy/install.sh --update"
