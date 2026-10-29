package com.jams.relicforge.item;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArmorClass;
import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A Blueprint: one artifact base drawn up (core.workshop.Blueprints). Carried to the Forge Anvil, the pattern it fits
 * can be led by it, and one is spent when the anvil's work is done. Found in chests and sold by smiths.
 */
public class BlueprintItem extends Item {
    public static final String BASE = "Base";

    public BlueprintItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(String base) {
        ItemStack s = new ItemStack(ModItems.BLUEPRINT.get());
        s.getOrCreateTag().putString(BASE, base);
        return s;
    }

    /** The base drawn on it, or "" for a blank. */
    public static String base(ItemStack stack) {
        return stack.getItem() instanceof BlueprintItem && stack.getTag() != null ? stack.getTag().getString(BASE) : "";
    }

    /** A base's name: its own lang key when a pack gives one, else its id written out ("heavy_warplate": Heavy Warplate). */
    public static Component baseName(String base) {
        return Component.translatableWithFallback("artifact.relicforge.base." + base, RelicItem.pretty(base));
    }

    /** Every base the player carries a blueprint for. */
    public static Set<String> carried(Player player) {
        Set<String> out = new LinkedHashSet<>();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            String b = base(inv.getItem(i));
            if (!b.isEmpty()) out.add(b);
        }
        return out;
    }

    /** Spends one blueprint for {@code base} from the inventory (creative: free). False when there is none. */
    public static boolean take(Player player, String base) {
        if (player.isCreative()) return true;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!base.isEmpty() && base.equals(base(s))) {
                // New Leaf, Smith-Born: half the time the Blueprint survives the forging.
                if (com.jams.relicforge.leaf.LeafPaths.walks(player, com.jams.relicforge.core.leaf.Path.SMITH_BORN)
                        && (player.getRandom().nextDouble() < com.jams.relicforge.core.leaf.PathRules.SMITH_BLUEPRINT_KEPT
                        || com.jams.relicforge.leaf.ascend.AscendSmith.keepsBlueprints(player))) return true;
                s.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    @Override
    public Component getName(ItemStack stack) {
        String b = base(stack);
        return b.isEmpty() ? super.getName(stack) : Component.translatable("item.relicforge.blueprint.of", baseName(b));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, java.util.List<Component> tip, TooltipFlag flag) {
        ArtifactBase b = RelicContent.artifacts().base(base(stack)).orElse(null);
        if (b == null) return;
        Component kind = Component.translatable("artifact.relicforge.kind." + b.kind().id());
        ArmorClass c = ArmorClass.of(b);
        tip.add((c == null ? kind.copy() : Component.translatable("item.relicforge.blueprint.classed", kind,
                Component.translatable("artifact.relicforge.class." + c.id()))).withStyle(ChatFormatting.GRAY));
        if (b.minRarity() != Rarity.COMMON) {
            tip.add(Component.translatable("item.relicforge.blueprint.rank", Component.translatable("rarity.relicforge." + b.minRarity().id()).withStyle(RelicItem.color(b.minRarity()))).withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
