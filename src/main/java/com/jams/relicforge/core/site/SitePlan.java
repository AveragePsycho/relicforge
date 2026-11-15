package com.jams.relicforge.core.site;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Overworld sites (create-tier plan 06, 2026-11-15): a small ruin as a block list, written to a vanilla structure template
 * by {@code tools/sites} ({@link com.jams.relicforge.core.guide.demo.Schematic#bytes}). Each block is an id with its
 * blockstate properties and, for a loot container, the block entity's string tags. A position never set is a structure
 * void (the land stays as it is); {@code minecraft:air} clears it. Pure: no Minecraft imports.
 */
public final class SitePlan {
    /** A block: where, its id ({@code ns:path}), its properties (sorted by name) and its block entity tags (or empty). */
    public record Block(int x, int y, int z, String id, Map<String, String> props, Map<String, String> nbt) {
        public boolean air() {
            return id.equals(AIR);
        }

        /** The state as the template palette writes it: id, then property name and value pairs. */
        public String[] state() {
            String[] s = new String[1 + 2 * props.size()];
            s[0] = id;
            int i = 1;
            for (Map.Entry<String, String> e : props.entrySet()) {
                s[i++] = e.getKey();
                s[i++] = e.getValue();
            }
            return s;
        }
    }

    public static final String AIR = "minecraft:air";

    private final String name;
    private final int[] size;
    private final Map<Long, Block> blocks = new LinkedHashMap<>();

    public SitePlan(String name, int sx, int sy, int sz) {
        this.name = name;
        this.size = new int[]{sx, sy, sz};
    }

    public String name() {
        return name;
    }

    public int[] size() {
        return size.clone();
    }

    /** Sets a block; {@code props} are name, value pairs. Positions outside the size are refused. */
    public SitePlan set(int x, int y, int z, String id, String... props) {
        return put(x, y, z, id, props, Map.of());
    }

    /** Sets a loot container: {@code nbt} is its block entity's string tags (id, LootTable). */
    public SitePlan container(int x, int y, int z, String id, Map<String, String> nbt, String... props) {
        return put(x, y, z, id, props, nbt);
    }

    private SitePlan put(int x, int y, int z, String id, String[] props, Map<String, String> nbt) {
        if (!inside(x, y, z)) throw new IllegalArgumentException(name + ": " + id + " at " + x + "," + y + "," + z + " is outside " + size[0] + "x" + size[1] + "x" + size[2]);
        if (props.length % 2 != 0) throw new IllegalArgumentException("props come in pairs: " + id);
        Map<String, String> p = new TreeMap<>();
        for (int i = 0; i < props.length; i += 2) p.put(props[i], props[i + 1]);
        blocks.put(key(x, y, z), new Block(x, y, z, id.contains(":") ? id : "minecraft:" + id, p.isEmpty() ? Map.of() : p,
                nbt.isEmpty() ? Map.of() : new TreeMap<>(nbt)));
        return this;
    }

    public boolean inside(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < size[0] && y < size[1] && z < size[2];
    }

    /** The block at a position, or null for a void. */
    public Block at(int x, int y, int z) {
        return blocks.get(key(x, y, z));
    }

    /** The id at a position: the block's, or null for a void. */
    public String id(int x, int y, int z) {
        Block b = at(x, y, z);
        return b == null ? null : b.id();
    }

    /** Every block, bottom layer first, then by z and x: the order the template is written in. */
    public List<Block> blocks() {
        List<Block> out = new ArrayList<>(blocks.values());
        out.sort(Comparator.comparingInt(Block::y).thenComparingInt(Block::z).thenComparingInt(Block::x));
        return out;
    }

    /** A copy under another name. */
    public SitePlan copy(String newName) {
        SitePlan c = new SitePlan(newName, size[0], size[1], size[2]);
        c.blocks.putAll(blocks);
        return c;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
    }
}
