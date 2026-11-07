package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a player's artifacts live (server side, ticked with the Spatial Core): works out what the
 * worn pieces add up to ({@link ArtifactLoadout}) whenever equipment or trinkets change (and once a
 * second), puts trinket stats and set bonuses on as transient modifiers (worn and held pieces bring
 * their own through the item), and hands the relic rule book to the core so relic profiles scale.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ArtifactService {
    private ArtifactService() {}

    private static final Map<UUID, ArtifactLoadout> LOADOUTS = new HashMap<>();

    public static ArtifactLoadout loadout(ServerPlayer player) {
        return LOADOUTS.getOrDefault(player.getUUID(), ArtifactLoadout.EMPTY);
    }

    public static void tick(ServerPlayer player, SpatialCore core) {
        boolean dirty = core.consumeArtifactsDirty();
        if (dirty || player.tickCount % 20 == 0) {
            ArtifactLoadout l = ArtifactLoadout.of(player, core.trinkets());
            ArtifactLoadout before = LOADOUTS.put(player.getUUID(), l);
            com.jams.relicforge.juice.Juice.sets(player, before, l); // rf442: a set bonus coming on or lapsing
            for (String stat : ArtifactStats.all()) {
                var attr = ArtifactStats.attribute(stat);
                if (attr == null) continue;
                ArtifactStats.set(player, attr, ArtifactStats.uuid("extra/" + stat), l.extraStats().getOrDefault(stat, 0.0),
                        ArtifactStats.operation(stat));
            }
            core.setArtifactBook(l.book());
        }
        ArtifactRules.tick(player, core);
        if (player.tickCount % 10 == 0) com.jams.relicforge.juice.Juice.wear(player); // rf442: worn pieces warn
    }

    @SubscribeEvent
    public static void equipment(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(SpatialCore::markArtifactsDirty);
        // workshop/full_set: four armour artifacts of one class worn.
        if (event.getEntity() instanceof ServerPlayer p && event.getSlot().getType() == net.minecraft.world.entity.EquipmentSlot.Type.ARMOR
                && event.getTo().getItem() instanceof ArtifactArmorItem) {
            com.jams.relicforge.core.artifact.ArmorClass cls = ArtifactArmorItem.armorClass(event.getTo());
            boolean full = cls != null;
            for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD,
                    net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET}) {
                net.minecraft.world.item.ItemStack worn = p.getItemBySlot(slot);
                if (!full || !(worn.getItem() instanceof ArtifactArmorItem) || ArtifactArmorItem.armorClass(worn) != cls) full = false;
            }
            if (full) com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/full_set");
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        LOADOUTS.remove(event.getEntity().getUUID());
        ArtifactRules.forget(event.getEntity().getUUID());
        com.jams.relicforge.juice.Juice.forget(event.getEntity().getUUID());
        com.jams.relicforge.workshop.WorkshopService.forget(event.getEntity().getUUID());
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
            com.jams.relicforge.workshop.CastingService.logout(sp); // rf750
            com.jams.relicforge.workshop.BenchCraft.logout(sp);
        }
    }

    public static void clear() {
        LOADOUTS.clear();
    }
}
