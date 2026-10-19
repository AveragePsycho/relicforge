package com.jams.relicforge.glass;

import com.jams.relicforge.core.glass.GlassCollection;
import com.jams.relicforge.core.glass.GlassSpec;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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

/**
 * A boss trapped in a mirror for good (Looking-Glass, Mythic): a hand mirror its reflection still moves in. Use it
 * to send that reflection out as a decoy (GlassService.decoy) for {@link #DECOY_SECONDS}; it rests a minute after.
 */
public class TrappedReflectionItem extends Item {
    /** On the stack: the trophy, as GlassCollection keeps one. */
    static final String TAG = "Reflection";
    public static final int DECOY_SECONDS = 15;

    public TrappedReflectionItem(Properties props) {
        super(props.stacksTo(1).rarity(Rarity.EPIC).fireResistant());
    }

    public static ItemStack of(GlassCollection.Trophy t) {
        ItemStack stack = new ItemStack(ModItems.TRAPPED_REFLECTION.get());
        CompoundTag tag = new CompoundTag();
        tag.putString("Type", t.type());
        tag.putString("Name", t.name());
        tag.putBoolean("Custom", t.custom());
        tag.putString("Nbt", t.nbt());
        stack.getOrCreateTag().put(TAG, tag);
        return stack;
    }

    @Nullable
    static GlassCollection.Trophy trophy(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(TAG)) return null;
        CompoundTag t = root.getCompound(TAG);
        return GlassCollection.Trophy.of("item", t.getString("Type"), t.getString("Name"), t.getBoolean("Custom"), t.getString("Nbt"), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        GlassCollection.Trophy t = trophy(stack);
        if (t == null) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer sp && GlassService.decoy(sp, t, DECOY_SECONDS * 20)) {
            player.getCooldowns().addCooldown(this, GlassSpec.ITEM_REST * 20);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        GlassCollection.Trophy t = trophy(stack);
        if (t != null) {
            lines.add(Component.translatable("item.relicforge.trapped_reflection.holds",
                    t.custom() ? Component.literal(t.name()) : Component.translatable(t.name())).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("item.relicforge.trapped_reflection.use", DECOY_SECONDS).withStyle(ChatFormatting.DARK_GRAY));
    }
}
