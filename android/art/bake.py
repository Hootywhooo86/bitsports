"""
Draws every sprite and packs them into app/src/main/resources/art/goalpix.art, which Art.kt reads.
Run: python3 bake.py (needs numpy; about a minute). Add a folder argument to also save previews.
"""
import gzip, os, struct, sys
from concurrent.futures import ProcessPoolExecutor
from props import *; from poses import *; import arena

def fig(p, w=128, h=112, c=(0, 53), z=.94, **k): return render((goalie if 'shins' in p else skater)(**p), w, h, c, z, **k)
def prop(m, *a, **k): return render(m, *a, folds=k.pop('folds', False), **k)
H = tween
def rays():
    """The five gold rays round the goal light in the GoalPix mark (48 x 42, like 'mark')."""
    o = np.zeros((42, 48), np.uint8); g = M['gold'] * 8
    for deg in (0, 45, 90, 135, 180):
        dx, dy = np.cos(np.radians(deg)), -np.sin(np.radians(deg)); near, far = (17, 24) if deg in (0, 180) else (16.5, 23.5)
        for y in range(42):
            for x in range(48):
                px, py = x + .5 - 24, y + .5 - 23.5; t = px * dx + py * dy; s = px * -dy + py * dx
                w = 2.5 if t > near + 1 and t < far - 1 else 1.5
                if near <= t <= far and abs(s) < w: up = (py if deg != 90 else px) - (t * dy if deg != 90 else t * dx); o[y, x] = g + (6 if up < -.9 else 4 if up < 1 else 3)
    return o
