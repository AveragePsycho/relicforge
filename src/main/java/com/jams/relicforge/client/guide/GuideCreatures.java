package com.jams.relicforge.client.guide;

import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.EntityType;
import org.joml.Quaternionf;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Real Facsimiles for the guide's pages: made off the world (never added to the level), given a body
 * from a seed the way their kind rolls one, and drawn turning like the player in the inventory. Kept
 * for a few seeds at a time. If one can't be made or drawn, the page draws its own stand-in.
 */
final class GuideCreatures {
    private GuideCreatures() {}

    private static final Map<String, Facsimile> MADE = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Facsimile> eldest) {
            return size() > 8;
        }
    };
    private static boolean broken;

    static boolean draw(GuiGraphics g, String kind, long seed, int x, int y, int size, float yaw) {
        if (broken) return false;
        var level = Minecraft.getInstance().level;
        if (level == null) return false;
        try {
            Facsimile f = MADE.computeIfAbsent(kind + ":" + seed, k -> {
                EntityType<? extends Facsimile> type = switch (kind) {
                    case "winged" -> ModEntities.WINGED_FACSIMILE.get();
                    case "sunken" -> ModEntities.SUNKEN_FACSIMILE.get();
                    default -> ModEntities.FACSIMILE.get();
                };
                Facsimile made = type.create(level);
                if (made != null) made.rollForShow(seed);
                return made;
            });
            if (f == null || f.body() == null) return false;
            float big = Math.max(0.5f, Math.max(f.getBbHeight(), f.getBbWidth()));
            int scale = Math.max(4, Math.round(size / big));
            f.yBodyRot = f.yBodyRotO = yaw;
            f.setYRot(yaw);
            f.yRotO = yaw;
            f.yHeadRot = f.yHeadRotO = yaw;
            f.setXRot(0);
            Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
            Quaternionf tilt = new Quaternionf().rotateX((float) Math.toRadians(-12));
            pose.mul(tilt);
            InventoryScreen.renderEntityInInventory(g, x, y, scale, pose, tilt, f);
            return true;
        } catch (RuntimeException e) {
            // Something about drawing a body off the world went wrong: use the stand-ins from now on.
            broken = true;
            return false;
        }
    }
}
