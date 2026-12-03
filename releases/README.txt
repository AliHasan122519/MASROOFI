SHA-256  060f8f590bac83c06a5c79e5305c75f1339a7cc6f7a0246026f9d68691c74c7a  masroofi-1.4.1.apk
versionCode 8 / versionName 1.4.1 — signed with the same local sideload key as earlier versions.
Read-only tracker: no payment/NFC/SMS-send code (SafetyTest). Internet is used ONLY to check/download app updates from raw.githubusercontent.com (HTTPS, GET, no data sent).
Card number is validated in memory only; last 4 digits stored.
In-app update: latest.json (this folder) is what installed apps read. Regenerate with tools/publish_update.py after adding a new APK.
Tested: full unit suite incl. update service + UI + safety tests, lint clean. NOT tested on a physical phone or booted emulator, and never against a real bank message.
