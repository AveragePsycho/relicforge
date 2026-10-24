package com.jams.relicforge;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import net.minecraft.server.MinecraftServer;

/**
 * The live content the game uses. Starts as the built-in default pool; data.AxisDataLoader
 * installs the datapack pool (the mod's shipped JSON plus any packs) on every (re)load, and the
 * client installs the same pool from the server's files.
 */
public final class RelicContent {
    private RelicContent() {}

    private static volatile AxisPool pool = DefaultAxisPool.create();
    private static volatile SynergyTable synergies = DefaultAxisPool.synergies();
    private static volatile RelicGenerator generator = new RelicGenerator(pool);
    private static volatile Fusion fusion = new Fusion(pool);
    private static volatile ForgeEvaluator evaluator = new ForgeEvaluator(synergies);

    /** Swaps in a new pool (after a datapack load or a sync from the server). */
    public static synchronized void install(AxisPool newPool, SynergyTable newSynergies) {
        pool = newPool;
        synergies = newSynergies;
        com.jams.relicforge.core.element.ElementBook.install(newPool, newSynergies); // datapack elements (rf206)
        com.jams.relicforge.core.role.Boons.install(newPool); // data boons (rf213)
        generator = new RelicGenerator(newPool);
        fusion = new Fusion(newPool);
        evaluator = new ForgeEvaluator(newSynergies);
    }

    /** The Facsimile's parts (empty until the datapack loads: there are no built-in defaults). */
    private static volatile com.jams.relicforge.core.facsimile.BodyPool bodies = new com.jams.relicforge.core.facsimile.BodyPool();

    public static void installBodies(com.jams.relicforge.core.facsimile.BodyPool newBodies) {
        bodies = newBodies;
    }

    public static com.jams.relicforge.core.facsimile.BodyPool bodies() { return bodies; }

    /** Every rune that can be carved (rf85; Runic Awling), from relicforge/rune/*.json. */
    private static volatile com.jams.relicforge.core.rune.RuneBook runes = new com.jams.relicforge.core.rune.RuneBook();

    public static void installRunes(com.jams.relicforge.core.rune.RuneBook newRunes) {
        runes = newRunes;
    }

    public static com.jams.relicforge.core.rune.RuneBook runes() { return runes; }

    private static volatile com.jams.relicforge.core.rune.works.ProcessBook processes = com.jams.relicforge.core.rune.works.ProcessBook.EMPTY;

    /** What Runeworks modules do to items (relicforge/process, byproduct, burn). */
    public static void installProcesses(com.jams.relicforge.core.rune.works.ProcessBook book) { processes = book; }

    public static com.jams.relicforge.core.rune.works.ProcessBook processes() { return processes; }

    /** Runeworks step 3: how each element's focus bends each module (relicforge/works_focus). */
    private static volatile com.jams.relicforge.core.rune.works.FocusTable focusTable = com.jams.relicforge.core.rune.works.FocusTable.EMPTY;
    public static void installFocusTable(com.jams.relicforge.core.rune.works.FocusTable t) { focusTable = t; }
    public static com.jams.relicforge.core.rune.works.FocusTable focusTable() { return focusTable; }

    private static volatile com.jams.relicforge.core.rune.works.WritBook writs = com.jams.relicforge.core.rune.works.WritBook.EMPTY;
    static {
        com.jams.relicforge.core.guide.visual.WritDemo.source(RelicContent::runes, RelicContent::writs);
    }
    public static void installWrits(com.jams.relicforge.core.rune.works.WritBook b) { writs = b; }
    public static com.jams.relicforge.core.rune.works.WritBook writs() { return writs; }

    /** Emblems: the purposes an emblem's relics share (relicforge/purpose). */
    private static volatile com.jams.relicforge.core.emblem.PurposeTable purposes = com.jams.relicforge.core.emblem.PurposeTable.EMPTY;
    public static void installPurposes(com.jams.relicforge.core.emblem.PurposeTable t) { purposes = t; }
    public static com.jams.relicforge.core.emblem.PurposeTable purposes() { return purposes; }

    /** The traps the world carves for itself, and where (rf148), from relicforge/rune_trap and rune_trap_site. */
    private static volatile com.jams.relicforge.core.rune.TrapData traps = com.jams.relicforge.core.rune.TrapData.EMPTY;

    public static void installTraps(com.jams.relicforge.core.rune.TrapData newTraps) {
        traps = newTraps;
    }

    public static com.jams.relicforge.core.rune.TrapData traps() { return traps; }

    /** Alchemy's reagents (rf106), from relicforge/reagent/*.json. */
    private static volatile com.jams.relicforge.core.alchemy.ReagentBook reagents = new com.jams.relicforge.core.alchemy.ReagentBook();

    public static void installReagents(com.jams.relicforge.core.alchemy.ReagentBook newReagents) {
        reagents = newReagents;
    }

    public static com.jams.relicforge.core.alchemy.ReagentBook reagents() { return reagents; }

    /** Title themes for Research (rf398): relicforge/title/*.json, on both sides (the client works out worn titles' effects). */
    private static volatile java.util.Map<String, com.jams.relicforge.core.research.TitleTheme> titles = java.util.Map.of();

    public static void installTitles(java.util.Map<String, com.jams.relicforge.core.research.TitleTheme> newTitles) {
        titles = java.util.Map.copyOf(newTitles);
    }

    public static java.util.Map<String, com.jams.relicforge.core.research.TitleTheme> titles() { return titles; }

    /** rf402: advancements the Ledger takes note of, by advancement id. */
    private static volatile java.util.Map<String, com.jams.relicforge.core.research.DeedRule> deeds = java.util.Map.of();

    public static void installDeeds(java.util.Map<String, com.jams.relicforge.core.research.DeedRule> newDeeds) {
        deeds = java.util.Map.copyOf(newDeeds);
    }

    public static java.util.Map<String, com.jams.relicforge.core.research.DeedRule> deeds() { return deeds; }

    /** Artifact bases, materials, affixes and sets (depth pass, step 3); the datapack's replace these on load. */
    private static volatile com.jams.relicforge.core.artifact.ArtifactPool artifacts = com.jams.relicforge.core.artifact.DefaultArtifactPool.create();
    private static volatile com.jams.relicforge.core.artifact.ArtifactGenerator artifactGenerator =
            new com.jams.relicforge.core.artifact.ArtifactGenerator(artifacts);
    /** Bumped on every artifact install, so cached profiles are worked out again. */
    private static volatile int artifactVersion;

    public static synchronized void installArtifacts(com.jams.relicforge.core.artifact.ArtifactPool newPool) {
        artifacts = newPool;
        artifactGenerator = new com.jams.relicforge.core.artifact.ArtifactGenerator(newPool);
        artifactVersion++;
    }

    public static com.jams.relicforge.core.artifact.ArtifactPool artifacts() { return artifacts; }
    public static com.jams.relicforge.core.artifact.ArtifactGenerator artifactGenerator() { return artifactGenerator; }
    public static int artifactVersion() { return artifactVersion; }

    public static AxisPool pool() { return pool; }
    public static SynergyTable synergies() { return synergies; }
    public static RelicGenerator generator() { return generator; }
    public static Fusion fusion() { return fusion; }
    public static ForgeEvaluator evaluator() { return evaluator; }

    /**
     * Per-world salt for forging, so the same inputs give the same result within a world but
     * recipes can't be looked up online and reused in every world.
     */
    public static long worldSalt(MinecraftServer server) {
        return Seeds.combine(server.overworld().getSeed(), Seeds.ofString("relicforge:forging"));
    }
}
