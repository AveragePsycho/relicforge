import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.GuardianModels;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Model sheets for the three ring guardians (archivist-inside-design.md G6A), drawn from the game's own meshes
 * ({@link GuardianModels} into a {@link CellMesh}): tissue lit as the game lights an entity (two fixed lights over a 0.4
 * floor), the lattice at full brightness with a bloom round it, membranes see-through and sorted back to front, planar
 * shadows on the floor, a player for scale. Soft additive sprites stand in for the Lodestone effects the fights would
 * use (shockwaves, the gaze cone, Font pours, ink burns); the captions name them. Standalone: no scene tools needed.
 * Run: tools/inside_preview/guardians.sh [outDir] (writes guardian-phagocyte.png, guardian-curator.png,
 * guardian-scrivener.png, guardians-lineup.png).
 */
public class GuardianSheet {
    static final int SS = 2;
    static final float[] L0 = n3(0.2f, 1, -0.7f), L1 = n3(-0.2f, 1, 0.7f), SUN = n3(0.35f, 1, 0.45f);
    static final CellMesh MESH = new CellMesh();

    // the scene: quads in the world, lit: 4 x (x y z r g b a) + kind (0 solid, 1 see-through, 2 glow) + caster
    static final List<float[]> QUADS = new ArrayList<>();
    /** Effects: kind (0 glow ball), x y z, radius, r g b, strength. */
    static final List<float[]> FX = new ArrayList<>();
    static float bx0, by0, bz0, bx1, by1, bz1;
    static boolean track;

    // ---- the ring's look
    static int ring = 1;
    static float[] skyTop, skyLow;

    public static void main(String[] a) throws Exception {
        String out = a.length > 0 ? a[0] : "build/inside_preview";
        new File(out).mkdirs();
        String only = a.length > 1 ? a[1] : "";
        if (only.isEmpty() || only.equals("phagocyte")) phagocyteSheet(out + "/guardian-phagocyte.png");
        if (only.isEmpty() || only.equals("curator")) curatorSheet(out + "/guardian-curator.png");
        if (only.isEmpty() || only.equals("scrivener")) scrivenerSheet(out + "/guardian-scrivener.png");
        if (only.isEmpty() || only.equals("lineup")) lineup(out + "/guardians-lineup.png");
    }

    // ---- the sheets ----------------------------------------------------------------------------------------------

    static final int SW = 1500, VIEW_H = 500, POSE_W = 750, POSE_H = 450, CAP_H = 168;

    static void phagocyteSheet(String out) throws Exception {
        setRing(1);
        BufferedImage sheet = sheet();
        Graphics2D g = sheet.createGraphics();
        float t = 437;
        String[] views = {"front", "side", "three-quarter"};
        float[][] cams = {{0, 8}, {90, 8}, {38, 20}};
        for (int v = 0; v < 3; v++) {
            begin();
            track = true;
            GuardianModels.phagocyte(m(), t, 0, 0, 0, 0, 0, 7);
            add(0, 0, 0, 0);
            person(0x8F3A3A, 0, 0);
            add(4.3f, 0, 1.2f, (float) Math.PI * 0.85f);
            track = false;
            BufferedImage img = renderFit(SW / 3, VIEW_H, cams[v][0], cams[v][1], 30, 1.08f);
            tagWorld(img, v == 1 ? "player" : "player (1.8)", 4.3f, -0.1f, 1.2f);
            label(img, "Phagocyte, " + views[v] + " at rest");
            g.drawImage(img, v * SW / 3, 0, null);
        }
        // the four moves
        int y = VIEW_H;
        // 1: rolling charge at a player
        begin();
        float roll = 2.4f;
        GuardianModels.phagocyte(m(), t, roll, 1, 0, 0, 0, 7);
        add(-2.5f, 0, 0, (float) Math.PI / 2);
        person(0x3A5A8F, 1, 0.4f);
        add(4.8f, 0, 0.6f, -(float) Math.PI / 2 + 0.4f);
        battery(-9, -7);
        for (int k = 0; k < 9; k++) fx(-6.2f - k * 0.65f, 0.3f + 0.25f * (k % 2), (k % 3 - 1) * 1.1f, 0.55f, 0.85f, 0.7f, 0.55f, 0.4f);
        for (int k = 0; k < 5; k++) fx(-5.8f - k * 1.1f, 0.25f, 2.2f - k * 0.3f, 0.3f, 0.3f, 0.6f, 1, 0.3f);
        BufferedImage img = render(POSE_W, POSE_H, 0.5f, 4.0f, 17.5f, 0.0f, 2.6f, 0, 50);
        tagWorld(img, "rolling: rings spin, each lagging the last", -2.5f, -0.4f, 3.6f);
        label(img, "charge: it rolls along the band, pseudopods tucked in");
        g.drawImage(img, 0, y, null);
        // 2: rearing for a slam
        begin();
        GuardianModels.phagocyte(m(), t, 0, 0, 0.42f, 0, 0, 7);
        add(0, 0, 0, -0.5f);
        person(0x3A8F5A, 0, 0);
        add(3.2f, 0, 3.6f, (float) Math.PI + 0.9f);
        img = render(POSE_W, POSE_H, 13.0f, 5.0f, 17.5f, 0.6f, 4.4f, 0.5f, 50);
        tagWorld(img, "rearing: up and back, pods lifted", -3.5f, 8.6f, 0);
        label(img, "slam, wind-up: it rears up off the floor (iris shut)");
        g.drawImage(img, POSE_W, y, null);
        // 3: the slam and the iris open
        begin();
        GuardianModels.phagocyte(m(), t, 0, 0, 0.7f, 1, 0, 7);
        add(0, 0, 0, -0.4f);
        person(0x8F3A3A, 3, 0);
        add(1.7f, 0, 5.4f, (float) Math.PI - 0.1f);
        for (int k = 0; k < 40; k++) {
            float an = k * (float) Math.PI * 2 / 40;
            fx((float) Math.cos(an) * 5.2f, 0.15f, (float) Math.sin(an) * 5.2f, 0.4f, 0.7f, 0.85f, 1, 0.22f);
        }
        float[] irisAt = {(float) Math.sin(-0.4f) * 3.2f, 3.0f, (float) Math.cos(-0.4f) * 3.2f};
        fx(irisAt[0], irisAt[1], irisAt[2], 1.6f, 0.35f, 0.65f, 1, 0.35f);
        img = render(POSE_W, POSE_H, 5.5f, 4.8f, 15.5f, 0.6f, 2.6f, 0.8f, 50);
        tagWorld(img, "iris open: the weak point", irisAt[0] - 1.3f, irisAt[1] + 1.4f, irisAt[2]);
        tagWorld(img, "shockwave ring (Lodestone)", 4.5f, 0.1f, 2.6f);
        label(img, "slam: it squashes into the floor, its skirt splays; the iris shield slides back");
        g.drawImage(img, 0, y + POSE_H, null);
        // 4: swallowing
        begin();
        GuardianModels.phagocyte(m(), t, 0, 0, 0, 0, 1, 7);
        add(0, 0, 0, 0.45f);
        float cs = (float) Math.cos(0.45f), sn = (float) Math.sin(0.45f);
        person(0x3A5A8F, 4, 1.2f);
        float hx = GuardianModels.HELD_X * cs + GuardianModels.HELD_Z * sn, hz = -GuardianModels.HELD_X * sn + GuardianModels.HELD_Z * cs;
        add(hx, GuardianModels.HELD_Y, hz, 0.45f + (float) Math.PI);
        person(0x8F3A3A, 5, 0);
        add(3.6f, 0, 5.0f, (float) Math.PI + 0.6f);
        img = render(POSE_W, POSE_H, 4.5f, 4.6f, 15.0f, 0.9f, 2.8f, 0.8f, 50);
        tagWorld(img, "swallowed: fights the nucleus inside", hx - 0.6f, GuardianModels.HELD_Y + 2.6f, hz + 1.5f);
        label(img, "swallow: front pods grab and drag a player in through the iris");
        g.drawImage(img, POSE_W, y + POSE_H, null);
        caption(g, VIEW_H + 2 * POSE_H, new String[] {
                "THE PHAGOCYTE, ring one (G6A). A shell 6.8 across and 6.9 tall (8.7 wide with its pods planted): seven rings of the Archivist's plate (gold, tarnished, the Blight's with lit seams and shards), hubs on the roll axis,",
                "round a see-through engulfer: membrane, box nucleus with four lashes, vacuoles. The front plates make up the iris shield: dark petals in a gold rim. Four plate pseudopods use FABRIK to reach, plant, grab and drag.",
                "Animation inputs: roll (radians; each ring lags the last and a swell runs round each ring), charge (leans in, stretches, tucks pods), slam (rear 0-0.45, drop, squash at 0.68, recover),",
                "iris (petals slide back under the rim, lit lips), swallow (reach 0-0.5, then drag to HELD_X/Y/Z). Weak points: the open iris outside; the nucleus inside, for whoever is swallowed.",
                "Lodestone: a dust trail when rolling, a blue-white shockwave ring on the slam, a lattice glow from the open iris, motes round the nucleus. Swallowed players see the inside lit by the nucleus."});
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println(out);
    }

