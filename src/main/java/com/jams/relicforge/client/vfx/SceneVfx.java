package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneSprite;
import com.jams.relicforge.core.visual.SceneTheme;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.SimpleParticleOptions;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.spin.SpinParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.SparkBehaviorComponent;
import team.lodestar.lodestone.systems.particle.world.type.LodestoneWorldParticleType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * Plan 04 (world effects): the SCENE PowerCue, what the world does (bosses, Vaults, Blight, secrets) drawn as a verb
 * (how it moves, core.visual.SceneVerb) in a look (what it is made of, core.visual.SceneLook). Every verb is built from
 * the look's record alone, at most three layers: the body, the accent, one light. Counts go through {@code f.count}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SceneVfx {
    private SceneVfx() {}

    /** A look's colours for one cue: its own, or a thing's own colour (a Hive's) in place of the body's. */
    private record Pal(SceneLook l, int from, int to, float amount) {}

    static void play(Fx f, Vec3 a, Vec3 b, float r, int theme, int rgb) {
        SceneLook l = SceneTheme.look(theme);
        Pal p = rgb == 0 ? new Pal(l, l.bodyFrom, l.bodyTo, SceneTheme.amount(SceneTheme.strength(theme)))
                : new Pal(l, rgb, ColorMath.mix(rgb, 0x000000, 0.35f), SceneTheme.amount(SceneTheme.strength(theme)));
        float rad = Math.max(0.3f, r);
        switch (SceneTheme.verb(theme)) {
            case BURST -> burst(f, p, a, rad);
            case PUFF -> puff(f, p, a, rad);
            case JET -> jet(f, p, a, b, rad);
            case DRIP -> drip(f, p, a, rad);
            case RISE -> rise(f, p, a, rad);
            case RING -> ring(f, p, a, rad);
            case TRAIL -> trail(f, p, a, b);
            case SPARKS -> sparks(f, p, a, rad);
            case SHATTER -> shatter(f, p, a, rad);
            case FLICKER -> flicker(f, p, a, rad);
            case SWIRL -> swirl(f, p, a, rad);
            case SEEP -> seep(f, p, a, rad);
        }
    }

    private static Fx localFx;

    /**
     * The same, drawn here and now on this client with no packet: for a block's animateTick (a kettle's steam, a vent's
     * breath), which runs on every client near it already. Call only on the client.
     */
    public static void local(net.minecraft.world.level.Level level, SceneVerb verb, SceneLook look, Vec3 a, Vec3 b, float r, int strength) {
        if (!(level instanceof net.minecraft.client.multiplayer.ClientLevel cl)) return;
        if (localFx == null || localFx.level != cl) localFx = new Fx(cl, 0, List.of(), "", 0);
        play(localFx, a, b, r, SceneTheme.encode(verb, look, strength), 0);
    }

    /** {@link #local} tinted: the body takes rgb (a door's light, a stain's colour). */
    public static void localTint(net.minecraft.world.level.Level level, int rgb, SceneVerb verb, SceneLook look, Vec3 a, Vec3 b, float r, int strength) {
        if (!(level instanceof net.minecraft.client.multiplayer.ClientLevel cl)) return;
        if (localFx == null || localFx.level != cl) localFx = new Fx(cl, 0, List.of(), "", 0);
        play(localFx, a, b, r, SceneTheme.encode(verb, look, strength), rgb);
    }

    /** The same, at a. */
    public static void local(net.minecraft.world.level.Level level, SceneVerb verb, SceneLook look, Vec3 a, float r, int strength) {
        local(level, verb, look, a, a, r, strength);
    }

    // --- the verbs ----------------------------------------------------------------------------------------------------

    /** Out from a point; a light at its heart when the look glows. */
    private static void burst(Fx f, Pal p, Vec3 a, float r) {
        for (int i = 0; i < n(f, p, 12); i++) {
            Vec3 d = randomDir().scale((0.05 + RANDOM.nextDouble() * 0.08) * Math.min(3, r));
            body(f, p, 1f, p.l.life * 2, 0.3f).setMotion(d).spawn(f.level, a.x, a.y, a.z);
        }
        for (int i = 0; i < n(f, p, 4); i++) {
            Vec3 d = randomDir().scale(0.03 + RANDOM.nextDouble() * 0.04);
            accent(f, p, 1f, p.l.life * 3).setMotion(d).spawn(f.level, a.x, a.y, a.z);
        }
        if (p.l.glows) WorldFx.flash(a, 0.5f + 0.25f * Math.min(4, r), ColorMath.mix(p.from, 0xFFFFFF, 0.3f), 3);
    }

    /** A soft cloud that hangs: the look's soft half (or its accent) as the cloud, a few of the body through it. */
    private static void puff(Fx f, Pal p, Vec3 a, float r) {
        boolean bodySoft = p.l.body.soft() && !p.l.accent.soft();
        int from = bodySoft ? p.from : p.l.accentFrom, to = bodySoft ? p.to : p.l.accentTo;
        for (int i = 0; i < n(f, p, 7); i++) {
            Vec3 at = a.add(jitter(r * 0.5), jitter(r * 0.3), jitter(r * 0.5));
            cloud(from, to, p.l.scale * 4f, 0.55f, 40 + RANDOM.nextInt(20))
                    .setMotion(jitter(0.006), 0.004 + RANDOM.nextDouble() * 0.006, jitter(0.006)).spawn(f.level, at.x, at.y, at.z);
        }
        if (bodySoft) return;
        for (int i = 0; i < n(f, p, 3); i++) {
            Vec3 at = a.add(jitter(r * 0.4), jitter(r * 0.3), jitter(r * 0.4));
            body(f, p, 0.8f, p.l.life * 3, 0.2f).setMotion(jitter(0.01), 0, jitter(0.01)).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** A straight stream from a toward b that fades at its tip; a bit of the accent inside it. */
    private static void jet(Fx f, Pal p, Vec3 a, Vec3 b, float r) {
        Vec3 dir = b.subtract(a);
        double len = dir.length() < 0.1 ? r * 2 : dir.length();
        dir = dir.length() < 0.1 ? new Vec3(0, 1, 0) : dir.normalize();
        double speed = 0.3;
        int life = (int) Math.max(4, Math.min(40, len / speed));
        int count = n(f, p, 14);
        for (int i = 0; i < count; i++) {
            Vec3 v = dir.scale(speed * (0.85 + RANDOM.nextDouble() * 0.3)).add(jitter(0.025), jitter(0.025), jitter(0.025));
            Vec3 at = a.add(dir.scale(RANDOM.nextDouble() * 0.3));
            body(f, p, 1f + RANDOM.nextFloat() * 0.6f, life, 0f).setMotion(v).spawn(f.level, at.x, at.y, at.z);
            if (i % 5 == 0) accent(f, p, 0.8f, life).setMotion(v.scale(0.8)).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Falls from a, spread over radius, with the weight of whatever it is. */
    private static void drip(Fx f, Pal p, Vec3 a, float r) {
        for (int i = 0; i < n(f, p, 5); i++) {
            Vec3 at = a.add(jitter(r), jitter(0.1), jitter(r));
            body(f, p, 1f, 30, Math.max(0.6f, p.l.gravity)).setMotion(0, -0.02, 0).spawn(f.level, at.x, at.y, at.z);
        }
        if (RANDOM.nextInt(3) == 0) {
            Vec3 at = a.add(jitter(r), 0, jitter(r));
            accent(f, p, 0.7f, p.l.life * 2).setMotion(0, -0.004, 0).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Drifts up off an area. */
    private static void rise(Fx f, Pal p, Vec3 a, float r) {
        for (int i = 0; i < n(f, p, 9); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, d = Math.sqrt(RANDOM.nextDouble()) * r;
            Vec3 at = a.add(Math.cos(ang) * d, jitter(0.2), Math.sin(ang) * d);
            body(f, p, 0.9f, p.l.life * 4, 0f).setMotion(jitter(0.008), 0.02 + RANDOM.nextDouble() * 0.03, jitter(0.008))
                    .spawn(f.level, at.x, at.y, at.z);
            if (i % 3 == 0) accent(f, p, 0.7f, p.l.life * 4).setMotion(0, 0.012, 0).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** A ring on the floor that spreads a little: an edge of light, the body round it, a little accent kicked up. */
    private static void ring(Fx f, Pal p, Vec3 a, float r) {
        Vec3 g = f.onGround(a).add(0, 0.05, 0);
        WorldFx.edge(g, r, p.from, 12);
        int count = n(f, p, (int) Math.max(10, r * 6));
        for (int i = 0; i < count; i++) {
            double ang = Math.PI * 2 * i / count;
            Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 at = g.add(out.scale(r));
            body(f, p, 0.9f, p.l.life * 2, 0f).setMotion(out.scale(0.03)).spawn(f.level, at.x, at.y, at.z);
            if (i % 4 == 0) accent(f, p, 0.8f, p.l.life * 3).setMotion(out.x * 0.01, 0.015, out.z * 0.01).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Points along a to b, hanging a moment. */
    private static void trail(Fx f, Pal p, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int steps = Math.max(3, Math.min(48, Math.round((float) d.length() * 3 * p.amount)));
        for (int i = 0; i <= steps; i++) {
            Vec3 at = a.add(d.scale(i / (double) steps)).add(jitter(0.05), jitter(0.05), jitter(0.05));
            body(f, p, 0.8f, p.l.life * 2 + RANDOM.nextInt(4), 0f).setMotion(jitter(0.004), jitter(0.004), jitter(0.004))
                    .spawn(f.level, at.x, at.y, at.z);
            if (i % 3 == 0) accent(f, p, 0.6f, p.l.life * 2).setMotion(0, -0.005, 0).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Fast, short sparks thrown up and out, falling as they go. */
    private static void sparks(Fx f, Pal p, Vec3 a, float r) {
        for (int i = 0; i < n(f, p, 10); i++) {
            Vec3 d = randomDir();
            Vec3 v = new Vec3(d.x * 0.22, Math.abs(d.y) * 0.18 + 0.06, d.z * 0.22).scale(Math.min(2, 0.6 + r * 0.4));
            streak(p.from, p.to, p.l.scale * 1.2f, 0.3f, 6 + RANDOM.nextInt(5)).setGravityStrength(0.8f).setMotion(v)
                    .spawn(f.level, a.x, a.y, a.z);
        }
        for (int i = 0; i < n(f, p, 2); i++)
            accent(f, p, 0.7f, p.l.life * 2).setMotion(jitter(0.02), -0.01, jitter(0.02)).spawn(f.level, a.x, a.y, a.z);
    }

    /** Debris with weight, a flash, and the accent thrown loose. */
    private static void shatter(Fx f, Pal p, Vec3 a, float r) {
        WorldFx.flash(a, 0.6f + 0.3f * Math.min(4, r), ColorMath.mix(p.from, 0xFFFFFF, 0.4f), 4);
        for (int i = 0; i < n(f, p, 14); i++) {
            Vec3 d = randomDir();
            Vec3 v = new Vec3(d.x * 0.18, 0.1 + RANDOM.nextDouble() * 0.16, d.z * 0.18).scale(Math.min(2, 0.7 + r * 0.3));
            body(f, p, 1.2f, 24 + RANDOM.nextInt(10), Math.max(1f, p.l.gravity)).setMotion(v).spawn(f.level, a.x, a.y, a.z);
        }
        for (int i = 0; i < n(f, p, 5); i++) {
            Vec3 at = a.add(jitter(r * 0.4), jitter(0.2), jitter(r * 0.4));
            accent(f, p, 1.2f, p.l.life * 4).setMotion(jitter(0.02), 0.01, jitter(0.02)).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** One or two frames of light, a second blink a few ticks on, and a little of the accent shaken loose under it. */
    private static void flicker(Fx f, Pal p, Vec3 a, float r) {
        float size = 0.4f + 0.3f * Math.min(4, r) * Math.min(2, p.amount);
        WorldFx.flash(a, size, p.from, 2);
        LATER.add(new Blink(a, size * 0.8f, p.to, 3 + RANDOM.nextInt(3)));
        for (int i = 0; i < n(f, p, 4); i++) {
            Vec3 at = a.add(jitter(r * 0.5), jitter(0.2), jitter(r * 0.5));
            body(f, p, 0.9f, 2 + RANDOM.nextInt(3), 0f).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(f, p, 2); i++) {
            Vec3 at = a.add(jitter(r * 0.5), -0.2, jitter(r * 0.5));
            accent(f, p, 0.7f, p.l.life * 4).setMotion(jitter(0.004), -0.012, jitter(0.004)).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Orbits a, closing in as it goes round; the accent drawn up the middle. */
    private static void swirl(Fx f, Pal p, Vec3 a, float r) {
        int count = n(f, p, 14);
        for (int i = 0; i < count; i++) {
            double ang = Math.PI * 2 * i / count + RANDOM.nextDouble() * 0.4;
            Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang)), tangent = new Vec3(-out.z, 0, out.x);
            Vec3 at = a.add(out.scale(r)).add(0, jitter(r * 0.6), 0);
            Vec3 v = tangent.scale(0.1 * Math.min(2, r)).subtract(out.scale(0.035 * Math.min(2, r)));
            body(f, p, 0.9f, p.l.life * 3, 0f).setMotion(v).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(f, p, 3); i++) {
            Vec3 at = a.add(jitter(0.2), jitter(r * 0.5), jitter(0.2));
            accent(f, p, 0.8f, p.l.life * 3).setMotion(0, 0.02, 0).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** Creeps out along the surface under a, slowly, never lifting off it. */
    private static void seep(Fx f, Pal p, Vec3 a, float r) {
        Vec3 g = f.onGround(a).add(0, 0.04, 0);
        for (int i = 0; i < n(f, p, 10); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 at = g.add(out.scale(RANDOM.nextDouble() * r * 0.3));
            int life = p.l.life * 5 + RANDOM.nextInt(10);
            body(f, p, 1f, life, 0f).setMotion(out.scale(r * 0.7 / life)).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(f, p, 2); i++) {
            Vec3 at = g.add(jitter(r * 0.4), 0, jitter(r * 0.4));
            accent(f, p, 0.7f, p.l.life * 4).setMotion(0, 0.006, 0).spawn(f.level, at.x, at.y, at.z);
        }
    }

    // --- builders -----------------------------------------------------------------------------------------------------

    private static int n(Fx f, Pal p, int base) {
        return f.count(base * p.amount);
    }

    private static WorldParticleBuilder body(Fx f, Pal p, float scaleMul, int life, float gravity) {
        return of(p.l.body, p.from, p.to, p.l.scale * scaleMul, life, p.l.glows).setGravityStrength(gravity);
    }

    private static WorldParticleBuilder accent(Fx f, Pal p, float scaleMul, int life) {
        return of(p.l.accent, p.l.accentFrom, p.l.accentTo, p.l.scale * 0.75f * scaleMul, life, false)
                .setGravityStrength(p.l.gravity * 0.5f);
    }

    private static WorldParticleBuilder of(SceneSprite s, int from, int to, float scale, int life, boolean glows) {
        return switch (s) {
            case MOTE -> WorldParticleBuilder.create(LodestoneParticleRegistry.WISP_PARTICLE)
                    .setColorData(Fx.color(from, to))
                    .setScaleData(GenericParticleData.create(scale * 0.6f, scale, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                    .setTransparencyData(GenericParticleData.create(0f, 0.8f, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                    .setLifetime(life).enableNoClip();
            case STREAK -> streak(from, to, scale, 0.3f, life);
            case PUFF -> cloud(from, to, scale, 0.6f, life);
            default -> {
                WorldParticleBuilder b = PowerCueVfx.sprite(sprite(s), from, to, scale, life);
                if (glows) b.setTransparencyData(GenericParticleData.create(1f, 0.9f, 0f).setEasing(Easing.LINEAR, Easing.EXPO_IN).build());
                yield b;
            }
        };
    }

    /** Soft dust or vapour, never additive, so it reads as substance; it swells as it fades. */
    private static WorldParticleBuilder cloud(int from, int to, float scale, float alpha, int life) {
        return WorldParticleBuilder.create(ModParticles.PUFF)
                .setColorData(Fx.color(from, to))
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setScaleData(GenericParticleData.create(scale * 0.6f, scale * 1.6f).setEasing(Easing.SINE_OUT).build())
                .setTransparencyData(GenericParticleData.create(alpha, 0f).setEasing(Easing.QUAD_OUT).build())
                .setSpinData(SpinParticleData.create(0.04f).randomSpinOffset(RANDOM).build())
                .setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                .setLifetime(life)
                .enableNoClip();
    }

    private static WorldParticleBuilder streak(int from, int to, float scale, float length, int life) {
        return WorldParticleBuilder.create(LodestoneParticleRegistry.SPARK_PARTICLE,
                        new SparkBehaviorComponent(GenericParticleData.create(length, 0f).setEasing(Easing.QUAD_OUT).build()))
                .setColorData(Fx.color(from, to))
                .setScaleData(GenericParticleData.create(scale, 0f).build())
                .setTransparencyData(GenericParticleData.create(0.9f, 0f).setEasing(Easing.QUAD_IN).build())
                .setLifetime(life)
                .enableNoClip();
    }

    private static final Map<SceneSprite, RegistryObject<LodestoneWorldParticleType>> SPRITES = new EnumMap<>(SceneSprite.class);

    private static RegistryObject<LodestoneWorldParticleType> sprite(SceneSprite s) {
        return SPRITES.computeIfAbsent(s, k -> {
            for (RegistryObject<LodestoneWorldParticleType> t : ModParticles.ALL)
                if (t.getId().getPath().equals(k.particle)) return t;
            return ModParticles.PUFF;
        });
    }

    // --- a flicker's second blink -------------------------------------------------------------------------------------

    private static final class Blink {
        final Vec3 at;
        final float size;
        final int colour;
        int wait;

        Blink(Vec3 at, float size, int colour, int wait) {
            this.at = at;
            this.size = size;
            this.colour = colour;
            this.wait = wait;
        }
    }

    private static final List<Blink> LATER = new ArrayList<>();

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LATER.isEmpty()) return;
        if (net.minecraft.client.Minecraft.getInstance().level == null || LATER.size() > 64) {
            LATER.clear();
            return;
        }
        LATER.removeIf(b -> {
            if (--b.wait > 0) return false;
            WorldFx.flash(b.at, b.size, b.colour, 1 + RANDOM.nextInt(2));
            return true;
        });
    }
}
