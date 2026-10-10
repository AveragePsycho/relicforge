package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightSpecimenBlockEntity;
import com.jams.relicforge.core.blight.Strain;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A specimen in its case (rf217): a dummy of the kind it holds, drawn by its own renderer (so modded kinds work), its
 * skin Salvaged as a specimen (cleanest), turning slowly and hanging a little off the floor of the case, sized to fit
 * it. A player's effigy wears the armour they fell in, its arms a little out, their name under it in nacre.
 */
public class SpecimenRenderer implements BlockEntityRenderer<BlightSpecimenBlockEntity> {
    private record Held(String key, LivingEntity dummy) {}

    private static final Map<Long, Held> DUMMIES = new HashMap<>();
    private static final Set<String> BROKEN = new HashSet<>();

    public SpecimenRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(BlightSpecimenBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        LivingEntity d = dummy(be);
        if (d == null) return;
        float time = (be.getLevel() == null ? 0 : be.getLevel().getGameTime()) + partial;
        float h = Math.max(0.3f, d.getBbHeight()), w = Math.max(0.3f, d.getBbWidth());
        float k = Math.min(1f, Math.min(1.7f / h, 0.8f / w));
        pose.pushPose();
        pose.translate(0.5, 0.08 + 0.04 * Math.sin(time * 0.05), 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.6f + (be.getBlockPos().asLong() % 360)));
        pose.scale(k, k, k);
        try {
            Minecraft.getInstance().getEntityRenderDispatcher().render(d, 0, 0, 0, 0, partial, pose, buffers, light);
        } catch (Throwable t) {
            RelicForge.LOGGER.debug("Blight: can't draw specimen {}: {}", be.kind(), t.toString());
            BROKEN.add(be.kind());
        }
        pose.popPose();
        if (!be.name().isEmpty()) {
            var font = Minecraft.getInstance().font;
            pose.pushPose();
            pose.translate(0.5, 0.03, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(time * 0.6f));
            pose.translate(0, 0, -0.47);
            pose.scale(-0.012f, -0.012f, 0.012f);
            font.drawInBatch(be.name(), -font.width(be.name()) / 2f, -8, 0xE6DDCB, false, pose.last().pose(), buffers,
                    net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, 0xF000F0);
            pose.popPose();
        }
    }

    private static LivingEntity dummy(BlightSpecimenBlockEntity be) {
        String kind = be.kind();
        if (kind.isEmpty() || BROKEN.contains(kind) || be.getLevel() == null) return null;
        String key = kind + "|" + be.name() + "|" + be.colour() + "|" + be.armour().size();
        long at = be.getBlockPos().asLong();
        Held held = DUMMIES.get(at);
        if (held != null && held.key.equals(key)) return held.dummy;
        if (held != null) ClientBlight.forget(held.dummy.getId());
        LivingEntity d = make(be);
        if (d == null) {
            BROKEN.add(kind);
            DUMMIES.remove(at);
            return null;
        }
        // The Blight's look on it (its Hive's colour), its skin Salvaged as a specimen.
        ClientBlight.lend(d.getId(), new ClientBlight.Look(Strain.BLIGHTED, 10, at, Long.MIN_VALUE, be.colour()));
        ClientBlight.skin(d.getId(), Strain.SALVAGED_SPECIMEN);
        if (DUMMIES.size() > 256) DUMMIES.clear();
        DUMMIES.put(at, new Held(key, d));
        return d;
    }

    private static LivingEntity make(BlightSpecimenBlockEntity be) {
        try {
            if ("player".equals(be.kind())) {
                if (!(be.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel cl)) return null;
                RemotePlayer p = new RemotePlayer(cl, new GameProfile(be.player() == null ? java.util.UUID.randomUUID() : be.player(), be.name()));
                EquipmentSlot[] slots = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
                for (int i = 0; i < Math.min(4, be.armour().size()); i++) p.setItemSlot(slots[i], be.armour().get(i).copy());
                return p;
            }
            Entity e = EntityType.byString(be.kind()).map(t -> t.create(be.getLevel())).orElse(null);
            if (!(e instanceof LivingEntity le)) return null;
            for (EquipmentSlot s : EquipmentSlot.values()) le.setItemSlot(s, ItemStack.EMPTY);
            return le;
        } catch (Throwable t) {
            RelicForge.LOGGER.debug("Blight: no specimen of {}: {}", be.kind(), t.toString());
            return null;
        }
    }
}
