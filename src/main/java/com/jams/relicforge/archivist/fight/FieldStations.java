package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.archivist.fight.Station;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.works.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Field stations (Act 1, F6 answer A): the Archivist's own, dropped into the dish like seeds, half overgrown by the
 * Blight's lattice. A pod on four long legs ({@link Station}) plants itself and starts harvesting: the ground under it
 * a block at a time up into its lens, the creatures under it (and players, if you let them), and once it has stood a
 * while, it roots a Hive at its foot. It keeps a few blighted creatures round it. Clearing one is a small siege: break
 * the node on each leg, then the heart, high up in the pod.
 */
final class FieldStations {
    private FieldStations() {}

    static final long LOWER = 140;
    /** How often a station works, how far round its foot it reaches, how much ground it takes in all. */
    static final int EVERY = 40, REACH = 14, HARVEST_CAP = 400;
    /** How long it stands before it roots a Hive. */
    static final long ROOTS_AFTER = 3600;
    static final int NEAR = 60, FAR = 300;

    /** Sends an arm down with a station, near someone. */
    static boolean begin(ServerLevel level, FightData d, ServerPlayer near) {
        RandomSource rng = level.getRandom();
        List<BlockPos> homes = Ground.homes(level);
        int span = Station.SPLAY + 6;
        for (int tries = 0; tries < 10; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = NEAR + rng.nextDouble() * (FAR - NEAR);
            int x = (int) Math.floor(near.getX() + Math.cos(a) * r), z = (int) Math.floor(near.getZ() + Math.sin(a) * r);
            int[] box = {x - span, z - span, x + span, z + span};
            boolean loaded = true;
            for (int cx = box[0] >> 4; cx <= box[2] >> 4 && loaded; cx++) for (int cz = box[1] >> 4; cz <= box[3] >> 4; cz++) if (!level.hasChunk(cx, cz)) loaded = false;
            if (!loaded || !Ground.inside(x, z, span) || !Ground.spare(level, box, homes)) continue;
            int ground = Ground.surface(level, x, z);
            if (!level.getFluidState(new BlockPos(x, ground + 1, z)).isEmpty()) continue;
            FightData.Post post = new FightData.Post();
            post.id = d.id();
            post.seed = rng.nextInt();
            post.pod = new BlockPos(x, ground + Station.STAND, z);
            post.heart = post.pod.offset(0, -Station.POD_H + 1, 0);
            post.born = Long.MIN_VALUE; // not planted yet
            post.alive = false;
            d.posts.add(post);
            d.dropped++;
            d.lastStation = d.clock;
            d.setDirty();
            Arms.reach(level, Arms.DROP, x + 0.5, z + 0.5, ground, LOWER, true, Station.POD_R, post.id);
            return true;
        }
        return false;
    }

    static boolean pending(FightData.Post post) {
        for (Arms.Reach r : Arms.active()) if (r.kind == Arms.DROP && r.payload == post.id && !r.acted) return true;
        return false;
    }

    static int aspect(BlockPos at) {
        return Aspect.of("minecraft:overworld", at.getY(), false).ordinal();
    }

