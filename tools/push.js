// Sends a push to every phone with Tip Booker (Firebase topic "all").
//   node tools/push.js update 1.6                 -> "update ready" notification, opens the Update button
//   node tools/push.js ui                         -> phones fetch the latest signed live screens
//   node tools/push.js notice "Title" "Message"    -> news notification
// Needs the Firebase service account key at ~/.tipbooker/firebase-admin.json (never commit it).
const fs = require('fs'), os = require('os'), path = require('path'), crypto = require('crypto');
const key = JSON.parse(fs.readFileSync(path.join(os.homedir(), '.tipbooker', 'firebase-admin.json'), 'utf8'));
const b64 = (o) => Buffer.from(typeof o === 'string' ? o : JSON.stringify(o)).toString('base64url');

async function token() {
  const now = Math.floor(Date.now() / 1000);
  const head = b64({ alg: 'RS256', typ: 'JWT' }), body = b64({ iss: key.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: key.token_uri, iat: now, exp: now + 3600 });
  const sig = crypto.createSign('RSA-SHA256').update(head + '.' + body).sign(key.private_key, 'base64url');
  const r = await fetch(key.token_uri, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${head}.${body}.${sig}` }) });
  const j = await r.json(); if (!j.access_token) throw new Error('Auth failed: ' + JSON.stringify(j)); return j.access_token;
}

(async () => {
  const [type, a, b] = process.argv.slice(2);
  let data;
  if (type === 'update' && a) data = { type: 'update', version: a, title: `Tip Booker ${a} is ready`, body: 'Tap to install the update.' };
  else if (type === 'ui') data = { type: 'ui' };
  else if (type === 'notice' && a) data = { type: 'notice', title: a, body: b || '' };
  else { console.log('Usage: node tools/push.js update <version> | notice "<title>" "<message>"'); process.exit(1); }
  const r = await fetch(`https://fcm.googleapis.com/v1/projects/${key.project_id}/messages:send`, {
    method: 'POST', headers: { Authorization: 'Bearer ' + await token(), 'Content-Type': 'application/json' },
    body: JSON.stringify({ message: { topic: 'all', data, android: { priority: 'high', ttl: '86400s' } } }) });
  console.log(r.status, await r.text());
})();
