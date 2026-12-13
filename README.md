# Tip Booker

An unofficial Android app for booking a slot at a Cornwall Council household waste and recycling centre.

It fills in the council's own online booking form for you in the background, so you pick what you're taking, a centre and a time, and get your booking reference. Nothing is sent anywhere except Cornwall Council's website.

Not affiliated with or endorsed by Cornwall Council.

## Install

Download the latest `TipBooker.apk` from [Releases](../../releases) and open it on your phone. The app checks this page for updates and offers to install new versions.

## Privacy

Your name, email, vehicles, addresses and bookings are stored only on your phone. They are sent only to Cornwall Council, as part of the booking form. App backups are disabled.

## Features

- Book in four steps: waste type, centre, day and time, confirm
- See full and closed days, and get a notification when a slot opens on a full day
- Cancel bookings from inside the app
- Home screen widget with your next booking
- Light and dark mode

## Build

Android SDK 35, JDK 17, Gradle 8.9:

```
gradle assembleRelease
```

Release signing reads `~/.tipbooker/keystore.properties`, which is not part of this repository.
