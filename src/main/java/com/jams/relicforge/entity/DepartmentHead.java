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
 * A Department Head (rf278, backrooms/bosses/backrooms-bosses-design.md): a Mutant Facsimile that belongs to one
 * Backrooms level and is built out of it. Its body carries the level's fittings ({@link BossSheet} parts: a troffer
 * carapace, cubicle pauldrons, a carpet mantle...), each giving it one of the level's room moves; it doesn't grow
 * flesh when it changes, it wrenches fittings off the room and wears them; it carries two relics of the level's
 * provenance and leaves one of them to whoever hurt it most.
 *
 * <p>Step 1 has one: the Lobby's Custodian, in the Unfinished Room ({@code backrooms.BossLairs} wakes it).
 */
public class DepartmentHead extends MutantFacsimile {
    private static final DustParticleOptions HUM = new DustParticleOptions(new Vector3f(0.95f, 0.9f, 0.55f), 1.4f);

    /** Room moves: the tell runs this long before it lands. */
    static final int TELL = 20;
    /** Ticks between room moves: somewhere between these, shorter by a quarter each stage. */
    static final int GAP_MIN = 140, GAP_MAX = 220;
    /** Rearrange: walls this tall stand this long; Lights Out and Damp last this long. */
    static final int WALL_HEIGHT = 4, WALL_TICKS = 160, DARK_TICKS = 120, DAMP_TICKS = 200, DAMP_RADIUS = 5;
    static final double HUM_RADIUS = 10, NOCLIP_REACH = 24;
    /** Blocks a stage wrenches off the room at most. */
    static final int PULL_MOST = 28;
    /** A party member's share of the damage that earns them their own roll of its relic. */
    static final double SHARE = 0.15;
    /** It goes home if it strays this far from its lair with no one to fight, and is put back past the second. */
    static final double LEASH = 28, LEASH_HARD = 64;

