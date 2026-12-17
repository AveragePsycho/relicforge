package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.core.facsimile.BodyClearance;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.entity.Facsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws a Facsimile from its assembled body: no baked model parts, just each bone's cubes in
 * place with this frame's animation (core.facsimile.BodyAnimator) on top, its walking limbs
 * reaching for their footholds and its free hands for whatever they're braced on
 * (core.facsimile.BodyPose, LimbRig, HandRig). Skin faces sample a
 * window of the body's skin pattern one texel per pixel; pictures (an eye, a face, a mouth) are
 * fitted to the face they sit on.
 */
public class FacsimileModel extends EntityModel<Facsimile> {
    private BodyAssembly.Assembled body;
    private BodyGenome genome;
    private String skinMaterial = "skin_waxy";
    private double[][] anim;
    /** Ticks a Bloomed made from a crowd figure takes to ease from the figure's pose into its own. */
    private static final float HANDOFF_TICKS = 8;
    /** Every bone's frame this render, in body space: the animation with the walking limbs on their footholds. */
    private Mat4[] frames;
    /** A mutant rising out of the ground (blocks still under it) or convulsing as it mutates (its age). */
    private float sink, shudder = -1;
    /** How far a flier's body heaves up with its wingbeat this frame, blocks. */
    private float heave;
    /** How far its body still trails below a step it just went up this frame, blocks (negative). */
    private float stepLag;
    /** Whether a borrowed head has a face to wear this frame (drawn by FacsimileFaceLayer); if not, it's bare skin. */
    private boolean wearing;
    /** rf557 (audit P11 C): a thrall this frame: its skin drawn cold and grave-grey, so no one takes it for a wild one. */
    private boolean thrall;
    /** The cold a thrall's skin is tinted with (the skin tint is multiplied, so this greys and cools it). */
    private static final float ASH_R = 0.66f, ASH_G = 0.72f, ASH_B = 0.80f;

    public FacsimileModel() {
        super(RenderType::entityCutoutNoCull);
    }

