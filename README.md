# Tip Booker

An unofficial Android app for booking a slot at a Cornwall Council household waste and recycling centre.

It fills in the council's own online booking form for you in the background, so you pick what you're taking, a centre and a time, and get your booking reference. Nothing is sent anywhere except Cornwall Council's website.

Not affiliated with or endorsed by Cornwall Council.

## Install

Download the latest `TipBooker.apk` from [Releases](../../releases) and open it on your phone. The app checks this page for updates and offers to install new versions.

## Privacy

Your name, email, vehicles, addresses and bookings are stored only on your phone. They are sent only to Cornwall Council, as part of the booking form. App backups are disabled.

Once a day the app sends an anonymous check-in to Firebase: a random id made on the phone, the app version, the screens version, the time, the phone model and Android version, and yes/no for whether a booking was made in the last 30 days. Nothing else: no name, email, vehicle, address, booking details or location. It's used only to count how many phones run the app (`node tools/stats.js`). The database rules are in `firestore.rules`: phones can only write their own check-in, and nobody can read them except the publisher.

## Features

- Book in four steps: waste type, centre, day and time, confirm
- See full and closed days, and get a notification when a slot opens on a full day
- Cancel bookings from inside the app
- Home screen widget with your next booking
- Light and dark mode

## Instant pushes (Firebase)

Phones on 1.6 or later get pushes within seconds through Firebase Cloud Messaging (topic `all`). From a computer with the project's Firebase key at `~/.tipbooker/firebase-admin.json`:

```
node tools/push.js update 1.6
node tools/push.js notice "Bodmin closed Monday" "Bodmin recycling centre is closed on Monday."
```

Firebase settings for the build are read from `~/.tipbooker/firebase.properties`. Neither file is in this repository.

## Live screen updates

The app's screens (`index.html`) and form filler (`auto.js`) update without installing anything. Phones on 1.9+ download `live/` from this repo and use it only if `live/manifest.json` carries a valid signature from the publisher's key (`~/.tipbooker/ui-signing.pem`, not in this repo). If a live version fails to start twice, the app falls back to its built-in screens.

```
node tools/ui.js <path-to-this-repo>   # sign and write live/
git commit -am "screens" && git push
node tools/push.js ui                  # tell phones to fetch now
```

## Sending a notification (backup)

Every phone with the app checks `notices.json` about every 30 minutes and shows each new notice once. To send one, add an entry (edit the file on GitHub and commit):

```json
[
  { "id": "2026-12-20-closure", "title": "Bodmin closed Monday", "body": "Bodmin recycling centre is closed on Monday 22 December.", "until": "2026-12-22" }
]
```

- `id` must be new for each notice. Phones remember which ids they've shown.
- `until` (optional) stops it being shown after that date.
- Notices already in the file when someone installs the app aren't shown to them.

## Council form watchdog

Every morning a GitHub Action (`.github/workflows/watchdog.yml`) runs the phones' form filler (`live/auto.js`) against the council's booking form in a headless browser. It only lists the centres and available times: it never enters details or makes a booking. If anything doesn't work, it opens an issue labelled `watchdog`.

## Build

Android SDK 35, JDK 17, Gradle 8.9:

```
gradle assembleRelease
```

Release signing reads `~/.tipbooker/keystore.properties`, which is not part of this repository.

## Problem reports

If the app crashes, a screen hits an error, or a booking fails, the app sends an anonymous report: where it happened, the error text, the app version, phone model, Android version and the time. Before sending, it removes your saved name, email, vehicles and addresses, plus anything that looks like an email, postcode, number plate or long number. At most 10 reports a day from one phone. Reports can only be created; nobody can read them except the publisher.

## Centre closures

`closures.json` lists temporary closures, shown on the "Which centre?" list from a week ahead. Add one with `node tools/closure.js <repo> "Newquay" 2026-12-25 2026-12-26 "Christmas"` (or `"all"` for every centre), then commit and push.
