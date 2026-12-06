package com.jams.relicforge.blight;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightConduitBlock;
import com.jams.relicforge.blight.block.BlightPipeBlock;
import com.jams.relicforge.blight.block.BlightSealBlock;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.SpirePlan;
import com.jams.relicforge.core.blight.hegemon.HegemonSpawn;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Convergences (part 3, section 9, step 6): when three or more Hives within 512 blocks are fed 120 between them, their
 * threads join. For a day lit filaments arc across the sky from Heart to Heart; then a Spire ({@link SpirePlan})
 * breaks the surface at their middle, a layer a tick, over a Crucible in the pocket (its Hegemon the strongest Hive's
 * strain + 30). While it stands its Hives don't spread: they feed it, their filaments running into its crown. Killing
 * its Hegemon collapses every one of them, and the Spire comes down after it, crown first, its plinth and veins back
 * to ground (Jams 2026-10-27: no dark Spire left standing as a landmark). If the Hives die before it rises, it fades. Kept on the overworld's data.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Convergences extends SavedData {
    private static final String NAME = RelicForge.MODID + "_blight_convergences";

    static final int ARCING = 0, RISING = 1, STANDING = 2, UNMADE = 3, FALLEN = 4;
    /** A filament with no Hive at its end (mid-game Reprisal): it reaches in from the sky where its heart would be. */
    public static final long SKY = Long.MIN_VALUE;
    /** How often it looks for Hives to converge (per dimension with players in it). */
    private static final int LOOK_EVERY = 2400;
    /** How often, while it stands, its Hives feed it, and how much each. */
    private static final int FEED_EVERY = 2400, FEED = 2;
    private static final int NOT_FALLING = Integer.MIN_VALUE;

    static final class Convergence {
        final int id;
        final ResourceKey<Level> dim;
        final long[] hives;
        final List<BlockPos> hearts;
        final List<Aspect> aspects;
        final int x, z;
        final long seed;
        final int strain;
        final long start;
        int stage;
        /** The Spire's foot (null until its ground is known), and the next layer of it to rise. */
        BlockPos base;
        int layer = -SpirePlan.PLINTH;
        /** Unmade, the next layer of it to come down (from its crown); unset until it starts falling. */
        int fall = NOT_FALLING;
        int crucible = -1;
        /** Its veins cut so far, a bit each (rf228: a Ledger Sever). */
        int severed;
        /** Mid-game spine (B1'): the Crew the Hive Mind is answering; empty for one gathered by neglect. */
        final java.util.Set<java.util.UUID> crew = new java.util.HashSet<>();
        /** Mid-game spine (C1'): its Couriers' doing: food walked in raises its Hegemon, Couriers broken lower it. */
        int shift;
        private SpirePlan.Plan plan;

        Convergence(int id, ResourceKey<Level> dim, long[] hives, List<BlockPos> hearts, List<Aspect> aspects, int x, int z, long seed, int strain, long start) {
            this.id = id;
            this.dim = dim;
            this.hives = hives;
            this.hearts = hearts;
            this.aspects = aspects;
            this.x = x;
            this.z = z;
            this.seed = seed;
            this.strain = strain;
            this.start = start;
        }

        SpirePlan.Plan plan() {
            if (plan == null) plan = SpirePlan.plan(seed, strain);
            return plan;
        }

        Aspect aspect() {
            return aspects.isEmpty() ? Aspect.HOLLOW : aspects.get(0);
        }

        boolean active() {
            return stage < UNMADE;
        }

        /** Whether it's the Hive Mind answering a Crew (it doesn't fade for want of Hives: it called them). */
        boolean reprisal() {
            return !crew.isEmpty();
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            t.putString("Dim", dim.location().toString());
            t.putLongArray("Hives", hives);
            t.putLongArray("Hearts", hearts.stream().mapToLong(BlockPos::asLong).toArray());
            ListTag a = new ListTag();
            for (Aspect asp : aspects) a.add(net.minecraft.nbt.StringTag.valueOf(asp.id()));
            t.put("Aspects", a);
            t.putInt("X", x);
            t.putInt("Z", z);
            t.putLong("Seed", seed);
            t.putInt("Strain", strain);
            t.putLong("Start", start);
            t.putInt("Stage", stage);
            if (base != null) t.putLong("Base", base.asLong());
            t.putInt("Layer", layer);
            if (fall != NOT_FALLING) t.putInt("Fall", fall);
            t.putInt("Crucible", crucible);
            t.putInt("Severed", severed);
            t.putInt("Shift", shift);
            ListTag cr = new ListTag();
            for (java.util.UUID u : crew) cr.add(net.minecraft.nbt.NbtUtils.createUUID(u));
            t.put("Crew", cr);
            return t;
        }

        static Convergence load(CompoundTag t) {
            List<BlockPos> hearts = new ArrayList<>();
            for (long p : t.getLongArray("Hearts")) hearts.add(BlockPos.of(p));
            List<Aspect> aspects = new ArrayList<>();
            for (Tag a : t.getList("Aspects", Tag.TAG_STRING)) aspects.add(Aspect.byId(a.getAsString()));
            Convergence c = new Convergence(t.getInt("Id"), ResourceKey.create(Registries.DIMENSION, new ResourceLocation(t.getString("Dim"))),
                    t.getLongArray("Hives"), hearts, aspects, t.getInt("X"), t.getInt("Z"), t.getLong("Seed"), t.getInt("Strain"), t.getLong("Start"));
            c.stage = t.getInt("Stage");
            if (t.contains("Base")) c.base = BlockPos.of(t.getLong("Base"));
            c.layer = t.getInt("Layer");
            if (t.contains("Fall")) c.fall = t.getInt("Fall"); // without it an unmade Spire (left standing before) starts falling
            c.crucible = t.getInt("Crucible");
            c.severed = t.getInt("Severed");
            c.shift = t.getInt("Shift");
            for (Tag u : t.getList("Crew", Tag.TAG_INT_ARRAY)) c.crew.add(net.minecraft.nbt.NbtUtils.loadUUID(u));
            return c;
        }
    }

    private final List<Convergence> all = new ArrayList<>();
    private int nextId;

    List<Convergence> all() {
        return all;
    }

    public static Convergences of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Convergences::load, Convergences::new, NAME);
    }

    private static Convergences load(CompoundTag t) {
        Convergences cs = new Convergences();
        for (Tag c : t.getList("Convergences", Tag.TAG_COMPOUND)) cs.all.add(Convergence.load((CompoundTag) c));
        cs.nextId = t.getInt("NextId");
        return cs;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag l = new ListTag();
        for (Convergence c : all) l.add(c.save());
        t.put("Convergences", l);
        t.putInt("NextId", nextId);
        return t;
    }

    /** Whether {@code hive} is part of a Convergence that still stands (it doesn't spread: it feeds it). */
    public static boolean feeding(ServerLevel level, long hive) {
        for (Convergence c : of(level.getServer()).all) {
            if (!c.active() || !c.dim.equals(level.dimension())) continue;
            for (long h : c.hives) if (h == hive) return true;
        }
        return false;
    }

    // --- coming together ------------------------------------------------------------------------------------------

    /** Its Hives in this dimension as a Convergence sees them, those already in one left out. */
    private static List<HegemonSpawn.HiveAt> candidates(ServerLevel level, Convergences cs) {
        long now = level.getGameTime();
        List<HegemonSpawn.HiveAt> out = new ArrayList<>();
        for (Hives.Hive h : Hives.of(level).all()) {
            if (feeding(level, h.id)) continue;
            if (HiveWorks.mastDown(h)) continue; // its Mast broken, it can't reach out (rf216)
            out.add(new HegemonSpawn.HiveAt(h.id, h.heart.getX(), h.heart.getZ(), h.food(), h.strain(now)));
        }
        return out;
    }

    private static void look(ServerLevel level) {
        if (com.jams.relicforge.archivist.godbox.Cure.dormant(level)) return; // no new Convergences in a cured dish
        // Tone-down T4: calm, Hives left alone never converge; a Convergence comes only when a Crew calls it (Summons).
        if (!com.jams.relicforge.core.blight.BlightPace.neglectConverges(Hives.pace(level))) return;
        Convergences cs = of(level.getServer());
        List<HegemonSpawn.HiveAt> group = HegemonSpawn.converge(candidates(level, cs));
        if (group.isEmpty()) return;
        double[] c = HegemonSpawn.centre(group);
        if (!Crucibles.allowed(level, BlockPos.containing(c[0], 64, c[1]))) return;
        begin(level, group, level.getGameTime());
    }

    /** Its threads join: the filaments start to arc. */
    private static Convergence begin(ServerLevel level, List<HegemonSpawn.HiveAt> group, long start) {
        Convergences cs = of(level.getServer());
        Hives hs = Hives.of(level);
        double[] mid = HegemonSpawn.centre(group);
        // Round their middle, so the filaments run Heart to Heart round a ring.
        List<HegemonSpawn.HiveAt> ring = new ArrayList<>(group);
        ring.sort(Comparator.comparingDouble(h -> Math.atan2(h.z() - mid[1], h.x() - mid[0])));
        long[] ids = new long[ring.size()];
        List<BlockPos> hearts = new ArrayList<>();
        List<Aspect> aspects = new ArrayList<>();
        int strongest = 0;
        long seed = 0x6E5C0L;
        for (int i = 0; i < ring.size(); i++) {
            Hives.Hive h = hs.byId(ring.get(i).id());
            ids[i] = ring.get(i).id();
            hearts.add(h.heart);
            aspects.add(h.aspect);
            strongest = Math.max(strongest, ring.get(i).strain());
            seed = Seeds.combine(seed, ids[i]);
        }
        // The strongest Hive's aspect leads (its colour is the Hegemon's until phase 3).
        int lead = 0;
        for (int i = 0; i < ring.size(); i++) if (ring.get(i).strain() > ring.get(lead).strain()) lead = i;
        aspects.add(0, aspects.remove(lead));
        Convergence c = new Convergence(cs.nextId++, level.dimension(), ids, hearts, aspects, (int) Math.round(mid[0]), (int) Math.round(mid[1]),
                seed, HegemonSpawn.convergenceStrain(strongest), start);
        cs.all.add(c);
        cs.setDirty();
        // P4: the filaments across the sky tell it, with far thunder; no chat line narrating them.
        for (ServerPlayer p : level.players()) if (near(p, c, 600)) p.playNotifySound(SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.AMBIENT, 0.5f, 0.5f);
        return c;
    }

    private static boolean near(ServerPlayer p, Convergence c, double r) {
        return Math.hypot(p.getX() - c.x, p.getZ() - c.z) <= r;
    }

    // --- the Hive Mind answers (mid-game spine, B1') ----------------------------------------------------------------

    /**
     * The Hive Mind answers {@code crew} (they've hurt it enough): a Convergence gathers at {@code site} for a Hegemon of
     * {@code strain}. Its filaments run from the nearest Hives not already feeding one (up to five); with fewer than
     * three, the rest reach in from the sky round it. No words: the sky says it. False where no Hegemon may rise (too
     * near spawn or another, none dethroned yet, Peaceful, the rule off, a cured dish).
     */
    public static boolean answer(ServerLevel level, java.util.Collection<java.util.UUID> crew, BlockPos site, int strain) {
        if (!Crucibles.allowed(level, site)) return false; // a cured dish still answers (I1): lingering Hives draw it
        Convergences cs = of(level.getServer());
        Hives hs = Hives.of(level);
        List<Hives.Hive> near = new ArrayList<>();
        for (Hives.Hive h : hs.all()) {
            if (feeding(level, h.id) || HiveWorks.mastDown(h)) continue;
            if (Math.hypot(h.heart.getX() - site.getX(), h.heart.getZ() - site.getZ()) <= HegemonSpawn.REACH) near.add(h);
        }
        near.sort(Comparator.comparingDouble(h -> h.heart.distSqr(site)));
        if (near.size() > HegemonSpawn.CONVERGE_MOST) near = new ArrayList<>(near.subList(0, HegemonSpawn.CONVERGE_MOST));
        List<long[]> ring = new ArrayList<>(); // id, x, y, z
        List<Aspect> asp = new ArrayList<>();
        for (Hives.Hive h : near) {
            ring.add(new long[]{h.id, h.heart.getX(), h.heart.getY(), h.heart.getZ()});
            asp.add(h.aspect);
        }
        Aspect here = Aspect.of(level.dimension().location().toString(), site.getY(), false);
        int skies = Math.max(0, HegemonSpawn.CONVERGE_HIVES - ring.size());
        double turn = level.getRandom().nextDouble() * Math.PI * 2;
        for (int i = 0; i < skies; i++) {
            double[] p = com.jams.relicforge.core.blight.spine.SpineRules.skyAnchor(site.getX(), site.getZ(), i, skies, turn);
            ring.add(new long[]{SKY, Math.round(p[0]), site.getY() + com.jams.relicforge.core.blight.spine.SpineRules.SKY_UP, Math.round(p[1])});
            asp.add(here);
        }
        // Round their middle, as a Convergence of neglect runs.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(i -> Math.atan2(ring.get(i)[3] - site.getZ(), ring.get(i)[1] - site.getX())));
        long[] ids = new long[ring.size()];
        List<BlockPos> hearts = new ArrayList<>();
        List<Aspect> aspects = new ArrayList<>();
        long seed = Seeds.combine(0x6E5C1L, site.asLong() ^ level.getGameTime());
        for (int k = 0; k < order.size(); k++) {
            long[] r = ring.get(order.get(k));
            ids[k] = r[0];
            hearts.add(new BlockPos((int) r[1], (int) r[2], (int) r[3]));
            aspects.add(asp.get(order.get(k)));
            seed = Seeds.combine(seed, r[0]);
        }
        // The nearest real Hive's aspect leads; with none, the place's own.
        int lead = 0;
        for (int k = 0; k < ids.length; k++) if (ids[k] != SKY) { lead = k; break; }
        aspects.add(0, aspects.remove(lead));
        Convergence c = new Convergence(cs.nextId++, level.dimension(), ids, hearts, aspects, site.getX(), site.getZ(), seed, strain, level.getGameTime());
        c.crew.addAll(crew);
        cs.all.add(c);
        cs.setDirty();
        level.playSound(null, site, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 8f, 0.4f);
        return true;
    }

    /** Its first Hive that is one (not a filament from the sky), for its Crucible; {@link #SKY} with none. */
    private static long lead(Convergence c) {
        for (long h : c.hives) if (h != SKY) return h;
        return SKY;
    }

    /** The Convergence {@code id}, or null. */
    static Convergence byId(MinecraftServer server, int id) {
        for (Convergence c : of(server).all) if (c.id == id) return c;
        return null;
    }

    /** Whether the Hive Mind is answering {@code who} already (a Reprisal Convergence for their Crew still stands). */
    public static boolean answering(net.minecraft.server.MinecraftServer server, java.util.UUID who) {
        for (Convergence c : of(server).all) if (c.active() && c.crew.contains(who)) return true;
        return false;
    }

    // --- ticking --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        if (level.dimension().equals(ModDimensions.POCKET) || level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return;
        long now = level.getGameTime();
        Convergences cs = of(level.getServer());
        // Final review 1: under glass, no Convergence gathers and one under way holds still (an unmade one still falls).
        boolean asleep = com.jams.relicforge.secret.Containment.contained(level.getServer());
        if (!asleep && now % LOOK_EVERY == LOOK_EVERY / 2 && !level.players().isEmpty()) look(level);
        for (Convergence c : List.copyOf(cs.all)) {
            if (!c.dim.equals(level.dimension())) continue;
            if (c.stage == UNMADE) fall(level, cs, c, now);
            else if (c.active() && !asleep) tick(level, cs, c, now);
        }
    }

    private static void tick(ServerLevel level, Convergences cs, Convergence c, long now) {
        switch (c.stage) {
            case ARCING -> {
                if (!c.reprisal() && now % 20 == 0 && alive(level, c) < HegemonSpawn.CONVERGE_HIVES) {
                    fade(level, cs, c);
                    return;
                }
                if (now % 10 == 0) arcs(level, c, now, false);
                if (now % 20 == 0) Couriers.send(level, c, now);
                if (now - c.start >= HegemonSpawn.ARC_TICKS) {
                    Couriers.forget(c.id);
                    c.stage = RISING;
                    cs.setDirty();
                }
            }
            case RISING -> {
                if (c.base == null) {
                    if (!level.hasChunkAt(new BlockPos(c.x, 64, c.z))) return; // it waits for someone to be there
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.x, c.z);
                    c.base = new BlockPos(c.x, Math.max(level.getMinBuildHeight() + SpirePlan.PLINTH + 1, y), c.z);
                    open(level, cs, c);
                    cs.setDirty();
                }
                if (!level.hasChunkAt(c.base)) return;
                rise(level, cs, c);
                if (now % 10 == 0) arcs(level, c, now, true);
            }
            case STANDING -> {
                if (now % 40 == 0) arcs(level, c, now, true);
                if (now % FEED_EVERY == 0) Crucibles.feed(level.getServer(), c.crucible, FEED * alive(level, c));
                // Its Hegemon beaten but the Spire never told (a save from between the two): it's unmade now.
                if (now % 200 == 0) {
                    Crucibles.Crucible cr = Crucibles.of(level.getServer()).byId(c.crucible);
                    if (cr != null && cr.beaten) unmade(level.getServer(), c.crucible);
                }
            }
            default -> {}
        }
    }

    /** How many of its Hives still live. */
    private static int alive(ServerLevel level, Convergence c) {
        Hives hs = Hives.of(level);
        int n = 0;
        for (long h : c.hives) if (hs.byId(h) != null) n++;
        return n;
    }

    /**
     * A season turn (season soft wipe, Q7 B): every Convergence is over. One still arcing just ends; a Spire, standing or
     * part risen, is unmade and comes down as an unmade Spire does ({@link #fall}).
     */
    static void seasonEnd(MinecraftServer server) {
        Convergences cs = of(server);
        for (Convergence c : List.copyOf(cs.all)) {
            if (!c.active()) continue;
            if (c.base == null) cs.all.remove(c);
            else c.stage = UNMADE;
        }
        cs.setDirty();
    }

    /** Its Hives died before it rose: it's over. */
    private static void fade(ServerLevel level, Convergences cs, Convergence c) {
        cs.all.remove(c);
        cs.setDirty();
        Component msg = Component.translatable("blight.relicforge.convergence_fades");
        for (ServerPlayer p : level.players()) if (near(p, c, 600)) p.displayClientMessage(msg, true);
    }

    /** The filaments: Heart to Heart round the ring across the sky (once the Spire stands, each Heart into its crown). */
    private static void arcs(ServerLevel level, Convergence c, long now, boolean toSpire) {
        List<ServerPlayer> watching = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (near(p, c, 640)) watching.add(p);
        if (watching.isEmpty()) return;
        Hives hs = Hives.of(level);
        int n = c.hearts.size();
        V3 crown = c.base == null ? null : new V3(c.base.getX() + 0.5, c.base.getY() + Math.max(8, c.layer), c.base.getZ() + 0.5);
        for (int i = 0; i < n; i++) {
            boolean sky = c.hives[i] == SKY;
            if (!sky && hs.byId(c.hives[i]) == null) continue;
            BlockPos h = c.hearts.get(i);
            BlockPos mast = sky ? null : HiveWorks.mastTop(hs.byId(c.hives[i])); // from its Mast's lens while it stands (rf216)
            V3 a = mast != null ? new V3(mast.getX() + 0.5, mast.getY() + 0.5, mast.getZ() + 0.5) : new V3(h.getX() + 0.5, h.getY() + 1.5, h.getZ() + 0.5);
            V3 b;
            if (toSpire && crown != null) b = crown;
            else {
                if (c.hives[(i + 1) % n] != SKY && hs.byId(c.hives[(i + 1) % n]) == null) continue;
                BlockPos o = c.hearts.get((i + 1) % n);
                b = new V3(o.getX() + 0.5, o.getY() + 1.5, o.getZ() + 0.5);
            }
            int col = c.aspects.get(Math.min(i + 1, c.aspects.size() - 1)).colour;
            int points = Math.max(24, (int) (Math.hypot(b.x() - a.x(), b.z() - a.z()) / 6));
            double pulse = (now / 10 % 30) / 30.0;
            // The arc as six straight trails, one cue each (was one dust mote per point).
            for (int k = 0; k < 6; k++) {
                V3 u = HegemonSpawn.arc(a, b, k / 6.0), w = HegemonSpawn.arc(a, b, (k + 1) / 6.0);
                for (ServerPlayer p : watching) SceneFx.tintTo(p, col, SceneVerb.TRAIL, SceneLook.CHITIN, new Vec3(u.x(), u.y(), u.z()), new Vec3(w.x(), w.y(), w.z()), 0.3f, Math.max(1, points / 24));
            }
            // A bright pulse running along it, Heart to Heart (or into the Spire).
            V3 at = HegemonSpawn.arc(a, b, pulse);
            for (ServerPlayer p : watching) SceneFx.tintTo(p, 0, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(at.x(), at.y(), at.z()), new Vec3(at.x(), at.y(), at.z()), 0.45f, 1); // was END_ROD
        }
    }

    // --- the Spire ------------------------------------------------------------------------------------------------

    /** Its Crucible starts growing in the pocket as the Spire starts to rise. */
    private static void open(ServerLevel level, Convergences cs, Convergence c) {
        int[] land = c.plan().landing();
        Crucibles.Crucible cr = Crucibles.spawn(level.getServer(), Crucibles.Source.CONVERGENCE, Seeds.combine(c.seed, 0xC0FL), c.strain + c.shift,
                c.aspect(), lead(c), null, level.dimension(), c.base, level.dimension(), c.base.offset(land[0], land[1], land[2]));
        if (cr != null) c.crucible = cr.id;
        level.playSound(null, c.base, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 6f, 0.3f); // P4: the rising Spire is the tell, no chat
    }

    /** A layer of the Spire a tick, from the bottom of its plinth up; then its veins and its seal. */
    private static void rise(ServerLevel level, Convergences cs, Convergence c) {
        SpirePlan.Plan plan = c.plan();
        int aspect = c.aspect().ordinal();
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState lattice = ModBlocks.BLIGHT_LATTICE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState conduit = ModBlocks.BLIGHT_CONDUIT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        BlockState pipe = ModBlocks.BLIGHT_PIPE.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        int r = plan.radius() + 3, top = plan.height() + 8;
        if (c.layer <= top) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            int y = c.layer;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    SpirePlan.Block b = plan.block(x, y, z);
                    if (b == SpirePlan.Block.NONE) continue;
                    at.set(c.base.getX() + x, c.base.getY() + y, c.base.getZ() + z);
                    if (level.getBlockEntity(at) != null || level.getBlockState(at).is(Blocks.BEDROCK)) continue;
                    BlockState s = switch (b) {
                        case SHELL -> BlightBlocks.finish(plan.finish(x, y, z), aspect);
                        case COMB -> comb;
                        case LATTICE -> lattice;
                        case PIPE -> ModBlocks.BLIGHT_PIPE.get().joined(level, at, pipe);
                        default -> Blocks.AIR.defaultBlockState();
                    };
                    level.setBlock(at, s, 2);
                }
            }
            if (y % 6 == 0) level.playSound(null, c.base.above(Math.max(0, y)), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 4f, 0.4f + y * 0.01f);
            if (y >= 0 && y % 2 == 0) {
                SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.base.getX() + 0.5, c.base.getY() + y, c.base.getZ() + 0.5), (float) Math.max(0.2, plan.radiusAt(y) * 0.6 * 1.5), 4); // was SCULK_SOUL
            }
            c.layer++;
            cs.setDirty();
            return;
        }
        // Its veins over the ground, and its seal down. rf590: a conduit folds up a one-block step by itself (its riser);
        // up a taller one the vein climbs as a lit pipe sunk in the step's face, from a socket on the low conduit up
        // into the high one's slab.
        for (SpirePlan.Vein v : plan.veins()) {
            BlockPos last = null;
            for (int[] cell : v.cells()) {
                int gx = c.base.getX() + cell[0], gz = c.base.getZ() + cell[1];
                if (!level.hasChunkAt(new BlockPos(gx, c.base.getY(), gz))) {
                    last = null;
                    continue;
                }
                int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz) - 1;
                BlockPos at = new BlockPos(gx, gy, gz);
                if (level.getBlockEntity(at) != null || level.getBlockState(at).isAir()) {
                    last = null;
                    continue;
                }
                level.setBlock(at, conduit, 2);
                if (last != null && Math.abs(at.getY() - last.getY()) > 1) {
                    BlockPos low = at.getY() < last.getY() ? at : last, high = low == at ? last : at;
                    // Sunk into the face of the step under the high conduit: in from the low one's socket at its foot,
                    // up into the high one's slab from below.
                    for (int y = low.getY(); y < high.getY(); y++) {
                        BlockPos q = new BlockPos(high.getX(), y, high.getZ());
                        if (level.getBlockEntity(q) == null && !level.getBlockState(q).is(Blocks.BEDROCK))
                            level.setBlock(q, ModBlocks.BLIGHT_PIPE.get().joined(level, q, pipe), 2);
                    }
                }
                last = at;
            }
        }
        int[] s = plan.seal();
        level.setBlock(c.base.offset(s[0], s[1], s[2]), ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect)
                .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.DOWN).setValue(BlightSealBlock.OPEN, true), 3);
        c.stage = STANDING;
        cs.setDirty();
    }

    /** How much a Spire's Hegemon is weakened for each vein cut before it rises (part 3 section 9). */
    static final int SEVER_STRAIN = 5;

    /**
     * A lit conduit broke (rf228): if it lay on one of a standing Spire's veins, that vein is cut, the rest of it goes
     * dark, and the Hegemon its Crucible will raise is weaker for it (until it has risen).
     */
    public static void veinCut(ServerLevel level, BlockPos pos) {
        Convergences cs = of(level.getServer());
        for (Convergence c : cs.all) {
            if (c.stage != STANDING || c.base == null || !level.dimension().equals(c.dim)) continue;
            List<SpirePlan.Vein> veins = c.plan().veins();
            for (int v = 0; v < veins.size(); v++) {
                if ((c.severed & (1 << v)) != 0) continue;
                boolean on = false;
                for (int[] cell : veins.get(v).cells()) {
                    if (c.base.getX() + cell[0] == pos.getX() && c.base.getZ() + cell[1] == pos.getZ() && Math.abs(pos.getY() - c.base.getY()) <= 12) {
                        on = true;
                        break;
                    }
                }
                if (!on) continue;
                c.severed |= 1 << v;
                cs.setDirty();
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int[] cell : veins.get(v).cells()) {
                    for (int dy = -12; dy <= 12; dy++) {
                        at.set(c.base.getX() + cell[0], c.base.getY() + dy, c.base.getZ() + cell[1]);
                        BlockState st = level.getBlockState(at);
                        darken(level, at);
                    }
                }
                Crucibles.feed(level.getServer(), c.crucible, -SEVER_STRAIN);
                level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 4f, 0.5f);
                Component msg = Component.translatable("blight.relicforge.vein_severed", Integer.bitCount(c.severed), veins.size());
                for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(pos, 64)) p.displayClientMessage(msg, true);
                Ledger.credit(level, com.jams.relicforge.core.blight.ledger.QuestKind.SEVER, c.id, pos, 48, 1);
                return;
            }
        }
    }

    /** A player crouched on an open seal: if it's a Spire's, down they go into its Crucible. */
    static boolean descend(ServerPlayer p, BlockPos seal) {
        // Every Convergence whose Spire's seal is here: an old one can share its place with the one standing now (rf601),
        // so the one whose Crucible still waits is taken first, then a beaten one; one with no Crucible left never blocks.
        Crucibles.Crucible best = null;
        int found = 0;
        for (Convergence c : of(p.server).all) {
            if (c.base == null || c.stage < STANDING || !p.level().dimension().equals(c.dim)) continue;
            int[] s = c.plan().seal();
            if (!seal.equals(c.base.offset(s[0], s[1], s[2]))) continue;
            found++;
            Crucibles.Crucible cr = Crucibles.of(p.server).byId(c.crucible);
            if (cr == null) continue;
            if (best == null || (best.beaten && !cr.beaten) || (c.stage == STANDING && best.beaten == cr.beaten)) best = cr;
        }
        if (best == null) {
            if (found > 0) RelicForge.LOGGER.warn("[Relicforge] Spire seal at {}: {} Convergence(s) here, none with a Crucible", seal.toShortString(), found);
            return false;
        }
        if (!Crucibles.of(p.server).built(best.id)) {
            p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
            return true;
        }
        Crucibles.enter(p, best);
        return true;
    }

    /**
     * Its Hegemon is dead: every one of its Hives collapses, and the Spire goes dark (its conduits and veins unlit),
     * then comes down ({@link #fall}).
     */
    static void unmade(MinecraftServer server, int crucible) {
        Convergences cs = of(server);
        for (Convergence c : cs.all) {
            if (c.crucible != crucible || !c.active()) continue;
            c.stage = UNMADE;
            cs.setDirty();
            ServerLevel level = server.getLevel(c.dim);
            if (level == null) return;
            Hives hs = Hives.of(level);
            for (long id : c.hives) {
                Hives.Hive h = hs.byId(id);
                if (h == null) continue;
                level.removeBlock(h.heart, false);
                Hives.collapse(level, h, null);
            }
            if (c.base != null) {
                SpirePlan.Plan plan = c.plan();
                int r = plan.radius() + 3;
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int y = -1; y <= plan.height(); y++) {
                    for (int x = -r; x <= r; x++) {
                        for (int z = -r; z <= r; z++) {
                            at.set(c.base.getX() + x, c.base.getY() + y, c.base.getZ() + z);
                            darken(level, at);
                        }
                    }
                }
                for (SpirePlan.Vein v : plan.veins()) {
                    for (int[] cell : v.cells()) {
                        int gx = c.base.getX() + cell[0], gz = c.base.getZ() + cell[1];
                        for (int dy = -8; dy <= 8; dy++) darken(level, at.set(gx, c.base.getY() + dy, gz));
                    }
                }
            }
            // P4: the darkening veins are the tell, with a low toll for those near; no chat.
            for (ServerPlayer p : level.players()) if (near(p, c, 600)) p.playNotifySound(SoundEvents.BELL_RESONATE, SoundSource.AMBIENT, 0.8f, 0.5f);
            return;
        }
    }

    /**
     * An unmade Spire comes down (Jams 2026-10-27): a layer every other tick from its crown, only the Blight's own
     * blocks and never one a player set; its plinth goes back to the ground round it, then its veins go. It waits while
     * any of it is unloaded. Spires left standing by older versions fall the same way.
     */
    private static void fall(ServerLevel level, Convergences cs, Convergence c, long now) {
        if (c.base == null) {
            c.stage = FALLEN;
            cs.setDirty();
            return;
        }
        SpirePlan.Plan plan = c.plan();
        int r = plan.radius() + 3;
        if (now % 2 != 0 || !level.hasChunksAt(c.base.getX() - r, c.base.getZ() - r, c.base.getX() + r, c.base.getZ() + r)) return;
        if (c.fall == NOT_FALLING) c.fall = plan.height() + 8;
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        if (c.fall >= -SpirePlan.PLINTH) {
            int y = c.fall;
            BlockState fill = y < 0 ? ground(level, c, plan, y) : Blocks.AIR.defaultBlockState();
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    at.set(c.base.getX() + x, c.base.getY() + y, c.base.getZ() + z);
                    // rf590: a Spire risen before its spirals were pipes has its old flat conduits where the plan has none.
                    if (plan.block(x, y, z) == SpirePlan.Block.NONE && !level.getBlockState(at).is(ModBlocks.BLIGHT_CONDUIT.get())) continue;
                    if (!Hives.blightMade(level.getBlockState(at)) || placed.placed(at)) continue;
                    level.setBlock(at, fill, 2);
                }
            }
            if (y % 4 == 0) {
                BlockPos mid = c.base.above(Math.max(0, y));
                level.playSound(null, mid, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 4f, 0.5f);
                double w = plan.radiusAt(Math.max(0, y)) * 0.6;
                SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(mid.getX() + 0.5, mid.getY() + 0.5, mid.getZ() + 0.5), (float) Math.max(0.2, w * 1.5), 3); // was SCULK_SOUL
            }
            c.fall--;
            cs.setDirty();
            return;
        }
        // Its veins over the ground go last, back to the ground under them.
        for (SpirePlan.Vein v : plan.veins()) {
            for (int[] cell : v.cells()) {
                int gx = c.base.getX() + cell[0], gz = c.base.getZ() + cell[1];
                if (!level.hasChunkAt(at.set(gx, c.base.getY(), gz))) continue;
                for (int dy = -12; dy <= 12; dy++) {
                    at.set(gx, c.base.getY() + dy, gz);
                    if (placed.placed(at)) continue;
                    // The pipes it climbed a tall step by (rf590): ground again where they were sunk in it.
                    if (level.getBlockState(at).is(ModBlocks.BLIGHT_PIPE.get())) {
                        int solid = 0;
                        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(at.relative(d)).isSolidRender(level, at.relative(d))) solid++;
                        level.setBlock(at, solid >= 2 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                    }
                    if (!level.getBlockState(at).is(ModBlocks.BLIGHT_CONDUIT.get())) continue;
                    BlockState under = level.getBlockState(at.below());
                    BlockState to = under.is(Blocks.DIRT) || under.is(Blocks.GRASS_BLOCK) ? Blocks.GRASS_BLOCK.defaultBlockState()
                            : under.isAir() || !under.getFluidState().isEmpty() || level.getBlockEntity(at.below()) != null ? Blocks.AIR.defaultBlockState() : under;
                    level.setBlock(at, to, 2);
                }
            }
        }
        c.stage = FALLEN;
        cs.setDirty();
    }

    /** What a layer {@code y} (below its foot) of a fallen Spire's plinth goes back to: the ground beside it, else dirt or stone. */
    private static BlockState ground(ServerLevel level, Convergence c, SpirePlan.Plan plan, int y) {
        int off = plan.radius() + 6;
        for (int[] d : new int[][]{{off, 0}, {-off, 0}, {0, off}, {0, -off}}) {
            BlockPos p = c.base.offset(d[0], y, d[1]);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !s.getFluidState().isEmpty() || Hives.blightMade(s) || level.getBlockEntity(p) != null || !s.isCollisionShapeFullBlock(level, p)) continue;
            return s.is(Blocks.GRASS_BLOCK) && y < -1 ? Blocks.DIRT.defaultBlockState() : s;
        }
        return (y >= -3 ? (y == -1 ? Blocks.GRASS_BLOCK : Blocks.DIRT) : Blocks.STONE).defaultBlockState();
    }

    private static void darken(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (s.is(ModBlocks.BLIGHT_CONDUIT.get()) && s.getValue(BlightConduitBlock.LIT)) level.setBlock(at, s.setValue(BlightConduitBlock.LIT, false), 2);
        // rf590: its spiral pipes, and the pipes its veins climb steps by.
        else if (s.is(ModBlocks.BLIGHT_PIPE.get()) && !s.getValue(BlightPipeBlock.DARK)) level.setBlock(at, s.setValue(BlightPipeBlock.DARK, true), 2);
    }

    // --- debug ----------------------------------------------------------------------------------------------------

    /**
     * For the debug command: the Hives within 512 of the one nearest {@code p} converge now, however fed (at least
     * {@link HegemonSpawn#CONVERGE_HIVES}); with {@code now}, their day of filaments is skipped.
     */
    public static String force(ServerPlayer p, boolean now) {
        ServerLevel level = p.serverLevel();
        Convergences cs = of(p.server);
        Hives.Hive near = Hives.of(level).nearest(p.blockPosition());
        if (near == null) return "No Hive near";
        if (feeding(level, near.id)) return "That Hive is already in a Convergence";
        List<HegemonSpawn.HiveAt> group = new ArrayList<>();
        for (HegemonSpawn.HiveAt h : candidates(level, cs)) {
            if (Math.hypot(h.x() - near.heart.getX(), h.z() - near.heart.getZ()) <= HegemonSpawn.REACH) group.add(h);
        }
        if (group.size() < HegemonSpawn.CONVERGE_HIVES) return "Only " + group.size() + " Hives within " + HegemonSpawn.REACH + " (needs " + HegemonSpawn.CONVERGE_HIVES + ")";
        group.sort(Comparator.comparingInt(HegemonSpawn.HiveAt::food).reversed());
        if (group.size() > HegemonSpawn.CONVERGE_MOST) group = new ArrayList<>(group.subList(0, HegemonSpawn.CONVERGE_MOST));
        long t = level.getGameTime();
        Convergence c = begin(level, group, now ? t - HegemonSpawn.ARC_TICKS : t);
        return "Convergence #" + c.id + " of " + group.size() + " Hives at " + c.x + ", " + c.z + " (strain " + c.strain + ")"
                + (now ? ", its Spire rising" : ", filaments for a day");
    }

    /** For the debug command: what's converging. */
    static String describe(MinecraftServer server) {
        StringBuilder sb = new StringBuilder();
        long now = server.overworld().getGameTime();
        for (Convergence c : of(server).all) {
            sb.append("\n  #").append(c.id).append(": ").append(c.hives.length).append(" Hives at ").append(c.x).append(", ").append(c.z)
                    .append(", strain ").append(c.strain).append(", ")
                    .append(switch (c.stage) {
                        case ARCING -> "arcing (" + Math.max(0, (HegemonSpawn.ARC_TICKS - (now - c.start)) / 20) + " s left)";
                        case RISING -> c.base == null ? "waiting to rise" : "rising";
                        case STANDING -> "standing";
                        case UNMADE -> "unmade, coming down";
                        default -> "unmade, fallen";
                    })
                    .append(c.crucible >= 0 ? ", Crucible #" + c.crucible : "");
        }
        return sb.isEmpty() ? "" : "Convergences:" + sb;
    }

    /** For the debug command: takes {@code p} to Convergence {@code id}'s Spire (or its middle, before it rises). */
    public static boolean visit(ServerPlayer p, int id) {
        for (Convergence c : of(p.server).all) {
            if (c.id != id) continue;
            ServerLevel level = p.server.getLevel(c.dim);
            if (level == null) return false;
            int x = c.x + c.plan().radius() + 8;
            level.getChunkAt(new BlockPos(x, 0, c.z)); // loaded, so its ground is known
            Vec3 at = new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, c.z), c.z + 0.5);
            if (p.level() == level) p.teleportTo(at.x, at.y, at.z);
            else com.jams.relicforge.dimension.DimensionTravel.send(p, c.dim, at, p.getYRot());
            return true;
        }
        return false;
    }
}
