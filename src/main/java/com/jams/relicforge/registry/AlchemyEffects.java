package com.jams.relicforge.registry;

import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Alchemy's status effects (rf108), registered on {@link ModEffects#EFFECTS}:
 * <ul>
 *   <li><b>Toxicity:</b> its remaining time is the drinker's toxicity ({@link com.jams.relicforge.core.alchemy.Toxicity});
 *       milk doesn't clear it.</li>
 *   <li><b>Replenish</b> Mana, Stamina, Health: a restorative's tail; each second gives back (level + 1) / 200 of
 *       the maximum.</li>
 *   <li><b>Elixirs</b>, one per attribute and for mana regen, stamina regen and status resist: (level + 1) points.</li>
 * </ul>
 */
public final class AlchemyEffects {
    private AlchemyEffects() {}

    public static final RegistryObject<MobEffect> TOXICITY = ModEffects.EFFECTS.register("toxicity", ToxicityEffect::new);
    public static final RegistryObject<MobEffect> REPLENISH_MANA = ModEffects.EFFECTS.register("replenish_mana",
            () -> new ReplenishEffect(Aspects.MANA, 0x4A8CFF));
    public static final RegistryObject<MobEffect> REPLENISH_STAMINA = ModEffects.EFFECTS.register("replenish_stamina",
            () -> new ReplenishEffect(Aspects.STAMINA, 0xF0C040));
    public static final RegistryObject<MobEffect> REPLENISH_HEALTH = ModEffects.EFFECTS.register("replenish_health",
            () -> new ReplenishEffect(Aspects.HEALTH, 0xE04060));

