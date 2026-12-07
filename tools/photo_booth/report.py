#!/usr/bin/env python3
"""Visual QA layer 3: reads a photo booth run (client/qa/PhotoBooth) and says what is wrong with it.

    python3 tools/photo_booth/report.py RUN_DIR OUT_DIR [--baseline BASE_BOOTH_DIR]

RUN_DIR is the booth's game folder (run-booth/): pictures in screenshots/booth/, log in logs/latest.log.
Hard faults (exit 1): the booth did not finish, a crash report, a model/texture/blockstate error naming a relicforge
id in the log, or the missing-texture checkerboard in a picture of ours (allow.txt beside this script lists accepted
ones). Warnings: blocks that photograph as nothing. Changes against the baseline (the last master run's pictures) are
drawn as before | now | difference strips; they never fail the run.
Writes OUT_DIR/summary.md (also appended to $GITHUB_STEP_SUMMARY), contact sheets, item cut-outs and change strips.
"""
import json, os, re, sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageChops, ImageDraw

HERE = Path(__file__).resolve().parent
LOG_PATTERNS = [
    re.compile(r"Missing textures in model"),
    re.compile(r"Unable to resolve texture"),
    re.compile(r"Unable to load model"),
    re.compile(r"Exception loading blockstate definition"),
    re.compile(r"Exception loading model"),
    re.compile(r"Failed to load model"),
    re.compile(r"Couldn't parse"),
    re.compile(r"Missing model for variant"),
    re.compile(r"\[photo booth\] (failed|could not|stalled)"),
]
THUMB = (256, 144)


def allowed():
    p = HERE / "allow.txt"
    if not p.exists():
        return set()
    return {l.split("#")[0].strip() for l in p.read_text().splitlines() if l.split("#")[0].strip()}


def magenta(img):
    """Pixels of the missing-texture checker (any lighting): magenta (red and blue high and close, green near zero) with
    near-black within 4 px, since the game draws a missing texture as a magenta and black checker. A magenta stripe in a
    real texture (colour bars, a dye) has no black beside it and is not counted."""
    a = np.asarray(img.convert("RGB"), dtype=np.int32)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    mag = (r > 60) & (b > 60) & (g < r * 0.15) & (np.abs(r - b) < np.maximum(r, b) * 0.2)
    if not mag.any():
        return 0
    near = a.max(axis=2) < 40
    for _ in range(4):  # grow the black mask by 4 px (cross-shaped steps)
        n = near.copy()
        n[1:] |= near[:-1]; n[:-1] |= near[1:]; n[:, 1:] |= near[:, :-1]; n[:, :-1] |= near[:, 1:]
        near = n
    return int((mag & near).sum())


def log_faults(run):
    log = run / "logs" / "latest.log"
    if not log.exists():
        return ["no logs/latest.log"]
    out, lines = [], log.read_text(errors="replace").splitlines()
    if any("OutOfMemoryError" in l for l in lines):
        out.append("the client ran out of memory")
    for i, line in enumerate(lines):
        if any(p.search(line) for p in LOG_PATTERNS):
            block = " ".join([line] + [l.strip() for l in lines[i + 1:i + 4] if l.startswith((" ", "\t"))])
            if "relicforge" in block or "photo booth" in block:
                out.append(block[:400])
    return out


def label(img, text):
    d = ImageDraw.Draw(img)
    d.rectangle([0, img.height - 14, img.width, img.height], fill=(0, 0, 0))
    d.text((3, img.height - 13), text[:42], fill=(255, 255, 255))
    return img