    static void curatorSheet(String out) throws Exception {
        setRing(2);
        BufferedImage sheet = sheet();
        Graphics2D g = sheet.createGraphics();
        float t = 437;
        String[] views = {"front", "side", "three-quarter"};
        float[][] cams = {{0, 6}, {90, 6}, {40, 14}};
        for (int v = 0; v < 3; v++) {
            begin();
            track = true;
            GuardianModels.curator(m(), t, 0.35f, 0, 0, 0, 0, 0, 7);
            add(0, 0, 0, 0);
            person(0x8F3A3A, 0, 0);
            add(2.4f, 0, 2.2f, (float) Math.PI * 0.85f);
            track = false;
            if (v != 1) shelves(-6, 6, -1, 0);
            else shelves(-1.6f, 1.6f, -1, 0);
            BufferedImage img = renderFit(SW / 3, VIEW_H, cams[v][0], cams[v][1], 30, 1.04f);
            tagWorld(img, "player", 2.4f, -0.1f, 2.2f);
            label(img, "Curator, " + views[v] + " at rest (reading)");
            g.drawImage(img, v * SW / 3, 0, null);
        }
        int y = VIEW_H;
        // 1: high on its ladder, reaching, looking at a player pouring: silenced
        begin();
        GuardianModels.curator(m(), t, 0.95f, 1, 0, 0, 0, 0.6f, 7);
        add(0, 0, 0, 0);
        person(0x3A8F5A, 2, 0);
        add(3.4f, 0, 5.2f, (float) Math.PI + 0.5f);
        shelves(-10, 10, -1, 0);
        battery2(5.8f, 3.6f);
        float[] lens = {1.2f, 7.4f, 1.4f};
        for (int k = 0; k <= 12; k++) {
            float u = k / 12f;
            fx(lerp(lens[0], 3.4f, u), lerp(lens[1], 1.2f, u), lerp(lens[2], 5.2f, u), 0.2f + 1.0f * u, 0.55f, 0.75f, 1, 0.16f);
        }
        fx(4.0f, 1.3f, 5.0f, 0.6f, 0.4f, 0.4f, 0.45f, 0.25f);
        BufferedImage img = render(POSE_W, POSE_H, 14.5f, 7.0f, 20.5f, 2.2f, 4.9f, 1.2f, 54);
        tagWorld(img, "its gaze silences the pour (Lodestone cone)", 3.0f, 3.3f, 4.6f);
        tagWorld(img, "high on the rail, top arms reaching", -0.5f, 9.4f, 0);
        label(img, "reach and look: top arms stretch out; where its lamp looks, pours fail");
        g.drawImage(img, 0, y, null);
        // 2: reshelving: the middle arms shove a shelf section along
        begin();
        GuardianModels.curator(m(), t, 0.25f, 0, 1, 0, 0, -0.3f, 7);
        add(0, 0, 0, 0);
        shelves(-10, -3.2f, -1, 0);
        shelves(3.2f, 10, -1, 0);
        shelves(-2.6f, 2.0f, -0.25f, 1);
        person(0x3A5A8F, 1, 0.3f);
        add(-4.2f, 0, 4.0f, 2.2f);
        for (int k = 0; k < 6; k++) fx(2.2f + 0.2f * k, 0.3f + 0.9f * k, -1.4f, 0.35f, 0.85f, 0.75f, 0.6f, 0.22f);
        img = render(POSE_W, POSE_H, 9.5f, 5.8f, 15.0f, -0.5f, 3.8f, -0.4f, 54);
        tagWorld(img, "a shelf section shoved out of line", 0, 6.6f, -2.0f);
        label(img, "reshelve: middle arms swing back and shove the stacks; the arena changes mid-fight");
        g.drawImage(img, POSE_W, y, null);
        // 3: throwing a book
        begin();
        GuardianModels.curator(m(), t, 0.6f, 0, 0, 0, 0.45f, 0.3f, 7);
        add(0, 0, 0, 0);
        shelves(-10, 10, -1, 0);
        person(0x8F3A3A, 1, 0.9f);
        add(4.4f, 0, 4.6f, (float) Math.PI + 0.3f);
        // a second book already in flight, its pages fluttering
        flyingBook(3.6f, 2.6f, 4.0f, t);
        for (int k = 1; k < 8; k++) fx(3.6f - 0.3f * k, 2.6f + 0.45f * k, 4.0f - 0.5f * k, 0.25f, 0.95f, 0.88f, 0.7f, 0.2f);
        img = render(POSE_W, POSE_H, 13.0f, 6.0f, 18.0f, 2.2f, 4.3f, 2.0f, 54);
        tagWorld(img, "wind-up: book drawn back overhead", 1.0f, 9.6f, -0.5f);
        tagWorld(img, "the last one in flight", 3.6f, 1.9f, 4.0f);
        label(img, "throw: the right top arm winds back and hurls books (let go at 0.62)");
        g.drawImage(img, 0, y + POSE_H, null);
        // 4: stunned, its drawer open
        begin();
        GuardianModels.curator(m(), t, 0.0f, 0, 0, 1, 0, 0, 7);
        add(0, 0, 0, 0);
        shelves(-10, 10, -1, 0);
        person(0x3A8F5A, 3, 0);
        add(-1.5f, 0, 3.3f, (float) Math.PI + 0.45f);
        for (int k = 0; k < 9; k++) fx(0.4f * (k % 3 - 1), 3.6f + 0.35f * (k / 3), 2.3f + 0.1f * k, 0.22f, 0.6f, 0.82f, 1, 0.3f);
        img = render(POSE_W, POSE_H, 4.5f, 8.0f, 11.5f, 0.0f, 2.8f, 1.0f, 54);
        tagWorld(img, "card drawer open: the weak point", 2.9f, 1.4f, 2.5f);
        label(img, "stunned: drawer sprung, cards lit, arms slack, climbing arms slipped off the rungs");
        g.drawImage(img, POSE_W, y + POSE_H, null);
        caption(g, VIEW_H + 2 * POSE_H, new String[] {
                "THE CURATOR, ring two (G6A). A card catalogue 2.8 wide and 4 tall (6 with its lamp head) riding a library ladder 8.4 tall, hooked over the shelves' rail; at the top of its ride its lamp is at 10.7.",
                "Fifteen drawers that breathe in and out, brass pulls, vellum labels; a brass lamp head with index-tab ears; six two-bone brass arms ending in book tongs; brass struts clamp it to the rails. The lowest pair climbs: tongs",
                "stay planted on the rungs as it rides and step two rungs at a time. Animation inputs: rail (where it rides on the ladder), reach (top arms out), reshelve (middle arms shove the stacks),",
                "toss (wind 0-0.5, release 0.62, follow through), drawer (the chest drawer, the weak point, springs open with its cards lit; arms go slack), look (turns the lamp; its gaze silences pours).",
                "Lodestone: the gaze as a pale cone with drifting motes, page-dust where shelves grind, a paper trail behind thrown books, card glyphs fluttering out of the open drawer."});
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println(out);
    }

