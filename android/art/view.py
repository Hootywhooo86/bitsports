"""Previews: paints indexed sprites with a team's colours, the same way Art.kt does."""
import colorsys, numpy as np
from PIL import Image

def ramp(c, dark=0.16, light=1.0):
    """Eight shades of c: shadows lean toward violet-blue, highlights toward warm white, and shade 7 is the cool rim light."""
    c = np.array(c, float); out = []
    sh = np.array([28, 22, 66.]); hi = np.array([255, 246, 220.]); lum = c @ [.3, .59, .11]
    for i, (k, s, h) in enumerate([(0.20, .34, 0), (0.36, .30, 0), (0.55, .20, 0), (0.76, .10, 0), (1.0, 0, 0), (1.06, 0, .17), (1.08, 0, .46)]):
        v = np.clip(c * k, 0, 255); v = v * (1 - s) + sh * s * (0.5 + lum / 300); v = v * (1 - h) + hi * h; out.append(np.clip(v, 0, 255))
    out.append(np.clip(c * 0.45 + np.array([140, 205, 255.]) * 0.62, 0, 255)); return np.array(out)

def palette(a=(252, 76, 2), b=(4, 30, 66), helmet=None):
    def lift(c):  # navy and black still need room for shading on a dark screen
        c = np.array(c, float); m = c.max(); return tuple(c * (96 / m)) if 20 < m < 96 else ((52, 54, 62) if m <= 20 else tuple(c))
    a, b = lift(a), lift(b); P = np.zeros((32 * 8, 3))
    P[8:16] = [[4, 4, 10], [12, 11, 22], [22, 20, 38]] + [[22, 20, 38]] * 5
    base = {2: a, 3: b, 4: (226, 230, 238), 5: (44, 46, 58), 6: helmet or (226, 230, 238), 7: (226, 164, 122), 8: (58, 60, 74), 9: (34, 34, 44), 10: (190, 204, 220),
            11: (196, 138, 74), 12: (222, 222, 214), 13: (96, 150, 190), 14: (226, 34, 50), 15: (240, 178, 48), 16: (176, 186, 204), 17: (170, 178, 190), 18: (178, 212, 236),
            19: a, 20: (206, 210, 222), 21: (62, 66, 92), 22: (206, 150, 114), 24: (255, 236, 170), 25: (226, 232, 240), 26: (240, 190, 40), 28: (40, 84, 190), 29: (206, 40, 56)}
    for k, c in base.items(): P[k * 8:k * 8 + 8] = ramp(c)
    P[23 * 8:24 * 8] = [[58, 70, 110], [84, 100, 146], [116, 134, 180], [150, 170, 208], [186, 204, 230], [214, 228, 244], [236, 244, 252], [255, 255, 255]]
    P[27 * 8:28 * 8] = [[70, 104, 150], [96, 134, 178], [122, 162, 202], [150, 188, 220], [176, 208, 234], [200, 225, 243], [224, 240, 250], [246, 252, 255]]
    P[30 * 8:31 * 8] = [[12, 13, 26], [20, 22, 42], [30, 34, 60], [42, 48, 80], [58, 66, 102], [78, 88, 126], [104, 116, 154], [140, 154, 190]]
    P[31 * 8:32 * 8] = [[6, 6, 14], [9, 10, 22], [13, 15, 32], [18, 21, 44], [25, 30, 58], [34, 41, 74], [46, 55, 94], [62, 74, 118]]
    return P

def paint(ix, pal=None, bg=(24, 28, 40)):
    P = palette() if pal is None else pal; o = P[ix]; o[ix == 0] = bg; return Image.fromarray(o.astype(np.uint8))

def sheet(ims, path, scale=4, pal=None, cols=4):
    ps = [paint(i, pal) if isinstance(i, np.ndarray) else i for i in ims]; w = max(p.width for p in ps) + 4; h = max(p.height for p in ps) + 4
    s = Image.new('RGB', (w * min(cols, len(ps)), h * ((len(ps) + cols - 1) // cols)), (60, 60, 90))
    for i, p in enumerate(ps): s.paste(p, (i % cols * w, i // cols * h))
    s.resize((s.width * scale, s.height * scale), Image.NEAREST).save(path)
