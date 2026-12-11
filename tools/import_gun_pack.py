"""Takes the gunshots from Vunsunta's Firearm Sound Pack V2 (free for non-commercial use; Jams supplied it 2026-12-11,
credited in sounds/gun/CREDITS.md) into sounds/gun/: mono (so Minecraft places them), leading silence cut, held to about
two seconds with a fade, loudness-matched, Vorbis. Near shots per class, distant ones (heard past ~32 blocks) and a
suppressed set. The hands' sounds and the coil shot stay synthesised (tools/gen_gun_sounds.py).
Run from the repo root:  python3 tools/import_gun_pack.py "/path/to/Vunsunta - Firearm Sound Pack V2" """
import os, subprocess, sys

OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/gun")
NEAR = {
    "shot_compact": ["glock20_fire01", "glock20_fire02", "glock20_fire03", "p226_fire01", "p226_fire02", "1911_fire01"],
    "shot_rifle": ["m4a1_fire01", "m4a1_fire02", "g36c_fire01", "g36c_fire02", "ak47_fire01", "ak47_fire02"],
    "shot_shotgun": ["m3s90_fire01", "m3s90_fire02", "m3s90_fire03", "rem870_fire01", "rem870_fire02", "ks23_fire01"],
    "shot_heavy": ["m249_fire01", "m249_fire02", "m249_fire03", "m60_fire01", "m60_fire02", "m60_fire03"],
    "shot_marksman": ["m24_fire01", "m24_fire02", "m24_fire03", "svd_fire01", "svd_fire02", "sr25_fire01"],
}
SUPPRESSED = {"shot_suppressed": ["m4a1_suppressed_fire01", "m4a1_suppressed_fire02", "m4a1_suppressed_fire03",
                                  "mp5_suppressed_fire01", "mp5_suppressed_fire02", "g36c_suppressed_fire01"]}
FAR = {
    "far_compact": ["glock20_distance_fire01", "glock20_distance_fire02", "p226_distance_fire01", "1911_distance_fire01"],
    "far_rifle": ["m4a1_distance_fire01", "m4a1_distance_fire02", "ak47_distance_fire01", "g36c_distance_fire01"],
    "far_shotgun": ["m3s90_distance_fire01", "m3s90_distance_fire02", "rem870_distance_fire01", "ks23_distance_fire01"],
    "far_heavy": ["m249_distance_fire01", "m249_distance_fire02", "m60_distance_fire01", "m60_distance_fire02"],
    "far_marksman": ["m24_distance_fire01", "m82_distance_fire01", "m82_distance_fire02", "sr25_distance_fire01"],
}


def convert(src, dst, length):
    af = (f"silenceremove=start_periods=1:start_threshold=-50dB,atrim=0:{length},"
          f"afade=t=out:st={length - 0.45}:d=0.45,loudnorm=I=-14:TP=-1.0:LRA=11")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-ac", "1", "-ar", "44100", "-af", af,
                    "-c:a", "libvorbis", "-q:a", "4", dst], check=True)


if __name__ == "__main__":
    pack = sys.argv[1]
    os.makedirs(OUT, exist_ok=True)
    n = 0
    for table, folder, length in ((NEAR, "fire", 2.0), (SUPPRESSED, "suppressed", 1.2), (FAR, "distance", 2.4)):
        for name, files in table.items():
            for i, f in enumerate(files):
                convert(os.path.join(pack, folder, f + ".wav"), os.path.join(OUT, f"{name}_{i + 1}.ogg"), length)
                n += 1
    print("wrote", n, "takes to", os.path.normpath(OUT))
