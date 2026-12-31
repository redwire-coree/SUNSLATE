#!/usr/bin/env python3
"""Flat avatar art. One source for the app (AvatarArt.kt) and for a preview sheet.
usage: avatars.py [preview.svg]   Writes AvatarArt.kt; with an argument also writes a sheet."""
import os, sys

K = 0.5523
def f(v): return ('%.2f' % v).rstrip('0').rstrip('.')
def P(*a): return ' '.join(x if isinstance(x, str) else f(x) for x in a)
def ell(cx, cy, rx, ry=None):
    ry = rx if ry is None else ry
    a, b = rx * K, ry * K
    return P('M', cx-rx, cy, 'C', cx-rx, cy-b, cx-a, cy-ry, cx, cy-ry, 'C', cx+a, cy-ry, cx+rx, cy-b, cx+rx, cy,
             'C', cx+rx, cy+b, cx+a, cy+ry, cx, cy+ry, 'C', cx-a, cy+ry, cx-rx, cy+b, cx-rx, cy, 'Z')
def box(l, t, r, b, rad, rad_b=None):
    u = rad; d = rad if rad_b is None else rad_b
    return P('M', l, t+u, 'C', l, t+u*(1-K), l+u*(1-K), t, l+u, t, 'L', r-u, t, 'C', r-u*(1-K), t, r, t+u*(1-K), r, t+u,
             'L', r, b-d, 'C', r, b-d*(1-K), r-d*(1-K), b, r-d, b, 'L', l+d, b, 'C', l+d*(1-K), b, l, b-d*(1-K), l, b-d, 'Z')
def mix(c, to, k):
    a = [int(c[i:i+2], 16) for i in (1, 3, 5)]; b = [int(to[i:i+2], 16) for i in (1, 3, 5)]
    return '#%02X%02X%02X' % tuple(round(x + (y - x) * k) for x, y in zip(a, b))
def dark(c, k=0.18): return mix(c, '#3A1408', k)
def lite(c, k=0.22): return mix(c, '#FFFFFF', k)
def F(c, d): return (c, 0, d)
def S(c, w, d): return (c, w, d)

COLORS = [('Sunrise', '#FF9A3D'), ('Rose', '#FF7BA9'), ('Violet', '#A98BFA'), ('Sky', '#4CC3F7'),
          ('Mint', '#3FD39B'), ('Night', '#39456F'), ('Gold', '#FFC933'), ('Coral', '#FF6F61')]

# name, skin, hair, shirt, background used on the preview sheet
LOOKS = [
    ('Short hair', '#F7C9A0', '#4A2C20', '#3D5AFE', 3), ('Spiky hair', '#EDB27F', '#22242F', '#22B573', 0),
    ('Curly hair', '#9C5F3C', '#2A1710', '#FFC933', 2), ('Beard and glasses', '#E3A774', '#6B3D25', '#55617A', 4),
    ('Long hair', '#F9D2AE', '#6A3320', '#8E5CF7', 6), ('Hair bun', '#C98557', '#2B1A18', '#FF5964', 3),
    ('Bob and glasses', '#FCD9BD', '#B4492B', '#1E88E5', 4), ('Headscarf', '#EBB68E', '#14908F', '#0F6F78', 6),
    ('Cap', '#C58453', '#2B2220', '#4C5BD4', 7), ('Turban', '#DCA06B', '#33211B', '#3A4156', 3),
    ('Headphones', '#F4C193', '#5A3522', '#2F3447', 1), ('Ponytail', '#E9AE7C', '#8A4B22', '#10B08A', 7),
    ('Afro', '#855033', '#241511', '#FF7A1A', 3), ('Side part and glasses', '#FCD9BD', '#E0A23A', '#6947D9', 0),
    ('Braids', '#BE7C50', '#2E1B14', '#E6397C', 4), ('Shaved head and beard', '#AD6E44', '#2A1913', '#25A05A', 6),
]
INK = '#33201C'

