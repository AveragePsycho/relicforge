package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ItemRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.GrindstoneEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The item primitives in play (rules in core.compose.ItemRules): steal, transmute, enchant, repair and give,
 * for players only. Lent enchantments ride on their item as {@link ItemRules#LENT} NBT (the enchantment, the
 * level it lent, the level the item had, when it ends) and come off when their time runs out (checked every
 * second through the player's inventory) or when anyone tries to keep them: tossed, stored in a container,
 * dropped on death, taken to an anvil or a grindstone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ItemWorks {
    private ItemWorks() {}

    /** The player a power belongs to, or null for a relic-bearing mob (which never works items). */
    @Nullable
    private static ServerPlayer player(CastContext ctx) {
        ServerPlayer p = ctx.player();
        return p != null && ctx.caster() == p ? p : null;
    }

    /** Puts {@code stack} in {@code p}'s inventory, or at their feet when it's full. */
    private static void hand(ServerPlayer p, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!p.getInventory().add(stack) && !stack.isEmpty()) p.drop(stack, false);
    }

    // --- steal ---------------------------------------------------------------------------------------

    public static void steal(CastContext ctx, EffectSpec e, @Nullable LivingEntity target) {
        ServerPlayer p = player(ctx);
        if (p == null || target == null || target == p || !target.isAlive() || EffectPrimitives.boss(target)) return;
        // rf245: never from a friend, their pets or anyone PvP protects (no attacker shows up for vanilla to refuse).
        if (!com.jams.relicforge.support.Allies.foe(p, target)) return;
        if (ctx.level().random.nextDouble() >= e.num("chance", 1)) return;
        List<ItemStack> got = e.str("mode", "held").equals("pickpocket") ? pickpocket(ctx.level(), p, target) : held(target);
        if (got.isEmpty()) return;
        for (ItemStack s : got) hand(p, s);
        Vec3 at = target.getBoundingBox().getCenter();
        Visuals.line(ctx, at, p.getBoundingBox().getCenter(), 2);
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 0.7f);
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** What the creature holds (main hand first): a mob's weapon or a player's held item. Lent and conjured things aren't taken. */
    private static List<ItemStack> held(LivingEntity target) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack s = target.getItemBySlot(slot);
            if (s.isEmpty() || com.jams.relicforge.item.ConjuredItem.isConjured(s)) continue;
            strip(s);
            target.setItemSlot(slot, ItemStack.EMPTY);
            if (target instanceof Mob m) m.setDropChance(slot, 0);
            return List.of(s);
        }
        return List.of();
    }

    /** The creature's loot as if it had died, once per creature ever (players have none to pick). */
    private static List<ItemStack> pickpocket(ServerLevel level, ServerPlayer p, LivingEntity target) {
        if (target instanceof Player || target.getPersistentData().getBoolean(ItemRules.PICKED)) return List.of();
        target.getPersistentData().putBoolean(ItemRules.PICKED, true);
        LootTable table = level.getServer().getLootData().getLootTable(target.getLootTable());
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, target)
                .withParameter(LootContextParams.ORIGIN, target.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(p))
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, p)
                .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, p)
                .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, p)
                .withLuck(p.getLuck())
                .create(LootContextParamSets.ENTITY);
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : table.getRandomItems(params)) if (!s.isEmpty()) out.add(s);
        if (out.isEmpty()) p.displayClientMessage(Component.translatable("message.relicforge.items.empty_pockets"), true);
        return out;
    }

    // --- transmute -----------------------------------------------------------------------------------

    /** A tick later (so a kill's drops are there to turn), items within radius of {@code point}, and the offhand. */
    public static void transmute(CastContext ctx, EffectSpec e, Vec3 point) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        ServerLevel level = ctx.level();
        RelicScheduler.later(1, () -> {
            if (!p.isAlive() || p.level() != level) return;
            boolean any = false;
            double r = e.num("radius", 3);
            if (r > 0) {
                for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(point, point).inflate(r))) {
                    ItemStack turned = turn(level, e, item.getItem());
                    if (turned == null) continue;
                    item.setItem(turned);
                    level.sendParticles(ParticleTypes.WAX_ON, item.getX(), item.getY() + 0.3, item.getZ(), 6, 0.15, 0.15, 0.15, 0.4);
                    any = true;
                }
            }
            if (Boolean.TRUE.equals(e.params().get("hand"))) {
                ItemStack turned = turn(level, e, p.getOffhandItem());
                if (turned != null) {
                    p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, turned);
                    any = true;
                }
            }
            if (any) RelicSounds.play(level, point.x, point.y, point.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9f, 1.6f);
        });
    }

    /** What {@code stack} becomes, same count, or null if it doesn't change. Lent and conjured things don't. */
    @Nullable
    private static ItemStack turn(ServerLevel level, EffectSpec e, ItemStack stack) {
        if (stack.isEmpty() || com.jams.relicforge.item.ConjuredItem.isConjured(stack) || lent(stack)) return null;
        Item into;
        if (Boolean.TRUE.equals(e.params().get("smelt"))) {
            ItemStack result = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SimpleContainer(stack.copyWithCount(1)), level)
                    .map(rec -> rec.getResultItem(level.registryAccess())).orElse(ItemStack.EMPTY);
            if (result.isEmpty()) return null;
            into = result.getItem();
        } else {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            List<String> tags = stack.getTags().map(t -> t.location().toString()).toList();
            String to = ItemRules.transmuted(ItemRules.into(e), String.valueOf(id), tags);
            if (to == null) return null;
            into = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(to));
            if (into == null || into == net.minecraft.world.item.Items.AIR) return null;
        }
        if (into == stack.getItem()) return null;
        return new ItemStack(into, Math.min(stack.getCount(), into.getMaxStackSize()));
    }

    // --- enchant -------------------------------------------------------------------------------------

    /** Lends the enchantment to the caster's held item or worn armour, where each can take it. */
    public static void enchant(CastContext ctx, EffectSpec e, int ticks) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        Enchantment ench = ForgeRegistries.ENCHANTMENTS.getValue(ResourceLocation.tryParse(ItemRules.full(e.str("enchantment", ""))));
        if (ench == null) return;
        int level = Math.max(1, Math.min(ItemRules.MAX_ENCHANT_LEVEL, e.integer("level", 1)));
        long until = ctx.level().getGameTime() + Math.max(20, ticks);
        boolean any = false;
        List<ItemStack> on = e.str("slot", "hand").equals("armor")
                ? List.of(p.getItemBySlot(EquipmentSlot.HEAD), p.getItemBySlot(EquipmentSlot.CHEST), p.getItemBySlot(EquipmentSlot.LEGS),
                p.getItemBySlot(EquipmentSlot.FEET))
                : List.of(p.getMainHandItem());
        for (ItemStack s : on) any |= lend(s, ench, level, until);
        if (any) {
            RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.9f, 1.2f);
            ctx.level().sendParticles(ParticleTypes.ENCHANT, p.getX(), p.getY() + 1.2, p.getZ(), 30, 0.4, 0.6, 0.4, 0.8);
        } else {
            p.displayClientMessage(Component.translatable("message.relicforge.items.cant_enchant", ench.getFullname(level)), true);
        }
    }

    /** Lends {@code ench} at {@code level} to {@code stack} until {@code until}; false when it can't take it. */
    private static boolean lend(ItemStack stack, Enchantment ench, int level, long until) {
        if (stack.isEmpty() || com.jams.relicforge.item.ConjuredItem.isConjured(stack) || !ench.canEnchant(stack)) return false;
        String id = String.valueOf(ForgeRegistries.ENCHANTMENTS.getKey(ench));
        Map<Enchantment, Integer> map = EnchantmentHelper.getEnchantments(stack);
        ListTag lent = stack.getOrCreateTag().getList(ItemRules.LENT, Tag.TAG_COMPOUND);
        CompoundTag entry = null;
        for (int i = 0; i < lent.size(); i++) if (lent.getCompound(i).getString("id").equals(id)) entry = lent.getCompound(i);
        int own = entry != null ? entry.getInt("was") : map.getOrDefault(ench, 0);
        if (entry == null) {
            // Any enchantment already on it that it can't sit beside (Sharpness and Smite) stops it, even one that was lent too.
            for (Enchantment other : map.keySet()) if (other != ench && !other.isCompatibleWith(ench)) return false;
            entry = new CompoundTag();
            entry.putString("id", id);
            entry.putInt("was", own);
            lent.add(entry);
        }
        int now = ItemRules.lentLevel(own, level);
        entry.putInt("level", now);
        entry.putLong("until", Math.max(until, entry.getLong("until")));
        map.put(ench, now);
        EnchantmentHelper.setEnchantments(map, stack);
        stack.getOrCreateTag().put(ItemRules.LENT, lent);
        return true;
    }

    /** Whether {@code stack} holds a lent enchantment. */
    public static boolean lent(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(ItemRules.LENT);
    }

    /** Takes back lent enchantments that ended by {@code now} (all of them for {@code now} = MAX). True if any came off. */
    private static boolean expire(ItemStack stack, long now) {
        if (!lent(stack)) return false;
        ListTag lent = stack.getTag().getList(ItemRules.LENT, Tag.TAG_COMPOUND);
        Map<Enchantment, Integer> map = EnchantmentHelper.getEnchantments(stack);
        boolean changed = false;
        for (int i = lent.size() - 1; i >= 0; i--) {
            CompoundTag entry = lent.getCompound(i);
            if (entry.getLong("until") > now) continue;
            Enchantment ench = ForgeRegistries.ENCHANTMENTS.getValue(ResourceLocation.tryParse(entry.getString("id")));
            if (ench != null && map.getOrDefault(ench, 0) == entry.getInt("level")) { // someone else's change wins
                if (entry.getInt("was") > 0) map.put(ench, entry.getInt("was"));
                else map.remove(ench);
            }
            lent.remove(i);
            changed = true;
        }
        if (!changed) return false;
        EnchantmentHelper.setEnchantments(map, stack);
        if (lent.isEmpty()) stack.getTag().remove(ItemRules.LENT);
        return true;
    }

    /** Every lent enchantment off {@code stack} now. */
    public static void strip(ItemStack stack) {
        expire(stack, Long.MAX_VALUE);
    }

    // --- repair and give -----------------------------------------------------------------------------

    public static void repair(CastContext ctx, EffectSpec e, List<LivingEntity> who) {
        if (player(ctx) == null) return;
        double share = e.num("share", 0.1);
        String slot = e.str("slot", "hand");
        for (LivingEntity l : who) {
            boolean any = false;
            for (EquipmentSlot s : EquipmentSlot.values()) {
                boolean hand = s.getType() == EquipmentSlot.Type.HAND;
                if (slot.equals("hand") && !hand || slot.equals("armor") && hand) continue;
                ItemStack st = l.getItemBySlot(s);
                if (!st.isDamageableItem() || !st.isDamaged()) continue;
                st.setDamageValue(st.getDamageValue() - ItemRules.repaired(st.getMaxDamage(), st.getDamageValue(), share));
                any = true;
            }
            if (any) {
                ctx.level().sendParticles(ParticleTypes.WAX_OFF, l.getX(), l.getY() + 1, l.getZ(), 10, 0.3, 0.5, 0.3, 0.6);
                RelicSounds.play(ctx.level(), l.getX(), l.getY(), l.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.35f, 1.6f);
            }
        }
    }

    public static void give(CastContext ctx, EffectSpec e) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(ItemRules.full(e.str("item", ""))));
        if (item == null || item == net.minecraft.world.item.Items.AIR) return;
        int count = Math.max(1, Math.min(ItemRules.MAX_GIVE, e.integer("count", 1)));
        while (count > 0) {
            int n = Math.min(count, item.getMaxStackSize());
            hand(p, new ItemStack(item, n));
            count -= n;
        }
        Visuals.conjure(ctx.level(), ctx.genome(), p.position().add(0, 1, 0), p.getLookAngle());
        RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7f, 1.5f);
    }

    // --- keeping lent enchantments honest -------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        long now = p.level().getGameTime();
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (expire(inv.getItem(i), now) && i == inv.selected) {
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.4f, 0.6f);
            }
        }
    }

    @SubscribeEvent
    public static void tossed(ItemTossEvent event) {
        strip(event.getEntity().getItem());
    }

    @SubscribeEvent
    public static void dropped(LivingDropsEvent event) {
        for (ItemEntity e : event.getDrops()) strip(e.getItem());
    }

    @SubscribeEvent
    public static void stored(PlayerContainerEvent.Close event) {
        for (Slot slot : event.getContainer().slots) {
            if (slot.container instanceof Inventory) continue;
            ItemStack s = slot.getItem();
            if (lent(s)) {
                strip(s);
                slot.setChanged();
            }
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Container inv = event.getEntity().getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) strip(inv.getItem(i));
    }

    @SubscribeEvent
    public static void anvil(AnvilUpdateEvent event) {
        if (lent(event.getLeft()) || lent(event.getRight())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void grindstone(GrindstoneEvent.OnPlaceItem event) {
        if (lent(event.getTopItem()) || lent(event.getBottomItem())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!lent(stack) || event.getEntity() == null) return;
        long now = event.getEntity().level().getGameTime();
        ListTag lent = stack.getTag().getList(ItemRules.LENT, Tag.TAG_COMPOUND);
        for (int i = 0; i < lent.size(); i++) {
            CompoundTag entry = lent.getCompound(i);
            Enchantment ench = ForgeRegistries.ENCHANTMENTS.getValue(ResourceLocation.tryParse(entry.getString("id")));
            if (ench == null) continue;
            long left = Math.max(0, (entry.getLong("until") - now) / 20);
            event.getToolTip().add(Component.translatable("tooltip.relicforge.items.lent", ench.getFullname(entry.getInt("level")), left)
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
