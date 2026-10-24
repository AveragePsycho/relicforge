package com.jams.relicforge.seal;

import com.jams.relicforge.core.seal.Sealed;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * A sealed talisman taken out of a Seals relic's case (cornerstone 26): a paper slip holding one thing as it went in.
 * Anyone can use it to let that thing out where they look (SealService.release); it can be traded, given, or put back
 * into a Seals relic's case from the panel.
 */
public class SealTalismanItem extends Item {
    /** On the stack: the sealed thing, as core.seal.Sealed JSON. */
    static final String TAG = "RelicSealed";

    public SealTalismanItem(Properties props) {
        super(props.stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    public static ItemStack of(Sealed s) {
        ItemStack stack = new ItemStack(ModItems.SEAL_TALISMAN.get());
        stack.getOrCreateTag().putString(TAG, s.toJson());
        return stack;
    }

    @Nullable
    public static Sealed sealed(ItemStack stack) {
        if (!(stack.getItem() instanceof SealTalismanItem) || stack.getTag() == null || !stack.getTag().contains(TAG)) return null;
        return Sealed.fromJson(stack.getTag().getString(TAG));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Sealed s = sealed(stack);
        if (s == null) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer sp && SealService.release(sp, s)) {
            if (!sp.getAbilities().instabuild) stack.shrink(1);
            player.getCooldowns().addCooldown(this, 20);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return sealed(stack) != null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        Sealed s = sealed(stack);
        if (s == null) return;
        lines.add(Component.translatable("item.relicforge.seal_talisman.holds", Component.translatable("panel.relicforge.seals.kind." + s.kind()),
                text(s.name())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.relicforge.seal_talisman.use").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** A panel text (core.ui.panel.Txt) as a component: its key or its literal words. */
    static MutableComponent text(Map<String, Object> t) {
        if (t.get("s") instanceof String lit) return Component.literal(lit);
        return Component.translatable(String.valueOf(t.getOrDefault("k", "")));
    }
}
