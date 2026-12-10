package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.assembly.*;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingShape;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Workmanship;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Assemblies step 1: parts, frames, conduction, strain, compile, reading, and fittings with shapes. */
class AssembliesCoreTest {
    static Part part(PartKind k, String v, Mount m, String... runes) {
        Part p = Part.of(k, v, m, "minecraft:iron_ingot", 0.5, 3);
        for (String r : runes) p = p.cut(new Cut(r, 1));
        return p;
    }

    static Assembly gun(FrameSize size, String lock, String barrel, String feed, String stock, String sight, String muzzle, String under) {
        Mount m = size.mount;
        Assembly a = Assembly.frame(Family.LOCKWORK, size, Rarity.RARE, "minecraft:iron_ingot", 0.5)
                .with("chamber", part(PartKind.CHAMBER, "plain", m))
                .with("lock", part(PartKind.LOCK, lock, m))
                .with("feed", part(PartKind.FEED, feed, m))
                .with("grip", part(PartKind.GRIP, "plain", m))
                .with("barrel", part(PartKind.BARREL, barrel, m));
        if (stock != null) a = a.with("stock", part(PartKind.STOCK, stock, m));
        if (sight != null) a = a.with("sight", part(PartKind.SIGHT, sight, Mount.STANDARD));
        if (muzzle != null) a = a.with("muzzle", part(PartKind.MUZZLE, muzzle, m));
        if (under != null) a = a.with("under", part(PartKind.UNDER, under, m));
        return a;
    }

    /** A plain standard rifle with runes on the chamber, barrel and muzzle. */
    static Profile rifle(String[] chamber, String[] barrel, String[] muzzle) {
        Mount m = Mount.STANDARD;
        Assembly a = gun(FrameSize.STANDARD, "semi", "standard", "box", "full", null, null, null);
        a = a.without("barrel").with("barrel", part(PartKind.BARREL, "standard", m, barrel))
                .with("muzzle", part(PartKind.MUZZLE, "brake", m, muzzle));
        a = a.without("chamber").with("chamber", part(PartKind.CHAMBER, "plain", m, chamber))
                .with("barrel", part(PartKind.BARREL, "standard", m, barrel)).with("muzzle", part(PartKind.MUZZLE, "brake", m, muzzle));
        return AssemblyCompiler.compile(a);
    }

    static String[] r(String... s) {
        return s;
    }

    @Test
    void partsAndAssembliesRoundTrip() {
        Part p = part(PartKind.BARREL, "long", Mount.STANDARD, "extend", "kindle").made("Ash").seated(Seat.FAIR);
        assertEquals(p, Part.decode(p.encode()));
        Assembly a = gun(FrameSize.HEAVY, "rotary", "cluster", "belt", "spade", "irons", null, "bipod");
        Assembly b = Assembly.decode(a.encode());
        assertEquals(a, b);
        assertNull(Part.decode("nonsense"));
        assertNull(Assembly.decode(""));
    }

    @Test
    void grooveCountAndRunesThatTake() {
        assertEquals(1, Runes.grooves(0, false));
        assertEquals(3, Runes.grooves(2, false));
        assertEquals(1, Runes.grooves(2, true), "scavenged parts have one groove");
        Part p = Part.of(PartKind.CHAMBER, "plain", Mount.STANDARD, "", 1, 1).cut(new Cut("kindle", 1)).cut(new Cut("fork", 1));
        assertEquals(1, p.runes().size(), "no free groove, no cut");
        assertFalse(Part.of(PartKind.CHAMBER, "plain", Mount.STANDARD, "", 1, 2).cuttable("anchor"), "array-only runes don't take");
        assertFalse(Part.of(PartKind.LOCK, "semi", Mount.STANDARD, "", 1, 3).cuttable("kindle"), "locks have no grooves");
    }

