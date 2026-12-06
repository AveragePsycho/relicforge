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
public final class WorksQuill {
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

    /** {@code own}, or on a compound wall a machine that hands deeds on partner cells to the partner (WorksRuntime.compounds). */
    private static Quill.Machine<Hand> compound(WorksRuntime.Cycle c, WorksRuntime.Node n, Machine own, WorksRuntime.Work w) {
        java.util.Map<Long, WorksRuntime.Node> under = c.partners.get(n);
        if (under == null || under.isEmpty()) return own;
        java.util.Map<WorksRuntime.Node, Machine> machines = new java.util.HashMap<>();
        java.util.Map<Long, Machine> at = new java.util.HashMap<>();
        // What a partner can't work goes back to wait in its host's buffer.
        under.forEach((k, b) -> at.put(k, machines.computeIfAbsent(b, x -> new Machine(c, x, w, WorksRuntime.cap(x.ins), own.m.in))));
        return new Compound(own, at);
    }

    /** A host's machine, but a deed on a partner's cell is that partner's. */
    static final class Compound implements Quill.Machine<Hand> {
        final Machine own;
        final java.util.Map<Long, Machine> partners;
        Machine here;

        Compound(Machine own, java.util.Map<Long, Machine> partners) {
            this.own = own;
            this.partners = partners;
            this.here = own;
        }

        @Override
        public void at(int writ, long cell) {
            here = writ == 0 ? partners.getOrDefault(cell, own) : own;
        }

        @Override
        public String deed(Hand hand, int which, Quill.Bend bend) {
            Machine m = here;
            here = own;
            return m.deed(hand, which, bend);
        }

        @Override
        public int waiting() {
            return own.waiting();
        }

        @Override
        public Hand take(int port) {
            return own.take(port);
        }

        @Override
        public boolean give(Hand hand, int port) {
            return own.give(hand, port);
        }

        @Override
        public boolean is(Hand hand, String kind) {
            return own.is(hand, kind);
        }

        @Override
        public Hand split(Hand hand) {
            return own.split(hand);
        }

        @Override
        public void putBack(Hand hand) {
            own.putBack(hand);
        }

        @Override
        public String name(Hand hand) {
            return own.name(hand);
        }

        @Override
        public String item(Hand hand) {
            return own.item(hand);
        }

        @Override
        public boolean peekIs(String kind) {
            return own.peekIs(kind);
        }

        @Override
        public Hand join(Hand a, Hand b) {
            return own.join(a, b);
        }

        @Override
        public int count(Hand hand) {
            return own.count(hand);
        }

        @Override
        public Hand part(Hand hand, int n) {
            return own.part(hand, n);
        }

        @Override
        public int gauge() {
            return own.gauge();
        }

        @Override
        public int signal(int writ, long cell) {
            return own.signal(writ, cell);
        }

        @Override
        public void ring(int writ, long cell, int power) {
            own.ring(writ, cell, power);
        }

        @Override
        public int bell(int n) {
            return own.bell(n);
        }

        @Override
        public void ringBell(int n, int value) {
            own.ringBell(n, value);
        }

        @Override
        public int vessel(int writ, long cell) {
            return own.vessel(writ, cell);
        }

        @Override
        public void vessel(int writ, long cell, int value) {
            own.vessel(writ, cell, value);
        }

        @Override
        public boolean stow(Hand hand) {
            return own.stow(hand);
        }

        @Override
        public Hand fetch() {
            return own.fetch();
        }

        @Override
        public int shelf() {
            return own.shelf();
        }

        @Override
        public boolean same(Hand hand) {
            return own.same(hand);
        }

        @Override
        public double draw(double want) {
            return own.draw(want);
        }

        @Override
        public void vent(double mana) {
            own.vent(mana);
        }
    }

    /** The module's buffers as the quill sees them. */
    static final class Machine implements Quill.Machine<Hand> {
        final WorksRuntime.Cycle c;
        final WorksRuntime.Node n;
        final WorksRuntime.Work w;
        final ModuleState m;
        final double cap;
        /** Where what a deed can't work now goes back to wait: its own buffer, or a compound wall's host's. */
        final List<ItemStack> back;

        Machine(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w, double cap) {
            this(c, n, w, cap, n.ins.module.in);
        }

