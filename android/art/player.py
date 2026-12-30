"""The hockey figures: a skater and a goalie, posed by where their hands and feet are."""
from model import *

def bands(base, *stripes):
    """A material rule along a limb: base, with (from, to, material) stripes."""
    def f(t, p):
        m = np.full(t.shape, M[base])
        for a, b, c in stripes: m[(t >= a) & (t < b)] = M[c]
        return m
    return f

def frame(lean, turn, roll=0):
    """Body axes for a figure leaning forward (toward +x) and turned round its spine: forward, up, side."""
    R = rot('z', -lean) @ rot('x', roll) @ rot('y', -turn)
    return R @ V(1, 0, 0), R @ V(0, 1, 0), R @ V(0, 0, 1), R

def head(m, at, F, U, S_, R, goalie=False):
    def shell(q, p):
        x, y = q[..., 0], q[..., 1]; o = np.full(x.shape, M['helmet'])
        o[(x > 0.30) & (y < 0.10)] = M['skin']
        o[(x > 0.22) & (y < 0.22) & (y > -0.36)] = M['glass']
        o[(np.abs(q[..., 2]) > 0.80) & (y < 0.15) & (y > -0.5)] = M['black']   # ear guard
        return o
    if not goalie:
        m.ell(at, (8.6, 9.0, 7.6), shell, R)
        m.ell(at + U * 3.4 - F * 0.6, (9.6, 6.9, 8.3), lambda q, p: np.where((np.abs(q[..., 2]) < 0.16), M['white'], M['helmet']), R)
        m.ell(at + F * 8.2 - U * 2.4, (1.9, 1.7, 1.5), 'skin', R)                 # nose
        m.ell(at + F * 4.6 - U * 7.0, (3.8, 3.0, 4.2), 'skin', R)                 # jaw
    else:
        def mask(q, p):
            x, y, z = q[..., 0], q[..., 1], q[..., 2]; o = np.full(x.shape, M['helmet'])
            cage = (x > 0.45) & (y < 0.30) & (y > -0.55) & (np.abs(z) < 0.72)
            o[cage] = M['black']
            bars = cage & ((np.abs((y * 3.3 + .1) % 1 - 0.5) < 0.17) | (np.abs((z * 1.7) % 1 - 0.5) < 0.10)); o[bars] = M['steel']
            o[(y > 0.42) & (np.abs(z) < 0.3)] = M['b']; o[(x < 0.3) & (y < 0.0) & (np.abs(z) > 0.6)] = M['white']
            return o
        m.ell(at, (10.0, 10.6, 8.8), mask, R)

def skate(m, ankle, toe, up=V(0, 1, 0)):
    """A skate under the ankle, pointing along toe."""
    f = norm(np.asarray(toe, np.float32)); s = norm(np.cross(f, up)); u = np.cross(s, f); R = np.stack([f, u, s], 1).astype(np.float32)
    a = np.asarray(ankle, np.float32)
    m.cone(a + u * 3, a - u * 3.6, 5.0, 4.6, 'black', 'sk%d' % id(R), 2.5)
    m.cone(a - u * 3.2 - f * 2, a - u * 4.2 + f * 7.5, 4.3, 3.2, bands('black', (0.55, 0.72, 'white')), 'sk%d' % id(R), 2.5)
    m.box(a - u * 8.2 + f * 2, (7.6, 1.5, 1.0), 'white', R, 0.5)
    m.box(a - u * 10.4 + f * 2.4, (10.2, 1.0, 0.8), 'steel', R, 0.4)

def stick(m, butt, blade, face, long=9.5):
    """A shaft from butt to the heel, and the blade running from there along face."""
    b, h = np.asarray(butt, np.float32), np.asarray(blade, np.float32); f = norm(np.asarray(face, np.float32))
    m.cone(b, h, 1.25, 1.25, bands('stick', (0, 0.07, 'white'), (0.52, 0.62, 'b'), (0.94, 1.01, 'black')))
    m.cone(h, h + f * long * 0.55, 1.9, 2.3, 'black'); m.cone(h + f * long * 0.55, h + f * long + V(0, 1.0, 0), 2.3, 1.6, 'black')

