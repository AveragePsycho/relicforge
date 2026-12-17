package com.jams.relicforge.client.guide;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Document family. The Smith's Guide on screen. The book itself (chapter tabs, each page's live picture and caption,
 * page dots and arrows) is {@link GuideView}, drawn through {@link GuiCanvas}; this screen shrinks it
 * to fit small windows, maps the mouse into it, and turns pages on clicks, the arrow keys, Page
 * Up/Down and the mouse wheel. Hovering an item or a cut-short title shows its tooltip. The last
 * chapter and page stay open between readings. The book shown is the reader's own: pages that wait on an advancement
 * appear once it's earned ({@link GuideUnlocks}).
 */
public class GuideScreen extends Screen {
    private GuideView view;
    private float uiScale = 1;
    private int px, py;

    public GuideScreen() {
        super(Component.translatable("item.relicforge.smiths_guide"));
    }

    public static void open() {
        // Workshop guidance T8: opened with a workpiece in hand, the book opens on the forging path, held at the piece's stop.
        if (Here.of() != null) {
            GuideBook book = GuideBook.get().shownTo(GuideUnlocks::earned);
            for (int c = 0; c < book.chapters().size(); c++) {
                if (!"workshop".equals(book.chapters().get(c).id)) continue;
                GuideScreen screen = new GuideScreen();
                screen.view = new GuideView(book, c, 0).reads(GuideReads::unread, GuideReads::read);
                Minecraft.getInstance().setScreen(screen);
                return;
            }
        }
        Minecraft.getInstance().setScreen(new GuideScreen());
    }

    /** Workshop guidance T8: the held workpiece's next stop on the forging path, as ForgePath reads it. */
    static final class Here {
        static String[] of() {
            var p = Minecraft.getInstance().player;
            if (p == null) return null;
            var stack = com.jams.relicforge.workshop.WorkpieceNbt.is(p.getMainHandItem()) ? p.getMainHandItem()
                    : com.jams.relicforge.workshop.WorkpieceNbt.is(p.getOffhandItem()) ? p.getOffhandItem() : null;
            if (stack == null) return null;
            var w = com.jams.relicforge.workshop.WorkpieceNbt.read(stack);
            var next = w.next();
            if (next == null || !(w.cast() || w.relicCast())) return null;
            String id = com.jams.relicforge.block.Station.next(w, next).id();
            if (next == com.jams.relicforge.core.workshop.Stage.FINISH) id = "grindstone_mill"; // the path's one finishing stop
            return new String[]{w.relicCast() ? "relic" : "gear", id};
        }
    }

    /**
     * Opens the book on the page that waits on {@code unlock}, written in already (mid-game E1: a torn page just read is
     * tucked in before the server's word that it counts arrives).
     */
    public static void openOn(String unlock) {
        GuideBook book = GuideBook.get().shownTo(id -> id.equals(unlock) || GuideUnlocks.earned(id));
        GuideScreen screen = new GuideScreen();
        for (int c = 0; c < book.chapters().size(); c++) {
            var pages = book.chapters().get(c).pages();
            for (int p = 0; p < pages.size(); p++) if (unlock.equals(pages.get(p).unlock())) screen.view = new GuideView(book, c, p).reads(GuideReads::unread, GuideReads::read);
        }
        Minecraft.getInstance().setScreen(screen);
    }

    @Override
    protected void init() {
        // Guide pass (2026-10-27, Q4 A): the pages that read the reader's own things.
        com.jams.relicforge.core.guide.visual.MaterialShelf.FOUND = FoundAlloys::has;
        com.jams.relicforge.core.guide.visual.ShardLedger.HELD = GuideScreen::shards;
        com.jams.relicforge.core.guide.visual.ForgePath.HERE = Here::of;
        if (view == null) view = new GuideView(GuideBook.get().shownTo(GuideUnlocks::earned)).reads(GuideReads::unread, GuideReads::read);
        uiScale = Math.min(1f, Math.min((width - 8) / (float) GuideView.W, (height - 8) / (float) GuideView.H));
        int w = (int) Math.ceil(width / uiScale), h = (int) Math.ceil(height / uiScale);
        px = (w - GuideView.W) / 2;
        py = (h - GuideView.H) / 2;
    }

    /** The relic shards the reader carries, Common to Mythic. */
    private static int[] shards() {
        var player = Minecraft.getInstance().player;
        if (player == null) return null;
        int[] out = new int[5];
        for (net.minecraft.world.item.ItemStack s : player.getInventory().items)
            com.jams.relicforge.item.RelicShardItem.rarity(s).ifPresent(r -> out[Math.min(4, r.ordinal())] += s.getCount());
        return out;
    }

    private void pageSound() {
        UiSounds.page(1f, 0.25f);
    }

    private void turn(int d) {
        if (view.turn(d)) pageSound();
    }

    @Override
    public void tick() {
        view.tick();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            turn(1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) {
            turn(-1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && view.click(x / uiScale - px, y / uiScale - py)) {
            pageSound();
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        turn(delta < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        renderBackground(g);
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        double mx = rawX / uiScale, my = rawY / uiScale;
        GuiCanvas canvas = new GuiCanvas(g, mx, my, uiScale);
        view.draw(canvas, px, py, mx, my, partialTick);
        canvas.drawTooltip((int) Math.ceil(width / uiScale));
        g.pose().popPose();
    }
}
