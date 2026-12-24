"""Runs on GitHub's test phone (see .github/workflows/screenshots.yml): installs the APK, types and swipes with real touches,
checks what lands in the text field and takes the README pictures. python3 tool/phone_test.py <apk folder> <output folder>"""
import glob, io, os, re, subprocess, sys, time
from PIL import Image, ImageDraw

APK, OUT = glob.glob(sys.argv[1] + "/*.apk")[0], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
PKG = "com.glasskeyboard.app"
IME = PKG + "/.keyboard.GlassKeyboardService"
bad = []


def adb(*a, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if raw else (r.stdout + r.stderr).decode("utf-8", "replace")


def sh(c): return adb("shell", c)
def grab(): return Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", raw=True))).convert("RGB")
def shot(name): time.sleep(.8); grab().save(f"{OUT}/{name}.png"); print("shot", name, flush=True)


def look(**kv):
    """Writes the settings straight into the app (the test phone allows root)."""
    sh(f"am force-stop {PKG}"); time.sleep(.5)
    rows = "".join(f'<boolean name="{k}" value="{str(v).lower()}" />' if isinstance(v, bool) else f'<int name="{k}" value="{v}" />' if isinstance(v, int) else f'<string name="{k}">{v}</string>' for k, v in kv.items())
    open("glass.xml", "w", encoding="utf-8").write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>{rows}</map>")
    adb("push", "glass.xml", "/data/local/tmp/glass.xml")
    d = f"/data/data/{PKG}/shared_prefs"
    print(sh(f"mkdir -p {d}; cp /data/local/tmp/glass.xml {d}/glass.xml; chown -R $(stat -c %u:%g /data/data/{PKG}) {d}; chmod 771 {d}; chmod 660 {d}/glass.xml; restorecon -R {d}").strip())


def start(page="", keyboard=True):
    # Stopping the app makes Android fall back to its own keyboard, so choose ours again every time
    if keyboard: sh(f"ime enable {IME}; ime set {IME}")
    sh(f"am start -W -n {PKG}/.ui.MainActivity --es page '{page}'"); time.sleep(2.5)


def field():
    """Centre and text of the text field."""
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml")
        x = sh("cat /sdcard/u.xml")
        m = re.search(r'<node[^>]*class="android.widget.EditText"[^>]*>', x)
        if m:
            b = list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m.group()).groups()))
            import html
            return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2, html.unescape(re.search(r' text="([^"]*)"', m.group()).group(1))
        time.sleep(1)
    print(x[:3000]); raise SystemExit("no text field found")


