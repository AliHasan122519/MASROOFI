SHA-256  aebce0e423ce21ad2192c8b686eb754c2d53e97a37d704eafee727069542ebdb  masroofi-1.4.13.apk
versionCode 11 / versionName 1.4.13 — package com.masroofi.tracker (NEW id: installs next to any older "com.masroofi.app" copy, so it can never conflict with it). Signed v1+v2+v3 with the local release key.
After it works, delete the old "مصروفي" (the one with the wallet icon). Old data stays in the old app only; export an encrypted backup there first if you want it.
Read-only tracker: no payment/NFC/SMS-send code. Internet only for app updates from raw.githubusercontent.com (HTTPS GET, no data sent).
Tested: full unit suite, lint clean. NOT tested on a physical phone or booted emulator, and never against a real bank message.
