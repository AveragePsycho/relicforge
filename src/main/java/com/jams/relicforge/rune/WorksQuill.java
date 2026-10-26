package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.rune.works.FocusTable;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;
import net.minecraftforge.fluids.FluidUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * A module with a writ-language writ (design automation/writ-language) at work: each cycle the quill runs its grid over
 * the module's buffers ({@link Quill}). A hand is a stack taken from the waiting buffer; a deed works it item by item
 * while the cycle has time, what isn't worked going back to wait; a give puts the hand into the outgoing buffer. Ink is
 * paid out of the keystone's charge when the cycle is over.
 */
final class WorksQuill {
    private WorksQuill() {}

    /** A data pack can add items to a kind a mark names: tag relicforge:writ_kind/&lt;kind&gt;. */
    static TagKey<Item> kindTag(String kind) {
        return TagKey.create(Registries.ITEM, new ResourceLocation("relicforge", "writ_kind/" + kind));
    }

    /** Whether {@code s} is of kind {@code kind}, as an Is reads it. */
    static boolean is(ItemStack s, String kind) {
        if (s.isEmpty()) return false;
        if (s.is(kindTag(kind))) return true;
        return switch (kind) {
            case "ore" -> s.is(Tags.Items.ORES) || s.is(Tags.Items.RAW_MATERIALS) || s.is(ModItems.GRIT.get()) || s.is(ModItems.WASHED_GRIT.get())
                    || s.is(ModItems.SLURRY.get());
            case "stone" -> s.is(Tags.Items.STONE) || s.is(Tags.Items.COBBLESTONE) || s.is(Tags.Items.SANDSTONE) || s.is(Tags.Items.GRAVEL)
                    || s.is(Tags.Items.SAND);
            case "metal" -> s.is(Tags.Items.INGOTS) || s.is(Tags.Items.NUGGETS) || s.is(ModItems.DUST.get());
            case "crop" -> s.is(Tags.Items.CROPS) || s.is(Tags.Items.SEEDS);
            case "gear" -> WorksGear.gear(s);
            case "relic" -> s.getItem() instanceof com.jams.relicforge.item.RelicItem;
            case "fluid" -> FluidUtil.getFluidContained(s).isPresent();
            default -> false;
        };
    }

    /** One quill's hand: what it took, and what working it has made of it. */
    static final class Hand {
        final List<ItemStack> items = new ArrayList<>();

        int count() {
            return ModuleState.count(items);
        }

        ItemStack first() {
            for (ItemStack s : items) if (!s.isEmpty()) return s;
            return ItemStack.EMPTY;
        }
    }

    /** The module's buffers as the quill sees them. */
    static final class Machine implements Quill.Machine<Hand> {
        final WorksRuntime.Cycle c;
        final WorksRuntime.Node n;
        final WorksRuntime.Work w;
        final ModuleState m;
        final double cap;

        Machine(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w, double cap) {
            this.c = c;
            this.n = n;
            this.w = w;
            this.m = n.ins.module;
            this.cap = cap;
        }

        @Override
        public int waiting() {
            int k = 0;
            for (ItemStack s : m.in) if (!s.isEmpty()) k++;
            for (List<ItemStack> l : m.inPort.values()) for (ItemStack s : l) if (!s.isEmpty()) k++;
            return k;
        }

        /** A Take with no numeral takes from anywhere, the shared buffer first; one with a numeral only what that Intake brought. */
        @Override
        public Hand take(int port) {
            List<List<ItemStack>> from = new ArrayList<>();
            if (port > 0) from.add(m.inFor(port));
            else {
                from.add(m.in);
                from.addAll(m.inPort.values());
            }
            for (List<ItemStack> l : from) {
                while (!l.isEmpty() && l.get(0).isEmpty()) l.remove(0);
                if (l.isEmpty()) continue;
                Hand h = new Hand();
                h.items.add(l.remove(0));
                return h;
            }
            return null;
        }

        @Override
        public String deed(Hand hand, int which, Quill.Bend bend) {
            // A focus is only bent into a deed imbued with its element; any other deed works plain.
            boolean imbued = bend.element() != null && bend.element().equals(n.element);
            FocusTable.Bend focus = imbued ? n.bend : FocusTable.Bend.PLAIN;
            WorksOps.Ctx ctx = new WorksOps.Ctx(c.level, n.kind(), m.shape.tier(), focus, n.heated, m, which);
            String why = null;
            boolean any = false;
            for (int t = 0; t < Math.max(1, bend.times()); t++) {
                List<ItemStack> next = new ArrayList<>(), back = new ArrayList<>();
                boolean workedOne = false;
                for (ItemStack stack : hand.items) {
                    ItemStack left = stack.copy();
                    while (!left.isEmpty()) {
                        ItemStack one = left.copyWithCount(1);
                        WorksOps.Outcome o = WorksGear.transcendent(left) ? null : WorksOps.work(ctx, one);
                        if (o == null) {
                            // Nothing this deed does to it: it stays in hand as it was.
                            ModuleState.add(next, left);
                            break;
                        }
                        String stuck = stuck(o, left, bend, imbued);
                        if (stuck == null && m.progress < 1 / Math.max(0.01, bend.speed())) stuck = "slow";
                        if (stuck != null) {
                            // What it can't work now goes back to wait.
                            if (!"slow".equals(stuck)) why = stuck;
                            ModuleState.add(back, left);
                            break;
                        }
                        double mana = mana(o, bend, imbued);
                        n.ins.charge = Math.max(0, Math.min(Math.max(cap, n.ins.charge), n.ins.charge - mana));
                        m.heat = Math.max(0, Math.min(WorksRules.MAX_HEAT, m.heat - (o.heat() > 0 && m.heat >= o.heat() ? o.heat() : o.heat() < 0 ? o.heat() : 0)));
                        left.shrink(Math.max(1, o.uses()));
                        if (o.toPot()) ModuleState.add(m.pot, one);
                        m.charges = Math.max(0, m.charges + o.charges());
                        if (!o.fluid().isEmpty()) m.made = WorksRuntime.fill(m.made, o.fluid());
                        for (ItemStack out : o.out()) ModuleState.add(next, out);
                        m.progress -= 1 / Math.max(0.01, bend.speed());
                        w.worked++;
                        w.last = one;
                        workedOne = true;
                    }
                }
                for (int i = back.size() - 1; i >= 0; i--) m.in.add(0, back.get(i));
                hand.items.clear();
                hand.items.addAll(next);
                any |= workedOne;
                if (!workedOne || hand.items.isEmpty()) break;
            }
            if (any) return null;
            return why != null ? why : hand.items.isEmpty() ? null : "cant_work";
        }

