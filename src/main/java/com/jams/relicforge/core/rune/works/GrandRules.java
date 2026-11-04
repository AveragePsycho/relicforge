package com.jams.relicforge.core.rune.works;

import java.util.List;

/**
 * The numbers of the grand works (rf401, design automation/grand-runeworks-design.md). A grand work is a module like
 * any other, carved at Fabled awl rank or better, with three costs, all Mana: a charge that wakes it the first time,
 * an upkeep while it runs, and a cost per use. Mana is what limits them (Jams): nothing here caps what they give back.
 */
public final class GrandRules {
    private GrandRules() {}

    /** Every grand work's Mana costs and keystone room run this much over their first numbers (Jams, 2026-10-27). */
    public static final double COST = 1.2;

    /**
     * What a grand writ's condensed Mana leaves of its upkeep (writ logic step 5): its folios Feed it flasks, and each
     * grade of their average takes a tenth off, to {@link #FED_FLOOR} at most (Jams: never cheaper than 60%).
     */
    public static final double FED_STEP = 0.1, FED_FLOOR = 0.6;

    public static double fed(double grade) {
        return Math.max(FED_FLOOR, 1 - FED_STEP * Math.max(0, grade));
    }

    /** Nether/End step 8: a Nether Star burns in a Kernel Reactor at this share of a Kernel's output (and never breaches). */
    public static final double REACTOR_STAR = 0.5;
    /** Nether/End step 8: the Essence a Nether Star renders into at the Apotheosis Engine (a Fabled relic's worth). */
    public static final int STAR_ESSENCE = 27;

    /** The Mana a grand keystone holds: room for its wake and some running. */
    public static double cap(ModuleKind kind) {
        return COST * switch (kind) {
            case GATEHOUSE -> 4000;
            case LODESTAR -> 30000;
            case ORRERY -> 8000;
            case WELLSPRING -> 15000;
            case REACTOR -> 20000;
            case SPIRE -> 8000;
            case WARD -> 8000;
            case QUICKENING -> 8000;
            case GARDEN -> 10000;
            case DEMESNE -> 20000;
            case CHOIR -> 8000;
            case BREACH -> 30000;
            case APOTHEOSIS -> 50000;
            case WITNESS -> 30000;
            default -> 0;
        };
    }

    /** The Mana that wakes a grand work the first time (spent once; the keystone stays awake while it's carved). */
    public static double wake(ModuleKind kind) {
        return COST * switch (kind) {
            case GATEHOUSE -> 2000;
            case LODESTAR -> 20000;
            case ORRERY -> 5000;
            case WELLSPRING -> 10000;
            case REACTOR -> 15000;
            case SPIRE -> 5000;
            case WARD -> 5000;
            case QUICKENING -> 5000;
            case GARDEN -> 5000;
            case DEMESNE -> 10000;
            case CHOIR -> 5000;
            case BREACH -> 20000;
            case APOTHEOSIS -> 40000;
            case WITNESS -> 20000;
            default -> 0;
        };
    }

