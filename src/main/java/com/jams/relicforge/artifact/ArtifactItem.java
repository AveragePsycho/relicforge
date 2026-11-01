package com.jams.relicforge.artifact;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.jams.relicforge.compat.BetterCombatCompat;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

/**
 * Every artifact item (one per {@link ArtifactKind}); the genome in its NBT says what it is. The
 * shared behaviour lives here so the armour, weapon, tool, bow and trinket classes (which have to
 * extend different vanilla items) all agree.
 */
public interface ArtifactItem {
    ArtifactKind kind();

    UUID BASE_DAMAGE = UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF"); // Item.BASE_ATTACK_DAMAGE_UUID
    UUID BASE_SPEED = UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");  // Item.BASE_ATTACK_SPEED_UUID
    UUID REACH = UUID.fromString("7d3a1c20-6a5e-4f0b-a1b4-3c1d5e0f2a90");
    UUID KNOCKBACK = UUID.fromString("7d3a1c20-6a5e-4f0b-a1b4-3c1d5e0f2a91");

    /** The slot a piece is worn or held in for its stats to count (trinkets: none, the core applies them). */
    @Nullable
    static EquipmentSlot slotOf(ArtifactKind kind) {
        return switch (kind.slot) {
            case "head" -> EquipmentSlot.HEAD;
            case "chest" -> EquipmentSlot.CHEST;
            case "legs" -> EquipmentSlot.LEGS;
            case "feet" -> EquipmentSlot.FEET;
            case "mainhand" -> EquipmentSlot.MAINHAND;
            default -> null;
        };
    }

    /** Attribute modifiers a piece grants in {@code slot}: its base numbers and every stat it carries. */
    static Multimap<Attribute, AttributeModifier> modifiers(ArtifactKind kind, EquipmentSlot slot, ItemStack stack) {
        if (slot != slotOf(kind)) return ImmutableMultimap.of();
        ArtifactProfile p = ArtifactNbt.profile(stack);
        if (p == null) return ImmutableMultimap.of();
        ImmutableMultimap.Builder<Attribute, AttributeModifier> b = ImmutableMultimap.builder();
        String key = slot.getName();
        if (kind.armor()) {
            add(b, Attributes.ARMOR, key + "/armor", p.number("armor"));
            add(b, Attributes.ARMOR_TOUGHNESS, key + "/toughness", p.number("toughness"));
            add(b, Attributes.KNOCKBACK_RESISTANCE, key + "/knockback_resistance", p.number("knockback_resistance"));
            // A heavy class's burden: fixed costs on the stats it names, apart from the piece's own stat lines.
            for (String burden : ArtifactProfile.BURDENS) ArtifactStats.modifier(burden, p.number(burden), key + "/burden", b::put);
        } else if (kind != ArtifactKind.BOW) {
            // As vanilla: the tooltip's damage includes the player's 1, attack speed is set from 4.
            b.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_DAMAGE, "Artifact base", p.number("damage") - 1, AttributeModifier.Operation.ADDITION));
            b.put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_SPEED, "Artifact base", p.number("speed") - 4, AttributeModifier.Operation.ADDITION));
            // Better Combat gives each moveset its own range; adding ours on top would double it.
            if (p.number("reach") > 0 && !BetterCombatCompat.loaded()) {
                b.put(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(REACH, "Artifact reach", p.number("reach"), AttributeModifier.Operation.ADDITION));
            }
            if (p.number("knockback") > 0) {
                b.put(Attributes.ATTACK_KNOCKBACK, new AttributeModifier(KNOCKBACK, "Artifact knockback", p.number("knockback"),
                        AttributeModifier.Operation.ADDITION));
            }
        }
        for (Map.Entry<String, Double> e : p.stats().entrySet()) ArtifactStats.modifier(e.getKey(), e.getValue(), key, b::put);
        if (kind.melee()) com.jams.relicforge.sigil.SigilPowers.modifiers(stack, p, b); // rf270: a grown weapon
        return b.build();
    }

    private static void add(ImmutableMultimap.Builder<Attribute, AttributeModifier> b, Attribute attr, String key, double v) {
        if (Math.abs(v) > 1e-9) b.put(attr, new AttributeModifier(ArtifactStats.uuid("base/" + key), "Artifact base", v, AttributeModifier.Operation.ADDITION));
    }

    /** The generated name in its rarity's colour. */
    @Nullable
    static Component name(ItemStack stack) {
        return ArtifactNbt.fromStack(stack).<Component>map(g -> {
            // An unlisted alloy's piece (audit Q4 A) leads with its name in the House Script's own letters.
            int n = com.jams.relicforge.core.secret.HouseScript.leading(g.name());
            if (n == 0) return Component.literal(g.name()).withStyle(RelicItem.color(g.rarity()));
            return Component.empty().withStyle(RelicItem.color(g.rarity()))
                    .append(Component.literal(g.name().substring(0, n)).withStyle(st -> st.withFont(com.jams.relicforge.RelicForge.id("house"))))
                    .append(Component.literal(g.name().substring(n)));
        }).orElse(null);
    }

    static int maxDamage(ItemStack stack, int fallback) {
        ArtifactProfile p = ArtifactNbt.profile(stack);
        return p == null ? fallback : Math.max(1, p.durability());
    }

    /** Repaired at an anvil with what it's made of. */
    static boolean repairsWith(ItemStack stack, ItemStack repair) {
        ArtifactProfile p = ArtifactNbt.profile(stack);
        if (p == null || repair.isEmpty() || p.material().repair().isEmpty()) return false;
        var id = ForgeRegistries.ITEMS.getKey(repair.getItem());
        return id != null && id.toString().equals(p.material().repair());
    }
}
