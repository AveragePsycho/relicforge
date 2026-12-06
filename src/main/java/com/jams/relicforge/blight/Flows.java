package com.jams.relicforge.blight;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.block.BlightPipeBlock;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.entity.BlightFlow;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Pulses along the conduits (rf216; part 4, the Works, step 5; project file blight/blight-works-design.md section 3):
 * every Work that stands sends or takes pulses of light along its conduit, in the way its matter flows: in from the
 * Siphon (now and then carrying a block of the ground it draws) and the Refinery (lattice), out to the Foundry, the
 * Index and the Mast. A cut conduit stops them where it's cut. Only while someone is near enough to see them.
 */
public final class Flows {
    private Flows() {}

    /** How near a player must be to a conduit's middle for its pulses to run (blocks). */
    static final int SEEN = 80;

    /** Every tick, for a watched Hive: sets the pulses off, each Work on its own beat. */
    static void tick(ServerLevel level, Hives.Hive h, long now) {
        if (HiveMind.hushed(level, h)) return; // nothing moves in the hush (rf217)
        for (HiveWorks.Work w : h.works.values()) {
            if (w.kind() == HivePlan.Kind.APEX || !w.ready()) continue;
            long phase = now + w.kind().ordinal() * 7L;
            if (phase % HivePlan.FLOW_EVERY != 0) continue;
            List<BlockPos> path = HiveWorks.conduit(h, w);
            if (path.size() < 2) continue;
            BlockPos mid = path.get(path.size() / 2);
            if (!seen(level, mid) || !level.isLoaded(path.get(0)) || !level.isLoaded(path.get(path.size() - 1))) continue;
            if (HivePlan.inward(w.kind())) {
                path = new ArrayList<>(path);
                java.util.Collections.reverse(path);
            }
            BlightFlow f = ModEntities.BLIGHT_FLOW.get().create(level);
            if (f == null) continue;
            f.setup(path, h.aspect.colour, cargo(level, h, w, phase / HivePlan.FLOW_EVERY));
            level.addFreshEntity(f);
        }
    }

    private static boolean seen(ServerLevel level, BlockPos p) {
        for (ServerPlayer pl : level.players()) if (pl.blockPosition().distSqr(p) < SEEN * SEEN) return true;
        return false;
    }

    /** What a pulse carries: every third from the Siphon a block of the ground it draws, from the Refinery lattice. */
    private static BlockState cargo(ServerLevel level, Hives.Hive h, HiveWorks.Work w, long n) {
        if (n % 3 != 0) return Blocks.AIR.defaultBlockState();
        if (w.kind() == HivePlan.Kind.REFINERY) return ModBlocks.BLIGHT_LATTICE.get().defaultBlockState();
        if (w.kind() != HivePlan.Kind.SIPHON) return Blocks.AIR.defaultBlockState();
        HivePlan.Site s = HiveWorks.plan(h).site(HivePlan.Kind.SIPHON);
        BlockState b = level.getBlockState(h.heart.offset(s.x(), w.y - HivePlan.BORE_DEPTH - 3, s.z()));
        return b.isAir() || !b.getFluidState().isEmpty() || level.getBlockEntity(h.heart.offset(s.x(), w.y - HivePlan.BORE_DEPTH - 3, s.z())) != null
                ? Blocks.STONE.defaultBlockState() : b.getBlock().defaultBlockState();
    }

    /** Whether a pulse can pass through a block: conduit pipe (or the Crucible's conduits). */
    public static boolean pipe(BlockState s) {
        return s.getBlock() instanceof BlightPipeBlock || s.is(ModBlocks.BLIGHT_CONDUIT.get());
    }

    /** A pulse has come to a cut: it spits out there, sparks and its cargo's dust. */
    public static void fizzle(ServerLevel level, BlightFlow f, Vec3 at) {
        SceneFx.play(level, SceneVerb.FLICKER, SceneLook.CHITIN, at, 0.375f, 3); // was ELECTRIC_SPARK
        if (!f.cargo().isAir())
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, f.cargo()), at.x, at.y, at.z, 12, 0.2, 0.2, 0.2, 0.1);
        level.playSound(null, BlockPos.containing(at), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 0.5f, 1.6f);
    }
}
