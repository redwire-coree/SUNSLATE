"""One source for the Sunslate artwork. Writes SVG masters, Android vectors and the completion sound.

    python3 tools/brand.py          (run from the repository root)
"""
import math, os, struct, wave

RES = "app/src/main/res"
OUT = "docs/brand-assets"

LIGHT = dict(bg="#FFF7E6", card="#FFFDF8", ink="#3A200E", muted="#7A604B", line="#EFE0CC",
             accent="#E97825", accent_soft="#FCE8D4", on_accent="#2A1606", cream="#FFF7E6", white="#FFFFFF")
DARK = dict(LIGHT, bg="#12100E", card="#1C1916", ink="#F7F1E8", muted="#B0A597", line="#332D26",
            accent="#F08A38", accent_soft="#3A2716", on_accent="#241204")
FIXED = {"cream", "white"}   # written as literal colours; everything else follows the app theme


def fill(d, c):
    return ("fill", d, c, 0)


def stroke(d, c, w):
    return ("stroke", d, c, w)


def circle(x, y, r):
    return f"M{x - r},{y}a{r},{r} 0 1,0 {2 * r},0a{r},{r} 0 1,0 {-2 * r},0z"


def rrect(x, y, w, h, r):
    return (f"M{x + r},{y}h{w - 2 * r}a{r},{r} 0 0 1 {r},{r}v{h - 2 * r}a{r},{r} 0 0 1 {-r},{r}"
            f"h{-(w - 2 * r)}a{r},{r} 0 0 1 {-r},{-r}v{-(h - 2 * r)}a{r},{r} 0 0 1 {r},{-r}z")


# ---- symbol: a sun rising over two slate lines (108 grid, inside the adaptive-icon safe circle)
def mark(sun, slate, thick=6):
    return [fill("M35,54a19,19 0 0,1 38,0z", sun), stroke("M31,63H77", slate, thick), stroke("M40,74H68", slate, thick)]


# ---- wordmark: original monoline lettering, x-height 30..70, stroke 7
LETTERS = {
    "s": (22, ["M20,34C17,31 14,30 11,30C5,30 1,34 1,39C1,50 21,47 21,59C21,66 16,70 11,70C7,70 3,69 1,66"]),
    "u": (26, ["M0,30V56C0,65 5,70 13,70C21,70 26,65 26,56", "M26,30V70"]),
    "n": (26, ["M0,70V30", "M0,44C0,35 5,30 13,30C21,30 26,35 26,44V70"]),
    "l": (7, ["M0,12V61C0,67 3,70 8,70"]),
    "a": (30, [circle(15, 50, 15).replace("z", ""), "M30,30V70"]),
    "t": (20, ["M7,18V59C7,68 13,72 20,68", "M0,31H18"]),
    "e": (30, ["M1,50H29C29,38 23,30 15,30C6,30 1,38 1,50C1,62 7,70 17,70C22,70 26,68 28,65"]),
}


def wordmark(colour):
    """Returns (width, [(x offset, shapes)])."""
    x, parts = 4, []
    for ch in "sunslate":
        w, paths = LETTERS[ch]
        parts.append((x, [stroke(p, colour, 7) for p in paths]))
        x += w + 14
    return x - 10, parts


# ---- empty-state illustrations, 160 x 112. Shared ground: soft sun disc and two slate lines.
def ground():
    return [fill(circle(80, 52, 42), "accent_soft"), stroke("M22,96H138", "line", 5), stroke("M48,107H112", "line", 5)]