    static void scrivenerSheet(String out) throws Exception {
        setRing(3);
        BufferedImage sheet = sheet();
        Graphics2D g = sheet.createGraphics();
        float t = 437;
        String[] views = {"front", "side", "three-quarter"};
        float[][] cams = {{0, 8}, {90, 8}, {40, 18}};
        for (int v = 0; v < 3; v++) {
            begin();
            track = true;
            GuardianModels.scrivener(m(), t, 0, 0, 0, 0, 7);
            add(0, 0, 0, 0);
            person(0x8F3A3A, 0, 0);
            add(-1.8f, 0, 3.4f, (float) Math.PI * 0.9f);
            GuardianModels.inkwell(m(), t, 0, 7);
            add(GuardianModels.INKWELL_X, 0, GuardianModels.INKWELL_Z, 0);
            track = false;
            BufferedImage img = renderFit(SW / 3, VIEW_H, cams[v][0], cams[v][1], 32, 1.0f);
            tagWorld(img, "player", -1.8f, -0.1f, 3.4f);
            tagWorld(img, "inkwell", GuardianModels.INKWELL_X, -0.1f, GuardianModels.INKWELL_Z + 1.5f);
            label(img, "Scrivener, " + views[v] + " at rest (poised)");
            g.drawImage(img, v * SW / 3, 0, null);
        }
        int y = VIEW_H;
        // 1: writing a line; older lines stood up as walls and burns
        begin();
        float w = 0.62f;
        GuardianModels.scrivener(m(), t, w, 0, 0, 0, 7);
        add(0, 0, 0, 0);
        GuardianModels.inkLine(m(), t, GuardianModels.STROKE_X0, GuardianModels.STROKE_Z, GuardianModels.STROKE_X1, GuardianModels.STROKE_Z, 0.1f + 0.85f * (w - 0.1f) / 0.85f * 0.98f, 0, 3);
        add(0, 0, 0, 0);
        GuardianModels.inkLine(m(), t, -6, 0.6f, 5, -0.4f, 1, 1, 5);
        add(0, 0, 0, 0);
        GuardianModels.inkwell(m(), t, 0, 7);
        add(GuardianModels.INKWELL_X, 0, GuardianModels.INKWELL_Z, 0);
        person(0x3A5A8F, 1, 0.6f);
        add(3.0f, 0, 5.6f, (float) Math.PI + 0.4f);
        BufferedImage img = render(POSE_W, POSE_H, 8.0f, 11.0f, 26.0f, 0.5f, 4.2f, 0.5f, 52);
        tagWorld(img, "the line it is writing", -2.5f, 0.0f, GuardianModels.STROKE_Z + 0.6f);
        tagWorld(img, "an older line stood up as a wall of ink", 1.0f, 3.2f, 0.1f);
        label(img, "write: the nib drives the hand (IK); it loops a line of ink along the page");
        g.drawImage(img, 0, y, null);
        // 2: dipping, a player pouring Font into the well
        begin();
        GuardianModels.scrivener(m(), t, 0, 0.6f, 0, 0, 7);
        add(0, 0, 0, 0);
        GuardianModels.inkwell(m(), t, 0.15f, 7);
        add(GuardianModels.INKWELL_X, 0, GuardianModels.INKWELL_Z, 0);
        person(0x3A8F5A, 2, 0);
        add(GuardianModels.INKWELL_X + 1.6f, 0, GuardianModels.INKWELL_Z + 3.0f, (float) Math.PI + 0.55f);
        for (int k = 0; k <= 10; k++) {
            float u = k / 10f;
            fx(lerp(GuardianModels.INKWELL_X + 1.3f, GuardianModels.INKWELL_X + 0.3f, u), lerp(1.4f, 2.5f, u) + 0.6f * (float) Math.sin(u * Math.PI),
                    lerp(GuardianModels.INKWELL_Z + 2.6f, GuardianModels.INKWELL_Z + 0.4f, u), 0.18f, 1, 0.96f, 0.85f, 0.5f);
        }
        img = render(POSE_W, POSE_H, 6.5f, 8.5f, 18.5f, GuardianModels.INKWELL_X + 2.5f, 4.6f, -0.4f, 54);
        tagWorld(img, "nib in the well", GuardianModels.INKWELL_X - 0.4f, 4.4f, GuardianModels.INKWELL_Z - 1.0f);
        tagWorld(img, "pouring Font in (Lodestone beam)", GuardianModels.INKWELL_X + 2.6f, 2.4f, GuardianModels.INKWELL_Z + 3.0f);
        label(img, "dip: it carries the nib down into its inkwell; pour Font in now to choke it");
        g.drawImage(img, POSE_W, y, null);
        // 3: erasing: palm flat, wiping a platform out
        begin();
        GuardianModels.scrivener(m(), t, 0, 0, 0.55f, 0, 7);
        add(0, 0, 0, 0);
        GuardianModels.inkwell(m(), t, 0, 7);
        add(GuardianModels.INKWELL_X, 0, GuardianModels.INKWELL_Z, 0);
        platforms(t);
        person(0x8F3A3A, 1, 1.4f);
        add(-3.9f, 1.0f, 2.2f, 1.9f);
        for (int k = 0; k < 8; k++) fx(1.6f + 0.6f * k, 0.6f + 0.2f * (k % 3), 1.8f + 0.25f * (k % 2), 0.35f, 1, 0.97f, 0.9f, 0.32f);
        img = render(POSE_W, POSE_H, 7.5f, 12.0f, 22.0f, 0.5f, 2.6f, 1.5f, 52);
        tagWorld(img, "wiped: those platforms are erased", 3.6f, 1.5f, 1.8f);
        tagWorld(img, "quill tucked up", -0.6f, 5.6f, 0.4f);
        label(img, "erase: palm flat, quill tucked; it wipes its hand across the page and platforms go");
        g.drawImage(img, 0, y + POSE_H, null);
        // 4: choked: Font in the well, slumped palm up, the seal open
        begin();
        GuardianModels.scrivener(m(), t, 0, 0, 0, 1, 7);
        add(0, 0, 0, 0);
        GuardianModels.inkwell(m(), t, 1, 7);
        add(GuardianModels.INKWELL_X, 0, GuardianModels.INKWELL_Z, 0);
        person(0x3A5A8F, 3, 0);
        add(GuardianModels.INKWELL_X + 3.0f, 0, GuardianModels.INKWELL_Z + 5.6f, (float) Math.PI + 0.15f);
        person(0x3A8F5A, 5, 0);
        add(GuardianModels.INKWELL_X + 5.5f, 0, GuardianModels.INKWELL_Z + 3.6f, -(float) Math.PI / 2 - 0.4f);
        fx(GuardianModels.INKWELL_X, 3.0f, GuardianModels.INKWELL_Z, 1.5f, 1, 0.95f, 0.8f, 0.35f);
        fx(GuardianModels.INKWELL_X + 3.2f, 1.2f, GuardianModels.INKWELL_Z + 2.4f, 1.0f, 1, 0.9f, 0.7f, 0.3f);
        img = render(POSE_W, POSE_H, 6.5f, 10.0f, 19.5f, GuardianModels.INKWELL_X + 2.5f, 2.6f, 2.0f, 54);
        tagWorld(img, "seal on its palm, blazing: hit it", GuardianModels.INKWELL_X + 3.4f, 2.3f, GuardianModels.INKWELL_Z + 2.8f);
        tagWorld(img, "its well boiling over with Font", GuardianModels.INKWELL_X - 0.2f, 4.4f, GuardianModels.INKWELL_Z);
        tagWorld(img, "dropped quill", GuardianModels.INKWELL_X + 1.0f, 0.2f, GuardianModels.INKWELL_Z + 6.4f);
        label(img, "choke: it recoils, drops the quill and slumps palm up by the well, fingers twitching");
        g.drawImage(img, POSE_W, y + POSE_H, null);
        caption(g, VIEW_H + 2 * POSE_H, new String[] {
                "THE SCRIVENER, ring three (G6A). A giant hand of ruled vellum, 3.4 wide and about 7 from cuff to fingertip, holding an 8.3-block quill. Its sleeve climbs to 13.5 and breaks up into blocks of ink.",
                "Index and middle fingers use FABRIK to hold the quill, the thumb is a two-bone limb on it, the ring and little fingers curl. The nib drives the pose: the hand is placed so the nib lands where",
                "the move puts it, and the sleeve solves as a two-bone arm. Inputs: write (sets down, loops a line from STROKE_X0 to X1), dip (nib down into the inkwell), erase (hand flat, quill tucked, palm",
                "wipes the page), choke (Font in the well: it recoils, drops the quill, slumps palm up with its seal open, the weak point). Helpers: inkwell(choke), inkLine(drawn, wall) for walls and burns.",
                "Lodestone: ink spatter off the nib, blue burn embers along raised lines, page-dust where platforms are erased, a white-gold Font boil and glow from the choked well and the open seal."});
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println(out);
    }

