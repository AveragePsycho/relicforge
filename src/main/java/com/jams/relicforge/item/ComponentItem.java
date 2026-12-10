package com.jams.relicforge.item;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.assembly.Cut;
import com.jams.relicforge.core.assembly.LayoutData;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Assemblies step 2: one component (a barrel, a lock, a tank, a sight...), made at its station and seated on a frame at
 * the Assembly Bench. It carries its {@link Part} as text; the model is the part's own (models/item/assembly, from
 * tools/gen_assembly_models.py), picked by the {@code relicforge:part} property, and tinted by its material.
 */
public class ComponentItem extends Item {
    public static final String TAG = "Part";

    public ComponentItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(Part p) {
        ItemStack s = new ItemStack(ModItems.COMPONENT.get());
        s.getOrCreateTag().putString(TAG, p.encode());
        return s;
    }

    @Nullable
    public static Part read(ItemStack stack) {
        if (!(stack.getItem() instanceof ComponentItem) || stack.getTag() == null) return null;
        return Part.decode(stack.getTag().getString(TAG));
    }

    public static ItemStack write(ItemStack stack, Part p) {
        stack.getOrCreateTag().putString(TAG, p.encode());
        return stack;
    }

    /** The model a part is drawn with (its kind, variant and mount), or "" when there isn't one. */
    public static String model(Part p) {
        if (p == null) return "";
        String name = p.kind().id() + "_" + p.variant() + "_" + p.mount().id();
        if (LayoutData.MODELS.contains(name)) return name;
        String std = p.kind().id() + "_" + p.variant() + "_standard";
        return LayoutData.MODELS.contains(std) ? std : "";
    }

    /** The {@code relicforge:part} model property: (index + 1) / 1000, or 0 for the plain model. */
    public static float modelIndex(ItemStack stack) {
        int i = LayoutData.MODELS.indexOf(model(read(stack)));
        return i < 0 ? 0 : (i + 1) / 1000f;
    }

    /** A part's metal colour: an artifact material's tint, by its id or its ingot's; grey for anything else. */
    public static int tint(String material) {
        if (material == null || material.isEmpty()) return 0xC8C8D0;
        var m = RelicContent.artifacts().material(material).orElse(null);
        if (m == null) {
            String path = material.contains(":") ? material.substring(material.indexOf(':') + 1) : material;
            for (String cut : new String[]{"_ingot", "_block", "_nugget"}) path = path.replace(cut, "");
            m = RelicContent.artifacts().material(path).orElse(null);
        }
        if (m != null) return m.tint() & 0xFFFFFF;
        return material.contains("copper") ? 0xE29A62 : material.contains("gold") ? 0xF0C850 : 0xC8C8D0;
    }

    public static Component kindName(Part p) {
        return Component.translatable("assembly.relicforge.variant." + p.kind().id() + "." + p.variant());
    }

    public static Component describe(Part p) {
        MutableComponent name = Component.translatable("item.relicforge.component.of", FittingItem.material(p.material()), kindName(p));
        return p.scavenged() ? Component.translatable("item.relicforge.component.scavenged", name) : name;
    }

    @Override
    public Component getName(ItemStack stack) {
        Part p = read(stack);
        return p == null ? super.getName(stack) : describe(p);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Part p = read(stack);
        if (p == null) return;
        tooltip.add(Component.translatable("tooltip.relicforge.component.mount." + p.mount().id()).withStyle(ChatFormatting.GRAY));
        int pct = (int) Math.round(p.quality() * 100);
        ChatFormatting c = pct >= 82 ? ChatFormatting.GREEN : pct >= 42 ? ChatFormatting.YELLOW : ChatFormatting.RED;
        tooltip.add(Component.translatable("tooltip.relicforge.fitting.quality", pct + "%").withStyle(c));
        if (p.kind().grooved()) {
            MutableComponent g = Component.translatable("tooltip.relicforge.component.grooves").withStyle(ChatFormatting.DARK_GRAY);
            for (int i = 0; i < p.grooves(); i++) {
                g.append(" ");
                if (i < p.runes().size()) {
                    Cut cut = p.runes().get(i);
                    g.append(Component.translatable("rune.relicforge.name." + cut.rune()).withStyle(cut.broken() ? ChatFormatting.DARK_RED
                            : cut.strength() > 1 ? ChatFormatting.GOLD : ChatFormatting.AQUA));
                } else {
                    g.append(Component.literal("◇").withStyle(ChatFormatting.DARK_GRAY));
                }
            }
            tooltip.add(g);
        }
        var held = com.jams.relicforge.core.assembly.EnchantSeat.held(p);
        if (held != null) {
            var id = net.minecraft.resources.ResourceLocation.tryParse(held.enchantment());
            var e = id == null ? null : net.minecraftforge.registries.ForgeRegistries.ENCHANTMENTS.getValue(id);
            if (e != null) tooltip.add(e.getFullname(held.level()).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (!p.maker().isEmpty()) tooltip.add(Component.translatable("tooltip.relicforge.component.maker", p.maker()).withStyle(ChatFormatting.DARK_GRAY));
    }
}
