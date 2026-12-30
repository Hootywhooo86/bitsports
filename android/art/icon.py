"""Writes the launcher icons (phone and watch) as vector paths from the baked 'mark' and 'rays': python3 icon.py [preview.png]"""
import gzip, struct, sys, os, numpy as np
from view import palette
HERE = os.path.dirname(os.path.abspath(__file__))

def sprites():
    d = gzip.open(HERE + '/../app/src/main/resources/art/goalpix.art').read(); n, = struct.unpack_from('>H', d); p = 2; out = {}
    for _ in range(n):
        k = d[p]; name = d[p + 1:p + 1 + k].decode(); p += 1 + k; W, H, x, y, w, h, f = struct.unpack_from('>7H', d, p); p += 14
        fr = np.frombuffer(d, np.uint8, w * h * f, p).reshape(f, h, w); p += w * h * f
        full = np.zeros((f, H, W), np.uint8); full[:, y:y + h, x:x + w] = fr; out[name] = full
    return out

def rects(mask):
    """Greedy rectangles, so the paths stay short."""
    m = mask.copy(); out = []
    for y in range(m.shape[0]):
        for x in range(m.shape[1]):
            if not m[y, x]: continue
            w = 1
            while x + w < m.shape[1] and m[y, x + w]: w += 1
            h = 1
            while y + h < m.shape[0] and m[y + h, x:x + w].all(): h += 1
            m[y:y + h, x:x + w] = False; out.append(f'M{x},{y}h{w}v{h}h-{w}z')
    return ''.join(out)

s = sprites(); pic = np.where(s['mark'][0] > 0, s['mark'][0], s['rays'][0]); pal = np.asarray(palette())
cols = {}
for v in np.unique(pic[pic > 0]): cols.setdefault('#%02X%02X%02X' % tuple(int(c) for c in pal[v][:3]), []).append(v)
paths = '\n'.join(f'        <path android:fillColor="{c}" android:pathData="{rects(np.isin(pic, v))}" />' for c, v in cols.items())
def vector(head, bg=''): return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- {head} Written by android/art/icon.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">{bg}
    <group android:translateX="18" android:translateY="22" android:scaleX="1.5" android:scaleY="1.5">
{paths}
    </group>
</vector>
'''
open(HERE + '/../app/src/main/res/drawable/ic_launcher_foreground.xml', 'w').write(vector('The GoalPix mark: a pixel goal light, 48 x 42.'))
open(HERE + '/../wear/src/main/res/drawable/ic_launcher.xml', 'w').write(vector('The GoalPix icon for the watch: the goal light on near-black.').replace('108dp', '48dp').replace('="108"', '="48"')
    .replace('translateX="18" android:translateY="22" android:scaleX="1.5" android:scaleY="1.5"', 'translateX="4" android:translateY="7" android:scaleX="0.8333" android:scaleY="0.8333"')
    .replace('>\n    <group', '>\n    <path android:fillColor="#0B0D12" android:pathData="M0,0h48v48h-48z" />\n    <group'))
print(len(cols), 'colours', len(paths), 'bytes')
if len(sys.argv) > 1:
    from PIL import Image
    im = np.zeros((42, 48, 3), np.uint8); im[:] = (11, 13, 18); im[pic > 0] = np.clip(pal[pic[pic > 0]][:, :3], 0, 255); Image.fromarray(im).resize((480, 420), 0).save(sys.argv[1])