    @Test
    void fitsByMountFamilyParentAndViseDepth() {
        Assembly a = Assembly.frame(Family.LOCKWORK, FrameSize.COMPACT, Rarity.COMMON, "", 0.5);
        assertEquals(Assembly.Fit.NO_PARENT, a.fits("barrel", part(PartKind.BARREL, "snub", Mount.LIGHT), 4));
        a = a.with("chamber", part(PartKind.CHAMBER, "plain", Mount.LIGHT));
        assertEquals(Assembly.Fit.OK, a.fits("barrel", part(PartKind.BARREL, "snub", Mount.LIGHT), 4));
        assertEquals(Assembly.Fit.WRONG_MOUNT, a.fits("barrel", part(PartKind.BARREL, "snub", Mount.STANDARD), 4));
        assertEquals(Assembly.Fit.WRONG_MOUNT, a.fits("barrel", part(PartKind.BARREL, "long", Mount.LIGHT), 4), "long barrels aren't made light");
        assertEquals(Assembly.Fit.TOO_DEEP, a.fits("barrel", part(PartKind.BARREL, "snub", Mount.LIGHT), 1));
        assertEquals(Assembly.Fit.OK, a.fits("sight", part(PartKind.SIGHT, "reflex", Mount.HEAVY), 2), "every frame has the same rail");
        assertEquals(Assembly.Fit.WRONG_KIND, a.fits("lock", part(PartKind.BARREL, "snub", Mount.LIGHT), 4));
        assertEquals(Assembly.Fit.WRONG_FAMILY, a.fits("lock", part(PartKind.LOCK, "valve", Mount.LIGHT), 4));
        Assembly h = Assembly.frame(Family.LOCKWORK, FrameSize.HEAVY, Rarity.COMMON, "", 0.5);
        assertEquals(Assembly.Fit.OK, h.fits("lock", part(PartKind.LOCK, "rotary", Mount.HEAVY), 4));
        assertEquals(Assembly.Fit.WRONG_MOUNT, a.fits("lock", part(PartKind.LOCK, "rotary", Mount.LIGHT), 4));
        Assembly b = gun(FrameSize.STANDARD, "semi", "long", "box", null, null, "brake", null);
        assertFalse(b.without("barrel").has("muzzle"), "a barrel takes its muzzle with it");
        assertEquals(Assembly.Fit.TAKEN, b.fits("lock", part(PartKind.LOCK, "auto", Mount.STANDARD), 4));
    }

    @Test
    void conductionOrderMatters() {
        Profile plain = rifle(r(), r(), r());
        Profile forkThenExtend = rifle(r("fork"), r(), r("extend"));
        Profile extendThenFork = rifle(r("extend"), r(), r("fork"));
        assertEquals(2, forkThenExtend.getInt("shots"));
        assertEquals(2, extendThenFork.getInt("shots"));
        assertTrue(forkThenExtend.get("range") > plain.get("range"), "fork in the chamber, extend at the muzzle: two long shots");
        assertTrue(extendThenFork.get("range") < plain.get("range"), "extend then fork at the muzzle: two short ones");
    }

