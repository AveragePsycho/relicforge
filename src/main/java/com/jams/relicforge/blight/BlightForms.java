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
        /** rf724, a Lord's Feeding: when it ends (-1: not under way), the next, the vein it drinks along, and when it's open. */
        long feedUntil = -1, nextFeed, openUntil = -1;
        Vec3 feedFrom, feedTo;
        /** Its creep round the Heart: each patch {x, y, z, radius}; when the next spreads. */
        final List<double[]> creep = new ArrayList<>();
        long nextCreep;
        /** rf724, a Warden's Reel (when the tell ends, the haul's ticks left, the next, the line, who it struck) and Knot. */
        long reelAt = -1, nextReel, knotAt = -1, nextKnot;
        int reelTicks;
        Vec3 reelFrom, reelTo;
        final java.util.Set<LivingEntity> reeled = new java.util.HashSet<>();
    }

    private static final Map<Mob, Rule> RULES = new WeakHashMap<>();

    /** Whether a Lord is in the middle of its pulse (it starts nothing else meanwhile). */
    static boolean busy(Mob mob) {
        Rule r = RULES.get(mob);
        return (r != null && (r.pulseAt >= 0 || r.lashAt >= 0 || r.feedUntil >= 0 || r.reelAt >= 0 || r.reelTicks > 0))
                || BlightSetPieces.listening(mob);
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
        creep(level, mob, s, target, rule, now);
        if (rule.feedUntil >= 0 || rule.phase >= 1 && h != null) {
            feed(level, mob, s, target, rule, now, h);
            if (rule.feedUntil >= 0) return;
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
        int phase = HiveLord.phase(mob.getHealth() / Math.max(1e-3f, mob.getMaxHealth()));
        if (rule.phase < 0) rule.phase = phase;
        if (phase > rule.phase) {
            rule.phase = phase;
            rule.nextKnot = Math.min(rule.nextKnot, now + 10); // a phase falls: its Knot breathes at once, wider
        }
        knot(level, mob, s, rule, now, home);
        if (rule.reelTicks > 0 || rule.reelAt >= 0) {
            reel(level, mob, s, target, rule, now, home);
            return;
        }
        if (BlightSetPieces.listening(mob)) {
            mob.getNavigation().stop(); // still, listening
            return;
        }
        reel(level, mob, s, target, rule, now, home);
        if (rule.reelAt >= 0) return;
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
        rule.feedUntil = rule.openUntil = rule.reelAt = rule.knotAt = -1;
        rule.reelTicks = 0;
        rule.creep.clear();
        rule.phase = -1;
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

    // --- rf724: the Lord's Feeding and creep, a Warden's Reel and Knot ------------------------------------------------

    /** A Warden's floor in its Hold, 0 the top (set as it's crowned), for how wide its Knot breathes. */
    public static final String FLOOR = "relicforge_blight_floor";

    private static void voice(ServerLevel level, Vec3 at, com.jams.relicforge.entity.MobVoice.Cue cue, float loud) {
        com.jams.relicforge.entity.BlightVoices.play(level, at, cue, loud);
    }

    /** Whether {@code v} may be struck by a Lord's or Warden's ground (alive, not the Hive's, playing). */
    private static boolean foe(Mob mob, LivingEntity v) {
        return v != mob && v.isAlive() && !HiveMind.kin(v) && !(v instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    /** Flat distance from {@code p} to the segment a..b, and how far along it (0..1). */
    private static double[] alongSegment(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.subtract(a), ap = p.subtract(a);
        double len2 = ab.x * ab.x + ab.z * ab.z;
        double t = len2 < 1e-6 ? 0 : Math.max(0, Math.min(1, (ap.x * ab.x + ap.z * ab.z) / len2));
        double dx = ap.x - ab.x * t, dz = ap.z - ab.z * t;
        return new double[] {Math.sqrt(dx * dx + dz * dz), t};
    }

    /**
     * The Feeding (rf724): hurt and in its second phase, it drives a limb into the ground and drinks from its Heart
     * along a lit vein, mending as it does. Someone standing on the vein cuts it: they're stung, and it reels, open.
     */
    private static void feed(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now, Hives.Hive h) {
        if (rule.feedUntil < 0) {
            if (h == null || target == null || now < rule.nextFeed || rule.pulseAt >= 0 || rule.lashAt >= 0 || rule.snareAt >= 0
                    || !mob.onGround() || BlightBehaviour.busy(mob) || mob.getHealth() > mob.getMaxHealth() * 0.85) return;
            Vec3 heart = Vec3.atBottomCenterOf(h.heart);
            double d = heart.distanceTo(mob.position());
            if (d < 3 || d > HiveLord.LEASH * 1.5) return;
            if (rule.nextFeed == 0) { // not the moment it's hurt
                rule.nextFeed = now + 100;
                return;
            }
            rule.feedUntil = now + HiveLord.FEED_TICKS;
            rule.nextFeed = now + HiveLord.FEED_COOLDOWN;
            rule.feedFrom = heart.add(0, 0.15, 0);
            rule.feedTo = mob.position().add(0, 0.15, 0);
            show(level, rule.feedTo, BlightStrikePacket.line(rule.feedFrom, rule.feedTo, s.colour(), 0.45f, HiveLord.FEED_TICKS));
            voice(level, mob.position(), com.jams.relicforge.entity.BlightVoices.LORD_FEED, 2f);
            return;
        }
        mob.getNavigation().stop();
        if (now >= rule.feedUntil) {
            rule.feedUntil = -1;
            return;
        }
        if ((now + mob.getId()) % 5 != 0) return;
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(rule.feedFrom, rule.feedTo).inflate(1.5, 2.5, 1.5), v -> foe(mob, v))) {
            double[] at = alongSegment(rule.feedFrom, rule.feedTo, v.position());
            if (at[0] > HiveLord.FEED_WIDTH || at[1] < 0.05 || at[1] > 0.95 || Math.abs(v.getY() - rule.feedFrom.y) > 2.5) continue;
            // Cut: the vein bursts under them and it reels.
            rule.feedUntil = -1;
            rule.openUntil = now + HiveLord.FEED_REEL;
            v.hurt(mob.damageSources().indirectMagic(mob, mob), (float) HiveLord.feedCutDamage(s.strain()));
            mob.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, HiveLord.FEED_REEL, 3, false, false, false));
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                    new BlightStrikePacket(BlightStrikePacket.SPIKE, mob.getId(), -1, v.getX(), v.getY(), v.getZ(), s.colour(), 12, 1.2f));
            voice(level, v.position(), com.jams.relicforge.entity.BlightVoices.LORD_FEED_CUT, 2f);
            return;
        }
        mob.heal((float) (mob.getMaxHealth() * HiveLord.FEED_SHARE * 5 / HiveLord.FEED_TICKS));
        Vec3 mid = rule.feedFrom.add(rule.feedTo.subtract(rule.feedFrom).scale(mob.getRandom().nextDouble()));
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState()), mid.x, mid.y + 0.1, mid.z, 3, 0.2, 0.05, 0.2, 0.02);
    }

    /** Fed or not: whether it's reeling from a cut vein (it takes more for a moment). */
    static boolean open(Mob mob) {
        Rule r = RULES.get(mob);
        return r != null && r.openUntil >= 0 && mob.level().getGameTime() < r.openUntil;
    }

    /**
     * Its creep (rf724): while it fights, the Hive grows into the ground round its Heart, a patch at a time, more each
     * phase, near whoever it's fighting; on a patch you're slowed and stung. It withers when it resets.
     */
    private static void creep(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now) {
        Hives.Hive h = Hives.of(level).byId(s.hive());
        if (h == null) return;
        int phase = Math.max(0, rule.phase);
        double r = HiveLord.creepRadius(phase);
        if (target != null && rule.creep.size() < HiveLord.creepPatches(phase) && now >= rule.nextCreep) {
            rule.nextCreep = now + 50;
            Vec3 heart = Vec3.atBottomCenterOf(h.heart);
            for (int tries = 0; tries < 6; tries++) {
                double a = mob.getRandom().nextDouble() * Math.PI * 2, d = 1 + mob.getRandom().nextDouble() * 5;
                Vec3 at = target.position().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                if (at.distanceTo(heart) > HiveLord.LEASH * 1.4) continue;
                BlockPos ground = groundNear(level, BlockPos.containing(at));
                if (ground == null) continue;
                boolean crowded = false;
                for (double[] c : rule.creep) crowded |= Math.hypot(c[0] - at.x, c[2] - at.z) < r * 1.4;
                if (crowded) continue;
                double[] patch = {ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, r};
                rule.creep.add(patch);
                show(level, at, BlightStrikePacket.ring(patch[0], patch[1] + 0.08, patch[2], s.colour(), 0.3, (r - 0.3) / 12, 12, 0, 0.2));
                voice(level, new Vec3(patch[0], patch[1], patch[2]), com.jams.relicforge.entity.BlightVoices.LORD_CREEP, 1.4f);
                break;
            }
        }
        if (rule.creep.isEmpty()) return;
        // Drawn as rings lying on it, sent again before they fade.
        if ((now + mob.getId()) % 40 == 0) {
            for (double[] c : rule.creep) {
                c[3] = Math.max(c[3], r);
                show(level, new Vec3(c[0], c[1], c[2]), BlightStrikePacket.ring(c[0], c[1] + 0.08, c[2], s.colour(), c[3], 0, 44, 0, 0.35));
            }
        }
        if ((now + mob.getId()) % HiveLord.CREEP_EVERY != 0) return;
        float sting = (float) HiveLord.creepDamage(s.strain());
        for (double[] c : rule.creep) {
            AABB box = new AABB(c[0] - c[3], c[1] - 1, c[2] - c[3], c[0] + c[3], c[1] + 2, c[2] + c[3]);
            for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, box, v -> foe(mob, v) && v.onGround())) {
                if (Math.hypot(v.getX() - c[0], v.getZ() - c[2]) > c[3]) continue;
                v.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 30, 1, false, true, true), mob);
                v.hurt(mob.damageSources().indirectMagic(mob, mob), sting);
            }
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState()), c[0], c[1] + 0.1, c[2], 4, c[3] * 0.4, 0.02, c[3] * 0.4, 0);
        }
    }

    /** The floor a body stands on at or a few blocks round {@code p} (its feet's block), or null. */
    private static BlockPos groundNear(ServerLevel level, BlockPos p) {
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos q = p.offset(0, dy, 0);
            if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir()
                    && !level.getBlockState(q.below()).getCollisionShape(level, q.below()).isEmpty()) return q;
        }
        return null;
    }

    /**
     * The Reel (rf724): out from its Knot, its tether glows along the floor, then it hauls itself home along it at
     * speed, striking everyone on the line.
     */
    private static void reel(ServerLevel level, Mob mob, Blight.State s, LivingEntity target, Rule rule, long now, BlockPos home) {
        if (rule.reelTicks > 0) {
            rule.reelTicks--;
            mob.getNavigation().stop();
            Vec3 to = rule.reelTo.subtract(mob.position()).multiply(1, 0, 1);
            double d = to.length();
            if (d < 1.2 || rule.reelTicks == 0) {
                rule.reelTicks = 0;
                mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
                return;
            }
            double speed = Math.min(1.8, d / Math.max(1, rule.reelTicks) + 0.4);
            Vec3 v = to.normalize().scale(speed);
            mob.setDeltaMovement(v.x, mob.getDeltaMovement().y, v.z);
            mob.setYRot((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
            mob.yBodyRot = mob.getYRot();
            float dmg = (float) HiveLord.reelDamage(s.strain());
            double reach = HiveLord.REEL_WIDTH + mob.getBbWidth() * 0.5;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(HiveLord.REEL_WIDTH, 1, HiveLord.REEL_WIDTH), e -> foe(mob, e))) {
                if (Math.hypot(e.getX() - mob.getX(), e.getZ() - mob.getZ()) > reach || !rule.reeled.add(e)) continue;
                if (e.hurt(mob.damageSources().mobAttack(mob), dmg)) {
                    Vec3 side = new Vec3(-v.z, 0, v.x).normalize();
                    double k = side.dot(e.position().subtract(mob.position())) >= 0 ? 1 : -1;
                    e.setDeltaMovement(e.getDeltaMovement().add(side.x * k * 1.1, 0.45, side.z * k * 1.1));
                    e.hurtMarked = true;
                    voice(level, e.position(), com.jams.relicforge.entity.BlightVoices.WARDEN_REEL_HIT, 1.6f);
                }
            }
            return;
        }
        if (rule.reelAt < 0) {
            if (target == null || now < rule.nextReel || rule.pulseAt >= 0 || rule.snareAt >= 0 || BlightBehaviour.busy(mob)) return;
            Vec3 knot = Vec3.atBottomCenterOf(home);
            if (Math.hypot(mob.getX() - knot.x, mob.getZ() - knot.z) < HiveLord.REEL_FROM) return;
            // Worth it with someone near the line home.
            double[] on = alongSegment(mob.position(), knot, target.position());
            if (on[0] > 4) return;
            if (rule.nextReel == 0) {
                rule.nextReel = now + 80;
                return;
            }
            rule.reelAt = now + HiveLord.REEL_CHARGE;
            rule.nextReel = now + HiveLord.REEL_COOLDOWN - Math.max(0, rule.phase) * 40L;
            rule.reelFrom = mob.position().add(0, 0.12, 0);
            rule.reelTo = new Vec3(knot.x, mob.getY(), knot.z);
            show(level, rule.reelFrom, BlightStrikePacket.line(rule.reelFrom, rule.reelTo.add(0, 0.12, 0), s.colour(), (float) HiveLord.REEL_WIDTH, HiveLord.REEL_CHARGE + 6));
            voice(level, mob.position(), com.jams.relicforge.entity.BlightVoices.WARDEN_REEL, 2f);
            return;
        }
        mob.getNavigation().stop();
        if (now < rule.reelAt) return;
        rule.reelAt = -1;
        rule.reelTicks = HiveLord.REEL_TICKS;
        rule.reeled.clear();
    }

    /**
     * Its Knot breathes (rf724): every few seconds while someone is near, the Knot glows, then a ring bursts out of it,
     * striking anyone close; wider each phase the Warden falls through and each floor deeper.
     */
    private static void knot(ServerLevel level, Mob mob, Blight.State s, Rule rule, long now, BlockPos home) {
        int phase = Math.max(0, rule.phase);
        double r = HiveLord.knotRadius(phase, mob.getPersistentData().getInt(FLOOR));
        Vec3 k = Vec3.atBottomCenterOf(home);
        if (rule.knotAt < 0) {
            if (now < rule.nextKnot) return;
            boolean near = false;
            for (ServerPlayer p : level.players())
                near |= !p.isSpectator() && !p.isCreative() && p.isAlive() && p.position().distanceToSqr(k) < (r + 6) * (r + 6);
            if (!near) return;
            rule.knotAt = now + HiveLord.KNOT_TELL;
            rule.nextKnot = now + HiveLord.KNOT_EVERY - phase * 15L;
            show(level, k, BlightStrikePacket.ring(k.x, k.y + 0.1, k.z, s.colour(), r, 0, HiveLord.KNOT_TELL, 0, 0.12));
            show(level, k, BlightStrikePacket.ring(k.x, k.y + 0.12, k.z, s.colour(), r, -(r - 0.6) / HiveLord.KNOT_TELL, HiveLord.KNOT_TELL, 0, 0.3));
            voice(level, Vec3.atCenterOf(home), com.jams.relicforge.entity.BlightVoices.WARDEN_KNOT, 1.8f);
            return;
        }
        if (now < rule.knotAt) return;
        rule.knotAt = -1;
        show(level, k, BlightStrikePacket.ring(k.x, k.y + 0.12, k.z, s.colour(), 0.6, (r - 0.6) / 6, 6, 0, 0.5));
        voice(level, Vec3.atCenterOf(home), com.jams.relicforge.entity.BlightVoices.WARDEN_KNOT_BURST, 1.8f);
        float dmg = (float) HiveLord.knotDamage(s.strain());
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(home).inflate(r + 0.5, 3, r + 0.5), v -> foe(mob, v))) {
            Vec3 d = v.position().subtract(k);
            if (d.x * d.x + d.z * d.z > r * r || Math.abs(d.y) > 3) continue;
            if (v.hurt(mob.damageSources().indirectMagic(mob, mob), dmg)) {
                Vec3 away = d.multiply(1, 0, 1);
                away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
                v.setDeltaMovement(v.getDeltaMovement().add(away.x * 0.8, 0.35, away.z * 0.8));
                v.hurtMarked = true;
            }
        }
    }

    /** A Lord reeling from a cut vein takes more (rf724). */
    @SubscribeEvent
    public static void onHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide && open(mob)) event.setAmount((float) (event.getAmount() * (1 + HiveLord.FEED_OPEN)));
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
