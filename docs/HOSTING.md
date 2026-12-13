# Hosting the Money Manager server

The phone app works fully **offline** with no server. You only need a server for **Online** mode
(sign in, sync, web dashboard). The server is one small program with no dependencies, so it runs
almost anywhere. This guide covers:

1. [Oracle Cloud (Always Free)](#1-oracle-cloud-always-free-recommended): a free server on the internet, step by step
2. [Any other Linux VPS](#2-any-other-linux-server-or-vps)
3. [Docker](#3-docker)
4. [Your own Windows PC at home](#4-a-windows-pc-at-home)

Then: [email codes](#email-login-codes-gmail), [phone codes](#phone-login-codes-optional),
[connecting the app](#connect-the-phone-app), [security checklist](#security-checklist),
[backups and updates](#backups-updates-and-moving), and [troubleshooting](#troubleshooting).

---

## 1. Oracle Cloud (Always Free) (recommended)

Oracle's free tier gives you a small server that is free for as long as you use it. Plan for about
30 minutes the first time.

### 1.1 Create the account and the server

1. Sign up at **cloud.oracle.com** (a card is needed to check who you are; the Always Free resources are not charged).
   Pick a **home region** close to you (for Bangladesh: *India West (Mumbai)* or *Singapore*).
2. In the console open **☰ › Compute › Instances › Create instance**.
3. **Name:** `money-manager`.
4. **Image and shape › Edit:**
   - Image: **Canonical Ubuntu 24.04** (Oracle Linux 9 also works).
   - Shape: **Ampere › VM.Standard.A1.Flex** with **1 OCPU and 6 GB memory** (Always Free).
     If Ampere says "out of capacity", choose **VM.Standard.E2.1.Micro** (also free; slower but fine).
5. **Networking:** keep "Create new virtual cloud network" and "Assign a public IPv4 address".
6. **Add SSH keys:** choose **Generate a key pair for me** and **download both keys**. Keep the private
   key safe: it is the only way into the server.
7. Click **Create** and wait until the state is **Running**. Copy the **Public IP address**.

### 1.2 Open the ports in Oracle's firewall

Oracle blocks everything except SSH by default.

1. On the instance page click the **subnet** link (under *Primary VNIC*), then the **Default Security List**.
2. **Add Ingress Rules**, one per port:

   | Source CIDR | IP protocol | Destination port | Why |
   |---|---|---|---|
   | `0.0.0.0/0` | TCP | `80` | HTTPS certificate check and redirect |
   | `0.0.0.0/0` | TCP | `443` | HTTPS (the app and the dashboard) |

   (Only if you will run **without a domain**: add TCP `8080` instead.)

The install script opens the same ports inside the server itself; you do not need to touch `iptables`.

### 1.3 Get a free domain name (for HTTPS)

Money data should travel encrypted, and that needs a name, not a bare IP.

- **Free:** go to **duckdns.org**, sign in, create a subdomain such as `mymoney`
  and set its IP to your server's public IP. Your address becomes `mymoney.duckdns.org`.
- **Own domain:** add an **A record** (for example `money.example.com`) pointing to the public IP.

Wait until it works: `ping mymoney.duckdns.org` should show your server's IP.

### 1.4 Connect to the server

On Windows open **PowerShell** (on Mac/Linux, a terminal) in the folder with the downloaded key:

```sh
ssh -i ssh-key-2026-12-14.key ubuntu@YOUR.PUBLIC.IP
```

(For Oracle Linux the user is `opc` instead of `ubuntu`. If Windows complains that the key's
permissions are too open, right-click the key › Properties › Security › Advanced, disable inheritance
and leave only your own user.)

### 1.5 Install with one command

```sh
curl -fsSL https://raw.githubusercontent.com/minjarul1/money-management/main/server/deploy/install.sh -o install.sh
sudo bash install.sh --domain mymoney.duckdns.org
```

It installs Node.js, the server, HTTPS (Caddy, with a free automatic certificate), a background
service that starts on boot, the firewall rules and a daily backup. At the end it prints:

```
==> Done: the server is running
  Address for the app and the browser:  https://mymoney.duckdns.org
```

Open that address in your browser: you should see the Money Manager sign-in page.

Next: set up [email codes](#email-login-codes-gmail). Until you do, codes are only shown in the
server log (`journalctl -u money-manager -f`), which is enough to try it yourself.

---

## 2. Any other Linux server or VPS

The same script works on Ubuntu, Debian, Oracle Linux, Rocky/Alma (any machine with `apt` or `dnf`):

```sh
curl -fsSL https://raw.githubusercontent.com/minjarul1/money-management/main/server/deploy/install.sh -o install.sh
sudo bash install.sh --domain money.example.com     # or without --domain for http on port 8080
```

Open ports 80 and 443 in your provider's firewall panel if it has one.

**By hand** (if you prefer to see each step): install Node.js 22.13 or newer, then

```sh
git clone https://github.com/minjarul1/money-management.git
cd money-management/server
cp .env.example .env        # edit it
node server.mjs
```

and put a reverse proxy with HTTPS in front (Caddy: `caddy reverse-proxy --from money.example.com --to :8080`).

## 3. Docker

```sh
git clone https://github.com/minjarul1/money-management.git
cd money-management/server
cp .env.example .env        # edit it
docker compose up -d        # data is kept in ./data
```

Put Caddy, Traefik or nginx with HTTPS in front of port 8080.

## 4. A Windows PC at home

Good for trying it out or for a family on one Wi-Fi.

1. Install **Node.js LTS** from nodejs.org.
2. Download the project (green **Code › Download ZIP** on GitHub) and unzip it.
3. Double-click `server\start-windows.bat`. Allow it through the Windows firewall (private networks).
4. It prints an address like `http://192.168.0.10:8080`: use it in the app while the phone is on the same Wi-Fi.

To reach it from outside without opening your router, run a free **Cloudflare Tunnel**:
`cloudflared tunnel --url http://localhost:8080` gives you an `https://…trycloudflare.com` address.

---

## Email login codes (Gmail)

1. On the Google account that will send the codes, turn on **2-Step Verification**.
2. Open **myaccount.google.com/apppasswords**, create an app password named "Money Manager" and copy the 16 letters.
3. Edit the settings (`sudo nano /etc/money-manager.env` on a server installed with the script,
   or `server/.env` otherwise) and set:

   ```sh
   SMTP_HOST=smtp.gmail.com
   SMTP_PORT=587
   SMTP_USER=yourname@gmail.com
   SMTP_PASS=abcdefghijklmnop
   MAIL_FROM="Money Manager <yourname@gmail.com>"
   DEV_CODES=0
   ```

4. Restart: `sudo systemctl restart money-manager`, then sign in on the website to test.
   Gmail sends up to about 500 emails a day, far more than a family needs.

Any other SMTP service (Brevo, Zoho, Mailgun, your own domain's mail) works the same way:
port 587 uses STARTTLS, port 465 uses TLS.

## Phone login codes (optional)

Email is the main way to sign in. To also allow phone numbers you need an SMS gateway account
(for Bangladesh, for example BulkSMSBD or SSL Wireless; each SMS costs a little). Put its API link
in the settings with `{to}` and `{text}` where the number and message go:

```sh
SMS_URL=https://bulksmsbd.net/api/smsapi?api_key=YOUR_KEY&type=text&senderid=YOUR_ID&number={to}&message={text}
```

If the gateway wants a POST, put the body in `SMS_BODY` (same placeholders). Restart the service.
The **Phone** tab appears in the app and on the website only when this is set.

## Connect the phone app

1. Install the app (see the README), open it, and choose **Online**
   (already using it offline? **Settings › Offline or online › Online**).
2. If the app shows *Free server / My own server*, pick **My own server**. Tap the **Server** line at the
   bottom and type your address, for example `https://mymoney.duckdns.org`.
3. Type your email, tap **Send code**, type the 6-digit code from the email. Your data syncs straight away.
4. Open the same address on a computer to see the dashboard (sign in the same way).

### Offer your server as the app's "Free server"

Build the app with your address:
`./gradlew assembleRelease -PonlineServer=https://mymoney.duckdns.org`.
The sign-in screen then offers two choices: **Free server** (yours, nothing to type: people just enter
their email) and **My own server** (for people who self-host). Without `-PonlineServer` only *My own
server* is offered. Before opening your server to others:
- use HTTPS (a domain + Caddy, section 1), set up email codes (Gmail app password, below) and keep the
  default rate limits;
- remember you hold their money data: keep backups, keep the server updated, and tell them (the app
  already says the server's maker could see the data, and that they can delete their account);
- Gmail sends about 500 emails a day; for many users use a mail provider's SMTP instead.

## Security checklist

- **Use HTTPS** (a domain + the `--domain` option). The app warns about `http://` addresses outside a home network.
- When everyone who should have an account has one, set `ALLOW_SIGNUP=0` and restart. Nobody else can sign up then.
- Set `DEV_CODES=0` once email works, so codes are never written to the log.
- Keep the server updated: `sudo apt update && sudo apt upgrade` now and then, plus the update command below.
- The synced data is stored **unencrypted** in `/var/lib/money-manager`. Only you should have SSH access to the server.
- Codes expire after 10 minutes, allow 5 tries, can be requested once a minute and 5 times an hour.
  Sign-ins last 180 days; **Settings › Sign out** ends one, **Delete online account** removes everything on the server.

## Backups, updates and moving

- **Backups:** a copy of the database is made every day in `/var/lib/money-manager/backups` (14 days kept).
  Copy one to your PC now and then:
  `scp -i KEY ubuntu@IP:/var/lib/money-manager/backups/money-manager-2026-12-14.db .`
  (Each phone also keeps its full data, and *Settings › Back up to a file* works in both modes.)
- **Update** to the latest version: `sudo bash /opt/money-manager/server/deploy/install.sh --update`
- **Move** to another server: install there, stop the service on both
  (`sudo systemctl stop money-manager`), copy `/var/lib/money-manager/money-manager.db` and
  `/etc/money-manager.env` across, start it, and point the domain to the new IP.

## Troubleshooting

| Problem | What to check |
|---|---|
| Browser can't open the address | Oracle **Security List** rules (step 1.2); `sudo systemctl status money-manager caddy`; does the domain point to the right IP (`ping`)? |
| Certificate error | Ports 80 and 443 must be open for Caddy to get the certificate: `journalctl -u caddy -n 50` |
| "The code could not be sent" | `journalctl -u money-manager -n 50` shows the SMTP error; usually a wrong app password or 2-Step Verification is off |
| No email arrives | Look in spam; check `MAIL_FROM` uses the same address as `SMTP_USER` |
| App says "That address is not a Money Manager server" | Use the base address only (no `/api`), with `https://` |
| App: "Could not reach the server" on mobile data | You used a home address (`192.168…`); use the domain instead |
| Out of capacity creating the Oracle VM | Try another availability domain, the E2.1.Micro shape, or again later |

Logs: `journalctl -u money-manager -f` · Settings: `/etc/money-manager.env` · Data: `/var/lib/money-manager`
