#!/usr/bin/env python3
"""Stacks anim.py GIFs one above the other, frame by frame (rows with fewer frames loop).
  stack.py out.gif ms row1.gif row2.gif ..."""
import sys
from PIL import Image

out, ms = sys.argv[1], int(sys.argv[2])
rows = []
for p in sys.argv[3:]:
    im = Image.open(p)
    fr = []
    for i in range(im.n_frames):
        im.seek(i)
        fr.append(im.convert('RGB').copy())
    rows.append(fr)
n = max(len(r) for r in rows)
w = max(r[0].size[0] for r in rows)
h = sum(r[0].size[1] for r in rows)
seq = []
for k in range(n * 3):
    s = Image.new('RGB', (w, h), (8, 20, 24))
    y = 0
    for r in rows:
        s.paste(r[k % len(r)], (0, y))
        y += r[0].size[1]
    seq.append(s.resize((w * 2 // 3, h * 2 // 3), Image.LANCZOS))
seq[0].save(out, save_all=True, append_images=seq[1:], duration=ms, loop=0, optimize=True)
print(out)
