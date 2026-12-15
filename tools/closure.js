// Adds a centre closure to closures.json in the repo; the app shows it on the "Which centre?" list.
//   node tools/closure.js <repo-folder> "<centre or all>" <from YYYY-MM-DD> [to YYYY-MM-DD] ["note"]
//   node tools/closure.js <repo-folder> --list
// Past closures are dropped automatically. Commit and push the repo afterwards.
const fs = require('fs'), path = require('path');
const [repo, site, from, a, b] = process.argv.slice(2);
const file = path.join(repo, 'closures.json');
let list = []; try { list = JSON.parse(fs.readFileSync(file, 'utf8')); } catch (e) {}
const today = new Date().toISOString().slice(0, 10), isDate = (s) => /^\d{4}-\d{2}-\d{2}$/.test(s || '');
list = list.filter((c) => (c.to || c.from) >= today);
if (site && site !== '--list') {
  if (!isDate(from)) { console.log('from must be YYYY-MM-DD'); process.exit(1); }
  const to = isDate(a) ? a : from, note = isDate(a) ? b : a;
  list.push({ site, from, to, ...(note ? { note } : {}) });
  list.sort((x, y) => x.from.localeCompare(y.from));
}
fs.writeFileSync(file, JSON.stringify(list, null, 1) + '\n');
console.log(list.length ? list.map((c) => `${c.site}: ${c.from}${c.to !== c.from ? ' to ' + c.to : ''}${c.note ? ' (' + c.note + ')' : ''}`).join('\n') : 'No closures');
