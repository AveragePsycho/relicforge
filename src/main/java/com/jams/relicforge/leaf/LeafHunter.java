package com.jams.relicforge.leaf;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * New Leaf, Hunted: a double of the walker (a foe {@link Doppelganger} in their armour, lent their relics) comes for them
 * now and then, preferring a moment they are already fighting. Beaten, it leaves a research satchel as its trophy and
 * comes back later having learned the relic they cast most while it was away (it carries that one first, and casts
 * harder for every lesson). Win or lose, nothing is said in chat: it is simply there, behind them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LeafHunter {
    private LeafHunter() {}

    private static final String TAG = "relicforge_hunt";

    /** Stalker uuid to its quarry. */
    private static final Map<UUID, UUID> HUNTERS = new HashMap<>();
    /** Quarry to how often they cast each relic (by seed) since the last lesson. */
    private static final Map<UUID, Map<Long, Integer>> WATCHED = new HashMap<>();

    /** Whether {@code id} is a stalker the server knows (a foe double nobody knows fades). */
    public static boolean known(UUID id) {
        return HUNTERS.containsKey(id);
    }

    /** A Hunted walker cast the relic {@code seed}. */
    public static void watched(ServerPlayer p, long seed) {
        WATCHED.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).merge(seed, 1, Integer::sum);
    }

    private static CompoundTag data(Player p) {
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag t = persisted.getCompound(TAG);
        persisted.put(TAG, t);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        return t;
    }

    private static long[] lessons(Player p) {
        return data(p).getLongArray("Lessons");
    }

    private static void schedule(ServerPlayer p, int ticks) {
        data(p).putLong("Next", p.server.overworld().getGameTime() + ticks);
    }

    // --- when it comes ------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        if (!NewLeaf.walks(p, Path.HUNTED)) return;
        CompoundTag t = data(p);
        long now = p.server.overworld().getGameTime();
        if (!t.contains("Next")) {
            schedule(p, PathRules.HUNT_FIRST);
            return;
        }
        if (hunting(p) != null) return;
        long next = t.getLong("Next");
        if (now < next) return;
        // A bad moment: once due, it waits for a fight, though not forever.
        boolean fighting = SpatialCore.get(p).map(c -> !c.stats().outOfCombat(p.level().getGameTime())).orElse(false);
        if (!fighting && now < next + PathRules.HUNT_EAGER) return;
        if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.level().getDifficulty() == Difficulty.PEACEFUL
                || com.jams.relicforge.effect.DuelService.duelling(p)) return;
        if (!spawn(p)) schedule(p, 20 * 30);
    }

    /** The stalker after {@code p} now, or null. */
    public static Doppelganger hunting(ServerPlayer p) {
        for (Map.Entry<UUID, UUID> e : HUNTERS.entrySet()) {
            if (!e.getValue().equals(p.getUUID())) continue;
            for (ServerLevel l : p.server.getAllLevels()) {
                if (l.getEntity(e.getKey()) instanceof Doppelganger d && d.isAlive()) return d;
            }
        }
        return null;
    }

    private static boolean spawn(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 at = place(p);
        if (at == null) return false;
        long[] learned = lessons(p);
        double health = Math.max(20, p.getMaxHealth() * PathRules.huntHealth(learned.length)
                * com.jams.relicforge.leaf.ascend.AscendHunted.sparring(p));
        Doppelganger d = copy(p, at, true, PathRules.HUNT_STAY, PathRules.huntPower(learned.length), health, learned);
        if (d == null) return false;
        HUNTERS.put(d.getUUID(), p.getUUID());
        d.setTarget(p);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1, at.z, 30, 0.3, 0.8, 0.3, 0.05);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0f, 0.7f);
        schedule(p, PathRules.HUNT_AFTER_LOSS); // put right when it is beaten
        return true;
    }

    /**
     * A double of {@code p} at {@code at}: in their armour, lent their relics (what it learned first), at {@code power};
     * {@code foe}: one that hunts them, or (Hunted's Better Copy) one that fights at their side for {@code ticks}.
     */
    public static Doppelganger copy(ServerPlayer p, Vec3 at, boolean foe, int ticks, double power, double health, long[] learned) {
        ServerLevel level = p.serverLevel();
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return null;
        d.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
        d.bind(p, ticks, power);
        d.makeSpirit(Path.HUNTED.ink, foe);
        for (EquipmentSlot s : EquipmentSlot.values()) d.setItemSlot(s, p.getItemBySlot(s).copy());
        AttributeInstance hp = d.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(health);
        d.setHealth((float) health);
        d.setCustomName(p.getDisplayName());
        level.addFreshEntity(d);
        RelicBearer.get(d).ifPresent(b -> {
            b.markRolled();
            SpatialCore.get(p).ifPresent(core -> {
                // What it learned goes in first, then the rest of what they carry.
                List<Integer> seats = new ArrayList<>();
                for (long seed : learned) for (int i = 0; i < SpatialCore.SEATS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g != null && g.seed() == seed && !seats.contains(i)) seats.add(i);
                }
                for (int i = 0; i < SpatialCore.SEATS; i++) if (!seats.contains(i)) seats.add(i);
                for (int i : seats) {
                    RelicGenome g = core.genome(i);
                    if (g == null || !g.hasDelivery() || g.isPassive() || g.isReactive()) continue;
                    b.add(core.seatStack(i).copy());
                }
            });
            BearerEvents.armed(d, b);
        });
        return d;
    }

    /** Somewhere behind the walker, 10 to 18 blocks off, with room to stand; null if nowhere fits. */
    private static Vec3 place(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 back = p.getLookAngle().multiply(-1, 0, -1);
        if (back.lengthSqr() < 1e-4) back = new Vec3(1, 0, 0);
        back = back.normalize();
        var rng = p.getRandom();
        for (int tries = 0; tries < 12; tries++) {
            Vec3 dir = back.yRot((float) ((rng.nextDouble() - 0.5) * Math.PI * 0.8));
            Vec3 c = p.position().add(dir.scale(10 + rng.nextInt(9)));
            for (int dy = 4; dy >= -6; dy--) {
                BlockPos pos = BlockPos.containing(c.x, p.getY() + dy, c.z);
                if (!level.isLoaded(pos)) break;
                if (level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                        && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                        && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                        && level.getFluidState(pos).isEmpty()) {
                    return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                }
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || HUNTERS.isEmpty() || event.getServer().getTickCount() % 20 != 3) return;
        var server = event.getServer();
        HUNTERS.entrySet().removeIf(e -> {
            Doppelganger d = null;
            for (ServerLevel l : server.getAllLevels()) if (l.getEntity(e.getKey()) instanceof Doppelganger x) d = x;
            ServerPlayer quarry = server.getPlayerList().getPlayer(e.getValue());
            if (d == null || !d.isAlive()) return true;
            if (quarry == null || !quarry.isAlive() || quarry.level() != d.level() || !NewLeaf.walks(quarry, Path.HUNTED)) {
                com.jams.relicforge.rank.Doppelgangers.fade(d);
                return true;
            }
            // Always after its quarry; far behind, it closes the gap. Hunted's Gone to Ground: not while they lie hidden.
            if (com.jams.relicforge.leaf.ascend.AscendHunted.hidden(quarry)) {
                if (d.getTarget() == quarry) d.setTarget(null);
                return false;
            }
            if (d.getTarget() != quarry) d.setTarget(quarry);
            if (d.distanceToSqr(quarry) > 48 * 48) {
                Vec3 at = place(quarry);
                if (at != null) d.teleportTo(at.x, at.y, at.z);
            }
            return false;
        });
    }

    /** Beaten: a trophy and a lesson. The quarry dying lets it go, its time on the clock to the next. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (event.getEntity() instanceof Doppelganger d && HUNTERS.containsKey(d.getUUID())) {
            UUID quarryId = HUNTERS.remove(d.getUUID());
            ServerPlayer p = d.getServer() == null ? null : d.getServer().getPlayerList().getPlayer(quarryId);
            if (p != null) beaten(p, d);
            return;
        }
        if (event.getEntity() instanceof ServerPlayer p && NewLeaf.walks(p, Path.HUNTED)) {
            Doppelganger d = hunting(p);
            if (d != null) {
                HUNTERS.remove(d.getUUID());
                com.jams.relicforge.rank.Doppelgangers.fade(d);
            }
        }
    }

    private static void beaten(ServerPlayer p, Doppelganger d) {
        CompoundTag t = data(p);
        long[] was = t.getLongArray("Lessons");
        // The lesson: what they cast most since the last one.
        Map<Long, Integer> counts = WATCHED.remove(p.getUUID());
        long most = 0;
        int best = 0;
        if (counts != null) for (Map.Entry<Long, Integer> e : counts.entrySet()) if (e.getValue() > best) {
            best = e.getValue();
            most = e.getKey();
        }
        List<Long> lessons = new ArrayList<>();
        if (best > 0) lessons.add(most);
        for (long l : was) if (l != most && lessons.size() < PathRules.HUNT_LESSONS) lessons.add(l);
        t.put("Lessons", new LongArrayTag(lessons.stream().mapToLong(Long::longValue).toArray()));
        int wins = t.getInt("Wins") + 1;
        t.putInt("Wins", wins);
        schedule(p, (int) (PathRules.HUNT_AFTER_WIN * com.jams.relicforge.leaf.ascend.AscendHunted.later(p)));
        Grade g = wins >= 6 ? Grade.BREAKTHROUGH : wins >= 2 ? Grade.DISCOVERY : Grade.FINDING;
        g = com.jams.relicforge.leaf.ascend.AscendHunted.spoils(p, g);
        com.jams.relicforge.leaf.ascend.AscendHunted.beaten(p, d, was.length);
        var trophy = com.jams.relicforge.research.ResearchSatchelItem.create(g, Set.of("hunted"), "",
                Seeds.combine(com.jams.relicforge.research.Research.seed(p), wins), p);
        d.spawnAtLocation(trophy);
        RelicSounds.play(p.serverLevel(), d.getX(), d.getY(), d.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0f, 0.5f);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        WATCHED.remove(id);
        // Its quarry gone, the server tick lets it fade.
    }
}
