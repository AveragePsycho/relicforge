package com.jams.relicforge.core.research;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;

/**
 * Research (rf398): a title a player earned. Rolled once from its theme ({@link TitleRoller}) and kept: what it is
 * called, which boon and quirks of the theme it carries, its rank (raised when the deed is done again at a higher
 * grade, like a Legacy signature), and whether it was a server First.
 *
 * @param key       stable id among the player's titles
 * @param name      its name as worn ("the Unarmoured"), already in words; a First's starts "First"
 * @param boon      index into the theme's boons
 * @param quirks    indexes into the theme's quirks (two for a First)
 * @param signature the deed that earned it ({@link Deed#signature()}): doing it again at a higher grade raises the rank
 * @param deed      the earning deed's write-up, as the Research page wrote it
 * @param day       the in-game day it was earned
 */
public record Title(String key, String theme, String name, int boon, List<Integer> quirks, Rarity rank, boolean first,
                    String signature, String deed, long day) {
    public Title {
        quirks = List.copyOf(quirks);
    }

    public Title withRank(Rarity r) {
        return new Title(key, theme, name, boon, quirks, r, first, signature, deed, day);
    }
}
