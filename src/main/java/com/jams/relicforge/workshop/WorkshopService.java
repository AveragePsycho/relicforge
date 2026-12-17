package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.artifact.ArtifactTooltip;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactNames;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.StatFormat;
import com.jams.relicforge.core.workshop.Blueprints;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.RuneScript;
import com.jams.relicforge.core.workshop.SoulRules;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.Finish;
import com.jams.relicforge.core.workshop.FacetGame;
import com.jams.relicforge.core.workshop.Recut;
import com.jams.relicforge.core.workshop.GrindGame;
import com.jams.relicforge.core.workshop.PlanishGame;
import com.jams.relicforge.core.workshop.BalanceGame;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.Volatility;
import com.jams.relicforge.core.workshop.Weave;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageLeavePacket;
import com.jams.relicforge.network.StageResultPacket;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.stats.StatService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import com.jams.relicforge.core.visual.StationMove;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The forge workshop, server side (depth pass, step 4). A forging runs like this:
 * <ol>
 *   <li>A work is cast at the Casting Forge's tables ({@link CastingService}): metal into a mold, relics and
 *       shards into a matrix, a module from its schematic. The cast is the workpiece.</li>
 *   <li>The player carries it (with tongs while it's hot) to each station in turn and uses the
 *       station with it in hand: {@link #useStation} checks the order, fuel and heat, then opens
 *       that stage's minigame on the client ({@link StageOpenPacket}).</li>
 *   <li>The client plays it and reports back ({@link StageResultPacket}); {@link #result} records
 *       the score on the workpiece, or shatters it on a disaster. After the quench,
 *       {@link #finish} turns it into the relic or artifact.</li>
 * </ol>
 * Scores come from the client, as everything a player does in a menu does; the server checks the
 * stage was the one it opened, at the right station, by the right player, and clamps them.
 */
public final class WorkshopService {
    private WorkshopService() {}

    private static final double REACH_SQR = 8 * 8;

    /** The stage each player has open, so only results for it are taken. */
    private record Pending(BlockPos pos, Stage stage, InteractionHand hand, long openedAt, double window, double heat, int extra, Rig rig) {
        Pending(BlockPos pos, Stage stage, InteractionHand hand, long openedAt, double window, double heat) {
            this(pos, stage, hand, openedAt, window, heat, 0, Rig.NONE);
        }
    }

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, Long> LAST_FX = new HashMap<>();

    // --- upgrades -----------------------------------------------------------------------------

    /** A Resonant upgrade takes this many Rare-or-better shards. */
    public static final int RESONANT_SHARDS = 3;
    /** rf625 (Jams 2026-10-30): and this many Pressure Cores from the Plenum, so Mythic forging goes through the plant. */
    public static final int RESONANT_CORES = 1;

    private static final Predicate<ItemStack> CORE = s -> s.is(com.jams.relicforge.plenum.PlenumRegistry.PRESSURE_CORE.get());

    /**
     * A diamond (with two relic shards from the inventory) tempers a Crude block; a netherite ingot
     * (with 3 Rare shards and a Pressure Core) makes a Tempered one Resonant. True if the held item was one
     * of those, whether or not the upgrade went through.
     */
    public static boolean tryUpgrade(ServerPlayer player, BlockPos pos, BlockState state) {
        ItemStack held = player.getMainHandItem();
        boolean diamond = held.is(Items.DIAMOND), netherite = held.is(Items.NETHERITE_INGOT);
        if ((!diamond && !netherite) || !state.hasProperty(StationTier.PROPERTY)) return false;
        // rf750: a forge station's level comes from what it's built of; its Station Brace takes the old upgrades.
        if (state.getBlock() instanceof com.jams.relicforge.block.WorkshopStationBlock || state.getBlock() instanceof com.jams.relicforge.block.RelicForgeBlock) return false;
        StationTier tier = state.getValue(StationTier.PROPERTY);
        ServerLevel level = player.serverLevel();
        if (diamond && tier != StationTier.CRUDE || netherite && tier != StationTier.TEMPERED) {
            tell(player, Component.translatable(diamond ? "message.relicforge.workshop.upgrade.diamond_tier"
                    : "message.relicforge.workshop.upgrade.netherite_tier"), ChatFormatting.YELLOW);
            return true;
        }
        Predicate<ItemStack> shard = diamond ? s -> RelicShardItem.rarity(s).isPresent()
                : s -> RelicShardItem.rarity(s).filter(r -> r.atLeast(Rarity.RARE)).isPresent();
        int need = diamond ? 2 : RESONANT_SHARDS;
        // Short: the Sub-space Pocket's picker opens, or a remembered upgrade picks for itself (P10 B).
        var cover = com.jams.relicforge.pocket.PocketSpend.cover(player, diamond ? com.jams.relicforge.pocket.PocketSpend.UPGRADE_TEMPERED
                : com.jams.relicforge.pocket.PocketSpend.UPGRADE_RESONANT, need);
        if (cover == com.jams.relicforge.pocket.PocketSpend.Cover.ASKED) return true;
        if (!player.isCreative() && count(player.getInventory(), shard) < need) {
            refuse(player, Component.translatable(diamond ? "message.relicforge.workshop.upgrade.need_shards"
                    : "message.relicforge.workshop.upgrade.need_fabled"));
            return true;
        }
        if (netherite && !player.isCreative() && count(player.getInventory(), CORE) < RESONANT_CORES) {
            refuse(player, Component.translatable("message.relicforge.workshop.upgrade.need_core"));
            return true;
        }
        if (!player.isCreative()) {
            held.shrink(1);
            takeLowestShards(player.getInventory(), shard, need);
            if (netherite) take(player.getInventory(), CORE, RESONANT_CORES);
        }
        StationTier next = diamond ? StationTier.TEMPERED : StationTier.RESONANT;
        level.setBlock(pos, state.setValue(StationTier.PROPERTY, next), 3);
        if (next == StationTier.RESONANT) resonated(player, state);
        Vec3 c = Vec3.atCenterOf(pos);
        level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1f, 1f);
        level.playSound(null, pos, diamond ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1f, 1f);
        StationFx.play(level, StationMove.FINISH, diamond ? 0x8FE8F0 : 0xB070FF, c.add(0, 0.4, 0), c, 3);
        tell(player, Component.translatable("message.relicforge.workshop.upgraded", Component.translatable("workshop.relicforge.tier." + next.tier.id())),
                ChatFormatting.AQUA);
        return true;
    }

    /** Make Resonant (workshop/resonant_all): the forge stations this player has made Resonant, kept over death. */
    private static void resonated(ServerPlayer player, BlockState state) {
        net.minecraft.resources.ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!key.getNamespace().equals(com.jams.relicforge.RelicForge.MODID)) return;
        boolean forge = false;
        for (Station s : Station.values()) forge |= s.id().equals(key.getPath());
        if (!forge) return;
        net.minecraft.nbt.CompoundTag root = player.getPersistentData();
        if (!root.contains(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)) root.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, new net.minecraft.nbt.CompoundTag());
        net.minecraft.nbt.CompoundTag kept = root.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        net.minecraft.nbt.CompoundTag done = kept.getCompound("relicforge_resonant_stations");
        done.putBoolean(key.getPath(), true);
        kept.put("relicforge_resonant_stations", done);
        for (Station s : Station.values()) if (!done.getBoolean(s.id())) return;
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/resonant_all");
    }

    // --- repairs ------------------------------------------------------------------------------

    /** Of each repair, the share of the item's durability one unit of its material restores, by the anvil's tier. */
    public static double repairShare(WorkshopTier tier) {
        return switch (tier) {
            case CRUDE -> 0.25;
            case TEMPERED -> 0.34;
            case RESONANT -> 0.5;
        };
    }

    /**
     * A damaged tool, weapon or piece of armour (any, vanilla or artifact) used on the Forge Anvil is
     * hammered back into shape with one unit of whatever an anvil would repair it with, taken from
     * the inventory. Unlike the vanilla anvil it costs no levels and doesn't add to the "prior work"
     * penalty (nor lower it, which would let enchantments stack forever). True if the held item was
     * damaged, whether or not it worked.
     */
    public static boolean tryRepair(ServerPlayer player, BlockPos pos, BlockState state) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.isDamageableItem() || !held.isDamaged() || !held.getItem().isRepairable(held)) return false;
        // Mid-forging (a workpiece in the other hand) the anvil shapes, it doesn't repair.
        if (WorkpieceNbt.is(player.getOffhandItem())) return false;
        Inventory inv = player.getInventory();
        int slot = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (i != inv.selected && !s.isEmpty() && held.getItem().isValidRepairItem(held, s)) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            tell(player, Component.translatable("message.relicforge.workshop.repair.no_material"), ChatFormatting.YELLOW);
            return true;
        }
        ItemStack material = inv.getItem(slot);
        Component name = material.getHoverName();
        WorkshopTier tier = state.hasProperty(StationTier.PROPERTY) ? state.getValue(StationTier.PROPERTY).tier : WorkshopTier.CRUDE;
        int restore = Math.max(1, (int) Math.ceil(held.getMaxDamage() * repairShare(tier)));
        int before = held.getDamageValue();
        held.setDamageValue(Math.max(0, before - restore));
        if (!player.isCreative()) material.shrink(1);
        inv.setChanged();
        ServerLevel level = player.serverLevel();
        Vec3 c = Vec3.atCenterOf(pos).add(0, 0.6, 0);
        level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("strike"), SoundSource.BLOCKS, 0.7f, 1.2f);
        level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.8f, 1.0f);
        StationFx.play(level, StationMove.STRIKE_GOOD, StationFx.colour(null), c);
        int pct = (int) Math.round(100.0 * (held.getMaxDamage() - held.getDamageValue()) / held.getMaxDamage());
        tell(player, Component.translatable("message.relicforge.workshop.repaired", name, pct + "%"), ChatFormatting.GREEN);
        return true;
    }

    // --- stations -----------------------------------------------------------------------------

    public static void useStation(ServerPlayer player, BlockPos pos, BlockState state, Station station) {
        // rf754: the first use of a cast-forge station writes its page into the Smith's Guide (no-op for the others).
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/station/" + station.id());
        if (tryUpgrade(player, pos, state)) return;
        if (station == Station.FORGE_ANVIL && tryRepair(player, pos, state)) return;
        // A brew carried to the altar plays its rings there too (alchemy, rf113).
        if (station == Station.RESONANCE_ALTAR && com.jams.relicforge.alchemy.LabService.useAltar(player, pos, state)) return;
        // Workshop guidance T4: a finished cast piece brought back opens into its workpiece for the second loop.
        if (SecondLoop.reopen(player, pos, station)) {
            useStation(player, pos, state, station);
            return;
        }
        InteractionHand hand = WorkpieceNbt.is(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : WorkpieceNbt.is(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        // Forging rework step 4: a gem cut at the Jeweller's Bench, an ingot drawn at the Wire Bench (no workpiece).
        if (hand == null && BenchCraft.use(player, pos, station)) return;
        // Assemblies: runes cut into components, Enchant Seats cut and filled, at the Inlay Bench.
        if (hand == null && station == Station.INLAY_BENCH && ComponentRunes.use(player, pos)) return;
        // rf750: a sacrifice laid on the Soul Font, or taken back.
        if (station == Station.SOUL_FONT && hand == null && SoulFont.tend(player, pos)) return;
        // rf753: the fitting stations and the Fitter's Bench.
        if (FittingService.use(player, pos, station)) return;
        WorkshopTier tier = Workshop.tierAt(player.level(), pos);
        if (hand == null) {
            if (!practice(player, pos, station, tier)) info(player, pos, station, tier);
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        WorkState w = WorkpieceNbt.read(stack);
        Stage next = w.next();
        long now = player.level().getGameTime();
        double heat = WorkpieceNbt.heat(stack, now);
        // T4: a cast piece made before the short route, already past its quench and finish, is finished where it stands.
        if (w.cast() && next == null && w.open == null) {
            finish(player, hand, stack, w, pos);
            return;
        }
        // rf486: a stage left open (the game closed without a result, the player logged off) is settled first.
        if (w.open != null) {
            PENDING.remove(player.getUUID());
            abandon(player, hand, stack, w, pos, heat, tier.window);
            return;
        }

        // The furnace also reheats a work that's past its heat stage.
        // Heat rework (Jams 2026-12-17): only the forging needs heat. A cast leaves its mold cold, and the Forge Anvil heats it
        // at any level, for its hammering or for the quench that ends it; a Brazier in its room heats without coal.
        boolean anvilFire = station == Station.FORGE_ANVIL && w.cast() && (next == Stage.SHAPE || next == Stage.QUENCH)
                && heat < WorkpieceNbt.WORKABLE;
        if (station == Station.BELLOWS_FURNACE && (w.done(Stage.HEAT) || w.done(Stage.CAST)) || anvilFire) {
            if (heat >= 0.6) {
                tell(player, Component.translatable("message.relicforge.workshop.still_hot"), ChatFormatting.YELLOW);
                return;
            }
            boolean brazier = anvilFire && Stations.rig(player.level(), pos).count("brazier") > 0;
            if (!brazier && !fuel(player)) return;
            // A cast's first heat is the forging's own, not a reheat: it costs no purity.
            if (WorkpieceNbt.everHeated(stack)) w.reheat();
            WorkpieceNbt.write(stack, w);
            WorkpieceNbt.heatNow(stack, now);
            ServerLevel level = player.serverLevel();
            Vec3 c = Vec3.atCenterOf(pos);
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("flare"), SoundSource.BLOCKS, 0.6f, 0.7f);
            StationFx.play(level, StationMove.PUMP, StationFx.colour(w.rarity), c.add(0, 0.3, 0));
            // At the anvil the hammering opens straight from the fire.
            if (anvilFire && next == Stage.SHAPE) {
                open(player, pos, hand, stack, w, next, tier, 1.0, false);
                return;
            }
            tell(player, Component.translatable("message.relicforge.workshop.reheated"), ChatFormatting.GOLD);
            return;
        }
        if (!station.runs(w, next)) {
            // Workshop guidance T2: a thunk, no words; the station the work wants answers on the smith's own client.
            com.jams.relicforge.juice.Juice.refused(player, -1, com.jams.relicforge.core.juice.JuiceRules.Refusal.OTHER);
            return;
        }
        // Relic forging rework (R7 A): lumen that set before it reached the trough is air-set, not refused.
        if ((w.relicCast() || w.sundryCast()) && next == Stage.QUENCH && heat < WorkpieceNbt.WORKABLE) {
            airSet(player, hand, stack, w, pos, heat, tier.window);
            return;
        }
        if (next.needsHeat() && heat < WorkpieceNbt.WORKABLE) {
            com.jams.relicforge.juice.Juice.refused(player, -1, com.jams.relicforge.core.juice.JuiceRules.Refusal.OTHER); // T2: the anvil answers
            return;
        }
        boolean blaze = false;
        if (next == Stage.HEAT) {
            blaze = blaze(player);
            if (!blaze && !fuel(player)) return;
        }
        open(player, pos, hand, stack, w, next, tier, heat, blaze);
    }

    /** Relic forging rework (R7 A): a relic cast's lumen that set in the air, settled as an air-cooled quench. */
    private static void airSet(ServerPlayer player, InteractionHand hand, ItemStack stack, WorkState w, BlockPos at, double heat, double window) {
        ServerLevel level = player.serverLevel();
        level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.BLOCKS, 0.8f, 0.6f);
        level.playSound(null, at, SoundEvents.GLASS_HIT, SoundSource.BLOCKS, 0.6f, 0.7f);
        StageResultPacket set = new StageResultPacket(at, Stage.QUENCH, hand == InteractionHand.OFF_HAND, false, false, 0, 0, "",
                List.of(), List.of(), Medium.WATER.ordinal(), List.of(), List.of());
        QuenchGame quench = QuenchGame.replay(Medium.WATER, heat, window, List.of(), w.twist(Stage.QUENCH), w.seed);
        record(player, hand, stack, w, set, 0, quench, heat, window);
    }

    /** Blaze powder, when the smith carries some, burns hotter and steadier than coal: it's used first. */
    private static boolean blaze(ServerPlayer player) {
        return take(player.getInventory(), s -> s.is(Items.BLAZE_POWDER), 1);
    }

    private static boolean fuel(ServerPlayer player) {
        if (player.isCreative()) return true;
        if (take(player.getInventory(), s -> s.is(ItemTags.COALS), 1)) return true;
        tell(player, Component.translatable("message.relicforge.workshop.no_fuel"), ChatFormatting.YELLOW);
        return false;
    }

    /** How much a flux widens a stage's window, and blaze powder the furnace's. */
    public static final double FLUX = 1.3, BLAZE = 1.25;

    private static void open(ServerPlayer player, BlockPos pos, InteractionHand hand, ItemStack stack, WorkState w, Stage stage,
                             WorkshopTier tier, double heat, boolean blaze) {
        Watchers.worked(player, pos, Station.next(w, stage).id()); // workshop guidance T6: onlookers learn the station
        // The window: the tier's (rf516: a Fabled or Mythic relic's own), widened by a flux (spent now), blaze powder at
        // the furnace, and mastery.
        double window = w.harder() ? tier.window(w.rarity) : tier.window;
        // rf750: a cast work plays at its station's own level, and a binding at the font's soul's.
        int lvl = Math.max(1, Stations.level(player.level(), pos));
        // Expandable stations: what this station is built as (cast works and relic casts only; older works keep the old rules).
        Rig rig = w.cast() || w.relicCast() ? Stations.rig(player.level(), pos) : Rig.NONE;
        SoulFont.Soul soul = null, second = null;
        Rarity ceiling = null;
        if (w.relicCast()) {
            // Relic forging rework: a relic cast plays at its station's level, but Fabled at level 1's window and Mythic
            // narrower still on any station (rf516).
            window = w.rarity == Rarity.MYTHIC ? WorkshopTier.MYTHIC_WINDOW : w.rarity == Rarity.FABLED ? StationLevel.window(1) : StationLevel.window(lvl);
        }
        if (w.cast()) {
            window = StationLevel.window(lvl);
            if (stage == Stage.SOUL) {
                ItemStack laid = SoulFont.laid(player.serverLevel(), pos);
                soul = SoulFont.read(laid);
                ArtifactKind kind = ArtifactKind.byId(w.lean);
                ceiling = soul == null ? null : SoulRules.ceiling(kind, soul.kind(), soul.rank(), soul.wild());
                if (soul != null && ceiling == null) {
                    refuse(player, Component.translatable("workshop.relicforge.soul.unlike"));
                    return;
                }
                // rf758: a full 5x5 rim's second sacrifice: it must be similar too, and the higher ceiling counts.
                second = SoulFont.read(SoulFont.laid(player.serverLevel(), pos, 1));
                Rarity secondCeiling = second == null ? null : SoulRules.ceiling(kind, second.kind(), second.rank(), second.wild());
                if (second != null && secondCeiling == null) {
                    refuse(player, Component.translatable("workshop.relicforge.soul.unlike"));
                    return;
                }
                ceiling = SoulRules.higher(ceiling, secondCeiling);
                window = SoulRules.window(lvl, ceiling);
                // Expandable stations: each candle and soul lantern round the font's rim steadies the binding.
                window *= StationBody.steadied(rig.count("candles") + rig.count("soul_lantern"));
            }
        }
        List<Component> aids = new ArrayList<>();
        if (com.jams.relicforge.pocket.PocketSpend.coverQuietly(player, com.jams.relicforge.pocket.PocketSpend.FLUX, 1)
                && take(player.getInventory(), s -> s.is(ModItems.FORGE_FLUX.get()), 1)) {
            window *= FLUX;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.flux"));
        }
        if (blaze) {
            window *= BLAZE;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.blaze"));
        }
        int mastery = WorkshopEvents.mastery(player);
        if (mastery > 0) {
            window *= 1 + mastery / 100.0;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.mastery", mastery));
        }
        List<String> options = new ArrayList<>();
        List<List<StageOpenPacket.Choice>> choices = new ArrayList<>();
        List<String> glyphs = new ArrayList<>();
        List<String> elements = w.elements;
        int extra = 0;
        // A trough still warm from the last quench carries its warmth into this one (a bigger bath keeps cooler).
        if (stage == Stage.QUENCH && !rig.station().isEmpty()) rig = rig.with(QuenchGame.Trough.WARMTH, Troughs.warmth(player.serverLevel(), pos, rig));
        // Co-op: a partner crouched at the trough or the mill stands in for its hoist or treadle.
        if (!rig.station().isEmpty() && (stage == Stage.QUENCH ? !rig.has("hoist")
                : stage == Stage.FINISH && w.finish() == com.jams.relicforge.core.workshop.Finish.EDGE && !rig.has("treadle"))) {
            ServerPlayer helper = Coop.partner(player, pos);
            if (helper != null) {
                rig = rig.with(Rig.PARTNER, 1);
                aids.add(Component.translatable(stage == Stage.QUENCH ? "screen.relicforge.workshop.aid.hoist" : "screen.relicforge.workshop.aid.treadle",
                        helper.getDisplayName()));
            }
        }
        switch (stage) {
            case HEAT -> options.addAll(meltOrder(w)); // rf490: an alloy's materials, in the order they melt
            case RESONANCE -> {
                // Relic forging rework (R6 A): the Attunement Circle's standing stones, one steadying each ring.
                if (w.relicCast()) {
                    options.add("@stones");
                    options.add(String.valueOf(Stations.stones(player.level(), pos)));
                }
            }
            case SHAPE -> {
                if (w.cast()) {
                    // rf750: the cast on the anvil: its kind, the pour's integrity (its lumps) and the swings this anvil gives.
                    extra = StationLevel.swings(lvl);
                    // rf754 (Q16 A): a second smith crouched at the anvil strikes while this one holds: two more swings.
                    ServerPlayer striker = Coop.partner(player, pos);
                    if (striker != null) {
                        extra += Coop.STRIKER_SWINGS;
                        aids.add(Component.translatable("screen.relicforge.workshop.aid.striker", striker.getDisplayName()));
                    }
                    options.add("@shape");
                    options.add(w.lean);
                    options.add(String.valueOf(w.integrity));
                    options.add(String.valueOf(extra));
                    if (striker != null) rig = rig.with(com.jams.relicforge.core.workshop.ShapeGame.Anvil.STRIKER, 1);
                } else {
                    options.addAll(patterns(player, stack, w));
                }
            }
            case SOUL -> {
                // rf750: the binding's rings, and at a high enough font, the sacrifice's affixes the piece may echo.
                elements = SoulFont.rings(w.elements, soul, second, w.seed);
                options.add("@soul");
                options.add(ceiling == null ? "" : ceiling.id());
                List<StageOpenPacket.Choice> echoes = new ArrayList<>();
                if (soul != null && lvl >= StationLevel.ECHO_LEVEL) {
                    for (int i = 0; i < soul.affixes().size(); i++) echoes.add(new StageOpenPacket.Choice(String.valueOf(i), affixLabel(soul.affixes().get(i))));
                }
                // rf758: the second sacrifice's affixes ("b" ids); one echo is picked from either.
                if (second != null && lvl >= StationLevel.ECHO_LEVEL) {
                    for (int i = 0; i < second.affixes().size(); i++) echoes.add(new StageOpenPacket.Choice("b" + i, affixLabel(second.affixes().get(i))));
                }
                choices.add(echoes);
            }
            case INSCRIBE -> {
                choices.addAll(candidates(player, stack, w));
                // Expandable stations (E8): at the Inlay Bench, a rune book shows the first memory rune guided.
                List<RuneScript.Glyph> script = new ArrayList<>(script(player, w, choices.size()));
                int book = RuneScript.book(script, RuneScript.Desk.of(rig));
                for (RuneScript.Glyph g : script) glyphs.add(g.encode());
                if (book >= 0) options.add("@book:" + book);
            }
            case QUENCH -> {
                options.add(Medium.WATER.id());
                options.add(Medium.OIL.id());
                if (player.isCreative() || com.jams.relicforge.pocket.PocketSpend.couldCover(player, com.jams.relicforge.pocket.PocketSpend.ESSENCE, 1)) {
                    options.add(Medium.ESSENCE.id());
                }
            }
            case FACET -> {
                // Relic forging rework step 2: the bench's level (the loupe, the recut) and the relic's faces, each
                // glinting with one minor part (its label, whether it can be recut, its axis).
                extra = lvl;
                options.add("@facet");
                options.add(String.valueOf(lvl));
                choices.add(faceChoices(facets(player.serverLevel(), stack, w)));
            }
            case FINISH -> {
                // rf750 step 2: the finishing pass: its kind, the station's level (the mill's spin) and the anvil's form (the dents).
                extra = lvl;
                if (w.finish() == com.jams.relicforge.core.workshop.Finish.ARMOR)
                    rig = PlanishGame.Stand.note(rig, ArtifactKind.byId(w.lean));
                options.add("@finish");
                options.add(w.finish().id());
                options.add(String.valueOf(lvl));
                options.add(String.valueOf(w.score(Stage.SHAPE)));
            }
            default -> {
            }
        }
        PENDING.put(player.getUUID(), new Pending(pos.immutable(), stage, hand, player.level().getGameTime(), window, heat, extra, rig));
        // Marked on the work itself, so leaving the game counts even if the leave never reaches the server (rf486).
        w.open = stage;
        WorkpieceNbt.write(stack, w);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(pos, stage, hand == InteractionHand.OFF_HAND,
                window, w.seed, Volatility.of(elements), elements, options, choices, heat, w.kind.ordinal(), w.rarity.ordinal(), aids,
                glyphs, false, (stage == Stage.SOUL && w.cast() ? com.jams.relicforge.core.workshop.Twist.font(w.seed, ceiling) : w.twist(stage)).id(), rig.station().isEmpty() ? "" : rig.encode()));
    }

    /** The Inscription Table's script for a work with {@code slots} slots, as this smith sees it (rf191). */
    static List<RuneScript.Glyph> script(ServerPlayer player, WorkState w, int slots) {
        return RuneScript.plan(w.seed, w.rarity, w.elements.size(), w.kind == JobKind.FUSION, slots, RelicContent.runes().all(),
                WorkshopEvents.knownRunes(player));
    }

    // --- practice (rf191) ---------------------------------------------------------------------

    /**
     * A practice run: sneaking with an empty hand at a station plays its game on a made-up work, at the station's
     * window and the highest rank its tier makes. Nothing is spent, made or recorded (but the results card still
     * keeps the smith's personal best).
     */
    public static boolean practice(ServerPlayer player, BlockPos pos, Station station, WorkshopTier tier) {
        if (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || station.stage == null || station == Station.SOUL_FONT
                || station.stage == Stage.FIT) return false;
        SeededRandom r = new SeededRandom(Seeds.combine(player.level().getGameTime(), player.getUUID().getLeastSignificantBits()));
        long seed = r.nextLong();
        Rarity rarity = tier.maxRarity;
        List<String> elements = new ArrayList<>();
        List<String> pool = new ArrayList<>(com.jams.relicforge.core.element.ElementBook.all());
        int n = station.stage == Stage.RESONANCE ? 2 + r.nextInt(2) : 1 + r.nextInt(2);
        for (int i = 0; i < n && !pool.isEmpty(); i++) elements.add(pool.remove(r.nextInt(pool.size())));
        List<String> options = new ArrayList<>();
        List<List<StageOpenPacket.Choice>> choices = new ArrayList<>();
        List<String> glyphs = new ArrayList<>();
        switch (station.stage) {
            case QUENCH -> {
                options.add(Medium.WATER.id());
                options.add(Medium.OIL.id());
            }
            case FACET -> {
                // Relic forging rework step 2: a practice crystal of three plain faces.
                options.add("@facet");
                options.add(String.valueOf(Math.max(1, Stations.level(player.level(), pos))));
                choices.add(List.of());
            }
            case FINISH -> {
                // rf750 step 2: a practice pass at this station's level, on a fair shaping.
                options.add("@finish");
                options.add(station.finish().id());
                options.add(String.valueOf(Math.max(1, Stations.level(player.level(), pos))));
                options.add("0.7");
            }
            case INSCRIBE -> {
                ArtifactGenerator gen = RelicContent.artifactGenerator();
                ArtifactGenome planned = gen.generate(seed, ArtifactGenerator.Request.of(rarity, ArtifactGenerator.Source.FORGE)
                        .quality(Quality.FINE)).orElse(null);
                if (planned != null) {
                    for (int i = 0; i < Math.min(3, planned.affixes().size()); i++) {
                        List<StageOpenPacket.Choice> slot = new ArrayList<>();
                        for (ArtifactGenome.Affix a : gen.choices(planned, i, 3)) slot.add(affixChoice(a));
                        choices.add(slot);
                    }
                }
                if (choices.isEmpty()) choices.add(List.of());
                WorkState w = new WorkState();
                w.seed = seed;
                w.rarity = rarity;
                w.elements = elements;
                for (RuneScript.Glyph g : script(player, w, choices.size())) glyphs.add(g.encode());
            }
            default -> {
            }
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(pos, station.stage, false, tier.window, seed,
                Volatility.of(elements), elements, options, choices, 1.0, JobKind.ARTIFACT.ordinal(), rarity.ordinal(),
                List.of(Component.translatable("screen.relicforge.workshop.practice")), glyphs, true,
                com.jams.relicforge.core.workshop.Twist.practice(seed, rarity, station.stage).id()));
        return true;
    }

    /** rf490: an alloy's materials in the order they melt at the furnace (empty for one material). */
    static List<String> meltOrder(WorkState w) {
        if (!w.alloy()) return List.of();
        List<com.jams.relicforge.core.artifact.ArtifactMaterial> mats = new ArrayList<>();
        for (String id : w.clutch.keySet()) RelicContent.artifacts().material(id).ifPresent(mats::add);
        List<String> out = new ArrayList<>();
        for (var m : com.jams.relicforge.core.artifact.Alloying.meltOrder(mats)) out.add(m.id());
        return out;
    }

    /**
     * rf490: how each of an alloy's materials melted, from the furnace's report (its per-phase purities ride in the
     * strengths, in melt order), each held to the stage's (plausible) score: no material melts cleaner than the run as a
     * whole could have. A report without them (a botched or abandoned run) melts each as the score says.
     */
    private static void melts(WorkState w, StageResultPacket msg, double score) {
        List<String> order = meltOrder(w);
        w.melts.clear();
        double reported = 0;
        for (double d : msg.strengths()) reported += clamp(d);
        reported = msg.strengths().isEmpty() ? 0 : reported / msg.strengths().size();
        double scale = reported <= 0 ? 0 : Math.min(1, score / reported);
        for (int i = 0; i < order.size(); i++) {
            double m = msg.strengths().size() == order.size() ? clamp(msg.strengths().get(i)) * scale : score;
            w.melts.put(order.get(i), Math.round(m * 1000) / 1000.0);
        }
    }

    /**
     * The anvil's patterns: artifact kinds the material and rank allow, or the delivery families the inputs bring. An
     * artifact's kinds are followed by a {@code "<kind>/<base>"} option for each blueprint the smith carries that could
     * lead one of them, and for the base the work already took from a blueprint (an anvil run again needs no second).
     */
    static List<String> patterns(ServerPlayer player, ItemStack stack, WorkState w) {
        if (w.kind == JobKind.ARTIFACT) {
            List<String> out = new ArrayList<>();
            var material = RelicContent.artifacts().material(WorkpieceNbt.material(stack)).orElse(null);
            if (material == null) return out;
            out.addAll(HearthPlan.patterns(RelicContent.artifacts(), material, w.rarity, w.alloy())); // rf490: no utility kinds for an alloy
            Set<String> drawn = new java.util.LinkedHashSet<>();
            if (!w.base.isEmpty()) drawn.add(w.base);
            drawn.addAll(com.jams.relicforge.item.BlueprintItem.carried(player));
            for (String id : drawn) {
                RelicContent.artifacts().base(id).filter(b -> out.contains(b.kind().id()) && Blueprints.fits(b, b.kind(), w.rarity))
                        .ifPresent(b -> out.add(Blueprints.option(b.kind(), b.id())));
            }
            return out;
        }
        if (w.kind == JobKind.FUSION) return HearthPlan.of(WorkpieceNbt.inputs(stack), 0).patterns();
        if (w.kind == JobKind.MODULE) return com.jams.relicforge.core.exo.ExoModule.ids();
        return List.of();
    }

    /** The inscription table's runes and what each can offer (computed the same way when the pick comes back). */
    static List<List<StageOpenPacket.Choice>> candidates(ServerPlayer player, ItemStack stack, WorkState w) {
        List<List<StageOpenPacket.Choice>> out = new ArrayList<>();
        if (w.kind == JobKind.MODULE || w.kind == JobKind.SUNDRY) return out; // a module's or a sundry's runes only give it strength
        if (w.kind == JobKind.ARTIFACT) {
            ArtifactGenome planned = planned(stack, w);
            if (planned == null) return out;
            ArtifactGenerator gen = RelicContent.artifactGenerator();
            for (int i = 0; i < Math.min(3, planned.affixes().size()); i++) {
                List<StageOpenPacket.Choice> slot = new ArrayList<>();
                for (ArtifactGenome.Affix a : gen.choices(planned, i, 3)) slot.add(affixChoice(a));
                out.add(slot);
            }
            return out;
        }
        List<StageOpenPacket.Choice> variants = new ArrayList<>();
        for (int v = 0; v < 3; v++) {
            RelicGenome g = relic(player.serverLevel(), stack, w, w.rarity, v);
            if (g == null) break;
            variants.add(new StageOpenPacket.Choice(String.valueOf(v), relicLabel(g)));
        }
        out.add(variants);
        out.add(List.of());
        return out;
    }

    /** The artifact as the inscription table sees it: at the work's rank, Fine, with the anvil's pattern. */
    @Nullable
    private static ArtifactGenome planned(ItemStack stack, WorkState w) {
        ArtifactGenerator.Request req = ArtifactGenerator.Request.of(w.rarity, ArtifactGenerator.Source.FORGE)
                .material(WorkpieceNbt.material(stack)).quality(Quality.FINE);
        return artifact(w.seed, req, w).orElse(null);
    }

    /** The artifact {@code req} rolls with the anvil's pattern and blueprint, falling back to what still fits. */
    private static Optional<ArtifactGenome> artifact(long seed, ArtifactGenerator.Request req, WorkState w) {
        ArtifactGenerator gen = RelicContent.artifactGenerator();
        ArtifactKind kind = ArtifactKind.byId(w.lean);
        Optional<ArtifactGenome> g = Optional.empty();
        if (kind != null && !w.base.isEmpty()) g = gen.generate(seed, req.kind(kind).base(w.base));
        if (g.isEmpty() && kind != null) g = gen.generate(seed, req.kind(kind));
        if (g.isEmpty()) g = gen.generate(seed, req);
        return g;
    }

    /** The relic this work makes at {@code rarity}, as variant {@code v} (0 is the plain one). */
    @Nullable
    private static RelicGenome relic(ServerLevel level, ItemStack stack, WorkState w, Rarity rarity, int v) {
        RelicGenome g = rolled(level, stack, w, rarity, v);
        // Relic forging rework step 2 (R9 A): a part recut at the Jeweller's Bench is swapped on every roll of it.
        if (g != null && w.relicCast() && !w.recut.isEmpty()) g = Recut.apply(g, RelicContent.pool(), w.recut, w.seed);
        return g;
    }

    @Nullable
    private static RelicGenome rolled(ServerLevel level, ItemStack stack, WorkState w, Rarity rarity, int v) {
        List<ItemStack> inputs = WorkpieceNbt.inputs(stack);
        try {
            if (w.kind == JobKind.FUSION) {
                List<RelicGenome> relics = new ArrayList<>();
                for (ItemStack s : inputs) RelicNbt.fromStack(s).ifPresent(relics::add);
                long salt = RelicContent.worldSalt(level.getServer());
                if (v != 0) salt = Seeds.combine(salt, v);
                // Relic forging rework: the keystone's parts weigh double, a kindred fusion keeps what its relics share.
                return RelicContent.fusion().fuse(relics, salt, w.relicCast() ? new Fusion.Options(rarity, w.lean, w.keystone, w.kindred)
                        : new Fusion.Options(rarity, w.lean));
            }
            List<RelicGenerator.Shard> shards = new ArrayList<>();
            for (ItemStack s : inputs) {
                Optional<Rarity> r = RelicShardItem.rarity(s);
                if (r.isEmpty()) continue;
                Set<String> affinity = RelicShardItem.affinity(s);
                for (int k = 0; k < s.getCount(); k++) shards.add(new RelicGenerator.Shard(Seeds.combine(w.seed, shards.size()), r.get(), affinity));
            }
            return RelicContent.generator().fromShards(shards, rarity, v, w.relicCast() ? w.lean : "");
        } catch (RuntimeException e) {
            com.jams.relicforge.RelicForge.LOGGER.warn("Workshop couldn't form a relic from its inputs", e);
            return null;
        }
    }

    /** An affix as a candidate at the table, with its weave aspect. */
    private static StageOpenPacket.Choice affixChoice(ArtifactGenome.Affix a) {
        return new StageOpenPacket.Choice(a.id(), affixLabel(a), aspect(a.id()) == null ? "" : aspect(a.id()).id());
    }

    @Nullable
    private static Weave.Aspect aspect(String affixId) {
        return RelicContent.artifacts().affixes().stream().filter(x -> x.id().equals(affixId)).findFirst().map(Weave::of).orElse(null);
    }

    private static Component affixLabel(ArtifactGenome.Affix a) {
        ArtifactAffix affix = RelicContent.artifacts().affixes().stream().filter(x -> x.id().equals(a.id())).findFirst().orElse(null);
        if (affix == null) return Component.literal(RelicItem.pretty(a.id()));
        String word = !affix.prefix().isEmpty() ? affix.prefix() : !affix.suffix().isEmpty() ? affix.suffix() : RelicItem.pretty(affix.id());
        MutableComponent out = Component.literal(ArtifactNames.fill(word, a.element())).withStyle(ChatFormatting.GOLD);
        if (!affix.stats().isEmpty()) {
            for (StatLine l : affix.stats()) {
                String stat = l.resolve(a.element());
                String range = l.min() == l.max() ? StatFormat.amount(stat, l.min())
                        : StatFormat.amount(stat, l.min()) + ".." + StatFormat.amount(stat, l.max()).replace("+", "");
                out.append(Component.literal("  " + range + " ").withStyle(ChatFormatting.AQUA)).append(ArtifactTooltip.statName(stat));
            }
        } else {
            out.append(Component.literal("  ")).append(Component.translatable("workshop.relicforge.affix." + affix.kind().id())
                    .withStyle(affix.kind() == ArtifactAffix.Kind.GEAR ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.YELLOW));
        }
        return out;
    }

    private static Component relicLabel(RelicGenome g) {
        MutableComponent out = Component.literal(g.name()).withStyle(RelicItem.color(g.rarity()));
        if (g.hasDelivery()) out.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY)).append(RelicItem.entry(AxisType.DELIVERY, g.delivery()).withStyle(ChatFormatting.GRAY));
        for (String p : g.payloads()) out.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY)).append(RelicItem.entry(AxisType.PAYLOAD, p).withStyle(ChatFormatting.GRAY));
        if (!g.boon().isEmpty()) out.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY)).append(Component.literal(RelicItem.pretty(g.boon())).withStyle(ChatFormatting.GRAY));
        for (String e : g.elements()) out.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY)).append(RelicItem.entry(AxisType.ELEMENT, e).withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }

    // --- results ------------------------------------------------------------------------------

    public static void result(ServerPlayer player, StageResultPacket msg) {
        if (msg.stage() == Stage.CAST) {
            CastingService.result(player, msg);
            return;
        }
        if (msg.stage() == Stage.FIT) {
            FittingService.result(player, msg);
            return;
        }
        if (BenchCraft.result(player, msg)) return;
        if (ComponentRunes.result(player, msg)) return;
        if (com.jams.relicforge.alchemy.LabService.altarResult(player, msg)) return;
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || p.stage != msg.stage()) return;
        InteractionHand hand = msg.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (hand != p.hand) return;
        if (player.distanceToSqr(Vec3.atCenterOf(msg.pos())) > REACH_SQR) return;
        if (!(player.level().getBlockState(msg.pos()).getBlock() instanceof com.jams.relicforge.block.WorkshopStationBlock b) || b.station().stage != msg.stage()) return;
        if (msg.stage() == Stage.FINISH && b.station().finish() != WorkpieceNbt.read(player.getItemInHand(hand)).finish()) return;
        ItemStack stack = player.getItemInHand(hand);
        if (!WorkpieceNbt.is(stack)) return;
        WorkState w = WorkpieceNbt.read(stack);
        if (w.next() != msg.stage()) return;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        // Each stage has an honest least time: a full furnace run is fifteen seconds, a quench however long
        // its replayed dips took, and the anvil, altar and table their own floors (rf310). A result back in
        // under a quarter of that can't be one (a quarter, so a server running slow doesn't throw away an
        // honest result); one back sooner than the whole least has its score capped by plausible().
        QuenchGame.Trough trough = QuenchGame.Trough.of(p.rig);
        QuenchGame quench = msg.stage() == Stage.QUENCH && !msg.skip()
                ? QuenchGame.replay(Medium.byIndex(msg.medium()), p.heat, p.window, msg.dips(), w.twist(Stage.QUENCH), w.seed, trough) : null;
        int honest = switch (msg.stage()) {
            case HEAT -> HeatGame.duration(Math.max(1, w.clutch.size()));
            case SHAPE -> ANVIL_LEAST;
            case RESONANCE -> ALTAR_LEAST;
            case INSCRIBE -> RUNE_LEAST * msg.runes().size();
            case QUENCH -> quench != null ? quench.ticks() : 0;
            case CAST -> 0;
            case SOUL -> ALTAR_LEAST;
            case FINISH -> FINISH_LEAST;
            case FIT -> 0; // the fitting stations' own (FittingService)
            case FACET -> FACET_LEAST;
            case DRAW -> 0;
        };
        long took = now - p.openedAt;
        PENDING.remove(player.getUUID());
        if (!msg.skip() && !msg.disaster() && took < honest / 4) {
            // rf486: not a free second try either; it counts as leaving the game.
            tell(player, Component.translatable("message.relicforge.workshop.rejected"), ChatFormatting.YELLOW);
            abandon(player, hand, stack, w, msg.pos(), p.heat, p.window);
            return;
        }
        w.open = null;
        // rf531: a collapse or a poor seal (played, not walked away from) writes the element ring into the Smith's Guide.
        if (msg.stage() == Stage.RESONANCE && !msg.skip() && (msg.disaster() || clamp(msg.score()) < Grading.PLAIN))
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/out_of_tune");
        // New Leaf: Smith-Born (and the Steady Hand Echo) lift every played stage toward perfect.
        double played = plausible(clamp(msg.score()), took, honest);
        if (!msg.skip() && !msg.disaster()) played = com.jams.relicforge.leaf.LeafEchoes.forging(player, played);
        record(player, hand, stack, w, msg, played, quench, p.heat, p.window, p.extra, p.rig);
        if (msg.stage() == Stage.QUENCH && quench != null && !p.rig.station().isEmpty()) Troughs.quenched(level, p.pos, p.rig, p.heat);
    }

    /**
     * Writes a stage's result on the work (or finishes or shatters it). {@code quench} is the server's replay of the
     * quench (null for other stages and skips), {@code heat} and {@code window} what the stage opened with.
     */
    private static void record(ServerPlayer player, InteractionHand hand, ItemStack stack, WorkState w, StageResultPacket msg, double score,
                               @Nullable QuenchGame quench, double heat, double window) {
        record(player, hand, stack, w, msg, score, quench, heat, window, 0, Rig.NONE);
    }

    private static void record(ServerPlayer player, InteractionHand hand, ItemStack stack, WorkState w, StageResultPacket msg, double score,
                               @Nullable QuenchGame quench, double heat, double window, int extra, Rig rig) {
        long now = player.level().getGameTime();
        if (msg.skip() && w.cast()) {
            // rf750: a cast work's skipped stage is Plain and the work goes on (no XP at the end).
            w.skipped = true;
            if (msg.stage() == Stage.SOUL) {
                bind(player, w, msg, Grading.PLAIN);
            } else {
                w.scores.put(msg.stage(), Grading.PLAIN);
                if (msg.stage() == Stage.INSCRIBE) inscribe(player, stack, w, msg, rig);
            }
            WorkpieceNbt.write(stack, w);
            if (w.next() == null) finish(player, hand, stack, w, msg.pos());
            return;
        }
        if (msg.skip()) {
            w.skipped = true;
            for (Stage s : Stage.values()) w.scores.putIfAbsent(s, Grading.PLAIN);
            finish(player, hand, stack, w, msg.pos());
            return;
        }
        if (msg.disaster() && (msg.stage() == Stage.HEAT || msg.stage() == Stage.RESONANCE)) {
            shatter(player, hand, stack, w, msg.pos());
            return;
        }
        switch (msg.stage()) {
            case HEAT -> {
                w.scores.put(Stage.HEAT, score);
                if (w.alloy()) melts(w, msg, score);
                WorkpieceNbt.heatNow(stack, now);
            }
            case SHAPE -> {
                if (w.cast()) {
                    // rf750: the blows are replayed here; a client's wider accessibility window counts up to twice the anvil's.
                    ArtifactKind kind = ArtifactKind.byId(w.lean);
                    int swings = Math.max(1, extra);
                    // Expandable stations: the anvil as it was built when the game opened.
                    com.jams.relicforge.core.workshop.ShapeGame.Anvil anvil = com.jams.relicforge.core.workshop.ShapeGame.Anvil.of(rig);
                    com.jams.relicforge.core.workshop.ShapeGame g = com.jams.relicforge.core.workshop.ShapeGame.replay(kind, w.seed, w.integrity,
                            swings, window, heat, anvil, msg.runes());
                    com.jams.relicforge.core.workshop.ShapeGame wide = com.jams.relicforge.core.workshop.ShapeGame.replay(kind, w.seed, w.integrity,
                            swings, window * 2, heat, anvil, msg.runes());
                    w.scores.put(Stage.SHAPE, Math.max(g.form(), Math.min(score, wide.form())));
                    w.cracks += Math.min(g.cracks(), wide.cracks());
                    break;
                }
                List<String> options = patterns(player, stack, w);
                String lean = msg.lean();
                // A blueprint's option: spent now (unless the work already took this one), and the work keeps its base.
                String base = "";
                if (w.kind == JobKind.ARTIFACT && !Blueprints.base(lean).isEmpty()) {
                    if (options.contains(lean) && (Blueprints.base(lean).equals(w.base)
                            || com.jams.relicforge.item.BlueprintItem.take(player, Blueprints.base(lean)))) {
                        base = Blueprints.base(lean);
                        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/blueprint");
                    }
                    lean = Blueprints.kind(lean);
                }
                if (!options.isEmpty() && !options.contains(lean)) lean = w.kind.relic() ? "" : options.get(0);
                if (options.isEmpty()) lean = "";
                w.lean = lean;
                w.base = base;
                w.scores.put(Stage.SHAPE, score);
            }
            case RESONANCE -> {
                w.scores.put(Stage.RESONANCE, score);
                w.synergies = Math.max(0, Math.min(10, (int) Math.round(msg.aux())));
            }
            case INSCRIBE -> inscribe(player, stack, w, msg, rig);
            case QUENCH -> {
                Medium m = Medium.byIndex(msg.medium());
                if (m == Medium.ESSENCE && !player.isCreative()
                        && !(com.jams.relicforge.pocket.PocketSpend.coverQuietly(player, com.jams.relicforge.pocket.PocketSpend.ESSENCE, 1)
                        && takeLowestShards(player.getInventory(), s -> RelicShardItem.rarity(s).isPresent(), 1))) m = Medium.WATER;
                // The quench was replayed above from the client's dips and lifts and the heat the trough
                // opened with, so hardness and strain are the server's own.
                if (quench == null || m != Medium.byIndex(msg.medium()))
                    quench = QuenchGame.replay(m, heat, window, msg.dips(), w.twist(Stage.QUENCH), w.seed, QuenchGame.Trough.of(rig));
                double band = QuenchGame.window(window);
                w.medium = m;
                w.hardness = quench.hardness();
                w.brittleness = quench.brittleness();
                // The client's score is taken up to what the accessibility widening (at most 2x) allows.
                w.scores.put(Stage.QUENCH, Math.max(quench.score(band), Math.min(score, quench.score(band * 2))));
                if (w.score(Stage.QUENCH) >= Grading.PERFECT) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/quench_perfect");
                if (w.cast() || w.relicCast()) break; // rf750: a cast piece goes on to the Soul Font; a relic cast to its runes
                WorkpieceNbt.write(stack, w);
                finish(player, hand, stack, w, msg.pos());
                return;
            }
            case SOUL -> bind(player, w, msg, msg.disaster() ? 0 : score);
            case FINISH -> finishPass(player, w, msg, score, window, extra, rig);
            case FACET -> facet(player, stack, w, msg, score, window, extra, rig);
            case CAST -> {
                return; // the Casting Table's own (CastingService)
            }
        }
        WorkpieceNbt.write(stack, w);
        Stage next = w.next();
        if (next == null) {
            finish(player, hand, stack, w, msg.pos());
            return;
        }
        int pct = (int) Math.round(w.score(msg.stage()) * 100);
        // Workshop guidance T3: the score only; where it goes next is on its Traveller, and that station answers.
        tell(player, Component.translatable("message.relicforge.workshop.stage_scored",
                Component.translatable("workshop.relicforge.measure." + msg.stage().id()), pct + "%"), ChatFormatting.GOLD);
    }

    /** An honest facet takes at least this long (two faces; more faces take longer, but this is the floor). */
    static final int FACET_LEAST = 100;

    /** Relic forging rework step 2: a relic's faces at the Jeweller's Bench (its minor parts, at the work's rank). */
    static List<Recut.Face> facets(ServerLevel level, ItemStack stack, WorkState w) {
        RelicGenome g = relic(level, stack, w, w.rarity, 0);
        return g == null ? List.of() : Recut.faces(g);
    }

    /** The faces as the bench's screen gets them: id "1" if the face can be recut, its part's name, and its axis. */
    static List<StageOpenPacket.Choice> faceChoices(List<Recut.Face> faces) {
        List<StageOpenPacket.Choice> out = new ArrayList<>();
        for (Recut.Face f : faces) {
            Component label = switch (f.axis()) {
                case "motif" -> RelicItem.entry(AxisType.MOTIF, f.id());
                case "modifier" -> RelicItem.entry(AxisType.MODIFIER, f.id());
                case "trigger" -> RelicItem.entry(AxisType.TRIGGER, f.id());
                default -> Component.literal(RelicItem.pretty(f.id()));
            };
            out.add(new StageOpenPacket.Choice(f.recuttable() ? "1" : "0", label, f.axis()));
        }
        return out;
    }

    /**
     * Relic forging rework step 2 (R8-R10 A): the facet, replayed at the bench's window and at twice it. A recut marks the
     * part, which every later roll of this relic swaps ({@link Recut#apply}).
     */
    private static void facet(ServerPlayer player, ItemStack stack, WorkState w, StageResultPacket msg, double score, double window, int lvl, Rig rig) {
        List<Recut.Face> faces = facets(player.serverLevel(), stack, w);
        boolean[] rc = Recut.recuttable(faces);
        FacetGame.Lapidary bench = FacetGame.Lapidary.of(rig, Math.max(1, lvl));
        FacetGame narrow = FacetGame.replay(w.seed, Math.max(1, lvl), window, rc, bench, msg.runes());
        FacetGame wide = FacetGame.replay(w.seed, Math.max(1, lvl), window * 2, rc, bench, msg.runes());
        w.scores.put(Stage.FACET, msg.disaster() ? 0 : Math.max(narrow.score(), Math.min(score, wide.score())));
        if (narrow.recut() >= 0 && w.recut.isEmpty()) {
            w.recut = Recut.mark(faces, narrow.recut());
            if (!w.recut.isEmpty()) {
                player.serverLevel().playSound(null, msg.pos(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 1f, 0.8f);
            }
        }
    }

    /** An honest finishing pass takes at least this long (the mill runs thirty seconds; the stand and the beam about as long). */
    static final int FINISH_LEAST = 100;

    /**
     * rf750 step 2: the finishing pass, replayed from the client's log at the station's window and at twice it (the
     * accessibility widening). A blued edge loses that share of the quench's hardness for good.
     */
    /**
     * Expandable stations: the plates a smith has finished at one Armourer's Stand in a sitting (ten minutes), each of a
     * different piece of the set. A planishing floor lets as many plates as the stand is big share their finish.
     */
    private record Sitting(BlockPos pos, long at, java.util.Set<String> kinds, double best) {}

    private static final Map<UUID, Sitting> SITTINGS = new HashMap<>();
    static final int SITTING_TICKS = 12000;

    /** A plate's finish with the sitting's best: a weaker plate is lifted halfway to the best of its set so far. */
    private static double sitting(ServerPlayer player, BlockPos at, String kind, double own, int floor) {
        if (floor < 2) return own;
        long now = player.level().getGameTime();
        Sitting s = SITTINGS.get(player.getUUID());
        if (s == null || !s.pos().equals(at) || now - s.at() > SITTING_TICKS || s.kinds().size() >= floor) s = null;
        double out = s == null || s.kinds().contains(kind) ? own : Math.max(own, (own + s.best()) / 2);
        java.util.Set<String> kinds = new java.util.HashSet<>(s == null ? java.util.Set.of() : s.kinds());
        kinds.add(kind);
        SITTINGS.put(player.getUUID(), new Sitting(at.immutable(), now, kinds, Math.max(own, s == null ? 0 : s.best())));
        return out;
    }

    private static void finishPass(ServerPlayer player, WorkState w, StageResultPacket msg, double score, double window, int lvl, Rig rig) {
        Finish f = w.finish();
        if (f == null) return;
        double narrow, wide;
        switch (f) {
            case EDGE -> {
                GrindGame.Mill mill = GrindGame.Mill.of(rig, Math.max(1, lvl));
                GrindGame g = GrindGame.replay(w.seed, mill, window, msg.runes());
                GrindGame g2 = GrindGame.replay(w.seed, mill, window * 2, msg.runes());
                narrow = g.score();
                wide = g2.score();
                w.hardness *= 1 - 0.5 * Math.min(g.blue(), g2.blue());
            }
            case ARMOR -> {
                double form = w.score(Stage.SHAPE);
                PlanishGame.Stand stand = PlanishGame.Stand.of(rig);
                narrow = PlanishGame.replay(w.seed, form, window, stand, msg.runes()).score();
                wide = PlanishGame.replay(w.seed, form, window * 2, stand, msg.runes()).score();
            }
            default -> {
                BalanceGame.Beam beam = BalanceGame.Beam.of(rig);
                narrow = BalanceGame.replay(w.seed, window, beam, msg.runes()).score();
                wide = BalanceGame.replay(w.seed, window * 2, beam, msg.runes()).score();
            }
        }
        double finish = msg.disaster() ? 0 : Math.max(narrow, Math.min(score, wide));
        if (f == Finish.ARMOR && !msg.disaster()) finish = sitting(player, msg.pos(), w.lean, finish, PlanishGame.Stand.of(rig).floor());
        w.scores.put(Stage.FINISH, finish);
    }

    // --- leaving a stage (rf486) ---------------------------------------------------------------

    /** The client closed a stage's game without a result: settle it now (see {@link #abandon}). */
    public static void leave(ServerPlayer player, StageLeavePacket msg) {
        if (msg.stage() == Stage.CAST) {
            CastingService.leave(player, msg);
            return;
        }
        if (msg.stage() == Stage.FIT) {
            FittingService.leave(player, msg);
            return;
        }
        if (BenchCraft.leave(player, msg)) return;
        if (ComponentRunes.leave(player, msg)) return;
        if (com.jams.relicforge.alchemy.LabService.altarLeave(player, msg)) return;
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || p.stage != msg.stage()) return;
        PENDING.remove(player.getUUID());
        InteractionHand hand = msg.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);
        // Out of the hand, the work keeps its open mark and is settled at the next station it's used on.
        if (hand != p.hand || !WorkpieceNbt.is(stack)) return;
        WorkState w = WorkpieceNbt.read(stack);
        if (w.open != msg.stage()) return;
        abandon(player, hand, stack, w, msg.pos(), p.heat, p.window);
    }

    /**
     * Walking away from a stage's game counts (rf486: Escape used to give a free second try). With a Phoenix Cinder in the
     * inventory, and the stage not retried before on this work, one burns up and the stage is left to play again: the
     * cinder flares at the station, nothing is said. Otherwise the stage is botched: it scores nothing (a quench left to
     * cool in the air, every rune at the table broken) and the work moves on, or finishes after the quench.
     */
    static void abandon(ServerPlayer player, InteractionHand hand, ItemStack stack, WorkState w, BlockPos at, double heat, double window) {
        Stage stage = w.open;
        w.open = null;
        if (stage == null || stage != w.next()) {
            WorkpieceNbt.write(stack, w);
            return;
        }
        if (!w.retried.contains(stage) && com.jams.relicforge.core.workshop.Cinders.worthSaving(w.rarity, w.kind.relic()) && burnCinder(player, at)) {
            w.retried.add(stage);
            WorkpieceNbt.write(stack, w);
            return;
        }
        botched(player, at);
        StageResultPacket botched = new StageResultPacket(at, stage, hand == InteractionHand.OFF_HAND, false, false, 0, 0, "",
                List.of(), List.of(), Medium.WATER.ordinal(), List.of(), List.of());
        QuenchGame quench = stage == Stage.QUENCH ? QuenchGame.replay(Medium.WATER, heat, window, List.of(), w.twist(Stage.QUENCH), w.seed) : null;
        record(player, hand, stack, w, botched, 0, quench, heat, window);
    }

    /**
     * Takes one Phoenix Cinder from the inventory and lets it flare at the station (the forge's and the lab's, rf486).
     * False, with nothing taken, when the player carries none.
     */
    public static boolean burnCinder(ServerPlayer player, BlockPos at) {
        if (!take(player.getInventory(), s -> s.is(ModItems.PHOENIX_CINDER.get()), 1)) return false;
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/cinder");
        ServerLevel level = player.serverLevel();
        Vec3 c = Vec3.atCenterOf(at).add(0, 0.6, 0);
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("flare"), SoundSource.BLOCKS, 0.9f, 0.6f);
        level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8f, 0.7f);
