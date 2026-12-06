package com.jams.relicforge.interstice;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.advancement.CodeAdvancements;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.interstice.KnotPull;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.fight.WardKnot;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.rune.BreachEngines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nether/End step 8 (design 4b.2): the Ender Dragon as the Keeper of the Knot. At each stage line (the boss reader's,
 * fight.BossFight) it perches and hauls on a Strand: a Seam tears open at the island's edge on that Strand's side,
 * held by three knots of its fibre in place of the usual ward knots, and that room's creatures spill out in waves
 * ({@link KnotPull} picks the room from where the players have been). Cut all three and the tear slams shut and yanks
 * the Dragon down beside it, stunned for a few seconds (a melee opening). Leave it and it closes on its own after
 * {@link KnotPull#OPEN} ticks, the ward lifting with no stun. Its breath then takes the last room it pulled: the colour
 * of the cloud tells which before it lands. Nothing is said.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class KnotPulls {
    private KnotPulls() {}

    /** In the Dragon's persistent data: its tear and the last room it pulled. */
    static final String TAG = "relicforge_knot";
    /** On a creature a tear spilled. */
    static final String SPILLED = "relicforge_tear";
    /** On a breath cloud: the room it took. */
    static final String BREATH = "relicforge_breath";
    /** How long Annex plating holds the ground (ticks), and how far round a cloud it reaches. */
    static final int PLATING_HOLDS = 30 * 20, PLATING_REACH = 3;

    /** Only the real Keeper: a Dragon of the End's own fight. */
    public static boolean keeper(LivingEntity e) {
        return e instanceof EnderDragon d && d.level() instanceof ServerLevel sl && sl.dimension() == Level.END && sl.getDragonFight() != null;
    }

    private static CompoundTag state(EnderDragon d) {
        return d.getPersistentData().getCompound(TAG);
    }

    private static void save(EnderDragon d, CompoundTag t) {
        d.getPersistentData().put(TAG, t);
    }

    /** The room it last pulled (its breath's), or null before its first pull. */
    @Nullable
    public static Room last(EnderDragon d) {
        return Room.byId(state(d).getString("Room"));
    }

    /** The rooms {@code p} has been to that a tear can open onto. */
    static Set<Room> been(ServerPlayer p) {
        Set<Room> out = EnumSet.noneOf(Room.class);
        if (CodeAdvancements.has(p, "main/backrooms")) out.add(Room.LOBBY);
        if (Spine.has(p, Step.PLENUM) || CodeAdvancements.has(p, "plenum/stoker")) out.add(Room.PLENUM);
        if (CodeAdvancements.has(p, "main/abyss")) out.add(Room.ABYSS);
        if (CodeAdvancements.has(p, "main/annex")) out.add(Room.ANNEX);
        return out;
    }

    /**
     * A stage line: it hauls on a Strand. Picks the room, finds the edge of the island on its side, opens the tear,
     * and sends the Dragon to perch. Returns where the knots go, or null (no island there: the usual ward).
     */
    @Nullable
    public static Vec3 open(ServerLevel sl, EnderDragon d, List<ServerPlayer> fighters) {
        Set<Room> been = EnumSet.noneOf(Room.class);
        for (ServerPlayer p : fighters) been.addAll(been(p));
        CompoundTag t = state(d);
        Room room = KnotPull.pick(been, Room.byId(t.getString("Room")), Seeds.combine(d.getUUID().getLeastSignificantBits(), sl.getGameTime()));
        BlockPos tear = edge(sl, KnotPull.way(IntersticeWorld.web(sl.getSeed()), room));
        if (tear == null) return null;
        t.putString("Room", room.id());
        t.putInt("X", tear.getX());
        t.putInt("Y", tear.getY());
        t.putInt("Z", tear.getZ());
        t.putLong("Until", sl.getGameTime() + KnotPull.OPEN);
        t.putLong("Wave", sl.getGameTime() + 40);
        t.putBoolean("Open", true);
        save(d, t);
        d.getPhaseManager().setPhase(EnderDragonPhase.LANDING_APPROACH);
        sl.playSound(null, tear, SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 2.5f, 0.6f);
        sl.playSound(null, d.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 4f, 0.7f);
        return Vec3.atBottomCenterOf(tear).add(0, 2, 0);
    }

    /** The knots' stuff: the pulled room's Strand bindings. */
    public static BlockState look(EnderDragon d) {
        Room r = last(d);
        return IntersticeRegistry.STRAND_BINDING.get().defaultBlockState().setValue(RoomKind.PROPERTY, RoomKind.of(r == null ? Room.OVERWORLD : r));
    }

    /** The island's surface on that side: from the edge in, the first column with ground under it. */
    @Nullable
    private static BlockPos edge(ServerLevel sl, double[] way) {
        for (int r = KnotPull.EDGE; r >= KnotPull.NEAREST; r -= 2) {
            int x = (int) Math.round(way[0] * r), z = (int) Math.round(way[1] * r);
            int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y > sl.getMinBuildHeight() + 1 && !sl.getBlockState(new BlockPos(x, y - 1, z)).isAir()) return new BlockPos(x, y, z);
        }
        return null;
    }

    /**
     * Its ward broke (fight.BossFight). Cut: the tear slams shut and the Dragon is yanked down beside it, stunned.
     * Lapsed (closed on its own): nothing more.
     */
    public static void closed(ServerLevel sl, EnderDragon d) {
        CompoundTag t = state(d);
        if (!t.getBoolean("Open")) return;
        boolean cut = !t.getBoolean("Lapsed");
        t.putBoolean("Open", false);
        t.remove("Lapsed");
        BlockPos tear = new BlockPos(t.getInt("X"), t.getInt("Y"), t.getInt("Z"));
        sl.playSound(null, tear, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.HOSTILE, 3f, 0.5f);
        SceneFx.play(sl, SceneVerb.SWIRL, SceneLook.THREAD, new Vec3(tear.getX() + 0.5, tear.getY() + 2, tear.getZ() + 0.5), 2.25f, 15); // was REVERSE_PORTAL
        if (cut) {
            t.putLong("Stun", sl.getGameTime() + KnotPull.STUN);
            d.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
            sl.playSound(null, d.blockPosition(), SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 4f, 0.5f);
            for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, new AABB(tear).inflate(48))) NetherEndDeeds.award(p, "interstice/tear_closed");
        }
        save(d, t);
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof EnderDragon d) || !(d.level() instanceof ServerLevel sl) || !d.isAlive()) return;
        CompoundTag t = state(d);
        if (t.isEmpty()) return;
        long now = sl.getGameTime();
        // Stunned: dropped beside the tear, low enough to reach, held still.
        long stun = t.getLong("Stun");
        if (stun > 0) {
            if (now >= stun) {
                t.remove("Stun");
                save(d, t);
                d.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
            } else {
                Vec3 to = new Vec3(t.getInt("X") + 0.5, t.getInt("Y") + 3.5, t.getInt("Z") + 0.5);
                Vec3 at = d.position();
                Vec3 step = to.subtract(at);
                if (step.lengthSqr() > 1) at = at.add(step.normalize().scale(Math.min(step.length(), 2.5)));
                d.setDeltaMovement(Vec3.ZERO);
                d.setPos(at.x, at.y, at.z);
                if (d.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.HOVERING) d.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
                if (now % 10 == 0) SceneFx.play(sl, SceneVerb.SPARKS, SceneLook.THREAD, new Vec3(d.getX(), d.getY() + 3, d.getZ()), 3f, 4); // was CRIT
            }
        }
        if (!t.getBoolean("Open") || now % 10 != 0) return;
        Room room = last(d);
        BlockPos tear = new BlockPos(t.getInt("X"), t.getInt("Y"), t.getInt("Z"));
        int glow = room == null ? 0xFFFFFF : room.glow;
        SceneFx.tint(sl, glow, SceneVerb.RISE, SceneLook.THREAD, new Vec3(tear.getX() + 0.5, tear.getY() + 2, tear.getZ() + 0.5), 0.6f, 5); // was glow dust
        SceneFx.play(sl, SceneVerb.SWIRL, SceneLook.THREAD, new Vec3(tear.getX() + 0.5, tear.getY() + 2, tear.getZ() + 0.5), 0.45f, 7); // was PORTAL
        if (now >= t.getLong("Until")) {
            // Closed on its own: the knots fray away and the ward goes with them, with no stun.
            t.putBoolean("Lapsed", true);
            if (!com.jams.relicforge.fight.BossFight.warded(d)) {
                // Its fight was let go meanwhile: nothing left to close.
                t.putBoolean("Open", false);
                t.remove("Lapsed");
            }
            save(d, t);
            for (WardKnot k : sl.getEntities(ModEntities.WARD_KNOT.get(), k -> k.isAlive() && k.holds(d))) k.discard();
            return;
        }
        if (now >= t.getLong("Wave")) {
            t.putLong("Wave", now + KnotPull.WAVE_EVERY);
            save(d, t);
            spill(sl, d, tear, room == null ? Room.OVERWORLD : room);
        }
    }

    /** A wave out of the tear: that room's creatures, a few more for more fighters, never past the cap loose. */
    private static void spill(ServerLevel sl, EnderDragon d, BlockPos tear, Room room) {
        if (sl.getDifficulty() == Difficulty.PEACEFUL) return;
        AABB round = new AABB(tear).inflate(48);
        int loose = sl.getEntitiesOfClass(Mob.class, round, m -> m.isAlive() && m.getPersistentData().getBoolean(SPILLED)).size();
        List<ServerPlayer> near = sl.getEntitiesOfClass(ServerPlayer.class, new AABB(tear).inflate(160), p -> !p.isSpectator() && !p.isCreative());
        int count = Math.min(KnotPull.wave(near.size()), KnotPull.LOOSE_CAP - loose);
        if (count <= 0) return;
        Set<Mob> before = new HashSet<>(sl.getEntitiesOfClass(Mob.class, new AABB(tear).inflate(8)));
        for (int i = 0, made = 0; i < count * 5 && made < count; i++) {
            double a = sl.random.nextDouble() * Math.PI * 2;
            BlockPos at = BreachEngines.ground(sl, tear.offset((int) Math.round(Math.cos(a) * 3), 4, (int) Math.round(Math.sin(a) * 3)));
            if (at != null && spawn(sl, at, room)) made++;
        }
        for (Mob m : sl.getEntitiesOfClass(Mob.class, new AABB(tear).inflate(8))) {
            if (before.contains(m) || m == d || m instanceof WardKnot) continue;
            m.getPersistentData().putBoolean(SPILLED, true);
            ServerPlayer target = near.isEmpty() ? null : near.get(sl.random.nextInt(near.size()));
            if (target != null) m.setTarget(target);
        }
        sl.playSound(null, tear, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 2f, 0.5f);
    }

    private static boolean spawn(ServerLevel sl, BlockPos at, Room room) {
        return switch (room) {
            case LOBBY -> BreachEngines.spawn(sl, at, "lobby");
            case PLENUM -> BreachEngines.spawn(sl, at, "plant");
            case ABYSS -> BreachEngines.spawn(sl, at, "abyss");
            case ANNEX -> BreachEngines.spawn(sl, at, "annex");
            default -> overworld(sl, at);
        };
    }

    private static final List<EntityType<? extends Mob>> OVERWORLD = List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.HUSK);

    private static boolean overworld(ServerLevel sl, BlockPos at) {
        Mob m = OVERWORLD.get(sl.random.nextInt(OVERWORLD.size())).create(sl);
        if (m == null) return false;
        m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, sl.random.nextFloat() * 360, 0);
        m.finalizeSpawn(sl, sl.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        if (!sl.noCollision(m)) {
            m.discard();
            return false;
        }
        sl.addFreshEntityWithPassengers(m);
        SceneFx.play(sl, SceneVerb.SWIRL, SceneLook.THREAD, new Vec3(m.getX(), m.getY() + 1, m.getZ()), 0.6f, 7); // was PORTAL
        return true;
    }

    // --- its breath ------------------------------------------------------------------------------------------------

    /** A breath cloud of a Dragon that has pulled a room takes that room: its colour, and what it does. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof AreaEffectCloud c) || !(c.getOwner() instanceof EnderDragon d)) return;
        Room room = last(d);
        if (room == null || c.getPersistentData().contains(BREATH)) return;
        c.getPersistentData().putString(BREATH, room.id());
        c.setParticle(new DustParticleOptions(rgb(room.glow), 2f));
    }

    /** Blight plating laid by Annex breath: where, what was there, and when it goes. */
    private record Laid(BlockState was, long until) {}

    private static final Map<BlockPos, Laid> LAID = new LinkedHashMap<>();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl) || sl.dimension() != Level.END) return;
        long now = sl.getGameTime();
        if (!LAID.isEmpty() && now % 20 == 0) {
            for (Iterator<Map.Entry<BlockPos, Laid>> it = LAID.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<BlockPos, Laid> e = it.next();
                if (now < e.getValue().until() || !sl.isLoaded(e.getKey())) continue;
                if (sl.getBlockState(e.getKey()).is(ModBlocks.BLIGHT_PLATING.get())) sl.setBlockAndUpdate(e.getKey(), e.getValue().was());
                it.remove();
            }
        }
        if (now % 10 != 0) return;
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            for (AreaEffectCloud c : sl.getEntitiesOfClass(AreaEffectCloud.class, p.getBoundingBox().inflate(8))) {
                Room room = Room.byId(c.getPersistentData().getString(BREATH));
                if (room == null) continue;
                double r = c.getRadius();
                if (c.distanceToSqr(p.getX(), c.getY(), p.getZ()) > r * r || Math.abs(p.getY() - c.getY()) > 3) continue;
                breathe(sl, p, c, room);
            }
            // Standing on Annex plating: rooted.
            if (LAID.containsKey(p.blockPosition().below())) {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2, false, false, true));
                p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 30, 1, false, false, true));
            }
        }
    }

    /** What a room's breath does to someone standing in it (on top of the cloud's own harm). */
    private static void breathe(ServerLevel sl, ServerPlayer p, AreaEffectCloud c, Room room) {
        switch (room) {
            case LOBBY -> {
                // The Lobby's damp: slows, puts out fire.
                p.clearFire();
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, false, true));
            }
            case PLENUM -> {
                // Plant heat: burns, and cracks armour.
                p.setSecondsOnFire(3);
                for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    ItemStack a = p.getItemBySlot(s);
                    if (!a.isEmpty() && a.isDamageableItem()) a.hurtAndBreak(2, p, x -> x.broadcastBreakEvent(s));
                }
            }
            case ABYSS -> {
                // Brine: the air goes out of you.
                p.setAirSupply(Math.max(-19, p.getAirSupply() - 60));
                if (p.getAirSupply() <= 0) p.hurt(p.damageSources().drown(), 2f);
            }
            case ANNEX -> plate(sl, c);
            default -> {}
        }
    }

    /** Annex breath hardens the island's own stone round the cloud into Blight plating, for a while. */
    private static void plate(ServerLevel sl, AreaEffectCloud c) {
        int reach = Math.min(PLATING_REACH + (int) c.getRadius(), 6);
        BlockPos mid = c.blockPosition();
        BlockState plating = ModBlocks.BLIGHT_PLATING.get().defaultBlockState();
        long until = sl.getGameTime() + PLATING_HOLDS;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (dx * dx + dz * dz > reach * reach) continue;
                for (int dy = 1; dy >= -2; dy--) {
                    BlockPos at = mid.offset(dx, dy, dz);
                    BlockState s = sl.getBlockState(at);
                    if (!s.is(Blocks.END_STONE) || !sl.getBlockState(at.above()).isAir() || LAID.containsKey(at)) continue;
                    LAID.put(at.immutable(), new Laid(s, until));
                    sl.setBlockAndUpdate(at, plating);
                    break;
                }
            }
        }
    }

    /** Puts the island's stone back before the server goes down (nothing of it is saved). */
    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        ServerLevel end = event.getServer().getLevel(Level.END);
        if (end != null) {
            for (Map.Entry<BlockPos, Laid> e : new ArrayList<>(LAID.entrySet())) {
                if (end.getBlockState(e.getKey()).is(ModBlocks.BLIGHT_PLATING.get())) end.setBlockAndUpdate(e.getKey(), e.getValue().was());
            }
        }
        LAID.clear();
    }

    private static Vector3f rgb(int c) {
        return new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f);
    }
}
