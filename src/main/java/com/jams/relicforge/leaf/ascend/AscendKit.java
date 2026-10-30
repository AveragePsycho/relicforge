package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.leaf.NewLeaf;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** What the Ascendancies' per-Path rules share: who walks what with which place taken, per-player state, and tells. */
final class AscendKit {
    private AscendKit() {}

    /** How long a fight is taken to last for "through a fight" trials (ticks), and how near counts as in it. */
    static final int FIGHT_TICKS = 6000;
    static final double FIGHT_RANGE = 48;

    /** Whether {@code p} walks {@code path} with place {@code id} taken this run. */
    static boolean has(Player p, Path path, String id) {
        if (!(p instanceof ServerPlayer sp)) return false;
        if (NewLeaf.walks(sp, path)) return AscendService.has(sp, id) || AscendService.forbids(sp, id);
        return AscendService.borrows(sp, id) && holds(path, id);
    }

    private static boolean holds(Path path, String id) {
        var t = com.jams.relicforge.core.leaf.ascend.AscendTrees.tree(path);
        return t != null && t.node(id) != null;
    }

    /** Whether {@code p} walks {@code path}, or wears one of its Crowns borrowed (Unbound): its rules should run for them. */
    static boolean reaches(Player p, Path path) {
        if (walks(p, path)) return true;
        var t = com.jams.relicforge.core.leaf.ascend.AscendTrees.tree(path);
        if (t == null) return false;
        // A Forbidden Margin Inkstone lends one Crown to any Path.
        for (var n : t.nodes()) if (n.capstone() && AscendService.forbids(p, n.id())) return true;
        if (!walks(p, Path.UNBOUND)) return false;
        for (var n : t.nodes()) if (n.capstone() && AscendService.borrows(p, n.id())) return true;
        return false;
    }

    static boolean walks(Player p, Path path) {
        return p instanceof ServerPlayer sp && NewLeaf.walks(sp, path);
    }

    /** Per-player state, dropped on logout ({@link AscendHooks#left}). */
    static final class States<T> {
        private final Map<UUID, T> map = new HashMap<>();
        private final Supplier<T> fresh;

        States(Supplier<T> fresh) {
            this.fresh = fresh;
            ALL.add(this);
        }

        T of(Player p) {
            return map.computeIfAbsent(p.getUUID(), u -> fresh.get());
        }

        T peek(Player p) {
            return map.get(p.getUUID());
        }

        void drop(UUID u) {
            map.remove(u);
        }
    }

    static final List<States<?>> ALL = new java.util.ArrayList<>();

    /** The last relic hit on a creature by a walker: who, when, and whether it was an art. */
    record Hit(UUID who, long at, boolean art) {}

    private static final Map<Integer, Hit> HITS = new HashMap<>();

    static void hit(ServerPlayer p, LivingEntity target, boolean art) {
        long now = p.level().getGameTime();
        HITS.put(target.getId(), new Hit(p.getUUID(), now, art));
        if (HITS.size() > 1024) HITS.values().removeIf(h -> now - h.at() > 200);
    }

    /** The relic hit that killed {@code dead}, if one landed within {@code within} ticks of its death (null if not). */
    static Hit credit(LivingEntity dead, int within) {
        Hit h = HITS.get(dead.getId());
        return h != null && dead.level().getGameTime() - h.at() <= within ? h : null;
    }

    /** The player a credited hit belongs to, if still in the world. */
    static ServerPlayer who(LivingEntity dead, Hit h) {
        return h != null && dead.level().getPlayerByUUID(h.who()) instanceof ServerPlayer p ? p : null;
    }

    /** A tell: coloured motes off {@code at} (seen by everyone near). */
    static void motes(LivingEntity at, int rgb, int count, float size) {
        if (!(at.level() instanceof ServerLevel level)) return;
        level.sendParticles(new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), size),
                at.getX(), at.getY() + at.getBbHeight() * 0.6, at.getZ(), count, at.getBbWidth() * 0.4, at.getBbHeight() * 0.3, at.getBbWidth() * 0.4, 0);
    }

    /** Players walking {@code path} within {@link #FIGHT_RANGE} of {@code e}, alive. */
    static List<ServerPlayer> walkersNear(LivingEntity e, Path path) {
        if (!(e.level() instanceof ServerLevel level)) return List.of();
        return level.getEntitiesOfClass(ServerPlayer.class, e.getBoundingBox().inflate(FIGHT_RANGE), p -> p.isAlive() && NewLeaf.walks(p, path));
    }

    /** Whether {@code e} carries relics (an elite). */
    static boolean elite(LivingEntity e) {
        return com.jams.relicforge.bearer.RelicBearer.get(e).map(com.jams.relicforge.bearer.RelicBearer::elite).orElse(false);
    }

    static boolean head(LivingEntity e) {
        return e instanceof com.jams.relicforge.entity.DepartmentHead;
    }

    static boolean boss(LivingEntity e) {
        return com.jams.relicforge.cast.EffectPrimitives.boss(e);
    }

    /** Takes {@code share} off every cooldown {@code p} has running. */
    static boolean cooldowns(ServerPlayer p, double share) {
        return com.jams.relicforge.spatial.SpatialCore.get(p).map(core -> {
            boolean any = false;
            for (int i = 0; i < com.jams.relicforge.spatial.SpatialCore.SEATS; i++) {
                int cd = core.cooldown(i);
                if (cd <= 0) continue;
                core.setCooldown(i, (int) Math.floor(cd * (1 - share)));
                any = true;
            }
            if (any) core.markStateDirty();
            return any;
        }).orElse(false);
    }
}