def art(i):
    name, skin, hair, shirt, _ = LOOKS[i]
    shade, deep = dark(skin), lite(hair, 0.16)
    back, body, face, top = [], [], [], []
    # behind everything
    if i == 4: back += [F(hair, box(19, 17, 81, 90, 30, 10))]
    if i == 6: back += [F(hair, box(18, 18, 82, 71, 30, 12))]
    if i == 7: back += [F(hair, box(17, 13, 83, 100, 33, 6))]
    if i == 5: back += [F(hair, ell(50, 15, 13)), S(deep, 2.4, P('M', 44, 12, 'Q', 50, 7, 57, 11))]
    if i == 11: back += [F(hair, P('M', 66, 24, 'C', 90, 14, 99, 45, 83, 72, 'C', 82, 60, 76, 55, 70, 46, 'Z'))]
    if i == 12: back += [F(hair, ell(50, 40, 36, 30))] + [F(hair, ell(x, y + 3, 9)) for x, y in
                 [(19, 38), (23, 22), (36, 11), (52, 8), (68, 12), (79, 23), (82, 39), (20, 52), (80, 52)]]
    if i == 14:
        for x in (23.5, 76.5):
            back += [F(hair, ell(x, 44 + 9.5*n, 7, 6)) for n in range(5)] + [F('#FFC933', box(x-3.5, 87.5, x+3.5, 92, 2))]
    # shoulders and neck
    body += [F(shirt, P('M', 13, 104, 'C', 14, 84, 30, 75, 50, 75, 'C', 70, 75, 86, 84, 87, 104, 'Z'))]
    body += [F(shade, box(41, 62, 59, 83, 8.5))]
    if i not in (7, 10): body += [S(dark(shirt, 0.22), 2.6, P('M', 39, 77.5, 'C', 42, 87, 58, 87, 61, 77.5))]
    # ears and head
    if i != 7:
        for x in (25, 75):
            body += [F(skin, ell(x, 49, 6, 7)), F(shade, ell(x, 49, 2.6, 3.6))]
    body += [F(skin, box(26, 21, 74, 73, 21, 23))]
    if i in (4, 5, 11):
        body += [F('#FFC933', ell(24.6, 57.5, 2.4)), F('#FFC933', ell(75.4, 57.5, 2.4))]
    # beard sits under the mouth
    if i in (3, 9, 15):
        body += [F(hair, P('M', 26, 46, 'C', 27, 58, 33, 57, 40, 58, 'C', 45, 54, 55, 54, 60, 58, 'C', 67, 57, 73, 58, 74, 46,
                          'C', 77, 68, 68, 82, 50, 82, 'C', 32, 82, 23, 68, 26, 46, 'Z')),
                 F(skin, box(40, 60, 60, 70, 5))]
    # hair in front
    if i == 0:
        body += [F(hair, P('M', 24, 46, 'C', 19, 22, 34, 12, 52, 13, 'C', 71, 13, 81, 25, 76, 46, 'L', 71, 45, 'C', 71, 38, 70, 34, 66, 31,
                           'C', 55, 38, 38, 38, 31, 34, 'C', 29, 37, 29, 40, 29, 45, 'Z')),
                 S(deep, 2.6, P('M', 37, 21, 'C', 44, 17, 55, 17, 62, 20))]
    if i == 1:
        body += [F(hair, P('M', 24, 46, 'L', 21, 24, 'L', 31, 27, 'L', 30, 9, 'L', 44, 18, 'L', 52, 3, 'L', 60, 17, 'L', 75, 9, 'L', 71, 25, 'L', 82, 27, 'L', 76, 46,
                           'L', 71, 45, 'L', 69, 34, 'L', 60, 30, 'L', 55, 36, 'L', 47, 29, 'L', 41, 36, 'L', 35, 30, 'L', 29, 37, 'L', 29, 45, 'Z'))]
    if i == 2:
        body += [F(hair, ell(x, y, 9.4)) for x, y in [(27, 37), (30, 25), (40, 18), (52, 16), (63, 18), (71, 26), (74, 38)]]
        body += [F(hair, ell(x, y, 8)) for x, y in [(37, 27), (50, 25), (63, 28)]]
        body += [S(deep, 2.2, P('M', x-3.5, y, 'Q', x, y-4.5, x+3.5, y)) for x, y in [(36, 17), (55, 15), (68, 25), (29, 31)]]
    if i == 3:
        body += [F(hair, P('M', 24, 46, 'C', 20, 21, 35, 13, 52, 14, 'C', 70, 13, 80, 24, 76, 46, 'L', 71, 45, 'C', 71, 36, 68, 31, 62, 29,
                           'C', 52, 32, 40, 30, 36, 27, 'C', 31, 31, 29, 37, 29, 45, 'Z'))]
    if i in (4, 6):
        body += [F(hair, P('M', 23, 52, 'C', 17, 25, 31, 13, 51, 13, 'C', 72, 13, 83, 27, 77, 52, 'C', 72, 46, 69, 38, 67, 29,
                           'C', 56, 39, 38, 42, 28, 38, 'C', 27, 43, 26, 49, 23, 52, 'Z')),
                 S(deep, 2.6, P('M', 34, 23, 'C', 41, 17, 52, 16, 59, 19))]
    if i == 5:
        body += [F(hair, P('M', 25, 46, 'C', 20, 24, 33, 16, 50, 16, 'C', 67, 16, 80, 24, 75, 46, 'C', 70, 35, 60, 29, 50, 31,
                           'C', 40, 29, 30, 35, 25, 46, 'Z'))]
    if i == 7:
        # scarf with an opening for the face
        rx, ry, cx, cy = 20, 23.5, 50, 50.5
        ax, ay = rx * K, ry * K
        outer = P('M', 19, 52, 'C', 19, 27, 32, 13, 50, 13, 'C', 68, 13, 81, 27, 81, 52, 'C', 81, 74, 68, 84, 50, 84, 'C', 32, 84, 19, 74, 19, 52, 'Z')
        hole = P('M', cx-rx, cy, 'C', cx-rx, cy+ay, cx-ax, cy+ry, cx, cy+ry, 'C', cx+ax, cy+ry, cx+rx, cy+ay, cx+rx, cy,
                 'C', cx+rx, cy-ay, cx+ax, cy-ry, cx, cy-ry, 'C', cx-ax, cy-ry, cx-rx, cy-ay, cx-rx, cy, 'Z')
        body += [F(hair, outer + ' ' + hole), S(dark(hair, 0.2), 2.6, ell(cx, cy, rx + 0.6, ry + 0.6)),
                 S(lite(hair, 0.35), 2.6, P('M', 30, 28, 'C', 36, 19, 49, 16, 59, 19))]
    if i == 8:
        cap = '#2F6BFF'
        body += [F(hair, box(25, 34, 32, 49, 3)), F(hair, box(68, 34, 75, 49, 3))]
        body += [F(cap, P('M', 24, 35, 'C', 23, 7, 77, 7, 76, 35, 'Z')), S(dark(cap, 0.22), 1.6, P('M', 50, 15, 'C', 40, 19, 37, 27, 37, 33)),
                 S(dark(cap, 0.22), 1.6, P('M', 50, 15, 'C', 60, 19, 63, 27, 63, 33)), F(dark(cap, 0.3), ell(50, 14.5, 3, 2.2)),
                 F(dark(cap, 0.3), P('M', 23, 32, 'C', 40, 28, 68, 28, 84, 33, 'C', 90, 35, 88, 40, 81, 39.5, 'C', 62, 36, 40, 36, 24, 39, 'C', 21, 39, 20, 33, 23, 32, 'Z'))]
    if i == 9:
        t = '#FF7A1A'
        body += [F(t, P('M', 24, 41, 'C', 17, 12, 37, 3, 50, 4, 'C', 65, 3, 83, 12, 76, 41, 'C', 68, 31, 58, 27, 50, 27, 'C', 42, 27, 32, 31, 24, 41, 'Z')),
                 S(dark(t, 0.22), 2.2, P('M', 27, 31, 'C', 34, 19, 47, 11, 61, 9)), S(dark(t, 0.22), 2.2, P('M', 36, 30, 'C', 46, 21, 60, 17, 73, 21)),
                 F(dark(t, 0.3), P('M', 50, 27, 'L', 45, 19, 'L', 55, 19, 'Z'))]
    if i == 10:
        body += [F(hair, P('M', 25, 45, 'C', 20, 20, 36, 15, 50, 15, 'C', 66, 15, 80, 21, 75, 45, 'C', 69, 31, 62, 30, 56, 33,
                           'C', 46, 28, 32, 31, 25, 45, 'Z'))]
        band, cup = '#232838', '#FF7A1A'
        top += [S(band, 5, P('M', 21, 46, 'C', 18, 1, 82, 1, 79, 46)), F(cup, box(15, 39, 27, 62, 6)), F(cup, box(73, 39, 85, 62, 6)),
                F(lite(cup, 0.35), box(18, 43, 21.5, 52, 1.7)), F(lite(cup, 0.35), box(76, 43, 79.5, 52, 1.7))]
    if i == 11:
        body += [F(hair, P('M', 25, 46, 'C', 18, 20, 36, 13, 52, 14, 'C', 70, 13, 82, 25, 75, 46, 'C', 73, 37, 70, 33, 66, 30,
                           'C', 54, 30, 44, 34, 29, 40, 'C', 27, 42, 26, 44, 25, 46, 'Z')),
                 F('#FFC933', ell(72.5, 25, 4.6, 6))]
    if i == 12:
        body += [F(hair, P('M', 25, 44, 'C', 22, 18, 78, 18, 75, 44, 'C', 68, 29, 60, 30, 50, 30, 'C', 40, 30, 32, 29, 25, 44, 'Z'))]
    if i == 13:
        body += [F(hair, P('M', 24, 49, 'C', 16, 22, 33, 9, 55, 11, 'C', 75, 10, 84, 27, 76, 49, 'L', 71, 46, 'C', 71, 39, 70, 34, 67, 31,
                           'C', 55, 34, 43, 31, 39, 24, 'C', 36, 30, 29, 35, 29, 46, 'Z')),
                 S(lite(hair, 0.35), 2.6, P('M', 46, 18, 'C', 54, 22, 63, 22, 70, 20))]
    if i == 14:
        body += [F(hair, P('M', 24, 48, 'C', 19, 21, 33, 13, 50, 13, 'C', 67, 13, 81, 21, 76, 48, 'C', 71, 34, 61, 28, 50, 27,
                           'C', 39, 28, 29, 34, 24, 48, 'Z')),
                 S(deep, 1.8, P('M', 50, 14, 'L', 50, 27))]
    if i == 15:
        body += [F(mix(skin, hair, 0.38), P('M', 27, 39, 'C', 27, 25, 35, 21, 50, 21, 'C', 65, 21, 73, 25, 73, 39,
                           'C', 66, 31, 58, 30, 50, 30, 'C', 42, 30, 34, 31, 27, 39, 'Z'))]
    # brows and nose
    brow = INK if i in (7, 15) else dark(hair, 0.25) if i != 13 else '#A86F1F'
    by = 37.5 if i != 8 else 42
    face += [S(brow, 3.2, P('M', 35, by+1, 'Q', 40, by-2.4, 45, by)), S(brow, 3.2, P('M', 55, by, 'Q', 60, by-2.4, 65, by+1))]
    face += [F(shade, P('M', 47, 54.5, 'C', 47, 52.5, 53, 52.5, 53, 54.5, 'C', 53, 58.5, 47, 58.5, 47, 54.5, 'Z'))]
    if i in (3, 9, 15):
        face += [F(hair, P('M', 50, 58.5, 'C', 56, 56.5, 62, 60, 62, 63, 'C', 57, 61, 54, 62, 50, 61.5, 'C', 46, 62, 43, 61, 38, 63, 'C', 38, 60, 44, 56.5, 50, 58.5, 'Z'))]
    else:
        face += [F(mix(skin, '#FF4F6D', 0.3), ell(33, 58, 4.4, 2.8)), F(mix(skin, '#FF4F6D', 0.3), ell(67, 58, 4.4, 2.8))]
    if i in (3, 6, 13):
        g = '#232838' if i != 6 else '#1F6F8B'
        for cx in (40, 60):
            top += [S(g, 2.4, box(cx-9, 39.5, cx+9, 56.5, 7))]
        top += [S(g, 2.4, P('M', 49, 46, 'Q', 50, 44.5, 51, 46)), S(g, 2.4, P('M', 31, 46, 'L', 27, 45)), S(g, 2.4, P('M', 69, 46, 'L', 73, 45))]
    return back + body + face, top

