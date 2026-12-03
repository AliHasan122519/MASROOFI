SHA-256  a2318cbc909a9e14afeff6013058512447fa9d2439071caf16d4ff70b244f08d  masroofi-1.4.2.apk
versionCode 9 / versionName 1.4.2 — signed with the same local sideload key as earlier versions.
Read-only tracker: no payment/NFC/SMS-send code (SafetyTest). Internet is used ONLY to check/download app updates from raw.githubusercontent.com (HTTPS, GET, no data sent).
Card number is validated in memory only; last 4 digits stored.
In-app update: latest.json (this folder) is what installed apps read. Regenerate with tools/publish_update.py after adding a new APK.
Tested: full unit suite incl. update service + UI + safety tests, lint clean. NOT tested on a physical phone or booted emulator, and never against a real bank message.
