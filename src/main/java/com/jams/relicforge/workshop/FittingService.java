package com.jams.relicforge.workshop;

import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.visual.StationMove;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.LatheGame;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.StitchGame;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.item.FittingItem;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageLeavePacket;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import com.jams.relicforge.core.random.Seeds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * rf753 (forging rework step 3): the fitting stations. The Lathe turns a blank (planks, a log, a bone or an ingot) into a
 * guard, grip, pommel, haft or bezel; the Stitching Frame sews leather or wool (and a length of string) into a wrap,
 * padding or straps. Each is a short game ({@link LatheGame}, {@link StitchGame}) whose log the server replays; the blank
 * is spent when the result comes back, so walking away costs nothing. The Fitter's Bench joins the best fittings the smith
 * carries to a finished head ({@link #fit}).
 */
public final class FittingService {
    private FittingService() {}

    public static final String TAG = "@fit";
    /** An honest fitting game takes at least this long. */
    static final int LEAST = 100;
    private static final double REACH_SQR = 8 * 8;

    private record Job(BlockPos pos, Station station, String material, InteractionHand hand, int level, double window, long seed, long openedAt,
                       com.jams.relicforge.core.workshop.Rig rig) {}

    private static final Map<UUID, Job> PENDING = new HashMap<>();

    /** The slots a station turns or sews. */
    public static List<FittingSlot> makes(Station station) {
        return switch (station) {
            case LATHE -> List.of(FittingSlot.GRIP, FittingSlot.HAFT, FittingSlot.GUARD, FittingSlot.POMMEL, FittingSlot.BEZEL);
            case STITCHING_FRAME -> List.of(FittingSlot.WRAP, FittingSlot.PADDING, FittingSlot.STRAPS);
            default -> List.of();
        };
    }

    /** Whether {@code s} is a blank this station works. */
    public static boolean blank(Station station, ItemStack s) {
        if (s.isEmpty()) return false;
        return switch (station) {
            case LATHE -> s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS) || s.is(Items.BONE) || s.is(Tags.Items.INGOTS);
            case STITCHING_FRAME -> s.is(Items.LEATHER) || s.is(ItemTags.WOOL) || s.is(Items.RABBIT_HIDE)
                    || com.jams.relicforge.city.goods.CityGoods.is(s, "rubber_tubing");   // thread D: sewn as leather
            default -> false;
        };
    }

    /**
     * A use of a fitting station or the Fitter's Bench: true if it was handled here (a blank or a work in hand), false to
     * let the station's plaque show.
     */
    public static boolean use(ServerPlayer player, BlockPos pos, Station station) {
        if (station == Station.FITTERS_BENCH) {
            // Assemblies step 3: the Assembly Bench's screen; sneaking keeps the quick fit (best fittings, no gestures).
            if (!player.isShiftKeyDown() && AssemblyBench.open(player, pos)) return true;
            return fit(player, pos);
        }
        if (station.stage != Stage.FIT) return false;
        InteractionHand hand = blank(station, player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : blank(station, player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        if (hand == null) return false;
        if (station == Station.STITCHING_FRAME && !player.isCreative() && !has(player, Items.STRING)) {
            WorkshopService.refuseShared(player, Component.translatable("workshop.relicforge.fit.no_thread"));
            return true;
        }
        // Assemblies (Q16-Q18 A): the smith picks what to make first: a fitting and its shape, or a component, its
        // variant and its mount. The game is the one for that shape of work.
        final InteractionHand h = hand;
        Components.choose(player, station, makes(station), make -> {
            if (!Components.near(player, pos) || !blank(station, player.getItemInHand(h))) return;
            open(player, pos, station, h, make);
        });
        return true;
    }

    private static void open(ServerPlayer player, BlockPos pos, Station station, InteractionHand hand, com.jams.relicforge.core.assembly.Makes make) {
        ServerLevel level = player.serverLevel();
        int lvl = Math.max(1, Stations.level(level, pos));
        double window = StationLevel.window(lvl);
        List<Component> aids = new ArrayList<>();
        int mastery = WorkshopEvents.mastery(player);
        if (mastery > 0) {
            window *= 1 + mastery / 100.0;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.mastery", mastery));
        }
        ItemStack blank = player.getItemInHand(hand);
        var id = ForgeRegistries.ITEMS.getKey(blank.getItem());
        String material = id == null ? "" : id.toString();
        if (com.jams.relicforge.city.goods.CityGoods.is(blank, "rubber_tubing")) material = "minecraft:leather";
        long seed = Seeds.combine(level.getRandom().nextLong(), Seeds.combine(level.getGameTime(), player.getUUID().getLeastSignificantBits()));
        com.jams.relicforge.core.workshop.Rig rig = Stations.rig(level, pos);
        // Co-op: a partner crouched at the lathe works its treadle, at the frame holds the work taut (when those aren't built).
        boolean lathe = station == Station.LATHE;
        String stands = lathe ? "treadle" : "loom";
        if (!rig.station().isEmpty() && !rig.has(stands) && (lathe || station == Station.STITCHING_FRAME)) {
            net.minecraft.server.level.ServerPlayer helper = Coop.partner(player, pos);
            if (helper != null) {
                rig = rig.with(com.jams.relicforge.core.workshop.Rig.PARTNER, 1);
                aids.add(Component.translatable(lathe ? "screen.relicforge.workshop.aid.treadle" : "screen.relicforge.workshop.aid.taut", helper.getDisplayName()));
            }
        }
        PENDING.put(player.getUUID(), new Job(pos.immutable(), station, material, hand, lvl, window, seed, level.getGameTime(), rig));
        List<String> options = new ArrayList<>();
        options.add(TAG);
        options.add(station.id());
        options.add(String.valueOf(lvl));
        options.add(material);
        options.add(make.encode());
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(pos, Stage.FIT, hand == InteractionHand.OFF_HAND,
                window, seed, 0, List.of(), options, List.of(), 1.0, JobKind.ARTIFACT.ordinal(), Rarity.COMMON.ordinal(), aids, List.of(), false,
                "none", rig.station().isEmpty() ? "" : rig.encode()));
    }

    public static void result(ServerPlayer player, StageResultPacket msg) {
        Job j = PENDING.get(player.getUUID());
        if (j == null || !j.pos.equals(msg.pos())) return;
        PENDING.remove(player.getUUID());
        if (player.distanceToSqr(Vec3.atCenterOf(msg.pos())) > REACH_SQR) return;
        com.jams.relicforge.core.assembly.Makes make = com.jams.relicforge.core.assembly.Makes.decode(msg.lean());
        if (make == null || !make.madeAt(j.station.id(), makes(j.station))) return;
        FittingSlot slot = make.game(); // the game's part: the fitting itself, or the shape of work a component turns like
        ItemStack blank = player.getItemInHand(j.hand);
        var id = ForgeRegistries.ITEMS.getKey(blank.getItem());
        if (!blank(j.station, blank) || id == null || !id.toString().equals(j.material)) return;
        ServerLevel level = player.serverLevel();
        long took = level.getGameTime() - j.openedAt;
        double quality;
        if (msg.skip()) {
            quality = Grading.PLAIN;
        } else {
            if (took < LEAST / 4) {
                WorkshopService.refuseShared(player, Component.translatable("message.relicforge.workshop.rejected"));
                return;
            }
            double narrow, wide;
            if (j.station == Station.LATHE) {
                // Expandable stations: the lathe as built; a part longer than its bed can't have been turned on it.
                LatheGame.Turner turner = LatheGame.Turner.of(j.rig, j.level);
                if (!turner.fits(slot)) return;
                narrow = LatheGame.replay(j.seed, slot, turner, j.window, msg.runes()).score();
                wide = LatheGame.replay(j.seed, slot, turner, j.window * 2, msg.runes()).score();
            } else {
                StitchGame.Frame frame = StitchGame.Frame.of(j.rig, j.level);
                narrow = StitchGame.replay(frame, j.window, msg.runes()).score();
                wide = StitchGame.replay(frame, j.window * 2, msg.runes()).score();
            }
            double score = Math.max(0, Math.min(1, msg.score()));
            quality = WorkshopService.plausible(Math.max(narrow, Math.min(score, wide)), took, LEAST);
        }
        if (!player.isCreative()) {
            blank.shrink(1);
            if (j.station == Station.STITCHING_FRAME) take(player, Items.STRING);
        }
        String maker = player.getGameProfile().getName();
        ItemStack made = make.isPart() ? Components.made(make, j.material, quality, j.level, maker)
                : FittingItem.create(new Fitting(slot, j.material, "", quality, make.shape(), maker));
        if (!player.getInventory().add(made)) player.drop(made, false);
        Vec3 c = Vec3.atCenterOf(j.pos);
        level.playSound(null, j.pos, j.station == Station.LATHE ? SoundEvents.AXE_STRIP : SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.8f, 1.1f);
        StationFx.play(level, quality >= Grading.PERFECT ? StationMove.STRIKE_PERFECT : StationMove.STRIKE_GOOD, StationFx.colour(null), c.add(0, 0.5, 0));
    }

    public static void leave(ServerPlayer player, StageLeavePacket msg) {
        Job j = PENDING.get(player.getUUID());
        if (j != null && j.pos.equals(msg.pos())) PENDING.remove(player.getUUID());
    }

    public static void forget(UUID player) {
        PENDING.remove(player);
    }

    // --- the Fitter's Bench -----------------------------------------------------------------------

    /** The slots a work takes fittings in now: a cast head once finished (before the Soul Font binds it), else none. */
    public static List<FittingSlot> slots(WorkState w) {
        if (w.cast() && w.next() == Stage.SOUL) return FittingSlot.of(ArtifactKind.byId(w.lean));
        // Relic forging rework (R11 A): a relic cast takes its bezel, lens and coil once faceted, before its runes.
        if (w.relicCast() && w.next() == Stage.INSCRIBE) return FittingSlot.RELIC;
        return List.of();
    }

    /**
     * The Fitter's Bench, used holding a work: each of its slots takes the best fitting of that slot the smith carries,
     * if it beats what's there (a replaced fitting comes back). A short snap and bind, not a game.
     */
    public static boolean fit(ServerPlayer player, BlockPos pos) {
        InteractionHand hand = WorkpieceNbt.is(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : WorkpieceNbt.is(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        if (hand == null) return refitRelic(player, pos);
        ItemStack stack = player.getItemInHand(hand);
        WorkState w = WorkpieceNbt.read(stack);
        List<FittingSlot> slots = slots(w);
        if (slots.isEmpty()) {
            WorkshopService.refuseShared(player, Component.translatable("workshop.relicforge.fit.not_now"));
            return true;
        }
        // Expandable stations: the bench sets as many fittings at once as it is long, and only with a vise can it take a
        // set fitting back out for a better one.
        com.jams.relicforge.core.workshop.Rig rig = Stations.rig(player.level(), pos);
        int room = rig.station().isEmpty() ? slots.size() : Math.max(1, rig.size());
        boolean vise = rig.station().isEmpty() || rig.has("vise");
        int joined = 0;
        for (FittingSlot slot : slots) {
            if (joined >= room) break;
            int best = bestIn(player, slot);
            if (best < 0) continue;
            ItemStack s = player.getInventory().getItem(best);
            Fitting f = com.jams.relicforge.core.workshop.RelicFittings.as(slot, FittingItem.read(s));
            Fitting there = null;
            for (Fitting x : w.fittings) if (x.slot() == slot) there = x;
            if (f == null || there != null && (!vise || there.quality() >= f.quality())) continue;
            player.getInventory().removeItem(best, 1);
            Fitting old = w.fit(f);
            if (old != null) {
                ItemStack back = FittingItem.create(old);
                if (!player.getInventory().add(back)) player.drop(back, false);
            }
            joined++;
        }
        if (joined == 0) {
            WorkshopService.refuseShared(player, Component.translatable("workshop.relicforge.fit.none"));
            return true;
        }
        WorkpieceNbt.write(stack, w);
        ServerLevel level = player.serverLevel();
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8f, 1.2f);
        level.playSound(null, pos, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 0.7f, 0.9f);
        StationFx.play(level, StationMove.STRIKE_GOOD, StationFx.colour(w.rarity), Vec3.atCenterOf(pos).add(0, 0.6, 0));
        player.displayClientMessage(Component.translatable("workshop.relicforge.fit.joined", joined).withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    /**
     * Relic forging rework (R11 A): a finished relic held at the Fitter's Bench takes better fittings than it has; the
     * old one breaks coming out. False when the smith holds no relic.
     */
    private static boolean refitRelic(ServerPlayer player, BlockPos pos) {
        ItemStack relic = player.getMainHandItem();
        if (com.jams.relicforge.item.RelicNbt.fromStack(relic).isEmpty() || relic.getCount() != 1) return false;
        List<Fitting> have = new ArrayList<>(com.jams.relicforge.item.RelicFittingNbt.read(relic));
        int joined = 0;
        for (FittingSlot slot : FittingSlot.RELIC) {
            int best = bestIn(player, slot);
            if (best < 0) continue;
            Fitting f = com.jams.relicforge.core.workshop.RelicFittings.as(slot, FittingItem.read(player.getInventory().getItem(best)));
            Fitting there = null;
            for (Fitting x : have) if (x.slot() == slot) there = x;
            if (f == null || there != null && there.quality() >= f.quality()) continue;
            player.getInventory().removeItem(best, 1);
            have.remove(there);
            have.add(f);
            joined++;
        }
        if (joined == 0) {
            WorkshopService.refuseShared(player, Component.translatable("workshop.relicforge.fit.none"));
            return true;
        }
        com.jams.relicforge.item.RelicFittingNbt.write(relic, have);
        ServerLevel level = player.serverLevel();
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8f, 1.2f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.3f);
        StationFx.play(level, StationMove.STRIKE_GOOD, StationFx.colour(null), Vec3.atCenterOf(pos).add(0, 0.6, 0));
        player.displayClientMessage(Component.translatable("workshop.relicforge.fit.joined", joined).withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    /** The inventory slot of the best fitting for {@code slot} (for a relic's, the gear kind its bench also makes), or -1. */
    private static int bestIn(ServerPlayer player, FittingSlot slot) {
        int best = -1;
        double q = -1;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            Fitting f = com.jams.relicforge.core.workshop.RelicFittings.as(slot, FittingItem.read(player.getInventory().getItem(i)));
            if (f != null && f.slot() == slot && f.quality() > q) {
                q = f.quality();
                best = i;
            }
        }
        return best;
    }

    private static boolean has(ServerPlayer player, net.minecraft.world.item.Item item) {
        for (ItemStack s : player.getInventory().items) if (s.is(item)) return true;
        return false;
    }

    private static void take(ServerPlayer player, net.minecraft.world.item.Item item) {
        for (ItemStack s : player.getInventory().items) {
            if (s.is(item)) {
                s.shrink(1);
                return;
            }
        }
    }

    @Nullable
    static Job pending(UUID player) {
        return PENDING.get(player);
    }
}
