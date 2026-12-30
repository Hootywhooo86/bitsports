"""
GoalPix sprite renderer. Every hockey figure is an original 3D model built from soft shapes, posed
with a small skeleton, lit like an arena (a warm key light from the rafters, a cool rim light from
the ice and glass behind) and then crushed to pixel art: a few shades per material, light dither
between shades, and a dark outline. The output is material + shade per pixel, so the app paints any
team's colours on at run time. Units are roughly pixels in a 128-tall frame; y is up, x is right,
z comes toward the viewer.
"""
import numpy as np

# Materials. Keep in step with Art.kt.
M = dict(none=0, line=1, a=2, b=3, white=4, pants=5, helmet=6, skin=7, glove=8, black=9, steel=10,
         stick=11, pad=12, glass=13, red=14, gold=15, silver=16, net=17, ice=18,
         ca=19, cw=20, cd=21, cs=22, beam=23, lamp=24, board=25, kick=26, sheet=27, blue=28, rline=29, wall=30, sky=31)
LEVELS = 8

V = lambda *p: np.array(p, dtype=np.float32)
def norm(v): return v / (np.linalg.norm(v) + 1e-9)

def rot(ax, deg):
    a = np.radians(deg); c, s = np.cos(a), np.sin(a)
    return {'x': np.array([[1,0,0],[0,c,-s],[0,s,c]]), 'y': np.array([[c,0,s],[0,1,0],[-s,0,c]]),
            'z': np.array([[c,-s,0],[s,c,0],[0,0,1]])}[ax].astype(np.float32)

class Model:
    """A list of shapes: each has a distance function, a material rule and a blend group."""
    def __init__(s): s.parts = []
    def add(s, fn, mat, bound, group=None, k=0.0): s.parts.append((fn, mat, bound, group, k))

    def cone(s, a, b, ra, rb, mat, group=None, k=0.0):
        """A limb from a to b, radius ra to rb. mat: a name, or f(t, p) -> array of material ids (t 0..1 along)."""
        a, b = np.asarray(a, np.float32), np.asarray(b, np.float32); d = b - a; L2 = float(d @ d) + 1e-6
        def fn(p):
            q = p - a; t = np.clip((q @ d) / L2, 0, 1)
            return np.linalg.norm(q - t[..., None] * d, axis=-1) - (ra + (rb - ra) * t)
        def m(p):
            t = np.clip(((p - a) @ d) / L2, 0, 1)
            return mat(t, p) if callable(mat) else np.full(t.shape, M[mat])
        c = (a + b) / 2; s.add(fn, m, (c, np.sqrt(L2) / 2 + max(ra, rb)), group, k)

    def ell(s, c, r, mat, R=None, group=None, k=0.0):
        """An ellipsoid, turned by R."""
        c, r = np.asarray(c, np.float32), np.asarray(r, np.float32); R = np.eye(3, dtype=np.float32) if R is None else R
        def fn(p):
            q = (p - c) @ R; k0 = np.linalg.norm(q / r, axis=-1); k1 = np.linalg.norm(q / (r * r), axis=-1)
            return k0 * (k0 - 1) / (k1 + 1e-6)
        def m(p): 
            return mat((p - c) @ R / r, p) if callable(mat) else np.full(p.shape[:-1], M[mat])
        s.add(fn, m, (c, float(r.max())), group, k)

    def box(s, c, h, mat, R=None, round=0.6, group=None, k=0.0):
        c, h = np.asarray(c, np.float32), np.asarray(h, np.float32); R = np.eye(3, dtype=np.float32) if R is None else R
        def fn(p):
            q = np.abs((p - c) @ R) - h + round
            return np.linalg.norm(np.maximum(q, 0), axis=-1) + np.minimum(q.max(-1), 0) - round
        def m(p): return mat((p - c) @ R / h, p) if callable(mat) else np.full(p.shape[:-1], M[mat])
        s.add(fn, m, (c, float(np.linalg.norm(h))), group, k)

    def lathe(s, c, profile, mat, R=None):
        """A turned shape: profile is [(y, radius)...] bottom to top (the trophy, the goal light)."""
        c = np.asarray(c, np.float32); ys = np.array([p[0] for p in profile], np.float32); rs = np.array([p[1] for p in profile], np.float32)
        R = np.eye(3, dtype=np.float32) if R is None else R
        def fn(p):
            q = (p - c) @ R; r = np.hypot(q[..., 0], q[..., 2]); y = q[..., 1]
            d = (r - np.interp(y, ys, rs)) * 0.55
            return np.maximum(d, np.maximum(ys[0] - y, y - ys[-1]))
        def m(p):
            q = (p - c) @ R; return mat(q[..., 1], q) if callable(mat) else np.full(p.shape[:-1], M[mat])
        s.add(fn, m, (c + R @ V(0, (ys[0] + ys[-1]) / 2, 0), float(max(rs.max(), (ys[-1] - ys[0]) / 2) * 1.5)), None, 0.0)

    def dist(s, p, want=False):
        """Distance to everything at points p (N,3); with want, the nearest part as well."""
        n = len(p); best = np.full(n, 1e9, np.float32); who = np.zeros(n, np.int32); groups = {}
        for i, (fn, _, (bc, br), g, k) in enumerate(s.parts):
            far = np.linalg.norm(p - bc, axis=-1) - br
            d = far.astype(np.float32) + 0.5
            near = far < 6
            if near.any(): d[near] = fn(p[near])
            if g is None: 
                w = d < best; best = np.where(w, d, best); who[w] = i
            else:
                if g not in groups: groups[g] = [d.copy(), np.full(n, i), d.copy()]
                else:
                    G = groups[g]; w = d < G[2]; G[1][w] = i; G[2] = np.minimum(G[2], d)
                    h = np.clip(0.5 + 0.5 * (G[0] - d) / k, 0, 1); G[0] = G[0] * (1 - h) + d * h - k * h * (1 - h)
        for d, w_, _ in groups.values():
            w = d < best; best = np.where(w, d, best); who[w] = w_[w]
        return (best, who) if want else best

