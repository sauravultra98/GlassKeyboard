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


# Plumpy icons drawn for this app in the Plumpy manner: a big soft shape (0.4) and small solid parts in the same colour (24 box)
PLUMPY_OWN = {
    "grid": ("0 0 24", [("0.4", "M5,3h3a2,2,0,0,1,2,2v3a2,2,0,0,1-2,2H5a2,2,0,0,1-2-2V5A2,2,0,0,1,5,3ZM16,3h3a2,2,0,0,1,2,2v3a2,2,0,0,1-2,2H16a2,2,0,0,1-2-2V5A2,2,0,0,1,16,3ZM5,14h3a2,2,0,0,1,2,2v3a2,2,0,0,1-2,2H5a2,2,0,0,1-2-2V16A2,2,0,0,1,5,14Z"), ("1", "M17.5,14a3.5,3.5,0,1,1,0,7a3.5,3.5,0,1,1,0-7Z")]),
    "clip": ("0 0 24", [("0.4", "M6,4h12a2,2,0,0,1,2,2v14a2,2,0,0,1-2,2H6a2,2,0,0,1-2-2V6A2,2,0,0,1,6,4Z"), ("1", "M9,2h6a1,1,0,0,1,1,1v2a1,1,0,0,1-1,1H9a1,1,0,0,1-1-1V3A1,1,0,0,1,9,2ZM8,10h8a1,1,0,0,1,0,2H8a1,1,0,0,1,0-2ZM8,15h5a1,1,0,0,1,0,2H8a1,1,0,0,1,0-2Z")]),
    "sticker": ("0 0 24", [("0.4", "M6,3h12a3,3,0,0,1,3,3v8l-7,7H6a3,3,0,0,1-3-3V6A3,3,0,0,1,6,3Z"), ("1", "M14,21v-4a3,3,0,0,1,3-3h4ZM9,8.5a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3ZM15,8.5a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3Z")]),
    "gear": ("0 0 24", [("0.4", "M12,4.5a7.5,7.5,0,1,1,0,15a7.5,7.5,0,1,1,0-15ZM18,10L22.5,10L22.5,14L18,14ZM16.73,16.2L18.98,20.09L15.52,22.09L13.27,18.2ZM10.73,18.2L8.48,22.09L5.02,20.09L7.27,16.2ZM6,14L1.5,14L1.5,10L6,10ZM7.27,7.8L5.02,3.91L8.48,1.91L10.73,5.8ZM13.27,5.8L15.52,1.91L18.98,3.91L16.73,7.8Z"), ("1", "M12,9a3,3,0,1,1,0,6a3,3,0,1,1,0-6Z")]),
    "palette": ("0 0 24", [("0.4", "M12,3a9,9,0,0,0,0,18c1.1,0,1.8-.9,1.8-1.8c0-.5-.2-.9-.5-1.2c-.3-.3-.5-.7-.5-1.2c0-1,.8-1.8,1.8-1.8H16.5A4.5,4.5,0,0,0,21,10.5C21,6.4,17,3,12,3Z"), ("1", "M7.5,10a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3ZM9.5,6a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3ZM14.5,6a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3Z")]),
    "mic": ("0 0 24", [("0.4", "M12,2a4,4,0,0,1,4,4v5a4,4,0,0,1-8,0V6A4,4,0,0,1,12,2Z"), ("1", "M5,10a1,1,0,0,1,2,0a5,5,0,0,0,10,0a1,1,0,0,1,2,0a7,7,0,0,1-6,6.93V20h2a1,1,0,0,1,0,2H9a1,1,0,0,1,0-2h2V16.93A7,7,0,0,1,5,10Z")]),
    "shift": ("0 0 24", [("0.4", "M10.6,4.4a2,2,0,0,1,2.8,0l6.4,6.6c.6,.6,.2,1.5-.6,1.5H4.8c-.8,0-1.2-.9-.6-1.5Z"), ("1", "M9,12.5h6V19a2,2,0,0,1-2,2H11a2,2,0,0,1-2-2Z")]),
    "caps": ("0 0 24", [("0.4", "M10.6,3.4a2,2,0,0,1,2.8,0l6.4,6.6c.6,.6,.2,1.5-.6,1.5H4.8c-.8,0-1.2-.9-.6-1.5Z"), ("1", "M9,11.5h6V15a1.5,1.5,0,0,1-1.5,1.5h-3A1.5,1.5,0,0,1,9,15ZM8,19h8a1.2,1.2,0,0,1,0,2.4H8a1.2,1.2,0,0,1,0-2.4Z")]),
    "del": ("0 0 24", [("0.4", "M8.6,4H19a3,3,0,0,1,3,3V17a3,3,0,0,1-3,3H8.6a2,2,0,0,1-1.5-.7L2.4,13.3a2,2,0,0,1,0-2.6L7.1,4.7A2,2,0,0,1,8.6,4Z"), ("1", "M11.98,8.42L17.58,14.02L16.02,15.58L10.42,9.98ZM16.02,8.42L17.58,9.98L11.98,15.58L10.42,14.02Z")]),
    "enter": ("0 0 24", [("0.4", "M3,13.5L9.5,8V19Z"), ("1", "M18,4a1.5,1.5,0,0,1,1.5,1.5V12a3,3,0,0,1-3,3H9V12h7.5V5.5A1.5,1.5,0,0,1,18,4Z")]),
    "smile": ("0 0 24", [("0.4", "M12,2a10,10,0,1,1,0,20a10,10,0,1,1,0-20Z"), ("1", "M8.5,8a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3ZM15.5,8a1.5,1.5,0,1,1,0,3a1.5,1.5,0,1,1,0-3ZM7.6,13.6a1,1,0,0,1,1.4,.2a3.7,3.7,0,0,0,6,0a1,1,0,1,1,1.6,1.2a5.7,5.7,0,0,1-9.2,0a1,1,0,0,1,.2-1.4Z")]),
    "back": ("0 0 24", [("0.4", "M12,2a10,10,0,1,1,0,20a10,10,0,1,1,0-20Z"), ("1", "M13.3,7.3a1,1,0,0,1,1.4,1.4L11.4,12l3.3,3.3a1,1,0,0,1-1.4,1.4l-4-4a1,1,0,0,1,0-1.4Z")]),
    "translate": ("0 0 24", [("0.4", "M5,2h8a2,2,0,0,1,2,2v8a2,2,0,0,1-2,2H5a2,2,0,0,1-2-2V4A2,2,0,0,1,5,2Z"), ("1", "M12,10h7a2,2,0,0,1,2,2v7a2,2,0,0,1-2,2H12a2,2,0,0,1-2-2V12A2,2,0,0,1,12,10Z")]),
    "globe": ("0 0 24", [("0.4", "M12,2a10,10,0,1,1,0,20a10,10,0,1,1,0-20Z"), ("1", "M12,2c2.8,2.7,4,6.2,4,10s-1.2,7.3-4,10c-2.8-2.7-4-6.2-4-10S9.2,4.7,12,2Zm0,3c-1.4,2-2,4.3-2,7s.6,5,2,7c1.4-2,2-4.3,2-7S13.4,7,12,5ZM2.5,11H21.5V13H2.5Z")]),
    "search": ("0 0 24", [("0.4", "M10.5,3a7.5,7.5,0,1,1,0,15a7.5,7.5,0,1,1,0-15Z"), ("1", "M15.6,16.6a1.5,1.5,0,0,1,2.1-2.1l3.8,3.8a1.5,1.5,0,0,1-2.1,2.1Z")]),
    "close": ("0 0 24", [("1", "M7.35,5.65L18.35,16.65L16.65,18.35L5.65,7.35ZM16.65,5.65L18.35,7.35L7.35,18.35L5.65,16.65Z")]),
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
        elif pack == "plumpy" and n in PLUMPY_OWN: box, ps = PLUMPY_OWN[n]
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