    @Test
    void everyRuneRowCompiles() {
        Profile k = rifle(r("kindle"), r("kindle"), r("kindle"));
        assertEquals(List.of("fire"), k.elements);
        assertEquals("fire", k.trail);
        assertTrue(k.onHit.contains("ignite"));
        Profile c = rifle(r("chill"), r("chill"), r("chill"));
        assertEquals(List.of("ice"), c.elements);
        assertTrue(c.onHit.contains("frost"));
        assertTrue(c.get("speed") < rifle(r(), r(), r()).get("speed"), "chill in the barrel slows the shot");
        Profile s = rifle(r("surge"), r("surge"), r("surge"));
        assertEquals(List.of("lightning"), s.elements);
        assertEquals(2, s.getInt("chain"));
        assertTrue(s.onHit.contains("arc"));
        Profile b = rifle(r("bolt"), r("bolt"), r("bolt"));
        assertTrue(b.is("flat"));
        assertEquals(1, b.getInt("pierce"));
        assertEquals("railshot", b.delivery);
        assertEquals("cluster_shot", rifle(r("widen"), r(), r()).delivery);
        assertTrue(rifle(r(), r(), r("widen")).get("spread") > rifle(r(), r(), r()).get("spread"));
        assertEquals(3, rifle(r("repeat"), r(), r()).getInt("burst"));
        Profile beam = rifle(r("sustain"), r(), r());
        assertEquals(FireMode.HELD, beam.mode);
        assertEquals("beam", beam.delivery);
        assertTrue(rifle(r("delay"), r(), r()).is("fuse"));
        assertTrue(rifle(r("latch"), r(), r()).is("latch"));
        assertTrue(rifle(r(), r(), r("latch")).is("hook"));
        assertTrue(rifle(r("pull"), r(), r()).get("push") < 0);
        assertTrue(rifle(r("push"), r(), r()).get("push") > 0);
        assertTrue(rifle(r(), r("nearest"), r()).is("homing"));
        assertTrue(rifle(r(), r(), r("muffle")).is("muffle"));
        assertTrue(rifle(r(), r(), r("sight")).is("mark"));
        assertTrue(rifle(r("mend"), r(), r()).get("mend") > 0);
        assertEquals(List.of("undead"), List.copyOf(rifle(r("undead"), r(), r()).targets));
        Profile tool = tool("minecraft:efficiency@5", "widen", "widen", "bolt");
        assertEquals(2, tool.getInt("area"), "two Widens: 5x5");
        assertEquals(1, tool.getInt("level_bonus"));
        assertEquals(5, tool.getInt("cap"));
        Profile tool2 = tool("minecraft:fortune@3", "sift", "pull", "sight");
        assertEquals(1, tool2.getInt("fortune"));
        assertTrue(tool2.is("magnet") && tool2.is("ore_sense"));
        assertTrue(tool("minecraft:efficiency@1", "kindle", "chill", "repeat").is("autosmelt"));
        assertTrue(tool("minecraft:efficiency@1", "surge", "mend", "extend").is("redstone"));
        assertEquals(1, tool("minecraft:efficiency@1", "surge", "mend", "extend").getInt("reach"));
    }

    static Profile tool(String enchant, String... runes) {
        Part seat = Part.of(PartKind.SEAT, "enchant", Mount.STANDARD, enchant, 0.5, 3);
        for (String r : runes) seat = seat.cut(new Cut(r, 1));
        Assembly a = Assembly.frame(Family.TOOL, null, Rarity.MYTHIC, "", 0.5)
                .with("head", Part.of(PartKind.HEAD, "forged", Mount.STANDARD, "pickaxe", 1, 0)).with("seat", seat);
        return AssemblyCompiler.compile(a);
    }

    @Test
    void strainBudgetMisfiresAndCracks() {
        assertEquals(6, Strain.budget(Rarity.RARE, FrameSize.STANDARD));
        assertEquals(12, Strain.budget(Rarity.MYTHIC, FrameSize.HEAVY));
        Profile easy = rifle(r("kindle"), r(), r());
        assertEquals(0, easy.get("misfire"));
        Profile opposed = rifle(r("kindle", "chill"), r(), r());
        assertTrue(opposed.get("strain") >= 2 + Strain.OPPOSED, "opposed runes on one part strain more");
        Profile touching = rifle(r("kindle"), r("chill"), r());
        assertTrue(touching.get("strain") >= 2 + Strain.OPPOSED, "and on touching parts");
        Profile far = rifle(r("kindle", "chill", "fork"), r("chill", "kindle", "extend"), r("push", "pull", "fork"));
        assertTrue(far.get("misfire") > 0);
        assertTrue(far.get("crack") > 0);
        Strain st = Strain.of(Assembly.frame(Family.TOOL, null, Rarity.MYTHIC, "", 1)
                .with("head", Part.of(PartKind.HEAD, "forged", Mount.STANDARD, "pickaxe", 1, 0))
                .with("seat", Part.of(PartKind.SEAT, "enchant", Mount.STANDARD, "minecraft:silk_touch@1", 1, 3).cut(new Cut("kindle", 1))));
        assertTrue(st.over(), "Kindle on Silk Touch maxes the gauge");
    }

