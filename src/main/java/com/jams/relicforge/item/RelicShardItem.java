package com.jams.relicforge.item;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * A relic shard. Its NBT holds only a rarity and the affinity of the creature that dropped it,
 * so shards from the same kind of creature stack. Hold use with ten of one rarity in the
 * inventory to fuse them into a relic; the shards' affinities steer what comes out.
 */
public class RelicShardItem extends Item {
    public static final String RARITY = "ShardRarity";
    public static final String AFFINITY = "ShardAffinity";
    private static final int FUSE_TICKS = 32;

    public RelicShardItem(Properties properties) {
        super(properties);
    }

    // --- NBT ---------------------------------------------------------------------------------

    public static ItemStack create(Rarity rarity, Set<String> affinity, int count) {
        ItemStack stack = new ItemStack(ModItems.RELIC_SHARD.get(), count);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(RARITY, rarity.id());
        if (!affinity.isEmpty()) {
            ListTag list = new ListTag();
            for (String a : new TreeSet<>(affinity)) list.add(StringTag.valueOf(a)); // sorted, so equal sets stack
            tag.put(AFFINITY, list);
        }
        return stack;
    }

    public static Optional<Rarity> rarity(ItemStack stack) {
        if (!(stack.getItem() instanceof RelicShardItem)) return Optional.empty();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(RARITY)) return Optional.empty();
        try {
            return Optional.of(Rarity.byId(tag.getString(RARITY)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static Set<String> affinity(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        Set<String> out = new TreeSet<>();
        if (tag == null) return out;
        ListTag list = tag.getList(AFFINITY, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }

    /** Shards of {@code rarity} across the whole inventory. */
    public static int count(Inventory inventory, Rarity rarity) {
        int n = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack s = inventory.getItem(i);
            if (rarity(s).filter(r -> r == rarity).isPresent()) n += s.getCount();
        }
        return n;
    }

    // --- fusing ------------------------------------------------------------------------------

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Optional<Rarity> rarity = rarity(stack);
        if (rarity.isEmpty()) return InteractionResultHolder.pass(stack);
        int have = count(player.getInventory(), rarity.get());
        if (have < RelicGenerator.SHARDS_PER_RELIC) {
            if (!level.isClientSide()) {
                player.displayClientMessage(Component.translatable("message.relicforge.shards_needed",
                        RelicGenerator.SHARDS_PER_RELIC, rarityName(rarity.get()), have).withStyle(ChatFormatting.YELLOW), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return FUSE_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    /** Shards gather in the hand while use is held. */
    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (!(level instanceof ServerLevel server) || remaining % 4 != 0) return;
        rarity(stack).ifPresent(r -> {
            float fraction = 1f - remaining / (float) FUSE_TICKS;
            Vec3 hand = user.getEyePosition().add(user.getLookAngle().scale(0.6)).add(0, -0.3, 0);
            Visuals.send(server, VfxPacket.Kind.CHARGE, preview(r, stack), hand, hand, 0.6f, fraction);
            server.playSound(null, user.blockPosition(), SoundEvents.AMETHYST_CLUSTER_STEP, SoundSource.PLAYERS, 0.6f, 0.8f + fraction);
        });
    }

    /** A stand-in genome for colouring the charge effect; the real roll happens on finish. */
    private static RelicGenome preview(Rarity rarity, ItemStack stack) {
        return RelicContent.generator().generate(rarity, Seeds.ofString(String.join(",", affinity(stack))), affinity(stack));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(user instanceof ServerPlayer player) || !(level instanceof ServerLevel server)) return stack;
        Optional<Rarity> rarity = rarity(stack);
        if (rarity.isEmpty()) return stack;
        Inventory inv = player.getInventory();
        if (count(inv, rarity.get()) < RelicGenerator.SHARDS_PER_RELIC) return stack;

        // Take ten: the held stack first, then the rest of the inventory in slot order.
        long rollIndex = SpatialCore.get(player).map(SpatialCore::nextShardRoll).orElse(0L);
        long base = Seeds.combine(Seeds.combine(shardSalt(server), player.getUUID().getMostSignificantBits()
                ^ player.getUUID().getLeastSignificantBits()), rollIndex);
        List<RelicGenerator.Shard> shards = new ArrayList<>();
        int need = RelicGenerator.SHARDS_PER_RELIC;
        need -= takeFrom(stack, rarity.get(), need, base, shards);
        for (int i = 0; i < inv.getContainerSize() && need > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s == stack) continue;
            need -= takeFrom(s, rarity.get(), need, base, shards);
        }
        finish(player, server, shards);
        return stack;
    }

    /**
     * Fuses ten shards the player picked in the Sub-space Pocket (P8 A): the same roll as fusing from the hand, but
     * with exactly the affinities chosen.
     */
    public static void fuse(ServerPlayer player, List<ItemStack> chosen) {
        ServerLevel server = player.serverLevel();
        long rollIndex = SpatialCore.get(player).map(SpatialCore::nextShardRoll).orElse(0L);
        long base = Seeds.combine(Seeds.combine(shardSalt(server), player.getUUID().getMostSignificantBits()
                ^ player.getUUID().getLeastSignificantBits()), rollIndex);
        List<RelicGenerator.Shard> shards = new ArrayList<>();
        int need = RelicGenerator.SHARDS_PER_RELIC;
        for (ItemStack s : chosen) {
            Optional<Rarity> r = rarity(s);
            if (r.isPresent()) need -= takeFrom(s.copy(), r.get(), need, base, shards);
        }
        if (shards.size() != RelicGenerator.SHARDS_PER_RELIC) return;
        finish(player, server, shards);
    }

    private static void finish(ServerPlayer player, ServerLevel server, List<RelicGenerator.Shard> shards) {
        RelicGenome relic = RelicContent.generator().fromShards(shards);
        ItemStack result = RelicNbt.toStack(relic);
        if (!player.getInventory().add(result)) player.drop(result, false);

        Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.8));
        Visuals.send(server, VfxPacket.Kind.RUPTURE, relic, at, at, 1.2f, 1);
        server.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1f, 0.7f);
        server.playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1f, 1.2f);
        player.displayClientMessage(Component.translatable("message.relicforge.shards_fused",
                Component.literal(relic.name()).withStyle(RelicItem.color(relic.rarity()))), true);
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/fuse");
    }

    /** Moves up to {@code max} shards of {@code rarity} out of {@code s}, each with its own seed. */
    private static int takeFrom(ItemStack s, Rarity rarity, int max, long base, List<RelicGenerator.Shard> into) {
        if (s.isEmpty() || rarity(s).filter(r -> r == rarity).isEmpty()) return 0;
        int take = Math.min(max, s.getCount());
        Set<String> affinity = affinity(s);
        for (int k = 0; k < take; k++) {
            into.add(new RelicGenerator.Shard(Seeds.combine(base, into.size()), rarity, affinity));
        }
        s.shrink(take);
        return take;
    }

    /** Per-world salt so shard rolls can't be predicted across worlds. */
    private static long shardSalt(ServerLevel level) {
        return Seeds.combine(level.getServer().overworld().getSeed(), Seeds.ofString("relicforge:shards"));
    }

    // --- presentation ------------------------------------------------------------------------

    private static MutableComponent rarityName(Rarity rarity) {
        return Component.translatable("rarity.relicforge." + rarity.id()).withStyle(RelicItem.color(rarity));
    }

    @Override
    public Component getName(ItemStack stack) {
        return rarity(stack).<Component>map(r -> Component.translatable("item.relicforge.relic_shard.ranked",
                        Component.translatable("rarity.relicforge." + r.id())).withStyle(RelicItem.color(r)))
                .orElseGet(() -> super.getName(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Set<String> affinity = affinity(stack);
        if (!affinity.isEmpty()) {
            MutableComponent list = Component.empty();
            int i = 0;
            for (String a : affinity) {
                if (i++ > 0) list.append(", ");
                list.append(affinityName(a));
            }
            tooltip.add(Component.translatable("tooltip.relicforge.shard_affinity", list).withStyle(ChatFormatting.DARK_AQUA));
        }
        tooltip.add(Component.translatable("tooltip.relicforge.shard_use", RelicGenerator.SHARDS_PER_RELIC).withStyle(ChatFormatting.GRAY));
    }

    /** "element:fire" reads as "Fire", "lobbed_flask" as "Lobbed Flask". */
    public static Component affinityName(String tag) {
        String id = tag.contains(":") ? tag.substring(tag.indexOf(':') + 1) : tag;
        return Component.translatableWithFallback("affinity.relicforge." + id, RelicItem.pretty(id));
    }
}
