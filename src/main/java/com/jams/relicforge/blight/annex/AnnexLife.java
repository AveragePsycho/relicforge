package com.jams.relicforge.blight.annex;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.BlightLoad;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.entity.AnnexConstruct;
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

    /** Printed creatures round one player at tier t: 4 + t, at most 12, two more once noticed (fewer while the server is strained). */
    static int cap(int tier, boolean noticed) {
        int cap = Math.min(12, 4 + tier) + (noticed ? 2 : 0);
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
            if (near >= cap(r.tier, r.attention.stage().ordinal() >= Attention.Stage.NOTICED.ordinal())) continue;
            BlockPos bed = bed(annex, r, p, PRINT_NEAR, PRINT_FAR);
            if (bed != null) print(annex, r, bed, 0);
        }
    }

    /**
     * A place a yard prints between {@code near} and {@code far} from the player, in loaded ground; null if none. A
     * Foundry's bed, or (step 4) the terrace beside another Work, or a tank's island.
     */
    @javax.annotation.Nullable
    static BlockPos bed(ServerLevel annex, Breaches.Region r, ServerPlayer p, double near, double far) {
        int[] c = AnnexRegions.centre(r.cell);
        List<BlockPos> beds = new ArrayList<>();
        AnnexPlan plan = r.plan();
        for (AnnexPlan.Yard y : plan.yards()) {
            int[] s = plan.spot(y);
            if (s == null) continue;
            BlockPos bed = new BlockPos(c[0] + s[0], s[1], c[1] + s[2]);
            double d = Math.sqrt(bed.distToCenterSqr(p.position()));
            if (d >= near && d <= far && annex.isLoaded(bed)) beds.add(bed);
        }
        return beds.isEmpty() ? null : beds.get(annex.getRandom().nextInt(beds.size()));
    }

    /** One print on a bed, at the region's strain (Attention's share on it) plus {@code extra}. Null if it failed. */
    @javax.annotation.Nullable
    static Mob print(ServerLevel annex, Breaches.Region r, BlockPos bed, int extra) {
        if (r.kinds.isEmpty()) return null;
        AnnexPlan plan = r.plan();
        String kind = r.kinds.get(annex.getRandom().nextInt(r.kinds.size()));
        Entity e = EntityType.byString(kind).map(type -> type.create(annex)).orElse(null);
        if (!(e instanceof Mob mob) || !Blight.canTake(mob)) {
            if (e != null) e.discard();
            return null;
        }
        mob.moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, annex.getRandom().nextFloat() * 360, 0);
        if (!annex.noCollision(mob) || !annex.addFreshEntity(mob)) return null;
        Blight.blight(mob, r.strain() + r.attention.strain() + extra, Aspect.ANNEX, Breaches.hive(r.cell));
        int col = Aspect.ANNEX.colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((col >> 16) & 255) / 255f, ((col >> 8) & 255) / 255f, (col & 255) / 255f), 1.4f);
        annex.sendParticles(dust, bed.getX() + 0.5, bed.getY() + 1, bed.getZ() + 0.5, 40, 0.45, 1, 0.45, 0);
        annex.sendParticles(ParticleTypes.ELECTRIC_SPARK, bed.getX() + 0.5, bed.getY() + 8.5, bed.getZ() + 0.5, 12, 0.2, 3, 0.2, 0.1);
        annex.playSound(null, bed, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.5f, 0.6f);
        return mob;
    }

    /** Constructs a region may have about at once (step 4c): six, one more every second tier. */
    static int constructCap(int tier) {
        return 6 + tier / 2;
    }

    /**
     * A Construct (step 4c) at {@code at}, at the region's strain (Attention's share on it) plus {@code extra}, grown from
     * a seed of its own. Null if the region has its fill of them, or there's no room.
     */
    @javax.annotation.Nullable
    static AnnexConstruct construct(ServerLevel annex, Breaches.Region r, BlockPos at, int extra) {
        return construct(annex, r, at, extra, false);
    }

    /** As above; {@code always}: whatever the region's fill (a Second Mind, step 5). */
    @javax.annotation.Nullable
    static AnnexConstruct construct(ServerLevel annex, Breaches.Region r, BlockPos at, int extra, boolean always) {
        int[] c = AnnexRegions.centre(r.cell);
        int reach = AnnexRegions.RADIUS;
        AABB region = new AABB(c[0] - reach, annex.getMinBuildHeight(), c[1] - reach, c[0] + reach, annex.getMaxBuildHeight(), c[1] + reach);
        if (!always && annex.getEntitiesOfClass(AnnexConstruct.class, region).size() >= constructCap(r.tier)) return null;
        long seed = com.jams.relicforge.core.random.Seeds.combine(r.seed, annex.getGameTime() * 31 + annex.getRandom().nextInt(1 << 20));
        int strain = r.strain() + r.attention.strain() + extra;
        BlockPos spot = at;
        for (int up = 0; up < 4; up++, spot = spot.above()) {
            AnnexConstruct m = AnnexConstruct.make(annex, spot, seed, strain);
            if (m == null) continue;
            annex.playSound(null, spot, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5f, 1.4f);
            return m;
        }
        return null;
    }

    /** Whether something is the Annex's own: a print (blighted) or a Construct. */
    static boolean annexBorn(LivingEntity e) {
        return e instanceof AnnexConstruct || Blight.get(e) != null;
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
        for (Mob m : annex.getEntitiesOfClass(Mob.class, new AABB(at).inflate(reach + 40), AnnexLife::annexBorn)) {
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
            if (m.getPersistentData().contains(Pressure.HUNTER)) continue; // hunters follow you
            if (annex.getNearestPlayer(m, KEEP) == null) gone.add(m);
        }
        for (Mob m : gone) m.discard();
    }
}
