// Daily check that the Cornwall Council booking form still works with the app's form filler.
// Read-only: drives the real auto.js through its "sites" and "avail" modes, which stop at the list of
// centres and the list of days/times. It never enters personal details and never submits a booking.
//   node tools/watchdog.js [path/to/auto.js]
const fs = require('fs'), path = require('path');
let puppeteer; try { puppeteer = require('puppeteer'); } catch (e) { puppeteer = require('puppeteer-core'); }   // locally: CHROME=<path to chrome>
const FORM = 'https://www.cornwall.gov.uk/rubbish-recycling-and-waste/household-waste-and-recycling-centres/household-waste-and-recycling-centre-booking-form/';
const AUTO = fs.readFileSync(process.argv[2] || path.join(__dirname, '..', 'live', 'auto.js'), 'utf8');
const WASTE = [5];   // "Other" (cardboard, wood, metal): accepted at every centre

async function run(browser, job) {
  const page = await browser.newPage();
  await page.setUserAgent('Mozilla/5.0 (Linux; Android 14) TipBookerWatchdog/1.0');
  let resolve; const result = new Promise((r) => (resolve = r));
  await page.exposeFunction('__report', (s) => { const o = JSON.parse(s); if (o.type !== 'progress') resolve(o); });
  await page.evaluateOnNewDocument((j) => { window.Bridge = { job: () => j, report: (s) => window.__report(s) }; }, JSON.stringify(job));
  page.on('load', async () => {
    try {
      // safety stop: if the form ever reaches the personal-details step, give up instead of going further
      const detailsStep = await page.evaluate(() => !!document.querySelector('input[name*=Email i], input[type=email], input[name*=Registration i]'));
      if (detailsStep) return resolve({ type: 'error', text: 'Reached the details step - stopped for safety' });
      await page.evaluate(AUTO);
    } catch (e) { }
  });
  await page.goto(FORM, { waitUntil: 'load', timeout: 60000 });
  const out = await Promise.race([result, new Promise((r) => setTimeout(() => r({ type: 'error', text: 'Timed out after 90s' }), 90000))]);
  await page.close();
  return out;
}

(async () => {
  const problems = [];
  const browser = await puppeteer.launch({ args: ['--no-sandbox'], ...(process.env.CHROME ? { executablePath: process.env.CHROME } : {}) });
  try {
    const s = await run(browser, { mode: 'sites', wasteIds: WASTE });
    if (s.type !== 'sites' || !s.sites || s.sites.length < 5) problems.push('Centre list: ' + (s.text || JSON.stringify(s)).slice(0, 400));
    else console.log(`OK centres: ${s.sites.length} (${s.sites.map((x) => x.name).join(', ')})`);
    const site = s.sites && s.sites[0];
    if (site) {
      const a = await run(browser, { mode: 'avail', wasteIds: WASTE, siteId: site.id });
      const slots = a.days ? a.days.reduce((n, d) => n + d.slots.length, 0) : 0;
      if (a.type !== 'avail' || !a.days || !a.days.length) problems.push('Days list: ' + (a.text || JSON.stringify(a)).slice(0, 400));
      else if (!slots) problems.push(`Times: ${a.days.length} days found at ${site.name} but no times on any of them`);
      else console.log(`OK times at ${site.name}: ${a.days.length} days, ${slots} times`);
    }
  } catch (e) { problems.push('Watchdog crashed: ' + e.message); }
  await browser.close();
  if (problems.length) { console.log('PROBLEM\n- ' + problems.join('\n- ')); fs.writeFileSync('watchdog-problem.txt', problems.join('\n')); process.exit(1); }
  console.log('All good');
})();
