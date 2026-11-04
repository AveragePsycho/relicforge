package com.jams.relicforge.panel;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.panel.ActionBudget;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PanelPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * Every panel on the server (rf90; relics' since rf83, carved faces' since rf90): what each player has
 * open, their view of it, and the one way an action gets in. A panel is about a <b>subject</b> named by
 * a string ("relic:&lt;seed&gt;", "face:&lt;...&gt;"); a resolver per prefix turns that back into a
 * {@link Subject} for this player, or null when they can no longer use it (the relic left them, they
 * walked away from the face). Every action is checked against the panel as it would be built right
 * now, applied by the page that built it, and answered with the panel as it then stands.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Panels {
    private Panels() {}

    /** What a panel is about, for one player at one moment. */
    public interface Subject {
        String id();

        /** The panel, with the views of each page (by source index) and which source built each page. */
        Built build(Map<Integer, Map<String, String>> views);

        /** {@code action}, already checked, on the page source {@code source} built. */
        void apply(int source, PanelAction action, Map<String, String> view);
    }

    public record Built(Panel panel, Map<String, Integer> sources) {}

    private static final Map<String, BiFunction<ServerPlayer, String, Subject>> RESOLVERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    /** Each player's action budget (rf389): a flood of actions is dropped rather than rebuilding the panel for each. */
    private static final Map<UUID, ActionBudget> BUDGETS = new ConcurrentHashMap<>();

    /**
     * Live panels: how often an on-screen panel is rebuilt to see if it changed (audit 2026-10-25, P3: twice a second,
     * each player on their own tick), and how often a mid-sized or a big one may be rebuilt and resent.
     */
    static final int LIVE_EVERY = 10, MID_EVERY = 20, MID = 1 << 13, BIG_EVERY = 40, BIG = 1 << 15;

    /**
     * What a player has open. {@code watching}: the client says it's on screen (PanelWatchPacket), so it's
     * kept current; {@code last} is the panel as last sent, so only a change goes out.
     */
    private static final class Session {
        final String subject;
        final Map<Integer, Map<String, String>> views;
        boolean watching;
        String last;
        int sentAt, builtAt;

        Session(String subject, Map<Integer, Map<String, String>> views) {
            this.subject = subject;
            this.views = views;
        }

        String subject() {
            return subject;
        }

        Map<Integer, Map<String, String>> views() {
            return views;
        }
    }

    /** Subjects whose id starts {@code prefix} are resolved by {@code resolver} (null: gone). */
    public static void resolver(String prefix, BiFunction<ServerPlayer, String, Subject> resolver) {
        RESOLVERS.put(prefix, resolver);
    }

    private static Subject resolve(ServerPlayer player, String id) {
        for (Map.Entry<String, BiFunction<ServerPlayer, String, Subject>> e : RESOLVERS.entrySet()) {
            if (id.startsWith(e.getKey())) return e.getValue().apply(player, id);
        }
        return null;
    }

    /** Opens {@code subject}'s panel (keeping the views if it was the last one open). False if it has no pages. */
    public static boolean open(ServerPlayer player, Subject subject) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.subject().equals(subject.id())) {
            s = new Session(subject.id(), new HashMap<>());
            SESSIONS.put(player.getUUID(), s);
        }
        Panel panel = subject.build(s.views()).panel();
        if (panel.pages().isEmpty()) return false;
        send(player, s, panel, true);
        return true;
    }

    /** The player used a widget on the panel of {@code subjectId}. */
    public static void act(ServerPlayer player, String subjectId, PanelAction action) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.subject().equals(subjectId)) return;
        if (!BUDGETS.computeIfAbsent(player.getUUID(), k -> new ActionBudget()).spend(player.server.getTickCount())) return;
        Subject subject = resolve(player, subjectId);
        if (subject == null) return;
        Built built = subject.build(s.views());
        Integer src = built.sources().get(action.page());
        if (src != null && action.check(built.panel()) == null) {
            Map<String, String> view = s.views().computeIfAbsent(src, k -> new HashMap<>());
            if (action.viewOnly(built.panel())) view.put(action.widget(), action.value());
            else subject.apply(src, action, view);
        }
        // Always answer with the panel as it now stands, so a refused click snaps back too.
        Subject now = resolve(player, subjectId);
        if (now != null) send(player, s, now.build(s.views()).panel(), false);
    }

    /** Sends the panel again to whoever has {@code subjectId} open (the world changed under it). */
    public static void refresh(net.minecraft.server.MinecraftServer server, String subjectId) {
        for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
            if (!e.getValue().subject().equals(subjectId)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Subject subject = p == null ? null : resolve(p, subjectId);
            if (subject != null) send(p, e.getValue(), subject.build(e.getValue().views()).panel(), false);
        }
    }

    /** The client opened or closed the panel about {@code subjectId} (only the panel it has a session for counts). */
    public static void watch(ServerPlayer player, String subjectId, boolean open) {
        Session s = SESSIONS.get(player.getUUID());
        if (s != null && s.subject().equals(subjectId)) s.watching = open;
    }

    /**
     * Live panels: every panel on screen is rebuilt a few times a second and sent again only when what it
     * shows changed (a cooldown ticking down, a charge filling, a room filling up), so every page is live
     * without any page doing anything. A panel whose subject is gone stops being watched.
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) return;
        net.minecraft.server.MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
            Session s = e.getValue();
            if (!s.watching || Math.floorMod(now + e.getKey().hashCode(), LIVE_EVERY) != 0) continue;
            int size = s.last == null ? 0 : s.last.length();
            if (now - s.builtAt < (size > BIG ? BIG_EVERY : size > MID ? MID_EVERY : 0)) continue;
            s.builtAt = now;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Subject subject = p == null ? null : resolve(p, s.subject());
            if (subject == null) {
                s.watching = false;
                continue;
            }
            Panel panel = subject.build(s.views()).panel();
            if (panel.pages().isEmpty()) continue;
            String json = panel.toJson();
            if (!json.equals(s.last)) send(p, s, json, false);
        }
    }

    /** The subject of the panel {@code player} has on screen just now, or null (P14b: a grand rite's tender). */
    public static String watching(ServerPlayer player) {
        Session s = SESSIONS.get(player.getUUID());
        return s != null && s.watching ? s.subject() : null;
    }

    public static void forget(UUID player) {
        SESSIONS.remove(player);
        BUDGETS.remove(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    private static void send(ServerPlayer player, Session s, Panel panel, boolean open) {
        send(player, s, panel.toJson(), open);
    }

    private static void send(ServerPlayer player, Session s, String json, boolean open) {
        s.last = json;
        s.sentAt = player.server.getTickCount();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PanelPacket(json, open));
    }
}
