import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.client.archivist.inside.cells.CellModels;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Ring three's new cells (archivist-inside-design.md T3A) from the game's own cell meshes, drawn as {@link CellRing2}
 * draws ring two's: Redactors (upright slabs of black ink that glide along the band and strike out what they pass) and
 * Quills (feather quills with steel nibs that dive out of the sun-glare and pin you with an ink stroke, leaving a pool),
 * on the Scriptorium's floor: vellum ruled in ink, lines of writing on it. {@code render.sh cells-ring3}.
 *
 *   1: both cells front and three-quarter (gold ones too), a person for scale
 *   2: a Redactor sweeping through a player (struck out: blinded) and its wake wiped blank; a Quill diving at a player,
 *      its ink pool on the page
 *   3: frames across: a Redactor gliding then striking; a Quill flapping then diving
 */
public class CellRing3 {
    static final float[] PAGE = InsidePreview.rgb(0xEDE3C8), SHADE = InsidePreview.rgb(0xE0D4B4), RULE = InsidePreview.rgb(0x8C8270),
            SCRIPT = InsidePreview.rgb(0x2A2830), BLANK = InsidePreview.rgb(0xF8F3E6);

    static void render(String out) throws Exception {
        int W = 1280, H = 720, SH = 480;
        BufferedImage sheet = new BufferedImage(W, H * 2 + SH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        double tick = 900;
        WitnessMesh.Look l = InsidePreview.insideLook();
        l.time = tick;
        InsidePreview.stand(l);
        InsidePreview.Blocks floor = page(26, 18, null);
        CellSheet.size(W, H);
        float t = 437, face = (float) Math.PI;

        // ---- 1: front and three-quarter, gold ones too, a person for scale
        ArchivistPreview.lookToward(-0.5f, 4.6f, -13.5f, -0.5f, 1.2f, 0.5f, 70);
        InsidePreview.insideSky(l, tick, 400);
        ReturnPreview.worldBegin();
        floor.draw();
        CellModels.redactor(CellSheet.begin(), false, t, 0, 0, 5);
        CellSheet.draw(4.7f, 0, 3.5f, face);
        CellModels.redactor(CellSheet.begin(), false, t + 30, 0, 0, 6);
        CellSheet.draw(0.2f, 0, 3.5f, face - 0.6f);
        CellModels.redactor(CellSheet.begin(), true, t + 60, 0, 0, 7);
        CellSheet.draw(-4.4f, 0, 3.5f, face + 0.55f);
        InsidePreview.person(2.4f, 0, 2.2f, 0x8F3A3A);
        CellModels.quill(CellSheet.begin(), false, level(t, 3, 0.1f), 0, 3);
        CellSheet.draw(5.2f, -0.9f, -3.6f, face);
        CellModels.quill(CellSheet.begin(), false, level(t, 4, 0.1f), 0, 4);
        CellSheet.draw(2.7f, -0.9f, -3.6f, face - 0.5f);
        CellModels.quill(CellSheet.begin(), false, level(t, 8, 0.1f), 0, 8);
        CellSheet.draw(-0.6f, -0.9f, -3.6f, -(float) Math.PI / 2);
        CellModels.quill(CellSheet.begin(), true, level(t, 9, 0.1f), 0, 9);
        CellSheet.draw(-4.4f, -0.9f, -3.6f, face + 0.5f);
        CellSheet.flushSeeThrough();
        BufferedImage img = ArchivistPreview.image();
        CellSheet.tags(img, new String[] {"Redactor (front)", "Redactor (3/4)", "Redactor (gold)"}, new float[] {4.7f, 0.2f, -4.4f}, 1.9f);
        CellSheet.tags(img, new String[] {"Quill (front)", "Quill (3/4)", "Quill (side)", "Quill (gold)"},
                new float[] {5.2f, 2.7f, -0.6f, -4.4f}, -4.5f);
        CellSheet.label(img, "ring three, the Scriptorium: Redactors (slabs of black ink with an eye and a seal) and Quills (steel nib, vane barbs for wings)");
        g.drawImage(img, 0, 0, null);

        // ---- 2: a Redactor sweeping through a player, its wake wiped; a Quill diving at a player, its pool
        InsidePreview.Blocks wiped = page(26, 18, new int[] {-26, -1, 0, 3});
        ArchivistPreview.lookToward(6.5f, 4.4f, -8.5f, -1.2f, 1.2f, 0.5f, 66);
        InsidePreview.insideSky(l, tick, 400);
        ReturnPreview.worldBegin();
        wiped.draw();
        // placed blocks in its path, about to be erased
        float[] stone = InsidePreview.rgb(0x7A7A7A), stoneDark = InsidePreview.rgb(0x5E5E62);
        InsidePreview.box(new float[] {3, 0, 0.5f}, new float[] {4, 1, 1.5f}, stone, false);
        InsidePreview.box(new float[] {3, 0, 1.5f}, new float[] {4, 1, 2.5f}, stoneDark, false);
        InsidePreview.box(new float[] {3, 1, 1.5f}, new float[] {4, 2, 2.5f}, stone, false);
        // the one it's striking out: half inside the slab, the ink stroke across their eyes
        InsidePreview.person(0.42f, 0, 0.75f, 0x3A8F5A);
        float[] ink = InsidePreview.rgb(0x111216);
        InsidePreview.box(new float[] {0.14f, 1.62f, 0.47f}, new float[] {0.7f, 1.76f, 1.03f}, ink, false);
        InsidePreview.box(new float[] {0.7f, 1.6f, 0.3f}, new float[] {0.74f, 1.78f, 1.2f}, ink, false);
        CellModels.redactor(CellSheet.begin(), false, t, 1, 1, 11);
        CellSheet.draw(0, 0, 1.5f, (float) Math.PI / 2);
        // the Quill stooping on another, the pool where its stroke landed; an older pool; another Quill in the glare
        InsidePreview.person(-2.6f, 0, -2.6f, 0x8F3A3A);
        CellModels.inkPool(CellSheet.begin(), t, 1, 4);
        CellSheet.draw(-2.6f, 0, -2.6f, 0.3f);
        CellModels.inkPool(CellSheet.begin(), t + 20, 0.6f, 9);
        CellSheet.draw(-5.4f, 0, -4.2f, 1.1f);
        CellModels.quill(CellSheet.begin(), false, t, 1, 12);
        CellSheet.draw(-2.6f, 0.8f, -1.3f, face);
        CellModels.quill(CellSheet.begin(), false, level(t, 13, -0.4f), 0, 13);
        CellSheet.draw(2.0f, 3.6f, 7.5f, face - 0.9f);
        CellSheet.flushSeeThrough();
        img = ArchivistPreview.image();
        CellSheet.tags(img, new String[] {"struck out (blinded, HUD gone)"}, new float[] {0.6f}, 0.2f);
        note(img, "its wake: the page wiped blank", 1010, 262);
        CellSheet.tags(img, new String[] {"placed blocks: erased as it passes"}, new float[] {3.5f}, 0.2f);
        CellSheet.tags(img, new String[] {"Quill stooping: pinned (rooted), its ink pool"}, new float[] {-2.6f}, -3.9f);
        CellSheet.label(img, "a Redactor gliding through a player (struck out: blinded) and wiping the page behind it; a Quill diving out of the glare, its pool under you");
        g.drawImage(img, 0, H, null);

        // ---- 3: frames across
        int cols = 6, fw = W / cols, fh = SH / 2;
        CellSheet.size(fw, fh);
        String[] what = {"Redactor: gliding (drips swing back with lag, edges ripple, it blinks), then striking (lurch, eye flares, edges splay)",
                "Quill: flapping (the beat runs back along the vane, tips lag), then folding into the dive, its ink stroke streaming"};
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < cols; c++) {
                if (r == 0) {
                    ArchivistPreview.lookToward(3.6f, 2.3f, -4.4f, 0, 1.3f, 0, 46);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    floor.draw();
                    float strike = c < 4 ? 0 : c == 4 ? 0.5f : 1;
                    CellModels.redactor(CellSheet.begin(), false, t + c * 7, 1, strike, 5);
                    CellSheet.draw(0, 0, 0, face);
                } else {
                    ArchivistPreview.lookToward(2.2f, 2.2f, -3.0f, 0, 1.5f, 0, 46);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    floor.draw();
                    float dive = c < 3 ? 0 : (c - 2) / 3f;
                    CellModels.quill(CellSheet.begin(), false, t + c * 3, dive, 3);
                    CellSheet.draw(0, 0.5f - 0.3f * dive, 0, (float) Math.PI / 2 + 0.35f);
                }
                CellSheet.flushSeeThrough();
                BufferedImage fr = ArchivistPreview.image();
                Graphics2D fg = fr.createGraphics();
                fg.setColor(new Color(0, 0, 0, 160));
                fg.drawRect(0, 0, fw - 1, fh - 1);
                fg.dispose();
                g.drawImage(fr, c * fw, 2 * H + r * fh, null);
            }
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int tw = g.getFontMetrics().stringWidth(what[r]);
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(0, 2 * H + r * fh, tw + 16, 20);
            g.setColor(Color.WHITE);
            g.drawString(what[r], 8, 2 * H + r * fh + 15);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println("quads: " + CellSheet.counts());
    }