    /**
     * Blightward (amplifier = the brew's rank) and Hive Taint, from Blight brews ({@link com.jams.relicforge.core.alchemy.BlightBrews},
     * worked in {@code blight.BlightBrewEffects}).
     */
    public static final RegistryObject<MobEffect> BLIGHTWARD = ModEffects.EFFECTS.register("blightward",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xBFF5E8));
    public static final RegistryObject<MobEffect> HIVE_TAINT = ModEffects.EFFECTS.register("hive_taint",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x2B3A36));

    /** Between (step 8), from dragon's breath: worked in {@code alchemy.BetweenBrews} (amplifier = the brew's rank). */
    public static final RegistryObject<MobEffect> BETWEEN = ModEffects.EFFECTS.register("between",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xC25BC4));

    /** Elixir effects by aspect id ("might", "mana_regen"...). */
    public static final Map<String, RegistryObject<MobEffect>> ELIXIRS = new LinkedHashMap<>();

    /** What one elixir point is worth, and how it is added. */
    public static final double REGEN_PER_POINT = 0.1, RESIST_PER_POINT = 0.03;

    private static final int[] ELIXIR_COLOURS = {0xC0392B, 0x2ECC71, 0xE67E22, 0x3498DB, 0x9B59B6, 0x95A5A6};

    static {
        int i = 0;
        for (com.jams.relicforge.core.stats.Attribute a : com.jams.relicforge.core.stats.Attribute.values()) {
            ELIXIRS.put(a.id(), ModEffects.EFFECTS.register("elixir_" + a.id(), new ElixirFactory(
                    () -> ModAttributes.CORE.get(a).get(), 1, AttributeModifier.Operation.ADDITION, ELIXIR_COLOURS[i++], a.id())));
        }
        ELIXIRS.put(Aspects.MANA_REGEN, ModEffects.EFFECTS.register("elixir_mana_regen", new ElixirFactory(
                () -> ModAttributes.MANA_REGEN.get(), REGEN_PER_POINT, AttributeModifier.Operation.MULTIPLY_BASE, 0x5DADE2, Aspects.MANA_REGEN)));
        ELIXIRS.put(Aspects.STAMINA_REGEN, ModEffects.EFFECTS.register("elixir_stamina_regen", new ElixirFactory(
                () -> ModAttributes.STAMINA_REGEN.get(), REGEN_PER_POINT, AttributeModifier.Operation.MULTIPLY_BASE, 0xF5B041, Aspects.STAMINA_REGEN)));
        ELIXIRS.put(Aspects.STATUS_RESIST, ModEffects.EFFECTS.register("elixir_status_resist", new ElixirFactory(
                () -> ModAttributes.statAttribute(com.jams.relicforge.core.stats.Stats.STATUS_RESIST), RESIST_PER_POINT,
                AttributeModifier.Operation.ADDITION, 0xAAB7B8, Aspects.STATUS_RESIST)));
    }

    /** Called from ModEffects so the class loads before the register fires. */
    static void init() {}

    public static RegistryObject<MobEffect> replenish(String reserve) {
        return switch (reserve) {
            case Aspects.MANA -> REPLENISH_MANA;
            case Aspects.STAMINA -> REPLENISH_STAMINA;
            default -> REPLENISH_HEALTH;
        };
    }

    private record ElixirFactory(Supplier<Attribute> attribute, double perPoint, AttributeModifier.Operation op, int colour, String id)
            implements Supplier<MobEffect> {
        @Override
        public MobEffect get() {
            return new ElixirEffect(this);
        }
    }

    /**
     * Raises one attribute by (level + 1) points. The attribute is looked up when the effect starts, not when it is
     * registered, since our attributes may register after effects.
     */
    public static final class ElixirEffect extends MobEffect {
        private final ElixirFactory spec;
        private final UUID id;

        ElixirEffect(ElixirFactory spec) {
            super(MobEffectCategory.BENEFICIAL, spec.colour());
            this.spec = spec;
            this.id = UUID.nameUUIDFromBytes(("relicforge:elixir/" + spec.id()).getBytes(StandardCharsets.UTF_8));
        }

        public String aspect() {
            return spec.id();
        }

        @Override
        public void addAttributeModifiers(LivingEntity entity, AttributeMap map, int amplifier) {
            super.addAttributeModifiers(entity, map, amplifier);
            Attribute attr = spec.attribute().get();
            AttributeInstance inst = attr == null ? null : map.getInstance(attr);
            if (inst == null) return;
            inst.removeModifier(id);
            inst.addTransientModifier(new AttributeModifier(id, "relicforge elixir", spec.perPoint() * (amplifier + 1), spec.op()));
        }

        @Override
        public void removeAttributeModifiers(LivingEntity entity, AttributeMap map, int amplifier) {
            super.removeAttributeModifiers(entity, map, amplifier);
            Attribute attr = spec.attribute().get();
            AttributeInstance inst = attr == null ? null : map.getInstance(attr);
            if (inst != null) inst.removeModifier(id);
        }
    }

    /** A restorative's tail. */
    public static final class ReplenishEffect extends MobEffect {
        private final String reserve;

        ReplenishEffect(String reserve, int colour) {
            super(MobEffectCategory.BENEFICIAL, colour);
            this.reserve = reserve;
        }

        @Override
        public boolean isDurationEffectTick(int duration, int amplifier) {
            return duration % 20 == 0;
        }

        @Override
        public void applyEffectTick(LivingEntity entity, int amplifier) {
            if (entity.level().isClientSide() || com.jams.relicforge.alchemy.AlchemyService.poisoned(entity)) return;
            double share = (amplifier + 1) / 200.0;
            switch (reserve) {
                case Aspects.HEALTH -> {
                    if (entity.getHealth() < entity.getMaxHealth()) entity.heal((float) (share * entity.getMaxHealth()));
                }
                case Aspects.MANA, Aspects.STAMINA -> {
                    if (!(entity instanceof Player p)) return;
                    ResourceKind kind = reserve.equals(Aspects.MANA) ? ResourceKind.MANA : ResourceKind.STAMINA;
                    SpatialCore.get(p).ifPresent(core -> {
                        double max = SpatialCore.max(p, kind);
                        core.pool(kind).set(core.pool(kind).current() + share * max, max);
                    });
                }
                default -> {}
            }
        }
    }

    /** An effect that does nothing itself: the code that cares asks whether you have it. */
    public static final class MarkerEffect extends MobEffect {
        MarkerEffect(MobEffectCategory category, int colour) {
            super(category, colour);
        }
    }

    /** Toxicity: a marker whose time is the number; milk doesn't clear it. */
    public static final class ToxicityEffect extends MobEffect {
        ToxicityEffect() {
            super(MobEffectCategory.HARMFUL, 0x7CA040);
        }

        @Override
        public List<ItemStack> getCurativeItems() {
            return new java.util.ArrayList<>();
        }
    }
}