    static void lineup(String out) throws Exception {
        setRing(0);
        int W = 1800, H = 820;
        begin();
        float t = 437;
        track = true;
        GuardianModels.phagocyte(m(), t, 0, 0, 0, 0, 0, 7);
        add(-12.5f, 0, 0, 0.35f);
        GuardianModels.curator(m(), t, 0.35f, 0, 0, 0, 0, 0.2f, 7);
        add(0, 0, -0.5f, 0);
        GuardianModels.scrivener(m(), t, 0, 0, 0, 0, 7);
        add(16.0f, 0, -1.0f, -0.6f);
        GuardianModels.inkwell(m(), t, 0, 7);
        float c = (float) Math.cos(-0.6f), s = (float) Math.sin(-0.6f);
        float ix = 16.0f + GuardianModels.INKWELL_X * c + GuardianModels.INKWELL_Z * s, iz = -1.0f - GuardianModels.INKWELL_X * s + GuardianModels.INKWELL_Z * c;
        add(ix, 0, iz, -0.6f);
        person(0x8F3A3A, 0, 0);
        add(-6.8f, 0, 3.0f, (float) Math.PI);
        person(0x3A5A8F, 0, 0);
        add(4.6f, 0, 3.0f, (float) Math.PI);
        track = false;
        shelves(-2.6f, 2.6f, -1.5f, 0);
        BufferedImage img = renderFit(W, H, 0, 9, 34, 1.0f);
        tagWorld(img, "the Phagocyte, ring one: 6.8 across", -12.5f, -0.6f, 3.2f);
        tagWorld(img, "the Curator, ring two: cabinet 4 tall on an 8.4 ladder", 0, -0.6f, 2.2f);
        tagWorld(img, "the Scrivener, ring three: hand 7, quill 8.5", 16.5f, -0.6f, 3.6f);
        tagWorld(img, "its inkwell", ix, -0.6f, iz + 1.6f);
        tagWorld(img, "player", -6.8f, -0.1f, 3.0f);
        tagWorld(img, "player", 4.6f, -0.1f, 3.0f);
        label(img, "the three ring guardians at rest, from the game's own meshes (GuardianModels): all boxes, the life in the IK. A player (1.8) for scale");
        ImageIO.write(img, "png", new File(out));
        System.out.println(out);
    }

    // ---- scenery ---------------------------------------------------------------------------------------------------

    static final int OAK_DARK = 0x2A1D14, OAK = 0x4A3424, BRASS = 0xB08D4A;
    static final int[] BOOKS = {0x5A2420, 0x26324E, 0x28432E, 0x4E3824, 0x5E4A2E, 0x2E2432, 0x6A5C40, 0x38444E};

