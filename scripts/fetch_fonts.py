"""Downloads IBM Plex Sans + Plex Sans Condensed from Google Fonts into res/font (run in CI)."""
import os, re, sys, urllib.request

CSS = ("https://fonts.googleapis.com/css2?family=IBM+Plex+Sans:wght@400;500;600;700"
       "&family=IBM+Plex+Sans+Condensed:wght@500;600;700")
OUT = "app/src/main/res/font"

def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "curl/8.5.0"})
    return urllib.request.urlopen(req, timeout=60).read()

css = get(CSS).decode()
os.makedirs(OUT, exist_ok=True)
for block in re.findall(r"@font-face\s*{([^}]*)}", css):
    fam = re.search(r"font-family:\s*'([^']+)'", block).group(1)
    weight = re.search(r"font-weight:\s*(\d+)", block).group(1)
    url = re.search(r"url\((https://[^)]+)\)", block).group(1)
    name = ("plexcond_" if "Condensed" in fam else "plex_") + weight + ".ttf"
    data = get(url)
    with open(os.path.join(OUT, name), "wb") as f:
        f.write(data)
    print(name, len(data), url)

need = [f"plex_{w}.ttf" for w in (400, 500, 600, 700)] + [f"plexcond_{w}.ttf" for w in (500, 600, 700)]
missing = [n for n in need if not os.path.exists(os.path.join(OUT, n))]
if missing:
    sys.exit(f"Missing fonts: {missing}")
