package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.block.RelicForgeBlockEntity;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.workshop.KilnStore;
import com.jams.relicforge.core.workshop.StationBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import com.jams.relicforge.block.forge.KilnTankBlock;
import java.util.List;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * rf769 (liquids step 1; Jams 2026-11-07, L1 A, L2 A, L9 A): the kiln as a store. Metal fed to the Casting Forge (by
 * hand, or by a hopper) waits in it and melts a unit at a time while it has fuel; coal, charcoal, lava or anything that
 * burns in a furnace feeds the fire. Working the bellows (sneak-use the Casting Forge empty-handed) stokes it: twice the
 * pace, and purer metal. What is molten stays, saved with the world and shared by everyone at the kiln, until a cast
 * draws it out (CastingService offers it beside the Forge Shelves). Everyone near sees the true level ({@link CastFx}).
 */
public final class Kilns {
    private Kilns() {}

    /** How often the kiln is read again, and how often its melt is shown again to anyone who came near since. */
    static final int READ_EVERY = 100, SHOW_EVERY = 600;
    /**
     * The most fuel a kiln holds, in ticks of burning: a little on its own, more for each Kiln Tank in its wall (rf771,
     * L2 A; at most {@link #MAX_TANKS} count).
     */
    static final int BURN_BASE = 20 * 60 * 5, BURN_TANK = 20 * 60 * 10, MAX_TANKS = 4;

    public static int burnMax(int tanks) {
        return BURN_BASE + Math.max(0, Math.min(MAX_TANKS, tanks)) * BURN_TANK;
    }

