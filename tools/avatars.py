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
def F(c, d): return (c, 0, d)
def S(c, w, d): return (c, w, d)

# ---- palettes (saved choices are positions in these lists: only ever add at the end) ----
BACKGROUNDS = [('Sunrise', '#FF9A3D'), ('Rose', '#FF7BA9'), ('Violet', '#A98BFA'), ('Sky', '#4CC3F7'),
               ('Mint', '#3FD39B'), ('Night', '#39456F'), ('Gold', '#FFC933'), ('Coral', '#FF6F61')]
SKINS = ['#FCD9BD', '#F7C9A0', '#EDB27F', '#E3A774', '#C98557', '#AD6E44', '#8F5838', '#6E4028']
HAIRS = ['#22242F', '#2E1B14', '#4A2C20', '#6B3D25', '#B4492B', '#E0782A', '#E0A23A', '#C9C6C0', '#3D6FE0', '#E8619C']
CLOTHS = ['#3D5AFE', '#22B573', '#FFC933', '#55617A', '#8E5CF7', '#FF5964', '#14908F', '#FF7A1A', '#2F3447', '#E6397C']
EYE_COLORS = ['#33201C', '#6B3F22', '#2F74C0', '#2E8B57', '#66707F']
INK = '#33201C'
LIP = '#5A2320'

# ---- parts. Colours are names resolved on the phone: skin hair hat top, with -dNN darker, -lNN lighter ----
HAIR_NAMES = ['Shaved', 'Short', 'Spiky', 'Curly', 'Swept', 'Long', 'Bun', 'Bob', 'Ponytail', 'Afro', 'Side part', 'Braids',
              'Headscarf', 'Cap', 'Turban', 'Beanie',
              'Long wavy', 'Pixie', 'Space buns', 'Mohawk', 'Top knot', 'Long curls']
HEADWEAR = (12, 13, 14, 15)
EYE_NAMES = ['Bright eyes', 'Lashes', 'Button eyes', 'Sleepy eyes']
MOUTH_NAMES = ['Smile', 'Grin', 'Soft smile', 'Cheeky', 'Wow', 'Smirk']
BEARD_NAMES = ['No beard', 'Full beard', 'Moustache', 'Stubble', 'Goatee']
GLASSES_NAMES = ['No glasses', 'Round glasses', 'Square glasses', 'Sunglasses']
EXTRA_NAMES = ['No extra', 'Studs', 'Hoops', 'Headphones', 'Freckles', 'Bow', 'Flower']
SHAPE_NAMES = ['Classic', 'Round', 'Oval', 'Square']
BROW_NAMES = ['Arched', 'Straight', 'Bold', 'Curious']
PATTERN_NAMES = ['Plain', 'Sunburst', 'Dots', 'Hills', 'Rings', 'Sparkles']
TOP_NAMES = ['T-shirt', 'Hoodie', 'Collar shirt', 'V-neck']

def curls(points, r): return [F('hair', ell(x, y, r)) for x, y in points]

def hair_back(i):
    if i == 5: return [F('hair', box(19, 17, 81, 90, 30, 10))]
    if i == 7: return [F('hair', box(18, 18, 82, 71, 30, 12))]
    if i == 6: return [F('hair', ell(50, 15, 13)), S('hair-l16', 2.4, P('M', 44, 12, 'Q', 50, 7, 57, 11))]
    if i == 8: return [F('hair', P('M', 66, 24, 'C', 90, 14, 99, 45, 83, 72, 'C', 82, 60, 76, 55, 70, 46, 'Z'))]
    if i == 9: return [F('hair', ell(50, 40, 36, 30))] + curls([(19, 41), (23, 26), (36, 15), (52, 12), (68, 16), (79, 27), (82, 42), (20, 55), (80, 55)], 9)
    if i == 11:
        out = []
        for x in (23.5, 76.5):
            out += [F('hair', ell(x, 44 + 9.5*n, 7, 6)) for n in range(5)] + [F('#FFC933', box(x-3.5, 87.5, x+3.5, 92, 2))]
        return out
    if i == 12: return [F('hat', box(17, 13, 83, 100, 33, 6))]
    if i == 16: return [F('hair', P('M', 20, 44, 'C', 20, 5, 80, 5, 80, 44, 'C', 90, 56, 76, 62, 86, 74, 'C', 92, 86, 76, 94, 66, 86, 'L', 34, 86, 'C', 24, 94, 8, 86, 14, 74, 'C', 24, 62, 10, 56, 20, 44, 'Z'))]
    if i == 18: return [F('hair', ell(x, 18, 11.5)) for x in (27, 73)] + [S('hair-l16', 2.2, P('M', x-6, 16, 'Q', x, 9, x+6, 16)) for x in (27, 73)]
    if i == 20: return [F('hair', ell(50, 11, 9, 8)), S('hair-l16', 2, P('M', 45, 9, 'Q', 50, 5, 55, 9))]
    if i == 21: return [F('hair', box(21, 18, 79, 82, 29, 14))] + curls([(21, 42), (18, 55), (20, 68), (23, 80), (33, 85), (79, 42), (82, 55), (80, 68), (77, 80), (67, 85)], 9)
    return []

