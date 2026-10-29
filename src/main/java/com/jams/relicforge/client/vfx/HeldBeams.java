package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.BeamLook;
import com.jams.relicforge.core.visual.ColorMath;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.perpendiculars;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * Channelled beams held on (rf476, VfxPacket.Kind.HELD_BEAM). The server still fires a channel in pulses, but each
 * pulse only renews one beam here, kept per caster, relic and target index: between pulses it follows the caster's
 * aim frame by frame, so it reads as one continuous stream instead of a flicker every quarter second.
 *
 * <p>How it looks scales with its power (core.visual.BeamLook): width, the square pressure frames running down it,
 * how much it throws off where it touches, and for the strongest a rumble in the caster's view while they hold it.
 * It flares wide when it lights, settles, and thins to a thread when let go.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class HeldBeams {
    private HeldBeams() {}

    private record Key(int caster, long seed, int index) {}

    private static final Map<Key, Held> LIVE = new HashMap<>();

    /** One pulse of a held beam: lights it, or keeps it lit and moves its ends on. */
    static void receive(Fx f, Vec3 from, Vec3 to, float packed, int casterId) {
        long now = f.level.getGameTime();
        int index = BeamLook.index(packed);
        Key key = new Key(casterId, f.seed, index);
        Held h = LIVE.get(key);
        if (h == null || h.goingOut(now)) {
            h = new Held(f, casterId, index, BeamLook.style(packed), BeamLook.power(packed), from, to, now);
            LIVE.put(key, h);
            WorldFx.addShape(h);
            h.ignite();
        }
        h.renew(now, from, to, BeamLook.power(packed));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        Iterator<Held> it = LIVE.values().iterator();
        while (it.hasNext()) {
            Held h = it.next();
            if (h.dead || h.f.level != mc.level || now - h.renewedAt > BeamLook.HOLD_TICKS + BeamLook.FADE_TICKS + 2) {
                it.remove();
                continue;
            }
            if (h.goingOut(now)) h.letGo();
            else h.tick(mc, now);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) LIVE.clear();
    }

    /** P7b: a low-pressure sodium lamp's colours. */
    static final int SODIUM_PRIMARY = 0xFF8A1A, SODIUM_HIGHLIGHT = 0xFFC060, SODIUM_SECONDARY = 0xB4500C, SODIUM_CORE = 0xFFE7B8;

    static final class Held extends WorldFx.Shape {
        final Fx f;
        final int casterId, index;
        final boolean searing, detached, jagged;
        /** P7b: the Parkade's orange streetlight from a lamp over the head, the Hotel's thin door-viewer thread. */
        final boolean sodium, peephole;
        /** The power it's drawn at, eased towards the last pulse's so a stack wearing off doesn't snap it thin. */
        float power, targetPower;
        Vec3 prevFrom, from, prevTo, to;
        long renewedAt;
        boolean dead, letGo;

        Held(Fx f, int casterId, int index, int style, int power, Vec3 from, Vec3 to, long now) {
            super(Integer.MAX_VALUE / 2);
            this.f = f;
            this.casterId = casterId;
            this.index = index;
            this.searing = (style & BeamLook.SEARING) != 0;
            this.detached = (style & BeamLook.DETACHED) != 0;
            this.sodium = (style & BeamLook.SODIUM) != 0;
            this.peephole = (style & BeamLook.PEEPHOLE) != 0;
            this.jagged = f.is("lightning");
            this.power = this.targetPower = power;
            this.prevFrom = this.from = from;
            this.prevTo = this.to = to;
            this.renewedAt = now;
        }

        boolean goingOut(long now) {
            return dead || now - renewedAt > BeamLook.HOLD_TICKS;
        }

        void renew(long now, Vec3 newFrom, Vec3 newTo, int newPower) {
            float k = Mth.clamp((now - renewedAt) / 5f, 0, 1);
            prevFrom = prevFrom.lerp(from, k);
            prevTo = prevTo.lerp(to, k);
            from = newFrom;
            to = newTo;
            targetPower = newPower;
            renewedAt = now;
        }

        float width() {
            return BeamLook.width(power) * (peephole ? 0.45f : sodium ? 1.15f : 1f);
        }

        int core() {
            if (sodium) return SODIUM_CORE;
            if (peephole) return 0xF4FAFF;
            return searing ? 0xFFFFFF : ColorMath.mix(f.highlight(), 0xFFFFFF, 0.55f);
        }

        /** Its colours: the element's, or a sodium lamp's own orange whatever the element (P7b). */
        int primary() {
            return sodium ? SODIUM_PRIMARY : peephole ? ColorMath.mix(f.primary(), 0xDDEBFF, 0.6f) : f.primary();
        }

        int highlight() {
            return sodium ? SODIUM_HIGHLIGHT : peephole ? 0xEAF3FF : f.highlight();
        }

        int secondary() {
            return sodium ? SODIUM_SECONDARY : f.secondary();
        }

        // --- where it runs ------------------------------------------------------------------

        /** Its two ends this frame: from the caster's hand along their aim, else eased between the pulses' ends. */
        Vec3[] ends(float now) {
            float k = Mth.clamp((now - renewedAt) / 5f, 0, 1);
            Vec3 a = prevFrom.lerp(from, k), b = prevTo.lerp(to, k);
            if (detached) return new Vec3[]{a, b};
            Entity e = f.level.getEntity(casterId);
            if (!(e instanceof LivingEntity caster) || !caster.isAlive()) return new Vec3[]{a, b};
            float partial = now - (float) Math.floor(now);
            Vec3 look = caster.getViewVector(partial);
            Vec3 hand = caster.getEyePosition(partial).add(0, -0.35, 0).add(look.scale(0.4));
            // P7b: a sodium lamp shines down from a lamp hung over the caster's head onto where they aim.
            if (sodium) {
                Vec3 lamp = caster.getEyePosition(partial).add(0, 1.5, 0).add(look.multiply(1, 0, 1).scale(0.3));
                Vec3 aimEnd = index == 0 ? hand.add(look.scale(a.distanceTo(b))) : b;
                return new Vec3[]{lamp, aimEnd};
            }
            // The first beam runs straight down the aim (as far as the server last found it reaching); extra targets'
            // beams leave the hand and bend to their creature.
            if (index == 0) return new Vec3[]{hand, hand.add(look.scale(a.distanceTo(b)))};
            return new Vec3[]{hand, b};
        }

        // --- drawing ------------------------------------------------------------------------

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            float since = d.time - renewedAt;
            float out = Mth.clamp((since - BeamLook.HOLD_TICKS) / BeamLook.FADE_TICKS, 0, 1);
            if (out >= 1) {
                dead = true;
                life = 1;
                return;
            }
            Vec3[] e = ends(d.time);
            Vec3 a = e[0], b = e[1];
            Vec3 delta = b.subtract(a);
            double len = delta.length();
            if (len < 0.05) return;
            Vec3 dir = delta.scale(1 / len);

            // Lights wide and settles; goes out by thinning to a thread.
            float ignite = age < BeamLook.IGNITE_TICKS ? WorldFx.easeOut(age / BeamLook.IGNITE_TICKS) * 1.35f
                    : 1 + 0.35f * Math.max(0, 1 - (age - BeamLook.IGNITE_TICKS) / 5f);
            float wobble = 1 + 0.05f * Mth.sin(d.time * 1.9f + (f.seed & 15)) + 0.03f * Mth.sin(d.time * 5.3f);
            float w = width() * ignite * wobble * (1 - out * out);
            float alpha = 1 - out;
            float scroll = -d.time * (0.18f + 0.04f * (float) BeamLook.scale(power));

            // Seen down its own length (the caster in first person) the beam starts further out and the hand's glare is
            // kept small, or a heavy one would white out the screen.
            boolean ownView = isLocalCaster() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
            List<Vec3> pts = jagged ? kinks(a, b, (long) (born * 31 + (int) (d.time / 2))) : List.of(a, b);
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            float uPer = 0.25f / Math.max(0.1f, w);
            // It swells out of the hand over its first block or two (straight beams; a jagged one crackles end to end).
            double taper = jagged ? 0 : Math.min(len * 0.4, ownView ? 2.5 : 1.5);
            strand(d, beam, pts, a, dir, taper, w * 2.6f, secondary(), alpha * 0.4f, scroll * 0.6f, uPer * 0.5f);
            strand(d, beam, pts, a, dir, taper, w * 1.4f, searing ? highlight() : primary(), alpha * 0.8f, scroll, uPer);
            strand(d, beam, pts, a, dir, taper, w * 0.5f, core(), alpha, scroll * 1.8f, uPer * 1.4f);
            if (jagged && f.looks.size() > 1) d.ribbon(beam, pts, w * 0.7f, secondary(), alpha * 0.6f, scroll, uPer);

            frames(d, a, dir, len, w, alpha);

            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            float flicker = 0.85f + 0.15f * Mth.sin(d.time * 3.1f);
            float hand = ownView ? 0.3f : 1;
            d.billboard(glow, a, w * 2.0f * flicker * hand, primary(), alpha * 0.8f * hand);
            d.billboard(glow, a, w * 0.9f * hand, 0xFFFFFF, alpha * 0.7f * hand);
            d.billboard(glow, b, w * 3.0f * flicker, highlight(), alpha * 0.85f);
            d.billboard(glow, b, w * 1.3f, core(), alpha);
            if (sodium) {
                // The lamp itself: a hooded orange glow, and a pool of its light where it lands.
                d.billboard(glow, a, 0.9f * flicker, SODIUM_PRIMARY, alpha * 0.9f);
                d.billboard(glow, a, 0.45f, SODIUM_CORE, alpha);
                d.billboard(glow, b, 1.6f + w * 2, SODIUM_SECONDARY, alpha * 0.35f);
            }
            if (peephole) fishEye(d, a, b, dir, alpha);
        }

        /** P7b: the door viewer's lens where the Peephole looks: a bulging ring, a second inside it, and a pale glare. */
        private void fishEye(WorldFx.Draw d, Vec3 a, Vec3 b, Vec3 dir, float alpha) {
            Vec3[] basis = perpendiculars(dir);
            VertexConsumer vc = d.buffer(RelicRenderTypes.WHITE);
            float breathe = 1 + 0.06f * Mth.sin(d.time * 0.5f);
            for (int ring = 0; ring < 2; ring++) {
                double rad = (ring == 0 ? 0.7 : 0.42) * breathe;
                Vec3 c = b.subtract(dir.scale(ring == 0 ? 0.25 : 0.1));
                List<Vec3> loop = new ArrayList<>(17);
                for (int j = 0; j <= 16; j++) {
                    double ang = j * Math.PI * 2 / 16;
                    loop.add(c.add(basis[0].scale(Math.cos(ang) * rad)).add(basis[1].scale(Math.sin(ang) * rad)));
                }
                d.ribbon(vc, loop, ring == 0 ? 0.06f : 0.035f, ring == 0 ? 0xC8B48A : 0xEAF3FF, alpha * 0.85f, 0, 0);
            }
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, b.subtract(dir.scale(0.2)), 0.5f, 0xEAF3FF, alpha * 0.5f);
        }

        /** One layer of the beam: thin at the hand, full width after {@code taper} blocks, then on to the end. */
        private static void strand(WorldFx.Draw d, VertexConsumer vc, List<Vec3> pts, Vec3 a, Vec3 dir, double taper, float width,
                                   int rgb, float alpha, float u0, float uPer) {
            if (taper <= 0) {
                d.ribbon(vc, pts, width, rgb, alpha, u0, uPer);
                return;
            }
            Vec3 m = a.add(dir.scale(taper));
            d.ribbon(vc, List.of(a, m), width * 0.55f, width, rgb, alpha * 0.7f, alpha, u0, uPer);
            d.ribbon(vc, List.of(m, pts.get(pts.size() - 1)), width, rgb, alpha, u0 + (float) taper * uPer, uPer);
        }

        /**
         * Square pressure frames racing down the beam from the hand: the blocky read of its force. More, faster and
         * larger the stronger it is; none on a weak one.
         */
        private void frames(WorldFx.Draw d, Vec3 a, Vec3 dir, double len, float w, float alpha) {
            int n = BeamLook.frames(power);
            if (n == 0) return;
            Vec3[] basis = perpendiculars(dir);
            float speed = 0.5f + 0.15f * (float) BeamLook.scale(power);
            VertexConsumer vc = d.buffer(RelicRenderTypes.WHITE);
            float spin = d.time * 0.08f;
            for (int i = 0; i < n; i++) {
                float k = (float) ((d.time * speed / len + i / (double) n) % 1.0);
                float half = w * (0.5f + 0.3f * k);
                float edge = Math.min(1, Math.min(k * 6, (1 - k) * 4));
                Vec3 c = a.add(dir.scale(len * k));
                List<Vec3> sq = new ArrayList<>(5);
                for (int j = 0; j <= 4; j++) {
                    double ang = spin + Math.PI / 4 + j * Math.PI / 2;
                    sq.add(c.add(basis[0].scale(Math.cos(ang) * half * 1.41)).add(basis[1].scale(Math.sin(ang) * half * 1.41)));
                }
                d.ribbon(vc, sq, w * 0.14f, f.highlight(), alpha * edge * 0.75f, 0, 0);
            }
        }

        private static List<Vec3> kinks(Vec3 a, Vec3 b, long seed) {
            Random r = new Random(seed);
            Vec3 delta = b.subtract(a);
            double len = delta.length();
            int n = Math.max(2, (int) (len * 1.8));
            Vec3[] basis = perpendiculars(delta.scale(1 / Math.max(1e-4, len)));
            List<Vec3> pts = new ArrayList<>(n + 1);
            for (int i = 0; i <= n; i++) {
                double k = i / (double) n;
                double amp = (i == 0 || i == n) ? 0 : 0.3 * Math.sin(Math.PI * k) + 0.08;
                pts.add(a.add(delta.scale(k)).add(basis[0].scale((r.nextDouble() * 2 - 1) * amp))
                        .add(basis[1].scale((r.nextDouble() * 2 - 1) * amp)));
            }
            return pts;
        }

        // --- once a tick: what it throws off, how it sounds and feels -----------------------

        void ignite() {
            float s = (float) BeamLook.scale(power);
            Vec3 a = from;
            WorldFx.flash(a, 0.6f + width() * 2.5f, highlight(), 6);
            if (sodium) f.sound(() -> SoundEvents.REDSTONE_TORCH_BURNOUT, a, 0.4f, 0.6f);
            if (peephole) f.sound(() -> SoundEvents.SPYGLASS_USE, a, 0.8f, 1.0f);
            f.castSound(a, 0.7f);
            f.sound(() -> SoundEvents.BEACON_ACTIVATE, a, 0.35f + 0.1f * Math.min(3, s), 2.0f - 0.25f * Math.min(3, s));
            if (s >= 1.5f) RelicVfx.bentAir(f, a.add(to.subtract(a).normalize().scale(1.2)), width() * 3, 0.5f, false);
            if (isLocalCaster()) {
                float kick = BeamLook.channelShake(power);
                if (kick > 0) ScreenFx.shake(kick * 1.6f, 8);
            }
        }

        void letGo() {
            if (letGo) return;
            letGo = true;
            f.sound(() -> SoundEvents.BEACON_DEACTIVATE, from, 0.25f + 0.05f * (float) Math.min(3, BeamLook.scale(power)), 1.9f);
        }

        void tick(Minecraft mc, long now) {
            power += (targetPower - power) * 0.3f;
            Vec3[] e = ends(now);
            Vec3 a = e[0], b = e[1];
            Vec3 delta = b.subtract(a);
            double len = delta.length();
            if (len < 0.05) return;
            Vec3 dir = delta.scale(1 / len);
            float s = (float) BeamLook.scale(power);

            // The element streaming down it.
            int motes = f.count(len * (0.2 + 0.1 * Math.min(3, s)));
            for (int i = 0; i < motes; i++) {
                ElementLook l = f.look(i);
                Vec3 p = a.add(delta.scale(RANDOM.nextDouble())).add(randomDir().scale(width() * 0.4));
                Vec3 motion = dir.scale(0.2 + 0.1 * Math.min(3, s)).add(jitter(0.02), l.bodyRise() + jitter(0.02), jitter(0.02));
                f.body(l, 0.5f + 0.2f * Math.min(2, s), 5).setMotion(motion).spawn(f.level, p.x, p.y, p.z);
            }
            // Where it touches: stuff spat back off it, more the harder it pushes.
            int spit = f.count(0.6 + 0.6 * Math.min(4, s));
            for (int i = 0; i < spit; i++) {
                Vec3 back = dir.scale(-1).add(randomDir().scale(0.9)).normalize();
                f.debris(f.anyLook(), 0.6f, 10).setMotion(back.scale(0.1 + RANDOM.nextDouble() * 0.12)).spawn(f.level, b.x, b.y, b.z);
            }
            if (sodium && (now & 3) == 0) {
                // Moths of light drifting in its glare, and the ballast's buzz.
                Vec3 p = a.add(delta.scale(RANDOM.nextDouble())).add(randomDir().scale(0.4));
                f.level.addParticle(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1f, 0.62f, 0.2f), 0.7f),
                        p.x, p.y, p.z, 0, 0, 0);
                f.soundFollow(() -> SoundEvents.BEE_LOOP, a, 0.25f, 0.6f, 30);
            }
            if (searing) {
                int haze = ColorMath.mix(f.secondary(), 0xFFF2D8, 0.5f);
                if ((now & 1) == 0) {
                    Vec3 p = a.add(delta.scale(RANDOM.nextDouble()));
                    f.smoke(haze, 1.0f + width(), 0.1f, 12).setMotion(jitter(0.01), 0.03, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
                }
                f.debris(f.anyLook(), 0.5f, 16).setMotion(jitter(0.05), -0.05 - RANDOM.nextDouble() * 0.05, jitter(0.05))
                        .spawn(f.level, b.x, b.y, b.z);
                f.soundFollow(() -> SoundEvents.FIRE_AMBIENT, b, 0.6f, 1.6f, 8);
            }
            if (now % 4 == 0 && RANDOM.nextFloat() < 0.35f + 0.1f * s && !f.level.getBlockState(net.minecraft.core.BlockPos.containing(b.add(dir.scale(0.3)))).isAir()) {
                f.decal(f.look(), b, Math.min(1.4f, 0.4f + width()), 40);
            }
            // The hum of it, lower the heavier it is.
            f.soundFollow(() -> SoundEvents.BEACON_AMBIENT, a, 0.5f + 0.1f * Math.min(4, s), Math.max(0.9f, 2.0f - 0.3f * s), 20);

            // The heaviest beams shake the view of the one holding them, and of whoever stands close to where it lands.
            float shake = BeamLook.channelShake(power);
            if (shake > 0 && now % 3 == 0) {
                if (isLocalCaster()) ScreenFx.shake(shake, 6);
                else if (mc.player != null) {
                    double dist = mc.player.getEyePosition().distanceTo(b);
                    // Pain pass: bystanders feel only the very strongest beams.
                    if (dist < 10 && shake >= BYSTANDER_SHAKE) ScreenFx.shake(shake * 0.7f * (float) (1 - dist / 10), 6);
                }
            }
        }

        /** Below this channelShake only the caster feels a beam (most of the scale: it tops out at 0.35). */
        static final float BYSTANDER_SHAKE = 0.2f;

        boolean isLocalCaster() {
            var player = Minecraft.getInstance().player;
            return player != null && player.getId() == casterId && !detached;
        }
    }
}