    /** A run of bookcases from x0 to x1 behind the ladder, 8 tall, the brass rail along their top. {@code dz} moves them out; {@code seed} varies the books. */
    static void shelves(float x0, float x1, float dz, int seed) {
        CellMesh m = m();
        float front = -1.45f + dz + 1, back = front - 1.1f;
        float cz = (front + back) / 2, hz = (front - back) / 2;
        m.paint(OAK_DARK).box(CellMesh.TISSUE, (x0 + x1) / 2, 4.1f, back + 0.05f, (x1 - x0) / 2, 4.1f, 0.05f);
        for (float x = x0; x <= x1 + 1e-3f; x += 2.2f) m.paint(OAK_DARK).box(CellMesh.TISSUE, x, 4.1f, cz, 0.08f, 4.1f, hz);
        for (int r = 0; r < 8; r++) {
            float y = r * 1.0f;
            m.paint(OAK).box(CellMesh.TISSUE, (x0 + x1) / 2, y + 0.05f, cz, (x1 - x0) / 2, 0.05f, hz);
            if (r == 7) break;
            int i = 0;
            for (float x = x0 + 0.12f; x < x1 - 0.12f; i++) {
                float bw = 0.09f + 0.06f * hashf(i + r * 97, seed), bh = 0.55f + 0.3f * hashf(i * 7 + r, seed + 1);
                if (hashf(i * 3 + r * 11, seed + 2) < 0.08f) {
                    x += 0.35f;
                    continue;
                }
                int col = BOOKS[(int) (hashf(i + r * 31, seed + 3) * BOOKS.length) % BOOKS.length];
                m.paint(col).box(CellMesh.TISSUE, x + bw, y + 0.1f + bh / 2, front - 0.45f, bw, bh / 2, 0.4f);
                m.paint(0x8C7C5E).face(CellMesh.TISSUE, 4, -1, 0.55f, 1, 0.65f, 0.003f);
                x += bw * 2 + 0.01f;
            }
        }
        m.paint(OAK_DARK).box(CellMesh.TISSUE, (x0 + x1) / 2, 8.2f, cz, (x1 - x0) / 2 + 0.1f, 0.12f, hz + 0.1f);
        // the brass rail on brackets in front of their top
        m.paint(BRASS).box(CellMesh.TISSUE, (x0 + x1) / 2, GuardianModels.RAIL_Y + 0.08f, GuardianModels.RAIL_Z + dz + 1 - 1, (x1 - x0) / 2, 0.06f, 0.06f);
        for (float x = x0 + 0.5f; x < x1; x += 2.2f)
            m.paint(0x6E5428).box(CellMesh.TISSUE, x, GuardianModels.RAIL_Y - 0.05f, (GuardianModels.RAIL_Z + dz + front) / 2, 0.05f, 0.12f, Math.abs(front - GuardianModels.RAIL_Z - dz) / 2 + 0.05f);
        addScenery(0, 0, 0, 0);
    }

    /** Ring one's battery: a column of plate, its core lit (the one the Phagocyte guards). */
    static void battery(float x, float z) {
        CellMesh m = m();
        m.paint(0x4B3E27).box(CellMesh.TISSUE, 0, 0.3f, 0, 1.1f, 0.3f, 1.1f);
        m.paint(0xA6864C).box(CellMesh.TISSUE, 0, 1.6f, 0, 0.75f, 1.1f, 0.75f);
        m.paint(0x2E9BFF).box(CellMesh.GLOW, 0, 1.6f, 0, 0.5f, 0.8f, 0.8f);
        m.paint(0x4B3E27).box(CellMesh.TISSUE, 0, 2.85f, 0, 0.95f, 0.18f, 0.95f);
        addScenery(x, 0, z, 0.3f);
    }

    /** Ring two's battery: an index stone on a lectern. */
    static void battery2(float x, float z) {
        CellMesh m = m();
        m.paint(OAK_DARK).box(CellMesh.TISSUE, 0, 0.5f, 0, 0.35f, 0.5f, 0.35f);
        m.paint(OAK).box(CellMesh.TISSUE, 0, 1.1f, 0, 0.6f, 0.1f, 0.5f, 0, 0.3f, 0);
        m.paint(0x8FD0FF).box(CellMesh.GLOW, 0, 1.45f, 0, 0.22f, 0.22f, 0.22f, 0.7f, 0.6f, 0);
        addScenery(x, 0, z, -0.6f);
    }

    /** A book in flight, open, pages fanned. */
    static void flyingBook(float x, float y, float z, float t) {
        CellMesh m = m();
        for (int s = -1; s <= 1; s += 2) {
            m.paint(0x7A2A26).box(CellMesh.TISSUE, s * 0.25f, 0, 0, 0.25f, 0.03f, 0.32f, 0, 0, s * 0.5f);
            m.paint(0xF1EBDD).box(CellMesh.TISSUE, s * 0.22f, 0.05f, 0, 0.22f, 0.04f, 0.29f, 0, 0, s * 0.35f);
        }
        addScenery(x, y, z, 0.7f);
    }

    /** Ring three's platforms: vellum slabs, those in the wipe's path half erased. */
    static void platforms(float t) {
        CellMesh m = m();
        float[][] p = {{-3.9f, 0.5f, 2.2f}, {-1.4f, 0.75f, 5.6f}, {2.4f, 0.5f, 1.8f}, {4.2f, 0.5f, 1.8f}, {5.6f, 1.0f, 4.8f}};
        for (int i = 0; i < p.length; i++) {
            boolean gone = i == 2 || i == 3;
            m.paint(0xF1EBDD, gone ? 0.25f : 1).box(gone ? CellMesh.MEMBRANE : CellMesh.TISSUE, p[i][0], p[i][1], p[i][2], 0.95f, p[i][1], 0.95f);
            if (!gone) {
                m.paint(0x8C8270).face(CellMesh.TISSUE, 2, -1, -0.05f, 1, 0.05f, 0.003f);
                m.paint(0xD8402E).face(CellMesh.TISSUE, 2, -0.7f, -1, -0.62f, 1, 0.003f);
            }
        }
        addScenery(0, 0, 0, 0);
    }

    /** A blocky player in the game's pixels; poses: 0 standing, 1 running, 2 pouring, 3 striking overhead, 4 held (kicking), 5 slashing forward. */
    static void person(int shirt, int pose, float t) {
        CellMesh m = m();
        float px = 0.9375f / 16;
        int skin = 0xC69C78, legs = 0x2E3550, hair = 0x3A2A1E;
        float leg = pose == 1 ? 0.6f : pose == 4 ? 0.5f * (float) Math.sin(t) : 0;
        for (int s = -1; s <= 1; s += 2) {
            float sw = pose == 4 ? s * leg + 0.2f : s * leg;
            m.frame(s * 2 * px, 12 * px, 0, 0, sw, 0);
            m.paint(legs).box(CellMesh.TISSUE, 0, -6 * px, 0, 2 * px, 6 * px, 2 * px);
            m.paint(0x3A3A3A).box(CellMesh.TISSUE, 0, -11 * px, 0.3f * px, 2.1f * px, 1 * px, 2.3f * px);
        }
        m.frame(0, 0, 0, 0, pose == 1 ? 0.15f : 0, 0);
        m.paint(shirt).box(CellMesh.TISSUE, 0, 18 * px, 0, 4 * px, 6 * px, 2 * px);
        m.frame(0, 24 * px, 0, 0, pose == 2 ? 0.25f : pose == 3 ? -0.2f : 0, 0);
        m.paint(skin).box(CellMesh.TISSUE, 0, 4 * px, 0, 4 * px, 4 * px, 4 * px);
        m.paint(hair).box(CellMesh.TISSUE, 0, 7.5f * px, -0.5f * px, 4.2f * px, 0.8f * px, 3.8f * px);
        m.paint(0x2A2A2A);
        m.face(CellMesh.TISSUE, 4, -0.6f, -0.05f, -0.25f, 0.2f, 0.006f);
        m.face(CellMesh.TISSUE, 4, 0.25f, -0.05f, 0.6f, 0.2f, 0.006f);
        for (int s = -1; s <= 1; s += 2) {
            float pitch, roll = s * 0.08f;
            if (pose == 1) pitch = -s * 0.7f;
            else if (pose == 2) pitch = -1.35f;
            else if (pose == 3) pitch = s > 0 ? -2.9f : -0.4f;
            else if (pose == 4) {
                pitch = -2.2f - 0.5f * (float) Math.sin(t + s);
                roll = s * 0.5f;
            } else if (pose == 5) pitch = s > 0 ? -1.6f : -0.3f;
            else pitch = 0;
            m.frame(s * 6 * px, 22 * px, 0, pose == 2 ? -s * 0.25f : 0, pitch, roll);
            m.paint(shirt).box(CellMesh.TISSUE, 0, -1 * px, 0, 2.1f * px, 2.2f * px, 2.1f * px);
            m.paint(skin).box(CellMesh.TISSUE, 0, -6 * px, 0, 2 * px, 4 * px, 2 * px);
            if (s > 0 && (pose == 3 || pose == 5 || pose == 4)) {
                float hy = -9 * px;
                m.paint(0x6B5A44).box(CellMesh.TISSUE, 0, hy, 0, 0.7f * px, 0.7f * px, 2.2f * px);
                m.paint(0x3A3A40).box(CellMesh.TISSUE, 0, hy, 2.4f * px, 3.2f * px, 0.9f * px, 0.7f * px);
                m.paint(0xDDE6EE).box(CellMesh.TISSUE, 0, hy, 10 * px, 0.5f * px, 1.6f * px, 7 * px);
            }
            if (s > 0 && pose == 2) {
                // a flask of Font in the pouring hand
                m.paint(0xEAF6FF).box(CellMesh.GLOW, 0, -10.5f * px, 0, 1.6f * px, 2.2f * px, 1.6f * px);
            }
        }
        m.identity();
    }

