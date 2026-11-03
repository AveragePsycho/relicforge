package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.element.ElementSpec;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.registries.RegistryObject;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry;
import team.lodestar.lodestone.systems.particle.world.type.LodestoneWorldParticleType;

import java.util.function.Supplier;

/**
 * What each element is made of on screen and how it sounds. Every recipe in {@link RelicVfx}
 * draws with these roles, so a fire bolt and an ice bolt differ in substance, not just colour:
 *
 * @param body      the stuff the power is made of: flames, droplets, frost, glyphs...
 * @param debris    what flies off on impact: embers, rubble, shards, splatter
 * @param accent    small glints mixed in
 * @param decal     a mark left on the ground (cracks, ripples, splatters), drawn flat
 * @param glows     body and accents are light (additive); false for solid stuff like rock and blood
 * @param debrisGravity how hard debris falls (negative rises, like embers)
 * @param bodyRise  extra upward drift on body particles (fire and corrosive fumes rise, blood sinks)
 * @param animated  body sprites play as an animation (flames) instead of a random pick
 * @param pull      motes are drawn inward rather than thrown out (void)
 */
public record ElementLook(String id,
                          RegistryObject<LodestoneWorldParticleType> body,
                          RegistryObject<LodestoneWorldParticleType> debris,
                          RegistryObject<LodestoneWorldParticleType> accent,
                          RegistryObject<LodestoneWorldParticleType> decal,
                          boolean glows, boolean debrisGlows, float debrisGravity, float bodyRise,
                          boolean animated, boolean pull,
                          Supplier<SoundEvent> castSound, Supplier<SoundEvent> impactSound,
                          float castPitch, float impactPitch) {

    public static final ElementLook NEUTRAL = new ElementLook("", LodestoneParticleRegistry.WISP_PARTICLE,
            LodestoneParticleRegistry.SPARK_PARTICLE, LodestoneParticleRegistry.TWINKLE_PARTICLE, ModParticles.RIPPLE,
            true, true, 0.3f, 0.01f, false, false,
            () -> SoundEvents.EVOKER_CAST_SPELL, () -> SoundEvents.AMETHYST_BLOCK_HIT, 1.2f, 1.0f);

    /**
     * An element's look. A datapack element (rf206) is drawn as its like (so recipes that ask "is this
     * ice?" treat it as its like) with the particles and sounds its block names swapped in.
     */
    public static ElementLook of(String element) {
        if (element == null || element.isEmpty() || ElementBook.builtIn(element)) return builtIn(element == null ? "" : element);
        ElementLook like = builtIn(ElementBook.base(element));
        ElementSpec s = ElementBook.spec(element);
        var body = particle(s.look("body"), like.body);
        boolean glows = s.look("body").isEmpty() ? like.glows : !SOLID.contains(s.look("body"));
        boolean debrisGlows = s.look("debris").isEmpty() ? like.debrisGlows : !SOLID.contains(s.look("debris"));
        boolean animated = s.look("body").isEmpty() ? like.animated : body == ModParticles.FLAME;
        return new ElementLook(like.id, body, particle(s.look("debris"), like.debris), particle(s.look("accent"), like.accent),
                particle(s.look("decal"), like.decal), glows, debrisGlows, like.debrisGravity, like.bodyRise, animated, like.pull,
                sound(s.castSound(), like.castSound), sound(s.impactSound(), like.impactSound),
                own(s.castSound()) ? 1.0f : like.castPitch, own(s.impactSound()) ? 1.0f : like.impactPitch);
    }

    /** Whether a sound id is one of the elements' own (made at the pitch it should play). */
    private static boolean own(String id) {
        return id.startsWith(com.jams.relicforge.RelicForge.MODID + ":element.");
    }

    /** Particles that are stuff rather than light (drawn without the additive glow). */
    private static final java.util.Set<String> SOLID = java.util.Set.of("rock", "splatter", "puff", "leaf", "crack", "droplet");

    private static RegistryObject<LodestoneWorldParticleType> particle(String name, RegistryObject<LodestoneWorldParticleType> fallback) {
        return switch (name) {
            case "droplet" -> ModParticles.DROPLET;
            case "flame" -> ModParticles.FLAME;
            case "ember" -> ModParticles.EMBER;
            case "frost" -> ModParticles.FROST;
            case "shard" -> ModParticles.SHARD;
            case "rock" -> ModParticles.ROCK;
            case "bubble" -> ModParticles.BUBBLE;
            case "arc" -> ModParticles.ARC;
            case "glyph" -> ModParticles.GLYPH;
            case "rift" -> ModParticles.RIFT;
            case "splatter" -> ModParticles.SPLATTER;
            case "ripple" -> ModParticles.RIPPLE;
            case "crack" -> ModParticles.CRACK;
            case "puff" -> ModParticles.PUFF;
            case "leaf" -> ModParticles.LEAF;
            case "wisp" -> LodestoneParticleRegistry.WISP_PARTICLE;
            case "spark" -> LodestoneParticleRegistry.SPARK_PARTICLE;
            case "twinkle" -> LodestoneParticleRegistry.TWINKLE_PARTICLE;
            default -> fallback;
        };
    }

    private static Supplier<SoundEvent> sound(String id, Supplier<SoundEvent> fallback) {
        ResourceLocation rl = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        if (rl == null) return fallback;
        return () -> {
            SoundEvent e = ForgeRegistries.SOUND_EVENTS.getValue(rl);
            return e != null ? e : fallback.get();
        };
    }

    /**
     * Polish P6: a built-in element casts and lands with its own sounds (tools/gen_element_sounds.py,
     * {@code element.<id>.cast/impact}, subtitled in the mod's words), played at their own pitch. The vanilla events in
     * {@link #vanilla} stay as the fallback if a pack drops ours.
     */
    private static ElementLook builtIn(String element) {
        ElementLook v = vanilla(element);
        if (v.id.isEmpty()) return v;
        ResourceLocation cast = com.jams.relicforge.RelicForge.id("element." + v.id + ".cast");
        ResourceLocation impact = com.jams.relicforge.RelicForge.id("element." + v.id + ".impact");
        if (!ForgeRegistries.SOUND_EVENTS.containsKey(cast) || !ForgeRegistries.SOUND_EVENTS.containsKey(impact)) return v;
        return new ElementLook(v.id, v.body, v.debris, v.accent, v.decal, v.glows, v.debrisGlows, v.debrisGravity, v.bodyRise,
                v.animated, v.pull, sound(cast.toString(), v.castSound), sound(impact.toString(), v.impactSound), 1.0f, 1.0f);
    }

    private static ElementLook vanilla(String element) {
        return switch (element) {
            case "water" -> new ElementLook("water", ModParticles.DROPLET, ModParticles.DROPLET, ModParticles.BUBBLE, ModParticles.RIPPLE,
                    true, true, 0.9f, 0f, false, false,
                    () -> SoundEvents.GENERIC_SPLASH, () -> SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.3f, 1.1f);
            case "fire" -> new ElementLook("fire", ModParticles.FLAME, ModParticles.EMBER, ModParticles.EMBER, ModParticles.CRACK,
                    true, true, -0.04f, 0.04f, true, false,
                    () -> SoundEvents.BLAZE_SHOOT, () -> SoundEvents.FIRECHARGE_USE, 1.1f, 0.9f);
            case "ice" -> new ElementLook("ice", ModParticles.FROST, ModParticles.SHARD, LodestoneParticleRegistry.TWINKLE_PARTICLE, ModParticles.CRACK,
                    true, true, 0.7f, -0.005f, false, false,
                    () -> SoundEvents.AMETHYST_BLOCK_CHIME, () -> SoundEvents.GLASS_BREAK, 1.4f, 1.3f);
            case "earth" -> new ElementLook("earth", ModParticles.ROCK, ModParticles.ROCK, ModParticles.PUFF, ModParticles.CRACK,
                    false, false, 1.1f, -0.01f, false, false,
                    () -> SoundEvents.ROOTED_DIRT_BREAK, () -> SoundEvents.BASALT_BREAK, 0.8f, 0.7f);
            case "corrosive" -> new ElementLook("corrosive", ModParticles.BUBBLE, ModParticles.DROPLET, ModParticles.BUBBLE, ModParticles.SPLATTER,
                    true, true, 0.7f, 0.02f, false, false,
                    () -> SoundEvents.BREWING_STAND_BREW, () -> SoundEvents.LAVA_EXTINGUISH, 1.3f, 1.4f);
            case "force" -> new ElementLook("force", LodestoneParticleRegistry.WISP_PARTICLE, ModParticles.SHARD, LodestoneParticleRegistry.SPARK_PARTICLE, ModParticles.RIPPLE,
                    true, true, 0.4f, 0f, false, false,
                    () -> SoundEvents.ENDER_DRAGON_FLAP, () -> SoundEvents.GENERIC_EXPLODE, 1.5f, 1.6f);
            case "psychic" -> new ElementLook("psychic", ModParticles.GLYPH, ModParticles.GLYPH, LodestoneParticleRegistry.TWINKLE_PARTICLE, ModParticles.RIPPLE,
                    true, true, -0.01f, 0.01f, false, false,
                    () -> SoundEvents.ILLUSIONER_CAST_SPELL, () -> SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.2f, 1.0f);
            case "lightning" -> new ElementLook("lightning", ModParticles.ARC, LodestoneParticleRegistry.SPARK_PARTICLE, ModParticles.ARC, ModParticles.CRACK,
                    true, true, 0.5f, 0f, false, false,
                    () -> SoundEvents.BEACON_POWER_SELECT, () -> SoundEvents.LIGHTNING_BOLT_IMPACT, 1.8f, 1.6f);
            case "blood" -> new ElementLook("blood", ModParticles.DROPLET, ModParticles.SPLATTER, ModParticles.DROPLET, ModParticles.SPLATTER,
                    false, false, 1.0f, -0.02f, false, false,
                    () -> SoundEvents.WARDEN_HEARTBEAT, () -> SoundEvents.SLIME_BLOCK_BREAK, 1.4f, 0.8f);
            case "void" -> new ElementLook("void", ModParticles.RIFT, ModParticles.PUFF, ModParticles.RIFT, ModParticles.RIPPLE,
                    false, false, -0.02f, 0f, false, true,
                    () -> SoundEvents.ENDERMAN_TELEPORT, () -> SoundEvents.SHULKER_BULLET_HIT, 0.7f, 0.6f);
            // rf58: space creased like cloth (ripples and glinting shards); rot that sinks and spreads.
            case "spatial" -> new ElementLook("spatial", ModParticles.RIPPLE, ModParticles.SHARD, LodestoneParticleRegistry.TWINKLE_PARTICLE, ModParticles.RIPPLE,
                    true, true, 0f, 0f, false, true,
                    () -> SoundEvents.ILLUSIONER_MIRROR_MOVE, () -> SoundEvents.AMETHYST_CLUSTER_BREAK, 1.1f, 0.8f);
            case "necrotic" -> new ElementLook("necrotic", ModParticles.PUFF, ModParticles.SPLATTER, ModParticles.BUBBLE, ModParticles.SPLATTER,
                    false, false, 0.9f, -0.01f, false, false,
                    () -> SoundEvents.ZOMBIE_INFECT, () -> SoundEvents.SCULK_BLOCK_BREAK, 0.8f, 0.7f);
            // rf96: leaves that flutter down, torn turf, the creak of roots.
            case "verdant" -> new ElementLook("verdant", ModParticles.LEAF, ModParticles.LEAF, ModParticles.PUFF, ModParticles.CRACK,
                    false, false, 0.25f, 0f, false, false,
                    () -> SoundEvents.AZALEA_LEAVES_BREAK, () -> SoundEvents.ROOTED_DIRT_BREAK, 0.9f, 0.8f);
            default -> NEUTRAL;
        };
    }
}
