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
 * Ring two's new cells (archivist-inside-design.md R3A) from the game's own cell meshes, drawn as {@link CellSheet} draws
 * ring one's: Echoes (its memory of you, vellum and ink, a sword tinted by what it learned) and Censors (a redaction
 * slab blanking a sphere round it), on a vellum floor of the Stacks. {@code render.sh cells-ring2}.
 *
 *   1: both cells front and three-quarter (a gold Censor too), a person for scale
 *   2: a Censor's blank over two players; an Echo mid-swing beside one
 *   3: frames across: an Echo walking then striking; a Censor's tassels swaying
 */
public class CellRing2 {
    static final int FIRE = 0xFF7A2E, MAGIC = 0xB06BFF, FROST = 0x7FD8FF;

    static void render(String out) throws Exception {
        int W = 1280, H = 720, SH = 480;
        BufferedImage sheet = new BufferedImage(W, H * 2 + SH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        double tick = 900;
        WitnessMesh.Look l = InsidePreview.insideLook();
        l.time = tick;
        InsidePreview.stand(l);
        InsidePreview.Blocks floor = vellum(26, 18);
        CellSheet.size(W, H);
        float t = 437;

        // ---- 1: front and three-quarter
        ArchivistPreview.lookToward(-0.3f, 2.0f, -9.6f, -0.3f, 1.2f, 0, 66);
        InsidePreview.insideSky(l, tick, 400);
        ReturnPreview.worldBegin();
        floor.draw();
        float face = (float) Math.PI;
        CellModels.echo(CellSheet.begin(), t, 0, 0, 0, FIRE, 1, 3);
        CellSheet.draw(4.1f, 0, 0, face);
        CellModels.echo(CellSheet.begin(), t, 0, 0, 0, FIRE, 1, 3);
        CellSheet.draw(2.8f, 0, 0, face - 0.75f);
        InsidePreview.person(1.7f, 0, 0.3f, 0x8F3A3A);
        CellModels.censor(CellSheet.begin(), false, t, 0, 5);
        CellSheet.draw(0.0f, 0.2f, 0, face);
        CellModels.censor(CellSheet.begin(), false, t + 40, 0, 6);
        CellSheet.draw(-2.5f, 0.2f, 0.4f, face - 0.7f);
        CellModels.censor(CellSheet.begin(), true, t + 80, 0, 7);
        CellSheet.draw(-4.7f, 0.2f, 0.8f, face + 0.6f);
        CellSheet.flushSeeThrough();
        BufferedImage img = ArchivistPreview.image();
        CellSheet.tags(img, new String[] {"Echo (front)", "Echo (3/4)", "Censor (front)", "Censor (3/4)", "Censor (gold)"},
                new float[] {4.1f, 2.8f, 0, -2.5f, -4.7f}, -1.2f);
        CellSheet.label(img, "ring two, the Stacks: Echoes (its memory of you: vellum and ink, a ghost double, a sword tinted by what it learned) and Censors");
        g.drawImage(img, 0, 0, null);

        // ---- 2: a Censor's blank over players; an Echo mid-swing beside one
        ArchivistPreview.lookToward(-2.5f, 6.0f, -17, -1.5f, 2.0f, 1, 64);
        InsidePreview.insideSky(l, tick, 400);
        ReturnPreview.worldBegin();
        floor.draw();
        InsidePreview.person(1.5f, 0, 0.5f, 0x3A5A8F);
        InsidePreview.person(-1.2f, 0, -1.5f, 0x3A8F5A);
        CellModels.censor(CellSheet.begin(), false, t, 6, 9);
        CellSheet.draw(0, 1.4f, 0, face - 0.3f);
        InsidePreview.person(-7.4f, 0, -3.2f, 0x8F3A3A);
        CellModels.echo(CellSheet.begin(), t, 0, 0, 0.42f, MAGIC, 1, 11);
        CellSheet.draw(-6.4f, 0, -2.2f, face + 0.7f);
        CellModels.echo(CellSheet.begin(), t, 0.4f, 1, 0, FROST, 0.45f, 12);
        CellSheet.draw(-8.6f, 0, 0.2f, face + 1.2f);
        CellSheet.flushSeeThrough();
        img = ArchivistPreview.image();
        CellSheet.tags(img, new String[] {"blank (relics don't fire)", "Echo mid-swing", "Echo struck down (fading)"},
                new float[] {0, -6.4f, -8.6f}, -3.0f);
        CellSheet.label(img, "a Censor's blank, 6 blocks round it, over two players; an Echo slashing (its sword the server's favourite: magic), another fading");
        g.drawImage(img, 0, H, null);

        // ---- 3: frames across
        int cols = 6, fw = W / cols, fh = SH / 2;
        CellSheet.size(fw, fh);
        String[] what = {"Echo: walking (planted on its stride), then winding up, slashing, recovering", "Censor: tassels swaying, the sway running down them"};
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < cols; c++) {
                if (r == 0) {
                    float strode = Math.min(c, 3) * 0.4f, swing = c < 3 ? 0 : c == 3 ? 0.2f : c == 4 ? 0.48f : 0.75f;
                    ArchivistPreview.lookToward(3.8f, 2.3f, 0.9f, 0, 0.95f, 0.9f, 46);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    floor.draw();
                    CellModels.echo(CellSheet.begin(), t + c * 4, strode, c < 3 ? 1 : 0, swing, FIRE, 1, 3);
                    CellSheet.draw(0, 0, 0.3f + strode, 0);
                } else {
                    ArchivistPreview.lookToward(0.6f, 2.2f, -4.0f, 0, 1.2f, 0, 42);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    floor.draw();
                    CellModels.censor(CellSheet.begin(), false, t + c * 9, 0, 5);
                    CellSheet.draw(0, 0, 0, face);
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

    /** The Stacks' floor: pale vellum, ruled in ink every few blocks. */
    static InsidePreview.Blocks vellum(int rx, int rz) {
        InsidePreview.Blocks b = new InsidePreview.Blocks();
        float[] page = InsidePreview.rgb(0xEDE3C8), shade = InsidePreview.rgb(0xE0D4B4), rule = InsidePreview.rgb(0x8C8270);
        for (int x = -rx; x <= rx; x++)
            for (int z = -rz; z <= rz; z++) b.put(x, -1, z, Math.floorMod(z, 5) == 0 ? rule : ((x * 7 + z * 3) & 3) == 0 ? shade : page);
        return b;
    }
}
