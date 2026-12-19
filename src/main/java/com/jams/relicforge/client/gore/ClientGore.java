package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.gore.GorePlans;
import com.jams.relicforge.gore.Limbs;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gore on the client (step 3, first slice): keeps each creature's limb state as the server sends it, sprays its fluid
 * where a limb just got worse, lets a fresh wound drip for a while, and hides limbs that are gone (vanilla humanoids:
 * {@link GoreBodies}; Facsimiles: {@link #facsimileHidden}). Distance tiers (design "LODs"): sprays within
 * {@link #SPRAY_RANGE} blocks, drips within {@link #DRIP_RANGE}; missing limbs stay hidden at any distance.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientGore {
    private ClientGore() {}

    static final double SPRAY_RANGE = 40, DRIP_RANGE = 16;
    static final int SPRAYS_PER_TICK = 24;
    private static long sprayTick;
    private static int sprays;
    /** A fresh wound drips for this long, then it's clotted. */
    static final int DRIP_TICKS = 600;
    /** Creatures with a wound still dripping: entity id to the game tick it stops. */
    private static final Int2LongOpenHashMap DRIPPING = new Int2LongOpenHashMap();
    private static final RandomSource RANDOM = RandomSource.create();

    public static GoreSetting setting() {
        return ClientConfig.gore();
    }

    /** From the server: a creature's limb state; {@code fresh} when it just changed. */
    public static void accept(int entityId, long state, int fluidId, boolean fresh) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(entityId) instanceof LivingEntity e)) return;
        Limbs l = Limbs.get(e);
        if (l == null) return;
        long before = l.state();
        GoreFluid fluid = GoreFluid.of(fluidId);
        l.accept(state, fluid);
        Limbs r = GorePlans.resolve(e);
        // The pose layers blend in again only when the gait changes: a crawler losing the broken leg it was already
        // dragging stays down (it used to stand up for the blend; Jams playtest 2026-12-10).
        if (fresh && (r == null || com.jams.relicforge.core.gore.GaitPick.of(r.plan(), before) != com.jams.relicforge.core.gore.GaitPick.of(r.plan(), state))) {
            l.changedAt = e.tickCount;
        }
        if (fresh && r != null) moments(e, l, r.plan(), before, state);
        e.refreshDimensions();
        if (r == null || !fresh || setting() == GoreSetting.OFF || fluid == GoreFluid.NONE) return;
        double dist = distance(e);
        if (dist > SPRAY_RANGE) return;
        BodyPlan plan = r.plan();
        BodyFrame frame = frame(e, plan);
        boolean bleeding = false;
        for (int i = 0; i < plan.size(); i++) {
            int was = LimbState.stage(before, i), now = LimbState.stage(state, i);
            if (now <= was) continue;
            spray(level, e, plan, frame, i, now, LimbState.family(state, i), LimbState.side(state, i), fluid, dist);
            if (now >= LimbState.BROKEN && LimbState.family(state, i).bleeds()) bleeding = true;
        }
        if (bleeding && fluid.drips() && setting() == GoreSetting.FULL) DRIPPING.put(entityId, level.getGameTime() + DRIP_TICKS);
    }

    /** From the server: cut in two (Jams 2026-12-11). The lost half flies off whole; what stays is drawn cut. */
    public static void bisect(com.jams.relicforge.network.BisectPacket m) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(m.entityId()) instanceof LivingEntity e)) return;
        Limbs r = GorePlans.resolve(e);
        if (r == null || r.plan() == null || m.axis() > 2) return;
        com.jams.relicforge.core.gore.Bisect.Cut cut = new com.jams.relicforge.core.gore.Bisect.Cut(m.axis(), m.at(), m.keepPositive());
        r.cut = cut;
        r.cutAway = com.jams.relicforge.core.gore.Bisect.awayMask(r.plan(), cut);
        if (setting() == GoreSetting.OFF) return;
        Vec3 dir = new Vec3(m.dx(), 0, m.dz());
        GoreGibs.half(e, r, cut, dir);
        // A great wet tear, and the cut sprays.
        Vec3 at = e.position().add(0, e.getBbHeight() * 0.5, 0);
        level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.HONEY_BLOCK_BREAK, net.minecraft.sounds.SoundSource.HOSTILE, 1.2f, 0.5f, false);
        level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, net.minecraft.sounds.SoundSource.HOSTILE, 1f, 0.6f, false);
        GoreFluid fluid = r.fluid();
        if (fluid == GoreFluid.NONE || distance(e) > SPRAY_RANGE) return;
        int rgb = fluid.rgb();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), 1.6f);
        int n = (int) Math.round(30 * ClientConfig.vfxDensity() * (setting() == GoreSetting.REDUCED ? 0.35 : 1));
        for (int i = 0; i < n; i++) {
            level.addParticle(dust, at.x + (RANDOM.nextDouble() - 0.5) * e.getBbWidth(), at.y + (RANDOM.nextDouble() - 0.5) * 0.4,
                    at.z + (RANDOM.nextDouble() - 0.5) * e.getBbWidth(), dir.x * 0.2 + (RANDOM.nextDouble() - 0.5) * 0.2, 0.1 + RANDOM.nextDouble() * 0.15,
                    dir.z * 0.2 + (RANDOM.nextDouble() - 0.5) * 0.2);
        }
        if (fluid != GoreFluid.DUST && distance(e) <= GoreStains.RANGE) {
            for (int i = 0; i < 6; i++) {
                Vec3 d = dir.add((RANDOM.nextDouble() - 0.5) * 1.2, -0.5 - RANDOM.nextDouble() * 0.8, (RANDOM.nextDouble() - 0.5) * 1.2);
                GoreStains.throwAt(level, e, at, d, 3, 0.9, rgb, RANDOM.nextLong());
            }
        }
    }

    /** From the server: one blow on one limb (impact pass step 2): kept for its carving and its flinch. */
    public static void hit(com.jams.relicforge.network.GoreHitPacket m) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(m.entityId()) instanceof LivingEntity e)) return;
        Limbs l = Limbs.get(e);
        if (l == null || m.limb() >= LimbState.MAX) return;
        long now = level.getGameTime();
        float share = m.share() / 255f;
        l.lastHitTick[m.limb()] = now;
        l.lastHitShare[m.limb()] = share;
        l.lastHitFace[m.limb()] = m.face();
        if (!WoundFamily.of(m.family()).wounds()) return;
        GoreBlood.blow(level, e, l.fluid(), WoundFamily.of(m.family()), share, m.attackerId());
        if (m.style() == com.jams.relicforge.core.gore.WoundStyle.EXIT.ordinal()) exitSpray(level, e, l, m, share);
        l.addHit(m.limb(), new Limbs.Hit(m.face(), m.fx() / 255f, m.fy() / 255f, m.fz() / 255f, share, m.style(), m.family(), m.element(),
                m.angle(), m.stage() >= LimbState.BROKEN, now, RANDOM.nextLong()));
    }

    // --- breaking moments (impact pass step 4) -------------------------------------------------------------------

    /** A leg giving way trips it into its crawl; a broken arm is clutched; a limb coming off spurts and recoils. */
    private static void moments(LivingEntity e, Limbs l, BodyPlan plan, long before, long state) {
        com.jams.relicforge.core.gore.GaitPick was = com.jams.relicforge.core.gore.GaitPick.of(plan, before), now = com.jams.relicforge.core.gore.GaitPick.of(plan, state);
        boolean down = now == com.jams.relicforge.core.gore.GaitPick.CRAWL || now == com.jams.relicforge.core.gore.GaitPick.FALLEN;
        boolean wasDown = was == com.jams.relicforge.core.gore.GaitPick.CRAWL || was == com.jams.relicforge.core.gore.GaitPick.FALLEN;
        if (down && !wasDown) l.tripAt = e.tickCount;
        for (int i = 0; i < plan.size(); i++) {
            int a = LimbState.stage(before, i), b = LimbState.stage(state, i);
            if (b <= a) continue;
            BodyPlan.Limb limb = plan.limb(i);
            if (limb.role() == BodyPlan.Role.ARM && b == LimbState.BROKEN) {
                l.clutchAt = e.tickCount;
                l.clutchLimb = i;
            }
            if (b == LimbState.GONE && limb.role() != BodyPlan.Role.TRUNK) {
                // The body recoils from it (a heavy flinch on the trunk, away from the stump's side)...
                int[] trunk = plan.of(BodyPlan.Role.TRUNK);
                if (trunk.length > 0) {
                    int t = trunk[0];
                    l.lastHitTick[t] = e.level().getGameTime();
                    l.lastHitShare[t] = 0.45f;
                    l.lastHitFace[t] = limb.side() > 0 ? 1 : limb.side() < 0 ? 0 : 4;
                }
                // ...cries out lower than its hurt...
                lowHurt(e);
                GoreBlood.gush(e, l.fluid());
                // ...and the stump spurts a while, in time with the piece flying off.
                if (setting() != GoreSetting.OFF && LimbState.family(state, i).bleeds() && l.fluid().drips()) {
                    SPURTS.add(new long[]{e.getId(), i, e.level().getGameTime() + SPURT_TICKS});
                }
            }
        }
    }

    static final int SPURT_TICKS = 14;
    /** Stumps spurting: entity id, limb, game tick it stops. */
    private static final List<long[]> SPURTS = new java.util.ArrayList<>();

    private static java.lang.reflect.Method hurtSound;
    private static boolean hurtSoundLooked;

    /** The creature's own hurt sound, pitched down (it's lost something). */
    private static void lowHurt(LivingEntity e) {
        try {
            if (!hurtSoundLooked) {
                hurtSoundLooked = true;
                for (String name : new String[]{"getHurtSound", "m_7975_"}) {
                    try {
                        hurtSound = LivingEntity.class.getDeclaredMethod(name, net.minecraft.world.damagesource.DamageSource.class);
                        hurtSound.setAccessible(true);
                        break;
                    } catch (NoSuchMethodException ignored) {
                    }
                }
            }
            if (hurtSound == null) return;
            Object s = hurtSound.invoke(e, e.damageSources().generic());
            if (s instanceof net.minecraft.sounds.SoundEvent se) {
                e.level().playLocalSound(e.getX(), e.getEyeY(), e.getZ(), se, e.getSoundSource(), 1.2f, 0.55f + RANDOM.nextFloat() * 0.1f, false);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static void spurts(ClientLevel level) {
        if (SPURTS.isEmpty()) return;
        long now = level.getGameTime();
        for (var it = SPURTS.iterator(); it.hasNext(); ) {
            long[] s = it.next();
            Entity ent = level.getEntity((int) s[0]);
            if (now >= s[2] || !(ent instanceof LivingEntity e) || setting() == GoreSetting.OFF) {
                it.remove();
                continue;
            }
            Limbs l = Limbs.get(e);
            if (l == null || l.plan() == null || s[1] >= l.plan().size() || distance(e) > SPRAY_RANGE) continue;
            // Pulses, weaker each beat: a heart pumping out of the stump.
            long left = s[2] - now;
            if (left % 3 != 0) continue;
            BodyPlan plan = l.plan();
            BodyFrame frame = frame(e, plan);
            BodyPlan.Limb limb = plan.limb((int) s[1]);
            double[] c = limb.centre();
            boolean leg = limb.role() == BodyPlan.Role.LEG;
            double y = leg ? limb.max()[1] - 1 : limb.role() == BodyPlan.Role.HEAD ? limb.min()[1] + 1 : limb.max()[1] - 2;
            double[] w = frame.toWorld(c[0], y, c[2]);
            double[] out = frame.toWorld(c[0] + Math.signum(c[0]) * 8, y, c[2]);
            Vec3 dir = new Vec3(out[0] - w[0], 0, out[2] - w[2]);
            dir = dir.lengthSqr() < 1e-6 ? new Vec3(0, 0, 0) : dir.normalize();
            double power = (double) left / SPURT_TICKS;
            Vec3 at = new Vec3(w[0], w[1], w[2]);
            if (distance(e) <= GoreStains.RANGE) {
                Vec3 d = dir.scale(0.6).add(0, 0.5 + RANDOM.nextDouble() * 0.3, 0);
                GoreStains.throwAt(level, e, at, d, 3 + power * 2, 0.3 * power + 0.1, l.fluid().rgb(), RANDOM.nextLong());
            }
            int rgb = l.fluid().rgb();
            DustParticleOptions dust = new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), 1.2f);
            int n = (int) Math.round(6 * power * ClientConfig.vfxDensity()) + 1;
            for (int i = 0; i < n; i++) {
                double sp = 0.15 + 0.2 * power + RANDOM.nextDouble() * 0.1;
                level.addParticle(dust, w[0], w[1], w[2], dir.x * sp + (RANDOM.nextDouble() - 0.5) * 0.05, 0.18 * power + RANDOM.nextDouble() * 0.08,
                        dir.z * sp + (RANDOM.nextDouble() - 0.5) * 0.05);
            }
        }
    }

    /** Out the far side: a spray along the line the blow carried on, and a splat where it lands. */
    private static void exitSpray(ClientLevel level, LivingEntity e, Limbs l, com.jams.relicforge.network.GoreHitPacket m, float share) {
        Limbs r = GorePlans.resolve(e);
        if (r == null || r.plan() == null || m.limb() >= r.plan().size() || setting() == GoreSetting.OFF || !l.fluid().drips()) return;
        double dist = distance(e);
        if (dist > SPRAY_RANGE) return;
        BodyPlan.Limb limb = r.plan().limb(m.limb());
        BodyFrame frame = frame(e, r.plan());
        double[] p = new double[3], q = new double[3];
        double[] f = {m.fx() / 255.0, m.fy() / 255.0, m.fz() / 255.0};
        for (int a = 0; a < 3; a++) p[a] = limb.min()[a] + f[a] * (limb.max()[a] - limb.min()[a]);
        System.arraycopy(p, 0, q, 0, 3);
        q[m.face() / 2] += (m.face() & 1) == 1 ? 8 : -8;
        double[] w = frame.toWorld(p[0], p[1], p[2]), w2 = frame.toWorld(q[0], q[1], q[2]);
        Vec3 at = new Vec3(w[0], w[1], w[2]);
        Vec3 dir = new Vec3(w2[0] - w[0], w2[1] - w[1], w2[2] - w[2]).normalize();
        if (dist <= GoreStains.RANGE) {
            for (int i = 0; i < 2; i++) {
                Vec3 d = dir.add((RANDOM.nextDouble() - 0.5) * 0.3, -0.25 - RANDOM.nextDouble() * 0.3, (RANDOM.nextDouble() - 0.5) * 0.3);
                GoreStains.throwAt(level, e, at, d, 3 + share * 3, 0.35 + share * 0.4, l.fluid().rgb(), RANDOM.nextLong());
            }
        }
        int rgb = l.fluid().rgb();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), 1.3f);
        int n = (int) Math.round((5 + share * 10) * ClientConfig.vfxDensity() * (setting() == GoreSetting.REDUCED ? 0.4 : 1));
        for (int i = 0; i < n; i++) {
            double sp = 0.2 + RANDOM.nextDouble() * 0.35;
            level.addParticle(dust, w[0], w[1], w[2], dir.x * sp + (RANDOM.nextDouble() - 0.5) * 0.08, dir.y * sp + RANDOM.nextDouble() * 0.06,
                    dir.z * sp + (RANDOM.nextDouble() - 0.5) * 0.08);
        }
    }

    static double distance(Entity e) {
        Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        return cam.getPosition().distanceTo(e.position());
    }

    static BodyFrame frame(LivingEntity e, BodyPlan plan) {
        double scale = e instanceof Facsimile f && f.body() != null ? f.body().scale() : com.jams.relicforge.gore.GoreEvents.standingHeight(e) * 16 / Math.max(1, plan.height());
        return new BodyFrame(e.getX(), e.getY(), e.getZ(), e.yBodyRot, scale);
    }

    private static void spray(ClientLevel level, LivingEntity e, BodyPlan plan, BodyFrame frame, int limb, int stage,
                              WoundFamily family, int side, GoreFluid fluid, double dist) {
        if (!family.wounds()) return;
        // A crowd torn up at once: past this many limbs a tick, the rest go without (the missing limbs still show).
        long tick = level.getGameTime();
        if (tick != sprayTick) {
            sprayTick = tick;
            sprays = 0;
        }
        if (++sprays > SPRAYS_PER_TICK) return;
        BodyPlan.Limb l = plan.limb(limb);
        double[] c = l.centre();
        double[] w = frame.toWorld(c[0], c[1], c[2]);
        // Sprays away from the side it was struck on.
        double[] away = switch (side) {
            case LimbState.BACK -> frame.toWorld(c[0], c[1], c[2] - 8);
            case LimbState.LEFT -> frame.toWorld(c[0] + 8, c[1], c[2]);
            case LimbState.RIGHT -> frame.toWorld(c[0] - 8, c[1], c[2]);
            default -> frame.toWorld(c[0], c[1], c[2] + 8);
        };
        Vec3 dir = new Vec3(away[0] - w[0], 0, away[2] - w[2]).normalize();
        Vec3 at = new Vec3(w[0], w[1], w[2]);
        sound(level, at, stage, family, fluid);
        if (stage == LimbState.GONE && (family.severs() || family == WoundFamily.FREEZE)) {
            // Frozen limbs shatter, burnt and dissolved ones are gone: only struck-off ones fly as a piece.
            // (A limb that went with a cut-off half flies with it, not on its own.)
            Limbs whole = Limbs.get(e);
            boolean withHalf = whole != null && (whole.cutAway & (1 << limb)) != 0;
            if (family != WoundFamily.FREEZE && family != WoundFamily.VOID && !withHalf) GoreGibs.spawn(e, l, at, dir, fluid);
        }
        effects(level, e, at, dir, stage, family, fluid, dist, frame.scale() / 16);
    }

    /**
     * A wound's spray where it is (any body: a creature's limb, or a crowd body's hit point, R5): stains thrown on what's
     * round it, a puff of its fluid, spores for the Bloom, chunks when it breaks or goes. {@code k}: blocks a body pixel.
     */
    static void effects(ClientLevel level, Entity source, Vec3 at, Vec3 dir, int stage, WoundFamily family, GoreFluid fluid, double dist, double k) {
        double[] w = {at.x, at.y, at.z};
        boolean wet = !(family == WoundFamily.BURN || family == WoundFamily.FREEZE || family == WoundFamily.SHOCK) && fluid != GoreFluid.DUST;
        if (wet && dist <= GoreStains.RANGE) {
            int throwsN = stage == LimbState.GONE ? 4 : stage == LimbState.BROKEN ? 2 : 1;
            for (int i = 0; i < throwsN; i++) {
                Vec3 d = dir.add((RANDOM.nextDouble() - 0.5) * 0.8, -0.6 - RANDOM.nextDouble() * 0.8, (RANDOM.nextDouble() - 0.5) * 0.8);
                GoreStains.throwAt(level, source, at, d, 3, stage == LimbState.GONE ? 0.8 : stage == LimbState.BROKEN ? 0.5 : 0.25, fluid.rgb(), RANDOM.nextLong());
            }
        }
        boolean dry = family == WoundFamily.BURN || family == WoundFamily.FREEZE || family == WoundFamily.SHOCK;
        double density = ClientConfig.vfxDensity() * (setting() == GoreSetting.REDUCED ? 0.35 : 1) * (dist > DRIP_RANGE ? 0.5 : 1);
        int n = (int) Math.round((stage == LimbState.GONE ? 18 : stage == LimbState.BROKEN ? 9 : 4) * density * (dry ? 0.4 : 1));
        int rgb = dry ? (family == WoundFamily.FREEZE ? 0xCFE8F2 : 0x2A2420) : fluid.rgb();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f),
                stage == LimbState.GONE ? 1.6f : 1.1f);
                for (int i = 0; i < n; i++) {
            double s = 0.05 + RANDOM.nextDouble() * 0.25;
            level.addParticle(dust, w[0] + (RANDOM.nextDouble() - 0.5) * 4 * k, w[1] + (RANDOM.nextDouble() - 0.5) * 4 * k,
                    w[2] + (RANDOM.nextDouble() - 0.5) * 4 * k, dir.x * s, 0.05 + RANDOM.nextDouble() * 0.1, dir.z * s);
        }
        if (fluid == GoreFluid.POWDER) {
            // A creeper's insides are half gunpowder: every wound breathes out a puff of it.
            int m = (int) Math.round((stage == LimbState.GONE ? 8 : stage == LimbState.BROKEN ? 4 : 2) * density);
            for (int i = 0; i < m; i++)
                level.addParticle(ParticleTypes.SMOKE, w[0], w[1], w[2], dir.x * 0.05 + (RANDOM.nextDouble() - 0.5) * 0.05,
                        0.03 + RANDOM.nextDouble() * 0.05, dir.z * 0.05 + (RANDOM.nextDouble() - 0.5) * 0.05);
        }
        if (fluid == GoreFluid.SPORE) {
            // The Bloom: every wound breathes out a slow cloud of spores that hangs and drifts up.
            int m = (int) Math.round((stage == LimbState.GONE ? 14 : stage == LimbState.BROKEN ? 7 : 3) * density);
            DustParticleOptions spore = new DustParticleOptions(new Vector3f(0.78f, 0.70f, 0.46f), 1.4f);
            for (int i = 0; i < m; i++)
                level.addParticle(spore, w[0] + (RANDOM.nextDouble() - 0.5) * 3 * k, w[1] + (RANDOM.nextDouble() - 0.5) * 3 * k,
                        w[2] + (RANDOM.nextDouble() - 0.5) * 3 * k, dir.x * 0.02 + (RANDOM.nextDouble() - 0.5) * 0.03,
                        0.01 + RANDOM.nextDouble() * 0.03, dir.z * 0.02 + (RANDOM.nextDouble() - 0.5) * 0.03);
        }
        if (stage == LimbState.GONE || (stage == LimbState.BROKEN && !dry)) {
            // Bits of it: chunks that fly and fall.
            BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, chunk(dry && family == WoundFamily.BURN ? null : fluid, family));
            int m = (int) Math.round((stage == LimbState.GONE ? 10 : 3) * density);
            for (int i = 0; i < m; i++) {
                double s = 0.1 + RANDOM.nextDouble() * 0.2;
                level.addParticle(bits, w[0], w[1], w[2], dir.x * s + (RANDOM.nextDouble() - 0.5) * 0.15, 0.15 + RANDOM.nextDouble() * 0.15,
                        dir.z * s + (RANDOM.nextDouble() - 0.5) * 0.15);
            }
        }
        }

    /** What a limb breaking or coming off sounds like: a crack of bone, a wet tear, a shatter of ice, a hiss. */
    static void sound(ClientLevel level, Vec3 at, int stage, WoundFamily family, GoreFluid fluid) {
        if (stage < LimbState.BROKEN) return;
        boolean gone = stage == LimbState.GONE;
        net.minecraft.sounds.SoundEvent s;
        float vol, pitch = 0.9f + RANDOM.nextFloat() * 0.2f;
        if (family == WoundFamily.FREEZE) {
            s = gone ? net.minecraft.sounds.SoundEvents.GLASS_BREAK : net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT;
            vol = gone ? 0.8f : 0.6f;
        } else if (family == WoundFamily.BURN || family == WoundFamily.SHOCK) {
            s = net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH;
            vol = gone ? 0.5f : 0.3f;
        } else if (fluid == GoreFluid.DUST) {
            s = net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK;
            vol = gone ? 1f : 0.7f;
            pitch *= gone ? 0.9f : 1.3f;
        } else if (fluid == GoreFluid.NONE) {
            s = net.minecraft.sounds.SoundEvents.IRON_GOLEM_DAMAGE;
            vol = 0.5f;
        } else if (gone) {
            s = net.minecraft.sounds.SoundEvents.HONEY_BLOCK_BREAK;
            vol = 1f;
            pitch *= 0.6f;
            level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK, net.minecraft.sounds.SoundSource.HOSTILE, 0.6f, 0.8f, false);
        } else {
            s = net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK;
            vol = 0.6f;
            pitch *= 1.4f;
        }
        level.playLocalSound(at.x, at.y, at.z, s, net.minecraft.sounds.SoundSource.HOSTILE, vol, pitch, false);
    }

    /** A block whose break bits read as chunks of what the creature is made of. */
    static BlockState chunk(GoreFluid fluid, WoundFamily family) {
        if (family == WoundFamily.FREEZE) return Blocks.PACKED_ICE.defaultBlockState();
        if (fluid == null) return Blocks.BLACKSTONE.defaultBlockState();
        Block b = switch (fluid) {
            case RED -> Blocks.NETHER_WART_BLOCK;
            case ROT -> Blocks.MUD;
            case DUST -> Blocks.BONE_BLOCK;
            case FACSIMILE -> Blocks.MAGENTA_TERRACOTTA;
            case BLIGHT -> Blocks.MOSS_BLOCK;
            case ENDER -> Blocks.PURPLE_TERRACOTTA;
            case NETHER -> Blocks.ORANGE_TERRACOTTA;
            case BRINE -> Blocks.WARPED_WART_BLOCK;
            case NONE -> Blocks.IRON_BLOCK;
            case POWDER -> Blocks.GREEN_CONCRETE_POWDER;
            case SPORE -> Blocks.BROWN_MUSHROOM_BLOCK;
        };
        return b.defaultBlockState();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            DRIPPING.clear();
            SPURTS.clear();
            return;
        }
        spurts(level);
        if (DRIPPING.isEmpty()) return;
        long now = level.getGameTime();
        if (now % 4 != 0) return;
        boolean full = setting() == GoreSetting.FULL;
        var it = DRIPPING.int2LongEntrySet().fastIterator();
        while (it.hasNext()) {
            var en = it.next();
            Entity ent = level.getEntity(en.getIntKey());
            if (!full || en.getLongValue() < now || !(ent instanceof LivingEntity e) || !e.isAlive()) {
                it.remove();
                continue;
            }
            if (distance(e) > DRIP_RANGE) continue;
            Limbs l = Limbs.get(e);
            if (l == null || l.plan() == null) continue;
            drip(level, e, l);
        }
    }

    private static void drip(ClientLevel level, LivingEntity e, Limbs l) {
        BodyPlan plan = l.plan();
        BodyFrame frame = frame(e, plan);
        long state = l.state();
        BlockParticleOption drop = new BlockParticleOption(ParticleTypes.BLOCK, chunk(l.fluid(), WoundFamily.CUT));
        for (int i = 0; i < plan.size(); i++) {
            if (LimbState.stage(state, i) < LimbState.BROKEN || !LimbState.family(state, i).bleeds() || RANDOM.nextFloat() > 0.5f) continue;
            BodyPlan.Limb limb = plan.limb(i);
            // From the stump's end (the joint) when gone, else from the wound's middle.
            double[] c = limb.centre();
            double y = LimbState.stage(state, i) == LimbState.GONE ? limb.max()[1] - 1 : c[1];
            double[] w = frame.toWorld(c[0], y, c[2]);
            level.addParticle(drop, w[0], w[1], w[2], 0, -0.05, 0);
            // Where it drips, a dot on the ground.
            if (RANDOM.nextFloat() < 0.35f) GoreStains.throwAt(level, e, new Vec3(w[0], w[1], w[2]), new Vec3(0, -1, 0), 4, 0.05, l.fluid().rgb(), RANDOM.nextLong());
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        DRIPPING.clear();
        SPURTS.clear();
        BONE_SLOTS.clear();
        FACS.clear();
    }

    // --- Facsimiles -------------------------------------------------------------------------------------

    /** One gore mark on a Facsimile: drawn on bone {@code bone}'s frame as one of its own cubes. */
    public record FacsMark(int bone, com.jams.relicforge.core.facsimile.BodyPart.Cube cube) {}

    private record FacsCache(long state, int hits, BodyAssembly.Assembled body, boolean near, List<FacsMark> marks,
                             Map<Integer, FacsCarve.Carved> carved) {}

    private static final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<FacsCache> FACS = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    private static final String[] FACE_NAMES = {"west", "east", "down", "up", "north", "south"};

    /** A wound mark's atlas material (on a Bloomed of the given city biome, fungal pith and mould where flesh would be). */
    static String atlas(com.jams.relicforge.core.gore.WoundMarks.Mat m, String bloom) {
        return FacsCarve.atlas(m, bloom);
    }

    static String atlas(com.jams.relicforge.core.gore.WoundMarks.Mat m) {
        return FacsCarve.atlas(m, null);
    }

    /**
     * A Facsimile's wounds and stumps (gore step 3): marks on the first bone of each hurt piece, in its own body's
     * materials; a gone piece leaves a stub of its first bone with a raw end and bone. Worked out when its limbs change.
     */
    public static List<FacsMark> facsimileMarks(Facsimile f, BodyAssembly.Assembled body) {
        Limbs l = Limbs.get(f);
        if (l == null || body == null || (l.state() == 0 && !anyHits(l))) {
            if (!FACS.isEmpty()) FACS.remove(f.getId());
            return List.of();
        }
        boolean near = distance(f) <= GoreLayer.MARK_RANGE;
        int hits = java.util.Arrays.hashCode(l.hitsVersion) * 31 + l.fluid().ordinal();
        FacsCache c = FACS.get(f.getId());
        if (c != null && c.state == l.state() && c.hits == hits && c.body == body && c.near == near) return c.marks;
        if (FACS.size() > 512) FACS.clear();
        String bloom = f instanceof com.jams.relicforge.entity.BloomedFacsimile bf ? bf.kind().biomeId() : null;
        List<FacsMark> out = buildMarks(f.getId(), body, l.state(), l.fluid(), bloom);
        Map<Integer, FacsCarve.Carved> carved = Map.of();
        if (near) {
            int[] slots = BONE_SLOTS.computeIfAbsent(body, HitParts::boneSlots);
            com.jams.relicforge.core.facsimile.Mat4[] rest = com.jams.relicforge.core.facsimile.BodyPose.fk(body, null).world();
            com.jams.relicforge.core.facsimile.BodyGenome g = f.genome();
            String skin = g == null ? "skin_waxy" : com.jams.relicforge.RelicContent.bodies().get(com.jams.relicforge.core.facsimile.BodyPart.Slot.SKIN, g.skin())
                    .map(p -> p.skin().material()).orElse("skin_waxy");
            try {
                carved = Map.copyOf(FacsCarve.carve(body.bones(), rest, slots, l.plan(), blows(l, f.level().getGameTime()), l.state(), l.fluid(), bloom, skin,
                        g == null ? 0 : g.seed()));
            } catch (RuntimeException e) {
                carved = Map.of();   // (a body the carver can't read is drawn whole rather than not at all)
            }
        }
        FACS.put(f.getId(), new FacsCache(l.state(), hits, body, near, out, carved));
        return out;
    }

    private static boolean anyHits(Limbs l) {
        for (List<Limbs.Hit> h : l.hits) if (h != null && !h.isEmpty()) return true;
        return false;
    }

    /** A limb's blows as the carver takes them (the element's surface looked up, a bore still glowing for a while). */
    @SuppressWarnings("unchecked")
    private static List<FacsCarve.Blow>[] blows(Limbs l, long now) {
        List<FacsCarve.Blow>[] out = new List[l.hits.length];
        for (int i = 0; i < l.hits.length; i++) {
            List<Limbs.Hit> hs = l.hits[i];
            if (hs == null || hs.isEmpty()) continue;
            List<FacsCarve.Blow> bs = new java.util.ArrayList<>(hs.size());
            for (Limbs.Hit h : hs) {
                String el = h.element() > 0 && h.element() < com.jams.relicforge.cast.ElementStyle.INDEXED.size()
                        ? com.jams.relicforge.cast.ElementStyle.INDEXED.get(h.element()) : "";
                bs.add(new FacsCarve.Blow(h.face(), h.fx(), h.fy(), h.fz(), h.share(), com.jams.relicforge.core.gore.WoundStyle.of(h.style()),
                        WoundFamily.of(h.family()), com.jams.relicforge.core.gore.WoundStyle.elementMat(el), h.broken(), h.angle(),
                        now - h.tick() < GoreCarve.GLOW_TICKS, h.seed()));
            }
            out[i] = bs;
        }
        return out;
    }

    /**
     * A Facsimile's carved wounds by bone (FacsCarve: each blow cut into the whole piece, as on a vanilla mob); empty for
     * none. Read after {@link #facsimileMarks} for the same body.
     */
    public static Map<Integer, FacsCarve.Carved> facsimileCarved(Facsimile f, BodyAssembly.Assembled body) {
        FacsCache c = FACS.get(f.getId());
        return c == null || c.body != body ? Map.of() : c.carved;
    }

    /**
     * The stumps of a Facsimile's gone pieces (its wounds are carved: FacsCarve).
     *
     * @param bloom a Bloomed's city biome (null for any other Facsimile): its stump goes on the piece's whole outside
     *              and is fungal, not pink flesh
     */
    private static List<FacsMark> buildMarks(int id, BodyAssembly.Assembled body, long state, GoreFluid fluid, String bloom) {
        boolean outer = bloom != null;
        int[] slots = BONE_SLOTS.computeIfAbsent(body, HitParts::boneSlots);
        List<BodyAssembly.Placed> bones = body.bones();
        com.jams.relicforge.core.facsimile.Mat4[] rest = com.jams.relicforge.core.facsimile.BodyPose.fk(body, null).world();
        List<FacsMark> out = new java.util.ArrayList<>();
        List<com.jams.relicforge.core.gore.WoundMarks.Mark> marks = new java.util.ArrayList<>();
        for (int slot = 0; slot < LimbState.MAX; slot++) {
            if (LimbState.stage(state, slot) != LimbState.GONE) continue;
            int root = -1;
            for (int b = 0; b < bones.size() && root < 0; b++) {
                if (slots[b] != slot || bones.get(b).cubes().isEmpty()) continue;
                int parent = bones.get(b).parent();
                if (parent < 0 || slots[parent] != slot) root = b;
            }
            if (root < 0) continue;
            com.jams.relicforge.core.facsimile.BodyPart.Cube cube = bones.get(root).cubes().get(0);
            double[] min = cube.from(), max = cube.to();
            if (outer) {
                double[][] box = outside(bones, rest, slots, slot, root, OUTER_PAD);
                min = box[0];
                max = box[1];
            }
            WoundFamily fam = LimbState.family(state, slot);
            long seed = id * 341873128712L + slot * 132897987541L;
            marks.clear();
            int axis = 0;
            for (int k = 1; k < 3; k++) if (max[k] - min[k] > max[axis] - min[axis]) axis = k;
            boolean atMin = Math.abs(min[axis]) <= Math.abs(max[axis]);
            if (outer) {
                // The stump is where the piece joined on: the face of its box nearest its bone's pivot (a head's
                // neck, underneath), not along its longest side (Jams 2026-12-16: heads came off sideways).
                double best = Double.MAX_VALUE;
                for (int k = 0; k < 3; k++) {
                    for (int end = 0; end < 2; end++) {
                        double d = Math.abs(end == 0 ? min[k] : max[k]);
                        if (d < best) {
                            best = d;
                            axis = k;
                            atMin = end == 0;
                        }
                    }
                }
            }
            double len = Math.max(1.5, Math.min(3, (max[axis] - min[axis]) * 0.3));
            com.jams.relicforge.core.gore.WoundMarks.stump(min, max, axis, atMin, len, fam, fluid, seed, marks);
            for (com.jams.relicforge.core.gore.WoundMarks.Mark m : marks) {
                java.util.Map<String, String> faces = new java.util.HashMap<>();
                if (m.face() >= 0) faces.put(FACE_NAMES[m.face()], atlas(m.faceMat(), bloom));
                out.add(new FacsMark(root, new com.jams.relicforge.core.facsimile.BodyPart.Cube(m.min(), m.max(), atlas(m.mat(), bloom), faces)));
            }
        }
        return List.copyOf(out);
    }

    /** Clears the thin mould plates laid a hair over a Bloomed's clothes. */
    private static final double OUTER_PAD = 0.2;

    /**
     * The box round a piece (a limb's root bone; the trunk's or head's bones, all but growths), in its root bone's frame at rest, padded out past anything laid
     * thin over it.
     */
    static double[][] outside(List<BodyAssembly.Placed> bones, com.jams.relicforge.core.facsimile.Mat4[] rest, int[] slots, int slot, int root, double pad) {
        double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        double[] o = rest[root].origin(), r = rest[root].rotation();
        for (int b = 0; b < bones.size(); b++) {
            BodyAssembly.Placed p = bones.get(b);
            if (slots[b] != slot || p.role().equals("growth") || p.role().equals("rooted") || p.role().equals("sway")) continue;
            // (A limb's lower bones bend away from its root, so only the trunk's and head's bones join it.)
            if (b != root && p.kind() != BodyAssembly.Kind.TORSO && p.kind() != BodyAssembly.Kind.HEAD) continue;
            for (com.jams.relicforge.core.facsimile.BodyPart.Cube c : p.cubes()) {
                for (int k = 0; k < 8; k++) {
                    double[] w = rest[b].apply((k & 1) == 0 ? c.from()[0] : c.to()[0], (k & 2) == 0 ? c.from()[1] : c.to()[1],
                            (k & 4) == 0 ? c.from()[2] : c.to()[2]);
                    double dx = w[0] - o[0], dy = w[1] - o[1], dz = w[2] - o[2];
                    for (int j = 0; j < 3; j++) {
                        double v = r[j] * dx + r[3 + j] * dy + r[6 + j] * dz;
                        min[j] = Math.min(min[j], v);
                        max[j] = Math.max(max[j], v);
                    }
                }
            }
        }
        for (int j = 0; j < 3; j++) {
            min[j] -= pad;
            max[j] += pad;
        }
        return new double[][]{min, max};
    }

    private static final Map<BodyAssembly.Assembled, int[]> BONE_SLOTS = new IdentityHashMap<>();

    /**
     * The bones a Facsimile doesn't draw this frame: the Blight's (may be null) and every bone of a piece that's gone.
     * Returns {@code hidden} itself when nothing is gone.
     */
    public static boolean[] facsimileHidden(Facsimile f, BodyAssembly.Assembled body, boolean[] hidden) {
        Limbs l = Limbs.get(f);
        if (l == null || l.state() == 0 || body == null) return hidden;
        long state = l.state();
        boolean any = false;
        for (int i = 0; i < LimbState.MAX; i++) if (LimbState.stage(state, i) == LimbState.GONE) any = true;
        if (!any) return hidden;
        int[] slots = BONE_SLOTS.get(body);
        if (slots == null) {
            if (BONE_SLOTS.size() > 256) BONE_SLOTS.clear();
            slots = HitParts.boneSlots(body);
            BONE_SLOTS.put(body, slots);
        }
        boolean[] out = hidden == null ? new boolean[slots.length] : hidden.length >= slots.length ? hidden.clone() : java.util.Arrays.copyOf(hidden, slots.length);
        for (int b = 0; b < slots.length; b++) {
            if (slots[b] >= 0 && LimbState.stage(state, slots[b]) == LimbState.GONE) out[b] = true;
        }
        return out;
    }
}
