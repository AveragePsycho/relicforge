package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. rf750 (forging rework): the Soul Font's binding. The rings are the altar's game, with the piece's elements and the
 * sacrifice's; the soul's rank sits over them in its colour (none: the piece binds Common). At a high enough font, the
 * sacrifice's affixes are on offer down the side: pick one for the piece to echo. rf758: a full 5x5 rim's second
 * sacrifice adds its affixes below; an affix both carry echoes stronger.
 */
public class SoulScreen extends ResonanceScreen {
    private final List<StageOpenPacket.Choice> echoes;
    private final List<Button> echoButtons = new ArrayList<>();
    private String echo = "";
    private final String soul;

    public SoulScreen(StageOpenPacket open) {
        super(open);
        echoes = open.choices().isEmpty() ? List.of() : open.choices().get(0);
        soul = open.options().size() > 1 ? open.options().get(1) : "";
        if (!echoes.isEmpty()) panelW = 392;
    }

    @Override
    protected void init() {
        super.init();
        echoButtons.clear();
        // rf758: a second sacrifice's affixes follow the first's, set a little apart.
        int gap = 0;
        for (int i = 0; i < Math.min(7, echoes.size()); i++) {
            StageOpenPacket.Choice c = echoes.get(i);
            if (gap == 0 && i > 0 && c.id().startsWith("b")) gap = 4;
            Button b = button(c.label(), btn -> pick(c.id()), px + 262, py + 40 + i * 18 + gap, 120, 16);
            echoButtons.add(addRenderableWidget(b));
        }
    }

    private void pick(String id) {
        echo = echo.equals(id) ? "" : id;
        sound(com.jams.relicforge.registry.ModSounds.forge("soul"), echo.isEmpty() ? 0.8f : 1.3f, 0.6f);
    }

    @Override
    protected boolean soulLook() {
        return true;
    }

    @Override
    protected String lean() {
        return echo;
    }

    private static int rankColour(String id) {
        try {
            Integer c = com.jams.relicforge.item.RelicItem.color(com.jams.relicforge.core.relic.Rarity.byId(id)).getColor();
            return c == null ? ForgeKit.rgb(ForgeKit.WHITE) : c;
        } catch (RuntimeException e) {
            return ForgeKit.rgb(ForgeKit.WHITE);
        }
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.drawGame(g, mouseX, mouseY, partialTick);
        Component rank = soul.isEmpty() ? Component.translatable("screen.relicforge.soul.none")
                : Component.translatable("rarity.relicforge." + soul);
        int colour = soul.isEmpty() ? MUTED : ForgeKit.BLACK | rankColour(soul);
        g.drawString(font, rank, scene()[0] + 6, scene()[1] + 4, colour, false);
        if (!echoes.isEmpty()) g.drawString(font, Component.translatable("screen.relicforge.soul.echo"), px + 262, py + 26, MUTED, false);
        for (int i = 0; i < echoButtons.size(); i++) {
            if (echoes.get(i).id().equals(echo)) {
                Button b = echoButtons.get(i);
                g.fill(b.getX() - 2, b.getY() - 2, b.getX() + b.getWidth() + 2, b.getY() - 1, GOLD);
                g.fill(b.getX() - 2, b.getY() + b.getHeight() + 1, b.getX() + b.getWidth() + 2, b.getY() + b.getHeight() + 2, GOLD);
            }
        }
    }
}
