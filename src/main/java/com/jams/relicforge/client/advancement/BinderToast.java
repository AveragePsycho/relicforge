package com.jams.relicforge.client.advancement;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.FrameType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * A Relic Forge advancement's toast as a slip of lined paper taped on: "Filed under <divider>" in red pen, the title
 * in ink, and a red tick (2026-10-20). Replaces vanilla's AdvancementToast for our advancements only (BinderEvents).
 */
public class BinderToast implements Toast {
    private final Advancement advancement;
    private final String divider;
    private boolean playedSound;

    public BinderToast(Advancement advancement, String divider) {
        this.advancement = advancement;
        this.divider = divider;
    }

    @Override
    public int height() {
        return 36;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
        DisplayInfo info = advancement.getDisplay();
        if (info == null) return Visibility.HIDE;
        var font = toasts.getMinecraft().font;
        g.blit(BinderArt.TOAST, 0, 0, 0, 0, 160, 36, 160, 36);
        Component head = Component.translatable("binder.relicforge.toast", Component.translatable("binder.relicforge.divider." + divider));
        g.drawString(font, head, 29, 4, info.getFrame() == FrameType.CHALLENGE ? 0xFFB07A10 : BinderArt.RED_PEN, false);
        List<FormattedCharSequence> lines = font.split(info.getTitle(), 118);
        if (!lines.isEmpty()) g.drawString(font, lines.get(0), 29, 15, BinderArt.DARK_INK, false);
        BinderArt.tick(g, 148, 23);
        g.renderFakeItem(info.getIcon(), 5, 8);
        if (!playedSound && time > 0L) {
            playedSound = true;
            var sounds = toasts.getMinecraft().getSoundManager();
            sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.2f, 0.9f));
            if (info.getFrame() == FrameType.CHALLENGE) sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f));
        }
        return time >= 5000.0 * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }
}
