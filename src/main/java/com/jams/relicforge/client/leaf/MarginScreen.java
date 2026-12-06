package com.jams.relicforge.client.leaf;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.leaf.margin.MarginView;
import com.jams.relicforge.network.MarginActionPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Document family. The Margin on screen (New Leaf depth pass, step 2): {@link MarginView} over the whole window, opened from the
 * Ledger's Pages tab. Closing it goes back to the Ledger it came from.
 */
public class MarginScreen extends Screen {
    private final MarginView view;
    private final BlockPos at;
    private final String source;
    private final Screen parent;

    public MarginScreen(MarginView.Data data, BlockPos at, String source, Screen parent) {
        super(Component.translatable("margin.relicforge.title"));
        this.view = new MarginView(data);
        this.at = at;
        this.source = source == null ? "" : source;
        this.parent = parent;
    }

    void update(MarginView.Data data) {
        view.update(data);
    }

    @Override
    public void tick() {
        view.tick();
        send(view.poll());
        cues();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button > 1) return super.mouseClicked(x, y, button);
        send(view.press(x, y, button));
        cues();
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        view.drag(x, y);
        cues();
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        send(view.release(x, y, button));
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        view.scroll(x, y, delta);
        return true;
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        view.type(ch);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 259) { // backspace
            view.backspace();
            return true;
        }
        if (key == 256 && view.escape()) return true;
        // Letters, digits and space type into the search, so the inventory key types too instead of closing.
        if (key >= 32 && key <= 96) return true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    private void send(MarginView.Action a) {
        if (a == null || Minecraft.getInstance().player == null) return;
        ModNetwork.CHANNEL.sendToServer(new MarginActionPacket(a.kind().ordinal(), a.keys(), a.value(), at, source));
    }

    /** The quill's sounds: a scratch, a slower red stroke, wax, a scrape, a dull refusal. */
    private void cues() {
        Minecraft mc = Minecraft.getInstance();
        for (MarginView.Cue c : view.cues()) {
            SoundEvent s;
            float pitch, volume;
            switch (c) {
                case QUILL -> { s = SoundEvents.VILLAGER_WORK_CARTOGRAPHER; pitch = 1.5f; volume = 0.35f; }
                case RUBRIC -> { s = SoundEvents.VILLAGER_WORK_CARTOGRAPHER; pitch = 0.7f; volume = 0.5f; }
                case SEAL -> { s = SoundEvents.HONEYCOMB_WAX_ON; pitch = 0.8f; volume = 0.7f; }
                case ERASE -> { s = SoundEvents.BRUSH_GENERIC; pitch = 1.2f; volume = 0.6f; }
                case REFUSE -> { UiSounds.click(0.5f, 0.25f); continue; }
                case OPEN -> { UiSounds.page(0.9f, 0.6f); continue; }
                default -> { UiSounds.click(1.4f, 0.3f); continue; }
            }
            mc.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g);
        GuiCanvas canvas = new GuiCanvas(g, mx, my, 1);
        view.draw(canvas, 0, 0, width, height, mx, my, partialTick);
        canvas.drawTooltip(width);
    }
}
