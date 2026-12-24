// Money Manager web dashboard. No libraries. Everything from the server is inserted as text, never HTML.

const $ = (id) => document.getElementById(id);
const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
const TOKEN = 'mm_token';

/** Tiny element builder: h('div', {class: 'x'}, 'text', child). */
function h(tag, attrs = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v == null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const k of kids.flat()) if (k != null && k !== false) el.append(k instanceof Node ? k : String(k));
  return el;
}

async function api(method, url, body) {
  const headers = { 'Content-Type': 'application/json' };
  const token = localStorage.getItem(TOKEN);
  if (token) headers.Authorization = 'Bearer ' + token;
  const res = await fetch(url, { method, headers, body: body ? JSON.stringify(body) : undefined });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) { const e = new Error(data.error || 'error'); Object.assign(e, data, { status: res.status }); throw e; }
  return data;
}

// ---------------------------------------------------------------- money formatting

const fmt = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 2 });
const tk = (n) => '৳' + fmt.format(Math.round(Math.abs(n) * 100) / 100);
const tkShort = (n) => {
  const a = Math.abs(n);
  if (a >= 1e7) return '৳' + (a / 1e7).toFixed(a >= 1e8 ? 0 : 1) + ' Cr';
  if (a >= 1e5) return '৳' + (a / 1e5).toFixed(a >= 1e6 ? 0 : 1) + ' L';
  return '৳' + fmt.format(Math.round(a));
};
const dayOf = (ms) => { const d = new Date(ms); return Math.floor((ms - d.getTimezoneOffset() * 6e4) / 864e5); };
const today = () => dayOf(Date.now());
const dateOfDay = (day) => new Date(day * 864e5 + new Date().getTimezoneOffset() * 6e4);
const dayLabel = (day) => {
  const diff = today() - day;
  if (diff === 0) return 'Today';
  if (diff === 1) return 'Yesterday';
  return dateOfDay(day).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', year: diff > 300 ? 'numeric' : undefined });
};
const time = (ms) => new Date(ms).toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' });

const SOURCE_COLORS = { bKash: '#E2136E', Nagad: '#F26722', Rocket: '#8C3494', Upay: '#1E62AE', Cash: '#1A1A1B', Bank: '#0098C7' };
const sourceColor = (s) => SOURCE_COLORS[s] || '#5227FF';
const darken = (hex, p) => {
  const n = parseInt(hex.slice(1), 16);
  const c = (x) => Math.max(0, Math.min(255, Math.floor(x * (1 - p)))).toString(16).padStart(2, '0');
  return '#' + c((n >> 16) & 255) + c((n >> 8) & 255) + c(n & 255);
};
const TYPE_NAMES = {
  SEND: 'Sent', RECEIVED: 'Received', CASH_OUT: 'Cash out', CASH_IN: 'Cash in', PAYMENT: 'Payment',
  RECHARGE: 'Recharge', BILL: 'Bill', ADD_MONEY: 'Add money', DEBIT: 'Debit', CREDIT: 'Credit', MANUAL: 'Manual',
};
const typeName = (t) => TYPE_NAMES[t] || (t || '').replaceAll('_', ' ').toLowerCase().replace(/^./, (c) => c.toUpperCase());
const initials = (s) => (s || '?').trim().split(/\s+/).slice(0, 2).map((w) => w[0]).join('').toUpperCase();

// ---------------------------------------------------------------- the folder (DOM version)

