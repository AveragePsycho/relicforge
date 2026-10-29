package com.jams.relicforge.cast;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Locale;

/**
 * Conjured deliveries on the server: casting hands you the relic's form as an item, and the
 * item's lifecycle (dissolving, binding, never dropping on death).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Conjured {
    private Conjured() {}

    /** Whether this cast conjures an item rather than firing (relics from before conjuration have no form). */
    public static boolean conjures(CastContext ctx) {
        return ctx.genome().hasForm() && ConjuredSpec.of(ctx.genome(), RelicContent.pool()) != null
                && ModItems.conjured(ctx.genome().form()) != null;
    }

    /**
     * The cast: the form appears in your main hand (what was there moves into your inventory).
     * Recasting replaces whatever this relic conjured before, refreshing its time and charges.
     */
    public static void arm(CastContext ctx) {
        if (!(ctx.caster() instanceof ServerPlayer p)) {
            com.jams.relicforge.bearer.BearerArms.conjure(ctx); // a mob wields, throws or sets it straight away
            return;
        }
        RelicGenome g = ctx.genome();
        ConjuredSpec spec = ConjuredSpec.of(g, RelicContent.pool());
        Item item = ModItems.conjured(g.form());
        if (spec == null || item == null) return;

        // Replace this relic's earlier conjuring (Phantom Arms' Arsenal leaves two of them be).
        Inventory inv = p.getInventory();
        int keep = com.jams.relicforge.leaf.ascend.AscendPhantom.keeps(p);
        for (int i = inv.getContainerSize() - 1; i >= 0; i--) {
            ItemStack s = inv.getItem(i);
            if (ConjuredItem.isConjured(s) && ConjuredItem.sourceSeed(s) == g.seed() && p.getUUID().equals(ConjuredItem.owner(s))) {
                if (keep-- > 0) continue;
                inv.setItem(i, ItemStack.EMPTY);
            }
        }

        ItemStack stack = ConjuredItem.create(item, g, p.getUUID(), ctx.level().getGameTime(), spec.lifetimeTicks(),
                ctx.intensity(), spec.charges());
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        } else {
            int free = inv.getFreeSlot();
            if (free >= 0) {
                inv.setItem(free, held);
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            } else if (!inv.add(stack)) {
                p.drop(stack, false); // full inventory: it lands at your feet
            }
        }

        Vec3 hand = Targeting.handPos(p);
        Visuals.conjure(ctx.level(), g, hand, p.getLookAngle());
        if (spec.kind() == ConjuredSpec.Kind.WIELDED) {
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "relics/conjure_weapon");
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "relics/conjure_all", spec.form()); // a datapack form counts as the built-in one it's like
        }
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.3f);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.PLAYERS, 0.6f, 1.4f);
        String kind = spec.kind().name().toLowerCase(Locale.ROOT);
        p.displayClientMessage(Component.translatable("message.relicforge.conjured." + kind, g.name(),
                String.format(Locale.ROOT, "%.0f", spec.lifetimeTicks() / 20.0), spec.charges()).withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * The item comes apart: a shimmer and a glassy chime. With last_rites, running out of time (not
     * being refused by a stranger's hand) bursts it around wherever it was.
     */
    public static void dissolve(ServerLevel level, ItemStack stack, Entity holder, boolean expired) {
        ConjuredItem.genome(stack).ifPresent(g -> {
            Vec3 at = holder.position().add(0, holder.getBbHeight() * 0.5, 0);
            Visuals.dissolve(level, g, at);
            com.jams.relicforge.effect.RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 1.5f);
            if (expired && g.activeMotifs().contains("last_rites") && ConjuredItem.owner(stack) != null
                    && level.getEntity(ConjuredItem.owner(stack)) instanceof LivingEntity owner && owner.isAlive()) {
                CastContext ctx = CastContext.of(owner, g, ConjuredSpec.LAST_RITES_SHARE * ConjuredItem.power(stack));
                List<LivingEntity> hit = Targeting.around(ctx, at, ConjuredSpec.LAST_RITES_RADIUS);
                Visuals.shockwave(ctx, at, ConjuredSpec.LAST_RITES_RADIUS);
                EffectRunner.resolve(ctx, hit, at);
            }
        });
        stack.setCount(0);
    }

    /** Conjured items never drop on death. */
    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(e -> ConjuredItem.isConjured(e.getItem()));
    }

    /**
     * Tossing a bound item dissolves it (a shared one may be dropped for an ally to pick up).
     * Cancelling the toss removes the dropped entity, so the item is simply gone.
     */
    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        ItemStack stack = event.getEntity().getItem();
        if (!ConjuredItem.isConjured(stack) || !(event.getPlayer().level() instanceof ServerLevel level)) return;
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec != null && spec.shared()) return;
        dissolve(level, stack.copy(), event.getPlayer(), false);
        event.setCanceled(true);
    }

    /** Conjured things can't be stored: anything left in a container when it closes comes apart. */
    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        for (Slot slot : event.getContainer().slots) {
            if (slot.container instanceof Inventory) continue;
            ItemStack s = slot.getItem();
            if (!ConjuredItem.isConjured(s)) continue;
            dissolve(level, s.copy(), event.getEntity(), false);
            slot.set(ItemStack.EMPTY);
        }
    }

    /**
     * Mobs that pick things up (foxes, piglins, zombies) can't keep a conjured item. A relic
     * bearer holding its own conjuring is the exception.
     */
    @SubscribeEvent
    public static void onEquip(LivingEquipmentChangeEvent event) {
        LivingEntity e = event.getEntity();
        if (e instanceof Player || !(e.level() instanceof ServerLevel level) || !ConjuredItem.isConjured(event.getTo())) return;
        if (e.getUUID().equals(ConjuredItem.owner(event.getTo()))) return;
        dissolve(level, event.getTo().copy(), e, false);
        e.setItemSlot(event.getSlot(), ItemStack.EMPTY);
    }

    /** Only the conjurer (or, with shared_conjuring, their allies) can pick one up. */
    @SubscribeEvent
    public static void onPickup(EntityItemPickupEvent event) {
        ItemEntity item = event.getItem();
        ItemStack stack = item.getItem();
        Player p = event.getEntity();
        if (ConjuredItem.isConjured(stack) && !p.isCreative() && !ConjuredItem.mayUse(p, stack)) event.setCanceled(true);
    }
}
