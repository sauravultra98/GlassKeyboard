"""Builds app/src/main/assets/icons.txt, the keyboard's icon packs: "pack/name TAB minX minY size TAB opacity:path|opacity:path".
Sources: Material Symbols (Google, Apache 2.0) and Phosphor (MIT). See THIRD_PARTY_NOTICES.md.
python -B tool/make_icons.py <cache folder>"""
import concurrent.futures as cf, os, re, sys, urllib.request

CACHE = sys.argv[1]; os.makedirs(CACHE, exist_ok=True)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "icons.txt")
# our name: (Material Symbols name, solid in the Glass pack?, Phosphor name)
N = {"grid": ("grid_view", 0, "squares-four"), "clip": ("assignment", 0, "clipboard-text"), "sticker": ("sticky_note_2", 0, "sticker"),
     "gif": ("gif", 0, "gif"), "gear": ("settings", 1, "gear-six"), "palette": ("palette", 1, "palette"), "mic": ("mic", 1, "microphone"),
     "back": ("chevron_left", 0, "caret-left"), "down": ("keyboard_arrow_down", 0, "caret-down"), "shift": ("shift", 0, "arrow-fat-up"),
     "caps": ("shift_lock", 0, "arrow-fat-line-up"), "del": ("backspace", 0, "backspace"), "enter": ("keyboard_return", 0, "arrow-elbow-down-left"),
     "smile": ("mood", 0, "smiley"), "search": ("search", 0, "magnifying-glass"), "send": ("send", 1, "paper-plane-right"),
     "next": ("arrow_forward", 0, "arrow-right"), "done": ("check", 0, "check"), "translate": ("translate", 0, "translate"),
     "globe": ("language", 0, "globe-simple"), "hand": ("pan_tool_alt", 0, "hand-pointing"), "keyboard": ("keyboard", 0, "keyboard"),
     "left": ("arrow_back", 0, "arrow-left"), "right": ("arrow_forward", 0, "arrow-right"), "up": ("arrow_upward", 0, "arrow-up"),
     "downarrow": ("arrow_downward", 0, "arrow-down"), "copy": ("content_copy", 0, "copy"), "cut": ("content_cut", 0, "scissors"),
     "paste": ("content_paste", 0, "clipboard"), "all": ("select_all", 0, "selection-all"), "undo": ("undo", 0, "arrow-u-up-left"),
     "redo": ("redo", 0, "arrow-u-up-right"), "plus": ("add", 0, "plus"), "pin": ("keep", 1, "push-pin"), "trash": ("delete", 0, "trash"),
     "edit": ("text_select_move_forward_word", 0, "cursor-text"), "clock": ("schedule", 0, "clock"), "people": ("waving_hand", 0, "hand-waving"),
     "nature": ("pets", 0, "paw-print"), "food": ("restaurant", 0, "fork-knife"), "travel": ("directions_car", 0, "car"),
     "sport": ("sports_soccer", 0, "soccer-ball"), "object": ("lightbulb", 0, "lightbulb"), "symbol": ("favorite", 0, "heart"),
     "flag": ("flag", 0, "flag"), "height": ("height", 0, "arrows-vertical"), "close": ("close", 0, "x"), "numbers": ("123", 0, "hash"), "moon": ("dark_mode", 0, "moon")}
# Drawn for this app: a sticker with a face, as on the design picture
STICKER = "M5 3h14a2 2 0 0 1 2 2v9l-7 7H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM5 5v14h8v-3.500a2.500 2.500 0 0 1 2.500-2.500H19V5zM9 7.600a1.200 1.200 0 1 1 0 2.400 1.200 1.200 0 0 1 0-2.400zM15 7.600a1.200 1.200 0 1 1 0 2.400 1.200 1.200 0 0 1 0-2.400zM7.500 12h1.800c.4 1 2 1.500 3.200.7l1 1.400c-2.300 1.600-5.300.7-6-2.100z"


def get(url):
    p = os.path.join(CACHE, re.sub(r"\W+", "_", url[-90:]) + ".svg")
    if not os.path.exists(p):
        d = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "curl/8"}), timeout=40).read()
        open(p, "wb").write(d)
    return open(p, encoding="utf-8").read()


def paths(svg):
    vb = re.search(r'viewBox="([^"]+)"', svg).group(1).split()
    out = []
    for tag in re.findall(r"<path[^>]*>", svg):
        d = re.search(r'\sd="([^"]+)"', tag).group(1); o = re.search(r'opacity="([\d.]+)"', tag)
        out.append((o.group(1) if o else "1", d))
    return f"{vb[0]} {vb[1]} {vb[2]}", out


def sym(style, name, fill):
    return paths(get(f"https://raw.githubusercontent.com/google/material-design-icons/master/symbols/web/{name}/materialsymbols{style}/{name}_{'fill1_' if fill else ''}24px.svg"))