function folder({ color, label, papers = [] }) {
  const f = h('div', { class: 'folder', role: 'button', tabindex: '0', 'aria-expanded': 'false', 'aria-label': label });
  f.style.setProperty('--c', color);
  f.style.setProperty('--b', darken(color, 0.12));
  f.append(h('div', { class: 'f-tab' }), h('div', { class: 'f-back' }));
  for (let i = 0; i < 3; i++) {
    const p = papers[i];
    f.append(h('div', { class: `paper p${i}` },
      p ? h('div', {}, h('b', { class: p.dir > 0 ? 'in' : 'out' }, p.title), h('small', {}, p.sub)) :
        h('span', { class: 'lines' }, h('i'), h('i'), h('i'))));
  }
  f.append(h('div', { class: 'flap left' }), h('div', { class: 'flap right' }), label ? h('div', { class: 'f-label' }, label) : null);
  // Papers drift toward the pointer, like the original's onMouseMove (20 % of the distance).
  f.querySelectorAll('.paper').forEach((p) => {
    p.addEventListener('mousemove', (e) => {
      if (!f.classList.contains('open')) return;
      const r = p.getBoundingClientRect();
      const dx = (e.clientX - (r.left + r.width / 2)) * 0.2, dy = (e.clientY - (r.top + r.height / 2)) * 0.2;
      p.style.transform = `${baseTransform(p)} translate(${dx}px, ${dy}px) scale(1.1)`;
    });
    p.addEventListener('mouseleave', () => { p.style.transform = ''; });
  });
  return f;
}
const BASE = { p0: 'translate(-120%, -75%) rotate(-15deg)', p1: 'translate(10%, -75%) rotate(15deg)', p2: 'translate(-50%, -105%) rotate(5deg)' };
const baseTransform = (p) => BASE[[...p.classList].find((c) => BASE[c])];

// ---------------------------------------------------------------- opening animation

function playIntro() {
  const intro = $('intro');
  if (reduced || sessionStorage.getItem('mm_intro')) { intro.remove(); return Promise.resolve(); }
  sessionStorage.setItem('mm_intro', '1');
  const f = intro.querySelector('.folder');
  return new Promise((resolve) => {
    requestAnimationFrame(() => {
      intro.classList.add('play');
      setTimeout(() => f.classList.add('open'), 280);
      setTimeout(() => { intro.classList.add('done'); resolve(); }, 1500);
      setTimeout(() => intro.remove(), 2000);
      intro.addEventListener('click', () => { intro.classList.add('done'); resolve(); }, { once: true });
    });
  });
}

// ---------------------------------------------------------------- sign in

const ERRORS = {
  bad_email: 'That email address does not look right.',
  bad_phone: 'Enter a phone number like 01711000000.',
  phone_disabled: 'This server does not send codes by SMS. Use email.',
  too_many: 'Too many tries. Please wait a while and try again.',
  signup_closed: 'This server is not taking new accounts.',
  send_failed: 'The code could not be sent. Check the address, or ask whoever runs this server.',
  code_expired: 'That code has expired. Send a new one.',
  wrong_code: 'That code is not right.',
};
let method = 'email';
let who = '';
let resendTimer = null;

function setMsg(text, err = false) { const m = $('loginMsg'); m.textContent = text; m.classList.toggle('err', err); }

function setMethod(m) {
  method = m;
  for (const b of $('methodSeg').querySelectorAll('button')) b.setAttribute('aria-selected', String(b.dataset.method === m));
  const input = $('who');
  if (m === 'email') Object.assign(input, { type: 'email', name: 'email', inputMode: 'email', autocomplete: 'email', placeholder: 'you@example.com' });
  else Object.assign(input, { type: 'tel', name: 'phone', inputMode: 'tel', autocomplete: 'tel', placeholder: '01711000000' });
  $('whoLabel').textContent = m === 'email' ? 'Email' : 'Phone number';
  input.value = ''; input.focus();
}

function countdown(sec) {
  const btn = $('resend');
  clearInterval(resendTimer);
  btn.disabled = true;
  const tick = () => {
    btn.textContent = sec > 0 ? `Resend in ${sec}s` : 'Resend';
    if (sec-- <= 0) { clearInterval(resendTimer); btn.disabled = false; }
  };
  tick(); resendTimer = setInterval(tick, 1000);
}

async function sendCode() {
  setMsg('Sending…');
  try {
    const r = await api('POST', '/api/auth/start', { [method]: who });
    $('startForm').hidden = true; $('codeForm').hidden = false;
    $('codeLabel').textContent = `Code sent to ${r.to}`;
    setMsg(`It works for ${r.minutes} minutes.`);
    $('loginFolder').classList.add('open');
    $('code').value = ''; $('code').focus();
    countdown(60);
  } catch (e) {
    if (e.error === 'wait') { countdown(e.wait); $('startForm').hidden = true; $('codeForm').hidden = false; setMsg(`A code was just sent. You can ask again in ${e.wait}s.`); return; }
    setMsg(ERRORS[e.error] || 'Could not reach the server.', true);
  }
}

