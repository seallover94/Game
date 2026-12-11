"""
screen_agent.py - watch your screen and send keyboard/mouse input.

A small, general-purpose desktop helper:
  * "sees" the screen (screenshots, pixel colours, finding an image on screen, reading text)
  * knows what's going on (active window, running apps, CPU/RAM)
  * acts (moves/clicks the mouse, types, presses hotkeys)

Install (Windows / macOS / Linux):
    pip install mss pillow pyautogui psutil pygetwindow opencv-python
    # optional, for reading text on screen:
    pip install pytesseract   (and install the Tesseract program itself)

Run:
    python scripts/screen_agent.py status            # what's going on right now
    python scripts/screen_agent.py watch             # live status every second
    python scripts/screen_agent.py screenshot out.png
    python scripts/screen_agent.py find button.png   # where is this image on screen?
    python scripts/screen_agent.py click 500 300
    python scripts/screen_agent.py type "hello"
    python scripts/screen_agent.py hotkey ctrl s
    python scripts/screen_agent.py read              # OCR the whole screen
    python scripts/screen_agent.py demo              # watch -> react example loop

Safety: slam the mouse into any screen corner to abort (pyautogui FAILSAFE),
or press Ctrl+C in the terminal.

Note: don't point the input side at online games (e.g. Hypixel) - automating
gameplay breaks most servers' rules and gets accounts banned. The SkyBlock
Vision app in this repo deliberately stays read-only for that reason.
"""
import sys
import time

import mss
import psutil
import pyautogui
from PIL import Image

pyautogui.FAILSAFE = True   # mouse to a corner = emergency stop
pyautogui.PAUSE = 0.05      # small delay after every action


# ---------------------------------------------------------------- seeing
def screenshot(path=None, monitor=1):
    """Grab the screen as a PIL image (optionally save it)."""
    with mss.mss() as sct:
        raw = sct.grab(sct.monitors[monitor])
        img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
    if path:
        img.save(path)
    return img


def pixel(x, y):
    """RGB colour at a screen position."""
    return screenshot().getpixel((x, y))


def find_on_screen(template_path, threshold=0.8):
    """Find an image (e.g. a button) on screen. Returns (x, y) centre or None."""
    import cv2
    import numpy as np
    screen = cv2.cvtColor(np.array(screenshot()), cv2.COLOR_RGB2BGR)
    tmpl = cv2.imread(template_path)
    if tmpl is None:
        raise FileNotFoundError(template_path)
    res = cv2.matchTemplate(screen, tmpl, cv2.TM_CCOEFF_NORMED)
    _, score, _, (x, y) = cv2.minMaxLoc(res)
    if score < threshold:
        return None
    h, w = tmpl.shape[:2]
    return x + w // 2, y + h // 2


def read_text(region=None):
    """OCR text on screen. region = (left, top, width, height) or None."""
    import pytesseract
    img = screenshot()
    if region:
        l, t, w, h = region
        img = img.crop((l, t, l + w, t + h))
    return pytesseract.image_to_string(img)


# ---------------------------------------------------- knowing what's going on
def active_window():
    try:
        import pygetwindow as gw
        win = gw.getActiveWindow()
        return win.title if win else None
    except Exception:
        return None   # pygetwindow is limited on Linux


def top_processes(n=5):
    procs = []
    for p in psutil.process_iter(["name", "cpu_percent", "memory_percent"]):
        procs.append(p.info)
    procs.sort(key=lambda i: i["memory_percent"] or 0, reverse=True)
    return procs[:n]


def status():
    x, y = pyautogui.position()
    return {
        "active_window": active_window(),
        "mouse": (x, y),
        "colour_under_mouse": pixel(x, y),
        "screen_size": pyautogui.size(),
        "cpu_percent": psutil.cpu_percent(interval=0.2),
        "ram_percent": psutil.virtual_memory().percent,
        "top_apps": [p["name"] for p in top_processes()],
    }


# ---------------------------------------------------------------- acting
def click(x, y, button="left"):
    pyautogui.click(x, y, button=button)


def move(x, y, duration=0.2):
    pyautogui.moveTo(x, y, duration=duration)


def type_text(text):
    pyautogui.write(text, interval=0.02)


def press(*keys):
    pyautogui.hotkey(*keys)


# ---------------------------------------------------------------- example
def demo():
    """Example watch->decide->act loop. Edit the rules to suit your task."""
    print("Demo running. Ctrl+C or mouse to a corner to stop.")
    last_title = None
    while True:
        title = active_window()
        if title != last_title:
            print(f"[window] {title}")
            last_title = title
        # Rule example: if an 'ok.png' button is visible, click it.
        # pos = find_on_screen("ok.png")
        # if pos: click(*pos)
        time.sleep(1)


# ---------------------------------------------------------------- CLI
def main(argv):
    if not argv:
        print(__doc__)
        return
    cmd, args = argv[0], argv[1:]
    if cmd == "status":
        for k, v in status().items():
            print(f"{k:20} {v}")
    elif cmd == "watch":
        while True:
            s = status()
            print(f"{s['active_window']!s:40.40} mouse={s['mouse']} "
                  f"cpu={s['cpu_percent']}% ram={s['ram_percent']}%")
            time.sleep(1)
    elif cmd == "screenshot":
        screenshot(args[0] if args else "screen.png")
        print("saved")
    elif cmd == "find":
        print(find_on_screen(args[0]))
    elif cmd == "click":
        click(int(args[0]), int(args[1]))
    elif cmd == "type":
        type_text(" ".join(args))
    elif cmd == "hotkey":
        press(*args)
    elif cmd == "read":
        print(read_text())
    elif cmd == "demo":
        demo()
    else:
        print(f"unknown command: {cmd}\n{__doc__}")


if __name__ == "__main__":
    try:
        main(sys.argv[1:])
    except KeyboardInterrupt:
        pass
