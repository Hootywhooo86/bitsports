"""Every pose, as keyframes: hands and feet in the 128-tall frame. mix() makes the in-betweens."""
from player import *

def mix(a, b, t):
    if a is None or b is None: return a if t < .5 else b
    if isinstance(a, (int, float)): return a + (b - a) * t
    return tuple(mix(x, y, t) for x, y in zip(a, b))
def tween(a, b, t): return {k: (mix(a[k], b[k], t) if k != 'top' else a[k]) for k in a}

def stride(ph, lean=36, turn=8):
    """The skating stride at phase ph (0..1): one leg drives back and out while the other glides under."""
    f, t = [], []
    for i, s in enumerate((1, -1)):
        q = 2 * np.pi * (ph + i * .5); x = 2 + 25 * np.cos(q); lift = max(0, -np.sin(q)) * 9; back = max(0, -np.cos(q))
        f.append((x, 11.5 + lift + back * 3, s * 8 + s * back * 5)); t.append((1, -0.42 * back, 0.30 * s * back))
    b = 1.6 * np.cos(4 * np.pi * ph); sw = np.sin(2 * np.pi * ph) * 5
    return dict(pelvis=(-2, 50 + b, 0), lean=lean, turn=turn, feet=tuple(f), toes=tuple(t), hands=((22 + sw * .4, 60 + b, 13), (36 + sw, 45 + b, 2)), blade=(57 + sw * .5, 3.5, 4), face=(1, 0, -.25), twist=sw * 1.4)

