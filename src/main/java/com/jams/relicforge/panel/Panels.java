package com.jams.relicforge.panel;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.panel.ActionBudget;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PanelPacket;
import net.minecraft.server.level.ServerPlayer;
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

    private record Session(String subject, Map<Integer, Map<String, String>> views) {}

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
        send(player, panel, true);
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
        if (now != null) send(player, now.build(s.views()).panel(), false);
    }

    /** Sends the panel again to whoever has {@code subjectId} open (the world changed under it). */
    public static void refresh(net.minecraft.server.MinecraftServer server, String subjectId) {
        for (Map.Entry<UUID, Session> e : SESSIONS.entrySet()) {
            if (!e.getValue().subject().equals(subjectId)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Subject subject = p == null ? null : resolve(p, subjectId);
            if (subject != null) send(p, subject.build(e.getValue().views()).panel(), false);
        }
    }

    public static void forget(UUID player) {
        SESSIONS.remove(player);
        BUDGETS.remove(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    private static void send(ServerPlayer player, Panel panel, boolean open) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PanelPacket(panel.toJson(), open));
    }
}
