package com.jams.relicforge.alchemy;

import com.jams.relicforge.block.LabStation;
import com.jams.relicforge.block.LabStationBlock;
import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.block.AthanorBlockEntity;
import com.jams.relicforge.core.alchemy.AlchemyStage;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewPlan;
import com.jams.relicforge.core.alchemy.BrewState;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.core.alchemy.SealGame;
import com.jams.relicforge.core.alchemy.SteepGame;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.item.BrewVesselItem;
import com.jams.relicforge.item.FlaskItem;
import com.jams.relicforge.network.LabOpenPacket;
import com.jams.relicforge.network.LabLeavePacket;
import com.jams.relicforge.network.LabResultPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.stats.StatService;
import com.jams.relicforge.workshop.Workshop;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The alchemy lab, server side (rf113). A brew runs like the forge's work:
 * <ol>
 *   <li>The Athanor reads its reagents, base and bottles as a {@link BrewPlan}; if the lab around it has every
 *       station (and the Resonance Altar for two or more elements) and its tier makes the brew's rank, "Begin" takes
 *       what the plan uses and hands out the brew vessel ({@link #start}).</li>
 *   <li>The player carries it to each station in turn: {@link #useStation} checks the order, then opens the stage's
 *       minigame ({@link LabOpenPacket}). A resonant brew also visits the Resonance Altar, which plays the forge's
 *       own ring game ({@link #useAltar}).</li>
 *   <li>The client reports back ({@link LabResultPacket}); {@link #result} records the score. The Sealing Bench's
 *       result finishes the brew into flasks.</li>
 * </ol>
 * As at the forge, the score comes from the client; the server checks the stage, station, player and hand, clamps
 * the score, and turns down results that came back sooner than the game can honestly be played.
 */
public final class LabService {
    private LabService() {}

    private static final double REACH_SQR = 8 * 8;

    private record Pending(BlockPos pos, AlchemyStage stage, InteractionHand hand, long openedAt, double window) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    // --- the Athanor --------------------------------------------------------------------------

    /** Why the Athanor can't start, or null when it can. */
    @Nullable
    public static Component blocker(BrewPlan plan, Lab.Scan scan) {
        if (plan.problem() == BrewPlan.Problem.TIER) {
            return Component.translatable("alchemy.relicforge.problem.tier", Component.translatable("rarity.relicforge." + plan.rarity().id()),
                    Component.translatable("workshop.relicforge.tier." + WorkshopTier.forRarity(plan.rarity()).id()));
        }
        if (!plan.ok()) return Component.translatable("alchemy.relicforge.problem." + plan.problem().id());
        List<Component> missing = new ArrayList<>();
        for (LabStation s : LabStation.values()) {
            if (s != LabStation.ATHANOR && !scan.has(s)) missing.add(Component.translatable("block.relicforge." + s.id()));
        }
        if (plan.resonant() && scan.altar() == null) missing.add(Component.translatable("block.relicforge.resonance_altar"));
        if (missing.isEmpty()) return null;
        MutableComponent list = Component.empty();
        for (int i = 0; i < missing.size(); i++) list.append(i == 0 ? Component.empty() : Component.literal(", ")).append(missing.get(i));
        return Component.translatable("alchemy.relicforge.problem.missing", list);
    }

    /** Takes what the plan uses out of the Athanor and returns the brew vessel, or null (with the reason told). */
    @Nullable
    public static ItemStack start(ServerPlayer player, ServerLevel level, BlockPos athanor, ItemStackHandler items) {
        List<ItemStack> slots = new ArrayList<>();
        for (int i = 0; i < AthanorBlockEntity.INPUTS; i++) slots.add(items.getStackInSlot(i));
        int bottles = items.getStackInSlot(AthanorBlockEntity.BOTTLES).getCount();
        Lab.Scan scan = Lab.scan(level, athanor);
        boolean res = Lab.plan(slots, bottles, WorkshopTier.RESONANT).resonant();
        WorkshopTier tier = scan.tier(res);
        BrewPlan plan = Lab.plan(slots, bottles, tier);
        Component why = blocker(plan, scan);
        if (why != null) {
            com.jams.relicforge.juice.Juice.refused(player, why.copy().withStyle(ChatFormatting.YELLOW)); // P4: was chat
            return null;
        }
        long seed = Seeds.combine(level.getRandom().nextLong(), Seeds.combine(level.getGameTime(), player.getUUID().getLeastSignificantBits()));
        BrewState state = BrewState.of(plan, tier, seed);
        // Take what the plan used, slot by slot as it read them: one of the base (its bucket or bottle comes
        // back), up to four of everything else.
        List<String> used = new ArrayList<>();
        for (int i = 0; i < AthanorBlockEntity.INPUTS; i++) {
            ItemStack s = items.getStackInSlot(i);
            if (s.isEmpty()) continue;
            var r = Lab.reagent(s);
            if (r.isEmpty()) continue;
            if (!r.get().isBase()) used.add(r.get().id());
            int take = r.get().isBase() ? 1 : Math.min(BrewPlan.PER_STACK, s.getCount());
            ItemStack left = s.getCraftingRemainingItem();
            ItemStack copy = s.copy();
            copy.shrink(take);
            items.setStackInSlot(i, copy);
            if (!left.isEmpty()) give(player, left.copyWithCount(take));
        }
        ItemStack b = items.getStackInSlot(AthanorBlockEntity.BOTTLES).copy();
        b.shrink(plan.flasks());
        items.setStackInSlot(AthanorBlockEntity.BOTTLES, b);
        ReagentKnowledge.used(player, used); // the recipe viewer shows them now (create-tier plan 02)

        Vec3 top = Vec3.atCenterOf(athanor).add(0, 0.6, 0);
        level.playSound(null, athanor, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1f, 0.8f);
        level.playSound(null, athanor, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7f, 1.2f);
        com.jams.relicforge.workshop.StationFx.play(level, com.jams.relicforge.core.visual.StationMove.BREW, com.jams.relicforge.workshop.StationFx.colour(null), top);
        tell(player, Component.translatable("message.relicforge.alchemy.started", Component.translatable("block.relicforge.mortar")), ChatFormatting.GOLD);
        return BrewVesselItem.create(state);
    }

    // --- stations -----------------------------------------------------------------------------

    @Nullable
    private static InteractionHand vesselHand(ServerPlayer player) {
        return BrewVesselItem.is(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : BrewVesselItem.is(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
    }

    public static void useStation(ServerPlayer player, BlockPos pos, BlockState state, LabStation station) {
        if (WorkshopService.tryUpgrade(player, pos, state)) return;
        // An awl at the Sealing Bench presses runes into the flasks in the off hand (rf114).
        if (station == LabStation.SEALING_BENCH && Seals.openAt(player, pos)) return;
        InteractionHand hand = vesselHand(player);
        WorkshopTier tier = Workshop.tierAt(player.level(), pos);
        if (hand == null) {
            if (!practice(player, pos, station, tier)) info(player, station, tier);
            return;
        }
        if (Lab.athanorNear(player.level(), pos) == null) {
            tell(player, Component.translatable("message.relicforge.alchemy.no_athanor"), ChatFormatting.YELLOW);
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        BrewState s = BrewVesselItem.read(stack);
        // rf487: a stage left open (the game closed without a result, a logout) is settled first.
        if (s.open != null) {
            PENDING.remove(player.getUUID());
            abandon(player, hand, stack, s, pos);
            return;
        }
        AlchemyStage next = s.next();
        if (next == null || station.stage != next) {
            tell(player, Component.translatable("message.relicforge.workshop.wrong_station",
                    Component.translatable(LabStation.blockKey(next == null ? AlchemyStage.SEAL : next))), ChatFormatting.YELLOW);
            return;
        }
        List<Component> aids = new ArrayList<>();
        double window = window(player, tier, aids);
        List<Double> values = switch (next) {
            case GRIND -> s.fineness;
            case STEEP -> s.blooms;
            default -> List.of();
        };
        PENDING.put(player.getUUID(), new Pending(pos.immutable(), next, hand, player.level().getGameTime(), window));
        s.open = next;
        BrewVesselItem.write(stack, s);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LabOpenPacket(pos, next, hand == InteractionHand.OFF_HAND,
                window, s.seed, s.volatility, SteepGame.clashes(s.weights), values, s.reagents, BrewColours.of(Brewing.finish(s)),
                s.rarity.ordinal(), aids, false));
    }

    /**
     * A practice run (rf191): sneaking with an empty hand at a lab station plays its game on three reagents picked at
     * random, at the station's window. Nothing is spent, made or recorded.
     */
    private static boolean practice(ServerPlayer player, BlockPos pos, LabStation station, WorkshopTier tier) {
        if (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || station.stage == null) return false;
        var r = new com.jams.relicforge.core.random.SeededRandom(Seeds.combine(player.level().getGameTime(), player.getUUID().getMostSignificantBits()));
        List<com.jams.relicforge.core.alchemy.Reagent> pool = new ArrayList<>();
        for (var g : com.jams.relicforge.RelicContent.reagents().all()) if (!g.isBase()) pool.add(g);
        pool.sort(java.util.Comparator.comparing(com.jams.relicforge.core.alchemy.Reagent::id));
        List<String> reagents = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        double vol = 0;
        for (int i = 0; i < 3 && !pool.isEmpty(); i++) {
            var g = pool.remove(r.nextInt(pool.size()));
            reagents.add(g.id());
            values.add(station.stage == AlchemyStage.STEEP ? g.bloom() : g.fineness());
            vol = Math.max(vol, g.volatility());
        }
        if (station.stage == AlchemyStage.STEEP) {
            // The crucible takes them in bloom order, as a brew would.
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < values.size(); i++) idx.add(i);
            idx.sort(java.util.Comparator.comparing(values::get));
            List<String> rs = new ArrayList<>();
            List<Double> vs = new ArrayList<>();
            for (int i : idx) {
                rs.add(reagents.get(i));
                vs.add(values.get(i));
            }
            reagents = rs;
            values = vs;
        }
        int colour = net.minecraft.util.Mth.hsvToRgb((float) r.nextDouble(), 0.6f, 0.8f);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LabOpenPacket(pos, station.stage, false, tier.window,
                r.nextLong(), vol, 0, values, reagents, colour, tier.maxRarity.ordinal(),
                List.of(Component.translatable("screen.relicforge.workshop.practice")), true));
        return true;
    }

    /** The station tier's window, widened by brewing mastery (each widening named in {@code aids}). */
    private static double window(ServerPlayer player, WorkshopTier tier, List<Component> aids) {
        double window = tier.window;
        int mastery = AlchemyEvents.mastery(player);
        if (mastery > 0) {
            window *= 1 + mastery / 100.0;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.mastery", mastery));
        }
        return window;
    }

    /**
     * A brew carried to the Resonance Altar: true if the player holds one (handled here, whatever happened), false
     * to let the forge have the altar.
     */
    public static boolean useAltar(ServerPlayer player, BlockPos pos, BlockState state) {
        InteractionHand hand = vesselHand(player);
        // A forge workpiece in the main hand is the forge's business.
        if (hand == null || com.jams.relicforge.workshop.WorkpieceNbt.is(player.getMainHandItem())) return false;
        ItemStack stack = player.getItemInHand(hand);
        BrewState s = BrewVesselItem.read(stack);
        if (s.open != null) {
            PENDING.remove(player.getUUID());
            abandon(player, hand, stack, s, pos);
            return true;
        }
        if (s.next() != AlchemyStage.RESONANCE) {
            AlchemyStage next = s.next();
            tell(player, Component.translatable("message.relicforge.workshop.wrong_station",
                    Component.translatable(LabStation.blockKey(next == null ? AlchemyStage.SEAL : next))), ChatFormatting.YELLOW);
            return true;
        }
        if (Lab.athanorNear(player.level(), pos) == null) {
            tell(player, Component.translatable("message.relicforge.alchemy.no_athanor"), ChatFormatting.YELLOW);
            return true;
        }
        List<Component> aids = new ArrayList<>();
        double window = window(player, Workshop.tierAt(player.level(), pos), aids);
        PENDING.put(player.getUUID(), new Pending(pos.immutable(), AlchemyStage.RESONANCE, hand, player.level().getGameTime(), window));
        s.open = AlchemyStage.RESONANCE;
        BrewVesselItem.write(stack, s);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(pos, Stage.RESONANCE,
                hand == InteractionHand.OFF_HAND, window, s.seed, s.volatility, s.elements, List.of(), List.of(), 0,
                StageOpenPacket.BREW_JOB, s.rarity.ordinal(), aids, List.of(), false));
        return true;
    }

    /** Whether {@code player} has a brew stage open at {@code pos} (the altar's effects go through the forge's packet). */
    public static boolean pendingAt(UUID player, BlockPos pos) {
        Pending p = PENDING.get(player);
        return p != null && p.pos.equals(pos);
    }

    /** The altar's result for a brew: true if it was one (handled here), false for the forge's work. */
    public static boolean altarResult(ServerPlayer player, StageResultPacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || p.stage != AlchemyStage.RESONANCE || msg.stage() != Stage.RESONANCE || !p.pos.equals(msg.pos())) return false;
        InteractionHand hand = msg.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (hand != p.hand || !BrewVesselItem.is(stack)) return false;
        if (player.distanceToSqr(Vec3.atCenterOf(msg.pos())) > REACH_SQR) return true;
        BrewState s = BrewVesselItem.read(stack);
        if (s.next() != AlchemyStage.RESONANCE) return true;
        // As at the forge's altar: too soon to be real is turned down, merely quick is capped (rf310).
        long took = player.level().getGameTime() - p.openedAt;
        PENDING.remove(player.getUUID());
        if (!msg.skip() && !msg.disaster() && took < WorkshopService.ALTAR_LEAST / 4) {
            // rf487: not a free second try either; it counts as leaving the game.
            tell(player, Component.translatable("message.relicforge.workshop.rejected"), ChatFormatting.YELLOW);
            abandon(player, hand, stack, s, msg.pos());
            return true;
        }
        s.open = null;
        if (msg.skip()) {
            skip(player, hand, stack, s, msg.pos());
            return true;
        }
        if (msg.disaster()) {
            spill(player, hand, msg.pos());
            return true;
        }
        s.scores.put(AlchemyStage.RESONANCE, WorkshopService.plausible(clamp(msg.score()), took, WorkshopService.ALTAR_LEAST));
        BrewVesselItem.write(stack, s);
        stageDone(player, s, AlchemyStage.RESONANCE);
        return true;
    }

    // --- results ------------------------------------------------------------------------------

    public static void result(ServerPlayer player, LabResultPacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || p.stage != msg.stage()) return;
        InteractionHand hand = msg.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (hand != p.hand) return;
        if (player.distanceToSqr(Vec3.atCenterOf(msg.pos())) > REACH_SQR) return;
        if (!(player.level().getBlockState(msg.pos()).getBlock() instanceof LabStationBlock b) || b.station().stage != msg.stage()) return;
        ItemStack stack = player.getItemInHand(hand);
        if (!BrewVesselItem.is(stack)) return;
        BrewState s = BrewVesselItem.read(stack);
        if (s.next() != msg.stage()) return;
        long now = player.level().getGameTime();
        int least = switch (msg.stage()) {
            case GRIND -> GrindGame.leastTicks(s.fineness, p.window);
            case STEEP -> SteepGame.leastTicks(s.blooms.size());
            case DISTIL -> DistilGame.leastTicks();
            case SEAL -> SealGame.leastTicks();
            default -> 0;
        };
        // A quarter of the honest least, so a server running slow doesn't throw away a real result.
        PENDING.remove(player.getUUID());
        if (!msg.skip() && now - p.openedAt < least / 4) {
            // rf487: not a free second try either; it counts as leaving the game.
            tell(player, Component.translatable("message.relicforge.workshop.rejected"), ChatFormatting.YELLOW);
            abandon(player, hand, stack, s, msg.pos());
            return;
        }
        s.open = null;
        if (msg.skip()) {
            skip(player, hand, stack, s, msg.pos());
            return;
        }
        record(player, hand, stack, s, msg.pos(), msg.stage(), WorkshopService.plausible(clamp(msg.score()), now - p.openedAt, least), msg.aux());
        ServerLevel level = player.serverLevel();
        Vec3 c = Vec3.atCenterOf(msg.pos()).add(0, 0.6, 0);
        level.playSound(null, msg.pos(), SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.6f, 1.2f);
        com.jams.relicforge.workshop.StationFx.play(level, com.jams.relicforge.core.visual.StationMove.BREW, com.jams.relicforge.workshop.StationFx.colour(s.rarity), c);
    }

    /** Writes a lab stage's score on the brew (the seal also finishes it); {@code aux} as {@link LabResultPacket#aux}. */
    private static void record(ServerPlayer player, InteractionHand hand, ItemStack stack, BrewState s, BlockPos at, AlchemyStage stage,
                               double score, int aux) {
        s.scores.put(stage, score);
        switch (stage) {
            case GRIND -> s.scorched = aux != 0;
            case SEAL -> {
                s.form = Form.values()[Math.max(0, Math.min(Form.values().length - 1, aux))];
                finish(player, hand, s, at);
                return;
            }
            default -> {
            }
        }
        BrewVesselItem.write(stack, s);
        stageDone(player, s, stage);
    }

    // --- leaving a stage (rf487) ----------------------------------------------------------------

    /** The client closed a lab stage's game without a result: settle it now (see {@link #abandon}). */
    public static void leave(ServerPlayer player, LabLeavePacket msg) {
        leave(player, msg.pos(), msg.stage(), msg.offhand());
    }

    /** A brew's altar game closed without a result: true if it was a brew's (handled here), false for the forge's work. */
    public static boolean altarLeave(ServerPlayer player, com.jams.relicforge.network.StageLeavePacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || p.stage != AlchemyStage.RESONANCE || msg.stage() != Stage.RESONANCE || !p.pos.equals(msg.pos())) return false;
        leave(player, msg.pos(), AlchemyStage.RESONANCE, msg.offhand());
        return true;
    }

    private static void leave(ServerPlayer player, BlockPos pos, AlchemyStage stage, boolean offhand) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(pos) || p.stage != stage) return;
        PENDING.remove(player.getUUID());
        InteractionHand hand = offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);
        // Out of the hand, the brew keeps its open mark and is settled at the next station it's used on.
        if (hand != p.hand || !BrewVesselItem.is(stack)) return;
        BrewState s = BrewVesselItem.read(stack);
        if (s.open != stage) return;
        abandon(player, hand, stack, s, pos);
    }

    /**
     * Walking away from a lab stage's game counts, as at the forge (rf487, see {@code WorkshopService.abandon}): a carried
     * Phoenix Cinder burns and the stage can be played again (once per stage of a brew), else the stage scores nothing
     * (a seal left botched bottles a draught) and the brew moves on.
     */
    static void abandon(ServerPlayer player, InteractionHand hand, ItemStack stack, BrewState s, BlockPos at) {
        AlchemyStage stage = s.open;
        s.open = null;
        if (stage == null || stage != s.next()) {
            BrewVesselItem.write(stack, s);
            return;
        }
        if (!s.retried.contains(stage) && com.jams.relicforge.core.workshop.Cinders.worthSaving(s.rarity, false) && WorkshopService.burnCinder(player, at)) {
            s.retried.add(stage);
            BrewVesselItem.write(stack, s);
            return;
        }
        WorkshopService.botched(player, at);
        record(player, hand, stack, s, at, stage, 0, 0);
    }

    private static void stageDone(ServerPlayer player, BrewState s, AlchemyStage stage) {
        AlchemyStage next = s.next();
        tell(player, Component.translatable("message.relicforge.workshop.stage_done", Component.translatable("alchemy.relicforge.measure." + stage.id()),
                Math.round(s.score(stage) * 100) + "%", Component.translatable(LabStation.blockKey(next == null ? AlchemyStage.SEAL : next))),
                ChatFormatting.GOLD);
    }

    /** Skipped (accessibility): every stage left counts Plain, and it's bottled as a draught now. */
    private static void skip(ServerPlayer player, InteractionHand hand, ItemStack stack, BrewState s, BlockPos at) {
        s.skipped = true;
        for (AlchemyStage st : AlchemyStage.values()) s.scores.putIfAbsent(st, Grading.PLAIN);
        finish(player, hand, s, at);
    }

    /** The altar's rings collapsed: the brew is lost. */
    private static void spill(ServerPlayer player, InteractionHand hand, BlockPos at) {
        ServerLevel level = player.serverLevel();
        player.setItemInHand(hand, ItemStack.EMPTY);
        Vec3 c = Vec3.atCenterOf(at).add(0, 0.6, 0);
        level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1f, 0.7f);
        level.playSound(null, at, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.8f, 1f);
