package com.jams.relicforge.effect;

import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.ui.StackEntry;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StackSyncPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sends what is stacking on a creature to the clients that can see it (rf71), for the stack display:
 * signature afflictions and blessings, relic payoff stacks, damage over time, Prison and Sunder, and (rf258) the
 * lasting status of powers (effect.Statuses).
 * Checked every {@link #CHECK_TICKS}; sent when something other than a timer changed, and every
 * {@link #REFRESH_TICKS} while anything is there, so timers stay true and newcomers catch up.
 */
public final class StackSync {
    private StackSync() {}

    static final int CHECK_TICKS = 5, REFRESH_TICKS = 40;
    private static final int PRISON_COLOUR = 0x9FE6FF, SUNDER_COLOUR = 0xE0A040;

    /** From the living tick, server side. */
    public static void tick(LivingEntity entity, Afflictions a) {
        if (entity.tickCount % CHECK_TICKS != 0) return;
        boolean empty = a.isEmpty() && a.statuses.isEmpty() && !com.jams.relicforge.support.SupportService.hasBarrier(entity);
        if (empty && !a.synced) return;
        List<StackEntry> entries = empty ? List.of() : entries(entity, a);
        int key = StackEntry.changeKey(entries);
        boolean refresh = !entries.isEmpty() && (entity.tickCount % REFRESH_TICKS == 0 || timerRestarted(entries, a, entity.tickCount));
        if (key == a.syncKey && a.synced == !entries.isEmpty() && !refresh) return;
        a.syncKey = key;
        a.synced = !entries.isEmpty();
        a.syncedEntries = entries;
        a.syncedAt = entity.tickCount;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), new StackSyncPacket(entity.getId(), entries));
    }

    /** A timer jumped back up since the last send (a gain at full stacks), which the client can't guess. */
    private static boolean timerRestarted(List<StackEntry> now, Afflictions a, int tick) {
        int elapsed = tick - a.syncedAt;
        for (StackEntry e : now) {
            for (StackEntry old : a.syncedEntries) {
                if (old.kind() == e.kind() && old.key() == e.key() && e.ticksLeft() > old.ticksLeft() - elapsed + CHECK_TICKS) return true;
            }
        }
        return false;
    }

    /** A player started seeing {@code entity}: show them its stacks at once. */
    public static void sendTo(ServerPlayer player, LivingEntity entity) {
        Afflictions.get(entity).ifPresent(a -> {
            if (a.isEmpty() && a.statuses.isEmpty() && !com.jams.relicforge.support.SupportService.hasBarrier(entity)) return;
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StackSyncPacket(entity.getId(), entries(entity, a)));
        });
    }

    static List<StackEntry> entries(LivingEntity entity, Afflictions a) {
        List<StackEntry> out = new ArrayList<>();
        StackEntry barrier = com.jams.relicforge.support.SupportService.stackEntry(entity);
        if (barrier != null) out.add(barrier);
        signatures(out, a.blessings, StackEntry.Kind.BLESSING);
        signatures(out, a.marks, StackEntry.Kind.MARK);
        TenetService.entries(entity, a, out); // rf119: brands and held vows, one cell each, no count
        Statuses.entries(entity, a, out); // rf258: lasting status (resists, guards, links, mends, shapes, taunts...)
        for (Map.Entry<Long, Afflictions.RelicStacks> e : a.stacks.entrySet()) {
            Afflictions.RelicStacks s = e.getValue();
            if (s.effects == null || s.state.stacks() <= 0) continue;
            boolean payoff = s.effects.hasPayoff();
            out.add(new StackEntry(StackEntry.Kind.RELIC, e.getKey(), payoff ? s.effects.payoff() : "stacks",
                    payoff ? s.effects.payoffName() : s.effects.stackName(), colour(s.style, s.genome), s.state.stacks(),
                    s.effects.maxStacks(), payoff ? s.effects.threshold() : 0, s.state.ticksLeft(), false));
        }
        for (Map.Entry<Long, Afflictions.Dot> e : a.dots.entrySet()) {
            Afflictions.Dot d = e.getValue();
            out.add(new StackEntry(StackEntry.Kind.DOT, e.getKey(), "dot", "", colour(d.style, d.genome), 0, 0, 0, d.ticksLeft, false));
        }
        if (a.prisonTicks > 0) {
            out.add(new StackEntry(StackEntry.Kind.PRISON, 0, "prison", "", a.prisonGenome == null ? PRISON_COLOUR : colour(null, a.prisonGenome),
                    0, 0, 0, a.prisonTicks, false));
        }
        if (a.sunderTicks > 0) {
            out.add(new StackEntry(StackEntry.Kind.SUNDER, 0, "sunder", "", a.sunderGenome == null ? SUNDER_COLOUR : colour(null, a.sunderGenome),
                    0, 0, 0, a.sunderTicks, false));
        }
        out.sort(StackEntry.ORDER);
        return out.size() > StackEntry.MAX_ROWS ? List.copyOf(out.subList(0, StackEntry.MAX_ROWS)) : out;
    }

    private static void signatures(List<StackEntry> out, Map<Long, Afflictions.SignatureStacks> map, StackEntry.Kind kind) {
        for (Map.Entry<Long, Afflictions.SignatureStacks> e : map.entrySet()) {
            Afflictions.SignatureStacks s = e.getValue();
            Signature sig = s.sig;
            if (sig == null || s.state.stacks() <= 0) continue;
            String icon = sig.facets().isEmpty() ? "stacks" : sig.facets().get(0).kind();
            boolean ready = s.state.full(sig) && sig.consumeNeedsFull() && !sig.consumesAtOnce();
            out.add(new StackEntry(kind, e.getKey(), icon, sig.name(), colour(s.style, s.genome), s.state.stacks(), sig.maxStacks(), 0,
                    s.state.ticksLeft(), ready));
        }
    }

    private static int colour(ElementStyle style, RelicGenome genome) {
        if (genome != null && !genome.elements().isEmpty()) return ElementStyle.of(genome.elements().get(0)).color();
        return style != null ? style.color() : 0xFFFFFF;
    }
}