    /**
     * The Scriptorium's floor, a page still being written: vellum ruled in ink every few blocks, lines of writing (runs
     * of ink blocks, word by word) along the rules. {@code wipe} (x0, x1, z0, z1, or null) is a strip a Redactor has
     * passed over: blank vellum, rules and writing gone.
     */
    static InsidePreview.Blocks page(int rx, int rz, int[] wipe) {
        InsidePreview.Blocks b = new InsidePreview.Blocks();
        for (int x = -rx; x <= rx; x++) {
            for (int z = -rz; z <= rz; z++) {
                boolean wiped = wipe != null && x >= wipe[0] && x <= wipe[1] && z >= wipe[2] && z <= wipe[3];
                int row = Math.floorMod(z, 5);
                float[] c = wiped ? BLANK : ((x * 7 + z * 3) & 3) == 0 ? SHADE : PAGE;
                if (!wiped) {
                    if (row == 0) c = RULE;
                    // writing on the line above each rule: words of ink with gaps between
                    else if (row == 1 && word(x, z)) c = SCRIPT;
                }
                b.put(x, -1, z, c);
            }
        }
        return b;
    }

    static boolean word(int x, int z) {
        int at = Math.floorMod(x + z * 3, 11);
        return at != 4 && at != 9 && at != 10;
    }

    /** A tag at a place on the image (centred on x, its top at y), where no point in the world sits clear of the cells. */
    static void note(BufferedImage img, String s, int x, int y) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        int tw = g.getFontMetrics().stringWidth(s);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(x - tw / 2 - 4, y - 2, tw + 8, 21);
        g.setColor(Color.WHITE);
        g.drawString(s, x - tw / 2, y + 14);
        g.dispose();
    }

    /**
     * The first time at or after {@code near} when a Quill's (seed {@code seed}) wingbeat puts its mid vane at
     * {@code phase} into its beat (0: level, rising): its stills show the wings spread rather than caught in a V.
     */
    static float level(float near, int seed, float phase) {
        double tau = Math.PI * 2, need = 0.55 + phase - seed - near * 0.55;
        return near + (float) ((need % tau + tau) % tau / 0.55);
    }

    public static void main(String[] args) throws Exception {
        ArchivistPreview.setHour(0.08f);
        render(args[0]);
    }
}