    // ---- the scene -----------------------------------------------------------------------------------------------

    static void setRing(int r) {
        ring = r;
        if (r == 1) {
            skyTop = rgb(0xC98A72);
            skyLow = rgb(0xEBC9A6);
        } else if (r == 2) {
            skyTop = rgb(0x4A3A2C);
            skyLow = rgb(0x8C7458);
        } else if (r == 3) {
            skyTop = rgb(0xE9D3A8);
            skyLow = rgb(0xF5EAD2);
        } else {
            skyTop = rgb(0x7E7466);
            skyLow = rgb(0xCFC3AE);
        }
    }

    /** The floor's colour at (x, z): ring one's flesh tiles, ring two's planks, ring three's ruled vellum, a neutral checker. */
    static float[] floor(float x, float z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        float fx = x - ix, fz = z - iz;
        if (ring == 1) {
            boolean grout = Math.floorMod(ix, 4) == 0 && fx < 0.06f || Math.floorMod(iz, 4) == 0 && fz < 0.06f;
            if (grout) return rgb(0x6E2E38);
            float h = hashf(ix * 31 + iz * 17, 3);
            return mix3(rgb(0xB06A64), rgb(0x9C5A58), h * 0.8f);
        } else if (ring == 2) {
            int plank = (int) Math.floor(x / 0.5f);
            float off = hashf(plank, 9) * 3;
            boolean seam = (x / 0.5f - plank) < 0.06f || ((z + off) % 3 + 3) % 3 < 0.05f;
            if (seam) return rgb(0x2E2016);
            return mix3(rgb(0x5E4129), rgb(0x4C3421), hashf(plank * 7 + (int) Math.floor((z + off) / 3), 4));
        } else if (ring == 3) {
            float zr = ((z % 1.5f) + 1.5f) % 1.5f;
            if (zr < 0.05f) return rgb(0x8C8270);
            if (Math.abs(x + 9.0f) < 0.05f) return rgb(0xD8402E);
            return ((ix + iz) & 1) == 0 ? rgb(0xEDE3C8) : rgb(0xE6DBBE);
        } else {
            return ((ix + iz) & 1) == 0 ? rgb(0xB8AE9C) : rgb(0xA89E8C);
        }
    }

    static void begin() {
        QUADS.clear();
        FX.clear();
        bx0 = by0 = bz0 = Float.MAX_VALUE;
        bx1 = by1 = bz1 = -Float.MAX_VALUE;
    }

    static CellMesh m() {
        MESH.clear();
        return MESH;
    }

    static void fx(float x, float y, float z, float radius, float r, float g, float b, float k) {
        FX.add(new float[] {0, x, y, z, radius, r, g, b, k});
    }

    static void add(float x, float y, float z, float yaw) {
        add(x, y, z, yaw, true);
    }

    static void addScenery(float x, float y, float z, float yaw) {
        add(x, y, z, yaw, false);
    }