# mouths: everyday smile, and the wide open one
def mouths(i):
    lip = '#5A2320'
    y = 2 if i in (3, 9, 15) else 0
    calm = [F(lip, P('M', 42, 61.5+y, 'Q', 50, 64+y, 58, 61.5+y, 'C', 57, 71+y, 43, 71+y, 42, 61.5+y, 'Z')),
            F('#FF8087', P('M', 45, 67.2+y, 'Q', 50, 64.6+y, 55, 67.2+y, 'Q', 50, 70.6+y, 45, 67.2+y, 'Z'))]
    big = [F(lip, P('M', 39, 60+y, 'L', 61, 60+y, 'C', 61, 75+y, 39, 75+y, 39, 60+y, 'Z')),
           F('#FFFFFF', box(41.5, 60+y, 58.5, 63.2+y, 1.5)),
           F('#FF8087', P('M', 43.5, 69+y, 'Q', 50, 64.5+y, 56.5, 69+y, 'Q', 50, 74+y, 43.5, 69+y, 'Z'))]
    return calm, big

def eyes(skin):
    """The open eyes, matching AvatarView.eye()."""
    out = []
    for x in (40, 60):
        out += [F('#FFFFFF', ell(x, 47.5, 6, 7)), F(INK, ell(x + (0.6 if x < 50 else -0.6), 48.2, 4.1, 4.9)), F('#FFFFFF', ell(x + 1.9, 46.2, 1.6))]
    return out

