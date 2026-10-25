package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Amalgam;
import com.jams.relicforge.core.blight.HiveLord;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.BlightFormPacket;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Blight's forms past ordinary blighted creatures (step 5): Amalgams, which wear the bodies their Hive has eaten
 * and shed them as they weaken ({@link Amalgam}), and the Hive Lord, one per Hive, its boss ({@link HiveLord}). The
 * Hive crowns its Lord ({@link Hives}); this class keeps what each creature wears, its health, its tearing loose, and
 * the Lord's boss bar, leash, phases and ground pulse. Drawn by {@code client.blight.BlightAmalgam}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightForms {
    private BlightForms() {}

    /** In persistent data: what a creature wears ("Worn", type ids), how many it grew ("Grown"), and "Lord". */
    static final String TAG = "relicforge_blight_form";
    private static final UUID AMALGAM = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000004");
    private static final UUID LORD = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000005");
    private static final UUID WARDEN = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000006");
    /** A Lord's or Warden's extra health for the party near it (as a Sovereign's, 16A). */
    private static final UUID PARTY = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000007");
    /** In persistent data: where a Warden keeps (its Knot), as a packed BlockPos. */
    static final String HOME = "relicforge_blight_home";

    public record Form(List<String> worn, int grown, boolean lord, boolean warden) {
        static final Form NONE = new Form(List.of(), 0, false, false);

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            ListTag l = new ListTag();
            for (String w : worn) l.add(StringTag.valueOf(w));
            t.put("Worn", l);
            t.putInt("Grown", grown);
            t.putBoolean("Lord", lord);
            t.putBoolean("Warden", warden);
            return t;
        }

        static Form load(CompoundTag t) {
            List<String> worn = new ArrayList<>();
            for (Tag w : t.getList("Worn", Tag.TAG_STRING)) worn.add(w.getAsString());
            return new Form(worn, t.getInt("Grown"), t.getBoolean("Lord"), t.getBoolean("Warden"));
        }
    }

    public static Form get(LivingEntity e) {
        CompoundTag d = e.getPersistentData();
        return d.contains(TAG) ? Form.load(d.getCompound(TAG)) : Form.NONE;
    }

    public static boolean lord(LivingEntity e) {
        return e.getPersistentData().contains(TAG) && e.getPersistentData().getCompound(TAG).getBoolean("Lord");
    }

    public static boolean warden(LivingEntity e) {
        return e.getPersistentData().contains(TAG) && e.getPersistentData().getCompound(TAG).getBoolean("Warden");
    }

    static void put(Mob mob, Form f) {
        mob.getPersistentData().put(TAG, f.save());
        modifier(mob, AMALGAM, "Blight amalgam", f.grown() * Amalgam.HEALTH_PER);
        modifier(mob, LORD, "Hive Lord", f.lord() ? HiveLord.HEALTH : 0);
        modifier(mob, WARDEN, "Hold Warden", f.warden() ? Sovereign.WARDEN_HEALTH : 0);
        sync(mob, f);
    }

    /** Takes every form off (when the Blight is cleared). */
    static void clear(Mob mob) {
        if (!mob.getPersistentData().contains(TAG)) return;
        mob.getPersistentData().remove(TAG);
        modifier(mob, AMALGAM, "Blight amalgam", 0);
        modifier(mob, LORD, "Hive Lord", 0);
        modifier(mob, WARDEN, "Hold Warden", 0);
        modifier(mob, PARTY, "Blight boss party", 0);
        mob.removeEffect(ModEffects.GROWN.get());
        sync(mob, Form.NONE);
        ServerBossEvent bar = BARS.remove(mob.getUUID());
        if (bar != null) bar.removeAllPlayers();
    }

    private static void modifier(Mob mob, UUID id, String name, double amount) {
        AttributeInstance inst = mob.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return;
        inst.removeModifier(id);
        if (amount != 0) inst.addPermanentModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    static void sync(Mob mob, Form f) {
        if (mob.level().isClientSide) return;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob), new BlightFormPacket(mob.getId(), f.worn(), f.grown(), f.lord(), f.warden()));
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof Mob mob) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        if (!mob.getPersistentData().contains(TAG)) return;
        Form f = get(mob);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), new BlightFormPacket(mob.getId(), f.worn(), f.grown(), f.lord(), f.warden()));
    }

    // --- amalgams ---------------------------------------------------------------------------------------

    /** A creature has turned (or its strain has risen): past {@link Amalgam#FROM} it grows its Hive's victims into it. */
    static void turned(Mob mob, Blight.State s) {
        if (!(mob.level() instanceof ServerLevel level) || mob.getPersistentData().contains(TAG) || mob instanceof Facsimile) return;
        if (mob.getPersistentData().getBoolean(BlightBehaviour.BUD)) return;
        int n = Amalgam.count(s.strain(), false);
        if (n <= 0) return;
        List<String> worn = Amalgam.pick(s.seed(), eaten(level, mob, s.hive()), n);
        if (worn.isEmpty()) return;
        put(mob, new Form(worn, worn.size(), false, false));
        mob.setHealth(mob.getMaxHealth());
    }

    /**
     * The kinds a creature can wear: what its Hive has eaten, newest first; for the loose Blight (or a Hive that hasn't
     * eaten yet), the kinds of creature around it.
     */
    static List<String> eaten(ServerLevel level, Mob mob, long hive) {
        Hives.Hive h = Hives.of(level).byId(hive);
        if (h != null && !h.remembered().isEmpty()) return h.remembered(); // forgotten while its Index is broken (rf216)
        LinkedHashSet<String> near = new LinkedHashSet<>();
        for (Mob m : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(24), m -> m != mob && Blight.canTake(m) && !(m instanceof Facsimile))) {
            near.add(EntityType.getKey(m.getType()).toString());
            if (near.size() >= Amalgam.EATEN_KEEP) break;
        }
        if (near.isEmpty()) near.add(EntityType.getKey(mob.getType()).toString()); // itself, again
        return new ArrayList<>(near);
    }

    /** As it weakens, worn bodies tear loose (one at a time) and fight on their own. */
    private static void shed(ServerLevel level, Mob mob, Blight.State s) {
        Form f = get(mob);
        if (f.worn().isEmpty() || f.grown() <= 0) return;
        int due = Amalgam.shed(mob.getHealth() / Math.max(1e-3f, mob.getMaxHealth()), f.grown());
        if (f.grown() - f.worn().size() >= due) return;
        List<String> worn = new ArrayList<>(f.worn());
        int index = worn.size() - 1;
        String type = worn.remove(index);
        put(mob, new Form(worn, f.grown(), f.lord(), f.warden()));
        Amalgam.Anchor a = Amalgam.anchor(s.seed(), index, f.grown());
        double yaw = Math.toRadians(mob.yBodyRot + a.azimuth());
        Vec3 at = mob.position().add(-Math.sin(yaw) * mob.getBbWidth() * 0.6, mob.getBbHeight() * a.height(), Math.cos(yaw) * mob.getBbWidth() * 0.6);
        Entity e = EntityType.byString(type).map(t -> t.create(level)).orElse(null);
        if (e instanceof Mob loose) {
            loose.moveTo(at.x, Math.max(mob.getY(), at.y - loose.getBbHeight() * 0.5), at.z, mob.getYRot() + (float) a.azimuth(), 0);
            loose.getPersistentData().putBoolean(BlightBehaviour.BUD, true); // pays nothing: it was part of its host
            if (level.addFreshEntity(loose)) {
                Blight.blight(loose, Amalgam.shedStrain(s.strain()), com.jams.relicforge.core.blight.Aspect.byId(s.aspect()), s.hive());
                Vec3 out = at.subtract(mob.position()).multiply(1, 0, 1).normalize().scale(0.45);
                loose.setDeltaMovement(out.x, 0.35, out.z);
                if (mob.getTarget() != null) loose.setTarget(mob.getTarget());
            }
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState()), at.x, at.y, at.z, 24, 0.3, 0.3, 0.3, 0.15);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new BlightStrikePacket(BlightStrikePacket.TEAR, mob.getId(), -1, at.x, at.y, at.z, s.colour(), 10));
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.2f, 0.7f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1f, 0.5f);
    }

    // --- the Hive Lord ----------------------------------------------------------------------------------

    private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();

    /** Per Lord: its phase, and its pulse (when it lands, and when it can start the next). */
    private static final class Rule {
        int phase = -1;
        long pulseAt = -1, nextPulse, nextHush;
        /** Since when nobody has been near it while it's hurt (-1: someone is, or it's whole). */
        long emptySince = -1;
        /** Its Vein Lash and Lattice Snare (audit P12): when each lands (-1: not under way), the next, and where. */
        long lashAt = -1, nextLash, snareAt = -1, nextSnare;
        Vec3 lashFrom;
        final List<Vec3> lashTo = new ArrayList<>();
        Vec3 snareAt3;
    }

    private static final Map<Mob, Rule> RULES = new WeakHashMap<>();

    /** Whether a Lord is in the middle of its pulse (it starts nothing else meanwhile). */
    static boolean busy(Mob mob) {
        Rule r = RULES.get(mob);
        return (r != null && (r.pulseAt >= 0 || r.lashAt >= 0)) || BlightSetPieces.listening(mob);
    }

    /** Crowns {@code mob} its Hive's Lord, at {@code strain}. */
    static void crown(ServerLevel level, Mob mob, Hives.Hive h, int strain) {
        List<String> worn = Amalgam.pick(mob.getUUID().getLeastSignificantBits(), eaten(level, mob, h.id), Amalgam.count(strain, true));
        put(mob, new Form(worn, worn.size(), true, false));
        Blight.State s = Blight.get(mob);
        if (s != null && s.stage() >= Strain.BLIGHTED) Blight.restrain(mob, strain);
        else Blight.blight(mob, strain, h.aspect, h.id);
        mob.addEffect(new MobEffectInstance(ModEffects.GROWN.get(), MobEffectInstance.INFINITE_DURATION, HiveLord.GROWN, false, false, false));
        mob.setPersistenceRequired();
        mob.setHealth(mob.getMaxHealth());
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 0.8f);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.5f, 0.6f);
        Component msg = Component.translatable("blight.relicforge.lord_rises");
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(h.heart, h.radius() + 32)) p.displayClientMessage(msg, true);
    }

    /**
     * Crowns {@code mob} a Warden of a Hold's floor (part 2, step 2): grown to 4 to 9 blocks, much harder, it keeps to
     * {@code home} (its Knot), with a boss bar, the Lord's ground pulse and a Hush (a short Listening).
     */
    static void crownWarden(ServerLevel level, Mob mob, int strain, com.jams.relicforge.core.blight.Aspect aspect, long hive, BlockPos home) {
        Blight.blight(mob, strain, aspect, hive);
        Form f = get(mob);
        put(mob, new Form(f.worn(), f.grown(), false, true));
        mob.getPersistentData().putLong(HOME, home.asLong());
        mob.addEffect(new MobEffectInstance(ModEffects.GROWN.get(), MobEffectInstance.INFINITE_DURATION, Sovereign.wardenGrown(strain), false, false, false));
        mob.setPersistenceRequired();
        mob.setHealth(mob.getMaxHealth());
    }

    /** Every tick for a blighted creature: tearing loose, and a Lord's rule. */
    static void tick(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, long now) {
        if (now % 5 == mob.getId() % 5 && mob.getPersistentData().contains(TAG)) shed(level, mob, s);
        boolean warden = warden(mob);
        if (!lord(mob) && !warden) return;
        Rule rule = RULES.computeIfAbsent(mob, k -> new Rule());
        bar(level, mob);
        if ((now + mob.getId()) % 20 == 0 && watch(level, mob, s, rule, warden, now)) return;
        if (warden) {
            wardenTick(level, mob, s, target, rule, now);
            return;
        }
        float share = mob.getHealth() / Math.max(1e-3f, mob.getMaxHealth());
        int phase = HiveLord.phase(share);
        if (rule.phase < 0) rule.phase = phase;
        if (phase > rule.phase) {
            rule.phase = phase;
            roar(level, mob, s, target);
        }
        Hives.Hive h = Hives.of(level).byId(s.hive());
        if (h != null && rule.pulseAt < 0) {
            double home = mob.position().distanceTo(Vec3.atBottomCenterOf(h.heart));
            boolean chasing = target != null && target.position().distanceTo(Vec3.atBottomCenterOf(h.heart)) < HiveLord.LEASH * 1.6;
            if (home > HiveLord.LEASH && !chasing) {
                if (target != null) mob.setTarget(null);
                BlightBehaviour.forgetPrey(mob);
                if (now % 20 == 0) mob.getNavigation().moveTo(h.heart.getX() + 0.5, h.heart.getY(), h.heart.getZ() + 0.5, 1.1);
            }
        }
        pulse(level, mob, s, target, rule, now);
        if (rule.phase >= 1) lash(level, mob, s, target, rule, now);
        if (rule.phase >= 2) snare(level, mob, s, target, rule, now);
    }

    /** A Warden: it keeps to its Knot, pulses, and hushes the floor now and then once it has found you. */
    private static void wardenTick(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now) {
        BlockPos home = BlockPos.of(mob.getPersistentData().getLong(HOME));
        if (rule.pulseAt < 0 && !BlightSetPieces.listening(mob)) {
            double away = Math.sqrt(mob.blockPosition().distSqr(home));
            boolean chasing = target != null && Math.sqrt(target.blockPosition().distSqr(home)) < Sovereign.WARDEN_LEASH * 1.5;
            if (away > Sovereign.WARDEN_LEASH && !chasing) {
                if (target != null) mob.setTarget(null);
                BlightBehaviour.forgetPrey(mob);
                if (now % 20 == 0) mob.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.1);
            }
        }
        if (target != null && rule.pulseAt < 0 && now >= rule.nextHush && !BlightSetPieces.listening(mob) && mob.hasLineOfSight(target)) {
            if (rule.nextHush == 0) {
                rule.nextHush = now + 100; // not the moment it sees you
            } else {
                rule.nextHush = now + Sovereign.HUSH_COOLDOWN;
                BlightSetPieces.listen(level, mob, mob.position(), Sovereign.WARDEN_LEASH + 8, Sovereign.HUSH,
                        (float) Sovereign.strikeDamage(s.strain()) * 0.6f, s.colour());
            }
        }
        if (BlightSetPieces.listening(mob)) {
            mob.getNavigation().stop(); // still, listening
            return;
        }
        pulse(level, mob, s, target, rule, now);
        snare(level, mob, s, target, rule, now); // its floor's own move: the snare its aspect gives
    }

    /** Where a Lord or Warden keeps: a Lord its Hive's Heart (itself if the Hive is gone), a Warden its Knot. */
    private static BlockPos home(ServerLevel level, Mob mob, Blight.State s, boolean warden) {
        if (warden) return BlockPos.of(mob.getPersistentData().getLong(HOME));
        Hives.Hive h = Hives.of(level).byId(s.hive());
        return h != null ? h.heart : mob.blockPosition();
    }

    /** The players fighting it: alive, playing, near it (a Lord within its bar's range, a Warden near its Knot). */
    private static int party(ServerLevel level, Mob mob, BlockPos home, boolean warden) {
        double r = warden ? Sovereign.WARDEN_LEASH + 10 : HiveLord.BAR_RANGE;
        Vec3 at = warden ? Vec3.atBottomCenterOf(home) : mob.position();
        int n = 0;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative() || !p.isAlive()) continue;
            if (p.position().distanceToSqr(at) <= r * r) n++;
        }
        return n;
    }

    /**
     * Every second: its health reckoned for the party near it (every {@link HiveLord#RESCALE_EVERY} ticks, keeping its
     * share), and, with nobody near a hurt Lord or Warden for {@link HiveLord#RESET_AFTER} ticks, a reset (as a
     * Crucible's): back to the top of the phase it reached, its pulse and Hush dropped, home. True when it reset.
     */
    private static boolean watch(ServerLevel level, Mob mob, Blight.State s, Rule rule, boolean warden, long now) {
        BlockPos home = home(level, mob, s, warden);
        int n = party(level, mob, home, warden);
        if ((now + mob.getId()) % HiveLord.RESCALE_EVERY == 0 && n > 0) {
            AttributeInstance inst = mob.getAttribute(Attributes.MAX_HEALTH);
            AttributeModifier had = inst == null ? null : inst.getModifier(PARTY);
            double want = Sovereign.party(n);
            if (inst != null && (had == null ? want != 0 : had.getAmount() != want)) {
                float share = mob.getHealth() / Math.max(1e-3f, mob.getMaxHealth());
                modifier(mob, PARTY, "Blight boss party", want);
                mob.setHealth(mob.getMaxHealth() * share);
            }
        }
        double top = warden ? 1 : HiveLord.phaseTop(Math.max(0, rule.phase));
        if (n > 0 || mob.getHealth() >= mob.getMaxHealth() * top * 0.99) {
            rule.emptySince = -1;
            return false;
        }
        if (rule.emptySince < 0) rule.emptySince = now;
        if (now - rule.emptySince < HiveLord.RESET_AFTER) return false;
        rule.emptySince = -1;
        modifier(mob, PARTY, "Blight boss party", 0);
        mob.setHealth((float) (mob.getMaxHealth() * top * 0.999));
        rule.pulseAt = rule.lashAt = rule.snareAt = -1;
        BlightSetPieces.stopListening(mob);
        mob.setTarget(null);
        BlightBehaviour.forgetPrey(mob);
        mob.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.1);
        return true;
    }

    private static void bar(ServerLevel level, Mob mob) {
        ServerBossEvent bar = BARS.computeIfAbsent(mob.getUUID(), k -> {
            boolean warden = warden(mob);
            ServerBossEvent b = new ServerBossEvent(Component.translatable(warden ? "blight.relicforge.warden" : "blight.relicforge.hive_lord",
                    mob.getType().getDescription()), warden ? BossEvent.BossBarColor.WHITE : BossEvent.BossBarColor.PURPLE,
                    warden ? BossEvent.BossBarOverlay.PROGRESS : BossEvent.BossBarOverlay.NOTCHED_6);
            b.setDarkenScreen(!warden);
            return b;
        });
        bar.setProgress(Math.max(0, Math.min(1, mob.getHealth() / mob.getMaxHealth())));
        BlightBossBars.tended(bar, mob, HiveLord.BAR_RANGE + 2);
        if (mob.tickCount % 10 != 0) return;
        double r2 = HiveLord.BAR_RANGE * HiveLord.BAR_RANGE;
        for (ServerPlayer p : level.players()) {
            boolean near = p.distanceToSqr(mob) <= r2 && !p.isSpectator() && p.isAlive();
            if (near && !bar.getPlayers().contains(p)) bar.addPlayer(p);
            else if (!near && bar.getPlayers().contains(p)) bar.removePlayer(p);
        }
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (p.level() != level) bar.removePlayer(p);
    }

    /** A new phase: it calls its whole Hive on you and its cocoons burst open early. */
    private static void roar(ServerLevel level, Mob mob, Blight.State s, LivingEntity target) {
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 2f, 0.7f);
        if (target != null) HiveMind.alert(mob, s, target);
        Hives.hatchAll(level, s.hive());
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new BlightStrikePacket(BlightStrikePacket.BLAST, mob.getId(), -1, mob.getX(), mob.getY(), mob.getZ(), s.colour(), 1));
    }

    /** Its ground pulse: the ground round it lights up (the tell), then it slams; jump or be out of reach. */
    private static void pulse(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now) {
        if (rule.pulseAt < 0) {
            if (target == null || now < rule.nextPulse || !mob.onGround() || BlightBehaviour.busy(mob) || rule.lashAt >= 0 || rule.snareAt >= 0) return;
            if (mob.distanceTo(target) > HiveLord.PULSE_RADIUS * 0.8) return;
            rule.pulseAt = now + HiveLord.PULSE_CHARGE;
            rule.nextPulse = now + HiveLord.PULSE_COOLDOWN - rule.phase * 30L;
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                    new BlightStrikePacket(BlightStrikePacket.PULSE, mob.getId(), -1, mob.getX(), mob.getY(), mob.getZ(), s.colour(), HiveLord.PULSE_CHARGE));
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.5f, 0.8f);
            return;
        }
        mob.getNavigation().stop();
        if (now < rule.pulseAt) return;
        rule.pulseAt = -1;
        double r = HiveLord.PULSE_RADIUS + mob.getBbWidth() * 0.5;
        float dmg = (float) HiveLord.pulseDamage(s.strain());
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(mob.blockPosition()).inflate(r, 3, r),
                v -> v != mob && v.isAlive() && !HiveMind.kin(v))) {
            Vec3 d = v.position().subtract(mob.position());
            if (d.x * d.x + d.z * d.z > r * r || Math.abs(d.y) > 2.5) continue;
            if (v instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            float hit = v.onGround() ? dmg : dmg * (float) HiveLord.PULSE_AIRBORNE;
            if (v.hurt(mob.damageSources().mobAttack(mob), hit)) {
                Vec3 away = d.multiply(1, 0, 1).normalize();
                v.setDeltaMovement(v.getDeltaMovement().add(away.x * 0.9, v.onGround() ? 0.5 : 0.1, away.z * 0.9));
                v.hurtMarked = true;
            }
        }
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new BlightStrikePacket(BlightStrikePacket.BLAST, mob.getId(), -1, mob.getX(), mob.getY(), mob.getZ(), s.colour(), 1));
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.2f, 0.6f);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 1.5f, 0.6f);
    }

    private static void show(ServerLevel level, Vec3 at, BlightStrikePacket p) {
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(at.x, at.y, at.z, 64, level.dimension())), p);
    }

    /**
     * The Vein Lash (audit P12): veins light along the ground from it toward you in a fan, then burst along their
     * length a moment later. Off a lit vein, you're spared.
     */
    private static void lash(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now) {
        if (rule.lashAt < 0) {
            if (target == null || rule.pulseAt >= 0 || now < rule.nextLash || !mob.onGround() || BlightBehaviour.busy(mob)) return;
            double d = mob.distanceTo(target), flat = Math.hypot(target.getX() - mob.getX(), target.getZ() - mob.getZ());
            if (flat < 3 || d > HiveLord.LASH_LENGTH || !mob.hasLineOfSight(target)) return;
            rule.lashAt = now + HiveLord.LASH_CHARGE;
            rule.nextLash = now + HiveLord.LASH_COOLDOWN;
            rule.lashFrom = mob.position().add(0, 0.1, 0);
            rule.lashTo.clear();
            Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
            int n = HiveLord.lashLines(rule.phase);
            for (int i = 0; i < n; i++) {
                double a = (i - (n - 1) / 2.0) * HiveLord.LASH_FAN;
                Vec3 v = new Vec3(dir.x * Math.cos(a) - dir.z * Math.sin(a), 0, dir.x * Math.sin(a) + dir.z * Math.cos(a));
                Vec3 end = rule.lashFrom.add(v.scale(HiveLord.LASH_LENGTH));
                rule.lashTo.add(end);
                show(level, rule.lashFrom, BlightStrikePacket.line(rule.lashFrom, end, s.colour(), 0.35f, HiveLord.LASH_CHARGE + 6));
            }
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 1.6f, 0.5f);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1.6f, 0.6f);
            return;
        }
        mob.getNavigation().stop();
        if (now < rule.lashAt) return;
        rule.lashAt = -1;
        float dmg = (float) HiveLord.lashDamage(s.strain());
        java.util.Set<LivingEntity> hit = new java.util.HashSet<>();
        for (Vec3 end : rule.lashTo) {
            Vec3 a = rule.lashFrom, ab = end.subtract(a);
            for (int k = 2; k <= HiveLord.LASH_LENGTH; k += 2) {
                Vec3 at = a.add(ab.scale(k / (double) HiveLord.LASH_LENGTH));
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState()), at.x, at.y + 0.2, at.z, 6, 0.3, 0.2, 0.3, 0.1);
            }
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                    new BlightStrikePacket(BlightStrikePacket.SPIKE, mob.getId(), -1, end.x, end.y, end.z, s.colour(), 12, 1.4f));
            double len2 = ab.lengthSqr();
            for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, end).inflate(HiveLord.LASH_WIDTH + 0.5, 2.5, HiveLord.LASH_WIDTH + 0.5),
                    v -> v != mob && v.isAlive() && !HiveMind.kin(v))) {
                if (v instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                Vec3 av = v.position().subtract(a);
                double t = Math.max(0, Math.min(1, (av.x * ab.x + av.z * ab.z) / len2));
                double dx = av.x - ab.x * t, dz = av.z - ab.z * t;
                if (dx * dx + dz * dz > HiveLord.LASH_WIDTH * HiveLord.LASH_WIDTH || Math.abs(av.y) > 2.5 || !hit.add(v)) continue;
                if (v.hurt(mob.damageSources().mobAttack(mob), dmg)) {
                    v.setDeltaMovement(v.getDeltaMovement().add(0, 0.55, 0));
                    v.hurtMarked = true;
                }
            }
        }
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.8f, 0.5f);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 1.4f, 0.6f);
    }

    /**
     * The Lattice Snare (audit P12): a ring of hive light closes on your feet; still inside when it shuts, you're held
     * fast, and the Hive's aspect adds its own (burns, darkness, weakness, a choke).
     */
    private static void snare(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now) {
        if (rule.snareAt < 0) {
            if (target == null || rule.pulseAt >= 0 || rule.lashAt >= 0 || now < rule.nextSnare) return;
            if (mob.distanceTo(target) > HiveLord.SNARE_RANGE || !mob.hasLineOfSight(target) || !target.onGround()) return;
            if (rule.nextSnare == 0) { // not the moment it sees you
                rule.nextSnare = now + 60;
                return;
            }
            rule.snareAt = now + HiveLord.SNARE_CHARGE;
            rule.nextSnare = now + HiveLord.SNARE_COOLDOWN;
            rule.snareAt3 = target.position();
            Vec3 c = rule.snareAt3;
            show(level, c, BlightStrikePacket.ring(c.x, c.y + 0.12, c.z, s.colour(), HiveLord.SNARE_RADIUS + 3,
                    -3.0 / HiveLord.SNARE_CHARGE, HiveLord.SNARE_CHARGE, 0, 0.14));
            show(level, c, BlightStrikePacket.ring(c.x, c.y + 0.1, c.z, s.colour(), HiveLord.SNARE_RADIUS, 0, HiveLord.SNARE_CHARGE, 0, 0.08));
            level.playSound(null, c.x, c.y, c.z, SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1.5f, 0.5f);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1.5f, 0.6f);
            return;
        }
        if (now < rule.snareAt) return;
        rule.snareAt = -1;
        Vec3 c = rule.snareAt3;
        HiveLord.Snare extra = HiveLord.snare(com.jams.relicforge.core.blight.Aspect.byId(s.aspect()));
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(c)).inflate(HiveLord.SNARE_RADIUS + 0.5, 2, HiveLord.SNARE_RADIUS + 0.5),
                v -> v != mob && v.isAlive() && !HiveMind.kin(v))) {
            if (v instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (v.position().subtract(c).horizontalDistanceSqr() > HiveLord.SNARE_RADIUS * HiveLord.SNARE_RADIUS || Math.abs(v.getY() - c.y) > 1.5) continue;
            v.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, HiveLord.SNARE_HOLD, 6, false, true, true), mob);
            v.setDeltaMovement(0, Math.min(0, v.getDeltaMovement().y), 0);
            v.hurtMarked = true;
            switch (extra) {
                case BURN -> v.setSecondsOnFire(4);
                case DARK -> v.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 120, 0, false, true, true), mob);
                case WEAKEN -> v.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 120, 1, false, true, true), mob);
                case CHOKE -> v.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 80, 1, false, true, true), mob);
                default -> {}
            }
        }
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new BlightStrikePacket(BlightStrikePacket.SPIKE, mob.getId(), -1, c.x, c.y, c.z, s.colour(), 14, (float) HiveLord.SNARE_RADIUS));
        level.playSound(null, c.x, c.y, c.z, SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.6f, 0.4f);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.2f, 0.8f);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if (warden(mob)) {
            ServerBossEvent bar = BARS.remove(mob.getUUID());
            if (bar != null) bar.removeAllPlayers();
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 1.5f, 1.1f);
            return;
        }
        if (!lord(mob)) return;
        ServerBossEvent bar = BARS.remove(mob.getUUID());
        if (bar != null) bar.removeAllPlayers();
        Blight.State s = Blight.get(mob);
        if (s != null) Hives.lordDied(level, s.hive(), mob.getUUID());
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 2f, 0.7f);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        ServerBossEvent bar = BARS.remove(event.getEntity().getUUID());
        if (bar != null) bar.removeAllPlayers();
    }

    /** A Heart is warded while its Lord stands within this of it. */
    static boolean near(Mob lord, BlockPos heart) {
        return lord.blockPosition().closerThan(heart, HiveLord.LEASH * 2.5);
    }
}
