package com.seibel.distanthorizons.api.objects.data;

import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;

/** Compile-only stand-in for Distant Horizons' API type of the same name (see src/dhapi/README.md). */
public class DhApiTerrainDataPoint {
    public byte detailLevel;
    public int blockLightLevel;
    public int skyLightLevel;
    public int bottomYBlockPos;
    public int topYBlockPos;
    public IDhApiBlockStateWrapper blockStateWrapper;
    public IDhApiBiomeWrapper biomeWrapper;

    public static DhApiTerrainDataPoint create(byte detailLevel, int blockLightLevel, int skyLightLevel, int bottomYBlockPos, int topYBlockPos,
                                               IDhApiBlockStateWrapper blockStateWrapper, IDhApiBiomeWrapper biomeWrapper) {
        throw new UnsupportedOperationException("stub");
    }
}
