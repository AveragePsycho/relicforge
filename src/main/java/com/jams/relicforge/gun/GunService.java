package com.jams.relicforge.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.assembly.FireMode;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.GunRules;
import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.core.assembly.Hands;
import com.jams.relicforge.core.assembly.Profile;
import com.jams.relicforge.core.assembly.SprayRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.item.CastShotItem;
import com.jams.relicforge.network.GunInputPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShotFxPacket;
import com.jams.relicforge.workshop.Frames;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Assemblies step 4: a held Lockwork piece, server side. The client sends what its buttons do (aim, trigger, R, B,
 * Shift + right mouse); each tick the gun in the main hand fires by {@link GunRules}, its rounds go out as rays that land
 * like a relic's hit (ally safety, PvP rules, crews, pets: {@link Targeting}; the hit: {@link AfflictionService}), and
 * its state rides on the stack. Nothing is said in chat: a jam is a dead click and a bolt held back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GunService {
    private GunService() {}

    public static final String STATE = "GunState";
    /** Mana a round of coil feed costs. */
    public static final double COIL_MANA = 0.4;
    private static final UUID SLOW = UUID.fromString("5b0f8e4e-3f43-4d6c-9a3e-6a1b7c2e9f10");
    private static final UUID AIM_SLOW = UUID.fromString("5b0f8e4e-3f43-4d6c-9a3e-6a1b7c2e9f11");

    /** What a shooter's buttons are doing. {@code pressed} is a trigger press not yet acted on. */
    private static final class Hold {
        boolean trigger, aiming, pressed;
        int clickedAt = -100;
    }

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();

    public static void input(ServerPlayer player, GunInputPacket msg) {
        Hold h = HOLDS.computeIfAbsent(player.getUUID(), k -> new Hold());
        ItemStack stack = player.getMainHandItem();
        switch (msg.op()) {
            case GunInputPacket.TRIGGER -> {
                if (msg.down() && !h.trigger) {
                    h.pressed = true;
                    stopSingles(player, stack); // a round at a time: the trigger stops loading to fire what's in
                }
                h.trigger = msg.down();
            }
            case GunInputPacket.AIM -> h.aiming = msg.down();
            // Jams 2026-12-13: R on a bolt or pump whose round isn't worked into the chamber works it (rounds still in the
            // feed); it reloads only when the gun is empty or a round is already chambered. A jam is cleared first. Decided
            // here as well as on the client, so a press the tick after a shot (before the stack has synced) still bolts.
            case GunInputPacket.RELOAD -> {
                if (wantsRack(stack)) rack(player, stack);
                else reload(player, stack);
            }
            case GunInputPacket.SELECT -> select(player, stack);
            case GunInputPacket.RACK -> rack(player, stack);
            default -> {
            }
        }
    }

    public static boolean aiming(Player player) {
        Hold h = HOLDS.get(player.getUUID());
        return h != null && h.aiming;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HOLDS.remove(event.getEntity().getUUID());
    }

    // --- the state on the stack ----------------------------------------------------------------------

    public static GunState state(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return GunState.decode(t == null ? "" : t.getString(STATE));
    }

    private static void save(ItemStack stack, GunState s, String before) {
        String now = s.encode();
        if (!now.equals(before)) stack.getOrCreateTag().putString(STATE, now);
    }

    // --- each tick ------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        ItemStack stack = player.getMainHandItem();
        Hold h = HOLDS.get(player.getUUID());
        Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
        movement(player, p, h);
        if (p == null || p.family != Family.LOCKWORK && p.family != Family.BELLOWS) {
            if (h != null) {
                h.trigger = false;
                h.pressed = false;
                h.aiming = false;
            }
            return;
        }
        if (h == null) h = HOLDS.computeIfAbsent(player.getUUID(), k -> new Hold());
        if (p.hands != Hands.ONE) freeOffhand(player);
        if (p.is("no_sprint") && player.isSprinting()) player.setSprinting(false);
        GunState s = state(stack);
        String before = s.encode();
        long now = player.level().getGameTime();
        if (p.family == Family.BELLOWS) {
            if (GunRules.reloadDone(s, now)) refill(player, stack, p, s);
            if (h.trigger) spray(player, stack, p, s, h, now);
            save(stack, s, before);
            return;
        }
        if (GunRules.reloadDone(s, now)) finishReload(player, stack, p, s);
        GunRules.spin(p, s, h.trigger);
        boolean pressed = h.pressed;
        h.pressed = false;
        if (GunRules.wants(p, s, pressed, h.trigger)) {
            GunRules.Outcome o = GunRules.fire(p, s, now, player.getRandom().nextDouble(), player.getRandom().nextDouble());
            switch (o) {
                case FIRED -> shoot(player, stack, p, s, h, now);
                case CRACKED -> crack(player, stack);
                case MISFIRE -> fx(player, ShotFxPacket.JAM, p, List.of());
                case EMPTY, JAMMED, RACK, NOT_READY -> {
                    // a dead click on a press, and now and then while an auto trigger is held on nothing
                    if (pressed || player.tickCount - h.clickedAt > 8) {
                        h.clickedAt = player.tickCount;
                        fx(player, o == GunRules.Outcome.EMPTY ? ShotFxPacket.CLICK : ShotFxPacket.JAM, p, List.of());
                    }
                }
                default -> {
                }
            }
        }
        save(stack, s, before);
    }

    /** A heavy frame slows its carrier; aiming slows anyone, as drawing a bow does. */
    private static void movement(ServerPlayer player, Profile p, Hold h) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        double slow = p == null ? 0 : p.get("slow");
        double aim = p != null && h != null && h.aiming ? 0.35 : 0;
        set(speed, SLOW, "Lockwork burden", -slow);
        set(speed, AIM_SLOW, "Lockwork aim", -aim);
    }

    private static void set(AttributeInstance a, UUID id, String name, double v) {
        AttributeModifier m = a.getModifier(id);
        if (m != null && Math.abs(m.getAmount() - v) < 1e-6) return;
        if (m != null) a.removeModifier(id);
        if (v != 0) a.addTransientModifier(new AttributeModifier(id, name, v, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** A two-handed build wants the off hand: what's in it goes into the pack (or stays, if the pack is full). */
    private static void freeOffhand(ServerPlayer player) {
        ItemStack off = player.getOffhandItem();
        if (off.isEmpty()) return;
        ItemStack moved = off.copy();
        if (player.getInventory().add(moved) && moved.isEmpty()) player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        else if (moved.getCount() < off.getCount()) player.setItemSlot(EquipmentSlot.OFFHAND, moved);
    }

    // --- a shot -----------------------------------------------------------------------------------------

    private static void shoot(ServerPlayer player, ItemStack stack, Profile p, GunState s, Hold h, long now) {
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/assembly/lockwork");
        ServerLevel level = player.serverLevel();
        boolean moving = player.getDeltaMovement().horizontalDistanceSqr() > 0.003;
        boolean crouched = player.isCrouching();
        boolean full = player.getOffhandItem().isEmpty() || p.hands == Hands.ONE;
        double spread = GunRules.spread(p, s, now, h.aiming, moving, crouched) * (full ? 1 : 2);
        int pellets = Math.max(1, p.getInt("pellets"));
        double range = p.get("range") > 0 ? p.get("range") : 40;
        double damage = p.get("damage") * metal(s.metal, 1);
        CastContext ctx = context(player, p);
        Vec3 eye = player.getEyePosition();
        // the barrel's drift (GunRules.sway): the same loop the shooter sees their sights wander on
        double[] sway = GunRules.sway(p, player.getId(), now, h.aiming, moving, crouched, GunRules.swayHeat(p, s, now));
        Vec3 look = Vec3.directionFromRotation((float) (player.getXRot() + sway[1]), (float) (player.getYRot() + sway[0]));
        if (p.is("homing")) look = home(ctx, eye, look, range);
        int pierce = Math.max(0, p.getInt("pierce")) + (s.metal.contains("netherite") ? 1 : 0);
        boolean rail = p.delivery.equals("railshot");
        List<Vec3> ends = new ArrayList<>();
        for (int i = 0; i < pellets; i++) {
            Vec3 dir = scatter(look, spread, player.getRandom());
            Vec3 end = Targeting.blockEnd(ctx, eye, dir, range);
            // Gore (Jams 2026-12-11): a creature with a body plan is met at its limbs as drawn, wherever they reach out
            // of its box; a round passes between them.
            java.util.LinkedHashMap<LivingEntity, Double> met = com.jams.relicforge.gore.LimbAim.along(level, eye, end,
                    Targeting.alongRay(ctx, eye, end, 0.05), t -> Targeting.isValidTarget(ctx, t));
            met.keySet().removeIf(t -> !wanted(p, t));
            // The horde's flow tier (brief B): a crowd body nearer than the first creature takes the round instead.
            double firstAt = met.isEmpty() ? end.distanceTo(eye) : met.values().iterator().next();
            double crowd = com.jams.relicforge.horde.HordeService.shot(level, eye, end, firstAt, damage, player);
            if (crowd >= 0 && !rail) {
                end = eye.add(end.subtract(eye).normalize().scale(crowd));
                if (p.delivery.equals("cluster_shot")) burst(ctx, player, p, s, end, damage * 0.5);
                ends.add(end);
                continue;
            }
            List<LivingEntity> hits = new ArrayList<>(met.keySet());
            int left = rail ? hits.size() : Math.min(hits.size(), 1 + pierce);
            for (int k = 0; k < left; k++) {
                LivingEntity t = hits.get(k);
                final int kk = k;
                final boolean through = rail || k < left - 1;
                // Gore: the round's line, so it leaves its entry and (going on) its exit (gore.GoreStyles.shot).
                com.jams.relicforge.gore.GoreStyles.shot(eye, dir, through, p.delivery, () -> {
                    hit(ctx, player, p, s, t, damage * (kk == 0 ? 1 : 0.7));
                    return null;
                });
                if (k == left - 1 && !rail) end = eye.add(end.subtract(eye).normalize().scale(met.get(t)));
            }
            if (p.delivery.equals("cluster_shot")) burst(ctx, player, p, s, end, damage * 0.5);
            ends.add(end);
        }
        if (player.getRandom().nextFloat() < 0.25f && !player.getAbilities().instabuild)
            stack.hurtAndBreak(1, player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        fx(player, ShotFxPacket.SHOT, p, muzzle(player), ends, (float) GunRules.kick(p, player.isCrouching()), ShotFxPacket.SOUND);
        sound(level, player, p, stack);
    }

    /** The relic machinery a shot borrows: its elements colour it and name its damage; plain shot is kinetic. */
    static CastContext context(ServerPlayer player, Profile p, SprayRules.Fuel fuel) {
        if (fuel == null || !p.elements.isEmpty()) return context(player, p);
        RelicGenome g = new RelicGenome(Frames.seed(player.getMainHandItem(), player), com.jams.relicforge.core.relic.Rarity.COMMON, 1, 1.0,
                "cone", "", List.of(), List.of(), List.of(), fuel == SprayRules.Fuel.LAVA || fuel == SprayRules.Fuel.MOLTEN ? List.of("fire")
                : fuel == SprayRules.Fuel.WATER ? List.of("water") : List.of(), List.of(), List.of(), "", List.of(), "", "", null);
        return CastContext.of(player, g, 1.0);
    }

    public static CastContext context(ServerPlayer player, Profile p) {
        RelicGenome g = new RelicGenome(Frames.seed(player.getMainHandItem(), player), com.jams.relicforge.core.relic.Rarity.COMMON, 1, 1.0,
                p.delivery.isEmpty() ? "bolt" : p.delivery, "", List.of(), List.of(), List.of(), p.elements, List.of(), List.of(),
                "", List.of(), "", "", null);
        return CastContext.of(player, g, 1.0);
    }

    /** Whether target runes on the source let this target be hit (none: anyone the relic rules allow). */
    public static boolean wanted(Profile p, LivingEntity t) {
        if (p.targets.isEmpty()) return true;
        for (String r : p.targets) {
            switch (r) {
                case "monsters" -> {
                    if (t instanceof Enemy) return true;
                }
                case "undead" -> {
                    if (t.getMobType() == MobType.UNDEAD) return true;
                }
                case "players" -> {
                    if (t instanceof Player) return true;
                }
                default -> {
                    if (t instanceof Enemy || t instanceof net.minecraft.world.entity.Mob m && m.getTarget() != null) return true;
                }
            }
        }
        return false;
    }

    private static void hit(CastContext ctx, ServerPlayer player, Profile p, GunState s, LivingEntity t, double damage) {
        if (s.metal.contains("gold") && t.getMobType() == MobType.UNDEAD) damage *= 1.5;
        if (s.metal.contains("netherite")) damage *= Math.min(1.5, 1 + 0.025 * t.getArmorValue());
        boolean dealt = AfflictionService.damage(ctx, t, damage);
        if (!dealt) return;
        double push = p.get("push");
        if (push != 0) {
            Vec3 d = t.position().subtract(player.position()).normalize().scale(0.4 * push);
            t.push(d.x, 0.1 * Math.abs(push), d.z);
            t.hurtMarked = true;
        }
        for (String e : p.onHit) {
            switch (e) {
                case "ignite" -> t.setSecondsOnFire(3);
                case "frost" -> {
                    t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), player);
                    t.setTicksFrozen(Math.min(t.getTicksRequiredToFreeze() + 40, t.getTicksFrozen() + 40));
                }
                case "arc" -> arc(ctx, player, p, s, t, damage * 0.5);
                default -> {
                }
            }
        }
        if (p.is("mark")) t.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0), player);
        if (p.get("mend") > 0) player.heal((float) (damage * 0.1 * p.get("mend")));
    }

    /** Surge on the shot leaps to the nearest others (further on copper shot). */
    private static void arc(CastContext ctx, ServerPlayer player, Profile p, GunState s, LivingEntity from, double damage) {
        int hops = Math.max(1, p.getInt("chain"));
        double reach = s.metal.contains("copper") ? 6 : 4;
        LivingEntity at = from;
        List<LivingEntity> done = new ArrayList<>(List.of(from));
        for (int i = 0; i < hops; i++) {
            LivingEntity next = null;
            double best = reach * reach;
            for (LivingEntity e : Targeting.around(ctx, at.position(), reach)) {
                if (done.contains(e) || !wanted(p, e)) continue;
                double d = e.distanceToSqr(at);
                if (d < best) {
                    best = d;
                    next = e;
                }
            }
            if (next == null) return;
            AfflictionService.damage(ctx, next, damage);
            fx(player, ShotFxPacket.SHOT, p, at.getEyePosition(), List.of(next.getEyePosition()), 0f, ShotFxPacket.BEAM);
            done.add(next);
            at = next;
        }
    }

    /** Cluster shot bursts where it lands. */
    private static void burst(CastContext ctx, ServerPlayer player, Profile p, GunState s, Vec3 at, double damage) {
        for (LivingEntity e : Targeting.inArea(ctx, at, 2.5)) if (wanted(p, e)) AfflictionService.damage(ctx, e, damage);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        player.serverLevel().playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    /** Where along the shot it met {@code t}. */
    private static Vec3 closest(LivingEntity t, Vec3 eye, Vec3 dir, Vec3 end) {
        return t.getBoundingBox().inflate(0.05).clip(eye, end).orElse(end);
    }

    /** A homing shot bends toward the valid target nearest its line, within a narrow cone. */
    private static Vec3 home(CastContext ctx, Vec3 eye, Vec3 look, double range) {
        LivingEntity best = null;
        double bestDot = Math.cos(Math.toRadians(6));
        for (LivingEntity e : Targeting.inArea(ctx, eye.add(look.scale(range / 2)), range / 2)) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye).normalize();
            double d = to.dot(look);
            if (d > bestDot) {
                bestDot = d;
                best = e;
            }
        }
        return best == null ? look : best.getBoundingBox().getCenter().subtract(eye).normalize();
    }

    static Vec3 scatter(Vec3 look, double degrees, net.minecraft.util.RandomSource r) {
        if (degrees <= 0) return look;
        double a = Math.toRadians(degrees) * Math.sqrt(r.nextDouble());
        double t = r.nextDouble() * Math.PI * 2;
        Vec3 up = Math.abs(look.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = look.cross(up).normalize(), v = look.cross(u).normalize();
        return look.scale(Math.cos(a)).add(u.scale(Math.sin(a) * Math.cos(t))).add(v.scale(Math.sin(a) * Math.sin(t))).normalize();
    }

    /** Cast shot's metal: gold and netherite bite differently ({@link #hit}); copper reaches further with Surge. */
    static double metal(String metal, double fallback) {
        return metal.contains("netherite") ? 1.1 : metal.contains("diamond") ? 1.05 : fallback;
    }

    /**
     * The report: Vunsunta's recorded shots per class (tools/import_gun_pack.py, Jams 2026-12-11), several takes each so a
     * burst doesn't repeat. Sent to each player by distance: the close report within about 48 blocks, the distant one
     * (a duller crack rolling in) from 24 out to 192, a suppressor's only near. A coil shot is its own synthesised snap.
     */
    /** The report a gun makes: coil, heavy, shotgun, compact, marksman or rifle (the sound files' classes). */
    public static String soundClass(Profile p, ItemStack stack) {
        String cls;
        if (p.is("coil")) cls = "coil";
        else if (p.hands == Hands.HIP) cls = "heavy";
        else if (p.getInt("pellets") > 1) cls = "shotgun";
        else if (p.hands == Hands.ONE) cls = "compact";
        else {
            var a = Frames.assembly(stack);
            String lock = a == null || a.part("lock") == null ? "" : a.part("lock").variant();
            String barrel = a == null || a.part("barrel") == null ? "" : a.part("barrel").variant();
            cls = lock.equals("bolt") || (lock.equals("semi") && (barrel.equals("long") || barrel.equals("bull"))) ? "marksman" : "rifle";
        }
        return cls;
    }

    /** The near report's sound name for a gun. */
    public static String nearSound(Profile p, ItemStack stack) {
        return p.is("muffle") ? "shot_suppressed" : "shot_" + soundClass(p, stack);
    }

    /**
     * A shot heard by everyone else in range (the shooter hears their own in their head, GunClient): the near report
     * placed at the gun, and past 24 blocks the distant one fading in.
     */
    private static void sound(ServerLevel level, ServerPlayer player, Profile p, ItemStack stack) {
        String cls = soundClass(p, stack);
        boolean hush = p.is("muffle");
        // Gunfire carries (brief question 9 A): crowds come to it; a muffled shot carries a third as far.
        com.jams.relicforge.horde.HordeService.noise(level, player.getX(), player.getY(), player.getZ(), hush ? 24 : 80, hush ? 0.4f : 1f);
        String near = hush ? "shot_suppressed" : "shot_" + cls;
        String far = hush || cls.equals("coil") ? null : "far_" + cls;
        float pitch = 1 + (player.getRandom().nextFloat() - 0.5f) * 0.06f;
        long seed = player.getRandom().nextLong();
        double x = player.getX(), y = player.getEyeY(), z = player.getZ();
        var nearEv = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(com.jams.relicforge.registry.ModSounds.gun(near));
        var farEv = far == null ? null : net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(com.jams.relicforge.registry.ModSounds.gun(far));
        for (ServerPlayer to : level.players()) {
            if (to == player) continue;
            double d = Math.sqrt(to.distanceToSqr(x, y, z));
            if (d < (hush ? 24 : 48))
                to.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(nearEv, SoundSource.PLAYERS, x, y, z,
                        hush ? 1f : 1.5f, pitch, seed));
            if (farEv != null && d > 24 && d < 192)
                to.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(farEv, SoundSource.PLAYERS, x, y, z,
                        (float) Math.min(1, (d - 24) / 24), pitch, seed));
        }
    }

    // --- the hands' other work ---------------------------------------------------------------------------

    /** Whether R should work the action instead of reloading: a jam, or a bolt or pump not worked with rounds left. */
    static boolean wantsRack(ItemStack stack) {
        Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
        if (p == null || p.family != Family.LOCKWORK) return false;
        GunState s = state(stack);
        if (s.jammed) return true;
        FireMode m = GunRules.mode(p, s);
        return (m == FireMode.BOLT || m == FireMode.PUMP) && !s.chambered && s.rounds > 0;
    }

    private static void reload(ServerPlayer player, ItemStack stack) {
        Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
        if (p == null || !p.ready()) return;
        GunState s = state(stack);
        String before = s.encode();
        long now = player.level().getGameTime();
        if (p.family == Family.BELLOWS) {
            if (GunRules.cancelReload(s, now)) {
                save(stack, s, before);
                return;
            }
            if (s.rounds >= (int) p.get("tank") || !player.getAbilities().instabuild && fuel(player, s) < 0) {
                fx(player, ShotFxPacket.CLICK, p, List.of());
                return;
            }
            s.reloadAt = now + 30;
            fx(player, ShotFxPacket.RELOAD, p, List.of());
            player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.6f, 0.9f);
            save(stack, s, before);
            return;
        }
        if (s.reloading(now)) {
            // pressed again mid-reload: stopped, what's in stays in (Jams 2026-12-10)
            GunRules.cancelReload(s, now);
            fx(player, ShotFxPacket.LOADED, p, List.of());
            save(stack, s, before);
            return;
        }
        if (!p.is("coil") && !player.getAbilities().instabuild && shot(player) < 0) {
            fx(player, ShotFxPacket.CLICK, p, List.of()); // nothing to load
            return;
        }
        if (!GunRules.startReload(p, s, now)) return;
        fx(player, ShotFxPacket.RELOAD, p, List.of()); // the hands' sounds come on the reload's beats (GunClient.reloadBeats)
        save(stack, s, before);
    }

    /** A feed loaded a round at a time stops between rounds when the trigger is pressed. */
    private static void stopSingles(ServerPlayer player, ItemStack stack) {
        Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
        if (p == null || !GunRules.singles(p)) return;
        GunState s = state(stack);
        String before = s.encode();
        if (!GunRules.cancelReload(s, player.level().getGameTime())) return;
        fx(player, ShotFxPacket.LOADED, p, List.of());
        save(stack, s, before);
    }

    /** The reload's end: the feed takes what the pack has, or what Mana pays for on a coil feed. */
    private static void finishReload(ServerPlayer player, ItemStack stack, Profile p, GunState s) {
        if (GunRules.singles(p)) {
            finishOne(player, p, s);
            return;
        }
        int cap = GunRules.capacity(p);
        int want = cap - s.rounds;
        String metal = s.metal;
        int got = 0;
        if (player.getAbilities().instabuild) {
            got = want;
            if (metal.isEmpty()) metal = p.is("coil") ? "" : "iron";
        } else if (p.is("coil")) {
            var core = com.jams.relicforge.spatial.SpatialCore.get(player).orElse(null);
            if (core != null) {
                var pool = core.pool(com.jams.relicforge.core.cast.ResourceKind.MANA);
                while (got < want && pool.trySpend(COIL_MANA)) got++;
            }
            metal = "";
        } else {
            var inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize() && got < want; i++) {
                ItemStack it = inv.getItem(i);
                if (!(it.getItem() instanceof CastShotItem)) continue;
                int take = Math.min(want - got, it.getCount());
                metal = CastShotItem.metal(it);
                it.shrink(take);
                got += take;
            }
        }
        GunRules.loaded(s, s.rounds + got, metal);
        fx(player, ShotFxPacket.LOADED, p, List.of());
    }

    /** One round of a singly loaded feed: taken from the pack, and the next begun while there's room and rounds. */
    private static void finishOne(ServerPlayer player, Profile p, GunState s) {
        long now = player.level().getGameTime();
        String metal = s.metal;
        boolean got = player.getAbilities().instabuild;
        if (got && metal.isEmpty()) metal = "iron";
        if (!got) {
            int i = shot(player);
            if (i >= 0) {
                ItemStack it = player.getInventory().getItem(i);
                metal = CastShotItem.metal(it);
                it.shrink(1);
                got = true;
            }
        }
        if (!got) {
            GunRules.cancelReload(s, now);
            s.reloadAt = 0;
            fx(player, ShotFxPacket.LOADED, p, List.of());
            return;
        }
        boolean more = player.getAbilities().instabuild || shot(player) >= 0;
        boolean next = GunRules.loadedOne(p, s, metal, more, now);
        player.serverLevel().playSound(null, player.blockPosition(), com.jams.relicforge.registry.ModSounds.gun("shell_in"),
                SoundSource.PLAYERS, 0.8f, 0.97f + 0.02f * s.rounds);
        fx(player, next ? ShotFxPacket.RELOAD : ShotFxPacket.LOADED, p, List.of());
    }

    // --- a Bellows piece ------------------------------------------------------------------------------------

    /** The tank's brew (a brew fuel's whole potion), kept beside its state. */
    public static final String TANK_BREW = "TankBrew";

    /** A held stream: the pump draws from the tank, the nozzle throws it in a cone, what's in it is struck a few times a second. */
    private static void spray(ServerPlayer player, ItemStack stack, Profile p, GunState s, Hold h, long now) {
        if (now % 20 == 0) com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/assembly/bellows");
        if (!p.ready() || s.reloading(now)) return;
        if (s.jammed) {
            if (h.pressed || player.tickCount - h.clickedAt > 10) {
                h.clickedAt = player.tickCount;
                fx(player, ShotFxPacket.JAM, p, List.of());
            }
            return;
        }
        SprayRules.Fuel fuel = SprayRules.Fuel.of(s.metal);
        int draw = player.getAbilities().instabuild ? 0 : SprayRules.draw(p.get("flow", 50), now);
        if (fuel == null || s.rounds <= 0 && !player.getAbilities().instabuild) {
            if (player.tickCount - h.clickedAt > 10) {
                h.clickedAt = player.tickCount;
                fx(player, ShotFxPacket.CLICK, p, List.of());
            }
            return;
        }
        s.rounds = Math.max(0, s.rounds - draw);
        double heat = s.heat(now, p.get("cool", com.jams.relicforge.core.assembly.AssemblyCompiler.COOL)) + p.get("heat", 0.01);
        s.setHeat(heat, now);
        if (heat >= GunRules.OVERHEAT && !p.is("jam_free")) s.jammed = true; // the pump seizes hot: clear it (Shift + right mouse)
        ServerLevel level = player.serverLevel();
        double cone = SprayRules.cone(p, h.aiming), reach = SprayRules.reach(p, h.aiming);
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        CastContext ctx = context(player, p, fuel);
        Vec3 end = Targeting.blockEnd(ctx, eye, look, reach);
        if (now % SprayRules.HIT_EVERY == 0) {
            net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(eye, eye).inflate(reach);
            for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
                Vec3 at = t.getBoundingBox().getCenter().subtract(eye);
                if (!SprayRules.inCone(look.x, look.y, look.z, at.x, at.y, at.z, cone, reach)) continue;
                if (!fuel.mist() && !Targeting.isValidTarget(ctx, t)) continue;
                if (fuel.mist() && t instanceof Player other && !com.jams.relicforge.support.Allies.pvp(player, other)
                        && !player.isAlliedTo(other) && !com.jams.relicforge.party.Crews.same(player, other)) continue;
                if (!wanted(p, t)) continue;
                if (!sees(level, eye, t)) continue;
                sprayed(ctx, player, stack, p, fuel, t);
            }
            if (fuel == SprayRules.Fuel.WATER) douse(level, player, end);
        }
        if (now % 2 == 0) fx(player, ShotFxPacket.SPRAY, p, muzzle(player), List.of(end), 0f, fuelFlag(fuel));
        if (now % 6 == 0) level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                fuel == SprayRules.Fuel.LAVA || fuel == SprayRules.Fuel.MOLTEN ? SoundEvents.FIRECHARGE_USE : SoundEvents.BOAT_PADDLE_WATER,
                SoundSource.PLAYERS, 0.35f, fuel == SprayRules.Fuel.LAVA ? 0.6f : 1.2f);
        if (player.getRandom().nextFloat() < 0.01f && !player.getAbilities().instabuild)
            stack.hurtAndBreak(1, player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
    }

    private static boolean sees(ServerLevel level, Vec3 eye, LivingEntity t) {
        Vec3 to = t.getBoundingBox().getCenter();
        return level.clip(new net.minecraft.world.level.ClipContext(eye, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, null)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /** One hit of the stream on a creature, by its fuel. */
    private static void sprayed(CastContext ctx, ServerPlayer player, ItemStack stack, Profile p, SprayRules.Fuel fuel, LivingEntity t) {
        double potency = p.get("potency", 1);
        double dmg = SprayRules.damage(fuel, p.get("damage") * potency, t.isSensitiveToWater());
        if (dmg > 0) AfflictionService.damage(ctx, t, dmg);
        switch (fuel) {
            case LAVA -> t.setSecondsOnFire(4);
            case MOLTEN -> {
                t.setSecondsOnFire(2);
                t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), player);
                // the slag sets: a creature caught in it long enough has its armour shredded
                MobEffectInstance slow = t.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                if (slow != null && slow.getAmplifier() >= 1) t.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0), player);
                shred(t);
            }
            case WATER -> {
                t.clearFire();
                Vec3 d = t.position().subtract(player.position()).normalize().scale(0.25 * potency);
                t.push(d.x, 0.05, d.z);
                t.hurtMarked = true;
            }
            case BREW -> {
                CompoundTag tag = stack.getTag();
                com.jams.relicforge.alchemy.BrewNbt.read(tag == null ? new CompoundTag() : tag.getCompound(TANK_BREW))
                        .ifPresent(b -> com.jams.relicforge.alchemy.AlchemyService.dose(t, b, 0.2 * potency, player));
            }
            case POTION -> {
                String id = state(stack).metal.substring("potion:".length());
                var potion = net.minecraftforge.registries.ForgeRegistries.POTIONS.getValue(net.minecraft.resources.ResourceLocation.tryParse(id));
                if (potion == null) return;
                for (MobEffectInstance e : potion.getEffects()) {
                    if (e.getEffect().isInstantenous()) e.getEffect().applyInstantenousEffect(player, player, t, e.getAmplifier(), 0.25 * potency);
                    else t.addEffect(new MobEffectInstance(e.getEffect(), Math.max(20, (int) (e.getDuration() * 0.1 * potency)), e.getAmplifier()), player);
                }
            }
        }
    }

    private static final UUID SHRED = UUID.fromString("5b0f8e4e-3f43-4d6c-9a3e-6a1b7c2e9f12");

    /** Set slag shreds armour for a while: a flat cut that the next coat renews. */
    private static void shred(LivingEntity t) {
        AttributeInstance armor = t.getAttribute(Attributes.ARMOR);
        if (armor == null) return;
        armor.removeModifier(SHRED);
        armor.addTransientModifier(new AttributeModifier(SHRED, "Bellows slag", -0.3, AttributeModifier.Operation.MULTIPLY_TOTAL));
        SHREDDED.put(t.getUUID(), t.level().getGameTime() + 100);
    }

    private static final Map<UUID, Long> SHREDDED = new HashMap<>();

    @SubscribeEvent
    public static void onLiving(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide || SHREDDED.isEmpty()) return;
        Long until = SHREDDED.get(e.getUUID());
        if (until == null || e.level().getGameTime() < until) return;
        SHREDDED.remove(e.getUUID());
        AttributeInstance armor = e.getAttribute(Attributes.ARMOR);
        if (armor != null) armor.removeModifier(SHRED);
    }

    /** Water puts out the fire it lands on. */
    private static void douse(ServerLevel level, ServerPlayer player, Vec3 at) {
        net.minecraft.core.BlockPos c = net.minecraft.core.BlockPos.containing(at);
        for (net.minecraft.core.BlockPos b : net.minecraft.core.BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
            if (level.getBlockState(b).is(net.minecraft.tags.BlockTags.FIRE) && com.jams.relicforge.cast.Casters.mayEdit(level, player, b, level.getBlockState(b))) {
                level.removeBlock(b, false);
                level.playSound(null, b, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.4f);
            }
        }
    }

    static int fuelFlag(SprayRules.Fuel f) {
        return f == null ? 0 : (f.ordinal() + 1) << 5;
    }

    /** The R key on a Bellows piece, done: the tank takes what the pack's containers hold, one fuel at a time. */
    private static void refill(ServerPlayer player, ItemStack stack, Profile p, GunState s) {
        int cap = (int) p.get("tank");
        s.reloadAt = 0;
        if (player.getAbilities().instabuild) {
            if (s.metal.isEmpty()) s.metal = "lava";
            s.rounds = cap;
            fx(player, ShotFxPacket.LOADED, p, List.of());
            return;
        }
        var inv = player.getInventory();
        boolean any = false;
        for (int i = 0; i < inv.getContainerSize() && s.rounds < cap; i++) {
            ItemStack it = inv.getItem(i);
            Pour pour = pour(it);
            if (pour == null || !SprayRules.fits(s.rounds > 0 ? s.metal : "", s.rounds, pour.key) || s.rounds + pour.mb > cap) continue;
            s.metal = pour.key;
            s.rounds += pour.mb;
            if (pour.brew != null) stack.getOrCreateTag().put(TANK_BREW, pour.brew);
            it.shrink(1);
            if (!pour.left.isEmpty() && !inv.add(pour.left)) player.drop(pour.left, false);
            any = true;
        }
        if (!any) return;
        fx(player, ShotFxPacket.LOADED, p, List.of());
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.BUCKET_FILL_LAVA, SoundSource.PLAYERS, 0.6f, 1.1f);
    }

    /** What a container in the pack pours into a tank: its fuel's key, how much, what's left in the hand, and a brew. */
    private record Pour(String key, int mb, ItemStack left, @javax.annotation.Nullable CompoundTag brew) {}

    @javax.annotation.Nullable
    private static Pour pour(ItemStack it) {
        if (it.is(net.minecraft.world.item.Items.LAVA_BUCKET)) return new Pour("lava", SprayRules.BUCKET, new ItemStack(net.minecraft.world.item.Items.BUCKET), null);
        // Thread D: lamp oil pours in as a burning fluid, a bottle's worth.
        if (com.jams.relicforge.city.goods.CityGoods.is(it, "lamp_oil")) return new Pour("lava", SprayRules.BOTTLE, ItemStack.EMPTY, null);
        if (it.is(net.minecraft.world.item.Items.WATER_BUCKET)) return new Pour("water", SprayRules.BUCKET, new ItemStack(net.minecraft.world.item.Items.BUCKET), null);
        if (it.getItem() instanceof com.jams.relicforge.item.FlaskItem) {
            var b = com.jams.relicforge.alchemy.BrewNbt.fromStack(it).orElse(null);
            if (b == null) return null;
            return new Pour("brew:" + b.seed(), SprayRules.BOTTLE, ItemStack.EMPTY, com.jams.relicforge.alchemy.BrewNbt.write(b));
        }
        if (it.getItem() instanceof net.minecraft.world.item.PotionItem) {
            var potion = net.minecraft.world.item.alchemy.PotionUtils.getPotion(it);
            var id = net.minecraftforge.registries.ForgeRegistries.POTIONS.getKey(potion);
            if (id == null || potion.getEffects().isEmpty()) return null;
            return new Pour("potion:" + id, SprayRules.BOTTLE, new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE), null);
        }
        return null;
    }

    /** The first pack slot whose container fits the tank, or -1. */
    private static int fuel(ServerPlayer player, GunState s) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            Pour p = pour(inv.getItem(i));
            if (p != null && SprayRules.fits(s.rounds > 0 ? s.metal : "", s.rounds, p.key)) return i;
        }
        return -1;
    }

    /**
     * Right mouse on a tank, drain or other mod's fluid store with a Bellows piece: its tank draws lava, water, molten metal
     * or a brew from it, one fuel at a time. True if it drew any.
     */
    public static boolean drawFrom(ServerPlayer player, ItemStack stack, net.minecraft.core.BlockPos pos, net.minecraft.core.Direction face) {
        Profile p = Frames.profile(stack);
        if (p == null || p.family != Family.BELLOWS || !p.ready()) return false;
        var be = player.serverLevel().getBlockEntity(pos);
        if (be == null) return false;
        var handler = be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER, face).orElse(null);
        if (handler == null) return false;
        GunState s = state(stack);
        String before = s.encode();
        int room = (int) p.get("tank") - s.rounds;
        if (room <= 0) return false;
        for (int i = 0; i < handler.getTanks(); i++) {
            net.minecraftforge.fluids.FluidStack in = handler.getFluidInTank(i);
            if (in.isEmpty()) continue;
            String key = fuelKey(in);
            if (key == null || !SprayRules.fits(s.rounds > 0 ? s.metal : "", s.rounds, key)) continue;
            net.minecraftforge.fluids.FluidStack want = in.copy();
            want.setAmount(Math.min(room, in.getAmount()));
            net.minecraftforge.fluids.FluidStack got = handler.drain(want, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            if (got.isEmpty()) continue;
            s.metal = key;
            s.rounds += got.getAmount();
            if (key.startsWith("brew")) com.jams.relicforge.rune.WorksFluids.brewOf(got)
                    .ifPresent(b -> stack.getOrCreateTag().put(TANK_BREW, com.jams.relicforge.alchemy.BrewNbt.write(b)));
            save(stack, s, before);
            player.serverLevel().playSound(null, pos, SoundEvents.BUCKET_FILL_LAVA, SoundSource.BLOCKS, 0.6f, 1.2f);
            fx(player, ShotFxPacket.LOADED, p, List.of());
            return true;
        }
        return false;
    }

    @javax.annotation.Nullable
    static String fuelKey(net.minecraftforge.fluids.FluidStack f) {
        if (f.getFluid().isSame(net.minecraft.world.level.material.Fluids.LAVA)) return "lava";
        if (f.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER)) return "water";
        if (com.jams.relicforge.rune.WorksFluids.isMolten(f)) return "molten:" + com.jams.relicforge.rune.WorksFluids.source(f);
        if (com.jams.relicforge.rune.WorksFluids.isBrew(f)) return com.jams.relicforge.rune.WorksFluids.brewOf(f).map(b -> "brew:" + b.seed()).orElse(null);
        return null;
    }

    /** The first pack slot holding cast shot, or -1. */
    private static int shot(ServerPlayer player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() instanceof CastShotItem) return i;
        return -1;
    }

    private static void select(ServerPlayer player, ItemStack stack) {
        Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
        if (p == null) return;
        GunState s = state(stack);
        String before = s.encode();
        if (!GunRules.select(p, s)) return;
        fx(player, ShotFxPacket.SELECT, p, List.of());
        player.serverLevel().playSound(null, player.blockPosition(), com.jams.relicforge.registry.ModSounds.gun("select"), SoundSource.PLAYERS, 0.6f,
                GunRules.mode(p, s) == FireMode.SEMI ? 1.15f : GunRules.mode(p, s) == FireMode.BURST ? 1.0f : 0.9f);
        save(stack, s, before);
    }

    private static void rack(ServerPlayer player, ItemStack stack) {
        Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
        if (p == null) return;
        GunState s = state(stack);
        String before = s.encode();
        if (!GunRules.rack(p, s, player.level().getGameTime())) return;
        fx(player, ShotFxPacket.RACK, p, List.of());
        var lock = Frames.assembly(stack) == null ? null : Frames.assembly(stack).part("lock");
        boolean pump = lock != null && lock.variant().equals("pump");
        player.serverLevel().playSound(null, player.blockPosition(), com.jams.relicforge.registry.ModSounds.gun(pump ? "pump" : "rack"),
                SoundSource.PLAYERS, 0.9f, 0.96f + player.getRandom().nextFloat() * 0.08f);
        save(stack, s, before);
    }

    /** Far over its strain, the frame cracks on a shot: a quarter of its durability, and the lock jams. */
    private static void crack(ServerPlayer player, ItemStack stack) {
        if (!player.getAbilities().instabuild)
            stack.hurtAndBreak(Math.max(1, stack.getMaxDamage() / 4), player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        player.serverLevel().playSound(null, player.blockPosition(), com.jams.relicforge.registry.ModSounds.gun("jam"), SoundSource.PLAYERS, 0.9f, 0.8f);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.5f, 0.7f);
        fx(player, ShotFxPacket.CRACK, Frames.profile(stack), List.of());
    }

    // --- what others see -----------------------------------------------------------------------------------

    private static void fx(ServerPlayer player, int kind, Profile p, List<Vec3> ends) {
        fx(player, kind, p, muzzle(player), ends, kind == ShotFxPacket.SHOT ? (float) GunRules.kick(p, player.isCrouching()) : 0, 0);
    }

    private static void fx(ServerPlayer player, int kind, Profile p, Vec3 from, List<Vec3> ends, float kick, int extra) {
        int flags = extra;
        if (p != null) {
            if (p.is("muffle")) flags |= ShotFxPacket.MUFFLED;
            if (p.is("hider")) flags |= ShotFxPacket.HIDER;
            if (p.hands == Hands.HIP) flags |= ShotFxPacket.HEAVY;
            if (p.hands == Hands.ONE) flags |= ShotFxPacket.COMPACT;
            if (p.delivery.equals("cluster_shot")) flags |= ShotFxPacket.CLUSTER;
            if (p.delivery.equals("beam")) flags |= ShotFxPacket.BEAM;
        }
        int colour = p == null || p.elements.isEmpty() ? metalColour(state(player.getMainHandItem()).metal)
                : com.jams.relicforge.cast.ElementStyle.of(p.elements.get(0)).color();
        ShotFxPacket msg = new ShotFxPacket(player.getId(), kind, flags, from, ends, colour, kick);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), msg);
    }

    /**
     * Roughly where the muzzle is for everyone watching: ahead of the eye on the side of the hand that holds the piece,
     * further out for a shouldered gun and lower for one carried at the hip. The shooter's own view draws from the model's
     * real muzzle instead.
     */
    static Vec3 muzzle(Player player) {
        Vec3 look = player.getLookAngle();
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        if (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT) right = right.scale(-1);
        Profile p = Frames.profile(player.getMainHandItem());
        Hands h = p == null ? Hands.TWO : p.hands;
        double ahead = h == Hands.ONE ? 0.8 : h == Hands.HIP ? 1.3 : 1.2;
        double side = h == Hands.ONE ? 0.36 : 0.22;
        double down = h == Hands.HIP ? 0.55 : h == Hands.ONE ? 0.25 : 0.18;
        return player.getEyePosition().add(look.scale(ahead)).add(right.scale(side)).add(0, -down, 0);
    }

    static int metalColour(String metal) {
        if (metal.contains("copper")) return 0xFFB27A;
        if (metal.contains("gold")) return 0xFFE27A;
        if (metal.contains("netherite")) return 0xC9A0FF;
        return metal.isEmpty() ? 0x9FE8FF : 0xFFE8B0; // a coil's Mana bolt, or hot iron
    }
}