ART = {
    "today": ground() + [fill("M52,78a28,28 0 0,1 56,0z", "accent"), stroke("M34,78H126", "ink", 4),
                         stroke("M80,38V28M50,50l-7,-7M110,50l7,-7", "accent", 4)],
    "tasks": ground() + [fill(rrect(46, 26, 68, 58, 10), "card"), stroke(rrect(46, 26, 68, 58, 10), "ink", 3),
                         fill(circle(62, 44, 7), "accent"), stroke("M58.5,44l2.5,2.500l4.5,-5", "on_accent", 2.5),
                         stroke("M76,44H102M76,66H102", "muted", 4), stroke(circle(62, 66, 6), "muted", 2.5)],
    "plan": ground() + [fill(circle(80, 52, 30), "card"), stroke(circle(80, 52, 30), "ink", 3.5),
                        stroke("M80,34V52L94,61", "accent", 5), stroke("M80,26v3M106,52h-3M80,78v-3M54,52h3", "muted", 3)],
    "habits": ground() + [stroke("M80,82V48", "ink", 4), fill("M80,60C62,62 52,50 52,36C68,35 80,44 80,60z", "accent"),
                          fill("M80,52C80,34 92,26 108,27C108,44 96,54 80,52z", "accent"),
                          fill("M60,80h40l-5,16H65z", "ink")],
    "progress": ground() + [fill(rrect(48, 62, 16, 24, 5), "muted"), fill(rrect(72, 46, 16, 40, 5), "ink"),
                            fill(rrect(96, 26, 16, 60, 5), "accent"), stroke("M38,86H122", "ink", 4)],
    "notes": ground() + [fill("M54,22h38l18,18v42a6,6 0 0 1 -6,6h-50a6,6 0 0 1 -6,-6v-54a6,6 0 0 1 6,-6z", "card"),
                         stroke("M54,22h38l18,18v42a6,6 0 0 1 -6,6h-50a6,6 0 0 1 -6,-6v-54a6,6 0 0 1 6,-6z", "ink", 3),
                         fill("M92,22v13a5,5 0 0 0 5,5h13z", "accent"), stroke("M60,52H96M60,64H96M60,76H82", "muted", 4)],
    "free": ground() + [fill(circle(94, 40, 18), "accent"),
                        fill("M52,82a15,15 0 0 1 3,-30a21,21 0 0 1 40,4a13,13 0 0 1 1,26z", "card"),
                        stroke("M52,82a15,15 0 0 1 3,-30a21,21 0 0 1 40,4a13,13 0 0 1 1,26z", "ink", 3.5)],
    "search": ground() + [fill(circle(74, 46, 24), "card"), stroke(circle(74, 46, 24), "ink", 4),
                          stroke("M92,64L112,84", "ink", 8), stroke("M64,46H84", "accent", 5)],
}


def svg(width, height, groups, palette, background=None):
    """groups: [(tx, ty, scale, shapes)]"""
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="{width}" height="{height}">']
    if background:
        out.append(f'<rect width="{width}" height="{height}" fill="{background}"/>')
    for tx, ty, s, shapes in groups:
        out.append(f'<g transform="translate({tx},{ty}) scale({s})">')
        for kind, d, c, w in shapes:
            if kind == "fill":
                out.append(f'<path d="{d}" fill="{palette[c]}"/>')
            else:
                out.append(f'<path d="{d}" fill="none" stroke="{palette[c]}" stroke-width="{w}" '
                           'stroke-linecap="round" stroke-linejoin="round"/>')
        out.append("</g>")
    return "\n".join(out + ["</svg>"]) + "\n"


def vector(name, width, height, groups, dp=None):
    dw, dh = dp or (width, height)

    def colour(c):
        return LIGHT[c] if c in FIXED else f"@color/{c}"

    out = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Generated by tools/brand.py -->",
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{dw}dp" '
           f'android:height="{dh}dp" android:viewportWidth="{width}" android:viewportHeight="{height}">']
    for tx, ty, s, shapes in groups:
        out.append(f'  <group android:translateX="{tx}" android:translateY="{ty}" android:scaleX="{s}" android:scaleY="{s}">')
        for kind, d, c, w in shapes:
            if kind == "fill":
                out.append(f'    <path android:fillColor="{colour(c)}" android:pathData="{d}"/>')
            else:
                out.append(f'    <path android:strokeColor="{colour(c)}" android:strokeWidth="{w}" '
                           f'android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}"/>')
        out.append("  </group>")
    write(f"{RES}/drawable/{name}.xml", "\n".join(out + ["</vector>"]) + "\n")


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        f.write(text)