com.jams.relicforge.workshop.StationFx.play(level, com.jams.relicforge.core.visual.StationMove.SPILL, 0, c); // P4: the spill says it; no chat
    }

    /** Sealed: the vessel becomes its flasks. */
    static void finish(ServerPlayer player, InteractionHand hand, BrewState s, BlockPos at) {
        ServerLevel level = player.serverLevel();
        Brew brew = Brewing.finish(s);
        Brewing.Outcome o = Brewing.grade(s);
        ItemStack flasks = FlaskItem.of(brew, level.getGameTime());
        flasks.setCount(Math.min(flasks.getMaxStackSize(), Brewing.flasks(s)));
        com.jams.relicforge.secret.DeepSeals.brew(player, s.reagents, flasks, at);   // secrets: the hidden brew
        player.setItemInHand(hand, flasks);
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/first_brew");
        if (brew.form() == Form.SPLASH) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/splash_oil", "splash");
        if (brew.form() == Form.OIL) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/splash_oil", "oil");
        if (!s.skipped) StatService.award(player, Math.max(1, Grading.xp(o.rarity(), o.quality()) / 2)); // rf396: skips pay no XP
        if (!s.skipped) AlchemyEvents.brewed(player);
        com.jams.relicforge.blight.LedgerErrands.brewed(player, brew); // rf234

        Vec3 c = Vec3.atCenterOf(at).add(0, 0.7, 0);
        level.playSound(null, at, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1f, 1f);
        level.playSound(null, at, o.quality().ordinal() >= Quality.MASTERWORK.ordinal() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.8f, 1.2f);
com.jams.relicforge.workshop.StationFx.play(level, com.jams.relicforge.core.visual.StationMove.BREW_FINISH, com.jams.relicforge.workshop.StationFx.colour(o.rarity()), c, c, o.quality().ordinal());

        // P4: the results card shows the grade and the flasks land in hand, so only a rank change or a Perfect gets a banner.
        if (o.rarity() != s.rarity) {
            boolean rose = o.rarity().ordinal() > s.rarity.ordinal();
            com.jams.relicforge.juice.Juice.banner(player, BrewText.name(brew), Component.translatable(rose
                    ? "message.relicforge.workshop.promoted" : "message.relicforge.workshop.partial",
                    Component.translatable("rarity.relicforge." + o.rarity().id())), rose ? 0xFFC860 : 0xB8A890, "banner");
        } else if (o.quality() == Quality.PERFECT) {
            com.jams.relicforge.juice.Juice.banner(player, BrewText.name(brew), Component.translatable("artifact.relicforge.quality.perfect"), 0xFFC860, "banner");
        }
    }

    public static void forget(UUID player) {
        PENDING.remove(player);
    }

    // --- helpers --------------------------------------------------------------------------------

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    private static void give(ServerPlayer player, ItemStack s) {
        if (!player.getInventory().add(s)) player.drop(s, false);
    }

    private static void tell(ServerPlayer player, Component message, ChatFormatting color) {
        player.displayClientMessage(message.copy().withStyle(color), true);
    }

    /** Using a station empty-handed: what it is, its tier, what it does and how to upgrade it, on a plaque (P4; was chat). */
    private static void info(ServerPlayer player, LabStation station, WorkshopTier tier) {
        StationTier st = StationTier.of(tier);
        com.jams.relicforge.juice.Juice.plaque(player, WorkshopService.stationTitle(Component.translatable("block.relicforge." + station.id()),
                Component.translatable("workshop.relicforge.tier." + tier.id())),
                WorkshopService.stationLine(Component.translatable("alchemy.relicforge.station." + station.id() + ".info"),
                        st == StationTier.RESONANT ? null : Component.translatable(st == StationTier.CRUDE
                                ? "workshop.relicforge.station.upgrade.crude" : "workshop.relicforge.station.upgrade.tempered")), 0xB08A48);
    }
}