def sheet(entries, booth, path, cols=6, title=""):
    if not entries:
        return
    rows = (len(entries) + cols - 1) // cols
    out = Image.new("RGB", (cols * THUMB[0], rows * THUMB[1] + 20), (24, 24, 24))
    ImageDraw.Draw(out).text((4, 4), title, fill=(255, 255, 255))
    for i, e in enumerate(entries):
        im = Image.open(booth / e["file"]).convert("RGB").resize(THUMB)
        out.paste(label(im, e.get("id") or e["file"]), ((i % cols) * THUMB[0], 20 + (i // cols) * THUMB[1]))
    out.save(path, quality=85)


def cut_items(booth, e):
    im = Image.open(booth / e["file"]).convert("RGB")
    c = e["cell"]
    for i, iid in enumerate(e["ids"]):
        x, y = e["left"] + (i % e["cols"]) * c, e["top"] + (i // e["cols"]) * c
        yield iid, im.crop((x, y, x + c, y + c))


def diff(a, b):
    if a.size != b.size:
        return 1.0, None
    d = ImageChops.difference(a.convert("RGB"), b.convert("RGB")).convert("L")
    changed = float((np.asarray(d) > 24).mean())
    return changed, d


def main():
    args = sys.argv[1:]
    base = None
    if "--baseline" in args:
        i = args.index("--baseline")
        base = Path(args[i + 1])
        del args[i:i + 2]
    run, out = Path(args[0]), Path(args[1])
    out.mkdir(parents=True, exist_ok=True)
    booth = run / "screenshots" / "booth"
    faults, warns, md = [], [], ["# Photo booth"]

    idx_path = booth / "index.json"
    entries = json.loads(idx_path.read_text()) if idx_path.exists() else []
    if not idx_path.exists():
        faults.append("the booth did not finish (no screenshots/booth/index.json)")
    crashes = list((run / "crash-reports").glob("*.txt")) if (run / "crash-reports").exists() else []
    faults += [f"crash report {c.name}" for c in crashes]
    faults += [f"log: {l}" for l in log_faults(run)]

    missing = [e for e in entries if not (booth / e["file"]).exists()]
    faults += [f"picture not written: {e['file']}" for e in missing]
    entries = [e for e in entries if (booth / e["file"]).exists()]
    ok = allowed()
    blocks = [e for e in entries if e["kind"] == "block"]
    walls = [e for e in entries if e["kind"] == "wall"]
    mobs = [e for e in entries if e["kind"] == "mob"]
    scenes = [e for e in entries if e["kind"] == "scene"]
    screens = [e for e in entries if e["kind"] == "screen"]
    pages = [e for e in entries if e["kind"] == "items"]
    empty = next((e for e in entries if e["kind"] == "empty"), None)
    empty_im = Image.open(booth / empty["file"]).convert("RGB") if empty else None

    for e in blocks + walls + mobs + scenes:
        im = Image.open(booth / e["file"])
        m = magenta(im)
        if m > 50 and e["id"] not in ok:
            faults.append(f"missing-texture magenta in {e['file']} ({m} px)")
        if e["kind"] == "block" and empty_im is not None and diff(im, empty_im)[0] < 0.0005:
            warns.append(f"{e['id']} photographs as nothing")
    # Full-size pictures for the gallery's zoom: WebP q92 (lossy but clean at the game's ~20 px per texel); single blocks
    # cropped to what differs from the empty booth, with a margin.
    full = out / "full"
    for e in blocks + walls + mobs + scenes + screens:
        im = Image.open(booth / e["file"]).convert("RGB")
        if e["kind"] == "block" and empty_im is not None and im.size == empty_im.size:
            box = ImageChops.difference(im, empty_im).convert("L").point(lambda v: 255 if v > 12 else 0).getbbox()
            if box:
                m = 24
                im = im.crop((max(0, box[0] - m), max(0, box[1] - m), min(im.width, box[2] + m), min(im.height, box[3] + m)))
        dest = full / (e["file"][:-4] + ".webp")
        dest.parent.mkdir(parents=True, exist_ok=True)
        im.save(dest, "WEBP", quality=92, method=4)
    item_dir = out / "items"
    item_dir.mkdir(exist_ok=True)
    n_items = 0
    for e in pages:
        for iid, cell in cut_items(booth, e):
            n_items += 1
            cell.save(item_dir / (iid.split(":")[1] + ".png"))
            m = magenta(cell)
            if m > 20 and iid not in ok:
                faults.append(f"missing-texture magenta in item {iid} ({m} px)")

    for n in range(0, len(blocks), 60):
        sheet(blocks[n:n + 60], booth, out / f"blocks_{n // 60 + 1:02d}.jpg", title=f"blocks {n + 1}-{min(len(blocks), n + 60)}")
    for name, group, per in (("walls", walls, 30), ("mobs", mobs, 30), ("scenes", scenes, 30), ("screens", screens, 12)):
        for n in range(0, len(group), per):
            sheet(group[n:n + per], booth, out / f"{name}_{n // per + 1:02d}.jpg", cols=6 if name != "screens" else 3,
                  title=f"{name} {n + 1}-{min(len(group), n + per)}")
    for e in pages:
        Image.open(booth / e["file"]).convert("RGB").save(out / ("items_" + Path(e["file"]).stem + ".jpg"), quality=88)

    changes, new, gone = [], [], []
    if base and (base / "index.json").exists():
        before = {e["file"]: e for e in json.loads((base / "index.json").read_text())}
        now = {e["file"]: e for e in entries}
        new = sorted(set(now) - set(before))
        gone = sorted(set(before) - set(now))
        for f in sorted(set(now) & set(before)):
            a, b = Image.open(base / f), Image.open(booth / f)
            frac, d = diff(a, b)
            if frac > 0.002:
                changes.append((frac, f, a, b, d))
        changes.sort(reverse=True)
        cdir = out / "changes"
        cdir.mkdir(exist_ok=True)
        for frac, f, a, b, d in changes[:200]:
            w, h = THUMB
            strip = Image.new("RGB", (w * 3, h), (0, 0, 0))
            strip.paste(label(a.convert("RGB").resize(THUMB), "before"), (0, 0))
            strip.paste(label(b.convert("RGB").resize(THUMB), f"now {f}"), (w, 0))
            if d is not None:
                strip.paste(label(d.point(lambda v: min(255, v * 4)).convert("RGB").resize(THUMB), f"{frac:.1%} changed"), (2 * w, 0))
            strip.save(cdir / (f.replace("/", "__")[:-4] + ".jpg"), quality=85)
    elif base:
        md.append("_No baseline pictures found; this run becomes the first baseline._")

    md.append(f"{len(blocks)} blocks, {len(walls)} walls, {n_items} items, {len(mobs)} mobs, {len(scenes)} scenes, "
              f"{len(screens)} screens photographed.")
    md.append(f"\n## Hard faults ({len(faults)})")
    md += [f"- {f}" for f in faults[:300]] or ["- none"]
    md.append(f"\n## Warnings ({len(warns)})")
    md += [f"- {w}" for w in warns[:300]] or ["- none"]
    if base:
        md.append(f"\n## Changed since the last master run ({len(changes)}, new {len(new)}, gone {len(gone)})")
        md += [f"- {f}: {frac:.1%} of pixels" for frac, f, *_ in changes[:100]]
        md += [f"- new: {f}" for f in new[:100]] + [f"- gone: {f}" for f in gone[:100]]
    text = "\n".join(md) + "\n"
    (out / "summary.md").write_text(text)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write(text)
    print(text)
    sys.exit(1 if faults else 0)


if __name__ == "__main__":
    main()
