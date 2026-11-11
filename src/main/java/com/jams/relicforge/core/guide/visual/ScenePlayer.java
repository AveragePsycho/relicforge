package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Visual;
import com.jams.relicforge.core.guide.demo.BuildDemo;

import java.util.ArrayList;
import java.util.List;

/**
 * rf788 (Jams 2026-11-08: Ponder scenes play inside the guide's pages): a Ponder scene played on the page, Ponder's own
 * player drawing into the picture's box ({@link Canvas#scene}): the build on the left, what it's saying beside it,
 * play/pause, back to the start, a quarter turn either way, and a bar to scrub with the scene's beats marked on it.
 * Several scenes share a page through the arrows over the caption.
 *
 * <p>Where the scene can't be played (offline previews and tests, or a Ponder whose insides moved), the page shows the
 * build turning, as the Example builds page does, and says to look at the block and press the Ponder key.
 */
public final class ScenePlayer implements Visual {
    /** Ticks the finished scene holds before it plays again. */
    static final int HOLD = 60;
    private static final int SCENE_W = 158, BAR_H = 12;

    private final List<String> ids;
    private int at;
    private Canvas.Scene scene;
    private boolean tried, paused;
    private int held, ticks;
    private int originX, originY;
    private final List<int[]> buttons = new ArrayList<>();
    private int[] bar;

    /** A page playing {@code ids} (scene ids, "build_lathe", "foundry"), the first showing first. */
    public ScenePlayer(List<String> ids) {
        this.ids = List.copyOf(ids);
    }

    public ScenePlayer(String... ids) {
        this(List.of(ids));
    }

    /** Every station's build, then the whole foundry, starting at {@code first}. */
    public static ScenePlayer builds(String first) {
        List<String> ids = new ArrayList<>();
        for (BuildDemo d : BuildDemo.all()) ids.add(d.id());
        ScenePlayer p = new ScenePlayer(ids);
        p.at = Math.max(0, ids.indexOf(first));
        return p;
    }

    public String showing() {
        return ids.get(at);
    }

    @Override
    public void tick() {
        ticks++;
        if (stand != null) stand.tick();
        if (scene == null) return;
        if (paused) {
            scene.idle();
            return;
        }
        if (scene.time() >= scene.length()) {
            if (++held >= HOLD) {
                held = 0;
                scene.seek(0);
            }
            return;
        }
        scene.tick();
    }

