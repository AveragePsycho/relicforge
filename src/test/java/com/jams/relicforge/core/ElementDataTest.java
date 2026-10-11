package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.element.ElementSpec;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.flight.FlightStyle;
import com.jams.relicforge.core.form.VeilForm;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.stats.StatBook;
import com.jams.relicforge.core.visual.VisualProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf206: elements as data. A datapack element borrows behaviour from a built-in one and shows as itself. */
class ElementDataTest {

    @AfterEach
    void back() {
        ElementBook.reset();
    }

    private static final String LIGHT = """
            {"weight": 10, "provides": ["element:mypack:light"], "element": {
              "like": "psychic", "name": "Light", "color": "#FFF6C8", "damage_type": "scalding",
              "particle": "minecraft:end_rod", "look": {"body": "twinkle", "decal": "ripple"},
              "cast_sound": "minecraft:block.beacon.activate", "stack_prefix": "Blinding", "stack_noun": "Glare"}}""";

    /** The mod's pool plus a pack's light element (no words of its own, so it's named by its name). */
    private static AxisPool withLight() {
        List<PoolLoader.RawFile> files = new ArrayList<>(raw(PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies())));
        files.add(new PoolLoader.RawFile("mypack", "element/light.json", LIGHT));
        PoolLoader.Result r = PoolLoader.load(files);
        assertEquals(List.of(), r.errors());
        ElementBook.install(r.pool());
        return r.pool();
    }

    @Test
    void packElementsRollOnArtifactsWithTheirLikesStats() {
        withLight();
        List<String> all = ElementBook.all();
        assertEquals(ElementBook.BUILT_IN, all.subList(0, ElementBook.BUILT_IN.size()));
        assertTrue(all.contains("mypack:light"));
        // No attribute of its own: its stat lines are its like's, which feed it as kin.
        assertEquals("psychic_power", com.jams.relicforge.core.artifact.StatLine.of("{element}_power", 0.1, 0.2).resolve("mypack:light"));
        assertEquals("fire_resistance", com.jams.relicforge.core.artifact.StatLine.of("{element}_resistance", 0.1, 0.2).resolve("fire"));
    }

    private static List<PoolLoader.RawFile> raw(Map<String, String> files) {
        List<PoolLoader.RawFile> out = new ArrayList<>();
        files.forEach((path, text) -> out.add(new PoolLoader.RawFile("relicforge", path, text)));
        return out;
    }

    @Test
    void aPackElementShowsAsItself() {
        withLight();
        String light = "mypack:light";
        assertTrue(ElementBook.known(light));
        assertEquals("psychic", ElementBook.base(light));
        assertEquals(0xFFF6C8, VisualProfile.elementColor(light));
        assertEquals("scalding", PowerExplainer.damageType(light));
        assertEquals("Light", ElementBook.name(light));
        assertEquals("Blinding", ElementBook.stackPrefix(light));
        assertEquals("Glare", ElementBook.stackNoun(light));
        assertEquals("twinkle", ElementBook.spec(light).look("body"));
        assertEquals("", ElementBook.spec(light).look("debris"), "roles it leaves out are its like's");
    }

    @Test
    void andLeansLikeItsLike() {
        withLight();
        String light = "mypack:light";
        assertEquals(FlightStyle.of("psychic"), FlightStyle.of(light));
        assertEquals(VeilForm.of(List.of("psychic")), VeilForm.of(List.of(light)));
        RiteContext ctx = new RiteContext(1, Rarity.RARE, List.of(), List.of(light), Signature.Side.AFFLICTION, "bolt",
                Set.of(), Set.of(), Set.of());
        assertTrue(ctx.hasElement("psychic"));
        assertEquals("psychic", ctx.leadElement());
        // Its like's stats feed it: psychic power strengthens light relics too.
        List<ProfileModifier> mods = StatBook.of(Map.of("psychic_power", 0.5)).modifiers();
        assertTrue(mods.stream().anyMatch(m -> m.scope().matches(Set.of("element:" + light))));
    }

    @Test
    void packElementRelicsRollAndAreNamed() {
        AxisPool pool = withLight();
        RelicGenerator gen = new RelicGenerator(pool);
        RelicGenome found = null;
        for (long seed = 0; seed < 4000 && found == null; seed++) {
            RelicGenome g = gen.generate(Rarity.UNCOMMON, seed, Set.of("mypack:light"));
            if (!g.elements().isEmpty() && g.elements().get(0).equals("mypack:light")) found = g;
        }
        assertNotNull(found, "a light relic rolls");
        assertFalse(found.name().contains("Strange"), found.name());
        assertTrue(found.name().contains("Light"), found.name());
        assertFalse(PowerExplainer.explain(found, pool).isEmpty());
    }

    @Test
    void windShipsAsData() {
        AxisEntry wind = DefaultAxisPool.create().require(AxisType.ELEMENT, "wind");
        assertNull(AxisJson.problem(wind));
        assertEquals(0, wind.weight(), "off by default: a pack turns it on with a weight");
        RelicGenerator gen = new RelicGenerator(DefaultAxisPool.create());
        for (long seed = 0; seed < 2000; seed++) {
            assertFalse(gen.generate(Rarity.RARE, seed, Set.of("wind")).elements().contains("wind"));
        }
        assertFalse(ElementBook.builtIn("wind"), "wind is data: nothing in the code knows it by name");
        assertEquals("force", ElementBook.base("wind"));
        assertEquals("kinetic", ElementBook.damageType("wind"));
        assertEquals(0xCFEFE6, ElementBook.color("wind"));
        assertEquals("Gusting", ElementBook.stackPrefix("wind"));
        AxisEntry back = AxisJson.read(AxisType.ELEMENT, "wind", Json.parseObject(Json.write(AxisJson.write(wind, 0))));
        assertEquals(wind.element(), back.element());
    }

    @Test
    void unknownElementsStayNeutral() {
        assertFalse(ElementBook.known("gone:element"));
        assertEquals("gone:element", ElementBook.base("gone:element"));
        assertEquals(ElementBook.UNKNOWN_COLOR, ElementBook.color("gone:element"));
        assertEquals("Strange", ElementBook.stackPrefix("gone:element"));
        assertEquals("kinetic", ElementBook.damageType("gone:element"));
        assertEquals("", ElementBook.base(""));
    }

    @Test
    void typosAreRefused() {
        assertNotNull(problem("{\"like\": \"wind\"}"), "like names a built-in element");
        assertNotNull(problem("{\"damage_type\": \"radiant\"}"));
        assertNotNull(problem("{\"color\": \"yellow\"}"));
        assertNotNull(problem("{\"look\": {\"body\": \"sparkles\"}}"));
        assertNotNull(problem("{\"look\": {\"aura\": \"wisp\"}}"));
        assertNotNull(problem("{\"colour\": \"#FFFFFF\"}"));
        assertNotNull(problem("{\"particle\": \"End Rod\"}"));
        assertNull(problem("{\"like\": \"fire\", \"color\": \"#ff8800\", \"look\": {\"body\": \"ember\"}}"));
        AxisEntry fire = AxisJson.read(AxisType.ELEMENT, "fire", Json.parseObject("{\"element\": {\"like\": \"ice\"}}"));
        assertNotNull(AxisJson.problem(fire), "a built-in element can't be like another");
    }

    private static String problem(String block) {
        return AxisJson.problem(AxisJson.read(AxisType.ELEMENT, "mypack:x", Json.parseObject("{\"element\": " + block + "}")));
    }

    @Test
    void theBlockRoundTrips() {
        ElementSpec s = ElementSpec.read(Json.parseObject(LIGHT).get("element"));
        assertEquals(s, ElementSpec.read(Json.parseObject(Json.write(s.write()))));
        assertEquals("#FFF6C8", s.write().get("color"));
    }
}