def hair_front(i):
    cap_top = lambda: [F('hair', box(25, 34, 32, 49, 3)), F('hair', box(68, 34, 75, 49, 3))]
    if i == 0: return [F('skin-h38', P('M', 27, 39, 'C', 27, 25, 35, 21, 50, 21, 'C', 65, 21, 73, 25, 73, 39, 'C', 66, 31, 58, 30, 50, 30, 'C', 42, 30, 34, 31, 27, 39, 'Z'))]
    if i == 1: return [F('hair', P('M', 24, 46, 'C', 19, 22, 34, 12, 52, 13, 'C', 71, 13, 81, 25, 76, 46, 'L', 71, 45, 'C', 71, 38, 70, 34, 66, 31,
                                   'C', 55, 38, 38, 38, 31, 34, 'C', 29, 37, 29, 40, 29, 45, 'Z')), S('hair-l16', 2.6, P('M', 37, 21, 'C', 44, 17, 55, 17, 62, 20))]
    if i == 2: return [F('hair', P('M', 24, 46, 'L', 21, 24, 'L', 31, 27, 'L', 30, 9, 'L', 44, 18, 'L', 52, 3, 'L', 60, 17, 'L', 75, 9, 'L', 71, 25, 'L', 82, 27, 'L', 76, 46,
                                   'L', 71, 45, 'L', 69, 34, 'L', 60, 30, 'L', 55, 36, 'L', 47, 29, 'L', 41, 36, 'L', 35, 30, 'L', 29, 37, 'L', 29, 45, 'Z'))]
    if i == 3: return (curls([(27, 37), (30, 25), (40, 18), (52, 16), (63, 18), (71, 26), (74, 38)], 9.4) + curls([(37, 27), (50, 25), (63, 28)], 8)
                       + [S('hair-l16', 2.2, P('M', x-3.5, y, 'Q', x, y-4.5, x+3.5, y)) for x, y in [(36, 17), (55, 15), (68, 25), (29, 31)]])
    if i == 4: return [F('hair', P('M', 24, 46, 'C', 20, 21, 35, 13, 52, 14, 'C', 70, 13, 80, 24, 76, 46, 'L', 71, 45, 'C', 71, 36, 68, 31, 62, 29,
                                   'C', 52, 32, 40, 30, 36, 27, 'C', 31, 31, 29, 37, 29, 45, 'Z'))]
    if i in (5, 7): return [F('hair', P('M', 23, 52, 'C', 17, 25, 31, 13, 51, 13, 'C', 72, 13, 83, 27, 77, 52, 'C', 72, 46, 69, 38, 67, 29,
                                        'C', 56, 39, 38, 42, 28, 38, 'C', 27, 43, 26, 49, 23, 52, 'Z')), S('hair-l16', 2.6, P('M', 34, 23, 'C', 41, 17, 52, 16, 59, 19))]
    if i == 6: return [F('hair', P('M', 25, 46, 'C', 20, 24, 33, 16, 50, 16, 'C', 67, 16, 80, 24, 75, 46, 'C', 70, 35, 60, 29, 50, 31, 'C', 40, 29, 30, 35, 25, 46, 'Z'))]
    if i == 8: return [F('hair', P('M', 25, 46, 'C', 18, 20, 36, 13, 52, 14, 'C', 70, 13, 82, 25, 75, 46, 'C', 73, 37, 70, 33, 66, 30, 'C', 54, 30, 44, 34, 29, 40, 'C', 27, 42, 26, 44, 25, 46, 'Z')),
                       F('#FFC933', ell(72.5, 25, 4.6, 6))]
    if i == 9: return [F('hair', P('M', 25, 44, 'C', 22, 18, 78, 18, 75, 44, 'C', 68, 29, 60, 30, 50, 30, 'C', 40, 30, 32, 29, 25, 44, 'Z'))]
    if i == 10: return [F('hair', P('M', 24, 49, 'C', 16, 22, 33, 9, 55, 11, 'C', 75, 10, 84, 27, 76, 49, 'L', 71, 46, 'C', 71, 39, 70, 34, 67, 31, 'C', 55, 34, 43, 31, 39, 24, 'C', 36, 30, 29, 35, 29, 46, 'Z')),
                        S('hair-l30', 2.6, P('M', 46, 18, 'C', 54, 22, 63, 22, 70, 20))]
    if i == 11: return [F('hair', P('M', 24, 48, 'C', 19, 21, 33, 13, 50, 13, 'C', 67, 13, 81, 21, 76, 48, 'C', 71, 34, 61, 28, 50, 27, 'C', 39, 28, 29, 34, 24, 48, 'Z')),
                        S('hair-l16', 1.8, P('M', 50, 14, 'L', 50, 27))]
    if i == 12:
        rx, ry, cx, cy = 20, 23.5, 50, 50.5
        ax, ay = rx * K, ry * K
        outer = P('M', 19, 52, 'C', 19, 27, 32, 13, 50, 13, 'C', 68, 13, 81, 27, 81, 52, 'C', 81, 74, 68, 84, 50, 84, 'C', 32, 84, 19, 74, 19, 52, 'Z')
        hole = P('M', cx-rx, cy, 'C', cx-rx, cy+ay, cx-ax, cy+ry, cx, cy+ry, 'C', cx+ax, cy+ry, cx+rx, cy+ay, cx+rx, cy,
                 'C', cx+rx, cy-ay, cx+ax, cy-ry, cx, cy-ry, 'C', cx-ax, cy-ry, cx-rx, cy-ay, cx-rx, cy, 'Z')
        return [F('hat', outer + ' ' + hole), S('hat-d20', 2.6, ell(cx, cy, rx + 0.6, ry + 0.6)), S('hat-l30', 2.6, P('M', 30, 28, 'C', 36, 19, 49, 16, 59, 19))]
    if i == 13: return cap_top() + [F('hat', P('M', 24, 35, 'C', 23, 7, 77, 7, 76, 35, 'Z')), S('hat-d22', 1.6, P('M', 50, 15, 'C', 40, 19, 37, 27, 37, 33)),
                                    S('hat-d22', 1.6, P('M', 50, 15, 'C', 60, 19, 63, 27, 63, 33)), F('hat-d30', ell(50, 14.5, 3, 2.2)),
                                    F('hat-d30', P('M', 23, 32, 'C', 40, 28, 68, 28, 84, 33, 'C', 90, 35, 88, 40, 81, 39.5, 'C', 62, 36, 40, 36, 24, 39, 'C', 21, 39, 20, 33, 23, 32, 'Z'))]
    if i == 14: return [F('hat', P('M', 24, 41, 'C', 17, 12, 37, 3, 50, 4, 'C', 65, 3, 83, 12, 76, 41, 'C', 68, 31, 58, 27, 50, 27, 'C', 42, 27, 32, 31, 24, 41, 'Z')),
                        S('hat-d22', 2.2, P('M', 27, 31, 'C', 34, 19, 47, 11, 61, 9)), S('hat-d22', 2.2, P('M', 36, 30, 'C', 46, 21, 60, 17, 73, 21)),
                        F('hat-d30', P('M', 50, 27, 'L', 45, 19, 'L', 55, 19, 'Z'))]
    if i == 15: return cap_top() + [F('hat', P('M', 24, 33, 'C', 22, 4, 78, 4, 76, 33, 'Z')), F('hat-d22', box(22.5, 27, 77.5, 39, 5.5))] + \
                       [S('hat-l16', 1.6, P('M', x, 30, 'L', x, 36)) for x in (31, 40.5, 50, 59.5, 69)] + [F('hat-l30', ell(50, 8, 6))]
    wavy = P('M', 23, 52, 'C', 17, 25, 31, 12, 51, 12, 'C', 72, 12, 83, 27, 77, 52, 'C', 70, 46, 72, 38, 65, 30, 'C', 60, 39, 49, 33, 45, 27, 'C', 41, 36, 34, 41, 28, 38, 'C', 29, 44, 27, 49, 23, 52, 'Z')
    if i == 16: return [F('hair', wavy), S('hair-l16', 2.6, P('M', 33, 23, 'C', 40, 17, 48, 21, 56, 17))]
    if i == 17: return [F('hair', P('M', 24, 50, 'C', 18, 24, 32, 12, 52, 12, 'C', 74, 12, 82, 28, 76, 48, 'L', 71, 44, 'C', 71, 36, 68, 30, 62, 27, 'C', 56, 38, 42, 43, 30, 41, 'C', 31, 45, 28, 49, 24, 50, 'Z')),
                        S('hair-l16', 2.4, P('M', 40, 33, 'C', 47, 32, 54, 28, 58, 23))]
    if i == 18: return [F('hair', P('M', 24, 47, 'C', 20, 22, 35, 15, 50, 15, 'C', 65, 15, 80, 22, 76, 47, 'C', 70, 33, 60, 27, 50, 27, 'C', 40, 27, 30, 33, 24, 47, 'Z')), S('hair-l16', 1.8, P('M', 50, 16, 'L', 50, 27))]
    if i == 19: return hair_front(0) + [F('hair', P('M', 40, 31, 'C', 36, 14, 42, 2, 56, 3, 'C', 66, 5, 66, 18, 60, 31, 'C', 54, 27, 46, 27, 40, 31, 'Z')), S('hair-l16', 2.4, P('M', 45, 20, 'Q', 47, 10, 55, 8))]
    if i == 20: return [F('skin-h38', P('M', 26, 42, 'C', 26, 24, 35, 19, 50, 19, 'C', 65, 19, 74, 24, 74, 42, 'C', 68, 31, 58, 29, 50, 29, 'C', 42, 29, 32, 31, 26, 42, 'Z')),
                        F('hair', P('M', 34, 24, 'C', 40, 16, 60, 16, 66, 24, 'C', 58, 29, 42, 29, 34, 24, 'Z'))]
    if i == 21: return (curls([(29, 32), (36, 23), (46, 19), (57, 19), (66, 24), (72, 33)], 9) + [S('hair-l16', 2.2, P('M', x-3.5, y, 'Q', x, y-4.5, x+3.5, y)) for x, y in [(38, 20), (55, 17), (68, 28)]])
    return []

