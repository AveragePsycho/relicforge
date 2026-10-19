package com.jams.relicforge.client.vfx;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.VisualProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.RegistryObject;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.SimpleParticleOptions;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.color.ColorParticleData;
import team.lodestar.lodestone.systems.particle.data.spin.SpinParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.DirectionalBehaviorComponent;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.SparkBehaviorComponent;
import team.lodestar.lodestone.systems.particle.world.type.LodestoneWorldParticleType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Everything one visual event needs: the relic's procedural profile (colours, motion, size,
 * density) and the look of each of its elements (sprites, sounds). Recipes in {@link RelicVfx}
 * ask it for builders by role: body, debris, accent, decal, streak. A relic with two elements
 * alternates between both looks, so a Frostfang Spire throws frost and rubble together.
 */
final class Fx {
    static final RandomSource RANDOM = RandomSource.create();

    final ClientLevel level;
    final VisualProfile v;
    final List<ElementLook> looks;
    final int rarity;
    final String delivery;
    final long seed;
    /** The relic's element ids, lead first (rf99: kinesis picks its material from them). */
    final List<String> elements;

    Fx(ClientLevel level, long seed, List<String> elements, String delivery, int rarity) {
        this.level = level;
        this.elements = List.copyOf(elements);
        this.v = VisualProfile.of(seed, elements, delivery, rarity);
        List<ElementLook> l = new ArrayList<>();
        for (String e : elements) l.add(ElementLook.of(e));
        if (l.isEmpty()) l.add(ElementLook.NEUTRAL);
        this.looks = l;
        this.rarity = rarity;
        this.delivery = delivery;
        this.seed = seed;
    }

    ElementLook look() {
        return looks.get(0);
    }

    ElementLook look(int i) {
        return looks.get(Math.floorMod(i, looks.size()));
    }

    ElementLook anyLook() {
        return looks.get(RANDOM.nextInt(looks.size()));
    }

    boolean is(String element) {
        for (ElementLook l : looks) if (l.id().equals(element)) return true;
        return false;
    }

    int primary() { return v.primary(); }
    int secondary() { return v.secondary(); }
    int highlight() { return v.highlight(); }

    /** 0 for Common up to 1 for Mythic: how much extra spectacle a recipe adds. */
    float grandeur() {
        return rarity / 4f;
    }

    // --- density ----------------------------------------------------------------------------

    float density() {
        return (float) (v.density() * ClientConfig.vfxDensity() * vanillaParticleScale());
    }

    int count(double base) {
        return Math.max(1, (int) Math.round(base * density()));
    }

