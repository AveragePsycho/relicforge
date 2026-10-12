package com.jams.relicforge.blight.annex;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.BlightLoad;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * What lives in the Annex (part 5, section 4, step 1): nothing wild is left, so everything is printed. Near a player,
 * the region's Foundry yards print creatures from its Index (the kinds this world's Hives have eaten, answer 63A),
 * Hollowed or deeper at the region's strain, up to a cap round each player. Only near players: a region nobody stands
 * in costs nothing, and printed creatures nobody is near fall apart.
 */
final class AnnexLife {
    private AnnexLife() {}

    /** Printed creatures round one player at tier t: 4 + t, at most 12 (fewer while the server is strained). */
    static int cap(int tier) {
        int cap = Math.min(12, 4 + tier);
        return Math.max(2, Math.round(cap * (1 - 0.25f * BlightLoad.tier())));
    }

    /** How near a print yard must be to print for a player, and how near it may not be (it prints out of sight). */
    static final double PRINT_FAR = 56, PRINT_NEAR = 12;
    /** Round a player, the printed creatures counted against the cap; past this from every player, a print falls apart. */
    static final double COUNT = 48, KEEP = 112;

    /** Called every second from {@link Breaches}. */
    static void tick(ServerLevel annex, Breaches b) {
        List<ServerPlayer> players = annex.players();
        if (players.isEmpty()) return;
        long t = annex.getGameTime();
        if (t % 60 < 20) cull(annex);
        for (Breaches.Region r : b.regions()) if (r.lantern != null) ward(annex, r, t);
        for (ServerPlayer p : players) {
            if (p.isCreative() || p.isSpectator()) continue;
            Breaches.Region r = b.at(p.blockPosition());
            if (r == null || r.inBubble(p.position(), t) || annex.getRandom().nextInt(3) != 0) continue;
            long hive = Breaches.hive(r.cell);
            int near = annex.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(COUNT, 24, COUNT), m -> {
                Blight.State s = Blight.get(m);
                return s != null && s.hive() == hive;
            }).size();
            if (near >= cap(r.tier)) continue;
            print(annex, r, p);
        }
    }

    /** One print, at a Foundry yard near (but not too near) the player. */
    private static void print(ServerLevel annex, Breaches.Region r, ServerPlayer p) {
        AnnexPlan plan = r.plan();
        int[] c = AnnexRegions.centre(r.cell);
        List<BlockPos> beds = new ArrayList<>();
        for (AnnexPlan.Yard y : plan.yards()) {
            if (y.kind() != AnnexPlan.Kind.FOUNDRY) continue;
            BlockPos bed = new BlockPos(c[0] + y.x(), y.floor() + 1, c[1] + y.z());
            double d = Math.sqrt(bed.distToCenterSqr(p.position()));
            if (d >= PRINT_NEAR && d <= PRINT_FAR && annex.isLoaded(bed)) beds.add(bed);
        }
        if (beds.isEmpty() || r.kinds.isEmpty()) return;
        BlockPos bed = beds.get(annex.getRandom().nextInt(beds.size()));
        String kind = r.kinds.get(annex.getRandom().nextInt(r.kinds.size()));
        Entity e = EntityType.byString(kind).map(type -> type.create(annex)).orElse(null);
        if (!(e instanceof Mob mob) || !Blight.canTake(mob)) {
            if (e != null) e.discard();
            return;
        }
        mob.moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, annex.getRandom().nextFloat() * 360, 0);
        if (!annex.noCollision(mob) || !annex.addFreshEntity(mob)) return;
        Blight.blight(mob, plan.strain(), Aspect.ANNEX, Breaches.hive(r.cell));
        int col = Aspect.ANNEX.colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((col >> 16) & 255) / 255f, ((col >> 8) & 255) / 255f, (col & 255) / 255f), 1.4f);
        annex.sendParticles(dust, bed.getX() + 0.5, bed.getY() + 1, bed.getZ() + 0.5, 40, 0.45, 1, 0.45, 0);
        annex.sendParticles(ParticleTypes.ELECTRIC_SPARK, bed.getX() + 0.5, bed.getY() + 8.5, bed.getZ() + 0.5, 12, 0.2, 3, 0.2, 0.1);
        annex.playSound(null, bed, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.5f, 0.6f);
    }

    /**
     * A lit Ward Lantern: no creature comes into its bubble (any inside are thrust out), and none keeps hunting someone
     * sheltering in it.
     */
    private static void ward(ServerLevel annex, Breaches.Region r, long t) {
        BlockPos at = r.lantern;
        if (at == null || !r.inBubble(at, t) || !annex.isLoaded(at)) return;
        double reach = com.jams.relicforge.core.blight.annex.AnnexRules.LANTERN_RADIUS;
        Vec3 c = Vec3.atCenterOf(at);
        for (Mob m : annex.getEntitiesOfClass(Mob.class, new AABB(at).inflate(reach + 40), m -> Blight.get(m) != null)) {
            LivingEntity target = m.getTarget();
            if (target != null && r.inBubble(target.position(), t)) m.setTarget(null);
            if (!r.inBubble(m.position(), t) && m.position().distanceTo(c) > reach + 2) continue;
            Vec3 out = m.position().subtract(c).multiply(1, 0, 1);
            out = out.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : out.normalize();
            m.setDeltaMovement(out.scale(1.1).add(0, 0.35, 0));
            m.hurtMarked = true;
            m.getNavigation().stop();
            annex.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, m.getX(), m.getY() + m.getBbHeight() / 2, m.getZ(), 6, 0.2, 0.3, 0.2, 0.02);
        }
    }

    /** Printed creatures (a region's Hive id) no player is near fall apart (they're cheap to print again). */
    private static void cull(ServerLevel annex) {
        List<Mob> gone = new ArrayList<>();
        for (Entity e : annex.getAllEntities()) {
            if (!(e instanceof Mob m) || m.isPersistenceRequired()) continue;
            Blight.State s = Blight.get(m);
            if (s == null || (s.hive() & 0xFF00_0000_0000_0000L) != Breaches.hive(0)) continue; // only prints
            if (annex.getNearestPlayer(m, KEEP) == null) gone.add(m);
        }
        for (Mob m : gone) m.discard();
    }
}
