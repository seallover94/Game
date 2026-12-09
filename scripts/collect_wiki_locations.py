#!/usr/bin/env python3
"""Builds config/world/locations.json from the Hypixel SkyBlock Fandom wiki (CC BY-SA 3.0).

For every page in Category:Locations it records the parent island, the mobs listed in the
infobox and the sub-locations. For every page in Category:Sea_Creatures it records the
locations its first paragraph and "Spawning" section link to, and whether it is a lava or
water creature. Nothing is invented: a field the wiki does not state is left empty.

    python3 scripts/collect_wiki_locations.py [out.json]
"""
import json
import re
import sys
import time
import urllib.parse
import urllib.request

API = "https://hypixel-skyblock.fandom.com/api.php"
UA = {"User-Agent": "skyblock-vision-dataset-builder/1.0 (research; low rate)"}


def get(params):
    url = API + "?" + urllib.parse.urlencode({**params, "format": "json"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=30) as r:
                return json.load(r)
        except Exception as e:  # network hiccup: back off and retry
            if attempt == 3:
                raise
            time.sleep(2 * (attempt + 1))


def members(cat):
    out, cont = [], {}
    while True:
        d = get({"action": "query", "list": "categorymembers", "cmtitle": "Category:" + cat,
                 "cmlimit": 500, "cmnamespace": 0, **cont})
        out += [m["title"] for m in d["query"]["categorymembers"]]
        if "continue" not in d:
            return out
        cont = {"cmcontinue": d["continue"]["cmcontinue"]}


def wikitexts(titles):
    texts = {}
    for i in range(0, len(titles), 50):
        d = get({"action": "query", "prop": "revisions", "rvprop": "content", "rvslots": "main",
                 "titles": "|".join(titles[i:i + 50]), "redirects": 1})
        for p in d["query"]["pages"].values():
            rev = p.get("revisions")
            if rev:
                texts[p["title"]] = rev[0]["slots"]["main"]["*"]
        time.sleep(0.5)
    return texts


def field(text, name):
    m = re.search(r"\|\s*" + name + r"\s*=(.*?)(?=\n\s*\||\n\}\})", text, re.S)
    return m.group(1).strip() if m else ""


def names(raw):
    """'*[[Magma Cube]]\n*Blaze' or 'Magma Cube, Blaze' -> ['Magma Cube', 'Blaze']"""
    raw = re.sub(r"\{\{[^|}]*\|([^|}]*)[^}]*\}\}", r"\1", raw)
    raw = re.sub(r"\[\[(?:[^|\]]*\|)?([^\]]*)\]\]", r"\1", raw)
    raw = re.sub(r"<[^>]+>", "", raw)
    parts = re.split(r"[\n*,]|<br\s*/?>", raw)
    return [p.strip(" '\t") for p in parts if p.strip(" '\t") and len(p.strip()) < 60]


def clean_title(t):
    return re.sub(r"\s*\((Zone|Rift|Scarleton|location)\)$", "", t)


def main(out):
    loc_titles = members("Locations")
    sc_titles = members("Sea_Creatures")
    texts = wikitexts(loc_titles + sc_titles)
    loc_set = set(loc_titles)
    locations = []
    for t in loc_titles:
        x = texts.get(t, "")
        parent = field(x, "location") or field(x, "island")
        if not parent:
            m = re.search(r"Sub-\[\[Location\]\] (?:of|in|on) (?:the )?\{\{Zone\|([^}|]+)", x)
            parent = m.group(1) if m else ""
        parent = names(parent)[0] if names(parent) else ""
        locations.append({
            "name": clean_title(t),
            "page": t,
            "island": parent or None,
            "mobs": names(field(x, "mobs")),
            "sublocations": names(field(x, "sublocations")),
        })
    sea = []
    for t in sc_titles:
        x = texts.get(t, "")
        if not x:
            continue
        intro = re.split(r"\n==", x, maxsplit=1)[0]
        spawn = re.search(r"==\s*Spawning\s*==(.*?)(\n==[^=]|$)", x, re.S)
        scope = intro + (spawn.group(1) if spawn else "")
        links = re.findall(r"\[\[([^\]|#]+)", scope) + re.findall(r"\{\{Zone\|([^}|]+)", scope)
        where = sorted({l for l in links if l in loc_set})
        fluid = "lava" if re.search(r"\blava\b", scope, re.I) else ("water" if re.search(r"\bwater\b", scope, re.I) else None)
        sea.append({"name": clean_title(t), "page": t, "locations": [clean_title(w) for w in where], "fluid": fluid})
    data = {
        "source": "https://hypixel-skyblock.fandom.com (Category:Locations, Category:Sea_Creatures)",
        "license": "CC BY-SA 3.0",
        "retrieved": time.strftime("%Y-%m-%d"),
        "locations": locations,
        "seaCreatures": sea,
    }
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
    print(f"{len(locations)} locations ({sum(1 for l in locations if l['island'])} with an island), "
          f"{len(sea)} sea creatures ({sum(1 for s in sea if s['locations'])} with a location) -> {out}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "config/world/locations.json")
