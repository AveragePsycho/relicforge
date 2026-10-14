package com.jams.relicforge.mixin.compat;

import com.jams.relicforge.compat.DistantHorizonsCompat;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Distant Horizons' rough surface generator (rf344): far LODs guessed straight from the terrain noise, which never pass
 * through DH's chunk processing event, so the land past the dome's wall showed in them. Just before DH takes the
 * finished LOD, the columns past the wall are emptied, and in Relicforge's own dimensions the guess is put right
 * ({@link DistantHorizonsCompat#fixRough}, rf349). Only applies when DH
 * is installed ({@code @Pseudo}); checked against DH 3.3.3.
 *
 * <p>DH ships one jar for Fabric and Forge, merged by Forgix: classes that differ between the two keep their name in
 * the Fabric copy and get a {@code _forge} suffix in the Forge one (rf346), so the Forge generator is
 * {@code DhRoughSurfaceGenerator_forge}. The plain name stays a target for single-loader DH builds.
 */
@Pseudo
@Mixin(targets = {
        "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator_forge",
        "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator_forge2",
        "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator"
}, remap = false)
public abstract class DhRoughSurfaceMixin {
    @Inject(method = "generateSurface", at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"), require = 0, remap = false)
    private void relicforge$hidePastWall(int chunkPosMinX, int chunkPosMinZ, int posX, int posZ, byte detailLevel, IDhApiFullDataSource source,
                                         EDhApiDistantGeneratorMode mode, Consumer<IDhApiFullDataSource> result, CallbackInfo ci) {
        DistantHorizonsCompat.fixRough(this, chunkPosMinX, chunkPosMinZ, detailLevel, source);
    }
}
