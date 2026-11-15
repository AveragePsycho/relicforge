package com.jams.relicforge.entity;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.backrooms.BackroomsCarpetBlock;
import com.jams.relicforge.backrooms.BossLairs;
import com.jams.relicforge.backrooms.CeilingTileBlock;
import com.jams.relicforge.backrooms.CubiclePartitionBlock;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.backrooms.OfficeDeskBlock;
import com.jams.relicforge.backrooms.OfficeFurnitureBlock;
import com.jams.relicforge.backrooms.WallpaperBlock;
import com.jams.relicforge.bearer.BearerService;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.entity.boss.RoomMoves;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.item.BossKeepsakeItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A Department Head (rf279, backrooms/bosses/backrooms-bosses-design.md): a Mutant Facsimile that belongs to one
 * Backrooms level and is built out of it. Its body carries the level's fittings ({@link BossSheet} parts: a troffer
 * carapace, cubicle pauldrons, a carpet mantle...), each giving it one of the level's room moves; it doesn't grow
 * flesh when it changes, it wrenches fittings off the room and wears them; it carries two relics of the level's
 * provenance and leaves one of them to whoever hurt it most.
 *
 * <p>Step 1 has one: the Lobby's Custodian, in the Unfinished Room ({@code backrooms.BossLairs} wakes it).
 */
public class DepartmentHead extends MutantFacsimile implements com.jams.relicforge.backrooms.LairBoss {

    /** Ticks between room moves (each level's are in entity.boss.RoomMoves): somewhere between these, shorter by a quarter each stage. */
    static final int GAP_MIN = 140, GAP_MAX = 220;
    /** Blocks a stage wrenches off the room at most. */
    static final int PULL_MOST = 28;
    /** A party member's share of the damage that earns them their own roll of its relic. */
    static final double SHARE = 0.15;
    /** It goes home if it strays this far from its lair with no one to fight, and is put back past the second. */
    static final double LEASH = 28, LEASH_HARD = 64;
    /**
     * Polish package 10. With nobody fighting in its room for {@link #RESET_AFTER} ticks it resets: back to the top of
     * the stage it's on, its adds gone, the damage it remembers forgotten. A target more than {@link #OUTSIDE} blocks
     * out of its room for {@link #KITE_TICKS} is let go and it goes home; blows from that far out don't land.
     */
    static final int RESET_AFTER = 160, KITE_TICKS = 60;
    static final double OUTSIDE = 6;
    /** Who sees its bar: players within this of its room. */
    static final double BAR_MARGIN = 2;

    private String level = "lobby";
    /** rf282: whether its level was given (a lair's call, or a saved one); if not, finalizeSpawn takes the level it stands in. */
    private boolean levelSet;
    private long seed;
    private int number = 1;
    private final List<String> parts = new ArrayList<>();
    /** The room it fights in, inclusive: x0, y0 (the carpet), z0, x1, y1 (the ceiling), z1. */
    @Nullable
    private int[] arena;
    /** Its lair's region and epoch (BossLairs), or null when it was called up some other way. */
    @Nullable
    private int[] lair;
    @Nullable
    private BlockPos home;
    private final Map<UUID, Float> damage = new HashMap<>();
    @Nullable
    private String roomMove, lastMove;
    private int roomTicks, roomGap = 100;
    private int rolls;
    private CompoundTag roomData = new CompoundTag();
    /** Polish package 10: ticks its room has stood empty, and its target has been out of it. */
    private int emptyFor, kiteFor;
    /** Polish package 10: its voice's later layers, {ticks left, sound, volume, pitch}. */
    private final List<Object[]> voiceLater = new ArrayList<>();
    /** Secrets step 5: an Acting Head's roll (the levels it covers, its twist), or null for a level's own Head. */
    @Nullable
    private com.jams.relicforge.core.backrooms.boss.ActingHead.Roll acting;
    @Nullable
    private com.jams.relicforge.entity.boss.ActingRoom actingRoom;
    /** The Off-Plan floor it holds (0: none): deeper, better relics. */
    private int depth;
    /** {@link com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk#ECHO}: the move it's about to tell a second time is the echo. */
    private boolean echoing;
    /**
     * Strange side SB0, TWINS: the other body (they share one health), and whether this is the second of them (no bar,
     * no room moves, no loot: the first is the boss).
     */
    @Nullable
    private UUID twin;
    private boolean twinChild;
    private int refusedAt;
    private static boolean makingTwin, seating;
    /** Strange side step 4b: the strange boss it plays (core.backrooms.boss.StrangeBosses), or null for a Head. */
    @Nullable
    private com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind strange;
    @Nullable
    private static com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind nextStrange;
    /** SB3, the Understudy: its own relics, put away while it wears the parts it copied (back for its loot). */
    @Nullable
    private ListTag ownRelics;
    private final Map<UUID, Float> recent = new HashMap<>();
    /** SB2, the Committee: a member's Chair (null on the Chair itself), and the Chair's members. */
    @Nullable
    private UUID chair;
    private final List<UUID> committee = new ArrayList<>();
    private int voteIn = 60;
    private final List<net.minecraft.world.entity.Display.BlockDisplay> cards = new ArrayList<>();
    private int cardsFor;
    private int learnIn = com.jams.relicforge.core.backrooms.boss.StrangeBosses.LEARN_TICKS;
    /** Strange side SB1: the Vacancy's room (its fixtures and what it throws), while it plays one; never saved. */
    @Nullable private com.jams.relicforge.strange.Vacancy vacancy;
    /** Strange side SB5: the Floor Plan's drawing (its lines and walls), while it plays one; never saved. */
    @Nullable private com.jams.relicforge.strange.FloorPlan floorPlan;
    /** Strange side SB4: the Night Shift's glass and held wounds (the day Head's), and its night body; whether this is it. */
    @Nullable private com.jams.relicforge.strange.NightShift nightShift;
    @Nullable private UUID night;
    /** Strange side SB6: the Lift Operator's ride (its stops, its doors, the counterweight's pass); never saved. */
    @Nullable private com.jams.relicforge.strange.LiftOperator liftOperator;
    /** Strange side SB7: the Lost and Found's clutter (copies of what the world lost); never saved. */
    @Nullable private com.jams.relicforge.strange.Clutter clutter;
    private boolean isNight;
    private static boolean makingNight;
    /** Strange side: ticks a member or night body has been without the Head it sits with (it goes, in time). */
    private int orphanFor;
    /** Strange side SB0, ARENA_FLIP: its arena is upside down, and it walks the ceiling (the old floor). */
    private boolean flipped;
    private int ceilingSwing;

    public DepartmentHead(EntityType<? extends DepartmentHead> type, Level level) {
        super(type, level);
        bossEvent().setColor(BossEvent.BossBarColor.YELLOW);
        bossEvent().setOverlay(BossEvent.BossBarOverlay.NOTCHED_6);
        bossEvent().setDarkenScreen(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return MutantFacsimile.createAttributes().add(Attributes.MAX_HEALTH, BossSheet.LOBBY.health());
    }

    public BossSheet sheet() {
        BossSheet s = BossSheet.of(level);
        return s != null ? s : BossSheet.LOBBY;
    }

    /** rf289: the seed it was rolled from (its lair's), for what its room moves roll per boss (the Floorwalker's puppets). */
    public long seed() {
        return seed;
    }

    /** Its level's id ("lobby", "parkade", ...). */
    public String levelId() {
        return level;
    }

    /**
     * Calls one up at {@code at}: rolled from {@code seed} (a lair's, so the same lair always holds the same boss),
     * fighting in {@code arena} (or the room round it), hunting {@code target} if given.
     */
    @Nullable
    public static DepartmentHead summon(ServerLevel sl, Vec3 at, BossSheet sheet, long seed, @Nullable int[] arena,
                                        @Nullable int[] lair, @Nullable Player target) {
        return summon(sl, at, sheet, seed, arena, lair, target, null, 0);
    }

    /**
     * Secrets step 5: an Acting Head ({@code acting}, its own level's sheet as {@code sheet}) holding Off-Plan floor
     * {@code depth}: its grafted parts in place of the sheet's, its covered levels' room moves, its twist.
     */
    @Nullable
    public static DepartmentHead summon(ServerLevel sl, Vec3 at, BossSheet sheet, long seed, @Nullable int[] arena,
                                        @Nullable int[] lair, @Nullable Player target,
                                        @Nullable com.jams.relicforge.core.backrooms.boss.ActingHead.Roll acting, int depth) {
        DepartmentHead h = ModEntities.DEPARTMENT_HEAD.get().create(sl);
        if (h == null) return null;
        h.strange = nextStrange;
        h.isNight = makingNight;
        h.level = sheet.level();
        h.levelSet = true;
        h.seed = seed;
        h.number = sheet.titleNumber(seed);
        h.parts.clear();
        h.parts.addAll(acting != null ? acting.parts() : sheet.startParts(seed));
        h.acting = acting;
        h.depth = depth;
        h.lair = lair;
        h.home = BlockPos.containing(at);
        h.arena = arena != null ? arena : around(h.home);
        h.moveTo(at.x, at.y, at.z, target == null ? sl.getRandom().nextFloat() * 360 : (float) Math.toDegrees(Math.atan2(at.x - target.getX(), target.getZ() - at.z)), 0);
        h.finalizeSpawn(sl, sl.getCurrentDifficultyAt(h.home), MobSpawnType.EVENT, null, null);
        h.setCustomName(h.title());
        if (!sl.noCollision(h)) {
            // Its body is bigger than the spot checked for it: the nearest place round it that it fits.
            Vec3 fit = null;
            for (int r = 1; r <= 5 && fit == null; r++)
                for (int dx = -r; dx <= r && fit == null; dx++)
                    for (int dz = -r; dz <= r && fit == null; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        Vec3 c = at.add(dx, 0, dz);
                        if (sl.noCollision(h, h.getBoundingBox().move(c.subtract(h.position())))) fit = c;
                    }
            if (fit != null) h.moveTo(fit.x, fit.y, fit.z, h.getYRot(), 0);
        }
        // rf485 (D2A): it trails the players near it as every mob does (rf382), measured as it rises; nobody near, as it was.
        com.jams.relicforge.bearer.MobLevels.preset(h, Math.max(0, com.jams.relicforge.bearer.MobLevels.measure(sl, h)));
        sl.addFreshEntity(h);
        if (target != null) h.setTarget(target);
        if (!makingTwin && !seating) h.warnFarAndWide(sl);
        // Strange side SB0, TWINS: a second body beside it, the same Head, one health between them.
        if (acting != null && acting.quirk() == com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.TWINS && !makingTwin) {
            makingTwin = true;
            try {
                double a = Math.toRadians(h.getYRot());
                DepartmentHead c = summon(sl, at.add(Math.cos(a) * 3, 0, Math.sin(a) * 3), sheet, seed, arena, null, target, acting, depth);
                if (c != null) {
                    c.twinChild = true;
                    c.twin = h.getUUID();
                    h.twin = c.getUUID();
                }
            } finally {
                makingTwin = false;
            }
        }
        return h;
    }

    /** Called up any other way (a spawn egg, /summon): a fresh roll, fighting in the room round where it stands. */
    @Nullable
    @Override
    public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor world,
                                                                   net.minecraft.world.DifficultyInstance difficulty, MobSpawnType reason,
                                                                   @Nullable net.minecraft.world.entity.SpawnGroupData data,
                                                                   @Nullable CompoundTag tag) {
        if (parts.isEmpty()) {
            // rf282: a spawn egg or /summon in a Backrooms level with a Department Head of its own calls up that one.
            if (!levelSet && world.getLevel() != null) {
                com.jams.relicforge.backrooms.BackroomsLevels.Def def = com.jams.relicforge.backrooms.BackroomsLevels.of(world.getLevel());
                if (def != null && BossSheet.of(def.id()) != null && BossSheet.of(def.id()) != BossSheet.ABYSS) level = def.id();   // (the Abyss's is the Leviathan)
            }
            levelSet = true;
            seed = world.getRandom().nextLong();
            number = sheet().titleNumber(seed);
            parts.addAll(sheet().startParts(seed));
        }
        if (home == null) home = blockPosition();
        if (arena == null) arena = around(home);
        net.minecraft.world.entity.SpawnGroupData out = super.finalizeSpawn(world, difficulty, reason, data, tag);
        if (!hasCustomName()) setCustomName(title());
        return out;
    }

