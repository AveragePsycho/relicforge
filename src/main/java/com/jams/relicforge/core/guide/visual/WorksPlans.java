package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;

import java.util.List;

/**
 * Example works as running plans (Runeworks step 6, rf356): modules seen from above as inscribed stones in their own
 * colours, chests, and the grooves between them, with the work flowing along. Channels carry items (each stage's item
 * slides along to the next module), troughs carry fluids, conduits carry Mana as travelling sparks, and the modules
 * pulse as the work reaches them, the way their frames do in the world. Hovering a module or chest says what it does in
 * this plan. They're examples to copy, not layouts the game checks.
 */
public final class WorksPlans extends Anim {
    /** Which plan a page shows. */
    public enum Plan { ORE, POWER, BREW, REROLL, FIELD, GRAND }

    private enum Carry { ITEM, FLUID, MANA }

    /**
     * A module ({@code kind}) or a chest ({@code kind} null, holding {@code icon}) at ({@code x}, {@code y}) on the
     * page; {@code label} names it under its box, {@code tip} says what it does here.
     */
    private record Node(ModuleKind kind, int x, int y, String label, Icon icon, String tip) {}

    /**
     * A groove from node {@code from} to node {@code to} (or, when -1, into another groove at the last bend) through
     * {@code via} (pairs of x, y), carrying {@code icon}
     * (items), {@code colour} (fluid) or Mana; {@code tag} labels the port it leaves by, or null.
     */
    private record Link(int from, int to, int[] via, Carry carry, Icon icon, int colour, String tag) {}

    private static final int BOX = 20, SPACING = 22;
    private static final float SPEED = 0.9f;
    private static final int GROOVE = 0xFF120D09, GROOVE_EDGE = 0xFF5A4630, STONE = 0xFF3A3430, STONE_EDGE = 0xFF6A625A;
    private static final int BREW = 0xFFB070E0, WATER = 0xFF4A86E8;

    private final Plan plan;
    private final List<Node> nodes;
    private final List<Link> links;

    public WorksPlans(Plan plan) {
        this.plan = plan;
        this.nodes = nodes(plan);
        this.links = links(plan);
    }

    // --- The plans -----------------------------------------------------------------------------------

    private static String tip(Plan p, String n) {
        return "guide.relicforge.ui.works.plan." + p.name().toLowerCase() + "." + n;
    }

    private static Node module(Plan p, ModuleKind k, int x, int y, String tip) {
        return new Node(k, x, y, "rune.relicforge.name." + k.id, null, tip(p, tip));
    }

    private static Node chest(Plan p, int x, int y, Icon icon, String name) {
        return new Node(null, x, y, tip(p, name + ".name"), icon, tip(p, name));
    }

    private static Icon grit(String stage) {
        return Icon.of(stage).detail("minecraft:iron_ingot");
    }

