package com.jams.relicforge.stats;

import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.KillXp;
import com.jams.relicforge.core.stats.XpRules;
import com.jams.relicforge.party.CrewLoot;
import com.jams.relicforge.party.Crews;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Kill XP for everyone who took part (audit 2026-10-25, P1, Q3 A; the rules are {@link KillXp}): an ordinary kill split
 * among its strikers, a boss in full to each, and a catch-up for a player well below their Crew.
 */
public final class KillPay {
    private KillPay() {}

    /** How far a boss's arena reaches for those who fought it (its strikers and their Crew-mates). */
    public static final double BOSS_RANGE = 96;

    /** Everyone who struck {@code victim} lately and is near it, {@code killer} (if any) always among them. */
    public static List<ServerPlayer> strikers(LivingEntity victim, ServerPlayer killer) {
        Set<ServerPlayer> out = new LinkedHashSet<>();
        if (killer != null) out.add(killer);
        out.addAll(CrewLoot.strikers(victim, CrewLoot.TOOK_PART, CrewRules.SHARE_RANGE));
        return new ArrayList<>(out);
    }

    /**
     * Who a boss pays: everyone who struck it during the fight, {@code killer} too, and their Crew-mates in the arena
     * (a healer who never landed a blow fought it as much).
     */
    public static List<ServerPlayer> fought(LivingEntity victim, ServerPlayer killer) {
        Set<ServerPlayer> struck = new LinkedHashSet<>();
        if (killer != null) struck.add(killer);
        struck.addAll(CrewLoot.strikers(victim, CrewLoot.TOOK_PART_BOSS, BOSS_RANGE));
        Set<ServerPlayer> out = new LinkedHashSet<>(struck);
        for (ServerPlayer p : struck) out.addAll(Crews.near(p, victim.position(), BOSS_RANGE));
        return new ArrayList<>(out);
    }

    /** An ordinary kill worth {@code xp}: an even share for each of {@code strikers}. */
    public static void split(Collection<ServerPlayer> strikers, long xp) {
        long share = KillXp.share(xp, strikers.size());
        for (ServerPlayer p : strikers) pay(p, share);
    }

    /** An ordinary kill whose worth depends on who struck it (XP balancing pass): each of {@code strikers} gets an even share of theirs. */
    public static void split(Collection<ServerPlayer> strikers, java.util.function.ToLongFunction<ServerPlayer> xpFor) {
        for (ServerPlayer p : strikers) pay(p, KillXp.share(xpFor.applyAsLong(p), strikers.size()));
    }

    /** A boss worth {@code xp}: the whole of it to each of {@code players}. */
    public static void each(Collection<ServerPlayer> players, long xp) {
        for (ServerPlayer p : players) pay(p, xp);
    }

    /**
     * XP balancing pass (X4): a boss pays each of {@code players} its levels at their own level, half for a kind they've
     * killed since their last New Leaf ({@code kind}, or the boss's own name), plus {@code extra} (its relics' worth).
     */
    public static void boss(Collection<ServerPlayer> players, XpRules.Boss boss, String kind, long extra) {
        String id = kind != null ? kind : boss.name().toLowerCase(java.util.Locale.ROOT);
        for (ServerPlayer p : players) {
            boolean first = com.jams.relicforge.spatial.SpatialCore.get(p).map(c -> c.stats().firstBoss(id)).orElse(true);
            pay(p, boss.pay(level(p), !first) + extra);
        }
    }

    /** X3: the first kill of a hostile kind pays each striker who's never killed one a fifth of a level. */
    public static void bestiary(Collection<ServerPlayer> strikers, net.minecraft.world.entity.EntityType<?> type) {
        var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(type);
        if (key == null) return;
        for (ServerPlayer p : strikers) {
            boolean first = com.jams.relicforge.spatial.SpatialCore.get(p).map(c -> c.stats().discover("beast:" + key)).orElse(false);
            if (first) pay(p, XpRules.bestiary(level(p)));
        }
    }

    /** {@code xp} to {@code p}, with their catch-up. */
    public static void pay(ServerPlayer p, long xp) {
        if (xp > 0) StatService.award(p, Math.round(xp * catchUp(p)));
    }

    /** {@code p}'s catch-up: how far they trail the average level of their Crew-mates online (1 with none). */
    static double catchUp(ServerPlayer p) {
        List<ServerPlayer> mates = Crews.mates(p);
        if (mates.isEmpty()) return 1;
        double sum = 0;
        for (ServerPlayer m : mates) sum += level(m);
        return KillXp.catchUp(level(p), sum / mates.size());
    }

    private static int level(ServerPlayer p) {
        return Assimilation.levelFor(StatService.xp(p));
    }
}