    /** A room round a spot for one called up outside a lair: 12 blocks each way, its floor to 8 above. */
    static int[] around(BlockPos at) {
        int floor = at.getY() - 1;
        return new int[] {at.getX() - 12, floor, at.getZ() - 12, at.getX() + 12, floor + 8, at.getZ() + 12};
    }

    @Override
    public Component title() {
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN)
            return Component.translatable("boss.relicforge.strange.rerun", Component.translatable("entity.relicforge.department_head." + sheet().role(), number));
        if (strange != null) return Component.translatable("boss.relicforge.strange." + strange.id());
        if (acting != null) return Component.literal(titleText());
        return Component.translatable("entity.relicforge.department_head." + sheet().role(), number);
    }

    /** The title as the provenance line on its relics keeps it. */
    public String titleText() {
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.UNDERSTUDY) return "the Understudy";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE) return "the Committee";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.VACANCY) return "the Vacancy";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.FLOOR_PLAN) return "the Floor Plan";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.NIGHT_SHIFT) return "the Night Shift";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LIFT_OPERATOR) return "the Lift Operator";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LOST_AND_FOUND) return "the Lost and Found";
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN) return "the Rerun of " + String.format(java.util.Locale.ROOT, sheet().title(), number);
        if (acting != null) return com.jams.relicforge.core.backrooms.boss.ActingHead.title(acting);
        return String.format(java.util.Locale.ROOT, sheet().title(), number);
    }

    /** Secrets step 5: its Acting Head roll, or null. */
    @Nullable
    public com.jams.relicforge.core.backrooms.boss.ActingHead.Roll acting() {
        return acting;
    }

    /**
     * The rank its relics roll at: its sheet's, and on an Off-Plan floor a chance (2% a floor, at most 60%) of one rank
     * better, rolled once for each relic.
     */
    com.jams.relicforge.core.relic.Rarity relicRank(double roll) {
        com.jams.relicforge.core.relic.Rarity r = sheet().relic();
        return depth > 0 && roll < Math.min(0.6, depth * 0.02) ? r.promoted() : r;
    }

    public List<String> parts() {
        return List.copyOf(parts);
    }

    // --- body and numbers ------------------------------------------------------------------------

    /** A Mutant's body (from the lair's seed) wearing the level's fittings. */
    @Override
    protected BodyGenome rollBody(BodyPool pool, long ignored) {
        // SB3: the Understudy is a bare mannequin, a size up from the Floorwalker's.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.UNDERSTUDY) {
            BodyGenome m = BossBodies.puppet(pool, seed);
            return new BodyGenome(m.seed(), m.plan(), m.torso(), m.segments(), m.head(), m.armL(), m.armR(), m.legL(), m.legR(),
                    m.growths(), m.skin(), m.gait(), m.quirks(), 1.25, m.tint(), m.fixtures());
        }
        // Strange side SB0, MISFILED: it wears another level's Head's body over its own moves (the parts stay its own).
        if (acting != null && acting.quirk() == com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.MISFILED && BossSheet.of(acting.stolen()) != null) {
            BossSheet looks = BossSheet.of(acting.stolen());
            return BossBodies.roll(pool, looks, looks.startParts(seed), rolls++ == 0 ? seed : Seeds.combine(seed, rolls)).body();
        }
        // A lair's boss is the same each time; a reroll (it didn't fit where it rose) takes the next body.
        BossBodies.Rolled r = BossBodies.roll(pool, sheet(), parts, rolls++ == 0 ? seed : Seeds.combine(seed, rolls));
        parts.clear();
        parts.addAll(r.parts());
        BodyGenome g = r.body();
        // SB8: the Rerun is the Head as it was, washed out cold, like a negative.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN && g != null)
            g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                    g.growths(), g.skin(), g.gait(), g.quirks(), g.scale(), com.jams.relicforge.core.backrooms.boss.StrangeBosses.RERUN_TINT, g.fixtures());
        // SB4: the Night Shift's night body is the Head at night.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.NIGHT_SHIFT && isNight && g != null)
            g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                    g.growths(), g.skin(), g.gait(), g.quirks(), g.scale(), com.jams.relicforge.core.backrooms.boss.StrangeBosses.NIGHT_TINT, g.fixtures());
        // SB5: the Floor Plan is drawn in chalk.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.FLOOR_PLAN && g != null)
            g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                    g.growths(), g.skin(), g.gait(), g.quirks(), g.scale(), com.jams.relicforge.core.backrooms.boss.StrangeBosses.CHALK_TINT, g.fixtures());
        // Plan 3: the Head of Security is plating over a frame, nothing grown on it.
        if (sheet() == BossSheet.RESEARCH_FLOOR && g != null)
            g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                    List.of(), g.skin(), "stutter", List.of(), g.scale(), g.tint(), g.fixtures());
        return g;
    }

    /** Its level's health and attack ladder (design section 5) in place of the Mutant's. */
    @Override
    protected BodyStats computeStats(BodyPool pool, BodyGenome g, BodyAssembly.Assembled a) {
        BodyStats s = super.computeStats(pool, g, a);
        BossSheet sheet = sheet();
        double health = s.health() * sheet.health() / Mutant.BASE_HEALTH;
        if (acting != null && acting.quirk() == com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.OVERTIME) health *= 1.15;
        return new BodyStats(health, s.speed(), s.armor(), s.attack() * sheet.attackScale(), s.knockbackResistance(),
                s.followRange(), s.affinity(), s.width(), s.height(), s.eyeHeight(), s.moves());
    }

    // --- relics ----------------------------------------------------------------------------------

    @Override
    protected List<Rarity> startRelics() {
        return List.of(relicRank(getRandom().nextDouble()), relicRank(getRandom().nextDouble()));
    }

    /** Nothing awakens in it: it changes by taking from the room. */
    @Override
    protected Rarity awakens(int stage) {
        return null;
    }

    @Override
    protected RelicGenome rollRelic(Rarity rarity, long seed, BodyStats s) {
        return roll(rarity, seed, s.affinity());
    }

    /** A relic of its level's provenance (at least one of the level's own entries on it); an Acting Head's, any it covers. */
    RelicGenome roll(Rarity rarity, long seed, Set<String> affinity) {
        String origin = sheet().origin();
        if (acting != null) {
            List<String> levels = acting.levels();
            BossSheet s = BossSheet.of(levels.get(Math.floorMod(seed, levels.size())));
            if (s != null) origin = s.origin();
        }
        // Strange side step 3 (X9A): an Acting Head from the Misfiled floors down gives the Off-Plan's odd stock half the time.
        if (depth >= com.jams.relicforge.core.backrooms.OffPlanLevel.MISFILED && new com.jams.relicforge.core.random.SeededRandom(seed).fork("off_plan").chance(0.5))
            origin = com.jams.relicforge.core.axis.Provenance.OFF_PLAN;
        return RelicContent.generator().generate(rarity, seed, affinity, origin);
    }

    @Override
    protected boolean usableRelic(RelicGenome g) {
        return BearerService.usable(this, g);
    }

    // --- changing: it takes from the room ---------------------------------------------------------

    @Override
    protected BodyGenome mutateBody(BodyPool pool, BodyGenome g, long seed, int stage) {
        List<String> has = new ArrayList<>(parts);
        for (int tries = 0; tries < 4; tries++) {
            String p = acting != null ? com.jams.relicforge.core.backrooms.boss.ActingHead.pull(acting, has, stage) : sheet().pull(has, stage);
            if (p == null) break;
            BodyGenome next = BossBodies.wear(pool, g, p, Seeds.combine(seed, Seeds.ofString(p)));
            if (next != null) {
                parts.add(p);
                return next;
            }
            has.add(p);   // can't wear it: try the next
        }
        return g;
    }

    /** The fittings it just put on come off the walls and ceiling: those blocks are gone until the room shuffles. */
    @Override
    protected void afterMutate(ServerLevel sl, int stage) {
        String part = parts.isEmpty() ? "" : parts.get(parts.size() - 1);
        pull(sl, part);
        room().onStage(this, sl, stage);
        roomGap = Math.min(roomGap, 40);
        com.jams.relicforge.backrooms.BossLairs.staged(sl, lair, this, stage);   // S20: the staff exit
        // Strange side SB0, ARENA_FLIP: at its second stage the room turns over.
        if (acting != null && acting.quirk() == com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.ARENA_FLIP && !flipped && !twinChild && stage >= 1) flip(sl, true);
    }

    private void pull(ServerLevel sl, String part) {
        int[] a = arena;
        if (a == null) return;
        PlacedBlocks placed = PlacedBlocks.get(sl);
        LentBlocks lent = LentBlocks.get(sl);
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++) {
                    p.set(x, y, z);
                    if (!sl.isLoaded(p)) continue;
                    BlockState s = sl.getBlockState(p);
                    if (!room().madeOf(part, sl, p, s) || placed.placed(p) || lent.lent(p) || sl.getBlockEntity(p) != null) continue;
                    found.add(p.immutable());
                }
        // The nearest go first, so the stripped patch spreads out from where it stands.
        found.sort((u, v) -> Double.compare(u.distToCenterSqr(position()), v.distToCenterSqr(position())));
        Vec3 to = position().add(0, getBbHeight() * 0.6, 0);
        for (int i = 0; i < Math.min(PULL_MOST, found.size()); i++) {
            BlockPos at = found.get(i);
            BlockState s = sl.getBlockState(at);
            sl.setBlock(at, room().stripped(sl, at, s), Block.UPDATE_ALL);
            Vec3 from = Vec3.atCenterOf(at);
            BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, s);
            for (int k = 0; k <= 8; k++) {
                Vec3 q = from.lerp(to, k / 8.0);
                sl.sendParticles(bits, q.x, q.y, q.z, 2, 0.15, 0.15, 0.15, 0);
            }
        }
        if (!found.isEmpty()) sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.4f, 0.6f);
    }

    /**
     * rf282: a lesser Facsimile it raises out of the room at {@code at} (the Attendant's parked cars unfolding): like
     * the ones it sheds as it changes, it hunts with it, dies with it and drops nothing. Null if it can't be made.
     */
    @Nullable
    public Facsimile lesser(ServerLevel sl, Vec3 at) {
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return null;
        return lesser(sl, at, shedBody(pool, getRandom().nextLong()));
    }

    /** rf289: as {@link #lesser(ServerLevel, Vec3)}, in a body of its own choosing (the Floorwalker's mannequins). */
    @Nullable
    public Facsimile lesser(ServerLevel sl, Vec3 at, BodyGenome g) {
        Facsimile child = ModEntities.FACSIMILE.get().create(sl);
        if (child == null) return null;
        List<String> quirks = new ArrayList<>();
        for (String q : g.quirks()) if (Mutant.QUIRKS.contains(q)) quirks.add(q);
        g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                g.growths(), g.skin(), g.gait(), List.copyOf(quirks), g.scale(), g.tint(), g.fixtures());
        child.becomeShed(this, g);
        RelicBearer.get(child).ifPresent(RelicBearer::markRolled);
        child.moveTo(at.x, at.y, at.z, getRandom().nextFloat() * 360, 0);
        if (getTarget() != null) child.setTarget(getTarget());
        sl.addFreshEntity(child);
        return child;
    }

    /**
     * rf289: hung head down from the ceiling (the Floorwalker's knot on its track) or not: the client draws it upside
     * down under the ceiling, and it doesn't fall. Its room moves carry it about up there.
     */
    public void hang(boolean on) {
        if (clinging() != on) flag(CLINGING, on);
        if (isNoGravity() != on) setNoGravity(on);
    }

    // --- the room moves ---------------------------------------------------------------------------

    /**
     * rf290: whether it stands on this fluid as on a floor: water, while its room moves say so (the Lifeguard; Jams: it
     * walks on the pool rather than swimming, which its walking body can't animate).
     */
    @Override
    public boolean canStandOnFluid(net.minecraft.world.level.material.FluidState fluid) {
        return fluid.is(net.minecraft.tags.FluidTags.WATER) && !level().isClientSide && room().walksOnWater(this)
                || super.canStandOnFluid(fluid);
    }

    /**
     * rf290: walking on the water, as a strider walks on lava: under the surface it rises to it, on it it stands, and it
     * paths over the water as over a floor (whatever navigation its body last set up, see Facsimile.tickMobility).
     */
    private void walkOnWater() {
        if (!(navigation instanceof com.jams.relicforge.entity.boss.WaterWalkNavigation)) {
            navigation = new com.jams.relicforge.entity.boss.WaterWalkNavigation(this, level());
            setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.WATER, 0);
            setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.WATER_BORDER, 0);
        }
        if (!isInWater()) return;
        if (net.minecraft.world.phys.shapes.CollisionContext.of(this).isAbove(net.minecraft.world.level.block.LiquidBlock.STABLE_SHAPE, blockPosition(), true)
                && !level().getFluidState(blockPosition().above()).is(net.minecraft.tags.FluidTags.WATER)) {
            setOnGround(true);
        } else {
            setDeltaMovement(getDeltaMovement().scale(0.5).add(0, 0.08, 0));
        }
    }

    public RoomMoves room() {
        if (acting == null) return RoomMoves.of(level);
        if (actingRoom == null) actingRoom = new com.jams.relicforge.entity.boss.ActingRoom(acting);
        return actingRoom;
    }

    /** rf282: what its level's room moves keep on it from tick to tick (a level's RoomMoves is one for every boss). Saved. */
    public CompoundTag roomData() {
        return roomData;
    }

    /** rf282: a word after its name on the boss bar (the Foreman's pressure gauge), or null for its name alone. */
    public void barNote(@Nullable Component note) {
        bossEvent().setName(note == null ? getDisplayName() : getDisplayName().copy().append(" ").append(note));
    }

    /** rf282: a lesser Facsimile stood up at {@code at} to fight for it (the Foreman's Batch); it dies with it. */
    @Nullable
    public Facsimile brood(ServerLevel sl, Vec3 at) {
        return shedAt(sl, at);
    }

    /** rf282: how many of the Facsimiles it has shed or stood up are still about. */
    public int broodAlive(ServerLevel sl) {
        return shedsAlive(sl);
    }

    /** The room it fights in, inclusive: x0, y0 (the floor), z0, x1, y1 (the ceiling), z1; or null. */
    @Nullable
    public int[] arena() {
        return arena;
    }

    /**
     * rf282: who its room moves leave alone: itself, the other Department Heads, the lesser Facsimiles it (or another
     * Head) shed or stood up, and whatever its team makes an ally. Every boss area hit asks this.
     */
    public boolean spares(net.minecraft.world.entity.Entity e) {
        if (e == this || e instanceof DepartmentHead) return true;
        if (e instanceof Facsimile f && f.parentId() != null && (f.parentId().equals(getUUID())
                || level() instanceof ServerLevel sl && sl.getEntity(f.parentId()) instanceof DepartmentHead)) return true;
        return isAlliedTo(e);
    }

    /** rf291: only what its room lets it sense is a target (the Archivist hears; the rest see as any Facsimile does). */
    @Override
    public boolean canAttack(LivingEntity target) {
        return super.canAttack(target) && (level().isClientSide || room().senses(this, target)
                && (target == getTarget() || inRoom(target, OUTSIDE)));   // (package 10: nobody new from outside its room)
    }

    /** Polish package 10: whether {@code e} is in its room, or within {@code margin} blocks of it (always, with no room). */
    @Override
    public boolean inRoom(net.minecraft.world.entity.Entity e, double margin) {
        int[] a = arena;
        if (a == null) return true;
        return e.getX() >= a[0] - margin && e.getX() <= a[3] + 1 + margin && e.getZ() >= a[2] - margin
                && e.getZ() <= a[5] + 1 + margin && e.getY() >= a[1] - margin && e.getY() <= a[4] + 1 + margin;
    }

    public Set<String> roomMoves() {
        return acting != null ? com.jams.relicforge.core.backrooms.boss.ActingHead.moves(acting, parts) : sheet().moves(parts);
    }

    /** rf485: how it reads the fight it's in (rf489: the shared reader, fight.BossFights). */
    public com.jams.relicforge.fight.BossFight fight() {
        return java.util.Objects.requireNonNull(com.jams.relicforge.fight.BossFights.of(this));
    }

    // rf489: what it tells the shared fight reader beyond a Mutant's lines: its room, its moves, its sheet's pace.

    @Override
    public boolean fighting(net.minecraft.world.entity.Entity e) {
        return inRoom(e, 2);
    }

    @Override
    public boolean freeToAnswer() {
        return roomMove == null && move() == null;
    }

    @Override
    public double paceSeconds() {
        return com.jams.relicforge.core.fight.FightRead.paceSeconds(sheet().health());
    }

    // --- rf293: for /relicforge backrooms boss info|move|kill --------------------------------------

    /** Its lair's region and epoch (BossLairs), or null when it was called up some other way. */
    @Nullable
    public int[] lair() {
        return lair;
    }

    /** Its room move now, for a test line: the one it's telling, else how long till it may pick the next. */
    public String roomState() {
        return roomMove != null ? roomMove + " (lands in " + roomTicks + " ticks)"
                : "none (next in " + Math.max(0, roomGap) + " ticks" + (lastMove != null ? ", last " + lastMove : "") + ")";
    }

    /**
     * rf293: starts {@code move} now against {@code target}, its tell first, as {@link #aiStep} starts one it picks (it
     * skips the move's {@code ready} check). False if it's busy rising, changing or already telling one.
     */
    public boolean startRoomMove(String move, LivingEntity target) {
        if (!(level() instanceof ServerLevel sl) || emerging() || mutating() || isMount() || roomMove != null) return false;
        setTarget(target);
        roomMove = move;
        roomTicks = room().tellTicks(move);
        room().startTell(this, sl, move);
        com.jams.relicforge.rite.MimicryService.witnessHead(this, sheet().level(), sheet().role(), move); // rf443
        return true;
    }

    /** rf293: killed as if {@code by} dealt it all its remaining health (their relic, badge, materials: the real loot). */
    public void killFor(ServerPlayer by) {
        if (isDeadOrDying()) return;
        damage.merge(by.getUUID(), Math.max(1f, getHealth()), Float::sum);
        setLastHurtByPlayer(by);
        setHealth(0);
        die(damageSources().playerAttack(by));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel sl)) return;
        if (tickCount % 10 == 0) bar(sl);
        if (emerging() || mutating() || isMount()) return;
        if (room().walksOnWater(this)) walkOnWater();
        if (tickCount % 20 == 0 && lair != null) BossLairs.seen(sl, lair, this);
        if (tickCount % 20 == 0 && watchEmpty(sl)) return;
        if (com.jams.relicforge.fight.BossFights.busy(this)) return;   // rf485: an answer being told: its room waits
        if (twinChild) return;   // strange side: the second twin only fights; the first keeps the room
        if (chair != null && tickCount % 20 == 0) {
            // A Committee member or a night body with no Head to sit with any more goes.
            orphanFor = sl.getEntity(chair) instanceof DepartmentHead d && d.isAlive() ? 0 : orphanFor + 20;
            if (orphanFor >= 200) {
                discard();
                return;
            }
        }
        if (flipped) ceilingWalk(sl);
        if (ownRoom()) room().tick(this, sl);
        LivingEntity target = getTarget();
        boolean fighting = target != null && target.isAlive();
        // Kited out of its room: it lets them go after a moment and goes home, rather than chasing them out of it.
        if (fighting && !inRoom(target, OUTSIDE)) {
            if (++kiteFor >= KITE_TICKS) {
                setTarget(null);
                fighting = false;
                goHome();
            }
        } else {
            kiteFor = 0;
        }
        if (!fighting) {
            if (liftOperator != null) liftOperator.rest();   // SB6: out of the shaft, back in its car
            leash(sl);
            roomMove = null;
            return;
        }
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.NIGHT_SHIFT && chair == null) {
            if (nightShift == null) nightShift = new com.jams.relicforge.strange.NightShift(this);
            nightShift.tick(sl);
            if (!isAlive()) return;
        }
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LOST_AND_FOUND) {
            if (clutter == null) clutter = new com.jams.relicforge.strange.Clutter(this);
            List<ServerPlayer> in = new ArrayList<>();
            for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && inRoom(p, 0)) in.add(p);
            clutter.tick(sl, in);
        }
        if (!ownRoom()) {
            strangeTick(sl, target);
            return;
        }
        if (roomMove != null) {
            if (--roomTicks <= 0) {
                room().land(this, sl, roomMove, target);
                if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN) strikeOutlines(sl);
                com.jams.relicforge.secret.SealSites.landed(this, roomMove);   // secrets: a Head's weakness
                lastMove = roomMove;
                roomMove = null;
                // Secrets step 5, ECHO: the same move again, its own tell first, straight after (once).
                if (acting != null && acting.quirk() == com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.ECHO && !echoing
                        && room().ready(this, lastMove, target)) {
                    echoing = true;
                    roomMove = lastMove;
                    roomTicks = room().tellTicks(roomMove);
                    room().startTell(this, sl, roomMove);
                    if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN) outline(sl);
                    return;
                }
                echoing = false;
                int gap = GAP_MIN + getRandom().nextInt(GAP_MAX - GAP_MIN + 1);
                if (acting != null && acting.quirk() == com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.OVERTIME) gap /= 2;
                roomGap = (int) (gap * (1 - 0.25 * stage()));
            } else {
                getNavigation().stop();
                room().tell(this, sl, roomMove);
                if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN && tickCount % 4 == 0) drawOutlines(sl);
            }
            return;
        }
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE) {
            if (chair == null) committee(sl, target);   // the Chair calls the vote; the members only move when it carries
            return;
        }
        if (--roomGap > 0 || move() != null) return;
        List<String> moves = new ArrayList<>();
        for (String m : roomMoves()) if (room().ready(this, m, target)) moves.add(m);
        if (moves.size() > 1 && lastMove != null) moves.remove(lastMove);
        if (moves.isEmpty()) return;
        roomMove = moves.get(getRandom().nextInt(moves.size()));
        roomTicks = room().tellTicks(roomMove);
        room().startTell(this, sl, roomMove);
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN) outline(sl);
        com.jams.relicforge.rite.MimicryService.witnessHead(this, sheet().level(), sheet().role(), roomMove); // rf443
    }

    /** Back towards its lair if it has wandered off (or out of its room) with nobody to fight; put back if it's far gone. */
    private void leash(ServerLevel sl) {
        if (home == null || tickCount % 20 != 0) return;
        double d = Math.sqrt(home.distToCenterSqr(position()));
        if (d > LEASH_HARD) teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        else if (d > LEASH || !inRoom(this, 0)) goHome();
    }

    private void goHome() {
        if (home != null) getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.0);
    }

    // --- polish package 10: resets, its bar, its voice --------------------------------------------

    /** Whether anyone is in its room (or at its door): a living player, creative too (a tester watching it). */
    private boolean anyoneIn(ServerLevel sl) {
        for (ServerPlayer p : sl.players()) {
            if (p.isAlive() && !p.isSpectator() && inRoom(p, BAR_MARGIN)) return true;
        }
        return false;
    }

    /**
     * Every second: whether its room has stood empty long enough after a fight to reset it (as a Crucible resets its
     * Hegemon). True if it reset this tick.
     */
    private boolean watchEmpty(ServerLevel sl) {
        if (anyoneIn(sl)) {
            emptyFor = 0;
            return false;
        }
        emptyFor += 20;
        if (emptyFor < RESET_AFTER || !wounded()) return false;
        reset(sl);
        return true;
    }

    /** The health at the top of the stage it's on: full before it first changes, then each threshold's share. */
    private float stageTop() {
        int st = stage();
        return (float) (getMaxHealth() * (st <= 0 ? 1 : Mutant.THRESHOLDS[Math.min(st, Mutant.THRESHOLDS.length) - 1]));
    }

    private boolean wounded() {
        return !damage.isEmpty() || getHealth() < stageTop() - 0.5f;
    }

    /**
     * Everyone who fought it fell or left: it settles back to the top of the stage it's on (the fittings it took stay
     * taken), forgets who hurt it, its adds and its room's tricks are cleared away, and it goes home.
     */
    private void reset(ServerLevel sl) {
        fight().end(sl, "reset", damage);   // rf485: the report, and it forgets the fight
        if (flipped) flip(sl, false);   // strange side: the room the right way up again
        for (DepartmentHead m : members(sl)) m.discard();   // SB2: the members go; a new sitting is called next time
        committee.clear();
        clearCards();
        restoreOwn();
        if (vacancy != null) vacancy.clear();
        vacancy = null;   // SB1: put up again from the stage it settles on
        if (floorPlan != null) floorPlan.clear(sl);
        if (liftOperator != null) liftOperator.rest();
        if (clutter != null) clutter.clear(sl, false);
        clutter = null;
        if (nightShift != null) nightShift.clear(sl);
        if (night != null && sl.getEntity(night) instanceof DepartmentHead n) n.discard();
        night = null;
        recent.clear();
        learnIn = com.jams.relicforge.core.backrooms.boss.StrangeBosses.LEARN_TICKS;
        com.jams.relicforge.backrooms.BossLairs.reset(sl, lair);   // S20: the doors open again
        setTarget(null);
        roomMove = null;
        roomGap = 100;
        kiteFor = 0;
        damage.clear();
        clearSheds(sl);
        // The lesser ones its room stood up (cars, mannequins) aren't in its sheds: everything that hunts for it goes.
        AABB box = arena != null ? new AABB(arena[0], arena[1], arena[2], arena[3] + 1, arena[4] + 1, arena[5] + 1).inflate(8)
                : getBoundingBox().inflate(24);
        for (Facsimile f : sl.getEntitiesOfClass(Facsimile.class, box)) {
            if (f != this && getUUID().equals(f.parentId())) f.discard();
        }
        room().gone(this, sl);
        removeAllEffects();
        clearFire();
        setHealth(Math.max(getHealth(), stageTop()));
        bossEvent().setProgress(getHealth() / Math.max(1f, getMaxHealth()));
        goHome();
    }

    @Override
    protected boolean barByTracking() {
        return false;
    }

    /** Its bar shows to who's in its room (and whoever it's fighting), not to everyone tracking it. */
    private void bar(ServerLevel sl) {
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE && chair == null && isAlive()) bossEvent().setProgress(committeeHealth(sl));
        if (!isAlive() || twinChild || chair != null) {
            bossEvent().removeAllPlayers();
            return;
        }
        LivingEntity target = getTarget();
        List<ServerPlayer> in = new ArrayList<>();
        for (ServerPlayer p : sl.players()) {
            if (!p.isAlive() || p.isSpectator()) continue;
            if (inRoom(p, BAR_MARGIN) && p.distanceToSqr(this) < 96 * 96 || p == target) in.add(p);
        }
        for (ServerPlayer p : in) if (!bossEvent().getPlayers().contains(p)) bossEvent().addPlayer(p);
        for (ServerPlayer p : List.copyOf(bossEvent().getPlayers())) if (!in.contains(p)) bossEvent().removePlayer(p);
    }

    /** Its own voice over the Mutant's growl: a level's character (the Custodian's bucket, the Foreman's blaze...). */
    private void voice(String kind, float volume) {
        if (level().isClientSide() || isSilent()) return;
        String role = sheet().role();
        float pitch = 0.92f + (float) ((seed >>> 11) & 255) / 255f * 0.16f;
        say(com.jams.relicforge.registry.ModSounds.headVoice(role, kind), volume, pitch * (0.95f + getRandom().nextFloat() * 0.1f));
        voiceLater.add(new Object[] {3 + getRandom().nextInt(3), com.jams.relicforge.registry.ModSounds.headVoice(role, kind + "_layer"), volume * 0.8f, pitch});
    }

    private void say(@Nullable net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        if (sound != null) level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) return;
        if (tickCount % 4 == 0) archivistMark((ServerLevel) level());
        if (voiceLater.isEmpty()) return;
        for (java.util.Iterator<Object[]> it = voiceLater.iterator(); it.hasNext(); ) {
            Object[] v = it.next();
            int left = (Integer) v[0] - 1;
            if (left > 0) {
                v[0] = left;
                continue;
            }
            it.remove();
            say((net.minecraft.sounds.SoundEvent) v[1], (Float) v[2], (Float) v[3]);
        }
    }

    /** The Archivist's seal-blue: its mark on the Library's clerks once it's cured. */
    private static final DustParticleOptions MARK = new DustParticleOptions(new org.joml.Vector3f(0.37f, 0.69f, 1f), 1.2f);

    /**
     * rf423 (design 7.3): once the Archivist is cured its clerks carry its mark, a slow ring of its seal turning over
     * their heads, and their bar takes its colour.
     */
    private void archivistMark(ServerLevel sl) {
        boolean cured = com.jams.relicforge.archivist.Cured.is(sl.getServer());
        BossEvent.BossBarColor want = cured ? BossEvent.BossBarColor.BLUE : BossEvent.BossBarColor.YELLOW;
        if (bossEvent().getColor() != want) bossEvent().setColor(want);
        if (!cured || !isAlive()) return;
        double r = Math.max(0.6, getBbWidth() * 0.45), y = getY() + getBbHeight() + 0.5, turn = tickCount * 0.05;
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2;
            sl.sendParticles(MARK, getX() + Math.cos(a) * r, y, getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    @Override
    public void playAmbientSound() {
        super.playAmbientSound();
        if (!stilled()) voice("ambient", 2.0f);
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        super.playHurtSound(source);
        voice("hurt", 1.8f);
    }

    /** Blows from well outside its room don't land: it can't be whittled down from somewhere it can't follow. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide() && room().immuneTo(this, source)) return false;   // rf466
        // Strange side SB1: there's nobody there to hit; only its lights going out hurt it.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.VACANCY && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        // Strange side SB6: only while the counterweight goes through the car.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LIFT_OPERATOR && !level().isClientSide() && liftOperator != null && !liftOperator.passing()
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        // Strange side SB5: only inside a room it has closed, from inside it; otherwise the blow goes through chalk.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.FLOOR_PLAN && level() instanceof ServerLevel fsl && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (floorPlan == null || !floorPlan.hits(source.getEntity()))) {
            if (tickCount - refusedAt > 10) {
                refusedAt = tickCount;
                fsl.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + getBbHeight() / 2, getZ(), 16, 0.3, 0.5, 0.3, 0.01);
                fsl.playSound(null, getX(), getY() + getBbHeight() / 2, getZ(), SoundEvents.BRUSH_GENERIC, SoundSource.HOSTILE, 1.0f, 1.5f);
            }
            return false;
        }
        // Strange side SB0, TWINS: a blow only lands while somebody has their eye on the other one.
        if (level() instanceof ServerLevel sl && twin != null && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            DepartmentHead o = twin();
            if (o != null && o.isAlive() && !watched(sl, o)) {
                if (tickCount - refusedAt > 10) {
                    refusedAt = tickCount;
                    sl.playSound(null, getX(), getY() + getBbHeight() / 2, getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 0.9f, 0.6f);
                }
                return false;
            }
        }
        if (!level().isClientSide() && source.getEntity() instanceof Player p && !p.isCreative() && !inRoom(p, OUTSIDE)
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            if (p instanceof ServerPlayer sp && tickCount % 10 == 0) {
                sp.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.out_of_room", getDisplayName()), true);
            }
            return false;
        }
        return super.hurt(source, amount);
    }

    @Override
    public int getExperienceReward() {
        return twinChild || chair != null ? 0 : super.getExperienceReward();
    }

    // --- strange side step 4b: the strange bosses ------------------------------------------------------

    /** As {@link #summon(ServerLevel, Vec3, BossSheet, long, int[], int[], Player, com.jams.relicforge.core.backrooms.boss.ActingHead.Roll, int)}, playing {@code kind}. */
    @Nullable
    public static DepartmentHead summonStrange(ServerLevel sl, Vec3 at, BossSheet sheet, long seed, @Nullable int[] arena, @Nullable Player target,
                                               com.jams.relicforge.core.backrooms.boss.ActingHead.Roll acting, int depth, com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind kind) {
        nextStrange = kind;
        try {
            return summon(sl, at, sheet, seed, arena, null, target, acting, depth);
        } finally {
            nextStrange = null;
        }
    }

    @Nullable
    public com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind strange() {
        return strange;
    }

    /** Whether it fights with its level's room moves (a Head, an Acting Head, the Rerun). */
    private boolean ownRoom() {
        return strange == null || strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.RERUN || strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE
                || strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.NIGHT_SHIFT || strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LOST_AND_FOUND;
    }

    /** SB8: where the move will land, drawn first: a faint ring round everyone in its room as its tell starts. */
    private final List<Vec3> outlines = new ArrayList<>();

    private void outline(ServerLevel sl) {
        outlines.clear();
        for (ServerPlayer p : sl.players()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && inRoom(p, BAR_MARGIN)) outlines.add(p.position());
        }
        drawOutlines(sl);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.4f, 0.5f);
    }

    private static final DustParticleOptions OUTLINE = new DustParticleOptions(new org.joml.Vector3f(0.85f, 0.9f, 1f), 0.9f);

    private void drawOutlines(ServerLevel sl) {
        double r = com.jams.relicforge.core.backrooms.boss.StrangeBosses.OUTLINE_RADIUS;
        for (Vec3 o : outlines) {
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2 * i / 16 + tickCount * 0.02;
                sl.sendParticles(OUTLINE, o.x + Math.cos(a) * r, o.y + 0.1, o.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
        }
    }

    /** SB8: as the move lands, whoever is still standing in an outline takes the hit it drew. */
    private void strikeOutlines(ServerLevel sl) {
        double r2 = com.jams.relicforge.core.backrooms.boss.StrangeBosses.OUTLINE_RADIUS * com.jams.relicforge.core.backrooms.boss.StrangeBosses.OUTLINE_RADIUS;
        for (ServerPlayer p : sl.players()) {
            if (!p.isAlive() || p.isSpectator()) continue;
            for (Vec3 o : outlines) {
                double dx = p.getX() - o.x, dz = p.getZ() - o.z;
                if (dx * dx + dz * dz > r2 || Math.abs(p.getY() - o.y) > 3) continue;
                p.invulnerableTime = 0;
                p.hurt(damageSources().mobAttack(this), (float) (getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * com.jams.relicforge.core.backrooms.boss.StrangeBosses.OUTLINE_SHARE));
                break;
            }
        }
        for (Vec3 o : outlines) sl.sendParticles(ParticleTypes.SWEEP_ATTACK, o.x, o.y + 0.5, o.z, 3, 0.8, 0.2, 0.8, 0);
        outlines.clear();
    }

    // SB2, the Committee.

    /** The Chair's living members (not itself). */
    private List<DepartmentHead> members(ServerLevel sl) {
        List<DepartmentHead> out = new ArrayList<>();
        for (UUID u : committee) if (sl.getEntity(u) instanceof DepartmentHead d && d.isAlive()) out.add(d);
        return out;
    }

    /** The bar: everyone at the table's health together. */
    private float committeeHealth(ServerLevel sl) {
        double h = getHealth(), max = getMaxHealth();
        for (UUID u : committee) {
            if (sl.getEntity(u) instanceof DepartmentHead d) {
                max += d.getMaxHealth();
                if (d.isAlive()) h += d.getHealth();
            } else {
                max += getMaxHealth() * com.jams.relicforge.core.backrooms.boss.StrangeBosses.MEMBER_HEALTH;
            }
        }
        return (float) Math.max(0, Math.min(1, h / Math.max(1, max)));
    }

    /**
     * SB2: the Chair seats its committee as the fight starts (one seat per player in the room, three to five, each a
     * Head of a different level at a fraction of its health, in a row like a table), then calls a vote whenever nobody
     * is moving: each sitting member holds up the card of a move it could make, and the motion carried is made by the
     * one who proposed it. A Chair down to its last health abstains. Kill the right member and the vote turns.
     */
    private void committee(ServerLevel sl, LivingEntity target) {
        if (committee.isEmpty()) seat(sl, target);
        if (cardsFor > 0 && --cardsFor == 0) clearCards();
        List<DepartmentHead> sitting = new ArrayList<>(members(sl));
        if (getHealth() > 1.5f) sitting.add(0, this);
        for (DepartmentHead m : sitting) if (m.roomMove != null) return;   // a motion is being carried out
        if (--voteIn > 0) return;
        Map<Integer, String> votes = new HashMap<>();
        Map<Integer, Double> health = new HashMap<>();
        for (int i = 0; i < sitting.size(); i++) {
            DepartmentHead m = sitting.get(i);
            List<String> can = new ArrayList<>();
            for (String mv : m.roomMoves()) {
                if (!m.room().ready(m, mv, target)) continue;
                // Away from its own level's room, only a move that travels.
                if (!m.level.equals(level) && !com.jams.relicforge.core.backrooms.boss.ActingHead.travels(m.level, mv)) continue;
                can.add(mv);
            }
            if (can.isEmpty()) continue;
            String vote = can.get(getRandom().nextInt(can.size()));
            votes.put(i, vote);
            health.put(i, (double) m.getHealth());
            m.card(sl, vote);
        }
        voteIn = com.jams.relicforge.core.backrooms.boss.StrangeBosses.VOTE_GAP;
        String carried = com.jams.relicforge.core.backrooms.boss.StrangeBosses.carried(votes, health);
        if (carried == null) return;
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, 1.8f, 0.6f);
        for (var e : votes.entrySet()) {
            if (!e.getValue().equals(carried)) continue;
            DepartmentHead mover = sitting.get(e.getKey());
            if (mover.startRoomMove(carried, target)) {
                voteIn += mover.room().tellTicks(carried);
                break;
            }
        }
    }

    private void seat(ServerLevel sl, LivingEntity target) {
        int players = 0;
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && inRoom(p, BAR_MARGIN)) players++;
        int n = com.jams.relicforge.core.backrooms.boss.StrangeBosses.seats(players);
        List<String> levels = com.jams.relicforge.core.backrooms.boss.StrangeBosses.members(seed, level, n);
        double a = Math.toRadians(getYRot() + 90);
        for (int i = 0; i < levels.size(); i++) {
            BossSheet s = BossSheet.of(levels.get(i));
            if (s == null) continue;
            int side = i % 2 == 0 ? 1 : -1, step = i / 2 + 1;
            Vec3 at = position().add(Math.cos(a) * 2.5 * side * step, 0, Math.sin(a) * 2.5 * side * step);
            seating = true;
            DepartmentHead m;
            try {
                m = summonStrange(sl, at, s, Seeds.combine(seed, i + 1), arena, target instanceof Player pl ? pl : null, null, depth,
                        com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE);
            } finally {
                seating = false;
            }
            if (m == null) continue;
            m.chair = getUUID();
            m.lair = null;
            var max = m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if (max != null) max.setBaseValue(getMaxHealth() * com.jams.relicforge.core.backrooms.boss.StrangeBosses.MEMBER_HEALTH);
            m.setHealth(m.getMaxHealth());
            if (target != null) m.setTarget(target);
            committee.add(m.getUUID());
        }
        voteIn = 60;
    }

    /** A member's card held up over its head: a block of the move's colour. */
    private void card(ServerLevel sl, String move) {
        clearCards();
        net.minecraft.world.level.block.Block[] wool = {net.minecraft.world.level.block.Blocks.WHITE_WOOL, net.minecraft.world.level.block.Blocks.ORANGE_WOOL,
                net.minecraft.world.level.block.Blocks.MAGENTA_WOOL, net.minecraft.world.level.block.Blocks.LIGHT_BLUE_WOOL, net.minecraft.world.level.block.Blocks.YELLOW_WOOL,
                net.minecraft.world.level.block.Blocks.LIME_WOOL, net.minecraft.world.level.block.Blocks.PINK_WOOL, net.minecraft.world.level.block.Blocks.GRAY_WOOL,
                net.minecraft.world.level.block.Blocks.LIGHT_GRAY_WOOL, net.minecraft.world.level.block.Blocks.CYAN_WOOL, net.minecraft.world.level.block.Blocks.PURPLE_WOOL,
                net.minecraft.world.level.block.Blocks.BLUE_WOOL, net.minecraft.world.level.block.Blocks.BROWN_WOOL, net.minecraft.world.level.block.Blocks.GREEN_WOOL,
                net.minecraft.world.level.block.Blocks.RED_WOOL, net.minecraft.world.level.block.Blocks.BLACK_WOOL};
        BlockState s = wool[com.jams.relicforge.core.backrooms.boss.StrangeBosses.card(move)].defaultBlockState();
        var d = com.jams.relicforge.cast.Props.box(sl, position(), s, 0.9f, 0.6f, 0.08f, (float) (getPassengersRidingOffset() - getBbHeight() - 0.4));
        if (d != null) {
            d.startRiding(this, true);
            cards.add(d);
        }
        cardsFor = com.jams.relicforge.core.backrooms.boss.StrangeBosses.CARDS_UP;
        // The Chair counts every member's card down with its own.
        if (chair != null && sl.getEntity(chair) instanceof DepartmentHead c) c.cardsFor = cardsFor;
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 1.0f, 1.2f);
    }

    private void clearCards() {
        for (var d : cards) com.jams.relicforge.cast.Props.remove(d);
        cards.clear();
        if (level() instanceof ServerLevel sl && chair == null) for (DepartmentHead m : members(sl)) {
            for (var d : m.cards) com.jams.relicforge.cast.Props.remove(d);
            m.cards.clear();
        }
    }

    /** A strange boss's part in the fight, in place of the room moves. */
    private void strangeTick(ServerLevel sl, LivingEntity target) {
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.UNDERSTUDY) understudy(sl);
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.VACANCY) {
            stashOwn();
            setInvisible(true);
            getNavigation().stop();
            vacancy().tick(sl);
        }
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LIFT_OPERATOR) {
            if (liftOperator == null) liftOperator = new com.jams.relicforge.strange.LiftOperator(this);
            liftOperator.tick(sl);
        }
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.FLOOR_PLAN) {
            if (floorPlan == null) floorPlan = new com.jams.relicforge.strange.FloorPlan(this);
            floorPlan.tick(sl);
        }
    }

    /** SB4: the day Head's night body, called up across the glass the first time it's asked for. */
    @Nullable
    public DepartmentHead nightBody(ServerLevel sl) {
        if (night != null && sl.getEntity(night) instanceof DepartmentHead n && n.isAlive()) return n;
        if (night != null && tickCount % 40 != 0) return null;   // gone: tried again now and then, not every tick
        int[] g = com.jams.relicforge.core.backrooms.boss.StrangeBosses.glass(arena);
        double[] m = com.jams.relicforge.core.backrooms.boss.StrangeBosses.mirror(g, getX(), getZ());
        Vec3 at = new Vec3(m[0], getY(), m[1]);
        for (int y = arena[1]; y < arena[4]; y++) {
            BlockPos b = BlockPos.containing(m[0], y, m[1]);
            if (sl.getBlockState(b).isAir() && sl.getBlockState(b.above()).isAir() && !sl.getBlockState(b.below()).isAir()) {
                at = Vec3.atBottomCenterOf(b);
                break;
            }
        }
        seating = true;
        makingNight = true;
        DepartmentHead n;
        try {
            n = summonStrange(sl, at, sheet(), seed, arena, getTarget() instanceof Player pl ? pl : null, acting, depth, strange);
        } finally {
            seating = false;
            makingNight = false;
        }
        if (n == null) return null;
        n.chair = getUUID();
        n.lair = null;
        var max = n.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (max != null) max.setBaseValue(getMaxHealth());
        n.setHealth(n.getMaxHealth());
        night = n.getUUID();
        return n;
    }

    /** SB4: a held wound comes due: off its health, to {@code by}'s share; held on its stage line as any blow is. */
    public void woundLands(ServerLevel sl, float amount, @Nullable UUID by) {
        float before = getHealth();
        double floor = com.jams.relicforge.strange.NightShift.floor(this);
        float after = (float) com.jams.relicforge.core.fight.FightRead.gate(before, before - amount, floor);
        if (by != null) damage.merge(by, before - after, Float::sum);
        if (after <= 0) {
            if (by != null && sl.getPlayerByUUID(by) instanceof ServerPlayer p) killFor(p);
            else {
                setHealth(0);
                die(damageSources().generic());
            }
            return;
        }
        setHealth(after);
    }

    /** SB1: the Vacancy's room, made the first time it's asked for (null for anything else). */
    @Nullable
    public com.jams.relicforge.strange.Vacancy vacancy() {
        if (strange != com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.VACANCY || isRemoved()) return null;
        if (vacancy == null) vacancy = new com.jams.relicforge.strange.Vacancy(this);
        return vacancy;
    }

    /** SB1: its relics put away (it is a room: it casts nothing), any it wakes later too; back for its loot. */
    private void stashOwn() {
        RelicBearer b = RelicBearer.get(this).orElse(null);
        if (b == null || b.count() == 0) return;
        if (ownRelics == null) ownRelics = new ListTag();
        for (int i = 0; i < b.count(); i++) ownRelics.add(b.relic(i).save(new CompoundTag()));
        b.clear();
        com.jams.relicforge.bearer.BearerEvents.armed(this, b);
    }

    /**
     * SB1: every fixture was out at once ({@code count} times now). The room loses a third of itself, shared among
     * {@code by} (who put lights out since the last); the last third ends it, for the last of them still here.
     */
    public void vacancyBlackout(ServerLevel sl, Set<UUID> by, int count) {
        float max = getMaxHealth();
        float to = (float) (max * (1 - (double) count / com.jams.relicforge.core.backrooms.boss.StrangeBosses.BLACKOUTS));
        float lost = Math.max(0, getHealth() - to);
        List<ServerPlayer> here = new ArrayList<>();
        for (UUID u : by) if (sl.getPlayerByUUID(u) instanceof ServerPlayer p) here.add(p);
        for (ServerPlayer p : here) damage.merge(p.getUUID(), lost / here.size(), Float::sum);
        if (count >= com.jams.relicforge.core.backrooms.boss.StrangeBosses.BLACKOUTS) {
            ServerPlayer last = here.isEmpty() ? null : here.get(here.size() - 1);
            if (last != null) {
                killFor(last);
                return;
            }
            setHealth(0);
            die(damageSources().generic());
            return;
        }
        setHealth(Math.max(1, Math.min(getHealth(), to - 0.5f)));
    }

    /** SB1: it's nowhere to be found to stand still and let its room fight; it never swings. */
    @Override
    public boolean stilled() {
        return super.stilled() || strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.VACANCY || strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LIFT_OPERATOR && isNoGravity();
    }

    /**
     * Strange side SB1/SB6: unseen, it's nowhere to be touched (the Vacancy, the Operator up its shaft): no crosshair on
     * it, no bumping into it. (Only the strange ones go unseen: the flag is what the client has to go on.)
     */
    @Override
    public boolean isPickable() {
        return super.isPickable() && !isInvisible();
    }

    @Override
    public boolean isPushable() {
        return super.isPushable() && !isInvisible();
    }

    @Override
    public boolean canBeCollidedWith() {
        return super.canBeCollidedWith() && !isInvisible();
    }

    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        return strange != com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.VACANCY && super.doHurtTarget(target);
    }

    /**
     * SB3: it starts bare (its own relics put away), and every {@link com.jams.relicforge.core.backrooms.boss.StrangeBosses#LEARN_TICKS}
     * it takes the part of whoever hurt it most since: a copy of the relic they have up. From its
     * {@link com.jams.relicforge.core.backrooms.boss.StrangeBosses#ENSEMBLE_STAGE} it takes everyone's who hurt it at once.
     * Spread the damage and it learns little; one carry and it plays them back.
     */
    private void understudy(ServerLevel sl) {
        RelicBearer b = RelicBearer.get(this).orElse(null);
        if (b == null) return;
        if (ownRelics == null) {
            ownRelics = new ListTag();
            for (int i = 0; i < b.count(); i++) ownRelics.add(b.relic(i).save(new CompoundTag()));
            b.clear();
            com.jams.relicforge.bearer.BearerEvents.armed(this, b);
        }
        if (--learnIn > 0) return;
        learnIn = com.jams.relicforge.core.backrooms.boss.StrangeBosses.LEARN_TICKS;
        List<Map.Entry<UUID, Float>> by = new ArrayList<>(recent.entrySet());
        recent.clear();
        by.sort((x, y) -> Float.compare(y.getValue(), x.getValue()));
        int take = stage() >= com.jams.relicforge.core.backrooms.boss.StrangeBosses.ENSEMBLE_STAGE
                ? com.jams.relicforge.core.backrooms.boss.StrangeBosses.MAX_PARTS : 1;
        List<RelicGenome> parts = new ArrayList<>();
        for (Map.Entry<UUID, Float> e : by) {
            if (parts.size() >= take) break;
            if (!(sl.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p) || !inRoom(p, OUTSIDE)) continue;
            RelicGenome g = upRelic(p);
            if (g != null && com.jams.relicforge.bearer.BearerService.usable(this, g)) parts.add(g);
        }
        if (parts.isEmpty()) return;
        b.clear();
        for (RelicGenome g : parts) b.add(com.jams.relicforge.item.RelicNbt.toStack(g));
        com.jams.relicforge.bearer.BearerEvents.armed(this, b);
        // The tell: a page turned, a mirror's shimmer, white motes off its blank face.
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.6f, 0.7f);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.2f, 0.8f);
        sl.sendParticles(ParticleTypes.END_ROD, getX(), getY() + getBbHeight() * 0.8, getZ(), 24, 0.4, 0.4, 0.4, 0.05);
    }

    /** The relic a player has up: the one selected, or else the first they can cast. */
    @Nullable
    private static RelicGenome upRelic(ServerPlayer p) {
        com.jams.relicforge.spatial.SpatialCore core = com.jams.relicforge.spatial.SpatialCore.get(p).orElse(null);
        if (core == null) return null;
        RelicGenome g = core.genome(core.selected());
        if (g != null && !g.isPassive() && !g.isReactive()) return g;
        for (int s = 0; s < com.jams.relicforge.spatial.SpatialCore.SEATS; s++) {
            g = core.genome(s);
            if (g != null && !g.isPassive() && !g.isReactive()) return g;
        }
        return null;
    }

    /** SB3: its own relics back in its hands (the copies gone). */
    private void restoreOwn() {
        if (ownRelics == null) return;
        RelicBearer b = RelicBearer.get(this).orElse(null);
        if (b == null) return;
        b.clear();
        for (Tag t : ownRelics) b.add(ItemStack.of((CompoundTag) t));
        ownRelics = null;
        com.jams.relicforge.bearer.BearerEvents.armed(this, b);
    }

    // --- strange side SB0: twins and the room turned over -------------------------------------------

    @Nullable
    private DepartmentHead twin() {
        return twin != null && level() instanceof ServerLevel sl && sl.getEntity(twin) instanceof DepartmentHead d ? d : null;
    }

    /** Whether a player in its room has {@code o} in view: looking at it, nothing in the way. */
    private boolean watched(ServerLevel sl, DepartmentHead o) {
        Vec3 c = o.getBoundingBox().getCenter();
        for (ServerPlayer p : sl.players()) {
            if (!p.isAlive() || p.isSpectator() || !inRoom(p, BAR_MARGIN)) continue;
            Vec3 to = c.subtract(p.getEyePosition());
            double d = to.length();
            if (d < 1.5) return true;
            double cone = Math.cos(Math.atan2(o.getBbWidth() * 0.6 + 0.6, d));
            if (p.getLookAngle().dot(to.scale(1 / d)) >= cone && p.hasLineOfSight(o)) return true;
        }
        return false;
    }

    /**
     * Turns its arena upside down ({@code over}) or back: every column mirrored floor for ceiling, blocks turned over
     * with it (slabs, stairs, lanterns); anything that holds things or stands two blocks tall, and fluids, stay where they
     * are. Mirroring twice puts it back as it was. Whoever is in it stays where they are, nudged up out of anything solid
     * that is now there; it goes up to the ceiling (the old floor) and hangs from it.
     */
    private void flip(ServerLevel sl, boolean over) {
        int[] a = arena;
        if (a == null || flipped == over) return;
        flipped = over;
        BlockPos.MutableBlockPos p0 = new BlockPos.MutableBlockPos(), p1 = new BlockPos.MutableBlockPos();
        for (int x = a[0]; x <= a[3]; x++)
            for (int z = a[2]; z <= a[5]; z++)
                for (int y0 = a[1], y1 = a[4]; y0 < y1; y0++, y1--) {
                    p0.set(x, y0, z);
                    p1.set(x, y1, z);
                    BlockState s0 = sl.getBlockState(p0), s1 = sl.getBlockState(p1);
                    if (!flips(s0) || !flips(s1) || s0 == s1 && turned(s0) == s0) continue;
                    sl.setBlock(p0, turned(s1), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    sl.setBlock(p1, turned(s0), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
        AABB box = new AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, e -> e != this && e.isAlive())) {
            for (int up = 0; up < 4 && !sl.noCollision(e); up++) e.teleportTo(e.getX(), Math.floor(e.getY()) + 1, e.getZ());
        }
        hang(over);
        if (over) {
            double top = a[4] - getBbHeight() - 0.02;
            if (sl.noCollision(this, getBoundingBox().move(0, top - getY(), 0))) teleportTo(getX(), top, getZ());
        }
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.6f, 0.4f);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.HOSTILE, 1.4f, 0.5f);
    }

    /** Plain blocks the flip may move: nothing with a block entity, no two-block things, no fluids. */
    private static boolean flips(BlockState s) {
        return !s.hasBlockEntity() && s.getFluidState().isEmpty()
                && !s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                && !s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART)
                && !(s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock);
    }

    /** {@code s} turned over (top for bottom). */
    private static BlockState turned(BlockState s) {
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF)) {
            var h = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF);
            s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF,
                    h == net.minecraft.world.level.block.state.properties.Half.TOP ? net.minecraft.world.level.block.state.properties.Half.BOTTOM
                            : net.minecraft.world.level.block.state.properties.Half.TOP);
        }
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE)) {
            var t = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE);
            if (t != net.minecraft.world.level.block.state.properties.SlabType.DOUBLE)
                s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE,
                        t == net.minecraft.world.level.block.state.properties.SlabType.TOP ? net.minecraft.world.level.block.state.properties.SlabType.BOTTOM
                                : net.minecraft.world.level.block.state.properties.SlabType.TOP);
        }
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE)) {
            var f = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE);
            if (f != net.minecraft.world.level.block.state.properties.AttachFace.WALL)
                s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE,
                        f == net.minecraft.world.level.block.state.properties.AttachFace.FLOOR ? net.minecraft.world.level.block.state.properties.AttachFace.CEILING
                                : net.minecraft.world.level.block.state.properties.AttachFace.FLOOR);
        }
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING))
            s = s.cycle(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING);
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)) {
            var d = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
            if (d.getAxis() == net.minecraft.core.Direction.Axis.Y)
                s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, d.getOpposite());
        }
        return s;
    }

    /** ARENA_FLIP: hanging from the old floor, it crawls along it over its target and strikes down when it's above them. */
    private void ceilingWalk(ServerLevel sl) {
        int[] a = arena;
        if (a == null || !isAlive()) return;
        hang(true);
        getNavigation().stop();
        double top = a[4] - getBbHeight() - 0.02;
        LivingEntity t = getTarget();
        Vec3 want = t != null && t.isAlive() ? t.position() : home != null ? Vec3.atBottomCenterOf(home) : position();
        double dx = want.x - getX(), dz = want.z - getZ(), d = Math.sqrt(dx * dx + dz * dz);
        double speed = Math.min(d, getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) * 0.9);
        double vx = d > 0.4 ? dx / d * speed : 0, vz = d > 0.4 ? dz / d * speed : 0;
        setDeltaMovement(vx, (top - getY()) * 0.3, vz);
        if (d > 0.4) {
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            setYRot(yaw);
            setYBodyRot(yaw);
        }
        if (t != null && ++ceilingSwing >= 30 && d < 1.8 + getBbWidth() / 2 && getY() - (t.getY() + t.getBbHeight()) < 3.5) {
            ceilingSwing = 0;
            swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            doHurtTarget(t);
        }
    }

    // --- who fought it ---------------------------------------------------------------------------

    /** rf291: the damage a player has done it so far (its room moves read it: the Principal's Roll Call hunts the most). */
    public float damageBy(UUID player) {
        return damage.getOrDefault(player, 0f);
    }

    /** Counted here, not in hurt(): the killing blow's loot is dropped inside hurt, and it has to count. */
    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        // rf289: the Floorwalker's puppets shield it. (rf485/rf489: its hardening, plating and stage lines are fight.BossFights's.)
        if (level() instanceof ServerLevel) amount = room().hurt(this, source, amount);
        if (level() instanceof ServerLevel) amount = com.jams.relicforge.secret.SealSites.hurt(this, amount);   // open after its tell
        // Strange side SB4: a blow on either body is held, and shows up on the other one later.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.NIGHT_SHIFT && level() instanceof ServerLevel nsl && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            DepartmentHead day = chair == null ? this : nsl.getEntity(chair) instanceof DepartmentHead d ? d : null;
            if (day != null) {
                if (day.nightShift == null) day.nightShift = new com.jams.relicforge.strange.NightShift(day);
                float held = getDamageAfterMagicAbsorb(source, getDamageAfterArmorAbsorb(source, amount));
                day.nightShift.wound(held, source.getEntity() instanceof ServerPlayer p ? p.getUUID() : null, isNight);
            }
            return;
        }
        float before = getHealth();
        super.actuallyHurt(source, amount);
        if (source.getEntity() instanceof ServerPlayer p && before > getHealth()) {
            damage.merge(p.getUUID(), before - getHealth(), Float::sum);
            if (strange != null) recent.merge(p.getUUID(), before - getHealth(), Float::sum);
        }
        // SB2: the Chair keeps its seat (one health left) until every other member has fallen.
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE && chair == null && getHealth() < 1 && level() instanceof ServerLevel csl && !members(csl).isEmpty())
            setHealth(1);
        // Strange side SB0, TWINS: one health between the two bodies.
        DepartmentHead o = level() instanceof ServerLevel ? twin() : null;
        if (o != null && o.isAlive() && o.getHealth() > getHealth()) {
            if (source.getEntity() instanceof ServerPlayer p && twinChild && before > getHealth()) o.damage.merge(p.getUUID(), before - getHealth(), Float::sum);
            if (getHealth() <= 0) {
                o.setHealth(0);
                o.die(source);
            } else {
                o.setHealth(getHealth());
            }
        }
    }

    /**
     * rf485 (D7A): a Formal Complaint filed on it makes the fight harder, and it pays more. rf491 (Jams): it files itself
     * as the fight starts, from the inventory of whoever struck first, else of anyone else fighting it in its room; one
     * form is used up. Called by the shared fight reader on the first blow, before the blow is read.
     */
    public void fileComplaint(ServerLevel sl, DamageSource first) {
        List<ServerPlayer> who = new ArrayList<>();
        if (first.getEntity() instanceof ServerPlayer p) who.add(p);
        for (ServerPlayer p : sl.players()) if (!who.contains(p) && p.isAlive() && !p.isSpectator() && inRoom(p, 2)) who.add(p);
        for (ServerPlayer p : who) {
            if (p.isCreative()) continue;
            var inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!stack.is(ModItems.FORMAL_COMPLAINT.get()) || !fight().file()) continue;
                stack.shrink(1);
                // The stakes go up: its stage-line ring snaps shut in the complaint's red, a page turning in the flash.
                com.jams.relicforge.cast.Visuals.tinted(sl, 0xDB1F1A, com.jams.relicforge.core.visual.PowerCue.FIGHT_LINE,
                        position().add(0, getBbHeight() * 0.5, 0), position(), getBbWidth(), 0);
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.6f, 0.6f);
                voice("hurt", 2.2f);
                return;
            }
        }
    }

    /** Taken away without dying (Peaceful, a command): its lair waits for the next one rather than holding still. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && flipped && level() instanceof ServerLevel sl) flip(sl, false);
        clearCards();
        if (vacancy != null) vacancy.clear();
        if (floorPlan != null && level() instanceof ServerLevel fpl) floorPlan.clear(fpl);
        if (liftOperator != null) liftOperator.clear();
        if (clutter != null && level() instanceof ServerLevel cl) clutter.clear(cl, isDeadOrDying());
        if (nightShift != null && level() instanceof ServerLevel nsl) {
            nightShift.clear(nsl);
            if (nsl.getEntity(night != null ? night : getUUID()) instanceof DepartmentHead n && n != this) n.discard();
        }
        if (reason.shouldDestroy() && !isDeadOrDying() && lair != null && level() instanceof ServerLevel sl) BossLairs.gone(sl, lair, getUUID());
        if (reason.shouldDestroy() && level() instanceof ServerLevel sl) room().gone(this, sl);
        bossEvent().removeAllPlayers();
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        clearCards();
        if (vacancy != null) vacancy.clear();
        if (floorPlan != null && level() instanceof ServerLevel fpl) floorPlan.clear(fpl);
        if (liftOperator != null) liftOperator.clear();
        if (clutter != null && level() instanceof ServerLevel cl) clutter.clear(cl, isDeadOrDying());
        if (nightShift != null && level() instanceof ServerLevel nsl) {
            nightShift.clear(nsl);
            if (nsl.getEntity(night != null ? night : getUUID()) instanceof DepartmentHead n && n != this) n.discard();
        }
        if (chair != null) {
            // A member: out of the vote. Nothing of its own to drop; the floor is the Chair's.
            super.die(source);
            bossEvent().removeAllPlayers();
            return;
        }
        if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.COMMITTEE && level() instanceof ServerLevel csl) for (DepartmentHead m : members(csl)) m.discard();
        if (twinChild) {
            // The second twin: the first is the boss, and goes with it.
            super.die(source);
            bossEvent().removeAllPlayers();
            DepartmentHead o = level() instanceof ServerLevel ? twin() : null;
            if (o != null && o.isAlive()) {
                o.setHealth(0);
                o.die(source);
            }
            return;
        }
        if (flipped && level() instanceof ServerLevel sl) flip(sl, false);
        DepartmentHead other = level() instanceof ServerLevel ? twin() : null;
        if (other != null && other.isAlive()) {
            other.setHealth(0);
            other.die(source);
        }
        boolean was = dead;
        super.die(source);
        if (level() instanceof ServerLevel sl && lair != null) BossLairs.closed(sl, lair);
        if (level() instanceof ServerLevel sl) room().gone(this, sl);
        if (level() instanceof ServerLevel sl && !was) {
            // Strange side SB8: the last Head each of them beat, for the Rerun.
            if (strange == null) for (UUID u : damage.keySet())
                for (ServerPlayer p : sl.getServer().getPlayerList().getPlayers()) if (p.getUUID().equals(u)) p.getPersistentData().putString(com.jams.relicforge.core.backrooms.boss.StrangeBosses.LAST_HEAD, sheet().level());
            // Strange side SB7: everything it was made of goes home.
            if (strange == com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.LOST_AND_FOUND) {
                com.jams.relicforge.strange.LostAndFound.returnAll(sl.getServer());
            }
            fight().end(sl, "let go", damage);   // rf485: the fight report
            voice("death", 2.4f);
            BossLairs.defeated(sl, this);
        }
        bossEvent().removeAllPlayers();
    }

    /**
     * Its shards (as the Mutant's), its name badge, two of its level's material; and its relics: whoever hurt it most gets
     * one of the two it fought with, everyone else who did a fair share their own roll of the same rank and origin. rf473:
     * that's for anyone letting it go for the first time; a rematch leaves one material and one relic, to the top share.
     */
    /** rf292: how many of its level's material it leaves (rf473: on a player's first kill of it; a rematch leaves one). */
    public static final int MATERIAL_DROP = 2;
    /** rf485 (D7A): what a filed Formal Complaint adds to its materials (and one more relic, to the top share). */
    public static final int WRIT_MATERIALS = 1;

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        if (twinChild || chair != null) return;   // strange side: the first twin, and the Chair, drop for all
        restoreOwn();   // SB3: never a copy of anyone's relic, only its own
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        if (!recentlyHit || !(level() instanceof ServerLevel sl)) return;
        spawnAtLocation(BossKeepsakeItem.badge(title(), sheet().level(), sl.getServer()));
        // Grand writs: a Writ Leaf, now and then.
        if (getRandom().nextDouble() < com.jams.relicforge.rune.WritLeaves.BOSS_CHANCE) spawnAtLocation(com.jams.relicforge.rune.WritLeaves.blank());
        // rf292: and the Ledger's Unmade page pins one up too.
        var floor = com.jams.relicforge.core.backrooms.FloorStock.of(sheet().level());
        com.jams.relicforge.blight.Ledger.badge(sl.getServer(), titleText(), floor != null ? floor.colour() : 0xE8D44D,
                sl.getServer().overworld().getDayTime() / 24000L + 1);
        // rf418: toward the Archivist finale's gate (every level's Head let go once, anywhere in the world).
        com.jams.relicforge.archivist.ArchivistState.headLetGo(sl.getServer(), sheet().level());
        if (sheet() == BossSheet.LIBRARY) { // rf418: in the prelude, an Under-Archivist leaves a torn journal page
            ItemStack page = com.jams.relicforge.archivist.Prelude.tornPage(sl.getServer(), getRandom());
            if (!page.isEmpty()) spawnAtLocation(page);
        }
        net.minecraft.world.item.Item material = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                new net.minecraft.resources.ResourceLocation(sheet().material()));
        float total = 0;
        for (float d : damage.values()) total += d;
        UUID top = null;
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            if (sl.getPlayerByUUID(e.getKey()) == null) continue;   // its own relic goes to someone still here
            if (top == null || e.getValue() > damage.get(top)) top = e.getKey();
        }
        // rf473 (O10A): whoever lets this Head go for the first time is paid as before; a rematch pays less.
        java.util.Set<UUID> firsts = new java.util.HashSet<>();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            if (total <= 0 || !e.getKey().equals(top) && e.getValue() < total * SHARE) continue;
            if (sl.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p && firstLetGo(p)) firsts.add(e.getKey());
        }
        // Transcendent (4A): a fresh deed of the Stacks for everyone who struck it, and their Crew there.
        com.jams.relicforge.transcend.Deeds.struck(sl, com.jams.relicforge.core.rank.EmpyreanArray.House.STACKS, damage.keySet(), position());
        // Decor (plan 05): its level's Swatch to everyone who struck it, on every kill, so late joiners can catch up.
        com.jams.relicforge.block.decor.Swatches.handOut(sl, sheet().level(), damage.keySet());
        // rf292: two of its material on a first kill (one for the next Requisition, one towards a Fixtures piece, three
        // forge one); rf473: one on a rematch, so a rematch only pays for the next. Audit 2026-10-25 (P1, Q5 A): each
        // first-timer gets their own two, into their inventory as the relics are; a rematch's one goes to the top share.
        // rf485 (D7A): a complaint filed pays the top share for the trouble.
        if (material != null && material != net.minecraft.world.item.Items.AIR) {
            int extra = fight().writ() ? WRIT_MATERIALS : 0;
            ServerPlayer topPlayer = top == null ? null : sl.getPlayerByUUID(top) instanceof ServerPlayer tp ? tp : null;
            if (firsts.isEmpty()) {
                int n = com.jams.relicforge.core.backrooms.Overtime.HEAD_MATERIALS_REMATCH + extra;
                if (topPlayer != null) hand(topPlayer, new ItemStack(material, n));
                else spawnAtLocation(new ItemStack(material, n));
            } else {
                for (UUID u : firsts) {
                    if (!(sl.getPlayerByUUID(u) instanceof ServerPlayer p)) continue;
                    hand(p, new ItemStack(material, MATERIAL_DROP + (u.equals(top) ? extra : 0)));
                }
                if (extra > 0 && (top == null || !firsts.contains(top))) {
                    if (topPlayer != null) hand(topPlayer, new ItemStack(material, extra));
                    else spawnAtLocation(new ItemStack(material, extra));
                }
            }
        }
        if (total <= 0) return;
        RelicBearer b = RelicBearer.get(this).orElse(null);
        List<RelicGenome> own = new ArrayList<>();
        if (b != null) for (int i = 0; i < b.count(); i++) own.add(b.genome(i));
        SeededRandom rng = new SeededRandom(getRandom().nextLong());
        BodyStats s = stats();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            boolean first = e.getKey().equals(top);
            if (!first && e.getValue() < total * SHARE) continue;
            if (!(sl.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p)) continue;
            RelicGenome g;
            if (firsts.contains(e.getKey())) {
                g = first && !own.isEmpty() ? own.get(rng.nextInt(own.size()))
                        : roll(relicRank(rng.nextDouble()), rng.nextLong(), s == null ? Set.of() : s.affinity());
            } else {
                // A rematch: one relic, to whoever hurt it most, a rank under its own most of the time.
                if (!first) continue;
                g = roll(com.jams.relicforge.core.backrooms.Overtime.rematchRarity(sheet().relic(), rng.nextDouble()), rng.nextLong(),
                        s == null ? Set.of() : s.affinity());
            }
            if (g == null) continue;
            ItemStack stack = RelicNbt.toStack(g.withLevel(1));
            RelicItem.setProvenance(stack, titleText());
            if (!p.getInventory().add(stack)) p.drop(stack, false);
        }
        // rf485 (D7A): with a complaint filed, whoever hurt it most takes another of its rank and origin, rematch or not.
        if (fight().writ() && top != null && sl.getPlayerByUUID(top) instanceof ServerPlayer p) {
            RelicGenome g = roll(sheet().relic(), rng.nextLong(), s == null ? Set.of() : s.affinity());
            if (g != null) {
                ItemStack stack = RelicNbt.toStack(g.withLevel(1));
                RelicItem.setProvenance(stack, titleText());
                if (!p.getInventory().add(stack)) p.drop(stack, false);
            }
        }
    }

    /** Into {@code p}'s inventory, or at their feet if it's full. */
    private static void hand(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    /** In each player's kept data (it outlives death): the levels whose Head they've let go. */
    static final String LET_GO = "relicforge_heads_let_go";

    private boolean firstLetGo(ServerPlayer p) {
        return firstLetGo(p, sheet().level());
    }

    /** Whether this is the first time {@code p} lets {@code level}'s Head go, noting that they have (rf473; the Leviathan too). */
    public static boolean firstLetGo(ServerPlayer p, String level) {
        CompoundTag kept = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        CompoundTag heads = kept.getCompound(LET_GO);
        if (heads.getBoolean(level)) return false;
        heads.putBoolean(level, true);
        kept.put(LET_GO, heads);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, kept);
        return true;
    }

    // --- saving ----------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("BossLevel", level);
        tag.putLong("BossSeed", seed);
        tag.putInt("BossNumber", number);
        ListTag ps = new ListTag();
        for (String p : parts) ps.add(StringTag.valueOf(p));
        tag.put("BossParts", ps);
        if (arena != null) tag.putIntArray("Arena", arena);
        if (lair != null) tag.putIntArray("Lair", lair);
        if (home != null) tag.putLong("Home", home.asLong());
        CompoundTag dmg = new CompoundTag();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) dmg.putFloat(e.getKey().toString(), e.getValue());
        tag.put("Damage", dmg);
        tag.put("RoomData", roomData);
        if (acting != null) {
            CompoundTag a = new CompoundTag();
            ListTag covers = new ListTag();
            for (String c : acting.covers()) covers.add(StringTag.valueOf(c));
            a.put("Covers", covers);
            if (acting.stolen() != null) a.putString("Stolen", acting.stolen());
            a.putString("Quirk", acting.quirk().name());
            tag.put("Acting", a);
        }
        if (depth > 0) tag.putInt("OffPlanDepth", depth);
        if (twin != null) tag.putUUID("Twin", twin);
        if (twinChild) tag.putBoolean("TwinChild", true);
        if (flipped) tag.putBoolean("ArenaFlipped", true);
        if (strange != null) tag.putString("Strange", strange.id());
        if (ownRelics != null) tag.put("UnderstudyOwn", ownRelics);
        if (chair != null) tag.putUUID("Chair", chair);
        if (isNight) tag.putBoolean("Night", true);
        if (night != null) tag.putUUID("NightBody", night);
        if (!committee.isEmpty()) {
            ListTag cm = new ListTag();
            for (UUID u : committee) cm.add(net.minecraft.nbt.NbtUtils.createUUID(u));
            tag.put("Committee", cm);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        level = tag.getString("BossLevel").isEmpty() ? "lobby" : tag.getString("BossLevel");
        levelSet = !tag.getString("BossLevel").isEmpty();
        seed = tag.getLong("BossSeed");
        number = Math.max(1, tag.getInt("BossNumber"));
        parts.clear();
        for (Tag t : tag.getList("BossParts", Tag.TAG_STRING)) parts.add(t.getAsString());
        arena = tag.contains("Arena") ? tag.getIntArray("Arena") : null;
        if (arena != null && arena.length != 6) arena = null;
        lair = tag.contains("Lair") ? tag.getIntArray("Lair") : null;
        if (lair != null && lair.length != 3) lair = null;
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        roomData = tag.getCompound("RoomData");
        depth = tag.getInt("OffPlanDepth");
        twin = tag.hasUUID("Twin") ? tag.getUUID("Twin") : null;
        twinChild = tag.getBoolean("TwinChild");
        flipped = tag.getBoolean("ArenaFlipped");
        strange = com.jams.relicforge.core.backrooms.boss.StrangeBosses.Kind.of(tag.getString("Strange"));
        ownRelics = tag.contains("UnderstudyOwn") ? tag.getList("UnderstudyOwn", Tag.TAG_COMPOUND) : null;
        chair = tag.hasUUID("Chair") ? tag.getUUID("Chair") : null;
        isNight = tag.getBoolean("Night");
        night = tag.hasUUID("NightBody") ? tag.getUUID("NightBody") : null;
        committee.clear();
        for (Tag t : tag.getList("Committee", Tag.TAG_INT_ARRAY)) committee.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
        acting = null;
        actingRoom = null;
        if (tag.contains("Acting")) {
            CompoundTag a = tag.getCompound("Acting");
            List<String> covers = new ArrayList<>();
            for (Tag t : a.getList("Covers", Tag.TAG_STRING)) covers.add(t.getAsString());
            com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk q;
            try {
                q = com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.valueOf(a.getString("Quirk"));
            } catch (IllegalArgumentException e) {
                q = com.jams.relicforge.core.backrooms.boss.ActingHead.Quirk.ECHO;
            }
            acting = new com.jams.relicforge.core.backrooms.boss.ActingHead.Roll(level, List.copyOf(covers),
                    a.contains("Stolen") ? a.getString("Stolen") : null, List.copyOf(parts), q);
        }
        // rf489: rf485 kept its fight here; it lives in its persistent data now.
        if (tag.contains("Fight") && !getPersistentData().contains("relicforge_fight")) getPersistentData().put("relicforge_fight", tag.getCompound("Fight"));
        damage.clear();
        CompoundTag dmg = tag.getCompound("Damage");
        for (String k : dmg.getAllKeys()) {
            try {
                damage.put(UUID.fromString(k), dmg.getFloat(k));
            } catch (IllegalArgumentException ignored) {
                // not a player id
            }
        }
        super.readAdditionalSaveData(tag);
    }
}
