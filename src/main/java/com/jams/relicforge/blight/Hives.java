package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightCocoonBlockEntity;
import com.jams.relicforge.core.blight.Amalgam;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.BlightPace;
import com.jams.relicforge.core.blight.HiveLord;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.stats.StatService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hives (step 4 of project files blight/blight-design.md), one list per level. A Hive is a Heart in a small grown
 * chamber and the territory round it. Its veins creep out over the territory; creatures that linger in it catch the
 * Blight; its blighted stay near it, weaken when they stray and fight hardest by the Heart; what they kill in it is
 * cocooned and comes back blighted, feeding the Hive, which grows, gets stronger and seeds new Hives. Break the Heart
 * and it collapses: its creatures die or burn out, its veins recede, and the Hives round it weaken.
 *
 * <p>Hives appear on their own once the world is ready (the first Mutant killed, or a player at level 20): rarely, far
 * from spawn and deep underground, near a player (Jams's answers 2A and 5).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Hives extends SavedData {
    private static final String NAME = RelicForge.MODID + "_blight_hives";

    /** Whether Hives grow and spread on their own (game rule {@code relicforgeBlightHives}, on). */
    public static final GameRules.Key<GameRules.BooleanValue> NATURAL = GameRules.register("relicforgeBlightHives",
            GameRules.Category.MOBS, GameRules.BooleanValue.create(true));
    /** Most Hives within 512 blocks of one another (game rule {@code relicforgeBlightMaxHives}). */
    public static final GameRules.Key<GameRules.IntegerValue> MAX = GameRules.register("relicforgeBlightMaxHives",
            GameRules.Category.MOBS, GameRules.IntegerValue.create(HiveGrowth.MAX_PER_REGION));
    /**
     * How hard the Blight pushes (game rule {@code relicforgeBlightPace}): 0 calm (the default since the tone-down,
     * blight/blight-tone-down-design.md), 1 standard (the old pace). See {@link BlightPace}.
     */
    public static final GameRules.Key<GameRules.IntegerValue> PACE = GameRules.register("relicforgeBlightPace",
            GameRules.Category.MOBS, GameRules.IntegerValue.create(BlightPace.CALM));

    /** The pace the Blight keeps on this server. */
    public static int pace(ServerLevel any) {
        return any.getServer().getGameRules().getInt(PACE);
    }

    /**
     * Whether Hives take over villages, mineshafts and lone trees (game rule {@code relicforgeBlightTakeovers}, on; rf304).
     * Off, places already being taken stop where they are.
     */
    public static final GameRules.Key<GameRules.BooleanValue> TAKEOVERS = GameRules.register("relicforgeBlightTakeovers",
            GameRules.Category.MOBS, GameRules.BooleanValue.create(true));

    /**
     * rf304: the dimensions Hives may take root in (dimension tag {@code relicforge:blight_hives}: the vanilla three and
     * the Backrooms levels), less any in {@code relicforge:blight_free}. Another mod's dimension gets none unless a
     * datapack adds it, so a modpack's dimensions aren't overgrown by surprise.
     */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.dimension.LevelStem> ROOTS = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.LEVEL_STEM, new ResourceLocation(RelicForge.MODID, "blight_hives"));
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.dimension.LevelStem> FREE = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.LEVEL_STEM, new ResourceLocation(RelicForge.MODID, "blight_free"));

    /** Whether a Hive may take root in this level's dimension (see {@link #ROOTS}). */
    public static boolean mayRoot(ServerLevel level) {
        ResourceLocation id = level.dimension().location();
        var stems = level.registryAccess().registry(net.minecraft.core.registries.Registries.LEVEL_STEM).orElse(null);
        var stem = stems == null ? null
                : stems.getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LEVEL_STEM, id)).orElse(null);
        if (stem != null && stem.is(FREE)) return false;
        boolean tagged = stems != null && stems.getTag(ROOTS).map(t -> t.size() > 0).orElse(false);
        if (tagged) return stem != null && stem.is(ROOTS);
        // The tag didn't load (an emptied datapack): the vanilla three and our own levels, as before.
        return id.getNamespace().equals("minecraft") || id.getNamespace().equals(RelicForge.MODID);
    }

    /** In persistent data: ticks a creature has lingered in a territory; a victim the Hive took (it drops nothing). */
    static final String EXPOSURE = "relicforge_blight_exposure", TAKEN = "relicforge_blight_taken";

    /** One Hive. */
    public static final class Hive {
        public final long id;
        public final BlockPos heart;
        public final Aspect aspect;
        int start;
        final long born;
        int food;
        /** Veins it has grown, oldest first (they recede newest first). */
        final Deque<BlockPos> veins = new ArrayDeque<>();
        final List<BlockPos> cocoons = new ArrayList<>();
        /** Shapes it raised in its territory before it had a plan (rf193; Hives grown since build their Works instead), and their blocks. */
        int raised;
        final Deque<BlockPos> raisedBlocks = new ArrayDeque<>();
        /** Its sleeping Tenders (rf211): where they are folded in walls, how many its Works were laid with, and the
         *  things its Porters have carried off (they drop at the Heart when it dies). */
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet sleepers = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        int sleeperTarget;
        boolean seersPlaced;
        long kitAt;
        final List<net.minecraft.world.item.ItemStack> hoard = new ArrayList<>();
        /** Players who died in its territory (rf217), newest first: their effigies stand in the Index's cases. */
        final Deque<CompoundTag> effigies = new ArrayDeque<>();
        /** What players built in its territory (rf219), oldest first: its Porters take it apart for the Index. */
        final it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet placed = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();
        /** Lines it took from signs and books, and sounds it heard (rf219), newest first: what its Works echo. */
        final Deque<String> read = new ArrayDeque<>();
        final Deque<String> heard = new ArrayDeque<>();
        /** Places it is taking over (rf221): villages, mineshafts, lone trees. */
        final List<Takeovers.Place> places = new ArrayList<>();
        /** Its Works so far (rf208), in the order it builds them. */
        final java.util.EnumMap<com.jams.relicforge.core.blight.works.HivePlan.Kind, HiveWorks.Work> works =
                new java.util.EnumMap<>(com.jams.relicforge.core.blight.works.HivePlan.Kind.class);
        /** The kinds of creature it has eaten, newest first ({@link Amalgam#EATEN_KEEP} kept): what its Amalgams wear. */
        final Deque<String> eaten = new ArrayDeque<>();
        /** Until when a rune seal holds its Heart (rf231): it neither spreads, grows veins, catches creatures nor takes places. */
        long sealedUntil;
        /** Its Hive Lord (null: none), when it may grow the next, and when its Lord was last seen (not saved). */
        java.util.UUID lord;
        long lordDue, lordSeen;
        /** When it last hushed for someone it noticed (rf217; not saved). */
        long hushAt = Long.MIN_VALUE / 2;
        /** Whether its Lord is by its Heart, warding it (not saved; looked at every few seconds). */
        boolean lordWards;
        /** Whether it cut a chamber round its Heart (rf482: its chitin goes back to rock when it dies). */
        boolean chambered;
        /** Mid-game spine (I1): grown in a cured world for someone without a Kernel of their own: it never spreads, paler. */
        public boolean lingering;
        /**
         * Tone-down (T7, T10, T13): when it was last wounded (its Heart struck, its Lord killed; 0 never), when it last
         * budded a child, and how long anyone has been near it (its age counts only while it is watched).
         */
        long stirred, budded, watched;
        /** Game time someone was last near it (audit P12: the stale cleanup counts from it; 0 unknown, saved before). */
        long seen;

        Hive(long id, BlockPos heart, Aspect aspect, int start, long born, int food) {
            this.id = id;
            this.heart = heart;
            this.aspect = aspect;
            this.start = start;
            this.born = born;
            this.food = food;
        }

        public int strain(long now) {
            return HiveGrowth.strain(start, watched < 0 ? now - born : watched, food);
        }

        /** Whether it has been wounded and left standing (tone-down T10: only such a Hive takes villages). */
        public boolean stirred() {
            return stirred > 0;
        }

        /** Its territory's radius: by what it has eaten, and further while its Mast stands (rf216). */
        public int radius() {
            return HiveGrowth.radius(food) + (HiveWorks.ready(this, com.jams.relicforge.core.blight.works.HivePlan.Kind.MAST)
                    ? com.jams.relicforge.core.blight.works.HivePlan.MAST_REACH : 0);
        }

        public int food() {
            return food;
        }

        public List<String> eaten() {
            return List.copyOf(eaten);
        }

        /** What it remembers having eaten (what its Amalgams wear): nothing while its Index is broken (rf216). */
        public List<String> remembered() {
            return HiveWorks.indexDown(this) ? List.of() : eaten();
        }

        void ate(String type) {
            if (Blight.inertType(type)) return;
            eaten.remove(type);
            eaten.addFirst(type);
            while (eaten.size() > Amalgam.EATEN_KEEP) eaten.removeLast();
        }

        public java.util.UUID lord() {
            return lord;
        }

        public List<HiveWorks.Work> works() {
            return List.copyOf(works.values());
        }

        public boolean sealed(long now) {
            return sealedUntil > now;
        }

        public boolean holds(double x, double y, double z) {
            return HiveGrowth.inside(x - heart.getX() - 0.5, y - heart.getY(), z - heart.getZ() - 0.5, radius());
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("Id", id);
            t.putLong("Heart", heart.asLong());
            t.putString("Aspect", aspect.id());
            t.putInt("Start", start);
            t.putLong("Born", born);
            t.putInt("Food", food);
            t.putLongArray("Veins", veins.stream().mapToLong(BlockPos::asLong).toArray());
            t.putLongArray("Cocoons", cocoons.stream().mapToLong(BlockPos::asLong).toArray());
            t.putInt("Raised", raised);
            t.putLongArray("RaisedBlocks", raisedBlocks.stream().mapToLong(BlockPos::asLong).toArray());
            ListTag ate = new ListTag();
            for (String e : eaten) ate.add(net.minecraft.nbt.StringTag.valueOf(e));
            t.put("Eaten", ate);
            if (lord != null) t.putUUID("Lord", lord);
            t.putLong("LordDue", lordDue);
            t.putLong("SealedUntil", sealedUntil);
            t.putBoolean("Chambered", chambered);
            if (lingering) t.putBoolean("Lingering", true);
            t.putLong("Stirred", stirred);
            t.putLong("Budded", budded);
            t.putLong("Watched", watched);
            t.putLong("Seen", seen);
            ListTag ws = new ListTag();
            for (HiveWorks.Work w : works.values()) ws.add(w.save());
            t.put("Works", ws);
            t.putLongArray("Sleepers", sleepers.toLongArray());
            t.putInt("SleeperTarget", sleeperTarget);
            t.putBoolean("SeersPlaced", seersPlaced);
            t.putLong("KitAt", kitAt);
            ListTag hd = new ListTag();
            for (net.minecraft.world.item.ItemStack st : hoard) hd.add(st.save(new CompoundTag()));
            t.put("Hoard", hd);
            ListTag ef = new ListTag();
            ef.addAll(effigies);
            t.put("Effigies", ef);
            t.putLongArray("Placed", placed.toLongArray());
            ListTag rd = new ListTag();
            for (String l : read) rd.add(net.minecraft.nbt.StringTag.valueOf(l));
            t.put("Read", rd);
            ListTag hr = new ListTag();
            for (String l : heard) hr.add(net.minecraft.nbt.StringTag.valueOf(l));
            t.put("Heard", hr);
            ListTag pl = new ListTag();
            for (Takeovers.Place p : places) pl.add(p.save());
            t.put("Places", pl);
            return t;
        }

        static Hive load(CompoundTag t) {
            Hive h = new Hive(t.getLong("Id"), BlockPos.of(t.getLong("Heart")), Aspect.byId(t.getString("Aspect")), t.getInt("Start"),
                    t.getLong("Born"), t.getInt("Food"));
            for (long p : t.getLongArray("Veins")) h.veins.add(BlockPos.of(p));
            for (long p : t.getLongArray("Cocoons")) h.cocoons.add(BlockPos.of(p));
            h.raised = t.getInt("Raised");
            for (long p : t.getLongArray("RaisedBlocks")) h.raisedBlocks.add(BlockPos.of(p));
            for (Tag e : t.getList("Eaten", Tag.TAG_STRING)) if (!Blight.inertType(e.getAsString())) h.eaten.addLast(e.getAsString());
            if (t.hasUUID("Lord")) h.lord = t.getUUID("Lord");
            h.lordDue = t.getLong("LordDue");
            h.sealedUntil = t.getLong("SealedUntil");
            // Saved before rf482: no flag; only cave Hives' chitin matches a chamber, and that's checked block by block.
            h.chambered = !t.contains("Chambered") || t.getBoolean("Chambered");
            h.lingering = t.getBoolean("Lingering");
            h.stirred = t.getLong("Stirred");
            h.budded = t.getLong("Budded");
            // Saved before the tone-down: its whole age counted, so it keeps the strain it had (T14: calm, not stirred).
            h.watched = t.contains("Watched") ? t.getLong("Watched") : -1;
            h.seen = t.getLong("Seen");
            for (Tag w : t.getList("Works", Tag.TAG_COMPOUND)) {
                HiveWorks.Work work = HiveWorks.Work.load((CompoundTag) w);
                if (work != null) h.works.put(work.kind(), work);
            }
            for (long p : t.getLongArray("Sleepers")) h.sleepers.add(p);
            h.sleeperTarget = t.getInt("SleeperTarget");
            h.seersPlaced = t.getBoolean("SeersPlaced");
            h.kitAt = t.getLong("KitAt");
            for (Tag st : t.getList("Hoard", Tag.TAG_COMPOUND)) h.hoard.add(net.minecraft.world.item.ItemStack.of((CompoundTag) st));
            for (Tag e : t.getList("Effigies", Tag.TAG_COMPOUND)) h.effigies.addLast((CompoundTag) e);
            for (long p : t.getLongArray("Placed")) h.placed.add(p);
            for (Tag e : t.getList("Read", Tag.TAG_STRING)) h.read.addLast(e.getAsString());
            for (Tag e : t.getList("Heard", Tag.TAG_STRING)) h.heard.addLast(e.getAsString());
            for (Tag e : t.getList("Places", Tag.TAG_COMPOUND)) {
                Takeovers.Place p = Takeovers.Place.load((CompoundTag) e);
                if (p != null) h.places.add(p);
            }
            return h;
        }
    }

    private final List<Hive> hives = new ArrayList<>();
    /** Veins of dead Hives, still receding (newest first). */
    private final Deque<BlockPos> receding = new ArrayDeque<>();
    /** Chitin and comb of dead Hives' chambers, going back to the rock they were cut from once the rest is down (rf482). */
    private final Deque<BlockPos> refilling = new ArrayDeque<>();
    /** Blocks of trees dead Hives took, going back to what they were (rf501): where, and the block as saved. */
    record Restore(BlockPos pos, CompoundTag state) {}
    private final Deque<Restore> restoring = new ArrayDeque<>();
    /** The ground dead Hives dug, healing over (rf539), lowest first. */
    record Regrade(BlockPos pos, BlockState state) {}
    private final Deque<Regrade> regrading = new ArrayDeque<>();
    /** Blocks of places dead Hives took with no record of what they were, going back to plain blocks (rf544). */
    private final Deque<BlockPos> reverting = new ArrayDeque<>();
    /** Whether the world is ready for the Blight (kept on the overworld's list). */
    private boolean unlocked;
    /** Heart Seeds planted (tone-down T3): where, the strain their Hive starts at, and when it roots. */
    record Sowing(BlockPos pos, int strain, long due) {}
    private final List<Sowing> sown = new ArrayList<>();

    public static Hives of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Hives::load, Hives::new, NAME);
    }

    public List<Hive> all() {
        return List.copyOf(hives);
    }

    public Hive byId(long id) {
        for (Hive h : hives) if (h.id == id) return h;
        return null;
    }

    /** The Hive whose territory holds ({@code x}, {@code y}, {@code z}), the nearest Heart if several do. */
    public Hive at(double x, double y, double z) {
        Hive best = null;
        double bd = Double.MAX_VALUE;
        for (Hive h : hives) {
            if (!h.holds(x, y, z)) continue;
            double d = h.heart.distToCenterSqr(x, y, z);
            if (d < bd) {
                bd = d;
                best = h;
            }
        }
        return best;
    }

    public Hive nearest(BlockPos pos) {
        Hive best = null;
        double bd = Double.MAX_VALUE;
        for (Hive h : hives) {
            double d = h.heart.distSqr(pos);
            if (d < bd) {
                bd = d;
                best = h;
            }
        }
        return best;
    }

    public static boolean unlocked(ServerLevel any) {
        // Secrets step 4: the Blight is the Hive culture in Containment; it takes hold only once players let it out.
        return of(any.getServer().overworld()).unlocked && com.jams.relicforge.secret.Containment.blightOut(any.getServer());
    }

    /** The world's own unlock flag, whatever Containment says ({@code raw}: for Containment's live-world check). */
    public static boolean unlocked(ServerLevel any, boolean raw) {
        return raw ? of(any.getServer().overworld()).unlocked : unlocked(any);
    }

    /**
     * A season turn (season soft wipe, Q7 B): every Hive in every dimension comes down quietly (their Holds and roots
     * with them, nothing dropped, nothing said) and the Blight waits for a Mutant to fall again, as in a new world.
     * Returns how many came down.
     */
    public static int seasonFreshStart(net.minecraft.server.MinecraftServer server) {
        Convergences.seasonEnd(server);
        int n = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (Hive h : List.copyOf(of(level).all())) {
                collapse(level, h, null, true);
                n++;
            }
        }
        Hives o = of(server.overworld());
        o.unlocked = false;
        o.setDirty();
        return n;
    }

    static void unlock(ServerLevel any) {
        Hives o = of(any.getServer().overworld());
        if (!o.unlocked) {
            o.unlocked = true;
            o.setDirty();
        }
    }

    // --- growing a Hive -----------------------------------------------------------------------------------

    /** Grows a Hive with its Heart at {@code pos}: the chamber, the Heart, the record. */
    public static Hive create(ServerLevel level, BlockPos pos, int start) {
        Aspect aspect = Aspect.of(level.dimension().location().toString(), pos.getY(), !level.getFluidState(pos).isEmpty());
        RandomSource rng = level.getRandom();
        Hive h = new Hive(rng.nextLong(), pos.immutable(), aspect, Math.max(0, start), level.getGameTime(), 0);
        // Under the sky the Apex's plinth grows round the Heart (rf208); in a cave it gets its hall first; in a Backrooms
        // level it takes a room as it is (rf234).
        if (Outposts.is(level)) Outposts.found(level, h);
        else if (level.canSeeSky(pos.above())) {
            level.setBlock(pos, ModBlocks.BLIGHT_HEART.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect.ordinal()), 3);
        } else {
            chamber(level, h);
            h.chambered = true;
        }
        Hives hs = of(level);
        hs.hives.add(h);
        hs.setDirty();
        level.playSound(null, pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2, 0.5f);
        return h;
    }

    /**
     * rf406: where a Kernel Reactor breaches, the Blight takes root: a Hive grows somewhere 16 to {@code radius} blocks
     * from {@code pos}, where a Hive could (natural Hives on, a dimension it may root in, ground clear of building).
     * Null when nowhere would take it.
     */
    public static Hive rootNear(ServerLevel level, BlockPos pos, int radius) {
        if (!level.getGameRules().getBoolean(NATURAL)) return null;
        Hives hs = of(level);
        RandomSource rng = level.getRandom();
        for (int i = 0; i < 24; i++) {
            double a = rng.nextDouble() * Math.PI * 2, r = 16 + rng.nextDouble() * Math.max(0, radius - 16);
            BlockPos at = site(level, hs, pos.getX() + (int) Math.round(Math.cos(a) * r), pos.getZ() + (int) Math.round(Math.sin(a) * r), pos.getY());
            if (at != null && breachClear(level, at)) return create(level, at, 0);
        }
        return null;
    }

    /**
     * Audit P2: a breach's Hive keeps off anyone's builds (no player block within {@link #BREACH_CLEAR}) and off ground a
     * claim refuses the Blight, so a breach is never a weapon against a neighbour's base.
     */
    private static boolean breachClear(ServerLevel level, BlockPos at) {
        int c = BREACH_CLEAR;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).anyIn(at.getX() - c, at.getZ() - c, at.getX() + c, at.getZ() + c)) return false;
        return Takeovers.allowed(level, at, level.getBlockState(at)) && Takeovers.allowed(level, at.below(), level.getBlockState(at.below()));
    }

    /** How far a breach's Hive keeps from player blocks, in blocks. */
    static final int BREACH_CLEAR = 10;

    /**
     * The chamber: natural rock cut into a hex hall round the Heart (rf193, after the protomolecule): a faceted roof,
     * lit comb up its six corners, a lit hex ring in its chitin floor. Nothing built is touched.
     */
    private static final com.jams.relicforge.core.blight.HoldPlan.Chamber CHAMBER =
            new com.jams.relicforge.core.blight.HoldPlan.Chamber(com.jams.relicforge.core.blight.HoldPlan.Room.ENTRY, 0, 0, 0, 4, 5);

    private static com.jams.relicforge.core.blight.HoldPlan.Cell chamberCell(BlockPos heart, BlockPos p) {
        return com.jams.relicforge.core.blight.HoldPlan.cell(CHAMBER, p.getX() - heart.getX(), p.getY() - heart.getY(), p.getZ() - heart.getZ());
    }

    private static Iterable<BlockPos> chamberBox(BlockPos heart) {
        return BlockPos.betweenClosed(heart.offset(-7, -3, -7), heart.offset(7, 8, 7));
    }

    private static void chamber(ServerLevel level, Hive h) {
        int a = h.aspect.ordinal();
        BlockPos c = h.heart;
        BlockState comb = ModBlocks.BLIGHT_COMB.get().defaultBlockState().setValue(BlightBlocks.ASPECT, a);
        BlockState chitin = ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
        for (BlockPos p : chamberBox(c)) {
            var cell = chamberCell(c, p);
            if (cell == com.jams.relicforge.core.blight.HoldPlan.Cell.NONE) continue;
            BlockState s = level.getBlockState(p);
            boolean natural = s.isAir() || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER)
                    || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(net.minecraft.world.level.block.Blocks.GRAVEL)
                    || s.is(BlockTags.TERRACOTTA) || s.is(net.minecraft.world.level.block.Blocks.END_STONE);
            if (!natural || !level.getFluidState(p).isEmpty() || level.getBlockEntity(p) != null) continue;
            switch (cell) {
                case AIR -> {
                    if (!s.isAir()) level.setBlock(p, net.minecraft.world.level.block.Blocks.CAVE_AIR.defaultBlockState(), 2);
                }
                case COMB -> level.setBlock(p, comb, 2);
                default -> {
                    // Never walls up the open air.
                    if (!s.isAir() || !level.canSeeSky(p)) level.setBlock(p, chitin, 2);
                }
            }
        }
        level.setBlock(c, ModBlocks.BLIGHT_HEART.get().defaultBlockState().setValue(BlightBlocks.ASPECT, a), 3);
    }

    // --- the Heart -------------------------------------------------------------------------------------------

    /**
     * Who is breaking which Heart (rf304: keyed by dimension and position, holding the player's id and when they
     * started, so nobody's player object outlives their logout and an abandoned swing is forgotten).
     */
    private static final Map<String, Breaker> BREAKERS = new HashMap<>();

    private record Breaker(java.util.UUID player, long since) {}

    /** A swing at a Heart older than this (ticks) no longer counts for its reward. */
    private static final long BREAKER_FOR = 1200;

    private static String breakerKey(ServerLevel level, BlockPos pos) {
        return level.dimension().location() + "@" + pos.asLong();
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        java.util.UUID id = event.getEntity().getUUID();
        BREAKERS.values().removeIf(b -> b.player().equals(id));
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        BREAKERS.clear();
    }

    /** A player hits the Heart: the territory turns on them. */
    public static void heartStruck(ServerLevel level, BlockPos pos, Player player) {
        Hive h = heartAt(level, pos);
        if (h == null || player.isCreative() || player.isSpectator()) return;
        stir(level, h);
        double r = h.radius();
        Mob source = level.getNearestEntity(Mob.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat()
                        .ignoreLineOfSight().ignoreInvisibilityTesting().selector(e -> HiveMind.inHive(e, h.id)),
                null, pos.getX(), pos.getY(), pos.getZ(), new AABB(pos).inflate(r, HiveGrowth.HEIGHT, r));
        if (source != null) HiveMind.alert(source, Blight.get(source), player);
        Tenders.notice(level, h, player);
        if (level.getBlockState(pos).getOptionalValue(com.jams.relicforge.blight.block.BlightHeartBlock.WARDED).orElse(false)) {
            int pylons = Defences.pylonsUp(h);
            player.displayClientMessage(h.lordWards || pylons == 0 ? Component.translatable("blight.relicforge.heart_warded")
                    : Component.translatable("blight.relicforge.heart_ward_pylons", pylons), true);
        }
    }

    /** It was wounded (tone-down T7, T10): left standing, it may bud away and take villages. */
    static void stir(ServerLevel level, Hive h) {
        if (!h.stirred() && BlightPace.calm(pace(level))) Takeovers.stirred(h, level.getGameTime()); // calm: a village it held back gets its warning afresh
        h.stirred = Math.max(1, level.getGameTime());
        of(level).setDirty();
    }

    // --- the Hive Lord ----------------------------------------------------------------------------------------

    /** Its Lord died: the Heart's ward falls, and the Hive grows another in time. */
    static void lordDied(ServerLevel level, long hive, java.util.UUID who) {
        Hives hs = of(level);
        Hive h = hs.byId(hive);
        if (h == null || !who.equals(h.lord)) return;
        stir(level, h);
        h.lord = null;
        h.lordDue = level.getGameTime() + HiveLord.REGROW;
        hs.setDirty();
        h.lordWards = false;
        refreshWard(level, h);
    }

    /** Every cocoon of a Hive hatches now (its Lord calls them). */
    static void hatchAll(ServerLevel level, long hive) {
        Hive h = of(level).byId(hive);
        if (h == null) return;
        for (BlockPos p : List.copyOf(h.cocoons)) {
            if (level.isLoaded(p) && level.getBlockEntity(p) instanceof BlightCocoonBlockEntity be) be.hatchNow();
        }
    }

    /** The Heart is warded while its Lord is by it, or while any of its Ward's pylons stands (rf214). */
    static void refreshWard(ServerLevel level, Hive h) {
        ward(level, h, h.lordWards || Defences.pylonsUp(h) > 0);
    }

    private static void ward(ServerLevel level, Hive h, boolean on) {
        BlockState st = level.getBlockState(h.heart);
        if (st.is(ModBlocks.BLIGHT_HEART.get()) && st.getValue(com.jams.relicforge.blight.block.BlightHeartBlock.WARDED) != on) {
            level.setBlock(h.heart, st.setValue(com.jams.relicforge.blight.block.BlightHeartBlock.WARDED, on), 3);
        }
    }

    /** Crowns {@code mob} Lord of {@code h} now (debug), in place of any Lord it had. */
    public static void crownNow(ServerLevel level, Hive h, Mob mob) {
        Hives hs = of(level);
        BlightForms.crown(level, mob, h, h.strain(level.getGameTime()) + HiveLord.BONUS);
        h.lord = mob.getUUID();
        h.lordSeen = level.getGameTime();
        hs.setDirty();
    }

    /**
     * A Lord just crowned is taken into its Heart's chamber (Jams, 2026-10-10): to the nearest open spot by the Heart
     * it fits in, with the Hive's light where it left and where it arrives.
     */
    static void toChamber(ServerLevel level, Hive h, Mob mob) {
        if (mob.blockPosition().closerThan(h.heart, 4)) return;
        BlockPos spot = null;
        double bd = Double.MAX_VALUE;
        int w = Math.max(0, (int) Math.ceil(mob.getBbWidth() / 2 - 0.5)), ht = Math.max(1, (int) Math.ceil(mob.getBbHeight()));
        for (BlockPos q : BlockPos.betweenClosed(h.heart.offset(-5, -3, -5), h.heart.offset(5, 4, 5))) {
            double d = q.distSqr(h.heart);
            if (d >= bd || d < 2) continue;
            if (!level.getBlockState(q.below()).isFaceSturdy(level, q.below(), net.minecraft.core.Direction.UP)) continue;
            boolean free = true;
            for (BlockPos c : BlockPos.betweenClosed(q.offset(-w, 0, -w), q.offset(w, ht - 1, w)))
                if (!level.getBlockState(c).getCollisionShape(level, c).isEmpty()) {
                    free = false;
                    break;
                }
            if (free) {
                bd = d;
                spot = q.immutable();
            }
        }
        if (spot == null) spot = h.heart.above();
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 1, mob.getZ(), 40, 0.4, 0.8, 0.4, 0.05);
        mob.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        mob.getNavigation().stop();
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 1, mob.getZ(), 40, 0.4, 0.8, 0.4, 0.05);
        level.playSound(null, spot, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    /** Keeps a Hive's Lord: finds it, wards the Heart while it lives, and crowns a new one when it's due. */
    private static void lordTick(ServerLevel level, Hives hs, Hive h, int strain, long now) {
        Mob lord = h.lord == null ? null : level.getEntity(h.lord) instanceof Mob m && m.isAlive() ? m : null;
        if (lord != null && Blight.inert(lord)) {
            // A dummy or stand crowned before the Blight knew better: it is no Lord.
            Blight.clear(lord);
            lord = null;
            h.lord = null;
            h.lordDue = now;
            hs.setDirty();
        }
        if (lord != null) {
            h.lordSeen = now;
            int want = strain + HiveLord.BONUS;
            Blight.State s = Blight.get(lord);
            if (s != null && want - s.strain() >= 5) Blight.restrain(lord, want);
            h.lordWards = BlightForms.near(lord, h.heart);
            refreshWard(level, h);
            return;
        }
        h.lordWards = false;
        refreshWard(level, h);
        if (h.lord != null) {
            // Not found: in an unloaded chunk for a while is fine; gone for long, it is lost.
            if (h.lordSeen == 0) h.lordSeen = now;
            if (now - h.lordSeen < 2400) return;
            h.lord = null;
            h.lordDue = now + HiveLord.REGROW / 4;
            hs.setDirty();
        }
        if (strain < HiveLord.FROM || now < h.lordDue) return;
        // The strongest of the Hive near its Heart is crowned; failing that, one of what it has eaten grows at the Heart.
        double r = h.radius();
        Mob best = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(h.heart).inflate(r, HiveGrowth.HEIGHT, r), m -> {
            Blight.State s = Blight.get(m);
            return s != null && s.hive() == h.id && s.stage() >= Strain.BLIGHTED && !(m instanceof com.jams.relicforge.entity.Facsimile)
                    && !m.getPersistentData().getBoolean(BlightBehaviour.BUD) && !Blight.inert(m);
        })) {
            if (best == null || m.getMaxHealth() > best.getMaxHealth()) best = m;
        }
        if (best == null && !h.eaten.isEmpty()) {
            Entity e = EntityType.byString(h.eaten.peekFirst()).map(t -> t.create(level)).orElse(null);
            if (e instanceof Mob m && Blight.canTake(m)) {
                BlockPos at = h.heart.above();
                m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
                if (level.addFreshEntity(m)) best = m;
            }
        }
        if (best == null) return;
        toChamber(level, h, best);
        BlightForms.crown(level, best, h, strain + HiveLord.BONUS);
        h.lord = best.getUUID();
        h.lordSeen = now;
        hs.setDirty();
    }

    /** Who is breaking the Heart at {@code pos}, for the reward when it goes. */
    public static void breaking(ServerLevel level, BlockPos pos, Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        long now = level.getGameTime();
        BREAKERS.values().removeIf(b -> now - b.since() > BREAKER_FOR || now < b.since());
        BREAKERS.put(breakerKey(level, pos), new Breaker(sp.getUUID(), now));
    }

    /** The Heart at {@code pos} is gone (broken, blown up, replaced): the Hive collapses. */
    public static void heartGone(ServerLevel level, BlockPos pos) {
        Hive h = heartAt(level, pos);
        Breaker b = BREAKERS.remove(breakerKey(level, pos));
        ServerPlayer by = b == null || level.getGameTime() - b.since() > BREAKER_FOR ? null
                : level.getServer().getPlayerList().getPlayer(b.player());
        if (h != null) collapse(level, h, by);
    }

    private static Hive heartAt(ServerLevel level, BlockPos pos) {
        for (Hive h : of(level).hives) if (h.heart.equals(pos)) return h;
        return null;
    }

    /** The Hive dies. */
    public static void collapse(ServerLevel level, Hive h, ServerPlayer by) {
        collapse(level, h, by, false);
    }

    /** As {@link #collapse(ServerLevel, Hive, ServerPlayer)}; {@code silent} (an admin's stale cleanup): nothing drops and nothing is said. */
    public static void collapse(ServerLevel level, Hive h, ServerPlayer by, boolean silent) {
        Hives hs = of(level);
        if (!hs.hives.remove(h)) return;
        // Secrets step 8: a Hive brought down is a place the building remembers.
        if (!silent && by != null) com.jams.relicforge.secret.Haunting.remember(level, h.heart, com.jams.relicforge.core.secret.Reactions.Kind.HIVE);
        Holds.Hold hold = Holds.collapse(level, h.id);
        long now = level.getGameTime();
        int strain = h.strain(now);
        // Its creatures: the newly turned die with it, the deeper ones burn out back into what they were.
        double r = h.radius() * 1.5 + HiveGrowth.STRAY;
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(h.heart).inflate(r, HiveGrowth.HEIGHT + 16, r),
                m -> { Blight.State s = Blight.get(m); return s != null && s.hive() == h.id; })) {
            Blight.State s = Blight.get(m);
            if (s.stage() == Strain.INFECTED) Blight.clear(m);
            else if (s.strain() < Strain.DEEP_FROM) m.kill();
            else {
                Blight.clear(m);
                m.setSecondsOnFire(5);
                m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1));
            }
        }
        for (BlockPos p : h.cocoons) if (level.getBlockState(p).is(ModBlocks.BLIGHT_COCOON.get())) level.removeBlock(p, false);
        // Newest veins first.
        for (BlockPos p : h.veins) hs.receding.addFirst(p);
        for (BlockPos p : h.raisedBlocks) hs.receding.addFirst(p);
        Defences.collapse(level, h);
        // rf482: everything it grew of chitin comes down too (footings, fills, its chamber), but never a block a player
        // set or one another Hive still stands on.
        it.unimi.dsi.fastutil.longs.LongOpenHashSet others = HiveWorks.othersCells(level, hs, h);
        if (h.chambered && !Outposts.is(level)) {
            for (Hive o : hs.hives) if (o.chambered && o.heart.closerThan(h.heart, 32)) for (BlockPos p : chamberBox(o.heart)) others.add(p.asLong());
            for (BlockPos p : chamberBox(h.heart)) {
                var cell = chamberCell(h.heart, p);
                if (cell == com.jams.relicforge.core.blight.HoldPlan.Cell.NONE || cell == com.jams.relicforge.core.blight.HoldPlan.Cell.AIR
                        || p.equals(h.heart) || others.contains(p.asLong())) continue;
                hs.refilling.add(p.immutable());
            }
        }
        HiveWorks.collapse(level, hs, h, others);
        if (hold != null) Holds.ruin(level, hold, others); // rf550: and its Hold's first floor with it
        Takeovers.collapse(level, hs, h, others); // rf501: the trees it took grow back
        Tenders.collapse(level, hs, h);
        Outposts.forget(h.id);
        Roots.collapsed(level, h, by); // Nether expansion step 3: a root cut, or a Hive's own root ties let go
        // The Hives round it weaken: the front gets weaker where you fight it.
        for (Hive o : hs.hives) {
            if (o.heart.distSqr(h.heart) <= (double) HiveGrowth.REGION * HiveGrowth.REGION) o.start = Math.max(0, o.start - 5);
        }
        hs.setDirty();
        level.playSound(null, h.heart, SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 3, 0.6f);
        if (by != null) {
            // Audit 2026-10-25 (P1): the Heart pays whoever broke it and their Crew there, each in full.
            com.jams.relicforge.stats.KillPay.each(com.jams.relicforge.blight.spine.Spine.present(by, net.minecraft.world.phys.Vec3.atCenterOf(h.heart)),
                    com.jams.relicforge.core.blight.BlightLoot.heartXp(strain));
            com.jams.relicforge.advancement.CodeAdvancements.award(by, "ledger/hive_cleared");
            com.jams.relicforge.blight.spine.Reprisal.hiveCleared(by, level, h.heart); // mid-game spine: the Hive Mind takes note
            ExperienceOrb.award(level, net.minecraft.world.phys.Vec3.atCenterOf(h.heart), 50 + strain);
        }
        if (silent) return;
        BlightRewards.heart(level, net.minecraft.world.phys.Vec3.atCenterOf(h.heart), strain);
        Component msg = Component.translatable("blight.relicforge.hive_dies");
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(h.heart, h.radius() + 32)) p.displayClientMessage(msg, true);
    }

    // --- victims ----------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) return;
        if (victim instanceof MutantFacsimile) unlock(level);
        if (victim instanceof ServerPlayer pl && !pl.isSpectator()) {
            // A player who dies in a territory joins its specimens (rf217): an effigy in their armour, in its Index.
            Hive in = of(level).at(pl.getX(), pl.getY(), pl.getZ());
            if (in != null) {
                effigy(level, in, pl);
                // And it takes them apart over its Siphon, as it would anything else (rf219).
                HiveWorks.render(level, in, "player", in.effigies.peekFirst());
            }
            return;
        }
        if (!(victim instanceof Mob mob) || Blight.get(mob) != null || !Blight.canTake(mob) || mob.getPersistentData().getBoolean(BlightBehaviour.BUD)) return;
        Entity killer = event.getSource().getEntity();
        Blight.State ks = killer instanceof Mob k ? Blight.get(k) : null;
        if (ks == null || ks.stage() < Strain.BLIGHTED) {
            // Not the Hive's kill: if it fell in a territory, the Hive's salvage crews come for it (rf211).
            Hive in = of(level).at(mob.getX(), mob.getY(), mob.getZ());
            if (in != null) Tenders.salvage(level, in, mob);
            return;
        }
        Hives hs = of(level);
        Hive h = hs.byId(ks.hive());
        if (h == null || !h.holds(mob.getX(), mob.getY(), mob.getZ())) return;
        BlockPos at = cocoonSpot(level, mob.blockPosition());
        if (at == null) return;
        mob.getPersistentData().putBoolean(TAKEN, true);
        level.setBlock(at, ModBlocks.BLIGHT_COCOON.get().defaultBlockState().setValue(BlightBlocks.ASPECT, h.aspect.ordinal()), 3);
        if (level.getBlockEntity(at) instanceof BlightCocoonBlockEntity be) {
            ResourceLocation type = EntityType.getKey(mob.getType());
            be.setup(type.toString(), h.id, level.getGameTime() + HiveGrowth.HATCH);
            LedgerQuests.taken(level, at, be, mob, h); // someone's villager, horse or pet: a Rescue
        }
        h.cocoons.add(at.immutable());
        h.ate(EntityType.getKey(mob.getType()).toString());
        h.food += HiveGrowth.food(mob.getMaxHealth());
        hs.setDirty();
        level.playSound(null, at, SoundEvents.WOOL_PLACE, SoundSource.HOSTILE, 1, 0.5f);
    }

    /** The names of the players whose effigies stand in any Hive's Index (the Annex's Reclaimed relics name them). */
    public static java.util.List<String> fallen(net.minecraft.server.MinecraftServer server) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (ServerLevel level : server.getAllLevels())
            for (Hive h : of(level).all()) for (CompoundTag e : h.effigies) if (!e.getString("Name").isEmpty()) out.add(e.getString("Name"));
        return java.util.List.copyOf(out);
    }

    /** How many effigies a Hive keeps (rf217). */
    static final int EFFIGIES = 3;

    private static void effigy(ServerLevel level, Hive h, ServerPlayer pl) {
        CompoundTag e = new CompoundTag();
        e.putString("Name", pl.getGameProfile().getName());
        e.putUUID("Id", pl.getUUID());
        ListTag armour = new ListTag();
        for (net.minecraft.world.item.ItemStack s : pl.getInventory().armor) {
            net.minecraft.world.item.ItemStack c = s.copy();
            c.setCount(1);
            armour.add(c.save(new CompoundTag()));
        }
        e.put("Armour", armour);
        // What they held, for the copy to fight with (rf221).
        e.put("Hand", pl.getMainHandItem().copyWithCount(1).save(new CompoundTag()));
        e.put("OffHand", pl.getOffhandItem().copyWithCount(1).save(new CompoundTag()));
        // Its ways: where it saw them walk, mine and stand (rf219), for the copy its Foundry prints later.
        var ways = Echoes.pattern(h, pl.getUUID());
        e.putLongArray("Route", ways.points());
        e.putByteArray("Flags", ways.flags());
        h.effigies.removeIf(o -> o.hasUUID("Id") && o.getUUID("Id").equals(pl.getUUID()));
        h.effigies.addFirst(e);
        while (h.effigies.size() > EFFIGIES) h.effigies.removeLast();
        of(level).setDirty();
    }

    private static BlockPos cocoonSpot(ServerLevel level, BlockPos feet) {
        for (int dy = 0; dy <= 2; dy++) {
            for (BlockPos p : new BlockPos[]{feet.above(dy), feet.above(dy).north(), feet.above(dy).south(), feet.above(dy).east(), feet.above(dy).west()}) {
                BlockState s = level.getBlockState(p);
                if ((s.isAir() || s.is(ModBlocks.BLIGHT_VEIN.get())) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) return p;
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(TAKEN)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExperience(LivingExperienceDropEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(TAKEN)) event.setDroppedExperience(0);
    }

    /** A cocoon's time is up: its victim comes back out, blighted, if its Hive still lives. */
    public static void hatch(ServerLevel level, BlockPos pos, String type, long hiveId) {
        Hives hs = of(level);
        Hive h = hs.byId(hiveId);
        level.removeBlock(pos, false);
        if (h == null) return;
        h.cocoons.remove(pos);
        hs.setDirty();
        Entity e = EntityType.byString(type).map(t -> t.create(level)).orElse(null);
        if (!(e instanceof Mob mob) || Blight.inert(mob)) return;
        if (BlightCrowd.crowded(level, pos)) return; // rf546: the Hive has enough out; it keeps this one
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        if (!level.addFreshEntity(mob)) return;
        Blight.blight(mob, h.strain(level.getGameTime()), h.aspect, h.id);
        level.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1, 0.6f);
    }

    // --- every few seconds ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        Hives hs = of(level);
        long now = level.getGameTime();
        if (level.dimension() == Level.OVERWORLD && now % 20 == 0) BlightLoad.watch(level.getServer());
        hs.undo(level);
        // Final review 1: while the Hive culture is under glass, the Blight already in the world sleeps where it stands (a
        // live server contained after its Hives woke): no Works, spawns, spread or defences, and its age doesn't count.
        // A Heart broken meanwhile still brings its Hive down. It wakes as it was when the cell is let out.
        boolean asleep = com.jams.relicforge.secret.Containment.contained(level.getServer());
        // Each Hive on its own tick of the cycle (by its id), so they don't all land on one tick (rf212); one far from
        // every player waits (its strain still grows with time) (rf212).
        for (Hive h : List.copyOf(hs.hives)) {
            long slot = now + Math.floorMod(h.id, 40);
            boolean works = slot % 10 == 5, beat = slot % 40 == 0;
            if (!works && !beat) continue;
            if (!level.isLoaded(h.heart)) continue;
            if (!level.getBlockState(h.heart).is(ModBlocks.BLIGHT_HEART.get())) {
                if (beat) collapse(level, h, null);
                continue;
            }
            if (asleep || !BlightLoad.watched(level, h.heart)) continue;
            // Their Works go up a few blocks at a time.
            if (works) {
                if (Outposts.is(level)) Outposts.grow(level, hs, h, now); // an outpost lines its room (rf234)
                else {
                    HiveWorks.build(level, hs, h, now);
                    if (!h.sealed(now)) Takeovers.step(level, h, now);
                }
            }
            if (beat) tick(level, hs, h, now);
        }
        if (asleep) return;
        // Their defences (rf214), every tick while someone is near.
        for (Hive h : List.copyOf(hs.hives)) {
            if (level.isLoaded(h.heart) && BlightLoad.watched(level, h.heart)) {
                Defences.tick(level, h, now);
                Flows.tick(level, h, now);
                Echoes.tick(level, h, now);
            }
        }
        if (now % HiveGrowth.SEED_EVERY == 0) seed(level, hs);
        if (now % 100 == 0 && !hs.sown.isEmpty()) sprout(level, hs, now);
    }

    // --- Heart Seeds (tone-down T3) -----------------------------------------------------------------------------

    /**
     * Whether a Heart Seed may be planted at {@code pos}: where a Hive may root at all (not the pocket or the Annex, a
     * dimension open to it, not under a Ward's Seal), clear of homes, spawn and other Hives, on firm dry ground.
     */
    public static boolean maySow(ServerLevel level, BlockPos pos) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || !mayRoot(level)) return false;
        if (com.jams.relicforge.secret.Containment.contained(level.getServer())) return false; // under glass: nothing takes
        if (level.dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET)
                || level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return false;
        if (com.jams.relicforge.rune.Wards.sealedQuietly(level, pos) || homeNear(level, pos.getX(), pos.getZ())) return false;
        if (level.dimension() == Level.OVERWORLD
                && level.getSharedSpawnPos().distSqr(new BlockPos(pos.getX(), level.getSharedSpawnPos().getY(), pos.getZ())) < (double) HiveGrowth.SPAWN_CLEAR * HiveGrowth.SPAWN_CLEAR) return false;
        Hives hs = of(level);
        for (Hive o : hs.hives) if (o.heart.distSqr(pos) < (double) HiveGrowth.APART * HiveGrowth.APART) return false;
        for (Sowing w : hs.sown) if (w.pos().distSqr(pos) < (double) HiveGrowth.APART * HiveGrowth.APART) return false;
        if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()) return false;
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP) && !built(level, pos);
    }

    /** A Heart Seed is planted at {@code pos}: after a night its Hive roots there, at {@code strain}. */
    public static void sow(ServerLevel level, BlockPos pos, int strain) {
        Hives hs = of(level);
        hs.sown.add(new Sowing(pos.immutable(), Math.max(0, strain), level.getGameTime() + BlightPace.SEED_ROOTS));
        hs.setDirty();
    }

    /** Seeds whose night is over root, if their seed is still there; a seed taken up is forgotten. */
    private static void sprout(ServerLevel level, Hives hs, long now) {
        for (Sowing w : List.copyOf(hs.sown)) {
            if (!level.isLoaded(w.pos())) continue;
            if (!level.getBlockState(w.pos()).is(ModBlocks.BLIGHT_HEART_SEED.get())) {
                hs.sown.remove(w);
                hs.setDirty();
                continue;
            }
            if (now < w.due()) continue;
            hs.sown.remove(w);
            hs.setDirty();
            level.removeBlock(w.pos(), false);
            Hive h = create(level, w.pos(), w.strain());
            if (com.jams.relicforge.archivist.godbox.Cure.dormant(level)) h.lingering = true; // a cured dish: it stays gentle
        }
    }

    /** Whether a Heart Seed at {@code pos} is waiting to root (its block shows it growing). */
    public static boolean sowing(ServerLevel level, BlockPos pos) {
        for (Sowing w : of(level).sown) if (w.pos().equals(pos)) return true;
        return false;
    }

    /**
     * A wounded Hive can be seen to be one (audit P12): its Heart beats fast, sparks of its light running out along the
     * ground, and a low double beat carries a little way.
     */
    static void stirredTell(ServerLevel level, Hive h, long now) {
        double x = h.heart.getX() + 0.5, y = h.heart.getY() + 0.6, z = h.heart.getZ() + 0.5;
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SCULK_CHARGE_POP, x, y, z, 10, 0.5, 0.5, 0.5, 0.02);
        for (int i = 0; i < 6; i++) {
            double a = (now / 40 % 12) * 0.52 + i * Math.PI / 3, d = 2 + (now / 40 % 4) * 1.5;
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SCULK_SOUL, x + Math.cos(a) * d, h.heart.getY() + 0.2,
                    z + Math.sin(a) * d, 1, 0.1, 0, 0.1, 0.01);
        }
        level.playSound(null, h.heart, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.2f, 1.3f);
    }

    /** The most creatures (blighted or printed; its Tenders aside) a Hive holds at once before nothing more catches it. */
    static final int HELD_CAP = BlightPace.HELD_CAP; // 60 until the tone-down (T11)

    private static void tick(ServerLevel level, Hives hs, Hive h, long now) {
        // Its age counts while someone is near (tone-down T13): only watched Hives beat (saved before: its whole age).
        h.watched = (h.watched < 0 ? Math.max(0, now - h.born) : h.watched) + 40;
        h.watched += Roots.beat(level, h, now, 40); // Nether expansion step 3: a rooted Hive ages faster
        h.seen = now;
        int pace = pace(level);
        int strain = h.strain(now), r = h.radius();
        boolean sealed = h.sealed(now);
        if (sealed) level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, h.heart.getX() + 0.5, h.heart.getY() + 1.2,
                h.heart.getZ() + 0.5, 12, 0.6, 0.6, 0.6, 0.4);
        else veins(level, hs, h, r);
        if (h.stirred() && !sealed) stirredTell(level, h, now);
        if (!Outposts.is(level)) {
            HiveWorks.jobs(level, hs, h, now, strain);
            Tenders.tick(level, hs, h, now, strain);
        }
        lordTick(level, hs, h, strain, now);
        double reach = r + HiveGrowth.STRAY + 16;
        List<Mob> near = level.getEntitiesOfClass(Mob.class, new AABB(h.heart).inflate(reach, HiveGrowth.HEIGHT, reach));
        // Spore's lesson: a cap on how many creatures a Hive holds at once (rf212); past it, nothing more catches it.
        int held = 0;
        for (Mob m : near) {
            Blight.State s = Blight.get(m);
            if (s != null && s.hive() == h.id && !(m instanceof com.jams.relicforge.entity.BlightTender)) held++;
        }
        // rf546: and one cap for every Hive's creatures round here, so Hives close together don't each fill their own.
        List<Mob> crowd = BlightCrowd.around(level, h.heart);
        boolean full = held >= Math.round(BlightPace.HELD_CAP * (1 - 0.25f * BlightLoad.tier())) || crowd.size() >= BlightCrowd.cap();
        BlightCrowd.thin(level, h, crowd);
        for (Mob m : near) {
            if (!m.isAlive()) continue; // drawn back just now (rf546)
            if (m instanceof com.jams.relicforge.entity.BlightTender || m instanceof com.jams.relicforge.entity.BlightConstruct) continue;
            Blight.State s = Blight.get(m);
            boolean inside = h.holds(m.getX(), m.getY(), m.getZ());
            if (s == null) {
                // Tone-down T11: only near the Heart (the inner third), and only after a minute.
                double cx = m.getX() - h.heart.getX() - 0.5, cz = m.getZ() - h.heart.getZ() - 0.5;
                // A Nether Hive eats the Nether's own anywhere in its territory (expansion step 3).
                if (!Roots.feeds(level, m)) inside &= cx * cx + cz * cz <= Math.pow(r * BlightPace.catchShare(pace), 2);
                // Lingering in the territory: it catches the Blight.
                if (full || sealed || !inside || !Blight.canTake(m)) continue;
                // rf408: under an Aegis Ward's Seal it never catches it (and the Ward pays nothing for a Hive's mere presence).
                if (com.jams.relicforge.rune.Wards.sealedQuietly(level, m.blockPosition())) continue;
                int t = m.getPersistentData().getInt(EXPOSURE) + 40;
                if (t >= BlightPace.induction(pace)) {
                    m.getPersistentData().remove(EXPOSURE);
                    Blight.infect(m, strain, h.aspect, h.id);
                } else m.getPersistentData().putInt(EXPOSURE, t);
                continue;
            }
            if (s.hive() != h.id || s.stage() < Strain.BLIGHTED || m.getPersistentData().getBoolean(Holds.HELD)) continue;
            if (strain - s.strain() >= 5 && !BlightForms.lord(m)) Blight.restrain(m, strain); // it grows with its Hive
            double dx = m.getX() - h.heart.getX() - 0.5, dz = m.getZ() - h.heart.getZ() - 0.5;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > r + HiveGrowth.STRAY) {
                // Cut off from the Hive: it weakens and burns out.
                m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0));
                m.hurt(m.damageSources().magic(), 1);
            }
            if (d > r && m.getTarget() == null && m.getNavigation().isDone() && !m.getPersistentData().contains(BlightCrowd.STUCK)) {
                // Home, unless it is on its way already or has no way there (rf546: no path searched over and over).
                m.getNavigation().moveTo(h.heart.getX() + 0.5, h.heart.getY(), h.heart.getZ() + 0.5, 1.0);
            } else if (d <= r * HiveGrowth.CORE_SHARE) {
                // By the Heart it fights hardest.
                m.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 60, 0, true, false));
                m.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 0, true, false));
            }
        }
        if (sealed) return;
        if (level.getGameRules().getBoolean(NATURAL) && HiveGrowth.readyToSpread(h.food, now - h.born)
                && BlightPace.spreads(pace, h.stirred, h.budded) // calm: only a Hive wounded and left buds away (T7)
                && !Convergences.feeding(level, h.id) && !com.jams.relicforge.archivist.godbox.Cure.dormant(level)) spread(level, hs, h); // in a Convergence it feeds its Spire instead
        // Fed long enough, it digs in: a Hold under its Heart.
        if (level.getGameRules().getBoolean(NATURAL) && (now + Math.floorMod(h.id, 40)) % 200 == 0 && Holds.ready(h, now)
                && (h.lingering || !com.jams.relicforge.archivist.godbox.Cure.dormant(level)) // a lingering Hive still digs in (I1)
                && Holds.of(level.getServer()).of(h.id) == null) Holds.dig(level, h);
    }

    /**
     * Veins crawl out from the Heart like slime mould (rf194): each new one grows on from the end of a strand already
     * there (mostly the newest, sometimes an old one, so strands branch), onto the next block's face, round a corner or
     * over an edge, leaning outward; the front widens as they grow, up to the territory's edge. Now and then, or where
     * a strand has nowhere to go, a fresh one starts near the front.
     */
    private static void veins(ServerLevel level, Hives hs, Hive h, int r) {
        if (h.veins.size() >= HiveGrowth.veins(r)) return;
        RandomSource rng = level.getRandom();
        double front = Math.min(r, 5 + Math.sqrt(h.veins.size()) * 1.6);
        for (int i = 0; i < BlightLoad.scaled(HiveGrowth.VEINS_PER_TICK); i++) {
            BlockPos grown = h.veins.isEmpty() || rng.nextInt(12) == 0 ? null : crawl(level, h, rng, front);
            if (grown == null) grown = sprout(level, h, rng, front);
            if (grown == null) continue;
            h.veins.addLast(grown);
            hs.setDirty();
        }
    }

    private static final Direction[] DIRS = Direction.values();

    /** Grows a vein on from the end of a strand: into open air beside it that holds a vein, leaning out from the Heart. */
    private static BlockPos crawl(ServerLevel level, Hive h, RandomSource rng, double front) {
        var vein = ModBlocks.BLIGHT_VEIN.get();
        var settled = com.jams.relicforge.realm.PlacedBlocks.get(level);
        int n = h.veins.size();
        for (int tries = 0; tries < 4; tries++) {
            // Mostly a tip (one of the newest), sometimes anywhere along the strands, so they branch.
            int back = rng.nextInt(4) == 0 ? rng.nextInt(n) : rng.nextInt(Math.min(n, 12));
            BlockPos from = null;
            var it = h.veins.descendingIterator();
            for (int k = 0; it.hasNext(); k++) {
                BlockPos p = it.next();
                if (k == back) {
                    from = p;
                    break;
                }
            }
            if (from == null || !level.isLoaded(from) || !level.getBlockState(from).is(vein)) continue;
            BlockState at = level.getBlockState(from);
            BlockPos best = null;
            double bestScore = -1e9;
            for (Direction a : DIRS) {
                for (Direction b : DIRS) {
                    // Beside it on a face it shares (b == a), or over an outer edge: a step out, then down round the
                    // block it lies on (b, a face it holds), so the strand stays joined (BlightVeinBlock.links).
                    if (b != a && (b.getAxis() == a.getAxis() || !MultifaceBlock.hasFace(at, b) || !level.getBlockState(from.relative(a)).isAir())) continue;
                    BlockPos p = b == a ? from.relative(a) : from.relative(a).relative(b);
                    double dx = p.getX() - h.heart.getX() - 0.5, dz = p.getZ() - h.heart.getZ() - 0.5;
                    double out = Math.sqrt(dx * dx + dz * dz);
                    if (out > front || Math.abs(p.getY() - h.heart.getY()) > HiveGrowth.HEIGHT || !level.isLoaded(p)) continue;
                    if (!level.getBlockState(p).isAir() || !level.getFluidState(p).isEmpty() || settled.settled(p)) continue;
                    BlockState g = vein.grown(level, p, h.aspect.ordinal());
                    if (g == null) continue;
                    if (b == a) {
                        boolean shares = false;
                        for (Direction f : DIRS) if (f.getAxis() != a.getAxis() && MultifaceBlock.hasFace(at, f) && MultifaceBlock.hasFace(g, f)) shares = true;
                        if (!shares) continue;
                    } else if (!MultifaceBlock.hasFace(g, a.getOpposite())) continue;
                    double fromOut = Math.hypot(from.getX() - h.heart.getX() - 0.5, from.getZ() - h.heart.getZ() - 0.5);
                    double score = (out - fromOut) * 1.5 + rng.nextDouble() * 2.0;
                    if (score > bestScore) {
                        bestScore = score;
                        best = p;
                    }
                }
            }
            if (best == null) continue;
            level.setBlock(best, vein.grown(level, best, h.aspect.ordinal()), 2);
            return best.immutable();
        }
        return null;
    }

    /** Starts a fresh strand somewhere within the front: the first open, holding block down a column. */
    private static BlockPos sprout(ServerLevel level, Hive h, RandomSource rng, double front) {
        var vein = ModBlocks.BLIGHT_VEIN.get();
        double a = rng.nextDouble() * Math.PI * 2, d = Math.sqrt(rng.nextDouble()) * front;
        int x = h.heart.getX() + (int) Math.round(Math.cos(a) * d), z = h.heart.getZ() + (int) Math.round(Math.sin(a) * d);
        int y0 = h.heart.getY() + rng.nextInt(17) - 8;
        // rf544: no veins in a chunk players have settled.
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).settled(new BlockPos(x, y0, z))) return null;
        for (int k = 0; k < 16; k++) {
            BlockPos p = new BlockPos(x, y0 - k, z);
            if (!level.isLoaded(p)) return null;
            BlockState s = level.getBlockState(p);
            if (!s.isAir() || !level.getFluidState(p).isEmpty()) continue;
            BlockState grown = vein.grown(level, p, h.aspect.ordinal());
            if (grown == null) continue;
            level.setBlock(p, grown, 2);
            return p.immutable();
        }
        return null;
    }

    /** Within this many blocks of the bottom of the world, the Blight takes nothing away (rf234). */
    static final int VOID_GUARD = 4;

    /** Whether {@code pos} is so near the bottom of the world that cutting it could open onto the void. */
    static boolean nearVoid(Level level, BlockPos pos) {
        return pos.getY() < level.getMinBuildHeight() + VOID_GUARD;
    }

    /** Whether the Blight may put stone back where it dug: only in the overworld and the Nether, whose ground is stone. */
    static boolean stoneGround(Level level) {
        return level.dimension() == Level.OVERWORLD || level.dimension() == Level.NETHER;
    }

    /** Blocks a tick that dead Hives' leftovers come down by (scaled by the load), and the most queued blocks looked at. */
    static final int UNDO_PER_TICK = 48, UNDO_LOOKS = 512;

    /**
     * Dead Hives' leftovers, a few dozen blocks a tick (rf501; 12 before): taken trees grow back, then their Works,
     * veins and resin come down, then their chambers' chitin goes back to rock (rf482). A block in a chunk that isn't
     * loaded waits at the back of its queue for its chunk (before rf501 it was dropped, so far veins stayed for good).
     * A block a player set is never taken.
     */
    private void undo(ServerLevel level) {
        if (receding.isEmpty() && refilling.isEmpty() && restoring.isEmpty() && regrading.isEmpty() && reverting.isEmpty()) return;
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        int budget = BlightLoad.scaled(UNDO_PER_TICK);
        var blocks = level.holderLookup(net.minecraft.core.registries.Registries.BLOCK);
        for (int i = 0, n = Math.min(restoring.size(), UNDO_LOOKS); i < n && budget > 0; i++) {
            Restore r = restoring.pollFirst();
            if (!level.isLoaded(r.pos())) {
                restoring.addLast(r);
                continue;
            }
            budget--;
            BlockState b = level.getBlockState(r.pos());
            if (!placed.placed(r.pos()) && (b.isAir() || Takeovers.taken(b))) {
                BlockState was = net.minecraft.nbt.NbtUtils.readBlockState(blocks, r.state());
                if (was != b) level.setBlock(r.pos(), was, 2 | 16);
            }
        }
        int took = 0;
        for (int i = 0, n = Math.min(receding.size(), UNDO_LOOKS); i < n && budget > 0; i++) {
            BlockPos p = receding.pollFirst();
            if (!level.isLoaded(p)) {
                receding.addLast(p);
                continue;
            }
            budget--;
            took++;
            if (placed.placed(p)) continue;
            BlockState b = level.getBlockState(p);
            if (HiveWorks.works(b) || leftover(b)) level.removeBlock(p, false);
        }
        // Taken places nothing remembers go back to plain blocks (rf544), after the Works round them are down.
        for (int i = 0, n = took > 0 ? 0 : Math.min(reverting.size(), UNDO_LOOKS); i < n && budget > 0; i++) {
            BlockPos p = reverting.pollFirst();
            if (!level.isLoaded(p)) {
                reverting.addLast(p);
                continue;
            }
            budget--;
            if (placed.placed(p)) continue;
            BlockState b = level.getBlockState(p);
            if (!Takeovers.taken(b) || guardedLeftover(b)) continue;
            BlockState to = Takeovers.standIn(level, p, b);
            if (to != b) level.setBlock(p, to, 2 | 16);
        }
        // Then the ground they dug heals over (rf539), lowest first, once their Works are down: only into air, plants
        // or water, never a block a player set.
        for (int i = 0, n = took > 0 ? 0 : Math.min(regrading.size(), UNDO_LOOKS); i < n && budget > 0; i++) {
            Regrade r = regrading.pollFirst();
            if (!level.isLoaded(r.pos())) {
                regrading.addLast(r);
                continue;
            }
            budget--;
            took++;
            if (placed.placed(r.pos())) continue;
            BlockState b = level.getBlockState(r.pos());
            // rf550: a dead Hold's floor heals over too, its own blocks (seals, Knots, panes and all) taken; air only
            // ever takes the Blight's blocks, never the land.
            boolean blight = blightMade(b);
            if (!blight && level.getBlockEntity(r.pos()) != null) continue;
            if (r.state().isAir() ? blight : b.isAir() || b.canBeReplaced() || leftover(b) || blight) level.setBlock(r.pos(), r.state(), 2);
        }
        // The chambers go back last: only while nothing else of the Hives' is left in loaded ground.
        for (int i = 0, n = took > 0 ? 0 : Math.min(refilling.size(), UNDO_LOOKS); i < n && budget > 0; i++) {
            BlockPos p = refilling.pollFirst();
            if (!level.isLoaded(p)) {
                refilling.addLast(p);
                continue;
            }
            budget--;
            if (placed.placed(p)) continue;
            BlockState b = level.getBlockState(p);
            if (b.is(ModBlocks.BLIGHT_CHITIN.get()) || b.is(ModBlocks.BLIGHT_COMB.get())) level.setBlock(p, rock(level, p), 2);
        }
        setDirty();
    }

    /** Any block of the Blight's own but a Heart (their ids are all "blight_..."): what a dead Hold's ground takes back (rf550). */
    static boolean blightMade(BlockState b) {
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b.getBlock());
        return id.getNamespace().equals(RelicForge.MODID) && id.getPath().startsWith("blight_") && !b.is(ModBlocks.BLIGHT_HEART.get());
    }

    /** What a Hive leaves about that isn't part of its Works: veins and Tenders' resin (rf501). */
    static boolean leftover(BlockState b) {
        return b.is(ModBlocks.BLIGHT_VEIN.get()) || b.is(ModBlocks.BLIGHT_RESIN.get());
    }

    /** Queues a taken block to go back to {@code state} once its Hive is dead (rf501). */
    void restore(long pos, CompoundTag state) {
        restoring.add(new Restore(BlockPos.of(pos), state));
        setDirty();
    }

    /** What a dead Hive's chamber goes back to (rf482): the ground's rock where it is rock, else nothing. */
    private static BlockState rock(Level level, BlockPos p) {
        if (level.dimension() == Level.NETHER) return net.minecraft.world.level.block.Blocks.NETHERRACK.defaultBlockState();
        if (stoneGround(level)) return (p.getY() < 0 ? net.minecraft.world.level.block.Blocks.DEEPSLATE : net.minecraft.world.level.block.Blocks.STONE).defaultBlockState();
        return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    /** A well-fed Hive seeds another some way off. */
    private static void spread(ServerLevel level, Hives hs, Hive h) {
        RandomSource rng = level.getRandom();
        double a = rng.nextDouble() * Math.PI * 2;
        int d = HiveGrowth.SPREAD_MIN + rng.nextInt(HiveGrowth.SPREAD_MAX - HiveGrowth.SPREAD_MIN + 1);
        BlockPos site = site(level, hs, h.heart.getX() + (int) (Math.cos(a) * d), h.heart.getZ() + (int) (Math.sin(a) * d), h.heart.getY());
        if (site == null) return;
        h.food -= HiveGrowth.SPREAD_COST;
        h.budded = level.getGameTime();
        hs.setDirty();
        create(level, site, h.strain(level.getGameTime()) * 3 / 4);
    }

    /** Now and then the world grows a Hive near a player who is far enough out, once the world is ready. */
    private static void seed(ServerLevel level, Hives hs) {
        if (!unlocked(level)) {
            for (ServerPlayer p : level.players()) {
                if (HiveGrowth.level(StatService.xp(p)) >= HiveGrowth.UNLOCK_LEVEL) {
                    unlock(level);
                    break;
                }
            }
            if (!unlocked(level)) return;
        }
        if (!level.getGameRules().getBoolean(NATURAL) || level.getDifficulty() == Difficulty.PEACEFUL) return;
        // Tone-down (T12): calm, the world grows Hives on its own only in the overworld; elsewhere threads and Heart Seeds.
        int pace = pace(level);
        if (!BlightPace.ambientIn(pace, level.dimension() == Level.OVERWORLD)) return;
        int[] ring = BlightPace.seedRing(pace, level.getServer().getPlayerList().getViewDistance());
        // The Archivist is cured: the dish stays clean, but for those who never had a Kernel of their own (mid-game spine
        // I1): a lingering Hive now and then, so a late joiner still has a mid-game.
        boolean cured = com.jams.relicforge.archivist.godbox.Cure.dormant(level);
        // Nether/End step 7: plating cut back by this room's Seam lately, and Hives found here half as often.
        boolean calm = com.jams.relicforge.interstice.BlightRoad.calm(level);
        RandomSource rng = level.getRandom();
        for (ServerPlayer p : level.players()) {
            double chance = BlightPace.seedChance(pace) * (calm ? com.jams.relicforge.interstice.BlightRoad.CALM_SEEDING : 1);
            if (p.isCreative() || p.isSpectator() || rng.nextDouble() >= chance) continue;
            // T1: only round someone the Blight is theirs for (their own Mutant or level 20), never a newcomer.
            if (!BlightPace.seedsRound(pace, com.jams.relicforge.blight.spine.Spine.has(p, com.jams.relicforge.core.blight.spine.Step.AWOKEN))) continue;
            if (cured && (com.jams.relicforge.blight.spine.Spine.has(p, com.jams.relicforge.core.blight.spine.Step.KERNEL)
                    || rng.nextDouble() >= com.jams.relicforge.core.blight.spine.SpineRules.LINGER_RATE)) continue;
            if (Outposts.is(level) && rng.nextDouble() >= Outposts.FOUND_CHANCE) continue; // outposts found half as often
            // As far out as the loaded ground allows (calm; 48-96 at the old pace). A roll that wins looks round the
            // whole ring before it gives up: one bad column (water, a slope, a bee nest) used to waste the roll.
            BlockPos site = null;
            // Secrets step 8: the Blight eats evidence: a page pinned up out in the wild is where it roots first.
            if (rng.nextBoolean())
                for (BlockPos ev : com.jams.relicforge.secret.Haunting.evidenceNear(level, p.blockPosition(), ring[1])) {
                    site = site(level, hs, ev.getX(), ev.getZ(), ev.getY());
                    if (site != null) break;
                }
            double a0 = rng.nextDouble() * Math.PI * 2;
            for (int i = 0; i < HiveGrowth.SEED_TRIES && site == null; i++) {
                double a = a0 + i * Math.PI * 2 / HiveGrowth.SEED_TRIES;
                int d = ring[0] + rng.nextInt(ring[1] - ring[0] + 1);
                site = site(level, hs, p.getBlockX() + (int) (Math.cos(a) * d), p.getBlockZ() + (int) (Math.sin(a) * d), p.getBlockY());
            }
            if (site == null) continue;
            List<Integer> levels = new ArrayList<>();
            for (ServerPlayer q : level.players()) if (q.blockPosition().closerThan(site, 128)) levels.add(StatService.threat(q));   // audit 2026-11-04 finding 6
            Hive grown = create(level, site, HiveGrowth.startStrain(HiveGrowth.meets(levels.stream().mapToInt(Integer::intValue).toArray()))
                    + (Outposts.is(level) ? Outposts.START_BONUS : 0) - (cured ? com.jams.relicforge.core.blight.spine.SpineRules.LINGER_START : 0));
            if (cured) {
                grown.lingering = true;
                hs.setDirty();
            }
        }
    }

    /**
     * Where a Hive could take root in the column at ({@code x}, {@code z}): a cave pocket at least
     * {@link HiveGrowth#SEED_DEPTH} under the surface, far enough from spawn and other Hives, in loaded ground with
     * nothing built near it. Null if there's nowhere.
     */
    public static BlockPos site(ServerLevel level, Hives hs, int x, int z, int nearY) {
        // rf234: never in the pocket, where fold realms, Hold floors and Crucibles stand on their own grid.
        if (level.dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET)) return null;
        // Nor in the Annex: its regions are the Blight's already, and they close.
        if (level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return null;
        // End step 6: nor on the End's islands; the Interstice's Blight is the plating on its Strands (BlightRoad).
        if (level.dimension() == Level.END && com.jams.relicforge.config.ServerConfig.intersticePlating()) return null;
        // rf304: nor in a dimension the pack hasn't opened to it.
        if (!mayRoot(level)) return null;
        if (!level.isLoaded(new BlockPos(x, nearY, z))) return null;
        // rf408: never under an Aegis Ward's Seal.
        if (com.jams.relicforge.rune.Wards.sealedQuietly(level, new BlockPos(x, nearY, z))) return null;
        // rf544: nor near a chunk players have settled; tone-down T8: 160 blocks clear of it, of beds and respawn points.
        if (homeNear(level, x, z)) return null;
        if (level.dimension() == Level.OVERWORLD
                && level.getSharedSpawnPos().distSqr(new BlockPos(x, level.getSharedSpawnPos().getY(), z)) < (double) HiveGrowth.SPAWN_CLEAR * HiveGrowth.SPAWN_CLEAR) return null;
        int near = 0;
        for (Hive o : hs.hives) {
            double dx = o.heart.getX() - x, dz = o.heart.getZ() - z;
            double dd = dx * dx + dz * dz;
            if (dd < (double) HiveGrowth.APART * HiveGrowth.APART) return null;
            if (dd < (double) HiveGrowth.REGION * HiveGrowth.REGION) near++;
        }
        if (near >= level.getGameRules().getInt(MAX)) return null;
        if (level.dimension() == Level.OVERWORLD) return surface(level, x, z);
        if (Outposts.is(level)) return Outposts.site(level, x, z, nearY);
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        top = Math.min(top, nearY + 24);
        for (int y = top - HiveGrowth.SEED_DEPTH; y > level.getMinBuildHeight() + 6; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
            if (built(level, p)) return null;
            return p;
        }
        return null;
    }

    /** How far from every player and their respawn point a Hive must be to count as stale (tone-down T14). */
    public static final int STALE_FAR = 1024;
    /** How long since anyone was near it before a Hive counts as stale (T14: seven days). */
    public static final long STALE_AFTER = 7 * HiveGrowth.DAY;

    /**
     * Hives here nobody has been near for {@link #STALE_AFTER} (audit P12), their Heart unloaded, with no player and no
     * player's respawn point (online or not) within {@code far} blocks, and neither a Hold nor a Crucible of their own.
     * A Hive saved before it kept the time starts its clock now.
     */
    public static List<Hive> stale(ServerLevel level, int far) {
        List<Hive> out = new ArrayList<>();
        double f2 = (double) far * far;
        long now = level.getGameTime();
        List<BlockPos> homes = HomePoints.in(level.getServer(), level.dimension());
        Holds holds = Holds.of(level.getServer());
        for (Hive h : of(level).hives) {
            if (level.isLoaded(h.heart)) continue;
            if (h.seen <= 0) {
                h.seen = now;
                of(level).setDirty();
                continue;
            }
            if (now - h.seen < STALE_AFTER || holds.of(h.id) != null || Convergences.feeding(level, h.id)) continue;
            boolean near = false;
            for (ServerPlayer p : level.players()) if (h.heart.distToCenterSqr(p.getX(), h.heart.getY(), p.getZ()) <= f2) near = true;
            for (BlockPos home : homes) if (home.distSqr(h.heart) <= f2) near = true;
            if (!near) out.add(h);
        }
        return out;
    }

    /** Whether a settled chunk, or a player's bed or respawn point here (online or not), is within {@link BlightPace#BASE_CLEAR}. */
    public static boolean homeNear(ServerLevel level, int x, int z) {
        int r = BlightPace.BASE_CLEAR;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).settledNear(x, z, r)) return true;
        for (BlockPos home : HomePoints.in(level.getServer(), level.dimension())) {
            if (Math.abs(home.getX() - x) <= r && Math.abs(home.getZ() - z) <= r) return true;
        }
        return false;
    }

    /**
     * In the Overworld a Hive grows on the surface, where its Works can stand (rf208): dry, firm ground, not too steep
     * round it, nothing built near. The Heart sits on the ground; the Apex's plinth grows round it.
     */
    private static BlockPos surface(ServerLevel level, int x, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos p = new BlockPos(x, top, z);
        if (!level.getFluidState(p.below()).isEmpty() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return null;
        int lo = top, hi = top;
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            int qx = x + (int) Math.round(Math.cos(a) * 12), qz = z + (int) Math.round(Math.sin(a) * 12);
            if (!level.isLoaded(new BlockPos(qx, top, qz))) return null;
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, qx, qz);
            if (!level.getFluidState(new BlockPos(qx, h - 1, qz)).isEmpty()) return null;
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
        }
        if (hi - lo > 8 || built(level, p)) return null;
        return p;
    }

    /** Whether anything with a block entity (chests, furnaces, beds) is within 12 blocks: someone's been here. */
    static boolean built(ServerLevel level, BlockPos p) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-12, -6, -12), p.offset(12, 6, 12))) {
            BlockState b = level.getBlockState(q);
            // Bee nests and the deep dark's sculk grow on their own: nobody's been there.
            if (b.hasBlockEntity() && !b.is(net.minecraft.world.level.block.Blocks.BEE_NEST) && !b.is(net.minecraft.world.level.block.Blocks.SCULK_SENSOR)
                    && !b.is(net.minecraft.world.level.block.Blocks.SCULK_SHRIEKER) && !b.is(net.minecraft.world.level.block.Blocks.SCULK_CATALYST)) return true;
        }
        return false;
    }

    // --- saving -------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Hive h : hives) list.add(h.save());
        tag.put("Hives", list);
        tag.putLongArray("Receding", receding.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("Refilling", refilling.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("Reverting", reverting.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag sw = new ListTag();
        for (Sowing w : sown) {
            CompoundTag e = new CompoundTag();
            e.putLong("Pos", w.pos().asLong());
            e.putInt("Strain", w.strain());
            e.putLong("Due", w.due());
            sw.add(e);
        }
        tag.put("Sown", sw);
        ListTag rs = new ListTag();
        for (Restore r : restoring) {
            CompoundTag e = new CompoundTag();
            e.putLong("Pos", r.pos().asLong());
            e.put("State", r.state());
            rs.add(e);
        }
        tag.put("Restoring", rs);
        // The healing ground as a palette of states and, per block, its place and its state's index.
        Map<BlockState, Integer> palette = new java.util.LinkedHashMap<>();
        long[] at = new long[regrading.size()];
        int[] of = new int[regrading.size()];
        int i = 0;
        for (Regrade r : regrading) {
            at[i] = r.pos().asLong();
            of[i++] = palette.computeIfAbsent(r.state(), k -> palette.size());
        }
        ListTag states = new ListTag();
        for (BlockState b : palette.keySet()) states.add(net.minecraft.nbt.NbtUtils.writeBlockState(b));
        CompoundTag rg = new CompoundTag();
        rg.put("Palette", states);
        rg.putLongArray("Pos", at);
        rg.putIntArray("State", of);
        tag.put("Regrading", rg);
        tag.putBoolean("Unlocked", unlocked);
        return tag;
    }

    static Hives load(CompoundTag tag) {
        Hives hs = new Hives();
        for (Tag t : tag.getList("Hives", Tag.TAG_COMPOUND)) hs.hives.add(Hive.load((CompoundTag) t));
        for (long p : tag.getLongArray("Receding")) hs.receding.add(BlockPos.of(p));
        for (long p : tag.getLongArray("Refilling")) hs.refilling.add(BlockPos.of(p));
        for (long p : tag.getLongArray("Reverting")) hs.reverting.add(BlockPos.of(p));
        for (Tag e : tag.getList("Sown", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            hs.sown.add(new Sowing(BlockPos.of(c.getLong("Pos")), c.getInt("Strain"), c.getLong("Due")));
        }
        for (Tag e : tag.getList("Restoring", Tag.TAG_COMPOUND))
            hs.restoring.add(new Restore(BlockPos.of(((CompoundTag) e).getLong("Pos")), ((CompoundTag) e).getCompound("State")));
        CompoundTag rg = tag.getCompound("Regrading");
        ListTag states = rg.getList("Palette", Tag.TAG_COMPOUND);
        long[] at = rg.getLongArray("Pos");
        int[] of = rg.getIntArray("State");
        if (at.length == of.length && !states.isEmpty()) {
            var blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
            BlockState[] palette = new BlockState[states.size()];
            for (int i = 0; i < palette.length; i++) palette[i] = net.minecraft.nbt.NbtUtils.readBlockState(blocks, states.getCompound(i));
            for (int i = 0; i < at.length; i++) if (of[i] >= 0 && of[i] < palette.length) hs.regrading.add(new Regrade(BlockPos.of(at[i]), palette[of[i]]));
        }
        hs.unlocked = tag.getBoolean("Unlocked");
        return hs;
    }

    /** Queues a block of a dead Hive's dug ground to heal over (rf539). */
    void regrade(Regrade r) {
        regrading.add(r);
        setDirty();
    }

    /** Queues a block of a place a dead Hive took, with no record of it, to go back to a plain block (rf544). */
    void revert(BlockPos p) {
        reverting.add(p.immutable());
        setDirty();
    }

    /** A Heart, Seal or other block of the Blight's that only its own end takes away: never reverted. */
    private static boolean guardedLeftover(BlockState b) {
        return b.is(ModBlocks.BLIGHT_HEART.get()) || b.is(ModBlocks.BLIGHT_SEAL.get());
    }

    /** Queues a block to come down (a dead Hive's, or what a regrown Work no longer has). */
    void recede(BlockPos p) {
        receding.addFirst(p.immutable());
        setDirty();
    }

    /** Debug: feeds the Hive. */
    public void feed(Hive h, int food) {
        h.food = Math.max(0, h.food + food);
        setDirty();
    }
}