    private static double vanillaParticleScale() {
        return switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> 1.0;
            case DECREASED -> 0.5;
            case MINIMAL -> 0.25;
        };
    }

    // --- builders by role -------------------------------------------------------------------

    private WorldParticleBuilder base(RegistryObject<LodestoneWorldParticleType> type, boolean glows, int from, int to) {
        WorldParticleBuilder b = WorldParticleBuilder.create(type)
                .setColorData(color(from, to))
                .enableNoClip();
        if (!glows && drawsSolid(type)) b.setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT);
        return b;
    }

    /**
     * Only our own sprites carry real transparency. Lodestone's are white on solid black, made for
     * additive blending; drawn solid they show as black squares, so they always stay additive.
     */
    static boolean drawsSolid(RegistryObject<LodestoneWorldParticleType> type) {
        return type.getId().getNamespace().equals(com.jams.relicforge.RelicForge.MODID);
    }

    /** What the power is made of. */
    WorldParticleBuilder body(ElementLook l, float scaleMul, int life) {
        boolean glows = l.glows();
        int from = glows ? v.highlight() : v.primary(), to = glows ? v.primary() : v.secondary();
        float s = v.scale() * scaleMul * 1.25f;
        WorldParticleBuilder b = base(l.body(), glows, from, to)
                .setScaleData(GenericParticleData.create(s * 0.7f, s, s * 0.2f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(glows ? 0.2f : 0.9f, glows ? v.glow() : 1f, 0f)
                        .setEasing(Easing.SINE_OUT, Easing.QUAD_IN).build())
                .setLifetime(life)
                .setSpritePicker(l.animated() ? SimpleParticleOptions.ParticleSpritePicker.WITH_AGE
                        : SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE);
        if (spins(l)) b.setSpinData(SpinParticleData.create(v.spin() * 1.5f).randomSpinOffset(RANDOM).build());
        return b;
    }

    /** What flies off on impact; falls (or rises) according to the element. */
    WorldParticleBuilder debris(ElementLook l, float scaleMul, int life) {
        boolean glows = l.debrisGlows();
        int from = glows ? v.highlight() : v.primary(), to = glows ? v.primary() : ColorMath.mix(v.secondary(), 0x000000, 0.3f);
        float s = v.scale() * scaleMul;
        WorldParticleBuilder b = base(l.debris(), glows, from, to)
                .setScaleData(GenericParticleData.create(s, s * 0.6f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, glows ? 0.9f : 1f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setGravityStrength(l.debrisGravity())
                .setLifetime(life)
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE);
        if (spins(l)) b.setSpinData(SpinParticleData.create(v.spin() * 3f).randomSpinOffset(RANDOM).build());
        return b;
    }

    /** Small glints. */
    WorldParticleBuilder accent(ElementLook l) {
        float s = v.scale() * 0.7f;
        return base(l.accent(), l.glows(), v.highlight(), v.secondary())
                .setScaleData(GenericParticleData.create(s, 0f).setEasing(Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, 0f).setEasing(Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(v.spin() * 2).build())
                .setLifetime(10 + RANDOM.nextInt(8))
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE);
    }

    /** A soft glowing mote in the relic's colours: the glue between the element sprites. */
    WorldParticleBuilder glow(float scaleMul, int life) {
        float s = v.scale() * scaleMul;
        return WorldParticleBuilder.create(team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry.WISP_PARTICLE)
                .setColorData(color(v.highlight(), v.primary()))
                .setScaleData(GenericParticleData.create(s * 0.6f, s, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(0f, v.glow() * 0.8f, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setLifetime(life)
                .enableNoClip();
    }

    /** A streak that points along its velocity: speed lines, sparks, rain. */
    WorldParticleBuilder streak(float length, float scaleMul, int life) {
        return WorldParticleBuilder.create(team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry.SPARK_PARTICLE,
                        new SparkBehaviorComponent(GenericParticleData.create(length, 0f).setEasing(Easing.QUAD_OUT).build()))
                .setColorData(color(v.highlight(), v.primary()))
                .setScaleData(GenericParticleData.create(v.scale() * scaleMul, 0f).build())
                .setTransparencyData(GenericParticleData.create(v.glow(), 0f).setEasing(Easing.QUAD_IN).build())
                .setLifetime(life)
                .enableNoClip();
    }

    /** Soft smoke or dust, never additive, so it reads as substance. */
    WorldParticleBuilder smoke(int color, float scaleMul, float alpha, int life) {
        float s = v.scale() * scaleMul;
        return WorldParticleBuilder.create(com.jams.relicforge.registry.ModParticles.PUFF)
                .setColorData(color(color, ColorMath.mix(color, 0x000000, 0.4f)))
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setScaleData(GenericParticleData.create(s * 0.6f, s * 1.6f).setEasing(Easing.SINE_OUT).build())
                .setTransparencyData(GenericParticleData.create(alpha, 0f).setEasing(Easing.QUAD_OUT).build())
                .setSpinData(SpinParticleData.create(v.spin() * 0.3f).randomSpinOffset(RANDOM).build())
                .setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                .setLifetime(life);
    }

    /** A mark lying flat on the ground: cracks, ripples, splatters, scorches. */
    void decal(ElementLook l, Vec3 at, float size, int life) {
        boolean scorch = l.id().equals("fire") || l.id().equals("earth") || l.id().equals("blood");
        int color = scorch ? ColorMath.mix(v.primary(), 0x000000, l.id().equals("fire") ? 0.85f : 0.55f) : v.highlight();
        WorldParticleBuilder b = WorldParticleBuilder.create(l.decal(), new DirectionalBehaviorComponent(new Vec3(0, 1, 0)))
                .setColorData(color(color, color))
                .setScaleData(GenericParticleData.create(size * 0.6f, size, size).setEasing(Easing.EXPO_OUT, Easing.LINEAR).build())
                .setTransparencyData(GenericParticleData.create(scorch ? 0.85f : 0.8f, scorch ? 0.7f : 0.5f, 0f)
                        .setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0f).randomSpinOffset(RANDOM).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setLifetime(life)
                .enableNoClip();
        if (scorch && drawsSolid(l.decal())) b.setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT);
        double ground = groundY(at.x, at.y, at.z);
        double y = ground + 0.02 + RANDOM.nextDouble() * 0.01;
        b.setMotion(0, 0, 0).spawn(level, at.x, y, at.z);
        // rf133: the bigger marks also leave a lasting burn (raindrop-sized ones don't).
        if (size >= 0.6f && ClientConfig.physicalVfx()) {
            if (l.id().equals("fire")) Scorch.fire(level, new Vec3(at.x, ground, at.z), size * 0.8);
            else if (l.id().equals("lightning")) Scorch.lightning(level, new Vec3(at.x, ground, at.z), size * 1.3, v.highlight());
        }
    }

    private static boolean spins(ElementLook l) {
        // Droplets and flames have an up; everything else tumbles.
        return switch (l.id()) {
            case "water", "fire", "blood" -> false;
            default -> true;
        };
    }

    // --- sound ------------------------------------------------------------------------------

    void sound(Supplier<SoundEvent> sound, Vec3 at, float volume, float pitch) {
        ClientSounds.play(level, at.x, at.y, at.z, sound.get(), SoundSource.PLAYERS, volume,
                pitch * (0.92f + RANDOM.nextFloat() * 0.16f));
    }

    /**
     * A sound that follows a lasting effect around (a glide, a cling), keyed by this relic rather than
     * by place, and at most once per {@code minGap} ticks so a long sample never stacks on itself.
     */
    void soundFollow(Supplier<SoundEvent> sound, Vec3 at, float volume, float pitch, int minGap) {
        ClientSounds.follow(level, at.x, at.y, at.z, sound.get(), SoundSource.PLAYERS, volume,
                pitch * (0.92f + RANDOM.nextFloat() * 0.16f), (int) (seed ^ (seed >>> 32)), minGap);
    }

    void castSound(Vec3 at, float volume) {
        for (int i = 0; i < Math.min(2, looks.size()); i++) {
            ElementLook l = looks.get(i);
            ClientSounds.cast(level, at.x, at.y, at.z, l.castSound().get(), SoundSource.PLAYERS, volume * (i == 0 ? 1 : 0.6f),
                    l.castPitch() * (0.92f + RANDOM.nextFloat() * 0.16f));
        }
    }

    void impactSound(Vec3 at, float volume) {
        for (int i = 0; i < Math.min(2, looks.size()); i++) {
            ElementLook l = looks.get(i);
            sound(l.impactSound(), at, volume * (i == 0 ? 1 : 0.6f), l.impactPitch());
        }
    }

    // --- geometry helpers -------------------------------------------------------------------

    /** Top of the ground at (x, z), searched from just above {@code yRef} downward. */
    double groundY(double x, double yRef, double z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), start = Mth.floor(yRef + 1.5);
        for (int y = start; y >= start - 6; y--) {
            pos.set(bx, y, bz);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                double top = y + shape.max(Direction.Axis.Y);
                if (top <= yRef + 1.6) return top;
            }
        }
        return yRef;
    }

    Vec3 onGround(Vec3 p) {
        return new Vec3(p.x, groundY(p.x, p.y, p.z), p.z);
    }

    static ColorParticleData color(int from, int to) {
        return ColorParticleData.create(ColorMath.red(from), ColorMath.green(from), ColorMath.blue(from),
                        ColorMath.red(to), ColorMath.green(to), ColorMath.blue(to))
                .setCoefficient(1.3f).setEasing(Easing.SINE_IN_OUT).build();
    }

    static Vec3[] perpendiculars(Vec3 dir) {
        Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(up).normalize();
        Vec3 w = dir.cross(u).normalize();
        return new Vec3[]{u, w};
    }

    static Vec3 randomDir() {
        double theta = RANDOM.nextDouble() * Math.PI * 2, z = RANDOM.nextDouble() * 2 - 1, r = Math.sqrt(1 - z * z);
        return new Vec3(r * Math.cos(theta), z, r * Math.sin(theta));
    }

    /** A random direction in the upper hemisphere, biased up by {@code lift}. */
    static Vec3 upward(double lift) {
        Vec3 d = randomDir();
        return new Vec3(d.x, Math.abs(d.y) + lift, d.z).normalize();
    }

    static double jitter(double amount) {
        return (RANDOM.nextDouble() * 2 - 1) * amount;
    }
}
