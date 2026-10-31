package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Optional Curios support (depth pass, step 5). The slots are data: rings, amulets and charms are
 * tagged {@code curios:ring}, {@code curios:necklace} and {@code curios:charm}, and
 * {@code data/relicforge/curios/entities/relicforge.json} gives players those slots. Nothing reads
 * either file without Curios.
 *
 * In code, artifacts worn in Curios slots count as trinkets ({@link #withCurios}), on top of the
 * Spatial Core's own four. Together they never count more than the core's own slots hold (two
 * rings, an amulet and a charm), so wearing both ways adds nothing.
 *
 * Curios is reached by reflection, so the mod builds and runs without it on the classpath. The API
 * ({@code CuriosApi.getCuriosInventory}, 5.3 and later; {@code getCuriosHelper().getEquippedCurios}
 * before that) is looked up once; if neither is there, it logs once and stays off.
 */
public final class CuriosCompat {
    private CuriosCompat() {}

    public static final String MODID = "curios";
    private static Boolean loaded;
    private static boolean broken;
    private static Method inventory, equipped, helper, helperEquipped;

    public static boolean loaded() {
        if (loaded == null) loaded = ModList.get() != null && ModList.get().isLoaded(MODID);
        return loaded && !broken;
    }

    /**
     * The trinkets that count for a creature: the core's own, then any artifacts worn in Curios
     * slots, as far as there's room of each kind.
     */
    public static List<ItemStack> withCurios(LivingEntity entity, List<ItemStack> own) {
        if (!loaded()) return own;
        List<ItemStack> worn = equipped(entity);
        if (worn.isEmpty()) return own;
        Map<ArtifactKind, Integer> room = new EnumMap<>(ArtifactKind.class);
        for (int i = 0; i < SpatialCore.TRINKETS; i++) room.merge(SpatialCore.trinketKind(i), 1, Integer::sum);
        for (ItemStack s : own) {
            if (s.getItem() instanceof ArtifactItem a && a.kind().trinket()) room.merge(a.kind(), -1, Integer::sum);
        }
        List<ItemStack> out = new ArrayList<>(own);
        for (ItemStack s : worn) {
            if (!(s.getItem() instanceof ArtifactItem a) || !a.kind().trinket()) continue;
            if (room.getOrDefault(a.kind(), 0) <= 0) continue;
            room.merge(a.kind(), -1, Integer::sum);
            out.add(s);
        }
        return out;
    }

    /** The creature's Curios slots as one handler (Annex haul looks in worn backpacks too), or null without Curios. */
    @javax.annotation.Nullable
    public static IItemHandler worn(LivingEntity entity) {
        if (!loaded()) return null;
        try {
            return handler(entity);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            RelicForge.LOGGER.warn("Curios is installed but its API couldn't be reached; Curios slots won't be looked in", e);
            return null;
        }
    }

    /** Everything worn in the creature's Curios slots (not cosmetic ones). */
    private static List<ItemStack> equipped(LivingEntity entity) {
        try {
            IItemHandler handler = handler(entity);
            if (handler == null) return List.of();
            List<ItemStack> out = new ArrayList<>();
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack s = handler.getStackInSlot(i);
                if (!s.isEmpty()) out.add(s);
            }
            return out;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            RelicForge.LOGGER.warn("Curios is installed but its API couldn't be reached; artifacts in Curios slots won't count", e);
            return List.of();
        }
    }

    private static IItemHandler handler(LivingEntity entity) throws ReflectiveOperationException {
        if (inventory == null && helper == null) {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            try {
                inventory = api.getMethod("getCuriosInventory", LivingEntity.class);
                equipped = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler").getMethod("getEquippedCurios");
            } catch (NoSuchMethodException e) {
                helper = api.getMethod("getCuriosHelper");
                helperEquipped = Class.forName("top.theillusivec4.curios.api.type.util.ICuriosHelper")
                        .getMethod("getEquippedCurios", LivingEntity.class);
            }
        }
        if (inventory != null) {
            Object inv = ((LazyOptional<?>) inventory.invoke(null, entity)).resolve().orElse(null);
            return inv == null ? null : (IItemHandler) equipped.invoke(inv);
        }
        Object h = helper.invoke(null);
        return (IItemHandler) ((LazyOptional<?>) helperEquipped.invoke(h, entity)).resolve().orElse(null);
    }
}