T2 = ((.8, 0, .5), (1, 0, .15))
SLAP = [
    dict(pelvis=(-6, 48, 0), lean=20, turn=48, feet=((-24, 11.5, 6), (20, 11.5, -4)), toes=T2, hands=((8, 52, 24), (4, 70, 18)), blade=(16, 4, 30), face=(1, 0, -.2), twist=-6, top=1),
    dict(pelvis=(-8, 50, 0), lean=8, turn=52, feet=((-22, 11.5, 6), (22, 13, -4)), toes=T2, hands=((-24, 82, 8), (-3, 80, 20)), blade=(-52, 88, -2), face=(-.1, 1, .2), twist=-34, look=26, top=1),
    dict(pelvis=(-9, 51, 0), lean=4, turn=52, feet=((-22, 11.5, 6), (24, 16, -4)), toes=T2, hands=((-28, 92, 4), (-6, 88, 18)), blade=(-50, 110, -8), face=(.4, 1, .2), twist=-44, look=34, top=1),
    dict(pelvis=(0, 46, 0), lean=30, turn=46, feet=((-26, 12, 6), (24, 11.5, -4)), toes=T2, hands=((4, 46, 28), (4, 64, 20)), blade=(8, 4, 34), face=(1, 0, -.2), twist=0, look=-6, top=1),
    dict(pelvis=(4, 46, 0), lean=30, turn=38, feet=((-30, 15, 6), (24, 11.5, -4)), toes=((.8, -.3, .4), (1, 0, .1)), hands=((26, 52, 24), (14, 66, 20)), blade=(50, 26, 26), face=(.8, .6, -.2), twist=14, look=-6, top=1),
    dict(pelvis=(6, 48, 0), lean=16, turn=30, feet=((-30, 20, 6), (22, 11.5, -4)), toes=((.8, -.5, .4), (1, 0, .1)), hands=((34, 82, 12), (18, 82, 18)), blade=(58, 104, 0), face=(-.2, 1, -.2), twist=22, look=-10, top=1),
]
SLIDE = [
    dict(pelvis=(-4, 32, 0), lean=-4, turn=34, feet=((-28, 9, 10), (30, 12, -6)), toes=((-.6, -.8, 0), (1, .35, 0)), hands=((-20, 84, 18), (28, 78, 2)), blade=(-56, 60, 26), face=(-1, .3, 0), look=-8, knees=((.7, -1, .2), (.4, 1, 0)), elbows=((-.8, -.5, .3), (.5, -1, 0)), nod=-8),
    dict(pelvis=(-4, 31, 0), lean=-14, turn=36, feet=((-28, 9, 10), (32, 13, -6)), toes=((-.6, -.8, 0), (1, .45, 0)), hands=((-22, 92, 18), (26, 92, 2)), blade=(-58, 78, 26), face=(-1, .3, 0), look=-8, knees=((.7, -1, .2), (.4, 1, 0)), elbows=((-.8, -.5, .3), (.6, -1, 0)), nod=-14),
    dict(pelvis=(-4, 31, 0), lean=-10, turn=36, feet=((-28, 9, 10), (32, 13, -6)), toes=((-.6, -.8, 0), (1, .45, 0)), hands=((-22, 88, 18), (16, 70, 14)), blade=(-58, 70, 26), face=(-1, .3, 0), look=-8, knees=((.7, -1, .2), (.4, 1, 0)), elbows=((-.8, -.5, .3), (.9, -.7, 0)), nod=-6),
]
JUMP = [
    dict(pelvis=(0, 43, 0), lean=18, turn=56, feet=((-14, 11.5, 8), (15, 11.5, 0)), toes=((.4, 0, .9), (.8, 0, .5)), hands=((-24, 58, 16), (24, 56, 14)), blade=(-52, 14, 30), face=(-1, 0, .2), look=0, nod=0),
    dict(pelvis=(0, 56, 0), lean=0, turn=58, feet=((-13, 17, 6), (13, 19, 0)), toes=((.3, -.5, .8), (.7, -.5, .5)), hands=((-26, 100, 12), (26, 98, 8)), blade=(-52, 120, 2), face=(-.6, .8, 0), look=0, nod=-10),
    dict(pelvis=(0, 60, 0), lean=-6, turn=58, feet=((-15, 25, 2), (17, 20, 0)), toes=((.3, -.7, .6), (.7, -.4, .5)), hands=((-24, 109, 12), (25, 109, 6)), blade=(-46, 130, 0), face=(-.5, .9, 0), look=0, nod=-18),
    dict(pelvis=(0, 51, 0), lean=4, turn=58, feet=((-13, 11.5, 8), (14, 11.5, 0)), toes=((.4, 0, .9), (.8, 0, .5)), hands=((-27, 98, 12), (22, 84, 14)), blade=(-54, 118, 2), face=(-.6, .8, 0), look=0, nod=-10),
]
HIT = [  # the hitter: loads up, drives through, holds
    dict(pelvis=(-12, 46, 0), lean=40, turn=6, feet=((-36, 14, 6), (4, 11.5, -8)), toes=((.9, -.4, .2), (1, 0, 0)), hands=((8, 58, 14), (14, 50, 4)), blade=(-34, 40, 26), face=(-1, 0, 0), twist=12, look=0),
    dict(pelvis=(-2, 48, 0), lean=44, turn=14, feet=((-34, 18, 6), (10, 11.5, -8)), toes=((.9, -.6, .2), (1, 0, 0)), hands=((22, 62, 12), (28, 66, 0)), blade=(-28, 56, 28), face=(-1, .1, 0), twist=26, look=0),
    dict(pelvis=(2, 50, 0), lean=34, turn=16, feet=((-30, 20, 6), (12, 11.5, -8)), toes=((.9, -.6, .2), (1, 0, 0)), hands=((26, 70, 12), (32, 78, 0)), blade=(-24, 66, 28), face=(-1, .1, 0), twist=30, look=0),
]
FALL = [  # the player on the wrong end of it
    dict(pelvis=(4, 48, 0), lean=20, turn=172, feet=((14, 12, -8), (-6, 12, 8)), toes=((-1, 0, 0), (-1, 0, 0)), hands=((-14, 58, -4), (-18, 50, 8)), blade=(-36, 4, 6), face=(-1, 0, 0)),
    dict(pelvis=(10, 46, 0), lean=-34, turn=172, feet=((-10, 22, -8), (-16, 34, 8)), toes=((-1, .6, 0), (-1, .8, 0)), hands=((-8, 84, -6), (8, 90, 14)), blade=(-44, 100, 0), face=(-1, .4, 0), nod=-10),
]
FALL.append(tween(FALL[0], FALL[1], 1.22))
DRAW = [  # bent over the dot
    dict(pelvis=(-20, 45, 0), lean=62, turn=10, feet=((-34, 11.5, 14), (-12, 11.5, -12)), toes=((1, 0, .3), (1, 0, -.2)), hands=((2, 50, 14), (14, 30, 6)), blade=(27, 3.5, 2), face=(1, 0, -.3), nod=-22),
    dict(pelvis=(-20, 44, 0), lean=64, turn=10, feet=((-34, 11.5, 14), (-12, 11.5, -12)), toes=((1, 0, .3), (1, 0, -.2)), hands=((2, 49, 14), (14, 29, 6)), blade=(28, 6, 2), face=(1, 0, -.3), nod=-22),
]
PF = ((-.25, .1, 1), (.35, .1, 1))
STAND = dict(pelvis=(0, 41, -4), lean=26, turn=78, feet=((-20, 11, 2), (20, 11, 2)), shins=((-15, 36, 8), (15, 36, 8)), blocker=(-30, 47, 20), glove=(32, 54, 18), blade=(-8, 4, 26), face=(1, 0, .1), nod=0)
G_IDLE = [STAND, dict(STAND, pelvis=(1, 39.5, -4), glove=(33, 56, 18), blocker=(-30, 46, 20))]
FLY = dict(pelvis=(0, 25, -4), lean=10, turn=80, feet=((-46, 12, -2), (46, 12, -2)), shins=((-13, 9, 8), (13, 9, 8)), blocker=(-31, 36, 18), glove=(33, 42, 16), blade=(-8, 4, 26), face=(1, 0, .1), padface=((0, .12, 1), (0, .12, 1)), nod=0)
SAVE = [STAND,
    dict(pelvis=(6, 38, -4), lean=8, turn=78, roll=-12, feet=((-34, 11, 0), (24, 11, 2)), shins=((-18, 30, 8), (18, 35, 8)), blocker=(-28, 50, 18), glove=(42, 76, 14), blade=(-22, 5, 26), face=(1, 0, .1), look=0, nod=0),
    dict(pelvis=(10, 38, -4), lean=2, turn=78, roll=-22, feet=((-46, 13, -2), (26, 11, 2)), shins=((-18, 24, 8), (22, 35, 8)), blocker=(-26, 46, 18), glove=(50, 92, 14), blade=(-30, 9, 26), face=(1, 0, .1), look=0, nod=-6),
    dict(pelvis=(10, 37, -4), lean=2, turn=78, roll=-20, feet=((-46, 13, -2), (26, 11, 2)), shins=((-18, 24, 8), (22, 35, 8)), blocker=(-26, 45, 18), glove=(49, 90, 14), blade=(-30, 9, 26), face=(1, 0, .1), look=6, nod=-8)]
