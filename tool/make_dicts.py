"""Builds app/src/main/assets/dict/<lang>.txt (word TAB strength 1..255, strongest first; "typo>fix" lines first)
and assets/next/<lang>.txt (word TAB up to 5 likely next words).

python -B tool/make_dicts.py <source folder> [languages]
Source folder: aosp/<name>.gz (AOSP LatinIME, Apache 2.0), freq/<lang>_full|50k.txt (FrequencyWords, CC BY-SA 4.0),
tato/<lang>.bz2 (Tatoeba sentences, CC BY 2.0). See THIRD_PARTY_NOTICES.md."""
import bz2, collections, concurrent.futures as cf, gzip, math, os, re, sys, unicodedata

SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets")
AOSP = {"en": ("en_US", "eng"), "es": ("es", "spa"), "fr": ("fr", "fra"), "de": ("de", "deu"), "it": ("it", "ita"),
        "pt": ("pt_BR", "por"), "tr": ("tr", "tur"), "ru": ("ru", "rus"), "nl": ("nl", "nld"), "pl": ("pl", "pol")}
FREQ = {"hi": ("full", "hin", "\u0900-\u0963\u0971-\u097f"), "bn": ("50k", "ben", "\u0980-\u09ff"),
        "ta": ("full", "tam", "\u0b80-\u0bff"), "te": ("full", "tel", "\u0c00-\u0c7f"),
        "ml": ("50k", "mal", "\u0d00-\u0d65\u0d7a-\u0d7f\u200d\u200c"), "ur": ("full", "urd", "\u0621-\u06d3"),
        "id": ("50k", "ind", "a-z\\-"), "ar": ("50k", "ara", "\u0621-\u0652")}
MAX = 60000
# Names the sentence collection uses in thousands of made-up examples
SKIP = set("tom mary tom's mary's boston john ziri sami layla yanni maria marie fadil mennad skura taninna rima berber "
           "kabyle algeria algerian australia esperanto tatoeba том мэри тома тому томом томе мэрии टॉम मैरी toms tomas marys "
           "मेरी_ توم ماري سامي ليلى".split())
EXTRA_FIX = {"im": "I'm", "ive": "I've", "dont": "don't", "cant": "can't", "wont": "won't", "didnt": "didn't", "doesnt": "doesn't",
             "isnt": "isn't", "wasnt": "wasn't", "arent": "aren't", "couldnt": "couldn't", "shouldnt": "shouldn't",
             "wouldnt": "wouldn't", "havent": "haven't", "hasnt": "hasn't", "hadnt": "hadn't", "werent": "weren't",
             "thats": "that's", "whats": "what's", "youre": "you're", "theyre": "they're", "youve": "you've", "weve": "we've",
             "theres": "there's", "heres": "here's", "lets": "let's", "youll": "you'll", "theyll": "they'll", "itll": "it'll",
             "i": "I", "teh": "the", "adn": "and", "recieve": "receive", "alot": "a lot"}
