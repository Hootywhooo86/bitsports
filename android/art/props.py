"""The things round the rink: the goal light, the trophy, the ice resurfacer, puck, cap, star, jersey and net."""
from player import *
from model import BAYER

def lamp(k, n=8):
    """The goal light, its mirror turned to frame k of n."""
    m = Model(); a = 2 * np.pi * k / n
    def dome(y, q):
        th = np.arctan2(q[..., 2], q[..., 0]); d = np.abs((th - a + np.pi) % (2 * np.pi) - np.pi); o = np.full(y.shape, M['red'])
        o[(d < 0.62) & (y > 5) & (y < 33)] = M['lamp']; o[(np.abs(d - .62) < .10) & (y > 5) & (y < 33)] = M['gold']; o[np.abs(((th * 9 / np.pi) % 1) - .5) > .46] = np.where(o[np.abs(((th * 9 / np.pi) % 1) - .5) > .46] == M['red'], M['red'], M['gold']); return o
    m.lathe((0, 14, 0), [(0, 21), (18, 20.5), (28, 18), (35, 13), (39, 7), (41, .5)], dome)
    m.lathe((0, 8, 0), [(0, 27), (4, 27), (5, 24), (7, 23)], 'silver'); m.lathe((0, 0, 0), [(0, 30), (7, 30), (8, 28)], lambda y, q: np.where(np.abs(y - 4) < 1, M['steel'], M['black']))
    for i in range(6): t = i * np.pi / 3 + .3; m.ell((27.5 * np.cos(t), 9, 27.5 * np.sin(t)), (1.8, 1.4, 1.8), 'gold')
    return m

def trophy():
    """A tall silver championship cup, our own drawing: fluted bowl, ringed neck, banded barrel."""
    m = Model()
    def sil(y, q):
        o = np.full(y.shape, M['silver']); 
        for a, b in ((6, 7), (15, 16), (24, 25), (33, 34), (42, 43), (52, 53)): o[(y > a) & (y < b)] = M['black']
        for a in (10.5, 19.5, 28.5, 37.5, 47): 
            th = np.arctan2(q[..., 2], q[..., 0]); o[(np.abs(y - a) < 1.6) & ((th * 14 + a) % 1 < .62)] = M['steel']
        o[y < 3] = M['black']; return o
    m.lathe((0, 0, 0), [(0, 25), (3, 25), (3.5, 23), (24, 22.5), (25, 21), (42, 20.5), (43, 17), (52, 16), (54, 11), (58, 7.5), (62, 6), (66, 7), (70, 13), (74, 18.5), (80, 22), (85, 23.5), (87, 24.5), (88.5, 24)], sil)
    return m