    public static void tick(ServerLevel level, BlockPos pos, RelicForgeBlockEntity be) {
        long now = level.getGameTime();
        if (now - be.kilnReadAt >= READ_EVERY || now < be.kilnReadAt) read(level, pos, be);
        KilnStore k = be.kiln();
        if (k.tick(now, Math.max(1, be.kilnLevel))) {
            be.setChanged();
            show(level, pos, be, KilnStore.meltTicks(be.kilnLevel, k.stoked(now), k.hot()));
            level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.6f, 0.8f + level.random.nextFloat() * 0.3f);
        } else if (k.units() > 0 && (now + pos.asLong()) % SHOW_EVERY == 0) {
            show(level, pos, be, 1);
        }
        if (!k.queue.isEmpty() && k.burn > 0 && (now + pos.asLong()) % 10 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 1, 0.2, 0, 0.2, 0.01);
        }
    }

    public static void read(ServerLevel level, BlockPos pos, RelicForgeBlockEntity be) {
        Stations.Reading r = Stations.read(level, pos);
        be.kilnReadAt = level.getGameTime();
        be.kilnLevel = r == null ? 0 : Math.max(0, r.level());
        be.kilnCapacity = r == null ? 0 : Math.max(0, r.capacity());
        be.kilnCeiling = r == null ? 0 : StationBody.ceiling(r.level(), r.rig().count("chimney"));
        List<BlockPos> tanks = Drains.tanks(level, pos);
        be.kilnTanks = tanks.size();
        gauges(level, tanks, be.kiln(), burnMax(be.kilnTanks));
    }

    /** rf771: each tank's window shows how much fuel the kiln has left, and whether it's lava. */
    static void gauges(ServerLevel level, List<BlockPos> tanks, KilnStore k, int max) {
        int fill = k.burn <= 0 ? 0 : Math.max(1, Math.min(4, (int) Math.ceil(k.burn * 4.0 / Math.max(1, max))));
        for (BlockPos t : tanks) {
            BlockState s = level.getBlockState(t);
            if (!s.hasProperty(KilnTankBlock.FILL)) continue;
            BlockState want = s.setValue(KilnTankBlock.FILL, fill).setValue(KilnTankBlock.LAVA, k.lava > 0);
            if (want != s) level.setBlock(t, want, 3);
        }
    }

    /** Shows the kiln's melt at its true level to everyone near, rising over {@code ticks}. */
    public static void show(ServerLevel level, BlockPos pos, RelicForgeBlockEntity be, int ticks) {
        KilnStore k = be.kiln();
        if (k.units() <= 0) {
            CastFx.drain(level, pos);
            return;
        }
        CastFx.melt(level, pos, k.units(), Math.max(1, be.kilnCapacity), CastFx.colour(k.molten), ticks);
    }

    /** What one item of {@code stack} melts to here, or null if it isn't a metal this kiln takes. */
    @Nullable
    static KilnStore.Feed feedOf(ItemStack stack) {
        if (stack.isEmpty()) return null;
        ArtifactMaterial m = HearthPlan.materialOf(RelicContent.artifacts(), stack);
        if (m == null) return null;
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return new KilnStore.Feed(m.id(), key == null ? "" : key.toString(), 1, CastingService.meltLevel(m));
    }

    static int burnTime(ItemStack stack) {
        return stack.isEmpty() ? 0 : ForgeHooks.getBurnTime(stack, RecipeType.SMELTING);
    }

    /**
     * A player using the Casting Forge with something in hand: fuel goes on the fire, metal into the kiln (one, or the
     * whole stack sneaking). False if the forge didn't take it (the use goes on to open the cast).
     */
    public static boolean feed(ServerPlayer player, BlockPos pos, ItemStack held, boolean all) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(pos) instanceof RelicForgeBlockEntity be)) return false;
        read(level, pos, be);
        KilnStore k = be.kiln();
        int burn = burnTime(held);
        if (burn > 0 && feedOf(held) == null) {
            boolean lava = held.is(Items.LAVA_BUCKET);
            if (lava && be.kilnTanks <= 0) {
                status(player, be, "no_tank");
                return true;
            }
            int max = burnMax(be.kilnTanks);
            if (k.burn + burn > max) {
                status(player, be, "fuel_full");
                return true;
            }
            int n = all ? Math.min(held.getCount(), Math.max(1, (max - k.burn) / burn)) : 1;
            for (int i = 0; i < n; i++) {
                k.burn += burn;
                if (lava) k.lava += burn;
                ItemStack rest = held.getCraftingRemainingItem();
                held.shrink(1);
                if (!rest.isEmpty() && !player.getInventory().add(rest)) player.drop(rest, false);
            }
            be.setChanged();
            gauges(level, Drains.tanks(level, pos), k, max);
            level.playSound(null, pos, lava ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.5f, 0.7f);
            status(player, be, null);
            return true;
        }
        KilnStore.Feed f = feedOf(held);
        if (f == null) return false;
        if (be.kilnCapacity <= 0) {
            status(player, be, "no_kiln");
            return true;
        }
        if (f.heat() > be.kilnCeiling) {
            status(player, be, "too_cold");
            return true;
        }
        if (f.heat() >= KilnStore.LAVA_HEAT && k.lava <= 0) {
            status(player, be, "needs_lava");
            return true;
        }
        int n = 0;
        while (held.getCount() > 0 && k.accepts(f, be.kilnCapacity, be.kilnCeiling) && (all || n == 0)) {
            k.queue.add(f);
            held.shrink(1);
            n++;
        }
        if (n == 0) {
            status(player, be, "full");
            return true;
        }
        be.setChanged();
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7f, 0.8f);
        status(player, be, k.burn <= 0 ? "no_fuel" : null);
        return true;
    }

    /** Sneak-use empty-handed: a pump of the bellows; the kiln melts twice as fast and purer for a few seconds. */
    public static boolean stoke(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(pos) instanceof RelicForgeBlockEntity be)) return false;
        KilnStore k = be.kiln();
        if (k.queue.isEmpty()) {
            status(player, be, null);
            return true;
        }
        if (k.burn <= 0) {
            status(player, be, "no_fuel");
            return true;
        }
        k.stokedUntil = level.getGameTime() + KilnStore.STOKE_TICKS;
        level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.4f, 1.4f);
        level.sendParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.02);
        status(player, be, null);
        return true;
    }

    /** The kiln's state over the hotbar: molten units of how many, still melting, fuel left; or why it refused. */
    public static void status(ServerPlayer player, RelicForgeBlockEntity be, @Nullable String why) {
        KilnStore k = be.kiln();
        Component line = Component.translatable(k.hot() ? "workshop.relicforge.kiln.status_lava" : "workshop.relicforge.kiln.status", k.units(), Math.max(0, be.kilnCapacity), k.queued(),
                k.burn / 20);
        if (why != null) line = Component.translatable("workshop.relicforge.kiln." + why).append(" · ").append(line);
        player.displayClientMessage(line.copy().withStyle(why == null ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.YELLOW), true);
    }

    /** A hopper's way in: metal into the queue, fuel onto the fire; nothing comes back out this way. */
    public static final class Feeder implements IItemHandler {
        private final RelicForgeBlockEntity be;

        public Feeder(RelicForgeBlockEntity be) {
            this.be = be;
        }

        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || be.getLevel() == null || be.getLevel().isClientSide()) return stack;
            KilnStore k = be.kiln();
            KilnStore.Feed f = feedOf(stack);
            if (f != null) {
                if (be.kilnCapacity <= 0 || !k.accepts(f, be.kilnCapacity, be.kilnCeiling)) return stack;
                if (f.heat() >= KilnStore.LAVA_HEAT && k.lava <= 0) return stack;
                if (!simulate) {
                    k.queue.add(f);
                    be.setChanged();
                }
                return stack.copyWithCount(stack.getCount() - 1);
            }
            int burn = burnTime(stack);
            if (burn <= 0 || k.burn + burn > burnMax(be.kilnTanks) || !stack.getCraftingRemainingItem().isEmpty()) return stack;
            if (!simulate) {
                k.burn += burn;
                be.setChanged();
            }
            return stack.copyWithCount(stack.getCount() - 1);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return feedOf(stack) != null || burnTime(stack) > 0;
        }
    }
}
