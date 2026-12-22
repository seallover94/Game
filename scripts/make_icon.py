#!/usr/bin/env python3
"""Generate the app icon: SVG sources, PNG sizes for the window, and a Windows .ico.

A floating voxel island with a gemstone, framed by detection brackets. Sizes of 48 px and
below use a simplified drawing (one block, thicker brackets) so they stay readable.

Needs Pillow and Chromium/Chrome (set CHROMIUM to its path). Run from the repository root.
"""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import os
import subprocess
import tempfile

from PIL import Image

CHROMIUM = os.environ.get("CHROMIUM", "/opt/pw-browsers/chromium")
ART = Path("docs/icon")
RES = Path("src/main/resources/ui/icons")
SIZES = [16, 24, 32, 48, 64, 128, 256, 512]
SMALL_MAX = 48


def poly(points, fill):
    pts = " ".join(f"{x:.1f},{y:.1f}" for x, y in points)
    # Same-colour stroke hides anti-aliasing seams between neighbouring faces.
    return f'<polygon points="{pts}" fill="{fill}" stroke="{fill}" stroke-width="1.2" stroke-linejoin="round"/>'


class Iso:
    """Isometric projection: +x goes down-right, +y down-left, +z up. `u` is half a tile's width."""

    def __init__(self, cx, cy, u):
        self.cx, self.cy, self.u = cx, cy, u

    def p(self, x, y, z):
        return self.cx + (x - y) * self.u, self.cy + (x + y) * self.u * 0.5 - z * self.u * 1.1

    def top(self, x, y, z, fill, s=1.0):
        return poly([self.p(x, y, z), self.p(x + s, y, z), self.p(x + s, y + s, z), self.p(x, y + s, z)], fill)

    def left(self, x, y, z0, z1, w, fill):   # face towards +y
        return poly([self.p(x, y, z1), self.p(x + w, y, z1), self.p(x + w, y, z0), self.p(x, y, z0)], fill)

    def right(self, x, y, z0, z1, w, fill):  # face towards +x
        return poly([self.p(x, y, z1), self.p(x, y + w, z1), self.p(x, y + w, z0), self.p(x, y, z0)], fill)


GRASS_L, GRASS_R = "#35b352", "#23893f"
DIRT = (("#9a6540", "#84532f"), ("#6d4329", "#5a3521"))
STONE = (("#66718f", "#566080"), ("#454e6b", "#394159"))
DRIP = [0.30, 0.52, 0.30, 0.42]


def cube(iso, x, y, z, grass, mottled=True):
    """Unit cube whose top is at height z."""
    out = []
    (l, l2), (r, r2) = DIRT if grass else STONE
    out += [iso.left(x, y + 1, z - 1, z, 1, l), iso.right(x + 1, y, z - 1, z, 1, r)]
    if mottled:
        k = (x * 7 + y * 3 - z * 5) % 3
        a, b = k * 0.25, (2 - k) * 0.25 + 0.25
        out += [iso.left(x + a, y + 1, z - .75, z - .5, .25, l2), iso.left(x + b, y + 1, z - 1, z - .75, .25, l2),
                iso.right(x + 1, y + b, z - .75, z - .5, .25, r2), iso.right(x + 1, y + a, z - 1, z - .75, .25, r2)]
    if grass:
        for i, d in enumerate(DRIP):
            out += [iso.left(x + i / 4, y + 1, z - d, z, .25, GRASS_L),
                    iso.right(x + 1, y + i / 4, z - d, z, .25, GRASS_R)]
        out.append(iso.top(x, y, z, "#5fe07a" if (x + y) % 2 or not mottled else "#54d470"))
    return out