    @Test
    void oneFrameManyGuns() {
        Map<String, Assembly> builds = Map.of(
                "pistol", gun(FrameSize.COMPACT, "semi", "snub", "grip", null, "irons", null, null),
                "submachine_gun", gun(FrameSize.COMPACT, "auto", "short", "stick", "folding", "reflex", null, "foregrip"),
                "assault_rifle", gun(FrameSize.STANDARD, "auto", "standard", "box", "full", "reflex", "brake", "foregrip"),
                "marksman_rifle", gun(FrameSize.STANDARD, "semi", "long", "box", "full", "scope4", "hush", "bipod"),
                "bolt_rifle", gun(FrameSize.STANDARD, "bolt", "bull", "clip", "full", "scope8", null, "handguard"),
                "shotgun", gun(FrameSize.STANDARD, "pump", "wide", "tube", "full", "bead", null, null),
                "chaingun", gun(FrameSize.HEAVY, "rotary", "cluster", "belt", "spade", "irons", null, "bipod"),
                "rifle", gun(FrameSize.STANDARD, "semi", "standard", "coil", "brace", "reflex", null, "handguard"));
        for (Map.Entry<String, Assembly> e : builds.entrySet()) {
            Profile p = AssemblyCompiler.compile(e.getValue());
            assertTrue(p.ready(), e.getKey());
            assertEquals(e.getKey(), p.reads, e.getKey());
        }
        Profile pistol = AssemblyCompiler.compile(builds.get("pistol"));
        assertEquals(Hands.ONE, pistol.hands, "no stock, nothing under the barrel: one hand");
        assertEquals(Hands.TWO, AssemblyCompiler.compile(builds.get("submachine_gun")).hands);
        Profile cg = AssemblyCompiler.compile(builds.get("chaingun"));
        assertEquals(Hands.HIP, cg.hands);
        assertEquals(FireMode.ROTARY, cg.mode);
        assertTrue(cg.is("no_sprint") && cg.get("slow") > 0 && cg.is("kick") && cg.is("braced"));
        assertTrue(cg.getInt("spin") > 0);
        Profile shot = AssemblyCompiler.compile(builds.get("shotgun"));
        assertEquals("scattershot", shot.delivery);
        assertEquals(6, shot.getInt("pellets"));
        assertTrue(AssemblyCompiler.compile(builds.get("rifle")).is("coil"), "a coil feed fires Mana shots");
        Profile bolt = AssemblyCompiler.compile(builds.get("bolt_rifle"));
        Profile auto = AssemblyCompiler.compile(builds.get("assault_rifle"));
        assertTrue(bolt.get("damage") > auto.get("damage"), "rate costs damage per hit");
        assertTrue(bolt.get("range") > pistol.get("range"));
        assertTrue(AssemblyCompiler.compile(gun(FrameSize.COMPACT, "semi", "short", "box", null, null, null, null).without("feed")).missing.contains("feed"));
        // odd mixes are allowed and read plainly
        Profile odd = AssemblyCompiler.compile(gun(FrameSize.HEAVY, "semi", "standard", "box", "spade", null, null, null));
        assertTrue(odd.ready());
        assertEquals("lockwork", odd.reads);
    }

    @Test
    void sprayersDrivesRead() {
        Mount m = Mount.STANDARD;
        Assembly s = Assembly.frame(Family.BELLOWS, null, Rarity.RARE, "", 0.5)
                .with("tank", part(PartKind.TANK, "standard", m, "kindle", "sustain"))
                .with("pump", part(PartKind.PUMP, "bellows", m)).with("nozzle", part(PartKind.NOZZLE, "jet", m, "extend"));
        Profile p = AssemblyCompiler.compile(s);
        assertTrue(p.ready());
        assertEquals("beam", p.delivery);
        assertEquals("jet_lance", p.reads);
        assertEquals(FireMode.HELD, p.mode);
        assertTrue(p.get("aim_cone") < p.get("cone"), "aiming narrows the spray");
        Assembly d = Assembly.frame(Family.DRIVE, null, Rarity.FABLED, "", 0.5)
                .with("drive", part(PartKind.DRIVE, "flywheel", m, "surge"))
                .with("head", Part.of(PartKind.HEAD, "forged", m, "greatsword", 1, 0));
        Profile dp = AssemblyCompiler.compile(d);
        assertEquals("flywheel_weapon", dp.reads);
        assertEquals(4, dp.getInt("combo"));
        assertEquals(List.of("lightning"), dp.elements);
    }

