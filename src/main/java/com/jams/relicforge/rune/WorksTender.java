package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritHeat;
import com.jams.relicforge.core.rune.works.WritStone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Tender at work (design automation/writ-language, "The Tender"): its quill's hand is a fault on a writ-language writ in
 * range instead of a stack. Take seeks the worst fault left (cracked, then hottest, then weathering copper), or with a
 * numeral the worst of one kind (I cracked, II hot, III copper); Is reads it
 * against a Hot, Cracked or Copper mark; Deed I mends it (recuts a cracked glyph along its carver's own stroke, waxes
 * copper), Deed II cools a hot one; Give lets it go. Each fix costs Mana and one of the charges a relic shard from its
 * Intake buys. A mote crosses from the Tender to the fault as it's fixed.
 */
final class WorksTender {
    private WorksTender() {}

    static final String CRACKED = "cracked", HOT = "hot", COPPER = "copper";

    /** One fault: the module whose writ it's on, the cell, what's wrong, how hot it is, how far off. */
    record Fault(WorksRuntime.Node target, long cell, String kind, int heat, double distance) {
        int rank() {
            return kind.equals(CRACKED) ? 1000 : kind.equals(HOT) ? 100 + heat : 10;
        }
    }

    /** How far a Tender of {@code tier} tends (doubled for a Water Tender's Cool). */
    static int reach(int tier) {
        return tier >= 2 ? WorksRules.TENDER_REACH_RESONANT : WorksRules.TENDER_REACH;
    }

    static final class Machine implements Quill.Machine<Fault> {
        final WorksRuntime.Cycle c;
        final WorksRuntime.Node n;
        final WorksRuntime.Work w;
        final ModuleState m;
        final int reach;
        /** Faults in range not yet taken this cycle, worst first. */
        final List<Fault> left = new ArrayList<>();

        Machine(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w) {
            this.c = c;
            this.n = n;
            this.w = w;
            this.m = n.ins.module;
            this.reach = reach(m.shape.tier());
            seek();
        }

        /** Every fault on the writ-language writs in range (twice as far for a Water Tender, whose Cool reaches further). */
        private void seek() {
            double far = reach * ("water".equals(n.element) ? 2 : 1);
            Vec3 here = n.pos.getCenter();
            for (WorksRuntime.Node t : c.modules) {
                Writ wr = t.ins.writ;
                if (t == n || wr == null || !wr.lang || t.ins.module == null) continue;
                // Only its carver's writs and their Crew's.
                if (!n.ins.owner.equals(t.ins.owner) && !com.jams.relicforge.party.Crews.of(c.level.getServer()).same(n.ins.owner, t.ins.owner)) continue;
                Map<BlockPos, String> ids = new HashMap<>();
                for (long k : wr.cells.keySet()) {
                    BlockPos p = wr.pos(WritGrid.spot(k));
                    double d = Math.sqrt(p.distToCenterSqr(here));
                    if (d > far) continue;
                    String id = ids.computeIfAbsent(p, x -> String.valueOf(ForgeRegistries.BLOCKS.getKey(c.level.getBlockState(x).getBlock())));
                    WritStone stone = WritStone.of(id);
                    if (stone.everlasting()) continue; // obsidian never needs tending
                    if (wr.cracked.contains(k)) left.add(new Fault(t, k, CRACKED, 0, d));
                    else {
                        int heat = heat(t.ins.module.writHeat, wr, k);
                        if (heat > WritStone.GLOW) left.add(new Fault(t, k, HOT, heat, d));
                        else if (net.minecraft.world.item.HoneycombItem.getWaxed(c.level.getBlockState(p)).isPresent()) left.add(new Fault(t, k, COPPER, 0, d));
                    }
                }
            }
            left.sort((a, b) -> a.rank() != b.rank() ? Integer.compare(b.rank(), a.rank()) : Double.compare(a.distance(), b.distance()));
        }

        /** A cell's heat this cycle; a great glyph's is its hottest cell's. */
        private static int heat(WritHeat.Result r, Writ wr, long k) {
            if (!wr.great.contains(k)) return r.heat().getOrDefault(k, 0);
            int most = 0;
            for (long u : com.jams.relicforge.core.rune.works.WritJoins.cellsOf(k)) most = Math.max(most, r.heat().getOrDefault(u, 0));
            return most;
        }

        @Override
        public int waiting() {
            return left.size();
        }

        @Override
        public Fault take(int port) {
            // Seek: Take alone takes the worst fault left; Take I, II or III the worst cracked, hot or weathering one.
            String want = port == 1 ? CRACKED : port == 2 ? HOT : port == 3 ? COPPER : null;
            for (int i = 0; i < left.size(); i++) if (want == null || left.get(i).kind().equals(want)) return left.remove(i);
            return null;
        }

