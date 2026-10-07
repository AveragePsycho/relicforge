package com.jams.relicforge.panel;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.rite.RiteRuntime;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Relic panels (rf83): one screen for everything a relic lets its bearer set. Each part with options
 * (its rite through {@link com.jams.relicforge.rite.RiteHandler#panel}, or any other {@link PageSource})
 * describes a page; {@link Panels} keeps the session and checks every action. The subject is
 * "relic:&lt;seed&gt;", the relic in the bearer's core or hands.
 */
public final class RelicPanels {
    private RelicPanels() {}

    public static final String PREFIX = "relic:";

    /** A part of a relic that adds a page to its panel (the rite is one; others register here). */
    public interface PageSource {
        /** The page for this relic, or null when it has nothing to set. */
        Page page(ServerPlayer player, ItemStack stack, RelicGenome genome, Map<String, String> view);

        /** {@code action} on this source's page, already checked against it. */
        void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, PanelAction action, Map<String, String> view);
    }

    private static final List<PageSource> SOURCES = new CopyOnWriteArrayList<>();

    static {
        // The rite's page first.
        register(new PageSource() {
            @Override
            public Page page(ServerPlayer player, ItemStack stack, RelicGenome genome, Map<String, String> view) {
                Rite rite = genome.signature().rite();
                return rite.none() ? null : RiteRuntime.handler(rite.kind()).panel(player, stack, genome, rite, view);
            }

            @Override
            public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, PanelAction action, Map<String, String> view) {
                Rite rite = genome.signature().rite();
                if (!rite.none()) RiteRuntime.handler(rite.kind()).apply(player, stack, genome, rite, action, view);
            }
        });
        Panels.resolver(PREFIX, (player, id) -> {
            try {
                return subject(player, Long.parseLong(id.substring(PREFIX.length())));
            } catch (NumberFormatException e) {
                return null;
            }
        });
    }

    public static void register(PageSource source) {
        SOURCES.add(source);
    }

    /** The relic with this seed as a panel subject, or null if the player no longer holds it. */
    public static Panels.Subject subject(ServerPlayer player, long seed) {
        if (RelicNbt.fromStack(ThrallService.relicStack(player, seed)).isEmpty()) return null;
        return new Panels.Subject() {
            @Override
            public String id() {
                return PREFIX + seed;
            }

            @Override
            public Panels.Built build(Map<Integer, Map<String, String>> views) {
                ItemStack stack = ThrallService.relicStack(player, seed);
                RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
                List<Page> pages = new ArrayList<>();
                Map<String, Integer> sources = new HashMap<>();
                if (g == null) return new Panels.Built(new Panel(id(), Txt.lit(""), 0xC8A050, pages), sources);
                for (int i = 0; i < SOURCES.size(); i++) {
                    Page p = SOURCES.get(i).page(player, stack, g, views.getOrDefault(i, Map.of()));
                    if (p == null || sources.containsKey(p.id())) continue;
                    pages.add(p);
                    sources.put(p.id(), i);
                }
                int accent = com.jams.relicforge.core.visual.VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
                return new Panels.Built(new Panel(id(), Txt.lit(g.name()), accent, pages), sources);
            }

            @Override
            public void apply(int source, PanelAction action, Map<String, String> view) {
                ItemStack stack = ThrallService.relicStack(player, seed);
                RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
                if (g == null || source < 0 || source >= SOURCES.size()) return;
                SOURCES.get(source).apply(player, stack, g, action, view);
                SpatialCore.get(player).ifPresent(SpatialCore::markAllDirty);
            }
        };
    }

    /** Whether this relic has anything for a panel (so a sneak-use opens it). */
    public static boolean offers(ServerPlayer player, ItemStack stack) {
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null) return false;
        for (PageSource src : SOURCES) if (src.page(player, stack, g, Map.of()) != null) return true;
        return false;
    }

    /** Opens the panel of the relic with this seed (in the core or a hand); says so when it has nothing. */
    public static void open(ServerPlayer player, long seed) {
        Panels.Subject s = subject(player, seed);
        if (s == null) return;
        if (!Panels.open(player, s)) {
            RelicGenome g = RelicNbt.fromStack(ThrallService.relicStack(player, seed)).orElse(null);
            player.displayClientMessage(Component.translatable("message.relicforge.panel.nothing", g == null ? "" : g.name())
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    /** Opens the panel of the relic in the selected core slot. */
    public static void openSelected(ServerPlayer player) {
        SpatialCore.get(player).ifPresent(core -> {
            RelicGenome g = core.genome(core.selected());
            if (g == null) player.displayClientMessage(Component.translatable("message.relicforge.panel.no_relic")
                    .withStyle(ChatFormatting.GRAY), true);
            else open(player, g.seed());
        });
    }
}