def skater(pelvis, lean, turn, feet, toes, hands, blade=None, face=(1, 0, 0), look=0, twist=0, knees=None, elbows=None, roll=0, butt=9, nod=0, top=0, bare=False):
    """
    feet: ankle positions (near side, far side); hands: (top hand, bottom hand); blade: the stick's heel.
    The near side is +z (toward us). toes: directions. elbows/knees: which way they bend.
    """
    m = Model(); P = V(*pelvis); F, U, Z, R = frame(lean, turn, roll); Fc, Uc, Zc, Rc = frame(lean, turn + twist, roll)
    C = P + U * 25
    hem = lambda q, p: (lambda h: np.select([(h > -8.5) & (h < -6.6), (h >= -6.6) & (h < -2.4), (h >= -2.4) & (h < -0.6)], [M['white'], M['b'], M['white']], M['a']))((p - P) @ U)
    def chest(q, p):
        h = (p - C) @ Uc; o = np.full(h.shape, M['a']); o[h > 9.5] = M['white']; o[h > 11.2] = M['b']
        d = p - (C + Fc * 13 - Uc * 1.0); y, z = d @ Uc, d @ Zc; r = (y / 7.0) ** 2 + (z / 6.6) ** 2     # a plain round crest
        fr = (d @ Fc) > -9
        o[(r < 1) & fr] = M['white']; o[(r < 0.62) & fr] = M['b']; o[(np.abs(y - z * 0.5) < 1.3) & (r < 0.62) & fr] = M['white']
        return o
    m.ell(C - U * 1, (12.2, 17.0, 16.2), chest, Rc, 'torso', 6); m.ell(P + U * 9, (12.4, 15.0, 14.0), hem, R, 'torso', 6); m.ell(P + U * 0.5, (12.6, 9.0, 14.0), hem, R, 'torso', 6)
    m.cone(C + Uc * 11, C + Uc * 17, 6.0, 5.0, 'black')
    H = C + Uc * 22.5 + Fc * 5.5; Fh, Uh, Zh, Rh = frame(lean * 0.25 + nod, turn + twist + look, roll * 0.4); head(m, H, Fh, Uh, Zh, Rh)
    for i, sgn in enumerate((1, -1)):
        hip = P + Z * 7.2 * sgn - U * 4; an = V(*feet[i]); kn = ik(hip, an, 24, 25, V(*(knees[i] if knees else (1, 0.35, 0.25 * sgn))))
        m.cone(hip, kn, 10.6, 8.0, bands('pants', (0.30, 0.42, 'b')), 'leg%d' % i, 3)
        m.cone(kn, an + (kn - an) * 0.12, 7.2, 5.6, bands('a', (0.0, 0.16, 'pants'), (0.40, 0.48, 'white'), (0.48, 0.70, 'b'), (0.70, 0.78, 'white')))
        skate(m, an, toes[i])
        sh = C + Uc * 8.5 + Zc * 14.5 * sgn; ha = V(*hands[i]); el = ik(sh, ha, 18, 17, V(*(elbows[i] if elbows else (-0.4, -0.9, 0.6 * sgn))))
        m.ell(sh, (8.6, 8.0, 8.2), 'b', Rc, 'arm%d' % i, 4)
        m.cone(sh, el, 7.8, 6.6, bands('a', (0, 0.28, 'b'), (0.28, 0.40, 'white')), 'arm%d' % i, 4)
        m.cone(el, ha, 6.6, 5.0, bands('a', (0.18, 0.27, 'white'), (0.27, 0.52, 'b'), (0.52, 0.61, 'white')), 'arm%d' % i, 4)
        d = norm(ha - el); m.cone(ha - d * 3.5, ha + d * 1.5, 6.2, 5.4, bands('a' if bare else 'glove', (0, 0.35, 'b'))); m.ell(ha + d * 3.0, (4.4, 4.6, 4.4) if bare else (4.8, 5.0, 4.8), 'skin' if bare else 'glove')
    if blade is not None:
        h = V(*hands[top]); b = V(*blade); u = norm(h - b); stick(m, h + u * butt, b, face)
    return m


