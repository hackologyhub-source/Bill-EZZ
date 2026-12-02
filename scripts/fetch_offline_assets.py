"""OPTIONAL: make the app fully offline. Downloads the web fonts and the Excel (SheetJS) library into
app/src/main/assets/www and points index.html at the local copies. Needs internet once, on your PC.

    python3 scripts/fetch_offline_assets.py        then rebuild the APK in Android Studio

Skip it and the app still works: fonts and Excel export load from the internet when the phone is online,
and the app falls back to the system font and CSV export when it is not."""
import os, re, sys, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
WEB = os.path.normpath(os.path.join(HERE, "..", "app", "src", "main", "assets", "www"))
FONTS = os.path.join(WEB, "fonts")
VENDOR = os.path.join(WEB, "vendor")

# Same families/weights the POS page asks Google Fonts for.
CSS_URL = ("https://fonts.googleapis.com/css2?family=Sora:wght@500;600;700"
           "&family=Plus+Jakarta+Sans:wght@400;500;600;700&display=swap")
XLSX_URL = "https://cdnjs.cloudflare.com/ajax/libs/xlsx/0.18.5/xlsx.full.min.js"
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
KEEP = ("latin", "latin-ext")      # latin-ext holds the Naira sign


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def fetch_fonts():
    css_path = os.path.join(FONTS, "fonts.css")
    if os.path.isfile(css_path):
        print("  fonts: already present")
        return
    os.makedirs(FONTS, exist_ok=True)
    css = get(CSS_URL).decode("utf-8")
    out, seen = [], {}
    for subset, block in re.findall(r"/\*\s*([\w-]+)\s*\*/\s*(@font-face\s*\{.*?\})", css, re.S):
        if subset not in KEEP:
            continue
        m = re.search(r"url\((https://[^)]+\.woff2)\)", block)
        if not m:
            continue
        url = m.group(1)
        fname = url.rsplit("/", 1)[-1]
        if url not in seen:
            with open(os.path.join(FONTS, fname), "wb") as f:
                f.write(get(url))
            seen[url] = fname
        out.append("/* %s */\n%s" % (subset, block.replace(url, seen[url])))
    if not out:
        raise RuntimeError("no font files found in the Google Fonts reply")
    tmp = css_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    os.replace(tmp, css_path)          # fonts.css appears only when every file downloaded
    print("  fonts: %d font files, %d faces" % (len(seen), len(out)))


def fetch_xlsx():
    dest = os.path.join(VENDOR, "xlsx.full.min.js")
    if os.path.isfile(dest) and os.path.getsize(dest) > 100000:
        print("  excel library: already present")
        return
    os.makedirs(VENDOR, exist_ok=True)
    data = get(XLSX_URL)
    if len(data) < 100000 or b"XLSX" not in data:
        raise RuntimeError("unexpected SheetJS download")
    with open(dest, "wb") as f:
        f.write(data)
    print("  excel library: %d KB" % (len(data) // 1024))


def patch_html():
    p = os.path.join(WEB, "index.html")
    html = open(p, encoding="utf-8").read()
    if os.path.isfile(os.path.join(FONTS, "fonts.css")):
        html = html.replace(CSS_URL, "fonts/fonts.css")
    if os.path.isfile(os.path.join(VENDOR, "xlsx.full.min.js")):
        html = html.replace(XLSX_URL, "vendor/xlsx.full.min.js")
    open(p, "w", encoding="utf-8").write(html)
    print("  index.html now uses the local copies")


def main():
    for label, fn in (("fonts", fetch_fonts), ("Excel library", fetch_xlsx)):
        try:
            fn()
        except Exception as e:
            print("  [WARNING] could not download %s (%s)." % (label, e))
            print("            The app still works without it. Connect to the internet and run this script again to include it.")
    patch_html()
    return 0


if __name__ == "__main__":
    sys.exit(main())
