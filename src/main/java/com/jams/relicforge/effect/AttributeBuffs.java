package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The {@code attribute} primitive (rf204): any attribute, vanilla or modded (reach, armour, max health,
 * step height, gravity, attack speed...), changed for a while. Each relic's change to an attribute has
 * its own modifier, so casting again refreshes it rather than stacking, while two relics stack. The
 * modifiers are transient: they never reach a save, so a logout or crash can't leave one behind.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AttributeBuffs {
    private AttributeBuffs() {}

    private record Buff(WeakReference<LivingEntity> holder, Attribute attribute, UUID id, long until) {}

    private static final List<Buff> BUFFS = new ArrayList<>();
    private static final Set<String> WARNED = new HashSet<>();

    /** Changes {@code attributeId} on {@code e} by {@code amount} for {@code ticks}. Returns whether it took. */
    public static boolean apply(LivingEntity e, String attributeId, double amount, String operation, int ticks, long relicSeed) {
        ResourceLocation rl = ResourceLocation.tryParse(attributeId);
        Attribute attribute = rl == null || !ForgeRegistries.ATTRIBUTES.containsKey(rl) ? null : ForgeRegistries.ATTRIBUTES.getValue(rl);
        if (attribute == null) {
            if (WARNED.add(attributeId)) RelicForge.LOGGER.warn("Unknown attribute {} in a relic's attribute effect", attributeId);
            return false;
        }
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return false; // this creature doesn't have it (a zombie has no reach)
        AttributeModifier.Operation op = switch (operation) {
            case "multiply" -> AttributeModifier.Operation.MULTIPLY_BASE;
            case "multiply_total" -> AttributeModifier.Operation.MULTIPLY_TOTAL;
            default -> AttributeModifier.Operation.ADDITION;
        };
        UUID id = UUID.nameUUIDFromBytes(("relicforge:attribute:" + relicSeed + ":" + attributeId + ":" + op.name())
                .getBytes(StandardCharsets.UTF_8));
        inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, "Relic power", amount, op));
        BUFFS.removeIf(b -> b.id.equals(id) && b.holder.get() == e);
        BUFFS.add(new Buff(new WeakReference<>(e), attribute, id, e.level().getGameTime() + Math.max(1, ticks)));
        settle(e);
        return true;
    }

    /** Health can't sit above a lowered maximum. */
    private static void settle(LivingEntity e) {
        if (e.getHealth() > e.getMaxHealth()) e.setHealth(e.getMaxHealth());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BUFFS.isEmpty()) return;
        for (Iterator<Buff> it = BUFFS.iterator(); it.hasNext(); ) {
            Buff b = it.next();
            LivingEntity e = b.holder.get();
            if (e == null || e.isRemoved()) {
                it.remove(); // gone with its holder (transient modifiers aren't saved)
                continue;
            }
            if (e.level().getGameTime() < b.until) continue;
            AttributeInstance inst = e.getAttribute(b.attribute);
            if (inst != null) inst.removeModifier(b.id);
            settle(e);
            it.remove();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BUFFS.clear();
        com.jams.relicforge.cast.ElementHits.clear(); // rf255: game times start over in the next world
    }
}
