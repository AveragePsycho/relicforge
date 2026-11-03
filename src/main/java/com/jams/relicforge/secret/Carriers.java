package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The carriers pass (rf654): the carriers that aren't a block set into a wall.
 * <ul>
 *   <li><b>Ledger</b>: a line pencilled in the Ledger's margin in a second hand, one of the world's Ledger clues, a
 *   different one each day. Seen when the book opens.</li>
 *   <li><b>Binder</b>: a black bar under one of the binder's ordinary pages (each Binder clue picks its page by name
 *   order); earn that page and the bar is the line, in pencil.</li>
 *   <li><b>Index</b>: a label plate on a wall beside one of the Annex Index's specimen cases.</li>
 * </ul>
 * Facsimile badges are {@link Badges}; sky glyphs are {@link SkyGlyphs}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Carriers {
    private Carriers() {}

    /** This season's clues on {@code carrier} that can be found now (none behind a shut seal). */
    static List<SecretWeb.Clue> on(MinecraftServer server, Carrier carrier) {
        List<SecretWeb.Clue> out = new ArrayList<>();
        if (WorldSecrets.off(server)) return out;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        for (SecretWeb.Clue c : w.clues) if (c.carrier() == carrier && SealRules.reachable(w, c, open)) out.add(c);
        return out;
    }

    // --- the Ledger ----------------------------------------------------------------------------------

    /**
     * The Ledger opening for {@code p}: today's margin line on the book. Jams 2026-11-03: it isn't seen till they look
     * at it (the mouse over the line, {@link #ledgerSeen}).
     */
    public static CompoundTag ledger(ServerPlayer p, CompoundTag book) {
        SecretWeb.Clue c = ledgerClue(p);
        if (c == null) return book;
        book.putIntArray("Margin", ledgerGlyphs(p, c));
        return book;
    }

    /** {@code p} looked at the Ledger's margin line (hovered it): it goes in their Casebook. */
    public static void ledgerSeen(ServerPlayer p) {
        SecretWeb.Clue c = ledgerClue(p);
        if (c != null) Casebook.witnessClue(p, c.id(), ledgerGlyphs(p, c));
    }

    /** Today's margin clue for {@code p}, or null. */
    @javax.annotation.Nullable
    static SecretWeb.Clue ledgerClue(ServerPlayer p) {
        List<SecretWeb.Clue> cs = on(p.server, Carrier.LEDGER);
        if (cs.isEmpty()) return null;
        long day = p.serverLevel().getDayTime() / 24000L;
        return cs.get((int) Math.floorMod(day + p.getUUID().getLeastSignificantBits(), (long) cs.size()));
    }

    static int[] ledgerGlyphs(ServerPlayer p, SecretWeb.Clue c) {
        return Clues.loud(p.server, c.id()) ? com.jams.relicforge.core.secret.Reactions.plain(WorldSecrets.web(p.server), c)
                : WorldSecrets.web(p.server).glyphs(c);
    }

    // --- the binder ----------------------------------------------------------------------------------

    /** Each Binder clue's page: an ordinary page of the binder (not an Incident, not a divider), by name order. */
    static Map<String, SecretWeb.Clue> binderPages(MinecraftServer server) {
        Map<String, SecretWeb.Clue> out = new LinkedHashMap<>();
        List<SecretWeb.Clue> cs = on(server, Carrier.BINDER);
        if (cs.isEmpty()) return out;
        List<String> pages = new ArrayList<>();
        for (Advancement a : server.getAdvancements().getAllAdvancements()) {
            if (!a.getId().getNamespace().equals(RelicForge.MODID) || a.getDisplay() == null || a.getParent() == null) continue;
            String path = a.getId().getPath();
            if (path.startsWith("incidents/") || path.endsWith("/root") || path.equals("root")) continue;
            pages.add(path);
        }
        if (pages.isEmpty()) return out;
        java.util.Collections.sort(pages);
        int roll = WorldSecrets.of(server).roll();
        for (SecretWeb.Clue c : cs) {
            int i = Math.floorMod(roll * 31 + c.id() * 97, pages.size());
            for (int t = 0; t < pages.size() && out.containsKey(pages.get(i)); t++) i = (i + 1) % pages.size();
            out.put(pages.get(i), c);
        }
        return out;
    }

    /** The binder's bars, by page path ("@" + path), for the binder screen. */
    static Map<String, int[]> binderGlyphs(MinecraftServer server) {
        Map<String, int[]> out = new LinkedHashMap<>();
        SecretWeb w = WorldSecrets.web(server);
        for (Map.Entry<String, SecretWeb.Clue> e : binderPages(server).entrySet()) out.put("@" + e.getKey(), w.glyphs(e.getValue()));
        return out;
    }

    @SubscribeEvent
    public static void onEarn(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        SecretWeb.Clue c = binderPages(p.server).get(event.getAdvancement().getId().getPath());
        if (c != null && event.getAdvancement().getId().getNamespace().equals(RelicForge.MODID)) Casebook.witnessClue(p, c.id());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        for (Map.Entry<String, SecretWeb.Clue> e : binderPages(p.server).entrySet()) {
            Advancement a = p.server.getAdvancements().getAdvancement(new net.minecraft.resources.ResourceLocation(RelicForge.MODID, e.getKey()));
            if (a != null && p.getAdvancements().getOrStartProgress(a).isDone()) Casebook.witnessClue(p, e.getValue().id());
        }
    }

    // --- the Index -----------------------------------------------------------------------------------

    /** One placing pass for {@code p} in the Annex: an Index clue labelled beside a specimen case near them. True if set. */
    static boolean index(ServerLevel level, ServerPlayer p, RandomSource rng) {
        if (!level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return false;
        MinecraftServer server = level.getServer();
        Clues d = Clues.of(server);
        List<SecretWeb.Clue> want = new ArrayList<>();
        for (SecretWeb.Clue c : on(server, Carrier.INDEX)) if (!d.spots.containsKey(c.id())) want.add(c);
        if (want.isEmpty()) return false;
        BlockPos specimen = specimenNear(level, p.blockPosition(), rng);
        if (specimen == null) return false;
        SecretWeb.Clue c = want.get(rng.nextInt(want.size()));
        return Clues.set(server, d, WorldSecrets.web(server), level, c, p, rng,
                new BlockPos[] {specimen.offset(-3, -1, -3), specimen.offset(3, 2, 3)});
    }

    @Nullable
    static BlockPos specimenNear(ServerLevel level, BlockPos at, RandomSource rng) {
        for (int t = 0; t < 200; t++) {
            BlockPos q = at.offset(rng.nextInt(33) - 16, rng.nextInt(9) - 4, rng.nextInt(33) - 16);
            if (level.isLoaded(q) && level.getBlockState(q).is(com.jams.relicforge.registry.ModBlocks.BLIGHT_SPECIMEN.get())) return q;
        }
        return null;
    }
}