HERE = os.path.dirname(os.path.abspath(__file__))
def code(shapes):
    return ',\n            '.join('"%s%s|%s"' % (c, '' if not w else '@' + f(w), d) for c, w, d in shapes)

def write_kotlin():
    out = ['// Made by tools/avatars.py. Edit the art there, not here.', 'package app.sunslate.planner', '',
           '/** Flat shapes on a 100 by 100 board: "#colour[@stroke]|path". */', 'internal object AvatarArt {',
           '    val backgrounds = intArrayOf(%s)' % ', '.join('0xFF%s.toInt()' % c[1:] for _, c in COLORS), '']
    for key, pick in (('under', lambda i: art(i)[0]), ('over', lambda i: art(i)[1]), ('calm', lambda i: mouths(i)[0]), ('wide', lambda i: mouths(i)[1])):
        out.append('    val %s: List<List<String>> = listOf(' % key)
        for i in range(len(LOOKS)):
            shapes = pick(i)
            out.append('        listOf(\n            %s\n        ), // %s' % (code(shapes), LOOKS[i][0]) if shapes else '        emptyList(), // %s' % LOOKS[i][0])
        out.append('    )')
    out.append('}')
    open(os.path.join(HERE, '../app/src/main/java/app/sunslate/planner/AvatarArt.kt'), 'w').write('\n'.join(out) + '\n')