SLAPS = [SLAP[0], H(SLAP[0], SLAP[1], .5), SLAP[1], SLAP[2], H(SLAP[2], SLAP[3], .55), SLAP[3], SLAP[4], SLAP[5]]
JUMPS = [JUMP[0], H(JUMP[0], JUMP[1], .6), JUMP[1], JUMP[2], H(JUMP[2], JUMP[3], .5), JUMP[3]]
MINI = dict(w=60, h=48, c=(0, 53), z=.42)
JOBS = {
    'skate': [(fig, (stride(i / 8),), dict(yaw=26)) for i in range(8)],
    'slap': [(fig, (p,), dict(yaw=14)) for p in SLAPS],
    'slide': [(fig, (p,), dict(yaw=10)) for p in SLIDE],
    'jump': [(fig, (p,), dict(yaw=6, h=128, c=(0, 63), z=.86)) for p in JUMPS],
    'hit': [(fig, (p,), dict(yaw=14)) for p in (HIT[0], H(HIT[0], HIT[1], .5), HIT[1], HIT[2])],
    'fall': [(fig, (p,), dict(yaw=14)) for p in (FALL[0], H(FALL[0], FALL[1], .5), FALL[1], FALL[2])],
    'goalie': [(fig, (p,), {}) for p in G_IDLE],
    'fly': [(fig, (FLY,), {})],
    'save': [(fig, (p,), {}) for p in SAVE],
    'win': [(fig, (p,), dict(h=128, c=(0, 63), z=.86)) for p in WIN],
    'leave': [(fig, (leave(i / 4),), dict(yaw=24, w=96, h=80, z=.68)) for i in range(4)],
    'mskate': [(fig, (stride(i / 8),), dict(MINI, yaw=26)) for i in range(8)],
    'mgoalie': [(fig, (p,), MINI) for p in G_IDLE],
    'msave': [(fig, (p,), MINI) for p in SAVE],
    'mdraw': [(fig, (p,), dict(MINI, yaw=14)) for p in DRAW],
    'mjump': [(fig, (p,), dict(MINI, h=60, c=(0, 63), yaw=6)) for p in JUMPS],
    'mslap': [(fig, (p,), dict(MINI, yaw=14)) for p in SLAPS],
    'lamp': [(prop, (lamp(i), 72, 56, (0, 27), 1.0), dict(pitch=12)) for i in range(8)],
    'cup': [(prop, (trophy(), 72, 104, (0, 45), 1.0), dict(pitch=9))],
    'mcup': [(prop, (trophy(), 32, 40, (0, 45), .38), dict(pitch=9))],
    'zam': [(prop, (machine(i), 112, 80, (0, 34), .98), dict(yaw=26, pitch=12)) for i in range(4)],
    'mzam': [(prop, (machine(i), 56, 40, (0, 34), .48), dict(yaw=22, pitch=10)) for i in range(4)],
    'szam': [(prop, (machine(i), 32, 22, (0, 34), .27), dict(yaw=18, pitch=8)) for i in range(4)],
    'puck': [(prop, (puck(20 + 45 * np.sin(i * np.pi / 4), i * 11), 26, 26, (0, 0), .55), dict(pitch=0)) for i in range(8)],
    'puckfly': [(prop, (puck(35 + i * 12, i * 9), 48, 48, (0, 0), z), dict(pitch=0)) for i, z in enumerate((.12, .2, .32, .5, .8, 1.2))],
    'cap': [(prop, (cap(*a), 28, 24, (3, 0), .66), dict(pitch=12)) for a in ((0, 25, 0), (25, 200, 18), (-30, 120, -14), (170, 30, 10))],
    'star': [(prop, (star(a), 26, 26, (0, 0), .62), dict(pitch=0)) for a in (0, 25, 50, 80, -50, -25)],
    'sstar': [(prop, (star(a), 11, 11, (0, 0), .28), dict(pitch=0)) for a in (0, 25, 50, 80, -50, -25)],
    'mark': [(prop, (lamp(4), 48, 42, (0, 23), .47), dict(pitch=5))], 'rays': [(rays, (), {})],
    'jersey': [(prop, (jersey(), 40, 32, (0, 1), .60), dict(pitch=4, folds=True))],
    'mjersey': [(prop, (jersey(), 26, 20, (0, 1), .40), dict(pitch=4, folds=True))],
    's29': [(prop, (sweater(), 29, 25, (0, 2), .55), dict(pitch=2, folds=True))], 's37': [(prop, (sweater(), 37, 31, (0, 2), .71), dict(pitch=2, folds=True))], 's44': [(prop, (sweater(), 44, 37, (0, 2), .84), dict(pitch=2, folds=True))],
    's52': [(prop, (sweater(), 52, 44, (0, 2), .98), dict(pitch=2, folds=True))], 's20': [(prop, (sweater(False), 20, 17, (0, 1), .38), dict(pitch=2))],
    'bowl': [(arena.bowl, (i, False), {}) for i in range(4)], 'roar': [(arena.bowl, (i, True), {}) for i in range(3)],
    'rink': [(arena.rink, (i, False), {}) for i in range(4)], 'rinkroar': [(arena.rink, (i, True), {}) for i in range(3)],
}
TINY = dict(w=22, h=30, c=(4, 50), z=.26); TT = dict(GOAL='GOAL!', SAVE='SAVE!', HIT='HIT!', HAT='HAT TRICK!', PP='POWER PLAY!', EN='EMPTY NET!', OT='OVERTIME', SO='SHUTOUT!', FINAL='FINAL', WIN='WIN!', FIGHT='FIGHT!', CUP='CHAMPIONS!', G4='4 GOALS!', G5='5 GOALS!', G6='6 GOALS!')
JOBS.update({
    'mhit': [(fig, (p,), dict(MINI, yaw=14)) for p in (HIT[0], H(HIT[0], HIT[1], .5), HIT[1], HIT[2])],
    'mfall': [(fig, (p,), dict(MINI, yaw=14)) for p in (FALL[0], H(FALL[0], FALL[1], .5), FALL[1], FALL[2])],
    'mfight': [(fig, (p,), dict(MINI, yaw=16)) for p in FIGHT],
    'mleave': [(fig, (leave(i / 4),), dict(MINI, yaw=24)) for i in range(4)],
    'mwin': [(fig, (p,), dict(MINI, h=60, c=(0, 63))) for p in WIN],
    'tskate': [(fig, (stride(i / 4 + .1),), dict(TINY, yaw=26)) for i in range(4)], 'tgoalie': [(fig, (p,), dict(TINY, c=(0, 50))) for p in G_IDLE],
    'xgoalie': [(fig, (leave(i / 4),), dict(w=20, h=12, c=(0, 50), z=.115, yaw=24)) for i in range(4)], 'xsave': [(fig, (p,), dict(w=20, h=13, c=(4, 54), z=.115)) for p in (STAND, SAVE[2])],
    'xzam': [(prop, (machine(i), 24, 13, (0, 33), .175), dict(yaw=14, pitch=6)) for i in range(4)],
    'mlamp': [(prop, (lamp(i), 36, 28, (0, 20), .52), dict(pitch=12)) for i in range(8)],
    'net': [(net, (108, 66, 14), {})], 'mnet': [(net, (34, 27, 6), {})],
    'icHome': [(prop, (house(), 20, 20, (0, -1), .47), dict(pitch=10, yaw=0))], 'icSports': [(prop, (goblet(), 20, 20, (0, 22), .40), dict(pitch=6))], 'icFantasy': [(prop, (sweater(False), 20, 20, (0, 1), .385), dict(pitch=2))],
    'icLog': [(prop, (ticket(), 20, 20, (0, 0), .5), dict(pitch=0))], 'icSettings': [(prop, (gear(), 20, 20, (0, 0), .49), dict(pitch=0))],
})
for k, t in TT.items(): JOBS['T' + k] = [(title, (t, 126, 40 if len(t) < 7 else 30), {})]
for k in ('GOAL', 'SAVE', 'HIT', 'FIGHT', 'OT'): JOBS['t' + k] = [(title, (TT[k], 88, 27 if len(TT[k]) < 7 else 20, 2), {})]

