package com.jams.relicforge.core.season;

import java.util.HashMap;
import java.util.Map;

/**
 * Every saved-data file Relicforge keeps with the world, and what a season does with it. SeasonKeysTest fails on a
 * SavedData class missing from here, so whoever adds one decides. Pure.
 */
public final class SeasonStores {
    private SeasonStores() {}

    public enum Fate {
        /** Holds players' progress: a wipe takes the wiped player's part (season.SeasonWipe). */
        WIPED,
        /** World progress: a season turn starts it over (season.WorldReset). */
        WORLD,
        /** Builds, world generation and bookkeeping: never touched. */
        KEPT
    }

    /** By source path under com/jams/relicforge, without ".java". */
    public static final Map<String, Fate> FATES = new HashMap<>();

    private static void put(Fate f, String... paths) {
        for (String p : paths) FATES.put(p, f);
    }

    static {
        put(Fate.WIPED, "backrooms/LostBelongings", "blight/Ledger", "blight/spine/Spine", "evolve/OfferingsData",
                "grove/GroveSavedData", "party/Owed", "plague/StrainBook", "pvp/PvpData", "research/ResearchData",
                "archivist/ArchivistState", "strange/LostAndFound");
        put(Fate.WORLD, "archivist/beyond/BeyondState", "archivist/fight/FightData", "archivist/godbox/GodboxState",
                "archivist/inside/InsideState", "archivist/setpieces/ReturnData", "blight/Convergences", "blight/Crucibles",
                "blight/DelveSites", "blight/Hives", "blight/Holds", "blight/Roots", "blight/annex/Breaches",
                "rank/SingularMythics", "secret/Clues", "secret/DeepSeals", "secret/SealSites", "secret/SurveyStakes", "secret/Containment", "city/CityOutbreak", "horde/CityHordeData", "bloom/RisenCopies", "bloom/BloomPlayers", "secret/OffPlan", "secret/WorldSecrets", "transcend/TranscendenceData", "withheld/Withheld", "withheld/VaultRecords", "withheld/stacks/StacksData", "withheld/confiscation/Renovation", "withheld/ablative/DecommissionedLine", "withheld/extrude/UnfiledDrawer");
        put(Fate.KEPT, "artifact/utility/StaffKey", "atlas/AtlasCharts", "backrooms/BackroomsMimics", "backrooms/BackroomsPassages",
                "backrooms/BackroomsShuffle", "backrooms/BossLairs", "backrooms/HauntTracker", "backrooms/LostProperty",
                "backrooms/Scavenge", "blight/HomePoints", "covenant/CovenantService", "effect/BorrowedBlocks",
                "effect/LentBlocks", "interstice/IntersticeData", "loot/ChunkRelicBudget", "party/Crews", "plenum/MainsData",
                "plenum/Piglins", "realm/PlacedBlocks", "realm/RealmSavedData", "realm/RealmService", "realm/RoomLinks",
                "realm/Seeps", "secret/BoardVisits", "secret/Echoes", "secret/Lounge", "secret/ResearchFloor", "secret/ProductionLines", "secret/FloorMains", "secret/FloorWorks", "secret/Sampler", "secret/Security", "rite/WaygateSavedData", "ritual/RitualService", "rune/DemesneData", "rune/InscriptionData",
                "rune/WorksBuilt", "rune/WorksData", "rune/WorksOwners", "rune/WritScores", "warband/WarbandHolds",
                "warband/WarbandService", "season/SeasonData", "season/CorpsePurge", "city/CitySites", "bloom/dress/BloomDressing");
    }
}
