#!/usr/bin/env python3
"""Builds Relicforge's open-licence music (polish package P6) from tools/music_sources.json.

Each track is downloaded from the CC0/public-domain collection the manifest names, then cut to at most `max` seconds
with a gentle fade in and out (or, with `loop`, cut to a seamless loop of that many seconds from `start`), matched to
-20 LUFS like the mod's other music (hums sit lower, at -26), and written as Vorbis to
src/main/resources/assets/relicforge/sounds/music/<name>.ogg. It also writes CREDITS.md beside them and adds or
refreshes each track's sounds.json event (streamed). Needs ffmpeg. Downloads are cached in tools/.music_cache/.

    python3 tools/gen_open_music.py            # every track
    python3 tools/gen_open_music.py hotel mall # just these
"""
import json
import os
import subprocess
import sys
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MANIFEST = os.path.join(ROOT, "tools", "music_sources.json")
CACHE = os.path.join(ROOT, "tools", ".music_cache")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "relicforge")
OUT = os.path.join(ASSETS, "sounds", "music")
SOUNDS_JSON = os.path.join(ASSETS, "sounds.json")

MUSIC_LUFS = -20
HUM_LUFS = -26
FADE_IN = 3.0
FADE_OUT = 6.0
XFADE = 4.0


def fetch(collection, source):
    os.makedirs(CACHE, exist_ok=True)
    local = os.path.join(CACHE, source.replace("/", "__"))
    if not os.path.exists(local) or os.path.getsize(local) < 10000:
        url = collection + urllib.parse.quote(source)
        print("  fetch", url)
        with urllib.request.urlopen(url, timeout=180) as r, open(local, "wb") as f:
            f.write(r.read())
    return local


def duration(path):
    out = subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path])
    return float(out.strip())


def ffmpeg(*args):
    subprocess.run(["ffmpeg", "-v", "error", "-y", *args], check=True)


def build_music(src, t, dst):
    length = min(duration(src), float(t.get("max", 9999)))
    start = float(t.get("start", 0))
    length = min(length, duration(src) - start)
    af = (f"atrim=start={start}:duration={length},asetpts=PTS-STARTPTS,"
          f"afade=t=in:d={FADE_IN},afade=t=out:st={max(0.0, length - FADE_OUT)}:d={FADE_OUT},"
          f"loudnorm=I={MUSIC_LUFS}:TP=-1.5:LRA=11,aresample=44100")
    ffmpeg("-i", src, "-af", af, "-ac", "2", "-c:a", "libvorbis", "-q:a", "0", dst)


def build_loop(src, t, dst):
    # A seamless loop: take loop+XFADE seconds, then fold the tail over the head so the end runs into the start.
    loop = float(t["loop"])
    start = float(t.get("start", 0))
    af = (f"[0:a]atrim=start={start}:duration={loop + XFADE},asetpts=PTS-STARTPTS,aresample=44100,asplit=2[a][b];"
          f"[a]atrim=start={XFADE}:duration={loop - XFADE},asetpts=PTS-STARTPTS[body];"
          f"[b]asplit=2[c][d];"
          f"[c]atrim=start={loop}:duration={XFADE},asetpts=PTS-STARTPTS,afade=t=out:d={XFADE}[tail];"
          f"[d]atrim=start=0:duration={XFADE},asetpts=PTS-STARTPTS,afade=t=in:d={XFADE}[head];"
          f"[tail][head]amix=inputs=2:normalize=0[seam];"
          f"[body][seam]concat=n=2:v=0:a=1,loudnorm=I={HUM_LUFS}:TP=-3:LRA=7[out]")
    ffmpeg("-i", src, "-filter_complex", af, "-map", "[out]", "-ac", "2", "-ar", "44100",
           "-c:a", "libvorbis", "-q:a", "0", dst)


def credits(tracks):
    lines = ["# Relicforge music credits", "",
             "Every track here is public domain or CC0. None needs credit, but the composers deserve it.",
             "Sources: the SoundSafari/CC0-1.0-Music collection (https://github.com/SoundSafari/CC0-1.0-Music), which",
             "mirrors FreePD (https://freepd.com) and CC0 releases on the Free Music Archive (https://freemusicarchive.org).",
             "Tracks are trimmed, faded and loudness-matched by tools/gen_open_music.py. The other files in this folder are",
             "synthesised by tools/gen_dimension_music.py.", "",
             "| File | Used for | Title | Composer | Licence |", "| --- | --- | --- | --- | --- |"]
    for t in tracks:
        lines.append(f"| {t['name']}.ogg | {t['use']} | {t['title']} | {t['artist']} | {t['licence']} |")
    with open(os.path.join(OUT, "CREDITS.md"), "w") as f:
        f.write("\n".join(lines) + "\n")


def sounds_json(tracks):
    # sounds.json is hand-formatted, so new events are added as text in its style; existing ones are left alone.
    with open(SOUNDS_JSON) as f:
        text = f.read()
    known = json.loads(text)
    added = []
    for t in tracks:
        if t["event"] in known:
            continue
        volume = ', "volume": 0.6' if "loop" in t else ""
        added.append(f'  "{t["event"]}": {{\n    "sounds": [{{"name": "relicforge:music/{t["name"]}", "stream": true{volume}}}]\n  }}')
    if added:
        cut = text.rstrip().rfind("}")
        text = text[:cut].rstrip() + ",\n" + ",\n".join(added) + "\n}\n"
        json.loads(text)
        with open(SOUNDS_JSON, "w") as f:
            f.write(text)


def main():
    with open(MANIFEST) as f:
        manifest = json.load(f)
    tracks = manifest["tracks"]
    want = set(sys.argv[1:])
    os.makedirs(OUT, exist_ok=True)
    for t in tracks:
        if want and t["name"] not in want:
            continue
        print(t["name"], "<-", t["source"])
        src = fetch(manifest["collection"], t["source"])
        dst = os.path.join(OUT, t["name"] + ".ogg")
        (build_loop if "loop" in t else build_music)(src, t, dst)
        print(f"  {duration(dst):.0f} s, {os.path.getsize(dst) // 1024} KB")
    credits(tracks)
    sounds_json(tracks)


if __name__ == "__main__":
    main()