def gem(cx, base, w, h):
    """Faceted crystal, lit from the left."""
    t, b = base - h, base
    s1, s2 = t + h * .30, t + h * .68
    m = w * .22
    top, bot = (cx, t), (cx, b)
    l1, l2, r1, r2 = (cx - w, s1), (cx - w, s2), (cx + w, s1), (cx + w, s2)
    c1, c2 = (cx - m, s1 + h * .07), (cx - m, s2 + h * .07)
    return [poly([top, l1, c1], "#d6f7ff"), poly([top, c1, r1], "#7fe0ff"),
            poly([l1, l2, c2, c1], "#5fd3ff"), poly([c1, c2, r2, r1], "#249fe6"),
            poly([l2, bot, c2], "#2aa8ee"), poly([c2, bot, r2], "#1673bd")]


def brackets(inset, length, width):
    a, b = inset, 1024 - inset
    d = "".join(f"M{x} {y + sy * length}V{y}H{x + sx * length}"
                for x, y, sx, sy in ((a, a, 1, 1), (b, a, -1, 1), (b, b, -1, -1), (a, b, 1, -1)))
    return f'<path d="{d}" fill="none" stroke="#fff" stroke-width="{width}" stroke-linejoin="miter"/>'


def svg(small):
    body = []
    if small:
        iso = Iso(512, 202, 296)
        body += cube(iso, 0, 0, 0, True, False)
        body = [brackets(120, 210, 84)] + body
    else:
        iso = Iso(512, 362, 90)
        solid = {(x, y, 0) for x in range(3) for y in range(3)}
        solid |= {(1, 1, -1), (2, 1, -1), (1, 2, -1), (1, 1, -2)}
        for x, y, z in sorted(solid, key=lambda c: (c[2], c[0] + c[1], c[0])):
            body += cube(iso, x, y, z, z == 0)
        gx, gy = iso.p(1.5, 1.5, 0)
        body.append(f'<ellipse cx="{gx}" cy="{gy}" rx="76" ry="36" fill="#1c7a3a" opacity=".55"/>')
        body += gem(gx, gy - 8, 84, 310)
        body.append(brackets(138, 170, 44))
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024">
<defs><linearGradient id="sky" x1="0" y1="0" x2="0" y2="1">
<stop offset="0" stop-color="#2b5fd9"/><stop offset="1" stop-color="#151b3a"/></linearGradient></defs>
<rect width="1024" height="1024" rx="{200 if not small else 170}" fill="url(#sky)"/>
''' + "\n".join(body) + "\n</svg>\n"


def render(path):
    """Rasterise an SVG at 1024 px with headless Chromium, keeping transparency."""
    with tempfile.TemporaryDirectory() as tmp:
        page, shot = Path(tmp, "icon.html"), Path(tmp, "icon.png")
        page.write_text("<style>*{margin:0}svg{display:block;width:1024px;height:1024px}</style>" + path.read_text())
        subprocess.run([CHROMIUM, "--headless", "--no-sandbox", "--disable-gpu", "--hide-scrollbars",
                        f"--user-data-dir={tmp}/profile", "--default-background-color=00000000",
                        "--force-device-scale-factor=1", "--window-size=1024,1024",
                        f"--screenshot={shot}", page.as_uri()], check=True, capture_output=True, timeout=40)
        with Image.open(shot) as image:
            return image.convert("RGBA")


def main():
    ART.mkdir(parents=True, exist_ok=True)
    RES.mkdir(parents=True, exist_ok=True)
    art = {False: svg(False), True: svg(True)}
    (ART / "icon.svg").write_text(art[False])
    (ART / "icon-small.svg").write_text(art[True])
    # Render both drawings once at 1024 px, in parallel, then downscale.
    with ThreadPoolExecutor() as pool:
        master = dict(zip(art, pool.map(render, (ART / "icon.svg", ART / "icon-small.svg"))))
    images = {1024: master[False]}
    for size in SIZES:
        images[size] = master[size <= SMALL_MAX].resize((size, size), Image.LANCZOS)
    for size in SIZES:
        images[size].save(RES / f"icon-{size}.png", optimize=True)
    images[1024].save(ART / "icon-1024.png", optimize=True)
    ico = [s for s in SIZES if s <= 256]
    images[256].save(ART / "icon.ico", sizes=[(s, s) for s in ico], append_images=[images[s] for s in ico[:-1]])


if __name__ == "__main__":
    main()