CHAT = "ok lol omg btw haha hahaha hehe hmm idk brb lmao thx pls plz okay yeah yep nope wow gonna wanna gotta kinda wifi selfie emoji whatsapp insta app apps".split()
# How people really write these in Hinglish (the rules below would spell them differently)
HINGLISH = {"है": "hai", "हैं": "hain", "मैं": "main", "में": "mein", "नहीं": "nahi", "हूँ": "hoon", "हूं": "hoon", "क्या": "kya",
            "वह": "woh", "वो": "wo", "यह": "yeh", "ये": "ye", "अच्छा": "acha", "अच्छी": "achi", "अच्छे": "ache", "ठीक": "theek",
            "कुछ": "kuch", "बहुत": "bahut", "और": "aur", "हाँ": "haan", "हां": "haan", "क्यों": "kyun", "क्यूँ": "kyun", "कहाँ": "kahan",
            "कहां": "kahan", "यहाँ": "yahan", "यहां": "yahan", "वहाँ": "wahan", "वहां": "wahan", "जहाँ": "jahan", "माँ": "maa", "मां": "maa",
            "पानी": "paani", "काम": "kaam", "नाम": "naam", "बात": "baat", "रात": "raat", "साथ": "saath", "हाथ": "haath", "पास": "paas",
            "बाद": "baad", "प्यार": "pyaar", "यार": "yaar", "आप": "aap", "आज": "aaj", "आओ": "aao", "आना": "aana", "आया": "aaya",
            "आई": "aayi", "आए": "aaye", "आ": "aa", "जा": "ja", "गया": "gaya", "गई": "gayi", "गए": "gaye", "दोस्त": "dost", "घर": "ghar",
            "पता": "pata", "भाई": "bhai", "कोई": "koi", "वाला": "wala", "वाली": "wali", "वाले": "wale", "सब": "sab", "अब": "ab",
            "कब": "kab", "कैसे": "kaise", "कैसा": "kaisa", "कैसी": "kaisi", "पैसे": "paise", "जल्दी": "jaldi", "थोड़ा": "thoda",
            "बड़ा": "bada", "चाहिए": "chahiye", "लिए": "liye", "इसलिए": "isliye", "हुआ": "hua", "हुई": "hui", "हुए": "hue",
            "एक": "ek", "दो": "do", "तीन": "teen", "सही": "sahi", "वक्त": "waqt", "वक़्त": "waqt", "फिर": "phir", "फ़िर": "phir",
            "कृपया": "kripya", "धन्यवाद": "dhanyavaad", "नमस्ते": "namaste", "शुक्रिया": "shukriya", "ज़्यादा": "zyada", "ज्यादा": "zyada",
            "ज़रूर": "zaroor", "जरूर": "zaroor", "मुझे": "mujhe", "तुझे": "tujhe", "मुझको": "mujhko", "तुम्हें": "tumhe", "उन्हें": "unhe",
            "इन्हें": "inhe", "हमें": "hume", "आपको": "aapko", "आपका": "aapka", "आपकी": "aapki", "आपके": "aapke", "दिन": "din", "ही": "hi",
            "भी": "bhi", "जी": "ji", "ना": "na", "न": "na", "पर": "par", "तो": "to", "कि": "ki", "ओह": "oh", "समझ": "samajh",
            "देख": "dekh", "ऐसा": "aisa", "ऐसे": "aise", "चलो": "chalo", "मत": "mat", "व": "va", "लोग": "log", "खाना": "khana"}


def clean(w):
    return unicodedata.normalize("NFC", w.replace("\u2019", "'"))


def write(lang, words, fixes, nxt):
    os.makedirs(OUT + "/dict", exist_ok=True); os.makedirs(OUT + "/next", exist_ok=True)
    seen, rows = set(), []
    for w, f in sorted(words.items(), key=lambda x: (-x[1], x[0])):
        if w in seen: continue
        seen.add(w); rows.append((w, f))
        if len(rows) == MAX: break
    with open(f"{OUT}/dict/{lang}.txt", "w", encoding="utf-8", newline="\n") as o:
        for a, b in sorted(fixes.items()): o.write(f"{a}>{b}\n")
        for w, f in rows: o.write(f"{w}\t{f}\n")
    with open(f"{OUT}/next/{lang}.txt", "w", encoding="utf-8", newline="\n") as o:
        for w, n in nxt: o.write(w + "\t" + " ".join(n) + "\n")
    return f"{lang}: {len(rows)} words, {len(nxt)} next"


def sentences(code):
    p = f"{SRC}/tato/{code}.bz2"
    if not os.path.exists(p): return
    with bz2.open(p, "rt", encoding="utf-8") as f:
        for line in f:
            t = line.rstrip("\n").split("\t")
            if len(t) >= 3: yield clean(t[2])


def pairs(code, rx, low, allowed, hide=()):
    """word -> next words; "^" stands for the start of a sentence."""
    c = collections.defaultdict(collections.Counter); uni = collections.Counter()
    for s in sentences(code):
        for part in re.split(r"[.!?,;:\"()«»„“”।؟۔،\-–—]+", s):
            prev = "^"
            for w in rx.findall(part):
                w = low(w); uni[w] += 1
                if w in SKIP or w not in allowed: prev = None; continue
                if prev and w not in hide: c[prev][w] += 1
                prev = w
    least = 4 if sum(uni.values()) > 400000 else 2
    out = []
    for w, n in sorted(c.items(), key=lambda x: -sum(x[1].values()))[:9000]:
        top = [allowed[x] for x, k in n.most_common(5) if k >= least]
        if top: out.append((w, top))
    return out, uni


