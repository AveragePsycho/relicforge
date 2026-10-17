"""Frames in a folder (f000.png...) to a looping GIF: gif.py <dir> <out.gif> [ms per frame].
A durations.txt in the folder (one ms value a line, one per frame) overrides the fixed rate."""
import os
import sys

from PIL import Image

d, out = sys.argv[1], sys.argv[2]
ms = int(sys.argv[3]) if len(sys.argv) > 3 else 90
names = sorted(f for f in os.listdir(d) if f.endswith('.png'))
frames = [Image.open(os.path.join(d, f)).convert('RGB') for f in names]
dur = ms
timing = os.path.join(d, 'durations.txt')
if os.path.exists(timing):
    dur = [int(x) for x in open(timing).read().split()][:len(frames)]
pal = [f.quantize(colors=255, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG) for f in frames]
pal[0].save(out, save_all=True, append_images=pal[1:], duration=dur, loop=0, optimize=True)
print('wrote', out, len(frames), 'frames')