def top(i):
    base = [F('top', P('M', 13, 104, 'C', 14, 84, 30, 75, 50, 75, 'C', 70, 75, 86, 84, 87, 104, 'Z'))]
    if i == 1: base = [F('top-d18', P('M', 24, 90, 'C', 20, 62, 80, 62, 76, 90, 'Z'))] + base
    return base

def collar(i):
    if i == 0: return [S('top-d22', 2.6, P('M', 39, 77.5, 'C', 42, 87, 58, 87, 61, 77.5))]
    if i == 1: return [S('top-d22', 3, P('M', 36, 77, 'C', 40, 90, 60, 90, 64, 77)), S('#FFFFFF', 1.8, P('M', 44, 87, 'L', 43, 97)), S('#FFFFFF', 1.8, P('M', 56, 87, 'L', 57, 97))]
    if i == 2: return [F('#FFFFFF', P('M', 40, 74, 'L', 50, 84, 'L', 41, 89, 'L', 34, 78, 'Z')), F('#FFFFFF', P('M', 60, 74, 'L', 50, 84, 'L', 59, 89, 'L', 66, 78, 'Z')),
                       F('top-d22', ell(50, 91, 1.8)), F('top-d22', ell(50, 97, 1.8))]
    return [F('skin-d18', P('M', 35, 75, 'L', 50, 96, 'L', 65, 75, 'Z')), S('#FFFFFF', 2.8, P('M', 35, 76, 'L', 50, 96, 'L', 65, 76))]

