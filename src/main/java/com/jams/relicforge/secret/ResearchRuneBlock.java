package com.jams.relicforge.secret;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The Research Floor's carved runes (Jams 2026-11-02: "the runic motifs ... we ought to have on the research floor"):
 * pale cut stone with a rune in every face, its cuts lit from inside. The building's runes are its working parts, so
 * they show what it's doing: {@link Mood#CALM} blue, {@link Mood#ACTIVE} gold (a valve being turned), {@link Mood#ALARM}
 * red (security roused, or the Security hall's own floor), {@link Mood#DARK} (a broken cell's ring). Models from
 * tools/gen_research_runes.py; the glow's colour is the block tint ({@link #colour}).
 */
public class ResearchRuneBlock extends Block {
    public static final IntegerProperty GLYPH = IntegerProperty.create("glyph", 0, 7);
    public static final EnumProperty<Mood> MOOD = EnumProperty.create("mood", Mood.class);

    public enum Mood implements StringRepresentable {
        CALM("calm", 0x5EC8FF), ACTIVE("active", 0xFFD27A), ALARM("alarm", 0xFF4A3A), DARK("dark", 0x3A3836);

        private final String id;
        public final int rgb;

        Mood(String id, int rgb) {
            this.id = id;
            this.rgb = rgb;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public ResearchRuneBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(GLYPH, 0).setValue(MOOD, Mood.CALM));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(GLYPH, MOOD);
    }

    /** The light a rune gives: the same whatever it's lit with (so a mood change never relights the floor), none dark. */
    public static int light(BlockState state) {
        return state.getValue(MOOD) == Mood.DARK ? 0 : 7;
    }

    /** Its cuts' colour. */
    public static int colour(BlockState state) {
        return state.getValue(MOOD).rgb;
    }

    /** The glyph a rune at a position shows: fixed by where it is, so a line of them reads as script and never repeats close. */
    public static int glyphAt(int x, int y, int z) {
        long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L;
        h ^= h >>> 13;
        h *= 0x5bd1e995L;
        return (int) Math.floorMod(h ^ (h >>> 15), 8L);
    }
}
