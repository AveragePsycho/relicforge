package com.jams.relicforge.cast;

import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

import java.util.List;

/**
 * How an element looks and hurts. Placeholder visuals built from vanilla particles; these are
 * what the Lodestone-driven, genome-derived visuals will replace in the visuals milestone.
 *
 * @param color     RGB used for dust particles and the item tint
 * @param accent    element-specific vanilla particle
 * @param damage    damage type dealt by this element
 */
public record ElementStyle(int color, ParticleOptions accent, ResourceKey<DamageType> damage) {

    public static final ElementStyle NEUTRAL = new ElementStyle(0xFFFFFF, ParticleTypes.ENCHANT, ModDamageTypes.KINETIC);

    public static ElementStyle of(String element) {
        return switch (element) {
            case "water" -> new ElementStyle(0x3FA9F5, ParticleTypes.SPLASH, ModDamageTypes.SLASHING);
            case "fire" -> new ElementStyle(0xFF6A2B, ParticleTypes.FLAME, ModDamageTypes.SCALDING);
            case "ice" -> new ElementStyle(0xBDEBFF, ParticleTypes.SNOWFLAKE, ModDamageTypes.COLD);
            case "earth" -> new ElementStyle(0xA07A4A,
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COARSE_DIRT.defaultBlockState()), ModDamageTypes.PIERCING);
            case "corrosive" -> new ElementStyle(0x9BE33A, ParticleTypes.ITEM_SLIME, ModDamageTypes.CORROSIVE);
            case "force" -> new ElementStyle(0xE8E8E8, ParticleTypes.CLOUD, ModDamageTypes.KINETIC);
            case "psychic" -> new ElementStyle(0xC77DFF, ParticleTypes.WITCH, ModDamageTypes.PSYCHIC);
            case "lightning" -> new ElementStyle(0xFFE44D, ParticleTypes.ELECTRIC_SPARK, ModDamageTypes.SHOCK);
            case "blood" -> new ElementStyle(0xB3122E, ParticleTypes.DAMAGE_INDICATOR, ModDamageTypes.HEMORRHAGE);
            case "void" -> new ElementStyle(0x5B4A8A, ParticleTypes.PORTAL, ModDamageTypes.VOID);
            case "spatial" -> new ElementStyle(0x7FE0D0, ParticleTypes.REVERSE_PORTAL, ModDamageTypes.SPATIAL);
            case "necrotic" -> new ElementStyle(0x9CAF88, ParticleTypes.SOUL, ModDamageTypes.NECROTIC);
            case "verdant" -> new ElementStyle(0x5DBB3F, ParticleTypes.COMPOSTER, ModDamageTypes.VERDANT);
            default -> NEUTRAL;
        };
    }

    /** Stable element order, used where an element must fit in a block state property. Index 0 is neutral. */
    public static final List<String> INDEXED =
            List.of("", "water", "fire", "ice", "earth", "corrosive", "force", "psychic", "lightning", "blood", "void",
                    "spatial", "necrotic", "verdant"); // append only: spikes keep their element by index

    public static int index(String element) {
        int i = INDEXED.indexOf(element);
        return Math.max(0, i);
    }

    public static ElementStyle ofIndex(int index) {
        return index <= 0 || index >= INDEXED.size() ? NEUTRAL : of(INDEXED.get(index));
    }

    /** The primary element decides the damage type and main colour. */
    public static ElementStyle primary(List<String> elements) {
        return elements.isEmpty() ? NEUTRAL : of(elements.get(0));
    }

    public DustParticleOptions dust(float size) {
        return new DustParticleOptions(new Vector3f(
                ((color >> 16) & 0xFF) / 255f, ((color >> 8) & 0xFF) / 255f, (color & 0xFF) / 255f), size);
    }
}
