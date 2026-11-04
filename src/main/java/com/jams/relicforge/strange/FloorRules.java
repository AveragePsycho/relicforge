package com.jams.relicforge.strange;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.core.backrooms.HouseRule;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.OffPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Strange side OP3: the House Rules of Redacted floors (B30 on, {@link HouseRule}) as they're kept. Nothing is ever said;
 * each floor has its tells (a sound now and then that fits its rule), breaking a rule brings one of the floor's own
 * (a Facsimile out of sight behind you, hunting you; at most {@link HouseRule#BROUGHT_CAP} a floor), and leaving a floor
 * alive files its rule in your Casebook. Kept in memory only: a restart starts each floor's count over.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FloorRules {
    private FloorRules() {}

    private static final class FloorState {
        int dark;
        final List<UUID> brought = new ArrayList<>();
        @Nullable UUID impostor;
        int aloneFor;
    }

    private static final class PlayerState {
        int slot = -1;
        @Nullable HouseRule rule;
        int sprintIn;
        @Nullable Vec3 amberFrom;
        boolean markedThisAmber;
    }

    private static final Map<Integer, FloorState> FLOORS = new HashMap<>();
    private static final Map<UUID, PlayerState> PLAYERS = new HashMap<>();
    /** Doors moved on a DOORS_AS_FOUND floor: who moved it and when its piece goes. */
    private record Shuffle(ServerPlayer who, BlockPos door, long at) {}
    private static final List<Shuffle> SHUFFLES = new ArrayList<>();
    private static final Set<UUID> IMPOSTORS = new HashSet<>();

    /** The rule of the floor under {@code (x, z)} in {@code level}, or null. */
    @Nullable
    public static HouseRule ruleAt(Level level, double x, double z) {
        return HouseRule.of(OffPlan.floorAt(level, x, z));
    }

    /** Whether an extra one is one this server put out (one it doesn't know goes). */
    public static boolean knows(Doppelganger d) {
        return IMPOSTORS.contains(d.getUUID());
    }

    /**
     * DONT_LOOK_BACK: whether {@code f} must hold still now, unwatched on a floor where things only move while watched.
     * (Department Heads keep their own rooms.) Asked by the Facsimile's own hold, every few ticks.
     */
    public static boolean stillUnwatched(Facsimile f, boolean watched) {
        if (watched || f instanceof DepartmentHead || f.getTarget() == null) return false;
        return ruleAt(f.level(), f.getX(), f.getZ()) == HouseRule.DONT_LOOK_BACK;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !level.dimension().equals(OffPlan.level())) return;
        long now = level.getGameTime();
        shuffles(level, now);
        marks(level, now);
        if (now % 5 != 0) return;
        Map<Integer, List<ServerPlayer>> bySlot = new HashMap<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            int slot = OffPlanLevel.slotOf(p.getBlockX(), p.getBlockZ());
            PlayerState ps = PLAYERS.computeIfAbsent(p.getUUID(), k -> new PlayerState());
            if (slot != ps.slot) {
                left(p, ps);
                ps.slot = slot;
                ps.rule = ruleAt(level, p.getX(), p.getZ());
                ps.amberFrom = null;
            }
            if (ps.rule != null) bySlot.computeIfAbsent(slot, k -> new ArrayList<>()).add(p);
        }
        for (Map.Entry<Integer, List<ServerPlayer>> e : bySlot.entrySet()) {
            HouseRule rule = PLAYERS.get(e.getValue().get(0).getUUID()).rule;
            FloorState fs = FLOORS.computeIfAbsent(e.getKey(), k -> new FloorState());
            fs.brought.removeIf(u -> {
                Entity en = level.getEntity(u);
                return en == null || !en.isAlive();
            });
            tells(level, rule, e.getValue(), now);
            switch (rule) {
                case NO_RUNNING -> running(level, fs, e.getValue());
                case QUIET_HOURS -> quietHours(level, fs, e.getValue(), now);
                case HEAD_COUNT -> headCount(level, fs, e.getValue());
                default -> {}
            }
        }
        // A floor nobody is on any more lets its extra one go.
        for (Iterator<Map.Entry<Integer, FloorState>> it = FLOORS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, FloorState> e = it.next();
            if (bySlot.containsKey(e.getKey())) continue;
            if (e.getValue().impostor != null) {
                IMPOSTORS.remove(e.getValue().impostor);
                Entity d = level.getEntity(e.getValue().impostor);
                if (d != null) d.discard();
            }
            it.remove();
        }
    }

    /** A player off the floor they were on: alive, they file its rule. */
    private static void left(ServerPlayer p, PlayerState ps) {
        if (ps.rule == null || !p.isAlive()) return;
        com.jams.relicforge.secret.Casebook.witness(p, new com.jams.relicforge.core.secret.Evidence(
                com.jams.relicforge.core.secret.Evidence.Kind.PAGE, -1, com.jams.relicforge.secret.WorldSecrets.of(p.server).roll(),
                new int[0], "house_rule:" + ps.rule.id(), true, ""));
    }

    // --- tells -------------------------------------------------------------------------------------

    /** Now and then, by one of them, a sound that fits the floor's rule. Never a word. */
    private static void tells(ServerLevel level, HouseRule rule, List<ServerPlayer> on, long now) {
        if (now % 300 != 0) return;
        ServerPlayer p = on.get(level.getRandom().nextInt(on.size()));
        Vec3 back = p.position().subtract(p.getLookAngle().multiply(1, 0, 1).normalize().scale(7));
        SoundEvent s = switch (rule) {
            case NO_RUNNING -> com.jams.relicforge.secret.BuildingSounds.BURNOUT;
            case DONT_LOOK_BACK -> SoundEvents.ARMOR_STAND_HIT;
            case DOORS_AS_FOUND -> SoundEvents.WOODEN_DOOR_CLOSE;
            case QUIET_HOURS -> com.jams.relicforge.secret.BuildingSounds.TICK;
            case HEAD_COUNT -> com.jams.relicforge.secret.BuildingSounds.BREATH;
        };
        level.playSound(null, back.x, p.getY(), back.z, s, SoundSource.AMBIENT, 0.5f, 0.6f);
    }

    // --- what a broken rule brings -----------------------------------------------------------------

    /** One of the floor's own, out of sight behind {@code p}, already hunting them (its Tenant, if it has one). */
    static void bring(ServerLevel level, FloorState fs, ServerPlayer p) {
        marked(level, p);
        if (Tenants.draw(level, p)) return;   // SB9: a floor with a Tenant sends it instead
        if (fs.brought.size() >= HouseRule.BROUGHT_CAP) return;
        Vec3 back = p.getLookAngle().multiply(-1, 0, -1).normalize();
        for (int tries = 0; tries < 8; tries++) {
            double d = 10 + level.getRandom().nextInt(7), turn = (level.getRandom().nextDouble() - 0.5) * 1.6;
            double x = p.getX() + (back.x * Math.cos(turn) - back.z * Math.sin(turn)) * d, z = p.getZ() + (back.x * Math.sin(turn) + back.z * Math.cos(turn)) * d;
            BlockPos at = stand(level, x, p.getY(), z);
            if (at == null) continue;
            Facsimile f = ModEntities.FACSIMILE.get().create(level);
            if (f == null) return;
            f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            if (!level.noCollision(f)) {
                f.discard();
                continue;
            }
            level.addFreshEntity(f);
            f.setTarget(p);
            fs.brought.add(f.getUUID());
            return;
        }
    }

    /**
     * Audit 2026-11-04 finding 11: whoever broke the rule is marked for the others to see (nothing said): black ink
     * runs off them for a few seconds, the way the floor's black bars look. The Crew learns the rule from who it marked.
     */
    static void marked(ServerLevel level, ServerPlayer p) {
        MARKED.put(p.getUUID(), level.getGameTime() + MARK_TICKS);
    }

    /** Players marked now, and until when. */
    private static final java.util.Map<java.util.UUID, Long> MARKED = new java.util.HashMap<>();
    static final int MARK_TICKS = 80;

    /** The marks' ink, every few ticks. */
    private static void marks(ServerLevel level, long now) {
        if (MARKED.isEmpty()) return;
        for (ServerPlayer p : level.players()) {
            Long until = MARKED.get(p.getUUID());
            if (until == null) continue;
            if (now > until) {
                MARKED.remove(p.getUUID());
                continue;
            }
            if (now % 4 == 0) level.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK, p.getX(), p.getY() + 1.1, p.getZ(),
                    3, 0.25, 0.45, 0.25, 0.01);
        }
    }

    /** Somewhere to stand near (x, y, z): air over solid, the nearest few heights first. */
    @Nullable
    static BlockPos stand(ServerLevel level, double x, double y, double z) {
        for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3}) {
            BlockPos b = BlockPos.containing(x, y + dy, z);
            if (level.getBlockState(b).isAir() && level.getBlockState(b.above()).isAir() && level.getBlockState(b.below()).isSolidRender(level, b.below()))
                return b;
        }
        return null;
    }

    // --- NO_RUNNING -----------------------------------------------------------------------------

    private static void running(ServerLevel level, FloorState fs, List<ServerPlayer> on) {
        for (ServerPlayer p : on) {
            PlayerState ps = PLAYERS.get(p.getUUID());
            ps.sprintIn -= 5;
            if (!p.isSprinting() || ps.sprintIn > 0) continue;
            ps.sprintIn = HouseRule.SPRINT_EVERY;
            BlockPos light = nearestLight(level, p.blockPosition());
            if (light == null) continue;
            BlockState s = level.getBlockState(light);
            LentBlocks.get(level).lendQuietly(level, light, s.setValue(FluorescentPanelBlock.LIT, false), level.getGameTime() + HouseRule.DARK_FOR);
            level.playSound(null, light, com.jams.relicforge.secret.BuildingSounds.BURNOUT, SoundSource.BLOCKS, 1.0f, 0.5f);
            level.sendParticles(ParticleTypes.SMOKE, light.getX() + 0.5, light.getY() + 0.3, light.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.01);
            if (++fs.dark % HouseRule.DARK_WAKES == 0) bring(level, fs, p);
        }
    }

    @Nullable
    private static BlockPos nearestLight(ServerLevel level, BlockPos at) {
        int r = HouseRule.SPRINT_REACH;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int dy = -2; dy <= 6; dy++) {
            m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
            BlockState s = level.getBlockState(m);
            if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT)) continue;
            double d = m.distSqr(at);
            if (d < bestD) {
                bestD = d;
                best = m.immutable();
            }
        }
        return best;
    }

    // --- QUIET_HOURS ------------------------------------------------------------------------------

    private static final DustParticleOptions AMBER = new DustParticleOptions(new Vector3f(1.0f, 0.62f, 0.12f), 1.6f);

    private static void quietHours(ServerLevel level, FloorState fs, List<ServerPlayer> on, long now) {
        for (long t = now - 4; t <= now; t++) {
            if (!HouseRule.warning(t)) continue;
            for (ServerPlayer p : on) level.playSound(null, p.getX(), p.getY() + 3, p.getZ(), com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.AMBIENT, 0.6f, 0.5f);
        }
        boolean amber = HouseRule.amber(now);
        for (ServerPlayer p : on) {
            PlayerState ps = PLAYERS.get(p.getUUID());
            if (!amber) {
                ps.amberFrom = null;
                ps.markedThisAmber = false;
                continue;
            }
            level.sendParticles(p, AMBER, true, p.getX(), p.getY() + 1.5, p.getZ(), 12, 6, 2, 6, 0);
            if (ps.amberFrom == null) {
                ps.amberFrom = p.position();
                level.playSound(null, p.getX(), p.getY() + 3, p.getZ(), com.jams.relicforge.secret.BuildingSounds.TOLL, SoundSource.AMBIENT, 0.8f, 0.5f);
                continue;
            }
            // Moving: more than a shuffle in the last quarter second.
            double drift = Math.hypot(p.getX() - ps.amberFrom.x, p.getZ() - ps.amberFrom.z);
            ps.amberFrom = p.position();
            if (drift > HouseRule.QUIET_DRIFT / 4 && !ps.markedThisAmber) {
                ps.markedThisAmber = true;
                p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 1200, 0, false, false));
                level.playSound(null, p.getX(), p.getY(), p.getZ(), com.jams.relicforge.secret.BuildingSounds.TOLL, SoundSource.AMBIENT, 1.0f, 0.6f);
                bring(level, fs, p);
            }
        }
    }

    // --- DOORS_AS_FOUND ---------------------------------------------------------------------------

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level) || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        BlockState s = level.getBlockState(event.getPos());
        if (!(s.getBlock() instanceof DoorBlock || s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof FenceGateBlock)) return;
        if (ruleAt(level, event.getPos().getX(), event.getPos().getZ()) != HouseRule.DOORS_AS_FOUND) return;
        for (Shuffle sh : SHUFFLES) if (sh.who == p) return;
        SHUFFLES.add(new Shuffle(p, event.getPos(), level.getGameTime() + HouseRule.DOOR_SHUFFLE));
        marked(level, p);
        level.playSound(null, event.getPos(), com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.BLOCKS, 0.7f, 0.4f);
    }

    /** The piece goes, with everyone near the door in it: they find themselves in another piece of the floor. */
    private static void shuffles(ServerLevel level, long now) {
        for (Iterator<Shuffle> it = SHUFFLES.iterator(); it.hasNext(); ) {
            Shuffle sh = it.next();
            if (now < sh.at) continue;
            it.remove();
            if (!sh.who.isAlive() || sh.who.level() != level) continue;
            OffPlanLevel.Floor f = OffPlan.floorAt(level, sh.door.getX(), sh.door.getZ());
            if (f == null) continue;
            int slot = OffPlanLevel.slotOf(sh.door.getX(), sh.door.getZ());
            int[] o = OffPlanLevel.origin(slot);
            int[] c = f.canonical(sh.door.getX() - o[0], sh.door.getZ() - o[1]);
            OffPlanLevel.Patch here = c == null ? null : f.inWindow(c[0], c[1]);
            List<OffPlanLevel.Patch> others = new ArrayList<>();
            for (OffPlanLevel.Patch q : f.patches) if (q != here) others.add(q);
            if (others.isEmpty()) continue;
            OffPlanLevel.Patch to = others.get(level.getRandom().nextInt(others.size()));
            List<ServerPlayer> taken = new ArrayList<>();
            for (ServerPlayer q : level.players()) if (!q.isSpectator() && q.position().distanceTo(Vec3.atCenterOf(sh.door)) < HouseRule.DOOR_TAKES) taken.add(q);
            if (!taken.contains(sh.who)) taken.add(sh.who);
            BlockPos land = null;
            for (int tries = 0; tries < 12 && land == null; tries++) {
                double x = o[0] + f.base + to.wx() + 1 + level.getRandom().nextInt(Math.max(1, to.size() - 2));
                double z = o[1] + f.base + to.wz() + 1 + level.getRandom().nextInt(Math.max(1, to.size() - 2));
                for (int y = 1; y < OffPlanLevel.HEIGHT - 2 && land == null; y++) land = stand(level, x, y, z);
            }
            if (land == null) continue;
            Tenants.drawLater(sh.who);
            for (ServerPlayer q : taken) {
                q.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
                q.teleportTo(land.getX() + 0.5 + (q == sh.who ? 0 : level.getRandom().nextDouble() - 0.5), land.getY(), land.getZ() + 0.5);
                level.playSound(null, land, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1.6f, 0.4f);
            }
        }
    }

    // --- HEAD_COUNT -------------------------------------------------------------------------------

    private static void headCount(ServerLevel level, FloorState fs, List<ServerPlayer> on) {
        Doppelganger d = fs.impostor != null && level.getEntity(fs.impostor) instanceof Doppelganger x && x.isAlive() ? x : null;
        if (d == null) {
            if (fs.impostor != null) return;   // it's been and gone: one a visit
            ServerPlayer copy = on.get(level.getRandom().nextInt(on.size()));
            ServerPlayer near = on.get(level.getRandom().nextInt(on.size()));
            Vec3 back = near.getLookAngle().multiply(-1, 0, -1).normalize().scale(14);
            BlockPos at = stand(level, near.getX() + back.x, near.getY(), near.getZ() + back.z);
            if (at == null) return;
            Doppelganger n = ModEntities.DOPPELGANGER.get().create(level);
            if (n == null) return;
            n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, near.getYRot(), 0);
            n.makeImpostor(copy);
            n.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, copy.getMainHandItem().copyWithCount(1));
            level.addFreshEntity(n);
            fs.impostor = n.getUUID();
            IMPOSTORS.add(n.getUUID());
            return;
        }
        if (d.revealed()) return;
        // Alone with somebody (none of the rest near): after a while, it shows what it is.
        ServerPlayer with = null;
        int near = 0;
        for (ServerPlayer p : on) if (p.distanceTo(d) < HouseRule.ALONE_REACH) {
            near++;
            with = p;
        }
        fs.aloneFor = near == 1 && with.distanceTo(d) < 10 ? fs.aloneFor + 5 : 0;
        if (fs.aloneFor >= HouseRule.ALONE_TICKS) d.reveal();
    }

    /** Gone up the lift home (or anywhere else) alive: they file the floor's rule. */
    @SubscribeEvent
    public static void onChangedDimension(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !event.getFrom().equals(OffPlan.level())) return;
        PlayerState ps = PLAYERS.get(p.getUUID());
        if (ps == null) return;
        left(p, ps);
        ps.slot = -1;
        ps.rule = null;
    }

    /** Dying on a floor files nothing. */
    @SubscribeEvent
    public static void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        PlayerState ps = PLAYERS.get(p.getUUID());
        if (ps == null) return;
        ps.slot = -1;
        ps.rule = null;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        FLOORS.clear();
        PLAYERS.clear();
        SHUFFLES.clear();
        IMPOSTORS.clear();
    }
}
