package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomBodies;

import java.util.List;

/**
 * One body, ready to draw (horde rework W1): a few rigid parts, each with three meshes (full, mid, far) already in
 * the part's own space, and the clips that move them. Immutable after the bake; safe to share between threads. Made
 * by {@link BodyBaker} (or {@link #farOnly} as a stand-in while the real bake runs); posed by {@link Pose}.
 */
public final class BakedBody {
    /** Part roles: which clip tables a part follows. */
    public static final byte TORSO = 0, CHEST = 1, HEAD = 2, ARM_UPPER_L = 3, ARM_LOWER_L = 4, ARM_UPPER_R = 5, ARM_LOWER_R = 6,
            LEG_UPPER_L = 7, LEG_LOWER_L = 8, LEG_UPPER_R = 9, LEG_LOWER_R = 10, OTHER = 11;

    /** -1 for a left limb part, 1 for a right one, 0 otherwise. */
    public static int side(byte role) {
        return switch (role) {
            case ARM_UPPER_L, ARM_LOWER_L, LEG_UPPER_L, LEG_LOWER_L -> -1;
            case ARM_UPPER_R, ARM_LOWER_R, LEG_UPPER_R, LEG_LOWER_R -> 1;
            default -> 0;
        };
    }

    /**
     * A face drawn in a block texture (a fixture: a ceiling tile, a lit monitor), for the renderer's fixture pass with
     * the block atlas bound (as FacsimileModel.blockFace draws it). {@code frame} (3x4 row-major) takes the cube's own
     * space, its bone's stretch included, into the part's.
     */
    public record Fixture(int part, int bone, int cubeIndex, BodyPart.Cube cube, double stretch, float[] frame, int face,
                          String texture, boolean fit, boolean glow) {}

    /** A cube in a special material (a borrowed player head or hat): left to the renderer, as FacsimileModel does. */
    public record Special(int part, int bone, int cubeIndex, BodyPart.Cube cube, double stretch, float[] frame) {}

    public final long seed;
    /** Animated rigid parts (a humanoid Bloomed: 11). */
    public final int parts;
    /** Per part, -1 for the root; parents come before children. */
    public final int[] parent;
    /** parts*3: the source bone's pivot, pixels, in its parent bone's space at rest. */
    public final float[] pivot;
    /** parts*3: the source bone's rest turn, degrees. */
    public final float[] restRot;
    /**
     * parts*3 or null: the arm carriage of the body's posture (horde rework R3, round 2), already in {@link #restRot}.
     * {@link Pose} takes it back while a clip that uses the arms plays ({@link ClipSet#usesArms}), so a lunge or a grab
     * reaches as authored whatever the arms hang like at rest.
     */
    public final float[] carry;
    /** The idle it plays standing at rest ({@link Posture#restIdle}; IDLE_STAND for a body without a posture). */
    public final int restIdle;
    /**
     * parts*12, 3x4 row-major: from the parent part's frame to this part's pivot (any welded bones between folded in;
     * for most parts just the translation to {@link #pivot}). Pose: world = world[parent] * base * R(restRot + offsets).
     */
    public final float[] base;
    /** The source bone each part follows (index into the assembled body's bones). */
    public final int[] bone;
    /** Per bone, the part it is drawn with. */
    public final int[] partOf;
    /** Per part: TORSO, CHEST, HEAD, ARM_UPPER_L ... LEG_LOWER_R, OTHER. */
    public final byte[] role;
    /** The part that turns to look (-1 if none). */
    public final int headPart;
    /** Per part, in that part's space (stretch already applied), pixels. {@code full} is null until baked (needFull). */
    public final BakedMesh[] full, mid;
    /**
     * Per clip ({@link ClipSet#COUNT}): blocks the ground moves under the planted foot (hand, crawling) in one loop of
     * the moving clips (WALK, LIMP, SPRINT, CRAWL), measured from this body's own pose; 0 for the rest. The crowd's
     * phase runs by distance over this, so the feet stay put (horde rework A1).
     */
    public final float[] loopBlocks;
    /**
     * Per clip (null when every clip fits whole): the share of its chest and hips turns this body takes, so the clip on
     * top of its posture never folds it at the waist ({@link TrunkRoom}).
     */
    public final float[] trunkScale;
    /** How far this body's own pile poses overrun the sim's room, per pile clip and phase ({@link PileRoom}). */
    public final float[] pileFit;
    /** Per clip, null for the still ones: the phase at each 1/64 of a loop's distance ({@link Stride#phase}). */
    public final float[][] strideWarp;
    /** Per part: at most {@link BodyBaker#FAR_BOXES} flat boxes made from the full body (a stand-in: BloomLod's boxes). */
    public final BakedMesh[] far;
    public final List<Fixture> fixtures;
    public final List<Special> specials;
    /** Body scale (Assembled.scale): pixels to blocks is scale / 16. */
    public final float scale;
    /** Blocks. */
    public final float height, width;
    /** The rig's key hash: bodies with the same rig share {@link #clips}. */
    public final int rig;
    public final ClipSet clips;
    public final int vertsFull, vertsMid, vertsFar;
    /** A BloomLod-only stand-in (mid = far, no full), drawn until the real bake arrives. */
    public final boolean standIn;
    /** The assembled body it was baked from (null for a stand-in): the hero layer carves and rigs from it. */
    public final BodyAssembly.Assembled source;
    /** The skin material its skin faces were drawn from. */
    public final String skinMaterial;

