package com.jams.relicforge.core.guide.demo;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * A {@link BuildDemo}'s schematic as the bytes of a vanilla structure file (gzipped NBT: size, palette, blocks, no
 * entities), which is what Ponder loads from {@code assets/relicforge/ponder/<id>.nbt}. Layer 0 is the base plate, a
 * checker of two stones; the build stands on it. Written by tools/ponder_demos; deterministic, so the test can compare.
 */
public final class Schematic {
    private Schematic() {}

    /** Minecraft 1.20.1's data version. */
    public static final int DATA_VERSION = 3465;
    /** The base plate's checker. */
    public static final String PLATE_A = "minecraft:smooth_stone", PLATE_B = "minecraft:polished_andesite";
    private static final String[] FACING = {"north", "east", "south", "west"};

    public static byte[] of(BuildDemo demo) {
        int[] size = demo.size();
        Map<String, Integer> palette = new LinkedHashMap<>();
        List<String[]> states = new ArrayList<>();
        List<int[]> blocks = new ArrayList<>(); // x, y, z, state
        for (int x = 0; x < demo.plate(); x++) for (int z = 0; z < demo.plate(); z++)
            blocks.add(new int[]{x, 0, z, state(palette, states, (x + z) % 2 == 0 ? PLATE_A : PLATE_B, -1)});
        for (BuildDemo.Block b : demo.blocks()) {
            String id = b.id().contains(":") ? b.id() : "relicforge:" + b.id();
            blocks.add(new int[]{b.x(), b.y(), b.z(), state(palette, states, id, id.startsWith("relicforge:") ? b.facing() : -1)});
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
                out.writeByte(10); // the root compound
                name(out, "");
                out.writeByte(3);
                name(out, "DataVersion");
                out.writeInt(DATA_VERSION);
                intList(out, "size", size);
                out.writeByte(9);
                name(out, "entities");
                out.writeByte(10);
                out.writeInt(0);
                out.writeByte(9);
                name(out, "palette");
                out.writeByte(10);
                out.writeInt(states.size());
                for (String[] s : states) {
                    out.writeByte(8);
                    name(out, "Name");
                    name(out, s[0]);
                    if (s.length > 1) {
                        out.writeByte(10);
                        name(out, "Properties");
                        for (int i = 1; i + 1 < s.length; i += 2) {
                            out.writeByte(8);
                            name(out, s[i]);
                            name(out, s[i + 1]);
                        }
                        out.writeByte(0);
                    }
                    out.writeByte(0);
                }
                out.writeByte(9);
                name(out, "blocks");
                out.writeByte(10);
                out.writeInt(blocks.size());
                for (int[] b : blocks) {
                    intList(out, "pos", new int[]{b[0], b[1], b[2]});
                    out.writeByte(3);
                    name(out, "state");
                    out.writeInt(b[3]);
                    out.writeByte(0);
                }
                out.writeByte(0);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The palette index of a block facing {@code facing} (-1: no facing written); Relicforge blocks also show lit. */
    private static int state(Map<String, Integer> palette, List<String[]> states, String id, int facing) {
        String[] s = facing < 0 ? new String[]{id} : new String[]{id, "facing", FACING[facing & 3], "lit", "true"};
        String key = String.join(",", s);
        Integer at = palette.get(key);
        if (at != null) return at;
        palette.put(key, states.size());
        states.add(s);
        return states.size() - 1;
    }

    private static void name(DataOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.writeShort(b.length);
        out.write(b);
    }

    private static void intList(DataOutputStream out, String name, int[] values) throws IOException {
        out.writeByte(9);
        name(out, name);
        out.writeByte(3);
        out.writeInt(values.length);
        for (int v : values) out.writeInt(v);
    }
}