    @Test
    void profileRoundTrips() {
        Profile p = rifle(r("kindle", "fork"), r("nearest"), r("bolt"));
        Profile q = Profile.decode(p.encode());
        assertEquals(p.encode(), q.encode());
    }

    @Test
    void fittingsKeepShapeAndMakerAndOldOnesReadAsBefore() {
        Fitting old = Fitting.decode("guard|minecraft:iron_ingot||0.8");
        assertNotNull(old);
        assertEquals("guard|minecraft:iron_ingot||0.8", old.encode(), "old fittings keep their old form");
        assertEquals("cross", old.look(), "an old fitting shows the slot's default shape");
        Fitting shaped = old.shaped("swept").made("Ash");
        assertEquals(shaped, Fitting.decode(shaped.encode()));
        assertEquals(0.72, shaped.worn().quality(), 1e-9);
        assertEquals("swept", FittingShape.next(FittingSlot.GUARD, "cross"));
        Workmanship w = new Workmanship(0.5, 0.5, null, 0, List.of(old));
        Workmanship ws = new Workmanship(0.5, 0.5, null, 0, List.of(shaped));
        Map<String, Double> nums = Map.of("damage", 10.0, "durability", 500.0);
        double before = w.apply(ArtifactKind.BLADE, nums, Map.of()).stats().getOrDefault("reactive_recovery", 0.0);
        double after = ws.apply(ArtifactKind.BLADE, nums, Map.of()).stats().getOrDefault("reactive_recovery", 0.0);
        assertEquals(0, before);
        assertTrue(after > 0, "a swept guard leans parries a little");
        // Q21 A: empty slots cost a little, only once the piece has been on the bench (Q20 A: old pieces unchanged)
        double plain = w.apply(ArtifactKind.BLADE, nums, Map.of()).numbers().get("damage");
        Workmanship bench = w.refitted(List.of(old));
        assertTrue(bench.assembled());
        assertEquals(bench, Workmanship.decode(bench.encode()));
        double benched = bench.apply(ArtifactKind.BLADE, nums, Map.of()).numbers().get("damage");
        assertTrue(benched < plain, "a bare tang costs a little");
    }

    @Test
    void makesRoundTripAndEveryMadePartHasAModel() {
        for (String st : List.of("lathe", "stitching_frame", "wire_bench", "jewellers_bench")) {
            for (com.jams.relicforge.core.assembly.Makes m : com.jams.relicforge.core.assembly.Makes.all(st, List.of(FittingSlot.GRIP))) {
                assertEquals(m, com.jams.relicforge.core.assembly.Makes.decode(m.encode()), m.encode());
                assertTrue(m.madeAt(st, List.of(FittingSlot.GRIP)), m.encode() + " at " + st);
                if (!m.isPart()) continue;
                String model = m.what() + "_" + m.shape() + "_" + m.mount().id();
                assertTrue(com.jams.relicforge.core.assembly.LayoutData.MODELS.contains(model), "no model for " + model);
            }
        }
        // old clients send a bare slot id
        assertEquals(FittingSlot.HAFT, com.jams.relicforge.core.assembly.Makes.decode("haft").slot());
        // a mount a variant doesn't come in is refused
        assertNull(com.jams.relicforge.core.assembly.Makes.decode("part:barrel:long:light"));
        assertNull(com.jams.relicforge.core.assembly.Makes.decode("part:pump:hand:heavy"));
        // every variant of every part kind but the frame's own has a model in each mount it is made in
        for (PartKind k : PartKind.values()) {
            if (k == PartKind.HEAD) continue;
            for (PartKind.Variant v : k.variants())
                for (Mount mt : com.jams.relicforge.core.assembly.Makes.mounts(k, v.id()))
                    assertTrue(com.jams.relicforge.core.assembly.LayoutData.MODELS.contains(k.id() + "_" + v.id() + "_" + mt.id()),
                            "no model for " + k.id() + " " + v.id() + " " + mt.id());
        }
    }

