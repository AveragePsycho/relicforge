package com.jams.relicforge.panel;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PanelPacket;
import com.jams.relicforge.rite.RiteRuntime;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Relic panels on the server (rf83): one screen for everything a relic lets its bearer set. Each part
 * with options (its rite through {@link com.jams.relicforge.rite.RiteHandler#panel}, or any other
 * {@link PageSource}) describes a page; this builds the panel, sends it, checks every action the client
 * sends against the panel as it would be built right now, hands it to the part, and sends the result.
 * Nothing else opens a relic screen or reads a relic screen's packets.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID)
public final class RelicPanels {
    private RelicPanels() {}

    /** A part of a relic that adds a page to its panel (the rite is one; others register here). */
    public interface PageSource {
        /** The page for this relic, or null when it has nothing to set. */
        Page page(ServerPlayer player, ItemStack stack, RelicGenome genome, Map<String, String> view);

        /** {@code action} on this source's page, already checked against it. */
        void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, PanelAction action, Map<String, String> view);
    }

    private static final List<PageSource> SOURCES = new CopyOnWriteArrayList<>();
    /** What each player has open: the relic, and their view of each page. Forgotten on logout. */
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private record Session(long relic, Map<Integer, Map<String, String>> views) {}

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
    }

    public static void register(PageSource source) {
        SOURCES.add(source);
    }

    /** Whether this relic has anything for a panel (so a sneak-use opens it). */
    public static boolean offers(ServerPlayer player, ItemStack stack) {
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        return g != null && !build(player, stack, g, Map.of()).panel().pages().isEmpty();
    }

    /** Opens the panel of the relic with this seed (in the core or a hand); says so when it has nothing. */
    public static void open(ServerPlayer player, long seed) {
        ItemStack stack = ThrallService.relicStack(player, seed);
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null) return;
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || s.relic() != seed) {
            s = new Session(seed, new HashMap<>());
            SESSIONS.put(player.getUUID(), s);
        }
        Panel panel = build(player, stack, g, s.views()).panel();
        if (panel.pages().isEmpty()) {
            player.displayClientMessage(Component.translatable("message.relicforge.panel.nothing", g.name())
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        send(player, panel, true);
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

    /** The client used a widget on the panel of relic {@code seed}. */
    public static void act(ServerPlayer player, long seed, PanelAction action) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || s.relic() != seed) return;
        ItemStack stack = ThrallService.relicStack(player, seed);
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null) return;
        Built built = build(player, stack, g, s.views());
        Integer src = built.sources().get(action.page());
        if (src != null && action.check(built.panel()) == null) {
            Map<String, String> view = s.views().computeIfAbsent(src, k -> new HashMap<>());
            if (action.viewOnly(built.panel())) {
                view.put(action.widget(), action.value());
            } else {
                SOURCES.get(src).apply(player, stack, g, action, view);
                SpatialCore.get(player).ifPresent(SpatialCore::markAllDirty);
            }
        }
        // Always answer with the panel as it now stands, so a refused click snaps back too.
        stack = ThrallService.relicStack(player, seed);
        g = RelicNbt.fromStack(stack).orElse(null);
        if (g != null) send(player, build(player, stack, g, s.views()).panel(), false);
    }

    public static void forget(UUID player) {
        SESSIONS.remove(player);
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    /** A panel, and which source built each of its pages (by page id). */
    private record Built(Panel panel, Map<String, Integer> sources) {}

    private static Built build(ServerPlayer player, ItemStack stack, RelicGenome g, Map<Integer, Map<String, String>> views) {
        List<Page> pages = new ArrayList<>();
        Map<String, Integer> sources = new HashMap<>();
        for (int i = 0; i < SOURCES.size(); i++) {
            Page p = SOURCES.get(i).page(player, stack, g, views.getOrDefault(i, Map.of()));
            if (p == null || sources.containsKey(p.id())) continue;
            pages.add(p);
            sources.put(p.id(), i);
        }
        int accent = com.jams.relicforge.core.visual.VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
        return new Built(new Panel(g.seed(), Txt.lit(g.name()), accent, pages), sources);
    }

    private static void send(ServerPlayer player, Panel panel, boolean open) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PanelPacket(panel.toJson(), open));
    }
}
