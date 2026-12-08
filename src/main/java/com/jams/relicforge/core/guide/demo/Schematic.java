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
            blocks.add(new int[]{x, 0, z, state(palette, states, (x + z) % 2 == 0 ? PLATE_A : PLATE_B, -1, null)});
        Map<String, String> at = new java.util.HashMap<>();
        for (BuildDemo.Block b : demo.blocks()) at.put(b.x() + "," + b.y() + "," + b.z(), b.id().contains(":") ? b.id() : "relicforge:" + b.id());
        for (BuildDemo.Block b : demo.blocks()) {
            String id = b.id().contains(":") ? b.id() : "relicforge:" + b.id();
            String[] joins = joins(at, id, b.x(), b.y(), b.z(), b.facing());
            blocks.add(new int[]{b.x(), b.y(), b.z(), state(palette, states, id, id.startsWith("relicforge:") ? b.facing() : -1, joins)});
        }
        return bytes(size, states, blocks, null);
    }

    /**
     * Overworld sites (plan 06): a structure file's bytes from a palette ({@code states}: id, then property name and value
     * pairs), its blocks ({@code x, y, z, palette index}) and, for each block, its block entity's string tags as name and
     * value pairs ({@code nbt}, null for none at all; an entry null for a block without one). No entities.
     */
    public static byte[] bytes(int[] size, List<String[]> states, List<int[]> blocks, List<String[]> nbt) {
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
                for (int i = 0; i < blocks.size(); i++) {
                    int[] b = blocks.get(i);
                    intList(out, "pos", new int[]{b[0], b[1], b[2]});
                    out.writeByte(3);
                    name(out, "state");
                    out.writeInt(b[3]);
                    String[] tags = nbt == null ? null : nbt.get(i);
                    if (tags != null) {
                        out.writeByte(10);
                        name(out, "nbt");
                        for (int t = 0; t + 1 < tags.length; t += 2) {
                            out.writeByte(8);
                            name(out, tags[t]);
                            name(out, tags[t + 1]);
                        }
                        out.writeByte(0);
                    }
                    out.writeByte(0);
                }
                out.writeByte(0);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Overworld sites (plan 06): a site's template, as the structure file the jigsaw places
     * ({@code data/relicforge/structures/sites/<name>.nbt}). No base plate; blocks in the plan's order, palette in the order
     * states are first met, a loot container's tags on its block. Air is written (it clears the land); voids are not.
     */
    public static byte[] of(com.jams.relicforge.core.site.SitePlan plan) {
        Map<String, Integer> palette = new LinkedHashMap<>();
        List<String[]> states = new ArrayList<>();
        List<int[]> blocks = new ArrayList<>();
        List<String[]> nbt = new ArrayList<>();
        for (com.jams.relicforge.core.site.SitePlan.Block b : plan.blocks()) {
            String[] s = b.state();
            int at = palette.computeIfAbsent(String.join(",", s), k -> {
                states.add(s);
                return states.size() - 1;
            });
            blocks.add(new int[]{b.x(), b.y(), b.z(), at});
            if (b.nbt().isEmpty()) nbt.add(null);
            else {
                String[] tags = new String[2 * b.nbt().size()];
                int i = 0;
                for (Map.Entry<String, String> e : b.nbt().entrySet()) {
                    tags[i++] = e.getKey();
                    tags[i++] = e.getValue();
                }
                nbt.add(tags);
            }
        }
        return bytes(plan.size(), states, blocks, nbt);
    }

    private static final String[] SIDES = {"north", "east", "south", "west", "up", "down"};
    private static final int[][] STEP = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    /**
     * Workshop look pass: the joins a Pour Channel, Kiln Duct or Kiln Tank shows in the scene (Ponder places states as written; it
     * doesn't ask the blocks), worked out as block.forge.PourChannelBlock / KilnDuctBlock do. Null for other blocks.
     */
    static String[] joins(Map<String, String> at, String id, int x, int y, int z, int facing) {
        java.util.function.BiFunction<int[], Integer, String> near = (d, dy) -> at.getOrDefault(
                (x + d[0]) + "," + (y + d[1] + dy) + "," + (z + d[2]), "minecraft:air");
        boolean[] open = new boolean[6];
        if (id.equals("relicforge:pour_channel")) {
            boolean any = false;
            for (int i = 0; i < 4; i++) {
                String n = near.apply(STEP[i], 0), below = near.apply(STEP[i], -1), above = near.apply(STEP[i], 1);
                open[i] = n.equals(id) || below.equals(id) || above.equals(id) || n.equals("minecraft:air")
                        && (below.equals("relicforge:casting_table") || below.equals("relicforge:casting_basin"));
                any |= open[i];
            }
            if (!any) open[facing & 3] = open[(facing + 2) & 3] = true;
            String under = at.getOrDefault(x + "," + (y - 1) + "," + z, "");
            boolean down = under.equals("relicforge:casting_table") || under.equals("relicforge:casting_basin")
                    || under.equals("relicforge:output_spout");
            return new String[]{"north", "" + open[0], "east", "" + open[1], "south", "" + open[2], "west", "" + open[3], "down", "" + down};
        }
        if (id.equals("relicforge:font_rim") || id.equals("relicforge:planishing_floor") || id.equals("relicforge:circle_floor")) {
            // JoinedFloorBlock: side by side they join into one floor.
            String[] out = new String[8];
            for (int i = 0; i < 4; i++) { out[2 * i] = SIDES[i]; out[2 * i + 1] = "" + near.apply(STEP[i], 0).equals(id); }
            return out;
        }
        if (id.equals("relicforge:kiln_tank")) {
            String[] out = new String[12];
            for (int i = 0; i < 6; i++) { out[2 * i] = SIDES[i]; out[2 * i + 1] = "" + near.apply(STEP[i], 0).equals(id); }
            return out;
        }
        if (id.equals("relicforge:kiln_duct")) {
            int ducts = 0, only = -1;
            for (int i = 0; i < 6; i++) if (near.apply(STEP[i], 0).equals(id)) { open[i] = true; ducts++; only = i; }
            int[] opp = {2, 3, 0, 1, 5, 4};
            if (ducts == 0) open[facing & 3] = open[(facing + 2) & 3] = true;
            else if (ducts == 1) {
                int end = near.apply(STEP[opp[only]], 0).equals("minecraft:air") ? opp[only] : -1;
                for (int i = 0; i < 6 && end < 0; i++) if (i != only && near.apply(STEP[i], 0).equals("minecraft:air")) end = i;
                if (end >= 0) open[end] = true;
            }
            String[] out = new String[12];
            for (int i = 0; i < 6; i++) { out[2 * i] = SIDES[i]; out[2 * i + 1] = "" + open[i]; }
            return out;
        }
        return null;
    }

    /** The palette index of a block facing {@code facing} (-1: no facing written); Relicforge blocks also show lit. */
    private static int state(Map<String, Integer> palette, List<String[]> states, String id, int facing, String[] joins) {
        String[] s = facing < 0 ? new String[]{id} : new String[]{id, "facing", FACING[facing & 3], "lit", "true"};
        // rf801: a scene's lever stands on the block under it (a lever's own default hangs on a wall).
        if (id.equals("minecraft:lever")) s = new String[]{id, "face", "floor", "facing", "north", "powered", "false"};
        // Create integration: a shaft lies along the way its facing points (0/2 north-south, 1/3 east-west); a Mana
        // Brazier burns kindled.
        if (id.equals("create:shaft")) s = new String[]{id, "axis", (facing & 1) == 0 ? "z" : "x"};
        if (id.equals("relicforge:mana_brazier")) s = new String[]{id, "blaze", "kindled", "fierce", "false"};
        if (joins != null) {
            String[] w = java.util.Arrays.copyOf(s, s.length + joins.length);
            System.arraycopy(joins, 0, w, s.length, joins.length);
            s = w;
        }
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
