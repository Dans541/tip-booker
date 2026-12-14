// Publishes the current screens (app/src/main/assets/index.html + auto.js) as a signed live update.
//   node tools/ui.js <repo-folder>
// Writes <repo-folder>/live/{index.html,auto.js,manifest.json} and app/src/main/assets/ui.json (built-in version).
// Signs with ~/.tipbooker/ui-signing.pem (never commit it). Then commit + push the repo and run: node tools/push.js ui
const fs = require('fs'), os = require('os'), path = require('path'), crypto = require('crypto');
const repo = process.argv[2]; if (!repo) { console.log('Usage: node tools/ui.js <repo-folder>'); process.exit(1); }
const A = path.join(__dirname, '..', 'app', 'src', 'main', 'assets');
const key = fs.readFileSync(path.join(os.homedir(), '.tipbooker', 'ui-signing.pem'));
const live = path.join(repo, 'live'); fs.mkdirSync(live, { recursive: true });
let prev = 0; try { prev = JSON.parse(fs.readFileSync(path.join(live, 'manifest.json'))).version; } catch (e) {}
const built = JSON.parse(fs.readFileSync(path.join(A, 'ui.json'))).version;
const version = Math.max(prev, built) + 1;
const minApp = 16;   // first app version (1.9) that understands live screens
const html = fs.readFileSync(path.join(A, 'index.html'), 'utf8'), auto = fs.readFileSync(path.join(A, 'auto.js'), 'utf8');
const sha = (s) => crypto.createHash('sha256').update(s, 'utf8').digest('hex');
const msg = `tipbooker-ui|${version}|${minApp}|${sha(html)}|${sha(auto)}`;
const sig = crypto.createSign('SHA256').update(msg).sign(key, 'base64');
fs.writeFileSync(path.join(live, 'index.html'), html); fs.writeFileSync(path.join(live, 'auto.js'), auto);
fs.writeFileSync(path.join(live, 'manifest.json'), JSON.stringify({ version, minApp, index: sha(html), auto: sha(auto), sig }, null, 1));
fs.writeFileSync(path.join(A, 'ui.json'), JSON.stringify({ version }) + '\n');
console.log('screens version', version);
