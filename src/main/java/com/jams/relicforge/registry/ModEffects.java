package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Status effects behind the composed payloads and motifs. Attribute-based ones work on their own;
 * the rest are markers whose behaviour lives in effect.ControlEffects (damage taken, fleeing,
 * confusion, puppets, reflection). Being real effects, they show on the HUD with their timers,
 * can be cleansed with milk, and datapacks can hand them out with "mob_effect".
 */
public final class ModEffects {
    private ModEffects() {}

    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, RelicForge.MODID);

    /** Takes 25% more damage per level, from everything. */
    public static final RegistryObject<MobEffect> VULNERABLE = EFFECTS.register("vulnerable",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x9A3CFF));
    /** The next hit taken deals 50% more, then the mark is spent. */
    public static final RegistryObject<MobEffect> MARKED = EFFECTS.register("marked",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0xFFD040));
    /** Loses 25% of its armour per level. */
    public static final RegistryObject<MobEffect> SHREDDED = EFFECTS.register("shredded",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x8A6A4A)
                    .addAttributeModifier(Attributes.ARMOR, "3f1d2c4b-5a6e-4f70-8b9c-0d1e2f3a4b5c", -0.25,
                            AttributeModifier.Operation.MULTIPLY_TOTAL));
    /** Can't walk (or jump: see ControlEffects). */
    public static final RegistryObject<MobEffect> ROOTED = EFFECTS.register("rooted",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x6B4A2A)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED, "7b1e4d2a-9c3f-4a5b-8e6d-1f2a3b4c5d6e", -1.0,
                            AttributeModifier.Operation.MULTIPLY_TOTAL));
    /** Its attacks deal no damage. */
    public static final RegistryObject<MobEffect> DISARMED = EFFECTS.register("disarmed",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x777777)
                    .addAttributeModifier(Attributes.ATTACK_DAMAGE, "2c4e6a8b-1d3f-4b5c-9e7a-0b2c4d6e8f1a", -1.0,
                            AttributeModifier.Operation.MULTIPLY_TOTAL));
    /** Moves (and, for players, swings) at half speed. */
    public static final RegistryObject<MobEffect> TIME_SLOWED = EFFECTS.register("time_slowed",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x55AAFF)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED, "5d7f9a1b-3c5e-4d6f-8a0b-2c4d6e8f0a1b", -0.5,
                            AttributeModifier.Operation.MULTIPLY_TOTAL)
                    .addAttributeModifier(Attributes.ATTACK_SPEED, "9e1a3c5d-7f9b-4c1d-8e2f-4a6b8c0d2e3f", -0.5,
                            AttributeModifier.Operation.MULTIPLY_TOTAL));
    /** Flees from whoever terrified it. */
    public static final RegistryObject<MobEffect> FEARED = EFFECTS.register("feared",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x3A2A4A));
    /** Attacks whatever is nearest. */
    public static final RegistryObject<MobEffect> CONFUSED = EFFECTS.register("confused",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0xC080FF));
    /** Fights the nearest other monster for its puppeteer, and won't attack them. */
    public static final RegistryObject<MobEffect> PUPPETED = EFFECTS.register("puppeted",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0xE04080));
    /**
     * Stunned (rf81): can't walk, jump, swing or cast, and a creature loses its target. Short by
     * design; Vitality resists it (effect.ControlResistance). Behaviour in ControlEffects.
     */
    public static final RegistryObject<MobEffect> STUNNED = EFFECTS.register("stunned",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0xE8D86A)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED, "a3c5e7f9-1b2d-4e6f-8a0c-2e4f6a8c0e2b", -1.0,
                            AttributeModifier.Operation.MULTIPLY_TOTAL)
                    .addAttributeModifier(Attributes.FLYING_SPEED, "b4d6f8a0-2c3e-4f7a-9b1d-3f5a7b9d1f3c", -1.0,
                            AttributeModifier.Operation.MULTIPLY_TOTAL));
    /** Projectiles bounce off; melee attacks rebound on the attacker. */
    public static final RegistryObject<MobEffect> MIRRORED = EFFECTS.register("mirrored",
            () -> new RelicEffect(MobEffectCategory.BENEFICIAL, 0xD0F0FF));

    /**
     * Shrunk and Grown (rf88): the body eases to the size its level gives (core.form.BodyScale; level = tier,
     * 0 Common to 4 Mythic). Everything the size changes lives in form.BodyScales.
     */
    public static final RegistryObject<MobEffect> SHRUNK = EFFECTS.register("shrunk",
            () -> new RelicEffect(MobEffectCategory.NEUTRAL, 0x7AC8E8));
    public static final RegistryObject<MobEffect> GROWN = EFFECTS.register("grown",
            () -> new RelicEffect(MobEffectCategory.NEUTRAL, 0xD88A3A));

    /**
     * The Static (rf214): a Hive's Crown sees you, and your relics' cooldowns run at half speed (cast.CastingService).
     * A faint grain on screen while it holds (client.blight.StaticOverlay). Blind the Crown to be rid of it.
     */
    public static final RegistryObject<MobEffect> BLIGHT_STATIC = EFFECTS.register("blight_static",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x8C8C9A));

    /**
     * rf289: Silenced (the Night Manager's Do Not Disturb): no relic casts while it holds, a player's or a bearer's
     * (effect.NullZones#silenced; a held channel or toggle breaks off).
     */
    public static final RegistryObject<MobEffect> SILENCED = EFFECTS.register("silenced",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0x5A6E8C));

    /**
     * Polish P10: Ashen, the Phoenix's price after a rebirth (phoenix.PhoenixService), shown as an icon with its time left.
     * The state itself lives in the player's data; this effect is its tell, refreshed every second, no particles.
     */
    public static final RegistryObject<MobEffect> ASHEN = EFFECTS.register("ashen",
            () -> new RelicEffect(MobEffectCategory.HARMFUL, 0xB8A898));
    /** Thread D: painkillers. Slowness, Weakness and Mining Fatigue don't take (city.goods.GoodsEvents). */
    public static final RegistryObject<MobEffect> DULLED = EFFECTS.register("dulled",
            () -> new RelicEffect(MobEffectCategory.BENEFICIAL, 0xD8D2C0));

    static {
        AlchemyEffects.init(); // alchemy's effects (rf108) register on the same list
    }

    /** MobEffect's constructor is protected. */
    public static class RelicEffect extends MobEffect {
        public RelicEffect(MobEffectCategory category, int color) {
            super(category, color);
        }
    }
}
