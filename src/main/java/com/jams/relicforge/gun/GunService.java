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
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.item.CastShotItem;
import com.jams.relicforge.network.GunInputPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShotFxPacket;
import com.jams.relicforge.workshop.Lockwork;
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
                if (msg.down() && !h.trigger) h.pressed = true;
                h.trigger = msg.down();
            }
            case GunInputPacket.AIM -> h.aiming = msg.down();
            case GunInputPacket.RELOAD -> reload(player, stack);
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
        Profile p = Lockwork.is(stack) ? Lockwork.profile(stack) : null;
        movement(player, p, h);
        if (p == null || p.family != Family.LOCKWORK) {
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
        Vec3 look = player.getLookAngle();
        if (p.is("homing")) look = home(ctx, eye, look, range);
        int pierce = Math.max(0, p.getInt("pierce")) + (s.metal.contains("netherite") ? 1 : 0);
        boolean rail = p.delivery.equals("railshot");
        List<Vec3> ends = new ArrayList<>();
        for (int i = 0; i < pellets; i++) {
            Vec3 dir = scatter(look, spread, player.getRandom());
            Vec3 end = Targeting.blockEnd(ctx, eye, dir, range);
            List<LivingEntity> hits = Targeting.alongRay(ctx, eye, end, 0.05);
            hits.removeIf(t -> !wanted(p, t));
            int left = rail ? hits.size() : Math.min(hits.size(), 1 + pierce);
            for (int k = 0; k < left; k++) {
                LivingEntity t = hits.get(k);
                hit(ctx, player, p, s, t, damage * (k == 0 ? 1 : 0.7));
                if (k == left - 1 && !rail) end = closest(t, eye, dir, end);
            }
            if (p.delivery.equals("cluster_shot")) burst(ctx, player, p, s, end, damage * 0.5);
            ends.add(end);
        }
        if (player.getRandom().nextFloat() < 0.25f && !player.getAbilities().instabuild)
            stack.hurtAndBreak(1, player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        fx(player, ShotFxPacket.SHOT, p, ends);
        sound(level, player, p);
    }

    /** The relic machinery a shot borrows: its elements colour it and name its damage; plain shot is kinetic. */
    static CastContext context(ServerPlayer player, Profile p) {
        RelicGenome g = new RelicGenome(Lockwork.seed(player.getMainHandItem(), player), com.jams.relicforge.core.relic.Rarity.COMMON, 1, 1.0,
                p.delivery.isEmpty() ? "bolt" : p.delivery, "", List.of(), List.of(), List.of(), p.elements, List.of(), List.of(),
                "", List.of(), "", "", null);
        return CastContext.of(player, g, 1.0);
    }

    /** Whether target runes on the source let this target be hit (none: anyone the relic rules allow). */
    private static boolean wanted(Profile p, LivingEntity t) {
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

    private static void sound(ServerLevel level, ServerPlayer player, Profile p) {
        boolean muffled = p.is("muffle");
        boolean heavy = p.hands == Hands.HIP;
        float pitch = (heavy ? 0.7f : p.hands == Hands.ONE ? 1.35f : 1.0f) + (player.getRandom().nextFloat() - 0.5f) * 0.1f;
        if (muffled) {
            level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.DISPENSER_LAUNCH, SoundSource.PLAYERS, 0.4f, pitch * 1.4f);
            return;
        }
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS,
                heavy ? 2.2f : 1.6f, pitch);
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.DISPENSER_LAUNCH, SoundSource.PLAYERS, 0.5f, pitch * 1.2f);
        if (heavy) level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.25f, 1.9f);
    }

    // --- the hands' other work ---------------------------------------------------------------------------

    private static void reload(ServerPlayer player, ItemStack stack) {
        Profile p = Lockwork.is(stack) ? Lockwork.profile(stack) : null;
        if (p == null || !p.ready()) return;
        GunState s = state(stack);
        String before = s.encode();
        long now = player.level().getGameTime();
        if (!p.is("coil") && !player.getAbilities().instabuild && shot(player) < 0) {
            fx(player, ShotFxPacket.CLICK, p, List.of()); // nothing to load
            return;
        }
        if (!GunRules.startReload(p, s, now)) return;
        fx(player, ShotFxPacket.RELOAD, p, List.of());
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_START, SoundSource.PLAYERS, 0.8f, 0.9f);
        save(stack, s, before);
    }

    /** The reload's end: the feed takes what the pack has, or what Mana pays for on a coil feed. */
    private static void finishReload(ServerPlayer player, ItemStack stack, Profile p, GunState s) {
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
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 0.8f, 1.1f);
    }

    /** The first pack slot holding cast shot, or -1. */
    private static int shot(ServerPlayer player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() instanceof CastShotItem) return i;
        return -1;
    }

    private static void select(ServerPlayer player, ItemStack stack) {
        Profile p = Lockwork.is(stack) ? Lockwork.profile(stack) : null;
        if (p == null) return;
        GunState s = state(stack);
        String before = s.encode();
        if (!GunRules.select(p, s)) return;
        fx(player, ShotFxPacket.SELECT, p, List.of());
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.4f,
                GunRules.mode(p, s) == FireMode.SEMI ? 1.6f : GunRules.mode(p, s) == FireMode.BURST ? 1.3f : 1.0f);
        save(stack, s, before);
    }

    private static void rack(ServerPlayer player, ItemStack stack) {
        Profile p = Lockwork.is(stack) ? Lockwork.profile(stack) : null;
        if (p == null) return;
        GunState s = state(stack);
        String before = s.encode();
        if (!GunRules.rack(p, s, player.level().getGameTime())) return;
        fx(player, ShotFxPacket.RACK, p, List.of());
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.35f, 1.7f);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_MIDDLE, SoundSource.PLAYERS, 0.6f, 1.2f);
        save(stack, s, before);
    }

    /** Far over its strain, the frame cracks on a shot: a quarter of its durability, and the lock jams. */
    private static void crack(ServerPlayer player, ItemStack stack) {
        if (!player.getAbilities().instabuild)
            stack.hurtAndBreak(Math.max(1, stack.getMaxDamage() / 4), player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6f, 0.5f);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.5f, 0.7f);
        fx(player, ShotFxPacket.CRACK, Lockwork.profile(stack), List.of());
    }

    // --- what others see -----------------------------------------------------------------------------------

    private static void fx(ServerPlayer player, int kind, Profile p, List<Vec3> ends) {
        fx(player, kind, p, muzzle(player), ends, kind == ShotFxPacket.SHOT ? (float) GunRules.kick(p, player.isCrouching()) : 0, 0);
    }

    private static void fx(ServerPlayer player, int kind, Profile p, Vec3 from, List<Vec3> ends, float kick, int extra) {
        int flags = extra;
        if (p != null) {
            if (p.is("muffle")) flags |= ShotFxPacket.MUFFLED;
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

    /** Roughly where the muzzle is: ahead of the eye, toward the hand that holds it. */
    static Vec3 muzzle(Player player) {
        Vec3 look = player.getLookAngle();
        Vec3 right = new Vec3(-Mth.sin(player.getYRot() * Mth.DEG_TO_RAD + Mth.PI / 2), 0, Mth.cos(player.getYRot() * Mth.DEG_TO_RAD + Mth.PI / 2));
        return player.getEyePosition().add(look.scale(0.9)).add(right.scale(-0.3)).add(0, -0.2, 0);
    }

    static int metalColour(String metal) {
        if (metal.contains("copper")) return 0xFFB27A;
        if (metal.contains("gold")) return 0xFFE27A;
        if (metal.contains("netherite")) return 0xC9A0FF;
        return metal.isEmpty() ? 0x9FE8FF : 0xFFE8B0; // a coil's Mana bolt, or hot iron
    }
}