    private static List<Node> nodes(Plan p) {
        return switch (p) {
            case ORE -> List.of(
                    chest(p, 14, 46, Icon.of("minecraft:raw_iron"), "ore"),                       // 0
                    module(p, ModuleKind.CRUSH, 56, 46, "crush"),                                 // 1
                    module(p, ModuleKind.WASH, 98, 46, "wash"),                                   // 2
                    module(p, ModuleKind.CAULDRON, 142, 46, "cauldron"),                          // 3
                    module(p, ModuleKind.KILN, 186, 46, "kiln"),                                  // 4
                    chest(p, 230, 46, Icon.of("minecraft:iron_ingot"), "ingots"),                // 5
                    module(p, ModuleKind.SIFT, 98, 96, "sift"),                                   // 6
                    chest(p, 142, 96, Icon.of("minecraft:flint"), "byproducts"),                 // 7
                    chest(p, 142, 22, Icon.of("blight_ichor"), "ichor"));                          // 8
            case POWER -> List.of(
                    chest(p, 16, 52, Icon.shard("rare", 1), "fuel"),                              // 0
                    module(p, ModuleKind.KILN, 66, 52, "kiln"),                                   // 1
                    module(p, ModuleKind.CISTERN, 128, 52, "cistern"),                            // 2
                    module(p, ModuleKind.CRUSH, 206, 14, "crush"),                                // 3
                    module(p, ModuleKind.WASH, 206, 52, "wash"),                                  // 4
                    module(p, ModuleKind.PRESS, 206, 90, "press"));                              // 5
            case BREW -> List.of(
                    chest(p, 28, 60, Icon.of("minecraft:blaze_powder"), "reagents"),              // 0
                    module(p, ModuleKind.CAULDRON, 76, 60, "cauldron"),                           // 1
                    module(p, ModuleKind.STILL, 126, 60, "still"),                                // 2
                    module(p, ModuleKind.MOULD, 174, 60, "mould"),                                // 3
                    chest(p, 226, 60, Icon.brew(AlchemyArt.SAMPLE_QUICK, false), "flasks"),      // 4
                    chest(p, 174, 22, Icon.of("minecraft:glass_bottle"), "bottles"));           // 5
            case REROLL -> List.of(
                    chest(p, 16, 52, Icon.artifact("blade", "iron", "rare"), "gear"),             // 0
                    module(p, ModuleKind.ETCHER, 104, 52, "etcher"),                              // 1
                    chest(p, 104, 22, Icon.shard("rare", 4), "shards"),                            // 2
                    chest(p, 216, 26, Icon.artifact("blade", "iron", "rare"), "keep"));           // 3
            case FIELD -> List.of(
                    module(p, ModuleKind.BORE, 22, 26, "bore"),                                   // 0
                    module(p, ModuleKind.CRUSH, 66, 26, "crush"),                                 // 1
                    chest(p, 106, 26, grit("grit"), "grit"),                                      // 2
                    module(p, ModuleKind.REAPER, 150, 26, "reaper"),                              // 3
                    module(p, ModuleKind.MILL, 192, 26, "mill"),                                  // 4
                    chest(p, 232, 26, Icon.of("minecraft:sugar"), "sugar"));                     // 5
            // rf416: a grand site, a Kernel Reactor's Mana run through a Cistern to three grand works.
            case GRAND -> List.of(
                    module(p, ModuleKind.REACTOR, 24, 24, "reactor"),                             // 0
                    chest(p, 24, 88, Icon.of("minecraft:packed_ice"), "ice"),                     // 1
                    module(p, ModuleKind.CISTERN, 84, 60, "cistern"),                             // 2
                    module(p, ModuleKind.BREACH, 150, 24, "breach"),                              // 3
                    chest(p, 216, 24, Icon.of("facsimile_plate"), "salvage"),                     // 4
                    module(p, ModuleKind.QUICKENING, 150, 88, "quickening"),                      // 5
                    module(p, ModuleKind.GARDEN, 216, 60, "garden"));                             // 6
        };
    }

    private static Link items(int from, int to, Icon icon, int... via) {
        return new Link(from, to, via, Carry.ITEM, icon, 0, null);
    }

    private static List<Link> links(Plan p) {
        return switch (p) {
            case ORE -> List.of(
                    items(0, 1, Icon.of("minecraft:raw_iron")),
                    items(1, 2, grit("grit")),
                    items(2, 3, grit("washed_grit")),
                    items(3, 4, grit("pure_dust")),
                    items(4, 5, Icon.of("minecraft:iron_ingot")),
                    items(2, 6, grit("slurry")),
                    items(6, 7, Icon.of("minecraft:flint")),
                    items(8, 3, Icon.of("blight_ichor")));
            case POWER -> List.of(
                    items(0, 1, Icon.shard("rare", 1)),
                    new Link(1, 2, new int[0], Carry.MANA, null, 0, null),
                    new Link(2, 3, new int[] {168, 52, 168, 14}, Carry.MANA, null, 0, null),
                    new Link(2, 4, new int[0], Carry.MANA, null, 0, null),
                    new Link(2, 5, new int[] {168, 52, 168, 90}, Carry.MANA, null, 0, null));
            case BREW -> List.of(
                    items(0, 1, Icon.of("minecraft:blaze_powder")),
                    new Link(1, 2, new int[0], Carry.FLUID, null, BREW, null),
                    new Link(2, 3, new int[0], Carry.FLUID, null, Draw.lerp(BREW, 0xFFF0D8FF, 0.35), null),
                    items(3, 4, Icon.brew(AlchemyArt.SAMPLE_QUICK, false)),
                    items(5, 3, Icon.of("minecraft:glass_bottle")));
            case REROLL -> List.of(
                    items(0, 1, Icon.artifact("blade", "iron", "rare")),
                    items(2, 1, Icon.shard("rare", 1)),
                    new Link(1, 3, new int[] {160, 52, 160, 26}, Carry.ITEM, Icon.artifact("blade", "iron", "rare"), 0,
                            "rune.relicforge.name.appraise"),
                    // The misses go round again: out of the Etcher's foot and back into its intake.
                    new Link(1, -1, new int[] {104, 100, 60, 100, 60, 52}, Carry.ITEM, Icon.artifact("blade", "iron", "uncommon"), 0,
                            "rune.relicforge.name.cull"));
            case FIELD -> List.of(
                    items(0, 1, Icon.of("minecraft:raw_iron")),
                    items(1, 2, grit("grit")),
                    items(3, 4, Icon.of("minecraft:sugar_cane")),
                    items(4, 5, Icon.of("minecraft:sugar")));
            case GRAND -> List.of(
                    items(1, 0, Icon.of("minecraft:packed_ice")),
                    new Link(0, 2, new int[] {54, 24, 54, 60}, Carry.MANA, null, 0, null),
                    new Link(2, 3, new int[] {117, 60, 117, 24}, Carry.MANA, null, 0, null),
                    new Link(2, 5, new int[] {117, 60, 117, 88}, Carry.MANA, null, 0, null),
                    new Link(2, 6, new int[0], Carry.MANA, null, 0, null),
                    items(3, 4, Icon.of("facsimile_plate")));
        };
    }

