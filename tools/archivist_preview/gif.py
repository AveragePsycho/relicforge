"""Frames in a folder (f000.png...) to a looping GIF: gif.py <dir> <out.gif> [ms per frame]."""
import os
import sys

from PIL import Image

d, out = sys.argv[1], sys.argv[2]
ms = int(sys.argv[3]) if len(sys.argv) > 3 else 90
frames = [Image.open(os.path.join(d, f)).convert('RGB') for f in sorted(os.listdir(d)) if f.endswith('.png')]
pal = [f.quantize(colors=255, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG) for f in frames]
pal[0].save(out, save_all=True, append_images=pal[1:], duration=ms, loop=0, optimize=True)
print('wrote', out, len(frames), 'frames')
