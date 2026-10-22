package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.swarm.SwarmLook;
import com.jams.relicforge.core.swarm.SwarmSpecies;
import com.jams.relicforge.core.visual.ColorMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * The Swarm cornerstone on the client: every cloud as real little creatures, simulated here so they move like a swarm
 * (each mote springs toward its own wandering place in the cloud) and drawn as tiny models: wasps with striped bodies and
 * blurred wings, crows flapping, pale moths fluttering, and sparks, embers and motes as hot specks with trails. The server
 * sends each cloud's state ({@code SWARM}); home and shaped clouds hang on their owner and are placed from the owner's own
 * position every frame, so they never lag behind you. Shapes: a shell for the shield, a lance ahead of your hand, two
 * wings beating behind your shoulders, and scattered, a whirling cloud where you are.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SwarmFx {
    private SwarmFx() {}

    private static final Map<String, Cloud> CLOUDS = new HashMap<>();

    private static final class Mote {
        Vec3 pos, prev, vel = Vec3.ZERO;
        final double phase, ox, oy, oz, size;

        Mote(Vec3 at) {
            pos = prev = at;
            phase = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 d = Fx.randomDir();
            double r = Math.cbrt(RANDOM.nextDouble());
            ox = d.x * r;
            oy = d.y * r * 0.6;
            oz = d.z * r;
            size = 0.85 + RANDOM.nextDouble() * 0.3;
        }
    }

    private static final class Cloud {
        final Fx f;
        final SwarmSpecies species;
        int anchor = -1, target = -1, mode, motes;
        Vec3 centre;
        float radius;
        long lastSeen, nextSound;
        final List<Mote> list = new ArrayList<>();

        Cloud(Fx f, Vec3 centre) {
            this.f = f;
            this.species = SwarmSpecies.forElement(f.elements.isEmpty() ? "" : f.elements.get(0));
            this.centre = centre;
        }
    }

    // --- packets -------------------------------------------------------------------------------------

    static void state(Fx f, Vec3 centre, Vec3 b, float radius, int target) {
        int anchor = (int) Math.round(b.x), code = (int) Math.round(b.y), motes = (int) Math.round(b.z);
        int squad = SwarmLook.squad(code), mode = SwarmLook.mode(code);
        String key = f.seed + "|" + squad + (mode == SwarmLook.NEST ? "|" + anchor : "");
        Cloud c = CLOUDS.get(key);
        if (c == null) {
            c = new Cloud(f, centre);
            CLOUDS.put(key, c);
        }
        c.anchor = anchor;
        c.target = target;
        c.mode = mode;
        c.motes = motes;
        c.radius = radius;
        c.centre = centre;
        c.lastSeen = f.level.getGameTime();
        int want = mode == SwarmLook.NEST ? Math.min(10, 2 + motes) : mode == SwarmLook.BROOD ? Math.min(30, motes * 2)
                : SwarmLook.drawn(motes);
        want = Math.max(mode == SwarmLook.SCATTER ? 12 : 0, (int) Math.round(want * Math.min(1.5, ClientConfig.vfxDensity())));
        if (c.species == SwarmSpecies.CROWS) want = Math.max(1, want / 2);
        while (c.list.size() < want) c.list.add(new Mote(c.list.isEmpty() ? centre : c.list.get(RANDOM.nextInt(c.list.size())).pos));
        while (c.list.size() > want) c.list.remove(c.list.size() - 1);
    }

    static void moment(Fx f, Vec3 a, Vec3 b, float radius, int what) {
        ClientLevel level = f.level;
        SwarmSpecies sp = SwarmSpecies.forElement(f.elements.isEmpty() ? "" : f.elements.get(0));
        switch (what) {
            case SwarmLook.FX_STING -> {
                for (int i = 0; i < 3; i++) {
                    Vec3 at = a.add(jitter(radius * 0.4), jitter(0.4), jitter(radius * 0.4));
                    level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, jitter(0.1), 0.05, jitter(0.1));
                }
                f.body(f.look(), 0.35f, 6).spawn(level, a.x, a.y, a.z);
                if (RANDOM.nextInt(3) == 0) sound(level, a, sp == SwarmSpecies.CROWS ? SoundEvents.PHANTOM_BITE : SoundEvents.BEE_STING, 0.25f, 1.4f);
            }
            case SwarmLook.FX_GRAZE -> {
                for (int i = 0; i < 6; i++) {
                    level.addParticle(ParticleTypes.HAPPY_VILLAGER, a.x + jitter(0.4), a.y + jitter(0.4), a.z + jitter(0.4), 0, 0.02, 0);
                }
                sound(level, a, SoundEvents.BEE_POLLINATE, 0.5f, 1.2f);
            }
            case SwarmLook.FX_HATCH, SwarmLook.FX_SCATTER -> {
                int n = what == SwarmLook.FX_SCATTER ? 40 : 18;
                for (int i = 0; i < n; i++) {
                    Vec3 d = Fx.randomDir().scale(0.15 + RANDOM.nextDouble() * 0.25);
                    f.body(f.look(), 0.4f, 14).setMotion(d.x, d.y, d.z).spawn(level, a.x, a.y, a.z);
                }
                if (what == SwarmLook.FX_SCATTER) {
                    // Burst out of the shape you held: the motes the server will draw next take over from these.
                    Cloud c = owned(f.seed);
                    if (c != null) for (Mote m : c.list) m.vel = m.vel.add(Fx.randomDir().scale(0.3));
                }
                sound(level, a, what == SwarmLook.FX_HATCH ? SoundEvents.BEEHIVE_EXIT : SoundEvents.ENDER_DRAGON_FLAP, 0.8f, 1.6f);
            }
            case SwarmLook.FX_GATHER -> {
                for (int i = 0; i < 24; i++) {
                    Vec3 from = a.add(Fx.randomDir().scale(1.5 + RANDOM.nextDouble()));
                    Vec3 v = a.subtract(from).scale(0.12);
                    f.body(f.look(), 0.35f, 10).setMotion(v.x, v.y, v.z).spawn(level, from.x, from.y, from.z);
                }
                sound(level, a, SoundEvents.BEEHIVE_ENTER, 0.7f, 1.1f);
            }
            case SwarmLook.FX_BASH -> {
                for (int i = 0; i < 32; i++) {
                    double ang = i / 32.0 * Math.PI * 2;
                    Vec3 v = new Vec3(Math.cos(ang), 0.05, Math.sin(ang)).scale(0.35);
                    f.body(f.look(), 0.5f, 12).setMotion(v.x, v.y, v.z).spawn(level, a.x, a.y - 0.4, a.z);
                }
                Cloud c = owned(f.seed);
                if (c != null) for (Mote m : c.list) m.vel = m.vel.add(m.pos.subtract(a).normalize().scale(0.6));
            }
            case SwarmLook.FX_FLAP -> {
                for (int i = 0; i < 10; i++) {
                    level.addParticle(ParticleTypes.CLOUD, a.x + jitter(0.6), a.y - 0.6, a.z + jitter(0.6), jitter(0.05), -0.15, jitter(0.05));
                }
            }
            case SwarmLook.FX_LANCE -> {
                Vec3 d = b.subtract(a);
                double len = d.length();
                for (double t = 0; t < len; t += 0.35) {
                    Vec3 at = a.add(d.scale(t / len));
                    f.body(f.look(), 0.45f, 8 + (int) (t / 3)).spawn(level, at.x + jitter(0.1), at.y + jitter(0.1), at.z + jitter(0.1));
                }
                // The lance's motes streak along it: start them at the hand, the cloud's own pull carries them on.
                Cloud c = owned(f.seed);
                if (c != null) for (Mote m : c.list) m.vel = d.normalize().scale(1.2 + RANDOM.nextDouble() * 0.6);
            }
            case SwarmLook.FX_BLOCK -> {
                for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.ELECTRIC_SPARK, a.x, a.y, a.z, jitter(0.2), jitter(0.2), jitter(0.2));
                sound(level, a, SoundEvents.SHIELD_BLOCK, 0.5f, 1.5f);
            }
            case SwarmLook.FX_QUEEN -> {
                for (int i = 0; i < 30; i++) {
                    double ang = i / 30.0 * Math.PI * 2;
                    level.addParticle(ParticleTypes.WAX_ON, a.x + Math.cos(ang) * 0.9, a.y + 0.3, a.z + Math.sin(ang) * 0.9, 0, 0.04, 0);
                }
                sound(level, a, SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, 1.2f);
            }
            default -> {}
        }
    }

    /** One of the colony's own clouds of this relic (a shape or a squad), for moments that move its motes. */
    private static Cloud owned(long seed) {
        for (Map.Entry<String, Cloud> e : CLOUDS.entrySet()) {
            if (e.getValue().f.seed == seed && e.getKey().endsWith("|0")) return e.getValue();
        }
        return null;
    }

    private static void sound(ClientLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch * (0.9f + RANDOM.nextFloat() * 0.2f), false);
    }

    // --- tick: where each mote is going -------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            CLOUDS.clear();
            return;
        }
        if (Minecraft.getInstance().isPaused()) return;
        long now = level.getGameTime();
        Iterator<Cloud> it = CLOUDS.values().iterator();
        while (it.hasNext()) {
            Cloud c = it.next();
            if (now - c.lastSeen > SwarmLook.EXPIRE || c.list.isEmpty() && now - c.lastSeen > 5) {
                it.remove();
                continue;
            }
            Entity anchor = c.anchor >= 0 ? level.getEntity(c.anchor) : null;
            Entity target = c.target >= 0 ? level.getEntity(c.target) : null;
            for (int i = 0; i < c.list.size(); i++) step(c, c.list.get(i), i, anchor, target, now);
            if (now >= c.nextSound && !c.list.isEmpty()) {
                c.nextSound = now + 30 + RANDOM.nextInt(30);
                ambient(level, c);
            }
            if (c.species == SwarmSpecies.EMBERS && RANDOM.nextInt(4) == 0 && !c.list.isEmpty()) {
                Mote m = c.list.get(RANDOM.nextInt(c.list.size()));
                level.addParticle(ParticleTypes.SMOKE, m.pos.x, m.pos.y, m.pos.z, 0, 0.02, 0);
            }
        }
    }

    private static void ambient(ClientLevel level, Cloud c) {
        Vec3 at = c.list.get(0).pos;
        float v = Math.min(0.5f, 0.12f + c.list.size() * 0.008f);
        switch (c.species) {
            case WASPS -> sound(level, at, SoundEvents.BEE_LOOP, v, 1.3f);
            case CROWS -> sound(level, at, SoundEvents.PHANTOM_FLAP, v, 1.5f);
            case SPARKS -> sound(level, at, SoundEvents.REDSTONE_TORCH_BURNOUT, v * 0.4f, 1.8f);
            case EMBERS -> sound(level, at, SoundEvents.FIRE_AMBIENT, v, 1.4f);
            case MOTHS -> sound(level, at, SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, v * 0.5f, 1.6f);
            default -> sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, v * 0.6f, 1.5f);
        }
    }

    /** Where mote {@code i} of {@code c} wants to be this tick. */
    private static Vec3 slot(Cloud c, Mote m, int i, Entity anchor, Entity target, long now) {
        double t = now * 0.05 + m.phase;
        int n = c.list.size();
        boolean local = anchor != null && anchor == Minecraft.getInstance().player
                && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        if (anchor != null) {
            AABB box = anchor.getBoundingBox();
            Vec3 mid = box.getCenter();
            double h = anchor.getBbHeight();
            switch (c.mode) {
                case SwarmLook.HOME -> {
                    // A loose ring round the shoulders, each mote bobbing on its own; above the head in first person.
                    double a = now * 0.09 + i * Math.PI * 2 / Math.max(1, n) + Math.sin(t) * 0.3;
                    double r = (local ? 1.5 : 0.95) + m.ox * 0.35;
                    return new Vec3(mid.x + Math.cos(a) * r, box.minY + h * (local ? 1.25 : 0.8) + m.oy * 0.6, mid.z + Math.sin(a) * r);
                }
                case SwarmLook.SHIELD -> {
                    // A whirling shell: each mote on its own great circle.
                    double a = now * 0.16 * (i % 2 == 0 ? 1 : -1) + m.phase;
                    Vec3 axis = new Vec3(m.ox, m.oy + 0.01, m.oz).normalize();
                    Vec3 u = axis.cross(new Vec3(0, 1, 0.001)).normalize(), v = axis.cross(u);
                    double r = Math.max(anchor.getBbWidth(), h * 0.5) + 0.55;
                    return mid.add(u.scale(Math.cos(a) * r)).add(v.scale(Math.sin(a) * r * 1.15));
                }
                case SwarmLook.SPEAR -> {
                    // A lance held ahead of the hand: tight, point first, shimmering along its length.
                    Vec3 look = anchor.getLookAngle();
                    Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize();
                    Vec3 hand = anchor.getEyePosition().add(side.scale(local ? 0.35 : 0.4)).add(0, -0.35, 0);
                    double along = 0.4 + (i / (double) Math.max(1, n - 1)) * 2.6;
                    double thick = 0.09 * (1 - along / 3.2) + 0.02;
                    return hand.add(look.scale(along)).add(m.ox * thick, m.oy * thick + Math.sin(t * 3) * 0.02, m.oz * thick);
                }
                case SwarmLook.WINGS -> {
                    // Two wings behind the shoulders, beating: motes spread over each wing's span.
                    float yaw = anchor instanceof net.minecraft.world.entity.LivingEntity le ? le.yBodyRot : anchor.getYRot();
                    double rad = Math.toRadians(yaw);
                    Vec3 back = new Vec3(Math.sin(rad), 0, -Math.cos(rad)), right = new Vec3(-Math.cos(rad), 0, -Math.sin(rad));
                    int side = i % 2 == 0 ? 1 : -1;
                    double span = (i / 2) / (double) Math.max(1, n / 2), beat = Math.sin(now * 0.45) * 0.5;
                    double out = 0.25 + span * 1.6, up = span * (0.5 + beat) - span * span * 0.4;
                    Vec3 root = new Vec3(mid.x, box.minY + h * 0.78, mid.z).add(back.scale(0.3));
                    return root.add(right.scale(side * out)).add(0, up + m.oy * 0.12, 0).add(back.scale(0.15 + m.ox * 0.1));
                }
                case SwarmLook.SCATTER -> {
                    double a = t * 1.5 + i;
                    double r = 0.6 + Math.abs(m.ox) * 1.0;
                    return new Vec3(mid.x + Math.cos(a) * r, box.minY + h * (0.5 + m.oy * 0.6), mid.z + Math.sin(a) * r);
                }
                case SwarmLook.NEST -> {
                    // Crawling over the host.
                    double a = t * 0.6 + i * 2.4;
                    double w = anchor.getBbWidth() * 0.55;
                    return new Vec3(mid.x + Math.cos(a) * w, box.minY + h * (0.3 + 0.6 * ((m.oy + 0.6) / 1.2)), mid.z + Math.sin(a) * w);
                }
                default -> {}
            }
        }
        // Out in the world: round the cloud's centre, and some of it all over what it's stinging.
        double r = c.radius * (c.mode == SwarmLook.RETURN ? 0.5 : 0.8);
        Vec3 wobble = new Vec3(Math.sin(t * 1.7) * 0.35, Math.cos(t * 1.3) * 0.25, Math.sin(t * 1.1 + 1) * 0.35);
        if (target != null && i % 3 != 0) {
            AABB box = target.getBoundingBox();
            double a = t * 2 + i;
            return new Vec3(box.getCenter().x + Math.cos(a) * box.getXsize() * 0.7, box.minY + box.getYsize() * (0.5 + m.oy * 0.8),
                    box.getCenter().z + Math.sin(a) * box.getZsize() * 0.7);
        }
        return c.centre.add(m.ox * r, m.oy * r, m.oz * r).add(wobble);
    }

    private static void step(Cloud c, Mote m, int i, Entity anchor, Entity target, long now) {
        m.prev = m.pos;
        Vec3 want = slot(c, m, i, anchor, target, now);
        boolean shaped = c.mode >= SwarmLook.SHIELD && c.mode <= SwarmLook.WINGS;
        double k = shaped ? 0.35 : c.mode == SwarmLook.HOME ? 0.2 : 0.12, damp = shaped ? 0.55 : 0.78;
        Vec3 pull = want.subtract(m.pos).scale(k);
        Vec3 jit = new Vec3(jitter(0.04), jitter(0.03), jitter(0.04)).scale(shaped ? 0.3 : 1);
        m.vel = m.vel.scale(damp).add(pull).add(jit);
        double max = 1.6;
        if (m.vel.lengthSqr() > max * max) m.vel = m.vel.normalize().scale(max);
        m.pos = m.pos.add(m.vel);
        // Far behind (a teleport, a fresh cloud): jump there.
        if (m.pos.distanceToSqr(want) > 30 * 30) m.pos = m.prev = want;
    }

    // --- drawing -----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || CLOUDS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        float time = level.getGameTime() + pt;

        // Bodies and wings: lit by the world, like any creature.
        VertexConsumer solid = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (Cloud c : CLOUDS.values()) {
            if (!c.species.equals(SwarmSpecies.WASPS) && !c.species.equals(SwarmSpecies.CROWS) && !c.species.equals(SwarmSpecies.MOTHS)) continue;
            for (Mote m : c.list) {
                Vec3 p = lerp(m, pt);
                if (p.distanceToSqr(cam) < 0.36 || p.distanceToSqr(cam) > 96 * 96) continue;
                int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
                creature(solid, pose, c, m, p.subtract(cam), time, light);
            }
        }
        buffers.endBatch(RelicRenderTypes.GLASSY);

        // Glow: sparks, embers and motes are made of it; moths and the swarm's queen light carry a halo.
        RenderType glowType = RelicRenderTypes.additive(RelicRenderTypes.GLOW);
        VertexConsumer glow = buffers.getBuffer(glowType);
        Matrix4f mat = pose.pose();
        Vector3f left = camera.getLeftVector(), up = camera.getUpVector();
        for (Cloud c : CLOUDS.values()) {
            boolean lit = c.species == SwarmSpecies.SPARKS || c.species == SwarmSpecies.EMBERS || c.species == SwarmSpecies.MOTES;
            if (!lit && c.species != SwarmSpecies.MOTHS) continue;
            int rgb = colour(c.f, c.species);
            for (Mote m : c.list) {
                Vec3 p = lerp(m, pt);
                if (p.distanceToSqr(cam) < 0.36 || p.distanceToSqr(cam) > 96 * 96) continue;
                Vec3 rel = p.subtract(cam);
                float flicker = (float) (0.75 + 0.25 * Math.sin(time * 0.9 + m.phase * 7));
                if (lit) {
                    float s = (float) (0.05 * m.size) * (c.species == SwarmSpecies.MOTES ? 1.3f : 1f);
                    billboard(glow, mat, rel, left, up, s, ColorMath.mix(rgb, 0xFFFFFF, 0.6f), 0.95f * flicker);
                    billboard(glow, mat, rel, left, up, s * 3.2f, rgb, 0.35f * flicker);
                    // A trail behind it, the way it came.
                    Vec3 tail = rel.subtract(m.vel.scale(c.species == SwarmSpecies.SPARKS ? 2.5 : 1.5));
                    streak(glow, mat, rel, tail, cam, s * 0.8f, rgb, 0.55f * flicker);
                } else {
                    billboard(glow, mat, rel, left, up, (float) (0.12 * m.size), rgb, 0.18f * flicker);
                }
            }
        }
        buffers.endBatch(glowType);
    }

    private static Vec3 lerp(Mote m, float pt) {
        return new Vec3(Mth.lerp(pt, m.prev.x, m.pos.x), Mth.lerp(pt, m.prev.y, m.pos.y), Mth.lerp(pt, m.prev.z, m.pos.z));
    }

    /** The swarm's colour: its species' own for creatures, the relic's for the glowing ones. */
    private static int colour(Fx f, SwarmSpecies sp) {
        return switch (sp) {
            case SPARKS, MOTES, MOTHS -> f.highlight();
            case EMBERS -> ColorMath.mix(sp.body, f.primary(), 0.3f);
            default -> sp.accent;
        };
    }

    /**
     * One creature at {@code p} (camera relative), facing the way it flies: a little body of three segments and two
     * wings beating on the body's sides. Wasps: yellow and black, clear blurred wings, beating fast. Crows: black, broad
     * slow wings. Moths: a small pale body and wide soft wings in the relic's colour.
     */
    private static void creature(VertexConsumer vc, PoseStack.Pose pose, Cloud c, Mote m, Vec3 p, float time, int light) {
        Vec3 fwd = m.vel.lengthSqr() < 1e-4 ? new Vec3(Math.cos(m.phase), 0, Math.sin(m.phase)) : m.vel.normalize();
        Vec3 side = fwd.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(fwd).normalize();
        double s = m.size * switch (c.species) {
            case CROWS -> 2.2;
            case MOTHS -> 1.1;
            default -> 0.85;
        } * (c.mode == SwarmLook.BROOD || c.mode == SwarmLook.NEST ? 0.75 : 1);
        int body, tip;
        switch (c.species) {
            case CROWS -> {
                body = 0x17141C;
                tip = ColorMath.mix(0x17141C, c.f.highlight(), 0.25f);
            }
            case MOTHS -> {
                body = 0xD9D0BC;
                tip = ColorMath.mix(0xEDE6D2, c.f.highlight(), 0.4f);
            }
            default -> {
                body = 0xF2C230;
                tip = 0x1E1812;
            }
        }
        double len = 0.07 * s, w = 0.022 * s;
        // Head, thorax, abdomen: dark head, body colour, banded tail.
        box(vc, pose, p.add(fwd.scale(len * 0.9)), fwd, side, up, len * 0.25, w * 0.9, tip, light);
        box(vc, pose, p.add(fwd.scale(len * 0.35)), fwd, side, up, len * 0.3, w * 1.1, c.species == SwarmSpecies.CROWS ? body : tip, light);
        box(vc, pose, p.subtract(fwd.scale(len * 0.35)), fwd, side, up, len * 0.45, w * 1.3, body, light);
        if (c.species == SwarmSpecies.WASPS) box(vc, pose, p.subtract(fwd.scale(len * 0.5)), fwd, side, up, len * 0.12, w * 1.35, tip, light);
        // Wings beating on either side.
        double rate = switch (c.species) {
            case CROWS -> 0.35;
            case MOTHS -> 0.8;
            default -> 3.1;
        };
        double beat = Math.sin(time * rate + m.phase * 5) * (c.species == SwarmSpecies.WASPS ? 0.9 : 0.7);
        double span = switch (c.species) {
            case CROWS -> 0.11;
            case MOTHS -> 0.075;
            default -> 0.05;
        } * s / 0.85 * 0.85;
        int wing = switch (c.species) {
            case CROWS -> 0x221E28;
            case MOTHS -> tip;
            default -> 0xE8F0F4;
        };
        float alpha = c.species == SwarmSpecies.WASPS ? 0.45f : 0.95f;
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            Vec3 out = side.scale(sgn * Math.cos(beat)).add(up.scale(Math.sin(beat)));
            Vec3 root = p.add(fwd.scale(len * 0.35));
            Vec3 a = root.add(fwd.scale(len * 0.3)), b = root.subtract(fwd.scale(len * 0.5));
            Vec3 tipA = a.add(out.scale(span)).add(fwd.scale(-span * 0.15)), tipB = b.add(out.scale(span * 0.85));
            Vec3 n = out.cross(fwd).normalize();
            quad(vc, pose, a, tipA, tipB, b, wing, alpha, light, n);
        }
    }

    /** A small box centred at {@code c}, {@code half} long along {@code fwd} and {@code w} round. */
    private static void box(VertexConsumer vc, PoseStack.Pose pose, Vec3 c, Vec3 fwd, Vec3 side, Vec3 up, double half, double w, int rgb, int light) {
        Vec3 f = fwd.scale(half), s = side.scale(w), u = up.scale(w);
        Vec3[] corners = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = c.add((i & 1) == 0 ? f.reverse() : f).add((i & 2) == 0 ? s.reverse() : s).add((i & 4) == 0 ? u.reverse() : u);
        }
        int[][] faces = {{0, 2, 6, 4}, {1, 5, 7, 3}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 6, 7, 5}};
        Vec3[] normals = {fwd.reverse(), fwd, up.reverse(), up, side.reverse(), side};
        for (int k = 0; k < 6; k++) {
            int[] q = faces[k];
            // Lit faces a little brighter than shaded ones, for shape.
            int shade = ColorMath.mix(rgb, k == 3 ? 0xFFFFFF : 0x000000, k == 3 ? 0.15f : k == 2 ? 0.35f : 0.1f);
            quad(vc, pose, corners[q[0]], corners[q[1]], corners[q[2]], corners[q[3]], shade, 1f, light, normals[k]);
        }
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha, int light, Vec3 n) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, bl = (rgb & 0xFF) / 255f;
        Crystals.vertex(vc, pose, a.x, a.y, a.z, r, g, bl, alpha, light, n);
        Crystals.vertex(vc, pose, b.x, b.y, b.z, r, g, bl, alpha, light, n);
        Crystals.vertex(vc, pose, c.x, c.y, c.z, r, g, bl, alpha, light, n);
        Crystals.vertex(vc, pose, d.x, d.y, d.z, r, g, bl, alpha, light, n);
    }

    private static void billboard(VertexConsumer vc, Matrix4f m, Vec3 p, Vector3f left, Vector3f up, float s, int rgb, float alpha) {
        float lx = left.x() * s, ly = left.y() * s, lz = left.z() * s, ux = up.x() * s, uy = up.y() * s, uz = up.z() * s;
        glowVertex(vc, m, p.x + lx - ux, p.y + ly - uy, p.z + lz - uz, 0, 0, rgb, alpha);
        glowVertex(vc, m, p.x - lx - ux, p.y - ly - uy, p.z - lz - uz, 0, 1, rgb, alpha);
        glowVertex(vc, m, p.x - lx + ux, p.y - ly + uy, p.z - lz + uz, 1, 1, rgb, alpha);
        glowVertex(vc, m, p.x + lx + ux, p.y + ly + uy, p.z + lz + uz, 1, 0, rgb, alpha);
    }

    /** A glowing ribbon from {@code a} to {@code b} (camera relative), turned to face the camera. */
    private static void streak(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 cam, float w, int rgb, float alpha) {
        Vec3 d = b.subtract(a);
        if (d.lengthSqr() < 1e-6) return;
        Vec3 side = d.cross(a).normalize().scale(w);
        if (!Double.isFinite(side.x)) return;
        glowVertex(vc, m, a.x + side.x, a.y + side.y, a.z + side.z, 0, 0.5f, rgb, alpha);
        glowVertex(vc, m, a.x - side.x, a.y - side.y, a.z - side.z, 0, 0.5f, rgb, alpha);
        glowVertex(vc, m, b.x - side.x, b.y - side.y, b.z - side.z, 0.5f, 0.5f, rgb, 0);
        glowVertex(vc, m, b.x + side.x, b.y + side.y, b.z + side.z, 0.5f, 0.5f, rgb, 0);
    }

    private static void glowVertex(VertexConsumer vc, Matrix4f m, double x, double y, double z, float u, float v, int rgb, float alpha) {
        int a = Mth.clamp((int) (alpha * 255), 0, 255);
        vc.vertex(m, (float) x, (float) y, (float) z).color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, a).uv(u, v)
                .uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) CLOUDS.clear();
    }
}