    BakedBody(long seed, int[] parent, float[] pivot, float[] restRot, float[] carry, float[] base, int[] bone, int[] partOf, byte[] role,
              int headPart, BakedMesh[] full, BakedMesh[] mid, BakedMesh[] far, List<Fixture> fixtures, List<Special> specials,
              float scale, float height, float width, int rig, ClipSet clips, boolean standIn, BodyAssembly.Assembled source,
              String skinMaterial) {
        this(seed, parent, pivot, restRot, carry, base, bone, partOf, role, headPart, full, mid, far, fixtures, specials, scale,
                height, width, rig, clips, standIn, source, skinMaterial, null);
    }

    /** {@code stride} null: measured here ({@link Stride#measure}). */
    BakedBody(long seed, int[] parent, float[] pivot, float[] restRot, float[] carry, float[] base, int[] bone, int[] partOf, byte[] role,
              int headPart, BakedMesh[] full, BakedMesh[] mid, BakedMesh[] far, List<Fixture> fixtures, List<Special> specials,
              float scale, float height, float width, int rig, ClipSet clips, boolean standIn, BodyAssembly.Assembled source,
              String skinMaterial, Stride.Measure stride) {
        this.seed = seed;
        this.parts = parent.length;
        this.parent = parent;
        this.pivot = pivot;
        this.restRot = restRot;
        this.carry = carry;
        this.restIdle = carry == null ? ClipSet.IDLE_STAND : Posture.restIdle(seed);
        this.base = base;
        this.bone = bone;
        this.partOf = partOf;
        this.role = role;
        this.headPart = headPart;
        this.full = full;
        this.mid = mid;
        this.far = far;
        this.fixtures = List.copyOf(fixtures);
        this.specials = List.copyOf(specials);
        this.scale = scale;
        this.height = height;
        this.width = width;
        this.rig = rig;
        this.clips = clips;
        this.standIn = standIn;
        this.source = source;
        this.skinMaterial = skinMaterial;
        this.vertsFull = verts(full);
        this.vertsMid = verts(mid);
        this.vertsFar = verts(far);
        this.trunkScale = TrunkRoom.of(this);
        Stride.Measure m = stride != null ? stride : Stride.measure(this);
        this.loopBlocks = m.loopBlocks();
        this.strideWarp = m.warp();
        this.pileFit = standIn ? null : PileRoom.fit(this);   // a stand-in is drawn briefly, never fitted (it must stay cheap)
    }

    /** The same body with its full meshes. */
    BakedBody withFull(BakedMesh[] full) {
        return new BakedBody(seed, parent, pivot, restRot, carry, base, bone, partOf, role, headPart, full, mid, far, fixtures, specials,
                scale, height, width, rig, clips, standIn, source, skinMaterial, new Stride.Measure(loopBlocks, strideWarp));
    }

    /**
     * The same body drawing other full meshes (the hero layer's carved wounds, horde rework W6): everything else, clips
     * and mid/far meshes included, is shared.
     */
    public BakedBody withMeshes(BakedMesh[] fullMeshes) {
        if (fullMeshes.length != parts) throw new IllegalArgumentException("parts");
        return withFull(fullMeshes);
    }

    public boolean hasFull() {
        return full != null;
    }

    /** The first part with this role, or -1. */
    public int part(byte r) {
        for (int p = 0; p < parts; p++) if (role[p] == r) return p;
        return -1;
    }

    private static int verts(BakedMesh[] m) {
        if (m == null) return 0;
        int n = 0;
        for (BakedMesh x : m) n += x.vertices();
        return n;
    }

    /**
     * A stand-in for a Bloomed seed whose bake hasn't arrived: its BloomLod boxes on a plain six-part figure (trunk,
     * head, arms, legs) leaning as its plan leans, moved by that figure's own clips. Cheap enough to build on the render
     * thread.
     */
    public static BakedBody farOnly(long seed) {
        return BodyBaker.standIn(seed);
    }

    /**
     * The far mesh of a seed's body standing (its posture and still stance), every part in one mesh in body space,
     * blocks (feet at 0, front -Z), flat-coloured on the atlas's white texel with no face shading (horde rework R3):
     * what a far crowd figure draws, so the figure looks like the walking body it turns into. The cheap path: no clips
     * and no full mesh kept, but the body is still assembled and sampled (about 1-3 ms): call it off the render thread
     * or cache it by seed. Quad src: {@code part << 16 | box << 3 | face}.
     */
    public static BakedMesh farBoxes(BodyPool pool, long seed) {
        BodyGenome g = BloomBodies.genome(seed);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        return BodyBaker.farFigure(a, g, skin);
    }
}
