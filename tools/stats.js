// How many phones use Tip Booker, from their anonymous daily check-ins.
//   node tools/stats.js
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
(async () => {
  const t = await token(); let docs = [], page = '';
  do {
    const r = await fetch(`https://firestore.googleapis.com/v1/projects/${key.project_id}/databases/(default)/documents/installs?pageSize=300${page ? '&pageToken=' + page : ''}`, { headers: { Authorization: 'Bearer ' + t } });
    const j = await r.json(); if (j.error) { console.log(j.error.message); return; }
    docs = docs.concat(j.documents || []); page = j.nextPageToken;
  } while (page);
  // one version per phone: the newer of the app and its live screens (names from live/versions.json)
  let names = {}; try { names = await (await fetch('https://raw.githubusercontent.com/Dans541/tip-booker/main/live/versions.json?t=' + Date.now())).json(); } catch (e) {}
  const cmp = (a, b) => { const x = String(a).split('.').map(Number), y = String(b).split('.').map(Number); for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) - (y[i] || 0); return 0; };
  const ver = (r) => { const s = names[r.ui]; return s && cmp(s, r.app) > 0 ? s : r.app; };
  const now = Date.now(), day = 86400e3;
  const f = (d, k, t) => (d.fields[k] || {})[t];
  const rows = docs.map((d) => ({ app: f(d, 'app', 'stringValue'), ui: +f(d, 'ui', 'integerValue'), seen: Date.parse(f(d, 'seen', 'timestampValue')),
    model: f(d, 'model', 'stringValue') || 'unknown phone', android: f(d, 'android', 'stringValue') || '?', active: f(d, 'active', 'booleanValue') }));
  const active = rows.filter((r) => now - r.seen < 30 * day);
  console.log(`Phones seen in the last 30 days: ${active.length}  (last 7 days: ${rows.filter((r) => now - r.seen < 7 * day).length}, ever: ${rows.length})`);
  const by = {}; active.forEach((r) => { const k = `version ${ver(r)}`; by[k] = (by[k] || 0) + 1; });
  Object.entries(by).sort().forEach(([k, n]) => console.log(`  ${k}: ${n}`));
  console.log(`Booked in the last 30 days: ${active.filter((r) => r.active).length} of ${active.length}`);
  console.log('Phones:');
  active.sort((a, b) => b.seen - a.seen).forEach((r) => console.log(`  ${r.model} · Android ${r.android} · version ${ver(r)} · ${r.active ? 'booked recently' : 'no recent booking'} · last seen ${new Date(r.seen).toLocaleString('en-GB', { timeZone: 'Europe/London' })}`));
})();
