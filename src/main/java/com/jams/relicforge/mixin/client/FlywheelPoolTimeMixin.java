package com.jams.relicforge.mixin.client;

import com.jams.relicforge.client.crowd.flywheel.PoolFlushTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Round 7b: times Flywheel's mesh pool flush (every mesh rewritten and uploaded when any mesh came or went, Create's
 * included) and reads how many bytes it wrote, for the bench counters ({@link PoolFlushTime}). Measures only, changes
 * nothing. Checked against Flywheel 1.0.6 (1.20.1/dev: MeshPool.flush, uploadAll's MemoryBlock.malloc(long)); with
 * Flywheel missing or changed it does nothing ({@code @Pseudo}, {@code require = 0}).
 */
@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.MeshPool", remap = false)
public abstract class FlywheelPoolTimeMixin {
    @Inject(method = "flush", at = @At("HEAD"), require = 0, remap = false)
    private void relicforge$flushStart(CallbackInfo ci) {
        PoolFlushTime.start();
    }

    @Inject(method = "flush", at = @At("RETURN"), require = 0, remap = false)
    private void relicforge$flushEnd(CallbackInfo ci) {
        PoolFlushTime.end();
    }

    @ModifyArg(method = "uploadAll", at = @At(value = "INVOKE", remap = false,
            target = "Ldev/engine_room/flywheel/lib/memory/MemoryBlock;malloc(J)Ldev/engine_room/flywheel/lib/memory/MemoryBlock;"),
            index = 0, require = 0, remap = false)
    private long relicforge$poolBytes(long bytes) {
        PoolFlushTime.wrote(bytes);
        return bytes;
    }
}