def aosp(lang):
    name, code = AOSP[lang]
    words, fixes, hide, last = {}, {}, set(), None
    for line in gzip.open(f"{SRC}/aosp/{name}.gz", "rt", encoding="utf-8"):
        t = line.strip()
        if t.startswith("word="):
            d = dict(x.split("=", 1) for x in t.split(",") if "=" in x)
            w, f = clean(d["word"]), int(d["f"]); last = w
            if "not_a_word" in d or not re.fullmatch(r"[^\W\d_]+(['\-][^\W\d_]+)*'?", w): continue
            if "possibly_offensive" in d and "medical" not in t and w.lower() not in ("sex", "sexual", "sexy"): hide.add(w.lower()); f = 1
            if len(w) == 1 and w.lower() not in "aiueoyàéöıивсокуяàeèé": continue
            if len(w) == 1 and w.isupper() and w not in "IAÉÀ": continue
            if f > 0: words[w] = f
        elif t.startswith("shortcut=") and "whitelist" in t and last:
            fixes[last.lower()] = clean(t[9:].split(",")[0])
    if lang == "en": fixes.update(EXTRA_FIX)
    # A word that is both "us" and "US": pairs use the stronger spelling
    allowed = {}
    for w, f in sorted(words.items(), key=lambda x: x[1]): allowed[w.lower()] = w
    low = (lambda w: w.replace("I", "ı").replace("İ", "i").lower()) if lang == "tr" else str.lower
    nxt, uni = pairs(code, re.compile(r"[^\W\d_]+(?:'[^\W\d_]+)*"), low, allowed, hide)
    if lang == "en":
        for line in open(f"{SRC}/frq_en.txt", encoding="utf-8"):
            w, n = line.split(); uni[w] += int(n) // 60
    if lang == "en":
        for w in CHAT: words[w] = 170
        allowed.update({w: w for w in CHAT})
    # The AOSP list leans on encyclopedia text; pull it towards how people talk
    top = max(uni.values())
    for w, f in words.items():
        n = 0 if w.lower() in SKIP else uni[low(w)]
        if f <= 1: continue
        if w != allowed[w.lower()]: n = 0
        g = max(0.82 * f, 0.4 * f + 0.6 * strength(n, top)) if n > 1 else 0.78 * f
        if len(w) > 1 and w.isupper(): g -= 25
        words[w] = max(2, round(g))
    return write(lang, words, fixes, nxt)


def strength(n, top): return max(2, round(20 + 200 * math.log(n) / math.log(top)))


def freq_words(lang):
    kind, code, chars = FREQ[lang]
    rx = re.compile(f"[{chars}]+")
    c = collections.Counter()
    for line in open(f"{SRC}/freq/{lang}_{kind}.txt", encoding="utf-8"):
        p = line.split()
        if len(p) == 2 and rx.fullmatch(clean(p[0])): c[clean(p[0]).strip("-")] += int(p[1])
    for s in sentences(code):
        for w in rx.findall(s.lower()): c[w.strip("-")] += 1
    if lang == "ur": c = collections.Counter({w: n for w, n in c.items() if not re.search("[\u064a\u0643\u0625\u0647\u0629\u0649\u0674]", w)})
    one = set("आओ।वनए" "وآ" "ওএও" "ഈആ" "ஆஓ" "ఆఈ")
    c = {w: n for w, n in c.items() if w and (len(w) > 1 or w in one) and unicodedata.category(w[0])[0] == "L"}
    big = sorted(c.values(), reverse=True)
    least = big[min(len(big) - 1, MAX)] if len(big) > MAX else 1
    c = {w: n for w, n in c.items() if n >= max(least, 2)}
    top = max(c.values())
    words = {w: strength(n, top) for w, n in c.items()}
    nxt, _ = pairs(code, rx, str.lower, {w: w for w in words})
    return words, nxt


CONS = dict(zip("कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहक़ख़ग़ज़ड़ढ़फ़".replace("\u093c", ""), []))
CONS = {"क": "k", "ख": "kh", "ग": "g", "घ": "gh", "ङ": "n", "च": "ch", "छ": "chh", "ज": "j", "झ": "jh", "ञ": "n", "ट": "t", "ठ": "th",
        "ड": "d", "ढ": "dh", "ण": "n", "त": "t", "थ": "th", "द": "d", "ध": "dh", "न": "n", "प": "p", "फ": "ph", "ब": "b", "भ": "bh",
        "म": "m", "य": "y", "र": "r", "ल": "l", "व": "v", "श": "sh", "ष": "sh", "स": "s", "ह": "h", "ळ": "l"}