def run(j):
    if j[0] is fig: pass
    return j[0](*j[1], **j[2])
def work(nk): n, k = nk; return run(JOBS[n][k])

if __name__ == '__main__':
    keys = [(n, k) for n in JOBS for k in range(len(JOBS[n]))]
    with ProcessPoolExecutor(4) as ex: res = dict(zip(keys, ex.map(work, keys, chunksize=2)))
    body = bytearray(struct.pack('>H', len(JOBS)))
    for n in JOBS:
        fr = np.stack([res[n, k] for k in range(len(JOBS[n]))]); any_ = fr.any(0); ys, xs = np.nonzero(any_); y0, y1, x0, x1 = ys.min(), ys.max() + 1, xs.min(), xs.max() + 1
        nb = n.encode(); H_, W_ = fr.shape[1:]
        # name, full frame size, where the trimmed picture sits in it, how many frames
        body += struct.pack('>B', len(nb)) + nb + struct.pack('>7H', W_, H_, x0, y0, x1 - x0, y1 - y0, len(fr)) + fr[:, y0:y1, x0:x1].tobytes()
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../app/src/main/resources/art'); os.makedirs(out, exist_ok=True)
    data = gzip.compress(bytes(body), 9, mtime=0); open(out + '/goalpix.art', 'wb').write(data); print(len(JOBS), 'sprites', len(keys), 'frames', len(data), 'bytes')
    if len(sys.argv) > 1:
        from view import sheet
        small = [n for n in JOBS if res[n, 0].shape[1] < 100]; sheet([res[n, k] for n in small for k in range(len(JOBS[n]))], sys.argv[1] + '/b_small.png', 2, cols=12)
        sheet([res[n, k] for n in ('net', 'TGOAL', 'THAT', 'TPP', 'TCUP', 'TFIGHT', 'bowl', 'roar') for k in range(min(4, len(JOBS[n])))], sys.argv[1] + '/b_big.png', 3, cols=5)
