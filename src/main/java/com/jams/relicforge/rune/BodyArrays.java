package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.leaf.ascend.AscendHooks;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.ArrayClock;
import com.jams.relicforge.core.rune.BodyRunes;
import com.jams.relicforge.core.rune.Clause;
import com.jams.relicforge.core.rune.Ground;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.RuneTypes;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.network.BodyRunePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Worn and flesh arrays at work (armour and flesh awling, {@link BodyRunes}). A body has up to five: one in
 * each armour piece it wears (players only) and one cut into its flesh. Each tick each senses what happened to
 * its bearer (struck, landed a blow, cast, burning, fell low, a creature near or in sight, a pulse), pays (an
 * armour piece's charge, or the flesh's blood) and fires from the bearer: the focus relic cast as the bearer
 * itself at whoever set it off, or the bearer mended, hardened or quickened. Flesh runes also take from the
 * body's most health while they're held ({@link #tax}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BodyArrays {
    private BodyArrays() {}

    /** Armour slots in the order the client numbers them (feet to head), then the flesh. */
    static final EquipmentSlot[] ARMOUR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    static final int FLESH = 4;
    /** A blow, a strike or a cast counts this long. */
    private static final int WINDOW = 10;
    private static final UUID TAX = UUID.fromString("c7d1e5a2-6f3b-4c8e-9a41-2b7f0e3d5c19");
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55f, 0.04f, 0.04f), 1.1f);

    /** One array on a bearer as last read, and its timing. */
    private static final class Slot {
        CompoundTag source;
        Tag focusTag;
        String strokes;
        BodyArray array;
        final ArrayClock clock = new ArrayClock();
        /** The last event its triggers took (so one blow sets it off once). */
        long took = Long.MIN_VALUE;
        /** Who set it off, held from the trigger to its (delayed or repeated) firings. */
        List<LivingEntity> kept;
    }

    /** What happened to one bearer lately. */
    private static final class Bearer {
        final Slot[] slots = new Slot[5];
        double health = 1;
        boolean burning;
        long struckAt = Long.MIN_VALUE, hitAt = Long.MIN_VALUE, castAt = Long.MIN_VALUE;
        LivingEntity attacker, victim;
    }

    private static final Map<UUID, Bearer> BEARERS = new HashMap<>();

    // --- where they live ----------------------------------------------------------------------------

    /** The array carved into an armour piece, or null. */
    @Nullable
    public static BodyArray worn(ItemStack stack) {
        return stack.getItem() instanceof ArmorItem ? BodyArray.load(stack.getTagElement(BodyArray.TAG)) : null;
    }

    public static void putWorn(ItemStack stack, @Nullable BodyArray a) {
        if (a == null || a.empty()) stack.removeTagKey(BodyArray.TAG);
        else stack.addTagElement(BodyArray.TAG, a.save());
    }

    /** The array cut into a creature's flesh, or null. */
    @Nullable
    public static BodyArray flesh(LivingEntity e) {
        CompoundTag d = e.getPersistentData();
        return d.contains(BodyArray.TAG, Tag.TAG_COMPOUND) ? BodyArray.load(d.getCompound(BodyArray.TAG)) : null;
    }

    /** Cuts (or clears) a creature's flesh array, takes its tax, and shows the scars to whoever sees it. */
    public static void putFlesh(LivingEntity e, @Nullable BodyArray a) {
        if (a == null || a.empty()) e.getPersistentData().remove(BodyArray.TAG);
        else e.getPersistentData().put(BodyArray.TAG, a.save());
        tax(e, a == null ? 0 : a.strokes.size());
        sendFlesh(e, null);
    }

    /** Takes {@link BodyRunes#tax} off the body's most health for {@code runes} runes in its flesh. */
    static void tax(LivingEntity e, int runes) {
        AttributeInstance max = e.getAttribute(Attributes.MAX_HEALTH);
        if (max == null) return;
        max.removeModifier(TAX);
        if (runes > 0) max.addPermanentModifier(new AttributeModifier(TAX, "Flesh runes", -BodyRunes.tax(runes), AttributeModifier.Operation.ADDITION));
        if (e.getHealth() > e.getMaxHealth()) e.setHealth(e.getMaxHealth());
    }

    /** The body's most health without its runes' tax. */
    static double untaxedMax(LivingEntity e) {
        AttributeInstance max = e.getAttribute(Attributes.MAX_HEALTH);
        AttributeModifier m = max == null ? null : max.getModifier(TAX);
        return e.getMaxHealth() - (m == null ? 0 : m.getAmount());
    }

    /** Tells whoever sees {@code e} (or just {@code to}) how its flesh is cut. */
    static void sendFlesh(LivingEntity e, @Nullable ServerPlayer to) {
        if (e.level().isClientSide) return;
        BodyArray a = flesh(e);
        BodyRunePacket msg = BodyRunePacket.flesh(e.getId(), a == null ? "" : a.encoded(), a == null ? 0 : a.color);
        if (to != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), msg);
        else ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), msg);
    }

    // --- events -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || e instanceof FakePlayer) return;
        boolean player = e instanceof Player;
        Bearer b = BEARERS.get(e.getUUID());
        if (b == null) {
            if (!e.getPersistentData().contains(BodyArray.TAG) && !(player && anyCarvedArmour(e))) return;
            BEARERS.put(e.getUUID(), b = new Bearer());
        }
        long now = level.getGameTime();
        double health = e.getHealth() / Math.max(1, e.getMaxHealth());
        boolean burning = e.isOnFire(), any = false;
        if (e.isAlive()) {
            for (int i = 0; i < 5; i++) {
                CompoundTag t = i < 4 ? (player ? armourTag(e.getItemBySlot(ARMOUR[i])) : null)
                        : e.getPersistentData().contains(BodyArray.TAG, Tag.TAG_COMPOUND) ? e.getPersistentData().getCompound(BodyArray.TAG) : null;
                Slot s = read(b, i, t);
                if (s == null) continue;
                any = true;
                run(level, e, b, i, s, now, health, burning);
            }
        }
        b.health = health;
        b.burning = burning;
        if (b.attacker != null && now - b.struckAt > WINDOW) b.attacker = null;
        if (b.victim != null && now - b.hitAt > WINDOW) b.victim = null;
        if (!any) BEARERS.remove(e.getUUID());
    }

    private static boolean anyCarvedArmour(LivingEntity e) {
        for (EquipmentSlot s : ARMOUR) if (armourTag(e.getItemBySlot(s)) != null) return true;
        return false;
    }

    @Nullable
    private static CompoundTag armourTag(ItemStack stack) {
        return stack.isEmpty() || !(stack.getItem() instanceof ArmorItem) ? null : stack.getTagElement(BodyArray.TAG);
    }

    /** The slot's array, read again only when its tag was replaced or its runes or focus changed. */
    @Nullable
    private static Slot read(Bearer b, int i, @Nullable CompoundTag t) {
        if (t == null) {
            b.slots[i] = null;
            return null;
        }
        Slot s = b.slots[i];
        String strokes = t.getString("Strokes");
        Tag focus = t.get("Focus");
        if (s == null || s.source != t || s.focusTag != focus || !strokes.equals(s.strokes)) {
            BodyArray a = BodyArray.load(t);
            if (a == null) {
                b.slots[i] = null;
                return null;
            }
            Slot fresh = new Slot();
            if (s != null && strokes.equals(s.strokes)) {
                // Same runes in a copied stack: keep its timing.
                fresh.took = s.took;
            }
            fresh.source = t;
            fresh.focusTag = focus;
            fresh.strokes = strokes;
            fresh.array = a;
            b.slots[i] = s = fresh;
        }
        s.array.charge = t.getDouble("Charge");
        return s;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0 || event.getEntity().level().isClientSide) return;
        LivingEntity hurt = event.getEntity();
        long now = hurt.level().getGameTime();
        Bearer b = BEARERS.get(hurt.getUUID());
        if (b != null) {
            b.struckAt = now;
            b.attacker = event.getSource().getEntity() instanceof LivingEntity l && l != hurt ? l : null;
        }
        if (event.getSource().getEntity() instanceof LivingEntity by && by != hurt) {
            Bearer h = BEARERS.get(by.getUUID());
            if (h != null) {
                h.hitAt = now;
                h.victim = hurt;
            }
        }
    }

    /** The bearer cast a relic (CastingService). */
    public static void cast(LivingEntity caster) {
        Bearer b = BEARERS.get(caster.getUUID());
        if (b != null) b.castAt = caster.level().getGameTime();
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && !(event.getEntity() instanceof Player)) BEARERS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BEARERS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof LivingEntity e && event.getEntity() instanceof ServerPlayer p && e.getPersistentData().contains(BodyArray.TAG)) {
            sendFlesh(e, p);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sendFlesh(p, p);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sendFlesh(p, p);
    }

    /** Runes cut in flesh die with the body; coming back from the End keeps them. */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        Player now = event.getEntity(), old = event.getOriginal();
        if (event.isWasDeath()) {
            now.getPersistentData().remove(BodyArray.TAG);
            tax(now, 0);
            BEARERS.remove(now.getUUID());
        } else if (old.getPersistentData().contains(BodyArray.TAG)) {
            now.getPersistentData().put(BodyArray.TAG, old.getPersistentData().getCompound(BodyArray.TAG).copy());
            BodyArray a = flesh(now);
            tax(now, a == null ? 0 : a.strokes.size());
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sendFlesh(p, p);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BEARERS.clear();
    }

    // --- running -------------------------------------------------------------------------------------

    private static void run(ServerLevel level, LivingEntity e, Bearer b, int i, Slot s, long now, double health, boolean burning) {
        Ground ground = i == FLESH ? Ground.FLESH : Ground.ARMOUR;
        if (!s.array.live(ground)) return;
        Program p = s.array.compiled(ground).program();
        Sense sense = new Sense(level, e, b, s, p, now, health, burning);
        if (!s.clock.resting(now) && ArrayClock.holds(p, sense::holds)) {
            double blood = BodyRunes.bloodCost(p);
            // New Leaf, Scrivener: a worn array costs less (or nothing), and a dry piece draws on its wearer's Mana.
            double cost = ground == Ground.ARMOUR ? p.cost() * AscendHooks.arrayCost(e) : p.cost();
            boolean charged = s.array.charge + 1e-9 >= cost;
            boolean inked = ground == Ground.ARMOUR && !charged && AscendHooks.arrayCanDraw(e, cost);
            boolean canPay = ground == Ground.FLESH ? BodyRunes.canBleed(e.getHealth(), blood) : charged || inked;
            boolean fires = s.clock.trigger(now, p, canPay ? p.cost() : 0);
            // Taken (it rests now) even when "every" lets this one pass, so one blow counts once.
            if (s.clock.resting(now)) s.took = now;
            if (fires) {
                if (ground == Ground.FLESH) bleed(level, e, blood);
                else if (charged) pay(e, i, s, cost);
                else AscendHooks.arrayDraw(e, cost);
                s.kept = sense.gather();
            }
        }
        for (int n = s.clock.due(now); n > 0; n--) {
            fire(level, e, i, s, p, sense);
            if (ground == Ground.ARMOUR && AscendHooks.arrayCopies(e)) fire(level, e, i, s, p, sense);
        }
        if (s.clock.idle()) s.kept = null;
    }

    /** A worn array spends its piece's charge. */
    private static void pay(LivingEntity e, int i, Slot s, double cost) {
        ItemStack stack = e.getItemBySlot(ARMOUR[i]);
        CompoundTag t = stack.getTagElement(BodyArray.TAG);
        if (t == null) return;
        s.array.charge = Math.max(0, s.array.charge - cost);
        t.putDouble("Charge", s.array.charge);
    }

    /** A flesh array drinks its body's blood. */
    private static void bleed(ServerLevel level, LivingEntity e, double blood) {
        float before = e.getHealth();
        e.setHealth((float) Math.max(BodyRunes.MIN_HEALTH, before - blood));
        com.jams.relicforge.juice.Pain.spent(e, (before - e.getHealth()) / Math.max(1f, e.getMaxHealth()));
        level.sendParticles(BLOOD, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, e.getBbWidth() * 0.3, e.getBbHeight() * 0.2,
                e.getBbWidth() * 0.3, 0.02);
    }

    private static void fire(ServerLevel level, LivingEntity e, int i, Slot s, Program p, Sense sense) {
        BodyArray a = s.array;
        List<LivingEntity> targets = p.picks()
                ? ArrayClock.pick(sense.pool().stream()
                        .map(t -> new ArrayClock.Candidate<LivingEntity>(t, t.distanceTo(e), t.getHealth())).toList(),
                        p.pick(), Math.max(1, p.max()) * Math.max(1, p.mods().forks()))
                : List.of();
        RelicGenome g = a.genome();
        Vec3 chest = sense.at;
        boolean fired = false;
        double power = p.mods().power() * (i == FLESH ? 1 : AscendHooks.arrayPower(e));
        for (Program.Step step : p.actions()) {
            RuneTypes.Type type = RuneTypes.get(Clause.WHAT, step.type());
            if (type != null && !type.targets()) {
                fired |= self(e, step, power);
                continue;
            }
            double share = step.num("share", 1) * power;
            for (LivingEntity t : targets) {
                Vec3 aim = ArrayRuntime.aim(chest, t, p.mods().lead());
                switch (step.type()) {
                    case "emit" -> {
                        if (g == null) continue;
                        CastContext ctx = CastContext.of(e, g, share).from(e.position(), aim);
                        PayloadApplier.applyTo(ctx, t);
                        Visuals.strike(ctx, t, chest);
                    }
                    case "bolt" -> {
                        if (g == null) continue;
                        CastContext ctx = CastContext.of(e, g, share).from(e.position(), aim);
                        RelicProjectile.launchFrom(ctx, chest.add(aim.scale(Math.max(0.5, e.getBbWidth()))), aim, share);
                    }
                    case "spike" -> {
                        if (g == null) continue;
                        CastContext ctx = CastContext.of(e, g, share).from(e.position(), aim);
                        Visuals.eruption(ctx, t.position(), 0.9);
                        PayloadApplier.applyTo(ctx, t);
                        if (!t.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)) {
                            t.setDeltaMovement(t.getDeltaMovement().add(0, 0.45, 0));
                            t.hurtMarked = true;
                        }
                    }
                    case "snare" -> t.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks(step, "seconds", 3), 0));
                    case "slow" -> t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks(step, "seconds", 4), 1));
                    case "pull", "push" -> {
                        Vec3 to = chest.subtract(t.position());
                        double len = Math.max(0.5, to.length());
                        double k = (0.5 * step.num("strength", 1) + 0.2) * (step.type().equals("pull") ? 1 : -1);
                        t.setDeltaMovement(t.getDeltaMovement().add(to.x / len * k, 0.2, to.z / len * k));
                        t.hurtMarked = true;
                    }
                    default -> {
                        continue;
                    }
                }
                fired = true;
            }
        }
        if (!fired) return;
        if (i != FLESH) AscendHooks.arrayFired(e, targets);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), BodyRunePacket.fired(e.getId(), i, a.color));
        if (i == FLESH) {
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.9f, 1.2f);
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 0.5f, 0.6f);
        } else {
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 0.8f, 1.5f);
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 1.3f);
        }
    }

    /** Mend, harden and surge, on the bearer. */
    private static boolean self(LivingEntity e, Program.Step step, double power) {
        switch (step.type()) {
            case "mend" -> {
                if (e.getHealth() >= e.getMaxHealth()) return false;
                e.heal((float) (step.num("health", 4) * power));
            }
            case "harden" -> e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, (int) Math.round(ticks(step, "seconds", 4) * power), 0));
            case "surge" -> e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, (int) Math.round(ticks(step, "seconds", 3) * power), 1));
            default -> {
                return false;
            }
        }
        return true;
    }

    private static int ticks(Program.Step a, String key, double fallback) {
        return (int) Math.round(a.num(key, fallback) * 20);
    }

    // --- sensing -------------------------------------------------------------------------------------

    /** What one body array senses this tick. */
    private static final class Sense {
        final ServerLevel level;
        final LivingEntity e;
        final Bearer b;
        final Slot s;
        final Program p;
        final long now;
        final double health;
        final boolean burning;
        final Vec3 at;
        private List<LivingEntity> near;

        Sense(ServerLevel level, LivingEntity e, Bearer b, Slot s, Program p, long now, double health, boolean burning) {
            this.level = level;
            this.e = e;
            this.b = b;
            this.s = s;
            this.p = p;
            this.now = now;
            this.health = health;
            this.burning = burning;
            this.at = e.position().add(0, e.getBbHeight() * 0.6, 0);
        }

        private boolean fresh(long when) {
            return when != Long.MIN_VALUE && when > s.took && now - when <= WINDOW;
        }

        boolean holds(Program.Step t) {
            return switch (t.type()) {
                case "struck" -> fresh(b.struckAt);
                case "hit" -> fresh(b.hitAt);
                case "cast" -> fresh(b.castAt);
                case "wounded" -> com.jams.relicforge.core.alchemy.SealRunes.crossed(b.health, health, t.num("share", 0.4));
                case "burning" -> burning && !b.burning;
                case "ward" -> near().stream().anyMatch(o -> inWard(o, t));
                case "sight" -> near().stream().anyMatch(o -> seen(o, t.num("range", 16)));
                case "pulse" -> s.clock.pulse(now, (int) Math.round(t.num("seconds", 2) * 20));
                default -> false;
            };
        }

        double reach() {
            double r = BodyRunes.REACH;
            for (Program.Step t : p.triggers()) {
                r = Math.max(r, switch (t.type()) {
                    case "ward" -> t.num("radius", 3);
                    case "sight" -> t.num("range", 16);
                    default -> 0;
                });
            }
            return Math.min(r, 32);
        }

        List<LivingEntity> near() {
            if (near == null) near = level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach()), this::counts);
            return near;
        }

        /** Whom it may pick: never its bearer, its carver, or either's pets and thralls. */
        boolean counts(LivingEntity o) {
            if (o == e || !o.isAlive() || o.isSpectator() || o instanceof FakePlayer) return false;
            UUID owner = s.array.owner;
            if (o.getUUID().equals(owner)) return false;
            if (o instanceof Player pl && pl.isCreative()) return false;
            UUID bearerOwner = e instanceof TamableAnimal pet ? pet.getOwnerUUID() : e instanceof Facsimile f ? f.thrallOwner() : null;
            if (bearerOwner != null && o.getUUID().equals(bearerOwner)) return false;
            for (UUID who : new UUID[] {owner, e.getUUID(), bearerOwner}) {
                if (who == null) continue;
                if (o instanceof Facsimile f && who.equals(f.thrallOwner())) return false;
                if (o instanceof TamableAnimal pet && who.equals(pet.getOwnerUUID())) return false;
            }
            boolean pvp = com.jams.relicforge.pvp.PvpZones.pvpIn(level);
            if (p.filters().isEmpty()) return !(o instanceof Player) || pvp;
            for (String f : p.filters()) {
                boolean ok = switch (f) {
                    case "enemies" -> o instanceof Enemy || (o instanceof Player && pvp) || (o instanceof Mob m && m.getTarget() == e);
                    case "monsters" -> o instanceof Enemy;
                    case "players" -> o instanceof Player && pvp;
                    case "animals" -> o instanceof Animal;
                    case "undead" -> o.getMobType() == MobType.UNDEAD;
                    default -> false;
                };
                if (ok) return true;
            }
            return false;
        }

        private boolean inWard(LivingEntity o, Program.Step t) {
            double r = t.num("radius", 3);
            return o.getBoundingBox().distanceToSqr(at) <= r * r;
        }

        private boolean seen(LivingEntity o, double range) {
            return o.distanceToSqr(at) <= range * range && e.hasLineOfSight(o);
        }

        /** The ones that set it off: an attacker, a victim, whoever's near or seen; else anyone it can see close by. */
        List<LivingEntity> pool() {
            if (s.kept != null) return s.kept.stream().filter(o -> o.isAlive() && o.level() == level).toList();
            return gather();
        }

        List<LivingEntity> gather() {
            List<LivingEntity> out = new ArrayList<>();
            boolean spatial = false;
            for (Program.Step t : p.triggers()) {
                if (t.negated()) continue;
                switch (t.type()) {
                    case "struck" -> {
                        spatial = true;
                        if (b.attacker != null && counts(b.attacker)) out.add(b.attacker);
                    }
                    case "hit" -> {
                        spatial = true;
                        if (b.victim != null && counts(b.victim)) out.add(b.victim);
                    }
                    case "ward" -> {
                        spatial = true;
                        near().stream().filter(o -> inWard(o, t)).forEach(out::add);
                    }
                    case "sight" -> {
                        spatial = true;
                        near().stream().filter(o -> seen(o, t.num("range", 16))).forEach(out::add);
                    }
                    default -> { }
                }
            }
            if (!spatial || out.isEmpty()) near().stream().filter(o -> seen(o, BodyRunes.REACH)).forEach(out::add);
            return out.stream().distinct().toList();
        }
    }
}
