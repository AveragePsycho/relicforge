#!/usr/bin/env python3
"""Fetches vanilla 1.20.1's block textures from Mojang's client jar into DIR (CI has no Gradle cache of them).

    python3 tools/qa/vanilla_textures.py DIR
"""
import io, json, sys, urllib.request, zipfile
from pathlib import Path

out = Path(sys.argv[1])
manifest = json.load(urllib.request.urlopen('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'))
ver = next(v for v in manifest['versions'] if v['id'] == '1.20.1')
client = json.load(urllib.request.urlopen(ver['url']))['downloads']['client']['url']
jar = zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(client).read()))
n = 0
for name in jar.namelist():
    if name.startswith('assets/minecraft/textures/block/') and name.endswith('.png'):
        dest = out / name.split('textures/block/')[1]
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(jar.read(name))
        n += 1
print(f'{n} vanilla block textures in {out}')
