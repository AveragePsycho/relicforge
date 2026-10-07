package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Slip Stream, a Fabled set piece (rf127, idea F12): the noclip. Cast facing a wall and you sink into it and come
 * out the far side (through up to {@code depth} blocks of it). Cast looking down at the floor and you drop through
 * it into the Backrooms; cast there and you come up out of the floor again, somewhere else: as far from where you
 * went in as you walked down there, times {@link #STRIDE}. Only the {@code slip_stream} delivery performs it.
 *
 * <p>Parameters: depth (blocks of wall it slips through), sink (ticks it takes).
 */
public final class SlipStreamRite implements RiteKind {
    public static final String ID = "slip_stream";

    /** A block walked in the Backrooms is this many in the world above. */
    public static final int STRIDE = 8;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.FABLED;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public double cost() {
        return 0.3;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int depth = 8 + 2 * rng.fork("depth").nextInt(0, 3) + (ctx.rarity() == Rarity.MYTHIC ? 4 : 0);   // 8 to 12 (16)
        return Rite.of(ID, Rite.CAST, "depth", depth, "sink", 8);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".wall", rite.integer("depth", 8)));
        out.add(SignatureText.Line.rite(ID + ".floor", STRIDE));
        return out;
    }

    /**
     * Where a slip through the world comes out: {@code from} plus the walk made in the Backrooms, scaled up. Pure
     * arithmetic, so it's testable: x and z only, the height is found on arrival.
     */
    public static long[] surfacing(long fromX, long fromZ, double walkedX, double walkedZ) {
        return new long[]{fromX + Math.round(walkedX * STRIDE), fromZ + Math.round(walkedZ * STRIDE)};
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "spatial", List.of("Folded", "Slipping", "Unbounded"),
            "void", List.of("Hollow", "Between", "Unlit"),
            "psychic", List.of("Dreaming", "Drifting", "Lucid"));

    private static final List<String> NOUN = List.of("Slip", "Stream", "Passage", "Seam", "Noclip");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Silent", "Thin", "Quiet"))) + " " + rng.pick(NOUN);
    }
}