NUKTA = {"क": "q", "ख": "kh", "ग": "g", "ज": "z", "फ": "f", "ड": "d", "ढ": "dh"}
VOW = {"अ": "a", "आ": "aa", "इ": "i", "ई": "ee", "उ": "u", "ऊ": "oo", "ऋ": "ri", "ए": "e", "ऐ": "ai", "ओ": "o", "औ": "au", "ऑ": "o", "ऍ": "e",
       "ा": "aa", "ि": "i", "ी": "ee", "ु": "u", "ू": "oo", "ृ": "ri", "े": "e", "ै": "ai", "ो": "o", "ौ": "au", "ॉ": "o", "ॅ": "e"}


def hinglish(w):
    if w in HINGLISH: return HINGLISH[w]
    w = unicodedata.normalize("NFD", w)
    syl, i = [], 0      # [consonants, vowel, nasal]; vowel "A" = the inherent a, "" = none
    while i < len(w):
        ch = w[i]
        if ch in CONS:
            r = CONS[ch]; i += 1
            if i < len(w) and w[i] == "\u093c": r = NUKTA.get(ch, r); i += 1
            if i < len(w) and w[i] == "्": syl.append([r, "", ""]); i += 1
            elif i < len(w) and w[i] in VOW: syl.append([r, VOW[w[i]], ""]); i += 1
            else: syl.append([r, "A", ""])
        elif ch in VOW: syl.append(["", VOW[ch], ""]); i += 1
        elif ch in "ंँ":
            if syl: syl[-1][2] = "n"
            i += 1
        elif ch == "ः": syl.append(["h", "", ""]); i += 1
        else: return None
    if not syl: return None
    if len(syl) > 1 and syl[-1][1] == "A" and not syl[-1][2]: syl[-1][1] = ""
    for k in range(len(syl) - 2, 0, -1):        # the unspoken "a": karana -> karna
        if syl[k][1] == "A" and not syl[k][2] and syl[k + 1][1] not in ("", ) and syl[k - 1][1] != "" and syl[k][0]: syl[k][1] = ""
    vowels = [s for s in syl if s[1]]
    closed = len(vowels) == 1 and syl[-1][1] == ""
    out = ""
    for k, (c, v, n) in enumerate(syl):
        v = "a" if v == "A" else v
        if v in ("aa", "ee", "oo") and not closed: v = {"aa": "a", "ee": "i", "oo": "u"}[v] if (c or k) else {"aa": "aa", "ee": "i", "oo": "u"}[v]
        out += c + v + ("m" if n and k + 1 < len(syl) and syl[k + 1][0][:1] in ("p", "b") else n)
    return out.replace("chchh", "cch").replace("jn", "gy")


def freq(lang):
    words, nxt = freq_words(lang)
    res = [write(lang, words, {}, nxt)]
    if lang == "hi":
        hw = {}
        for w, f in words.items():
            h = hinglish(w)
            if h and re.fullmatch("[a-z]+", h) and (f > 35): hw[h] = max(hw.get(h, 0), f)
        en = collections.OrderedDict()
        for line in gzip.open(f"{SRC}/aosp/en_US.gz", "rt", encoding="utf-8"):
            t = line.strip()
            if t.startswith("word=") and "offensive=" not in t and "not_a_word" not in t:
                d = dict(x.split("=", 1) for x in t.split(",") if "=" in x)
                if re.fullmatch("[A-Za-z]{2,}('[a-z]+)?", d["word"]) and int(d["f"]) > 95: en[d["word"]] = int(d["f"])
        lowhw = set(hw)
        for w, f in en.items():
            if w.lower() not in lowhw: hw[w] = max(1, f - 45)
        hw["I"] = 90
        nx, seen = [], set()
        for w, n in nxt:
            a = "^" if w == "^" else hinglish(w)
            if a and a not in seen:
                seen.add(a); nx.append((a, list(dict.fromkeys(x for x in map(hinglish, n) if x))))
        res.append(write("hinglish", hw, {}, nx))
    return " | ".join(res)


if __name__ == "__main__":
    with cf.ProcessPoolExecutor(6) as ex:
        for r in [ex.submit(aosp if l in AOSP else freq, l) for l in sys.argv[2:] or [*AOSP, *FREQ]]:
            print(r.result(), flush=True)
