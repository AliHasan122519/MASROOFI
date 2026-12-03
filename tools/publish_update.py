#!/usr/bin/env python3
"""Writes releases/latest.json for an APK so installed apps can offer it as an in-app update.

Usage: python3 tools/publish_update.py releases/masroofi-1.4.0.apk "ملاحظة 1" "ملاحظة 2"
Needs the Android SDK build-tools (apkanalyzer or aapt) only to read versionCode/versionName; falls back to build.gradle.kts.
Then commit releases/ and push: the app reads the file from raw.githubusercontent.com (branch set in UpdatePolicy.BRANCH).
"""
import hashlib, json, pathlib, re, sys

apk = pathlib.Path(sys.argv[1]); notes = sys.argv[2:]
gradle = pathlib.Path(__file__).resolve().parent.parent / "app/build.gradle.kts"
g = gradle.read_text(encoding="utf-8")
code = int(re.search(r"versionCode\s*=\s*(\d+)", g).group(1))
name = re.search(r'versionName\s*=\s*"([^"]+)"', g).group(1)
data = apk.read_bytes()
feed = {"versionCode": code, "versionName": name, "apkUrl": apk.name,
        "sha256": hashlib.sha256(data).hexdigest(), "sizeBytes": len(data), "notes": notes}
out = apk.parent / "latest.json"
out.write_text(json.dumps(feed, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(feed, ensure_ascii=False, indent=2))
