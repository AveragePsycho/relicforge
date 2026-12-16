package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.blight.Ledger;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.leaf.Leaves;
import com.jams.relicforge.core.season.Profile;
import com.jams.relicforge.core.season.WipeSection;
import com.jams.relicforge.core.season.WipeSpec;
import com.jams.relicforge.rank.SingularMythics;
import com.jams.relicforge.research.ResearchData;
import com.jams.relicforge.transcend.TranscendenceData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Seasons in play (season soft wipe, Jams all A, Q7 B): a wipe queued for an offline player and the season turn they
 * missed are both taken on their next login, before anything else of the mod's sees them; what the server knows of each
 * player is kept as they come and go; and {@link #turn} starts a new season for everyone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SeasonService {
    private SeasonService() {}

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        SeasonData d = SeasonData.of(event.getServer());
        SeasonStamp.current = d.season;
        Fading.below = d.fadeBelow;
        Fading.kinds = d.fadeKinds;
        Fading.erase = d.fadeErase;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SeasonStamp.current = 0;
        Fading.below = 0;
        Fading.kinds = 0;
        Fading.erase = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        MinecraftServer server = p.server;
        SeasonData d = SeasonData.of(server);
        UUID id = p.getUUID();
        // The season turn they weren't there for.
        if (d.season > 0 && d.seasonOf.getOrDefault(id, 0) < d.season) {
            WipeSpec turn = WipeSpec.parse(d.turnSpec);
            if (!SeasonWipe.plan(p, turn).empty()) {
                SeasonWipe.apply(p, turn, "season turn");
                SeasonScene.play(p, d);
            }
            d.seasonOf.put(id, d.season);
            d.setDirty();
        }
        // A wipe an admin queued while they were away: the filter is read again now, against them as they are.
        SeasonData.Queued q = d.queued.remove(id);
        if (q != null) {
            d.setDirty();
            WipeSpec spec = WipeSpec.parse(q.spec());
            if (spec.where().test(SeasonProfiles.of(p))) SeasonWipe.apply(p, spec, q.by() + " (queued)");
            else SeasonLog.write(server, "dropped the wipe queued for " + p.getGameProfile().getName() + ": no longer " + spec.where().describe());
        }
        d.markPlayed(id);
        d.known.put(id, SeasonProfiles.known(p));
        d.setDirty();
        SeasonSync.send(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        SeasonData d = SeasonData.of(p.server);
        d.known.put(p.getUUID(), SeasonProfiles.known(p));
        d.setDirty();
    }

    /** Queues {@code spec} for an offline player's next login (a later one replaces it). */
    static void queue(MinecraftServer server, UUID id, WipeSpec spec, String by) {
        SeasonData d = SeasonData.of(server);
        d.queued.put(id, new SeasonData.Queued(spec.encode(), by, System.currentTimeMillis()));
        d.setDirty();
    }

    /**
     * Starts season {@code d.season + 1}: closes this one into the Hall of Records, starts the world's Relicforge over
     * (every Hive down and the Blight waiting for a Mutant again, the Archivist asleep, calamities and Transcendent
     * places free), and wipes {@code spec} from everyone, online now or as they next log in. Relics and artifacts made
     * before it fade on sight, unless the turn kept them. Returns the online players' tallies.
     */
    static List<SeasonWipe.Tally> turn(MinecraftServer server, String name, WipeSpec spec, String by) {
        SeasonData d = SeasonData.of(server);
        d.halls.add(hall(server, d));
        int downed = Hives.seasonFreshStart(server);
        ArchivistState.reset(server, true);
        com.jams.relicforge.archivist.fight.FightCommands.seasonReset(server);
        com.jams.relicforge.archivist.beyond.BeyondCommands.seasonReset(server);
        com.jams.relicforge.archivist.inside.InsideCommands.seasonReset(server);
        SingularMythics.seasonClear(server);
        com.jams.relicforge.secret.WorldSecrets.seasonReroll(server); // secrets S24 A: the next secret
        com.jams.relicforge.secret.Containment.seasonReset(server);   // every cell sealed again, glass mended
        com.jams.relicforge.city.CityOutbreak.seasonReset(server);   // the new season's cities carry their outbreak again
        com.jams.relicforge.horde.CityHordeData.seasonReset(server);   // city Bloom counts start over
        com.jams.relicforge.bloom.BloomPlayers.seasonReset(server);   // every player's Bloom cleared
        com.jams.relicforge.bloom.RisenCopies.seasonReset(server);   // last season's risen copies go
        com.jams.relicforge.secret.OffPlan.seasonReset(server);   // back to B1
        com.jams.relicforge.secret.Clues.seasonReset(server);
        com.jams.relicforge.secret.Echoes.seasonTurn(server);   // S26 A: this season's Echoes go faint   // the new secret's clues go somewhere new

        d.season++;
        d.name = name == null || name.isBlank() ? "Season " + Leaves.roman(d.season) : name.trim();
        d.turnSpec = spec.encode();
        d.turnedAt = System.currentTimeMillis();
        d.fadeBelow = d.season;
        d.fadeKinds = (spec.has(WipeSection.RELICS) ? Fading.RELICS : 0) | (spec.has(WipeSection.ARTIFACTS) ? Fading.ARTIFACTS : 0);
        d.fadeErase = spec.erase();
        d.setDirty();
        SeasonStamp.current = d.season;
        Fading.below = d.fadeBelow;
        Fading.kinds = d.fadeKinds;
        Fading.erase = d.fadeErase;
        SeasonLog.write(server, "turned to " + d.name + " by " + by + " (" + downed + " Hives brought down; wipe: "
                + (d.turnSpec.isEmpty() ? "everything" : d.turnSpec) + ")");

        List<SeasonWipe.Tally> out = new ArrayList<>();
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            out.add(SeasonWipe.apply(p, spec, "season turn by " + by));
            d.seasonOf.put(p.getUUID(), d.season);
            d.markPlayed(p.getUUID());
            SeasonScene.play(p, d);
        }
        d.setDirty();
        return out;
    }

    /** The closing season's Hall of Records: its highest, its Firsts, its Transcended and its Unmade, by name. */
    private static SeasonData.Hall hall(MinecraftServer server, SeasonData d) {
        List<String> lines = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) d.known.put(p.getUUID(), SeasonProfiles.known(p));
        List<Map.Entry<UUID, SeasonData.Known>> top = new ArrayList<>(d.known.entrySet());
        top.sort(Comparator.comparingInt((Map.Entry<UUID, SeasonData.Known> e) -> -(e.getValue().peak() + e.getValue().pages() * 60)));
        for (int i = 0; i < Math.min(5, top.size()); i++) {
            SeasonData.Known k = top.get(i).getValue();
            Profile pr = SeasonProfiles.of(k);
            lines.add("peak|" + k.name() + "|" + pr.peak() + "|" + pr.pages());
        }
        for (ResearchData.First f : ResearchData.of(server).seasonOpenFirsts()) lines.add("first|" + f.player() + "|" + f.title());
        for (TranscendenceData.Transcended t : TranscendenceData.of(server).seasonClear()) lines.add("transcended|" + t.bearerName() + "|" + t.relic());
        for (LedgerView.Unmade u : Ledger.of(server).seasonClearUnmade()) lines.add("unmade|" + u.party() + "|" + u.name());
        // Secrets step 7: the season's mystery, as history: each seal opened (by whom, how many shared hours in), the outbreak.
        lines.addAll(com.jams.relicforge.secret.Seals.hallLines(server));
        String name = d.season == 0 ? "Before the seasons" : d.name;
        return new SeasonData.Hall(d.season, name, System.currentTimeMillis(), lines);
    }

    /** The sections a turn takes: all of them but {@code kept}. */
    static WipeSpec turnSpec(Set<WipeSection> kept, boolean erase) {
        EnumSet<WipeSection> s = EnumSet.allOf(WipeSection.class);
        s.removeAll(kept);
        return new WipeSpec(s, com.jams.relicforge.core.season.ItemFilter.ANY, com.jams.relicforge.core.season.PlayerFilter.ANY, false, erase, WipeSpec.NO_STATIONS);
    }
}
