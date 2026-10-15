package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleProfile;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatBook;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The depth pass, step 2: attributes, derived stats, soft caps, the level curve and stats scaling relics. */
class StatsTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void everyAttributeFeedsSomethingAndEveryFeedIsAStat() {
        for (Attribute a : Attribute.values()) {
            assertFalse(StatRules.FEEDS.get(a).isEmpty(), a.id());
            for (StatRules.Feed f : StatRules.FEEDS.get(a)) {
                assertTrue(Stats.all().stream().anyMatch(d -> d.id().equals(f.stat())), f.stat());
                assertTrue(f.perPoint() > 0);
            }
        }
        Map<String, Double> ten = StatRules.fromAttributes(Map.of(Attribute.INTELLECT, 10.0, Attribute.MIGHT, 4.0));
        assertEquals(0.15, ten.get(Stats.ELEMENT_POWER), 1e-9);
        assertEquals(40, ten.get(Stats.MAX_MANA), 1e-9);
        assertEquals(16, ten.get(Stats.MAX_STAMINA), 1e-9);
    }

    @Test
    void sharesEaseOffTowardsTheirCaps() {
        double last = 0;
        for (double raw = 0.05; raw < 3; raw += 0.05) {
            double eff = Stats.effective(Stats.CRIT_CHANCE, raw);
            assertTrue(eff > last && eff < 0.6, "crit stays under 60%: " + eff);
            assertTrue(eff <= raw + 1e-12, "never more than you put in");
            last = eff;
        }
        assertEquals(0.1, Stats.effective(Stats.CRIT_CHANCE, 0.1), 0.01, "small values are nearly linear");
        assertEquals(2.5, Stats.effective(Stats.ELEMENT_POWER, 2.5), 1e-12, "uncapped stats stay as they are");
        assertTrue(Stats.resistanceTo(Map.of(Stats.RESISTANCE, 2.0, Stats.resistance("fire"), 2.0), "fire") < 0.75);
    }

    @Test
    void theLevelCurveRisesSmoothlyAndPaysThreePointsALevel() {
        assertEquals(0, Assimilation.totalFor(1));
        assertEquals(50, Assimilation.totalFor(2));
        long last = 0, lastStep = 0;
        for (int l = 2; l <= Assimilation.MAX_LEVEL; l++) {
            long t = Assimilation.totalFor(l);
            assertTrue(t > last);
            assertTrue(t - last >= lastStep, "each level takes at least as long as the one before");
            lastStep = t - last;
            last = t;
            assertEquals(l, Assimilation.levelFor(t));
            assertEquals(l - 1, Assimilation.levelFor(t - 1));
        }
        assertEquals(Assimilation.MAX_LEVEL, Assimilation.levelFor(Long.MAX_VALUE / 4));
        assertEquals(3 * 59, Assimilation.pointsAt(60));
        assertEquals(0, Assimilation.pointsAt(1));
        assertEquals(20, Assimilation.bearerKill(List.of(Rarity.COMMON), false));
        assertEquals(Math.round((20 + 80) * 1.5), Assimilation.bearerKill(List.of(Rarity.COMMON, Rarity.RARE), true));
        assertTrue(Assimilation.progress(Assimilation.totalFor(10) + 1) > 0);
    }

    @Test
    void statsScaleRelicsThroughTheRuleBook() {
        RelicGenome fireBolt = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), List.of(),
                List.of("fire"), List.of(), List.of(), "x");
        RelicGenome iceBolt = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), List.of(),
                List.of("ice"), List.of(), List.of(), "x");
        Map<String, Double> v = new HashMap<>(StatRules.fromAttributes(Map.of(Attribute.INTELLECT, 20.0, Attribute.FINESSE, 20.0)));
        v.put(Stats.power("fire"), 0.2);
        RuleBook book = StatBook.of(v);
        CastProfile base = CastProfile.of(fireBolt, pool), scaled = CastProfile.of(fireBolt, pool, book);
        assertEquals(base.damage() * 1.3 * 1.2, scaled.damage(), 1e-6, "element power and fire power both count");
        assertEquals(CastProfile.of(iceBolt, pool).damage() * 1.3, CastProfile.of(iceBolt, pool, book).damage(), 1e-6);
        assertTrue(scaled.cooldownTicks() < base.cooldownTicks());
        assertEquals(RuleBook.EMPTY, StatBook.of(Map.of()));
        assertEquals(1.5, StatBook.critMultiplier(Map.of()), 1e-9);
        assertEquals(50, StatBook.resisted(Map.of(Stats.RESISTANCE, 10.0), "fire", 200), 1.0, "resistance caps at 75%");
        assertEquals(100, StatBook.statusTicks(Map.of(), 100));

        // Spirit shrinks a passive's reserve.
        RelicGenome sight = new RelicGenome(1, Rarity.COMMON, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of("fire"), List.of(),
                List.of(), "x", List.of("passive"), "", "night_sight");
        RuleBook spirit = StatBook.of(StatRules.fromAttributes(Map.of(Attribute.SPIRIT, 30.0)));
        assertTrue(RoleProfile.of(sight, pool, spirit).reserveShare() < RoleProfile.of(sight, pool).reserveShare());
    }

    @Test
    void theSheetSaysWhereEachNumberComesFrom() {
        Map<Attribute, Double> attrs = Map.of(Attribute.INTELLECT, 10.0);
        Map<String, Double> values = new HashMap<>(StatRules.fromAttributes(attrs));
        values.merge(Stats.ELEMENT_POWER, 0.1, Double::sum); // gear
        StatSheet.Line power = StatSheet.of(attrs, values).stream().filter(l -> l.stat().equals(Stats.ELEMENT_POWER)).findFirst().orElseThrow();
        assertEquals(0.15, power.fromAttributes().get(Attribute.INTELLECT), 1e-9);
        assertEquals(0.1, power.other(), 1e-9);
        assertTrue(StatSheet.of(Map.of(), Map.of()).stream().allMatch(l -> l.stat().equals(Stats.CRIT_DAMAGE)),
                "a fresh character only shows crit damage's base");
    }
}