def ik(a, b, l1, l2, pole):
    """The middle joint of a two-bone limb from a to b, bending toward pole. Stretches if it must."""
    a, b = np.asarray(a, np.float32), np.asarray(b, np.float32); d = b - a; L = np.linalg.norm(d)
    if L >= (l1 + l2) * 0.995: return a + d * (l1 / (l1 + l2))
    x = (l1 * l1 - l2 * l2 + L * L) / (2 * L); h = np.sqrt(max(l1 * l1 - x * x, 0)); u = d / L
    p = np.asarray(pole, np.float32); p = p - u * (p @ u); return a + u * x + norm(p) * h

KEY = norm(V(-0.45, 0.85, 0.55)); RIM = norm(V(0.75, 0.25, -0.62)); FILL = norm(V(0.2, -0.6, 0.6))
BAYER = np.array([[0,8,2,10],[12,4,14,6],[3,11,1,9],[15,7,13,5]]) / 16 - 0.47
SHINY = {M['helmet']: 1.0, M['steel']: 1.3, M['silver']: 1.5, M['gold']: 1.4, M['glass']: 1.5, M['red']: 1.0, M['pad']: 0.35, M['glove']: 0.35, M['black']: 0.6, M['stick']: 0.4}

def render(model, w=128, h=128, center=(0, 56), zoom=1.0, yaw=0, pitch=8, ss=3, outline=True, folds=True, glow=None):
    """Pixels as uint8 material * 8 + shade; 0 is clear. zoom: output pixels per unit."""
    R = rot('y', yaw) @ rot('x', pitch)
    W, H = w * ss, h * ss
    xs = (np.arange(W) + 0.5) / ss - w / 2; ys = h / 2 - (np.arange(H) + 0.5) / ss
    X, Y = np.meshgrid(xs / zoom, ys / zoom)
    c = V(center[0], center[1], 0)
    o = np.stack([X, Y, np.full_like(X, 110)], -1).reshape(-1, 3).astype(np.float32) @ R.T + c
    dr = (R @ V(0, 0, -1)).astype(np.float32)
    t = np.zeros(len(o), np.float32); live = np.ones(len(o), bool); hit = np.zeros(len(o), bool)
    # Skip rays that miss every part's bounding ball.
    ok = np.zeros(len(o), bool)
    for _, _, (bc, br), _, _ in model.parts:
        q = bc - o; along = q @ dr; ok |= np.linalg.norm(q - along[:, None] * dr, axis=-1) < br + 1.5
    live &= ok
    for _ in range(70):
        idx = np.nonzero(live)[0]
        if not len(idx): break
        d = model.dist(o[idx] + t[idx, None] * dr); t[idx] += d * 0.92
        hit[idx[d < 0.06]] = True; live[idx[(d < 0.06) | (t[idx] > 230)]] = False
    idx = np.nonzero(hit)[0]; p = o[idx] + t[idx, None] * dr
    _, who = model.dist(p, True); mat = np.zeros(len(idx), np.int32)
    for i, (_, m, _, _, _) in enumerate(model.parts):
        w_ = who == i
        if w_.any(): mat[w_] = m(p[w_])
    e = 0.35; n = np.stack([model.dist(p + e * a) - model.dist(p - e * a) for a in np.eye(3, dtype=np.float32)], -1); n /= np.linalg.norm(n, axis=-1, keepdims=True) + 1e-6
    if folds:  # cloth creases on jersey, trim and pants
        cl = np.isin(mat, [M['a'], M['b'], M['white'], M['pants']])
        f = np.sin(p[:, 0] * 0.42 + p[:, 1] * 0.30 + 1.7 * np.sin(p[:, 1] * 0.16 + p[:, 2] * 0.1)) * 0.20
        n = n + (cl * f)[:, None] * np.array([0.8, 0.5, 0.2]); n /= np.linalg.norm(n, axis=-1, keepdims=True)
    # Lights turn with the camera so every angle is lit the same way.
    L, Q, F, view = R @ KEY, R @ RIM, R @ FILL, -dr
    # Soft self-shadow from the key, and darkening in the creases.
    sh = np.ones(len(p), np.float32); s_ = 1.2
    for _ in range(9):
        d = model.dist(p + n * 0.5 + L * s_); sh = np.minimum(sh, np.clip(0.5 + d / (0.16 * s_), 0, 1)); s_ += 3.4
    ao = np.clip(0.35 + 0.65 * model.dist(p + n * 4.0) / 4.0, 0, 1)
    dif = np.clip(n @ L, 0, 1) * (0.25 + 0.75 * sh)
    hv = norm(L + view); spec = np.clip(n @ hv, 0, 1) ** 34 * sh
    shiny = np.vectorize(lambda m: SHINY.get(m, 0.0))(mat) if len(mat) else mat
    lum = 0.13 + 0.80 * dif + 0.12 * np.clip(n @ F, 0, 1); lum = lum * (0.55 + 0.45 * ao) + spec * shiny * 0.8
    rim = (np.clip(n @ Q, 0, 1) ** 1.3) * (1 - np.clip(n @ view, 0, 1)) ** 1.1
    B_m = np.zeros(W * H, np.int32); B_l = np.zeros(W * H, np.float32); B_r = np.zeros(W * H, np.float32); B_z = np.full(W * H, 999, np.float32)
    B_m[idx] = mat; B_l[idx] = lum; B_r[idx] = rim; B_z[idx] = t[idx]
    def blocks(a): return a.reshape(h, ss, w, ss).transpose(0, 2, 1, 3).reshape(h, w, -1)
    bm, bl, br, bz = map(blocks, (B_m, B_l, B_r, B_z)); out = np.zeros((h, w), np.uint8); cover = (bm > 0).mean(-1)
    # Each pixel takes its commonest material (thin sticks and blades win early, or they'd vanish).
    best = np.zeros((h, w), np.int32); bc_ = np.zeros((h, w))
    for m in range(1, 32):
        cnt = (bm == m).mean(-1) * (2.4 if m in (M['stick'], M['steel'], M['net']) else 1.0); u = cnt > bc_; best[u] = m; bc_[u] = cnt[u]
    on = cover >= 0.42; on |= (bc_ > 0.55) & np.isin(best, [M['stick'], M['steel']])
    same = bm == best[..., None]; cn = same.sum(-1).clip(1)
    l = (bl * same).sum(-1) / cn; r = (br * same).sum(-1) / cn; z = np.where(same, bz, 0).sum(-1) / cn
    dith = np.tile(BAYER, (h // 4 + 1, w // 4 + 1))[:h, :w]
    lev = np.clip(np.floor(np.clip(l, 0, 1.08) * 6.2 + dith * 0.38), 0, 6).astype(np.int32)
    lev[(r > 0.22) & (best != M['glass'])] = 7  # the cool rim is its own shade
    out[on] = (best * LEVELS + lev)[on]
    if outline:  # dark line round the silhouette, and where one part passes in front of another
        solid = on; pad = np.pad(solid, 1); near = pad[:-2, 1:-1] | pad[2:, 1:-1] | pad[1:-1, :-2] | pad[1:-1, 2:]
        out[~solid & near] = M['line'] * LEVELS + 1
        zz = np.where(on, z, 0); inner = np.zeros_like(on)
        for dy, dx in ((0, 1), (1, 0), (0, -1), (-1, 0)):
            q = np.roll(zz, (dy, dx), (0, 1)); qo = np.roll(on, (dy, dx), (0, 1)); inner |= on & qo & (zz - q > 5.5)
        thin = np.isin(best, [M['stick'], M['steel']])
        mm = inner & ~thin; out[mm] = np.where(lev[mm] >= 2, best[mm] * LEVELS, M['line'] * LEVELS + 2)
    return out
