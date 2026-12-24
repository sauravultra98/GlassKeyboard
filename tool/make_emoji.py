"""Builds app/src/main/assets/emoji.txt from Unicode's emoji-test.txt and CLDR keywords: "#group", then "emoji TAB name keywords".
A trailing "~" on the emoji marks one that takes skin tones. python -B tool/make_emoji.py <source folder>"""
import json, os, re, sys
S = sys.argv[1]
kw = json.load(open(S + "/emoji-en.json", encoding="utf-8"))["annotations"]["annotations"]
TONES = "🏻🏼🏽🏾🏿"
G = {"Smileys & Emotion": "Smileys", "People & Body": "People", "Animals & Nature": "Nature", "Food & Drink": "Food", "Travel & Places": "Travel",
     "Activities": "Activities", "Objects": "Objects", "Symbols": "Symbols", "Flags": "Flags"}
rows, group, tone = [], None, set()
for line in open(S + "/emoji-test.txt", encoding="utf-8"):
    if line.startswith("# group:"): group = G.get(line[8:].strip()); continue
    m = re.match(r"[0-9A-F ]+; fully-qualified\s+# (\S+) E[\d.]+ (.+)", line)
    if not m or not group: continue
    e, name = m.groups()
    if any(t in e for t in TONES):
        tone.add(re.sub(f"[{TONES}]", "", e).replace("\ufe0f", "")); continue
    rows.append((group, e, name))
out, last = [], None
for g, e, name in rows:
    if g != last: out.append("#" + g); last = g
    a = kw.get(e) or kw.get(e.replace("\ufe0f", "")) or {}
    words = dict.fromkeys(re.findall(r"[a-z0-9']+", " ".join([name.lower()] + [x.lower() for x in a.get("default", [])])))
    out.append(e + ("~" if e.replace("\ufe0f", "") in tone else "") + "\t" + " ".join(words))
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "emoji.txt"), "w", encoding="utf-8", newline="\n").write("\n".join(out) + "\n")
print(len(rows), "emoji,", len(tone), "with skin tones")