def sound():
    """A short, soft two-note chime, synthesised here so there is nothing to license."""
    rate = 22050
    samples = []
    for i in range(int(rate * 0.32)):
        t = i / rate
        v = 0.0
        for freq, start in ((660.0, 0.0), (880.0, 0.09)):
            u = t - start
            if u > 0:
                v += math.sin(2 * math.pi * freq * u) * min(1, u / 0.008) * math.exp(-u * 16)
        samples.append(int(max(-1, min(1, v * 0.28)) * 32767))
    os.makedirs(f"{RES}/raw", exist_ok=True)
    with wave.open(f"{RES}/raw/done.wav", "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(rate)
        f.writeframes(struct.pack("<%dh" % len(samples), *samples))


def kotlin_path(d):
    """The few path commands the lettering uses, as android.graphics.Path calls."""
    import re
    if " 0 1,0 " in d:  # the bowl of the "a"
        return ["addCircle(15f, 50f, 15f, Path.Direction.CW)"]
    calls, x, y = [], 0.0, 0.0
    for cmd, args in re.findall(r"([MCVH])([^MCVH]*)", d):
        n = [float(v) for v in re.findall(r"-?\d+(?:\.\d+)?", args)]
        if cmd == "M":
            x, y = n
            calls.append(f"moveTo({x}f, {y}f)")
        elif cmd == "V":
            y = n[0]
            calls.append(f"lineTo({x}f, {y}f)")
        elif cmd == "H":
            x = n[0]
            calls.append(f"lineTo({x}f, {y}f)")
        else:
            for i in range(0, len(n), 6):
                c = n[i:i + 6]
                calls.append("cubicTo(" + ", ".join(f"{v}f" for v in c) + ")")
                x, y = c[4], c[5]
    return calls


def logo_paths():
    width, parts = wordmark("ink")
    out = ["// Generated by tools/brand.py", "package app.sunslate.planner", "", "import android.graphics.Path", "",
           "internal object LogoPaths {", f"    const val WIDTH = {width}f", "    /** One entry per letter: x offset and its strokes. */",
           "    fun letters(): List<Pair<Float, Path>> = listOf("]
    for (x, _), ch in zip(parts, "sunslate"):
        calls = "; ".join(c for d in LETTERS[ch][1] for c in kotlin_path(d))
        out.append(f"        {x}f to Path().apply {{ {calls} }},")
    out += ["    )", "}"]
    write("app/src/main/java/app/sunslate/planner/LogoPaths.kt", "\n".join(out) + "\n")


def main():
    logo_paths()
    # Android resources
    vector("ic_fg", 108, 108, [(0, 0, 1, mark("cream", "cream"))])
    vector("ic_symbol", 108, 108, [(0, 0, 1, mark("accent", "ink"))])
    vector("ic_splash", 108, 108, [(0, 0, 1, mark("accent", "ink"))], dp=(288, 288))
    vector("ic_stat", 108, 108, [(-27, -27, 1.5, mark("white", "white", 7))], dp=(24, 24))
    width, parts = wordmark("ink")
    vector("ic_wordmark", width, 80, [(x, 0, 1, shapes) for x, shapes in parts], dp=(round(width * 0.45), 36))
    for name, shapes in ART.items():
        vector(f"art_{name}", 160, 112, [(0, 0, 1, shapes)])

    # Editable masters
    for theme, p in (("light", LIGHT), ("dark", DARK)):
        write(f"{OUT}/symbol-{theme}.svg", svg(108, 108, [(0, 0, 1, mark("accent", "ink"))], p))
        width, parts = wordmark("ink")
        write(f"{OUT}/wordmark-{theme}.svg", svg(width, 80, [(x, 0, 1, s) for x, s in parts], p))
        write(f"{OUT}/lockup-{theme}.svg", svg(width + 100, 96,
              [(-4, -6, 1, mark("accent", "ink"))] + [(x + 92, 6, 1, s) for x, s in parts], p))
        for name, shapes in ART.items():
            write(f"{OUT}/illustrations/{name}-{theme}.svg", svg(160, 112, [(0, 0, 1, shapes)], p))
    write(f"{OUT}/symbol-mono.svg", svg(108, 108, [(0, 0, 1, mark("ink", "ink"))], LIGHT))
    write(f"{OUT}/launcher.svg", svg(108, 108, [(0, 0, 1, [fill(rrect(0, 0, 108, 108, 26), "accent")] + mark("cream", "cream"))], LIGHT))

    # One preview sheet per theme
    for theme, p in (("light", LIGHT), ("dark", DARK)):
        width, parts = wordmark("ink")
        groups = [(10, 6, 1, mark("accent", "ink"))] + [(x + 120, 20, 1, s) for x, s in parts]
        groups.append((520, 6, 1, [fill(rrect(0, 0, 108, 108, 26), "accent")] + mark("cream", "cream")))
        for i, size in enumerate((48, 24)):
            groups.append((650 + i * 60, 40, size / 108, mark("accent", "ink", 7)))
        for i, shapes in enumerate(ART.values()):
            groups.append((20 + (i % 4) * 190, 140 + (i // 4) * 130, 1, shapes))
        write(f"{OUT}/preview-{theme}.svg", svg(780, 400, groups, p, p["bg"]))
    sound()


if __name__ == "__main__":
    main()