    /** The arm has set the station down: it is built where it stands, legs to the ground. */
    static void plant(ServerLevel level, FightData d, int postId) {
        FightData.Post post = null;
        for (FightData.Post p : d.posts) if (p.id == postId) post = p;
        if (post == null || post.born != Long.MIN_VALUE) return;
        // all of it at once or not yet (the tick tries again once its ground is loaded), never loading chunks to build
        int reach = Station.SPLAY + 4;
        for (int cx = (post.pod.getX() - reach) >> 4; cx <= (post.pod.getX() + reach) >> 4; cx++) {
            for (int cz = (post.pod.getZ() - reach) >> 4; cz <= (post.pod.getZ() + reach) >> 4; cz++) if (!level.hasChunk(cx, cz)) return;
        }
        int a = aspect(post.pod);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // the legs first, the pod over them
        for (Station.Leg leg : Station.legs(post.seed)) {
            int fx = post.pod.getX() + leg.footX(), fz = post.pod.getZ() + leg.footZ();
            int fy = Ground.loaded(level, fx, fz) ? Ground.surface(level, fx, fz) : post.pod.getY() - Station.STAND;
            List<int[]> line = Station.line(post.pod.getX() + leg.topX(), post.pod.getY() + leg.topY(), post.pod.getZ() + leg.topZ(), fx, fy, fz);
            int node = Station.nodeIndex(line.size());
            for (int i = 0; i < line.size(); i++) {
                int[] p = line.get(i);
                boolean lattice = (i / 3) % 2 == 1;
                BlockState s = lattice ? HiveWorks.block(Part.PILLAR, a) : Blocks.CALCITE.defaultBlockState();
                for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) FightBlocks.set(level, m.set(p[0] + dx, p[1], p[2] + dz), s);
                if (i == node) {
                    BlockPos n = new BlockPos(p[0] + (leg.footX() > 0 ? 2 : -1), p[1], p[2] + (leg.footZ() > 0 ? 2 : -1));
                    FightBlocks.set(level, n, FightRegistry.STATION_NODE.get().defaultBlockState());
                    post.nodes.add(n);
                }
            }
        }
        for (Station.Voxel v : Station.pod(post.seed)) {
            m.set(post.pod.getX() + v.x(), post.pod.getY() + v.y(), post.pod.getZ() + v.z());
            FightBlocks.set(level, m, state(v.kind(), a, v.x() * 31 + v.y() * 7 + v.z()));
        }
        post.born = d.clock;
        post.alive = true;
        d.setDirty();
        level.playSound(null, post.pod, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 6, 0.3f);
        level.playSound(null, post.pod.below(Station.STAND), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 4, 0.5f);
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().closerThan(post.pod, 260)) p.displayClientMessage(Component.translatable("archivist.relicforge.station_lands"), true);
        }
    }

    static BlockState state(int kind, int aspect, int salt) {
        return switch (kind) {
            case Station.SHELL -> (salt & 3) == 0 ? Blocks.SMOOTH_QUARTZ.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
            case Station.GLOW -> Blocks.OCHRE_FROGLIGHT.defaultBlockState();
            case Station.LATTICE -> HiveWorks.block((salt & 1) == 0 ? Part.COMB : Part.PLATE, aspect);
            case Station.LENS -> HiveWorks.block(Part.LENS_DOWN, aspect);
            case Station.HEART -> FightRegistry.STATION_HEART.get().defaultBlockState();
            case Station.NODE -> FightRegistry.STATION_NODE.get().defaultBlockState();
            case Station.LEG -> Blocks.CALCITE.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    static void tick(ServerLevel level, FightData d) {
        if (d.clock % EVERY != 0) return;
        for (FightData.Post post : List.copyOf(d.posts)) {
            if (post.born == Long.MIN_VALUE && !pending(post) && level.isLoaded(post.pod)) plant(level, d, post.id); // its arm was lost to a restart
            if (!post.alive || !level.isLoaded(post.heart)) continue;
            work(level, d, post);
        }
    }

    private static void work(ServerLevel level, FightData d, FightData.Post post) {
        BlockState heart = level.getBlockState(post.heart);
        if (!heart.is(FightRegistry.STATION_HEART.get())) {
            die(level, d, post);
            return;
        }
        // the nodes: break all four and the heart opens
        if (heart.getValue(StationBlock.SEALED)) {
            boolean any = false;
            for (BlockPos n : post.nodes) if (level.getBlockState(n).is(FightRegistry.STATION_NODE.get())) any = true;
            if (!any) {
                FightBlocks.set(level, post.heart, heart.setValue(StationBlock.SEALED, false));
                level.playSound(null, post.heart, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 4, 0.5f);
                for (ServerPlayer p : level.players()) {
                    if (p.blockPosition().closerThan(post.heart, 64)) p.displayClientMessage(Component.translatable("archivist.relicforge.station_open"), true);
                }
            }
        }
        RandomSource rng = level.getRandom();
        BlockPos lens = post.pod.below(Station.POD_H + 1);
        BlockPos foot = new BlockPos(post.pod.getX(), post.pod.getY() - Station.STAND, post.pod.getZ());
        // harvesting the ground
        if (post.harvested < HARVEST_CAP) {
            for (int i = 0; i < 2; i++) {
                int x = foot.getX() + rng.nextInt(REACH * 2 + 1) - REACH, z = foot.getZ() + rng.nextInt(REACH * 2 + 1) - REACH;
                if (!Ground.loaded(level, x, z)) continue;
                BlockPos at = new BlockPos(x, Ground.top(level, x, z), z);
                if (at.getY() >= lens.getY() - 2 || !onlyGround(level, at)) continue;
                FightBlocks.clear(level, at);
                post.harvested++;
                beam(level, Vec3.atCenterOf(at), Vec3.atCenterOf(lens));
            }
            d.setDirty();
        }
        // creatures under it are drawn up into the lens; players are held and hurt
        AABB under = new AABB(foot).inflate(REACH, 0, REACH).expandTowards(0, Station.STAND, 0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, under)) {
            if (FightBlocks.marked(e) || Blight.get(e) != null || !e.isAlive()) continue;
            if (e instanceof Player p) {
                if (p.isSpectator() || p.isCreative()) continue;
                if (Math.hypot(p.getX() - lens.getX() - 0.5, p.getZ() - lens.getZ() - 0.5) > 5) continue;
                p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 50, 1));
                p.hurt(level.damageSources().magic(), 3);
                beam(level, p.position(), Vec3.atCenterOf(lens));
                continue;
            }
            if (!(e instanceof Mob mob) || mob.hasCustomName() || mob instanceof AbstractVillager
                    || (mob instanceof OwnableEntity o && o.getOwnerUUID() != null) || !mob.canChangeDimensions()) continue;
            Vec3 to = Vec3.atCenterOf(lens).subtract(mob.position());
            if (to.length() < 3) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 0.5, mob.getZ(), 20, 0.4, 0.4, 0.4, 0.05);
                mob.discard();
                continue;
            }
            mob.setDeltaMovement(to.normalize().scale(0.6));
            mob.hurtMarked = true;
            beam(level, mob.position(), Vec3.atCenterOf(lens));
        }
        // keepers
        int around = level.getEntitiesOfClass(Mob.class, new AABB(foot).inflate(32), FightBlocks::marked).size();
        int want = 2 + Math.min(4, level.getEntitiesOfClass(ServerPlayer.class, new AABB(foot).inflate(64)).size());
        if (around < want && rng.nextInt(3) == 0) keeper(level, d, foot, rng);
        // in time, it roots a Hive at its foot
        if (post.hive == Long.MIN_VALUE && d.clock - post.born > ROOTS_AFTER && Hives.mayRoot(level)) {
            BlockPos at = new BlockPos(foot.getX(), Ground.surface(level, foot.getX(), foot.getZ()) + 1, foot.getZ());
            if (level.getBlockState(at).canBeReplaced()) {
                BlockState was = level.getBlockState(at);
                Hives.Hive h = Hives.create(level, at, 25 + d.taken);
                DamageJournal.of(level).note(at, was, null, level.getBlockState(at)); // its Heart goes when the Godbox plays back
                post.hive = h.id;
                d.hives.add(h.id);
                d.setDirty();
            }
        }
    }

    /** Whether a block is plain ground the station may take: no block entity, breakable, not part of the station. */
    private static boolean onlyGround(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, at) < 0) return false;
        return !s.is(Blocks.CALCITE) && !(s.getBlock() instanceof StationBlock) && !net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(s.getBlock()).getPath().startsWith("blight_");
    }

    private static void keeper(ServerLevel level, FightData d, BlockPos foot, RandomSource rng) {
        EntityType<? extends Mob> type = switch (rng.nextInt(4)) {
            case 0 -> EntityType.SKELETON;
            case 1 -> EntityType.SPIDER;
            case 2 -> EntityType.HUSK;
            default -> EntityType.ZOMBIE;
        };
        double a = rng.nextDouble() * Math.PI * 2;
        int x = foot.getX() + (int) (Math.cos(a) * 8), z = foot.getZ() + (int) (Math.sin(a) * 8);
        if (!Ground.loaded(level, x, z)) return;
        Mob mob = type.create(level);
        if (mob == null) return;
        mob.moveTo(x + 0.5, Ground.surface(level, x, z) + 1, z + 0.5, rng.nextFloat() * 360, 0);
        DifficultyInstance diff = level.getCurrentDifficultyAt(mob.blockPosition());
        mob.finalizeSpawn(level, diff, MobSpawnType.EVENT, null, null);
        mob.setPersistenceRequired();
        FightBlocks.mark(mob);
        level.addFreshEntity(mob);
        Blight.blight(mob, 30 + d.taken * 2, Aspect.values()[aspect(foot)]);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 1, mob.getZ(), 30, 0.3, 0.8, 0.3, 0.1);
    }

    /** A dotted line of light from {@code a} up to {@code b}. */
    private static void beam(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int n = (int) Math.min(40, d.length() * 1.5);
        for (int i = 0; i < n; i++) {
            Vec3 p = a.add(d.scale(i / (double) n));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    /** The heart is broken: the station dies, its lights go out, and whoever was near is paid for it. */
    static void die(ServerLevel level, FightData d, FightData.Post post) {
        post.alive = false;
        d.setDirty();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (Station.Voxel v : Station.pod(post.seed)) {
            if (v.kind() != Station.GLOW && v.kind() != Station.LENS) continue;
            m.set(post.pod.getX() + v.x(), post.pod.getY() + v.y(), post.pod.getZ() + v.z());
            if (level.isLoaded(m)) FightBlocks.set(level, m, Blocks.CALCITE.defaultBlockState());
        }
        level.playSound(null, post.heart, SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 6, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, post.heart.getX() + 0.5, post.heart.getY() + 0.5, post.heart.getZ() + 0.5, 2, 1, 1, 1, 0);
        ExperienceOrb.award(level, Vec3.atCenterOf(post.heart), 250);
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().closerThan(post.heart, 96)) p.displayClientMessage(Component.translatable("archivist.relicforge.station_dies"), true);
        }
    }
}
