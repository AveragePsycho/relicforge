package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.gpu.DirectPack;
import com.jams.relicforge.core.crowd.gpu.Palette;
import org.junit.jupiter.api.Test;

import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Round 7c: the Direct path's body rows (read by assets/relicforge/shaders/core/crowd_direct.vsh at row * 39) and its
 * shader's vertex format (1.20.1 VertexFormatElement takes index 0 only, but on UV elements).
 */
class CrowdDirectPackTest {
    @Test
    void aRowHoldsThePaletteThenFoldMasksAndLight() {
        assertEquals(39, DirectPack.ROW_TEXELS, "the shader reads base = Row * 39");
        FloatBuffer b = FloatBuffer.allocate(2 * DirectPack.ROW_FLOATS);
        float[] pal = new float[Palette.FLOATS];
        for (int i = 0; i < pal.length; i++) pal[i] = i * 0.5f;
        int light = 12 << 4 | (15 << 4) << 16, overlay = 3 | 10 << 16;
        DirectPack.writeRow(b, 1, pal, 12, 1, 2, 3, 0.25f, 0b101, 0b100, 0.5f, light, overlay);
        int o = DirectPack.ROW_FLOATS;
        for (int i = 0; i < pal.length; i++) assertEquals(pal[i], b.get(o + i));
        int e = o + 36 * 4;
        assertArrayEquals(new float[]{1, 2, 3, 0.25f, 5, 4, 0.5f, 0, 192, 240, 3, 10},
                new float[]{b.get(e), b.get(e + 1), b.get(e + 2), b.get(e + 3), b.get(e + 4), b.get(e + 5), b.get(e + 6),
                        b.get(e + 7), b.get(e + 8), b.get(e + 9), b.get(e + 10), b.get(e + 11)});
        assertEquals(0, b.get(0), "row 0 untouched");
    }

    @Test
    void theShadersVertexFormatBuilds() {
        var f = com.jams.relicforge.client.crowd.direct.DirectCrowd.formatForTest();
        assertEquals(java.util.List.of("Position", "UV0", "Color", "Normal", "Tag", "Row"), f.getElementAttributeNames());
    }
}