    @Override
    public void setupAnim(Facsimile entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        body = entity.body();
        genome = entity.genome();
        thrall = entity.thrallOf().isPresent();
        ticket = null;
        if (body == null || genome == null) return;
        try {
            pose(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
        } catch (RuntimeException e) {
            // A pose that can't be worked out never takes the game down: the body is drawn at rest this frame.
            if (!poseFailed) {
                poseFailed = true;
                com.jams.relicforge.RelicForge.LOGGER.error("Relicforge: a Facsimile's pose failed; drawing it at rest", e);
            }
            anim = null;
            frames = BodyPose.fk(body, null).world();
            heave = stepLag = sink = 0;
            shudder = -1;
            blightHidden = null;
            blightExtras = java.util.List.of();
            goreMarks = java.util.List.of();
            goreCarved = java.util.Map.of();
        }
    }

    /**
     * Horde rework W7: draw bodies from their per-bone bake ({@link BonedBodies}) once it is in. Off, or until the bake
     * arrives, or for the camouflage and borrowed-face passes, the old per-cube path draws.
     */
    public static boolean bakedDraw = true;
    /** This frame's entity's bake ticket (null: none yet). */
    private BonedBodies.Ticket ticket;
    public static final int COUNT_BAKED = com.jams.relicforge.core.perf.PerfProbe.counter("count.facsimile.baked");
    public static final int COUNT_CUBES = com.jams.relicforge.core.perf.PerfProbe.counter("count.facsimile.percube");

    /** Whether a pose has failed yet this game (logged once). */
    private static boolean poseFailed;

    private void pose(Facsimile entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        // W7: the entity's baked body (its ticket also remembers the skin material, so no pool lookup each frame).
        ticket = BonedBodies.current(entity.getId(), body);
        if (ticket != null) skinMaterial = ticket.skin;
        else {
            skinMaterial = RelicContent.bodies().get(BodyPart.Slot.SKIN, genome.skin())
                    .map(p -> p.skin().material()).orElse("skin_waxy");
            if (bakedDraw) ticket = BonedBodies.get(entity.getId(), body, genome, skinMaterial);
        }
        boolean holding = entity.holding();
        if (entity.upsideDown()) {
            // Hanging from a ceiling, its own left and up are the world's right and down.
            netHeadYaw = -netHeadYaw;
            headPitch = -headPitch;
        }
        if (entity.gait().equals("sprint")) {
            // A runner's legs keep time with the ground it covers (vanilla's walk clock tops out at a walk: they slid).
            float pt = Minecraft.getInstance().getFrameTime();
            limbSwing = entity.runStride(pt);
            limbSwingAmount = entity.runPace(pt);
        }
        // Made from a crowd figure (the horde's swap): its legs pick up the figure's stride where it was, and for its
        // first HANDOFF_TICKS its stride width and arms ease from the figure's into its own, so nothing jumps.
        double handoffBlend = 1;
        BloomedFacsimile.Handoff handoff = entity instanceof BloomedFacsimile bf ? bf.handoff : null;
        if (handoff != null) {
            BloomedFacsimile bf = (BloomedFacsimile) entity;
            boolean run = entity.gait().equals("sprint");
            if (Float.isNaN(bf.handoffSwing) || bf.handoffRun != run) {
                // The crowd's legs swing as sin(stride) (pi/2 = left leg furthest forward); ours as cos(phase) on the
                // left (forward +), so phase = stride - pi/2, and phase = limbSwing x tempo x 0.6662.
                double rate = BodyAnimator.tempo(body.scale()) * 0.6662;
                bf.handoffSwing = (float) ((handoff.stride() - Math.PI / 2) / rate - limbSwing);
                bf.handoffRun = run;
            }
            limbSwing += bf.handoffSwing;
            handoffBlend = Math.min(1, ageInTicks / HANDOFF_TICKS);
            if (handoffBlend < 1) limbSwingAmount = (float) Mth.lerp(handoffBlend, handoff.moving(), limbSwingAmount);
        }
        BodyAnimator.Input in = new BodyAnimator.Input(limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch,
                holding, holding && genome.has("unseen"), entity.windingUp(), entity.rushing(), attackTime,
                entity.getId() * 0x9E3779B97F4A7C15L, entity.gait(), genome.has("owl"),
                entity.rigging() == null || entity.rigging().reach() == null ? 0
                        : entity.rigging().reach().steady(ageInTicks - entity.tickCount),
                !entity.onGround() && !entity.isInWater() && !entity.isPassenger() && !entity.climbing() && !entity.clinging(),
                // A crab on a wall, a chain or the floor walks there, under water or not; off them it swims.
                entity.isInWater() && !(entity.seaForm() == com.jams.relicforge.core.facsimile.SeaForm.CRAWLER
                        && (entity.onGround() || entity.climbing() || entity.clinging())),
                entity.move(), entity.movePhase(), entity.moveProgress(ageInTicks - entity.tickCount));
        BodyAnimator.Flight flight = in.airborne() ? entity.flight(ageInTicks - entity.tickCount) : null;
        if (flight != null) in = in.withFlight(flight);
        heave = (float) BodyAnimator.heave(flight, body.scale());
        stepLag = entity.stepLag(ageInTicks - entity.tickCount);
        anim = BodyAnimator.pose(body, in);
        if (handoff != null && handoffBlend < 1) {
            // Arms from the figure's lift (0 hanging, 1 straight out in front: +x forward) to their own pose.
            for (int i = 0; i < anim.length; i++) {
                BodyAssembly.Placed b = body.bones().get(i);
                if (b.kind() != BodyAssembly.Kind.ARM || b.chain() > 1) continue;
                double from = b.chain() == 0 ? handoff.raise() * 90 : 0;
                anim[i][0] = Mth.lerp(handoffBlend, from, anim[i][0]);
            }
        }
        // Where the renderer is drawing the body this frame (turned onto a wall or a ceiling if it's on
        // one), so world footholds land on the right spot.
        float partial = ageInTicks - entity.tickCount;
        BodyFrame frame = entity.bodyFrame(partial);
        // Kept out of the terrain (core.facsimile.BodyClearance): the whole body shifted by what last
        // tick's pose needed, before the limbs reach for their footholds. The renderer's own lean (a
        // flier's) is on top of the pose, so the shift is undone through it.
        BodyClearance clear = entity.clearance();
        Mat4 tilt = BodyClearance.tilt(body.scale(), 0, 0, entity.getBbHeight() * 0.5, entity.leanPitch(partial), entity.bank(partial));
        // Stooping, it's drawn lower too (its knees take it).
        double[] off = clear == null ? new double[3] : clear.offset(partial);
        off[1] -= entity.stoopDrop(partial);
        double[] shift = BodyClearance.toBody(off, frame, tilt);
        // Down on its front with its legs gone, its trunk lies over its box, not out ahead of it.
        shift[2] += entity.lieShift(partial);
        frames = BodyPose.pose(body, anim, entity.rigging(), frame, partial, shift, entity.crawlPitch(partial),
                clear == null ? 0 : clear.duck(partial));
        if (clear != null) clear.drawn(frames, tilt, frame, partial);
        sink = entity.sunk(partial) * (float) (body.heightBlocks() + 0.3);
        shudder = entity.mutating() ? ageInTicks : -1;
        wearing = entity.borrowedFace().isPresent();
        // Blighted (client.blight.BlightFacsimile): faces sealed, growths taken, neck links and arms floating apart.
        blightHidden = com.jams.relicforge.client.blight.BlightFacsimile.mangle(entity, body, frames, ageInTicks);
        blightExtras = blightHidden == null ? java.util.List.of() : com.jams.relicforge.client.blight.BlightFacsimile.extras(entity);
        // Gore: pieces that have come off aren't drawn.
        blightHidden = com.jams.relicforge.client.gore.ClientGore.facsimileHidden(entity, body, blightHidden);
        goreMarks = com.jams.relicforge.client.gore.ClientGore.facsimileMarks(entity, body);
        goreCarved = com.jams.relicforge.client.gore.ClientGore.facsimileCarved(entity, body);
    }

    /** Gore's wounds and stumps this frame, each on a bone's frame. */
    private java.util.List<com.jams.relicforge.client.gore.ClientGore.FacsMark> goreMarks = java.util.List.of();
    /** Gore: bones with wounds carved into them (client.gore.FacsCarve), by bone. */
    private java.util.Map<Integer, com.jams.relicforge.client.gore.FacsCarve.Carved> goreCarved = java.util.Map.of();

    /** The Blight's shards and copies this frame (drawn with the body, so the rot and seam passes have them too). */
    private java.util.List<com.jams.relicforge.core.blight.FacsimileBlight.Extra> blightExtras = java.util.List.of();

    /** Bones the Blight has taken this frame (not drawn), or null. */
    private boolean[] blightHidden;

    /** The body being drawn this frame and its bone frames (body space), or null before the first pose. */
    public BodyAssembly.Assembled body() {
        return body;
    }

    public Mat4[] frames() {
        return frames;
    }

    /**
     * Moves the pose from the renderer's model space into the body's own space (pixels, Y up, front -Z), as the body is
     * drawn this frame (rising from the ground, convulsing). The caller pushes and pops.
     */
    public void bodySpace(PoseStack pose) {
        // (The renderer's space is upside down here: +y is down.) Still rising from the ground; or convulsing.
        if (sink > 0) pose.translate(0, sink, 0);
        if (heave != 0) pose.translate(0, -heave, 0);
        if (stepLag != 0) pose.translate(0, -stepLag, 0);
        if (shudder >= 0) {
            float j = (float) (0.06 * body.scale());
            pose.translate(Mth.sin(shudder * 2.9f) * j, Mth.sin(shudder * 4.1f) * j * 0.5f, Mth.cos(shudder * 3.7f) * j);
            float swell = 1 + 0.04f * Mth.sin(shudder * 0.9f);
            pose.scale(swell, 1 / swell, swell);
        }
        // Undo the living-entity renderer's flip so the body draws in its own space: Y up, front -Z.
        pose.translate(0, 1.501, 0);
        pose.scale(-1, -1, 1);
        float s = (float) (body.scale() / 16.0);
        pose.scale(s, s, s);
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer vc, int light, int overlay, float r, float g, float b, float a) {
        draw(pose, vc, light, overlay, r, g, b, a, false);
    }

    /** Draws only the borrowed head's cubes, with a player's skin bound (FacsimileFaceLayer). */
    public void renderBorrowed(PoseStack pose, VertexConsumer vc, int light, int overlay) {
        if (wearing) draw(pose, vc, light, overlay, 1, 1, 1, 1, true);
    }

    /** A mimic's camouflage this frame (MimicCamoLayer): the block sprite its skin takes on, tinted, and how much, per bone. */
    private TextureAtlasSprite camo;
    private float camoR, camoG, camoB;
    private java.util.function.IntToDoubleFunction camoAlpha;

    /**
     * Draws every skin face again in a block's texture, 16 pixels of body to the block's 16 (MimicCamoLayer, with
     * the block atlas bound). Pictures (eyes, mouths, teeth) are left out: they show through the camouflage.
     *
     * @param alpha how opaque the camouflage is on each bone (by index), 0 to 1
     */
    public void renderCamo(PoseStack pose, VertexConsumer vc, int light, int overlay, TextureAtlasSprite sprite, int rgb,
                           java.util.function.IntToDoubleFunction alpha) {
        camo = sprite;
        camoR = ((rgb >> 16) & 255) / 255f;
        camoG = ((rgb >> 8) & 255) / 255f;
        camoB = (rgb & 255) / 255f;
        camoAlpha = alpha;
        try {
            draw(pose, vc, light, overlay, 1, 1, 1, 1, false);
        } finally {
            camo = null;
            camoAlpha = null;
        }
    }

    /** The body last checked for block-textured cubes, and whether it has any (most have none: the pass is skipped). */
    private BodyAssembly.Assembled texChecked;
    private boolean texAny;

    /** Whether this frame's body has any cube faces in block textures (fixtures; FixtureLayer). */
    public boolean hasFixtures() {
        if (body == null) return false;
        if (texChecked != body) {
            texChecked = body;
            texAny = body.bones().stream().anyMatch(p -> p.cubes().stream().anyMatch(BodyPart.Cube::textured));
        }
        return texAny;
    }

    private static final java.util.Map<String, net.minecraft.resources.ResourceLocation> TEXTURES = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Draws the faces in block textures (fixtures: a ceiling tile, a lit monitor), with the block atlas bound
     * (FixtureLayer), each face's sprite looked up afresh so a resource reload never leaves it stale. A face laid a texel
     * to the body's pixel tiles every 16; a fitted one takes the whole sprite; a glowing one is drawn full-bright. Bones
     * the Blight has taken are left out, as in the body's own pass.
     */
    public void renderFixtures(PoseStack pose, VertexConsumer vc, int light, int overlay) {
        if (!hasFixtures() || genome == null || frames == null || frames.length != body.bones().size()) return;
        pose.pushPose();
        bodySpace(pose);
        net.minecraft.client.renderer.texture.TextureAtlas atlas = net.minecraft.client.Minecraft.getInstance().getModelManager()
                .getAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
        List<BodyAssembly.Placed> bones = body.bones();
        Matrix4f base = pose.last().pose();
        Matrix3f baseNormal = pose.last().normal();
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            if (p.cubes().isEmpty() || (blightHidden != null && i < blightHidden.length && blightHidden[i])) continue;
            Matrix3f n = null;
            Matrix4f cm = null;
            for (BodyPart.Cube cube : p.cubes()) {
                if (!cube.textured()) continue;
                if (cm == null) {
                    n = new Matrix3f(baseNormal).mul(rotation(frames[i]));
                    cm = new Matrix4f(base).mul(matrix(frames[i])).scale(1, (float) p.stretch(), 1);
                }
                for (int f = 0; f < 6; f++) {
                    String tex = cube.texOf(FACES[f]);
                    if (tex == null) continue;
                    net.minecraft.resources.ResourceLocation rl = TEXTURES.computeIfAbsent(tex, net.minecraft.resources.ResourceLocation::tryParse);
                    if (rl == null) continue;
                    TextureAtlasSprite sp = atlas.getSprite(rl);
                    int faceLight = cube.glow().contains(FACES[f]) ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
                    blockFace(vc, cm, n, cube, f, p.stretch(), cube.fit().contains(FACES[f]), sp, faceLight, overlay);
                }
            }
        }
        pose.popPose();
    }

