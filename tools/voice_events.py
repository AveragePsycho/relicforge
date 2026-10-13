"""Checks (and with --write, adds) the sounds.json entries the mob voices need (rf312, entity.MobVoice).

Every layer of a voice cue plays through a subtitle-less wrapper, relicforge:layer.<vanilla path>, and every cue's
subtitle through a silent carrier, relicforge:say.<what>. This reads the cue tables (any Java file that mentions
MobVoice: `l(SoundEvents.X, ...)` layers and `cue("what", ...)` / enum `NAME("what", ...)` subtitles), maps each
SoundEvents field to its id from the Forge jar's bytecode, and lists what sounds.json and en_us.json lack.

  python3 tools/voice_events.py           list what's missing (exit 1 if anything is)
  python3 tools/voice_events.py --write   append the missing sounds.json entries (subtitle text stays yours to write)

Run from the repo root. Needs javap and the jars tools/compile_check.sh uses (JARS, default
/mnt/project-files/build-jars/jars)."""
import glob, json, os, re, subprocess, sys, tempfile, zipfile

ROOT = os.path.join(os.path.dirname(__file__), "..")
SOUNDS = os.path.join(ROOT, "src/main/resources/assets/relicforge/sounds.json")
LANG = os.path.join(ROOT, "src/main/resources/assets/relicforge/lang/en_us.json")
JAVA = os.path.join(ROOT, "src/main/java")
CARRIER = "relicforge:voice/hush"


def vanilla_ids():
    jars = os.environ.get("JARS", "/mnt/project-files/build-jars/jars")
    forge = [j for j in glob.glob(os.path.join(jars, "forge-*.jar")) if "sources" not in j]
    if not forge:
        sys.exit("no forge jar in " + jars)
    with tempfile.TemporaryDirectory() as d:
        with zipfile.ZipFile(forge[0]) as z:
            z.extract("net/minecraft/sounds/SoundEvents.class", d)
        out = subprocess.run(["javap", "-c", "-p", os.path.join(d, "net/minecraft/sounds/SoundEvents.class")],
                             capture_output=True, text=True, check=True).stdout
    ids, last = {}, None
    for line in out.splitlines():
        m = re.search(r"// String (\S+)$", line)
        if m:
            last = m.group(1)
            continue
        m = re.search(r"putstatic .*// Field (\w+):", line)
        if m and last:
            ids[m.group(1)] = last
            last = None
    return ids


def wanted():
    fields, says = set(), set()
    for path in glob.glob(os.path.join(JAVA, "**/*.java"), recursive=True):
        text = open(path, encoding="utf-8").read()
        if "MobVoice" not in text:
            continue
        fields.update(re.findall(r"\bl\(SoundEvents\.([A-Z0-9_]+)", text))
        says.update(re.findall(r"\bcue\(\"([a-z0-9_.]+)\"", text))
        says.update(re.findall(r"^\s+[A-Z][A-Z0-9_]*\(\"([a-z0-9_.]+)\",", text, re.M))
    return fields, says


def main():
    write = "--write" in sys.argv
    ids = vanilla_ids()
    fields, says = wanted()
    sounds = json.load(open(SOUNDS, encoding="utf-8"))
    lang = json.load(open(LANG, encoding="utf-8"))
    add, problems = {}, []
    for f in sorted(fields):
        if f not in ids:
            problems.append(f"SoundEvents.{f}: not a plain SoundEvent field (a Holder?); use another")
            continue
        name = "layer." + ids[f]
        if name not in sounds:
            add[name] = {"sounds": [{"name": "minecraft:" + ids[f], "type": "event"}]}
    for s in sorted(says):
        name = "say." + s
        key = "subtitles.relicforge.say." + s
        if name not in sounds:
            add[name] = {"subtitle": key, "sounds": [{"name": CARRIER}]}
        if key not in lang:
            problems.append(f"en_us.json lacks {key}")
    for name in add:
        print(("adding " if write else "missing ") + name)
    for p in problems:
        print(p)
    if write and add:
        text = open(SOUNDS, encoding="utf-8").read().rstrip()
        assert text.endswith("}")
        body = ",\n".join(f'  "{k}": {json.dumps(v)}' for k, v in add.items())
        text = text[:-1].rstrip() + ",\n" + body + "\n}\n"
        json.loads(text)
        open(SOUNDS, "w", encoding="utf-8").write(text)
    if problems or (add and not write):
        sys.exit(1)
    print(f"ok: {len(fields)} layers, {len(says)} subtitles")


if __name__ == "__main__":
    main()