    /** The weakest frame tier a grand work runs at (0 Crude, 1 Tempered, 2 Resonant). */
    public static int minTier(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> 1;
            case LODESTAR -> 2;
            case ORRERY -> 1;
            case WELLSPRING -> 2;
            case REACTOR -> 2;
            case SPIRE -> 1;
            case WARD -> 1;
            case QUICKENING -> 1;
            case GARDEN -> 2;
            case DEMESNE -> 2;
            case CHOIR -> 1;
            case BREACH -> 2;
            case APOTHEOSIS -> 2;
            case WITNESS -> 2;
            default -> 0;
        };
    }

    /** The least rarity (0 Common to 4 Mythic) of the relic set in a grand keystone as its core; -1 when it needs none. */
    public static int coreRarity(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> 2;
            case SPIRE -> 3;
            case QUICKENING -> 3;
            case CHOIR -> 3;
            default -> -1;
        };
    }

    /**
     * Whether a player who has formed {@code built} of the {@code ordinary} kinds of ordinary module has the Smith's
     * Guide's Grand Works pages (Jams: only after building at least half of them).
     */
    public static boolean guideOpens(int built, int ordinary) {
        return ordinary > 0 && built * 2 >= ordinary;
    }

    // --- Apotheosis Engine (fabled-mythic/apotheosis-engine; Jams 2026-10-24: 1B, 2A, 3C, 4A..9A) -----------------------

    /**
     * Essence a relic of each rank renders into (Common 1 up to Mythic 81, three times as much per rank), so the great
     * pile of Commons and Uncommons nobody keeps is worth pouring in.
     */
    public static int essence(com.jams.relicforge.core.relic.Rarity r) {
        int e = 1;
        for (int i = 0; i < r.ordinal(); i++) e *= 3;
        return e;
    }

    /** The rank a piece of {@code from} rises to, or null when the Engine won't take it (below Rare, or Mythic already). */
    public static com.jams.relicforge.core.relic.Rarity ascendsTo(com.jams.relicforge.core.relic.Rarity from) {
        return from == com.jams.relicforge.core.relic.Rarity.RARE ? com.jams.relicforge.core.relic.Rarity.FABLED
                : from == com.jams.relicforge.core.relic.Rarity.FABLED ? com.jams.relicforge.core.relic.Rarity.MYTHIC : null;
    }

    /** Essence a rising to {@code to} takes (Jams 3C, twice the first draft's): 240 for Fabled (about 27 Rares), 800 for Mythic. */
    public static int essenceNeed(com.jams.relicforge.core.relic.Rarity to) {
        return to == com.jams.relicforge.core.relic.Rarity.MYTHIC ? 800 : 240;
    }

    /** Mana a rising to {@code to} draws over its run: 240,000 for Fabled, 1,200,000 for Mythic. */
    public static double manaNeed(com.jams.relicforge.core.relic.Rarity to) {
        return COST * (to == com.jams.relicforge.core.relic.Rarity.MYTHIC ? 1_200_000 : 240_000);
    }

    /**
     * The most Mana a second it draws into a rising to {@code to}: 80 (Fabled, about 50 minutes) or 160 (Mythic, about two
     * hours) at the smallest crucible, up to twice that at the largest. Size buys time, never Mana.
     */
    public static double drawRate(com.jams.relicforge.core.relic.Rarity to, int volume) {
        double base = COST * (to == com.jams.relicforge.core.relic.Rarity.MYTHIC ? 160 : 80);
        return base * crucibleSpeed(volume);
    }

    /** 1 at the smallest crucible's inside (7 by 7 by 20) up to 2 at the largest (13 by 13 by 40). */
    public static double crucibleSpeed(int volume) {
        double lo = (double) Shapes.MIN_CRUCIBLE * Shapes.MIN_CRUCIBLE * Shapes.MIN_CRUCIBLE_H;
        double hi = (double) Shapes.MAX_CRUCIBLE * Shapes.MAX_CRUCIBLE * Shapes.MAX_CRUCIBLE_H;
        return 1 + Math.max(0, Math.min(1, (volume - lo) / (hi - lo)));
    }

    /** Kilns its foot needs (formed, within {@link #KILN_REACH} of its walls), and relics each pair of them renders a second. */
    public static final int KILNS = 4, KILN_REACH = 2;

    /** Relics rendered a cycle by {@code kilns} Kilns round its foot: none under four, then one per two. */
    public static int renders(int kilns) {
        return kilns < KILNS ? 0 : kilns / 2;
    }

    /** Essence its crucible holds at most: enough for a Mythic rising and a Fabled one behind it. */
    public static final int ESSENCE_CAP = 1200;

    /** Its Halo: pylons a Mythic rising needs, one in each eighth of the circle, between these distances from the crucible's middle. */
    public static final int HALO_PYLONS = 8, HALO_MIN_R = 16, HALO_MAX_R = 32, HALO_TALL = 3;

    /** Which eighth of the circle round the crucible's middle an offset lies in (0 to 7, east first, turning south). */
    public static int octant(double dx, double dz) {
        double a = Math.atan2(dz, dx);
        if (a < 0) a += Math.PI * 2;
        return Math.min(7, (int) (a / (Math.PI / 4)));
    }

    /** The share of a Mythic rising past which its Halo throws its beam and draws foes to it. */
    public static final double BEACON_FROM = 0.8;
    /** Ticks between foes drawn to the beam, how near a player must be for them to come, and the most loose at once. */
    public static final int BEACON_GAP = 600, BEACON_PLAYER = 64, BEACON_CAP = 8;
    /** How near a pylon's foot a hostile darkens it (blocks across, and up or down). */
    public static final double DARK_ACROSS = 3, DARK_UP = 4;

    /** How hard fed relics lean the new slots' rolls: an entry's weight times 1 + this per fed relic that carried it. */
    public static final int LEAN = 2, LEAN_MOST = 6, LEAN_KEEP = 64;

    /** The lean an entry has from {@code carried} fed relics: 1 for none, up to 1 + LEAN x LEAN_MOST. */
    public static int lean(int carried) {
        return 1 + LEAN * Math.max(0, Math.min(LEAN_MOST, carried));
    }

    /**
     * Fed relics' entries, counted ("axis:id" to how many fed relics carried it; "origin:x" for their origins), as kept on
     * its keystone: "k=n,k=n". Only the {@link #LEAN_KEEP} most carried are kept.
     */
    public static java.util.Map<String, Integer> readLean(String s) {
        java.util.Map<String, Integer> out = new java.util.TreeMap<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(",")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                out.merge(part.substring(0, eq), Integer.parseInt(part.substring(eq + 1)), Integer::sum);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public static String writeLean(java.util.Map<String, Integer> lean) {
        List<java.util.Map.Entry<String, Integer>> all = new java.util.ArrayList<>(lean.entrySet());
        all.sort(java.util.Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(java.util.Map.Entry.comparingByKey()));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(LEAN_KEEP, all.size()); i++) {
            if (b.length() > 0) b.append(',');
            b.append(all.get(i).getKey()).append('=').append(all.get(i).getValue());
        }
        return b.toString();
    }

    // --- Breach Engine (rf415) ---------------------------------------------------------------------------

    /** Its upkeep (Mana a second), ticks between draws (5 minutes), and seal faces that make it safer. */
    public static final double BREACH_UPKEEP = 15 * COST;
    public static final int BREACH_GAP = 6000, BREACH_SEALS = 8;
    /** How near the bottom of the world its shaft must reach. */
    public static final int BREACH_FLOOR = 8;

    /** The chance a draw brings an incursion up with it: lower with all eight seal faces carved. */
    public static double breachIncursion(boolean sealed) {
        return sealed ? 0.15 : 0.30;
    }

    /** Where a breach opens for a core: a badge's level, "annex" for a Hegemon's model, else null. */
    public static String breachPlace(String badgeLevel, boolean model) {
        return breachPlace(badgeLevel, model, null);
    }

    /**
     * Nether/End step 7 (design 5.4): a framed Pressure Core opens it onto the plant (the Plenum's Mains), framed Lattice
     * Filings onto the Interstice. {@code item}: the framed item's id path, or null.
     */
    public static String breachPlace(String badgeLevel, boolean model, String item) {
        if (model) return "annex";
        if ("pressure_core".equals(item)) return "plant";
        if ("lattice_filings".equals(item)) return "interstice";
        return badgeLevel == null || badgeLevel.isEmpty() ? null : badgeLevel;
    }

    private static final List<String> BACKROOMS = List.of("facsimile_remains", "facsimile_plate", "facsimile_sinew", "facsimile_tooth",
            "facsimile_eye", "facsimile_membrane", "facsimile_rib"),
            ABYSS = List.of("facsimile_fang", "facsimile_scale", "facsimile_fluke", "facsimile_lure", "facsimile_barbel", "facsimile_fin",
                    "facsimile_gill");

    /**
     * What one draw brings up from {@code place} (item ids, "relicforge:" ones bare): three to five of its common
     * salvage, and maybe its rarer things: a level's Fixtures material ({@code material}), a megalodon jaw from the
     * Abyss, Kernel shards and now and then a Lattice Ingot from the Annex.
     */
    public static List<String> breachDraw(String place, String material, java.util.Random r) {
        List<String> out = new java.util.ArrayList<>();
        int n = 3 + r.nextInt(3);
        if ("plant".equals(place)) {
            for (int i = 0; i < n; i++) out.add("mainsteel_plate");
            if (r.nextDouble() < 0.3) out.add("minecraft:magma_cream");
            if (r.nextDouble() < 0.2) out.add("pressure_core");
            if (r.nextDouble() < 0.1) out.add("minecraft:blaze_rod");
            return out;
        }
        if ("interstice".equals(place)) {
            for (int i = 0; i < n; i++) out.add("strand_fibre");
            if (r.nextDouble() < 0.3) out.add("minecraft:chorus_fruit");
            if (r.nextDouble() < 0.15) out.add("lattice_filings");
            if (r.nextDouble() < 0.05) out.add("minecraft:shulker_shell");
            return out;
        }
        boolean annex = "annex".equals(place), abyss = "abyss".equals(place);
        for (int i = 0; i < n; i++) {
            if (annex) out.add("blight_ichor");
            else out.add((abyss ? ABYSS : BACKROOMS).get(r.nextInt(7)));
        }
        if (annex) {
            if (r.nextDouble() < 0.15) out.add("hegemon_kernel_shard");
            if (r.nextDouble() < 0.03) out.add("lattice_ingot");
        } else {
            if (material != null && r.nextDouble() < 0.25) out.add(material);
            if (abyss && r.nextDouble() < 0.05) out.add("megalodon_jaw");
        }
        return out;
    }

    // --- Reliquary Choir (rf413) -------------------------------------------------------------------------

    /** Its reach: 32 blocks, and 4 more for each stall with a relic in it. */
    public static double choirRadius(int sung) {
        return 32 + 4.0 * Math.max(0, sung);
    }

    /** Mana a second a stalled relic costs, by rarity (Common 0.5 ... Mythic 8). */
    public static double choirUpkeep(int rarity) {
        return COST * 0.5 * (1 << Math.max(0, Math.min(4, rarity)));
    }

    // --- Demesne (rf412) ---------------------------------------------------------------------------------

    /** Mana to regrow an estate's land (as a new kind of land, or afresh). */
    public static final double DEMESNE_REGROW = 20000 * COST;

    /** Mana an estate's {@code k}th chunk costs (its first is its wake): 1,000 x k. */
    public static double demesneChunk(int k) {
        return COST * 1000.0 * k;
    }

    /** An estate's sky: its times of day and weathers ("follow" keeps the world's). */
    public static final List<String> DEMESNE_TIMES = List.of("follow", "dawn", "noon", "dusk", "night"),
            DEMESNE_WEATHERS = List.of("follow", "clear", "rain", "storm");

    /** The day time a fixed time of day shows, or -1 to follow the world's. */
    public static long demesneDayTime(String time) {
        return switch (time == null ? "" : time) {
            case "dawn" -> 0;
            case "noon" -> 6000;
            case "dusk" -> 12500;
            case "night" -> 18000;
            default -> -1;
        };
    }

    /** A time or weather setting, kept to the known ones. */
    public static String demesneSky(String value, List<String> known) {
        return value != null && known.contains(value) ? value : known.get(0);
    }

    // --- Lode Garden (rf410) -----------------------------------------------------------------------------

    /** Ore blocks it grows a second per block of stone inside, fed an earth brew (half that without). */
    public static final double GARDEN_GROWTH = 1 / 2000.0;
    /** Earth brew (mB) each ore grown drinks. */
    public static final int GARDEN_SIP = 50;

    /** Mana an ore block of a kind costs to grow (by its raw item or gem's name); unknown, modded ores {@link #GARDEN_MODDED}. */
    public static double gardenCost(String kind) {
        return switch (kind) {
            case "coal" -> 10 * COST;
            case "iron", "copper", "quartz" -> 30 * COST;
            case "gold", "redstone" -> 60 * COST;
            case "lapis" -> 80 * COST;
            case "diamond", "emerald" -> 600 * COST;
            case "netherite", "debris" -> 2000 * COST;
            default -> GARDEN_MODDED;
        };
    }

    public static final double GARDEN_MODDED = 100 * COST;

    /** Ore blocks a second a Garden with {@code room} stone blocks left inside grows, fed or not. */
    public static double gardenRate(int room, boolean fed) {
        return Math.max(0, room) * GARDEN_GROWTH * (fed ? 1 : 0.5);
    }

    // --- Quickening Engine (rf409) ----------------------------------------------------------------------

    /** Its radius (8 to 24, steps of 4) and rate (x2 to x8). */
    public static final int QUICK_MIN_R = 8, QUICK_MAX_R = 24, QUICK_STEP = 4, QUICK_MIN_RATE = 2, QUICK_MAX_RATE = 8;
    /** Carved conduit faces on its walls (gears) it needs for each x1 of rate. */
    public static final int QUICK_GEARS = 4;
    /** How many extra random ticks it hands out a second, at most. */
    public static final int QUICK_MAX_TICKS = 4096;

    public static int quickRadius(double r) {
        int s = (int) Math.round(r / QUICK_STEP) * QUICK_STEP;
        return Math.max(QUICK_MIN_R, Math.min(QUICK_MAX_R, s));
    }

    public static int quickRate(double r) {
        return Math.max(QUICK_MIN_RATE, Math.min(QUICK_MAX_RATE, (int) Math.round(r)));
    }

    /** The highest rate {@code gears} carved faces carry. */
    public static int quickRateCap(int gears) {
        return gears / QUICK_GEARS;
    }

    /** Its upkeep, Mana a second: rate squared x radius / 8 (x4 at r16 is 32). */
    public static double quickUpkeep(int rate, int r) {
        return COST * rate * rate * r / 8.0;
    }

    /**
     * Extra random ticks a second over a {@code volume}-block area quickened {@code rate} times, at the world's
     * {@code randomTickSpeed}: what (rate - 1) more seconds would have given, capped.
     */
    public static int quickTicks(long volume, int rate, int randomTickSpeed) {
        double each = 20.0 * randomTickSpeed / 4096.0;
        return (int) Math.min(QUICK_MAX_TICKS, Math.round(volume * each * (rate - 1)));
    }

    // --- Aegis Ward (rf408) ------------------------------------------------------------------------------

    /** Its dome's radius: 16 to 64, in steps of 8; a pylon for every 8 of it. */
    public static final int WARD_MIN_R = 16, WARD_MAX_R = 64, WARD_STEP = 8;
    /** How near the dome's radius a pylon must stand, and how far apart pylons must be to count. */
    public static final int WARD_PYLON_SLACK = 2, WARD_PYLON_APART = 8;
    /** Its effects, as bits: Hush, Seal, Bulwark, Unmask, Calm. */
    public static final int HUSH = 1, SEAL = 2, BULWARK = 4, UNMASK = 8, CALM = 16;
    public static final java.util.List<String> WARD_EFFECTS = java.util.List.of("hush", "seal", "bulwark", "unmask", "calm");
    /** Mana a blast it turns costs it, and a Blight it stops; how long it falls when it can't pay (ticks). */
    public static final double WARD_BLAST = 200 * COST, WARD_BLIGHT = 50 * COST;
    public static final int WARD_FALL_TICKS = 1200;

    /** A radius setting made good: 16 to 64, a multiple of 8. */
    public static int wardRadius(double r) {
        int s = (int) Math.round(r / WARD_STEP) * WARD_STEP;
        return Math.max(WARD_MIN_R, Math.min(WARD_MAX_R, s));
    }

    /** Pylons a dome of radius {@code r} needs: one for every 8 blocks. */
    public static int wardPylons(int r) {
        return r / WARD_STEP;
    }

    /** Its upkeep, Mana a second: 1 per effect per 8 blocks of radius. */
    public static double wardUpkeep(int effects, int r) {
        return COST * Integer.bitCount(effects) * (r / (double) WARD_STEP);
    }

    // --- Stormspire (rf407) ------------------------------------------------------------------------------

    /** Mana a caught strike banks; and what calling a storm, clearing the sky and turning the day cost. */
    public static final double SPIRE_STRIKE = 300, SPIRE_STORM = 3000 * COST, SPIRE_CLEAR = 1000 * COST, SPIRE_DAY = 4000 * COST;
    /** A called storm's length, and a cleared sky's (ticks). */
    public static final int SPIRE_STORM_TICKS = 6000, SPIRE_CLEAR_TICKS = 12000;
    /** Ticks between strikes it draws in a thunderstorm: this, plus up to as much again. */
    public static final int SPIRE_STRIKE_GAP = 400;
    /** Ground stakes: its conduits must reach this far out in each of the four quarters round it. */
    public static final int SPIRE_STAKE_OUT = 16, SPIRE_STAKES = 4;
    /** Blocks a strike knocks off the top of an unstaked Spire. */
    public static final int SPIRE_WRECK = 4;

    /** Which quarter round (0,0) the offset (dx, dz) lies in, or -1 when it's nearer than {@link #SPIRE_STAKE_OUT}. */
    public static int stakeQuarter(int dx, int dz) {
        if (dx * dx + dz * dz < SPIRE_STAKE_OUT * SPIRE_STAKE_OUT) return -1;
        return (dx >= 0 ? 1 : 0) + (dz >= 0 ? 2 : 0);
    }

    /** Whether a relic of these elements may be a Stormspire's core: a storm one, lightning or wind. */
    public static boolean stormElement(java.util.List<String> elements) {
        return elements.contains("lightning") || elements.contains("wind");
    }

    // --- Kernel Reactor (rf406) ---------------------------------------------------------------------------

    /** Mana a second it makes, and riding hot (pressure past {@link #REACTOR_ALARM}). */
    public static final double REACTOR = 25, REACTOR_HOT = 40;
    /** Pressure (percent) it gains each second it runs; past this the alarms sound; at 100 it breaches. */
    public static final double REACTOR_RISE = 1, REACTOR_ALARM = 70, REACTOR_BREACH = 100;
    /** It eats ice only while its pressure is at least this. */
    public static final double REACTOR_COOL_FROM = 5;
    /** How far a breach roots the Blight (blocks), and how many shell blocks it cracks out. */
    public static final int REACTOR_BREACH_RADIUS = 32, REACTOR_CRACKS = 4;

    /**
     * P14b (Q28, answer A): seconds of running one Blight Ichor feeds it, whatever burns on its pedestal. Ice holds its
     * pressure; ichor is what it burns, so its Mana costs a share of the Blight's harvest, not just a packed ice.
     */
    public static final int REACTOR_ICHOR_SECONDS = 240;

    /** The pressure a block of ice takes off: plain 5, packed 45, blue 405 (nine of the one before each). */
    public static double reactorCooling(int iceKind) {
        return switch (iceKind) {
            case 0 -> 5;
            case 1 -> 45;
            case 2 -> 405;
            default -> 0;
        };
    }

    /** Mana a second a running Reactor makes at {@code pressure}. */
    public static double reactorOutput(double pressure) {
        return pressure >= REACTOR_ALARM ? REACTOR_HOT : REACTOR;
    }

    /**
     * Which ice it eats when it has {@code have} (counts of plain, packed, blue) at {@code pressure}: the biggest that
     * takes no more off than there is, else the smallest it has; -1 for none (or no need).
     */
    public static int reactorPick(double pressure, int[] have) {
        if (pressure < REACTOR_COOL_FROM) return -1;
        for (int k = 2; k >= 0; k--) if (have[k] > 0 && reactorCooling(k) <= pressure) return k;
        for (int k = 0; k <= 2; k++) if (have[k] > 0) return k;
        return -1;
    }

    // --- Scrying Orrery (rf404) -------------------------------------------------------------------------

    /** Mana a second scrying costs: this, plus one per {@link #SCRY_PER_BLOCKS} blocks out from the seat. */
    public static final double SCRY = 10 * COST, SCRY_PER_BLOCKS = 500 / COST;
    /** Mana to fix a bearing where your sight is, and to sense round it. */
    public static final double SCRY_FIX = 500 * COST, SCRY_SENSE = 50 * COST;
    /** Lens pylons: at least this many lenses framed round its ring; each wears out after this many ticks of scrying. */
    public static final int SCRY_LENSES = 2, SCRY_LENS_TICKS = 12000;
    /** How much of its dome must be glass. */
    public static final double SCRY_DOME = 0.9;
    /** How far round your sight a sensing sweep looks. */
    public static final double SCRY_SENSE_RADIUS = 48;

    /** How far an Orrery's sight reaches from its seat, by its floor ring's radius: 2,000 at 9 across, 5,000 at 15. */
    public static double scryReach(int radius) {
        return 2000 + 1000 * Math.max(0, radius - Shapes.MIN_ORRERY_R);
    }

    /** Mana a second scrying {@code blocks} out from the seat. */
    public static double scryCost(double blocks) {
        return SCRY + Math.max(0, blocks) / SCRY_PER_BLOCKS;
    }

    // --- Lodestar Gate (rf403) ---------------------------------------------------------------------------

    /** Mana a Lodestar Gate spends opening a tear: this, plus one per {@link #LODE_PER_BLOCKS} blocks away, x{@link #LODE_ACROSS_OPEN} across dimensions. */
    public static final double LODE_OPEN = 2000 * COST, LODE_PER_BLOCKS = 8 / COST, LODE_ACROSS_OPEN = 4;
    /** Mana a second a tear costs held open, x{@link #LODE_ACROSS_HOLD} across dimensions. */
    public static final double LODE_HOLD = 20 * COST, LODE_ACROSS_HOLD = 2;
    /** Mana each living thing costs to cross a tear. */
    public static final double LODE_CROSSING = 40 * COST;
    /** Cisterns a Lodestar Gate needs on its conduit network (a deep reserve). */
    public static final int LODE_CISTERNS = 2;
    /**
     * Lattice Ingots framed round its core block (one a side). Under it, the lens: a Hegemon Kernel (rf594: it was a Mythic
     * shard, but shards stop at Rare).
     */
    public static final int LODE_INGOTS = 4;
    /** Its feeds while a tear is open: a block of ice to the rings each minute, and stilled brew to the lens (mB a minute). */
    public static final int LODE_ICE_CYCLES = 60, LODE_LENS_MB = 250;
    /** The lens burns its brew in sips this big (every few cycles), so a minute's comes to {@link #LODE_LENS_MB}. */
    public static final int LODE_SIP = 25;
    /** Bearings a Lodestar Gate keeps. */
    public static final int LODE_BEARINGS = 8;
    /** How big a tear is (its opening, in blocks): one wide and two tall, at the landing spot's back. */
    public static final int TEAR_W = 1, TEAR_H = 2;

    /** Mana a Lodestar Gate spends opening a tear {@code blocks} away (at the overworld's scale), {@code across} dimensions. */
    public static double lodeOpen(double blocks, boolean across) {
        return (LODE_OPEN + Math.max(0, blocks) / LODE_PER_BLOCKS) * (across ? LODE_ACROSS_OPEN : 1);
    }

    /** Mana a second a held tear costs. */
    public static double lodeHold(boolean across) {
        return LODE_HOLD * (across ? LODE_ACROSS_HOLD : 1);
    }

    /** Cycles between the lens's sips of brew. */
    public static int lodeSipCycles() {
        return Math.max(1, Math.round(60f * LODE_SIP / LODE_LENS_MB / (WorksRules.CYCLE_TICKS / 20f)));
    }

    // --- Gatehouse ---------------------------------------------------------------------------------------

    /** Mana a Gatehouse spends opening onto its twin. */
    public static final double GATE_OPEN = 400 * COST;
    /** Mana a second an open Gatehouse costs: this, plus {@link #GATE_PER_THOUSAND} a thousand blocks apart. */
    public static final double GATE_HOLD = 2 * COST, GATE_PER_THOUSAND = COST;
    /** How much more holding a gate costs when its twin is in another dimension. */
    public static final double GATE_ACROSS = 3;
    /** Mana each living thing costs to cross, and each stack of items or bucket of fluid sent through. */
    public static final double GATE_CROSSING = 10 * COST, GATE_PER_STACK = COST, GATE_PER_BUCKET = COST;
    /** Pairings a Gatehouse may keep (switched on its page or by a signal), by tier: Crude, Tempered, Resonant. */
    public static final int[] GATE_LINKS = {1, 1, 3};
    /** Items and fluid (mB) a Gatehouse passes through each cycle, each way. */
    public static final int GATE_ITEMS = 64, GATE_FLUID = 1000;
    /** Ticks a creature that just came out of a gate is let be before another can take it. */
    public static final int GATE_REST_TICKS = 10;

    /**
     * Mana a second a Gatehouse costs held open with its twin {@code blocks} away (counted at the overworld's scale, so
     * the Nether's are worth eight), {@code across} dimensions.
     */
    public static double gateHold(double blocks, boolean across) {
        return (GATE_HOLD + GATE_PER_THOUSAND * Math.max(0, blocks) / 1000.0) * (across ? GATE_ACROSS : 1);
    }

    /**
     * How far apart two points are at the overworld's scale: horizontal distances times each dimension's scale (the
     * Nether's is 8), heights as they are.
     */
    public static double apart(double ax, double ay, double az, double aScale, double bx, double by, double bz, double bScale) {
        double dx = ax * aScale - bx * bScale, dz = az * aScale - bz * bScale, dy = ay - by;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
