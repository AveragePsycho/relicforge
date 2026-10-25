package com.jams.relicforge.alchemy;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Toxicity;
import com.jams.relicforge.registry.AlchemyEffects;
import com.jams.relicforge.registry.ModAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/** Alchemy's hooks (rf108): oiled blows, toxicity draining with Vitality, an oiled weapon's tooltip, discoveries. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AlchemyEvents {
    private AlchemyEvents() {}

    /** How often Vitality takes extra toxicity off. */
    private static final int DRAIN_TICKS = 100;
    private static final String DISCOVERED = "relicforge:brewed";

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || event.getAmount() <= 0) return;
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        ItemStack weapon = attacker.getMainHandItem();
        if (BrewNbt.oilBlows(weapon) > 0) AlchemyService.oilBlow(attacker, weapon, victim);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER) return;
        Player p = event.player;
        if (p.tickCount % DRAIN_TICKS != 0) return;
        MobEffectInstance tox = p.getEffect(AlchemyEffects.TOXICITY.get());
        if (tox == null) return;
        double vitality = p.getAttributeValue(ModAttributes.CORE.get(com.jams.relicforge.core.stats.Attribute.VITALITY).get());
        int extra = Toxicity.extraDrainPerSecond(vitality) * DRAIN_TICKS / 20;
        if (extra > 0) AlchemyService.setToxicity(p, Toxicity.fromTicks(Math.max(0, tox.getDuration() - extra)));
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        int blows = BrewNbt.oilBlows(stack);
        if (blows <= 0) return;
        BrewNbt.oil(stack).ifPresent(b -> event.getToolTip().add(1, Component.translatable("tooltip.relicforge.brew.oiled",
                BrewText.name(b), blows).withStyle(ChatFormatting.GOLD)));
    }

    /** The first time a player drinks an effect, it's named to them (and kept for the guide). */
    public static void discovered(ServerPlayer p, Brew brew) {
        CompoundTag data = data(p);
        ListTag list = data.getList(DISCOVERED, Tag.TAG_STRING);
        Set<String> known = new HashSet<>();
        for (Tag t : list) known.add(t.getAsString());
        for (BrewEffect e : brew.effects()) {
            if (!known.add(e.aspect())) continue;
            list.add(StringTag.valueOf(e.aspect()));
            p.displayClientMessage(Component.translatable("message.relicforge.alchemy.discovered", Brewing.noun(e.aspect()))
                    .withStyle(ChatFormatting.AQUA), true); // P4: a record on the action bar, not chat
        }
        data.put(DISCOVERED, list);
    }

    public static Set<String> discoveries(Player p) {
        Set<String> out = new HashSet<>();
        for (Tag t : data(p).getList(DISCOVERED, Tag.TAG_STRING)) out.add(t.getAsString());
        return out;
    }

    /** The player's data that outlives death. */
    private static CompoundTag data(Player p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static final String BREWS = "relicforge_brews";
    /** One percent wider per finished brew, up to a quarter (rf113). */
    public static final int MASTERY_CAP = 25;

    public static void brewed(Player p) {
        CompoundTag d = data(p);
        d.putInt(BREWS, d.getInt(BREWS) + 1);
    }

    public static int mastery(Player p) {
        return Math.min(MASTERY_CAP, data(p).getInt(BREWS));
    }
}