StationFx.play(level, StationMove.CINDER, StationFx.colour(null), c);
        return true;
    }

    /** A stage left with no cinder to spare: smoke and a dull thunk at the station (rf486). */
    public static void botched(ServerPlayer player, BlockPos at) {
        ServerLevel level = player.serverLevel();
        Vec3 c = Vec3.atCenterOf(at).add(0, 0.6, 0);
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("strike_light"), SoundSource.BLOCKS, 0.4f, 0.5f);
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("hiss"), SoundSource.BLOCKS, 0.6f, 0.8f);
        StationFx.play(level, StationMove.BOTCH, 0, c);
    }

    /** Least honest time for the anvil's eight strikes, in ticks (a fast smith manages about ten a strike). */
    static final int ANVIL_LEAST = 64;
    /** Least honest time to line up the altar's rings and seal them, in ticks. */
    public static final int ALTAR_LEAST = 60;
    /** Least honest time per rune drawn at the Inscription Table, in ticks. */
    static final int RUNE_LEAST = 16;

    /**
     * A client's score, capped by how long the stage took: from {@code least} ticks on it stands as
     * reported; a result back sooner is held to half plus half the share of the least it took, so a
     * modified client can't post perfect work at once and an honest fast hand loses little.
     */
    public static double plausible(double score, long took, int least) {
        if (least <= 0 || took >= least) return score;
        return Math.min(score, 0.5 + 0.5 * Math.max(0, took) / least);
    }

    private static void inscribe(ServerPlayer player, ItemStack stack, WorkState w, StageResultPacket msg, Rig rig) {
        List<List<StageOpenPacket.Choice>> offered = candidates(player, stack, w);
        int slots = offered.size();
        // The runes are read here against the script, not taken on the client's word (rf191).
        List<RuneScript.Glyph> script = new ArrayList<>(script(player, w, slots));
        // Expandable stations (E8): the Inlay Bench as built (its rune book, copper tray, amethyst and seat swaps).
        RuneScript.Desk desk = RuneScript.Desk.of(rig);
        int book = RuneScript.book(script, desk);
        List<RuneScript.Mark> marks = new ArrayList<>();
        int[] overs = new int[slots];
        int broken = 0;
        for (int i = 0; i < script.size(); i++) {
            RuneScript.Glyph g = script.get(i);
            RuneScript.Drawn d = i < msg.runes().size() ? RuneScript.Drawn.decode(msg.runes().get(i)) : null;
            RuneScript.Mark m = RuneScript.mark(g, d, desk, i == book);
            marks.add(m);
            if (m.broken()) broken++;
            else WorkshopEvents.drewRune(player, g.id());
            if (m.over() && g.slot() < slots) overs[g.slot()]++;
        }
        List<Double> strengths = script.isEmpty() ? new ArrayList<>(java.util.Collections.nCopies(slots, 0.5))
                : RuneScript.strengths(script, marks, slots);
        List<String> picks = new ArrayList<>();
        List<Weave.Aspect> ring = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            List<StageOpenPacket.Choice> slot = offered.get(i);
            String want = i < msg.picks().size() ? msg.picks().get(i) : "";
            int allowed = RuneScript.choices(strengths.get(i));
            String pick = slot.isEmpty() ? "" : slot.get(0).id();
            for (int k = 0; k < Math.min(allowed, slot.size()); k++) if (slot.get(k).id().equals(want)) pick = want;
            picks.add(pick);
            ring.add(w.kind == JobKind.ARTIFACT && !pick.isEmpty() ? aspect(pick) : null);
        }
        w.strengths = strengths;
        w.picks = picks;
        w.weaves = w.kind == JobKind.ARTIFACT ? Weave.seated(ring, Weave.seat(slots, msg.lean(), desk.swaps()), desk.link()) : new ArrayList<>();
        w.overs = new ArrayList<>();
        for (int o : overs) w.overs.add(o);
        w.broken = desk.copperTray() ? 0 : broken;
        double sum = 0;
        for (double d : strengths) sum += d;
        w.scores.put(Stage.INSCRIBE, strengths.isEmpty() ? 0.5 : sum / strengths.size());
    }

    // --- the Soul Font (rf750) ------------------------------------------------------------------

    /**
     * The binding's result: the sacrifice (read again now) sets the ceiling, the craft's quality so far steps it down and
     * the font's level caps it. A collapse or no sacrifice leaves the piece Common. The sacrifice is taken either way.
     */
    private static void bind(ServerPlayer player, WorkState w, StageResultPacket msg, double score) {
        ServerLevel level = player.serverLevel();
        BlockPos at = msg.pos();
        SoulFont.Soul soul = SoulFont.read(SoulFont.laid(level, at));
        SoulFont.Soul second = SoulFont.read(SoulFont.laid(level, at, 1));
        ArtifactKind kind = ArtifactKind.byId(w.lean);
        Rarity ceiling = soul == null ? null : SoulRules.ceiling(kind, soul.kind(), soul.rank(), soul.wild());
        // rf758: the second sacrifice lifts the ceiling to its own when higher (an unlike one was refused at the open).
        Rarity secondCeiling = second == null ? null : SoulRules.ceiling(kind, second.kind(), second.rank(), second.wild());
        if (soul == null) second = null;
        else ceiling = ceiling == null ? null : SoulRules.higher(ceiling, secondCeiling);
        int lvl = Math.max(1, Stations.level(level, at));
        w.scores.put(Stage.SOUL, msg.disaster() ? 0 : score);
        if (soul != null) SoulFont.consume(level, at);
        if (msg.disaster() || ceiling == null) {
            w.soul = null;
            w.rarity = Rarity.COMMON;
            if (msg.disaster()) {
                level.playSound(null, at, SoundEvents.SOUL_ESCAPE, SoundSource.BLOCKS, 1f, 0.5f);
                level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.8f, 0.6f);
                StationFx.play(level, StationMove.SHATTER, StationFx.colour(null), Vec3.atCenterOf(at).add(0, 0.6, 0));
            }
            return;
        }
        Quality q = Grading.quality(Grading.score(w));
        w.soul = ceiling;
        w.rarity = SoulRules.rarity(ceiling, q, lvl);
        // The echo: one of the sacrifice's affixes, carried on at part of its rolls, when the font is high enough.
        w.echo = "";
        w.echoElement = "";
        w.echoRolls = new ArrayList<>();
        if (lvl >= StationLevel.ECHO_LEVEL && !msg.lean().isEmpty()) {
            try {
                // "i" picks the first sacrifice's affix, "bi" the second's (rf758).
                boolean fromSecond = msg.lean().startsWith("b");
                SoulFont.Soul from = fromSecond ? second : soul, other = fromSecond ? soul : second;
                int i = Integer.parseInt(fromSecond ? msg.lean().substring(1) : msg.lean());
                if (from != null && i >= 0 && i < from.affixes().size()) {
                    ArtifactGenome.Affix a = from.affixes().get(i);
                    List<Double> otherRolls = null;
                    if (other != null) for (ArtifactGenome.Affix x : other.affixes()) if (x.id().equals(a.id())) otherRolls = x.rolls();
                    w.echo = a.id();
                    w.echoElement = a.element();
                    // The other sacrifice carrying the same affix stacks its echo on (rf758).
                    w.echoRolls.addAll(SoulRules.echo(a.rolls(), otherRolls));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("soul"), SoundSource.BLOCKS, 1f, 1.2f);
        level.playSound(null, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 0.7f, 1.3f);
        StationFx.play(level, StationMove.RING, StationFx.colour(w.rarity), Vec3.atCenterOf(at).add(0, 0.8, 0));
    }

    /** The piece with the font's echo added, unless it already carries that affix. */
    private static ArtifactGenome echoed(ArtifactGenome a, WorkState w) {
        if (w.echo == null || w.echo.isEmpty()) return a;
        for (ArtifactGenome.Affix x : a.affixes()) if (x.id().equals(w.echo)) return a;
        List<ArtifactGenome.Affix> set = new ArrayList<>(a.affixes());
        set.add(new ArtifactGenome.Affix(w.echo, w.echoElement, List.copyOf(w.echoRolls)));
        return a.withAffixes(set);
    }

    // --- the end of a forging -------------------------------------------------------------------

    static void finish(ServerPlayer player, InteractionHand hand, ItemStack stack, WorkState w, BlockPos at) {
        ServerLevel level = player.serverLevel();
        Grading.Outcome o = Grading.grade(w);
        ItemStack result = ItemStack.EMPTY;
        Component name = null;
        RelicGenome relic = null;
        ItemStack twin = ItemStack.EMPTY;
        if (w.kind.relic()) {
            int variant = 0;
            if (!w.picks.isEmpty()) {
                try {
                    variant = Math.max(0, Math.min(2, Integer.parseInt(w.picks.get(0))));
                } catch (NumberFormatException ignored) {
                }
            }
            relic = relic(level, stack, w, o.rarity(), variant);
            // Secrets step 10: a canon rhythm struck first brings the world's canon power out of the same shards.
            if (relic != null && w.kind != JobKind.FUSION) {
                Rarity rank = o.rarity();
                relic = com.jams.relicforge.secret.DeepSeals.canon(player, relic, v -> relic(level, stack, w, rank, v));
                // The Withheld Index (Q7 A): an Index Card pressed to the anvil builds it round one of its suite's entries.
                relic = com.jams.relicforge.withheld.IndexCardItem.forged(player, relic, rank);
            }
            if (relic != null) {
                relic = relic.withPotency(Grading.potency(relic.potency(), o));
                result = RelicNbt.toStack(relic);
                com.jams.relicforge.item.RelicFittingNbt.write(result, w.fittings); // R11 A: its bezel, lens and coil
                twin = com.jams.relicforge.rank.TwinBond.forged(relic, result); // rf127: now and then a bonded pair
                com.jams.relicforge.rank.SingularMythics.forged(player.server, relic); // rf124
                name = Component.literal(relic.name()).withStyle(RelicItem.color(relic.rarity()));
            }
        } else if (w.kind == JobKind.SUNDRY) {
            // Sundries: at the work's own rank (no promotion: S6 A), the forging's quality adding uses.
            List<ItemStack> made = com.jams.relicforge.sundry.Sundries.make(WorkpieceNbt.inputs(stack), WorkpieceNbt.material(stack), w.rarity,
                    o.quality(), w.seed);
            if (!made.isEmpty()) {
                result = made.get(0);
                for (int i = 1; i < made.size(); i++) give(player, made.get(i));
                name = result.getHoverName();
                if (HearthPlan.SUNDRY_WOUND.equals(WorkpieceNbt.material(stack))) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/sundry_wound");
            }
        } else if (w.kind == JobKind.MODULE) {
            // An Exosuit module: the anvil's pattern, at the metal's (graded) rank and the forging's quality.
            var kind = com.jams.relicforge.core.exo.ExoModule.byId(w.lean);
            if (kind != null) {
                result = com.jams.relicforge.exo.ExoModuleItem.create(new com.jams.relicforge.core.exo.ModuleStack(kind, o.rarity(), o.quality()));
                name = result.getHoverName();
            }
        } else {
            String element = null;
            if (w.medium == Medium.ESSENCE) {
                element = w.elements.isEmpty() ? new SeededRandom(w.seed).fork("essence").pick(com.jams.relicforge.core.element.ElementBook.all()) : w.elements.get(0);
            }
            ArtifactGenerator gen = RelicContent.artifactGenerator();
            // Rolled the way the inscription table rolled it (no forced element), so its affix slots
            // line up with the ones the player was shown; the essence's element goes on afterwards.
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(o.rarity(), ArtifactGenerator.Source.FORGE)
                    .material(WorkpieceNbt.material(stack)).quality(o.quality());
            Optional<ArtifactGenome> g = artifact(w.seed, req, w);
            if (g.isPresent()) {
                ArtifactGenome a = g.get();
                if (element != null) {
                    a = a.withElement(element);
                }
                a = gen.alloyed(a, w.clutch, w.melts); // rf490
                a = com.jams.relicforge.secret.DeepSeals.alloy(player, a, w.clutch, at); // secrets: the unlisted alloy
                a = gen.forge(a, w.picks, w.strengths, w.weaves, w.overs, o.flaws());
                a = echoed(a, w); // rf750: the Soul Font's echo
                result = ArtifactNbt.toStack(a);
                // rf753: a cast piece keeps how it was made; each step's score leans the stat it feeds.
                if (w.cast()) result.getOrCreateTag().putString(ArtifactNbt.WORKMANSHIP, com.jams.relicforge.core.workshop.Workmanship.of(w).encode());
                SecondLoop.keep(result, stack, w); // T4: it can come back for its binding and runes
                if (w.loop) SecondLoop.restore(result, stack); // ... and keeps what it carried round the loop
                name = result.getHoverName();
                if (a.rarity() == Rarity.MYTHIC) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/mythic_artifact");
                com.jams.relicforge.artifact.AlloyBook.made(player, a.alloy().named()); // rf490: its guide page
                if (w.clutch.size() > 1) com.jams.relicforge.leaf.LeafEchoes.glimpse(player, w.clutch.keySet(), w.seed); // New Leaf, Smith's Eye
                com.jams.relicforge.leaf.NewLeaf.lean(player, com.jams.relicforge.core.leaf.Echo.Family.CRAFT, com.jams.relicforge.core.leaf.Leaves.LEAN_FORGE);
            }
        }
        if (result.isEmpty()) {
            // Nothing could be made (a datapack removed what the work needed): give the inputs back.
            player.setItemInHand(hand, ItemStack.EMPTY);
            for (ItemStack s : WorkpieceNbt.inputs(stack)) give(player, s);
            tell(player, Component.translatable("message.relicforge.workshop.refunded"), ChatFormatting.YELLOW);
            return;
        }
        player.setItemInHand(hand, result);
        com.jams.relicforge.journey.Journeys.touch(player, "forge");
        // rf396: a skipped forging pays no XP (three iron ingots and a skip were 23 XP, so an iron farm levelled a player).
        // T4: the second loop pays only what it added, and counts as the same forging.
        if (!w.skipped) StatService.award(player, Math.max(0, Grading.xp(o.rarity(), o.quality()) - w.paid));
        if (!w.skipped && !w.loop) WorkshopEvents.forged(player);
        if (!w.skipped && !w.loop) com.jams.relicforge.leaf.ascend.AscendSmith.forged(player, o.quality()); // the Smith-Born's trials
        if (!w.skipped && o.rarity().ordinal() >= com.jams.relicforge.core.relic.Rarity.FABLED.ordinal()) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/forged_fabled");
        com.jams.relicforge.blight.LedgerErrands.forged(player, result); // rf234

        Vec3 c = Vec3.atCenterOf(at).add(0, 0.6, 0);
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("quench"), SoundSource.BLOCKS, 1f, 1f);
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("finish"), SoundSource.BLOCKS, 0.6f, 1.3f);
        level.playSound(null, at, o.quality().ordinal() >= Quality.MASTERWORK.ordinal() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.8f, 1.1f);
