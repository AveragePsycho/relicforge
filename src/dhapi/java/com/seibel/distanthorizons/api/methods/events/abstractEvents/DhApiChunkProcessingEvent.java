package com.seibel.distanthorizons.api.methods.events.abstractEvents;

import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;

/** Compile-only stand-in for Distant Horizons' API class of the same name (see src/dhapi/README.md). */
public abstract class DhApiChunkProcessingEvent {
    public abstract void blockOrBiomeChangedDuringChunkProcessing(DhApiEventParam<EventParam> event);

    public static class EventParam {
        public final IDhApiLevelWrapper levelWrapper = null;
        public final int chunkX = 0;
        public final int chunkZ = 0;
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
