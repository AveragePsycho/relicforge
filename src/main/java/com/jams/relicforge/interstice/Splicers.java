package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MimicFacsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * The glue's keepers (Nether/End expansion 4.4 and 4.6, step 5). Strand fibre cut from a bundle grows back in a few
 * minutes ({@link #REGROW}), so a Strand can't be cut through; cutting it brings the Splicers, Facsimiles dressed for
 * the Strands (the "level:interstice" parts: tools/gen_interstice_staff.py), who ignore you until you cut, then come
 * to put it right, you included. A calm Splicer walks to a cut near it and pops it back in itself. Now and then what
 * turns up is a mimic instead: a binding on the Strand, a chorus plant, an end rod. Their own count near each player
 * (never the vanilla cap), never near anything players built.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Splicers {
    private Splicers() {}

    public static final String TAG = BodyGenerator.LEVEL_TAG + "interstice";

    /** Ticks between looks round the players, and the chance a look brings one. */
    static final int EVERY = 100;
    static final double CHANCE = 0.2, MIMIC_CHANCE = 0.25;
    /** How near a Strand a player must be for anything to turn up, how many at most round them, and how far out. */
    static final int NEAR_STRAND = 32, CAP = 3, NEAR = 64, MIN_OUT = 16, MAX_OUT = 40;
    /** Never this near a block a player placed. */
    static final int CLEAR = 32;
    /** How long a cut roused them, and how far it carries. */
    static final int PROVOKED = 2400, HEARD = 32;
    /** A cut grows back after this long (ticks), give or take. */
    static final int REGROW = 3600, REGROW_SPREAD = 2400;

    /** Whether a block is a Strand's (its bundle or a binding). */
    public static boolean strand(BlockState s) {
        return s.is(IntersticeRegistry.STRAND_BUNDLE.get()) || s.is(IntersticeRegistry.STRAND_BINDING.get());
    }

    /** Someone cut a Strand at {@code pos}: the Splicers in earshot come for them. */
    static void provoke(ServerLevel level, BlockPos pos, @Nullable Player by) {
        for (Facsimile f : level.getEntitiesOfClass(Facsimile.class, new AABB(pos).inflate(HEARD), Facsimile::isSplicer)) {
            f.provoke(PROVOKED);
            if (by != null && !by.isCreative() && !by.isSpectator() && f.getTarget() == null) f.setTarget(by);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.END || !strand(event.getState())) return;
        // It grows back (rev 3: Strands never wear; a cut is only a place to take fibre from).
        long now = level.getGameTime();
        IntersticeData.of(level.getServer()).cut(new IntersticeData.Cut(event.getPos().asLong(), BlockStateParser.serialize(event.getState()),
                now + REGROW + level.getRandom().nextInt(REGROW_SPREAD)));
        provoke(level, event.getPos(), event.getPlayer());
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof Facsimile f && f.isSplicer() && f.level() instanceof ServerLevel level
                && event.getSource().getEntity() instanceof Player p) {
            provoke(level, f.blockPosition(), p);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.END) return;
        if (level.getGameTime() % EVERY != 13 || !ServerConfig.intersticeStrands()) return;
        regrow(level, level.getGameTime());
        if (!ServerConfig.intersticeSplicers()) return;
        for (ServerPlayer p : level.players()) look(level, p);
    }

    /** Cuts whose time has come grow back, where nothing else has been put. */
    private static void regrow(ServerLevel level, long now) {
        IntersticeData d = IntersticeData.of(level.getServer());
        if (d.cuts().isEmpty()) return;
        boolean changed = false;
        for (IntersticeData.Cut c : List.copyOf(d.cuts())) {
            if (now < c.due()) continue;
            BlockPos at = BlockPos.of(c.pos());
            if (!level.isLoaded(at)) continue;
            d.cuts().remove(c);
            changed = true;
            mend(level, at, c.state());
        }
        if (changed) d.setDirty();
    }

    /** A cut grows back: the block it was, if its place is still open. */
    static void mend(ServerLevel level, BlockPos at, String state) {
        BlockState here = level.getBlockState(at);
        if (!here.isAir() && !(here.canBeReplaced() && here.getFluidState().isEmpty())) return;
        BlockState s = IntersticeWorld.parse(state);
        if (s.isAir()) return;
        level.setBlock(at, s, 3);
        level.playSound(null, at, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.8f, 0.7f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.05);
    }

    /** A look round {@code p}: now and then a Splicer or a mimic turns up on a Strand near them. */
    private static void look(ServerLevel level, ServerPlayer p) {
        RandomSource rng = level.getRandom();
        if (p.isSpectator() || rng.nextDouble() >= CHANCE) return;
        StrandWeb web = IntersticeWorld.web(level.getSeed());
        int x = p.getBlockX(), z = p.getBlockZ();
        if (web.strandsIn(x - NEAR_STRAND, z - NEAR_STRAND, x + NEAR_STRAND, z + NEAR_STRAND, 0).isEmpty()) return;
        AABB round = p.getBoundingBox().inflate(NEAR);
        int staff = level.getEntitiesOfClass(Facsimile.class, round, f -> f.isSplicer() || f instanceof MimicFacsimile m && m.onStrand()).size();
        if (staff >= CAP) return;
        BlockPos at = onStrand(level, web, p, rng);
        if (at == null) return;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).anyIn(at.getX() - CLEAR, at.getZ() - CLEAR, at.getX() + CLEAR, at.getZ() + CLEAR)) return;
        if (rng.nextDouble() < MIMIC_CHANCE) mimic(level, at);
        else splicer(level, at, rng.nextLong());
    }

    /** A spot on a Strand's top {@link #MIN_OUT} to {@link #MAX_OUT} blocks along from the player, open over it; or null. */
    @Nullable
    static BlockPos onStrand(ServerLevel level, StrandWeb web, ServerPlayer p, RandomSource rng) {
        int x = p.getBlockX(), z = p.getBlockZ();
        List<StrandWeb.Strand> near = web.strandsIn(x - MAX_OUT, z - MAX_OUT, x + MAX_OUT, z + MAX_OUT, 0);
        for (int tries = 0; tries < 6 && !near.isEmpty(); tries++) {
            StrandWeb.Strand s = near.get(rng.nextInt(near.size()));
            int pu = s.alongZ ? z : x;
            int u = pu + (rng.nextBoolean() ? 1 : -1) * (MIN_OUT + rng.nextInt(MAX_OUT - MIN_OUT + 1));
            if (u < s.uFrom() + 8 || u > s.uTo() - 8 || StrandWeb.cleared(s.alongZ ? x : u, s.alongZ ? u : z)) continue;
            BlockPos top = top(s, u);
            if (top != null && stands(level, top)) return top;
        }
        return null;
    }

    /** The block over the middle of Strand {@code s}'s top at long-axis block {@code u}. */
    @Nullable
    static BlockPos top(StrandWeb.Strand s, int u) {
        int[] c = s.corner(u);
        int v = c[0] + s.width / 2, y = c[1] + s.width + (s.binding(u) ? 1 : 0);
        return s.alongZ ? new BlockPos(v, y, u) : new BlockPos(u, y, v);
    }

    static boolean stands(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at)) return false;
        return level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && level.getBlockState(at.above(2)).isAir()
                && strand(level.getBlockState(at.below()));
    }

    /** A Splicer at {@code at}. */
    @Nullable
    public static Facsimile splicer(ServerLevel level, BlockPos at, long seed) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.makeSplicer(seed);
        if (!level.noCollision(f)) {
            f.discard();
            return null;
        }
        level.addFreshEntity(f);
        return f;
    }

    /** One of the Interstice's mimics, at or round {@code at}, already hidden; null if nothing there fits. */
    @Nullable
    public static MimicFacsimile mimic(ServerLevel level, BlockPos at) {
        MimicFacsimile m = ModEntities.MIMIC_FACSIMILE.get().create(level);
        if (m == null) return null;
        m.growOnStrand();
        m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.NATURAL, null, null);
        if (!m.disguised()) {
            m.discard();
            return null;
        }
        level.addFreshEntity(m);
        return m;
    }

    /**
     * A calm Splicer's work: it walks to a cut near it (or else a piece of Strand) and works at it, picking at the fibre;
     * done at a cut, the cut is whole again.
     */
    public static final class SpliceGoal extends Goal {
        private final Facsimile f;
        @Nullable
        private BlockPos at;
        @Nullable
        private IntersticeData.Cut cut;
        private int left;

        public SpliceGoal(Facsimile f) {
            this.f = f;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!f.isSplicer() || !f.calmStoker() || f.getTarget() != null || f.getRandom().nextInt(60) != 0) return false;
            if (!(f.level() instanceof ServerLevel level)) return false;
            cut = nearestCut(level);
            at = cut != null ? BlockPos.of(cut.pos()) : find();
            return at != null;
        }

        @Override
        public boolean canContinueToUse() {
            return at != null && left > 0 && f.calmStoker() && f.getTarget() == null;
        }

        @Override
        public void start() {
            left = 120 + f.getRandom().nextInt(120);
            f.getNavigation().moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0.8);
        }

        @Override
        public void stop() {
            at = null;
            cut = null;
            f.getNavigation().stop();
        }

        @Override
        public void tick() {
            Vec3 c = Vec3.atCenterOf(at);
            f.getLookControl().setLookAt(c.x, c.y, c.z);
            if (f.distanceToSqr(c) > 3.5 * 3.5) {
                if (f.getNavigation().isDone()) f.getNavigation().moveTo(c.x, at.getY() + 1, c.z, 0.8);
                return;
            }
            f.getNavigation().stop();
            left--;
            if (left % 20 == 0) {
                f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                f.level().playSound(null, at, f.getRandom().nextInt(3) == 0 ? SoundEvents.CHAIN_HIT : SoundEvents.WOOL_HIT,
                        SoundSource.HOSTILE, 0.5f, 0.6f + f.getRandom().nextFloat() * 0.3f);
            }
            if (left <= 0 && cut != null && f.level() instanceof ServerLevel level) {
                IntersticeData d = IntersticeData.of(level.getServer());
                if (d.cuts().remove(cut)) {
                    d.setDirty();
                    mend(level, at, cut.state());
                }
            }
        }

        /** The nearest cut within 16 blocks, or null. */
        @Nullable
        private IntersticeData.Cut nearestCut(ServerLevel level) {
            IntersticeData.Cut best = null;
            double bd = 16 * 16;
            for (IntersticeData.Cut c : IntersticeData.of(level.getServer()).cuts()) {
                if (c.state().startsWith("relicforge:blight")) continue; // the Blight's plating grows back on its own
                double d = BlockPos.of(c.pos()).distToCenterSqr(f.position());
                if (d < bd) {
                    bd = d;
                    best = c;
                }
            }
            return best;
        }

        /** A piece of Strand within 10 blocks, by a few looks. */
        @Nullable
        private BlockPos find() {
            BlockPos home = f.blockPosition();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int tries = 0; tries < 16; tries++) {
                m.set(home.getX() + f.getRandom().nextInt(21) - 10, home.getY() - 1 - f.getRandom().nextInt(4), home.getZ() + f.getRandom().nextInt(21) - 10);
                if (!f.level().isLoaded(m)) continue;
                if (strand(f.level().getBlockState(m)) && f.level().getBlockState(m.above()).isAir()) return m.immutable();
            }
            return null;
        }
    }

    /** For the test command: a Splicer, or a mimic, on the Strand nearest {@code p}. */
    public static boolean summon(ServerPlayer p, boolean mimic) {
        ServerLevel level = p.serverLevel();
        if (level.dimension() != Level.END) return false;
        StrandWeb web = IntersticeWorld.web(level.getSeed());
        RandomSource rng = level.getRandom();
        for (int tries = 0; tries < 8; tries++) {
            BlockPos at = onStrand(level, web, p, rng);
            if (at == null) continue;
            return mimic ? mimic(level, at) != null : splicer(level, at, rng.nextLong()) != null;
        }
        return false;
    }
}
