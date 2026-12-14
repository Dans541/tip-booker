// Publishes the current screens (app/src/main/assets/index.html + auto.js) as a signed live update.
//   node tools/ui.js <repo-folder> [version-name]   (default: next patch, e.g. 1.9.3)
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
// version name shown to users: next patch after the newer of the last screens release and the app build
const gradle = fs.readFileSync(path.join(__dirname, '..', 'app', 'build.gradle'), 'utf8');
const appName = (gradle.match(/versionName '([\d.]+)'/) || [])[1] || '0';
let prevName = '0'; try { prevName = JSON.parse(fs.readFileSync(path.join(live, 'manifest.json'))).name || '0'; } catch (e) {}
const cmp = (a, b) => { const x = a.split('.').map(Number), y = b.split('.').map(Number); for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) - (y[i] || 0); return 0; };
const base = cmp(prevName, appName) > 0 ? prevName : appName, p = base.split('.').map(Number); while (p.length < 3) p.push(0); p[2]++;
const name = process.argv[3] || p.join('.');
const ixPath = path.join(A, 'index.html');
fs.writeFileSync(ixPath, fs.readFileSync(ixPath, 'utf8').replace(/const UI_NAME = '[^']*';/, `const UI_NAME = '${name}';`));
const html = fs.readFileSync(path.join(A, 'index.html'), 'utf8'), auto = fs.readFileSync(path.join(A, 'auto.js'), 'utf8');
const sha = (s) => crypto.createHash('sha256').update(s, 'utf8').digest('hex');
const msg = `tipbooker-ui|${version}|${minApp}|${sha(html)}|${sha(auto)}`;
const sig = crypto.createSign('SHA256').update(msg).sign(key, 'base64');
fs.writeFileSync(path.join(live, 'index.html'), html); fs.writeFileSync(path.join(live, 'auto.js'), auto);
fs.writeFileSync(path.join(live, 'manifest.json'), JSON.stringify({ version, name, minApp, index: sha(html), auto: sha(auto), sig }, null, 1));
fs.writeFileSync(path.join(A, 'ui.json'), JSON.stringify({ version, name }) + '\n');
let hist = {}; try { hist = JSON.parse(fs.readFileSync(path.join(live, 'versions.json'))); } catch (e) {}
hist[version] = name; fs.writeFileSync(path.join(live, 'versions.json'), JSON.stringify(hist, null, 1));
console.log(`published version ${name} (screens #${version})`);
