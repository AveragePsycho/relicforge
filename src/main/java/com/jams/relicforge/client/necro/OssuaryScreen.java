package com.jams.relicforge.client.necro;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.Ossuary;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallBodies;
import com.jams.relicforge.core.summon.ThrallRecipe;
import com.jams.relicforge.core.summon.ThrallSpec;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OssuaryRecipePacket;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The ossuary (rf58): shape the next thrall a necromancer relic raises. Pick which remains is its
 * body, then graft parts from the others into each slot (and growths onto it), up to the rite's
 * graft limit. The preview is the thrall as it will rise, built by the same code the server uses
 * (core.summon.Grafting), turning with the mouse.
 */
public class OssuaryScreen extends Screen {
    private static final int W = 340, H = 214, LIST_W = 112, ROW = 18;
    private static final List<String> PART_SLOTS = List.of(Grafting.HEAD, Grafting.ARM_L, Grafting.ARM_R, Grafting.LEG_L, Grafting.LEG_R,
            Grafting.SKIN);

    private final boolean offhand;
    private final RelicGenome relic;
    private final Ossuary ossuary;
    private final ThrallSpec spec;
    private ThrallRecipe recipe;
    private List<BodyGenome> bodies = List.of();
    private Grafting.Result result;
    private Facsimile preview;
    /** The donor the growth row adds from. */
    private int growthDonor;

    public OssuaryScreen(boolean offhand, RelicGenome relic, Ossuary ossuary) {
        super(Component.translatable("screen.relicforge.ossuary.title", relic.name()));
        this.offhand = offhand;
        this.relic = relic;
        this.ossuary = ossuary;
        this.spec = ThrallSpec.of(relic.signature().rite());
        this.recipe = ossuary.recipe();
    }

    public static void open(boolean offhand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ItemStack stack = mc.player.getItemInHand(offhand ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND);
        RelicGenome g = com.jams.relicforge.item.RelicNbt.fromStack(stack).orElse(null);
        Ossuary o = ThrallService.ossuary(stack);
        if (g == null || o.isEmpty()) return;
        mc.setScreen(new OssuaryScreen(offhand, g, o));
    }

    private int left() { return (width - W) / 2; }

    private int top() { return (height - H) / 2; }

    @Override
    protected void init() {
        try {
            bodies = ThrallBodies.all(RelicContent.bodies(), ossuary);
        } catch (RuntimeException e) {
            bodies = List.of();
        }
        rebuild();
    }

