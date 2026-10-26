package com.jams.relicforge.item;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.LibraryNoise;
import com.jams.relicforge.backrooms.OvertimeClock;
import com.jams.relicforge.core.backrooms.Scavenging;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A floor's provision (Backrooms audit D, core.backrooms.Scavenging): found searching its fixtures. It feeds you, and
 * eaten or drunk inside winds your Overtime clock back a little. The Library's lozenge also quiets your cough (its noise
 * meter). Nothing says so; the hum just eases.
 */
public class ProvisionItem extends Item {
    private final Scavenging.Provision provision;

    public ProvisionItem(Scavenging.Provision provision, Properties p) {
        super(p.food(new FoodProperties.Builder().nutrition(provision.nutrition()).saturationMod(provision.saturation()).alwaysEat().build()));
        this.provision = provision;
    }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level, java.util.List<net.minecraft.network.chat.Component> tip,
                                net.minecraft.world.item.TooltipFlag flag) {
        tip.add(net.minecraft.network.chat.Component.translatable(getDescriptionId() + ".desc")
                .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return provision.drink() ? UseAnim.DRINK : UseAnim.EAT;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
        if (who instanceof ServerPlayer p && Backrooms.inside(level)) {
            OvertimeClock.set(p, OvertimeClock.ticks(p) - Scavenging.windBack(provision));
            if ("library".equals(provision.floor())) LibraryNoise.set(p, LibraryNoise.meter(p) * 0.25);
        }
        return super.finishUsingItem(stack, level, who);
    }
}
