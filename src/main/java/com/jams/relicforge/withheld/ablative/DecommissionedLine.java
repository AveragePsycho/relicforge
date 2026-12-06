package com.jams.relicforge.withheld.ablative;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.WorldSecrets;
import com.jams.relicforge.withheld.IndexCabinetBlock;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import com.jams.relicforge.withheld.Withheld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * V6, the Decommissioned Line (Withheld Index): a plating line of empty jigs behind a bulkhead that looks welded shut.
 * The Annex has no fixed ground (every Breach claims a fresh region), so its way Fact counts from the landing: in every
 * Breach region somebody stands in, the Line is built that far and that way from where they came in (within the Ward:
 * the Ablative way line's distance is at most 290). The Vault is whichever Line players are at; an older region's Line
 * still answers its seal, and goes when the region does.
 *
 * <p>Tells: behind the bulkhead a press thumps and sparks spit from its seams. The Prototype, the first Construct, is a
 * Facsimile plated in layers that it sheds as shrapnel as it's hurt; it rivets whoever's close to the floor.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DecommissionedLine extends SavedData implements Vaults.Builder {
    /** The builder Vaults registers (its saved state is per world, below). */
    public static final DecommissionedLine INSTANCE = new DecommissionedLine();
    /** The hall: half-width, length past the bulkhead, height. */
    static final int HALF = 6, LONG = 26, TALL = 8;

    // --- saved: the Lines built, by region cell ------------------------------------------------------------

    final Map<Integer, BlockPos> lines = new HashMap<>();
    int roll;

    static DecommissionedLine of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(DecommissionedLine::load, DecommissionedLine::new, "relicforge_decommissioned");
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        ListTag l = new ListTag();
        for (Map.Entry<Integer, BlockPos> e : lines.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putInt("Cell", e.getKey());
            t.putLong("Door", e.getValue().asLong());
            l.add(t);
        }
        tag.put("Lines", l);
        return tag;
    }

    static DecommissionedLine load(CompoundTag tag) {
        DecommissionedLine d = new DecommissionedLine();
        d.roll = tag.getInt("Roll");
        for (Tag raw : tag.getList("Lines", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            d.lines.put(t.getInt("Cell"), BlockPos.of(t.getLong("Door")));
        }
        return d;
    }

    // --- the builder: the framework never builds it itself; the pass below does, region by region -------------

    @Nullable
    @Override
    public ServerLevel level(MinecraftServer server, Suite suite) {
        return server.getLevel(Breaches.ANNEX);
    }

    @Nullable
    @Override
    public BlockPos site(MinecraftServer server, Suite suite) {
        return null;
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        return null;
    }

    @Override
    public boolean entry(Level level, BlockPos lower) {
        if (!(level instanceof ServerLevel sl) || !level.dimension().equals(Breaches.ANNEX)) return false;
        return of(sl.getServer()).lines.containsValue(lower);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Suite.BUILT.contains(Suite.ABLATIVE)) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 200 != 57 || WorldSecrets.off(server)) return;
        ServerLevel annex = server.getLevel(Breaches.ANNEX);
        if (annex == null || annex.players().isEmpty()) return;
        int[] off = offset(server);
        if (off == null) return;
        DecommissionedLine d = of(server);
        int r = WorldSecrets.of(server).roll();
        if (d.roll != r) {
            d.roll = r;
            d.lines.clear();
            d.setDirty();
        }
        Breaches b = Breaches.of(server);
        Integer peopled = null;
        for (Breaches.Region region : b.regions()) {
            boolean in = false;
            for (ServerPlayer p : annex.players()) if (!p.isSpectator() && b.at(p.blockPosition()) == region) in = true;
            if (!in) continue;
            if (!d.lines.containsKey(region.cell)) {
                Vec3 land = region.landing();
                BlockPos door = put(annex, (int) Math.floor(land.x) + off[0], (int) Math.floor(land.z) + off[1]);
                if (door == null) continue;
                d.lines.put(region.cell, door.immutable());
                d.setDirty();
            }
            peopled = region.cell;
        }
        d.lines.keySet().removeIf(c -> b.region(c) == null);
        // The Vault is the Line players are at (the last one if nobody's at any).
        Withheld.Spot v = Withheld.vault(server, Suite.ABLATIVE);
        boolean current = v != null && v.dim().equals(Breaches.ANNEX.location()) && d.lines.containsValue(v.pos())
                && hasPlayerNear(annex, v.pos());
        if (!current && peopled != null && d.lines.containsKey(peopled))
            Withheld.built(server, Suite.ABLATIVE, new Withheld.Spot(Breaches.ANNEX.location(), d.lines.get(peopled)));
        strip(annex, d, Withheld.filed(server, Suite.ABLATIVE) ? -1 : Math.floorMod(r * 7 + 3, 64));
    }

    /** The tell outside: Constructs working near a Line walk with one plate stripped off, the same one every time. */
    static void strip(ServerLevel annex, DecommissionedLine d, int which) {
        for (net.minecraft.world.entity.Entity e : annex.getAllEntities()) {
            if (!(e instanceof com.jams.relicforge.entity.AnnexConstruct c)) continue;
            boolean near = false;
            if (which >= 0) for (BlockPos at : d.lines.values()) if (c.distanceToSqr(Vec3.atCenterOf(at)) < STRIP_REACH * STRIP_REACH) near = true;
            c.strip(near ? which : -1);
        }
    }

    static final int STRIP_REACH = 300;

    static boolean hasPlayerNear(ServerLevel level, BlockPos at) {
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(at)) < 160 * 160) return true;
        return false;
    }

    /** The Ablative way line's offset from a landing, or null if its lead isn't a way. */
    @Nullable
    static int[] offset(MinecraftServer server) {
        SecretWeb.Seal seal = Vaults.seal(server, Suite.ABLATIVE);
        if (seal == null) return null;
        SecretWeb.Fact lead = WorldSecrets.web(server).facts.get(seal.facts()[0]);
        return lead.kind() == FactKind.WAY ? ActRules.way(lead.line()) : null;
    }

    /** Builds a Line with its bulkhead at x, z (on the ground there); returns the door, or null. */
    @Nullable
    static BlockPos put(ServerLevel level, int x, int z) {
        int cell = AnnexRegions.cell(x, z);
        if (cell < 0 || !AnnexRegions.inside(cell, x, z + LONG)) return null;
        for (int cx = (x - HALF - 2) >> 4; cx <= (x + HALF + 2) >> 4; cx++)
            for (int cz = (z - 3) >> 4; cz <= (z + LONG + 2) >> 4; cz++) level.getChunk(cx, cz);
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z - 2);
        SeededRandom rng = new SeededRandom(Seeds.combine(level.getSeed(), Seeds.ofString("decommissioned_line") ^ x * 31L ^ z));
        BlockState plating = ModBlocks.BLIGHT_PLATING.get().defaultBlockState(), grille = ModBlocks.BLIGHT_GRILLE.get().defaultBlockState(),
                truss = ModBlocks.BLIGHT_TRUSS.get().defaultBlockState(), pillar = ModBlocks.BLIGHT_PILLAR.get().defaultBlockState();
        for (int dx = -HALF - 1; dx <= HALF + 1; dx++)
            for (int dz = 0; dz <= LONG + 1; dz++)
                for (int dy = -1; dy <= TALL; dy++) {
                    BlockPos q = new BlockPos(x + dx, gy + dy, z + dz);
                    boolean wall = Math.abs(dx) == HALF + 1 || dz == 0 || dz == LONG + 1;
                    BlockState s = dy == -1 ? grille : dy == TALL ? truss : wall ? (dz % 6 == 0 ? pillar : plating) : Blocks.AIR.defaultBlockState();
                    set(level, q, s);
                }
        // The jigs down the middle: empty frames on a dead conveyor, every four blocks, chains over them.
        for (int dz = 4; dz <= LONG - 3; dz += 4) {
            for (int dx = -1; dx <= 1; dx++) {
                set(level, new BlockPos(x + dx, gy, z + dz), Blocks.IRON_BARS.defaultBlockState());
                set(level, new BlockPos(x + dx, gy + 2, z + dz), Blocks.IRON_BARS.defaultBlockState());
            }
            set(level, new BlockPos(x - 1, gy + 1, z + dz), Blocks.IRON_BARS.defaultBlockState());
            set(level, new BlockPos(x + 1, gy + 1, z + dz), Blocks.IRON_BARS.defaultBlockState());
            for (int dy = 3; dy < TALL; dy++)
                set(level, new BlockPos(x, gy + dy, z + dz), Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y));
            if (rng.nextInt(3) == 0) set(level, new BlockPos(x + (rng.nextInt(2) == 0 ? -4 : 4), gy, z + dz), Blocks.ANVIL.defaultBlockState());
        }
        // The cabinet at the far end, and the bulkhead: a riveted door in the near wall, framed in pillars.
        set(level, new BlockPos(x, gy, z + LONG), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.NORTH));
        BlockPos door = new BlockPos(x, gy, z);
        for (int dy = 0; dy <= 2; dy++) {
            set(level, door.offset(-1, dy, 0), pillar);
            set(level, door.offset(1, dy, 0), pillar);
        }
        set(level, door.offset(0, 2, 0), pillar);
        for (int dy = 0; dy <= 1; dy++)
            for (int dz = 1; dz <= 2; dz++) set(level, door.offset(0, dy, -dz), Blocks.AIR.defaultBlockState());
        VaultDoorBlock.place(level, door, Direction.NORTH, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        return door;
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // --- the guardian ------------------------------------------------------------------------------------

    static final String PROTOTYPE = "relicforge_prototype", PLATES = "relicforge_prototype_plates";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        BlockPos at = door.offset(0, 0, LONG / 2);
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.setPersistenceRequired();
        var hp = f.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b06"), "Prototype",
                Math.max(0, 200 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
        var armour = f.getAttribute(Attributes.ARMOR);
        if (armour != null) armour.setBaseValue(Math.max(armour.getBaseValue(), 12));
        f.setHealth(f.getMaxHealth());
        f.getPersistentData().putBoolean(PROTOTYPE, true);
        f.getPersistentData().putInt(PLATES, 5);
        level.addFreshEntity(f);
        return f;
    }

    /** Each fifth of its health it loses sheds a plate: shrapnel at everyone near, and its armour thins. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !e.getPersistentData().getBoolean(PROTOTYPE)) return;
        int plates = e.getPersistentData().getInt(PLATES);
        float after = e.getHealth() - event.getAmount();
        int left = (int) Math.ceil(5 * Math.max(0, after) / e.getMaxHealth());
        if (left >= plates) return;
        e.getPersistentData().putInt(PLATES, left);
        var armour = e.getAttribute(Attributes.ARMOR);
        if (armour != null) armour.setBaseValue(Math.max(0, armour.getBaseValue() - 2.4));
        RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_BREAK, SoundSource.HOSTILE, 1.4f, 0.6f);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, e.getBoundingBox().inflate(7), p -> !p.isCreative() && !p.isSpectator())) {
            AblativeFx.shrapnel(level, e.getBoundingBox().getCenter(), p.getBoundingBox().getCenter());
            p.hurt(level.damageSources().mobAttack(e), 5);
        }
    }

    /** Its own moves: it charges whoever's far, and rivets whoever's close to the floor a moment. */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !(e instanceof Facsimile f) || !f.getPersistentData().getBoolean(PROTOTYPE)) return;
        if (f.tickCount % 20 != 0) return;
        ServerPlayer target = null;
        double best = 24 * 24;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double d = p.distanceToSqr(f);
            if (d < best) {
                best = d;
                target = p;
            }
        }
        if (target == null) return;
        int beat = (f.tickCount / 20) % 5;
        if (beat == 1 && best > 36) {
            Vec3 to = target.position().subtract(f.position()).multiply(1, 0, 1).normalize();
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.IRON_GOLEM_STEP, SoundSource.HOSTILE, 1.5f, 0.5f);
            RelicScheduler.later(10, () -> {
                if (!f.isAlive()) return;
                f.setDeltaMovement(to.x * 1.4, 0.2, to.z * 1.4);
                f.hurtMarked = true;
            });
        } else if (beat == 3 && best < 16) {
            target.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.ROOTED.get(), 30, 0, false, true), f);
            AblativeFx.shrapnel(level, f.getBoundingBox().getCenter(), target.position());
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.8f, 1.6f);
        }
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /** Behind the bulkhead a press thumps twice, and sparks spit from its seams. */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        long beat = level.getGameTime() / 20;
        if (beat % 6 != 0) return;
        Vec3 c = Vec3.atCenterOf(door.offset(0, 1, 4));
        for (int i = 0; i < 2; i++)
            RelicScheduler.later(i * 9, () -> {
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.AMBIENT, 1.5f, 0.45f);
                for (int dx : new int[]{-1, 1})
                    SceneFx.play(level, SceneVerb.SPARKS, SceneLook.MILL_SPARK, new Vec3(door.getX() + 0.5 + dx * 0.6, door.getY() + 2.2, door.getZ() - 0.1), 0.2f, 1); // was LAVA
            });
    }
}