    /**
     * One face of a cube in a block sprite: the whole sprite stretched over it ({@code fit}), or laid a texel to the
     * body's pixel (the bone's stretch counted, so a stretched bone shows more of it rather than smearing it), tiled
     * every 16. The face's u and v run as in {@link #cube}: the texture's top left where the atlas's would be.
     */
    public static void blockFace(VertexConsumer vc, Matrix4f m, Matrix3f n, BodyPart.Cube c, int f, double stretch, boolean fit,
                                  TextureAtlasSprite sp, int light, int overlay) {
        float[] lo = {(float) c.from()[0], (float) c.from()[1], (float) c.from()[2]};
        float[] hi = {(float) c.to()[0], (float) c.to()[1], (float) c.to()[2]};
        int ua, va;
        float uFrom, vFrom, uSign, vSign;
        switch (f) {
            case 0 -> { ua = 0; va = 1; uFrom = hi[0]; uSign = -1; vFrom = hi[1]; vSign = -1; }
            case 1 -> { ua = 0; va = 1; uFrom = lo[0]; uSign = 1; vFrom = hi[1]; vSign = -1; }
            case 2 -> { ua = 2; va = 1; uFrom = lo[2]; uSign = 1; vFrom = hi[1]; vSign = -1; }
            case 3 -> { ua = 2; va = 1; uFrom = hi[2]; uSign = -1; vFrom = hi[1]; vSign = -1; }
            case 4 -> { ua = 0; va = 2; uFrom = lo[0]; uSign = 1; vFrom = lo[2]; vSign = 1; }
            default -> { ua = 0; va = 2; uFrom = hi[0]; uSign = -1; vFrom = lo[2]; vSign = 1; }
        }
        int wa = 3 - ua - va;
        // Texels per unit along each of the face's axes (Y is stretched by the bone's matrix).
        float ku = ua == 1 ? (float) stretch : 1, kv = va == 1 ? (float) stretch : 1;
        float w = (hi[ua] - lo[ua]) * ku, h = (hi[va] - lo[va]) * kv;
        if (w <= 1e-4f || h <= 1e-4f) return;
        float plane = switch (f) {
            case 0 -> lo[2];
            case 1 -> hi[2];
            case 2 -> lo[0];
            case 3 -> hi[0];
            case 4 -> hi[1];
            default -> lo[1];
        };
        float nx = f == 2 ? -1 : f == 3 ? 1 : 0, ny = f == 4 ? 1 : f == 5 ? -1 : 0, nz = f == 0 ? -1 : f == 1 ? 1 : 0;
        // A fitted face is one tile the size of the face, mapped onto the whole sprite.
        float tileU = fit ? w : 16, tileV = fit ? h : 16;
        for (float tu = 0; tu < w - 1e-4f; tu += tileU) {
            float su = Math.min(tileU, w - tu);
            for (float tv = 0; tv < h - 1e-4f; tv += tileV) {
                float sv = Math.min(tileV, h - tv);
                float[][] q = new float[4][3];
                float[][] uv = {{tu, tv}, {tu, tv + sv}, {tu + su, tv + sv}, {tu + su, tv}};
                for (int k = 0; k < 4; k++) {
                    q[k][ua] = uFrom + uSign * uv[k][0] / ku;
                    q[k][va] = vFrom + vSign * uv[k][1] / kv;
                    q[k][wa] = plane;
                }
                float u0, v0, u1, v1;
                if (fit) {
                    u0 = sp.getU0();
                    v0 = sp.getV0();
                    u1 = sp.getU1();
                    v1 = sp.getV1();
                } else {
                    u0 = sp.getU(tu % 16);
                    v0 = sp.getV(tv % 16);
                    u1 = sp.getU(tu % 16 + su);
                    v1 = sp.getV(tv % 16 + sv);
                }
                quad(vc, m, n, nx, ny, nz, q[0][0], q[0][1], q[0][2], q[3][0], q[3][1], q[3][2], q[2][0], q[2][1], q[2][2],
                        q[1][0], q[1][1], q[1][2], u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
            }
        }
    }

    /** @param borrowed draw only the cubes worn with a player's skin (else everything but them) */
    private void draw(PoseStack pose, VertexConsumer vc, int light, int overlay, float r, float g, float b, float a, boolean borrowed) {
        if (body == null || genome == null || frames == null || frames.length != body.bones().size()) return;
        if (!borrowed && camo == null) {
            com.jams.relicforge.core.bake.BonedBody bb = ticket == null ? null : ticket.result;
            boolean baked = bakedDraw && bb != null && bb.source == body && bb.bones() == frames.length;
            com.jams.relicforge.core.perf.PerfProbe probe = com.jams.relicforge.core.perf.PerfProbe.CLIENT;
            if (probe.enabled()) probe.add(baked ? COUNT_BAKED : COUNT_CUBES, 1);
            if (baked) {
                drawBaked(bb, pose, vc, light, overlay, r, g, b, a);
                return;
            }
        }
        pose.pushPose();
        bodySpace(pose);

        List<BodyAssembly.Placed> bones = body.bones();
        Matrix4f base = pose.last().pose();
        Matrix3f baseNormal = pose.last().normal();
        int tint = genome.tint();
        float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
        if (thrall) {
            tr = ASH_R * (0.5f + 0.5f * tr);
            tg = ASH_G * (0.5f + 0.5f * tg);
            tb = ASH_B * (0.5f + 0.5f * tb);
        }
        long seed = genome.seed();
        // A Bloomed's clothes are dyed per body (core.infected.BloomDress): its inf_dye_* materials take these colours.
        DYES = com.jams.relicforge.core.infected.BloomBodies.bloomed(genome) ? com.jams.relicforge.core.infected.BloomDress.of(seed).dyes() : null;
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            if (p.cubes().isEmpty() || (blightHidden != null && i < blightHidden.length && blightHidden[i])) continue;
            Mat4 f = frames[i];
            Matrix3f n = new Matrix3f(baseNormal).mul(rotation(f));
            Matrix4f cm = new Matrix4f(base).mul(matrix(f)).scale(1, (float) p.stretch(), 1);
            int c = 0;
            if (camo != null) {
                float ca = (float) Math.max(0, Math.min(1, camoAlpha.applyAsDouble(i)));
                if (ca > 0.01f) {
                    for (BodyPart.Cube cube : p.cubes()) {
                        if (!FacsimileAtlas.special(cube.mat())) camoCube(vc, cm, n, cube, p.stretch(), light, overlay, camo, camoR, camoG, camoB, ca);
                    }
                }
                continue;
            }
            com.jams.relicforge.client.gore.FacsCarve.Carved carved = goreCarved.isEmpty() || borrowed ? null : goreCarved.get(i);
            if (carved != null)
                for (com.jams.relicforge.client.gore.FacsCarve.CQuad q : carved.quads()) carvedQuad(vc, cm, n, q, lit(q.mat(), light), overlay, r * tr, g * tg, b * tb, r, g, b, a);
            for (BodyPart.Cube cube : p.cubes()) {
                if (carved != null && c < carved.replaced().length && carved.replaced()[c]) {
                    c++;
                    continue;
                }
                boolean special = FacsimileAtlas.special(cube.mat());
                if (borrowed) {
                    if (special) playerCube(vc, cm, n, cube, p.stretch(), light, overlay);
                } else if (!special || (!wearing && cube.mat().equals("player_head"))) {
                    // (Bare, a borrowed head is skin; its hat layer only ever comes with a face.)
                    // (A glowing material, a lure's bulb or a bell's stinging cells, is drawn full-bright: it shines in the dark.)
                    int lit = cube.mat().equals("glow") ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
                    cube(skinMaterial, vc, cm, n, cube, p.stretch(), lit, overlay, r * tr, g * tg, b * tb, r, g, b, a, seed + i * 977L + c * 131L);
                }
                c++;
            }
        }
        if (!borrowed && camo == null) extrasAndMarks(vc, base, baseNormal, light, overlay, r * tr, g * tg, b * tb, r, g, b, a, seed);
        DYES = null;
        pose.popPose();
    }

