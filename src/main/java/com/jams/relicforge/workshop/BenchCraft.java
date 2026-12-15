package com.jams.relicforge.workshop;

import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.workshop.FacetGame;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.WireGame;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageLeavePacket;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forging rework step 4: the benches' own crafts, played without a workpiece. Use the Jeweller's Bench holding a rough
 * gem to cut it ({@link FacetGame#gem}), or the Wire Bench holding an ingot to draw it into wire ({@link WireGame}).
 * The gem or ingot is taken when the game opens; leaving the game wastes it (as leaving a stage botches it, rf486).
 * What comes out is a fitting ({@link BenchFittings}): a cut gem, or a spool of wire.
 */
public final class BenchCraft {
    private BenchCraft() {}

    public static final String GEM = "@gem", WIRE = "@wire";

    /** {@code rig}: the bench as built when the game opened (expandable stations, E8), so the replay plays the same bench. */
    private record Pending(BlockPos pos, Stage stage, String material, long seed, int level, double window, long openedAt,
                           com.jams.relicforge.core.workshop.Rig rig, com.jams.relicforge.core.assembly.Makes make) {}

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    /** The gem a stack is, by id ("diamond", "emerald", "amethyst", "lapis", "quartz", "prismarine"), or null. */
    @Nullable
    public static String gem(ItemStack s) {
        if (s.is(Items.DIAMOND)) return "diamond";
        if (s.is(Items.EMERALD)) return "emerald";
        if (s.is(Items.AMETHYST_SHARD)) return "amethyst";
        if (s.is(Items.LAPIS_LAZULI)) return "lapis";
        if (s.is(Items.QUARTZ)) return "quartz";
        if (s.is(Items.PRISMARINE_CRYSTALS)) return "prismarine";
        return null;
    }

    /** The metal a stack draws into ("copper", "gold", "iron", "lattice"), or null. */
    @Nullable
    public static String metal(ItemStack s) {
        if (s.is(Items.COPPER_INGOT) || com.jams.relicforge.city.goods.CityGoods.is(s, "copper_wire")) return "copper";   // thread D: wire stands in
        if (s.is(Items.GOLD_INGOT)) return "gold";
        if (s.is(Items.IRON_INGOT)) return "iron";
        if (s.is(ModItems.LATTICE_INGOT.get())) return "lattice";
        return null;
    }

    /** How many faces a gem is cut with: three, four for a diamond or emerald. */
    public static int faces(String gem) {
        return "diamond".equals(gem) || "emerald".equals(gem) ? 4 : 3;
    }

    /**
     * The bench's own craft for what the player holds, if any. True when it was handled (a game opened, or a refusal
     * told); false when the player holds nothing the bench crafts, so the station's usual use goes on.
     */
    public static boolean use(ServerPlayer player, BlockPos pos, Station station) {
        ItemStack held = player.getMainHandItem();
        String material = material(station, held);
        if (material == null) return false;
        PENDING.remove(player.getUUID());
        // Assemblies (Q16-Q18 A): what to make first: the fitting in a shape, or a component (a sight here, a pump or
        // drive there). The gem or ingot is taken only once the game opens.
        Components.choose(player, station, List.of(station == Station.JEWELLERS_BENCH
                        ? com.jams.relicforge.core.workshop.FittingSlot.GEM : com.jams.relicforge.core.workshop.FittingSlot.INLAY),
                make -> {
                    ItemStack now = player.getMainHandItem();
                    if (!Components.near(player, pos) || !material.equals(material(station, now))) return;
                    open(player, pos, station, now, material, make);
                });
        return true;
    }

    @Nullable
    private static String material(Station station, ItemStack held) {
        return station == Station.JEWELLERS_BENCH ? gem(held) : station == Station.WIRE_BENCH ? metal(held) : null;
    }

    private static void open(ServerPlayer player, BlockPos pos, Station station, ItemStack held, String material,
                             com.jams.relicforge.core.assembly.Makes make) {
        int level = Math.max(1, Stations.level(player.level(), pos));
        double window = StationLevel.window(level);
        Stage stage = station == Station.JEWELLERS_BENCH ? Stage.FACET : Stage.DRAW;
        long seed = new SeededRandom(Seeds.combine(player.level().getGameTime(), player.getUUID().getLeastSignificantBits())).nextLong();
        if (!player.isCreative()) held.shrink(1);
        com.jams.relicforge.core.workshop.Rig rig = Stations.rig(player.level(), pos);
        PENDING.put(player.getUUID(), new Pending(pos.immutable(), stage, material, seed, level, window, player.level().getGameTime(), rig, make));
        List<String> options = List.of(stage == Stage.FACET ? GEM : WIRE, String.valueOf(level), material, make.encode());
        List<List<StageOpenPacket.Choice>> choices = stage == Stage.FACET ? List.of(gemFaces(material)) : List.of();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(pos, stage, false, window, seed, 0,
                List.of(), options, choices, 0, 0, 0, List.of(), List.of(), false, "none", rig.station().isEmpty() ? "" : rig.encode()));
    }

    /** A gem's faces as the facet screen takes them: plain faces, none to recut. */
    private static List<StageOpenPacket.Choice> gemFaces(String gem) {
        java.util.ArrayList<StageOpenPacket.Choice> out = new java.util.ArrayList<>();
        for (int i = 0; i < faces(gem); i++) out.add(new StageOpenPacket.Choice("0", Component.empty(), "gem"));
        return out;
    }

    /** A result for one of the benches' crafts: true if it was one (handled here), false if it's a workpiece's. */
    public static boolean result(ServerPlayer player, StageResultPacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || p.stage != msg.stage()) return false;
        PENDING.remove(player.getUUID());
        if (player.distanceToSqr(Vec3.atCenterOf(msg.pos())) > 64) return true;
        long took = player.level().getGameTime() - p.openedAt;
        double score;
        String kind;
        int dies = 0, spools = 1;
        if (p.stage == Stage.FACET) {
            int n = faces(p.material);
            if (took < FacetGame.least(n) / 4) return true; // not an honest cut: the gem is lost
            FacetGame.Lapidary bench = FacetGame.Lapidary.of(p.rig, p.level);
            FacetGame narrow = FacetGame.replay(p.seed, p.level, p.window, new boolean[n], bench, msg.runes());
            FacetGame wide = FacetGame.replay(p.seed, p.level, p.window * 2, new boolean[n], bench, msg.runes());
            score = narrow.done() ? Math.max(narrow.score(), Math.min(msg.score(), wide.score())) : 0;
            kind = GEM;
        } else {
            WireGame.Drawbench bench = WireGame.Drawbench.of(p.rig, p.level);
            WireGame narrow = WireGame.replay(p.seed, p.level, p.window, bench, msg.runes());
            WireGame wide = WireGame.replay(p.seed, p.level, p.window * 2, bench, msg.runes());
            dies = bench.dies();
            spools = bench.spools();
            if (took < narrow.ticks() / 4) return true;
            score = Math.max(narrow.score(), Math.min(msg.score(), wide.score()));
            kind = WIRE;
        }
        if (msg.disaster() || msg.skip()) score = msg.skip() ? 0.42 : 0;
        ServerLevel level = player.serverLevel();
        String maker = player.getGameProfile().getName();
        if (p.make != null && p.make.isPart()) {
            // a component: one, whatever the bench's run (a sight from the gem, a pump or drive from the drawn wire)
            ItemStack made = Components.made(p.make, kind.equals(GEM) ? BenchFittings.gemItem(p.material) : BenchFittings.metalItem(p.material),
                    score, p.level, maker);
            if (!player.getInventory().add(made)) player.drop(made, false);
            level.playSound(null, p.pos, kind.equals(GEM) ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8f, 1.0f);
            return true;
        }
        String shape = p.make == null ? "" : p.make.shape();
        for (int i = 0; i < spools; i++) {
            ItemStack made = kind.equals(GEM) ? BenchFittings.gem(p.material, score, shape, maker) : BenchFittings.wire(p.material, score, dies, shape, maker);
            if (made.isEmpty()) return true;
            if (!player.getInventory().add(made)) player.drop(made, false);
        }
        level.playSound(null, p.pos, kind.equals(GEM) ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8f, 1.2f);
        return true;
    }

    /** The game was left: the gem or ingot is wasted (true if it was one of the benches' crafts). */
    public static boolean leave(ServerPlayer player, StageLeavePacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || p.stage != msg.stage()) return false;
        PENDING.remove(player.getUUID());
        WorkshopService.botched(player, p.pos);
        return true;
    }

    public static void logout(ServerPlayer player) {
        PENDING.remove(player.getUUID());
    }
}