    @Test
    void seatingGesturesReplayAndAPerfectHandSeatsSnug() {
        for (Gesture g : Gesture.values()) {
            for (long seed = 1; seed < 20; seed++) {
                SeatGame.Result r = SeatGame.replay(g, seed, 1.0, SeatGame.ideal(g, seed));
                assertEquals(Seat.SNUG, r.seat(), g + " seed " + seed + " scored " + r.score());
                // the same log always gives the same score
                assertEquals(r.score(), SeatGame.replay(g, seed, 1.0, SeatGame.ideal(g, seed)).score(), 1e-12);
            }
        }
        // a thread spun too fast cross-threads
        List<SeatGame.Sample> fast = new java.util.ArrayList<>();
        for (int t = 0; t < 6; t++) fast.add(new SeatGame.Sample(160, true));
        fast.add(new SeatGame.Sample(0, false));
        SeatGame.Result r = SeatGame.replay(Gesture.THREAD, 3, 1.0, fast);
        assertTrue(r.crossed());
        assertNotEquals(Seat.SNUG, r.seat());
        // a press let go early is loose; held long past the stop it binds
        SeatGame.Setup set = SeatGame.Setup.of(5);
        List<SeatGame.Sample> early = new java.util.ArrayList<>();
        for (int t = 0; t < set.bottom() / 3; t++) early.add(new SeatGame.Sample(0, true));
        early.add(new SeatGame.Sample(0, false));
        assertEquals(Seat.LOOSE, SeatGame.replay(Gesture.PRESS, 5, 1.0, early).seat());
        // nothing done is nothing seated well
        assertEquals(0, SeatGame.replay(Gesture.PIN, 5, 1.0, List.of()).score());
        // samples round-trip through the packet's ints
        for (int turn : new int[]{-300, -1, 0, 1, 250})
            for (boolean d : new boolean[]{false, true})
                assertEquals(new SeatGame.Sample(turn, d), SeatGame.Sample.decode(new SeatGame.Sample(turn, d).encode()));
    }

    @Test
    void aSeatLeansAFittingAndKeepsThroughItsForm() {
        Fitting f = new Fitting(FittingSlot.GUARD, "minecraft:iron_ingot", "", 0.8, "swept", "Ash");
        assertEquals(0.8, f.seated(), 1e-9, "never benched: all of it");
        Fitting loose = f.seatedAs(Seat.LOOSE);
        assertTrue(loose.seated() < f.seated());
        assertEquals(loose, Fitting.decode(loose.encode()));
        assertNull(loose.worn().seat(), "a fitting taken off has no seat until seated again");
        assertEquals(Gesture.PEEN, SeatGame.of(FittingSlot.POMMEL));
        assertEquals(Gesture.SET, SeatGame.of(FittingSlot.GEM));
    }

    /** Step 3b: every kind drawn from its fittings has a core, every shape of every slot, an anchor per slot and bounds. */
    @Test
    void everyFittedKindHasItsCoreItsShapesAndItsAnchors() {
        java.nio.file.Path models = java.nio.file.Path.of("src/main/resources/assets/relicforge/models/item");
        for (ArtifactKind k : ArtifactKind.values()) {
            if (FittingSlot.of(k).isEmpty() || k.armor()) continue;
            assertTrue(FitAnchors.KINDS.contains(k.id()), k.id() + " is drawn from its fittings");
        }
        for (String kind : FitAnchors.KINDS) {
            ArtifactKind k = ArtifactKind.byId(kind);
            assertNotNull(k, kind);
            assertNotNull(FitAnchors.bounds(kind), kind + " bounds");
            assertTrue(java.nio.file.Files.exists(models.resolve("artifact_core/" + kind + ".json")), kind + " core");
            for (FittingSlot slot : FittingSlot.of(k)) {
                assertNotNull(FitAnchors.of(kind, slot.id()), kind + " " + slot.id() + " anchor");
                for (FittingShape.Shape sh : FittingShape.of(slot)) {
                    assertTrue(java.nio.file.Files.exists(models.resolve("artifact_fit/" + kind + "/" + slot.id() + "_" + sh.id() + ".json")),
                            kind + " " + slot.id() + " " + sh.id());
                }
            }
        }
    }