StationFx.play(level, StationMove.FINISH, StationFx.colour(o.rarity()), c, c, o.quality().ordinal());
        if (relic != null) Visuals.send(level, VfxPacket.Kind.RUPTURE, relic, c, c, 1.4f, 1);

        // P4: the results card already shows the grade and flaws, so only a rank change or a Perfect gets a banner, no chat.
        if (w.kind != JobKind.SUNDRY && o.rarity() != w.rarity) { // a sundry keeps its rank
            boolean rose = o.rarity().ordinal() > w.rarity.ordinal();
            com.jams.relicforge.juice.Juice.banner(player, name, Component.translatable(rose
                    ? "message.relicforge.workshop.promoted" : "message.relicforge.workshop.partial",
                    Component.translatable("rarity.relicforge." + o.rarity().id())), rose ? 0xFFC860 : 0xB8A890, "banner");
        } else if (o.quality() == Quality.PERFECT) {
            com.jams.relicforge.juice.Juice.banner(player, name, Component.translatable("artifact.relicforge.quality.perfect"), 0xFFC860, "banner");
        }
        if (!twin.isEmpty()) {
            Component twinName = twin.getHoverName();
            give(player, twin);
            com.jams.relicforge.juice.Juice.banner(player, twinName, Component.translatable("message.relicforge.twin.forged_line"), 0xE07CFF, "banner");
            level.playSound(null, at, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
        }
    }

    /** A meltdown or a collapse: the work is gone, and leaves shards behind (half what went in, Rare at most: rf396). */
    static void shatter(ServerPlayer player, InteractionHand hand, ItemStack stack, WorkState w, BlockPos at) {
        ServerLevel level = player.serverLevel();
        List<ItemStack> inputs = WorkpieceNbt.inputs(stack);
        player.setItemInHand(hand, ItemStack.EMPTY);
        if (w.kind == JobKind.SUNDRY) {
            // A sundry's relic or shards leave shards as a relic job's would; its Mainspring comes back whole.
            int n = 0;
            for (ItemStack s : inputs) {
                if (HearthPlan.mainspring(s)) give(player, s.copy());
                else n += s.getCount();
            }
            give(player, RelicShardItem.create(com.jams.relicforge.core.drop.DropTable.shardRank(w.rarity), Set.of(), Math.max(1, Grading.shatterShards(n))));
        } else if (!w.kind.relic()) {
            for (ItemStack s : inputs) {
                if (HearthPlan.mainspring(s)) {
                    give(player, s.copy()); // a Mainspring is never lost to a botched forging: it's a boss's drop
                    continue;
                }
                ItemStack half = s.copyWithCount(s.getCount() / 2);
                if (!half.isEmpty()) give(player, half);
            }
        } else {
            int n = 0;
            Rarity lowest = w.rarity;
            for (ItemStack s : inputs) {
                n += s.getCount();
                Optional<RelicGenome> g = RelicNbt.fromStack(s);
                if (g.isPresent() && !g.get().rarity().atLeast(lowest)) lowest = g.get().rarity();
            }
            give(player, RelicShardItem.create(com.jams.relicforge.core.drop.DropTable.shardRank(lowest), Set.of(), Grading.shatterShards(n)));
        }
        Vec3 c = Vec3.atCenterOf(at).add(0, 0.6, 0);
        level.playSound(null, at, com.jams.relicforge.registry.ModSounds.forge("shatter"), SoundSource.BLOCKS, 0.8f, 1.3f);
        level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
StationFx.play(level, StationMove.SHATTER, StationFx.colour(w.rarity), c);
        player.hurt(level.damageSources().inFire(), 2.0f); // P4: the blast, the burn and the shards say it; no chat
    }

    // --- shared effects -------------------------------------------------------------------------

    public static void fx(ServerPlayer player, ForgeFxPacket msg) {
        Pending p = PENDING.get(player.getUUID());
        boolean brew = com.jams.relicforge.alchemy.LabService.pendingAt(player.getUUID(), msg.pos());
        if (!brew && (p == null || !p.pos.equals(msg.pos()))) return;
        long now = player.level().getGameTime();
        Long last = LAST_FX.get(player.getUUID());
        if (last != null && now - last < 2) return;
        LAST_FX.put(player.getUUID(), now);
        ServerLevel level = player.serverLevel();
        Vec3 c = Vec3.atCenterOf(msg.pos()).add(0, 0.55, 0);
        int rgb = StationFx.colour(p != null ? rarityOf(player, p) : null);
        switch (msg.kind()) {
            case PUMP -> burst(level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("bellows"), 0.25f, 1.6f, StationMove.PUMP, rgb);
            case STRIKE_PERFECT -> burst(level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("strike"), 0.7f, 1.4f, StationMove.STRIKE_PERFECT, rgb);
            case STRIKE_GOOD -> burst(level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("strike_heavy"), 0.35f, 1.7f, StationMove.STRIKE_GOOD, rgb);
            case STRIKE_MISS -> burst(level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("whiff"), 0.3f, 0.6f, StationMove.STRIKE_MISS, rgb);
            case RING -> burst(level, msg.pos(), c.add(0, 0.5, 0), com.jams.relicforge.registry.ModSounds.forge("ring_true"), 0.8f, 1.2f, StationMove.RING, rgb);
            case RUNE -> burst(level, msg.pos(), c.add(0, 0.4, 0), SoundEvents.ENCHANTMENT_TABLE_USE, 0.7f, 1.3f, StationMove.RUNE, rgb);
            case OVERHEAT -> burst(level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("drip"), 0.7f, 0.9f, StationMove.OVERHEAT, rgb);
            // Plan 01: the work's moving parts keep going for onlookers, who hear it too; the worker already hears it in the screen.
            case GRIND -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("grind"), 0.3f, 1.1f, StationMove.GRIND, rgb);
            case TURN -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("lathe"), 0.3f, 1.2f, StationMove.TURN, rgb);
            case TREAD -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("treadle"), 0.25f, 1.0f, StationMove.TREAD, rgb);
            case DIP -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("quench"), 0.2f, 1.3f, StationMove.DIP, rgb);
            case STITCH -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("stitch"), 0.3f, 1.0f, StationMove.STITCH, rgb);
            case DRAW -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("wire"), 0.3f, 1.1f, StationMove.DRAW, rgb);
            case FACET -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("facet"), 0.2f, 1.2f, StationMove.FACET, rgb);
            case LAB_GRIND -> beat(player, level, msg.pos(), c, SoundEvents.GRINDSTONE_USE, 0.2f, 1.5f, StationMove.LAB_GRIND, rgb);
            case LAB_DRIP -> beat(player, level, msg.pos(), c, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 0.3f, 1.3f, StationMove.LAB_DRIP, rgb);
            case FILE -> beat(player, level, msg.pos(), c, com.jams.relicforge.registry.ModSounds.forge("file"), 0.25f, 1.0f, StationMove.FILE, rgb);
        }
        // Plan 01: onlookers see the smith's arm come down with the blow.
        if (msg.kind() == ForgeFxPacket.Kind.STRIKE_PERFECT || msg.kind() == ForgeFxPacket.Kind.STRIKE_GOOD
                || msg.kind() == ForgeFxPacket.Kind.STRIKE_MISS) player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
    }

    /** The rank of the work in the player's hand at a stage, or null. */
    private static Rarity rarityOf(ServerPlayer player, Pending p) {
        ItemStack held = player.getItemInHand(p.hand);
        WorkState w = WorkpieceNbt.is(held) ? WorkpieceNbt.read(held) : null;
        return w == null ? null : w.rarity;
    }

    /** A working beat: heard by everyone near but the worker (their screen plays it), seen by everyone's moving parts. */
    private static void beat(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 c, SoundEvent sound, float volume, float pitch,
                             StationMove move, int rgb) {
        level.playSound(player, pos, sound, SoundSource.BLOCKS, volume, pitch);
        StationFx.play(level, move, rgb, c);
    }

    private static void burst(ServerLevel level, BlockPos pos, Vec3 c, SoundEvent sound, float volume, float pitch, StationMove move, int rgb) {
        level.playSound(null, pos, sound, SoundSource.BLOCKS, volume, pitch);
        StationFx.play(level, move, rgb, c);
    }

    public static void forget(UUID player) {
        com.jams.relicforge.alchemy.LabService.forget(player);
        PENDING.remove(player);
        LAST_FX.remove(player);
        FittingService.forget(player);
        ComponentRunes.forget(player);
        AssemblyBench.forget(player);
    }

    // --- helpers --------------------------------------------------------------------------------

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    private static int count(Inventory inv, Predicate<ItemStack> p) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (p.test(inv.getItem(i))) n += inv.getItem(i).getCount();
        return n;
    }

    private static boolean take(Inventory inv, Predicate<ItemStack> p, int n) {
        if (count(inv, p) < n) return false;
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!p.test(s)) continue;
            int k = Math.min(n, s.getCount());
            s.shrink(k);
            n -= k;
        }
        inv.setChanged();
        return true;
    }

    /** As {@link #take}, but the lowest-ranked shards go first (rf396: tempering ate whatever came first, Fabled included). */
    private static boolean takeLowestShards(Inventory inv, Predicate<ItemStack> p, int n) {
        if (count(inv, p) < n) return false;
        for (Rarity r : Rarity.values()) {
            if (n <= 0) break;
            Predicate<ItemStack> ofRank = s -> p.test(s) && RelicShardItem.rarity(s).filter(x -> x == r).isPresent();
            int k = Math.min(n, count(inv, ofRank));
            if (k > 0) take(inv, ofRank, k);
            n -= k;
        }
        return true;
    }

    private static void give(ServerPlayer player, ItemStack s) {
        if (!player.getInventory().add(s)) player.drop(s, false);
    }

    /** A short status line, over the hotbar. */
    private static void tell(ServerPlayer player, Component message, ChatFormatting color) {
        player.displayClientMessage(message.copy().withStyle(color), true);
    }

    /** P4: a work that can't start or an upgrade short of shards: the reason on the action bar and the refused thunk, no chat. */
    /** rf753: the refusal, for the other workshop services. */
    static void refuseShared(ServerPlayer player, Component why) {
        refuse(player, why);
    }

    private static void refuse(ServerPlayer player, Component why) {
        com.jams.relicforge.juice.Juice.refused(player, why.copy().withStyle(ChatFormatting.YELLOW));
    }

    /** Using a station empty-handed: what it is, its tier, what it does and how to upgrade it, on a plaque (P4; was chat). */
    private static void info(ServerPlayer player, BlockPos pos, Station station, WorkshopTier tier) {
        if (station != Station.BELLOWS_FURNACE && station != Station.QUENCH_TROUGH) {
            // rf750: a station's level, from what it's built of and what stands round it.
            com.jams.relicforge.juice.Juice.plaque(player, stationTitle(Component.translatable("block.relicforge." + station.id()),
                    Component.translatable("workshop.relicforge.level", StationLevel.clamp(Math.max(1, Stations.level(player.level(), pos))))),
                    Component.translatable("workshop.relicforge.station." + station.id() + ".info"), 0xB08A48);
            return;
        }
        StationTier st = StationTier.of(tier);
        com.jams.relicforge.juice.Juice.plaque(player, stationTitle(Component.translatable("block.relicforge." + station.id()),
                Component.translatable("workshop.relicforge.tier." + tier.id())),
                stationLine(Component.translatable("workshop.relicforge.station." + station.id() + ".info"), st == StationTier.RESONANT ? null
                        : Component.translatable(st == StationTier.CRUDE ? "workshop.relicforge.station.upgrade.crude"
                        : "workshop.relicforge.station.upgrade.tempered")), 0xB08A48);
    }

    /** A station plaque's title: its name, and its tier after it in brass (the Lab's too). */
    public static Component stationTitle(Component name, Component tier) {
        return name.copy().withStyle(ChatFormatting.GOLD).append(Component.literal("  ").append(tier).withStyle(ChatFormatting.AQUA));
    }

    /** A station plaque's line: what it does, then how to upgrade it (null once it can't be). */
    public static Component stationLine(Component info, @Nullable Component upgrade) {
        MutableComponent line = info.copy();
        if (upgrade != null) line.append(" ").append(upgrade.copy().withStyle(ChatFormatting.DARK_AQUA));
        return line;
    }
}