    /** The mesh as built, placed at (x, y, z) and turned {@code yaw} (its +z toward +x), lit as the game lights an entity. */
    static void add(float x, float y, float z, float yaw, boolean caster) {
        CellMesh m = MESH;
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
            float[] d = m.data(layer);
            int n = m.vertices(layer);
            for (int q = 0; q + 3 < n; q += 4) {
                float[] quad = new float[30];
                for (int v = 0; v < 4; v++) {
                    int o = (q + v) * CellMesh.STRIDE;
                    float lx = d[o], ly = d[o + 1], lz = d[o + 2];
                    float wx = x + lx * c + lz * s, wy = y + ly, wz = z - lx * s + lz * c;
                    float nx = d[o + 3] * c + d[o + 5] * s, ny = d[o + 4], nz = -d[o + 3] * s + d[o + 5] * c;
                    float k = layer == CellMesh.GLOW ? 1 : Math.min(1, 0.6f * (Math.max(0, nx * L0[0] + ny * L0[1] + nz * L0[2])
                            + Math.max(0, nx * L1[0] + ny * L1[1] + nz * L1[2])) + 0.4f);
                    int p = v * 7;
                    quad[p] = wx;
                    quad[p + 1] = wy;
                    quad[p + 2] = wz;
                    quad[p + 3] = d[o + 6] * k;
                    quad[p + 4] = d[o + 7] * k;
                    quad[p + 5] = d[o + 8] * k;
                    quad[p + 6] = d[o + 9];
                    if (track) {
                        bx0 = Math.min(bx0, wx);
                        by0 = Math.min(by0, wy);
                        bz0 = Math.min(bz0, wz);
                        bx1 = Math.max(bx1, wx);
                        by1 = Math.max(by1, wy);
                        bz1 = Math.max(bz1, wz);
                    }
                }
                quad[28] = layer == CellMesh.MEMBRANE ? 1 : layer == CellMesh.GLOW ? 2 : 0;
                quad[29] = caster && layer != CellMesh.GLOW ? 1 : 0;
                QUADS.add(quad);
            }
        }
    }

    // ---- the camera and the raster ---------------------------------------------------------------------------------

    static int w, h;
    static float focal;
    static float[] eye = new float[3], fwd = new float[3], right = new float[3], up = new float[3];
    static float[] buf, zb, glow, sd;

    static void lookAt(float ex, float ey, float ez, float tx, float ty, float tz, float fovDeg) {
        eye = new float[] {ex, ey, ez};
        fwd = n3(tx - ex, ty - ey, tz - ez);
        right = n3(fwd[1] * 0 - fwd[2] * 1, fwd[2] * 0 - fwd[0] * 0, fwd[0] * 1 - fwd[1] * 0);
        // right = fwd x up(0,1,0)
        right = n3(-fwd[2], 0, fwd[0]);
        up = new float[] {right[1] * fwd[2] - right[2] * fwd[1], right[2] * fwd[0] - right[0] * fwd[2], right[0] * fwd[1] - right[1] * fwd[0]};
        focal = (w / 2f) / (float) Math.tan(Math.toRadians(fovDeg) / 2);
    }

    static float[] cs(float x, float y, float z) {
        float vx = x - eye[0], vy = y - eye[1], vz = z - eye[2];
        return new float[] {vx * right[0] + vy * right[1] + vz * right[2], vx * up[0] + vy * up[1] + vz * up[2], vx * fwd[0] + vy * fwd[1] + vz * fwd[2]};
    }

    /** Frames what was tracked from {@code yawDeg} round (0: from +z) and {@code pitchDeg} up. */
    static BufferedImage renderFit(int W, int H, float yawDeg, float pitchDeg, float fov, float margin) {
        float cx = (bx0 + bx1) / 2, cy = (by0 + by1) / 2, cz = (bz0 + bz1) / 2;
        float yw = (float) Math.toRadians(yawDeg), pt = (float) Math.toRadians(pitchDeg);
        float dx = (float) (Math.sin(yw) * Math.cos(pt)), dy = (float) Math.sin(pt), dz = (float) (Math.cos(yw) * Math.cos(pt));
        // fit the box's corners into the frame
        w = W * SS;
        h = H * SS;
        float aspect = W / (float) H;
        float best = 1;
        // the fov is across the frame (as the projection's focal takes it)
        float tanH = (float) Math.tan(Math.toRadians(fov) / 2), tanV = tanH / aspect;
        for (float d = 4; d < 200; d += 0.25f) {
            lookAt(cx + dx * d, cy + dy * d, cz + dz * d, cx, cy, cz, fov * 1f);
            boolean fits = true;
            for (int i = 0; i < 8 && fits; i++) {
                float[] c = cs((i & 1) == 0 ? bx0 : bx1, (i & 2) == 0 ? by0 : by1, (i & 4) == 0 ? bz0 : bz1);
                if (c[2] < 0.5f) fits = false;
                else if (Math.abs(c[0] / c[2]) > tanH / margin || Math.abs(c[1] / c[2]) > tanV / margin * 0.88f) fits = false;
            }
            if (fits) {
                best = d;
                break;
            }
        }
        // a little room for the label bar at the top
        return render(W, H, cx + dx * best, cy + dy * best, cz + dz * best, cx, cy + (by1 - by0) * 0.04f, cz, fov);
    }

    static BufferedImage render(int W, int H, float ex, float ey, float ez, float tx, float ty, float tz, float fov) {
        w = W * SS;
        h = H * SS;
        lookAt(ex, ey, ez, tx, ty, tz, fov);
        buf = new float[w * h * 3];
        zb = new float[w * h];
        glow = new float[w * h * 3];
        sd = new float[w * h];
        // the sky and the floor, cast per pixel
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                float sx = (px + 0.5f - w / 2f) / focal, sy = (h / 2f - py - 0.5f) / focal;
                float rx = fwd[0] + right[0] * sx + up[0] * sy, ry = fwd[1] + right[1] * sx + up[1] * sy, rz = fwd[2] + right[2] * sx + up[2] * sy;
                int k = py * w + px;
                float[] col;
                float depth = Float.MAX_VALUE;
                float horizon = clamp(ry * 3 + 0.4f);
                float[] sky = mix3(skyLow, skyTop, horizon);
                if (ry < -1e-4f && eye[1] > 0) {
                    float d = -eye[1] / ry;
                    float fx = eye[0] + rx * d, fz = eye[2] + rz * d;
                    col = floor(fx, fz);
                    float dist = d * (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
                    col = mix3(col, skyLow, clamp(1 - (float) Math.exp(-dist / 70)));
                    // shade it a touch as the entity light shades an upward face
                    depth = d;
                } else col = sky;
                buf[k * 3] = col[0];
                buf[k * 3 + 1] = col[1];
                buf[k * 3 + 2] = col[2];
                zb[k] = depth;
                sd[k] = Float.MAX_VALUE;
            }
        }
        // shadows: every caster quad projected along the sun onto the floor
        for (float[] q : QUADS) {
            if (q[29] < 0.5f) continue;
            float[] sq = new float[30];
            boolean any = false;
            for (int v = 0; v < 4; v++) {
                float x = q[v * 7], y = q[v * 7 + 1], z = q[v * 7 + 2];
                if (y > 0.02f) any = true;
                float k = Math.max(0, y) / SUN[1];
                sq[v * 7] = x - SUN[0] * k;
                sq[v * 7 + 1] = 0.001f;
                sq[v * 7 + 2] = z - SUN[2] * k;
            }
            if (any) quad(sq, 3);
        }
        for (int k = 0; k < w * h; k++) {
            if (sd[k] < Float.MAX_VALUE && Math.abs(sd[k] - zb[k]) < 0.02f * zb[k] + 0.05f) {
                buf[k * 3] *= 0.62f;
                buf[k * 3 + 1] *= 0.6f;
                buf[k * 3 + 2] *= 0.62f;
            }
        }
        List<float[]> see = new ArrayList<>();
        for (float[] q : QUADS) {
            if (q[28] == 1) see.add(q);
            else quad(q, (int) q[28]);
        }
        see.sort((a, b) -> Float.compare(dist(b), dist(a)));
        for (float[] q : see) quad(q, 1);
        // the effects: soft additive glows, hidden behind what's in front of them
        for (float[] f : FX) sprite(f);
        // bloom round the glow
        bloom();
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float r = 0, g = 0, b = 0;
                for (int j = 0; j < SS; j++)
                    for (int i = 0; i < SS; i++) {
                        int k = ((y * SS + j) * w + x * SS + i) * 3;
                        r += buf[k];
                        g += buf[k + 1];
                        b += buf[k + 2];
                    }
                float n = SS * SS;
                img.setRGB(x, y, rgbInt(r / n, g / n, b / n));
            }
        }
        return img;
    }

    static float dist(float[] q) {
        float x = (q[0] + q[7] + q[14] + q[21]) / 4 - eye[0], y = (q[1] + q[8] + q[15] + q[22]) / 4 - eye[1], z = (q[2] + q[9] + q[16] + q[23]) / 4 - eye[2];
        return x * x + y * y + z * z;
    }

    /** A quad: kind 0 solid, 1 see-through, 2 glow, 3 shadow mask. */
    static void quad(float[] q, int kind) {
        float[][] sp = new float[4][];
        for (int v = 0; v < 4; v++) {
            float[] c = cs(q[v * 7], q[v * 7 + 1], q[v * 7 + 2]);
            if (c[2] < 0.2f) return;
            sp[v] = new float[] {w / 2f + focal * c[0] / c[2], h / 2f - focal * c[1] / c[2], c[2], q[v * 7 + 3], q[v * 7 + 4], q[v * 7 + 5], q[v * 7 + 6]};
        }
        tri(sp[0], sp[1], sp[2], kind);
        tri(sp[0], sp[2], sp[3], kind);
    }

    static void tri(float[] a, float[] b, float[] c, int kind) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-7f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        for (int py = y0; py <= y1; py++) {
            float y = py + 0.5f;
            for (int px = x0; px <= x1; px++) {
                float x = px + 0.5f;
                float wa = ((b[0] - x) * (c[1] - y) - (b[1] - y) * (c[0] - x)) / area;
                float wb = ((c[0] - x) * (a[1] - y) - (c[1] - y) * (a[0] - x)) / area;
                float wc = 1 - wa - wb;
                if (wa < -1e-4f || wb < -1e-4f || wc < -1e-4f) continue;
                float ia = wa / a[2], ib = wb / b[2], ic = wc / c[2], iz = ia + ib + ic;
                float z = 1 / iz;
                int k = py * w + px;
                if (kind == 3) {
                    // the floor's depth here along the view ray: the shadow lies on it when they agree
                    sd[k] = Math.min(sd[k], z * zScale(px, py));
                    continue;
                }
                float zz = z * zScale(px, py);
                if (zz >= zb[k]) continue;
                ia *= z;
                ib *= z;
                ic *= z;
                float r = ia * a[3] + ib * b[3] + ic * c[3], g = ia * a[4] + ib * b[4] + ic * c[4], bl = ia * a[5] + ib * b[5] + ic * c[5];
                int i = k * 3;
                if (kind == 1) {
                    float al = ia * a[6] + ib * b[6] + ic * c[6];
                    buf[i] = buf[i] * (1 - al) + r * al;
                    buf[i + 1] = buf[i + 1] * (1 - al) + g * al;
                    buf[i + 2] = buf[i + 2] * (1 - al) + bl * al;
                    glow[i] *= 1 - al;
                    glow[i + 1] *= 1 - al;
                    glow[i + 2] *= 1 - al;
                } else {
                    zb[k] = zz;
                    buf[i] = r;
                    buf[i + 1] = g;
                    buf[i + 2] = bl;
                    float gk = kind == 2 ? 1 : 0;
                    glow[i] = r * gk;
                    glow[i + 1] = g * gk;
                    glow[i + 2] = bl * gk;
                }
            }
        }
    }

    /** From view depth (along the forward axis) to distance along the pixel's ray in units of the ray (the floor's depth measure). */
    static float zScale(int px, int py) {
        // the floor stores d with ray = fwd + right*sx + up*sy, whose forward part is 1: so d is the view depth itself
        return 1;
    }

    static void sprite(float[] f) {
        float[] c = cs(f[1], f[2], f[3]);
        if (c[2] < 0.3f) return;
        float sx = w / 2f + focal * c[0] / c[2], sy = h / 2f - focal * c[1] / c[2], rr = focal * f[4] / c[2];
        int x0 = Math.max(0, (int) (sx - rr * 2)), x1 = Math.min(w - 1, (int) (sx + rr * 2)), y0 = Math.max(0, (int) (sy - rr * 2)), y1 = Math.min(h - 1, (int) (sy + rr * 2));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int k = y * w + x;
                if (zb[k] < c[2] - f[4] * 1.5f) continue;
                float dx = (x - sx) / rr, dy = (y - sy) / rr, d2 = dx * dx + dy * dy;
                float a = f[8] * (float) Math.exp(-d2 * 1.6f);
                buf[k * 3] += f[5] * a;
                buf[k * 3 + 1] += f[6] * a;
                buf[k * 3 + 2] += f[7] * a;
            }
        }
    }

    static void bloom() {
        int r = 7 * SS;
        float[] a = glow.clone(), b = new float[a.length];
        for (int pass = 0; pass < 3; pass++) {
            blur(a, b, r, true);
            blur(b, a, r, false);
        }
        for (int i = 0; i < buf.length; i++) buf[i] += a[i] * 0.9f;
    }

    static void blur(float[] src, float[] dst, int r, boolean horiz) {
        int len = horiz ? w : h, lines = horiz ? h : w;
        float norm = 1f / (2 * r + 1);
        for (int l = 0; l < lines; l++) {
            for (int ch = 0; ch < 3; ch++) {
                float acc = 0;
                for (int i = -r; i <= r; i++) acc += src[idx(l, Math.max(0, Math.min(len - 1, i)), horiz) * 3 + ch];
                for (int i = 0; i < len; i++) {
                    dst[idx(l, i, horiz) * 3 + ch] = acc * norm;
                    int out = Math.max(0, i - r), in = Math.min(len - 1, i + r + 1);
                    acc += src[idx(l, in, horiz) * 3 + ch] - src[idx(l, out, horiz) * 3 + ch];
                }
            }
        }
    }

    static int idx(int line, int i, boolean horiz) {
        return horiz ? line * w + i : i * w + line;
    }

    // ---- type --------------------------------------------------------------------------------------------------------

    static BufferedImage sheet() {
        BufferedImage s = new BufferedImage(SW, VIEW_H + 2 * POSE_H + CAP_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = s.createGraphics();
        g.setColor(new Color(0x16, 0x14, 0x12));
        g.fillRect(0, 0, s.getWidth(), s.getHeight());
        g.dispose();
        return s;
    }

    static void label(BufferedImage img, String s) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, 0, g.getFontMetrics().stringWidth(s) + 24, 30);
        g.setColor(Color.WHITE);
        g.drawString(s, 12, 20);
        g.setColor(new Color(0, 0, 0, 170));
        g.drawRect(0, 0, img.getWidth() - 1, img.getHeight() - 1);
        g.dispose();
    }

    /** A tag under the world point, as the cell sheets tag theirs. */
    static void tagWorld(BufferedImage img, String s, float x, float y, float z) {
        float[] c = cs(x, y, z);
        if (c[2] < 0.3f) return;
        float f = focal / SS;
        int sx = (int) (img.getWidth() / 2f + f * c[0] / c[2]), sy = (int) (img.getHeight() / 2f - f * c[1] / c[2]);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        int tw = g.getFontMetrics().stringWidth(s);
        sx = Math.max(tw / 2 + 6, Math.min(img.getWidth() - tw / 2 - 6, sx));
        sy = Math.max(34, Math.min(img.getHeight() - 24, sy));
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRect(sx - tw / 2 - 4, sy - 2, tw + 8, 20);
        g.setColor(Color.WHITE);
        g.drawString(s, sx - tw / 2, sy + 13);
        g.dispose();
    }

    static void caption(Graphics2D g, int y, String[] lines) {
        g.setColor(new Color(0x1E, 0x1B, 0x18));
        g.fillRect(0, y, SW, CAP_H);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        for (int i = 0; i < lines.length; i++) {
            g.setFont(new Font("SansSerif", i == 0 ? Font.BOLD : Font.PLAIN, 13));
            g.setColor(i == lines.length - 1 ? new Color(0x9F, 0xD4, 0xFF) : new Color(0xEE, 0xE6, 0xD8));
            g.drawString(lines[i], 14, y + 26 + i * 28);
        }
    }

    // ---- small maths ---------------------------------------------------------------------------------------------------

    static float[] n3(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / l, y / l, z / l};
    }

    static float[] rgb(int c) {
        return new float[] {(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    static float[] mix3(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static float clamp(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    static int rgbInt(float r, float g, float b) {
        return (int) (clamp(r) * 255 + 0.5f) << 16 | (int) (clamp(g) * 255 + 0.5f) << 8 | (int) (clamp(b) * 255 + 0.5f);
    }

    static float hashf(int i, int seed) {
        int h = i * 0x27D4EB2D ^ seed * 0x165667B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h & 0xFFFF) / 65535f;
    }
}