    /**
     * Step 3c: every armour fitting's shapes are painted for every slot, at 64 and 128, and the worn styles whose slot
     * texture is 128 x 128 are exactly the ones client.armor.FittingArmorLayer.big names (every chest but leather's).
     */
    @Test
    void wornFittingsArePaintedForEverySlotAndSize() throws java.io.IOException {
        java.nio.file.Path dir = java.nio.file.Path.of("src/main/resources/assets/relicforge/textures/models/armor/fitting");
        for (String part : List.of("head", "chest", "legs", "feet")) {
            for (FittingSlot slot : List.of(FittingSlot.PADDING, FittingSlot.STRAPS, FittingSlot.GEM, FittingSlot.INLAY)) {
                for (FittingShape.Shape sh : FittingShape.of(slot)) {
                    String n = part + "_" + slot.id() + "_" + sh.id();
                    assertTrue(java.nio.file.Files.exists(dir.resolve(n + ".png")), n);
                    assertTrue(java.nio.file.Files.exists(dir.resolve(n + "_128.png")), n + "_128");
                }
            }
        }
        String mesh = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/jams/relicforge/client/armor/ArtifactArmorMesh.java"));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("private static LayerDefinition (\\w+?)(Head|Chest|Legs|Feet)\\(\\)[\\s\\S]*?LayerDefinition\\.create\\(mesh, (\\d+)").matcher(mesh);
        int seen = 0;
        while (m.find()) {
            seen++;
            boolean big = m.group(2).equals("Chest") && !m.group(1).equals("leather");
            assertEquals(big ? "128" : "64", m.group(3), m.group(1) + m.group(2));
        }
        assertEquals(24, seen, "six styles of four slots");
    }

    @Test
    void everyBuildTheBenchCanReadHasAName() throws java.io.IOException {
        // Q23 A: the bench names a build (a Lockwork frame takes the name); every label Reading gives needs one.
        String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/jams/relicforge/core/assembly/Reading.java"));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:->|=|\\?|:)\\s*\"([a-z_]+)\"").matcher(src);
        int n = 0;
        while (m.find()) {
            assertTrue(TestLang.has("assembly.relicforge.reads." + m.group(1)), m.group(1) + " has no name");
            n++;
        }
        assertTrue(n >= 20, "read " + n + " labels");
    }

    @Test
    void aLockworkFrameIsForgedOfMetalInThreeSizes() {
        var pool = com.jams.relicforge.core.artifact.DefaultArtifactPool.create();
        for (FrameSize size : FrameSize.values())
            assertEquals(ArtifactKind.LOCKWORK, pool.base("lockwork_" + size.id()).orElseThrow().kind(), size.id());
        for (String m : com.jams.relicforge.core.artifact.DefaultArtifactPool.FRAME_MATERIALS)
            assertTrue(pool.material(m).orElseThrow().fits(ArtifactKind.LOCKWORK), m);
        assertFalse(pool.material("facsimile_gill").orElseThrow().fits(ArtifactKind.LOCKWORK));
        // a frame rolls no affixes: its character is its parts
        var gen = new com.jams.relicforge.core.artifact.ArtifactGenerator(pool);
        for (Rarity r : Rarity.values()) {
            var g = gen.generate(7L + r.ordinal(), com.jams.relicforge.core.artifact.ArtifactGenerator.Request.of(r,
                    com.jams.relicforge.core.artifact.ArtifactGenerator.Source.FORGE).kind(ArtifactKind.LOCKWORK));
            if (g.isEmpty()) continue;
            assertTrue(g.get().affixes().isEmpty(), r + " frame rolled " + g.get().affixes());
        }
    }
}
