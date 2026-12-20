package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.crowd.gpu.Palette;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.IntegerRepr;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.api.layout.LayoutBuilder;
import dev.engine_room.flywheel.api.layout.UnsignedIntegerRepr;
import dev.engine_room.flywheel.lib.instance.SimpleInstanceType;
import org.lwjgl.system.MemoryUtil;

/**
 * The Flywheel instance type of a crowd body (horde rework W3): a matrix palette (36 rows = 12 parts x 3x4) plus masks,
 * light, overlay and colour, read by {@code assets/relicforge/flywheel/instance/crowd_body.vert}. Offsets are read back
 * from Flywheel's own layout, so the writer always matches the struct the shader unpacks.
 */
public final class CrowdInstanceType {
    private CrowdInstanceType() {}

    public static final Layout LAYOUT = LayoutBuilder.create()
            .vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
            .vector("overlay", IntegerRepr.SHORT, 2)
            .vector("light", FloatRepr.UNSIGNED_SHORT, 2)
            .scalar("hidden", UnsignedIntegerRepr.UNSIGNED_INT)
            .scalar("stumps", UnsignedIntegerRepr.UNSIGNED_INT)
            .vector("sphere", FloatRepr.FLOAT, 4)
            .scalar("lift", FloatRepr.FLOAT)
            .vectorArray("rows", FloatRepr.FLOAT, 4, Palette.MAX_PARTS * 3)
            .build();

    private static final long COLOR = offset("color"), OVERLAY = offset("overlay"), LIGHT = offset("light"),
            HIDDEN = offset("hidden"), STUMPS = offset("stumps"), SPHERE = offset("sphere"), LIFT = offset("lift"),
            ROWS = offset("rows");

    private static long offset(String name) {
        return LAYOUT.asMap().get(name).byteOffset();
    }

    public static final InstanceType<CrowdInstance> TYPE = SimpleInstanceType.builder(CrowdInstance::new)
            .layout(LAYOUT)
            .writer((ptr, in) -> {
                int c = in.argb;
                MemoryUtil.memPutByte(ptr + COLOR, (byte) (c >> 16));
                MemoryUtil.memPutByte(ptr + COLOR + 1, (byte) (c >> 8));
                MemoryUtil.memPutByte(ptr + COLOR + 2, (byte) c);
                MemoryUtil.memPutByte(ptr + COLOR + 3, (byte) (c >>> 24));
                MemoryUtil.memPutShort(ptr + OVERLAY, (short) (in.overlay & 0xFFFF));
                MemoryUtil.memPutShort(ptr + OVERLAY + 2, (short) (in.overlay >>> 16));
                MemoryUtil.memPutShort(ptr + LIGHT, (short) (in.light & 0xFFFF));
                MemoryUtil.memPutShort(ptr + LIGHT + 2, (short) (in.light >>> 16));
                MemoryUtil.memPutInt(ptr + HIDDEN, in.hidden);
                MemoryUtil.memPutInt(ptr + STUMPS, in.stumps);
                MemoryUtil.memPutFloat(ptr + SPHERE, in.sx);
                MemoryUtil.memPutFloat(ptr + SPHERE + 4, in.sy);
                MemoryUtil.memPutFloat(ptr + SPHERE + 8, in.sz);
                MemoryUtil.memPutFloat(ptr + SPHERE + 12, in.sr);
                MemoryUtil.memPutFloat(ptr + LIFT, in.lift);
                float[] r = in.rows;
                long p = ptr + ROWS;
                // Only the body's own parts: the shader never reads past them (a part index comes from the mesh).
                for (int i = 0, n = in.parts * 12; i < n; i++, p += 4) MemoryUtil.memPutFloat(p, r[i]);
            })
            .vertexShader(RelicForge.id("instance/crowd_body.vert"))
            .cullShader(RelicForge.id("instance/cull/crowd_body.glsl"))
            .build();
}
