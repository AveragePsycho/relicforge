package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraftforge.event.entity.EntityAttributeModificationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModAttributes {
    private ModAttributes() {}

    /** Baseline variant HP per vanilla HP for anything not given its own value. */
    public static final double DEFAULT_VARIANT_DENSITY = 10.0;

    public static final DeferredRegister<Attribute> ATTRIBUTES = DeferredRegister.create(ForgeRegistries.ATTRIBUTES, RelicForge.MODID);

    /**
     * Variant HP per vanilla HP. A player with 20 max health and density 25 has a 500 point
     * variant pool: relic damage is divided by this before it touches vanilla health, so the
     * hearts never change but the player gets tougher against Backrooms powers. Progression
     * raises it with attribute modifiers, which keeps it compatible with gear and other mods.
     */
    public static final RegistryObject<Attribute> VARIANT_DENSITY = ATTRIBUTES.register("variant_density",
            () -> new RangedAttribute("attribute.name.relicforge.variant_density", DEFAULT_VARIANT_DENSITY, 1.0, 100000.0)
                    .setSyncable(true));

    // Spatial Core resources. Attributes rather than stored numbers so gear, effects and other
    // mods can raise them with ordinary attribute modifiers.
    public static final RegistryObject<Attribute> MAX_MANA = ATTRIBUTES.register("max_mana",
            () -> new RangedAttribute("attribute.name.relicforge.max_mana", com.jams.relicforge.core.stats.StatRules.BASE_MAX_MANA, 0.0, 100000.0).setSyncable(true));
    public static final RegistryObject<Attribute> MANA_REGEN = ATTRIBUTES.register("mana_regen",
            () -> new RangedAttribute("attribute.name.relicforge.mana_regen", com.jams.relicforge.core.stats.StatRules.BASE_MANA_REGEN, 0.0, 10000.0).setSyncable(true));
    public static final RegistryObject<Attribute> MAX_STAMINA = ATTRIBUTES.register("max_stamina",
            () -> new RangedAttribute("attribute.name.relicforge.max_stamina", com.jams.relicforge.core.stats.StatRules.BASE_MAX_STAMINA, 0.0, 100000.0).setSyncable(true));
    public static final RegistryObject<Attribute> STAMINA_REGEN = ATTRIBUTES.register("stamina_regen",
            () -> new RangedAttribute("attribute.name.relicforge.stamina_regen", com.jams.relicforge.core.stats.StatRules.BASE_STAMINA_REGEN, 0.0, 10000.0).setSyncable(true));

    /**
     * The six core attributes (depth pass, step 2): level points go here, gear can add to them.
     * Their value is what feeds the derived stats ({@code stats.StatService}).
     */
    public static final java.util.Map<com.jams.relicforge.core.stats.Attribute, RegistryObject<Attribute>> CORE = new java.util.EnumMap<>(
            com.jams.relicforge.core.stats.Attribute.class);

    /**
     * Our own derived stats (crit chance, element power, resistances...), one attribute each, so gear,
     * effects and other mods can change them. Stats that map onto existing attributes (attack damage,
     * max Mana...) aren't registered again (core.stats.Stats).
     */
    public static final java.util.Map<String, RegistryObject<Attribute>> DERIVED = new java.util.LinkedHashMap<>();

    static {
        for (com.jams.relicforge.core.stats.Attribute a : com.jams.relicforge.core.stats.Attribute.values()) {
            CORE.put(a, ATTRIBUTES.register(a.id(), () -> new RangedAttribute("attribute.name.relicforge." + a.id(), 0.0, 0.0, 10000.0)
                    .setSyncable(true)));
        }
        for (com.jams.relicforge.core.stats.Stats.Def d : com.jams.relicforge.core.stats.Stats.own()) {
            DERIVED.put(d.id(), ATTRIBUTES.register(d.id(), () -> new RangedAttribute("attribute.name.relicforge." + d.id(), d.base(),
                    -10000.0, 10000.0).setSyncable(true)));
        }
    }

    /** The attribute a derived stat lives on: ours, or an existing one it maps onto. */
    @javax.annotation.Nullable
    public static Attribute statAttribute(String stat) {
        RegistryObject<Attribute> own = DERIVED.get(stat);
        if (own != null) return own.get();
        String vanilla = com.jams.relicforge.core.stats.Stats.def(stat).vanilla();
        if (vanilla.isEmpty()) return null;
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(vanilla);
        return id == null ? null : net.minecraftforge.registries.ForgeRegistries.ATTRIBUTES.getValue(id);
    }

    /**
     * Gives every living entity, including other mods' mobs, the variant density attribute,
     * and players the Mana and Stamina attributes, the core attributes and the derived stats.
     */
    @SubscribeEvent
    public static void onAttributeModification(EntityAttributeModificationEvent event) {
        Attribute density = VARIANT_DENSITY.get();
        for (EntityType<? extends LivingEntity> type : event.getTypes()) {
            if (!event.has(type, density)) event.add(type, density);
        }
        java.util.List<RegistryObject<Attribute>> forPlayers = new java.util.ArrayList<>(java.util.List.of(MAX_MANA, MANA_REGEN, MAX_STAMINA, STAMINA_REGEN));
        forPlayers.addAll(CORE.values());
        forPlayers.addAll(DERIVED.values());
        for (RegistryObject<Attribute> attr : forPlayers) {
            if (!event.has(EntityType.PLAYER, attr.get())) event.add(EntityType.PLAYER, attr.get());
        }
    }
}
