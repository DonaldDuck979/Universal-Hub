"""Writes dist/update.json for the Android app's updater. Used by the GitHub build."""
import hashlib
import json
import os
import sys

dist, base = sys.argv[1], sys.argv[2]
app, web = int(os.environ["APP_VERSION"]), int(os.environ["WEB_VERSION"])
with open(os.path.join(dist, "web.zip"), "rb") as f:
    sha = hashlib.sha256(f.read()).hexdigest()

info = {
    "app": {"versionCode": app, "versionName": f"1.{app}", "url": f"{base}/UniversalHub.apk"},
    # A UI built alongside app version N may use features only that app version has.
    "web": {"version": web, "url": f"{base}/web.zip", "sha256": sha, "requiresApp": app},
}
with open(os.path.join(dist, "update.json"), "w") as f:
    json.dump(info, f, indent=2)
print(json.dumps(info, indent=2))
