package com.seibel.distanthorizons.api.objects.data;

import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;

import java.util.List;

/** Compile-only stand-in for Distant Horizons' API type of the same name (see src/dhapi/README.md). */
public interface IDhApiFullDataSource {
    int getWidthInDataColumns();

    List<DhApiTerrainDataPoint> setApiDataPointColumn(int relX, int relZ, EDhApiWorldGenerationStep worldGenStep, List<DhApiTerrainDataPoint> columnDataPoints);

    List<DhApiTerrainDataPoint> getApiDataPointColumn(int relX, int relZ);
}
