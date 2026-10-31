package com.jams.relicforge.research;

import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.Modifier;
import com.jams.relicforge.core.blight.ledger.Pay;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import net.minecraft.server.level.ServerPlayer;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Research (rf398): the mod's own big moments, one call each from where they already happen: a Ledger contract
 * finished (its risks are qualifiers whether or not they bit at the end), a Breach of the Annex cleared. Bosses, Hegemons
 * and the Leviathan are kills ({@link ResearchEvents}).
 */
public final class Milestones {
    private Milestones() {}

    public static void contract(ServerPlayer p, Contract c, Pay pay) {
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        for (Modifier m : c.modifiers()) {
            switch (m) {
                case NO_HEALING -> qs.add(Qualifier.NO_HEALING);
                case ONE_LIFE -> qs.add(Qualifier.ONE_LIFE);
                case HUNTED -> qs.add(Qualifier.HUNTED);
                case RUSHED -> qs.add(Qualifier.RUSHED);
                default -> { }
            }
        }
        Set<String> tags = new LinkedHashSet<>(Set.of("ledger"));
        if (!c.offer().kind().errand) tags.add("blight");
        ResearchEvents.snapshot(p, qs, tags, false);
        String kind = c.offer().kind().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        Research.observe(p, new Deed(Verb.CONTRACT, "contract:" + c.offer().kind().key(), "a " + kind + " contract",
                Math.max(4, pay.renown() * 0.8), -1, Research.level(p), qs, tags, 1, 1));
    }

    public static void breach(ServerPlayer p, int tier, int risks, int party) {
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        Set<String> tags = new LinkedHashSet<>(Set.of("blight"));
        ResearchEvents.snapshot(p, qs, tags, false);
        if (party == 1) qs.add(Qualifier.SOLO);
        Research.observe(p, new Deed(Verb.BREACH, "breach:" + tier, "a tier " + tier + " Breach", (30 + 20 * tier) * (1 + 0.2 * risks), -1,
                Research.level(p), qs, tags, party, 1));
    }

    /** Secrets step 5: an Off-Plan boss floor cleared (a first clear is a Finding; the deeper, the more it's worth). */
    public static void offPlan(ServerPlayer p, int depth, int party) {
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        Set<String> tags = new LinkedHashSet<>(Set.of("backrooms", "off_plan"));
        ResearchEvents.snapshot(p, qs, tags, false);
        if (party == 1) qs.add(Qualifier.SOLO);
        Research.observe(p, new Deed(Verb.DESCEND, "off_plan:" + depth, "B" + depth + " of the Off-Plan floors", 40 + 8 * depth, -1,
                Research.level(p), qs, tags, party, 1));
    }
}
