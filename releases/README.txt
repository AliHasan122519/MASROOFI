SHA-256  07cda028ac14c2a32edf532864ff114015f70db3ef497c68434004fdc2b5ebd4  masroofi-1.4.0.apk
versionCode 7 / versionName 1.4.0 — signed with a local sideload key (same key as earlier versions, so it installs over them).
Read-only tracker: no payment/NFC/SMS-send code (SafetyTest). Internet is used ONLY to check/download app updates from raw.githubusercontent.com (HTTPS, GET, no data sent).
Card number is validated in memory only; last 4 digits stored.
In-app update: latest.json (this folder) is what installed apps read. Regenerate with tools/publish_update.py after adding a new APK.
Tested: full unit suite incl. update service + UI + safety tests, lint clean. NOT tested on a physical phone or booted emulator, and never against a real bank message.
