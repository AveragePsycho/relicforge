package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.inside.heart.TheHeart;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ascension (W3, Jams F15 A): back in the dish with a share of the Font, a player presses the Ascend key and for as long
 * as the share lasts ({@link ReturnRules#SECONDS_PER_SHARE} a whole share) becomes a figure of white light
 * {@link ReturnRules#FIGURE} blocks tall that flies. The body stays its own size underneath (the world's collisions,
 * reach and mining are a person's), but its eyes are up in the figure's head ({@link #size}) and its swing is the
 * figure's: a blow along the look that lands on the Archivist's parts {@link ReturnRules#BLOW_REACH} blocks off, or
 * throws the ground it's carrying. Its right click is the rest of the giant's moves ({@link #use}): parry, wrestle,
 * throw a rider; players at their own size ride its shoulders ({@link Carry}). An Ascended player can't break or place blocks or hurt anything but the Archivist
 * and what the fight brought: no griefing, no fighting each other. They take a quarter of any damage.
 *
 * <p>Audit P12 (Q14 A): it also comes back for the Heart's last stand in its chamber ({@link #lastStand}). There the
 * rooted Heart can't be hurt, but a giant's blow knocks a gathering burst out of it, and friends standing in a giant's
 * lee are sheltered from the ring ({@link #shelters}), while the six ledges are filled.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Ascension {
    private Ascension() {}

    /** What an Ascended player could do before, put back when they come down. */
    private record Before(boolean mayfly, boolean flying, float speed) {}

    private static final Map<UUID, Before> ASCENDED = new ConcurrentHashMap<>();
    /** Entity ids of Ascended players, server side, for the eyes' height. */
    private static final java.util.Set<Integer> IDS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> LAST_BLOW = new ConcurrentHashMap<>();
    /** On the player while Ascended, so a crash mid-flight doesn't leave them able to fly. */
    static final String TAG = "relicforge_ascended";

    public static boolean ascended(Player p) {
        return ASCENDED.containsKey(p.getUUID());
    }

    /** Whether entity {@code e} is Ascended, on whichever side it lives. */
    public static boolean ascended(Entity e) {
        if (e == null || e.level() == null) return false;
        return e.level().isClientSide ? ReturnClient.ascended(e.getId()) : IDS.contains(e.getId());
    }

    /**
     * Whether {@code p} stands in the Heart's chamber in its last stand (audit P12, Q14 A: the giant comes back there,
     * H3A). The chamber is 240 across and 72 high; the giant flies, so the ledges keep it up.
     */
    public static boolean lastStand(ServerPlayer p) {
        return com.jams.relicforge.archivist.inside.Inside.in(p.level())
                && com.jams.relicforge.core.archivist.inside.Bands.ring(p.getZ()) == 4
                && com.jams.relicforge.archivist.inside.HeartFight.form(p.server) == com.jams.relicforge.core.archivist.inside.HeartProgress.LAST;
    }

    /** Where the giant may stand: the overworld while the Return is fought there, or the chamber's last stand. */
    static boolean allowedHere(ServerPlayer p) {
        MinecraftServer server = p.server;
        if (ArchivistState.of(server).stage() != Stage.RETURN) return false;
        return p.level() == server.overworld() || lastStand(p);
    }

    /** The Ascend key. */
    static void toggle(ServerPlayer p) {
        if (ascended(p)) {
            descend(p, true);
            return;
        }
        MinecraftServer server = p.server;
        if (lastStand(p) && ArchivistState.of(server).stage() == Stage.RETURN) {
            if (Beyond.share(server, p.getUUID()) < ReturnRules.MIN_TO_ASCEND) {
                Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
                return;
            }
            if (p.isPassenger() || p.isSpectator() || !p.isAlive()) return;
            ascend(p);
            return;
        }
        if (ArchivistState.of(server).stage() != Stage.RETURN || p.level() != server.overworld()) {
            Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
            return;
        }
        // inside the Archivist the giant can't fit (I7A): it comes back at the Heart
        if (ReturnData.of(server).piece == com.jams.relicforge.core.archivist.setpieces.SetPiece.INSIDE) {
            Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
            return;
        }
        if (Beyond.share(server, p.getUUID()) < ReturnRules.MIN_TO_ASCEND) {
            Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
            return;
        }
        if (p.isPassenger() || p.isSpectator() || !p.isAlive()) return;
        ascend(p);
    }

    static void ascend(ServerPlayer p) {
        ASCENDED.put(p.getUUID(), new Before(p.getAbilities().mayfly, p.getAbilities().flying, p.getAbilities().getFlyingSpeed()));
        IDS.add(p.getId());
        p.getPersistentData().putBoolean(TAG, true);
        p.getAbilities().mayfly = true;
        p.getAbilities().flying = true;
        p.getAbilities().setFlyingSpeed(ReturnRules.FLY_SPEED);
        p.onUpdateAbilities();
        p.refreshDimensions();
        p.setDeltaMovement(p.getDeltaMovement().add(0, 1.2, 0));
        p.hurtMarked = true;
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.blockPosition(), ArchivistSounds.SEAL_WAKE, SoundSource.PLAYERS, 3f, 0.6f);
        level.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 1.5f, 1.4f);
        level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 4, p.getZ(), 120, 3, 8, 3, 0.2);
        SetPieces.tookPart(p);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "beyond/ascend");
        syncAll(p.server);
    }

    /** Back to their own size (and slowed for the fall, if {@code gently}). */
    static void descend(ServerPlayer p, boolean gently) {
        Before b = ASCENDED.remove(p.getUUID());
        IDS.remove(p.getId());
        p.getPersistentData().remove(TAG);
        restore(p, b);
        p.refreshDimensions();
        if (gently && p.isAlive()) {
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 240, 0, false, false));
            p.serverLevel().playSound(null, p.blockPosition(), ArchivistSounds.SEAL_SLEEP, SoundSource.PLAYERS, 2f, 0.7f);
        }
        syncAll(p.server);
    }

    private static void restore(ServerPlayer p, Before b) {
        boolean free = p.isCreative() || p.isSpectator();
        p.getAbilities().mayfly = free;
        p.getAbilities().flying = free && p.getAbilities().flying;
        p.getAbilities().setFlyingSpeed(b == null ? 0.05f : Math.min(0.05f, b.speed));
        p.onUpdateAbilities();
    }

    public static void descendAll(MinecraftServer server) {
        for (UUID id : List.copyOf(ASCENDED.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) descend(p, true);
            else ASCENDED.remove(id);
        }
        IDS.clear();
        syncAll(server);
    }

    /** How near a giant (horizontally) a friend must stand, on its far side from the Heart, to be in its shelter. */
    static final double SHELTER = 7;

    /**
     * Whether an Ascended friend shelters {@code p} from a burst running out from {@code from} (the last stand): a giant
     * near them, between them and the Heart, takes the ring on its body.
     */
    public static boolean shelters(Player p, Vec3 from) {
        if (IDS.isEmpty() || ascended(p)) return false;
        double mine = Math.hypot(p.getX() - from.x, p.getZ() - from.z);
        for (Player g : p.level().players()) {
            if (g == p || !ascended(g) || !g.isAlive()) continue;
            if (Math.hypot(g.getX() - p.getX(), g.getZ() - p.getZ()) > SHELTER) continue;
            if (Math.hypot(g.getX() - from.x, g.getZ() - from.z) < mine) return true;
        }
        return false;
    }

    // ---- the blow -------------------------------------------------------------------------------------------------

    /** An Ascended player's swing: throws what they carry, or lands on the first of the Archivist's parts along the look. */
    static void blow(ServerPlayer p) {
        if (!ascended(p)) return;
        int now = p.server.getTickCount();
        Integer last = LAST_BLOW.get(p.getUUID());
        if (last != null && now - last < ReturnRules.BLOW_EVERY) return;
        LAST_BLOW.put(p.getUUID(), now);
        ServerLevel level = p.serverLevel();
        p.swing(InteractionHand.MAIN_HAND, true);
        FallingCore carried = FallingSky.held(level, p);
        if (carried != null) {
            carried.throwFrom(p);
            return;
        }
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(ReturnRules.BLOW_REACH));
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(ReturnRules.BLOW_WIDTH + 8),
                e -> e.isAlive() && e != p && (e instanceof ArchivistPart || FightBlocks.marked(e) || e instanceof TheHeart))) {
            Optional<Vec3> hit = e.getBoundingBox().inflate(ReturnRules.BLOW_WIDTH).clip(eye, end);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        Vec3 to = best != null ? best.position().add(0, best.getBbHeight() / 2, 0) : end;
        for (int i = 1; i <= 10; i++) {
            Vec3 at = eye.lerp(to, i / 10.0);
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 2, 0.4, 0.4, 0.4, 0.01);
        }
        level.playSound(null, to.x, to.y, to.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 3f, 0.4f);
        if (best instanceof TheHeart heart) {
            heart.giantBlow(p); // rooted for its last stand it can't be hurt, but a giant's blow knocks a gathering burst out of it
            level.sendParticles(ParticleTypes.EXPLOSION, to.x, to.y, to.z, 1, 0, 0, 0, 0);
        } else if (best != null) {
            best.hurt(level.damageSources().playerAttack(p), ReturnRules.BLOW_DAMAGE);
            level.sendParticles(ParticleTypes.EXPLOSION, to.x, to.y, to.z, 1, 0, 0, 0, 0);
        }
    }

    /**
     * An Ascended player's right click (the giant's moves, Jams R5A): a parry if the finger is swatting at them, a press
     * to hold it if they have hold of it (both at once on the beat), else a throw if they carry anyone, else a grab at a
     * finger's tip in reach.
     */
    static void use(ServerPlayer p) {
        if (!ascended(p)) return;
        ServerLevel level = p.serverLevel();
        ReturnData d = ReturnData.of(p.server);
        boolean fingers = d.begun && d.piece == com.jams.relicforge.core.archivist.setpieces.SetPiece.FINGERS;
        boolean parried = fingers && Attacks.parry(level, d, p);
        boolean pressed = fingers && p.getUUID().equals(d.gripper) && Fingers.press(level, d, p);
        if (parried || pressed) {
            p.swing(InteractionHand.OFF_HAND, true);
            return;
        }
        if (Carry.throwRider(p)) return;
        if (fingers && Fingers.press(level, d, p)) {
            p.swing(InteractionHand.OFF_HAND, true);
            return;
        }
        Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
    }

    // ---- while Ascended -------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (!ascended(p)) return;
        MinecraftServer server = p.server;
        if (!allowedHere(p) || !p.isAlive() || p.isPassenger()) {
            descend(p, true);
            return;
        }
        float left = ArchivistState.addShare(server, p.getUUID(), (float) -ReturnRules.drainPerTick());
        if (p.tickCount % 20 == 0) Beyond.sync(p);
        if (left <= 0) {
            descend(p, true);
            return;
        }
        if (!p.getAbilities().flying || !p.getAbilities().mayfly) {
            p.getAbilities().mayfly = true;
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
        }
        p.resetFallDistance();
        if (p.tickCount % 4 == 0) {
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + ReturnRules.FIGURE * 0.5, p.getZ(), 2, 3, 8, 3, 0.02);
        }
    }

    /** Its eyes are in the figure's head, its body its own size. Both sides: the client hears who from {@link ReturnClient}. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void size(EntityEvent.Size event) {
        Entity e = event.getEntity();
        if (!(e instanceof Player) || e.level() == null || !ascended(e)) return;
        event.setNewEyeHeight((float) ReturnRules.EYE);
    }

    /** Ascended: only the Archivist and what the fight brought can be hurt; everything else is left alone. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        Entity by = event.getSource().getEntity();
        LivingEntity target = event.getEntity();
        if (by instanceof Player p && !p.level().isClientSide && ascended(p) && !(target instanceof ArchivistPart) && !FightBlocks.marked(target)
                && !(target instanceof TheHeart) && !(target instanceof com.jams.relicforge.archivist.inside.heart.HeartTendril)) {
            event.setCanceled(true);
            return;
        }
        if (target instanceof Player p && !p.level().isClientSide && ascended(p)) {
            var s = event.getSource();
            if (s.is(DamageTypes.IN_WALL) || s.is(DamageTypes.FALL) || s.is(DamageTypes.FLY_INTO_WALL) || s.is(DamageTypes.CRAMMING)) event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof Player p && !p.level().isClientSide && ascended(p)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setAmount(event.getAmount() * ReturnRules.TAKES);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() != null && !event.getPlayer().level().isClientSide && ascended(event.getPlayer())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player p && !p.level().isClientSide && ascended(p)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && ascended(p)) descend(p, false);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && ascended(p)) descend(p, false);
        LAST_BLOW.remove(event.getEntity().getUUID());
        Attacks.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && ascended(p)) descend(p, true);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        // came back from a crash mid-flight: the flight they were lent is taken back
        if (p.getPersistentData().getBoolean(TAG) && !ascended(p)) {
            p.getPersistentData().remove(TAG);
            restore(p, null);
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 240, 0, false, false));
        }
        sync(p);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer t && ascended(t) && event.getEntity() instanceof ServerPlayer w) sync(w);
    }

    // ---- telling clients ------------------------------------------------------------------------------------------

    static ReturnPacket packet(MinecraftServer server) {
        List<Integer> ids = new ArrayList<>();
        for (UUID id : ASCENDED.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) ids.add(p.getId());
        }
        int[] a = ids.stream().mapToInt(Integer::intValue).toArray();
        ReturnData d = ReturnData.of(server);
        boolean on = ArchivistState.of(server).stage() == Stage.RETURN && d.begun;
        return new ReturnPacket(a, on ? d.piece.ordinal() : -1, on ? SetPieces.progress(server.overworld(), d) : 0, on ? points(server, d) : new int[0], on ? d.freedMask : 0);
    }

    static int[] points(MinecraftServer server, ReturnData d) {
        ArchivistState s = ArchivistState.of(server);
        return switch (d.piece) {
            case INSIDE -> new int[] {s.tearX(), s.tearZ()};
            case FINGERS -> Fingers.points(server.overworld(), d);
            case RIM -> new int[] {d.pillarX[0], d.pillarZ[0], d.pillarX[1], d.pillarZ[1]};
            case FALLING_SKY -> FallingSky.points(server.overworld(), d);
            case WHEELS -> new int[] {s.tearX(), s.tearZ(), Wheels.ringY(d)};
            case HEART -> new int[] {s.tearX(), s.tearZ(), Heart.floorY(d)};
        };
    }

    static void sync(ServerPlayer p) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet(p.server));
    }

    static void syncAll(MinecraftServer server) {
        ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet(server));
    }

    public static void clear() {
        ASCENDED.clear();
        IDS.clear();
        LAST_BLOW.clear();
    }

    /** Whether {@code level} is where Ascension happens (the overworld). */
    static boolean here(Level level) {
        return level.dimension() == Level.OVERWORLD;
    }
}
