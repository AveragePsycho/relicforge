package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.Bisect;
import com.jams.relicforge.core.gore.LimbEffects;
import com.jams.relicforge.core.gore.LimbLookup;
import com.jams.relicforge.core.gore.LimbRules;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.PosedPlan;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.LimbStatePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Gore's server side (design "Gore and destructible bodies", step 2). Every mob carries {@link Limbs}; a blow that
 * lands finds its limb once (a Facsimile's piece that was struck, else a ray from what struck it through the body at
 * rest: core.gore.LimbLookup), and core.gore.LimbRules decides what it does to that limb. A limb that changes stage
 * is sent to everyone watching (one packet, a long); legs and arms set the creature's speed and attack
 * (core.gore.LimbEffects), an arm that comes off lets go of what it held, and a vital head that comes off kills with
 * the same blow. Players have no limb stages (Jams Q2).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GoreEvents {
    private GoreEvents() {}

    private static final ResourceLocation ID = RelicForge.id("limbs");
    private static final UUID SPEED = UUID.fromString("5b1e2c0a-6f4d-4b6e-9a51-0e7c3f2d9a11");
    private static final UUID ATTACK = UUID.fromString("5b1e2c0a-6f4d-4b6e-9a51-0e7c3f2d9a12");
    /** A blast spreads over the limbs facing it, each taking this share of the blow at most. */
    static final double BLAST_SHARE = 0.6;
    /** The least a boss's broken parts leave of its speed and its blows. */
    static final double BOSS_SPEED_FLOOR = 0.75, BOSS_ATTACK_FLOOR = 0.8;

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void registerCapabilities(RegisterCapabilitiesEvent event) {
            event.register(Limbs.class);
        }
    }

    private static final class Provider implements ICapabilitySerializable<CompoundTag> {
        private final Limbs limbs = new Limbs();
        private final LazyOptional<Limbs> optional = LazyOptional.of(() -> limbs);

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
            return Limbs.CAPABILITY.orEmpty(cap, optional);
        }

        @Override
        public CompoundTag serializeNBT() {
            return limbs.save();
        }

        @Override
        public void deserializeNBT(CompoundTag tag) {
            limbs.load(tag);
        }
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof Mob) {
            Provider provider = new Provider();
            event.addCapability(ID, provider);
            event.addListener(provider.optional::invalidate);
        }
    }

    @SubscribeEvent
    public static void tagsUpdated(TagsUpdatedEvent event) {
        GoreFamilies.forget();
    }

    /** A creature down on the ground has a box that lies there with it (core.gore.GaitLean.height). */
    @SubscribeEvent
    public static void size(net.minecraftforge.event.entity.EntityEvent.Size event) {
        if (!(event.getEntity() instanceof Mob m) || m instanceof Facsimile) return;
        Limbs l = Limbs.get(m);
        if (l == null || l.state == 0 || l.plan == null) return;
        com.jams.relicforge.core.gore.GaitPick gait = com.jams.relicforge.core.gore.GaitPick.of(l.plan, l.state);
        double h = com.jams.relicforge.core.gore.GaitLean.height(l.plan, gait);
        if (h >= 1) return;
        net.minecraft.world.entity.EntityDimensions d = event.getNewSize();
        float w = (float) com.jams.relicforge.core.gore.GaitLean.width(l.plan, gait, d.width);
        float height = (float) Math.max(0.3, d.height * h);
        event.setNewSize(d.fixed ? net.minecraft.world.entity.EntityDimensions.fixed(w, height) : net.minecraft.world.entity.EntityDimensions.scalable(w, height), false);
        event.setNewEyeHeight(height * 0.8f);
    }

    /** A creature loaded already hurt: its legs and arms count again (the modifiers aren't saved). */
    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob m)) return;
        Limbs l = Limbs.get(m);
        if (l == null || l.state == 0) return;
        Limbs r = GorePlans.resolve(m);
        if (r != null) {
            applyEffects(m, r);
            Dazed.update(m);
            GoreBehaviour.update(m);
            m.refreshDimensions();
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof Mob m) || !(event.getEntity() instanceof ServerPlayer player)) return;
        Limbs l = Limbs.get(m);
        if (l == null || l.state == 0) return;
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LimbStatePacket(m.getId(), l.state, l.fluid.ordinal(), false));
    }

    /** Last of all (armour and every other mod's changes are in): what reaches the body is what hurts the limb. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void damage(LivingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || e instanceof Player || event.getAmount() <= 0 || !e.isAlive()) return;
        Limbs l = GorePlans.resolve(e);
        if (l == null) return;
        DamageSource src = event.getSource();
        if (!BossParts.open(e, l)) {
            // A closed arena boss shrugs the wound off, but remembers where it was struck (its next phase break).
            int limb = limb(e, l.plan, frame(e, l.plan), src);
            if (limb >= 0) BossParts.tally(l, limb, event.getAmount());
            return;
        }
        WoundFamily family = GoreFamilies.of(src);
        if (family == null) return;
        BodyPlan plan = l.plan;
        BodyFrame frame = frame(e, plan);
        double amount = event.getAmount(), max = e.getMaxHealth();
        hitHealth = e.getHealth() + e.getAbsorptionAmount();
        long before = l.state;
        int[] trunks = plan.of(BodyPlan.Role.TRUNK);
        int trunk = trunks.length > 0 ? trunks[0] : -1;
        double trunkLeft = trunk >= 0 && trunk < l.health.length ? l.health[trunk] * Math.max(1, plan.limb(trunk).share() * max) : 0;
        double[] landed = null;
        boolean killed = false;
        Vec3 from = sourcePoint(src, e);
        int side = LimbState.FRONT;
        if (from != null) {
            double[] f = frame.toBody(from.x, from.y, from.z);
            side = LimbLookup.side(f[0], f[2]);
        }
        int[] angle = new int[1];
        WoundStyle style = GoreStyles.of(src, e.getRandom(), angle);
        // Every blow carves where it landed (impact pass step 2): the hits, sent below whether or not a stage changed.
        java.util.List<double[]> marks = new java.util.ArrayList<>();
        float[] blastShare = null;
        int struck = -1;
        if (src.is(DamageTypeTags.IS_FALL)) {
            int[] legs = plan.of(BodyPlan.Role.LEG);
            for (int i : legs) {
                killed |= hit(l, i, amount / legs.length, max, family, LimbState.FRONT);
                marks.add(new double[]{i, 4, 0.5, 0.15, 0, amount / legs.length});
            }
        } else if (src.is(DamageTypeTags.IS_EXPLOSION) && from != null) {
            float[] w = new float[plan.size()];
            double[] at = frame.toBody(from.x, from.y, from.z);
            LimbLookup.facing(plan, at, w);
            blastShare = w;
            for (int i = 0; i < plan.size(); i++) {
                killed |= hit(l, i, amount * w[i] * BLAST_SHARE, max, family, side);
                if (w[i] < 0.6f) continue;
                BodyPlan.Limb lb = plan.limb(i);
                int face = LimbLookup.facing(lb.min(), lb.max(), at);
                double[] fr = new double[3];
                for (int a = 0; a < 3; a++) {
                    double span = Math.max(1e-6, lb.max()[a] - lb.min()[a]);
                    fr[a] = Math.max(0.1, Math.min(0.9, (at[a] - lb.min()[a]) / span));
                }
                fr[face / 2] = (face & 1) == 1 ? 1 : 0;
                marks.add(new double[]{i, face, fr[0], fr[1], fr[2], amount * w[i] * BLAST_SHARE});
            }
        } else {
            Vec3[] ray = ray(e, src);
            int limb = limb(e, plan, frame, src);
            if (limb < 0) return;
            killed = hit(l, limb, amount, max, family, side);
            struck = limb;
            double[] en;
            if (ray != null) {
                double[][] bodyRay = bodyRay(e, l, frame, ray[0], ray[1]);
                double[] ob = bodyRay[0], db = bodyRay[1];
                en = LimbLookup.entry(plan, limb, ob, db);
                // Over-penetration (Jams playtest 2026-12-10): a blow that passes through leaves its exit on the far
                // side, and the next limb on its line takes an entry, as many limbs as the blow carries through.
                int passes = style.passes(amount / Math.max(1e-6, max), GoreStyles.shotThrough);
                if (passes > 0) {
                    java.util.List<double[]> line = LimbLookup.through(plan, ob, db, PosedPlan.goneMask(plan, l.state));
                    int at = -1;
                    for (int k = 0; k < line.size(); k++) if ((int) line.get(k)[0] == limb) at = k;
                    double share = amount;
                    for (int k = at, passed = 0; at >= 0 && k < line.size() && passed < passes; k++, passed++) {
                        double[] cross = line.get(k);
                        marks.add(new double[]{cross[0], cross[7], cross[8], cross[9], cross[10], share, WoundStyle.EXIT.ordinal()});
                        if (k + 1 >= line.size()) break;
                        double[] next = line.get(k + 1);
                        share *= 0.7;
                        marks.add(new double[]{next[0], next[3], next[4], next[5], next[6], share, style.ordinal()});
                    }
                }
            } else {
                int face = sideFace(side);
                en = new double[]{face, 0.5, 0.5, 0.5};
                en[1 + face / 2] = (face & 1) == 1 ? 1 : 0;
            }
            landed = new double[]{limb, en[0], en[1], en[2], en[3], amount};
            marks.add(landed);
        }
        sendHits(e, l, src, family, style, angle[0], marks, max);
        // Overkill (impact pass step 5): a blow that kills with plenty to spare takes the piece it hit with it.
        double left = hitHealth;
        double dealt = killed ? Math.max(amount, left + 1) : amount;
        if (dealt >= left && (struck >= 0 || blastShare != null)) {
            l.state = LimbRules.overkill(plan, l.state, struck, src.is(DamageTypeTags.IS_EXPLOSION) ? blastShare : null, family, side, dealt - left, max, l.boss);
        }
        // Cut in two (Jams 2026-12-11): the half farther from the head comes away whole.
        if (landed != null && com.jams.relicforge.config.ServerConfig.goreBisect()
                && Bisect.cleaves(plan, struck, family, style, dealt >= left, l.boss, trunk >= 0 ? LimbState.stage(before, trunk) : 0,
                amount, trunkLeft, angle[0], com.jams.relicforge.config.ServerConfig.goreBisectMinShare(), max)
                && e.getRandom().nextDouble() < com.jams.relicforge.config.ServerConfig.goreBisectChance()) {
            BodyPlan.Limb sl = plan.limb(struck);
            double[] hp = new double[3];
            for (int a = 0; a < 3; a++) hp[a] = sl.min()[a] + landed[2 + a] * (sl.max()[a] - sl.min()[a]);
            Bisect.Cut cut = Bisect.of(plan, Bisect.vertical(angle[0]), hp, e.getRandom().nextLong());
            int mask = Bisect.awayMask(plan, cut);
            if (mask != 0) {
                for (int i = 0; i < plan.size(); i++) if ((mask & (1 << i)) != 0) l.state = LimbState.with(l.state, i, LimbState.GONE, family, side);
                Vec3 away = from != null ? e.position().subtract(from) : e.getLookAngle();
                away = new Vec3(away.x, 0, away.z);
                away = away.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : away.normalize();
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e),
                        new com.jams.relicforge.network.BisectPacket(e.getId(), cut.axis(), (float) cut.at(), cut.keepPositive(), (float) away.x, (float) away.z));
            }
        }
        if (l.state == before) return;
        if (l.boss) {
            stagger(e, before, l.state);
            BossParts.broke(e, l, before, src);
        }
        if (killed) event.setAmount(Math.max(event.getAmount(), e.getHealth() + e.getAbsorptionAmount() + 1));
        letGo(e, plan, before, l.state);
        applyEffects(e, l);
        Dazed.update(e);
        GoreBehaviour.update(e);
        e.refreshDimensions();
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), new LimbStatePacket(e.getId(), l.state, l.fluid.ordinal(), true));
    }

    /**
     * Outbreak thread E (Mend Bloom, E7 A): every broken or lost limb grows back whole (as fibre: the body's look is its
     * own). Its gait, reach and hitboxes come back with them.
     */
    public static void regrowLimbs(LivingEntity e) {
        Limbs l = Limbs.get(e);
        if (l == null || l.state == 0) return;
        l.state = 0;
        java.util.Arrays.fill(l.health, 1f);
        applyEffects(e, l);
        Dazed.update(e);
        GoreBehaviour.update(e);
        e.refreshDimensions();
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), new LimbStatePacket(e.getId(), l.state, l.fluid.ordinal(), true));
    }

    /** The struck creature's health as the blow lands (read by hit; the server thread only). */
    private static double hitHealth;

    private static boolean hit(Limbs l, int limb, double damage, double max, WoundFamily family, int side) {
        LimbRules.Outcome o = LimbRules.apply(l.plan, l.health, l.state, limb, damage, max, family, side, l.boss,
                LimbRules.headMayGo(hitHealth, damage, max));
        l.state = o.state();
        return o.killed();
    }

    /** The body at rest where the creature stands, in its body pixels. */
    public static BodyFrame frame(LivingEntity e, BodyPlan plan) {
        double scale;
        if (e instanceof Facsimile f && f.body() != null) scale = f.body().scale();
        else scale = standingHeight(e) * 16 / Math.max(1, plan.height());
        return new BodyFrame(e.getX(), e.getY(), e.getZ(), e.yBodyRot, scale);
    }

    /**
     * The creature's height standing, blocks: its box lies down with it when it's crawling or fallen (size above), and
     * the plan was being scaled to that, a third of its size, so every blow on a creature lying down found the wrong
     * limb (Jams 2026-12-11).
     */
    public static double standingHeight(LivingEntity e) {
        return e.getDimensions(net.minecraft.world.entity.Pose.STANDING).height;
    }

    /** Where the blow came from, if it says. */
    @Nullable
    static Vec3 sourcePoint(DamageSource src, LivingEntity victim) {
        Entity direct = src.getDirectEntity();
        if (direct instanceof Projectile p) return p.position().subtract(p.getDeltaMovement());
        if (direct instanceof LivingEntity a && a != victim) return a.getEyePosition();
        if (src.getSourcePosition() != null) return src.getSourcePosition();
        if (src.getEntity() != null && src.getEntity() != victim) return src.getEntity().getEyePosition();
        return null;
    }

    /** The limb a single blow finds, or -1 if it can't tell. */
    static int limb(LivingEntity e, BodyPlan plan, BodyFrame frame, DamageSource src) {
        if (e instanceof Facsimile f && f.goreSlot >= 0 && f.goreSlot < plan.size()) return f.goreSlot;
        // A player's own blow: the limb under their crosshair, as their client drew it, if the server's line agrees.
        if (GoreStyles.shotFrom == null && src.getDirectEntity() instanceof net.minecraft.server.level.ServerPlayer sp && src.getEntity() == sp) {
            Limbs cl = Limbs.get(e);
            int c = cl == null ? -1 : LimbAim.claimed(sp, e, cl);
            if (c >= 0) return c;
        }
        Vec3[] r = ray(e, src);
        if (r == null) return -1;
        Limbs l = Limbs.get(e);
        double[][] b = bodyRay(e, l, frame, r[0], r[1]);
        return LimbLookup.ray(plan, b[0], b[1], l == null ? 0 : PosedPlan.goneMask(plan, l.state));
    }

    /**
     * A world ray in the creature's standing body pixels, turned back through the pose it's drawn in (core.gore.PosedPlan:
     * Jams 2026-12-11, a blow on a creature lying down found the limb that would be there standing).
     */
    static double[][] bodyRay(LivingEntity e, @Nullable Limbs l, BodyFrame frame, Vec3 o, Vec3 d) {
        double[] ob = frame.toBody(o.x, o.y, o.z);
        double[] tip = frame.toBody(o.x + d.x, o.y + d.y, o.z + d.z);
        double[] db = {tip[0] - ob[0], tip[1] - ob[1], tip[2] - ob[2]};
        if (l == null || l.plan == null || e instanceof Facsimile) return new double[][]{ob, db};
        return PosedPlan.unposeRay(PosedPlan.of(l.plan, l.state, l.plan.id().startsWith("humanoid")), ob, db);
    }

    /** The line a blow came along (origin, direction), or null if it can't tell. */
    @Nullable
    static Vec3[] ray(LivingEntity e, DamageSource src) {
        // A gun's round: the line it was fired along (gore.GoreStyles.shot).
        if (GoreStyles.shotFrom != null && GoreStyles.shotDir != null) return new Vec3[]{GoreStyles.shotFrom, GoreStyles.shotDir};
        Entity direct = src.getDirectEntity();
        if (direct instanceof Projectile p && p.getDeltaMovement().lengthSqr() > 1e-4) {
            Vec3 d = p.getDeltaMovement();
            return new Vec3[]{p.position().subtract(d.scale(2)), d};
        }
        if (direct instanceof Player a && a != e) {
            // A player strikes where they look.
            return new Vec3[]{a.getEyePosition(), a.getViewVector(1f)};
        }
        Entity from = direct instanceof LivingEntity && direct != e ? direct : src.getEntity() != e ? src.getEntity() : null;
        Vec3 p = from != null ? from.getEyePosition() : src.getSourcePosition();
        if (p == null) return null;
        // A creature (or a power) strikes at its own height, held within the body: a wolf finds legs, a golem the head.
        double y = Math.max(e.getY() + 0.1, Math.min(e.getY() + e.getBbHeight() - 0.1, p.y));
        Vec3 aim = new Vec3(e.getX(), y, e.getZ());
        return new Vec3[]{p, aim.subtract(p)};
    }

    /** The face of a limb's box (body space) toward a side. */
    static int sideFace(int side) {
        return switch (side) {
            case LimbState.BACK -> 5;
            case LimbState.RIGHT -> 1;
            case LimbState.LEFT -> 0;
            default -> 4;
        };
    }

    /** Sends each blow's mark ({limb, face, fx, fy, fz, amount}) to those watching, with the blow's style. */
    static void sendHits(LivingEntity e, Limbs l, DamageSource src, WoundFamily family, WoundStyle style, int angle,
                         java.util.List<double[]> marks, double max) {
        if (marks.isEmpty() || !family.wounds()) return;
        int element = com.jams.relicforge.cast.ElementStyle.index(com.jams.relicforge.stats.StatEffects.elementOf(src));
        int attacker = GoreFamilies.melee(src) && src.getDirectEntity() instanceof LivingEntity a && !a.getMainHandItem().isEmpty() ? a.getId() : -1;
        for (double[] m : marks) {
            int limb = (int) m[0];
            int stage = LimbState.stage(l.state, limb);
            if (stage == LimbState.GONE) continue;
            int share = (int) Math.round(Math.max(0, Math.min(1, m[5] / Math.max(1e-6, max))) * 255);
            int st = m.length > 6 ? (int) m[6] : style.ordinal();
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), new com.jams.relicforge.network.GoreHitPacket(e.getId(), limb,
                    (int) m[1], b(m[2]), b(m[3]), b(m[4]), share, st, family.ordinal(), element, angle, stage, attacker));
        }
    }

    private static int b(double f) {
        return (int) Math.round(Math.max(0, Math.min(1, f)) * 255);
    }

    /** A boss reels when one of its parts breaks or comes off: a moment slowed, worth aiming for. */
    static void stagger(LivingEntity e, long before, long after) {
        int worse = 0;
        for (int i = 0; i < LimbState.MAX; i++) worse += Math.max(0, LimbState.stage(after, i) - LimbState.stage(before, i));
        if (worse <= 0 || LimbState.worst(after) < LimbState.BROKEN) return;
        e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 30, 3, false, false));
    }

    /** An arm that broke or came off drops what its hand held: a gear a creature picked up falls, its own spawned gear is lost. */
    static void letGo(LivingEntity e, BodyPlan plan, long before, long after) {
        if (!(e instanceof Mob m)) return;
        for (int i : plan.of(BodyPlan.Role.ARM)) {
            // Gone, or just broken (impact pass step 4: a broken arm can't hold its weapon either).
            if (LimbState.stage(after, i) < LimbState.BROKEN || LimbState.stage(before, i) >= LimbState.BROKEN) continue;
            boolean right = plan.limb(i).side() > 0;
            EquipmentSlot slot = right != m.isLeftHanded() ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            ItemStack held = m.getItemBySlot(slot);
            if (held.isEmpty()) continue;
            // A bow stays in a broken arm's hand: an archer shoves with it instead (impact pass section 6).
            if (LimbState.stage(after, i) == LimbState.BROKEN && held.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem) continue;
            if (m.isPersistenceRequired()) m.spawnAtLocation(held.copy());
            m.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    static void applyEffects(LivingEntity e, Limbs l) {
        LimbEffects fx = LimbEffects.of(l.plan, l.state);
        double speed = fx.speed(), attack = fx.attack();
        // No cheese (design "Bosses"): a boss's broken parts slow it and weaken it a little, never to a crawl.
        if (l.boss) {
            speed = Math.max(BOSS_SPEED_FLOOR, speed);
            attack = Math.max(BOSS_ATTACK_FLOOR, attack);
        }
        modifier(e, Attributes.MOVEMENT_SPEED, SPEED, "gore_legs", speed - 1);
        modifier(e, Attributes.ATTACK_DAMAGE, ATTACK, "gore_arms", attack - 1);
    }

    private static void modifier(LivingEntity e, Attribute attr, UUID id, String name, double amount) {
        AttributeInstance inst = e.getAttribute(attr);
        if (inst == null) return;
        inst.removeModifier(id);
        if (Math.abs(amount) > 1e-6) inst.addTransientModifier(new AttributeModifier(id, "relicforge:" + name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }
}