    @Override
    public boolean click(int x, int y) {
        if (bar != null && scene != null && x >= bar[0] && x < bar[0] + bar[2] && y >= bar[1] - 2 && y < bar[1] + bar[3] + 2) {
            double f = Math.max(0, Math.min(1, (x - bar[0]) / (double) bar[2]));
            // Clicking near a beat lands on it; elsewhere, where clicked.
            int t = (int) Math.round(f * scene.length());
            for (int k : scene.keyframes()) if (Math.abs(k - t) <= scene.length() / 40) t = k;
            scene.seek(t);
            held = 0;
            return true;
        }
        for (int[] b : buttons) {
            if (x < b[0] || y < b[1] || x >= b[0] + b[2] || y >= b[1] + b[3]) continue;
            switch (b[4]) {
                case 0, 1 -> {
                    at = Math.floorMod(at + (b[4] == 0 ? -1 : 1), ids.size());
                    scene = null;
                    tried = false;
                    paused = false;
                    held = 0;
                }
                case 2 -> paused = !paused;
                case 3 -> {
                    if (scene != null) scene.seek(0);
                    held = 0;
                    paused = false;
                }
                case 4 -> {
                    if (scene != null) scene.turn(-1);
                }
                case 5 -> {
                    if (scene != null) scene.turn(1);
                }
                case 6 -> {
                    if (scene != null) scene.seek(previousBeat());
                    held = 0;
                }
                case 7 -> {
                    if (scene != null) scene.seek(nextBeat());
                    held = 0;
                }
                default -> {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private int previousBeat() {
        int now = scene.time(), best = 0;
        // A click just after a beat goes to the one before it, like a player's back button.
        for (int k : scene.keyframes()) if (k < now - 10) best = k;
        return best;
    }

    private int nextBeat() {
        int now = scene.time();
        for (int k : scene.keyframes()) if (k > now) return k;
        return scene.length();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        buttons.clear();
        bar = null;
        originX = x;
        originY = y;
        // Boxes draw their edge a pixel outside themselves: keep the edges inside the picture.
        x += 1;
        y += 1;
        w -= 2;
        h -= 2;
        String id = ids.get(at);
        if (!tried) {
            tried = true;
            scene = c.scene(id);
        }
        int sh = scene != null ? h - BAR_H - 2 : h;
        Draw.box(c, x, y, SCENE_W, sh, Draw.STAGE, Draw.EDGE);
        boolean played = scene != null && c.scene(scene, x + 1, y + 1, SCENE_W - 2, sh - 2, paused ? 0 : partial);
        if (!played) fallback(c, id, x + 1, y + 1, SCENE_W - 2, sh - 2, partial);

        // Beside it: which scene (arrows when there are more), then what it's saying.
        int rx = x + SCENE_W + 6, rw = w - SCENE_W - 6;
        String title = "relicforge.ponder." + id + ".header";
        int ty = y;
        if (ids.size() > 1) {
            arrow(c, rx, y, "=<", 0);
            arrow(c, rx + rw - 11, y, "=>", 1);
            String count = Canvas.literal((at + 1) + " / " + ids.size());
            Draw.centred(c, count, rx + rw / 2, y + 2, Draw.MUTED);
            ty = y + 14;
        }
        c.paragraph(title, rx, ty, rw, Draw.BRASS_LIGHT, 0.75f);
        int capY = ty + 18;
        String caption = played ? scene.caption() : null;
        String text = caption != null ? Canvas.literal(caption) : played ? "guide.relicforge.scene.watch" : "guide.relicforge.scene.none";
        c.clip(rx, capY, rw, y + sh - capY);
        c.paragraph(text, rx, capY, rw, played ? Draw.TEXT : Draw.MUTED, 0.75f);
        c.unclip();

        // Under it: the controls and the bar.
        int by = y + sh + 2;
        if (played) {
            int bx = x;
            // A pixel between buttons, so a lit edge never runs into its neighbour's.
            button(c, bx, by, 2, paused ? "play" : "pause");
            button(c, bx + 15, by, 3, "restart");
            button(c, bx + 30, by, 6, "=<");
            button(c, bx + 45, by, 7, "=>");
            int barX = bx + 61, barW = SCENE_W - 61 - 33;
            bar = new int[]{barX - originX, by + 4 - originY, barW, 4};
            Draw.box(c, barX, by + 4, barW, 4, Draw.TRACK, Draw.EDGE);
            int len = Math.max(1, scene.length());
            for (int k : scene.keyframes()) {
                int kx = barX + (int) Math.round(k / (double) len * (barW - 1));
                c.fill(kx, by + 2, kx + 1, by + 10, Draw.EDGE);
            }
            int fill = (int) Math.round(Math.min(1, scene.time() / (double) len) * (barW - 2));
            if (fill > 0) c.fill(barX + 1, by + 5, barX + 1 + fill, by + 7, Draw.BRASS);
            int hx = barX + 1 + fill;
            c.fill(hx - 1, by + 2, hx + 1, by + 10, Draw.BRASS_LIGHT);
            button(c, x + SCENE_W - 29, by, 4, "back");
            button(c, x + SCENE_W - 14, by, 5, "round");
        }
    }

    /** No player here: the build turning, and how to see the scene in the world. */
    private void fallback(Canvas c, String id, int x, int y, int w, int h, float partial) {
        if (id.startsWith("awl_")) {
            // Runic Awling: the guide's own drawings of the same thing (the slate, the array at work, a first writ cut and run).
            if (stand == null || !standFor.equals(id)) {
                stand = switch (id) {
                    case "awl_array" -> new ArrayDemo();
                    case "awl_carve" -> new SlateDemo();
                    case "awl_channels" -> new WorksPlans(WorksPlans.Plan.ORE);
                    case "awl_conduits" -> new WorksPlans(WorksPlans.Plan.POWER);
                    case "awl_gather", "awl_filter", "awl_split" -> new WorksPlans(WorksPlans.Plan.ORE);
                    case "awl_cistern" -> new WorksPlans(WorksPlans.Plan.POWER);
                    case "awl_sorter" -> new QuillDemo(QuillDemo.RUN);
                    case "awl_counter" -> new QuillDemo(QuillDemo.COUNT);
                    case "awl_coil" -> new QuillDemo(QuillDemo.COIL);
                    case "awl_memory" -> new QuillDemo(QuillDemo.MEMORY);
                    case "awl_signal" -> new QuillDemo(QuillDemo.SIGNALS);
                    default -> new QuillDemo(QuillDemo.FIRST);
                };
                standFor = id;
            }
            stand.draw(c, x, y, w, h, partial);
            return;
        }
        if (id.startsWith("frame_")) {
            // rf800: a machine's frame: the guide's own turning model of it.
            if (stand == null || !standFor.equals(id)) {
                com.jams.relicforge.core.rune.works.ModuleKind kind = com.jams.relicforge.core.rune.works.ModuleKind.byId(id.substring(6));
                stand = kind == null ? null : new ShapeModels(List.of(kind));
                standFor = id;
            }
            if (stand != null) stand.draw(c, x, y, w, h, partial);
            return;
        }
        if (!id.equals("foundry") && !id.startsWith("build_")) return;
        StationViewer.Example ex = id.equals("foundry") ? FoundryBuild.build() : StationViewer.example(id.substring(6), BuildDemo.GRADE);
        StationViewer.draw(c, ex, x, y, w, h, ((ticks + partial) / 480.0) * Math.PI * 2 + 0.8, null, ticks + partial);
    }

    /** The picture standing in for a scene that can't play (ticked with the page). */
    private Visual stand;
    private String standFor = "";

    private void arrow(Canvas c, int x, int y, String label, int what) {
        boolean over = c.hovering(x, y, 11, 11);
        Draw.box(c, x, y, 11, 11, over ? Draw.INSET : Draw.CARD, over ? Draw.BRASS_LIGHT : Draw.EDGE);
        Draw.centred(c, label, x + 6, y + 2, over ? Draw.BRASS_LIGHT : Draw.BRASS);
        buttons.add(new int[]{x - originX, y - originY, 11, 11, what});
    }

    /** A small control: a label, or a drawn mark ("play", "pause", "restart"). */
    private void button(Canvas c, int x, int y, int what, String label) {
        boolean over = c.hovering(x, y, 12, 12);
        int ink = over ? Draw.BRASS_LIGHT : Draw.BRASS;
        Draw.box(c, x, y, 12, 12, over ? Draw.INSET : Draw.CARD, over ? Draw.BRASS_LIGHT : Draw.EDGE);
        switch (label) {
            case "play" -> {
                for (int i = 0; i < 4; i++) c.fill(x + 4 + i, y + 2 + i, x + 5 + i, y + 10 - i, ink);
            }
            case "pause" -> {
                c.fill(x + 3, y + 3, x + 5, y + 9, ink);
                c.fill(x + 7, y + 3, x + 9, y + 9, ink);
            }
            case "restart" -> {
                c.fill(x + 3, y + 3, x + 4, y + 9, ink);
                for (int i = 0; i < 4; i++) c.fill(x + 8 - i, y + 2 + i, x + 9 - i, y + 10 - i, ink);
            }
            case "round", "back" -> {
                // A hooked arrow over the top, its head pointing down: right for a quarter turn round, left for back.
                boolean right = label.equals("round");
                int near = right ? x + 3 : x + 8, far = right ? x + 8 : x + 3;
                c.fill(Math.min(near, far), y + 3, Math.max(near, far) + 1, y + 4, ink);
                c.fill(near, y + 3, near + 1, y + 7, ink);
                c.fill(far, y + 3, far + 1, y + 8, ink);
                c.fill(far - 2, y + 7, far + 3, y + 8, ink);
                c.fill(far - 1, y + 8, far + 2, y + 9, ink);
            }
            default -> Draw.centred(c, label, x + 6, y + 2, ink);
        }
        buttons.add(new int[]{x - originX, y - originY, 12, 12, what});
    }
}