class Board:
    """Finds the keyboard in a picture by its bottom row's round accent keys, then works out every key."""
    def __init__(self, accent, rows=("qwertyuiop", "asdfghjkl", "zxcvbnm")):
        im = grab(); w, h = im.size; px = im.load()
        near = lambda p: sum(abs(a - b) for a, b in zip(p, accent)) < 40
        # A row is part of the keyboard's coloured keys when both ends have the accent
        ys = [y for y in range(h // 3, h) if near(px[int(w * .06), y]) and near(px[int(w * .94), y])]
        if not ys: im.save(f"{OUT}/no_keyboard.png"); raise SystemExit("keyboard not found on the screen")
        self.u = w / 412; self.bottom = ys[-1] + 1; u = self.u
        self.at = {}
        y5 = self.bottom - 25 * u; y4 = y5 - (25 + 7.5 + 23.5) * u; y3 = y4 - 54.5 * u; y2 = y3 - 54.5 * u; y1 = y2 - (23.5 + 7.5 + 22) * u
        step = (w - 10 * u + 5 * u) / 10
        for y, r in ((y1, "1234567890"), (y2, rows[0]), (y3, rows[1]), (y4, rows[2])):
            s = 5 * u + (10 - len(r)) / 2 * step
            for i, c in enumerate(r): self.at[c] = (int(s + (i + .5) * step - 2.5 * u), int(y))
        x = lambda k: int(5 * u + k * step - 2.5 * u)
        self.at.update({"shift": (x(.75), int(y4)), "del": (x(9.25), int(y4)), "sym": (x(.75), int(y5)), ",": (x(2), int(y5)), "emoji": (x(3), int(y5)), " ": (x(5.5), int(y5)), ".": (x(8), int(y5)), "enter": (x(9.25), int(y5))})
        self.bar = int(y1 - (22 + 9 + 18) * u)
        self.w = w

    def tap(self, *keys):
        for k in keys: sh("input tap %d %d" % self.at[k])
    def write(self, s): self.tap(*s.lower())
    def tool(self, i, n=5):
        h = 36 * self.u; l = 4 * self.u + h; w = (self.w - 8 * self.u - 2 * h) / n
        sh(f"input tap {int(l + (i + .5) * w)} {self.bar}"); time.sleep(1.2)
    def grid(self): sh(f"input tap {int(22 * self.u)} {self.bar}"); time.sleep(1.2)
    def swipe(self, word, stop=None):
        p = [self.at[c] for c in word]; c = [f"input motionevent DOWN {p[0][0]} {p[0][1]}"]
        for a, b in zip(p, p[1:]):
            for k in range(1, 5): c.append(f"input motionevent MOVE {a[0] + (b[0] - a[0]) * k // 4} {a[1] + (b[1] - a[1]) * k // 4}")
        sh(";".join(c))
        if stop: shot(stop)
        sh(f"input motionevent UP {p[-1][0]} {p[-1][1]}"); time.sleep(.6)


def expect(what, want):
    got = field()[2]
    print(("ok    " if got == want else "WRONG ") + f"{what}: {got!r}" + ("" if got == want else f", wanted {want!r}"), flush=True)
    if got != want: bad.append(what)


def alive(what):
    log = adb("logcat", "-d", "-b", "crash")
    if PKG in log: print(log[-5000:]); bad.append("crash: " + what); adb("logcat", "-b", "crash", "-c")


RED = (210, 51, 85); RED_DARK = (200, 33, 69)
adb("wait-for-device"); adb("root"); time.sleep(3); adb("wait-for-device")
sh("settings put secure show_ime_with_hard_keyboard 1"); sh("cmd uimode night no"); sh("settings put system screen_off_timeout 1800000")
sh("settings put global sysui_demo_allowed 1; am broadcast -a com.android.systemui.demo -e command enter; am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1010; am broadcast -a com.android.systemui.demo -e command notifications -e visible false; am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false")
print(adb("install", "-r", "-g", APK))
start(keyboard=False); shot("setup")


def ready(accent, page="", **kv):
    look(**kv); start(page)
    x, y, _ = field(); sh(f"input tap {x} {y}"); time.sleep(3)
    return Board(accent)


b = ready(RED, mode=1)
b.write("hello wprld "); expect("typing with a correction", "Hello world ")
b.write("this is "); b.swipe("great", "swipe"); expect("swipe typing", "Hello world this is great"); alive("typing")
b.tap("."); b.write(" thank "); shot("light")
b.grid(); shot("tools"); b.grid()
b.tap("emoji"); time.sleep(1.5); shot("emoji"); b.tap("sym"); time.sleep(.8)
alive("panels")
x, y, _ = field(); b.tap("sym"); time.sleep(.6); shot("symbols"); b.tap("sym"); alive("symbols")

b = ready(RED_DARK, mode=2); b.write("good morning "); shot("dark"); alive("dark")
b = ready(RED_DARK, mode=2, pitch_black=True, icons="plump"); b.write("good night "); shot("black"); alive("black")
b = ready(RED, mode=1, languages="en,hi,hinglish", language="hinglish"); b.write("kya haal hai "); expect("Hinglish", "Kya haal hai "); shot("hinglish")
b = ready(RED, mode=1); b.write("see you soon"); b.grid(); shot("grid")
look(mode=1, color_source=1, tint=60); start(); x, y, _ = field(); sh(f"input tap {x} {y}"); time.sleep(3); shot("monet")
look(mode=1, languages="en,hi", language="hi"); start(); x, y, _ = field(); sh(f"input tap {x} {y}"); time.sleep(3); shot("hindi"); alive("hindi")
look(mode=2, preset="sunset", shape="leaf", roundness=75, icons="solid", logo="symbol", border=45); start(); x, y, _ = field(); sh(f"input tap {x} {y}"); time.sleep(3); shot("sunset")
look(mode=1, preset="ocean", shape="squircle", icons="plump", logo="nature"); start(); x, y, _ = field(); sh(f"input tap {x} {y}"); time.sleep(3); shot("ocean")
look(mode=1)
for page in ("", "theme", "keys", "space", "icons", "languages", "typing", "layout", "feel", "clipboard", "stickers", "updates", "about"):
    sh(f"am force-stop {PKG}"); start(page); shot("page_" + (page or "home")); alive("page " + page)
print("Problems:", bad or "none")
sys.exit(1 if bad else 0)
