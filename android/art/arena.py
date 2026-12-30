"""The building: rafters and lights, two decks of fans, glass, boards and ice, painted pixel by pixel."""
from model import M, LEVELS, BAYER
import numpy as np

def I(m, l): return M[m] * LEVELS + int(max(0, min(7, l)))
class Pic:
    def __init__(s, w, h): s.w, s.h = w, h; s.p = np.zeros((h, w), np.uint8)
    def put(s, x, y, v):
        if 0 <= x < s.w and 0 <= y < s.h: s.p[int(y), int(x)] = v
    def rect(s, x, y, w, h, v): s.p[max(0, y):max(0, y + h), max(0, x):max(0, x + w)] = v
    def shade(s, x, y, m, f):
        """Material m at a fractional shade, dithered."""
        s.put(x, y, I(m, np.floor(f + BAYER[y % 4, x % 4] + .5)))

def rafters(p, y0, y1, rng):
    for y in range(y0, y1):
        for x in range(p.w): p.shade(x, y, 'sky', 1.2 + 2.6 * (y - y0) / (y1 - y0) - abs(x - p.w / 2) / p.w * 2)
    for yb in (y0 + 3, y0 + 10):                       # two roof trusses with cross bracing
        if yb + 5 >= y1: break
        p.rect(0, yb, p.w, 1, I('wall', 4)); p.rect(0, yb + 5, p.w, 1, I('wall', 3))
        for x in range(p.w):
            k = x % 10; p.put(x, yb + 1 + (k if k < 5 else 9 - k), I('wall', 2))
    for cx in range(12, p.w, 26):                      # banks of lights
        p.rect(cx - 5, y0 + 9, 11, 4, I('wall', 1)); p.rect(cx - 4, y0 + 10, 9, 2, I('lamp', 6))
        for k in (-3, 0, 3): p.put(cx + k, y0 + 10, I('beam', 7)); p.put(cx + k, y0 + 11, I('beam', 7))