        Machine(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w, double cap, List<ItemStack> back) {
            this.c = c;
            this.n = n;
            this.w = w;
            this.m = n.ins.module;
            this.cap = cap;
            this.back = back;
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
            if (which == 0 && looped(n.kind())) return ownDeed(hand, bend);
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
                        // A great glyph works the whole hand in its one beat.
                        if (stuck == null && !bend.great() && m.progress < 1 / Math.max(0.01, bend.speed())) stuck = "slow";
                        if (stuck != null) {
                            // What it can't work now goes back to wait.
                            if (!"slow".equals(stuck)) why = stuck;
                            ModuleState.add(back, left);
                            break;
                        }
                        // A flask pays a richer, cheaper share while it lasts (Quill.Bend.owed).
                        double mana = bend.owed(mana(o, bend, imbued));
                        n.ins.charge = Math.max(0, Math.min(Math.max(cap, n.ins.charge), n.ins.charge - mana));
                        m.heat = Math.max(0, Math.min(WorksRules.MAX_HEAT, m.heat - (o.heat() > 0 && m.heat >= o.heat() ? o.heat() : o.heat() < 0 ? o.heat() : 0)));
                        left.shrink(Math.max(1, o.uses()));
                        if (o.toPot()) ModuleState.add(m.pot, one);
                        m.charges = Math.max(0, m.charges + o.charges());
                        if (!o.fluid().isEmpty()) m.made = WorksRuntime.fill(m.made, o.fluid());
                        for (ItemStack out : o.out()) ModuleState.add(next, out);
                        if (bend.great()) byproducts(one);
                        else m.progress -= 1 / Math.max(0.01, bend.speed());
                        w.worked++;
                        w.last = one;
                        workedOne = true;
                    }
                }
                for (int i = back.size() - 1; i >= 0; i--) this.back.add(0, back.get(i));
                hand.items.clear();
                hand.items.addAll(next);
                any |= workedOne;
                if (!workedOne || hand.items.isEmpty()) break;
            }
            if (any) return null;
            return why != null ? why : hand.items.isEmpty() ? null : "cant_work";
        }

        /**
         * Deed I of a module with a loop of its own: its loop runs on the hand and on the supplies waiting beside it (an
         * Etcher's shards, Lattice Ingots and catalysts, a Reliquary's shards, a Reaper's seeds), and what it makes is the
         * hand. What it couldn't work goes back to wait; nothing else waiting is touched. A Bore or Reaper fills an empty hand.
         */
        private String ownDeed(Hand hand, Quill.Bend bend) {
            List<ItemStack> kept = new ArrayList<>(m.out), aside = new ArrayList<>(), mine = new ArrayList<>();
            m.out.clear();
            for (ItemStack s : m.in) (supplies(n.kind(), s) ? mine : aside).add(s);
            m.in.clear();
            // A partner on a compound wall spends supplies waiting in its host's buffer, and gives back there what's left.
            boolean partner = back != m.in;
            if (partner) {
                for (java.util.Iterator<ItemStack> it = back.iterator(); it.hasNext(); ) {
                    ItemStack s = it.next();
                    if (!s.isEmpty() && supplies(n.kind(), s)) {
                        mine.add(s);
                        it.remove();
                    }
                }
            }
            for (ItemStack s : hand.items) if (!s.isEmpty()) m.in.add(s);
            m.in.addAll(mine);
            hand.items.clear();
            // A great glyph runs the loop as if it had four times the time.
            double speed = Math.max(0.01, bend.speed()) * (bend.great() ? 4 : 1);
            m.progress *= speed;
            int before = w.worked;
            double charge = n.ins.charge;
            String was = w.status;
            w.status = null;
            for (int t = 0; t < Math.max(1, bend.times()); t++) {
                int k = w.worked;
                WorksRuntime.ownLoop(c, n, w);
                if (w.worked == k) break;
            }
            m.progress /= speed;
            // Haste's and Thrift's Mana on what the loop spent.
            double spent = charge - n.ins.charge;
            if (spent > 0) n.ins.charge = Math.max(0, n.ins.charge - spent * (bend.mana() - 1));
            // A flask pays a richer, cheaper share of what the loop spent, and the module has it back.
            if (spent > 0 && bend.owed(spent) == 0) n.ins.charge += spent;
            hand.items.addAll(m.out);
            m.out.clear();
            m.out.addAll(kept);
            m.in.addAll(aside);
            if (partner) {
                for (ItemStack s : m.in) if (!s.isEmpty()) ModuleState.add(back, s);
                m.in.clear();
            }
            String why = w.status;
            if (w.worked > before) return null;
            w.status = was;
            if (why == null) return hand.items.isEmpty() ? "cant_work" : null;
            return why.substring(why.lastIndexOf('.') + 1);
        }

        /** A great deed's byproducts of working {@code one}, waiting for the Outflow numbered IV (lost when too many already wait). */
        private void byproducts(ItemStack one) {
            List<ItemStack> into = m.outFor(WorksRules.GREAT_PORT);
            for (ItemStack b : WorksOps.greatByproduct(c.level, n.kind(), one)) {
                if (ModuleState.count(into) + b.getCount() > WorksRules.GREAT_HOLD) return;
                ModuleState.add(into, b);
            }
        }

        /** Why {@code o} can't be worked now (a status word), or null. */
        private String stuck(WorksOps.Outcome o, ItemStack stack, Quill.Bend bend, boolean imbued) {
            if (o == WorksOps.Outcome.COLD) return "cold";
            int heat = o.heat();
            if (heat < 0 && m.heat >= WorksRules.MAX_HEAT) return "hot";
            double mana = heat > 0 && m.heat >= heat ? 0 : mana(o, bend, imbued);
            boolean flasked = bend.flask() != null && mana > 0 && bend.flask().mana >= mana * com.jams.relicforge.core.rune.works.Glyph.GRADE_COST[Math.min(4, bend.flask().grade)];
            if (mana > 0 && n.ins.charge < mana && !flasked) return "no_mana";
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
        public int count(Hand hand) {
            return hand.count();
        }

        @Override
        public Hand part(Hand hand, int n) {
            if (n <= 0 || n >= hand.count()) return null;
            Hand twin = new Hand();
            int want = n;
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
        public Hand join(Hand a, Hand b) {
            for (ItemStack s : b.items) ModuleState.add(a.items, s);
            b.items.clear();
            return a;
        }

        @Override
        public int gauge() {
            return cap <= 0 ? 0 : (int) Math.round(com.jams.relicforge.core.rune.works.Glyph.MOST * Math.min(1, n.ins.charge / cap));
        }

        @Override
        public int signal(int writ, long cell) {
            Writ wr = n.ins.writ;
            if (writ != 0 || wr == null) return 0;
            return heard(c.level, wr.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(cell)), wr.side);
        }

        @Override
        public void ring(int writ, long cell, int power) {
            if (writ != 0) return;
            if (power <= 0) m.rung.remove(cell);
            else m.rung.put(cell, Math.min(15, power));
        }

        @Override
        public int bell(int k) {
            int[] b = bells(c, n);
            return b == null ? 0 : b[k];
        }

        @Override
        public void ringBell(int k, int value) {
            int[] b = bells(c, n);
            if (b != null) b[k] = value;
        }

        @Override
        public int vessel(int writ, long cell) {
            return writ == 0 ? m.vessels.getOrDefault(cell, 0) : 0;
        }

        @Override
        public void vessel(int writ, long cell, int value) {
            if (writ != 0) return;
            if (value == 0) m.vessels.remove(cell);
            else m.vessels.put(cell, value);
            c.data.setDirty();
        }

        @Override
        public boolean stow(Hand hand) {
            if (m.shelf.size() >= shelfDepth(m.shape.tier())) return false;
            m.shelf.add(new ArrayList<>(hand.items));
            hand.items.clear();
            c.data.setDirty();
            return true;
        }

        @Override
        public Hand fetch() {
            if (m.shelf.isEmpty()) return null;
            Hand h = new Hand();
            h.items.addAll(m.shelf.remove(m.shelf.size() - 1));
            c.data.setDirty();
            return h;
        }

        @Override
        public int shelf() {
            return m.shelf.size();
        }

        @Override
        public boolean same(Hand hand) {
            if (m.shelf.isEmpty()) return false;
            ItemStack a = hand.first();
            for (ItemStack b : m.shelf.get(m.shelf.size() - 1)) if (!b.isEmpty()) return !a.isEmpty() && ItemStack.isSameItemSameTags(a, b);
            return false;
        }

        @Override
        public double draw(double want) {
            double got = Math.max(0, Math.min(want, n.ins.charge));
            n.ins.charge -= got;
            return got;
        }

        @Override
        public void vent(double mana) {
            n.ins.charge = Math.min(Math.max(cap, n.ins.charge), n.ins.charge + mana);
        }

        @Override
        public String name(Hand hand) {
            ItemStack s = hand.first();
            if (s.isEmpty()) return null;
            int k = hand.count();
            return s.getHoverName().getString() + " x" + k;
        }

        @Override
        public String item(Hand hand) {
            ItemStack s = hand.first();
            return s.isEmpty() ? null : String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem()));
        }
    }

    /** Hands a module's Shelf holds by frame tier: none at Crude, 4 Tempered, 9 Resonant. */
    static int shelfDepth(int tier) {
        return tier <= 0 ? 0 : tier == 1 ? 4 : 9;
    }

    /** Ticks between a Ring's field checking its writ still rings it. */
    public static final int RING_CHECK = 60;
    /** Each level's rung fields, to the game time their writ last rang them. */
    private static final java.util.Map<net.minecraft.server.level.ServerLevel, java.util.Map<Long, Long>> RINGING = new java.util.WeakHashMap<>();
    /** Each level's bells, by Mana network (WorksRuntime.Cycle.bellNet): six values each, as last rung. */
    private static final java.util.Map<net.minecraft.server.level.ServerLevel, java.util.Map<Long, int[]>> BELLS = new java.util.WeakHashMap<>();

    /** Whether a writ still rings the field at {@code pos}. */
    public static boolean ringHeld(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        Long at = RINGING.getOrDefault(level, java.util.Map.of()).get(pos.asLong());
        return at != null && level.getGameTime() - at <= RING_CHECK;
    }

    /** The bells on {@code n}'s Mana network (index 1 to 6), or null when it's on none. */
    private static int[] bells(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Long net = c.bellNet.get(n);
        if (net == null) return null;
        return BELLS.computeIfAbsent(c.level, k -> new java.util.HashMap<>()).computeIfAbsent(net, k -> new int[Quill.BELLS + 1]);
    }

    /** The redstone reaching a writ's block, as a lever on it would see: from every side but its own Ring's field. */
    private static int heard(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.core.Direction side) {
        int best = 0;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            net.minecraft.core.BlockPos at = pos.relative(d);
            if (d == side && level.getBlockState(at).is(com.jams.relicforge.registry.ModBlocks.RUNE_FIELD.get())) continue;
            best = Math.max(best, level.getSignal(at, d));
        }
        return best;
    }

    /**
     * What its writ remembers, kept in line with what's cut: a Vessel scraped off forgets its number, a Ring scraped off lets
     * go; each block a Ring cell rings is powered at the strongest of its cells, its field refreshed so it stays.
     */
    private static void rings(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        Writ w = n.ins.writ;
        if (m.grid == null || w == null) return;
        var glyphs = m.grid.glyphs();
        if (m.vessels.keySet().removeIf(k -> glyphs.get(k) == null || glyphs.get(k).op() != com.jams.relicforge.core.rune.works.Glyph.Op.VESSEL)) c.data.setDirty();
        if (m.rung.keySet().removeIf(k -> glyphs.get(k) == null || glyphs.get(k).op() != com.jams.relicforge.core.rune.works.Glyph.Op.RING)) c.data.setDirty();
        java.util.Map<net.minecraft.core.BlockPos, Integer> power = new java.util.HashMap<>();
        m.rung.forEach((k, v) -> power.merge(w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k)), v, Math::max));
        var ringing = RINGING.computeIfAbsent(c.level, x -> new java.util.HashMap<>());
        long now = c.level.getGameTime();
        power.forEach((p, v) -> {
            net.minecraft.core.BlockPos at = p.relative(w.side);
            var st = c.level.getBlockState(at);
            var field = com.jams.relicforge.registry.ModBlocks.RUNE_FIELD.get();
            boolean ours = st.is(field) && st.getValue(com.jams.relicforge.block.RuneFieldBlock.FACING) == w.side;
            if (!ours && !st.isAir()) return;
            ringing.put(at.asLong(), now);
            var want = (ours ? st : field.defaultBlockState().setValue(com.jams.relicforge.block.RuneFieldBlock.FACING, w.side))
                    .setValue(com.jams.relicforge.block.RuneFieldBlock.POWER, v);
            if (want != st) c.level.setBlock(at, want, net.minecraft.world.level.block.Block.UPDATE_ALL);
        });
        // A field no Ring rings any more goes at once.
        java.util.Set<Long> now2 = new java.util.HashSet<>();
        for (net.minecraft.core.BlockPos p : power.keySet()) now2.add(p.relative(w.side).asLong());
        for (long was : m.ringFields) {
            if (now2.contains(was)) continue;
            net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.of(was);
            ringing.remove(was);
            var st = c.level.getBlockState(at);
            if (st.is(com.jams.relicforge.registry.ModBlocks.RUNE_FIELD.get()) && st.getValue(com.jams.relicforge.block.RuneFieldBlock.POWER) > 0) {
                c.level.setBlock(at, st.getValue(com.jams.relicforge.block.RuneFieldBlock.POWERED) || st.getValue(com.jams.relicforge.block.RuneFieldBlock.LIT)
                        ? st.setValue(com.jams.relicforge.block.RuneFieldBlock.POWER, 0) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                        net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
        }
        m.ringFields.clear();
        m.ringFields.addAll(now2);
    }

    /** Runs the module's writ for this cycle; its status says how it went. */
    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n, WorksRuntime.Work w, double cap) {
        ModuleState m = n.ins.module;
        if (m.grid == null) return;
        // A Blood writ can be paid in its carver's health when the keystone runs dry.
        net.minecraft.server.level.ServerPlayer bleeder = "blood".equals(n.element) && n.ins.writ != null && n.ins.writ.lang ? bleeder(c, n) : null;
        if (n.ins.charge < Quill.INK && bleeder == null) {
            w.status = "works.relicforge.status.no_mana";
            return;
        }
        int tier = m.shape.tier();
        int beats = WritService.beats(tier);
        Quill.Lang lang = lang(c, n, beats);
        // A Tender's hand is a fault on a writ in range (WorksTender), any other module's a stack.
        Quill.Machine<?> machine = n.kind() == ModuleKind.TENDER ? new WorksTender.Machine(c, n, w) : compound(c, n, new Machine(c, n, w, cap), w);
        Quill.Trace t = Quill.run(m.grid, java.util.Map.of(), machine, tier, beats, n.element, lang);
        m.writCarry = carries(c, n) ? Math.min(beats, Math.max(0, beats + lang.bonusBeats() - t.beats())) : 0;
        // Clients redraw its writ, lit along the quill's way, when the way changes.
        boolean moved = !WritService.path(t).equals(WritService.path(m.trace));
        m.trace = t;
        rings(c, n);
        moved |= heat(c, n, t);
        if (moved) InscriptionService.sync(c.level, n.pos, n.dir);
        double owed = t.ink() - n.ins.charge;
        if (owed > 0 && bleeder != null) bleed(c, bleeder, owed);
        n.ins.charge = Math.max(0, n.ins.charge - t.ink());
        m.inked[m.cycle % m.inked.length] = t.ink();
        score(c, n);
        coiled(c, n, t);
        pulse(c, n, t);
        if (t.error() != null && !"blocked".equals(t.error())) {
            w.status = switch (t.error()) {
                case "no_mana", "cold", "hot", "full", "gathering", "tank_full", "pot_full", "bore_done", "shards", "supplies", "too_dear", "coil",
                        "no_fluid" -> "works.relicforge.status." + t.error();
                default -> "works.relicforge.status.writ_error";
            };
        } else if ("blocked".equals(t.error())) {
            w.status = "works.relicforge.status.blocked";
        }
    }

    /** Cells walked or fewer for a Resonant writ's grade III Press to count as a tight coil. */
    static final int TIGHT_COIL = 14;

    /** A carver whose writ Presses its flask is noticed for it: once at all, and once for grade III in a tight coil. */
    private static void coiled(WorksRuntime.Cycle c, WorksRuntime.Node n, Quill.Trace t) {
        var coil = com.jams.relicforge.core.rune.works.WritScore.coil(t);
        if (coil.grade() <= 0) return;
        var p = c.level.getServer().getPlayerList().getPlayer(n.ins.owner);
        if (p == null) return;
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/condensed");
        if (coil.grade() >= 3 && coil.walked() <= TIGHT_COIL) com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/tight_coil");
    }

    /** Which writ {@code w} is, for its scores. */
    static long writHash(Writ w) {
        java.util.Map<Long, String> cells = new java.util.HashMap<>();
        w.cells.forEach((k, s) -> cells.put(k, s.encode()));
        return com.jams.relicforge.core.rune.works.WritScore.hash(cells, w.great, w.stamped);
    }

    /**
     * Scores the writ once it has run a minute unchanged (core.rune.works.WritScore): its ink per item and items a minute
     * over that minute, and the cells it uses (a great glyph's four). A Tender's or a Ticker's isn't scored: neither works items.
     */
    private static void score(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        Writ w = n.ins.writ;
        if (w == null || !w.lang || n.kind() == ModuleKind.TENDER || n.kind() == ModuleKind.TICKER) return;
        long h = writHash(w);
        if (h != m.scoreWrit) {
            m.scoreWrit = h;
            m.scoreFrom = m.cycle;
            return;
        }
        if (m.cycle - m.scoreFrom < com.jams.relicforge.core.rune.works.WritScore.SETTLE || m.cycle % 20 != 0) return;
        int items = m.perMinute();
        if (items <= 0) return;
        double ink = 0;
        for (double d : m.inked) ink += d;
        WritScores.record(c.level.getServer(), n.kind(),
                new com.jams.relicforge.core.rune.works.WritScore.Score(h, n.ins.owner, ink / items, items, w.cells.size() + 3 * w.great.size(),
                        com.jams.relicforge.core.rune.works.WritScore.coil(m.trace).score()));
    }

    /** The Works page's score charts for a {@code kind}'s writ: its carver's and their Crew's writs, this one marked. */
    static String scores(net.minecraft.server.MinecraftServer server, ModuleKind kind, Inscription ins) {
        var mine = WritScores.of(server, kind, ins.owner, writHash(ins.writ));
        var crew = WritScores.crew(server, kind, ins.owner);
        if (crew.isEmpty() && mine == null) return null;
        return com.jams.relicforge.core.rune.works.WritScore.encode(com.jams.relicforge.core.rune.works.WritScore.charts(crew, mine));
    }

    /** Health paid for each Mana a Blood writ owes. */
    static final double BLOOD = 2;
    /** Ticks a cracked glyph on mossy stone takes to regrow. */
    static final long REGROW = 1200;

    /** The writ's carver, near its keystone and with health to spare, or null. */
    private static net.minecraft.server.level.ServerPlayer bleeder(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        var p = c.level.getServer().getPlayerList().getPlayer(n.ins.owner);
        if (p == null || p.level() != c.level || p.isCreative() || p.isSpectator() || p.distanceToSqr(n.pos.getCenter()) > 16 * 16) return null;
        return p.getHealth() > 2 ? p : null;
    }

    private static void bleed(WorksRuntime.Cycle c, net.minecraft.server.level.ServerPlayer p, double owed) {
        float hurt = (float) Math.min(p.getHealth() - 1, Math.max(0.5, owed * BLOOD));
        if (hurt <= 0) return;
        p.hurt(c.level.damageSources().magic(), hurt);
        c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR, p.getX(), p.getY() + 1, p.getZ(), 3, 0.2, 0.3, 0.2, 0.05);
    }

    /** Each sculk glyph the quill stepped on this cycle sends a vibration from its block, which sculk sensors hear. */
    private static void pulse(WorksRuntime.Cycle c, WorksRuntime.Node n, Quill.Trace t) {
        Writ w = n.ins.writ;
        if (w == null || !w.lang || n.ins.module.grid == null) return;
        var id = ids(c, w);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (Quill.Step s : t.steps()) {
            if (s.writ() != 0 || s.op() == null) continue;
            long k = com.jams.relicforge.core.rune.works.WritGrid.key(s.col(), s.row());
            if ("burst".equals(s.note()) || "pressed".equals(s.note())) press(c, w, k, s);
            if (!done.add(k) || com.jams.relicforge.core.rune.works.WritStone.of(id.apply(k)) != com.jams.relicforge.core.rune.works.WritStone.SCULK) continue;
            net.minecraft.core.BlockPos p = w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k));
            c.level.gameEvent(null, net.minecraft.world.level.gameevent.GameEvent.BLOCK_ACTIVATE, p);
        }
    }

    /**
     * A Press heard at its cell: a clear ring a little higher for each grade, a cold puff; one that burst hisses and smokes.
     */
    private static void press(WorksRuntime.Cycle c, Writ w, long k, Quill.Step s) {
        net.minecraft.core.BlockPos p = w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k));
        var mid = ArrayRuntime.faceCentre(p, w.side);
        if ("burst".equals(s.note())) {
            c.level.playSound(null, p, net.minecraft.sounds.SoundEvents.LAVA_EXTINGUISH, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 0.8f);
            c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, mid.x, mid.y, mid.z, 8, 0.2, 0.2, 0.2, 0.02);
            c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, mid.x, mid.y, mid.z, 2, 0.1, 0.1, 0.1, 0);
            return;
        }
        c.level.playSound(null, p, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.BLOCKS, 0.35f,
                0.8f + 0.2f * Math.max(0, s.grade()));
        c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, mid.x, mid.y, mid.z, 2 + 2 * Math.max(0, s.grade()), 0.15, 0.15, 0.15, 0.01);
    }

    /** Cracked glyphs on mossy stone, or anywhere in a Verdant writ, regrow a minute after they cracked. Whether any did. */
    private static boolean regrow(WorksRuntime.Cycle c, Writ w, ModuleState m, java.util.function.Function<Long, String> id, boolean verdant) {
        if (w.cracked.isEmpty()) {
            m.mossCracked.clear();
            return false;
        }
        long now = c.level.getGameTime();
        m.mossCracked.keySet().retainAll(w.cracked);
        boolean grew = false;
        for (long k : java.util.List.copyOf(w.cracked)) {
            if (!verdant && com.jams.relicforge.core.rune.works.WritStone.of(id.apply(k)) != com.jams.relicforge.core.rune.works.WritStone.MOSSY) continue;
            long at = m.mossCracked.computeIfAbsent(k, x -> now);
            if (now - at < REGROW) continue;
            w.cracked.remove(k);
            m.mossCracked.remove(k);
            net.minecraft.core.BlockPos p = w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k));
            var mid = ArrayRuntime.faceCentre(p, w.side);
            c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, mid.x, mid.y, mid.z, 4, 0.2, 0.2, 0.2, 0);
            grew = true;
        }
        if (grew) c.data.setDirty();
        return grew;
    }

    /** Each cell's block id on a writ-language wall, read once a cycle. */
    private static java.util.function.Function<Long, String> ids(WorksRuntime.Cycle c, Writ w) {
        java.util.Map<net.minecraft.core.BlockPos, String> ids = new java.util.HashMap<>();
        return k -> ids.computeIfAbsent(w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k)),
                p -> net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(c.level.getBlockState(p).getBlock()).toString());
    }

    /**
     * What the wall and the focus make of a writ-language writ (core.rune.works.Quill.Lang): each cell's stone, the focus's
     * element as its dialect, and beats over the tier's: 4 for each rank of the focus past Common, 16 with netherite in
     * the wall, and those a crying obsidian wall carried over.
     */
    private static Quill.Lang lang(WorksRuntime.Cycle c, WorksRuntime.Node n, int beats) {
        Writ w = n.ins.writ;
        if (w == null || !w.lang) return Quill.Lang.PLAIN;
        var id = ids(c, w);
        java.util.Map<Long, com.jams.relicforge.core.rune.works.WritStone> stones = new java.util.HashMap<>();
        java.util.function.Function<Long, com.jams.relicforge.core.rune.works.WritStone> stone =
                k -> stones.computeIfAbsent(k, x -> com.jams.relicforge.core.rune.works.WritStone.of(id.apply(x)));
        var g = n.ins.focusGenome();
        int bonus = g == null ? 0 : 4 * g.rarity().ordinal();
        boolean netherite = false;
        for (long k : n.ins.module.grid.cells()) if (stone.apply(k) == com.jams.relicforge.core.rune.works.WritStone.NETHERITE) netherite = true;
        if (netherite) bonus += 16;
        bonus += Math.min(beats, n.ins.module.writCarry);
        return new Quill.Lang(stone, n.element, bonus, k -> com.jams.relicforge.core.rune.works.WritStone.chiseledForm(id.apply(k)), w.stamped::contains,
                temper(n.ins, n.pos));
    }

    /** The temperament the module at keystone {@code pos} rolled, from its keystone relic and the place. */
    static com.jams.relicforge.core.rune.works.WritTemper temper(Inscription ins, net.minecraft.core.BlockPos pos) {
        var g = ins.focusGenome();
        return com.jams.relicforge.core.rune.works.WritTemper.roll(g == null ? 0 : g.seed(), pos.asLong());
    }

    /** A writ with crying obsidian in its wall carries the beats it left unused into the next cycle. */
    private static boolean carries(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Writ w = n.ins.writ;
        if (w == null || !w.lang || n.ins.module.grid == null) return false;
        var id = ids(c, w);
        for (long k : n.ins.module.grid.cells())
            if (com.jams.relicforge.core.rune.works.WritStone.of(id.apply(k)) == com.jams.relicforge.core.rune.works.WritStone.CRYING_OBSIDIAN) return true;
        return false;
    }

    /**
     * The cycle's heat on the writ's wall (core.rune.works.WritHeat): glyphs stepped on too often crack and read as nothing
     * till recut. Whether what clients see changed (a crack, or a cell starting or stopping to glow).
     */
    private static boolean heat(WorksRuntime.Cycle c, WorksRuntime.Node n, Quill.Trace t) {
        ModuleState m = n.ins.module;
        Writ w = n.ins.writ;
        if (w == null || !w.lang || m.grid == null) {
            m.writHeat = com.jams.relicforge.core.rune.works.WritHeat.Result.NONE;
            return false;
        }
        java.util.Map<net.minecraft.core.BlockPos, Boolean> cool = new java.util.HashMap<>();
        java.util.function.Function<Long, net.minecraft.core.BlockPos> at = k -> w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k));
        var id = ids(c, w);
        boolean grew = regrow(c, w, m, id, "verdant".equals(n.element));
        // A Tender's Cool wears off.
        m.tended.replaceAll((k, v) -> v - 1);
        m.tended.values().removeIf(v -> v < 0);
        var was = m.writHeat;
        var now = com.jams.relicforge.core.rune.works.WritHeat.cycle(t.heat(), was.carry(),
                k -> com.jams.relicforge.core.rune.works.WritStone.of(id.apply(k)),
                k -> com.jams.relicforge.core.rune.works.WritStone.crackedForm(id.apply(k)),
                k -> m.tended.containsKey(k) || cool.computeIfAbsent(at.apply(k), p -> cooled(c.level, p)),
                k -> m.grid.glyphs().containsKey(k));
        m.writHeat = now;
        boolean changed = grew;
        for (long cell : now.cracks()) {
            // A cell under a great glyph cracks the whole glyph.
            long face = com.jams.relicforge.core.rune.works.WritJoins.face(cell);
            long k = w.great.contains(face) ? face : cell;
            w.cracked.add(k);
            net.minecraft.core.BlockPos p = at.apply(k);
            c.level.playSound(null, p, net.minecraft.sounds.SoundEvents.DEEPSLATE_TILES_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 1.4f);
            var mid = ArrayRuntime.faceCentre(p, w.side);
            c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, mid.x, mid.y, mid.z, 6, 0.2, 0.2, 0.2, 0.01);
            changed = true;
        }
        if (changed) {
            var glyphs = new java.util.LinkedHashMap<>(m.grid.glyphs());
            glyphs.keySet().removeAll(now.cracks());
            for (long k : w.cracked) if (w.great.contains(k)) glyphs.keySet().removeAll(com.jams.relicforge.core.rune.works.WritJoins.cellsOf(k));
            Long seal = m.grid.seal() != null && now.cracks().contains(m.grid.seal()) ? null : m.grid.seal();
            m.grid = new com.jams.relicforge.core.rune.works.WritGrid(m.grid.cells(), glyphs, seal).joined(m.grid.fused(), m.grid.great());
            c.data.setDirty();
        }
        for (long k : m.grid.glyphs().keySet()) if (was.glows(k) != now.glows(k)) changed = true;
        return changed;
    }

    /** Water or ice beside a writ's block cools its glyphs. */
    private static boolean cooled(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            var s = level.getBlockState(p.relative(d));
            if (s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || s.is(net.minecraft.tags.BlockTags.ICE)) return true;
        }
        return false;
    }

    /**
     * Whether a module of {@code kind} with writ {@code grid} runs it through the quill: every item module, and a Still. One
     * with a loop of its own ({@link #looped}) whose writ is its seal alone works its loop whole, as it did before writs.
     */
    static boolean quilled(ModuleKind kind, com.jams.relicforge.core.rune.works.WritGrid grid) {
        if (!(kind.handlesItems || kind == ModuleKind.STILL || kind == ModuleKind.TICKER) || RelicContent.writs() == null) return false;
        return !looped(kind) || grid.glyphs().size() > 1;
    }

    /** A module whose Deed I is a loop of its own rather than one working of each item. */
    static boolean looped(ModuleKind kind) {
        return kind == ModuleKind.ETCHER || kind == ModuleKind.RELIQUARY || kind == ModuleKind.BORE || kind == ModuleKind.REAPER || kind == ModuleKind.STILL;
    }

    /** What waits beside a hand for a looped module's Deed I to spend. */
    static boolean supplies(ModuleKind kind, ItemStack s) {
        return switch (kind) {
            case ETCHER -> WorksGear.supply(s);
            case RELIQUARY -> s.getItem() instanceof com.jams.relicforge.item.RelicShardItem;
            case REAPER -> WorksField.plantable(s) != null;
            default -> false;
        };
    }
}
