package com.jams.relicforge.alchemy;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ReagentKnownPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The reagents a player has put into a brew (create-tier plan 02): the recipe viewer shows a reagent's aspects, element
 * and toxicity only to a player who has used one. A crewmate who watches the brew being started learns them too, as
 * with sundries (SundryKnowledge). Kept with the player, through death, and sent to them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ReagentKnowledge {
    private ReagentKnowledge() {}

    static final String KEY = "RelicforgeReagentsUsed";
    /** How far a crewmate can be and still learn by watching. */
    static final double WATCH_RANGE = 16;

    /** {@code user} started a brew with {@code reagents} (reagent ids): they and the crewmates who saw it know them now. */
    static void used(ServerPlayer user, Collection<String> reagents) {
        if (reagents.isEmpty()) return;
        learn(user, reagents);
        for (ServerPlayer o : user.serverLevel().players()) {
            if (o == user || o.distanceToSqr(user) > WATCH_RANGE * WATCH_RANGE) continue;
            if (com.jams.relicforge.party.Crews.same(user, o) && o.hasLineOfSight(user)) learn(o, reagents);
        }
    }

    static void learn(ServerPlayer p, Collection<String> reagents) {
        Set<String> known = known(p);
        boolean changed = false;
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_STRING);
        for (String r : reagents) {
            if (r.startsWith("essence/") || !known.add(r)) continue; // a shard's essence isn't a viewer row
            list.add(StringTag.valueOf(r));
            changed = true;
        }
        if (!changed) return;
        p.getPersistentData().put(KEY, list);
        sync(p);
    }

    public static Set<String> known(ServerPlayer p) {
        Set<String> out = new LinkedHashSet<>();
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }

    static void sync(ServerPlayer p) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new ReagentKnownPacket(known(p)));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p);
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(KEY)) event.getEntity().getPersistentData().put(KEY, old.getList(KEY, Tag.TAG_STRING).copy());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p);
    }
}
