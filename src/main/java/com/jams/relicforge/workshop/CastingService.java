package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.block.forge.CastingTableBlockEntity;
import com.jams.relicforge.block.forge.ShelfBlockEntity;
import com.jams.relicforge.core.artifact.Alloying;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.visual.StationMove;
import com.jams.relicforge.core.workshop.CastGame;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.item.MoldItem;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageLeavePacket;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * rf750 (forging rework): the Casting Forge, server side. The smith sets a mold on the Casting Table and uses the table
 * with an empty hand; the game opens at the load ({@link #open}): the meltables on the shelves round the kiln, what each
 * is, and whether this kiln is hot enough for it. The client picks the charge and sends it ({@link #load}): it's taken
 * off the shelves into the kiln, with the fuel. Then the bellows melt it, the dross is skimmed and the metal poured
 * ({@link #result}): the pour is replayed from its tilt log here, and the cast comes out of the mold as a workpiece that
 * goes on to the anvil. Walking away from a loaded kiln costs a unit of the charge as slag ({@link #leave}).
 */
public final class CastingService {
    private CastingService() {}

    private static final double REACH_SQR = 8 * 8;
    /** The stage's options open with this, so the client knows it's a cast's load. */
    public static final String TAG = "@cast";

    /** One player's kiln, from the open to the pour. */
    private static final class Charge {
        final BlockPos table, hearth;
        final ArtifactKind kind;
        final String base;
        final int level, capacity;
        final double window;
        final long seed, openedAt;
        boolean loaded;
        long loadedAt;
        final Map<String, Integer> clutch = new LinkedHashMap<>();
        final List<ItemStack> taken = new ArrayList<>();
        /** rf773: the essence layers offered to a matrix cast, by rank, in their offered order. */
        final List<Rarity> essence = new ArrayList<>();
        // Relic forging rework: a relic cast's matrix lean (null for a mold's cast), the kiln's rank cap, what was
        // loaded and the keystone (the first relic dragged in).
        String lean;
        com.jams.relicforge.core.relic.Rarity cap;
        HearthPlan plan;
        long keystone;
        int phases = 1;
        /** rf754 (polish): more Casting Tables beside this one holding molds of the same kind, poured from the same melt. */
        final List<BlockPos> extras = new ArrayList<>();
        /** The units the whole charge must come to: every mold's. */
        int units;
        /** rf767: an Exo Schematic's cast (one metal, {@link HearthPlan#MATERIAL_COUNT} units, the old module path after). */
        boolean module;
        /** rf766: the melt's colour, as the kiln shows it. */
        int rgb = 0xFF8A3A;
        /** rf769: the store's layers offered at the open (an entry's index past STORE_BASE points in), and what was drawn. */
        final List<String> store = new ArrayList<>();
        final Map<String, Integer> molten = new LinkedHashMap<>();
        final Map<String, String> moltenIcons = new LinkedHashMap<>();
        double storePurity = com.jams.relicforge.core.workshop.KilnStore.COLD;
        /** Co-op: pumps another smith gave the kiln's bellows while this melt was on ({@link Coop#PUMP} each). */
        int pumps;

        /** Whether the whole charge came molten out of the kiln's store (no melt to play). */
        boolean allMolten() {
            return taken.isEmpty() && !molten.isEmpty();
        }

        Charge(BlockPos table, BlockPos hearth, ArtifactKind kind, String base, int level, int capacity, double window, long seed, long openedAt) {
            this.table = table;
            this.hearth = hearth;
            this.kind = kind;
            this.base = base;
            this.level = level;
            this.capacity = capacity;
            this.window = window;
            this.seed = seed;
            this.openedAt = openedAt;
        }
    }

    private static final Map<UUID, Charge> CHARGES = new HashMap<>();

    /** rf769: a load entry's index at or past this is a layer of the kiln's molten store, not a shelf slot. */
    public static final int STORE_BASE = 10000;

    @Nullable
    static com.jams.relicforge.block.RelicForgeBlockEntity forge(net.minecraft.world.level.Level level, BlockPos hearth) {
        return level.getBlockEntity(hearth) instanceof com.jams.relicforge.block.RelicForgeBlockEntity f ? f : null;
    }

    /** rf769: units drawn from the store go back into it (a cast given up before its pour), shown settling. */
    private static void putBack(ServerLevel level, Charge c, double share) {
        var f = forge(level, c.hearth);
        if (f == null || c.molten.isEmpty()) return;
        Map<String, Integer> back = new LinkedHashMap<>();
        c.molten.forEach((k, v) -> {
            int n = (int) Math.floor(v * share);
            if (n > 0) back.put(k, n);
        });
        f.kiln().putBack(back, c.moltenIcons);
        c.molten.clear();
        f.setChanged();
        Kilns.show(level, c.hearth, f, 20);
    }

    /**
     * A loaded charge is also written onto its Casting Forge, so a crash between the load and the pour can't eat it:
     * after a restart the forge puts the molten metal back in its store and hands the items back to their smith
     * ({@link com.jams.relicforge.block.RelicForgeBlockEntity#giveBack}).
     */
    private static void keep(ServerPlayer player, Charge c) {
        var f = forge(player.serverLevel(), c.hearth);
        if (f != null) f.keep(player.getUUID(), c.taken, c.molten, c.moltenIcons);
    }

    private static void release(ServerPlayer player, Charge c) {
        var f = forge(player.serverLevel(), c.hearth);
        if (f != null) f.release(player.getUUID());
    }

    /** One meltable on a shelf: where it sits, what it is, and the melt level it needs. */
    public record Entry(int index, ShelfBlockEntity shelf, int slot, ItemStack stack, ArtifactMaterial material, int melt) {}

    /** Whether a shelf takes this: an artifact material (an ingot, a gem, a plate...). */
    public static boolean meltable(ItemStack stack) {
        if (stack.isEmpty()) return false;
        // Relic forging rework: shards and relics melt into lumen.
        if (relicInput(stack)) return true;
        // rf767: a Mainspring waits on a shelf to be wound into a sundry at the sundry matrix.
        if (HearthPlan.mainspring(stack)) return true;
        return HearthPlan.materialOf(RelicContent.artifacts(), stack) != null;
    }

    /** The heat a material needs (core.workshop.StationLevel#meltLevel). */
    public static int meltLevel(ArtifactMaterial m) {
        return StationLevel.meltLevel(m.minRarity(), m.tier());
    }

    /** Whether a material can be cast into this kind: it fits the kind, and an alloy is never a utility piece (rf490). */
    public static boolean fits(ArtifactMaterial m, ArtifactKind kind, boolean alloy) {
        return m.fits(kind) && !(alloy && kind.category == ArtifactCategory.UTILITY);
    }

    /** rf758: how many Forge Shelves a kiln draws from (each a row of charge slots), nearest first. */
    public static final int MAX_SHELVES = 3;

    /**
     * The Forge Shelves a kiln draws from: the nearest {@link #MAX_SHELVES} touching its walls (rf775, W4 A) or in its room (K3 A), in a fixed
     * order.
     */
    static List<ShelfBlockEntity> shelfBlocks(Level level, BlockPos hearth) {
        List<ShelfBlockEntity> found = new ArrayList<>();
        Stations.Kiln kiln = Stations.kiln(level, hearth);
        if (kiln == null) return found;
        // Touching shelves first, then the room's (workshop rooms, K3 A), each nearest the core first.
        for (BlockPos p : kiln.partAt()) {
            if (found.size() >= MAX_SHELVES) break;
            if (level.getBlockEntity(p) instanceof ShelfBlockEntity s) found.add(s);
        }
        found.sort(Comparator.comparingLong(s -> s.getBlockPos().asLong()));
        return found;
    }

    /** The meltables on the shelves within reach of the kiln, in a fixed order (the load's indices point into it). */
    public static List<Entry> shelves(Level level, BlockPos hearth) {
        List<ShelfBlockEntity> found = shelfBlocks(level, hearth);
        List<Entry> out = new ArrayList<>();
        for (ShelfBlockEntity s : found) {
            for (int i = 0; i < s.slots(); i++) {
                ItemStack st = s.get(i);
                ArtifactMaterial m = st.isEmpty() ? null : HearthPlan.materialOf(RelicContent.artifacts(), st);
                if (m != null) out.add(new Entry(out.size(), s, i, st, m, meltLevel(m)));
            }
        }
        return out;
    }

    /** rf767: a module's cast pours like a charm's (its game's shape); its base names it to the client. */
    public static final ArtifactKind MODULE_FORM = ArtifactKind.CHARM;
    public static final String MODULE_BASE = "@module";

    /**
     * rf767: the Casting Forge (the kiln's controller) used with an empty hand opens the cast at the nearest Casting Table
     * that holds a mold, a matrix or an Exo Schematic. rf770 (L10 B): only a table the kiln's faucets pour into; so do its
     * Kiln Drains and Faucets.
     */
    public static void openFrom(ServerPlayer player, BlockPos hearth) {
        ServerLevel level = player.serverLevel();
        BlockPos best = null;
        for (BlockPos p : channelled(level, hearth)) {
            if (level.getBlockEntity(p) instanceof CastingTableBlockEntity t && !t.get(0).isEmpty() && !pending(p)) {
                best = p;
                break;
            }
        }
        if (best == null) {
            var f = forge(level, hearth);
            String why = Drains.faucets(level, hearth).isEmpty() ? "no_drain" : "no_mold";
            if (f != null) {
                Kilns.read(level, hearth, f);
                Kilns.status(player, f, why);
            } else {
                refuse(player, why);
            }
            return;
        }
        open(player, best);
    }

    /** The Casting Table used with an empty hand: opens the load. */
    public static void open(ServerPlayer player, BlockPos table) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(table) instanceof CastingTableBlockEntity be)) return;
        settle(player); // a kiln left loaded elsewhere is given up first
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/station/casting_table"); // rf754: its guide page
        Watchers.worked(player, table, "casting_table"); // workshop guidance T6
        ItemStack mold = be.get(0);
        // rf772: an Ingot Mold casts the kiln's metal back out as an ingot, no game.
        if (mold.getItem() instanceof com.jams.relicforge.item.IngotMoldItem) {
            Kilns.castOut(player, table, false);
            return;
        }
        // Assemblies: a component mold casts a part (or shot) of the kiln's metal, no game.
        if (mold.getItem() instanceof com.jams.relicforge.item.PartMoldItem && Components.castOut(player, table, mold)) return;
        String lean = com.jams.relicforge.item.MatrixItem.lean(mold);
        if (lean != null) {
            openRelic(player, table, lean);
            return;
        }
        ArtifactKind kind = MoldItem.kind(mold);
        // rf767 (the Hearth replaced, Jams: "all jobs cast"): an Exo Schematic on the table casts its module from one metal.
        boolean module = kind == null && HearthPlan.schematic(mold);
        if (module) kind = MODULE_FORM;
        if (kind == null) {
            refuse(player, "no_mold");
            return;
        }
        // rf770 (L10 B): metal reaches a table only by a faucet on a Kiln Drain, falling or run along channels.
        BlockPos hearth = Drains.feeding(level, table);
        if (hearth == null) {
            refuse(player, Workshop.hearthNear(level, table) == null ? "no_kiln" : "no_drain");
            return;
        }
        Stations.Reading r = Stations.read(level, hearth);
        if (r == null || r.level() < 1 || r.capacity() <= 0) {
            refuse(player, "no_kiln");
            return;
        }
        int need = module ? HearthPlan.MATERIAL_COUNT : Mold.units(kind);
        if (r.capacity() < need) {
            refuse(player, "small_kiln");
            return;
        }
        // A crew's set from one big melt (rf754), along the kiln's Pour Channels (expandable stations, E6 A): every
        // Casting Table a channel run from the Hearth passes, holding a mold of the same kind, fills too, nearest first,
        // as many as the kiln holds.
        List<BlockPos> extras = new ArrayList<>();
        int units = need;
        for (BlockPos p : module ? List.<BlockPos>of() : channelled(level, hearth)) {
            if (p.equals(table) || !(level.getBlockEntity(p) instanceof CastingTableBlockEntity other)) continue;
            if (MoldItem.kind(other.get(0)) != kind || pending(p)) continue;
            if (units + Mold.units(kind) > r.capacity() || extras.size() >= MAX_EXTRA) break;
            extras.add(p.immutable());
            units += Mold.units(kind);
        }
        // Kiln stones: diorite and prismarine walls widen the pour window.
        double window = StationLevel.window(r.level()) * r.quirk().window();
        List<Component> aids = new ArrayList<>();
        int mastery = WorkshopEvents.mastery(player);
        if (mastery > 0) {
            window *= 1 + mastery / 100.0;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.mastery", mastery));
        }
        boolean blaze = player.isCreative() || count(player.getInventory(), s -> s.is(Items.BLAZE_POWDER)) > 0;
        if (blaze && count(player.getInventory(), s -> s.is(Items.BLAZE_POWDER)) > 0) {
            window *= WorkshopService.BLAZE;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.blaze"));
        }
        // rf754 (Q16 A): a second smith crouched at the forge works the bellows: a steadier melt.
        net.minecraft.server.level.ServerPlayer bellows = Coop.partner(player, hearth);
        if (bellows != null) {
            window *= Coop.BELLOWS;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.bellows", bellows.getDisplayName()));
        }
        long seed = Seeds.combine(level.getRandom().nextLong(), Seeds.combine(level.getGameTime(), player.getUUID().getLeastSignificantBits()));
        // Expandable stations: a tall chimney stack lifts the kiln's heat ceiling past its level.
        int ceiling = r.ceiling();
        // rf771 (L2 A): only a lava fire melts Fabled and Mythic metal.
        var fire = forge(level, hearth);
        if (fire == null || !fire.kiln().hot()) ceiling = Math.min(ceiling, com.jams.relicforge.core.workshop.KilnStore.LAVA_HEAT - 1);
        Charge c = new Charge(table.immutable(), hearth.immutable(), kind, module ? MODULE_BASE : MoldItem.base(mold), ceiling, r.capacity(),
                window, seed, level.getGameTime());
        c.module = module;
        c.extras.addAll(extras);
        c.units = units;
        if (!extras.isEmpty()) aids.add(Component.translatable("screen.relicforge.cast.molds", extras.size() + 1));
        CHARGES.put(player.getUUID(), c);
        List<String> options = new ArrayList<>();
        options.add(TAG);
        options.add(kind.id());
        options.add(c.base);
        options.add(String.valueOf(ceiling));
        options.add(String.valueOf(r.capacity()));
        options.add(String.valueOf(units));
        options.add(String.valueOf(CastGame.flecks(seed)));
        options.add(hasFuel(player) ? "fuel" : "nofuel");
        for (Entry e : shelves(level, hearth)) {
            options.add(e.index + "|" + ForgeRegistries.ITEMS.getKey(e.stack.getItem()) + "|" + e.material.id() + "|" + e.stack.getCount()
                    + "|" + e.melt + "|" + (module || e.material.fits(kind) ? 1 : 0));
        }
        // rf769: the kiln's molten store, a layer per material, already melted (its purity rides along).
        var forge = forge(level, hearth);
        if (forge != null) {
            var k = forge.kiln();
            for (Map.Entry<String, Integer> layer : k.molten.entrySet()) {
                ArtifactMaterial m = RelicContent.artifacts().material(layer.getKey()).orElse(null);
                if (m == null) continue;
                String icon = k.icons.getOrDefault(layer.getKey(), "");
                if (ForgeRegistries.ITEMS.getValue(net.minecraft.resources.ResourceLocation.tryParse(icon)) == null
                        || icon.isEmpty()) icon = "minecraft:iron_ingot";
                options.add((STORE_BASE + c.store.size()) + "|" + icon + "|" + m.id() + "|" + layer.getValue() + "|" + meltLevel(m)
                        + "|" + (module || m.fits(kind) ? 1 : 0) + "|" + Math.round(k.purity * 1000) / 1000.0);
                c.store.add(m.id());
            }
        }
        level.playSound(null, table, SoundEvents.GRAVEL_HIT, SoundSource.BLOCKS, 0.6f, 1.1f);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(table, Stage.CAST, false, window, seed, 0,
                List.of(), options, List.of(), 1.0, JobKind.ARTIFACT.ordinal(), Rarity.COMMON.ordinal(), aids, List.of(), false, "none",
                r.rig().station().isEmpty() ? "" : r.rig().encode()));
    }

    /**
     * Expandable stations (E6 A), rf770 (L10 B): the Casting Tables the kiln at {@code hearth} pours into, nearest along the
     * run first: under its faucets, under its Pour Channels or a block lower beside their open ends, under their Output Spouts ({@link Drains}).
     */
    public static List<BlockPos> channelled(Level level, BlockPos hearth) {
        return Drains.positions(Drains.run(level, hearth).tables());
    }

    /** rf766: the faucets, channels and spouts the pour runs through (where it's seen running). */
    public static List<BlockPos> channelCells(Level level, BlockPos hearth) {
        return Drains.positions(Drains.run(level, hearth).cells());
    }

    /** The client's charge: "index:units" per shelf entry. Taken into the kiln if it's a fair one; false if not. */
    public static boolean load(ServerPlayer player, BlockPos table, List<String> picks) {
        Charge c = CHARGES.get(player.getUUID());
        if (c == null || c.loaded || !c.table.equals(table) || player.distanceToSqr(Vec3.atCenterOf(table)) > REACH_SQR) return false;
        if (c.lean != null) return loadRelic(player, c, picks);
        ServerLevel level = player.serverLevel();
        List<Entry> entries = shelves(level, c.hearth);
        Map<Integer, Integer> want = new LinkedHashMap<>();
        for (String p : picks) {
            String[] s = p.split(":");
            try {
                int idx = Integer.parseInt(s[0]), n = Integer.parseInt(s[1]);
                if (n > 0) want.merge(idx, n, Integer::sum);
            } catch (RuntimeException e) {
                return fail(player, c);
            }
        }
        Map<String, Integer> clutch = new LinkedHashMap<>();
        int total = 0;
        // rf769: what's drawn molten from the kiln's store.
        Map<String, Integer> fromStore = new LinkedHashMap<>();
        var forge = forge(level, c.hearth);
        for (java.util.Iterator<Map.Entry<Integer, Integer>> it = want.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Integer> w = it.next();
            if (w.getKey() < STORE_BASE) continue;
            int i = w.getKey() - STORE_BASE;
            if (forge == null || i >= c.store.size()) return fail(player, c);
            String id = c.store.get(i);
            if (forge.kiln().molten.getOrDefault(id, 0) < fromStore.getOrDefault(id, 0) + w.getValue()) return fail(player, c);
            fromStore.merge(id, w.getValue(), Integer::sum);
            clutch.merge(id, w.getValue(), Integer::sum);
            total += w.getValue();
            it.remove();
        }
        for (Map.Entry<Integer, Integer> w : want.entrySet()) {
            if (w.getKey() < 0 || w.getKey() >= entries.size()) return fail(player, c);
            Entry e = entries.get(w.getKey());
            if (w.getValue() > e.stack.getCount() || e.melt > c.level) return fail(player, c);
            clutch.merge(e.material.id(), w.getValue(), Integer::sum);
            total += w.getValue();
        }
        if (c.module) {
            // A module stays one metal (rf490).
            if (total != c.units || total > c.capacity || clutch.size() != 1) return fail(player, c);
        } else {
            if (total != Math.max(Mold.units(c.kind), c.units) || total > c.capacity || Alloying.check(clutch) != Alloying.Problem.NONE) return fail(player, c);
            for (String id : clutch.keySet()) {
                ArtifactMaterial m = RelicContent.artifacts().material(id).orElse(null);
                if (m == null || !fits(m, c.kind, clutch.size() > 1)) return fail(player, c);
            }
        }
        if (!want.isEmpty() && !fuel(player)) return fail(player, c);
        if (!fromStore.isEmpty()) {
            double pure = forge.kiln().purity;
            for (String id : fromStore.keySet()) c.moltenIcons.put(id, forge.kiln().icons.getOrDefault(id, ""));
            if (!forge.kiln().take(fromStore)) return fail(player, c);
            c.molten.putAll(fromStore);
            c.storePurity = pure;
            forge.setChanged();
        }
        for (Map.Entry<Integer, Integer> w : want.entrySet()) {
            Entry e = entries.get(w.getKey());
            ItemStack took = e.stack.split(w.getValue());
            c.taken.add(took);
            e.shelf.changed();
        }
        // The base metal first (rf490).
        String base = Alloying.base(clutch);
        c.clutch.put(base, clutch.get(base));
        clutch.forEach(c.clutch::putIfAbsent);
        c.loaded = true;
        keep(player, c);
        c.loadedAt = level.getGameTime();
        c.rgb = CastFx.colour(c.clutch);
        if (!c.allMolten()) CastFx.melt(level, c.hearth, total + (forge == null ? 0 : forge.kiln().units()), c.capacity, c.rgb);
        level.playSound(null, c.hearth, com.jams.relicforge.registry.ModSounds.forge("fire"), SoundSource.BLOCKS, 1f, 0.8f);
        StationFx.play(level, StationMove.PUMP, StationFx.colour(null), Vec3.atCenterOf(c.hearth).add(0, 0.7, 0));
        return true;
    }

    private static boolean fail(ServerPlayer player, Charge c) {
        refuse(player, "bad_charge");
        return false;
    }

    /** The cast's result: the melt's purity and per-material melts, the flecks skimmed, and the pour's tilt log. */
    public static void result(ServerPlayer player, StageResultPacket msg) {
        Charge c = CHARGES.get(player.getUUID());
        if (c == null || !c.loaded || !c.table.equals(msg.pos())) return;
        if (player.distanceToSqr(Vec3.atCenterOf(msg.pos())) > REACH_SQR) return;
        CHARGES.remove(player.getUUID());
        release(player, c);
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        if (c.lean != null) {
            resultRelic(player, c, msg);
            return;
        }
        if (msg.disaster()) {
            // A meltdown: half the metal is lost in the kiln.
            for (ItemStack s : c.taken) {
                ItemStack half = s.copyWithCount(s.getCount() / 2);
                if (!half.isEmpty()) give(player, half);
            }
            Vec3 at = Vec3.atCenterOf(c.hearth).add(0, 0.6, 0);
            level.playSound(null, c.hearth, com.jams.relicforge.registry.ModSounds.forge("shatter"), SoundSource.BLOCKS, 0.7f, 1.3f);
            level.playSound(null, c.hearth, com.jams.relicforge.registry.ModSounds.forge("quench"), SoundSource.BLOCKS, 1f, 0.6f);
            StationFx.play(level, StationMove.SHATTER, StationFx.colour(null), at);
            CastFx.drain(level, c.hearth);
            putBack(level, c, 0.5);
            return;
        }
        List<String> order = meltOrder(c.clutch);
        CastGame pour = msg.skip() ? null : CastGame.replay(c.kind, c.window, CastGame.decode(msg.runes()));
        double purity, integrity;
        int shuts = 0;
        Map<String, Double> melts = new LinkedHashMap<>();
        if (pour == null) {
            purity = Grading.PLAIN;
            integrity = Grading.PLAIN;
        } else {
            int honest = (c.allMolten() ? 0 : HeatGame.duration(Math.max(1, c.clutch.size()))) + pour.ticks();
            long took = now - c.loadedAt;
            if (took < honest / 4) {
                // Not a cast that could have been poured: it counts as walking away.
                tell(player, Component.translatable("message.relicforge.workshop.rejected"));
                slag(player, c);
                return;
            }
            // rf769: metal drawn molten from the store carries the store's purity; only a melt played here is scored.
            double melt = c.allMolten() ? c.storePurity : Math.min(1, WorkshopService.plausible(clamp(msg.score()), took, honest) + Coop.PUMP * c.pumps);
            int flecks = CastGame.flecks(c.seed);
            int skimmed = Math.max(0, Math.min(flecks, (int) Math.round(msg.aux())));
            purity = CastGame.purity(melt, skimmed, flecks);
            integrity = pour.integrity();
            shuts = pour.shuts();
            double reported = 0;
            for (double d : msg.strengths()) reported += clamp(d);
            reported = msg.strengths().isEmpty() ? 0 : reported / msg.strengths().size();
            double scale = reported <= 0 ? 0 : Math.min(1, melt / reported);
            for (int i = 0; i < order.size() && order.size() > 1; i++) {
                double m = msg.strengths().size() == order.size() ? clamp(msg.strengths().get(i)) * scale : melt;
                melts.put(order.get(i), Math.round(m * 1000) / 1000.0);
            }
        }
        if (c.module) {
            module(player, c, purity, integrity);
            return;
        }
        WorkState w = new WorkState();
        w.kind = JobKind.ARTIFACT;
        w.rules = WorkState.CAST_RULES;
        w.rarity = Rarity.COMMON;
        w.seed = c.seed;
        w.tier = StationLevel.tier(c.level);
        w.lean = c.kind.id();
        w.base = c.base;
        w.integrity = integrity;
        w.cracks = shuts > 0 ? 1 : 0;
        w.clutch.putAll(c.clutch);
        w.melts.putAll(melts);
        w.elements = elements(c.clutch);
        w.scores.put(Stage.CAST, purity);
        if (msg.skip()) w.skipped = true;
        ItemStack piece = WorkpieceNbt.create(w, Alloying.base(c.clutch), c.taken, now);
        WorkpieceNbt.cold(piece); // heat rework: it sets cold in the mold; the anvil heats it for the forging
        // A blueprint's mold is broken to free the casting.
        if (level.getBlockEntity(c.table) instanceof CastingTableBlockEntity be && MoldItem.once(be.get(0))) {
            be.set(0, ItemStack.EMPTY);
            level.playSound(null, c.table, SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 0.8f, 1f);
        }
        CastRelease.hold(level, c.table, piece, player, CastRelease.setTicks(level, c.hearth)); // rf779: it sets in the mold, then leaves by itself
        List<BlockPos> poured = new ArrayList<>();
        poured.add(c.table);
        poured.addAll(c.extras);
        var forge = forge(level, c.hearth);
        float left = forge == null || forge.kiln().units() <= 0 ? 0 : Math.max(0.15f, Math.min(1f, forge.kiln().units() / (float) Math.max(1, c.capacity)));
        CastFx.pour(level, c.hearth, poured, c.rgb, left);
        // rf754: the other molds fill from the same melt: pieces as pure and as sound, each its own seed.
        for (int i = 0; i < c.extras.size(); i++) {
            BlockPos p = c.extras.get(i);
            if (!(level.getBlockEntity(p) instanceof CastingTableBlockEntity other) || MoldItem.kind(other.get(0)) != c.kind) continue;
            WorkState x = WorkpieceNbt.read(piece);
            x.seed = com.jams.relicforge.core.random.Seeds.combine(c.seed, i + 1);
            x.base = MoldItem.base(other.get(0));
            ItemStack extra = WorkpieceNbt.create(x, Alloying.base(c.clutch), List.of(), now);
            WorkpieceNbt.cold(extra);
            CastRelease.hold(level, p, extra, player, CastRelease.setTicks(level, c.hearth));
            if (MoldItem.once(other.get(0))) {
                other.set(0, ItemStack.EMPTY);
                level.playSound(null, p, SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 0.8f, 1f);
            }
            level.playSound(null, p, com.jams.relicforge.registry.ModSounds.forge("hiss"), SoundSource.BLOCKS, 0.6f, 1.3f);
        }
        Vec3 at = Vec3.atCenterOf(c.table).add(0, 0.6, 0);
        level.playSound(null, c.table, com.jams.relicforge.registry.ModSounds.forge("pour"), SoundSource.BLOCKS, 0.8f, 1.2f);
        level.playSound(null, c.table, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.8f, 0.8f);
        StationFx.play(level, StationMove.FINISH, StationFx.colour(null), at, at, 0);
        com.jams.relicforge.journey.Journeys.touch(player, "cast");
    }

    /**
     * rf767: a module's pour: the schematic and its metal become the Exosuit module's work as the Hearth used to start it,
     * already melted (its heat stage done, at the melt's purity), hot for the anvil, where its pattern picks the module.
     */
    private static void module(ServerPlayer player, Charge c, double purity, double integrity) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(c.table) instanceof CastingTableBlockEntity be) || !HearthPlan.schematic(be.get(0))) {
            for (ItemStack s : c.taken) give(player, s.copy());
            return;
        }
        ItemStack schematic = be.get(0).copyWithCount(1);
        List<ItemStack> inputs = new ArrayList<>();
        inputs.add(schematic);
        for (ItemStack s : c.taken) inputs.add(s.copy());
        HearthPlan plan = HearthPlan.of(inputs, RelicContent.worldSalt(level.getServer()));
        if (!plan.ok() || plan.kind() != JobKind.MODULE) {
            for (ItemStack s : c.taken) give(player, s.copy());
            return;
        }
        be.set(0, ItemStack.EMPTY);
        WorkState w = new WorkState();
        w.kind = JobKind.MODULE;
        w.rarity = plan.rarity();
        w.elements = new ArrayList<>(plan.elements());
        w.tier = StationLevel.tier(c.level);
        w.seed = c.seed;
        w.integrity = integrity;
        w.scores.put(Stage.HEAT, purity);
        long now = level.getGameTime();
        ItemStack piece = WorkpieceNbt.create(w, plan.material(), inputs, now);
        WorkpieceNbt.heatNow(piece, now);
        CastFx.pour(level, c.hearth, List.of(c.table), c.rgb);
        CastRelease.hold(level, c.table, piece, player, CastRelease.setTicks(level, c.hearth));
        level.playSound(null, c.table, com.jams.relicforge.registry.ModSounds.forge("pour"), SoundSource.BLOCKS, 0.8f, 1.2f);
        Vec3 at = Vec3.atCenterOf(c.table).add(0, 0.6, 0);
        StationFx.play(level, StationMove.FINISH, StationFx.colour(null), at, at, 0);
    }

    /** The client closed the cast without a result. */
    public static void leave(ServerPlayer player, StageLeavePacket msg) {
        Charge c = CHARGES.get(player.getUUID());
        if (c == null || !c.table.equals(msg.pos())) return;
        CHARGES.remove(player.getUUID());
        release(player, c);
        if (c.loaded) slag(player, c);
    }

    /** A kiln left loaded: the charge comes back out, a unit short (burnt to slag), unless a Phoenix Cinder burns for it. */
    private static void slag(ServerPlayer player, Charge c) {
        // rf769 (L8 A): metal that came molten from the store goes back into it; nothing of it is lost.
        if (c.taken.isEmpty()) {
            putBack(player.serverLevel(), c, 1);
            return;
        }
        CastFx.drain(player.serverLevel(), c.hearth);
        putBack(player.serverLevel(), c, 1);
        boolean saved = WorkshopService.burnCinder(player, c.hearth);
        if (!saved) WorkshopService.botched(player, c.hearth);
        boolean lost = saved;
        for (ItemStack s : c.taken) {
            ItemStack back = s.copy();
            if (!lost && back.getCount() > 0) {
                back.shrink(1);
                lost = true;
            }
            if (!back.isEmpty()) give(player, back);
        }
    }

    /** A player opening a new cast, or logging out, settles the old one: an unloaded kiln costs nothing. */
    private static void settle(ServerPlayer player) {
        Charge c = CHARGES.remove(player.getUUID());
        if (c != null) release(player, c);
        if (c != null && c.loaded) slag(player, c);
    }

    public static void logout(ServerPlayer player) {
        Charge c = CHARGES.remove(player.getUUID());
        if (c != null) release(player, c);
        if (c != null && c.loaded) {
            putBack(player.serverLevel(), c, 1);
            for (ItemStack s : c.taken) give(player, s.copy());
        }
    }

    /**
     * Co-op on a shared kiln: {@code helper} worked the kiln's bellows while other smiths' loaded melts were on it. Each
     * such melt counts the pump (up to {@link Coop#PUMPS}); true if any did.
     */
    public static boolean helped(ServerPlayer helper, BlockPos hearth) {
        boolean any = false;
        for (Map.Entry<UUID, Charge> e : CHARGES.entrySet()) {
            Charge c = e.getValue();
            if (e.getKey().equals(helper.getUUID()) || !c.loaded || c.allMolten() || !c.hearth.equals(hearth) || c.pumps >= Coop.PUMPS) continue;
            c.pumps++;
            any = true;
        }
        return any;
    }

    /** rf754: at most this many molds beside the first pour together. */
    static final int MAX_EXTRA = 4;

    /** rf754: whether anyone's open cast is pouring into the table at {@code pos} (as its own or a sister mold). */
    static boolean pending(BlockPos pos) {
        for (Charge c : CHARGES.values()) if (c.table.equals(pos) || c.extras.contains(pos)) return true;
        return false;
    }

    /** Whether this player has a cast open (loaded or not). */
    public static boolean pending(UUID player) {
        return CHARGES.containsKey(player);
    }

    public static boolean pending(UUID player, BlockPos pos) {
        Charge c = CHARGES.get(player);
        return c != null && c.table.equals(pos);
    }

    // --- relic casts (relic forging rework) ------------------------------------------------------

    /** A shard or a relic: what a relic cast melts into lumen. */
    public static boolean relicInput(ItemStack stack) {
        return com.jams.relicforge.item.RelicNbt.fromStack(stack).isPresent() || com.jams.relicforge.item.RelicShardItem.rarity(stack).isPresent();
    }

    /** One relic input on a shelf. */
    public record RelicEntry(int index, ShelfBlockEntity shelf, int slot, ItemStack stack, boolean relic, Rarity rank) {}

    /** The shards and relics on the shelves within reach of the kiln, in a fixed order. */
    public static List<RelicEntry> relicShelves(Level level, BlockPos hearth) {
        List<ShelfBlockEntity> found = shelfBlocks(level, hearth);
        List<RelicEntry> out = new ArrayList<>();
        for (ShelfBlockEntity s : found) {
            for (int i = 0; i < s.slots(); i++) {
                ItemStack st = s.get(i);
                if (st.isEmpty()) continue;
                var g = com.jams.relicforge.item.RelicNbt.fromStack(st);
                if (g.isPresent()) {
                    out.add(new RelicEntry(out.size(), s, i, st, true, g.get().rarity()));
                    continue;
                }
                var shard = com.jams.relicforge.item.RelicShardItem.rarity(st);
                if (shard.isPresent()) out.add(new RelicEntry(out.size(), s, i, st, false, shard.get()));
                else if (HearthPlan.mainspring(st)) out.add(new RelicEntry(out.size(), s, i, st, false, com.jams.relicforge.sundry.MainspringItem.rank(st)));
            }
        }
        return out;
    }

    /**
     * A matrix on the table: the load shows the shards and relics on the shelves. Options: the tag, "matrix:lean", "",
     * the kiln's level and capacity, 0 units (a relic cast counts its own), the flecks, fuel, the cap's rank, then
     * "index|item|relic or shard|count|rank|ok|name|seed" per entry ("ok": this kiln is hot enough for its rank).
     */
    private static void openRelic(ServerPlayer player, BlockPos table, String lean) {
        ServerLevel level = player.serverLevel();
        BlockPos hearth = Workshop.hearthNear(level, table);
        Stations.Reading r = hearth == null ? null : Stations.read(level, hearth);
        if (r == null || r.level() < 1 || r.capacity() <= 0) {
            refuse(player, "no_kiln");
            return;
        }
        // Kiln stones: diorite and prismarine walls widen the pour window.
        double window = StationLevel.window(r.level()) * r.quirk().window();
        List<Component> aids = new ArrayList<>();
        int mastery = WorkshopEvents.mastery(player);
        if (mastery > 0) {
            window *= 1 + mastery / 100.0;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.mastery", mastery));
        }
        if (count(player.getInventory(), s -> s.is(Items.BLAZE_POWDER)) > 0) {
            window *= WorkshopService.BLAZE;
            aids.add(Component.translatable("screen.relicforge.workshop.aid.blaze"));
        }
        long seed = Seeds.combine(level.getRandom().nextLong(), Seeds.combine(level.getGameTime(), player.getUUID().getLeastSignificantBits()));
        Charge c = new Charge(table.immutable(), hearth.immutable(), null, "", r.level(), r.capacity(), window, seed, level.getGameTime());
        c.lean = lean;
        c.cap = StationLevel.relicCap(r.level());
        // rf771 (L2 A): a Fabled or Mythic relic is cast only over a lava fire.
        var fire = forge(level, hearth);
        if ((fire == null || !fire.kiln().hot()) && c.cap.ordinal() > Rarity.RARE.ordinal()) c.cap = Rarity.RARE;
        CHARGES.put(player.getUUID(), c);
        List<String> options = new ArrayList<>();
        options.add(TAG);
        options.add(com.jams.relicforge.core.workshop.Matrix.pattern(lean));
        options.add("");
        options.add(String.valueOf(r.level()));
        options.add(String.valueOf(r.capacity()));
        options.add("0");
        options.add(String.valueOf(CastGame.flecks(seed)));
        options.add(hasFuel(player) ? "fuel" : "nofuel");
        options.add(c.cap.id());
        for (RelicEntry e : relicShelves(level, hearth)) {
            String name = e.relic ? com.jams.relicforge.item.RelicNbt.fromStack(e.stack).map(g -> g.name()).orElse("") : "";
            long gs = e.relic ? com.jams.relicforge.item.RelicNbt.fromStack(e.stack).map(g -> g.seed()).orElse(0L) : 0L;
            options.add(e.index + "|" + ForgeRegistries.ITEMS.getKey(e.stack.getItem()) + "|" + (e.relic ? "relic" : HearthPlan.mainspring(e.stack) ? "spring" : "shard") + "|" + e.stack.getCount()
                    + "|" + e.rank.id() + "|" + (c.cap.atLeast(e.rank) ? 1 : 0) + "|" + name.replace("|", "/") + "|" + gs);
        }
        // rf773 (L7 A): the kiln's essence, drawn as shards of its rank.
        if (fire != null) {
            String shardId = String.valueOf(ForgeRegistries.ITEMS.getKey(com.jams.relicforge.registry.ModItems.RELIC_SHARD.get()));
            for (Map.Entry<String, Integer> layer : fire.kiln().molten.entrySet()) {
                if (!com.jams.relicforge.core.workshop.KilnStore.essence(layer.getKey())) continue;
                Rarity rank;
                try {
                    rank = Rarity.byId(layer.getKey().substring(com.jams.relicforge.core.workshop.KilnStore.ESSENCE.length()));
                } catch (RuntimeException e) {
                    continue;
                }
                options.add((STORE_BASE + c.essence.size()) + "|" + shardId + "|shard|" + layer.getValue() + "|" + rank.id() + "|"
                        + (c.cap.atLeast(rank) ? 1 : 0) + "|" + "|0");
                c.essence.add(rank);
            }
        }
        level.playSound(null, table, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 0.6f, 1.1f);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(table, Stage.CAST, false, window, seed, 0,
                List.of(), options, List.of(), 1.0, JobKind.SHARDS.ordinal(), Rarity.COMMON.ordinal(), aids, List.of(), false, "none",
                r.rig().station().isEmpty() ? "" : r.rig().encode()));
    }

    /** A relic charge: "index:count" per entry, in the order the smith dragged them (the first relic is the keystone). */
    private static boolean loadRelic(ServerPlayer player, Charge c, List<String> picks) {
        ServerLevel level = player.serverLevel();
        List<RelicEntry> entries = relicShelves(level, c.hearth);
        Map<Integer, Integer> want = new LinkedHashMap<>();
        for (String p : picks) {
            String[] s = p.split(":");
            try {
                int idx = Integer.parseInt(s[0]), n = Integer.parseInt(s[1]);
                if (n > 0) want.merge(idx, n, Integer::sum);
            } catch (RuntimeException e) {
                return fail(player, c);
            }
        }
        List<ItemStack> inputs = new ArrayList<>();
        long keystone = 0;
        // rf773: picks of the kiln's essence, rank to units.
        Map<String, Integer> essence = new LinkedHashMap<>();
        List<ItemStack> fromEssence = new ArrayList<>();
        var fire = forge(level, c.hearth);
        for (Map.Entry<Integer, Integer> w : new ArrayList<>(want.entrySet())) {
            int j = w.getKey() - STORE_BASE;
            if (j < 0) continue;
            if (j >= c.essence.size() || fire == null || !c.cap.atLeast(c.essence.get(j))) return fail(player, c);
            Rarity rank = c.essence.get(j);
            String key = com.jams.relicforge.core.workshop.KilnStore.ESSENCE + rank.id();
            essence.merge(key, w.getValue(), Integer::sum);
            if (fire.kiln().molten.getOrDefault(key, 0) < essence.get(key)) return fail(player, c);
            ItemStack shards = com.jams.relicforge.item.RelicShardItem.create(rank, java.util.Set.of(), w.getValue());
            inputs.add(shards);
            fromEssence.add(shards);
            want.remove(w.getKey());
        }
        for (Map.Entry<Integer, Integer> w : want.entrySet()) {
            if (w.getKey() < 0 || w.getKey() >= entries.size()) return fail(player, c);
            RelicEntry e = entries.get(w.getKey());
            if (w.getValue() > e.stack.getCount() || !c.cap.atLeast(e.rank)) return fail(player, c);
            inputs.add(e.stack.copyWithCount(w.getValue()));
            if (e.relic && keystone == 0) keystone = com.jams.relicforge.item.RelicNbt.fromStack(e.stack).map(g -> g.seed()).orElse(0L);
        }
        HearthPlan plan = HearthPlan.of(inputs, RelicContent.worldSalt(level.getServer()));
        // R13 A: a sundry matrix takes a sundry's charge (a batch of shards, one relic to press); every other matrix a relic's.
        boolean sundry = com.jams.relicforge.core.workshop.Matrix.SUNDRY.equals(c.lean);
        // rf767: a Mainspring with them winds one that keeps its uses (the Hearth's old job).
        if (!plan.ok() || (sundry ? plan.kind() != JobKind.SUNDRY : !plan.kind().relic())) {
            return fail(player, c);
        }
        // Shelf shards and relics need the smith's fuel; essence is already molten.
        if (!want.isEmpty() && !fuel(player)) return fail(player, c);
        if (!essence.isEmpty()) {
            if (!fire.kiln().take(essence)) return fail(player, c);
            fire.setChanged();
            // Taken as shards: given up, they come back as shards (nothing lost).
            for (ItemStack in : fromEssence) c.taken.add(in.copy());
        }
        for (Map.Entry<Integer, Integer> w : want.entrySet()) {
            RelicEntry e = entries.get(w.getKey());
            c.taken.add(e.stack.split(w.getValue()));
            e.shelf.changed();
        }
        c.plan = plan;
        c.keystone = plan.kind() == JobKind.FUSION ? keystone : 0;
        c.phases = plan.kind() == JobKind.FUSION ? c.taken.size() : 1;
        c.loaded = true;
        keep(player, c);
        c.loadedAt = level.getGameTime();
        // rf766: lumen, the colour of its rank, rising in the kiln.
        c.rgb = StationFx.colour(plan.rarity());
        CastFx.melt(level, c.hearth, Math.max(c.taken.size() * 2, 6), c.capacity, c.rgb);
        level.playSound(null, c.hearth, com.jams.relicforge.registry.ModSounds.forge("fire"), SoundSource.BLOCKS, 1f, 0.8f);
        level.playSound(null, c.hearth, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 0.7f);
        StationFx.play(level, StationMove.PUMP, StationFx.colour(plan.rarity()), Vec3.atCenterOf(c.hearth).add(0, 0.7, 0));
        return true;
    }

    /** The relic cast's pour: the lumen runs into the matrix and comes out a hot work, after the fusion's bloom roll. */
    private static void resultRelic(ServerPlayer player, Charge c, StageResultPacket msg) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        HearthPlan plan = c.plan;
        if (msg.disaster()) {
            // A meltdown: the lumen is lost, and shards are left in the kiln (half what went in, at the lowest rank).
            int n = 0;
            Rarity lowest = plan.rarity();
            for (ItemStack s : c.taken) {
                n += s.getCount();
                var g = com.jams.relicforge.item.RelicNbt.fromStack(s);
                Rarity r = g.isPresent() ? g.get().rarity() : com.jams.relicforge.item.RelicShardItem.rarity(s).orElse(lowest);
                if (!r.atLeast(lowest)) lowest = r;
            }
            give(player, com.jams.relicforge.item.RelicShardItem.create(com.jams.relicforge.core.drop.DropTable.shardRank(lowest), java.util.Set.of(),
                    Grading.shatterShards(n)));
            Vec3 at = Vec3.atCenterOf(c.hearth).add(0, 0.6, 0);
            level.playSound(null, c.hearth, com.jams.relicforge.registry.ModSounds.forge("shatter"), SoundSource.BLOCKS, 0.7f, 1.3f);
            level.playSound(null, c.hearth, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
            StationFx.play(level, StationMove.SHATTER, StationFx.colour(plan.rarity()), at);
            CastFx.drain(level, c.hearth);
            return;
        }
        String lean = c.lean;
        CastGame pour = msg.skip() ? null : CastGame.replayMatrix(lean, c.window, CastGame.decode(msg.runes()));
        double purity, integrity;
        int shuts = 0;
        if (pour == null) {
            purity = Grading.PLAIN;
            integrity = Grading.PLAIN;
        } else {
            int honest = HeatGame.duration(c.phases) + pour.ticks();
            long took = now - c.loadedAt;
            if (took < honest / 4) {
                tell(player, Component.translatable("message.relicforge.workshop.rejected"));
                slag(player, c);
                return;
            }
            double melt = WorkshopService.plausible(clamp(msg.score()), took, honest);
            int flecks = CastGame.flecks(c.seed);
            int skimmed = Math.max(0, Math.min(flecks, (int) Math.round(msg.aux())));
            purity = CastGame.purity(melt, skimmed, flecks);
            integrity = pour.integrity();
            shuts = pour.shuts();
        }
        WorkState w = new WorkState();
        w.kind = plan.kind();
        w.rules = WorkState.RELIC_CAST_RULES;
        w.cap = c.cap;
        w.tier = StationLevel.tier(c.level);
        w.lean = com.jams.relicforge.core.workshop.Matrix.leanOf(lean);
        w.integrity = integrity;
        w.cracks = shuts > 0 ? 1 : 0;
        w.elements = new ArrayList<>(plan.elements());
        w.scores.put(Stage.CAST, purity);
        if (msg.skip()) w.skipped = true;
        boolean bloomed = false;
        if (plan.kind() == JobKind.FUSION) {
            List<com.jams.relicforge.core.relic.RelicGenome> relics = new ArrayList<>();
            for (ItemStack s : c.taken) com.jams.relicforge.item.RelicNbt.fromStack(s).ifPresent(relics::add);
            Rarity top = com.jams.relicforge.core.fusion.Fusion.topRarity(relics);
            Rarity ceiling = com.jams.relicforge.core.fusion.FusionOdds.ceilingOf(relics);
            // A kiln too cold for the ceiling can't bloom into it: the fusion stays at its top rank.
            if (!c.cap.atLeast(ceiling)) ceiling = top;
            bloomed = ceiling != top && com.jams.relicforge.core.fusion.FusionOdds.blooms(relics, plan.seed());
            w.rarity = bloomed ? ceiling : top;
            w.floor = bloomed ? top : null;
            w.reach = ceiling;
            w.seed = plan.seed();
            w.keystone = c.keystone;
            w.kindred = com.jams.relicforge.core.fusion.FusionOdds.band(com.jams.relicforge.core.fusion.FusionOdds.kinshipOf(relics))
                    == com.jams.relicforge.core.fusion.FusionOdds.Band.KINDRED;
        } else if (plan.kind() == JobKind.SUNDRY) {
            // R13 A: a sundry at its own rank.
            w.rarity = plan.rarity();
            w.seed = plan.seed() != 0 ? plan.seed() : c.seed;
            w.lean = "";
        } else {
            w.rarity = plan.rarity();
            w.seed = c.seed;
        }
        ItemStack piece = WorkpieceNbt.create(w, plan.material(), c.taken, now);
        if (level.getBlockEntity(c.table) instanceof CastingTableBlockEntity be && com.jams.relicforge.item.MatrixItem.lean(be.get(0)) != null) {
            ItemStack matrix = be.get(0);
            if (com.jams.relicforge.item.MatrixItem.cast(matrix)) {
                be.set(0, ItemStack.EMPTY);
                level.playSound(null, c.table, SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 0.8f, 1f);
            } else {
                be.set(0, matrix);
            }
        }
        CastFx.pour(level, c.hearth, List.of(c.table), StationFx.colour(w.rarity));
        CastRelease.hold(level, c.table, piece, player, CastRelease.setTicks(level, c.hearth));
        Vec3 at = Vec3.atCenterOf(c.table).add(0, 0.6, 0);
        level.playSound(null, c.table, com.jams.relicforge.registry.ModSounds.forge("pour"), SoundSource.BLOCKS, 0.6f, 1.4f);
        if (bloomed) {
            // The bloom: the lumen flashes into the next rank's colour with a rising chime. Nothing is said.
            level.playSound(null, c.table, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, 1.2f);
            level.playSound(null, c.table, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.6f, 1.6f);
            StationFx.play(level, StationMove.RING, StationFx.colour(w.rarity), at);
        } else {
            level.playSound(null, c.table, SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.BLOCKS, 0.6f, 0.8f);
        }
        StationFx.play(level, StationMove.FINISH, StationFx.colour(w.rarity), at, at, 0);
        com.jams.relicforge.journey.Journeys.touch(player, "cast");
    }

    /** An alloy's materials in the order they melt (empty for one material). */
    static List<String> meltOrder(Map<String, Integer> clutch) {
        if (clutch.size() < 2) return List.of();
        List<ArtifactMaterial> mats = new ArrayList<>();
        for (String id : clutch.keySet()) RelicContent.artifacts().material(id).ifPresent(mats::add);
        List<String> out = new ArrayList<>();
        for (ArtifactMaterial m : Alloying.meltOrder(mats)) out.add(m.id());
        return out;
    }

    /** The elements a clutch brings, most units first. */
    static List<String> elements(Map<String, Integer> clutch) {
        Map<String, Integer> el = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : clutch.entrySet()) {
            ArtifactMaterial m = RelicContent.artifacts().material(e.getKey()).orElse(null);
            if (m != null) for (String x : m.elements()) if (Stats.ELEMENTS.contains(x)) el.merge(x, e.getValue(), Integer::sum);
        }
        List<String> out = new ArrayList<>(el.keySet());
        out.sort((a, b) -> el.get(b) - el.get(a));
        return out;
    }

    static boolean hasFuel(ServerPlayer player) {
        return player.isCreative() || count(player.getInventory(), s -> s.is(Items.BLAZE_POWDER) || s.is(ItemTags.COALS)) > 0;
    }

    /** Blaze powder first (it burns hotter), else a coal. */
    private static boolean fuel(ServerPlayer player) {
        if (player.isCreative()) return true;
        return take(player.getInventory(), s -> s.is(Items.BLAZE_POWDER)) || take(player.getInventory(), s -> s.is(ItemTags.COALS));
    }

    private static int count(Inventory inv, java.util.function.Predicate<ItemStack> p) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (p.test(inv.getItem(i))) n += inv.getItem(i).getCount();
        return n;
    }

    private static boolean take(Inventory inv, java.util.function.Predicate<ItemStack> p) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (p.test(s)) {
                s.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    private static void give(ServerPlayer player, ItemStack s) {
        if (!player.getInventory().add(s)) player.drop(s, false);
    }

    private static void tell(ServerPlayer player, Component message) {
        player.displayClientMessage(message.copy().withStyle(net.minecraft.ChatFormatting.YELLOW), true);
    }

    public static void refuse(ServerPlayer player, String why) {
        com.jams.relicforge.juice.Juice.refused(player, Component.translatable("workshop.relicforge.cast." + why)
                .withStyle(net.minecraft.ChatFormatting.YELLOW));
    }

    @Nullable
    static ArtifactKind kindOf(String id) {
        return ArtifactKind.byId(id);
    }
}
