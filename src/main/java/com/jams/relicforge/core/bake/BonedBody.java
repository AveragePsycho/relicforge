package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.infected.BloomDress;

import java.util.List;

/**
 * A Facsimile's body baked per bone (horde rework W7): every bone's cubes as final-value quads in the bone's own space
 * (its stretch applied), so FacsimileModel draws the live pose (BodyAnimator, BodyPose IK, clearance, the Blight's
 * mangling) by turning each bone's mesh with that bone's frame, nothing looked up per frame. Made by
 * {@link BodyBaker#bakeBones}; immutable; safe to share between threads.
 *
 * <p>Unlike {@link BakedBody} there is no part cap and no welding: every bone is a part. Skin quads are white and
 * flagged {@link BakedMesh#SKIN}; the drawer multiplies in the body's skin colour (tint, or a thrall's ash).
 */
public final class BonedBody {
    /** The assembled body it was baked from (identity is the cache key: an entity rebuilds it when its body changes). */
    public final BodyAssembly.Assembled source;
    public final long seed;
    /** The genome's tint, 0xRRGGBB. */
    public final int tint;
    public final String skinMaterial;
    /** BloomDress dyes by slot (a Bloomed), or null. */
    private final int[] dyes;
    /** Per bone, the cubes the body pass draws (special and block-textured faces left out). */
    public final BakedMesh[] mesh;
    /** Per bone, its borrowed-head cubes (player_head) drawn as skin, for when no face is worn (mostly EMPTY). */
    public final BakedMesh[] bare;
    /** Block-textured faces and special cubes, by bone ({@code part} is the bone index). */
    public final List<BakedBody.Fixture> fixtures;
    public final List<BakedBody.Special> specials;
    public final int vertices;

    BonedBody(BodyAssembly.Assembled source, long seed, int tint, String skinMaterial, int[] dyes, BakedMesh[] mesh, BakedMesh[] bare,
              List<BakedBody.Fixture> fixtures, List<BakedBody.Special> specials) {
        this.source = source;
        this.seed = seed;
        this.tint = tint;
        this.skinMaterial = skinMaterial;
        this.dyes = dyes;
        this.mesh = mesh;
        this.bare = bare;
        this.fixtures = List.copyOf(fixtures);
        this.specials = List.copyOf(specials);
        int v = 0;
        for (BakedMesh m : mesh) v += m.vertices();
        this.vertices = v;
    }

    public int bones() {
        return mesh.length;
    }

    /**
     * One quad of a carved wound (client.gore.FacsCarve.CQuad, in the bone's cube space before its stretch): corners
     * in emit order, their texture coordinates, its material and shade, and its face as an axis ({@code axis * 2 + (positive ? 1 : 0)}).
     */
    public record CarvedQuad(float[] pos, float[] uv, String mat, float shade, int face) {}

    /** Carve face (axis * 2 + sign) to the box face order (north, south, west, east, up, down). */
    private static final int[] AXIS_TO_FACE = {2, 3, 5, 4, 0, 1};

    /**
     * Bone {@code bone}'s mesh with a wound carved in (once per wound state, not per frame): the cubes the carving
     * replaced are dropped, its quads added, coloured as FacsimileModel's carved quads (skin flagged, dyes and shade in).
     */
    public BakedMesh carved(int bone, boolean[] replaced, List<CarvedQuad> quads) {
        BakedMesh.Builder mb = new BakedMesh.Builder();
        float stretch = (float) source.bones().get(bone).stretch();
        float[] xyzuv = new float[20];
        for (CarvedQuad cq : quads) {
            float[] p = cq.pos(), uv = cq.uv();
            for (int k = 0; k < 4; k++) {
                xyzuv[k * 5] = p[k * 3];
                xyzuv[k * 5 + 1] = p[k * 3 + 1] * stretch;
                xyzuv[k * 5 + 2] = p[k * 3 + 2];
                xyzuv[k * 5 + 3] = uv[k * 2];
                xyzuv[k * 5 + 4] = uv[k * 2 + 1];
            }
            String mat = cq.mat();
            boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
            int base = 0xFFFFFF;
            if (!skin && dyes != null) {
                int ds = BloomDress.slot(mat);
                if (ds >= 0) base = dyes[ds] & 0xFFFFFF;
            }
            int rgb = BodyBaker.shade(base, cq.shade());
            int ax = cq.face() / 2;
            float sign = (cq.face() & 1) == 1 ? 1 : -1;
            int flag = (AXIS_TO_FACE[Math.max(0, Math.min(5, cq.face()))] & BakedMesh.FACE_MASK)
                    | (mat.equals("glow") ? BakedMesh.GLOW : 0) | (skin ? BakedMesh.SKIN : 0) | BakedMesh.NOCULL;
            mb.addRaw(ax == 0 ? sign : 0, ax == 1 ? sign : 0, ax == 2 ? sign : 0, xyzuv, rgb, flag,
                    bone << 16 | BodyBaker.HULL << 3 | (flag & BakedMesh.FACE_MASK));
        }
        // The coat that lay on the carved cubes, where the cut surface still runs under it (a blow to the face keeps the
        // eyes and mouth it didn't open: CoatCover).
        BakedMesh cut = mb.build();
        BakedMesh coat = CoatCover.kept(BodyBaker.coatOnDropped(this, bone, replaced, dyes), cut);
        for (int i = 0; i < coat.quads; i++) mb.copy(coat, i);
        // The cubes left, with faces the carved-away cubes used to hide drawn again (the wound may open onto them).
        BakedMesh m = BodyBaker.boneWithout(this, bone, replaced, dyes);
        for (int i = 0; i < m.quads; i++) mb.copy(m, i);
        return mb.build();
    }
}