        /** Why {@code o} can't be worked now (a status word), or null. */
        private String stuck(WorksOps.Outcome o, ItemStack stack, Quill.Bend bend, boolean imbued) {
            if (o == WorksOps.Outcome.COLD) return "cold";
            int heat = o.heat();
            if (heat < 0 && m.heat >= WorksRules.MAX_HEAT) return "hot";
            double mana = heat > 0 && m.heat >= heat ? 0 : mana(o, bend, imbued);
            if (mana > 0 && n.ins.charge < mana) return "no_mana";
            if (mana < 0 && n.ins.charge >= cap) return "full";
            if (o.uses() > 1 && stack.getCount() < o.uses()) return "gathering";
            if (!o.fluid().isEmpty() && !WorksRuntime.fits(m.made, o.fluid(), WorksRules.TANK)) return "tank_full";
            if (o.toPot() && ModuleState.countSame(m.pot, stack) >= com.jams.relicforge.core.alchemy.BrewPlan.PER_STACK) return "pot_full";
            return null;
        }

        /** Its Mana: bent by its neighbours, by its focus when imbued, by Haste or Thrift. */
        private double mana(WorksOps.Outcome o, Quill.Bend bend, boolean imbued) {
            if (o.mana() <= 0) return o.mana();
            if (o.heat() > 0 && m.heat >= o.heat()) return 0;
            return o.mana() * n.near.mana() * (imbued ? n.bend.mana() : 1) * bend.mana();
        }

        @Override
        public boolean give(Hand hand, int port) {
            int k = hand.count();
            if (k > m.roomOut()) return false;
            for (ItemStack s : hand.items) ModuleState.add(m.outFor(port), s);
            hand.items.clear();
            return true;
        }

        @Override
        public boolean is(Hand hand, String kind) {
            ItemStack s = hand.first();
            return WorksQuill.is(s, kind);
        }

        @Override
        public Hand split(Hand hand) {
            int k = hand.count();
            if (k < 2) return null;
            Hand twin = new Hand();
            int want = k / 2;
            for (int i = hand.items.size() - 1; i >= 0 && want > 0; i--) {
                ItemStack s = hand.items.get(i);
                ItemStack part = s.split(Math.min(want, s.getCount()));
                want -= part.getCount();
                twin.items.add(0, part);
                if (s.isEmpty()) hand.items.remove(i);
            }
            return twin;
        }

        @Override
        public void putBack(Hand hand) {
            for (int i = hand.items.size() - 1; i >= 0; i--) if (!hand.items.get(i).isEmpty()) m.in.add(0, hand.items.get(i));
            hand.items.clear();
        }

        @Override
        public String name(Hand hand) {
            ItemStack s = hand.first();
            if (s.isEmpty()) return null;
            int k = hand.count();
            return s.getHoverName().getString() + " x" + k;
        }
    }

    /** Runs the module's writ for this cycle; its status says how it went. */
    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w, double cap) {
        ModuleState m = n.ins.module;
        if (m.grid == null) return;
        if (n.ins.charge < Quill.INK) {
            w.status = "works.relicforge.status.no_mana";
            return;
        }
        int tier = m.shape.tier();
        Quill.Trace t = Quill.run(m.grid, new Machine(c, n, w, cap), tier, WritService.beats(tier), n.element);
        // Clients redraw its writ, lit along the quill's way, when the way changes.
        boolean moved = !WritService.path(t).equals(WritService.path(m.trace));
        m.trace = t;
        if (moved) InscriptionService.sync(c.level, n.pos, n.dir);
        n.ins.charge = Math.max(0, n.ins.charge - t.ink());
        if (t.error() != null && !"blocked".equals(t.error())) {
            w.status = switch (t.error()) {
                case "no_mana", "cold", "hot", "full", "gathering", "tank_full", "pot_full" -> "works.relicforge.status." + t.error();
                default -> "works.relicforge.status.writ_error";
            };
        } else if ("blocked".equals(t.error())) {
            w.status = "works.relicforge.status.blocked";
        }
    }

    /** Whether {@code kind} runs its writ through the quill (the item modules with no loop of their own). */
    static boolean quilled(ModuleKind kind) {
        return kind.handlesItems && kind != ModuleKind.ETCHER && kind != ModuleKind.RELIQUARY && kind != ModuleKind.BORE && kind != ModuleKind.REAPER
                && RelicContent.writs() != null;
    }
}
