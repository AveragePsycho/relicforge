package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.item.ConjuredThrowableItem;
import com.jams.relicforge.item.ConjuredWeaponItem;
import com.jams.relicforge.leaf.LeafPaths;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.Map;
import java.util.UUID;

/**
 * Phantom Arms (New Leaf, a new Path with its Illumination; depth pass step 5e). The rule: made weapons slip from your
 * grip into your pack (tools stay), but what your relics conjure never fades while you carry it, and your conjured
 * weapons grow with every so many kills made with them this run ({@link PathRules#phantomGrowth}). Branches: Armoury
 * (Keen Edge, Spectral Reach, War Chest; Arsenal: a relic's conjures stack up to three), Thrower (Quick Hands, Return
 * Flight; Boomerang: every other throw comes back), Ghost Temper (Tempered Ghost, Phantom Guard; Ghost Steel: a conjured
 * weapon takes the enchantments of the best made weapon in your pack). Trials: two hundred kills with conjured weapons,
 * an elite killed with one, a boss beaten holding one, a conjured weapon grown all the way.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendPhantom {
    private AscendPhantom() {}

    static final int LILAC = 0x9A8AD8;
    private static final UUID GROWTH = LeafPaths.modifierId("leaf/phantom_growth"), REACH = LeafPaths.modifierId("leaf/phantom_reach");
    /** As long as never (a conjure's lifetime while a walker carries it). */
    static final int FOREVER = Integer.MAX_VALUE / 4;
    /** War Chest: the growth's cap instead. Tempered Ghost: kills a step instead. Spectral Reach: blocks of reach. */
    static final double WAR_CHEST = 12, SPECTRAL_REACH = 1;
    static final int TEMPERED_GHOST = 5;
    /** Arsenal: conjures of one relic held at once. Phantom Guard: taken while holding a conjured weapon. */
    static final int ARSENAL = 3;
    static final double PHANTOM_GUARD = 0.9;
    /** Return Flight and Boomerang: a throw costs nothing one time in this many. */
    static final int RETURN_FLIGHT = 4, BOOMERANG = 2;

    private static final class Live {
        int throwsMade;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.PHANTOM_ARMS, id);
    }

    private static ServerPlayer walker(UUID owner) {
        var server = ServerLifecycleHooks.getCurrentServer();
        ServerPlayer p = owner == null || server == null ? null : server.getPlayerList().getPlayer(owner);
        return p != null && AscendKit.walks(p, Path.PHANTOM_ARMS) ? p : null;
    }

    /** A conjure's lifetime: as long as never for a walker. */
    public static int life(UUID owner, int lifetime) {
        return walker(owner) != null ? FOREVER : lifetime;
    }

    /** Quick Hands: a throwable conjure comes with one more. */
    public static int charges(UUID owner, Item item, int count) {
        ServerPlayer p = item instanceof ConjuredThrowableItem ? walker(owner) : null;
        return p != null && has(p, "quick_hands") ? count + 1 : count;
    }

    /** Arsenal: how many earlier conjures of one relic a new one leaves in place. */
    public static int keeps(ServerPlayer p) {
        return has(p, "arsenal") ? ARSENAL - 1 : 0;
    }

    /** Return Flight and Boomerang: whether this throw comes back (costs nothing). */
    public static boolean returns(ServerPlayer p) {
        int every = has(p, "boomerang") ? BOOMERANG : has(p, "return_flight") ? RETURN_FLIGHT : 0;
        if (every == 0) return false;
        Live l = LIVE.of(p);
        boolean back = ++l.throwsMade % every == 0;
        if (back) p.level().playSound(null, p.blockPosition(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8f, 1.2f);
        return back;
    }

    /** A made weapon (what slips from a walker's grip). */
    static boolean made(ItemStack s) {
        if (s.isEmpty() || ConjuredItem.isConjured(s)) return false;
        Item item = s.getItem();
        if (item instanceof com.jams.relicforge.artifact.ArtifactItem a)
            return a.kind().category == com.jams.relicforge.core.artifact.ArtifactCategory.WEAPON;
        return item instanceof SwordItem || item instanceof ProjectileWeaponItem || item instanceof TridentItem;
    }

    private static int kills(ServerPlayer p) {
        return SpatialCore.get(p).map(c -> c.stats().leaf().ascend().counter("phantom_kills")).orElse(0);
    }

    static double growth(ServerPlayer p) {
        return PathRules.phantomGrowth(kills(p), has(p, "tempered_ghost") ? TEMPERED_GHOST : PathRules.PHANTOM_KILLS,
                has(p, "war_chest") ? WAR_CHEST : PathRules.PHANTOM_MAX);
    }

    private static boolean wielding(LivingEntity p) {
        return p.getMainHandItem().getItem() instanceof ConjuredWeaponItem;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && wielding(p) && has(p, "phantom_guard"))
            event.setAmount(event.getAmount() * (float) PHANTOM_GUARD);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.PHANTOM_ARMS)) if (wielding(p)) AscendService.advance(p, "phantom_boss", 1);
        if (!(event.getSource().getEntity() instanceof ServerPlayer k) || !AscendKit.walks(k, Path.PHANTOM_ARMS) || !wielding(k)) return;
        AscendService.advance(k, "phantom_kills", 1);
        if (AscendKit.elite(dead)) AscendService.advance(k, "phantom_elite", 1);
        SpatialCore.get(k).ifPresent(c -> {
            AscendBook b = c.stats().leaf().ascend();
            double was = growth(k);
            b.count("phantom_kills", 1);
            c.stats().markDirty();
            double now = growth(k);
            if (now > was) AscendKit.motes(k, LILAC, 8, 0.8f);
            if (now >= (has(k, "war_chest") ? WAR_CHEST : PathRules.PHANTOM_MAX)) AscendService.advance(k, "phantom_growth", 1);
        });
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 6) return;
        boolean phantom = AscendKit.walks(p, Path.PHANTOM_ARMS);
        boolean wield = phantom && wielding(p);
        LeafPaths.modifier(p, Attributes.ATTACK_DAMAGE, GROWTH, wield ? growth(p) : 0, AttributeModifier.Operation.ADDITION);
        LeafPaths.modifier(p, ForgeMod.ENTITY_REACH.get(), REACH, wield && has(p, "spectral_reach") ? SPECTRAL_REACH : 0,
                AttributeModifier.Operation.ADDITION);
        if (!phantom || p.isCreative()) return;
        // Made weapons slip from the grip into the pack.
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = p.getItemInHand(hand);
            if (!made(held)) continue;
            p.setItemInHand(hand, ItemStack.EMPTY);
            var items = p.getInventory().items;
            boolean put = false;
            for (int i = 9; i < items.size() && !put; i++) {
                if (items.get(i).isEmpty()) {
                    items.set(i, held);
                    put = true;
                }
            }
            if (!put) p.drop(held, false);
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.5f, 1.6f);
        }
        // Ghost Steel: the held conjured weapon wears the best made weapon's enchantments.
        if (wield && has(p, "ghost_steel")) {
            Map<Enchantment, Integer> best = Map.of();
            int score = 0;
            for (ItemStack s : p.getInventory().items) {
                if (!made(s)) continue;
                Map<Enchantment, Integer> e = EnchantmentHelper.getEnchantments(s);
                int n = e.values().stream().mapToInt(Integer::intValue).sum();
                if (n > score) {
                    score = n;
                    best = e;
                }
            }
            ItemStack held = p.getMainHandItem();
            if (!EnchantmentHelper.getEnchantments(held).equals(best)) EnchantmentHelper.setEnchantments(best, held);
        }
    }
}
