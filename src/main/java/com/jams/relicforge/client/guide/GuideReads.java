package com.jams.relicforge.client.guide;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.guide.GuideBook;
import com.jams.relicforge.core.guide.GuideChapter;
import com.jams.relicforge.core.guide.GuidePage;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Which of the guide's waiting pages this reader has opened (guide pass 2026-10-27, Q3 A), kept per world on this
 * client like the options file. A page written in since is new: the book item wears a ribbon ({@link GuideRibbon}), the
 * chapter tab, page dot and page corner wear one until it's opened, and a soft page turn sounds once as it's written in
 * while the book is carried. No words: the ribbon is the whole tell. The first time a world is seen, every page it already
 * shows counts as read, so an old book doesn't light up all at once.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GuideReads {
    /** Ticks after joining before the book is read (the server's advancements arrive just after login). */
    private static final int SETTLE = 100, EVERY = 20;

    private static final Set<String> READ = new HashSet<>();
    private static Set<String> written;
    private static Path file;
    private static boolean loaded, baseline, anyUnread;
    private static int joined;
    /** Seasons: "" until the server says; then the season and this player's wipes, so a wipe starts a fresh read list. */
    private static String generation = "";

    private GuideReads() {}

    /** Whether this waiting page was written in after the reader last opened it. */
    static boolean unread(GuidePage p) {
        return loaded && p.unlock() != null && !READ.contains(p.caption());
    }

    /** The reader opened {@code p}. */
    static void read(GuidePage p) {
        if (!loaded || p.unlock() == null || !READ.add(p.caption())) return;
        save();
        if (written != null) anyUnread = written.stream().anyMatch(c -> !READ.contains(c));
    }

    /** Whether the book has a page the reader hasn't opened yet (the item's ribbon). */
    public static boolean anyUnread() {
        return anyUnread;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.connection == null) return;
        if (++joined < SETTLE || joined % EVERY != 0) return;
        if (!loaded) load(mc);
        Set<String> now = new HashSet<>();
        for (GuideChapter ch : GuideBook.get().shownTo(GuideUnlocks::earned).chapters())
            for (GuidePage p : ch.pages()) if (p.unlock() != null) now.add(p.caption());
        if (baseline) {
            baseline = false;
            READ.addAll(now);
            save();
        }
        if (written != null && !written.containsAll(now) && mc.player.getInventory().contains(new ItemStack(ModItems.SMITHS_GUIDE.get())))
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.1f, 0.45f));
        written = now;
        anyUnread = now.stream().anyMatch(c -> !READ.contains(c));
    }

    /**
     * The server's season and how often this player has been wiped in it: each pair keeps its own read list, so pages a
     * wipe took away come back as new when they're written in again.
     */
    public static void season(int season, int wipes) {
        String g = season == 0 && wipes == 0 ? "" : "_s" + season + "w" + wipes;
        if (g.equals(generation)) return;
        generation = g;
        if (!loaded) return;
        READ.clear();
        written = null;
        file = null;
        loaded = baseline = anyUnread = false;
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        READ.clear();
        written = null;
        file = null;
        loaded = baseline = anyUnread = false;
        joined = 0;
        generation = "";
    }

    private static void load(Minecraft mc) {
        loaded = true;
        String world = mc.getSingleplayerServer() != null ? "sp_" + mc.getSingleplayerServer().getWorldData().getLevelName()
                : mc.getCurrentServer() != null ? "mp_" + mc.getCurrentServer().ip : "unknown";
        file = mc.gameDirectory.toPath().resolve("relicforge").resolve("guide_read").resolve(world.replaceAll("[^A-Za-z0-9._-]", "_") + generation + ".txt");
        try {
            if (Files.exists(file)) READ.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
            else baseline = true;
        } catch (IOException e) {
            baseline = true;
        }
    }

    private static void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, READ, StandardCharsets.UTF_8);
        } catch (IOException e) {
            RelicForge.LOGGER.debug("Couldn't save the guide's read pages", e);
        }
    }
}
