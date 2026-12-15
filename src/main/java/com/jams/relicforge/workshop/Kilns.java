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
        if (k.tick(now, Math.max(1, be.kilnLevel), pace(be), be.kilnStone.quirk())) {
            be.setChanged();
            show(level, pos, be, KilnStore.meltTicks(be.kilnLevel, k.stoked(now), k.hot()));
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("drip"), SoundSource.BLOCKS, 0.6f, 0.8f + level.random.nextFloat() * 0.3f);
        } else if (k.units() > 0 && (now + pos.asLong()) % SHOW_EVERY == 0) {
            show(level, pos, be, 1);
        }
        if (!k.queue.isEmpty() && (k.burn > 0 || be.kilnStone.quirk().selfFuel() > 0) && (now + pos.asLong()) % 10 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 1, 0.2, 0, 0.2, 0.01);
            tell(level, pos, be, now);
        }
    }

    public static void read(ServerLevel level, BlockPos pos, RelicForgeBlockEntity be) {
        Stations.Reading r = Stations.read(level, pos);
        be.kilnReadAt = level.getGameTime();
        be.kilnLevel = r == null ? 0 : Math.max(0, r.level());
        be.kilnCapacity = r == null ? 0 : Math.max(0, r.capacity());
        be.kilnCeiling = r == null ? 0 : r.ceiling();
        be.kilnStone = r == null ? com.jams.relicforge.core.workshop.KilnStone.Mix.NONE : r.stone();
        // K8 A: ice in a kiln's wall melts the first time it fires. Nobody is told; the puddle is the lesson.
        if (r != null && !r.ice().isEmpty() && be.kiln().burn > 0) {
            for (BlockPos ice : r.ice()) {
                level.setBlock(ice, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
                level.playSound(null, ice, com.jams.relicforge.registry.ModSounds.forge("hiss"), SoundSource.BLOCKS, 0.7f, 1.2f);
                level.sendParticles(ParticleTypes.CLOUD, ice.getX() + 0.5, ice.getY() + 0.6, ice.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.02);
            }
        }
        // rf772 (L4 A): kilns joined by Kiln Ducts hold more and melt faster, into the one store.
        List<java.util.Set<BlockPos>> more = Stations.attached(level, pos);
        be.kilnDucts = more.size();
        if (be.kilnCapacity > 0) for (java.util.Set<BlockPos> h : more) be.kilnCapacity += Stations.UNITS_PER_BLOCK * h.size();
        List<BlockPos> tanks = Drains.tanks(level, pos);
        be.kilnTanks = tanks.size();
        gauges(level, tanks, be.kiln(), burnMax(be.kilnTanks));
    }

    /** How fast the kiln melts for the kilns joined to it. */
    public static double pace(RelicForgeBlockEntity be) {
        // Kiln stones: copper walls carry the joined kilns' heat twice as well.
        return (1 + KilnStore.DUCT_PACE * be.kilnStone.quirk().duct() * Math.max(0, be.kilnDucts)) * com.jams.relicforge.config.ServerConfig.workshopMeltPace();
    }

    /**
     * Kiln stones: each family shows itself while the kiln works, so smiths learn their stones by watching (no words):
     * granite throws sparks, nether bricks glow after a pump, moss steams, prismarine breathes mist, amethyst glints,
     * end stone and purpur shed motes, netherrack and magma lick with small flames, copper sheds green flecks.
     */
    static void tell(ServerLevel level, BlockPos pos, RelicForgeBlockEntity be, long now) {
        var lead = be.kilnStone.lead();
        net.minecraft.core.particles.ParticleOptions p = switch (lead) {
            case GRANITE -> ParticleTypes.LAVA;
            case MOSSY, CALCITE -> ParticleTypes.CLOUD;
            case PRISMARINE, DARK_PRISMARINE -> ParticleTypes.FALLING_WATER;
            case AMETHYST -> ParticleTypes.ELECTRIC_SPARK;
            case END_STONE, PURPUR -> ParticleTypes.PORTAL;
            case NETHERRACK, MAGMA -> ParticleTypes.SMALL_FLAME;
            case COPPER, WEATHERED_COPPER -> ParticleTypes.WAX_OFF;
            case NETHER_BRICKS, RED_NETHER_BRICKS -> be.kiln().stoked(now) ? ParticleTypes.FLAME : null;
            case QUARTZ, DIORITE -> ParticleTypes.END_ROD;
            case BLACKSTONE, GILDED, OBSIDIAN, CRYING_OBSIDIAN -> be.kiln().hot() ? ParticleTypes.DRIPPING_LAVA : null;
            case BASALT, DEEPSLATE, TUFF -> ParticleTypes.ASH;
            default -> null;
        };
        if (p == null) return;
        // rf779e (Jams 2026-11-09): from the kiln's hollow, over its melt, never off the Casting Forge door itself.
        List<BlockPos> hollow = Stations.hollow(level, pos);
        if (hollow.isEmpty()) return;
        BlockPos c = hollow.get(level.random.nextInt(hollow.size()));
        level.sendParticles(p, c.getX() + 0.5, c.getY() + 0.6, c.getZ() + 0.5, 2, 0.3, 0.2, 0.3, 0.01);
        // Two stones are heard as well as seen (the design's tells): amethyst rings while the kiln holds its stoke,
        // nether bricks tick as they give their heat back after a pump.
        boolean brick = lead == com.jams.relicforge.core.rune.works.WritStone.NETHER_BRICKS || lead == com.jams.relicforge.core.rune.works.WritStone.RED_NETHER_BRICKS;
        if (lead == com.jams.relicforge.core.rune.works.WritStone.AMETHYST && be.kiln().stoked(now) && level.random.nextInt(6) == 0) {
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("chime"), SoundSource.BLOCKS, 0.35f, 0.9f + level.random.nextFloat() * 0.3f);
        } else if (brick && level.random.nextInt(4) == 0) {
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("afterglow"), SoundSource.BLOCKS, 0.4f, 0.9f + level.random.nextFloat() * 0.2f);
        }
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
        // rf773 (L7 A): a relic shard melts to a unit of its rank's essence (its leanings are lost in the melt).
        var shard = com.jams.relicforge.item.RelicShardItem.rarity(stack);
        if (shard.isPresent()) {
            var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return new KilnStore.Feed(KilnStore.ESSENCE + shard.get().id(), key == null ? "" : key.toString(), 1,
                    com.jams.relicforge.core.workshop.StationLevel.meltLevel(shard.get(), 0));
        }
        ArtifactMaterial m = HearthPlan.materialOf(RelicContent.artifacts(), stack);
        if (m == null) m = oreOf(stack);
        int units = 1;
        if (m == null) {
            // Thread D: city salvage. Scrap metal and copper wire melt three to an ingot (perItem), clockwork salvage to
            // two ingots of iron, a Lockwork lock's worth.
            String metal = com.jams.relicforge.city.goods.CityGoods.is(stack, "clockwork_salvage") ? "iron"
                    : com.jams.relicforge.city.goods.CityGoods.is(stack, "scrap_metal") ? "iron"
                    : com.jams.relicforge.city.goods.CityGoods.is(stack, "copper_wire") ? "copper" : null;
            if (metal == null) return null;
            m = RelicContent.artifacts().material(metal).orElse(null);
            if (m == null) return null;
            if (com.jams.relicforge.city.goods.CityGoods.is(stack, "clockwork_salvage")) units = 2;
        }
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return new KilnStore.Feed(m.id(), key == null ? "" : key.toString(), units, CastingService.meltLevel(m));
    }

    /** Items one feed takes: three of scrap metal or copper wire make an ingot's unit (thread D), one of anything else. */
    static int perFeed(ItemStack stack) {
        return com.jams.relicforge.city.goods.CityGoods.is(stack, "scrap_metal")
                || com.jams.relicforge.city.goods.CityGoods.is(stack, "copper_wire") ? 3 : 1;
    }

    /**
     * rf772 (L6 C): an ore or raw metal melts as its metal, one unit, no bonus: "iron_ore", "deepslate_iron_ore" and
     * "raw_iron" are the metal whose ingot is "iron_ingot".
     */
    @Nullable
    static ArtifactMaterial oreOf(ItemStack stack) {
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) return null;
        String path = key.getPath(), metal = null;
        if (path.startsWith("raw_") && !path.endsWith("_block")) metal = path.substring(4);
        else if (path.endsWith("_ore")) metal = path.substring(0, path.length() - 4).replace("deepslate_", "").replace("nether_", "");
        if (metal == null || metal.isEmpty()) return null;
        for (ArtifactMaterial m : RelicContent.artifacts().materials()) {
            String repair = m.repair();
            if (repair.endsWith(":" + metal + "_ingot") && !m.id().equals("relic_shard")) return m;
        }
        return null;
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
        int n = 0, per = perFeed(held);
        if (held.getCount() < per) {
            status(player, be, "three_to_ingot");
            return true;
        }
        while (held.getCount() >= per && k.accepts(f, be.kilnCapacity, be.kilnCeiling) && (all || n == 0)) {
            k.queue.add(f);
            held.shrink(per);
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
        // Kiln stones: firebrick and nether brick hold a pump longer, obsidian shorter.
        k.stokedUntil = level.getGameTime() + Math.round(KilnStore.STOKE_TICKS * be.kilnStone.quirk().stoke());
        level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("bellows"), SoundSource.BLOCKS, 0.4f, 1.4f);
        // Plan 01: the pump as a station moment, so the Kiln Bellows round the kiln squeeze with it for everyone near.
        StationFx.play(level, com.jams.relicforge.core.visual.StationMove.PUMP, StationFx.colour(null), net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.1, 0));
        // Co-op: a pump given while another smith's melt is on this kiln lifts that melt; the fire answers so both can tell.
        if (CastingService.helped(player, pos)) {
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("flare"), SoundSource.BLOCKS, 0.5f, 1.2f);
            level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 4, 0.3, 0.2, 0.3, 0.02);
        }
        status(player, be, null);
        return true;
    }

    /** rf772: units in an ingot and in a block. */
    public static final int INGOT = 1, BLOCK = 9;

    /**
     * rf772 (liquids step 4): an Ingot Mold on a Casting Table, or a Casting Basin, under the kiln's pour: the bottom layer
     * runs out as one ingot, or a block of it (nine units; a metal with no block of its own can't fill a basin).
     */
    public static void castOut(ServerPlayer player, BlockPos target, boolean basin) {
        castOut(player.serverLevel(), player, target, basin);
    }

    /** The same with no smith at it (a faucet under a redstone signal, {@link #auto}): nothing is told, it just pours or doesn't. */
    public static boolean castOut(ServerLevel level, @Nullable ServerPlayer player, BlockPos target, boolean basin) {
        BlockPos hearth = Drains.feeding(level, target);
        if (hearth == null || !(level.getBlockEntity(hearth) instanceof RelicForgeBlockEntity be)) {
            if (player != null) CastingService.refuse(player, Workshop.hearthNear(level, target) == null ? "no_kiln" : "no_drain");
            return false;
        }
        KilnStore k = be.kiln();
        String mat = k.bottom();
        if (mat == null) {
            read(level, hearth, be);
            if (player != null) status(player, be, "empty");
            return false;
        }
        ArtifactMaterial m = RelicContent.artifacts().material(mat).orElse(null);
        net.minecraft.world.item.Item ingot = m == null ? null
                : ForgeRegistries.ITEMS.getValue(net.minecraft.resources.ResourceLocation.tryParse(m.repair()));
        if (ingot == null || ingot == net.minecraft.world.item.Items.AIR) {
            if (player != null) status(player, be, "cannot_cast");
            return false;
        }
        net.minecraft.world.item.Item out = ingot;
        int units = INGOT;
        if (basin) {
            out = blockOf(ingot);
            units = BLOCK;
            if (out == null) {
                if (player != null) status(player, be, "no_block");
                return false;
            }
        }
        if (!k.take(java.util.Map.of(mat, units))) {
            read(level, hearth, be);
            if (player != null) status(player, be, "too_little");
            return false;
        }
        be.setChanged();
        int rgb = CastFx.colour(java.util.Map.of(mat, units));
        CastFx.pour(level, hearth, List.of(target), rgb, k.units() / (float) Math.max(1, be.kilnCapacity));
        level.playSound(null, target, com.jams.relicforge.registry.ModSounds.forge("pour"), SoundSource.BLOCKS, 0.5f, 1.3f);
        CastRelease.hold(level, target, new ItemStack(out), player, CastRelease.setTicks(level, hearth)); // rf779: it sets in the mold or basin, then leaves
        return true;
    }

    /**
     * Redstone (workshop review, item 4): a Faucet under a signal pours by itself, as a Tinkers faucet does: into the
     * first Ingot Mold or Casting Basin it feeds that stands empty. Only the casts with no game to play; a mold or a
     * matrix still wants its smith. With a hopper feeding the Casting Forge and a chest under the table, ingots and
     * blocks cast themselves.
     */
    public static boolean auto(ServerLevel level, BlockPos faucet, BlockState state) {
        if (!com.jams.relicforge.config.ServerConfig.redstoneFaucets()) return false;
        BlockPos drain = faucet.relative(state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING).getOpposite());
        BlockPos hearth = Drains.hearthOf(level, drain);
        if (hearth == null || !Drains.faucets(level, hearth).contains(faucet)) return false;
        for (BlockPos t : Drains.positions(Drains.runFrom(level, faucet).tables())) {
            if (level.getBlockEntity(t) instanceof com.jams.relicforge.block.forge.CastingTableBlockEntity table) {
                if (!(table.get(0).getItem() instanceof com.jams.relicforge.item.IngotMoldItem)) continue;
                if (!table.get(com.jams.relicforge.block.forge.CastingTableBlockEntity.CAST).isEmpty() || CastingService.pending(t)) continue;
                if (castOut(level, null, t, false)) return true;
            } else if (!CastRelease.setting(level, t) && castOut(level, null, t, true)) {
                return true;
            }
        }
        return false;
    }


    /** The storage block of {@code ingot} ("iron_ingot" to "iron_block"), or null if it has none. */
    @Nullable
    static net.minecraft.world.item.Item blockOf(net.minecraft.world.item.Item ingot) {
        var key = ForgeRegistries.ITEMS.getKey(ingot);
        if (key == null || !key.getPath().endsWith("_ingot")) return null;
        String metal = key.getPath().substring(0, key.getPath().length() - "_ingot".length());
        var id = net.minecraft.resources.ResourceLocation.tryBuild(key.getNamespace(), metal + "_block");
        net.minecraft.world.item.Item b = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        return b == null || b == net.minecraft.world.item.Items.AIR ? null : b;
    }

    /** rf772 (L5 A): sneak-using the faucet turns the layers: the next pour draws another metal first. */
    public static void turn(ServerPlayer player, BlockPos hearth) {
        if (!(player.serverLevel().getBlockEntity(hearth) instanceof RelicForgeBlockEntity be)) return;
        be.kiln().turn();
        be.setChanged();
        player.serverLevel().playSound(null, hearth, com.jams.relicforge.registry.ModSounds.forge("faucet"), SoundSource.BLOCKS, 0.6f, 0.9f);
        status(player, be, null);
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
                int per = perFeed(stack);
                if (stack.getCount() < per) return stack;
                if (!simulate) {
                    k.queue.add(f);
                    be.setChanged();
                }
                return stack.copyWithCount(stack.getCount() - per);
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
