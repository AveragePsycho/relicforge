#!/usr/bin/env python3
"""Builds Relicforge's open-licence music (polish package P6) from tools/music_sources.json.

Each track is downloaded from the CC0/public-domain collection the manifest names, then cut to at most `max` seconds
with a gentle fade in and out (or, with `loop`, cut to a seamless loop of that many seconds from `start`), matched to
-20 LUFS like the mod's other music (hums sit lower, at -26), and written as Vorbis to
src/main/resources/assets/relicforge/sounds/music/<name>.ogg. It also writes CREDITS.md beside them and adds or
refreshes each track's sounds.json event (streamed). Needs ffmpeg. Downloads are cached in tools/.music_cache/.

A track with a `room` is Backrooms music, which the client plays from a spot somewhere in the level rather than in the
player's ears (client/backrooms/LevelScore). Those are written mono, so the game can place them, and pass first through
that room's chain in ROOMS: what the sound has gone through to reach you (a PA horn, a gramophone down the hall, pipes,
concrete). The manifest's `rooms` list gives the synthesised Backrooms tracks the same treatment, as <file>_far.ogg.

    python3 tools/gen_open_music.py            # every track
    python3 tools/gen_open_music.py hotel mall # just these
"""
import json
import os
import re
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
ATTENUATION = 64  # blocks a level's music carries from its spot (sounds.json attenuation_distance)

# How each Backrooms level's music reaches you: the speaker or thing it's played through, then the space between.
ROOMS = {
    # the Lobby: a radio left on in another office, through stud walls
    "lobby": "highpass=f=220,lowpass=f=2600,asoftclip=type=tanh,aecho=0.8:0.6:23|47:0.3|0.18",
    # the Pool Rooms: tiled halls and water, long bright slaps
    "pool_rooms": "lowpass=f=4800,aecho=0.8:0.85:70|150|240|330:0.35|0.27|0.19|0.12",
    # the Hotel: a gramophone somewhere down the corridor
    "hotel": "highpass=f=320,lowpass=f=3300,asoftclip=type=atan,aecho=0.8:0.6:38|95:0.3|0.18",
    # the Mall: ceiling PA horns in a big atrium
    "mall": "highpass=f=380,lowpass=f=4600,asoftclip=type=tanh,aecho=0.8:0.9:120|250|390|540:0.34|0.26|0.19|0.12",
    # the School: hallway intercom, slapback off lockers
    "school": "highpass=f=520,lowpass=f=3000,asoftclip=type=tanh,aecho=0.8:0.8:80|170:0.38|0.22",
    # the Parkade: bare concrete decks, long dark echoes
    "parkade": "lowpass=f=2600,aecho=0.8:0.9:150|320|500:0.4|0.28|0.18",
    # the Library: a room or two over, through shelves of paper
    "library": "highpass=f=70,lowpass=f=1100,aecho=0.8:0.5:31|62:0.25|0.12",
    # the Boiler Rooms: carried along the pipework, ringing metal
    "boiler_rooms": "lowpass=f=1700,aecho=0.9:0.9:6|11:0.45|0.35,aecho=0.8:0.6:190:0.3",
    # the Research Floor: a facility speaker in a clean hall
    "facility": "highpass=f=200,lowpass=f=6000,aecho=0.8:0.7:55|130:0.28|0.16",
    # Off-Plan: a space that's the wrong size, drifting pitch
    "off_plan": "vibrato=f=0.25:d=0.12,lowpass=f=2500,aecho=0.8:0.9:310|720:0.4|0.28",
    # the Abyss: heard through deep water
    "abyss": "lowpass=f=650,aecho=0.8:0.9:210|470:0.4|0.28",
}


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


def room_chain(room):
    # Mono first (the game only places mono sounds), then the room, with a little tail for the echoes to ring out.
    return f"aformat=channel_layouts=stereo,pan=mono|c0=0.5*c0+0.5*c1,{ROOMS[room]},apad=pad_dur=2,"


def build_music(src, t, dst):
    length = min(duration(src), float(t.get("max", 9999)))
    start = float(t.get("start", 0))
    length = min(length, duration(src) - start)
    room = room_chain(t["room"]) if "room" in t else ""
    af = (f"atrim=start={start}:duration={length},asetpts=PTS-STARTPTS,"
          f"afade=t=in:d={FADE_IN},afade=t=out:st={max(0.0, length - FADE_OUT)}:d={FADE_OUT},{room}"
          f"loudnorm=I={MUSIC_LUFS}:TP=-1.5:LRA=11,aresample=44100")
    ffmpeg("-i", src, "-af", af, "-ac", "1" if room else "2", "-c:a", "libvorbis", "-q:a", "0", dst)


def build_room(file, room):
    # A synthesised track (already trimmed and faded) given its level's treatment.
    src = os.path.join(OUT, file + ".ogg")
    dst = os.path.join(OUT, file + "_far.ogg")
    af = f"{room_chain(room)}loudnorm=I={MUSIC_LUFS}:TP=-1.5:LRA=11,aresample=44100"
    ffmpeg("-i", src, "-af", af, "-ac", "1", "-c:a", "libvorbis", "-q:a", "0", dst)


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
        volume = ', "volume": 0.6' if "loop" in t else ""
        reach = f', "attenuation_distance": {ATTENUATION}' if "room" in t else ""
        body = f'{{\n    "sounds": [{{"name": "relicforge:music/{t["name"]}", "stream": true{volume}{reach}}}]\n  }}'
        if t["event"] in known:
            # Refresh our own one-line entries in place (a track gaining a room gains its reach).
            old = re.search(r'"%s": \{\n    "sounds": \[\{"name": "relicforge:music/%s"[^\n]*\]\n  \}' % (
                re.escape(t["event"]), re.escape(t["name"])), text)
            if old:
                text = text[:old.start()] + f'"{t["event"]}": ' + body + text[old.end():]
            continue
        added.append(f'  "{t["event"]}": ' + body)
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
    for r in manifest.get("rooms", []):
        if want and r["file"] not in want:
            continue
        print(r["file"], "->", r["file"] + "_far", "(" + r["room"] + ")")
        build_room(r["file"], r["room"])
    credits(tracks)
    sounds_json(tracks)


if __name__ == "__main__":
    main()
