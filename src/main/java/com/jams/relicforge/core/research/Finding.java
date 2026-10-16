package com.jams.relicforge.core.research;

import java.util.List;

/**
 * Research (rf398): a deed the Ledger wrote up. The Research page builds its line from these ("Slew a Hive Lord at half
 * a heart, unarmoured, underwater") with the verb's and qualifiers' lang keys.
 *
 * @param qualifiers qualifier ids, heaviest first
 * @param place      where ("Overworld", "the Pool Rooms"), in words
 * @param score      what it scored
 * @param paid       what the fund paid for it at once (the rest was owed)
 * @param inquiry    whether it lay on a line of inquiry
 * @param title      the name of the title it earned or grew, or ""
 */
public record Finding(Verb verb, String subject, List<String> qualifiers, Grade grade, double score, double paid, long day, String place,
                      boolean inquiry, String title) {
    public Finding {
        qualifiers = List.copyOf(qualifiers);
        subject = subject == null ? "" : subject;
        place = place == null ? "" : place;
        title = title == null ? "" : title;
    }
}
