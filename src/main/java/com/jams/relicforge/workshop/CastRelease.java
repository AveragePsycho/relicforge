package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.forge.CastingTableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * rf779 (Jams 2026-11-07, "workpieces staying on tables until they're right clicked out of the mold"): a casting is never
 * handed straight to the pourer. It lies in the mold (or the basin) while the pour fills it and it sets, as
 * client.workshop.ClientCastFx draws it, and then it leaves by itself: into a hopper, chest or any item store under the
 * table, else knocked up out of the mold towards whoever poured it (or straight up if they've gone).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CastRelease {
    private CastRelease() {}

    /** Ticks from the pour's start until the casting is knocked out: the pour runs, the metal sets, it lies a moment. */
    public static final int SET = CastFx.POUR + 90;

    /** Castings setting where no block entity can hold them (a Casting Basin). Not saved: a stopping server lets them go. */
    private record Pending(ResourceKey<Level> dim, BlockPos pos, ItemStack stack, long at, @Nullable UUID pourer) {}

    private static final List<Pending> PENDING = new ArrayList<>();

    /** How long a casting poured from the kiln at {@code hearth} takes to set: {@link #SET}, less for prismarine walls. */
    public static int setTicks(ServerLevel level, @Nullable BlockPos hearth) {
        if (hearth == null || !(level.getBlockEntity(hearth) instanceof com.jams.relicforge.block.RelicForgeBlockEntity be)) return SET;
        return CastFx.POUR + (int) Math.round((SET - CastFx.POUR) * com.jams.relicforge.core.workshop.KilnStone.setTime(be.kilnStone));
    }

    /** {@code cast} was poured at {@code target}: it sets there and leaves by itself after {@link #SET} ticks. */
    public static void hold(ServerLevel level, BlockPos target, ItemStack cast, @Nullable ServerPlayer pourer) {
        hold(level, target, cast, pourer, SET);
    }

    public static void hold(ServerLevel level, BlockPos target, ItemStack cast, @Nullable ServerPlayer pourer, int ticks) {
        if (cast.isEmpty()) return;
        UUID who = pourer == null ? null : pourer.getUUID();
        long at = level.getGameTime() + ticks;
        if (level.getBlockEntity(target) instanceof CastingTableBlockEntity be) {
            // A casting still in the mold from the last pour goes first.
            ItemStack old = be.takeCast();
            if (!old.isEmpty()) knockOut(level, target, old, be.pourer());
            be.setCast(cast, at, who);
            return;
        }
        PENDING.add(new Pending(level.dimension(), target.immutable(), cast, at, who));
    }

    /** Whether a casting is still setting at {@code pos} (a basin's; a table holds its own). */
    public static boolean setting(ServerLevel level, BlockPos pos) {
        for (Pending p : PENDING) if (p.dim == level.dimension() && p.pos.equals(pos)) return true;
        return false;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || PENDING.isEmpty() || !(e.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        List<Pending> due = new ArrayList<>();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (p.dim != level.dimension() || now < p.at) continue;
            it.remove();
            due.add(p);
        }
        for (Pending p : due) knockOut(level, p.pos, p.stack, p.pourer);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        // Nothing poured is lost: whatever is still setting goes to its pourer now (or drops where it was cast).
        for (Pending p : new ArrayList<>(PENDING)) {
            ServerLevel level = e.getServer().getLevel(p.dim);
            if (level == null) continue;
            Player who = p.pourer == null ? null : level.getPlayerByUUID(p.pourer);
            if (who != null && who.getInventory().add(p.stack)) continue;
            ItemEntity it = new ItemEntity(level, p.pos.getX() + 0.5, p.pos.getY() + 1, p.pos.getZ() + 0.5, p.stack);
            level.addFreshEntity(it);
        }
        PENDING.clear();
    }

    /** The casting leaves {@code pos}: into the store under it, else up out of the mold towards its pourer. */
    public static void knockOut(ServerLevel level, BlockPos pos, ItemStack cast, @Nullable UUID pourer) {
        if (cast.isEmpty()) return;
        ItemStack rest = intoBelow(level, pos, cast);
        double top = pos.getY() + (level.getBlockEntity(pos) instanceof CastingTableBlockEntity ? 15 / 16.0 : 13 / 16.0);
        if (rest.isEmpty()) {
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("set"), SoundSource.BLOCKS, 0.6f, 0.7f);
            level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, top, pos.getZ() + 0.5, 4, 0.15, 0.02, 0.15, 0.01);
            return;
        }
        ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, top, pos.getZ() + 0.5, rest);
        Player who = pourer == null ? null : level.getPlayerByUUID(pourer);
        Vec3 push = new Vec3((level.random.nextDouble() - 0.5) * 0.06, 0.3, (level.random.nextDouble() - 0.5) * 0.06);
        if (who != null && who.distanceToSqr(Vec3.atCenterOf(pos)) < 12 * 12) {
            // Tipped out towards them: a hop that lands near their feet over a few blocks.
            Vec3 to = who.position().subtract(item.position()).multiply(1, 0, 1);
            double d = Math.min(4, to.length());
            if (d > 0.3) push = to.normalize().scale(0.06 + d * 0.045).add(0, 0.32, 0);
        }
        item.setDeltaMovement(push);
        item.setPickUpDelay(8);
        level.addFreshEntity(item);
        // The knock: the mold rapped, a puff off the hot casting.
        level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("knock_out"), SoundSource.BLOCKS, 0.7f, 1.5f);
        level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("hiss"), SoundSource.BLOCKS, 0.25f, 1.6f);
        level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, top, pos.getZ() + 0.5, 6, 0.18, 0.04, 0.18, 0.02);
    }

    /** Whatever the item store under {@code pos} won't take ({@code cast} if there's none). */
    private static ItemStack intoBelow(ServerLevel level, BlockPos pos, ItemStack cast) {
        BlockEntity below = level.getBlockEntity(pos.below());
        if (below == null) return cast;
        return below.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP)
                .map(h -> ItemHandlerHelper.insertItemStacked(h, cast, false))
                .orElse(cast);
    }
}
