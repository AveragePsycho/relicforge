package com.jams.relicforge.city.goods;

import com.jams.relicforge.city.BloomCare;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * City food (thread D): tins, bars, jars and water from Ground Zero's chests. A tin may come bloated
 * ({@link CityGoods#bloated}): its lid domes, and that is the only tell. Eaten, it most often brings food poisoning.
 * Nothing in the tooltip says what any of it does.
 */
public class GoodsFoodItem extends Item {
    /** What a food does past feeding you. */
    public enum Extra { NONE, WATER, CHOCOLATE }

    private final int useTicks;
    private final boolean drink;
    private final boolean bottle;
    private final Extra extra;

    public GoodsFoodItem(Properties p, int nutrition, float saturation, int useTicks, boolean drink, boolean bottle, Extra extra) {
        super(p.food(food(nutrition, saturation, extra)));
        this.useTicks = useTicks;
        this.drink = drink;
        this.bottle = bottle;
        this.extra = extra;
    }

    private static FoodProperties food(int nutrition, float saturation, Extra extra) {
        FoodProperties.Builder b = new FoodProperties.Builder().nutrition(nutrition).saturationMod(saturation);
        if (extra != Extra.NONE) b.alwaysEat();
        return b.build();
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return useTicks;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return drink ? UseAnim.DRINK : UseAnim.EAT;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
        boolean spoiled = CityGoods.bloated(stack);
        if (!level.isClientSide()) {
            if (spoiled && level.getRandom().nextFloat() < CityGoods.BLOATED_SICK) {
                who.addEffect(new MobEffectInstance(MobEffects.HUNGER, 600, 1));
                who.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0));
            }
            switch (extra) {
                case WATER -> {
                    who.removeEffect(MobEffects.CONFUSION);
                    if (who instanceof ServerPlayer sp) BloomCare.quietCough(sp, 1200);
                }
                case CHOCOLATE -> {
                    var elixir = com.jams.relicforge.registry.AlchemyEffects.ELIXIRS.get(com.jams.relicforge.core.alchemy.Aspects.STAMINA_REGEN);
                    if (elixir != null) who.addEffect(new MobEffectInstance(elixir.get(), 600, 1));
                }
                default -> {
                }
            }
        }
        ItemStack left = super.finishUsingItem(stack, level, who);
        if (!bottle || who instanceof Player p && p.getAbilities().instabuild) return left;
        ItemStack glass = new ItemStack(Items.GLASS_BOTTLE);
        if (left.isEmpty()) return glass;
        if (who instanceof Player p && !p.getInventory().add(glass)) p.drop(glass, false);
        return left;
    }
}