    // --- Drawing -------------------------------------------------------------------------------------

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        drawGround(c, x, y, t);
        for (Link l : links) groove(c, x, y, l);
        for (Link l : links) flow(c, x, y, l, t);
        for (int i = 0; i < nodes.size(); i++) node(c, x, y, nodes.get(i), i, t);
        for (Link l : links) {
            if (l.tag == null) continue;
            int[] pts = points(l);
            Draw.pill(c, l.tag, x + (pts[2] + pts[4]) / 2, y + (pts[3] + pts[5]) / 2 - 4, l.tag.endsWith("cull") ? Draw.BAD : Draw.GOOD);
        }
        // The ore plan's Extras chest sits at the bottom right, where the key goes: its key starts from the bottom left
        // corner instead (ScreenLayoutTest found the two labels on top of each other).
        legend(c, x, y + h - 9, plan == Plan.ORE ? legendWidth(c) + 2 : w);
    }

    /** How wide the key along the bottom is: each groove's swatch, name and gap, as {@link #key} lays them. */
    private int legendWidth(Canvas c) {
        int total = 0;
        for (String name : legendNames()) total += c.width(name) + 2 + 14 + 8;
        return total - 8;
    }

    private List<String> legendNames() {
        boolean fluid = false, mana = false, item = false;
        for (Link l : links) {
            fluid |= l.carry == Carry.FLUID;
            mana |= l.carry == Carry.MANA;
            item |= l.carry == Carry.ITEM;
        }
        List<String> out = new java.util.ArrayList<>();
        if (mana) out.add("rune.relicforge.name.conduit");
        if (fluid) out.add("rune.relicforge.name.trough");
        if (item) out.add("rune.relicforge.name.channel");
        return out;
    }

    /** What lies under a plan: a Bore's shaft and a Reaper's field, the fire under a brewing Cauldron. */
    private void drawGround(Canvas c, int x, int y, float t) {
        if (plan == Plan.FIELD) {
            // The Bore's shaft: stone below it, cleared deeper and deeper, then refilled as the cycle starts again.
            int sx = x + 14, top = y + 50, rows = 6;
            int dug = (int) ((t / 30) % (rows + 2));
            for (int r = 0; r < rows; r++) {
                int ry = top + r * 10;
                c.fill(sx - 6, ry, sx + 22, ry + 10, 0xFF5E5A56);
                Draw.outline(c, sx - 6, ry, 28, 10, 0xFF3A3632);
                if (r < dug) c.fill(sx + 2, ry, sx + 14, ry + 10, 0xFF0E0A07);
            }
            if (dug > 0 && dug <= rows) {
                // Rings spinning at the block it's breaking.
                int by = top + (dug - 1) * 10 + 5;
                double s = Math.sin(t * 0.6);
                Draw.line(c, sx + 8 - 6 * s, by - 3, sx + 8 + 6 * s, by + 3, Draw.alpha(0xFF000000 | FrameGlyphs.colour(ModuleKind.BORE), 0.9), 1);
            }
            // The Reaper's field of cane: cut down a row at a time, growing back.
            int fx = x + 128, fy = y + 50;
            for (int col = 0; col < 7; col++) {
                for (int row = 0; row < 3; row++) {
                    int px = fx + col * 14, py = fy + row * 22;
                    c.fill(px, py + 14, px + 12, py + 18, 0xFF6A4628);
                    float age = (t + (col * 3 + row) * 17) % 140;
                    int tall = age < 10 ? 2 : (int) Math.min(14, 2 + (age - 10) / 6);
                    c.fill(px + 5, py + 14 - tall, px + 7, py + 14, 0xFF8FC85A);
                    if (age < 6) Draw.sparkle(c, px + 6, py + 8, 3, Draw.alpha(0xFF000000 | FrameGlyphs.colour(ModuleKind.REAPER), 1 - age / 6));
                }
            }
        }
        if (plan == Plan.BREW || plan == Plan.ORE) {
            Node n = nodes.get(plan == Plan.BREW ? 1 : 3);
            // Fire under the Cauldron keeps it warm.
            for (int k = 0; k < 3; k++) {
                float ph = ((t + k * 7) % 21) / 21f;
                Draw.disc(c, x + n.x - 6 + k * 6, y + n.y + BOX / 2 + 2 - ph * 3, 2.2 - ph, Draw.alpha(0xFFE8742C, 1 - ph));
            }
        }
    }

    /** A link's route on the page: the from node's centre, its bends, the to node's centre. */
    private int[] points(Link l) {
        Node a = nodes.get(l.from);
        int[] out = new int[l.via.length + (l.to < 0 ? 2 : 4)];
        out[0] = a.x;
        out[1] = a.y;
        System.arraycopy(l.via, 0, out, 2, l.via.length);
        if (l.to >= 0) {
            out[out.length - 2] = nodes.get(l.to).x;
            out[out.length - 1] = nodes.get(l.to).y;
        }
        return out;
    }

    private void groove(Canvas c, int x, int y, Link l) {
        int[] p = points(l);
        for (int i = 0; i + 3 < p.length; i += 2) {
            double x0 = x + p[i], y0 = y + p[i + 1], x1 = x + p[i + 2], y1 = y + p[i + 3];
            switch (l.carry) {
                case ITEM -> {
                    Draw.line(c, x0, y0, x1, y1, GROOVE_EDGE, 5);
                    Draw.line(c, x0, y0, x1, y1, GROOVE, 3);
                }
                case FLUID -> {
                    Draw.line(c, x0, y0, x1, y1, GROOVE_EDGE, 5);
                    Draw.line(c, x0, y0, x1, y1, Draw.alpha(l.colour, 0.55), 3);
                }
                case MANA -> Draw.line(c, x0, y0, x1, y1, Draw.alpha(Draw.MANA, 0.35), 1);
            }
        }
    }

    /** What's moving along a link: items riding the channel, fluid running, Mana sparks. */
    private void flow(Canvas c, int x, int y, Link l, float t) {
        int[] p = points(l);
        double len = 0;
        for (int i = 0; i + 3 < p.length; i += 2) len += Math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1]);
        double gap = l.carry == Carry.ITEM ? SPACING : l.carry == Carry.MANA ? 9 : 6;
        double speed = l.carry == Carry.MANA ? SPEED * 2.2 : SPEED;
        double head = (t * speed) % gap;
        for (double d = head; d < len; d += gap) {
            // Hidden inside the boxes at either end.
            if (d < BOX / 2.0 + 2 || (l.to >= 0 && d > len - BOX / 2.0 - 2) || (l.to < 0 && d > len - 6)) continue;
            double[] at = along(p, d);
            double px = x + at[0], py = y + at[1];
            switch (l.carry) {
                case ITEM -> c.iconQuiet(l.icon, (int) Math.round(px - 5), (int) Math.round(py - 5), 0.625f);
                case FLUID -> c.fill((int) px - 1, (int) py - 1, (int) px + 1, (int) py + 1, Draw.lerp(l.colour, Draw.WHITE, 0.45));
                case MANA -> {
                    Draw.disc(c, px, py, 2.2, Draw.alpha(Draw.MANA, 0.45));
                    c.fill((int) px, (int) py, (int) px + 1, (int) py + 1, 0xFFCFE2FF);
                }
            }
        }
    }

    private static double[] along(int[] p, double d) {
        for (int i = 0; i + 3 < p.length; i += 2) {
            double seg = Math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1]);
            if (d <= seg || i + 4 >= p.length) {
                double k = seg == 0 ? 0 : Math.min(1, d / seg);
                return new double[] {p[i] + (p[i + 2] - p[i]) * k, p[i + 1] + (p[i + 3] - p[i + 1]) * k};
            }
            d -= seg;
        }
        return new double[] {p[0], p[1]};
    }

    private void node(Canvas c, int x, int y, Node n, int i, float t) {
        int bx = x + n.x - BOX / 2, by = y + n.y - BOX / 2;
        if (n.kind == null) {
            chest(c, bx + 2, by + 3, BOX - 4);
            c.iconQuiet(n.icon, bx + 6, by + 6, 0.5f);
        } else {
            int colour = 0xFF000000 | FrameGlyphs.colour(n.kind);
            // The work reaches each module in turn: its cuts pulse a beat after the one before.
            double wave = Math.pow(Math.max(0, Math.cos((t / 20.0 - i * 0.18) * Math.PI * 2)), 6);
            double glow = 0.5 + 0.5 * wave;
            Draw.disc(c, x + n.x, y + n.y, BOX * 0.75, Draw.alpha(colour, 0.12 + 0.18 * wave));
            Draw.box(c, bx, by, BOX, BOX, STONE, STONE_EDGE);
            for (double[] s : FrameGlyphs.face(n.kind.ordinal() * 31L + 7, FrameGlyphs.Edges.ALL, 1)) {
                Draw.line(c, bx + s[0] * BOX, by + s[1] * BOX, bx + s[2] * BOX, by + s[3] * BOX, Draw.alpha(colour, glow), 1);
            }
            if (n.kind == ModuleKind.CISTERN) {
                // How full: rising with the Kiln's Mana, drawn down by the modules.
                double fill = 0.45 + 0.35 * Math.sin(t / 50.0);
                int top = by + BOX - 2 - (int) ((BOX - 4) * fill);
                c.fill(bx + BOX + 2, top, bx + BOX + 5, by + BOX - 2, Draw.MANA);
                Draw.outline(c, bx + BOX + 1, by + 1, 5, BOX - 2, STONE_EDGE);
            }
            if (n.kind == ModuleKind.KILN) {
                for (int k = 0; k < 3; k++) {
                    float ph = ((t + k * 9) % 27) / 27f;
                    Draw.disc(c, x + n.x + Math.sin(t * 0.1 + k) * 2, by - 2 - ph * 8, 1.8, Draw.alpha(0xFFE8742C, 0.7 * (1 - ph)));
                }
            }
        }
        // Along the top, a node's name goes over it, out of the way of what it feeds below.
        boolean over = n.kind == null && n.y < 24;
        Draw.centred(c, n.label, x + n.x, over ? by - 11 : by + BOX + 2, n.kind == null ? Draw.MUTED : Draw.TEXT);
        c.tip(bx - 2, over ? by - 12 : by - 2, BOX + 4, BOX + 14, n.tip);
    }

    private static void chest(Canvas c, int x, int y, int s) {
        int h = s - 2;
        c.fill(x, y, x + s, y + h, 0xFF8A5A2C);
        c.fill(x, y + h / 3, x + s, y + h / 3 + 1, 0xFF4A2E16);
        Draw.outline(c, x, y, s, h, 0xFF4A2E16);
    }

    /** What each groove carries, along the bottom. */
    private void legend(Canvas c, int x, int y, int w) {
        boolean fluid = false, mana = false, item = false;
        for (Link l : links) {
            fluid |= l.carry == Carry.FLUID;
            mana |= l.carry == Carry.MANA;
            item |= l.carry == Carry.ITEM;
        }
        int lx = x + w;
        if (mana) lx = key(c, lx, y, "rune.relicforge.name.conduit", Carry.MANA);
        if (fluid) lx = key(c, lx, y, "rune.relicforge.name.trough", Carry.FLUID);
        if (item) key(c, lx, y, "rune.relicforge.name.channel", Carry.ITEM);
    }

    private static int key(Canvas c, int right, int y, String name, Carry carry) {
        int tw = c.width(name);
        int x = right - tw - 2;
        c.text(name, x, y, Draw.MUTED);
        int sx = x - 14;
        switch (carry) {
            case ITEM -> {
                c.fill(sx, y + 2, sx + 10, y + 7, GROOVE_EDGE);
                c.fill(sx, y + 3, sx + 10, y + 6, GROOVE);
            }
            case FLUID -> {
                c.fill(sx, y + 2, sx + 10, y + 7, GROOVE_EDGE);
                c.fill(sx, y + 3, sx + 10, y + 6, Draw.alpha(WATER, 0.7));
            }
            case MANA -> {
                c.fill(sx, y + 4, sx + 10, y + 5, Draw.alpha(Draw.MANA, 0.5));
                c.fill(sx + 4, y + 3, sx + 6, y + 6, Draw.MANA);
            }
        }
        return sx - 8;
    }
}