def machine(wheel=0):
    """The ice resurfacer, driving right, with a driver in the seat."""
    m = Model(); I = np.eye(3, dtype=np.float32)
    def body(q, p):
        o = np.full(q.shape[:-1], M['a']); y = p[..., 1]; o[(y > 20) & (y < 23.5)] = M['white']; o[(y > 14) & (y < 16)] = M['b']; o[y < 10] = M['black']; return o
    m.box((2, 19, 0), (40, 11, 17), body, I, 3.0); m.box((22, 33, 0), (19, 10, 15.5), lambda q, p: np.where(np.abs(q[..., 1]) > .72, M['a'], np.where(np.abs(q[..., 0]) < .80, M['white'], M['a'])), rot('z', -7), 2.5)
    m.box((40.5, 25, 0), (2.5, 5, 13), 'steel', I, 1)
    for z in (-10, 10): m.ell((43, 24, z), (2.0, 2.6, 2.6), 'lamp')
    m.box((-22, 34, 0), (9, 6, 12), 'black', I, 2); m.box((-31, 41, 0), (2.5, 9, 11), 'black', rot('z', 8), 2)
    m.cone((-8, 30, 0), (-4, 42, 0), 1.1, 1.1, 'steel'); m.ell((-3.6, 42.5, 0), (1.2, 5, 5), 'black', rot('z', -30))
    m.ell((-21, 49, 0), (7.5, 10, 9), 'b'); m.cone((-20, 54, 7), (-5, 44, 4), 3.2, 2.6, 'b'); m.cone((-20, 54, -7), (-5, 44, -4), 3.2, 2.6, 'b')
    m.ell((-19, 64, 0), (5.6, 6.6, 5.4), 'skin'); m.ell((-20, 67.5, 0), (6.6, 4.4, 6.2), 'b'); m.ell((-14, 66.8, 0), (5, 1.1, 5), 'b')
    m.box((-44, 10, 0), (8, 6, 19), lambda q, p: np.where(q[..., 1] < -.5, M['ice'], np.where(np.abs(q[..., 1]) < .2, M['kick'], M['steel'])), I, 1.5)
    for x in (-20, 24):
        for z in (-15, 15):
            def tyre(q, p, a=wheel * np.pi / 6):
                r = np.hypot(q[..., 0], q[..., 1]); th = np.arctan2(q[..., 1], q[..., 0]) + a; o = np.full(r.shape, M['black']); o[r < .55] = M['steel']; o[(r < .48) & (((th * 5 / (2 * np.pi)) % 1) < .35)] = M['black']; return o
            m.ell((x, 9.5, z), (9.5, 9.5, 4.5), tyre)
    return m

def puck(rx, ry, rz=0):
    m = Model(); R = rot('z', rz) @ rot('y', ry) @ rot('x', rx)
    m.lathe((0, 0, 0), [(-5, 17), (-4.4, 18), (4.4, 18), (5, 17)], lambda y, q: np.where(np.abs(y) > 4.9, np.where(np.abs(np.hypot(q[..., 0], q[..., 2]) - 11) < 1.3, M['b'], M['black']), np.where(np.abs(((np.arctan2(q[..., 2], q[..., 0]) * 9) + y * .5) % 1 - .5) < .2, M['pants'], M['black'])), R); return m

def cap(rx, ry, rz):
    m = Model(); R = rot('z', rz) @ rot('y', ry) @ rot('x', rx)
    m.ell((0, 0, 0), (12, 10, 12), lambda q, p: np.where(q[..., 1] < -.12, M['none'] + M['black'], np.where((np.abs(q[..., 2]) < .07) | (np.abs(q[..., 0]) < .07) | (q[..., 1] > .93), M['b'], M['a'])), R)
    m.ell(R @ V(12, -1.5, 0), (9, 1.6, 9.5), 'b', R); return m

def star(ry):
    m = Model(); R = rot('y', ry)
    def fn(p):
        q = p @ R; x, y, z = q[..., 0], q[..., 1], q[..., 2]; th = np.arctan2(x, y); r = np.hypot(x, y); a = np.abs((th + np.pi / 5) % (2 * np.pi / 5) - np.pi / 5)
        edge = 18 * 0.42 * np.cos(np.pi / 5) / np.maximum(np.cos(np.pi / 5 - a), .1); tip = 18.0
        x2, y2 = r * np.sin(a), r * np.cos(a); ax, ay = 0, tip; bx, by = tip * .45 * np.sin(np.pi / 5), tip * .45 * np.cos(np.pi / 5)
        nx, ny = (ay - by), (bx - ax); L = np.hypot(nx, ny); d = ((x2 - ax) * nx + (y2 - ay) * ny) / L; return np.maximum(d * .8, (np.abs(z) - 5 + r * .24) * .8)
    m.add(fn, lambda p: np.full(p.shape[:-1], M['gold']), (V(0, 0, 0), 20)); return m

