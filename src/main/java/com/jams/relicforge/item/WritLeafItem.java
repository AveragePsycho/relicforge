package com.jams.relicforge.item;

import com.jams.relicforge.rune.WritLeaves;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Writ Leaf (design automation/inscriptions/writs-design.md section 7): a leaf torn from a grand writ, found in
 * endgame loot. It shows one of this world's lost words of one grand work, as a picture of the folio with that word
 * alone cut in its chamber. Which word it holds is settled the first time it's carried in this world.
 */
public class WritLeafItem extends Item {
    public WritLeafItem(Properties p) {
        super(p);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (level instanceof ServerLevel sl && !WritLeaves.read(stack)) WritLeaves.fill(stack, sl, holder instanceof Player p ? p : null);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (!WritLeaves.read(st)) return InteractionResultHolder.pass(st);
        if (level.isClientSide) {
            String kind = WritLeaves.kind(st), word = WritLeaves.word(st);
            int writ = WritLeaves.writ(st), chamber = WritLeaves.chamber(st);
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.WritLeafScreen.open(kind, writ, chamber, word));
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack st, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.writ_leaf.desc").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        if (WritLeaves.read(st)) tip.add(Component.translatable("rune.relicforge.name." + WritLeaves.kind(st)).withStyle(ChatFormatting.GOLD));
    }
}
