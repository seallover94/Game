"""Collects candidate gameplay screenshots from the SkyBlock Fandom wiki (CC BY-SA 3.0).

Keeps only screenshot-sized raster images (>= 640px wide, landscape) so item icons and renders are
skipped. Writes images to <out>/raw/<query-activity>/ and an attribution manifest (source page,
licence) to <out>/manifest.json. The activity folder is only a guess from the search query:
every image must still be reviewed before it is used as training data.

    python scripts/collect_wiki_images.py wiki_data
"""
import json, os, re, sys, time, urllib.parse, urllib.request

API = "https://hypixel-skyblock.fandom.com/api.php"
UA = {"User-Agent": "sbvision-dataset-collector/1.0 (research; low rate)"}
QUERIES = {
    "mining": ["dwarven mines", "crystal hollows", "gemstone", "mithril", "deep caverns", "mining", "glacite", "gold mine", "titanium", "commission"],
    "fishing": ["fishing", "sea creature", "lava fishing", "trophy fish", "bobber", "fishing festival", "water"],
    "farming": ["garden", "farming islands", "the barn", "mushroom desert", "crop", "wheat", "pumpkin", "melon", "sugar cane", "nether wart", "cocoa", "farm"],
    "idle": ["hub", "village", "private island", "spider's den", "park"],
}

def get(params):
    url = API + "?" + urllib.parse.urlencode({**params, "format": "json"})
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=30) as r:
        return json.load(r)

def main(out):
    manifest, seen = [], set()
    for activity, qs in QUERIES.items():
        d = os.path.join(out, "raw", activity); os.makedirs(d, exist_ok=True)
        for q in qs:
            offset = 0
            while offset < 150:
                res = get({"action": "query", "generator": "search", "gsrnamespace": 6, "gsrsearch": q,
                           "gsrlimit": 50, "gsroffset": offset, "prop": "imageinfo", "iiprop": "url|size|mime"})
                pages = res.get("query", {}).get("pages", {}).values()
                for p in pages:
                    ii = (p.get("imageinfo") or [{}])[0]
                    t = p["title"]
                    if t in seen or ii.get("mime") not in ("image/png", "image/jpeg"): continue
                    w, h = ii.get("width", 0), ii.get("height", 0)
                    if w < 640 or h < 300 or w < h or w / h > 2.6: continue
                    seen.add(t)
                    name = re.sub(r"[^A-Za-z0-9._-]+", "_", t[5:])[:120]
                    path = os.path.join(d, name)
                    if os.path.exists(path):
                        manifest.append({"file": os.path.relpath(path, out), "title": t, "query": q, "guess": activity,
                                         "source": "https://hypixel-skyblock.fandom.com/wiki/" + urllib.parse.quote(t.replace(" ", "_")),
                                         "license": "CC BY-SA 3.0 (Fandom); Minecraft assets (c) Mojang", "width": w, "height": h})
                        continue
                    try:
                        with urllib.request.urlopen(urllib.request.Request(ii["url"], headers=UA), timeout=60) as r, open(path, "wb") as f:
                            f.write(r.read())
                    except Exception as e:
                        print("skip", t, e); continue
                    manifest.append({"file": os.path.relpath(path, out), "title": t, "query": q, "guess": activity,
                                     "source": "https://hypixel-skyblock.fandom.com/wiki/" + urllib.parse.quote(t.replace(" ", "_")),
                                     "license": "CC BY-SA 3.0 (Fandom); Minecraft assets (c) Mojang", "width": w, "height": h})
                    time.sleep(0.2)
                nxt = res.get("continue", {}).get("gsroffset")
                if nxt is None: break
                offset = nxt
            print(activity, q, "total", len(manifest), flush=True)
    json.dump(manifest, open(os.path.join(out, "manifest.json"), "w"), indent=1)

if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "wiki_data")