def jersey():
    m = Model(); I = np.eye(3, dtype=np.float32)
    def bod(q, p):
        y = p[..., 1]; o = np.full(y.shape, M['a']); o[(y > -17) & (y < -14.6)] = M['white']; o[(y > -14.6) & (y < -8.5)] = M['b']; o[(y > -8.5) & (y < -6)] = M['white']; o[y > 12.5] = M['b']
        o[(np.hypot(p[..., 0], (p[..., 1] - 21)) < 7.5)] = M['white']; o[(np.hypot(p[..., 0], (p[..., 1] - 22)) < 5.5)] = M['black']
        r = np.hypot(p[..., 0], p[..., 1] - 4); o[r < 6.4] = M['white']; o[r < 4.6] = M['b']; return o
    m.box((0, 0, 0), (13.5, 20, 5.5), bod, I, 4, 'j', 3)
    for s in (1, -1): m.cone((s * 11, 14, 0), (s * 25, -8, 0), 7.2, 6.2, bands('a', (0, .22, 'b'), (.60, .68, 'white'), (.68, .88, 'b'), (.88, .96, 'white')), 'j', 3)
    return m

def sweater(crest=True):
    """The jersey for small sizes: sleeves hanging, wide stripes, more of the main colour."""
    m = Model(); I = np.eye(3, dtype=np.float32)
    def bod(q, p):
        y = p[..., 1]; o = np.full(y.shape, M['a']); o[(y > -17.5) & (y < -14.5)] = M['white']; o[(y > -14.5) & (y < -8)] = M['b']; o[(y > -8) & (y < -5)] = M['white']
        o[y > 15] = M['b']; o[np.hypot(p[..., 0], p[..., 1] - 22) < 7] = M['white']; o[np.hypot(p[..., 0], p[..., 1] - 23) < 4.6] = M['black']
        if crest: r = np.hypot(p[..., 0], p[..., 1] - 5); o[r < 6] = M['white']; o[r < 3.4] = M['b']
        return o
    m.box((0, 0, 0), (13.5, 21, 5.5), bod, I, 4, 'j', 3)
    for s in (1, -1): m.cone((s * 11, 14, 0), (s * 20, -11, 0), 7.4, 6.2, bands('a', (.52, .60, 'white'), (.60, .80, 'b'), (.80, .88, 'white')), 'j', 3)
    return m

def goblet():
    """A two-handled cup, for the tab bar."""
    m = Model(); m.lathe((0, 0, 0), [(0, 15), (5, 15), (6, 9), (9, 5), (15, 4), (18, 8), (21, 14), (26, 16.5), (42, 17.2), (43, 16)], 'gold', None)
    for s in (1, -1):
        P = [(16, 38), (25, 37), (26, 29), (20, 23), (12, 21)]
        for (a, b), (c, d) in zip(P, P[1:]): m.cone((s * a, b, 0), (s * c, d, 0), 2.3, 2.3, 'gold')
    return m

def gear():
    m = Model(); I = np.eye(3, dtype=np.float32)
    m.lathe((0, 0, 0), [(-4, 15), (4, 15)], 'steel', rot('x', 90))
    for i in range(8): a = i * np.pi / 4 + .2; m.box((16 * np.cos(a), 16 * np.sin(a), 0), (4.6, 3.6, 4), 'steel', rot('z', np.degrees(a)), 1)
    m.lathe((0, 0, 3), [(-3, 7.5), (3, 7.5)], 'a', rot('x', 90)); return m

def house():
    """Home: a pitched roof, two lit windows and a door."""
    m = Model(); I = np.eye(3, dtype=np.float32)
    m.box((0, -9, 0), (14.5, 10, 8), lambda q, p: np.where((np.abs(p[..., 0]) < 3.6) & (p[..., 1] < -6), M['black'], np.where((np.abs(np.abs(p[..., 0]) - 9) < 2.8) & (np.abs(p[..., 1] + 7) < 3.2), M['lamp'], M['white'])), I, 1)
    def roof(p): x, y, z = np.abs(p[..., 0]), p[..., 1], np.abs(p[..., 2]); return np.maximum(np.maximum((x * .68 + y - 17) * .8, z - 11), np.maximum(-y, -(x * .68 + y - 9) * .8))
    m.add(roof, lambda p: np.full(p.shape[:-1], M['a']), (V(0, 6, 0), 30)); return m

