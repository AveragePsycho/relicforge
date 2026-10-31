package com.jams.relicforge.core;

import com.jams.relicforge.core.season.ItemClass;
import com.jams.relicforge.core.season.Profile;
import com.jams.relicforge.core.season.Ranks;
import com.jams.relicforge.core.season.WipeSection;
import com.jams.relicforge.core.season.WipeSpec;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.*;

/** Season soft wipe: the words after /relicforge season wipe, read into what goes and from whom. */
public class SeasonSpecTest {
    private static Profile p(int level, double power, int pages, int best, double days) {
        return new Profile(level, power, pages, Math.max(level, 1), best, 20, days);
    }

    @Test
    void emptyTakesEverything() {
        WipeSpec s = WipeSpec.parse("");
        assertEquals(WipeSection.all(), s.sections());
        assertTrue(s.takes(ItemClass.MATERIAL, Ranks.NONE));
        assertTrue(s.where().test(p(1, 1, 0, Ranks.NONE, 0)));
    }

    @Test
    void fabledAndMythicOnly() {
        WipeSpec s = WipeSpec.parse("only relics,artifacts items rank>=fabled");
        assertEquals(EnumSet.of(WipeSection.RELICS, WipeSection.ARTIFACTS), s.sections());
        assertTrue(s.takes(ItemClass.RELIC, 3));
        assertTrue(s.takes(ItemClass.ARTIFACT, 5));
        assertTrue(s.takes(ItemClass.EMBLEM, 4), "an emblem goes with the relics, by its best member");
        assertFalse(s.takes(ItemClass.RELIC, 2));
        assertFalse(s.takes(ItemClass.SHARD, 4), "materials weren't asked for");
        assertFalse(WipeSpec.parse("items rank>=rare").takes(ItemClass.MATERIAL, Ranks.NONE), "no rank never meets a rank bound");
    }

    @Test
    void playerFilters() {
        WipeSpec s = WipeSpec.parse("where level>=40 and power>=70 seen<30d only level,leaf");
        assertTrue(s.where().test(p(45, 80, 0, 2, 3)));
        assertFalse(s.where().test(p(39, 80, 0, 2, 3)));
        assertFalse(s.where().test(p(45, 69, 0, 2, 3)));
        assertFalse(s.where().test(p(45, 80, 0, 2, 31)));
        assertTrue(WipeSpec.parse("where owns>=mythic").where().test(p(1, 1, 0, 4, 0)));
        assertFalse(WipeSpec.parse("where owns>=mythic").where().test(p(60, 100, 2, 3, 0)));
        assertTrue(WipeSpec.parse("where played>=600m").where().test(p(1, 1, 0, 0, 0)), "600 minutes is 10 hours, under 20 played");
    }

    @Test
    void keepTakesSectionsOut() {
        WipeSpec s = WipeSpec.parse("keep advancements,knowledge");
        assertFalse(s.has(WipeSection.ADVANCEMENTS));
        assertFalse(s.has(WipeSection.KNOWLEDGE));
        assertTrue(s.has(WipeSection.LEVEL));
    }

    @Test
    void encodesBackTheSame() {
        for (String w : new String[] {"", "where level>=40 power>=70.5 only level,leaf,relics items kind=relic rank>=fabled",
                "items rank<=rare", "where pages>=1 keep advancements", "only relics items rank>=mythic rank<=mythic"}) {
            WipeSpec s = WipeSpec.parse(w);
            assertEquals(s, WipeSpec.parse(s.encode()), w);
        }
    }

    @Test
    void badWordsSayWhy() {
        assertThrows(IllegalArgumentException.class, () -> WipeSpec.parse("level>=40"));
        assertThrows(IllegalArgumentException.class, () -> WipeSpec.parse("where height>=3"));
        assertThrows(IllegalArgumentException.class, () -> WipeSpec.parse("only levels"));
        assertThrows(IllegalArgumentException.class, () -> WipeSpec.parse("items rank>=legendary"));
        assertThrows(IllegalArgumentException.class, () -> WipeSpec.parse("where seen<soon"));
    }

    @Test
    void prestigeIsPages() {
        WipeSpec s = WipeSpec.parse("where prestige>=1");
        assertTrue(s.where().test(p(5, 5, 1, Ranks.NONE, 0)));
        assertFalse(s.where().test(p(60, 60, 0, Ranks.NONE, 0)), "never prestiged, however high");
        assertEquals(s.encode(), WipeSpec.parse(s.encode()).encode());
        assertTrue(WipeSpec.parse("where leaves>=2").where().test(p(1, 1, 2, Ranks.NONE, 0)));
    }

    @Test
    void claimsWord() {
        WipeSpec s = WipeSpec.parse("where prestige>=1 claims only relics");
        assertTrue(s.claims());
        assertTrue(s.purgesClaims());
        assertEquals(EnumSet.of(WipeSection.RELICS), s.sections(), "a word after claims starts its own mode");
        assertEquals(s, WipeSpec.parse(s.encode()));
        assertFalse(WipeSpec.parse("claims only level").purgesClaims(), "no item section: nothing to purge");
        assertFalse(WipeSpec.parse("").claims());
    }

    @Test
    void eraseWord() {
        WipeSpec s = WipeSpec.parse("claims erase only relics");
        assertTrue(s.erase());
        assertTrue(s.claims());
        assertEquals(s, WipeSpec.parse(s.encode()));
        assertFalse(WipeSpec.parse("claims").erase());
    }

    @Test
    void stationsWords() {
        WipeSpec c = WipeSpec.parse("only level stations");
        assertEquals(WipeSpec.CLAIM_STATIONS, c.stations());
        assertTrue(c.claims(), "stations in claims walks the claims");
        assertTrue(c.purgesClaims(), "stations alone is something to purge");
        assertEquals(c, WipeSpec.parse(c.encode()));
        WipeSpec a = WipeSpec.parse("stations everywhere erase");
        assertEquals(WipeSpec.ALL_STATIONS, a.stations());
        assertFalse(a.claims());
        assertEquals(a, WipeSpec.parse(a.encode()));
        assertThrows(IllegalArgumentException.class, () -> WipeSpec.parse("everywhere"));
    }
}