async function showLogin() {
  $('login').hidden = false;
  try {
    const health = await api('GET', '/api/health');
    $('serverName').textContent = health.name;
    document.title = health.name;
    $('methodSeg').hidden = !health.login.phone;
  } catch { setMsg('Could not reach the server.', true); }
  $('loginFolder').addEventListener('click', (e) => e.currentTarget.classList.toggle('open'));
  $('methodSeg').addEventListener('click', (e) => { const b = e.target.closest('button'); if (b) setMethod(b.dataset.method); });
  $('startForm').addEventListener('submit', (e) => { e.preventDefault(); who = $('who').value.trim(); sendCode(); });
  $('resend').addEventListener('click', sendCode);
  $('changeWho').addEventListener('click', () => {
    $('codeForm').hidden = true; $('startForm').hidden = false; $('loginFolder').classList.remove('open'); setMsg(''); $('who').focus();
  });
  $('code').addEventListener('input', (e) => { e.target.value = e.target.value.replace(/\D/g, '').slice(0, 6); if (e.target.value.length === 6) $('codeForm').requestSubmit(); });
  $('codeForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    setMsg('Checking…');
    try {
      const r = await api('POST', '/api/auth/verify', { [method]: who, code: $('code').value, device: 'Web browser' });
      localStorage.setItem(TOKEN, r.token);
      $('login').hidden = true;
      showApp();
    } catch (err) {
      const card = document.querySelector('.login-card');
      card.classList.remove('shake'); void card.offsetWidth; card.classList.add('shake');
      setMsg((ERRORS[err.error] || 'Could not reach the server.') + (err.left != null ? ` ${err.left} tries left.` : ''), true);
      $('code').select();
    }
  });
  $('who').focus();
}

// ---------------------------------------------------------------- dashboard

let data = null;
let walletFilter = null;
let shown = 60;

async function showApp() {
  $('app').hidden = false;
  $('logout').onclick = async () => { try { await api('POST', '/api/logout'); } catch {} localStorage.removeItem(TOKEN); location.reload(); };
  $('refresh').onclick = load;
  $('search').oninput = () => { shown = 60; renderTxns(); };
  await load();
}

async function load() {
  try {
    const [me, snap] = await Promise.all([api('GET', '/api/me'), api('GET', '/api/data')]);
    $('who-line').textContent = [me.user.email, me.user.phone].filter(Boolean).join(' · ');
    data = snap.data;
    $('footer').textContent = snap.updated ? `Last synced from the phone ${new Date(snap.updated).toLocaleString('en-GB')}` : '';
    render();
  } catch (e) {
    if (e.status === 401) { localStorage.removeItem(TOKEN); location.reload(); }
  }
}

