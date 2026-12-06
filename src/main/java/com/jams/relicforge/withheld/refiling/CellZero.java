package com.jams.relicforge.withheld.refiling;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.withheld.RefilingRules;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.RecordsCabinetBlock;
import com.jams.relicforge.secret.ResearchFloor;
import com.jams.relicforge.secret.WorldSecrets;
import com.jams.relicforge.secret.lab.LabRegistry;
import com.jams.relicforge.withheld.IndexCabinetBlock;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import com.jams.relicforge.withheld.Withheld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * V7, Cell Zero (Withheld Index): a containment cell the Research Floor's plan doesn't show, out in the rock where the
 * way Fact points (counted from the dimension's middle). Nobody digs on the Floor, so there's no walking there: you get
 * there by the Archive. Walk a folding aisle's fold the wrong way, backing north with your eyes on the way you came, and
 * the stacks fold you on as usual, with a drawer sliding shut somewhere; do it as many times running as the way line's
 * first number and the next fold leaves you in an aisle that isn't on the plan, Cell Zero's door at its end. Back the
 * other way out of that aisle and you're where you were.
 *
 * <p>The Clerk of Works guards it: a Facsimile that re-files the room round you mid-fight (the floor goes out from under
 * you and files itself shut again, it trades places with you, it walls you into the wrong room).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CellZero implements Vaults.Builder {
    /** The cell's half-width and depth behind its door; the aisle's length before the door. */
    static final int HALF = 5, DEEP = 13, AISLE = 12;

    /** Out past the Floor plan's edge (counted from it), never inside the ground the Floor rebuilds. */
    @Nullable
    @Override
    public BlockPos site(net.minecraft.server.MinecraftServer server, Suite suite) {
        com.jams.relicforge.core.secret.SecretWeb.Seal seal = Vaults.seal(server, suite);
        if (seal == null) return null;
        com.jams.relicforge.core.secret.SecretWeb.Fact lead = com.jams.relicforge.secret.WorldSecrets.web(server).facts.get(seal.facts()[0]);
        if (lead.kind() != com.jams.relicforge.core.secret.FactKind.WAY) return null;
        com.jams.relicforge.core.secret.ResearchPlan plan = ResearchFloor.plan(server);
        int[] at = com.jams.relicforge.core.withheld.RefilingRules.cellZero(com.jams.relicforge.core.secret.ActRules.way(lead.line()),
                ResearchFloor.ORIGIN.getX(), ResearchFloor.ORIGIN.getZ(), plan.xs, plan.zs);
        return new BlockPos(at[0], 64, at[1]);
    }

    @Override
    public boolean ready(ServerLevel level, BlockPos at) {
        if (level.players().isEmpty()) return false;
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        return true;
    }

    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        int x = door.getX(), y = door.getY(), z = door.getZ();
        return new com.jams.relicforge.core.withheld.Reserves.Box(x - HALF - 3, y - 4, z - DEEP - 3, x + HALF + 3, y + 8, z + AISLE + 3);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        BlockPos d = new BlockPos(at.getX(), ResearchFloor.ORIGIN.getY() + 1, at.getZ());
        int x = d.getX(), y = d.getY(), z = d.getZ();
        BlockState air = Blocks.AIR.defaultBlockState(), alloy = LabRegistry.ALLOY.get().defaultBlockState();
        // The rock it's cut from, all round.
        for (int dx = -HALF - 3; dx <= HALF + 3; dx++)
            for (int dz = -DEEP - 3; dz <= AISLE + 3; dz++)
                for (int dy = -4; dy <= 8; dy++) set(level, new BlockPos(x + dx, y + dy, z + dz), ResearchFloor.rock(x + dx, y + dy, z + dz));
        // The cell: House alloy, a black floor two deep over rock, lamps let into its ceiling.
        for (int dx = -HALF - 1; dx <= HALF + 1; dx++)
            for (int dz = -DEEP - 1; dz <= 0; dz++)
                for (int dy = -1; dy <= 6; dy++) {
                    BlockPos q = new BlockPos(x + dx, y + dy, z + dz);
                    boolean shell = Math.abs(dx) == HALF + 1 || dz == -DEEP - 1 || dz == 0 || dy == 6;
                    if (dy == -1) set(level, q, Blocks.BLACK_CONCRETE.defaultBlockState());
                    else if (dy == 6 && Math.floorMod(dx, 4) == 1 && Math.floorMod(dz, 4) == 1) set(level, q, LabRegistry.LAMP.get().defaultBlockState());
                    else set(level, q, shell ? alloy : air);
                }
        for (int dx = -HALF; dx <= HALF; dx++)
            for (int dz = -DEEP; dz <= -1; dz++) set(level, new BlockPos(x + dx, y - 2, z + dz), Blocks.BLACK_CONCRETE.defaultBlockState());
        // Its seam: a ring of trim round the inside of the door wall, as the gallery's cells have.
        for (int dx = -HALF; dx <= HALF; dx++) set(level, new BlockPos(x + dx, y + 5, z - 1), LabRegistry.ALLOY_TRIM.get().defaultBlockState());
        // The aisle up to it: Archive carpet and paper, stacks either side floor to ceiling, panels every four.
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = 1; dz <= AISLE + 1; dz++)
                for (int dy = -1; dy <= 5; dy++) {
                    BlockPos q = new BlockPos(x + dx, y + dy, z + dz);
                    if (dy == -1) set(level, q, ModBlocks.BACKROOMS_CARPET.get().defaultBlockState());
                    else if (dy == 5) set(level, q, dx == 0 && dz % 4 == 2 ? ModBlocks.FLUORESCENT_PANEL.get().defaultBlockState() : ModBlocks.BACKROOMS_CEILING.get().defaultBlockState());
                    else if (Math.abs(dx) == 3 || dz == AISLE + 1) set(level, q, ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState());
                    else if (Math.abs(dx) == 2) set(level, q, ModBlocks.RECORDS_CABINET.get().defaultBlockState()
                            .setValue(RecordsCabinetBlock.FACING, dx < 0 ? Direction.EAST : Direction.WEST));
                    else set(level, q, air);
                }
        VaultDoorBlock.place(level, d, Direction.SOUTH, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        set(level, new BlockPos(x, y, z - DEEP), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.SOUTH));
        return d;
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p)) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // --- the way in: an Archive fold walked the wrong way ---------------------------------------------

    /** Each player's run of wrong-way folds: how many, and when the last was. */
    private static final Map<UUID, long[]> RUNS = new ConcurrentHashMap<>();
    /** Where each player stepped out of the Archive into Cell Zero's aisle (to go back by). */
    private static final Map<UUID, Vec3> FROM = new ConcurrentHashMap<>();

    /** How many wrong-way folds running take you there this roll (the way line's first number), or 0 for no way. */
    static int folds(ServerLevel level) {
        SecretWeb.Seal seal = Vaults.seal(level.getServer(), Suite.REFILING);
        if (seal == null) return 0;
        SecretWeb.Fact lead = WorldSecrets.web(level.getServer()).facts.get(seal.facts()[0]);
        if (lead.kind() != FactKind.WAY) return 0;
        int[] off = ActRules.way(lead.line());
        return RefilingRules.folds(Math.max(Math.abs(off[0]), Math.abs(off[1])) / 100);
    }

    /**
     * An Archive fold {@code p} is taking (ResearchFloor.archive): true if it takes them to Cell Zero's aisle instead.
     * A fold walked forwards ends a run of wrong-way ones.
     */
    public static boolean fold(ServerPlayer p) {
        if (!Suite.BUILT.contains(Suite.REFILING)) return false;
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        if (!RefilingRules.wrongWay(p.getLookAngle().z)) {
            RUNS.remove(p.getUUID());
            return false;
        }
        int want = folds(level);
        Withheld.Spot v = Withheld.vault(level.getServer(), Suite.REFILING);
        if (want <= 0 || v == null) return false;
        long[] run = RUNS.compute(p.getUUID(), (k, r) -> r == null || now - r[1] > RefilingRules.RUN_GAP ? new long[]{1, now} : new long[]{r[0] + 1, now});
        if (run[0] <= want) {
            // A drawer slides shut somewhere down the stacks, a little lower each fold of the run.
            level.playSound(null, p.blockPosition(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 0.9f, 1.1f - 0.12f * run[0]);
            return false;
        }
        RUNS.remove(p.getUUID());
        FROM.put(p.getUUID(), p.position());
        BlockPos d = v.pos();
        if (p.isPassenger()) p.stopRiding();
        p.connection.teleport(d.getX() + 0.5, d.getY(), d.getZ() + AISLE - 1.5, p.getYRot(), p.getXRot(),
                EnumSet.of(RelativeMovement.Y_ROT, RelativeMovement.X_ROT));
        level.playSound(null, d, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 1f, 0.5f);
        return true;
    }

    /** Back out of the aisle (south, past where you came in) and you're where you stepped off the Archive's plan. */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !ResearchFloor.is(level)) return;
        if (level.players().isEmpty() || !Suite.BUILT.contains(Suite.REFILING)) return;
        Withheld.Spot v = Withheld.vault(level.getServer(), Suite.REFILING);
        if (v == null) return;
        BlockPos d = v.pos();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || Math.abs(p.getX() - d.getX() - 0.5) > 3 || p.getY() < d.getY() - 2 || p.getY() > d.getY() + 5) continue;
            if (p.getZ() < d.getZ() + AISLE - 0.6 || p.getZ() > d.getZ() + AISLE + 2) continue;
            Vec3 back = FROM.remove(p.getUUID());
            if (back == null) back = Vec3.atBottomCenterOf(ResearchFloor.world(com.jams.relicforge.core.secret.ResearchPlan.PLAN.arrival));
            p.connection.teleport(back.x, back.y, back.z, p.getYRot(), p.getXRot(), EnumSet.of(RelativeMovement.Y_ROT, RelativeMovement.X_ROT));
            level.playSound(null, p.blockPosition(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 0.8f, 0.6f);
        }
    }

    // --- the guardian ------------------------------------------------------------------------------------

    static final String CLERK = "relicforge_works_clerk", CLERK_HOME = "relicforge_works_clerk_home";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        BlockPos at = door.offset(0, 0, -DEEP / 2 - 1);
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.setPersistenceRequired();
        var hp = f.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b07"), "Clerk of Works",
                Math.max(0, 220 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
        f.setHealth(f.getMaxHealth());
        f.getPersistentData().putBoolean(CLERK, true);
        f.getPersistentData().putLong(CLERK_HOME, door.asLong());
        level.addFreshEntity(f);
        return f;
    }

    /** Whether {@code q} is in the cell's floor (the two layers that can open). */
    static boolean floor(BlockPos door, BlockPos q) {
        int dx = q.getX() - door.getX(), dz = q.getZ() - door.getZ(), dy = q.getY() - door.getY();
        return Math.abs(dx) <= HALF && dz <= -1 && dz >= -DEEP && (dy == -1 || dy == -2);
    }

    /** The cell's floor laid again wherever it's open (after a re-filing, or a restart mid-fight). */
    static void mend(ServerLevel level, BlockPos door) {
        for (int dx = -HALF; dx <= HALF; dx++)
            for (int dz = -DEEP; dz <= -1; dz++)
                for (int dy = -2; dy <= -1; dy++) {
                    BlockPos q = door.offset(dx, dy, dz);
                    if (level.getBlockState(q).isAir()) level.setBlock(q, Blocks.BLACK_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
    }

    /**
     * The Clerk of Works' own moves on top of its Facsimile fighting: the floor under you is re-filed away (you drop into
     * the gap, and it files itself shut again, throwing out whoever's still in it); it trades places with whoever is
     * farthest; and it walls you into the wrong room (blinded, turned round, and it's behind you).
     */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !(e instanceof Facsimile f) || !f.getPersistentData().getBoolean(CLERK)) return;
        BlockPos door = BlockPos.of(f.getPersistentData().getLong(CLERK_HOME));
        BlockPos home = door.offset(0, 0, -DEEP / 2 - 1);
        if (f.distanceToSqr(Vec3.atCenterOf(home)) > 24 * 24) f.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        int t = f.tickCount;
        if (t % 20 != 0) return;
        ServerPlayer near = null, far = null;
        double best = 18 * 18, worst = 0;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double dd = p.distanceToSqr(f);
            if (dd > 18 * 18) continue;
            if (dd < best) { best = dd; near = p; }
            if (dd > worst) { worst = dd; far = p; }
        }
        if (near == null) return;
        int beat = (t / 20) % 7;
        if (beat == 0) mend(level, door);
        else if (beat == 2) refileFloor(level, door, near);
        else if (beat == 4 && far != null && worst > 25) {
            Vec3 a = f.position(), b = far.position();
            f.teleportTo(b.x, b.y, b.z);
            far.teleportTo(a.x, a.y, a.z);
            RefilingFx.paper(level, a, b);
        } else if (beat == 6 && best < 36) {
            near.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, true));
            near.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, false, false, true));
            Vec3 behind = near.position().subtract(near.getLookAngle().multiply(1, 0, 1).normalize().scale(1.5));
            if (level.getBlockState(BlockPos.containing(behind)).isAir()) f.teleportTo(behind.x, near.getY(), behind.z);
            RelicSounds.play(level, near.getX(), near.getY(), near.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.HOSTILE, 1.4f, 0.5f);
        }
    }

    /** The floor under {@code p} (three by three, two deep) is filed away, and files itself shut a moment later. */
    static void refileFloor(ServerLevel level, BlockPos door, ServerPlayer p) {
        BlockPos c = p.blockPosition();
        java.util.List<BlockPos> gap = new java.util.ArrayList<>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = -2; dy <= -1; dy++) {
                    BlockPos q = new BlockPos(c.getX() + dx, door.getY() + dy, c.getZ() + dz);
                    if (floor(door, q) && !level.getBlockState(q).isAir()) gap.add(q);
                }
        if (gap.isEmpty()) return;
        RelicSounds.play(level, c.getX(), c.getY(), c.getZ(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.HOSTILE, 1.5f, 0.6f);
        SceneFx.play(level, SceneVerb.SPARKS, SceneLook.PAPER, new Vec3(c.getX() + 0.5, door.getY() + 0.1, c.getZ() + 0.5), 1.5f, 7); // was CRIT
        RelicScheduler.later(10, () -> {
            for (BlockPos q : gap) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        });
        RelicScheduler.later(50, () -> {
            for (ServerPlayer o : level.players())
                if (o.getY() < door.getY() - 0.5 && floor(door, BlockPos.containing(o.getX(), door.getY() - 1, o.getZ()))) {
                    o.teleportTo(o.getX(), door.getY(), o.getZ());
                    o.hurt(level.damageSources().generic(), 5);
                }
            for (BlockPos q : gap) if (level.getBlockState(q).isAir()) level.setBlock(q, Blocks.BLACK_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS);
            RelicSounds.play(level, c.getX(), c.getY(), c.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.HOSTILE, 1.5f, 0.5f);
        });
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /** Inside: the stacks in its aisle thump now and then, and the floor's laid again if anything left it open. */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        if (level.getGameTime() / 20 % 10 != 0) return;
        Vec3 mid = Vec3.atCenterOf(door.offset(0, 0, -DEEP / 2 - 1));
        if (level.getEntitiesOfClass(Facsimile.class, new net.minecraft.world.phys.AABB(mid, mid).inflate(24), c -> c.getPersistentData().getBoolean(CLERK)).isEmpty())
            mend(level, door);
        double side = level.random.nextBoolean() ? -2 : 2;
        RelicSounds.play(level, door.getX() + 0.5 + side, door.getY() + 1, door.getZ() + 3 + level.random.nextInt(8),
                SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.AMBIENT, 1f, 0.5f);
    }
}