def pho(w, name):
    return paths(get(f"https://raw.githubusercontent.com/phosphor-icons/core/main/assets/{w}/{name}{'' if w == 'regular' else '-' + w}.svg"))


NUM = r"-?(?:\d+\.?\d*|\.\d+)(?:e-?\d+)?"


def subpaths(d):
    """Splits a path at each move, turning relative moves into absolute ones so each piece stands alone."""
    out, sx, sy = [], 0.0, 0.0
    for piece in [s for s in re.split(r"(?=[Mm])", d) if s]:
        cmd, rest = piece[0], piece[1:].lstrip()
        m = re.match(rf"({NUM})\s*,?\s*({NUM})", rest)
        x, y = float(m.group(1)), float(m.group(2))
        if cmd == "m": x, y = sx + x, sy + y
        sx, sy = x, y
        after = rest[m.end():]
        # More number pairs right after a move are line-tos of the same kind
        if re.match(rf"\s*,?\s*{NUM}", after): after = ("l" if cmd == "m" else "L") + after
        out.append(f"M{x:g},{y:g}" + after)
    return out


# Plumpy keys drawn for this app, after the design picture: shift and caps a round button with a chevron, delete a tag with an x,
# enter a two-tone arrow (256 box)
PLUMPY_OWN = {
    "shift": [("0.45", "M128,24a104,104,0,1,1,0,208a104,104,0,1,1,0,-208Z"), ("-1", "M76.7,140.7L128,89.4L179.3,140.7a13,13,0,0,1-18.4,18.4L128,126.2L95.1,159.1a13,13,0,0,1-18.4-18.4Z")],
    "caps": [("0.45", "M128,24a104,104,0,1,1,0,208a104,104,0,1,1,0,-208Z"), ("-1", "M76.7,126.7L128,75.4L179.3,126.7a13,13,0,0,1-18.4,18.4L128,112.2L95.1,145.1a13,13,0,0,1-18.4-18.4Z"), ("-1", "M88,166H168a13,13,0,0,1,0,26H88a13,13,0,0,1,0-26Z")],
    "del": [("0.45", "M92,48H208a24,24,0,0,1,24,24V184a24,24,0,0,1-24,24H92a16,16,0,0,1-12.2-5.6L22.6,138.4a16,16,0,0,1,0-20.8L79.8,53.6A16,16,0,0,1,92,48Z"), ("-1", "M130.3,94.7L181.3,145.7L165.7,161.3L114.7,110.3ZM165.7,94.7L181.3,110.3L130.3,161.3L114.7,145.7Z")],
    "enter": [("0.45", "M24,156L104,96V216Z"), ("1", "M100,140H184V64a16,16,0,0,1,32,0V156a16,16,0,0,1-16,16H100Z")],
}


def plumpy(p):
    """Two-tone: the outer body soft (0.45), the pieces after it marked -1. The app draws the pieces that sit inside the body white
    (the details) and the others like the body (Icons.kt)."""
    box, ps = pho("fill", p)
    parts = [s for o, d in ps for s in subpaths(d)]
    return box, [("1", parts[0])] if len(parts) == 1 else [("0.45", parts[0])] + [("-1", s) for s in parts[1:]]


def one(job):
    pack, n = job; m, solid, p = N[n]
    try:
        if (pack, n) == ("glass", "sticker"): box, ps = "0 0 24", [("1", STICKER)]
        elif pack == "plumpy" and n in PLUMPY_OWN: box, ps = "0 0 256", PLUMPY_OWN[n]
        elif pack == "plumpy": box, ps = plumpy(p)
        elif pack == "glass": box, ps = sym("rounded", m, solid)
        elif pack == "sharp": box, ps = sym("sharp", m, 1)
        elif n == "gif" and pack in ("plump", "duo"): box, ps = pho("bold" if pack == "plump" else "regular", p)
        elif pack == "plump":       # chunky outline over a soft fill
            box, ps = pho("bold", p); ps = [("0.32", d) for o, d in pho("duotone", p)[1] if o != "1"] + ps
        elif pack == "duo":
            box, ps = pho("duotone", p); ps = [("0.32" if o != "1" else o, d) for o, d in ps]
        else: box, ps = pho({"solid": "fill", "line": "light"}[pack], p)
        return f"{pack}/{n}\t{box}\t" + "|".join(f"{o}:{d}" for o, d in ps)
    except Exception as e: return f"!{pack}/{n} {e}"


with cf.ThreadPoolExecutor(12) as ex: rows = list(ex.map(one, [(p, n) for p in ("glass", "plump", "duo", "solid", "line", "sharp", "plumpy") for n in N]))
bad = [r for r in rows if r[0] == "!"]
print(len(rows) - len(bad), "icons", *bad, sep="\n")
open(OUT, "w", encoding="utf-8", newline="\n").write("\n".join(r for r in rows if r[0] != "!") + "\n")