WIN = [
    dict(pelvis=(0, 49, -4), lean=2, turn=76, feet=((-16, 11, 2), (16, 11, 2)), shins=((-14, 38, 5), (14, 38, 5)), blocker=(-32, 98, 8), glove=(32, 98, 8), blade=(-50, 126, 0), face=(-.6, .8, 0), nod=-8),
    dict(pelvis=(0, 51, -4), lean=-4, turn=76, feet=((-16, 11, 2), (16, 11, 2)), shins=((-14, 39, 5), (14, 39, 5)), blocker=(-30, 103, 8), glove=(30, 103, 8), blade=(-44, 130, 0), face=(-.6, .8, 0), nod=-14)]
def leave(ph):
    """The pulled goalie racing for the bench."""
    f, k, pf = [], [], []
    for i, s in enumerate((1, -1)):
        q = 2 * np.pi * (ph + i * .5); x = 1 + 19 * np.cos(q); y = 11.5 + max(0, -np.sin(q)) * 8; f.append((x, y, s * 11)); k.append((x * .45 + 11, 36 + max(0, -np.sin(q)) * 5, s * 10)); pf.append((1, .1, .15 * s))
    b = 1.5 * np.cos(4 * np.pi * ph); s = np.sin(2 * np.pi * ph) * 9
    return dict(pelvis=(-3, 47 + b, 0), lean=34, turn=14, feet=tuple(f), shins=tuple(k), blocker=(24 + s, 56 + b, 24), glove=(22 - s, 54 + b, -18), blade=(-14 + s, 26, 32), face=(-1, 0, 0), padface=tuple(pf), open_glove=(.6, 0, -.6))

_B = dict(blade=None, bare=True, pelvis=(-2, 48, 0), feet=((-22, 11.5, 7), (16, 11.5, -7)), toes=T2)
FIGHT = [  # gloves off, a fistful of jersey in one hand
    dict(_B, lean=14, turn=22, hands=((-6, 74, 22), (34, 74, -4)), elbows=((-.8, -.6, .5), (0, -1, -.4)), twist=-14),
    dict(_B, lean=16, turn=22, hands=((-20, 88, 20), (33, 73, -4)), elbows=((-1, .2, .4), (0, -1, -.4)), twist=-30),
    dict(_B, lean=24, turn=22, hands=((38, 88, 10), (30, 72, -4)), elbows=((-.2, -1, .6), (0, -1, -.4)), twist=26, nod=4),
    dict(_B, lean=8, turn=22, hands=((-4, 72, 22), (32, 75, -4)), elbows=((-.8, -.6, .5), (0, -1, -.4)), twist=-8, nod=-18),
]
