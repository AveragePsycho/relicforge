package com.jams.relicforge.block.forge;

import com.jams.relicforge.core.rune.works.WritStone;
import com.jams.relicforge.core.workshop.KilnStone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Workshop review (2026-11-13): a Kiln Drain or Kiln Duct set in a wall of quirky stone takes that stone's look in place
 * of seared brick (its iron edges and bore stay), so a deepslate or nether brick kiln reads as one build. The stone is the
 * family most of the wall blocks touching it belong to; plain stone, and anything that isn't a kiln stone, leaves it
 * seared. tools/gen_kiln_look.py writes a model per look (its STONES table names the same looks).
 */
public enum KilnWall implements StringRepresentable {
    SEARED(null), MOSSY(WritStone.MOSSY), ANDESITE(WritStone.ANDESITE), GRANITE(WritStone.GRANITE), DIORITE(WritStone.DIORITE),
    BRICKS(WritStone.BRICKS), MUD(WritStone.MUD), SANDSTONE(WritStone.SANDSTONE), TUFF(WritStone.TUFF), CALCITE(WritStone.CALCITE),
    NETHERRACK(WritStone.NETHERRACK), DEEPSLATE(WritStone.DEEPSLATE), COPPER(WritStone.COPPER), NETHER_BRICKS(WritStone.NETHER_BRICKS),
    BLACKSTONE(WritStone.BLACKSTONE), BASALT(WritStone.BASALT), QUARTZ(WritStone.QUARTZ), DRIPSTONE(WritStone.DRIPSTONE),
    AMETHYST(WritStone.AMETHYST), PRISMARINE(WritStone.PRISMARINE), GILDED(WritStone.GILDED), OBSIDIAN(WritStone.OBSIDIAN),
    MAGMA(WritStone.MAGMA), END_STONE(WritStone.END_STONE), NETHERITE(WritStone.NETHERITE), SCULK(WritStone.SCULK);

    public static final EnumProperty<KilnWall> WALL = EnumProperty.create("wall", KilnWall.class);
    private static final Map<WritStone, KilnWall> BY = new EnumMap<>(WritStone.class);

    static {
        for (KilnWall w : values()) if (w.stone != null) BY.put(w.stone, w);
    }

    private final WritStone stone;

    KilnWall(WritStone stone) {
        this.stone = stone;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The look a wall block gives (seared for plain stone, a fitting, air, or anything that isn't a full block). */
    public static KilnWall of(BlockGetter level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (s.isAir() || !s.isCollisionShapeFullBlock(level, at) || s.getBlock() instanceof ForgePartBlock) return SEARED;
        return BY.getOrDefault(KilnStone.shown(com.jams.relicforge.workshop.Stations.family(s)), SEARED);
    }

    /** The look of the wall round a fitting: the family most of the blocks touching it belong to (the first met on a tie). */
    public static KilnWall around(BlockGetter level, BlockPos pos) {
        int[] n = new int[values().length];
        KilnWall best = SEARED;
        for (Direction d : Direction.values()) {
            KilnWall w = of(level, pos.relative(d));
            if (w == SEARED) continue;
            if (++n[w.ordinal()] > n[best.ordinal()] || best == SEARED) best = w;
        }
        return best;
    }
}
