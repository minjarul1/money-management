# Money Manager server (for Online mode)

One small program that gives the Money Manager app's **Online mode** accounts, sync and a web
dashboard. It has **no dependencies**: you only need [Node.js](https://nodejs.org) 22.13 or newer.
Data is kept in one SQLite file in `data/`. Offline mode does not need it at all.

**Full step-by-step guide (Oracle Cloud free server, any VPS, Docker, Windows): [docs/HOSTING.md](../docs/HOSTING.md).**
On a Linux server the quickest way is `sudo bash deploy/install.sh --domain money.example.com`.

## Run it

**Windows PC:** install Node.js (LTS), then double-click `start-windows.bat`.

**Any Linux server / VPS / Raspberry Pi:**
```sh
node server.mjs          # or: npm start
```

**Docker:**
```sh
docker compose up -d
```

It prints the address to type into the phone app, for example `http://192.168.0.10:8080`.
Open the same address in a browser for the web dashboard.

## Login codes

Codes go by **email** (main way) and, optionally, by **SMS**. Copy `.env.example` to `.env` and fill in:

- **Email (Gmail):** turn on 2-step verification on the Google account, create an *App password*
  (myaccount.google.com/apppasswords), then set `SMTP_HOST=smtp.gmail.com`, `SMTP_PORT=587`,
  `SMTP_USER`, `SMTP_PASS`. Any other SMTP service works the same way.
- **Phone (optional):** set `SMS_URL` to your SMS gateway's API link with `{to}` and `{text}` in it.
  Without it the phone option is hidden in the app and on the web.
- **Nothing set yet?** The codes are printed in the server window, so you can still sign in to your
  own server while setting up. Set `DEV_CODES=0` to switch that off.

After your family has signed up, set `ALLOW_SIGNUP=0` so nobody else can create an account.

## Reach it from outside your home

On your own Wi-Fi, `http://` is fine. Across the internet use **https**, so money data is encrypted:

- **Cloudflare Tunnel** (free, no open ports): `cloudflared tunnel --url http://localhost:8080`
  gives you an `https://….trycloudflare.com` address; a named tunnel keeps a fixed one.
- **VPS with a domain:** put [Caddy](https://caddyserver.com) in front: `caddy reverse-proxy --from money.example.com --to :8080`
  (Caddy gets the certificate by itself).
- Or set `TLS_CERT` and `TLS_KEY` in `.env` to serve https directly.

## Hosting it for other people

Anyone can run their own copy. If you run one for friends, they just type your address in the app.
To make the app open with your server already filled in, build it with
`./gradlew assembleRelease -PonlineServer=https://money.example.com`.

## What is stored, and backups

- `users`: email or phone number; `sessions`: hashed sign-in tokens (180 days);
  `codes`: hashed one-time codes (10 minutes, 5 tries, one per minute, 5 per hour).
- `snapshots`: the latest synced copy of each person's data (the same JSON as the app's backup file).
  It is **not encrypted on disk**, so keep the server and the `data/` folder private, and back that folder up.
- Delete account (in the app's Settings) removes the person, their sessions and their copy.

## API (for the curious)

| Method | Path | |
|---|---|---|
| GET | `/api/health` | name, which logins work |
| POST | `/api/auth/start` | `{email}` or `{phone}` → sends a code |
| POST | `/api/auth/verify` | `{email or phone, code}` → `{token}` |
| GET | `/api/me` | the account and last sync |
| GET/PUT | `/api/data` | the synced copy; PUT needs `{base: version, data}` (409 if out of date) |
| POST | `/api/logout` · DELETE `/api/account` | |

Tests: `npm test`.
