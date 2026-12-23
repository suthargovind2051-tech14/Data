#!/usr/bin/env python3
"""Writes apk/update.json, the list the app reads to find updates.
First commit the new APKs, then: python3 apk/make_update.py <aapt2> "What's new|Second line", then commit and push update.json.
Each link names the exact commit, so a phone can never get half an old and half a new version."""
import hashlib, json, os, re, subprocess, sys
here = os.path.dirname(os.path.abspath(__file__)); aapt, notes = sys.argv[1:3]
git = lambda *a: subprocess.check_output(("git", "-C", here) + a, text=True).strip()
out = {}
for app in ("phone", "watch"):
    f = os.path.join(here, f"CricketCoach-{app}.apk")
    if git("status", "--porcelain", "--", f): sys.exit(f"commit {os.path.basename(f)} first")
    commit = git("log", "-1", "--format=%H", "--", f)
    code, name = re.search(r"versionCode='(\d+)' versionName='([^']+)'", subprocess.check_output((aapt, "dump", "badging", f), text=True, stderr=subprocess.DEVNULL)).groups()
    if out.setdefault("name", name) != name: sys.exit("phone and watch have different versions")
    out["notes"] = notes
    out.update({app + "Code": int(code), app + "Url": f"https://raw.githubusercontent.com/suthargovind2051-tech14/Data/{commit}/apk/CricketCoach-{app}.apk", app + "Size": os.path.getsize(f), app + "Sha256": hashlib.sha256(open(f, "rb").read()).hexdigest()})
old = os.path.join(here, "update.json")
if os.path.exists(old):
    o = json.load(open(old))
    if any(out[k] <= o[k] for k in ("phoneCode", "watchCode")): sys.exit("raise both version codes first")
json.dump(out, open(old, "w"), indent=2, ensure_ascii=False); print(open(old).read())
