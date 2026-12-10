package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.ui.FitButton;
import com.jams.relicforge.client.ui.WorkshopSkin;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.network.BenchOpenPacket;
import com.jams.relicforge.network.ForgeActionPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Instrument family. rf750 (forging rework): the Pattern Bench. A button for each pattern it can press; a click presses a mold of it from
 * the clay the smith carries. The screen stays open so a set of molds can be pressed one after another.
 */
public class PatternBenchScreen extends Screen {
    private final BenchOpenPacket open;
    private int clay;
    private int px, py, panelW = 300, panelH;

    public PatternBenchScreen(BenchOpenPacket open) {
        super(Component.translatable("block.relicforge.pattern_bench"));
        this.open = open;
        this.clay = open.clay();
    }

    public static void open(BenchOpenPacket p) {
        Minecraft.getInstance().setScreen(new PatternBenchScreen(p));
    }

    /** Assemblies: the component kind whose molds are shown ("barrel"), or null for the top list. */
    private String group;

    @Override
    protected void init() {
        List<String> patterns = new java.util.ArrayList<>();
        java.util.LinkedHashSet<String> kinds = new java.util.LinkedHashSet<>();
        String prefix = com.jams.relicforge.workshop.Components.PREFIX;
        for (String id : open.patterns()) {
            if (!id.startsWith(prefix)) {
                if (group == null) patterns.add(id);
                continue;
            }
            String tail = id.substring(prefix.length());
            String kind = tail.contains(":") ? tail.substring(0, tail.indexOf(':')) : tail;
            if (group == null) {
                if (kinds.add(kind)) patterns.add(">" + kind);
            } else if (kind.equals(group)) {
                patterns.add(id);
            }
        }
        if (group != null) patterns.add("<");
        int cols = 4, bw = 68, bh = 16, gap = 3;
        int rows = (patterns.size() + cols - 1) / cols;
        panelH = Math.min(height - 8, 40 + rows * (bh + gap) + 10);
        px = (width - panelW) / 2;
        py = Math.max(4, (height - panelH) / 2);
        for (int i = 0; i < patterns.size(); i++) {
            String id = patterns.get(i);
            int bx = px + 10 + (i % cols) * (bw + gap), by = py + 34 + (i / cols) * (bh + gap);
            if (id.equals("<")) {
                addRenderableWidget(new FitButton(bx, by, bw, bh, Component.translatable("screen.relicforge.bench.back"), b -> regroup(null)));
            } else if (id.startsWith(">")) {
                String kind = id.substring(1);
                Component label = kind.equals(com.jams.relicforge.item.PartMoldItem.SHOT)
                        ? Component.translatable("item.relicforge.part_mold.shot")
                        : Component.translatable("screen.relicforge.bench.molds", Component.translatable("assembly.relicforge.kind." + kind));
                addRenderableWidget(new FitButton(bx, by, bw, bh, label,
                        b -> { if (kind.equals(com.jams.relicforge.item.PartMoldItem.SHOT)) press(id.replace(">", prefix)); else regroup(kind); }));
            } else if (id.startsWith(prefix)) {
                String[] t = id.substring(prefix.length()).split(":");
                Component label = t.length < 3 ? Component.literal(id)
                        : Component.translatable("screen.relicforge.bench.part",
                                Component.translatable("assembly.relicforge.variant." + t[0] + "." + t[1]),
                                Component.translatable("tooltip.relicforge.component.mount." + t[2]));
                addRenderableWidget(new FitButton(bx, by, bw, bh, label, b -> press(id)));
            } else {
                ArtifactKind k = ArtifactKind.byId(id);
                Component label = k != null ? Component.translatable("artifact.relicforge.kind." + id)
                        : Component.translatableWithFallback("pattern.relicforge." + id.replace(':', '.'), id);
                addRenderableWidget(new FitButton(bx, by, bw, bh, label, b -> press(id)));
            }
        }
    }

    private void regroup(String kind) {
        group = kind;
        clearWidgets();
        init();
    }

    private void press(String id) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        if (!p.isCreative() && clay < com.jams.relicforge.workshop.Patterns.CLAY) {
            p.playSound(net.minecraft.sounds.SoundEvents.WOOD_HIT, 0.6f, 0.6f);
            return;
        }
        if (!p.isCreative()) clay -= com.jams.relicforge.workshop.Patterns.CLAY;
        ModNetwork.CHANNEL.sendToServer(new ForgeActionPacket(open.pos(), "press", List.of(id)));
        p.playSound(net.minecraft.sounds.SoundEvents.MUD_PLACE, 0.8f, 1f);
    }

    @Override
    public void tick() {
        var p = Minecraft.getInstance().player;
        if (p == null || p.distanceToSqr(Vec3.atCenterOf(open.pos())) > 64) onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        WorkshopSkin.window(g, px, py, panelW, panelH, 750);
        WorkshopSkin.heading(g, font, title, px + 8, py + 7, px + panelW - 10);
        Component c = Component.translatable("screen.relicforge.bench.clay", clay);
        g.drawString(font, c, px + panelW - 10 - font.width(c), py + 22, clay >= com.jams.relicforge.workshop.Patterns.CLAY ? ForgeKit.Workshop.CLAY : com.jams.relicforge.core.ui.ForgeKit.BAD, false);
        super.render(g, mouseX, mouseY, partialTick);
    }
}
