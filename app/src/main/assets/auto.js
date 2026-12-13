(function () {
  if (window.__ran) return; window.__ran = true;
  const job = JSON.parse(Bridge.job());
  const send = (o) => Bridge.report(JSON.stringify(o));
  const $ = (s) => document.querySelector(s);
  const form = () => [...document.querySelectorAll('form')].pop();
  const wait = (ms) => new Promise((r) => setTimeout(r, ms));
  const until = async (fn, ms = 15000) => { for (let t = 0; t < ms; t += 250) { const v = fn(); if (v) return v; await wait(250); } throw new Error('Timed out waiting for the council site'); };
  const links = () => [...document.querySelectorAll('a')].filter((l) => /cancel/i.test(l.innerText + l.href) && !/cookie/i.test(l.href)).map((l) => l.href);
  const text = () => form().innerText.split('Booking process')[0].trim().slice(0, 3000);
  const btn = (re) => [...form().querySelectorAll('button')].find((b) => re.test(b.innerText));
  const finalBtn = () => [...form().querySelectorAll('button[type=submit],input[type=submit]')]
    .find((b) => !/previous|back|start again|^\s*no\b/i.test(b.innerText || b.value) && /confirm|book|submit|complete|next|continue/i.test((b.innerText || '') + ' ' + b.value));
  const check = (el) => { if (el) el.checked = true; };

  (async () => {
    try {
      if (job.mode === 'cancel') {
        const yes = [...document.querySelectorAll('button, input[type=submit]')].find((x) => /yes,?\s*cancel/i.test(x.innerText || x.value || ''));
        const k = 'cx:' + job.id;
        if (yes && !sessionStorage[k]) { sessionStorage[k] = '1'; return yes.click(); }
        await wait(500);
        const said = (document.querySelector('main') || document.body).innerText;
        return send({ type: 'cancelDone', id: job.id, stillOpen: !!yes, confirmed: /has been cancelled|already been cancelled/i.test(said) });
      }
      if (btn(/Book a household waste timeslot/)) sessionStorage.clear();
      const k = 'seen:' + (document.querySelector('h2') ? $('h2').innerText : location.href);
      sessionStorage[k] = (+sessionStorage[k] || 0) + 1;
      if (sessionStorage[k] > 3) throw new Error('The council form keeps rejecting this step');
      if (sessionStorage.__stage === 'final') { sessionStorage.__stage = ''; return send({ type: 'done', text: text(), links: links() }); }
      const h = btn(/Book a household waste timeslot/);
      if (h) { sessionStorage.clear(); return h.click(); }
      if ($('#TermsAgreed[type=checkbox]')) {
        ['TermsAgreed', 'TimeAgreed', 'FollowInstructionsAgreed', 'ClosureAgreed'].forEach((i) => check($('#' + i)));
        send({ type: 'progress', text: 'Accepted terms…' });
        return $('#nextButton').click();
      }
      if ($('input[name=SelectedWasteCategoryIds]')) {
        job.wasteIds.forEach((id) => check($(`input[name=SelectedWasteCategoryIds][value="${id}"]`)));
        send({ type: 'progress', text: 'Waste types set…' });
        return $('#nextButton').click();
      }
      if ($('input[name=SelectedSiteId]')) {
        if (job.mode === 'sites') {
          return send({ type: 'sites', sites: [...document.querySelectorAll('input[name=SelectedSiteId]')].map((r) => {
            let n = r; while (n && !n.querySelector('button')) n = n.parentElement;
            const b = n.querySelector('button');
            const m = (n.innerText || '').match(/(\d\d:\d\d\s*-\s*\d\d:\d\d)/);
            return { id: +r.value, name: b.innerText.replace(/^\s*Select\s*/i, '').trim(), hours: m ? m[1] : '' };
          }) });
        }
        const r = $(`input[name=SelectedSiteId][value="${job.siteId}"]`); check(r);
        let n = r; while (n && !n.querySelector('button')) n = n.parentElement;
        send({ type: 'progress', text: 'Site selected…' });
        return n.querySelector('button').click();
      }
      if ($('#bookingDateId')) {
        if (job.mode === 'avail') {
          const opts = [...$('#bookingDateId').options].filter((o) => o.value !== 'default');
          const days = await Promise.all(opts.map(async (o) => {
            try {
              const r = await fetch(`/umbraco/surface/hwrcbookings/GetTimeSlots?siteId=${job.siteId}&date=${o.value}&isCommercial=false`);
              return { date: o.value, label: o.text, slots: (await r.json()).slots || [] };
            } catch (e) { return { date: o.value, label: o.text, slots: [], error: true }; }
          }));
          return send({ type: 'avail', days });
        }
        const sel = $('#bookingDateId'); sel.value = job.date; sel.dispatchEvent(new Event('change'));
        const b = await until(() => [...document.querySelectorAll('#timeOptions button')].find((x) => x.innerText.trim() === job.slot));
        send({ type: 'progress', text: 'Time slot picked…' });
        return b.click();
      }
      if ($('#Name') && $('#VehicleRegistration')) {
        const me = job.me;
        $('#Name').value = me.name; $('#Email').value = me.email; $('#Postcode').value = me.postcode;
        btn(/Find/).click();
        const opt = await until(() => $('#Uprn') && $('#Uprn').options.length > 1 && ([...$('#Uprn').options].find((o) => me.uprn ? o.value === me.uprn : o.text.toLowerCase().startsWith(me.address.toLowerCase())) || 'missing'), 20000);
        if (opt === 'missing') throw new Error('Your saved address isn’t in the council’s list for ' + me.postcode + '. Re-check it in Settings.');
        $('#Uprn').value = opt.value; $('#Uprn').dispatchEvent(new Event('change'));
        $('#VehicleRegistration').value = me.reg.replace(/\s/g, '').toUpperCase();
        send({ type: 'progress', text: 'Your details filled…' });
        return $('#nextButton').click();
      }
      if ($('#radTrailerYes')) {
        check($(job.trailer ? '#radTrailerYes' : 'input[name=Trailer][value=false]'));
        if (job.trailer) check($(`input[name=TrailerLength][value=${job.trailerLong ? 'true' : 'false'}]`));
        window.__confirm = () => { sessionStorage.__stage = 'confirmed'; $('#nextButton').click(); };
        return send({ type: 'summary', text: text().split('Will you be using')[0].trim() });
      }
      // Anything else = the council's booking summary (or an error page).
      const fb = finalBtn();
      if (sessionStorage.__stage === 'confirmed' && fb) { sessionStorage.__stage = 'final'; send({ type: 'progress', text: 'Confirming with the council…' }); return fb.click(); }
      sessionStorage.__stage = '';
      send({ type: 'done', text: text(), links: links() });
    } catch (e) {
      send({ type: 'error', text: e.message + '\n\n' + (form() ? text() : document.body.innerText.slice(0, 800)) });
    }
  })();
})();