    private String level = "lobby";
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
        return BossSheet.of(level);
    }

    /**
     * Calls one up at {@code at}: rolled from {@code seed} (a lair's, so the same lair always holds the same boss),
     * fighting in {@code arena} (or the room round it), hunting {@code target} if given.
     */
    @Nullable
    public static DepartmentHead summon(ServerLevel sl, Vec3 at, BossSheet sheet, long seed, @Nullable int[] arena,
                                        @Nullable int[] lair, @Nullable Player target) {
        DepartmentHead h = ModEntities.DEPARTMENT_HEAD.get().create(sl);
        if (h == null) return null;
        h.level = sheet.level();
        h.seed = seed;
        h.number = sheet.titleNumber(seed);
        h.parts.clear();
        h.parts.addAll(sheet.startParts(seed));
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
        sl.addFreshEntity(h);
        if (target != null) h.setTarget(target);
        h.warnFarAndWide(sl);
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

    public Component title() {
        return Component.translatable("entity.relicforge.department_head." + sheet().role(), number);
    }

    /** The title as the provenance line on its relics keeps it. */
    public String titleText() {
        String role = sheet().role();
        return "the " + Character.toUpperCase(role.charAt(0)) + role.substring(1) + " of Floor " + number;
    }

    public List<String> parts() {
        return List.copyOf(parts);
    }

    // --- body and numbers ------------------------------------------------------------------------

    /** A Mutant's body (from the lair's seed) wearing the level's fittings. */
    @Override
    protected BodyGenome rollBody(BodyPool pool, long ignored) {
        // A lair's boss is the same each time; a reroll (it didn't fit where it rose) takes the next body.
        BossBodies.Rolled r = BossBodies.roll(pool, sheet(), parts, rolls++ == 0 ? seed : Seeds.combine(seed, rolls));
        parts.clear();
        parts.addAll(r.parts());
        return r.body();
    }

    /** Its level's health and attack ladder (design section 5) in place of the Mutant's. */
    @Override
    protected BodyStats computeStats(BodyPool pool, BodyGenome g, BodyAssembly.Assembled a) {
        BodyStats s = super.computeStats(pool, g, a);
        BossSheet sheet = sheet();
        double health = s.health() * sheet.health() / Mutant.BASE_HEALTH;
        return new BodyStats(health, s.speed(), s.armor(), s.attack() * sheet.attackScale(), s.knockbackResistance(),
                s.followRange(), s.affinity(), s.width(), s.height(), s.eyeHeight(), s.moves());
    }

    // --- relics ----------------------------------------------------------------------------------

    @Override
    protected List<Rarity> startRelics() {
        return List.of(sheet().relic(), sheet().relic());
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

    /** A relic of its level's provenance (at least one of the level's own entries on it). */
    RelicGenome roll(Rarity rarity, long seed, Set<String> affinity) {
        return RelicContent.generator().generate(rarity, seed, affinity, sheet().origin());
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
            String p = sheet().pull(has, stage);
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
        roomGap = Math.min(roomGap, 40);
    }

    /** What a part is made of, in the room. */
    static boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "troffer_carapace" -> b instanceof FluorescentPanelBlock || b instanceof CeilingTileBlock;
            case "cubicle_pauldron" -> b instanceof CubiclePartitionBlock;
            case "ceiling_cables" -> b instanceof CeilingTileBlock;
            case "carpet_mantle" -> b instanceof OfficeDeskBlock || b instanceof OfficeFurnitureBlock;
            case "crt_head" -> b instanceof OfficeFurnitureBlock;
            default -> b instanceof FluorescentPanelBlock;
        };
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
                    if (!madeOf(part, s) || placed.placed(p) || lent.lent(p) || sl.getBlockEntity(p) != null) continue;
                    found.add(p.immutable());
                }
        // The nearest go first, so the stripped patch spreads out from where it stands.
        found.sort((u, v) -> Double.compare(u.distToCenterSqr(position()), v.distToCenterSqr(position())));
        Vec3 to = position().add(0, getBbHeight() * 0.6, 0);
        for (int i = 0; i < Math.min(PULL_MOST, found.size()); i++) {
            BlockPos at = found.get(i);
            BlockState s = sl.getBlockState(at);
            sl.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            Vec3 from = Vec3.atCenterOf(at);
            BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, s);
            for (int k = 0; k <= 8; k++) {
                Vec3 q = from.lerp(to, k / 8.0);
                sl.sendParticles(bits, q.x, q.y, q.z, 2, 0.15, 0.15, 0.15, 0);
            }
        }
        if (!found.isEmpty()) sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.4f, 0.6f);
    }

    // --- the room moves ---------------------------------------------------------------------------

    public Set<String> roomMoves() {
        return sheet().moves(parts);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel sl) || emerging() || mutating() || isMount()) return;
        if (tickCount % 20 == 0 && lair != null) BossLairs.seen(sl, lair, this);
        LivingEntity target = getTarget();
        boolean fighting = target != null && target.isAlive();
        if (!fighting) {
            leash(sl);
            roomMove = null;
            return;
        }
        if (roomMove != null) {
            if (--roomTicks <= 0) {
                land(sl, roomMove, target);
                lastMove = roomMove;
                roomMove = null;
                int gap = GAP_MIN + getRandom().nextInt(GAP_MAX - GAP_MIN + 1);
                roomGap = (int) (gap * (1 - 0.25 * stage()));
            } else {
                tell(sl, roomMove);
            }
            return;
        }
        if (--roomGap > 0 || move() != null || distanceTo(target) > NOCLIP_REACH) return;
        List<String> moves = new ArrayList<>(roomMoves());
        if (moves.size() > 1 && lastMove != null) moves.remove(lastMove);
        roomMove = moves.get(getRandom().nextInt(moves.size()));
        roomTicks = TELL;
        startTell(sl, roomMove);
    }

    /** Back towards its lair if it has wandered off with nobody to fight; put back if it's far gone. */
    private void leash(ServerLevel sl) {
        if (home == null || tickCount % 20 != 0) return;
        double d = Math.sqrt(home.distToCenterSqr(position()));
        if (d > LEASH_HARD) teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        else if (d > LEASH) getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.0);
    }

    private void startTell(ServerLevel sl, String move) {
        switch (move) {
            case BossSheet.Moves.REARRANGE -> sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2.0f, 1.06f);
            case BossSheet.Moves.LIGHTS_OUT -> sl.playSound(null, getX(), getY(), getZ(), SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.HOSTILE, 1.5f, 0.7f);
            case BossSheet.Moves.DAMP -> sl.playSound(null, getX(), getY(), getZ(), SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.HOSTILE, 2.0f, 0.6f);
            case BossSheet.Moves.HUM -> sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.0f, 0.5f);
            case BossSheet.Moves.NOCLIP -> sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ENDERMAN_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.4f);
            default -> {}
        }
    }

    /** The tell, every tick until it lands. */
    private void tell(ServerLevel sl, String move) {
        getNavigation().stop();
        switch (move) {
            case BossSheet.Moves.REARRANGE -> {
                if (arena != null && tickCount % 4 == 0) {
                    BlockState paper = com.jams.relicforge.registry.ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState();
                    for (int i = 0; i < 6; i++) {
                        double x = arena[0] + getRandom().nextDouble() * (arena[3] - arena[0] + 1);
                        double z = arena[2] + getRandom().nextDouble() * (arena[5] - arena[2] + 1);
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, paper), x, arena[1] + 1.05, z, 3, 0.3, 0, 0.3, 0);
                    }
                }
            }
            case BossSheet.Moves.LIGHTS_OUT -> {
                if (tickCount % 5 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY(0.9), getZ(), 6, getBbWidth() * 0.4, 0.2, getBbWidth() * 0.4, 0.05);
            }
            case BossSheet.Moves.DAMP -> {
                if (tickCount % 3 == 0) sl.sendParticles(ParticleTypes.DRIPPING_WATER, getX(), getY(0.7), getZ(), 4, getBbWidth() * 0.5, 0.4, getBbWidth() * 0.5, 0);
            }
            case BossSheet.Moves.HUM -> {
                if (tickCount % 2 == 0) sl.sendParticles(HUM, getX(), getY(0.6), getZ(), 4, getBbWidth() * 0.6, getBbHeight() * 0.3, getBbWidth() * 0.6, 0);
            }
            case BossSheet.Moves.NOCLIP -> {
                if (tickCount % 2 == 0) sl.sendParticles(ParticleTypes.PORTAL, getX(), getY(0.5), getZ(), 8, getBbWidth() * 0.4, getBbHeight() * 0.4, getBbWidth() * 0.4, 0.2);
            }
            default -> {}
        }
    }

    private void land(ServerLevel sl, String move, LivingEntity target) {
        switch (move) {
            case BossSheet.Moves.REARRANGE -> rearrange(sl, target);
            case BossSheet.Moves.LIGHTS_OUT -> lightsOut(sl);
            case BossSheet.Moves.DAMP -> damp(sl);
            case BossSheet.Moves.HUM -> hum(sl);
            case BossSheet.Moves.NOCLIP -> noclip(sl, target);
            default -> {}
        }
    }

    /**
     * Walls slide up out of the floor along a few lines across the room, cutting it into corridors for a while,
     * each with a gap somewhere; never through anyone standing in the way.
     */
    private void rearrange(ServerLevel sl, LivingEntity target) {
        int[] a = arena;
        if (a == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        long due = sl.getGameTime() + WALL_TICKS;
        WallpaperBlock paper = com.jams.relicforge.registry.ModBlocks.BACKROOMS_WALLPAPER.get();
        int lines = 2 + stage();
        int y0 = a[1] + 1, y1 = Math.min(a[4] - 1, a[1] + WALL_HEIGHT);
        // One line always falls between it and its target, so the room splits where it matters.
        for (int i = 0; i < lines; i++) {
            boolean alongX = getRandom().nextBoolean();
            int lo = alongX ? a[2] + 2 : a[0] + 2, hi = alongX ? a[5] - 2 : a[3] - 2;
            if (hi <= lo) continue;
            int at;
            if (i == 0) {
                double mid = alongX ? (getZ() + target.getZ()) / 2 : (getX() + target.getX()) / 2;
                at = Math.max(lo, Math.min(hi, (int) Math.floor(mid)));
            } else {
                at = lo + getRandom().nextInt(hi - lo + 1);
            }
            int from = alongX ? a[0] : a[2], to = alongX ? a[3] : a[5];
            int gap = from + 2 + getRandom().nextInt(Math.max(1, to - from - 4));
            BlockState wall = paper.defaultBlockState().setValue(WallpaperBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
            for (int u = from; u <= to; u++) {
                if (u == gap || u == gap + 1) continue;
                int x = alongX ? u : at, z = alongX ? at : u;
                AABB column = new AABB(x, y0, z, x + 1, y1 + 1, z + 1);
                if (!sl.getEntitiesOfClass(LivingEntity.class, column).isEmpty()) continue;
                for (int y = y0; y <= y1; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!sl.getBlockState(p).isAir() || placed.placed(p)) break;
                    lent.lendQuietly(sl, p, wall, due + getRandom().nextInt(10));
                }
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wall), x + 0.5, y0 + 0.1, z + 0.5, 4, 0.3, 0, 0.3, 0);
            }
        }
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    /** Every light in the room goes out for a while. */
    private void lightsOut(ServerLevel sl) {
        int[] a = arena;
        if (a == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + DARK_TICKS;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0] - 1; x <= a[3] + 1; x++)
                for (int z = a[2] - 1; z <= a[5] + 1; z++) {
                    p.set(x, y, z);
                    BlockState s = sl.getBlockState(p);
                    if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT) || lent.lent(p)) continue;
                    lent.lendQuietly(sl, p.immutable(), s.setValue(FluorescentPanelBlock.LIT, false).setValue(FluorescentPanelBlock.FLICKERS, false), due);
                }
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.5f, 0.5f);
    }

    /** The carpet soaks through round it: it slows anything walking it, and its own steps go quiet. */
    private void damp(ServerLevel sl) {
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + DAMP_TICKS;
        int r = DAMP_RADIUS + stage();
        BlockPos c = blockPosition();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                for (int dy = -2; dy <= 0; dy++) {
                    BlockPos p = c.offset(dx, dy, dz);
                    BlockState s = sl.getBlockState(p);
                    if (!(s.getBlock() instanceof BackroomsCarpetBlock) || s.getValue(BackroomsCarpetBlock.DAMP) == 2 || lent.lent(p)) continue;
                    lent.lendQuietly(sl, p, s.setValue(BackroomsCarpetBlock.DAMP, 2), due + getRandom().nextInt(20));
                    if (getRandom().nextInt(3) == 0) sl.sendParticles(ParticleTypes.SPLASH, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 2, 0.3, 0, 0.3, 0);
                    break;
                }
            }
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    /** A pulse of the hum: sick and weak, out to ten blocks. */
    private void hum(ServerLevel sl) {
        double r = HUM_RADIUS * rangeScale() * 0.75;
        for (Player p : sl.getEntitiesOfClass(Player.class, getBoundingBox().inflate(r))) {
            if (p.isCreative() || p.isSpectator() || p.distanceTo(this) > r) continue;
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0), this);
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 0), this);
        }
        for (int i = 0; i < 24; i++) {
            double ang = i * Math.PI * 2 / 24;
            sl.sendParticles(HUM, getX() + Math.cos(ang) * r * 0.6, getY(0.4), getZ() + Math.sin(ang) * r * 0.6, 2, 0.2, 0.2, 0.2, 0);
        }
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2.5f, 0.5f);
    }

    /** It steps through a wall and comes out behind its target, out of the way of its eyes. */
    private void noclip(ServerLevel sl, LivingEntity target) {
        Vec3 look = target.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        look = look.normalize();
        Vec3 from = position();
        for (double back : new double[] {2.5, 3.5, 1.8, 4.5}) {
            Vec3 at = target.position().subtract(look.scale(back + getBbWidth() * 0.5));
            AABB box = getBoundingBox().move(at.subtract(from));
            if (!sl.noCollision(this, box)) continue;
            sl.sendParticles(ParticleTypes.PORTAL, from.x, from.y + getBbHeight() * 0.5, from.z, 40, getBbWidth() * 0.4, getBbHeight() * 0.4, getBbWidth() * 0.4, 0.4);
            teleportTo(at.x, at.y, at.z);
            setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
            yBodyRot = getYRot();
            sl.sendParticles(ParticleTypes.PORTAL, at.x, at.y + getBbHeight() * 0.5, at.z, 40, getBbWidth() * 0.4, getBbHeight() * 0.4, getBbWidth() * 0.4, 0.4);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.5f, 0.5f);
            return;
        }
    }

    // --- who fought it ---------------------------------------------------------------------------

    /** Counted here, not in hurt(): the killing blow's loot is dropped inside hurt, and it has to count. */
    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = getHealth();
        super.actuallyHurt(source, amount);
        if (source.getEntity() instanceof ServerPlayer p && before > getHealth()) damage.merge(p.getUUID(), before - getHealth(), Float::sum);
    }

    /** Taken away without dying (Peaceful, a command): its lair waits for the next one rather than holding still. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !isDeadOrDying() && lair != null && level() instanceof ServerLevel sl) BossLairs.gone(sl, lair, getUUID());
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel sl && lair != null) BossLairs.closed(sl, lair);
    }

    /**
     * Its shards (as the Mutant's), its name badge, a scrap of its room; and its relics: whoever hurt it most gets
     * one of the two it fought with, everyone else who did a fair share their own roll of the same rank and origin.
     */
    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        if (!recentlyHit || !(level() instanceof ServerLevel sl)) return;
        spawnAtLocation(BossKeepsakeItem.badge(title(), sheet().level(), sl.getServer()));
        spawnAtLocation(new ItemStack(ModItems.CEILING_TILE_SCRAP.get()));
        float total = 0;
        for (float d : damage.values()) total += d;
        if (total <= 0) return;
        UUID top = null;
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            if (sl.getPlayerByUUID(e.getKey()) == null) continue;   // its own relic goes to someone still here
            if (top == null || e.getValue() > damage.get(top)) top = e.getKey();
        }
        RelicBearer b = RelicBearer.get(this).orElse(null);
        List<RelicGenome> own = new ArrayList<>();
        if (b != null) for (int i = 0; i < b.count(); i++) own.add(b.genome(i));
        SeededRandom rng = new SeededRandom(getRandom().nextLong());
        BodyStats s = stats();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            boolean first = e.getKey().equals(top);
            if (!first && e.getValue() < total * SHARE) continue;
            if (!(sl.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p)) continue;
            RelicGenome g = first && !own.isEmpty() ? own.get(rng.nextInt(own.size()))
                    : roll(sheet().relic(), rng.nextLong(), s == null ? Set.of() : s.affinity());
            if (g == null) continue;
            ItemStack stack = RelicNbt.toStack(g.withLevel(1));
            RelicItem.setProvenance(stack, titleText());
            if (!p.getInventory().add(stack)) p.drop(stack, false);
        }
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
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        level = tag.getString("BossLevel").isEmpty() ? "lobby" : tag.getString("BossLevel");
        seed = tag.getLong("BossSeed");
        number = Math.max(1, tag.getInt("BossNumber"));
        parts.clear();
        for (Tag t : tag.getList("BossParts", Tag.TAG_STRING)) parts.add(t.getAsString());
        arena = tag.contains("Arena") ? tag.getIntArray("Arena") : null;
        if (arena != null && arena.length != 6) arena = null;
        lair = tag.contains("Lair") ? tag.getIntArray("Lair") : null;
        if (lair != null && lair.length != 3) lair = null;
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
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