def goalie(pelvis, lean, turn, feet, shins, glove, blocker, blade=None, face=(1, 0, 0), look=0, twist=0, roll=0, nod=0, padface=None, open_glove=(0, 0, 1)):
    """
    A goalie. feet: ankle positions (right, left); shins: where each knee is; glove/blocker: hands (left, right).
    padface: the way each pad's front points (defaults to the way the body faces).
    """
    def frame(lean, turn, roll=0):  # a goalie faces us, so he leans the way he faces and rolls across the net
        R = rot('z', roll) @ rot('y', -turn) @ rot('z', -lean); return R @ V(1, 0, 0), R @ V(0, 1, 0), R @ V(0, 0, 1), R
    m = Model(); P = V(*pelvis); F, U, Z, R = frame(lean, turn, roll); Fc, Uc, Zc, Rc = frame(lean, turn + twist, roll); C = P + U * 26
    def chest(q, p):
        h = (p - C) @ Uc; o = np.full(h.shape, M['a']); o[h > 10] = M['white']; o[h > 12] = M['b']; h2 = (p - P) @ U
        o[(h2 > -8) & (h2 < -5.5)] = M['white']; o[(h2 >= -5.5) & (h2 < -0.5)] = M['b']; o[(h2 >= -0.5) & (h2 < 1.5)] = M['white']
        d = p - (C + Fc * 14); r = (d @ Uc / 7.5) ** 2 + (d @ Zc / 7.0) ** 2; fr = d @ Fc > -9; o[(r < 1) & fr] = M['white']; o[(r < .62) & fr] = M['b']; return o
    m.ell(C, (14.0, 18.0, 19.5), chest, Rc, 'torso', 6); m.ell(P + U * 8, (14.5, 16.0, 17.5), chest, R, 'torso', 6)
    H = C + Uc * 24 + Fc * 5; Fh, Uh, Zh, Rh = frame(lean * 0.3 + nod, turn + twist + look, roll * 0.4); head(m, H, Fh, Uh, Zh, Rh, True)
    m.ell(H - Uh * 10 + Fh * 5, (3, 5, 6), 'glass', Rh)   # throat guard
    for i, sgn in enumerate((1, -1)):
        hip = P + Z * 8.5 * sgn - U * 4; an, kn = V(*feet[i]), V(*shins[i])
        m.cone(hip, kn, 12, 9.5, bands('pants', (0.30, 0.44, 'b')), 'leg%d' % i, 3)
        d = norm(kn - an); f = V(*(padface[i] if padface else F)); f = norm(f - d * (f @ d)); s = np.cross(d, f); RR = np.stack([s, d, f], 1).astype(np.float32)
        def pad(q, p):
            x, y, z = q[..., 0], q[..., 1], q[..., 2]; o = np.full(x.shape, M['pad']); o[np.abs(x) > 0.80] = M['b']
            o[(np.abs(y - 0.34) < 0.05) | (np.abs(y + 0.02) < 0.035) | (np.abs(y + 0.40) < 0.05)] = M['b']; o[(y > 0.48) & (y < 0.68) & (np.abs(x) < 0.8)] = M['a']
            o[(np.abs(y + 0.62) < 0.10) & (np.abs(x) < 0.8)] = M['a']; o[z < -0.35] = M['black']; return o
        L = np.linalg.norm(kn - an); mid = (an + kn) / 2 + d * 3 + f * 5.5
        m.box(mid, (9.8, L / 2 + 12.5, 5.2), pad, RR, 3.2)
        skate(m, an - d * 1.0, f if abs(d[1]) > 0.5 else norm(f * 0.5 - d))
        sh = C + Uc * 9 + Zc * 17 * sgn; ha = V(*(blocker if i == 0 else glove)); el = ik(sh, ha, 19, 18, V(-0.3, -0.8, 0) + Zc * 0.8 * sgn)
        m.ell(sh, (10, 9, 9.5), 'b', Rc, 'arm%d' % i, 4); m.cone(sh, el, 9.2, 8.2, bands('a', (0, .28, 'b'), (.28, .4, 'white')), 'arm%d' % i, 4)
        m.cone(el, ha, 8.2, 6.8, bands('a', (.2, .3, 'white'), (.3, .55, 'b'), (.55, .65, 'white')), 'arm%d' % i, 4)
        d2 = norm(ha - el)
        if i == 0:
            f2 = norm(F - d2 * (F @ d2)); R2 = np.stack([np.cross(d2, f2), d2, f2], 1).astype(np.float32)
            m.box(ha + f2 * 5 - d2 * 2, (8.0, 12.5, 2.8), lambda q, p: np.where((np.abs(q[..., 0]) > .74) | (np.abs(q[..., 1]) > .82), M['b'], np.where(np.abs(q[..., 1] - .1) < .14, M['a'], M['pad'])), R2, 1.6)
            m.ell(ha + d2 * 3, (5.5, 5.5, 5.5), 'glove')
        else:
            f2 = norm(V(*open_glove)); s2 = norm(np.cross(d2, f2) + V(1e-3, 0, 0)); u2 = np.cross(f2, s2); R2 = np.stack([s2, u2, f2], 1).astype(np.float32); c2 = ha + d2 * 7
            def web(q, p):
                x, y, z = q[..., 0], q[..., 1], q[..., 2]; r = np.hypot(x, y); o = np.full(x.shape, M['pad']); o[r > .82] = M['b']
                o[(r < .60) & (z > 0)] = M['black']; o[(r < .60) & (z > 0) & ((np.abs((x * 3.2) % 1 - .5) < .14) | (np.abs((y * 3.2) % 1 - .5) < .14))] = M['b']; return o
            m.ell(c2, (11.5, 12.5, 5.5), web, R2); m.cone(ha - d2 * 3, ha + d2 * 2, 8, 8, bands('pad', (0, .4, 'b')))
    if blade is not None:
        h = V(*blocker) + F * 3; b = V(*blade); u = norm(h - b); mid = b + u * 26
        m.cone(h + u * 20, mid, 1.4, 1.4, 'stick'); m.box((mid + b) / 2, (3.1, 14, 1.3), lambda q, p: np.where(np.abs(q[..., 1] - .45) < .2, M['b'], M['stick']), np.stack([np.cross(u, F) / (np.linalg.norm(np.cross(u, F)) + 1e-6), u, norm(np.cross(np.cross(u, F), u))], 1).astype(np.float32), 0.8)
        f = norm(V(*face)); m.cone(b, b + f * 15, 2.9, 2.6, 'black')
    return m
