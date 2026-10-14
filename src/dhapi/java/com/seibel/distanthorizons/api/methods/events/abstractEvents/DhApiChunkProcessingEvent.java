package com.seibel.distanthorizons.api.methods.events.abstractEvents;

import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;

/** Compile-only stand-in for Distant Horizons' API class of the same name (see src/dhapi/README.md). */
public abstract class DhApiChunkProcessingEvent {
    public abstract void blockOrBiomeChangedDuringChunkProcessing(DhApiEventParam<EventParam> event);

    public static class EventParam {
        // Not "final int chunkX = 0": that is a compile-time constant, so javac would bake 0 into every read and the
        // real field would never be looked at (rf343, why rf341 hid nothing).
        public IDhApiLevelWrapper levelWrapper;
        public int chunkX;
        public int chunkZ;
        public int relativeBlockPosX;
        public int blockPosY;
        public int relativeBlockPosZ;
        public IDhApiBlockStateWrapper currentBlock;

        public void setBlockOverride(IDhApiBlockStateWrapper block) {
            throw new UnsupportedOperationException("stub");
        }

        public IDhApiBlockStateWrapper getBlockOverride() {
            throw new UnsupportedOperationException("stub");
        }
    }
}
