package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rank.ArmouryCalamity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Armoury of Ages on the client (rf124). Weapons in flight are drawn by {@link RelicProjectileRenderer}
 * as the conjured weapon itself ({@link #draw}); here, one that struck the ground stands lodged in it at
 * the angle it came in, then crumbles into its element; one that struck a creature breaks on it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ArmouryFx {
    private ArmouryFx() {}

    static final int LODGE_TICKS = 50;

    record Lodged(Fx f, Vec3 at, Vec3 dir, String form, long born) {}

    private static final List<Lodged> LODGED = new ArrayList<>();
    /** One weapon stack per (relic, form), so each is built once. */
    private static final Map<String, ItemStack> STACKS = new HashMap<>();

    /** The conjured weapon of {@code form} for this relic, as an item to draw (it carries the relic's colours). */
    static ItemStack stack(RelicGenome g, String form) {
        return STACKS.computeIfAbsent(g.seed() + ":" + form, k -> {
            if (STACKS.size() > 256) STACKS.clear();
            return ConjuredItem.create(ModItems.conjured(form), g, new UUID(0, 0), 0, Integer.MAX_VALUE / 2, 1.0, 1);
        });
    }

    /**
     * Points a weapon's model along {@code dir}. The conjured weapons are modelled upright, pommel to point up +y
     * (only their hand display transforms lay them on the sword diagonal), and drawn here with no display
     * transform, so +y is the axis to turn onto the heading.
     */
    static Quaternionf along(Vec3 dir) {
        return new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f((float) dir.x, (float) dir.y, (float) dir.z).normalize());
    }

    /** Draws a weapon at the pose's origin pointing along {@code dir}, turning about it by {@code spin}. */
    static void draw(PoseStack stack, MultiBufferSource buffers, ItemStack item, Vec3 dir, float spin, int light, ClientLevel level) {
        draw(stack, buffers, item, dir, spin, 1.5f, light, level);
    }

    /** As {@link #draw}, at {@code scale} (1 = the model's own size, a block per 16 model units). */
    static void draw(PoseStack stack, MultiBufferSource buffers, ItemStack item, Vec3 dir, float spin, float scale, int light, ClientLevel level) {
        stack.pushPose();
        Vector3f axis = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z).normalize();
        stack.mulPose(new Quaternionf().rotateAxis(spin, axis));
        stack.mulPose(along(dir));
        stack.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(item, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, stack, buffers,
                level, 0);
        stack.popPose();
    }

    static boolean spins(String form) {
        return switch (form) {
            case "chakram", "greataxe", "hammer", "mace", "scythe", "shield", "staff" -> true;
            default -> false;
        };
    }

    static void lodge(Fx f, Vec3 at, Vec3 motion, int formIndex, boolean creature) {
        String form = formIndex >= 0 && formIndex < ArmouryCalamity.WEAPON_FORMS.size() ? ArmouryCalamity.WEAPON_FORMS.get(formIndex) : "blade";
        Vec3 dir = motion.lengthSqr() < 1e-6 ? new Vec3(0, -1, 0) : motion.normalize();
        if (creature) {
            breakUp(f, at, dir);
            return;
        }
        LODGED.add(new Lodged(f, at.subtract(dir.scale(0.35)), dir, form, f.level.getGameTime()));
        BlockPos below = BlockPos.containing(at.add(dir.scale(0.2)));
        var ground = f.level.getBlockState(below);
        if (!ground.isAir()) {
            for (int i = 0; i < 4; i++) {
                Rubble.throwChunk(f.level, ground, below, at, new Vec3(jitter(0.25), 0.2 + RANDOM.nextDouble() * 0.2, jitter(0.25)),
                        0.1f + RANDOM.nextFloat() * 0.1f, 40);
            }
        }
        f.sound(() -> SoundEvents.TRIDENT_HIT_GROUND, at, 0.7f, 0.8f);
    }

    private static void breakUp(Fx f, Vec3 at, Vec3 dir) {
        for (int i = 0; i < f.count(8); i++) {
            f.debris(f.look(), 0.9f, 16 + RANDOM.nextInt(10)).setMotion(-dir.x * 0.2 + jitter(0.25), 0.15 + RANDOM.nextDouble() * 0.2,
                    -dir.z * 0.2 + jitter(0.25)).spawn(f.level, at.x, at.y, at.z);
        }
        WorldFx.flash(at, 0.6f, f.highlight(), 3);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LODGED.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            LODGED.clear();
            return;
        }
        long now = level.getGameTime();
        LODGED.removeIf(l -> {
            if (now - l.born < LODGE_TICKS) return false;
            Vec3 mid = l.at.subtract(l.dir.scale(0.5));
            for (int i = 0; i < l.f.count(6); i++) {
                l.f.body(l.f.look(), 0.6f, 14).setMotion(jitter(0.03), 0.03, jitter(0.03)).spawn(level, mid.x + jitter(0.3), mid.y + jitter(0.3), mid.z + jitter(0.3));
            }
            l.f.sound(() -> SoundEvents.AMETHYST_BLOCK_BREAK, mid, 0.35f, 1.4f);
            return true;
        });
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || LODGED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Lodged l : LODGED) {
            RelicGenome g = genomeOf(l.f);
            if (g == null) continue;
            stack.pushPose();
            // Drawn with its handle end back along the way it came, its point in the ground.
            Vec3 c = l.at.subtract(l.dir.scale(0.45));
            stack.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(c));
            draw(stack, buffers, stack(g, l.form), l.dir, 0, light, level);
            stack.popPose();
        }
        buffers.endBatch();
    }

    /** A stand-in genome for drawing: the Fx knows the relic's seed, elements and rarity, which is all the colours need. */
    private static RelicGenome genomeOf(Fx f) {
        try {
            return new RelicGenome(f.seed, com.jams.relicforge.core.relic.Rarity.values()[Math.max(0, Math.min(4, f.rarity))], 1, 1.0,
                    f.delivery, List.of(), List.of(), List.of(), f.elements, List.of(), List.of(), "");
        } catch (RuntimeException e) {
            return null;
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            LODGED.clear();
            STACKS.clear();
        }
    }
}
