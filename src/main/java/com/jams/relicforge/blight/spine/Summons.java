package com.jams.relicforge.blight.spine;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.BlightPace;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Summons (tone-down T6A, project files blight/blight-tone-down-design.md): at the calm pace a full Reprisal no
 * longer brings the Hive Mind by itself. A Summons grows where the Crew last broke a Heart (or, with none known or its
 * ground unloaded, a little way off from them, never at someone's home): a hive-colour core in a lattice cage, its
 * light running up into the sky. It waits. Struck by one of them (or a Crew-mate), the Convergence gathers as before;
 * anyone else's blow only thunks. Broken any other way, it grows again while their Reprisal is full. Left a week it
 * withers (their Reprisal eased to a Sovereign's worth); struck by its own while stooping, it's sent away (their Reprisal
 * emptied, a little ichor left). Nothing is said.
 */
public final class Summons {
    private Summons() {}

    /** With no Heart to grow at, it grows this far from them (blocks). */
    static final int NEAR_MIN = 16, NEAR_MAX = 32;

    /** {@code p}'s Reprisal is full and the Hive Mind waits: their Summons stands, or grows. */
    static void tend(ServerLevel level, ServerPlayer p) {
        UUID id = p.getUUID();
        long at = Spine.summons(p.server, id);
        if (at != Spine.NONE) {
            BlockPos pos = BlockPos.of(at);
            if (!level.isLoaded(pos)) return;
            if (level.getBlockState(pos).is(ModBlocks.BLIGHT_SUMMONS.get())) {
                if (Spine.summonsAt(p.server, id) <= 0) Spine.setSummons(p.server, id, at, level.getGameTime()); // grown before it kept a time
                // Left a week unanswered, it withers (audit P12): the Hive Mind's patience is spent, its Reprisal eased.
                if (level.getGameTime() - Spine.summonsAt(p.server, id) >= BlightPace.SUMMONS_WAITS) wither(level, pos, SpineRules.REPRISAL_SOVEREIGN, false);
                return;
            }
            Spine.setSummons(p.server, id, Spine.NONE); // gone: it grows again
        }
        // A Crew-mate's already stands: it's theirs too.
        for (ServerPlayer o : Crews.mates(p)) {
            long m = Spine.summons(p.server, o.getUUID());
            if (m != Spine.NONE && level.isLoaded(BlockPos.of(m)) && level.getBlockState(BlockPos.of(m)).is(ModBlocks.BLIGHT_SUMMONS.get())) {
                Spine.setSummons(p.server, id, m, Spine.summonsAt(p.server, o.getUUID()));
                return;
            }
        }
        BlockPos site = null;
        long last = Spine.lastHeart(p.server, id);
        if (last != Spine.NONE && level.isLoaded(BlockPos.of(last))) site = ground(level, BlockPos.of(last).getX(), BlockPos.of(last).getZ(), false);
        RandomSource rng = level.getRandom();
        for (int i = 0; i < 6 && site == null; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int d = NEAR_MIN + rng.nextInt(NEAR_MAX - NEAR_MIN + 1);
            site = ground(level, p.getBlockX() + (int) Math.round(Math.cos(a) * d), p.getBlockZ() + (int) Math.round(Math.sin(a) * d), true);
        }
        if (site == null) return; // they're at home, or the ground won't take it: it waits till they're out
        Aspect aspect = Aspect.of(level.dimension().location().toString(), site.getY(), false);
        level.setBlock(site, ModBlocks.BLIGHT_SUMMONS.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect.ordinal()), 3);
        Spine.setSummons(p.server, id, site.asLong());
        Spine.setLastHeart(p.server, id, Spine.NONE);
        level.playSound(null, site, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 4f, 0.4f);
        level.playSound(null, site, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2f, 0.5f);
    }

    /** Ground at column ({@code x}, {@code z}) a Summons can stand on: loaded, dry and firm, not a home's. Null if none. */
    private static BlockPos ground(ServerLevel level, int x, int z, boolean awayFromHome) {
        if (!level.isLoaded(new BlockPos(x, 64, z))) return null;
        BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (!level.getBlockState(p).isAir() && !level.getBlockState(p).canBeReplaced()) return null;
        if (!level.getFluidState(p).isEmpty() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return null;
        if (PlacedBlocks.get(level).spared(p) || PlacedBlocks.get(level).spared(p.below())) return null;
        if (awayFromHome && Hives.homeNear(level, x, z)) return null;
        return p;
    }

    /** Someone struck the Summons at {@code pos}: one of its own (or a Crew-mate) calls the Hive Mind; anyone else, nothing. */
    public static void struck(ServerLevel level, BlockPos pos, Player player) {
        if (!(player instanceof ServerPlayer sp) || player.isSpectator()) return;
        List<UUID> owners = Spine.summoned(level.getServer(), pos.asLong());
        if (owners.isEmpty()) { // nobody's: a leftover
            level.removeBlock(pos, false);
            return;
        }
        if (sp.isShiftKeyDown() && owners.contains(sp.getUUID())) {
            // Its own, stooping to it: sent away (audit P12). The Reprisal empties and it leaves a little ichor behind.
            wither(level, pos, 0, true);
            return;
        }
        List<ServerPlayer> callers = new ArrayList<>();
        if (owners.contains(sp.getUUID())) callers.add(sp);
        for (ServerPlayer o : Crews.mates(sp)) if (owners.contains(o.getUUID()) && o.level() == level) callers.add(o);
        boolean answered = false;
        for (ServerPlayer c : callers) {
            if (Spine.reprisal(c.server, c.getUUID()) < SpineRules.REPRISAL_FULL || com.jams.relicforge.blight.Convergences.answering(c.server, c.getUUID())) continue;
            if (Reprisal.answer(level, c)) {
                answered = true;
                break;
            }
        }
        if (!answered) {
            level.playSound(null, pos, SoundEvents.SHIELD_BLOCK, SoundSource.BLOCKS, 0.8f, 0.5f);
            return;
        }
        for (UUID o : owners) Spine.setSummons(level.getServer(), o, Spine.NONE);
        SceneFx.play(level, SceneVerb.SWIRL, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5), 0.45f, 15); // was REVERSE_PORTAL
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    /** Ichor a dismissed Summons leaves. */
    static final int DISMISS_ICHOR = 2;

    /**
     * The Summons at {@code pos} withers away: its light runs down into the ground and its owners' Reprisal drops to
     * {@code reprisal} (if it was higher). Sent away by its own ({@code dismissed}), it leaves a little ichor.
     */
    static void wither(ServerLevel level, BlockPos pos, int reprisal, boolean dismissed) {
        for (UUID o : Spine.summoned(level.getServer(), pos.asLong())) {
            Spine.setSummons(level.getServer(), o, Spine.NONE);
            if (Spine.reprisal(level.getServer(), o) > reprisal) Spine.setReprisal(level.getServer(), o, reprisal);
        }
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.45f, 8); // was SCULK_SOUL
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5), 0.525f, 10); // was SMOKE
        level.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.5f, 0.5f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 1.5f, 0.4f);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        if (dismissed) net.minecraft.world.level.block.Block.popResource(level, pos,
                new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.BLIGHT_ICHOR.get(), DISMISS_ICHOR));
    }

    /** The Summons at {@code pos} is gone (broken, blown up): its owners' next look grows another while their Reprisal is full. */
    public static void removed(ServerLevel level, BlockPos pos) {
        for (UUID o : Spine.summoned(level.getServer(), pos.asLong())) Spine.setSummons(level.getServer(), o, Spine.NONE);
    }
}
