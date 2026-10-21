package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.jams.relicforge.core.facsimile.SeaForm;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.GlowSquid;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * What lives in the Abyss (Abyss step 3, design section 3, Q100A): Sunken Facsimiles kept near each player as the Lobby
 * keeps its Facsimiles, out of sight, but here in open water in any direction, above and below as well; big ones far more
 * often than in the overworld; fish and eels, bells, schools of fry, crabs on the walls and chains, anglers. And glow
 * squid, the only other living thing down here. The biome spawns nothing itself.
 */
public final class AbyssSpawns {
    private AbyssSpawns() {}

    /**
     * Sunken Facsimiles are kept within {@link #NEAR_BOX} of each player (a school of fry counts as one): two, three in the
     * dark, more as their Overtime runs on (rf473, core.backrooms.Overtime.near).
     */
    static final double NEAR_BOX = 48;
    /** How far off one turns up: out of sight, this far away in any direction (up to {@link #RISE} above or below). */
    static final double MIN = 18, MAX = 36, RISE = 20;
    /** Glow squid kept near each player, and how far off they come. */
    static final int SQUID = 3;
    static final double SQUID_MIN = 10, SQUID_MAX = 28;

    /** With no water mimic near a player, one in this many spawn ticks hides one somewhere near (out of sight). */
    static final int MIMIC_ODDS = 3;

