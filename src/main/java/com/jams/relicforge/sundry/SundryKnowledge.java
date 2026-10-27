package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SundryKnownPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What a player has seen sundries do (S7 A): a found sundry reads only as its body, name and colour until you, or a
 * crewmate you can see, have used one of the same kind; then it reads as plainly as a relic. The kind is its first
 * payload (a ration's boon, a fuse's trigger when it has none). Kept with the player, through death, and sent to them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SundryKnowledge {
    private SundryKnowledge() {}

    static final String KEY = "RelicforgeSundriesSeen";
    /** How far a crewmate can be and still learn by watching. */
    static final double WATCH_RANGE = 24;

    /** The kind a sundry's relic is known by. */
    public static String kind(RelicGenome relic) {
        if (!relic.payloads().isEmpty()) return relic.payloads().get(0);
        if (!relic.boon().isEmpty()) return "boon:" + relic.boon();
        return "trigger:" + relic.trigger();
    }

    /** {@code user} used {@code g}: they and the crewmates who saw it know its kind now. */
    static void used(ServerPlayer user, SundryGenome g) {
        String kind = kind(g.relic());
        learn(user, kind);
        for (ServerPlayer o : user.serverLevel().players()) {
            if (o == user || o.distanceToSqr(user) > WATCH_RANGE * WATCH_RANGE) continue;
            if (com.jams.relicforge.party.Crews.same(user, o) && o.hasLineOfSight(user)) learn(o, kind);
        }
    }

    static void learn(ServerPlayer p, String kind) {
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) if (list.getString(i).equals(kind)) return;
        list.add(StringTag.valueOf(kind));
        p.getPersistentData().put(KEY, list);
        sync(p);
    }

    static Set<String> seen(ServerPlayer p) {
        Set<String> out = new LinkedHashSet<>();
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }

    static void sync(ServerPlayer p) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new SundryKnownPacket(seen(p)));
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