def ticket():
    m = Model()
    def f(q, p):
        x, y = q[..., 0] * 20, q[..., 1] * 11; o = np.full(x.shape, M['a']); o[np.abs(x - 9) < 1] = M['white']; o[(x < 6) & (np.abs(y - 3.5) < 1.6) & (x > -16)] = M['white']; o[(x < 2) & (np.abs(y + 3.5) < 1.6) & (x > -16)] = M['white']; return o
    m.box((0, 0, 0), (20, 11, 2.5), f, rot('z', 16), 1.5); return m

def net(w, h, deep):
    """A goal, face on: red posts, white twine, the back of the net sloping in."""
    from arena import I
    p = np.zeros((h, w), np.uint8); t = max(2, w // 22); s = 4 if w > 50 else 3
    for y in range(t, h - 1):
        for x in range(t, w - t):
            back = y > deep and deep * .5 < x < w - deep * .5; k = 5 if y < deep else 3 + 2 * (y - deep) / (h - deep)
            if (x + y) % s == 0 or (x - y) % s == 0: p[y, x] = I('net', k + (1 if back else 0))
    for k in range(t):
        l = (6, 4, 3, 2)[min(3, k)]; p[k, :] = I('red', l); p[:, k] = I('red', l); p[:, w - 1 - k] = I('red', max(1, l - 1))
    p[h - 1, :] = I('net', 6); p[0, 0] = p[0, w - 1] = 0; return p

_F = '/usr/share/fonts/opentype/inter/Inter-ExtraBold.otf'
def title(text, w, h, deep=3, slant=.20, squeeze=.86):
    """Big arena lettering: slanted, bevelled, lit from above, standing on a block of the second colour."""
    from PIL import Image, ImageDraw, ImageFont
    from arena import I
    S = 8; f = ImageFont.truetype(_F, 60 * S); b = f.getbbox(text); im = Image.new('L', (b[2] - b[0] + 400, b[3] - b[1] + 40), 0)
    ImageDraw.Draw(im).text((20 - b[0], 20 - b[1]), text, 255, font=f); im = im.transform((im.width, im.height), Image.AFFINE, (1, slant, -slant * im.height, 0, 1, 0)); im = im.crop(im.getbbox())
    H_ = h - 2 - deep; W_ = min(w - 2 - deep, int(im.width / im.height * H_ * squeeze)); a = np.asarray(im.resize((W_, H_), Image.BOX)) > 120
    A = np.zeros((h, w), bool); x0 = (w - W_ - deep) // 2; A[1:1 + H_, x0:x0 + W_] = a; o = np.zeros((h, w), np.uint8)
    def sh(m, dx, dy): r = np.zeros_like(m); r[max(0, dy):h + min(0, dy), max(0, dx):w + min(0, dx)] = m[max(0, -dy):h - max(0, dy), max(0, -dx):w - max(0, dx)]; return r
    ext = np.zeros_like(A)
    for k in range(deep, 0, -1): e = sh(A, k, k); o[e] = I('b', 3 if k < deep else 1); ext |= e
    full = A | ext; grow = full | sh(full, 1, 0) | sh(full, -1, 0) | sh(full, 0, 1) | sh(full, 0, -1) | sh(full, 1, 1) | sh(full, -1, -1); o[grow & ~full] = I('line', 0)
    for y in range(h):
        t = (y - 1) / H_; l = 6.4 - 3.0 * (t / .52) if t < .52 else 2.6 + 2.6 * (t - .52) / .48
        for x in np.nonzero(A[y])[0]: o[y, x] = I('a', np.floor(l + BAYER[y % 4, x % 4] * .8 + .5))
    top = A & ~sh(A, 0, 1); left = A & ~sh(A, 1, 0); o[left] = I('white', 5); o[top] = I('white', 7); o[A & ~sh(A, 0, -1) & ~top] = I('a', 1); return o
