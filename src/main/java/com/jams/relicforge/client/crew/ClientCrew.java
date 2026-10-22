package com.jams.relicforge.client.crew;

import com.jams.relicforge.network.CrewStatusPacket;
import com.jams.relicforge.network.CrewSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The client's copy of its Crew (Crews): membership and offers from {@link CrewSyncPacket} when they change, and each
 * Crew-mate's bars, cells and whereabouts from {@link CrewStatusPacket} four times a second.
 */
public final class ClientCrew {
    private ClientCrew() {}

    @Nullable
    private static CrewSyncPacket crew;
    /** Game time the last sync came (the offers' and lock's timers count down from it). */
    private static long syncedAt;
    private static final Map<UUID, CrewStatusPacket.Status> STATUS = new HashMap<>();
    private static long statusAt;
    /** Offers already shown as a toast, so a re-sync doesn't show them again. */
    private static final Set<UUID> TOASTED = new HashSet<>();

    public static void accept(CrewSyncPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        crew = msg;
        syncedAt = mc.level == null ? 0 : mc.level.getGameTime();
        Set<UUID> now = new HashSet<>();
        for (CrewSyncPacket.OfferView o : msg.offers()) {
            now.add(o.from());
            if (TOASTED.add(o.from())) mc.getToasts().addToast(new CrewToast(o.name(), o.crew()));
        }
        TOASTED.retainAll(now);
        if (msg.id() == 0) STATUS.clear();
        else STATUS.keySet().removeIf(u -> msg.members().stream().noneMatch(m -> m.id().equals(u)));
    }

    public static void status(CrewStatusPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        STATUS.clear();
        for (CrewStatusPacket.Status s : msg.members()) STATUS.put(s.id(), s);
        statusAt = mc.level == null ? 0 : mc.level.getGameTime();
        // Downed: the server crawls you, and so must your own client, or you'd see yourself standing.
        Player me = mc.player;
        if (me != null) {
            CrewStatusPacket.Status mine = STATUS.get(me.getUUID());
            boolean down = mine != null && mine.downed() > 0;
            if (down && me.getForcedPose() != Pose.SWIMMING) me.setForcedPose(Pose.SWIMMING);
            else if (!down && me.getForcedPose() == Pose.SWIMMING) me.setForcedPose(null);
        }
    }

    public static void clear() {
        crew = null;
        STATUS.clear();
        TOASTED.clear();
    }

    public static boolean inCrew() {
        return crew != null && crew.id() != 0;
    }

    @Nullable
    public static CrewSyncPacket crew() {
        return crew;
    }

    public static int colour() {
        return crew == null ? 0xFFFFFF : crew.colour();
    }

    public static boolean leader() {
        Player me = Minecraft.getInstance().player;
        return inCrew() && me != null && me.getUUID().equals(crew.leader());
    }

    /** Whether {@code id} is in the player's Crew (the player too). */
    public static boolean mate(UUID id) {
        return inCrew() && crew.members().stream().anyMatch(m -> m.id().equals(id));
    }

    public static List<CrewSyncPacket.Member> members() {
        return crew == null ? List.of() : crew.members();
    }

    public static List<CrewSyncPacket.OfferView> offers() {
        return crew == null ? List.of() : crew.offers();
    }

    @Nullable
    public static CrewStatusPacket.Status status(UUID id) {
        // Stale after a few seconds (a lost Crew-mate's frame shouldn't freeze full).
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getGameTime() - statusAt > 60) return null;
        return STATUS.get(id);
    }

    /** Ticks left on an offer, counted down since it came. */
    public static int ticksLeft(CrewSyncPacket.OfferView o) {
        Minecraft mc = Minecraft.getInstance();
        long gone = mc.level == null ? 0 : mc.level.getGameTime() - syncedAt;
        return (int) Math.max(0, o.ticksLeft() - gone);
    }

    /** Ticks before the player may join a Crew again. */
    public static int lockLeft() {
        Minecraft mc = Minecraft.getInstance();
        if (crew == null) return 0;
        long gone = mc.level == null ? 0 : mc.level.getGameTime() - syncedAt;
        return (int) Math.max(0, crew.lockTicks() - gone);
    }
}
