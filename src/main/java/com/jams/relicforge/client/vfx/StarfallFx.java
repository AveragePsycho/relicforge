package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.ShellShape;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Starfall on the client (rf124, rank.Starfall). The mark: a ring burning on the ground the size of the
 * blast and a star in the sky over it, brightening. The fall: a tumbling clump of the relic's own material
 * (real block models, lit from inside) crossing the sky, shedding smoke and embers and bending the air
 * round it. The impact: the ground the crater takes is thrown as physical rubble with the meteor's broken
 * shell, the ground heaves, the air bends outward, a column of smoke stands up and the view shakes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class StarfallFx {
    private StarfallFx() {}

    record Mark(Fx f, Vec3 at, Vec3 star, float crater, long born, long lands) {}

    record Meteor(Fx f, Vec3 from, Vec3 to, float size, long born, int ticks, BlockState material, List<Vector3f> lumps,
                  Vector3f axis) {
        Vec3 at(float now) {
            float t = Math.min(1f, Math.max(0f, (now - born) / ticks));
            // Falls faster as it comes: eased in.
            float e = t * t * (0.6f + 0.4f * t);
            return from.lerp(to, e);
        }
    }

    private static final List<Mark> MARKS = new ArrayList<>();
    private static final List<Meteor> METEORS = new ArrayList<>();

    /** The block a relic's meteor is made of: its barrier material, or a solid stand-in for the glassy ones. */
    static BlockState material(List<String> elements) {
        String e = elements.isEmpty() ? "" : ElementBook.base(elements.get(0));
        String id = switch (e) {
            case "ice" -> "minecraft:packed_ice";
            case "water" -> "minecraft:dark_prismarine";
            case "corrosive" -> "minecraft:moss_block";
            case "force" -> "minecraft:smooth_quartz";
            case "spatial" -> "minecraft:purpur_block";
            case "blood" -> "minecraft:nether_wart_block";
            default -> ShellShape.material(e).block();
        };
        if (id.isEmpty()) id = "minecraft:basalt";
        return BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(id)).orElse(Blocks.BASALT).defaultBlockState();
    }

    static void mark(Fx f, Vec3 at, Vec3 star, float crater, int ticks) {
        long now = f.level.getGameTime();
        MARKS.add(new Mark(f, at, star, crater, now, now + ticks));
        WorldFx.edge(at, crater * 2.2f, f.primary(), ticks);
        WorldFx.groundGlow(at, crater * 1.2f, f.highlight(), ticks);
        f.sound(() -> SoundEvents.BEACON_AMBIENT, at, 1.2f, 0.5f);
    }

    static void fall(Fx f, Vec3 from, Vec3 to, float crater, int ticks) {
        long now = f.level.getGameTime();
        float size = 0.9f + crater * 0.35f;
        List<Vector3f> lumps = new ArrayList<>();
        int n = 10 + Math.round(crater * 3);
        for (int i = 0; i < n; i++) {
            Vector3f d = new Vector3f((float) RANDOM.nextGaussian(), (float) RANDOM.nextGaussian(), (float) RANDOM.nextGaussian()).normalize();
            lumps.add(d.mul(size * (0.35f + 0.65f * (float) Math.cbrt(RANDOM.nextFloat()))));
        }
        Vector3f axis = new Vector3f((float) RANDOM.nextGaussian(), (float) RANDOM.nextGaussian(), (float) RANDOM.nextGaussian()).normalize();
        Meteor m = new Meteor(f, from, to, size, now, Math.max(1, ticks), material(f.elements), lumps, axis);
        METEORS.add(m);
        AirDistortion.lens(() -> {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null || !METEORS.contains(m)) return null;
            return m.at(level.getGameTime() + Minecraft.getInstance().getFrameTime());
        }, size * 2.2f, 0.8f);
        f.sound(() -> SoundEvents.FIRECHARGE_USE, from.lerp(to, 0.5), 3f, 0.4f);
    }

    static void impact(Fx f, Vec3 at, float crater) {
        ClientLevel level = f.level;
        MARKS.removeIf(m -> m.at.distanceToSqr(at) < 1);
        METEORS.removeIf(m -> m.to.distanceToSqr(at) < 1);
        // The ground the crater takes, flung up and out (read now: the server takes it after this arrives).
        if (ClientConfig.physicalVfx()) {
            Vec3 centre = at.add(0, crater * 0.45, 0);
            BlockPos c = BlockPos.containing(centre);
            int r = (int) crater + 1, thrown = 0, cap = 70;
            List<BlockPos> cells = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -r - 1, -r), c.offset(r, r, r))) {
                if (Vec3.atCenterOf(pos).distanceTo(centre) <= crater + 0.35 && !level.getBlockState(pos).isAir()) cells.add(pos.immutable());
            }
            java.util.Collections.shuffle(cells, new java.util.Random(RANDOM.nextLong()));
            for (BlockPos pos : cells) {
                if (thrown++ >= cap) break;
                BlockState s = level.getBlockState(pos);
                Vec3 p = Vec3.atCenterOf(pos);
                Vec3 out = p.subtract(at).multiply(1, 0, 1);
                out = out.lengthSqr() < 1e-4 ? new Vec3(jitter(1), 0, jitter(1)) : out.normalize();
                double speed = 0.35 + RANDOM.nextDouble() * 0.45;
                Vec3 v = out.scale(speed).add(0, 0.45 + RANDOM.nextDouble() * 0.6, 0);
                Rubble.throwChunk(level, s, pos, p, v, 0.22f + RANDOM.nextFloat() * 0.3f, 60 + RANDOM.nextInt(80));
            }
            BlockState shell = material(f.elements);
            for (int i = 0; i < 18 + crater * 4; i++) {
                Vec3 v = new Vec3(jitter(0.9), 0.5 + RANDOM.nextDouble() * 0.7, jitter(0.9));
                Rubble.throwChunk(level, shell, BlockPos.containing(at), at.add(0, 0.6, 0), v, 0.3f + RANDOM.nextFloat() * 0.35f,
                        120 + RANDOM.nextInt(100));
            }
            Heave.start(level, at, crater * 2.4f, 0.9f);
        }
        AirDistortion.wave(at, crater * 3.2f, 1.0f, true);
        WorldFx.flash(at, crater * 1.6f, f.highlight(), 9);
        WorldFx.shockwave(at, crater * 2.2f, f.primary(), 14);
        ScreenFx.impact(at, f.highlight(), 1.0f, 64);
        ScreenFx.shake(1.0f, 22);
        // A column of smoke and dust standing up out of the hole, and embers for a hot meteor.
        int dust = ColorMath.mix(f.secondary(), 0x5A5048, 0.6f);
        for (int i = 0; i < f.count(40 + crater * 10); i++) {
            double h = RANDOM.nextDouble();
            f.smoke(dust, 5f + RANDOM.nextFloat() * 4f, 0.55f, 50 + RANDOM.nextInt(50))
                    .setMotion(jitter(0.08), 0.12 + h * 0.25, jitter(0.08))
                    .spawn(level, at.x + jitter(crater), at.y + 0.5, at.z + jitter(crater));
        }
        for (int i = 0; i < f.count(30); i++) {
            f.debris(f.look(), 1.2f, 30 + RANDOM.nextInt(20)).setMotion(jitter(0.7), 0.4 + RANDOM.nextDouble() * 0.6, jitter(0.7))
                    .spawn(level, at.x, at.y + 0.5, at.z);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            MARKS.clear();
            METEORS.clear();
            return;
        }
        long now = level.getGameTime();
        MARKS.removeIf(m -> now > m.lands + 5);
        for (Mark m : MARKS) {
            // The star: a point of light that swells as it comes.
            float t = Math.min(1f, (now - m.born) / (float) Math.max(1, m.lands - m.born));
            WorldFx.flash(m.star, 1.2f + 5f * t * t, ColorMath.mix(m.f.highlight(), 0xFFFFFF, 0.5f), 2);
            if (now % 4 == 0) {
                double ang = RANDOM.nextDouble() * Math.PI * 2;
                double rr = m.crater * 2.2;
                m.f.accent(m.f.look()).setMotion(0, 0.04, 0)
                        .spawn(level, m.at.x + Math.cos(ang) * rr, m.at.y + 0.1, m.at.z + Math.sin(ang) * rr);
            }
        }
        Iterator<Meteor> it = METEORS.iterator();
        while (it.hasNext()) {
            Meteor m = it.next();
            if (now > m.born + m.ticks + 4) {
                it.remove();
                continue;
            }
            Vec3 p = m.at(now);
            Fx f = m.f;
            int trail = ColorMath.mix(f.secondary(), 0x2A2420, 0.5f);
            for (int i = 0; i < f.count(6); i++) {
                f.smoke(trail, 3.5f + RANDOM.nextFloat() * 2f, 0.6f, 40 + RANDOM.nextInt(30)).setMotion(jitter(0.03), jitter(0.03), jitter(0.03))
                        .spawn(level, p.x + jitter(m.size), p.y + jitter(m.size), p.z + jitter(m.size));
            }
            for (int i = 0; i < f.count(4); i++) {
                f.debris(f.look(), 0.8f, 20).setMotion(jitter(0.15), 0.05, jitter(0.15)).spawn(level, p.x, p.y, p.z);
            }
            WorldFx.flash(p, m.size * 2.4f, f.highlight(), 2);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || METEORS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        for (Meteor m : METEORS) {
            Vec3 p = m.at(now);
            float spin = (now - m.born) * 0.35f;
            for (Vector3f lump : m.lumps) {
                stack.pushPose();
                stack.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
                stack.mulPose(new Quaternionf().rotateAxis(spin, m.axis));
                stack.translate(lump.x, lump.y, lump.z);
                float s = 0.75f + 0.25f * (lump.length() / m.size);
                stack.scale(s, s, s);
                stack.mulPose(new Quaternionf().rotateXYZ(lump.x * 3, lump.y * 3, lump.z * 3));
                stack.translate(-0.5, -0.5, -0.5);
                mc.getBlockRenderer().renderSingleBlock(m.material, stack, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                stack.popPose();
            }
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            MARKS.clear();
            METEORS.clear();
        }
    }
}