        @Override
        public String deed(Fault f, int which, Quill.Bend bend) {
            String bad = fix(f, which, bend);
            if (bad != null) return bad;
            // Again: as many more faults of the same kind as it says.
            for (int t = 1; t < bend.times(); t++) {
                Fault more = null;
                for (Fault o : left) if (o.kind().equals(f.kind())) {
                    more = o;
                    break;
                }
                if (more == null || fix(more, which, bend) != null) break;
                left.remove(more);
            }
            return null;
        }

        /** Mends or cools one fault: null, or why it couldn't. */
        private String fix(Fault f, int which, Quill.Bend bend) {
            boolean cool = which == 1;
            if (cool != f.kind().equals(HOT)) return "cant_work";
            if (!cool && f.distance() > reach) return "far";
            // A Verdant Tender mends for half.
            double mana = WorksRules.TENDER_MANA * bend.mana() * (!cool && "verdant".equals(n.element) ? 0.5 : 1);
            if (n.ins.charge < mana) return "no_mana";
            if (m.charges <= 0 && !shard()) return "supplies";
            Writ wr = f.target().ins.writ;
            if (wr == null) return "cant_work";
            BlockPos p = wr.pos(WritGrid.spot(f.cell()));
            switch (f.kind()) {
                case CRACKED -> {
                    if (!wr.cracked.remove(f.cell())) return "cant_work";
                }
                case HOT -> {
                    ModuleState tm = f.target().ins.module;
                    for (long u : wr.great.contains(f.cell()) ? com.jams.relicforge.core.rune.works.WritJoins.cellsOf(f.cell()) : List.of(f.cell())) {
                        tm.tended.put(u, WorksRules.TENDER_COOL_CYCLES);
                    }
                    tm.writHeat = cooled(tm.writHeat, wr, f.cell());
                }
                default -> {
                    var waxed = net.minecraft.world.item.HoneycombItem.getWaxed(c.level.getBlockState(p));
                    if (waxed.isEmpty()) return "cant_work";
                    c.level.setBlock(p, waxed.get(), 3);
                    c.level.levelEvent(null, 3003, p, 0);
                }
            }
            n.ins.charge = Math.max(0, n.ins.charge - mana);
            m.charges--;
            mote(p, wr);
            c.data.setDirty();
            InscriptionService.sync(c.level, f.target().pos, f.target().dir);
            w.worked++;
            return null;
        }

        /** {@code r} with cell {@code k}'s heat and carry drawn off (all four cells of a great glyph). */
        private static WritHeat.Result cooled(WritHeat.Result r, Writ wr, long k) {
            Map<Long, Integer> heat = new HashMap<>(r.heat()), carry = new HashMap<>(r.carry());
            for (long u : wr.great.contains(k) ? com.jams.relicforge.core.rune.works.WritJoins.cellsOf(k) : List.of(k)) {
                heat.remove(u);
                carry.remove(u);
            }
            return new WritHeat.Result(Map.copyOf(heat), Map.copyOf(carry), r.cracks());
        }

        /** A relic shard waiting buys {@link WorksRules#TENDER_SHARD_FIXES} fixes. */
        private boolean shard() {
            for (int i = 0; i < m.in.size(); i++) {
                ItemStack s = m.in.get(i);
                if (!(s.getItem() instanceof com.jams.relicforge.item.RelicShardItem)) continue;
                s.shrink(1);
                if (s.isEmpty()) m.in.remove(i);
                m.charges += WorksRules.TENDER_SHARD_FIXES;
                return true;
            }
            return false;
        }

        /** A mote of light crosses from the Tender's top to the fault, and the glyph rings as it's retraced. */
        private void mote(BlockPos to, Writ wr) {
            BlockPos top = n.pos;
            while (m.shape.blocks().contains(WorksTerrain.cell(top.above()))) top = top.above();
            Vec3 a = top.getCenter().add(0, 0.7, 0), b = ArrayRuntime.faceCentre(to, wr.side);
            int steps = (int) Math.max(4, Math.min(24, a.distanceTo(b) * 2));
            for (int i = 0; i <= steps; i++) {
                Vec3 at = a.lerp(b, i / (double) steps);
                c.level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            c.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z, 6, 0.15, 0.15, 0.15, 0.02);
            c.level.playSound(null, to, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.5f);
        }

        @Override
        public boolean give(Fault f, int port) {
            return true; // let go, untended
        }

        @Override
        public boolean is(Fault f, String kind) {
            return f.kind().equals(kind);
        }

        @Override
        public Fault split(Fault f) {
            return null;
        }

        @Override
        public void putBack(Fault f) {
        }

        @Override
        public String name(Fault f) {
            return Component.translatable("writ.relicforge.fault." + f.kind()).getString();
        }

        @Override
        public boolean peekIs(String kind) {
            return !left.isEmpty() && left.get(0).kind().equals(kind);
        }
    }
}
