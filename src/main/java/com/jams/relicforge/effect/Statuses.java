package com.jams.relicforge.effect;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.ui.LastingStatus;
import com.jams.relicforge.core.ui.StackEntry;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Lasting status in play (rf258, core.ui.LastingStatus): a cell on the stack display for as long as a power's effect
 * lasts, with its timer, seen by the creature itself (over the relic panel) and by everyone near (over its head).
 * <ul>
 *   <li>{@link #show}: for a number of ticks. A {@code holds} check, asked each time the display is sent, ends it early
 *   when what it shows is gone (a guard's protector died, a taunt was lifted), so no system has to remember to.</li>
 *   <li>{@link #hold}: while it's renewed, with no timer (a data boon, renewed every second).</li>
 * </ul>
 * Kept in the creature's Afflictions, in memory: like the effects they show, they don't outlast a reload.
 */
public final class Statuses {
    private Statuses() {}

    /** A held status lapses this long after its last renewal. */
    public static final int HELD_GRACE = 50;
    /** What a held status's cell is told it has left: a timer that never visibly runs (like a kept vow). */
    private static final int HELD_TIMER = 1_000_000;

    public static final class Status {
        LastingStatus kind;
        final String icon;
        final int colour;
        String name;
        long until;
        final boolean held;
        final long since;
        @Nullable
        final Predicate<LivingEntity> holds;

        Status(LastingStatus kind, String icon, int colour, String name, long until, boolean held, long since,
               @Nullable Predicate<LivingEntity> holds) {
            this.kind = kind;
            this.icon = icon;
            this.colour = colour;
            this.name = name;
            this.until = until;
            this.held = held;
            this.since = since;
            this.holds = holds;
        }
    }

    /**
     * Shows {@code kind} on {@code on} for {@code ticks} under {@code key} (a recast under the same key refreshes it),
     * named {@code name} (from {@link LastingStatus#text}). {@code holds} may end it sooner; null for none.
     */
    public static void show(LivingEntity on, String key, LastingStatus kind, int colour, int ticks, String name,
                            @Nullable Predicate<LivingEntity> holds) {
        show(on, key, kind, kind.glyph(), colour, ticks, name, holds);
    }

    public static void show(LivingEntity on, String key, LastingStatus kind, String icon, int colour, int ticks, String name,
                            @Nullable Predicate<LivingEntity> holds) {
        if (on.level().isClientSide() || ticks <= 0) return;
        long now = on.level().getGameTime();
        Afflictions.get(on).ifPresent(a -> a.statuses.put(key, new Status(kind, icon, colour, name, now + ticks, false, now, holds)));
    }

    /** The usual case: {@code kind} from the relic cast in {@code ctx}, in its colour, keyed by the relic. */
    public static void show(CastContext ctx, LivingEntity on, LastingStatus kind, int ticks, @Nullable Predicate<LivingEntity> holds,
                            String... args) {
        show(on, kind.id() + ":" + ctx.genome().seed(), kind, colour(ctx.genome()), ticks, kind.text(args), holds);
    }

    /** Shows {@code kind} on {@code on} while it's renewed (at least every {@link #HELD_GRACE} ticks), with no timer. */
    public static void hold(LivingEntity on, String key, LastingStatus kind, String icon, int colour, String name) {
        if (on.level().isClientSide()) return;
        long now = on.level().getGameTime();
        Afflictions.get(on).ifPresent(a -> {
            Status old = a.statuses.get(key);
            long since = old != null && old.held ? old.since : now;
            a.statuses.put(key, new Status(kind, icon, colour, name, now + HELD_GRACE, true, since, null));
        });
    }

    /** Turns a status that's showing into {@code kind} (a shape whose cover was blown), keeping its glyph and timer. */
    public static void change(LivingEntity on, String key, LastingStatus kind, String name) {
        Afflictions.get(on).ifPresent(a -> {
            Status s = a.statuses.get(key);
            if (s == null) return;
            s.kind = kind;
            s.name = name;
        });
    }

    public static void end(LivingEntity on, String key) {
        if (!on.level().isClientSide()) Afflictions.get(on).ifPresent(a -> a.statuses.remove(key));
    }

    /** The colour a relic's status cells take: its first element's. */
    public static int colour(@Nullable RelicGenome genome) {
        if (genome != null && !genome.elements().isEmpty()) return ElementStyle.of(genome.elements().get(0)).color();
        return 0xE8E0C8;
    }

    /** The cells for {@code entity}'s statuses; drops those that ran out or no longer hold. */
    static void entries(LivingEntity entity, Afflictions a, List<StackEntry> out) {
        if (a.statuses.isEmpty()) return;
        long now = entity.level().getGameTime();
        for (Iterator<Map.Entry<String, Status>> it = a.statuses.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Status> e = it.next();
            Status s = e.getValue();
            if (s.until <= now || s.holds != null && !s.holds.test(entity)) {
                it.remove();
                continue;
            }
            int left = s.held ? (int) Math.max(1, HELD_TIMER - (now - s.since)) : (int) (s.until - now);
            out.add(new StackEntry(s.kind.kind(), e.getKey().hashCode(), s.icon, s.name, s.colour, 0, 0, 0, left, false));
        }
    }
}
