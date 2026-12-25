#!/usr/bin/env python3
"""Makes the files for the updates folder from a release APK. See HANDOFF.md, "Publish a version"."""
import argparse, hashlib, json, pathlib, sys

PART = 5_000_000  # at most 5 MB each

def sha(b): return hashlib.sha256(b).hexdigest()

a = argparse.ArgumentParser(description=__doc__)
a.add_argument("apk"); a.add_argument("out")
a.add_argument("--code", type=int, required=True, help="the versionCode (VIDS_BUILD)")
a.add_argument("--name", help="the version name, 1.0.<code> if left out")
a.add_argument("--app", default="Duet")
a.add_argument("--old-app", action="append", help="a name the app had before: versions with it only look for a json with it. Unskip (up to 1.0.107), Vidzee (1.0.108, 1.0.109) and Vidzy (1.0.110 to 1.0.116) if left out")
a.add_argument("--date", required=True, help="YYYY-MM-DD")
a.add_argument("--note", action="append", default=[], help="a line for What's new; repeat for more")
a.add_argument("--min-sdk", type=int, default=26)
o = a.parse_args()

name = o.name or f"1.0.{o.code}"
apk = pathlib.Path(o.apk).read_bytes()
if apk[:2] != b"PK": sys.exit("That isn't an APK.")
if not o.note: sys.exit("Add at least one --note.")
out = pathlib.Path(o.out); out.mkdir(parents=True, exist_ok=True)
parts = []
for i in range(0, len(apk), PART):
    piece = apk[i:i + PART]
    file = f"{o.app}-{name}.apk.part{len(parts) + 1}"
    (out / file).write_bytes(piece)
    parts.append({"name": file, "size": len(piece), "sha256": sha(piece)})
info = {"versionCode": o.code, "versionName": name, "date": o.date, "size": len(apk), "sha256": sha(apk), "minSdk": o.min_sdk, "notes": o.note, "parts": parts}
names = [f"{n}-{name}.json" for n in dict.fromkeys([o.app, *(o.old_app or ["Unskip", "Vidzee", "Vidzy"])]) if n]
for n in names: (out / n).write_text(json.dumps(info, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
print("Upload the parts first, then the json:")
for p in parts: print(f"  {p['name']}  {p['size']:,} bytes")
for n in names: print(f"  {n}")
