package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ItemRules;
import net.minecraft.ChatFormatting;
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
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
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
        // rf256: whoever it was taken from is told what went (a creature can't be, a player can).
        if (target instanceof ServerPlayer victim) {
            for (ItemStack s : got) {
                victim.displayClientMessage(Component.translatable("message.relicforge.items.stolen", p.getDisplayName(), s.getHoverName())
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
            }
        }
        for (ItemStack s : got) hand(p, s);
        Vec3 at = target.getBoundingBox().getCenter();
        Visuals.cue(ctx, PowerCue.STEAL, at, p.getBoundingBox().getCenter(), 0, 0); // with its pickup sound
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

    /**
     * The creature's loot as if it had died, once per creature ever: players have none to pick, and nothing
     * called up or bound to serve (summons, thralls, dominated mobs) carries any. A picked creature drops
     * only its gear when it dies.
     */
    private static List<ItemStack> pickpocket(ServerLevel level, ServerPlayer p, LivingEntity target) {
        if (target instanceof Player || target.getPersistentData().getBoolean(ItemRules.PICKED) || bound(target)) return List.of();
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
        // rf290: picked only once something was taken: an empty roll mustn't cost it the drops it has when it dies.
        else target.getPersistentData().putBoolean(ItemRules.PICKED, true);
        return out;
    }

    /** Whether {@code e} was called up by a power or serves someone through one: no loot to pick. */
    private static boolean bound(LivingEntity e) {
        return e.getPersistentData().contains(Summons.TAG) || Summons.ownerOf(e) != null
                || e instanceof com.jams.relicforge.entity.Facsimile f && (f.isThrall() || f.isMinion())
                || com.jams.relicforge.rite.DominionService.master(e) != null;
    }

    /** The gear a picked creature wore as it died, so its drops keep that and lose the loot it already gave. */
    private static final Map<java.util.UUID, List<Item>> PICKED_GEAR = new java.util.HashMap<>();

    @SubscribeEvent
    public static void pickedDies(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || !e.getPersistentData().getBoolean(ItemRules.PICKED)) return;
        List<Item> gear = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) if (!e.getItemBySlot(slot).isEmpty()) gear.add(e.getItemBySlot(slot).getItem());
        if (PICKED_GEAR.size() > 256) PICKED_GEAR.clear(); // only ever stale entries whose drops were cancelled
        PICKED_GEAR.put(e.getUUID(), gear);
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOW)
    public static void pickedDrops(LivingDropsEvent event) {
        LivingEntity e = event.getEntity();
        if (!e.getPersistentData().getBoolean(ItemRules.PICKED)) return;
        List<Item> gear = new ArrayList<>(PICKED_GEAR.getOrDefault(e.getUUID(), List.of()));
        PICKED_GEAR.remove(e.getUUID());
        event.getDrops().removeIf(drop -> !gear.remove(drop.getItem().getItem()));
    }

    // --- transmute -----------------------------------------------------------------------------------

    /** How old an item on the ground may be and still turn: a kill's drops, not a stash or a dead player's gear. */
    static final int FRESH_TICKS = 60;
    /** Marks a dead player's dropped belongings, which never turn. */
    private static final String KEPT = "RelicforgeKept";

    /**
     * A tick later (so a kill's drops are there to turn), items within radius of {@code point}, and the offhand.
     * Only plain stacks turn (no names, enchantments or contents), and on the ground only fresh drops; a stack
     * that turns into something that stacks less comes out as several stacks.
     */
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
                    if (item.getAge() > FRESH_TICKS || item.getPersistentData().getBoolean(KEPT)) continue;
                    ItemStack from = item.getItem();
                    int n = allowance(p, e, from);
                    if (n <= 0) continue;
                    ItemStack rest = from.copyWithCount(from.getCount() - n);
                    List<ItemStack> turned = turn(level, e, from.copyWithCount(n));
                    if (turned == null) {
                        refund(p, e, n);
                        continue;
                    }
                    if (!rest.isEmpty()) turned.add(rest); // what the allowance didn't cover stays as it was
                    item.setItem(turned.get(0));
                    for (int i = 1; i < turned.size(); i++) {
                        ItemEntity more = new ItemEntity(level, item.getX(), item.getY(), item.getZ(), turned.get(i));
                        more.setDeltaMovement(item.getDeltaMovement());
                        level.addFreshEntity(more);
                    }
                    any = true;
                }
            }
            if (Boolean.TRUE.equals(e.params().get("hand"))) {
                ItemStack from = p.getOffhandItem();
                int n = allowance(p, e, from);
                List<ItemStack> turned = n > 0 ? turn(level, e, from.copyWithCount(n)) : null;
                if (turned != null) {
                    // What the allowance didn't cover stays in the hand; what turned goes to the inventory.
                    ItemStack rest = from.copyWithCount(from.getCount() - n);
                    if (rest.isEmpty()) {
                        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, turned.get(0));
                        for (int i = 1; i < turned.size(); i++) hand(p, turned.get(i));
                    } else {
                        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, rest);
                        for (ItemStack t : turned) hand(p, t);
                    }
                    Visuals.cue(ctx, PowerCue.TRANSMUTE, p.position(), p.position(), 0.8f, 0);
                } else if (n > 0) {
                    refund(p, e, n);
                }
            }
            // rf256: a ring of glyphs where they turned, light drawn in and a gilded flash, with its sound.
            if (any) Visuals.cue(ctx, PowerCue.TRANSMUTE, point, point, (float) r, 0);
        });
    }

    /**
     * How much of {@code stack} a transmute may turn (rf259): all of it when smelting, else what's left of the player's
     * {@link ItemRules#TRANSMUTE_BUDGET}, so a kill farm with a Midas relic isn't a gold mine.
     */
    private static int allowance(ServerPlayer p, EffectSpec e, ItemStack stack) {
        if (stack.isEmpty() || stack.hasTag()) return 0;
        if (Boolean.TRUE.equals(e.params().get("smelt"))) return stack.getCount();
        return TURNED.computeIfAbsent(p.getUUID(), k -> new ItemRules.Budget()).take(p.level().getGameTime(), stack.getCount());
    }

    /** Gives back allowance taken for a stack that turned out not to change. */
    private static void refund(ServerPlayer p, EffectSpec e, int n) {
        if (Boolean.TRUE.equals(e.params().get("smelt"))) return;
        ItemRules.Budget b = TURNED.get(p.getUUID());
        if (b != null) b.give(n);
    }

    /**
     * What {@code stack} becomes, the same count split into stacks it can hold, or null if it doesn't change.
     * Only plain stacks turn: anything with NBT (named, enchanted, filled, lent or conjured) stays as it is.
     */
    @Nullable
    private static List<ItemStack> turn(ServerLevel level, EffectSpec e, ItemStack stack) {
        if (stack.isEmpty() || stack.hasTag()) return null;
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
        List<ItemStack> out = new ArrayList<>();
        for (int left = stack.getCount(); left > 0; left -= into.getMaxStackSize()) out.add(new ItemStack(into, Math.min(left, into.getMaxStackSize())));
        return out;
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
            Visuals.works(ctx, Visuals.WORKS_ENCHANT, p.position(), p.getLookAngle(), e.str("slot", "hand").equals("armor") ? 1 : 0);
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

    /** {@link #expire} on {@code stack} and on whatever a bundle holds. True if any came off. */
    private static boolean expireAll(ItemStack stack, long now) {
        boolean changed = expire(stack, now);
        if (!(stack.getItem() instanceof net.minecraft.world.item.BundleItem) || !stack.hasTag()) return changed;
        ListTag items = stack.getTag().getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            ItemStack inner = ItemStack.of(items.getCompound(i));
            if (expireAll(inner, now)) {
                items.set(i, inner.save(new CompoundTag()));
                changed = true;
            }
        }
        return changed;
    }

    /** Every lent enchantment off {@code stack} and anything packed inside it. */
    public static void stripAll(ItemStack stack) {
        expireAll(stack, Long.MAX_VALUE);
    }

    /** Whether {@code stack} or anything packed inside it holds a lent enchantment. */
    private static boolean lentAnywhere(ItemStack stack) {
        return expireAll(stack.copy(), Long.MAX_VALUE);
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
            if (any) Visuals.cue(ctx, PowerCue.REPAIR, l.getBoundingBox().getCenter(), l.position(), 0, 0); // rf256, with its sound
        }
    }

    /** When each player was last handed each item by a give (rf259, ItemRules.GIVE_GAP_SECONDS). */
    private static final Map<java.util.UUID, Map<Item, Long>> GIVEN = new java.util.HashMap<>();
    /** Each player's allowance for transmuting into other items (rf259, ItemRules.TRANSMUTE_BUDGET). */
    private static final Map<java.util.UUID, ItemRules.Budget> TURNED = new java.util.HashMap<>();

    public static void give(CastContext ctx, EffectSpec e) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(ItemRules.full(e.str("item", ""))));
        if (item == null || item == net.minecraft.world.item.Items.AIR) return;
        // rf259: a give refills what you carry, and not again for a while, so it's never a farm.
        long now = ctx.level().getGameTime();
        Map<Item, Long> given = GIVEN.computeIfAbsent(p.getUUID(), k -> new java.util.HashMap<>());
        Long last = given.get(item);
        if (last != null && ItemRules.giveCooling(now - last)) return;
        int count = ItemRules.toGive(e, p.getInventory().countItem(item));
        if (count <= 0) return;
        given.put(item, now);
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
            if (expireAll(inv.getItem(i), now) && i == inv.selected) {
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.4f, 0.6f);
            }
        }
    }

    /** A new world starts every give gap and transmute allowance afresh (rf259). */
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        GIVEN.clear();
        TURNED.clear();
    }

    @SubscribeEvent
    public static void tossed(ItemTossEvent event) {
        stripAll(event.getEntity().getItem());
    }

    @SubscribeEvent
    public static void dropped(LivingDropsEvent event) {
        boolean player = event.getEntity() instanceof Player;
        for (ItemEntity e : event.getDrops()) {
            stripAll(e.getItem());
            if (player) e.getPersistentData().putBoolean(KEPT, true); // a dead player's things never transmute
        }
    }

    /** Hung in a frame, put on an armour stand or handed to an allay: the lent enchantment stays behind. */
    @SubscribeEvent
    public static void handedOver(PlayerInteractEvent.EntityInteractSpecific event) {
        handOver(event.getEntity(), event.getTarget(), event.getHand());
    }

    @SubscribeEvent
    public static void handedOver(PlayerInteractEvent.EntityInteract event) {
        handOver(event.getEntity(), event.getTarget(), event.getHand());
    }

    private static void handOver(Player p, net.minecraft.world.entity.Entity target, net.minecraft.world.InteractionHand hand) {
        if (p.level().isClientSide()) return;
        if (!(target instanceof net.minecraft.world.entity.decoration.ItemFrame || target instanceof net.minecraft.world.entity.decoration.ArmorStand
                || target instanceof net.minecraft.world.entity.animal.allay.Allay)) return;
        ItemStack held = p.getItemInHand(hand);
        if (lentAnywhere(held)) stripAll(held);
    }

    @SubscribeEvent
    public static void stored(PlayerContainerEvent.Close event) {
        for (Slot slot : event.getContainer().slots) {
            if (slot.container instanceof Inventory) continue;
            ItemStack s = slot.getItem();
            if (lentAnywhere(s)) {
                stripAll(s);
                slot.setChanged();
            }
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Container inv = event.getEntity().getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) stripAll(inv.getItem(i));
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