    /** The vertex sink the baked path writes through (render thread only). */
    private static final class Sink implements com.jams.relicforge.core.crowd.BodyEmitter.VertexSink {
        VertexConsumer vc;

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            // One-call entity-format vertex (client.FastVertex).
            vc.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
        }
    }

    private static final Sink SINK = new Sink();
    private static final float[] BONE_M = new float[12], BONE_N = new float[9], BASE_M = new float[16], BASE_N = new float[9];

    /**
     * The body pass from the per-bone bake (horde rework W7): each bone's mesh turned by this frame's bone frame, the
     * same quads, texture rectangles, colours and lighting as the per-cube pass below (less faces hidden inside another
     * cube of the same bone). Wounds come from carved meshes converted once per wound state; the Blight's copies and
     * gore's stumps, which change with the fight, stay on the per-cube path. No allocation in steady state.
     */
    private void drawBaked(com.jams.relicforge.core.bake.BonedBody bb, PoseStack pose, VertexConsumer vc, int light, int overlay,
                           float r, float g, float b, float a) {
        pose.pushPose();
        bodySpace(pose);
        Matrix4f base = pose.last().pose();
        Matrix3f baseNormal = pose.last().normal();
        base.get(BASE_M);          // column major
        baseNormal.get(BASE_N);    // column major
        int tint = bb.tint;
        float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
        if (thrall) {
            tr = ASH_R * (0.5f + 0.5f * tr);
            tg = ASH_G * (0.5f + 0.5f * tg);
            tb = ASH_B * (0.5f + 0.5f * tb);
        }
        float sr = r * tr, sg = g * tg, sb = b * tb;
        com.jams.relicforge.core.bake.BakedMesh[] carved = goreCarved.isEmpty() ? null : ticket.carved(goreCarved);
        boolean cull = cullable(a);
        Sink sink = SINK;
        sink.vc = vc;
        int n = bb.bones();
        for (int i = 0; i < n; i++) {
            if (blightHidden != null && i < blightHidden.length && blightHidden[i]) continue;
            com.jams.relicforge.core.bake.BakedMesh m = carved != null && carved[i] != null ? carved[i] : bb.mesh[i];
            com.jams.relicforge.core.bake.BakedMesh bare = wearing ? com.jams.relicforge.core.bake.BakedMesh.EMPTY : bb.bare[i];
            if (m.quads == 0 && bare.quads == 0) continue;
            boneMatrix(frames[i]);
            com.jams.relicforge.core.bake.BonedEmitter.mesh(sink, m, BONE_M, BONE_N, light, overlay, r, g, b, a, sr, sg, sb, cull);
            if (bare.quads > 0)
                com.jams.relicforge.core.bake.BonedEmitter.mesh(sink, bare, BONE_M, BONE_N, light, overlay, r, g, b, a, sr, sg, sb, cull);
        }
        sink.vc = null;
        if (!blightExtras.isEmpty() || !goreMarks.isEmpty()) {
            // The fight's changing bits, per cube as before.
            long seed = genome.seed();
            DYES = com.jams.relicforge.core.infected.BloomBodies.bloomed(genome) ? com.jams.relicforge.core.infected.BloomDress.of(seed).dyes() : null;
            extrasAndMarks(vc, base, baseNormal, light, overlay, sr, sg, sb, r, g, b, a, seed);
            DYES = null;
        }
        pose.popPose();
    }

    /**
     * Whether quads facing away can be skipped this draw: an opaque body (a veiled, faint one shows its far side
     * through), a perspective view from outside it (not an inventory or the shader pack's shadow pass, which are
     * orthographic, nor a camera within reach of the body). The baked faces are closed boxes on an opaque atlas, so
     * a face turned away is always behind the body's own front; parity checked by tools/bone_bench.
     */
    private boolean cullable(float alpha) {
        if (alpha < 1 || com.jams.relicforge.client.ShaderPacks.inShadowPass()) return false;
        if (com.mojang.blaze3d.systems.RenderSystem.getVertexSorting() != com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN) return false;
        // The body's origin in view space (camera at 0): kept from culling when the camera could be inside it.
        float x = BASE_M[12], y = BASE_M[13], z = BASE_M[14];
        double reach = body.heightBlocks() + body.widthBlocks() + 1;
        return x * x + y * y + z * z > reach * reach;
    }

    /** BONE_M = base x frame (3x4 row major), BONE_N = baseNormal x the frame's turn, each axis back to unit length. */
    private static void boneMatrix(Mat4 f) {
        float[] bm = BASE_M, bn = BASE_N, m = BONE_M, nn = BONE_N;
        for (int c = 0; c < 4; c++) {
            float f0 = (float) f.get(0, c), f1 = (float) f.get(1, c), f2 = (float) f.get(2, c);
            for (int r = 0; r < 3; r++) {
                // JOML column major: element (row r, col k) at k * 4 + r.
                float v = bm[r] * f0 + bm[4 + r] * f1 + bm[8 + r] * f2;
                if (c == 3) v += bm[12 + r];
                m[r * 4 + c] = v;
            }
            if (c == 3) break;
            float l = (float) Math.sqrt(f0 * f0 + f1 * f1 + f2 * f2);
            if (l < 1e-9f) l = 1;
            f0 /= l;
            f1 /= l;
            f2 /= l;
            for (int r = 0; r < 3; r++) nn[r * 3 + c] = bn[r] * f0 + bn[3 + r] * f1 + bn[6 + r] * f2;
        }
    }

    private static int lit(String mat, int light) {
        return mat.equals("glow") ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
    }

    /** One carved wound quad (client.gore.FacsCarve), coloured as a cube face of its material would be. */
    private static void carvedQuad(VertexConsumer vc, Matrix4f m, Matrix3f n, com.jams.relicforge.client.gore.FacsCarve.CQuad q, int light, int overlay,
                                   float sr, float sg, float sb, float r, float g, float b, float a) {
        String mat = q.mat();
        boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
        float cr = skin ? sr : r, cg = skin ? sg : g, cb = skin ? sb : b;
        if (!skin && DYES != null) {
            int ds = com.jams.relicforge.core.infected.BloomDress.slot(mat);
            if (ds >= 0) {
                int d = DYES[ds];
                cr *= ((d >> 16) & 255) / 255f;
                cg *= ((d >> 8) & 255) / 255f;
                cb *= (d & 255) / 255f;
            }
        }
        cr *= q.shade();
        cg *= q.shade();
        cb *= q.shade();
        int ax = q.face() / 2;
        float sign = (q.face() & 1) == 1 ? 1 : -1;
        float[] p = q.pos(), uv = q.uv();
        com.jams.relicforge.client.FastVertex.normal(n, ax == 0 ? sign : 0, ax == 1 ? sign : 0, ax == 2 ? sign : 0);
        float tx = com.jams.relicforge.client.FastVertex.nx(), ty = com.jams.relicforge.client.FastVertex.ny(), tz = com.jams.relicforge.client.FastVertex.nz();
        for (int k = 0; k < 4; k++)
            com.jams.relicforge.client.FastVertex.put(vc, m, p[k * 3], p[k * 3 + 1], p[k * 3 + 2], cr, cg, cb, a, uv[k * 2], uv[k * 2 + 1], overlay, light, tx, ty, tz);
    }

    /** The Blight's copied cubes and gore's stumps, per cube, on this frame's bone frames (inside bodySpace; DYES set). */
    private void extrasAndMarks(VertexConsumer vc, Matrix4f base, Matrix3f baseNormal, int light, int overlay,
                                float sr, float sg, float sb, float r, float g, float b, float a, long seed) {
        // Hundreds of boxes, three passes a frame: the matrices are reused rather than made anew for each.
        Matrix4f cm = SCRATCH_M, f = SCRATCH_F;
        Matrix3f n = SCRATCH_N;
        Mat4 last = null;
        for (int k = 0; k < blightExtras.size(); k++) {
            com.jams.relicforge.core.blight.FacsimileBlight.Extra x = blightExtras.get(k);
            if (x.frame() != last) { // a copied bone's cubes share one frame
                last = x.frame();
                into(last, f);
                cm.set(base).mul(f);
                n.set(baseNormal).mul(rotationInto(last, SCRATCH_R));
            }
            cube(skinMaterial, vc, cm, n, x.cube(), x.stretch(), light, overlay, sr, sg, sb, r, g, b, a, seed + x.salt());
        }
        List<BodyAssembly.Placed> bones = body.bones();
        for (int k = 0; k < goreMarks.size(); k++) {
            com.jams.relicforge.client.gore.ClientGore.FacsMark gm = goreMarks.get(k);
            if (gm.bone() >= frames.length) continue;
            Mat4 gf = frames[gm.bone()];
            double st = bones.get(gm.bone()).stretch();
            into(gf, f);
            cm.set(base).mul(f).scale(1, (float) st, 1);
            n.set(baseNormal).mul(rotationInto(gf, SCRATCH_R));
            cube(skinMaterial, vc, cm, n, gm.cube(), st, light, overlay, sr, sg, sb, r, g, b, a, seed + gm.bone() * 53L);
        }
    }

    /** The dye colours of the body being drawn (by BloomDress slot), or null: only set inside draw (render thread). */
    @javax.annotation.Nullable
    private static int[] DYES;

    private static final Matrix4f SCRATCH_M = new Matrix4f(), SCRATCH_F = new Matrix4f();
    private static final Matrix3f SCRATCH_N = new Matrix3f(), SCRATCH_R = new Matrix3f();

    /** A core frame into a JOML matrix, without making one. */
    private static void into(Mat4 f, Matrix4f out) {
        out.set((float) f.get(0, 0), (float) f.get(1, 0), (float) f.get(2, 0), 0f,
                (float) f.get(0, 1), (float) f.get(1, 1), (float) f.get(2, 1), 0f,
                (float) f.get(0, 2), (float) f.get(1, 2), (float) f.get(2, 2), 0f,
                (float) f.get(0, 3), (float) f.get(1, 3), (float) f.get(2, 3), 1f);
    }

    /** A core frame (row major) as a JOML matrix (column major). */
    public static Matrix4f matrix(Mat4 f) {
        return new Matrix4f(
                (float) f.get(0, 0), (float) f.get(1, 0), (float) f.get(2, 0), 0f,
                (float) f.get(0, 1), (float) f.get(1, 1), (float) f.get(2, 1), 0f,
                (float) f.get(0, 2), (float) f.get(1, 2), (float) f.get(2, 2), 0f,
                (float) f.get(0, 3), (float) f.get(1, 3), (float) f.get(2, 3), 1f);
    }

    /** The turn part of a frame, for normals: a frame may be stretched or swollen, so each axis is scaled back to unit length. */
    /** {@link #rotation} into {@code out}, without making one. */
    private static Matrix3f rotationInto(Mat4 f, Matrix3f out) {
        for (int col = 0; col < 3; col++) {
            double x = f.get(0, col), y = f.get(1, col), z = f.get(2, col);
            double l = Math.sqrt(x * x + y * y + z * z);
            if (l < 1e-9) l = 1;
            out.set(col, 0, (float) (x / l));
            out.set(col, 1, (float) (y / l));
            out.set(col, 2, (float) (z / l));
        }
        return out;
    }

    public static Matrix3f rotation(Mat4 f) {
        float[] c = new float[9];
        for (int col = 0; col < 3; col++) {
            double x = f.get(0, col), y = f.get(1, col), z = f.get(2, col);
            double l = Math.sqrt(x * x + y * y + z * z);
            if (l < 1e-9) l = 1;
            c[col * 3] = (float) (x / l);
            c[col * 3 + 1] = (float) (y / l);
            c[col * 3 + 2] = (float) (z / l);
        }
        return new Matrix3f(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8]);
    }

    private static final String[] FACES = {"north", "south", "west", "east", "up", "down"};

    /**
     * One cube of a body (rf122: shared with the grafts a metamorph relic grows, client.shape.GraftDraw). Skin faces take
     * {@code skinMaterial} tinted {@code (sr, sg, sb)}; others their own material in {@code (r, g, b)}.
     */
    public static void cube(String skinMaterial, VertexConsumer vc, Matrix4f m, Matrix3f n, BodyPart.Cube c, double stretch, int light, int overlay,
                            float sr, float sg, float sb, float r, float g, float b, float a, long salt) {
        float x0 = (float) c.from()[0], y0 = (float) c.from()[1], z0 = (float) c.from()[2];
        float x1 = (float) c.to()[0], y1 = (float) c.to()[1], z1 = (float) c.to()[2];
        float dx = x1 - x0, dy = (float) ((y1 - y0) * stretch), dz = z1 - z0;
        boolean textured = c.textured();
        for (int f = 0; f < 6; f++) {
            String face = FACES[f];
            // (A face in a block texture is drawn by the fixture pass instead, from the block atlas.)
            if (textured && c.texOf(face) != null) continue;
            String mat = c.faces().getOrDefault(face, c.mat());
            boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
            float w, h;
            switch (f) {
                case 0, 1 -> { w = dx; h = dy; }
                case 2, 3 -> { w = dz; h = dy; }
                default -> { w = dx; h = dz; }
            }
            float[] uvr = com.jams.relicforge.core.facsimile.FaceUv.rect(com.jams.relicforge.core.facsimile.FaceUv.region(skinMaterial, mat), f, w, h, salt);
            float u0 = uvr[0], v0 = uvr[1], u1 = uvr[2], v1 = uvr[3];
            float cr = skin ? sr : r, cg = skin ? sg : g, cb = skin ? sb : b;
            if (!skin && DYES != null) {
                int ds = com.jams.relicforge.core.infected.BloomDress.slot(mat);
                if (ds >= 0) {
                    int d = DYES[ds];
                    cr *= ((d >> 16) & 255) / 255f;
                    cg *= ((d >> 8) & 255) / 255f;
                    cb *= (d & 255) / 255f;
                }
            }
            // Corners TL, TR, BR, BL as seen from outside the face (texture top-left first).
            switch (f) {
                case 0 -> quad(vc, m, n, 0, 0, -1, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0, u0, v0, u1, v1, cr, cg, cb, a, light, overlay);
                case 1 -> quad(vc, m, n, 0, 0, 1, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1, u0, v0, u1, v1, cr, cg, cb, a, light, overlay);
                case 2 -> quad(vc, m, n, -1, 0, 0, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, u0, v0, u1, v1, cr, cg, cb, a, light, overlay);
                case 3 -> quad(vc, m, n, 1, 0, 0, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, cr, cg, cb, a, light, overlay);
                case 4 -> quad(vc, m, n, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, cr, cg, cb, a, light, overlay);
                default -> quad(vc, m, n, 0, -1, 0, x1, y0, z0, x0, y0, z0, x0, y0, z1, x1, y0, z1, u0, v0, u1, v1, cr, cg, cb, a, light, overlay);
            }
        }
    }

    /**
     * A cube's skin faces in a block sprite, tiled a block's 16 pixels to the sprite (split into tiles where a face is
     * bigger), so the camouflage reads at the block's own scale. Faces of another material are skipped.
     */
    private static void camoCube(VertexConsumer vc, Matrix4f m, Matrix3f n, BodyPart.Cube c, double stretch, int light, int overlay,
                                 TextureAtlasSprite sp, float r, float g, float b, float a) {
        float[] lo = {(float) c.from()[0], (float) (c.from()[1] * stretch), (float) c.from()[2]};
        float[] hi = {(float) c.to()[0], (float) (c.to()[1] * stretch), (float) c.to()[2]};
        // Inflated a hair so it sits over the skin rather than fighting it.
        for (int k = 0; k < 3; k++) {
            lo[k] -= 0.02f;
            hi[k] += 0.02f;
        }
        for (int f = 0; f < 6; f++) {
            String mat = c.faces().getOrDefault(FACES[f], c.mat());
            if (!(mat.equals("skin") || !FacsimileAtlas.has(mat)) || c.texOf(FACES[f]) != null) continue;
            // The face's own u (across) and v (down) axes, as in cube(): which corner is the texture's top left.
            int ua, va;
            float uFrom, vFrom, uSign, vSign;
            switch (f) {
                case 0 -> { ua = 0; va = 1; uFrom = hi[0]; uSign = -1; vFrom = hi[1]; vSign = -1; }
                case 1 -> { ua = 0; va = 1; uFrom = lo[0]; uSign = 1; vFrom = hi[1]; vSign = -1; }
                case 2 -> { ua = 2; va = 1; uFrom = lo[2]; uSign = 1; vFrom = hi[1]; vSign = -1; }
                case 3 -> { ua = 2; va = 1; uFrom = hi[2]; uSign = -1; vFrom = hi[1]; vSign = -1; }
                case 4 -> { ua = 0; va = 2; uFrom = lo[0]; uSign = 1; vFrom = lo[2]; vSign = 1; }
                default -> { ua = 0; va = 2; uFrom = hi[0]; uSign = -1; vFrom = lo[2]; vSign = 1; }
            }
            int wa = 3 - ua - va;
            float w = hi[ua] - lo[ua], h = hi[va] - lo[va];
            float plane = switch (f) {
                case 0 -> lo[2];
                case 1 -> hi[2];
                case 2 -> lo[0];
                case 3 -> hi[0];
                case 4 -> hi[1];
                default -> lo[1];
            };
            float nx = f == 2 ? -1 : f == 3 ? 1 : 0, ny = f == 4 ? 1 : f == 5 ? -1 : 0, nz = f == 0 ? -1 : f == 1 ? 1 : 0;
            for (float tu = 0; tu < w - 1e-4f; tu += 16) {
                float su = Math.min(16, w - tu);
                for (float tv = 0; tv < h - 1e-4f; tv += 16) {
                    float sv = Math.min(16, h - tv);
                    float[][] q = new float[4][3];
                    float[][] uv = {{tu, tv}, {tu, tv + sv}, {tu + su, tv + sv}, {tu + su, tv}};
                    for (int k = 0; k < 4; k++) {
                        q[k][ua] = uFrom + uSign * uv[k][0];
                        q[k][va] = vFrom + vSign * uv[k][1];
                        q[k][wa] = plane;
                    }
                    // Where on the sprite: the face's own offset, so neighbouring tiles carry on the pattern.
                    float u0 = sp.getU(tu % 16), v0 = sp.getV(tv % 16), u1 = sp.getU(tu % 16 + su), v1 = sp.getV(tv % 16 + sv);
                    // quad() takes TL, TR, BR, BL and lays u0..u1 across, v0..v1 down.
                    quad(vc, m, n, nx, ny, nz, q[0][0], q[0][1], q[0][2], q[3][0], q[3][1], q[3][2], q[2][0], q[2][1], q[2][2],
                            q[1][0], q[1][1], q[1][2], u0, v0, u1, v1, r, g, b, a, light, overlay);
                }
            }
        }
    }

    /**
     * A cube drawn with a player's skin (64 by 64): a head from its head, a hat from its hat layer.
     * Faces as on a player: front ahead (-Z), its left on -X.
     */
    private static void playerCube(VertexConsumer vc, Matrix4f m, Matrix3f n, BodyPart.Cube c, double stretch, int light, int overlay) {
        float x0 = (float) c.from()[0], y0 = (float) c.from()[1], z0 = (float) c.from()[2];
        float x1 = (float) c.to()[0], y1 = (float) c.to()[1], z1 = (float) c.to()[2];
        float du = c.mat().equals("player_hat") ? 32 : 0;
        // {u, v} of each face's 8 by 8 square on the skin: front, back, left (-X), right (+X), top, bottom.
        float[][] at = {{8, 8}, {24, 8}, {16, 8}, {0, 8}, {8, 0}, {16, 0}};
        for (int f = 0; f < 6; f++) {
            float u0 = (at[f][0] + du) / 64f, v0 = at[f][1] / 64f, u1 = u0 + 8 / 64f, v1 = v0 + 8 / 64f;
            if (f == 5) {
                // A skin's bottom square is stored upside down.
                float t = v0;
                v0 = v1;
                v1 = t;
            }
            switch (f) {
                case 0 -> quad(vc, m, n, 0, 0, -1, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0, u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
                case 1 -> quad(vc, m, n, 0, 0, 1, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1, u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
                case 2 -> quad(vc, m, n, -1, 0, 0, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
                case 3 -> quad(vc, m, n, 1, 0, 0, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
                case 4 -> quad(vc, m, n, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
                default -> quad(vc, m, n, 0, -1, 0, x1, y0, z0, x0, y0, z0, x0, y0, z1, x1, y0, z1, u0, v0, u1, v1, 1, 1, 1, 1, light, overlay);
            }
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float v0, float u1, float v1, float r, float g, float b, float a, int light, int overlay) {
        // One-call vertices (client.FastVertex): the chained writes were most of a crowd's render cost.
        com.jams.relicforge.client.FastVertex.normal(n, nx, ny, nz);
        float tx = com.jams.relicforge.client.FastVertex.nx(), ty = com.jams.relicforge.client.FastVertex.ny(), tz = com.jams.relicforge.client.FastVertex.nz();
        com.jams.relicforge.client.FastVertex.put(vc, m, ax, ay, az, r, g, b, a, u0, v0, overlay, light, tx, ty, tz);
        com.jams.relicforge.client.FastVertex.put(vc, m, dx, dy, dz, r, g, b, a, u0, v1, overlay, light, tx, ty, tz);
        com.jams.relicforge.client.FastVertex.put(vc, m, cx, cy, cz, r, g, b, a, u1, v1, overlay, light, tx, ty, tz);
        com.jams.relicforge.client.FastVertex.put(vc, m, bx, by, bz, r, g, b, a, u1, v0, overlay, light, tx, ty, tz);
    }
}