def neck(): return [F('skin-d18', box(41, 62, 59, 83, 8.5))]
def ears():
    out = []
    for x in (25, 75): out += [F('skin', ell(x, 49, 6, 7)), F('skin-d18', ell(x, 49, 2.6, 3.6))]
    return out
SHAPES = [(26, 21, 74, 73, 21, 23), (22.5, 24, 77.5, 74, 27.5, 27.5), (30, 17, 70, 79, 20, 30), (25, 21, 75, 74, 15, 11)]
def head(i):
    l, t, r, b, u, d = SHAPES[i]
    shade = P('M', r, 42, 'L', r, b-d, 'C', r, b-d*(1-K), r-d*(1-K), b, r-d, b, 'C', r-8, b-5, r-4.5, b-d+1, r-4.5, 42, 'Z')
    return [F('skin', box(l, t, r, b, u, d)), F('skin-d08', shade)]

def pattern(i):
    if i == 1:
        import math
        rays = []
        for k in range(12):
            a, w = math.radians(k*30), math.radians(7)
            rays.append(F('bg-l32', P('M', 50, 48, 'L', 50+75*math.cos(a-w), 48+75*math.sin(a-w), 'L', 50+75*math.cos(a+w), 48+75*math.sin(a+w), 'Z')))
        return rays
    if i == 2: return [F('bg-l45', ell(x + (7 if (y // 16) % 2 else 0), y, 3.4)) for y in range(8, 96, 16) for x in range(6, 100, 17)]
    if i == 3: return [F('bg-l45', ell(78, 22, 11)), F('bg-d22', P('M', -2, 74, 'C', 18, 56, 40, 60, 58, 76, 'L', 58, 102, 'L', -2, 102, 'Z')),
                       F('bg-d35', P('M', 30, 84, 'C', 55, 62, 82, 62, 102, 76, 'L', 102, 102, 'L', 30, 102, 'Z'))]
    if i == 4: return [F('bg-l22', ell(50, 50, 45)), F('bg', ell(50, 50, 39)), F('bg-l40', ell(50, 50, 33)), F('bg-l10', ell(50, 50, 27))]
    if i == 5:
        def star(x, y, r): return F('#FFFFFF', P('M', x, y-r, 'Q', x, y, x+r, y, 'Q', x, y, x, y+r, 'Q', x, y, x-r, y, 'Q', x, y, x, y-r, 'Z'))
        return [star(x, y, r) for x, y, r in [(15, 28, 6), (85, 22, 7.5), (88, 58, 4.5), (11, 60, 4), (27, 11, 3.5), (72, 8, 3)]]
    return []

def beard(i):
    moustache = F('hair', P('M', 50, 58.5, 'C', 56, 56.5, 62, 60, 62, 63, 'C', 57, 61, 54, 62, 50, 61.5, 'C', 46, 62, 43, 61, 38, 63, 'C', 38, 60, 44, 56.5, 50, 58.5, 'Z'))
    full = P('M', 26, 46, 'C', 27, 58, 33, 57, 40, 58, 'C', 45, 54, 55, 54, 60, 58, 'C', 67, 57, 73, 58, 74, 46, 'C', 77, 68, 68, 82, 50, 82, 'C', 32, 82, 23, 68, 26, 46, 'Z')
    if i == 1: return [F('hair', full), F('skin', box(40, 60, 60, 70, 5))], [moustache]
    if i == 2: return [], [moustache]
    if i == 3: return [F('skin-h24', full), F('skin', box(39, 57, 61, 71, 7))], []
    if i == 4: return [F('hair', P('M', 39, 66, 'C', 42, 70, 58, 70, 61, 66, 'C', 62, 77, 56, 81, 50, 81, 'C', 44, 81, 38, 77, 39, 66, 'Z'))], [moustache]
    return [], []

def glasses(i):
    if i == 0: return []
    g = '#232838'
    arms = [S(g, 2.4, P('M', 49, 46, 'Q', 50, 44.5, 51, 46)), S(g, 2.4, P('M', 31, 46, 'L', 27, 45)), S(g, 2.4, P('M', 69, 46, 'L', 73, 45))]
    if i == 1: return [S(g, 2.4, ell(cx, 48, 9.2)) for cx in (40, 60)] + arms
    if i == 2: return [S(g, 2.4, box(cx-9, 39.5, cx+9, 56.5, 6)) for cx in (40, 60)] + arms
    lens = []
    for cx in (40, 60):
        lens += [F(g, box(cx-9.5, 40, cx+9.5, 55, 3, 8)), S('#8FA3C8', 1.8, P('M', cx-5.5, 47, 'L', cx-1.5, 43))]
    return lens + arms

def extra(i):
    """(drawn under the hair, drawn over everything)"""
    if i == 1: return [], [F('#FFC933', ell(23.5, 58, 3.6)), F('#FFF3B0', ell(22.4, 56.9, 1.2)), F('#FFC933', ell(76.5, 58, 3.6)), F('#FFF3B0', ell(75.4, 56.9, 1.2))]
    if i == 2: return [], [S('#FFC933', 2.8, ell(23, 63, 6.2)), S('#FFC933', 2.8, ell(77, 63, 6.2))]
    if i == 3:
        cup = '#FF7A1A'
        return [], [S('#232838', 5, P('M', 21, 46, 'C', 18, 1, 82, 1, 79, 46)), F(cup, box(15, 39, 27, 62, 6)), F(cup, box(73, 39, 85, 62, 6)),
                    F('#FFB47A', box(18, 43, 21.5, 52, 1.7)), F('#FFB47A', box(76, 43, 79.5, 52, 1.7))]
    if i == 4: return [], [F('skin-d40', ell(x, y, 1.6)) for x, y in [(30, 56), (34.5, 58.5), (38.5, 55.5), (44, 52.5), (56, 52.5), (61.5, 55.5), (65.5, 58.5), (70, 56)]]
    if i == 5:
        bow = '#FF4F7B'
        return [], [F(bow, P('M', 68, 22, 'C', 58, 12, 56, 32, 68, 25, 'Z')), F(bow, P('M', 68, 22, 'C', 80, 12, 82, 33, 68, 25, 'Z')), F('#D92E5C', ell(68, 23.5, 3.4))]
    if i == 6:
        petals = [(22.5+5*dx, 30+5*dy) for dx, dy in [(0, -1), (0.95, -0.31), (0.59, 0.81), (-0.59, 0.81), (-0.95, -0.31)]]
        return [], [F('#FFFFFF', ell(x, y, 3.8)) for x, y in petals] + [F('#FFC933', ell(22.5, 30, 3))]
    return [], []

def brows(i, covered=False):
    y = 42 if covered else 37.5
    if i == 1: return [S('brow', 3.4, P('M', 34.5, y-2, 'L', 45.5, y+0.6)), S('brow', 3.4, P('M', 54.5, y+0.6, 'L', 65.5, y-2))]
    if i == 2: return [S('brow', 6, P('M', 35, y+0.6, 'Q', 40, y-2.4, 45, y-0.4)), S('brow', 6, P('M', 55, y-0.4, 'Q', 60, y-2.4, 65, y+0.6))]
    if i == 3: return [S('brow', 3.2, P('M', 35, y+0.5, 'Q', 40, y-1, 45, y+0.5)), S('brow', 3.2, P('M', 55, y-2, 'Q', 60, y-6.5, 65, y-2.5))]
    return [S('brow', 2.8, P('M', 34.5, y+1.5, 'Q', 40, y-5, 45.5, y+0.5)), S('brow', 2.8, P('M', 54.5, y+0.5, 'Q', 60, y-5, 65.5, y+1.5))]
def nose(): return [F('skin-d18', P('M', 47, 54.5, 'C', 47, 52.5, 53, 52.5, 53, 54.5, 'C', 53, 58.5, 47, 58.5, 47, 54.5, 'Z')), F('skin-l30', ell(48.6, 54.2, 1))]
def blush(): return [F('skin-p30', ell(33, 58, 4.4, 2.8)), F('skin-p30', ell(67, 58, 4.4, 2.8))]

def mouth(i):
    if i == 0: return [F(LIP, P('M', 42, 61.5, 'Q', 50, 64, 58, 61.5, 'C', 57, 71, 43, 71, 42, 61.5, 'Z')),
                       F('#FF8087', P('M', 45, 67.2, 'Q', 50, 64.6, 55, 67.2, 'Q', 50, 70.6, 45, 67.2, 'Z'))]
    if i == 1: return [F(LIP, P('M', 39, 60, 'L', 61, 60, 'C', 61, 75, 39, 75, 39, 60, 'Z')), F('#FFFFFF', box(41.5, 60, 58.5, 63.2, 1.5)),
                       F('#FF8087', P('M', 43.5, 69, 'Q', 50, 64.5, 56.5, 69, 'Q', 50, 74, 43.5, 69, 'Z'))]
    if i == 2: return [S(LIP, 3.2, P('M', 43.5, 65, 'L', 56.5, 65))]
    if i == 4: return [F(LIP, ell(50, 65.5, 4.6, 5.4)), F('#FF8087', ell(50, 68.3, 2.9, 1.9))]
    if i == 5: return [S(LIP, 2.8, P('M', 43, 65, 'C', 48, 67.5, 55, 66.5, 58.5, 62))]
    return [F('#FF8087', P('M', 49, 65, 'C', 49, 73, 59, 73, 58, 64, 'Z')), S('#D9535F', 1, P('M', 53.5, 66, 'L', 53.7, 69.5)), S(LIP, 2.8, P('M', 42, 62, 'Q', 50, 69, 59, 63))]

# ---- the sixteen ready-made faces, in the order saved choices use ----
# skin, hair, hair colour, hat colour, eyes, eye colour, mouth, beard, glasses, extra, top, top colour
ORDER = ['skin', 'hair', 'hairColor', 'hat', 'eyes', 'eyeColor', 'mouth', 'beard', 'glasses', 'extra', 'top', 'topColor', 'shape', 'brows', 'pattern']
def face(skin, hair, hc, top_color, hat=0, eyes=0, eye=0, mouth_=0, beard_=0, glass=0, extra_=0, top_=0):
    return [skin, hair, hc, hat, eyes, eye, mouth_, beard_, glass, extra_, top_, top_color, 0, 0, 0]
PRESETS = [
    ('Short hair', face(1, 1, 2, 0), 3), ('Spiky hair', face(2, 2, 0, 1), 0), ('Curly hair', face(6, 3, 1, 2), 2),
    ('Beard and glasses', face(3, 4, 3, 3, beard_=1, glass=2), 4), ('Long hair', face(0, 5, 3, 4, eyes=1, extra_=1), 6),
    ('Hair bun', face(4, 6, 1, 5, eyes=1, extra_=1), 3), ('Bob and glasses', face(0, 7, 4, 0, glass=2), 4),
    ('Headscarf', face(2, 12, 0, 6, hat=6, eyes=1), 6), ('Cap', face(4, 13, 0, 0, hat=0), 7), ('Turban', face(3, 14, 1, 8, hat=7, beard_=1), 3),
    ('Headphones', face(1, 1, 3, 8, extra_=3, top_=1), 1), ('Ponytail', face(2, 8, 3, 1, eyes=1, extra_=1), 7),
    ('Afro', face(6, 9, 1, 7, mouth_=1), 3), ('Side part and glasses', face(0, 10, 6, 4, glass=2, top_=2), 0),
    ('Braids', face(4, 11, 1, 9, eyes=1), 4), ('Shaved head and beard', face(5, 0, 1, 1, beard_=1, top_=3), 6),
]

def parts(p):
    v = dict(zip(ORDER, p))
    h, b = v['hair'], v['beard']
    low_beard, tash = beard(b)
    ex_under, ex_over = extra(v['extra'])
    under = pattern(v['pattern']) + hair_back(h) + top(v['top']) + neck()
    if h != 12: under += collar(v['top']) + ears()
    under += head(v['shape']) + ex_under + low_beard + hair_front(h) + brows(v['brows'], h in (13, 15)) + nose() + tash
    if not tash: under += blush()
    return under, mouth(v['mouth']), glasses(v['glasses']) + ex_over

def mix(c, to, k):
    a = [int(c[i:i+2], 16) for i in (1, 3, 5)]; b = [int(to[i:i+2], 16) for i in (1, 3, 5)]
    return '#%02X%02X%02X' % tuple(int(x + (y - x) * k + 0.5) for x, y in zip(a, b))

def colour(name, v):
    if name.startswith('#'): return name
    skin, hair = SKINS[v['skin']], HAIRS[v['hairColor']]
    if name == 'brow': return INK if v['hair'] in (0, 12) else mix(hair, '#3A1408', 0.25)
    base, _, change = name.partition('-')
    if base == 'bg': return mix(BACKGROUNDS[v['bg']][1], '#3A1408' if change[:1] == 'd' else '#FFFFFF', int(change[1:] or 0) / 100)
    c = {'skin': skin, 'hair': hair, 'hat': CLOTHS[v['hat']], 'top': CLOTHS[v['topColor']]}[base]
    if not change: return c
    target = {'d': '#3A1408', 'l': '#FFFFFF', 'h': hair, 'p': '#FF4F6D'}[change[0]]
    return mix(c, target, int(change[1:]) / 100)

def eyes(v):
    """Matches AvatarView.eye()."""
    out = []
    ink = EYE_COLORS[v['eyeColor']]
    for x in (40, 60):
        side = -1 if x < 50 else 1
        if v['eyes'] == 2:
            out += [F(ink, ell(x, 48, 5, 6)), F('#FFFFFF', ell(x + 1.8, 45.8, 1.8))]
            continue
        out += [F('#FFFFFF', ell(x, 47.5, 6, 7)), F(ink, ell(x - 0.6 * side, 48.2, 4.1, 4.9)), F('#FFFFFF', ell(x + 1.9, 46.2, 1.6))]
        if v['eyes'] == 1: out += [S(INK, 2.6, P('M', x + 3.5 * side, 42, 'L', x + 7 * side, 38.5)), S(INK, 2.6, P('M', x + 5.5 * side, 45, 'L', x + 10 * side, 42.5)), S(INK, 2.6, P('M', x + 6 * side, 48.5, 'L', x + 10.5 * side, 48))]
        if v['eyes'] == 3: out += [F('skin', P('M', x-6.6, 47, 'C', x-6.6, 37, x+6.6, 37, x+6.6, 47, 'Z')), S(INK, 2.2, P('M', x-6.2, 47, 'L', x+6.2, 47))]
    return out

HERE = os.path.dirname(os.path.abspath(__file__))
def spec(shapes): return ', '.join('"%s%s|%s"' % (c, '' if not w else '@' + f(w), d) for c, w, d in shapes)
def one(shapes): return 'listOf(%s)' % spec(shapes) if shapes else 'emptyList()'
def table(name, rows): return '    val %s: List<List<String>> = listOf(\n%s\n    )' % (name, ''.join('        %s,\n' % one(r) for r in rows).rstrip('\n'))
def names(name, items): return '    val %s = listOf(%s)' % (name, ', '.join('"%s"' % n for n in items))
def ints(name, colours): return '    val %s = intArrayOf(%s)' % (name, ', '.join('0xFF%s.toInt()' % c[1:] for c in colours))

def write_kotlin():
    out = ['// Made by tools/avatars.py. Edit the art there, not here.', 'package app.sunslate.planner', '',
           '/** Flat shapes on a 100 by 100 board: "colour[@stroke]|path". */', 'internal object AvatarArt {',
           ints('backgrounds', [c for _, c in BACKGROUNDS]), ints('skins', SKINS), ints('hairs', HAIRS), ints('cloths', CLOTHS), ints('eyeColors', EYE_COLORS),
           names('backgroundNames', [n for n, _ in BACKGROUNDS]), names('hairNames', HAIR_NAMES), names('eyeNames', EYE_NAMES), names('mouthNames', MOUTH_NAMES),
           names('beardNames', BEARD_NAMES), names('glassesNames', GLASSES_NAMES), names('extraNames', EXTRA_NAMES), names('topNames', TOP_NAMES),
           names('shapeNames', SHAPE_NAMES), names('browNames', BROW_NAMES), names('patternNames', PATTERN_NAMES),
           names('presetNames', [n for n, _, _ in PRESETS]),
           '    val presets = listOf(\n%s\n    )' % '\n'.join('        intArrayOf(%s),' % ', '.join(map(str, p)) for _, p, _ in PRESETS),
           table('hairBack', [hair_back(i) for i in range(len(HAIR_NAMES))]), table('hairFront', [hair_front(i) for i in range(len(HAIR_NAMES))]),
           table('tops', [top(i) for i in range(len(TOP_NAMES))]), table('collars', [collar(i) for i in range(len(TOP_NAMES))]),
           table('beardsUnder', [beard(i)[0] for i in range(len(BEARD_NAMES))]), table('moustaches', [beard(i)[1] for i in range(len(BEARD_NAMES))]),
           table('glasses', [glasses(i) for i in range(len(GLASSES_NAMES))]),
           table('extrasUnder', [extra(i)[0] for i in range(len(EXTRA_NAMES))]), table('extrasOver', [extra(i)[1] for i in range(len(EXTRA_NAMES))]),
           table('mouths', [mouth(i) for i in range(len(MOUTH_NAMES))]),
           '    val neck = %s' % one(neck()), '    val ears = %s' % one(ears()), table('heads', [head(i) for i in range(len(SHAPE_NAMES))]), table('patterns', [pattern(i) for i in range(len(PATTERN_NAMES))]), '    val blush = %s' % one(blush()),
           table('brows', [brows(i) for i in range(len(BROW_NAMES))]), table('browsLow', [brows(i, True) for i in range(len(BROW_NAMES))]),
           '    val nose = %s' % one(nose()), '}']
    open(os.path.join(HERE, '../app/src/main/java/app/sunslate/planner/AvatarArt.kt'), 'w').write('\n'.join(out) + '\n')

_clip = [0]
def portrait(p, bg, happy=False):
    v = dict(zip(ORDER, p))
    v['bg'] = [c for _, c in BACKGROUNDS].index(bg)
    under, m, over = parts(p)
    low = v['beard'] in (1, 4)
    if happy: m = mouth(1)
    e = [S(INK, 3, P('M', x-5, 49, 'Q', x, 42, x+5, 49)) for x in (40, 60)] if happy else eyes(v)
    def draw(shapes):
        return ''.join('<path d="%s" %s/>' % (d, 'fill="%s"' % colour(c, v) if not w else
                       'fill="none" stroke="%s" stroke-width="%s" stroke-linecap="round" stroke-linejoin="round"' % (colour(c, v), f(w))) for c, w, d in shapes)
    _clip[0] += 1
    return ('<clipPath id="c%d"><circle cx="50" cy="50" r="50"/></clipPath><g clip-path="url(#c%d)"><rect width="100" height="100" fill="%s"/>' % (_clip[0], _clip[0], bg)
            + draw(under + e) + '<g transform="translate(0,%d)">' % (2 if low else 0) + draw(m) + '</g>' + draw(over) + '</g>')

def sheet(path, faces, cols=4):
    """faces: (parts, background index) pairs."""
    rows = (len(faces) + cols - 1) // cols
    cells = ''.join('<g transform="translate(%d,%d) scale(2.4)">%s</g>' % (20 + (i % cols) * 260, 20 + (i // cols) * 260, portrait(p, BACKGROUNDS[b][1])) for i, (p, b) in enumerate(faces))
    w, h = 20 + cols * 260, 20 + rows * 260
    open(path, 'w').write('<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d"><rect width="100%%" height="100%%" fill="#FFF8F0"/>%s</svg>' % (w, h, cells))

if __name__ == '__main__':
    write_kotlin()
    if len(sys.argv) > 1: sheet(sys.argv[1], [(p, b) for _, p, b in PRESETS])