    /**
     * Every {@link BackroomsEvents#LOOK_EVERY} ticks: each player's Sunken Facsimiles topped up on their Overtime shift's
     * beat (rf473); mimics, squid and feeders every {@link BackroomsEvents#SPAWN_EVERY} as always.
     */
    public static void tick(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        long now = level.getGameTime();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            AABB near = new AABB(player.blockPosition()).inflate(NEAR_BOX);
            int shift = OvertimeClock.shift(player);
            if (now % com.jams.relicforge.core.backrooms.Overtime.spawnEvery(shift) == 0) {
                double count = 0;
                for (Facsimile f : level.getEntitiesOfClass(Facsimile.class, near)) count += f.seaForm() == SeaForm.FRY ? 1.0 / SeaForm.SCHOOL_MIN : 1;
                boolean dark = level.getBrightness(LightLayer.BLOCK, player.blockPosition()) < 5;
                if (count < com.jams.relicforge.core.backrooms.Overtime.near(shift, dark)) spawnNear(level, player, shift);
            }
            if (now % BackroomsEvents.SPAWN_EVERY != 0) continue;
            if (level.getEntitiesOfClass(com.jams.relicforge.entity.MimicFacsimile.class, near).isEmpty() && level.getRandom().nextInt(MIMIC_ODDS) == 0) {
                mimic(level, player);
            }
            if (level.getEntitiesOfClass(GlowSquid.class, near.deflate(16)).size() < SQUID && level.getRandom().nextInt(2) == 0) squid(level, player);
            feed(level, player);
        }
    }

    /** How near a whale fall a player comes for its feeders to be there, and how long before it has new ones. */
    static final double FEED_NEAR = 44;
    static final long FEED_EVERY = 6000;
    private static final java.util.Map<Long, Long> FED = new java.util.HashMap<>();

    /**
     * Abyss step 4: a whale fall has its feeders: coming near one, a school of fry is at the carcass and a crab or two
     * on it, working at the bones (once in a while, not every time you pass).
     */
    static void feed(ServerLevel level, ServerPlayer player) {
        AbyssLevel plan = AbyssEvents.abyssPlan();
        if (plan == null) return;
        var epochs = BackroomsLevels.epochs(BackroomsLevels.ABYSS.id());
        long now = level.getGameTime();
        for (AbyssLevel.Thing t : plan.near(player.getBlockX(), player.getBlockZ(), (int) FEED_NEAR, epochs)) {
            if (t.kind() != AbyssLevel.Kind.WHALE_FALL) continue;
            double cx = t.x() + 11, cz = t.z() + 11, cy = player.getY() + AbyssLevel.dy(player.getY(), t.y() + 8);
            if (player.position().distanceTo(new Vec3(cx, cy, cz)) > FEED_NEAR) continue;
            Long last = FED.get(t.seed());
            if (last != null && now - last < FEED_EVERY) continue;
            FED.put(t.seed(), now);
            if (FED.size() > 256) FED.entrySet().removeIf(e -> now - e.getValue() > FEED_EVERY);
            BlockPos over = BlockPos.containing(cx, cy, cz);
            if (!level.isLoaded(over)) continue;
            RandomSource random = level.getRandom();
            if (level.getFluidState(over).is(FluidTags.WATER)) school(level, over, random);
            for (int i = 0, n = 1 + random.nextInt(2); i < n; i++) {
                BlockPos on = beside(level, over.below(3), random);
                if (on != null) one(level, on, SeaForm.CRAWLER, null);
            }
        }
    }

    /** One Sunken Facsimile (or a school of fry) somewhere out of sight in open water, made for the player's shift (rf473). */
    static void spawnNear(ServerLevel level, ServerPlayer player, int shift) {
        mineFor = player;
        mineShift = shift;
        try {
            spawnFor(level, player);
        } finally {
            mineFor = null;
        }
    }

    /** While {@link #spawnNear} runs: whose shift what it makes is made on. */
    @Nullable
    private static ServerPlayer mineFor;
    private static int mineShift;

    private static void spawnFor(ServerLevel level, ServerPlayer player) {
        RandomSource random = level.getRandom();
        SeaForm form = SeaForm.abyssRoll(random.nextDouble());
        for (int attempt = 0; attempt < 16; attempt++) {
            BlockPos pos = around(level, player, MIN, MAX, random);
            if (pos == null) continue;
            if (form == SeaForm.CRAWLER) {
                // A crab turns up on something it can hang on, or not at all (a fish instead).
                pos = beside(level, pos, random);
                if (pos == null) {
                    form = SeaForm.FISH;
                    continue;
                }
            }
            if (inSight(level, player, pos)) continue;
            if (form == SeaForm.FRY) {
                if (school(level, pos, random)) return;
                continue;
            }
            if (one(level, pos, form, null) != null) return;
        }
    }

    /** A school of fry round {@code pos}: the first is the leader, the rest keep to it. */
    private static boolean school(ServerLevel level, BlockPos pos, RandomSource random) {
        Facsimile leader = one(level, pos, SeaForm.FRY, null);
        if (leader == null) return false;
        UUID id = leader.getUUID();
        leader.joinSchool(id);
        int n = SeaForm.SCHOOL_MIN + random.nextInt(SeaForm.SCHOOL_MAX - SeaForm.SCHOOL_MIN + 1);
        for (int i = 1; i < n; i++) {
            BlockPos at = pos.offset(random.nextInt(5) - 2, random.nextInt(3) - 1, random.nextInt(5) - 2);
            if (!level.getFluidState(at).is(FluidTags.WATER)) at = pos;
            one(level, at, SeaForm.FRY, id);
        }
        return true;
    }

    /** One Sunken Facsimile of {@code form} at {@code pos}, grown big as the Abyss grows them; null if it doesn't fit there. */
    @Nullable
    public static Facsimile one(ServerLevel level, BlockPos pos, SeaForm form, @Nullable UUID school) {
        Facsimile f = ModEntities.SUNKEN_FACSIMILE.get().create(level);
        if (f == null) return null;
        f.growAs(form, true);
        if (school != null) f.joinSchool(school);
        f.moveTo(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        if (mineFor != null) OvertimeClock.prepare(f, mineFor, mineShift);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
        if (!level.noCollision(f)) {
            f.discard();
            return null;
        }
        level.addFreshEntityWithPassengers(f);
        return f;
    }

    /**
     * A water mimic hidden out of sight, already in its disguise: a buoy, a boat, a lamp or a chair on a cable, an air
     * pocket. If nothing round there suits one, none.
     */
    static void mimic(ServerLevel level, ServerPlayer player) {
        RandomSource random = level.getRandom();
        for (int attempt = 0; attempt < 8; attempt++) {
            BlockPos pos = around(level, player, MIN, MAX, random);
            if (pos == null || inSight(level, player, pos)) continue;
            if (waterMimic(level, pos) != null) return;
        }
    }

    /** A water mimic hidden at or round {@code pos}, already in its disguise; null if no disguise fits there. */
    @Nullable
    public static com.jams.relicforge.entity.MimicFacsimile waterMimic(ServerLevel level, BlockPos pos) {
        com.jams.relicforge.entity.MimicFacsimile m = ModEntities.MIMIC_FACSIMILE.get().create(level);
        if (m == null) return null;
        m.growAtSea();
        m.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
        if (!m.disguised()) {
            m.discard();
            return null;
        }
        level.addFreshEntity(m);
        return m;
    }

    /** A school of fry at {@code pos} (the test command). */
    public static boolean testSchool(ServerLevel level, BlockPos pos) {
        return school(level, pos, level.getRandom());
    }

    /** A glow squid somewhere near, in open water. */
    static void squid(ServerLevel level, ServerPlayer player) {
        RandomSource random = level.getRandom();
        for (int attempt = 0; attempt < 6; attempt++) {
            BlockPos pos = around(level, player, SQUID_MIN, SQUID_MAX, random);
            if (pos == null) continue;
            GlowSquid squid = EntityType.GLOW_SQUID.create(level);
            if (squid == null) return;
            squid.moveTo(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, random.nextFloat() * 360, 0);
            if (!level.noCollision(squid)) {
                squid.discard();
                continue;
            }
            squid.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
            level.addFreshEntity(squid);
            return;
        }
    }

    /** A water block {@code min} to {@code max} blocks from the player in any direction (within the loop), loaded; null if not. */
    @Nullable
    static BlockPos around(ServerLevel level, ServerPlayer player, double min, double max, RandomSource random) {
        double yaw = random.nextDouble() * Math.PI * 2, dist = min + random.nextDouble() * (max - min);
        double dy = (random.nextDouble() * 2 - 1) * Math.min(RISE, dist * 0.8);
        double flat = Math.sqrt(Math.max(0, dist * dist - dy * dy));
        int x = player.getBlockX() + (int) Math.round(Math.cos(yaw) * flat);
        int z = player.getBlockZ() + (int) Math.round(Math.sin(yaw) * flat);
        int y = AbyssLevel.wrap(player.getY() + dy);
        BlockPos pos = new BlockPos(x, y, z);
        if (!level.isLoaded(pos) || !level.getFluidState(pos).is(FluidTags.WATER) || !level.getFluidState(pos.above()).is(FluidTags.WATER)) return null;
        return pos;
    }

    /** A water block beside something solid near {@code pos} (a wall, a chain, a hull): where a crab turns up. */
    @Nullable
    static BlockPos beside(ServerLevel level, BlockPos pos, RandomSource random) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 40; i++) {
            p.set(pos.getX() + random.nextInt(13) - 6, pos.getY() + random.nextInt(13) - 6, pos.getZ() + random.nextInt(13) - 6);
            if (!level.isLoaded(p) || !level.getFluidState(p).is(FluidTags.WATER)) continue;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (d != Direction.UP && !level.getBlockState(n).getCollisionShape(level, n).isEmpty()) return p.immutable();
            }
        }
        return null;
    }

    private static boolean inSight(ServerLevel level, ServerPlayer player, BlockPos pos) {
        Vec3 at = Vec3.atCenterOf(pos);
        // (The fog hides anything past it as well as a wall does.)
        if (player.getEyePosition().distanceTo(at) > AbyssLevel.FOG + 4) return false;
        return level.clip(new ClipContext(player.getEyePosition(), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType()
                == HitResult.Type.MISS;
    }
}