function countUp(el, to, format) {
  if (reduced) { el.textContent = format(to); return; }
  const start = performance.now();
  const step = (t) => {
    const k = Math.min(1, (t - start) / 900), e = 1 - Math.pow(1 - k, 3);
    el.textContent = format(to * e);
    if (k < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

function render() {
  const txns = (data?.txns || []).slice().sort((a, b) => b.ts - a.ts);
  // Money lent and money borrowed (rows from older phones have no kind: lent).
  const all = data?.loans || [];
  const loans = all.filter((l) => (l.kind || 'lent') !== 'borrowed');
  const owes = all.filter((l) => l.kind === 'borrowed');
  $('noData').hidden = Boolean(data);

  // This month
  const m = new Date(); const monthStart = new Date(m.getFullYear(), m.getMonth(), 1).getTime();
  let inn = 0, out = 0;
  for (const t of txns) if (t.ts >= monthStart) { if (t.direction > 0) inn += t.amount; else out += t.amount + (t.fee || 0); }
  $('heroLabel').textContent = 'This month, ' + m.toLocaleDateString('en-GB', { month: 'long' });
  countUp($('heroNet'), inn - out, (v) => (v < 0 ? '−' : '') + tkShort(v));
  $('heroIn').textContent = '↓ In ' + tkShort(inn);
  $('heroOut').textContent = '↑ Out ' + tkShort(out);

  // Loans
  const open = loans.filter((l) => l.amount - l.paid > 0.005);
  const owed = open.reduce((s, l) => s + l.amount - l.paid, 0);
  const late = open.filter((l) => l.due_day < today()).length;
  countUp($('loanOut'), owed, tkShort);
  $('loanCount').textContent = `${open.length} ${open.length === 1 ? 'person' : 'people'}`;
  $('loanLate').textContent = late ? `${late} late` : 'none late';
  const owing = owes.filter((l) => l.amount - l.paid > 0.005);
  $('oweCard').hidden = owes.length === 0;
  $('oweSection').hidden = owes.length === 0;
  countUp($('oweOut'), owing.reduce((s, l) => s + l.amount - l.paid, 0), tkShort);
  $('oweCount').textContent = `${owing.length} ${owing.length === 1 ? 'person' : 'people'}`;
  const oweLate = owing.filter((l) => l.due_day < today()).length;
  $('oweLate').textContent = oweLate ? `${oweLate} late` : 'none late';

  // Account folders (from the phone's accounts; older phones without accounts: one per SMS sender)
  const groups = accountGroups(txns);
  const total = groups.reduce((sum, g) => sum + (g.bal || 0), 0);
  $('accTotal').textContent = groups.length ? ' · total ' + (total < 0 ? '−' : '') + tk(total) : '';
  const wallets = $('wallets'); wallets.replaceChildren();
  for (const { key: source, name, kind, list, bal } of groups) {
    const f = folder({
      color: kindColor(kind, name), label: name,
      papers: list.slice(0, 3).map((t) => ({ dir: t.direction, title: (t.direction > 0 ? '+' : '−') + tkShort(t.amount), sub: t.counterparty || typeName(t.type) })),
    });
    const isOpen = walletFilter === source;
    f.classList.toggle('open', isOpen);
    f.setAttribute('aria-expanded', String(isOpen));
    const toggle = () => {
      walletFilter = walletFilter === source ? null : source; shown = 60;
      for (const other of wallets.querySelectorAll('.folder')) {
        const on = other === f && walletFilter === source;
        other.classList.toggle('open', on); other.setAttribute('aria-expanded', String(on));
      }
      setWalletHint(); renderTxns();
    };
    f.addEventListener('click', toggle);
    f.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); toggle(); } });
    wallets.append(h('div', { class: 'wallet' }, f, h('b', {}, name), h('span', {}, bal != null ? (bal < 0 ? '−' : '') + tk(bal) : 'No balance yet')));
  }
  setWalletHint();
  renderTxns();
  renderLoans(loans, 'loans', false);
  renderLoans(owes, 'owes', true);
}

function setWalletHint() {
  const g = currentGroups.find((x) => x.key === walletFilter);
  $('walletHint').textContent = g ? `Showing ${g.name} only. Click it again to see all.` : 'Click a folder to open it';
}

// ---------------------------------------------------------------- accounts

const KIND_COLORS = { bkash: '#E2136E', nagad: '#F26722', rocket: '#8C3494', upay: '#1E62AE', bank: '#0098C7', card: '#2A2A31', cash: '#1A1A1B', other: '#5227FF' };
const kindColor = (kind, name) => KIND_COLORS[kind] || sourceColor(name);
const hasAccounts = () => Array.isArray(data?.accounts) && data.accounts.length > 0;
const groupKey = (t) => (hasAccounts() ? 'a' + t.account_id : 's' + t.source);
let currentGroups = [];

/** Same rule as the app (AccountMath): newest anchor (typed balance or SMS balance) + everything after it. */
function accountBalance(a, list) {
  const moves = list.slice().sort((x, y) => x.ts - y.ts);
  let anchor = a.opening || 0, anchorTs = a.opening_ts || 0, idx = -1;
  moves.forEach((m, i) => { if (m.sender !== 'manual' && m.balance != null && m.ts >= anchorTs) { anchor = m.balance; anchorTs = m.ts; idx = i; } });
  let total = anchor;
  moves.forEach((m, i) => { if (idx >= 0 ? i > idx : m.ts >= anchorTs) total += m.direction > 0 ? m.amount : -(m.amount + (m.fee || 0)); });
  return total;
}