def svg_shapes(shapes):
    return ''.join('<path d="%s" %s/>' % (d, 'fill="%s"' % c if not w else 'fill="none" stroke="%s" stroke-width="%s" stroke-linecap="round" stroke-linejoin="round"' % (c, f(w))) for c, w, d in shapes)

def portrait(i, happy=False, bg=None):
    under, over = art(i)
    calm, big = mouths(i)
    bg = bg or COLORS[LOOKS[i][4]][1]
    e = [S(INK, 3, P('M', x-5, 49, 'Q', x, 42, x+5, 49)) for x in (40, 60)] if happy else eyes(LOOKS[i][1])
    return ('<clipPath id="c%d%d"><circle cx="50" cy="50" r="50"/></clipPath><g clip-path="url(#c%d%d)"><rect width="100" height="100" fill="%s"/>' % (i, happy, i, happy, bg)
            + svg_shapes(under + e + (big if happy else calm) + over) + '</g>')

def sheet(path, happy=False):
    cells = ''.join('<g transform="translate(%d,%d) scale(2.4)">%s</g>' % (20 + (i % 4) * 260, 20 + (i // 4) * 260, portrait(i, happy)) for i in range(16))
    open(path, 'w').write('<svg xmlns="http://www.w3.org/2000/svg" width="1060" height="1060"><rect width="100%%" height="100%%" fill="#FFF8F0"/>%s</svg>' % cells)

if __name__ == '__main__':
    write_kotlin()
    if len(sys.argv) > 1:
        sheet(sys.argv[1], len(sys.argv) > 2)