    /** Lays the buttons out again for the current recipe, and rebuilds the preview. */
    private void rebuild() {
        clearWidgets();
        int x = left(), y = top();
        List<Remains> rs = ossuary.remains();
        int base = recipe.baseIn(rs.size());
        // The remains: click one to make it the body.
        for (int i = 0; i < rs.size() && i < 9; i++) {
            final int idx = i;
            Component label = name(rs.get(i));
            if (i == base) label = label.copy().withStyle(ChatFormatting.GOLD);
            Button b = Button.builder(label, btn -> {
                recipe = recipe.withBase(idx);
                rebuild();
            }).bounds(x + 8, y + 26 + i * ROW, LIST_W, ROW - 2).build();
            b.active = i != base;
            addRenderableWidget(b);
        }
        // The slots: each cycles through the other remains (and back to its own).
        int gx = x + LIST_W + 16, used = recipe.grafts().size();
        boolean canGraft = spec.grafts() > 0;
        for (int s = 0; s < PART_SLOTS.size(); s++) {
            String slot = PART_SLOTS.get(s);
            int donor = donorOf(slot);
            Component label = Component.translatable("screen.relicforge.ossuary.slot." + slot,
                    donor < 0 ? Component.translatable("screen.relicforge.ossuary.own") : name(rs.get(donor)));
            Button b = Button.builder(label, btn -> {
                cycle(slot);
                rebuild();
            }).bounds(gx, y + 26 + s * ROW, 108, ROW - 2).build();
            b.active = canGraft && (donor >= 0 || used < spec.grafts()) && rs.size() > 1;
            addRenderableWidget(b);
        }
        // Growths: pick a donor, add one of its growths; clear them all.
        int gy = y + 26 + PART_SLOTS.size() * ROW;
        long growths = recipe.grafts().stream().filter(gr -> gr.slot().equals(Grafting.GROWTH)).count();
        Button from = Button.builder(Component.translatable("screen.relicforge.ossuary.growth_from", name(rs.get(Math.min(growthDonor, rs.size() - 1)))),
                btn -> {
                    growthDonor = (growthDonor + 1) % rs.size();
                    rebuild();
                }).bounds(gx, gy, 108, ROW - 2).build();
        from.active = canGraft;
        addRenderableWidget(from);
        Button add = Button.builder(Component.literal("+"), btn -> {
            recipe = recipe.withGraft(Grafting.GROWTH, Math.min(growthDonor, rs.size() - 1));
            rebuild();
        }).bounds(gx, gy + ROW, 52, ROW - 2).build();
        add.active = canGraft && used < spec.grafts();
        addRenderableWidget(add);
        Button clear = Button.builder(Component.translatable("screen.relicforge.ossuary.growths", growths), btn -> {
            recipe = recipe.withoutGraft(Grafting.GROWTH);
            rebuild();
        }).bounds(gx + 56, gy + ROW, 52, ROW - 2).build();
        clear.active = growths > 0;
        addRenderableWidget(clear);

        addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.ossuary.done"), btn -> onClose())
                .bounds(x + W - 68, y + H - 24, 60, 16).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.ossuary.reset"), btn -> {
            recipe = ThrallRecipe.NONE;
            rebuild();
        }).bounds(x + W - 132, y + H - 24, 60, 16).build());

        try {
            result = bodies.isEmpty() ? null : Grafting.build(RelicContent.bodies(), bodies, recipe, spec.grafts());
        } catch (RuntimeException e) {
            result = null;   // parts missing on this client: no preview, the server still checks the recipe
        }
        if (minecraft != null && minecraft.level != null && result != null) {
            if (preview == null) preview = ModEntities.FACSIMILE.get().create(minecraft.level);
            if (preview != null) preview.previewBody(result.body());
        }
    }

    private int donorOf(String slot) {
        for (ThrallRecipe.Graft g : recipe.grafts()) if (g.slot().equals(slot)) return g.donor();
        return -1;
    }

    /** The next remains (not the body itself) for a slot, then back to the body's own part. */
    private void cycle(String slot) {
        int size = ossuary.remains().size(), base = recipe.baseIn(size), d = donorOf(slot);
        for (int step = 1; step <= size; step++) {
            int next = d + step;
            if (next >= size) break;
            if (next != base) {
                recipe = recipe.withGraft(slot, next);
                return;
            }
        }
        recipe = recipe.withoutGraft(slot);
    }

    private static Component name(Remains r) {
        Component n = Component.translatable(r.name());
        return r.facsimile() ? n.copy().withStyle(ChatFormatting.LIGHT_PURPLE) : n;
    }

    @Override
    public void onClose() {
        if (!recipe.equals(ossuary.recipe())) {
            ModNetwork.CHANNEL.sendToServer(new OssuaryRecipePacket(offhand, Json.write(recipe.toMap())));
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, 0xE00C100E);
        g.renderOutline(x, y, W, H, 0xFF6F8F62);
        g.drawString(font, title.copy().withStyle(ChatFormatting.GREEN), x + 8, y + 8, 0xFFFFFFFF, true);
        g.drawString(font, Component.translatable("screen.relicforge.ossuary.grafts", recipe.grafts().size(), spec.grafts())
                .withStyle(ChatFormatting.GRAY), x + LIST_W + 16, y + 14, 0xFFFFFFFF, false);
        super.render(g, mouseX, mouseY, partialTick);

        // The thrall as it will rise.
        int px = x + W - 52, py = y + H - 40;
        g.fill(px - 44, y + 24, px + 44, py + 8, 0x40000000);
        if (preview != null && result != null) {
            float h = Math.max(0.6f, preview.getBbHeight());
            int scale = (int) Math.max(12, Math.min(48, 110 / h));
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, py, scale, px - mouseX, py - 60 - mouseY, preview);
        }
        // What the grafting refused, and why.
        if (result != null && !result.refused().isEmpty()) {
            int ry = y + H - 24 - 10 * Math.min(3, result.refused().size());
            for (int i = 0; i < Math.min(3, result.refused().size()); i++) {
                g.drawString(font, Component.literal(result.refused().get(i)).withStyle(ChatFormatting.RED), x + 8, ry + i * 10, 0xFFFFFFFF, false);
            }
        }
        if (spec.grafts() == 0) {
            g.drawString(font, Component.translatable("screen.relicforge.ossuary.no_grafts").withStyle(ChatFormatting.DARK_GRAY),
                    x + 8, y + H - 16, 0xFFFFFFFF, false);
        }
    }
}
