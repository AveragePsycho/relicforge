package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.ResearchPlan;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Containment on the Research Floor (secrets design, "Containment", S14 A): which specimen is out. The Blight is the Hive
 * culture in cell 0; it can only take hold of the world once that cell is opened by players (S1, Jams 2026-10-31), and
 * one outbreak at a time: another cell waits until the first is contained again (the finale's cure).
 *
 * <p>The scaffolding (design, "Why this is scaffolding"): each {@link ResearchPlan.Specimen} is released through
 * {@link #release}; what it does to the dome is the specimen's own business ({@link #out}: the Blight's code asks
 * {@link #blightOut}). A world that never opens a cell is still a whole game.
 *
 * <p>Live worlds (S2 A): a world whose Blight already woke before this existed starts with the Hive cell broken open, so
 * nothing they have changes. The game rule relicforgeSecrets 0 (off) counts every cell as open. S3 C: with
 * relicforgeSecretValveHours above 0 the Hive cell fails by itself after that many shared hours (0 = never). Seasons:
 * fate WORLD; a turn reseals every cell and mends the glass ({@link #seasonReset}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Containment extends SavedData {
    static final String NAME = "relicforge_containment";

    /** The cell whose specimen is out, or -1. */
    int out = -1;
    /** Whether this world has been looked at for a Blight that woke before Containment existed (once). */
    boolean migrated;
    /** The released cell's glass is broken on the floor (drawn so when the floor is built). */
    boolean broken;
    /** Cells whose glass needs mending next time the floor is loaded (after a season turn). */
    boolean mend;

    public static Containment of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Containment::load, Containment::new, NAME);
    }

    /** Whether the Blight may take hold of the world: its cell is open (or the secrets are off). */
    public static boolean blightOut(MinecraftServer server) {
        return out(server, ResearchPlan.Specimen.HIVE);
    }

    /** Whether {@code specimen} is out. */
    public static boolean out(MinecraftServer server, ResearchPlan.Specimen specimen) {
        if (server == null) return true;
        if (WorldSecrets.off(server)) return specimen == ResearchPlan.Specimen.HIVE;
        int c = of(server).out;
        return c >= 0 && c < ResearchPlan.PLAN.cells.size() && ResearchPlan.PLAN.cells.get(c).specimen() == specimen;
    }

    /** The cell that's out, or -1. */
    public static int outCell(MinecraftServer server) {
        return of(server).out;
    }

    /**
     * Lets cell {@code cell}'s specimen out: false if another is out already (one outbreak at a time), or the cell holds
     * nothing that can get out yet. The Hive culture is the only one built: the Reservoir sample is a hook for the Abyss.
     */
    public static boolean release(MinecraftServer server, int cell) {
        Containment d = of(server);
        if (d.out >= 0 || cell < 0 || cell >= ResearchPlan.PLAN.cells.size()) return false;
        if (ResearchPlan.PLAN.cells.get(cell).specimen() != ResearchPlan.Specimen.HIVE) return false;
        d.out = cell;
        d.broken = true;
        d.setDirty();
        ResearchFloor.breakCell(server, cell);
        // The tell, everywhere at once: something far off giving way. No line.
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            p.playNotifySound(SoundEvents.WITHER_SPAWN, SoundSource.AMBIENT, 0.25f, 0.4f);
        return true;
    }

    /** Season turn: every cell sealed again and its glass mended (the Blight starts over with Hives.seasonFreshStart). */
    public static void seasonReset(MinecraftServer server) {
        Containment d = of(server);
        d.out = -1;
        d.broken = false;
        d.mend = true;
        d.setDirty();
        ResearchFloor.mendCells(server);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        Containment d = of(server);
        if (d.migrated) return;
        d.migrated = true;
        // S2 A: the Blight already woke here (it unlocks at the first Mutant or level 20): its cell has long been broken.
        if (com.jams.relicforge.blight.Hives.unlocked(server.overworld(), true)) {
            d.out = 0;
            d.broken = true;
        }
        d.setDirty();
    }

    /** S3 C: the Hive cell fails by itself once the shared clock passes the game rule's hours (0 = never). */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 1200 != 0) return;
        MinecraftServer server = event.getServer();
        int hours = server.getGameRules().getInt(WorldSecrets.VALVE_HOURS);
        if (hours <= 0 || of(server).out >= 0) return;
        if (WorldSecrets.clock(server).hours() >= hours) release(server, 0);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Out", out);
        tag.putBoolean("Migrated", migrated);
        tag.putBoolean("Broken", broken);
        tag.putBoolean("Mend", mend);
        return tag;
    }

    static Containment load(CompoundTag tag) {
        Containment d = new Containment();
        d.out = tag.contains("Out") ? tag.getInt("Out") : -1;
        d.migrated = tag.getBoolean("Migrated");
        d.broken = tag.getBoolean("Broken");
        d.mend = tag.getBoolean("Mend");
        return d;
    }
}
