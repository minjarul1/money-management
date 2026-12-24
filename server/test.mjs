// Server tests: node --test   (uses a throwaway data folder; codes are read from the console)
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mm-test-'));
process.env.DATA_DIR = dir;
process.env.DEV_CODES = '1';
delete process.env.SMTP_HOST;
const { start, normPhone, normEmail, closeDb } = await import('./server.mjs');

const codes = {};
const log = console.log;
console.log = (...a) => { const m = String(a[0]).match(/^\[code\] (\S+): (\d{6})/); if (m) codes[m[1]] = m[2]; else log(...a); };

let server, base;
before(async () => { server = await start(0); base = `http://127.0.0.1:${server.address().port}`; });
after(() => { server.close(); closeDb(); fs.rmSync(dir, { recursive: true, force: true }); });

async function call(method, url, body, token) {
  const res = await fetch(base + url, {
    method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  return { status: res.status, body: await res.json() };
}
async function signIn(who) {
  assert.equal((await call('POST', '/api/auth/start', who)).status, 200);
  const key = who.email ? normEmail(who.email) : normPhone(who.phone);
  const r = await call('POST', '/api/auth/verify', { ...who, code: codes[key] });
  assert.equal(r.status, 200);
  return r.body.token;
}
const snapshot = (n) => ({ app: 'money-manager', format: 1, txns: Array.from({ length: n }, (_, i) => ({ id: i + 1, amount: 100 })), loans: [] });

test('normalises Bangladeshi phone numbers and emails', () => {
  assert.equal(normPhone('01711000000'), '+8801711000000');
  assert.equal(normPhone('+880 1711-000000'), '+8801711000000');
  assert.equal(normPhone('8801711000000'), '+8801711000000');
  assert.equal(normPhone('12345'), null);
  assert.equal(normEmail(' Me@Example.COM '), 'me@example.com');
  assert.equal(normEmail('not-an-email'), null);
});

test('health says which logins work', async () => {
  const r = await call('GET', '/api/health');
  assert.equal(r.body.app, 'money-manager');
  assert.deepEqual(r.body.login, { email: true, phone: true });
});

test('email code login, wrong code, then sync with version check', async () => {
  await call('POST', '/api/auth/start', { email: 'a@example.com' });
  const wrong = await call('POST', '/api/auth/verify', { email: 'a@example.com', code: codes['a@example.com'] === '000000' ? '111111' : '000000' });
  assert.equal(wrong.status, 400);
  assert.equal(wrong.body.error, 'wrong_code');
  assert.equal(wrong.body.left, 4);
  const ok = await call('POST', '/api/auth/verify', { email: 'a@example.com', code: codes['a@example.com'] });
  assert.equal(ok.status, 200);
  const token = ok.body.token;

  // a used code cannot be used twice
  assert.equal((await call('POST', '/api/auth/verify', { email: 'a@example.com', code: codes['a@example.com'] })).status, 400);

  assert.equal((await call('GET', '/api/data', null, token)).body.version, 0);
  const put = await call('PUT', '/api/data', { base: 0, data: snapshot(2) }, token);
  assert.equal(put.body.version, 1);
  const stale = await call('PUT', '/api/data', { base: 0, data: snapshot(3) }, token);
  assert.equal(stale.status, 409);
  assert.equal(stale.body.version, 1);
  const got = await call('GET', '/api/data', null, token);
  assert.equal(got.body.data.txns.length, 2);
});

test('resend is limited and other people cannot read your data', async () => {
  assert.equal((await call('POST', '/api/auth/start', { email: 'wait@example.com' })).status, 200);
  const again = await call('POST', '/api/auth/start', { email: 'wait@example.com' });
  assert.equal(again.status, 429);
  assert.ok(again.body.wait > 0);
  const t1 = await signIn({ email: 'b@example.com' });
  await call('PUT', '/api/data', { base: 0, data: snapshot(5) }, t1);
  const t2 = await signIn({ phone: '01711000000' });
  assert.equal((await call('GET', '/api/data', null, t2)).body.data, null);
  assert.equal((await call('GET', '/api/data', null, 'made-up-token')).status, 401);
  assert.equal((await call('GET', '/api/data')).status, 401);
});

test('sign out and delete account', async () => {
  const t = await signIn({ email: 'c@example.com' });
  assert.equal((await call('POST', '/api/logout', {}, t)).status, 200);
  assert.equal((await call('GET', '/api/me', null, t)).status, 401);
  const t2 = await signIn({ email: 'd@example.com' });
  await call('PUT', '/api/data', { base: 0, data: snapshot(1) }, t2);
  assert.equal((await call('DELETE', '/api/account', {}, t2)).status, 200);
  assert.equal((await call('GET', '/api/me', null, t2)).status, 401);
});

test('dashboard files are served and paths cannot escape', async () => {
  const page = await fetch(base + '/');
  assert.equal(page.status, 200);
  assert.match(await page.text(), /Money Manager/);
  const esc = await fetch(base + '/..%2f..%2fserver.mjs');
  assert.ok(esc.status === 403 || !(await esc.text()).includes('DatabaseSync'));
});

test('an upload from an older app without kind keeps a borrowed debt borrowed', async () => {
  const token = await signIn({ email: 'mixed@example.com' });
  const debt = { id: 1, name: 'Karim', amount: 500, created_ts: 1700000000000, paid: 0, due_day: 20000 };
  const newer = { app: 'money-manager', format: 1, txns: [], loans: [{ ...debt, kind: 'borrowed' }, { ...debt, id: 2, name: 'Rahim', kind: 'lent' }] };
  assert.equal((await call('PUT', '/api/data', { base: 0, data: newer }, token)).status, 200);
  // v0.12 has no kind column: its upload has the same rows without it.
  const older = { app: 'money-manager', format: 1, txns: [], loans: [{ ...debt, paid: 100 }, { ...debt, id: 2, name: 'Rahim' }] };
  assert.equal((await call('PUT', '/api/data', { base: 1, data: older }, token)).status, 200);
  const got = (await call('GET', '/api/data', null, token)).body.data.loans;
  assert.equal(got.find((l) => l.name === 'Karim').kind, 'borrowed');
  assert.equal(got.find((l) => l.name === 'Karim').paid, 100);
  assert.equal(got.find((l) => l.name === 'Rahim').kind, 'lent');
});
