package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.client.facsimile.FacsimileModel;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.entity.Leviathan;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the Leviathan (Abyss step 5): its one assembled body, each link's bones moved off the straight body onto its own
 * place along the path its head swam ({@link LeviathanBody#linkFrames}), a swim wave running down it, its jaw dropping
 * on a lunge, each link lit by the water it's in, and the building lodged in it (its fixtures) in block textures, the
 * EXIT sign over its head full-bright.
 */
public class LeviathanRenderer extends EntityRenderer<Leviathan> {
    private static final String[] FACES = {"north", "south", "west", "east", "up", "down"};

    /** Its body assembled, by genome (a few at most are ever about). */
    private final Map<String, Built> built = new HashMap<>();
    private final Map<String, ResourceLocation> textures = new HashMap<>();

    private record Built(BodyAssembly.Assembled body, LeviathanBody.Shape shape, String skin) {}

    public LeviathanRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    private Built built(Leviathan lv) {
        BodyGenome g = lv.genome();
        if (g == null) return null;
        String key = g.toJson();
        Built b = built.get(key);
        if (b != null) return b;
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return null;
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
        if (built.size() > 8) built.clear();
        b = new Built(body, LeviathanBody.shape(body, g.segments()), skin);
        built.put(key, b);
        return b;
    }

    @Override
    public void render(Leviathan lv, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        Built b = built(lv);
        double[] now = lv.chain().save(), before = lv.chainBefore();
        if (b == null || before == null || before.length != now.length || b.shape().links() * 3 != now.length) return;
        int n = b.shape().links();
        // Each link's middle between last tick and this, measured from where the game is drawing it (its head, lerped).
        double ex = Mth.lerp(partial, lv.xo, lv.getX()), ey = Mth.lerp(partial, lv.yo, lv.getY()), ez = Mth.lerp(partial, lv.zo, lv.getZ());
        double[] pts = new double[now.length];
        int[] light = new int[n];
        for (int s = 0; s < n; s++) {
            double x = Mth.lerp(partial, before[s * 3], now[s * 3]), y = Mth.lerp(partial, before[s * 3 + 1], now[s * 3 + 1]),
                    z = Mth.lerp(partial, before[s * 3 + 2], now[s * 3 + 2]);
            pts[s * 3] = x - ex;
            pts[s * 3 + 1] = y - ey;
            pts[s * 3 + 2] = z - ez;
            light[s] = LevelRenderer.getLightColor(lv.level(), BlockPos.containing(x, y, z));
        }
        double phase = lv.swum(partial) * 0.22 + (lv.tickCount + partial) * 0.04;
        Mat4[] links = LeviathanBody.linkFrames(b.shape(), pts, phase, LeviathanBody.SWAY);
        Mat4[] rest = LeviathanBody.jawFrames(b.body(), b.shape(), lv.mouth(partial));
        int overlay = LivingEntityRenderer.getOverlayCoords(lv, 0);
        BodyGenome g = lv.genome();
        int tint = g.tint();
        float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
        List<BodyAssembly.Placed> bones = b.body().bones();
        int[] link = b.shape().link();
        Matrix4f base = pose.last().pose();
        Matrix3f baseNormal = pose.last().normal();
        Matrix4f[] cms = new Matrix4f[bones.size()];
        Matrix3f[] ns = new Matrix3f[bones.size()];
        for (int i = 0; i < bones.size(); i++) {
            if (bones.get(i).cubes().isEmpty()) continue;
            Mat4 f = links[link[i]].mul(rest[i]);
            cms[i] = new Matrix4f(base).mul(FacsimileModel.matrix(f)).scale(1, (float) bones.get(i).stretch(), 1);
            ns[i] = new Matrix3f(baseNormal).mul(FacsimileModel.rotation(f));
        }
        // Its flesh (one pass, the Facsimile atlas), then what's lodged in it (another, the block atlas).
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(FacsimileRenderer.TEXTURE));
        long seed = g.seed();
        for (int i = 0; i < bones.size(); i++) {
            if (cms[i] == null) continue;
            BodyAssembly.Placed p = bones.get(i);
            int c = 0;
            for (BodyPart.Cube cube : p.cubes()) {
                if (!FacsimileAtlas.special(cube.mat())) {
                    int lit = cube.mat().equals("glow") ? LightTexture.FULL_BRIGHT : light[link[i]];
                    FacsimileModel.cube(b.skin(), vc, cms[i], ns[i], cube, p.stretch(), lit, overlay, tr, tg, tb, 1, 1, 1, 1, seed + i * 977L + c * 131L);
                }
                c++;
            }
        }
        TextureAtlas atlas = net.minecraft.client.Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer fx = null;
        for (int i = 0; i < bones.size(); i++) {
            if (cms[i] == null) continue;
            BodyAssembly.Placed p = bones.get(i);
            for (BodyPart.Cube cube : p.cubes()) {
                if (!cube.textured()) continue;
                if (fx == null) fx = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
                for (int f = 0; f < 6; f++) {
                    String tex = cube.texOf(FACES[f]);
                    if (tex == null) continue;
                    ResourceLocation rl = textures.computeIfAbsent(tex, ResourceLocation::tryParse);
                    if (rl == null) continue;
                    TextureAtlasSprite sp = atlas.getSprite(rl);
                    int lit = cube.glow().contains(FACES[f]) ? LightTexture.FULL_BRIGHT : light[link[i]];
                    FacsimileModel.blockFace(fx, cms[i], ns[i], cube, f, p.stretch(), cube.fit().contains(FACES[f]), sp, lit, overlay);
                }
            }
        }
        super.render(lv, yaw, partial, pose, buffers, packedLight);
    }

    @Override
    protected boolean shouldShowName(Leviathan lv) {
        return false;   // (its name is on its boss bar)
    }

    @Override
    public ResourceLocation getTextureLocation(Leviathan lv) {
        return FacsimileRenderer.TEXTURE;
    }
}
