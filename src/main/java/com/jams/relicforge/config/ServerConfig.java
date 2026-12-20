package com.jams.relicforge.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Server settings, per world in {@code serverconfig/relicforge-server.toml} (a modpack ships its
 * defaults in {@code defaultconfigs/}). Only the server reads them. Every getter is safe before the
 * config has loaded (unit tests, world load) and falls back to the default.
 *
 * Game rules and datapacks cover the rest; HANDOFF.md's "For server admins" lists all three.
 */
public final class ServerConfig {
    private ServerConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    // ---- The Backrooms ----
    static { BUILDER.comment("The Backrooms: how players fall out of the world into it.").push("backrooms"); }

    public static final ForgeConfigSpec.BooleanValue BACKROOMS_ENTRY = BUILDER
            .comment("Players can fall into the Backrooms by accident (falling into the void, drowning deep at sea,",
                    "being dragged off by a Facsimile, seepage doors). Suffocating in a wall never takes anyone in.",
                    "Off stops every accidental way in; /relicforge backrooms still works, and anyone already inside",
                    "can still find the way out.")
            .translation("relicforge.configgui.backrooms.entry")
            .define("entry", true);

    public static final ForgeConfigSpec.DoubleValue NOCLIP_CHANCE = BUILDER
            .comment("Base noclip chance: drowning deep in the ocean rolls a quarter of this each hurt to come to in the Abyss.",
                    "(Suffocating in a wall no longer noclips anyone, 2026-11-01.)")
            .translation("relicforge.configgui.backrooms.noclipChance")
            .defineInRange("noclipChance", 0.06, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue VOID_CHANCE = BUILDER
            .comment("Chance to land in the Backrooms instead of dying each time a player takes void damage.")
            .translation("relicforge.configgui.backrooms.voidChance")
            .defineInRange("voidChance", 0.10, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue DRAG_ON_KILL_CHANCE = BUILDER
            .comment("Chance a player killed by a Facsimile is dragged into the Backrooms instead of dying.")
            .translation("relicforge.configgui.backrooms.dragOnKillChance")
            .defineInRange("dragOnKillChance", 0.25, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue DRAG_ON_GRAB_CHANCE = BUILDER
            .comment("Chance per squeeze that a Facsimile holding a player drags them into the Backrooms.")
            .translation("relicforge.configgui.backrooms.dragOnGrabChance")
            .defineInRange("dragOnGrabChance", 0.06, 0.0, 1.0);

    public static final ForgeConfigSpec.BooleanValue BACKROOMS_DH_GENERATION = BUILDER
            .comment("Distant Horizons may generate far-off terrain (LODs) in the Backrooms levels, the Abyss included.",
                    "Off by default: the levels are built for close fog and shuffle as you go, so distant generation there",
                    "only costs CPU. LODs of rooms you have already walked through still draw. Only matters with DH installed.")
            .translation("relicforge.configgui.backrooms.distantHorizonsGeneration")
            .define("distantHorizonsGeneration", false);

    public static final ForgeConfigSpec.BooleanValue VISIBLE_SHIFTS = BUILDER
            .comment("Every few minutes, while a player is calm, a room beside them rebuilds itself in sight: the lights go out,",
                    "walls sink and rise, and the region's plaque flips to its new code. Off: the Backrooms only shuffle out of sight.")
            .translation("relicforge.configgui.backrooms.visibleShifts")
            .define("visibleShifts", true);

    static { BUILDER.pop(); }

    // ---- The Annex ----
    static { BUILDER.comment("The Annex: the Blight's endgame raid dimension, reached through Breaches.").push("annex"); }

    public static final ForgeConfigSpec.BooleanValue ANNEX = BUILDER
            .comment("Breaches open into the Annex. Off keeps every Breach shut; anyone already inside can still leave.")
            .translation("relicforge.configgui.annex.enabled")
            .define("enabled", true);

    static { BUILDER.pop(); }

    // ---- Spawning ----
    static { BUILDER.comment("Spawning. For where and how often per biome, edit the datapack's biome modifiers and bearers files.").push("spawning"); }

    public static final ForgeConfigSpec.DoubleValue FACSIMILE_SPAWNS = BUILDER
            .comment("Share of natural Facsimile spawns that go ahead (1 = all, 0.5 = half, 0 = none).",
                    "Facsimiles placed by structures, Backrooms levels, bosses or spawn eggs are not affected.")
            .translation("relicforge.configgui.spawning.facsimileSpawnRate")
            .defineInRange("facsimileSpawnRate", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue BEARER_SPAWNS = BUILDER
            .comment("Multiplier on the chance a spawning mob carries relics (a relic bearer). 0 turns bearers off.",
                    "The bearers datapack's own per-mob and per-dimension odds and its cap still apply.")
            .translation("relicforge.configgui.spawning.bearerSpawnMultiplier")
            .defineInRange("bearerSpawnMultiplier", 1.0, 0.0, 10.0);

    public static final ForgeConfigSpec.DoubleValue MOB_LEVEL_SCALING = BUILDER
            .comment("How strongly hostile mobs grow with the Assimilation level of players near where they spawn: more health,",
                    "armour and a damage cut, relics and artifact armour up to Uncommon. They always trail the players (1 = mobs keep",
                    "pace with three quarters of a player's growth, stopping at what a level 60 player draws; 0.5 = half that; 0 = off).")
            .translation("relicforge.configgui.spawning.mobLevelScaling")
            .defineInRange("mobLevelScaling", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue MOB_ARTIFACT_ARMOUR = BUILDER
            .comment("Multiplier on the chance zombies, skeletons and other armour-wearing mobs spawn in artifact armour",
                    "(Common or Uncommon only; 2% for new players, up to 20% near high-level ones). 0 turns it off.",
                    "Which mobs can wear it: the entity tag relicforge:wears_artifacts.")
            .translation("relicforge.configgui.spawning.mobArtifactArmourMultiplier")
            .defineInRange("mobArtifactArmourMultiplier", 1.0, 0.0, 5.0);

    static { BUILDER.pop(); }

    // ---- The dome ----
    static { BUILDER.comment("The overworld's dome: a real wall round the world, under the indoor sky.").push("dome"); }

    public static final ForgeConfigSpec.BooleanValue DOME_WALL = BUILDER
            .comment("A real, unbreakable wall rings the overworld at wallRadius blocks from 0,0, and the indoor sky is fixed",
                    "to the world so its painted wall stands on it. Off keeps the older sky that travels with you and no wall.",
                    "Chunks already generated out there are walled in when they next load: everything past the wall's face in them,",
                    "builds and chests included, is cleared (the server log names each chunk). Turning it off leaves walls already built.")
            .translation("relicforge.configgui.dome.wall")
            .define("wall", true);

    public static final ForgeConfigSpec.IntValue DOME_RADIUS = BUILDER
            .comment("How far the wall stands from 0,0, in blocks. Change it before anyone has travelled that far: a wall",
                    "already built stays where it was.")
            .translation("relicforge.configgui.dome.wallRadius")
            .defineInRange("wallRadius", 15000, 2000, 29_000_000);

    static { BUILDER.pop(); }

    // ---- Runeworks ----
    static { BUILDER.comment("Runeworks: modules carved with the Runic Awl (crushing, washing, kilns, cisterns, anchors).").push("runeworks"); }

    public static final ForgeConfigSpec.BooleanValue RUNEWORKS_ANCHORS = BUILDER
            .comment("Anchors keep their chunk and the 8 around it loaded while they have Mana. Off: an Anchor forms but loads nothing.")
            .translation("relicforge.configgui.runeworks.anchors")
            .define("anchors", true);

    public static final ForgeConfigSpec.DoubleValue ANCHOR_MANA = BUILDER
            .comment("Mana an Anchor spends each second it keeps its chunks loaded (a common shard burns for 20).")
            .translation("relicforge.configgui.runeworks.anchorManaPerSecond")
            .defineInRange("anchorManaPerSecond", 6.0, 0.0, 1000.0);

    static { BUILDER.pop(); }

    // ---- Loot ----
    static { BUILDER.comment("Chest loot: relics, artifacts and shards in chests, other mods' chests included.",
            "Which chests and how good they are live in the datapack's relicforge_chest_loot files.").push("loot"); }

    public static final ForgeConfigSpec.BooleanValue CHEST_LOOT = BUILDER
            .comment("Chests (vanilla and every mod's) can hold relics, artifacts, shards and utility artifacts. Off: only mobs drop them.")
            .translation("relicforge.configgui.loot.chestLoot")
            .define("chestLoot", true);

    public static final ForgeConfigSpec.DoubleValue CHEST_LOOT_MULTIPLIER = BUILDER
            .comment("Multiplier on every chest's odds (0.5 = half as often). Lower it on servers with per-player chests (Lootr),",
                    "where every player rolls each chest once.")
            .translation("relicforge.configgui.loot.chestLootMultiplier")
            .defineInRange("chestLootMultiplier", 1.0, 0.0, 10.0);

    public static final ForgeConfigSpec.BooleanValue CHUNK_BUDGET = BUILDER
            .comment("Each chunk has a budget for relic loot from creatures, so mob farms can't farm relics. A relic bearer a",
                    "player kills there costs 1 point, as does every relic or artifact a creature drops there; a shard costs 0.25.",
                    "Bearer spawns and creature relic, shard and artifact drops in a chunk get rarer as its budget runs down,",
                    "and it slowly refills. Off: no budget. Chests, bosses and Blight rewards are never limited.")
            .translation("relicforge.configgui.loot.chunkBudget")
            .define("chunkBudget", true);

    public static final ForgeConfigSpec.DoubleValue CHUNK_BUDGET_SIZE = BUILDER
            .comment("Points in a full chunk budget.")
            .translation("relicforge.configgui.loot.chunkBudgetSize")
            .defineInRange("chunkBudgetSize", 8.0, 1.0, 1000.0);

    public static final ForgeConfigSpec.DoubleValue CHUNK_BUDGET_REGEN = BUILDER
            .comment("Minutes of game time for a chunk to regain one point (10 = an empty budget of 8 is full again in 80 minutes).")
            .translation("relicforge.configgui.loot.chunkBudgetMinutesPerPoint")
            .defineInRange("chunkBudgetMinutesPerPoint", 10.0, 0.0, 10000.0);

    static { BUILDER.pop(); }

    // --- research (rf398) ---------------------------------------------------------------------------------------
    static { BUILDER.comment("Research: the Ledger's notes on players' extraordinary deeds, paid as Research Satchels, and titles.").push("research"); }

    public static final ForgeConfigSpec.BooleanValue RESEARCH = BUILDER
            .comment("Notable deeds are written up, paid from each player's research fund and may earn titles. Off: no new Findings",
                    "(titles already earned keep working).")
            .translation("relicforge.configgui.research.research")
            .define("research", true);

    static { BUILDER.pop(); }

    // --- gore (cut in two) -----------------------------------------------------------------------------------------
    static { BUILDER.comment("Gore: creatures cut in two by a hard blade blow (the half farther from the head comes away).").push("gore"); }

    public static final ForgeConfigSpec.BooleanValue GORE_BISECT = BUILDER
            .comment("A killing blade blow can cut a creature in two. Off: never.")
            .translation("relicforge.configgui.gore.bisect")
            .define("bisect", true);

    public static final ForgeConfigSpec.DoubleValue GORE_BISECT_MIN_SHARE = BUILDER
            .comment("The least a single blow must deal, as a share of the creature's max health, to cut it in two (0.4 = 40%).")
            .translation("relicforge.configgui.gore.bisectMinShare")
            .defineInRange("bisectMinShare", 0.4, 0.0, 10.0);

    public static final ForgeConfigSpec.DoubleValue GORE_BISECT_CHANCE = BUILDER
            .comment("Chance a blow that could cut a creature in two does (0..1).")
            .translation("relicforge.configgui.gore.bisectChance")
            .defineInRange("bisectChance", 0.5, 0.0, 1.0);

    static { BUILDER.pop(); }

    // --- horde (the Bloom crowd) ----------------------------------------------------------------------------------
    static { BUILDER.comment("The Bloom crowd: how many walk near each player and when far figures become bodies.").push("horde"); }

    public static final ForgeConfigSpec.IntValue HORDE_WALKING_CAP = BUILDER
            .comment("Most walking crowd bodies near one player (more stay far figures). Higher costs server time and bandwidth.")
            .translation("relicforge.configgui.horde.walkingCap")
            .defineInRange("walkingCap", 450, 50, 2000);

    public static final ForgeConfigSpec.DoubleValue HORDE_FIGURE_VIEW = BUILDER
            .comment("Far figures a player is looking at become walking bodies from this many blocks (behind the player: 16).")
            .translation("relicforge.configgui.horde.figureView")
            .defineInRange("figureView", 48.0, 16.0, 96.0);

    static { BUILDER.pop(); }

    // --- crews (the party system) ---------------------------------------------------------------------------------
    static { BUILDER.comment("Crews: players who play as one side (no harm between them, shared research and credit).").push("crews"); }

    public static final ForgeConfigSpec.IntValue CREW_SIZE = BUILDER
            .comment("Most players in one Crew.")
            .translation("relicforge.configgui.crews.size")
            .defineInRange("size", 4, 2, 16);

    public static final ForgeConfigSpec.IntValue CREW_REJOIN_LOCK = BUILDER
            .comment("Minutes after leaving (or being put out of) a Crew before a player may join another.")
            .translation("relicforge.configgui.crews.rejoinLockMinutes")
            .defineInRange("rejoinLockMinutes", 5, 0, 1440);

    public static final ForgeConfigSpec.BooleanValue CREW_DOWNED = BUILDER
            .comment("A killing blow leaves a player with a Crew-mate near crawling for 20 s, for the Crew-mate to pick up.",
                    "Off: death is death.")
            .translation("relicforge.configgui.crews.downed")
            .define("downed", true);

    static { BUILDER.pop(); }

    // ---- The Abyss (polish: its own switch, as the Annex has; it used to ride backrooms.entry) ----
    static { BUILDER.comment("The Abyss: the drowned level under the Pool Rooms, home of the Sunken Facsimiles and the Leviathan.").push("abyss"); }

    public static final ForgeConfigSpec.BooleanValue ABYSS = BUILDER
            .comment("Players can reach the Abyss: through the Pool Rooms' deep-end drains, by drowning deep in the ocean, or dragged",
                    "down by a Sunken Facsimile. Off shuts every way in but /relicforge backrooms go abyss (a Sunken Facsimile drags",
                    "players to Level 0 instead); anyone already inside can still leave.")
            .translation("relicforge.configgui.abyss.enabled")
            .define("enabled", true);

    static { BUILDER.pop(); }

    // --- Runeworks limits (rf391, polish thread D) ---
    static { BUILDER.comment("Runeworks limits: how many chunk-loading Anchors each player may run.").push("runeworksLimits"); }

    public static final ForgeConfigSpec.IntValue MAX_ANCHORS = BUILDER
            .comment("Most Anchors one player may run at once, across every dimension. Their awl caps them too: none below a Rare awl, 1 at Rare and Epic, 2 at Mythic.")
            .translation("relicforge.configgui.runeworksLimits.maxAnchorsPerPlayer")
            .defineInRange("maxAnchorsPerPlayer", 2, 0, 64);

    public static final ForgeConfigSpec.IntValue MAX_GRAND = BUILDER
            .comment("Most grand works (Gatehouses and the other endgame Runeworks) one player may have carved at once, across every dimension. 0: no cap.")
            .translation("relicforge.configgui.runeworksLimits.maxGrandWorksPerPlayer")
            .defineInRange("maxGrandWorksPerPlayer", 12, 0, 256);

    static { BUILDER.pop(); }

    // --- Grand works (rf401): each can be turned off ---
    static { BUILDER.comment("Grand works: the endgame Runeworks. Off: the work still forms but does nothing.").push("grandWorks"); }

    public static final ForgeConfigSpec.BooleanValue GATEHOUSES = BUILDER
            .comment("Gatehouses: paired portal frames that carry players, items, fluid and Mana between them, across dimensions too.")
            .translation("relicforge.configgui.grandWorks.gatehouses")
            .define("gatehouses", true);
    public static final ForgeConfigSpec.BooleanValue LODESTAR_GATES = BUILDER
            .comment("Lodestar Gates: tears opened onto any place fixed with a Bearing (never into the Annex, Holds or the pocket).")
            .translation("relicforge.configgui.grandWorks.lodestarGates")
            .define("lodestarGates", true);
    public static final ForgeConfigSpec.BooleanValue ORRERIES = BUILDER
            .comment("Scrying Orreries: sight leaves the body and flies over the land within reach, fixing bearings and sensing what's below.")
            .translation("relicforge.configgui.grandWorks.orreries")
            .define("orreries", true);
    public static final ForgeConfigSpec.BooleanValue WELLSPRINGS = BUILDER
            .comment("Ley Wellsprings: shafts dug through ley lines draw Mana for nothing, by the loop round them and its tuning.")
            .translation("relicforge.configgui.grandWorks.wellsprings")
            .define("wellsprings", true);
    public static final ForgeConfigSpec.BooleanValue REACTORS = BUILDER
            .comment("Kernel Reactors: a Hegemon Kernel burnt for Mana under pressure; a breach roots the Blight round it.")
            .translation("relicforge.configgui.grandWorks.reactors")
            .define("reactors", true);
    public static final ForgeConfigSpec.BooleanValue STORMSPIRES = BUILDER
            .comment("Stormspires: catch lightning for Mana, call storms, clear the sky and turn the day (under the sky powers' rule and cooldowns).")
            .translation("relicforge.configgui.grandWorks.stormspires")
            .define("stormspires", true);
    public static final ForgeConfigSpec.BooleanValue WARDS = BUILDER
            .comment("Aegis Wards: domes over a base that stop hostile spawns, the Blight, blast damage, hiding mimics or lightning inside.")
            .translation("relicforge.configgui.grandWorks.wards")
            .define("wards", true);
    public static final ForgeConfigSpec.BooleanValue QUICKENING = BUILDER
            .comment("Quickening Engines: speed random ticks, furnaces, brewing stands and Runeworks modules round them.")
            .translation("relicforge.configgui.grandWorks.quickening")
            .define("quickening", true);
    public static final ForgeConfigSpec.BooleanValue LODE_GARDENS = BUILDER
            .comment("Lode Gardens: sealed stone vaults where ore of a framed seed's kind grows back for Mana.")
            .translation("relicforge.configgui.grandWorks.lodeGardens")
            .define("lodeGardens", true);
    public static final ForgeConfigSpec.BooleanValue DEMESNES = BUILDER
            .comment("Demesnes: Deed Halls opening onto each player's own estate in the demesne dimension, grown with Mana.")
            .translation("relicforge.configgui.grandWorks.demesnes")
            .define("demesnes", true);
    public static final ForgeConfigSpec.BooleanValue CHOIRS = BUILDER
            .comment("Reliquary Choirs: relics framed on a hall's stalls lend their passive boons and auras to allies round it.")
            .translation("relicforge.configgui.grandWorks.choirs")
            .define("choirs", true);
    public static final ForgeConfigSpec.BooleanValue BREACH_ENGINES = BUILDER
            .comment("Breach Engines: shafts to the bottom of the world that draw a beaten level's materials up, and its monsters with them.")
            .translation("relicforge.configgui.grandWorks.breachEngines")
            .define("breachEngines", true);
    public static final ForgeConfigSpec.BooleanValue APOTHEOSIS_ENGINES = BUILDER
            .comment("Apotheosis Engines: huge crucibles that raise a framed Rare or Fabled relic or artifact one rank, for sure, for relics poured in and a colossal amount of Mana.")
            .translation("relicforge.configgui.grandWorks.apotheosisEngines")
            .define("apotheosisEngines", true);
    public static final ForgeConfigSpec.BooleanValue WITNESS_SPIRES = BUILDER
            .comment("Witness Spires: tall columns far out from an Apotheosis Engine that bank Mana and hold a great house's Tithe for the Transcendence rite.")
            .translation("relicforge.configgui.grandWorks.witnessSpires")
            .define("witnessSpires", true);
    public static final ForgeConfigSpec.IntValue TRANSCENDENT_PER_PLAYER = BUILDER
            .comment("Transcendent relics one player may be raised to bear (each is bound to its bearer).")
            .translation("relicforge.configgui.grandWorks.transcendentPerPlayer")
            .defineInRange("transcendentPerPlayer", 1, 0, 64);
    public static final ForgeConfigSpec.DoubleValue TRANSCEND_ASSAULT_PACE = BUILDER
            .comment("How fast hostiles come for the Witness Spires and the Ladder during a Transcendence Climb (1 normal; lower for small servers).")
            .translation("relicforge.configgui.grandWorks.transcendAssaultPace")
            .defineInRange("transcendAssaultPace", 1.0, 0.1, 4.0);

    static { BUILDER.pop(); }

    // --- Backrooms PvP (pvp/backrooms-pvp-design.md, P1-P12 all A) ---
    static { BUILDER.comment("PvP: players may fight each other in the Backrooms; elsewhere this decides too.").push("pvp"); }

    public static final ForgeConfigSpec.BooleanValue PVP_BACKROOMS = BUILDER
            .comment("Players can hurt each other in every Backrooms level and the Abyss, even with pvp=false in server.properties.",
                    "Scoreboard teams that forbid friendly fire still hold.")
            .translation("relicforge.configgui.pvp.backrooms")
            .define("backrooms", true);

    public static final ForgeConfigSpec.EnumValue<com.jams.relicforge.core.pvp.PvpRules.Elsewhere> PVP_ELSEWHERE = BUILDER
            .comment("Outside the Backrooms. OFF (the default): no PvP anywhere else, even with pvp=true in server.properties,",
                    "so relic powers never touch another player there. FOLLOW: server.properties decides. ON: PvP everywhere.",
                    "(Renamed from 'elsewhere', whose FOLLOW default let overworld PvP through on servers with pvp=true.)")
            .translation("relicforge.configgui.pvp.outside")
            .defineEnum("outside", com.jams.relicforge.core.pvp.PvpRules.Elsewhere.OFF);

    public static final ForgeConfigSpec.BooleanValue PVP_LAIRS = BUILDER
            .comment("PvP inside a Department Head's lair while its fight is on. False: the fight stays between the boss and the players.")
            .translation("relicforge.configgui.pvp.lairs")
            .define("lairs", false);

    public static final ForgeConfigSpec.IntValue PVP_ARRIVAL_GRACE = BUILDER
            .comment("Seconds after arriving on a Backrooms level that other players can't hurt you. Attacking a player ends it. 0: none.")
            .translation("relicforge.configgui.pvp.arrivalGrace")
            .defineInRange("arrivalGrace", 15, 0, 600);

    public static final ForgeConfigSpec.IntValue PVP_ACCIDENT_GRACE = BUILDER
            .comment("Seconds of that grace for someone who fell in by accident (the void, a drag, seepage), if longer.")
            .translation("relicforge.configgui.pvp.accidentGrace")
            .defineInRange("accidentGrace", 60, 0, 600);

    public static final ForgeConfigSpec.BooleanValue PVP_AREA_SPARES = BUILDER
            .comment("Area hits (blasts, clouds, rings) spare players you haven't fought in the last 30 s: only a direct blow",
                    "(melee, a shot, a power aimed at them) starts a fight.")
            .translation("relicforge.configgui.pvp.areaSpares")
            .define("areaSpares", true);

    public static final ForgeConfigSpec.BooleanValue PVP_RESEARCH = BUILDER
            .comment("Killing a player in the Backrooms is a research deed, worth more the stronger they were than you.")
            .translation("relicforge.configgui.pvp.research")
            .define("research", true);

    static { BUILDER.pop(); }

    // --- The Archivist finale (audit 2026-10-25, P1, Q7 A) ---
    static { BUILDER.comment("The Archivist finale: whether it can start, and whether it starts by itself.").push("archivist"); }

    public static final ForgeConfigSpec.BooleanValue ARCHIVIST_ENABLED = BUILDER
            .comment("False: no finale on this server. A Hegemon Kernel can't be sent up, and one already under way holds still.")
            .translation("relicforge.configgui.archivist.enabled")
            .define("enabled", true);

    public static final ForgeConfigSpec.BooleanValue ARCHIVIST_AUTO_START = BUILDER
            .comment("False: once the prelude's journal is all out, the finale waits for an operator",
                    "(/relicforge archivist stage opening) instead of opening by itself.")
            .translation("relicforge.configgui.archivist.autoStart")
            .define("autoStart", true);

    static { BUILDER.pop(); }

    // --- Chunk holds (audit 2026-10-25, P3): everything that keeps chunks loaded with nobody near ---
    static { BUILDER.comment("Chunk holds: Anchors, open Gatehouses and Lodestar tears, and Mythic Warband holds.").push("chunkHolds"); }

    public static final ForgeConfigSpec.IntValue MAX_HELD_CHUNKS = BUILDER
            .comment("Most chunks one player's things may keep loaded at once, across every dimension. An Anchor, an open Gatehouse's",
                    "twin, a Lodestar tear's landing and a Mythic Warband's banner each keep 9. Anchors are also capped by",
                    "runeworksLimits.maxAnchorsPerPlayer. 0: no cap.")
            .translation("relicforge.configgui.chunkHolds.maxHeldChunksPerPlayer")
            .defineInRange("maxHeldChunksPerPlayer", 45, 0, 1024);

    public static final ForgeConfigSpec.IntValue OWNER_IDLE_DAYS = BUILDER
            .comment("Anchors and Warband holds whose owner hasn't been online for this many days let their chunks go, and hold again",
                    "once the owner is back. 0: never.")
            .translation("relicforge.configgui.chunkHolds.ownerIdleDays")
            .defineInRange("ownerIdleDays", 14, 0, 3650);

    public static final ForgeConfigSpec.BooleanValue WARBAND_HOLDS = BUILDER
            .comment("A Mythic Warband keeps the ground round its banner loaded while the company holds it there.")
            .translation("relicforge.configgui.chunkHolds.warbandHolds")
            .define("warbandHolds", true);

    static { BUILDER.pop(); }

    // --- The Plenum (Nether expansion, step 1): the Mains ---
    static { BUILDER.comment("The Plenum: the Nether's Mains, the great pipes that carry its pressure.").push("plenum"); }

    public static final ForgeConfigSpec.BooleanValue PLENUM_MAINS = BUILDER
            .comment("Mains generate in new Nether chunks, Plenum Taps draw on them, and conduits carry Mana eight times as far in the Nether.")
            .translation("relicforge.configgui.plenum.mains")
            .define("mains", true);

    public static final ForgeConfigSpec.BooleanValue PLENUM_RETROFIT = BUILDER
            .comment("Mains are also built into Nether chunks made before them, near players, skipping fortresses, bastions,",
                    "anything a player built and claims they can't build in. Off: only new chunks get them (regenerate the Nether instead).")
            .translation("relicforge.configgui.plenum.retrofit")
            .define("retrofit", true);

    public static final ForgeConfigSpec.BooleanValue PLENUM_STOKERS = BUILDER
            .comment("Stokers (the plant's Facsimile staff) and pipework mimics turn up near Mains and in Valve Halls, under their own",
                    "count (not the monster cap) and never within 32 blocks of anything a player placed.")
            .translation("relicforge.configgui.plenum.stokers")
            .define("stokers", true);

    public static final ForgeConfigSpec.BooleanValue PLENUM_BLOWDOWNS = BUILDER
            .comment("A Main left near bursting for a long while, with a player near, blows at a Junction: a few minutes of steam,",
                    "Stokers and loose Pressure Cores until its valve wheels are turned shut.")
            .translation("relicforge.configgui.plenum.blowdowns")
            .define("blowdowns", true);
    public static final ForgeConfigSpec.BooleanValue PLENUM_ROOTS = BUILDER
            .comment("The Blight's roots: a Nether Hive under an overworld Hive (by the 8:1) feeds it, and cutting it weakens the",
                    "Hive above; a wounded overworld Hive may send a root down; Nether Hives plate Mains and drill the lava sea.")
            .translation("relicforge.configgui.plenum.roots")
            .define("roots", true);

    static { BUILDER.pop(); }

    // ---- The Interstice (Nether/End expansion step 4: the End's Strands and Seams) ----
    static { BUILDER.comment("The Interstice: the End as the glue between the building's rooms. Strands (huge room-coloured cables) run",
            "between its islands, each with Seams where its room bleeds into the end stone and a Stitch you can unpick to cross.").push("interstice"); }

    public static final ForgeConfigSpec.BooleanValue INTERSTICE_STRANDS = BUILDER
            .comment("Generate Strands, their knots and Seams in new End chunks (never within 250 blocks of 0, 0: the main island is",
                    "left alone).")
            .translation("relicforge.configgui.interstice.strands")
            .define("strands", true);

    public static final ForgeConfigSpec.BooleanValue INTERSTICE_RETROFIT = BUILDER
            .comment("Build Strands and Seams into End chunks generated before this update, once, as players come near. A chunk with",
                    "anything players built in it is left as it is. Off: new chunks only (regenerating the End lays them out whole).")
            .translation("relicforge.configgui.interstice.retrofit")
            .define("retrofit", true);

    public static final ForgeConfigSpec.BooleanValue INTERSTICE_STITCHES = BUILDER
            .comment("Stitches can be unpicked to cross into a Seam's room (a toll of strand fibre or a Rare shard, once per player",
                    "per Seam per day). Off: they hold fast.")
            .translation("relicforge.configgui.interstice.stitches")
            .define("stitches", true);
    public static final ForgeConfigSpec.BooleanValue INTERSTICE_PLATING = BUILDER
            .comment("The Blight's road: plating creeps out along the Strands from the Annex's as the overworld's strain rises, with",
                    "Clamps guarding it; cut back, it drops Lattice Filings. Couriers walk the Annex's Strand on Convergence days.",
                    "Off: no plating is grown (what's built stays until cut).")
            .translation("relicforge.configgui.interstice.plating")
            .define("plating", true);
    public static final ForgeConfigSpec.BooleanValue INTERSTICE_BREACH_BONUS = BUILDER
            .comment("A Breach Key used on the Annex's Seam in the End opens a Breach one tier higher than the key.")
            .translation("relicforge.configgui.interstice.breachBonus")
            .define("breachBonus", true);
    public static final ForgeConfigSpec.BooleanValue INTERSTICE_ACCIDENTS = BUILDER
            .comment("Now and then an accident (the void, falling out of a Backrooms level, a slipstream walk past the world's edge)",
                    "lands you on a Strand in the End instead. Needs backrooms.entry.")
            .translation("relicforge.configgui.interstice.accidents")
            .define("accidents", true);
    public static final ForgeConfigSpec.BooleanValue INTERSTICE_SPLICERS = BUILDER
            .comment("Splicers (Facsimiles that keep the Strands) and the Interstice's mimics turn up near Strands, and come for",
                    "anyone cutting one; End cities get a Splice Locker and a biting shulker box. Off: none of it (cut fibre still",
                    "grows back).")
            .translation("relicforge.configgui.interstice.splicers")
            .define("splicers", true);

    static { BUILDER.pop(); }

    // ---- The journey log ----
    static { BUILDER.comment("The journey log: a server-side record of how each player moves through the mod, for reading a test server's funnel.").push("journey"); }

    public static final ForgeConfigSpec.BooleanValue JOURNEY = BUILDER
            .comment("Record each player's journey in <world>/relicforge/journey/<uuid>.jsonl: sessions, time per dimension, deaths,",
                    "and the first time they touch each system. Nothing is shown or sent to players; ops read it with",
                    "/relicforge journey report. Off: nothing more is written (files already written stay).")
            .translation("relicforge.configgui.journey.enabled")
            .define("enabled", true);

    static { BUILDER.pop(); }

    // ---- The workshop ----
    static { BUILDER.comment("The forge workshop: kilns, casting and its automation.").push("workshop"); }

    public static final ForgeConfigSpec.DoubleValue WORKSHOP_MELT_PACE = BUILDER
            .comment("How fast kilns melt what is fed to them. 1 is as designed, 2 twice as fast, 0.5 half.")
            .translation("relicforge.configgui.workshop.meltPace")
            .defineInRange("meltPace", 1.0, 0.25, 4.0);

    public static final ForgeConfigSpec.BooleanValue WORKSHOP_KILN_STONES = BUILDER
            .comment("Whether the stone a kiln's walls are built of changes how it works (granite melts faster and burns more,",
                    "tuff makes fuel last, and so on). Off: every kiln works as plain stone; the walls still set its grade.")
            .translation("relicforge.configgui.workshop.kilnStones")
            .define("kilnStones", true);

    public static final ForgeConfigSpec.BooleanValue WORKSHOP_REDSTONE_FAUCETS = BUILDER
            .comment("Whether a Faucet under a redstone signal pours Ingot Molds and Casting Basins by itself.")
            .translation("relicforge.configgui.workshop.redstoneFaucets")
            .define("redstoneFaucets", true);

    static { BUILDER.pop(); }

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    public static double workshopMeltPace() { return get(WORKSHOP_MELT_PACE, 1.0); }

    public static boolean kilnStones() { return get(WORKSHOP_KILN_STONES, true); }

    public static boolean redstoneFaucets() { return get(WORKSHOP_REDSTONE_FAUCETS, true); }

    public static boolean backroomsEntry() { return get(BACKROOMS_ENTRY, true); }

    public static double noclipChance() { return get(NOCLIP_CHANCE, 0.06); }

    public static double voidChance() { return get(VOID_CHANCE, 0.10); }

    public static double dragOnKillChance() { return get(DRAG_ON_KILL_CHANCE, 0.25); }

    public static double dragOnGrabChance() { return get(DRAG_ON_GRAB_CHANCE, 0.06); }

    public static boolean backroomsDhGeneration() { return get(BACKROOMS_DH_GENERATION, false); }

    public static boolean annex() { return get(ANNEX, true); }

    public static boolean journey() { return get(JOURNEY, true); }

    public static boolean abyss() { return get(ABYSS, true); }

    public static double facsimileSpawnRate() { return get(FACSIMILE_SPAWNS, 1.0); }

    public static double bearerSpawnMultiplier() { return get(BEARER_SPAWNS, 1.0); }

    public static double mobLevelScaling() { return get(MOB_LEVEL_SCALING, 1.0); }

    public static double mobArtifactArmourMultiplier() { return get(MOB_ARTIFACT_ARMOUR, 1.0); }

    public static boolean domeWall() { return get(DOME_WALL, true); }

    public static int domeRadius() { return get(DOME_RADIUS, 15000); }

    public static boolean runeworksAnchors() { return get(RUNEWORKS_ANCHORS, true); }

    public static double anchorManaPerSecond() { return get(ANCHOR_MANA, 6.0); }

    public static boolean chestLoot() { return get(CHEST_LOOT, true); }

    public static double chestLootMultiplier() { return get(CHEST_LOOT_MULTIPLIER, 1.0); }

    public static boolean chunkBudget() { return get(CHUNK_BUDGET, true); }

    public static double chunkBudgetSize() { return get(CHUNK_BUDGET_SIZE, 8.0); }

    public static double chunkBudgetMinutesPerPoint() { return get(CHUNK_BUDGET_REGEN, 10.0); }

    public static boolean research() { return get(RESEARCH, true); }
    public static int crewSize() { return get(CREW_SIZE, 4); }

    public static int crewRejoinLockMinutes() { return get(CREW_REJOIN_LOCK, 5); }

    public static boolean crewDowned() { return get(CREW_DOWNED, true); }
    public static int maxAnchorsPerPlayer() { return get(MAX_ANCHORS, 2); }

    public static int maxGrandWorksPerPlayer() { return get(MAX_GRAND, 12); }

    public static boolean gatehouses() { return get(GATEHOUSES, true); }
    public static boolean lodestarGates() { return get(LODESTAR_GATES, true); }
    public static boolean orreries() { return get(ORRERIES, true); }
    public static boolean wellsprings() { return get(WELLSPRINGS, true); }
    public static boolean reactors() { return get(REACTORS, true); }
    public static boolean stormspires() { return get(STORMSPIRES, true); }
    public static boolean wards() { return get(WARDS, true); }
    public static boolean quickening() { return get(QUICKENING, true); }
    public static boolean lodeGardens() { return get(LODE_GARDENS, true); }
    public static boolean demesnes() { return get(DEMESNES, true); }
    public static boolean choirs() { return get(CHOIRS, true); }
    public static boolean breachEngines() { return get(BREACH_ENGINES, true); }
    public static boolean apotheosisEngines() { return get(APOTHEOSIS_ENGINES, true); }
    public static boolean witnessSpires() { return get(WITNESS_SPIRES, true); }
    public static boolean plenumMains() { return get(PLENUM_MAINS, true); }
    public static boolean plenumRetrofit() { return get(PLENUM_RETROFIT, true); }
    public static boolean plenumStokers() { return get(PLENUM_STOKERS, true); }
    public static boolean plenumBlowdowns() { return get(PLENUM_BLOWDOWNS, true); }
    public static boolean plenumRoots() { return get(PLENUM_ROOTS, true); }
    public static int transcendentPerPlayer() { return get(TRANSCENDENT_PER_PLAYER, 1); }
    public static double transcendAssaultPace() { return get(TRANSCEND_ASSAULT_PACE, 1.0); }

    public static boolean goreBisect() { return get(GORE_BISECT, true); }
    public static int hordeWalkingCap() { return get(HORDE_WALKING_CAP, 450); }
    public static double hordeFigureView() { return get(HORDE_FIGURE_VIEW, 48.0); }
    public static double goreBisectMinShare() { return get(GORE_BISECT_MIN_SHARE, 0.4); }
    public static double goreBisectChance() { return get(GORE_BISECT_CHANCE, 0.5); }

    public static boolean pvpBackrooms() { return get(PVP_BACKROOMS, true); }
    public static com.jams.relicforge.core.pvp.PvpRules.Elsewhere pvpElsewhere() { return get(PVP_ELSEWHERE, com.jams.relicforge.core.pvp.PvpRules.Elsewhere.OFF); }
    public static int pvpAccidentGrace() { return get(PVP_ACCIDENT_GRACE, 60); }
    public static boolean pvpAreaSpares() { return get(PVP_AREA_SPARES, true); }
    public static boolean pvpLairs() { return get(PVP_LAIRS, false); }
    public static int pvpArrivalGrace() { return get(PVP_ARRIVAL_GRACE, 15); }
    public static boolean pvpResearch() { return get(PVP_RESEARCH, true); }

    public static boolean archivistEnabled() { return get(ARCHIVIST_ENABLED, true); }
    public static boolean archivistAutoStart() { return get(ARCHIVIST_AUTO_START, true); }
    public static int maxHeldChunksPerPlayer() { return get(MAX_HELD_CHUNKS, 45); }
    public static int ownerIdleDays() { return get(OWNER_IDLE_DAYS, 14); }
    public static boolean warbandHolds() { return get(WARBAND_HOLDS, true); }

    public static boolean intersticeStrands() { return get(INTERSTICE_STRANDS, true); }
    public static boolean intersticeRetrofit() { return get(INTERSTICE_RETROFIT, true); }
    public static boolean intersticeStitches() { return get(INTERSTICE_STITCHES, true); }
    public static boolean intersticeSplicers() { return get(INTERSTICE_SPLICERS, true); }
    public static boolean intersticeAccidents() { return get(INTERSTICE_ACCIDENTS, true); }
    public static boolean intersticePlating() { return get(INTERSTICE_PLATING, true); }
    public static boolean intersticeBreachBonus() { return get(INTERSTICE_BREACH_BONUS, true); }

    private static <T> T get(ForgeConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            return value.get();
        } catch (IllegalStateException notLoadedYet) {
            return fallback;
        }
    }
}
