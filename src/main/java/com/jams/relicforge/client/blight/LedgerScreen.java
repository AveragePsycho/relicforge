package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.network.LedgerActionPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** Document family. The Ledger on screen (rf228): {@link LedgerView} drawn through the guide's canvas, shrunk to fit small windows. */
public class LedgerScreen extends Screen {
    private final LedgerView view;
    private float uiScale = 1;
    private int px, py;

    public LedgerScreen(LedgerView.Data data) {
        super(Component.translatable("ledger.relicforge.title"));
        view = new LedgerView(data);
    }

    void update(LedgerView.Data data) {
        view.update(data);
    }

    @Override
    protected void init() {
        uiScale = Math.min(1f, Math.min((width - 8) / (float) LedgerView.W, (height - 8) / (float) LedgerView.H));
        int w = (int) Math.ceil(width / uiScale), h = (int) Math.ceil(height / uiScale);
        px = (w - LedgerView.W) / 2;
        py = (h - LedgerView.H) / 2;
    }

    @Override
    public void tick() {
        view.tick();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0) {
            int bx = (int) Math.floor(x / uiScale - px), by = (int) Math.floor(y / uiScale - py);
            if (bx >= 0 && by >= 0 && bx < LedgerView.W && by < LedgerView.H) {
                LedgerView.Action a = view.click(bx, by);
                Minecraft mc = Minecraft.getInstance();
                if (a != null) UiSounds.page(1f, 0.4f);
                else UiSounds.click(1.6f, 0.4f);
                send(a);
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    /** Sends what a click (or closing the book) asked of the server. */
    private void send(LedgerView.Action a) {
        Minecraft mc = Minecraft.getInstance();
        if (a == null || mc.player == null) return;
        if (a.kind() == LedgerView.Action.Kind.READ) // rf418: the page burns
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.FIRECHARGE_USE, 1.6f, 0.25f));
        LedgerView.Data d = view.data();
        BlockPos at = BlockPos.containing(d.x(), mc.player.getY(), d.z());
        ModNetwork.CHANNEL.sendToServer(new LedgerActionPacket(a.kind().ordinal(), a.key(), a.mods(), at, d.source() == null ? "" : d.source()));
    }

    @Override
    public void removed() {
        send(view.close()); // rf418: a journal entry left open as the book shuts is read too
        super.removed();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        view.scroll(delta < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Whether this opening has told the server the margin line was looked at (once is enough). */
    private boolean noted;

    /**
     * The carriers pass: someone else's pencil down the outer margin, a glyph at a time, a little crooked. Jams
     * 2026-11-03: the line goes in the Casebook only once the mouse is over it.
     */
    private void margin(GuiGraphics g, double mx, double my) {
        int[] line = ClientLedger.margin;
        if (!noted && line.length > 0 && mx >= px + LedgerView.W - 16 && mx < px + LedgerView.W + 2
                && my >= py + 18 && my < py + 22 + line.length * 12 + 2) {
            noted = true;
            ModNetwork.CHANNEL.sendToServer(new LedgerActionPacket(LedgerView.Action.Kind.NOTED.ordinal(), "", 0, net.minecraft.core.BlockPos.ZERO, ""));
        }
        for (int i = 0; i < line.length; i++) {
            if (line[i] < 0) continue;
            int x0 = px + LedgerView.W - 13 + (i % 2), y0 = py + 22 + i * 12;
            for (int[] s : com.jams.relicforge.core.secret.HouseScript.strokes(line[i])) {
                int ax = x0 + s[0] * 3, ay = y0 + (2 - s[1]) * 4, bx = x0 + s[2] * 3, by = y0 + (2 - s[3]) * 4;
                g.fill(Math.min(ax, bx), Math.min(ay, by), Math.max(ax, bx) + 1, Math.max(ay, by) + 1, LedgerView.HOUSE_SCRIPT);
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        renderBackground(g);
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        double mx = rawX / uiScale, my = rawY / uiScale;
        GuiCanvas canvas = new GuiCanvas(g, mx, my, uiScale);
        view.draw(canvas, px, py, mx, my, partialTick);
        margin(g, mx, my);
        canvas.drawTooltip((int) Math.ceil(width / uiScale));
        g.pose().popPose();
    }
}
