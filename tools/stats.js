// How many phones use Tip Booker, from their anonymous daily check-ins.
//   node tools/stats.js          (text)
//   node tools/stats.js --html   (opens a private page in your browser; nothing is uploaded)
// Needs the Firebase admin key at ~/.tipbooker/firebase-admin.json (never commit it).
const fs = require('fs'), os = require('os'), path = require('path'), crypto = require('crypto');
const key = JSON.parse(fs.readFileSync(path.join(os.homedir(), '.tipbooker', 'firebase-admin.json'), 'utf8'));
const b64 = (o) => Buffer.from(typeof o === 'string' ? o : JSON.stringify(o)).toString('base64url');
async function token() {
  const now = Math.floor(Date.now() / 1000);
  const h = b64({ alg: 'RS256', typ: 'JWT' }), b = b64({ iss: key.client_email, scope: 'https://www.googleapis.com/auth/datastore', aud: key.token_uri, iat: now, exp: now + 3600 });
  const s = crypto.createSign('RSA-SHA256').update(h + '.' + b).sign(key.private_key, 'base64url');
  const r = await fetch(key.token_uri, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${h}.${b}.${s}` }) });
  return (await r.json()).access_token;
}
async function list(t, coll) {
  let docs = [], page = '';
  do {
    const r = await fetch(`https://firestore.googleapis.com/v1/projects/${key.project_id}/databases/(default)/documents/${coll}?pageSize=300${page ? '&pageToken=' + page : ''}`, { headers: { Authorization: 'Bearer ' + t } });
    const j = await r.json(); if (j.error) throw new Error(j.error.message);
    docs = docs.concat(j.documents || []); page = j.nextPageToken;
  } while (page);
  return docs;
}
(async () => {
  const t = await token(), docs = await list(t, 'installs'), errDocs = await list(t, 'errors');
  // one version per phone: the newer of the app and its live screens (names from live/versions.json)
  let names = {}; try { names = await (await fetch('https://raw.githubusercontent.com/Dans541/tip-booker/main/live/versions.json?t=' + Date.now())).json(); } catch (e) {}
  const cmp = (a, b) => { const x = String(a).split('.').map(Number), y = String(b).split('.').map(Number); for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) - (y[i] || 0); return 0; };
  const ver = (r) => { const s = names[r.ui]; return s && cmp(s, r.app) > 0 ? s : r.app; };
  const now = Date.now(), day = 86400e3;
  const f = (d, k, t) => (d.fields[k] || {})[t];
  const rows = docs.map((d) => ({ app: f(d, 'app', 'stringValue'), ui: +f(d, 'ui', 'integerValue'), seen: Date.parse(f(d, 'seen', 'timestampValue')),
    model: f(d, 'model', 'stringValue') || 'unknown phone', android: f(d, 'android', 'stringValue') || '?', active: f(d, 'active', 'booleanValue') }));
  const errs = errDocs.map((d) => ({ app: f(d, 'app', 'stringValue'), ui: +f(d, 'ui', 'integerValue'), seen: Date.parse(f(d, 'seen', 'timestampValue')),
    model: f(d, 'model', 'stringValue'), android: f(d, 'android', 'stringValue'), where: f(d, 'where', 'stringValue'), msg: f(d, 'msg', 'stringValue') }))
    .filter((e) => now - e.seen < 30 * day).sort((a, b) => b.seen - a.seen);
  const when = (ms) => new Date(ms).toLocaleString('en-GB', { timeZone: 'Europe/London', dateStyle: 'medium', timeStyle: 'short' });
  const active = rows.filter((r) => now - r.seen < 30 * day);
  console.log(`Phones seen in the last 30 days: ${active.length}  (last 7 days: ${rows.filter((r) => now - r.seen < 7 * day).length}, ever: ${rows.length})`);
  const by = {}; active.forEach((r) => { const k = `version ${ver(r)}`; by[k] = (by[k] || 0) + 1; });
  Object.entries(by).sort().forEach(([k, n]) => console.log(`  ${k}: ${n}`));
  console.log(`Booked in the last 30 days: ${active.filter((r) => r.active).length} of ${active.length}`);
  console.log('Phones:');
  active.sort((a, b) => b.seen - a.seen).forEach((r) => console.log(`  ${r.model} · Android ${r.android} · version ${ver(r)} · ${r.active ? 'booked recently' : 'no recent booking'} · last seen ${new Date(r.seen).toLocaleString('en-GB', { timeZone: 'Europe/London' })}`));
  console.log(`Problems reported in the last 30 days: ${errs.length}`);
  errs.slice(0, 20).forEach((e) => console.log(`  ${when(e.seen)} · ${e.where} · ${e.model} · version ${ver(e)} · ${e.msg}`));
  if (process.argv.includes('--html')) {
    const h = (s) => String(s == null ? '' : s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
    const tile = (k, v, warn) => `<div class="tile${warn ? ' warn' : ''}"><span>${k}</span><b>${v}</b></div>`;
    const html = `<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Tip Booker stats</title><style>
:root{color-scheme:light dark;--bg:#f6f5f2;--card:#fff;--t2:#6b6f6c;--acc:#0f7a5f;--bad:#c83a2f}@media(prefers-color-scheme:dark){:root{--bg:#0d0f0e;--card:#181b1a;--t2:#9aa19d;--acc:#35c4a0;--bad:#ff6b5e}}
body{margin:0;background:var(--bg);font:15px/1.45 system-ui,Segoe UI,sans-serif}main{max-width:860px;margin:0 auto;padding:32px 20px}h1{margin:0 0 2px;font-size:26px}h2{font-size:15px;color:var(--t2);text-transform:uppercase;letter-spacing:.06em;margin:28px 0 10px}
.sub{color:var(--t2)}.tiles{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:10px;margin-top:20px}.tile{background:var(--card);border-radius:14px;padding:14px 16px}.tile span{display:block;color:var(--t2);font-size:13px}.tile b{font-size:28px}.tile.warn b{color:var(--bad)}
table{width:100%;border-collapse:collapse;background:var(--card);border-radius:14px;overflow:hidden}td,th{text-align:left;padding:10px 14px;border-top:1px solid color-mix(in srgb,var(--t2) 18%,transparent);vertical-align:top}th{border:0;color:var(--t2);font-weight:600;font-size:13px}
.ok{color:var(--acc);font-weight:600}.msg{font-family:ui-monospace,Consolas,monospace;font-size:13px;word-break:break-word}.none{background:var(--card);border-radius:14px;padding:16px;color:var(--t2)}</style></head><body><main>
<h1>Tip Booker</h1><div class="sub">Updated ${h(when(now))} · private to this computer</div>
<div class="tiles">${tile('Phones (30 days)', active.length)}${tile('Last 7 days', rows.filter((r) => now - r.seen < 7 * day).length)}${tile('Booked recently', active.filter((r) => r.active).length)}${tile('Problems (30 days)', errs.length, errs.length)}</div>
<h2>Versions</h2><div class="tiles">${Object.entries(by).sort().map(([k, n]) => tile(h(k), n)).join('')}</div>
<h2>Phones</h2><table><tr><th>Phone</th><th>Android</th><th>Version</th><th>Booked recently</th><th>Last seen</th></tr>${active.map((r) => `<tr><td>${h(r.model)}</td><td>${h(r.android)}</td><td>${h(ver(r))}</td><td>${r.active ? '<span class="ok">Yes</span>' : 'No'}</td><td>${h(when(r.seen))}</td></tr>`).join('')}</table>
<h2>Problems</h2>${errs.length ? `<table><tr><th>When</th><th>Where</th><th>Phone</th><th>Error</th></tr>${errs.slice(0, 100).map((e) => `<tr><td>${h(when(e.seen))}</td><td>${h(e.where)}</td><td>${h(e.model)} · ${h(ver(e))}</td><td class="msg">${h(e.msg)}</td></tr>`).join('')}</table>` : '<div class="none">No problems reported in the last 30 days.</div>'}
</main></body></html>`;
    const out = path.join(os.homedir(), '.tipbooker', 'stats.html');
    fs.writeFileSync(out, html);
    require('child_process').exec(`start "" "${out}"`);
  }
})();
