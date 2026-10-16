package com.jams.relicforge.dimension;

import com.jams.relicforge.RelicForge;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.registries.DeferredRegister;

/**
 * The mod's dimensions. Each is a datapack pair under data/relicforge/ (dimension_type/&lt;id&gt;.json and
 * dimension/&lt;id&gt;.json); this class only names them, and owns the register for any chunk generator
 * of our own a dimension needs (the pocket uses vanilla's flat generator with no layers).
 *
 * <p>Travel between them goes through {@link DimensionTravel}, which every feature shares: the fold
 * realms (rf58) now, the Backrooms next.
 */
public final class ModDimensions {
    private ModDimensions() {}

    /** Generators of our own (none yet: the Backrooms will register theirs here). */
    public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, RelicForge.MODID);

    /** Where folded space goes: an empty void, one realm per grid cell (core.realm.RealmGrid). */
    public static final ResourceKey<Level> POCKET = ResourceKey.create(Registries.DIMENSION, RelicForge.id("pocket"));

    /** Every player's own estate, one square each (rune.Demesnes, rf412). */
    public static final ResourceKey<Level> DEMESNE = ResourceKey.create(Registries.DIMENSION, RelicForge.id("demesne"));
}
