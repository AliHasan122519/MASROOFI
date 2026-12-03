SHA-256  626c7a5539fd834831d32d6cb255d1c05e6adb6cd26b735b07af038ba93b4a40  masroofi-1.4.3.apk
versionCode 10 / versionName 1.4.3 — signed with the release key plus a key-rotation proof (tools/signing-lineage.bin) so Android 9+ accepts it as an update of the early debug-signed builds too.
If the install still says "App not installed": uninstall every existing "مصروفي" (also in a second space / work profile) and install again; uninstalling deletes the app data.
Read-only tracker: no payment/NFC/SMS-send code (SafetyTest). Internet is used ONLY to check/download app updates from raw.githubusercontent.com (HTTPS, GET, no data sent).
In-app update: latest.json (this folder) is what installed apps read. Regenerate with tools/publish_update.py after adding a new APK; sign with tools/sign_with_lineage.sh.
Tested: full unit suite, lint clean. NOT tested on a physical phone or booted emulator, and never against a real bank message.
