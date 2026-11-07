package com.jams.relicforge.alchemy;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.block.AthanorBlock;
import com.jams.relicforge.block.LabStation;
import com.jams.relicforge.block.LabStationBlock;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.block.WorkshopStationBlock;
import com.jams.relicforge.core.alchemy.BrewPlan;
import com.jams.relicforge.core.alchemy.Reagent;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.workshop.Workshop;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Finds an alchemy lab (rf113): the Athanor and the nearest of each lab station within {@link Workshop#RADIUS}
 * blocks of it, plus the forge's Resonance Altar for brews of two or more elements. The lab's tier is its weakest
 * block among those the brew needs. Also reads items as reagents.
 */
public final class Lab {
    private Lab() {}

    /** Bit for the Resonance Altar in {@link Scan#mask()}, after the four lab stations. */
    public static final int ALTAR_BIT = 1 << 4;

    public record Scan(BlockPos athanor, WorkshopTier athanorTier, Map<LabStation, BlockPos> stations, Map<LabStation, WorkshopTier> tiers,
                       @Nullable BlockPos altar, WorkshopTier altarTier) {
        public boolean has(LabStation s) {
            return stations.containsKey(s);
        }

        /** Bits 0..3 the Mortar..Sealing Bench, bit 4 the Resonance Altar. */
        public int mask() {
            int m = 0;
            for (LabStation s : LabStation.values()) if (s != LabStation.ATHANOR && has(s)) m |= 1 << (s.ordinal() - 1);
            if (altar != null) m |= ALTAR_BIT;
            return m;
        }

        public WorkshopTier tier(boolean resonance) {
            WorkshopTier t = athanorTier;
            for (WorkshopTier st : tiers.values()) if (st.ordinal() < t.ordinal()) t = st;
            if (resonance && altar != null && altarTier.ordinal() < t.ordinal()) t = altarTier;
            return t;
        }

        public boolean complete(boolean resonance) {
            for (LabStation s : LabStation.values()) if (s != LabStation.ATHANOR && !has(s)) return false;
            return !resonance || altar != null;
        }
    }

    public static Scan scan(Level level, BlockPos athanor) {
        int r = Workshop.RADIUS;
        Map<LabStation, BlockPos> found = new EnumMap<>(LabStation.class);
        Map<LabStation, WorkshopTier> tiers = new EnumMap<>(LabStation.class);
        Map<LabStation, Double> best = new EnumMap<>(LabStation.class);
        BlockPos altar = null;
        double altarBest = Double.MAX_VALUE;
        WorkshopTier altarTier = WorkshopTier.CRUDE;
        for (BlockPos p : BlockPos.betweenClosed(athanor.offset(-r, -r, -r), athanor.offset(r, r, r))) {
            BlockState st = level.getBlockState(p);
            double d = p.distSqr(athanor);
            if (st.getBlock() instanceof LabStationBlock b) {
                if (d < best.getOrDefault(b.station(), Double.MAX_VALUE)) {
                    best.put(b.station(), d);
                    found.put(b.station(), p.immutable());
                    tiers.put(b.station(), st.getValue(StationTier.PROPERTY).tier);
                }
            } else if (st.getBlock() instanceof WorkshopStationBlock b && b.station() == Station.RESONANCE_ALTAR && d < altarBest) {
                altarBest = d;
                altar = p.immutable();
                altarTier = null; // rf750: read from the altar's structure below
            }
        }
        if (altar != null) altarTier = Workshop.tierAt(level, altar);
        return new Scan(athanor.immutable(), Workshop.tierAt(level, athanor), found, tiers, altar, altarTier == null ? WorkshopTier.CRUDE : altarTier);
    }

    /** The nearest Athanor within reach of a station, or null. */
    @Nullable
    public static BlockPos athanorNear(Level level, BlockPos station) {
        int r = Workshop.RADIUS;
        BlockPos out = null;
        double best = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(station.offset(-r, -r, -r), station.offset(r, r, r))) {
            if (level.getBlockState(p).getBlock() instanceof AthanorBlock && p.distSqr(station) < best) {
                best = p.distSqr(station);
                out = p.immutable();
            }
        }
        return out;
    }

    // --- reagents ------------------------------------------------------------------------------

    /** The reagent an item is: a relic shard is an essence of its element and rank; others by the datapack. */
    public static Optional<Reagent> reagent(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        Optional<com.jams.relicforge.core.relic.Rarity> rank = RelicShardItem.rarity(stack);
        if (rank.isPresent()) {
            TreeSet<String> affinity = new TreeSet<>(RelicShardItem.affinity(stack));
            return Optional.of(Reagent.essence(affinity.isEmpty() ? "" : affinity.first(), rank.get()));
        }
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key == null ? Optional.empty() : Optional.ofNullable(RelicContent.reagents().forItem(key.toString()));
    }

    /** Whether an item can go in the Athanor's reagent slots. */
    public static boolean isReagent(ItemStack stack) {
        return reagent(stack).isPresent();
    }

    /** The plan for a set of slots and bottles, as both sides read it. */
    public static BrewPlan plan(List<ItemStack> slots, int bottles, WorkshopTier tier) {
        List<BrewPlan.Input> inputs = new ArrayList<>();
        for (ItemStack s : slots) {
            if (s.isEmpty()) continue;
            inputs.add(new BrewPlan.Input(reagent(s).orElse(null), s.getCount()));
        }
        return BrewPlan.of(inputs, bottles, tier);
    }
}
