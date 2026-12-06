package com.jams.relicforge.mixin.compat;

import com.jams.relicforge.rune.CarvingMoves;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;

/**
 * Carvings riding Create contraptions (design C4 A, step B; {@link CarvingMoves}). Create has no assembly event on
 * 1.20.1, so: when a contraption takes its blocks out of the world, their carvings are lifted with them; they ride in
 * the contraption's save; when it puts its blocks back, they are set down where each block lands, turned with it.
 * Only applies with Create installed ({@code @Pseudo}); checked against Create 6.0.8 for 1.20.1.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.Contraption", remap = false)
public abstract class CreateContraptionCarvingsMixin {
    @Unique
    private static final String RELICFORGE$KEY = "RelicforgeCarvings";

    @Shadow(remap = false)
    public BlockPos anchor;

    @Shadow(remap = false)
    protected Map<BlockPos, StructureBlockInfo> blocks;

    /** Carried faces, by the block's position in the contraption. */
    @Unique
    private final Map<BlockPos, ListTag> relicforge$carvings = new HashMap<>();

    @Inject(method = "removeBlocksFromWorld", at = @At("HEAD"), require = 0, remap = false)
    private void relicforge$lift(Level world, BlockPos offset, CallbackInfo ci) {
        if (!(world instanceof ServerLevel level) || blocks == null || anchor == null) return;
        for (BlockPos local : blocks.keySet()) {
            ListTag faces = CarvingMoves.lift(level, local.offset(anchor).offset(offset));
            if (faces != null) relicforge$carvings.put(local, faces);
        }
    }

    @Inject(method = "addBlocksToWorld", at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$land(Level world, StructureTransform transform, CallbackInfo ci) {
        if (!(world instanceof ServerLevel level) || relicforge$carvings.isEmpty()) return;
        relicforge$carvings.forEach((local, faces) ->
                CarvingMoves.land(level, transform.apply(local), faces, d -> transform.rotateFacing(transform.mirrorFacing(d))));
        relicforge$carvings.clear();
    }

    @Inject(method = "writeNBT", at = @At("RETURN"), require = 0, remap = false)
    private void relicforge$write(boolean spawnPacket, CallbackInfoReturnable<CompoundTag> cir) {
        if (spawnPacket || relicforge$carvings.isEmpty()) return;
        ListTag all = new ListTag();
        relicforge$carvings.forEach((local, faces) -> {
            CompoundTag t = new CompoundTag();
            t.put("Pos", NbtUtils.writeBlockPos(local));
            t.put("Faces", faces);
            all.add(t);
        });
        cir.getReturnValue().put(RELICFORGE$KEY, all);
    }

    @Inject(method = "readNBT", at = @At("TAIL"), require = 0, remap = false)
    private void relicforge$read(Level world, CompoundTag nbt, boolean spawnData, CallbackInfo ci) {
        if (spawnData || !nbt.contains(RELICFORGE$KEY)) return;
        relicforge$carvings.clear();
        for (Tag tag : nbt.getList(RELICFORGE$KEY, Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) tag;
            relicforge$carvings.put(NbtUtils.readBlockPos(t.getCompound("Pos")), t.getList("Faces", Tag.TAG_COMPOUND));
        }
    }
}