def fans(p, y0, y1, big, lum, rng, frame, cheer, wave=None):
    """Rows of people, back to front. big: how wide a fan is (3..6)."""
    p.rect(0, y0, p.w, y1 - y0, I('sky', 1)); row = 0; step = 5 if big <= 3 else (6 if big <= 4 else 8); y = y0
    while y < y1:
        d = (y - y0) / max(1, y1 - y0); x = -int(rng.integers(0, big)) + (row % 2) * (big // 2)
        while x < p.w + 2:
            r, r2, r3, r4 = rng.random(4)
            if r4 < .05: x += big + 1; continue
            shirt = 'ca' if r < .56 else 'cw' if r < .74 else 'cd'; sk = lum + d * 1.2 + (r2 - .5) * .9
            up = cheer and r3 < .62; hop = int(((frame + int(r2 * 4)) % 3 == 0) if cheer else ((frame + int(r2 * 5)) % 4 == 0 and r3 < .3)); yy = y - hop * (2 if cheer and big > 3 else 1)
            if big <= 3:
                p.rect(x, yy, 2, 2, I('cs', sk + 1)); p.put(x + 1, yy + 1, I('cs', sk - .6)); p.rect(x - 1, yy + 2, 3, 5, I(shirt, sk - .3)); p.put(x + 1, yy + 2, I(shirt, sk - 1)); p.rect(x + 1, yy + 3, 1, 3, I(shirt, sk - 1.6))
                if up: p.put(x - 1, yy, I('cs', sk)); p.put(x + 2, yy - 1, I('cs', sk - 1))
            else:
                hat = r2 < .34; hw = 3; hx = x + (big - 3) // 2
                p.rect(x, yy + 4, big, 7, I(shirt, sk)); p.rect(x + big - 1, yy + 4, 1, 7, I(shirt, sk - 2)); p.rect(x + big - 2, yy + 5, 1, 6, I(shirt, sk - 1)); p.put(x, yy + 4, I(shirt, sk - 1)); p.put(x + 1, yy + 4, I(shirt, sk + 1))
                p.rect(hx - 1, yy, hw + 2, 4, I('sky', 1)); p.rect(hx, yy, hw, 4, I('cs', sk + 1.4)); p.rect(hx + 2, yy + 1, 1, 3, I('cs', sk - 1.2)); p.rect(hx, yy, hw, 1 + (r3 < .5), I('ca' if hat else 'cd', sk - (.0 if hat else 1.5))); p.put(hx + 1, yy + 2, I('cs', max(0, sk - 1.5)))
                if shirt == 'ca': p.rect(x + 1, yy + 7, big - 2, 1, I('cw', sk - .6))
                if up:
                    for ax, l in ((x - 1, 0), (x + big, -1)): p.rect(ax, yy - 1, 1, 3, I('cs', sk + l)); p.rect(ax, yy + 2, 1, 3, I(shirt, sk + l))
                    if r < .12: p.rect(x - 1, yy - 4, big + 2, 3, I('cw', sk + 1)); p.rect(x, yy - 3, big, 1, I('ca', max(sk, 4)))      # a sign over the head
                elif cheer: 
                    if r3 > .85: p.rect(x + big, yy + 1, 2, 3, I('ca', sk + 1))
            x += big + (0 if rng.random() < .7 else 1)
        y += step; row += 1; lum += .22

def ribbon(p, y, h, frame):
    p.rect(0, y, p.w, h, I('wall', 1)); p.rect(0, y + 1, p.w, h - 2, I('a', 3))
    for x in range(p.w):
        if (x + frame * 4) % 16 < 5: p.rect(x, y + 1, 1, h - 2, I('b', 4))
        elif (x + frame * 4) % 16 in (6, 14): p.rect(x, y + 1, 1, h - 2, I('white', 5))
    p.rect(0, y, p.w, 1, I('wall', 5))

def boards(p, yg, yb, yi):
    """Glass from yg to yb, the dasher boards from there to the ice at yi."""
    for y in range(yg, yb):
        for x in range(p.w):
            if x % 32 == 0: p.put(x, y, I('wall', 6))
            elif (x + y * 1.0) % 32 in (6, 7, 12) and (x + y) % 2 == 0: p.put(x, y, I('beam', 3 if (x + y) % 32 < 10 else 2))
    p.rect(0, yg, p.w, 1, I('beam', 4)); p.rect(0, yb, p.w, 1, I('b', 5)); p.rect(0, yb + 1, p.w, 1, I('b', 3)); n = yi - yb
    for y in range(yb + 2, yi):
        for x in range(p.w): p.shade(x, y, 'board', 5.4 - 1.4 * (y - yb) / n)
    for k, x in enumerate(range(6, p.w, 40)):          # plain colour panels where the ads would be
        p.rect(x, yb + 3, 24, max(1, n - 6), I('a' if k % 2 == 0 else 'b', 4)); p.rect(x + 3, yb + 3 + (n - 6) // 2, 18, 1, I('white', 5))
    for x in range(0, p.w, 32): p.rect(x, yb + 2, 1, n - 2, I('board', 1))
    p.rect(0, yi - 2, p.w, 1, I('kick', 4)); p.rect(0, yi - 1, p.w, 1, I('kick', 2))

def ice(p, y0, yb=None, line=None, seed=3):
    rng = np.random.default_rng(seed); n = p.h - y0
    for y in range(y0, p.h):
        t = (y - y0) / n
        for x in range(p.w):
            v = 3.4 + 2.0 * t + .7 * np.sin(x * .05 + y * .4) - 1.2 * (abs(x - p.w / 2) / (p.w / 2)) ** 2
            v += 1.5 * max(0, 1 - abs(((x - 12) % 26) - (0 if (x - 12) % 26 < 13 else 26)) / (1.5 + t * 3)) * (1 - t * .55)    # the lights, reflected
            p.shade(x, y, 'sheet', v)
    if yb is not None:                                 # the boards, mirrored and broken up
        for k in range(min(n, y0 - yb)):
            for x in range(p.w):
                q = p.p[y0 - 1 - k, x]; f = k / (y0 - yb)
                if q // 8 in (M['a'], M['b'], M['kick']) and k < (y0 - yb) - 3 and k % 2 == 0 and BAYER[(k // 2) % 4, x % 4] + .5 > f * .9 and (x * 7 + k * 3) % 11 > 1: p.p[y0 + k, x] = (q // 8) * 8 + max(1, q % 8 - 1)
    if line:
        m, x0, slant, w = line
        for y in range(y0, p.h):
            t = (y - y0) / n; a = x0 + slant * t; ww = w * (.55 + .9 * t)
            for x in range(int(a), int(a + ww)): p.shade(x, y, m, 4.9 + .5 * np.sin(x * .3 + y * .7) + (1.2 if x - a < 1 else 0))
    for _ in range(int(p.w * n / 110)):                # skate cuts
        x, y, L = rng.integers(0, p.w), rng.integers(y0 + 2, p.h), rng.integers(3, 11); s = rng.choice([-.3, .2, .5])
        for i in range(L):
            yy = int(y + i * s * .5)
            if y0 < yy < p.h and 0 <= x + i < p.w and p.p[yy, x + i] // 8 == M['sheet']: p.p[yy, x + i] = I('sheet', 7 if rng.random() < .6 else 2)

def bowl(frame, cheer, w=128, h=112):
    p = Pic(w, h); rng = np.random.default_rng(11); rafters(p, 0, 20, rng); fans(p, 20, 41, 3, 1.3, rng, frame, cheer); p.rect(0, 41, w, 1, I('sky', 0)); ribbon(p, 42, 5, frame)
    p.rect(0, 47, w, 2, I('sky', 0)); fans(p, 48, 72, 5, 2.0, rng, frame, cheer); boards(p, 60, 72, 84); ice(p, 84, 72, ('blue', 84, 26, 9)); return p.p

def rink(frame, cheer, w=128, h=64):
    """The Home scene: lower bowl, boards and a wide sheet of ice."""
    p = Pic(w, h); rng = np.random.default_rng(5); fans(p, 0, 9, 3, 1.2, rng, frame, cheer); ribbon(p, 8, 4, frame); p.rect(0, 12, w, 1, I('sky', 0)); fans(p, 13, 29, 4, 1.9, rng, frame, cheer); boards(p, 20, 28, 37); ice(p, 37, 28, ('rline', 58, 1, 11)); return p.p

if __name__ == '__main__':
    import sys; from view import sheet
    sheet([bowl(0, False), bowl(1, True), rink(0, False), rink(1, True)], sys.argv[1], 5, cols=2)
