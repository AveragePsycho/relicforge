"""rf216: close renders of the Refinery, Index and Mast from a PlanDump hive dump (its "# site" lines).
Usage: python3 tools/blight_works_preview/works5_render.py <hive dump> <out dir> [KIND,KIND]"""
import sys, math
sys.path.insert(0, "tools/blight_works_preview")
import hive_render as H, scene as S
src, dst = sys.argv[1], sys.argv[2]
sites = {}
for l in open(src):
    if l.startswith("# site"):
        _, _, k, x, y, z = l.split()
        sites[k] = (int(x), int(y), int(z))
sc = H.load(src)
want = sys.argv[3].split(",") if len(sys.argv) > 3 else ["REFINERY", "INDEX", "MAST"]
for k in want:
    x, y, z = sites[k]
    r = 12 if k != "MAST" else 9
    sub = {p: b for p, b in sc.items() if abs(p[0] - x) <= r and abs(p[2] - z) <= r and p[1] >= y - 3}
    scale = 14 if k != "MAST" else 9
    S.render(sub, f"{dst}/{k.lower()}.png", S.Camera(yaw=225, pitch=26, scale=scale), sky=H.SKY)
    if k == "INDEX":
        cut = {p: b for p, b in sub.items() if p[1] <= y + 5}
        S.render(cut, f"{dst}/index_open.png", S.Camera(yaw=225, pitch=50, scale=scale), sky=H.SKY)