function accountGroups(txns) {
  if (hasAccounts()) {
    currentGroups = data.accounts.filter((a) => !a.hidden).map((a) => {
      const list = txns.filter((t) => t.account_id === a.id);
      return { key: 'a' + a.id, name: a.name, kind: a.kind, list, bal: accountBalance(a, list) };
    });
  } else {
    const by = new Map();
    for (const t of txns) { if (!by.has(t.source)) by.set(t.source, []); by.get(t.source).push(t); }
    currentGroups = [...by].map(([source, list]) => ({ key: 's' + source, name: source, kind: null, list, bal: list.find((t) => t.balance != null)?.balance ?? null }));
  }
  return currentGroups;
}

function renderTxns() {
  const q = $('search').value.trim().toLowerCase();
  let list = (data?.txns || []).slice().sort((a, b) => b.ts - a.ts);
  if (walletFilter) list = list.filter((t) => groupKey(t) === walletFilter);
  if (q) list = list.filter((t) => [t.counterparty, t.note, t.category, t.source, typeName(t.type), String(t.amount)].some((x) => x && String(x).toLowerCase().includes(q)));
  const box = $('txns'); box.replaceChildren();
  let lastDay = null;
  for (const t of list.slice(0, shown)) {
    const d = dayOf(t.ts);
    if (d !== lastDay) { box.append(h('div', { class: 'day' }, dayLabel(d))); lastDay = d; }
    const name = t.counterparty || typeName(t.type);
    const av = h('div', { class: 'avatar' }, initials(t.source));
    av.style.background = sourceColor(t.source);
    box.append(h('div', { class: 'item' }, av,
      h('div', { class: 'main' }, h('b', {}, name), h('span', {}, [t.source, typeName(t.type), time(t.ts), t.category].filter(Boolean).join(' · '))),
      h('div', { class: 'amt ' + (t.direction > 0 ? 'in' : 'out') }, (t.direction > 0 ? '+' : '−') + tk(t.amount))));
  }
  if (!list.length) box.append(h('p', { class: 'empty' }, q ? 'No transactions match.' : 'No transactions yet.'));
  if (list.length > shown) box.append(h('button', { class: 'more', type: 'button', onclick: () => { shown += 100; renderTxns(); } }, `Show more (${list.length - shown} left)`));
}

const NO_DUE_DAY = 2000000; // the phone's "No fixed date"

function renderLoans(loans, boxId, borrowed) {
  const box = $(boxId); box.replaceChildren();
  const sorted = loans.slice().sort((a, b) => ((a.amount - a.paid <= 0.005) - (b.amount - b.paid <= 0.005)) || a.due_day - b.due_day);
  for (const l of sorted) {
    const left = l.amount - l.paid;
    const paid = left <= 0.005;
    const diff = l.due_day - today();
    const noDate = l.due_day === NO_DUE_DAY;
    const status = paid ? ['paid', 'Paid back'] : noDate ? ['', 'No fixed date'] : diff < 0 ? ['late', `${-diff} day${diff === -1 ? '' : 's'} late`] : diff === 0 ? ['today', 'Due today'] : ['', `Due in ${diff} day${diff === 1 ? '' : 's'}`];
    const bar = h('div', { class: 'bar' }, h('i'));
    bar.firstChild.style.width = Math.min(100, (l.paid / l.amount) * 100) + '%';
    const av = h('div', { class: 'avatar' }, initials(l.name));
    av.style.background = paid ? 'var(--in)' : diff < 0 ? 'var(--out)' : 'var(--brand)';
    box.append(h('div', { class: 'item' }, av,
      h('div', { class: 'main' },
        h('b', {}, l.name),
        h('span', {}, `${tk(l.paid)} of ${tk(l.amount)} ${borrowed ? 'paid back' : 'back'}` + (noDate ? '' : ` · due ${dateOfDay(l.due_day).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })}`)),
        bar),
      h('div', { style: 'text-align:right' }, h('div', { class: 'amt' }, paid ? '' : tk(left)), h('span', { class: 'tag ' + status[0] }, status[1]))));
  }
  if (!loans.length) box.append(h('p', { class: 'empty' }, borrowed ? 'You owe nobody.' : 'No loans yet.'));
}

// ---------------------------------------------------------------- start

await playIntro();
if (localStorage.getItem(TOKEN)) showApp(); else showLogin();
