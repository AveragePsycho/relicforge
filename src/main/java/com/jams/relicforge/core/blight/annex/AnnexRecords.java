package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.blight.ledger.LedgerView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Ledger's Annex page (part 5, section 6; step 5): the hardest Breaches cleared in the world, by tier, then by how
 * much their keys' risks paid, then the earlier first. Keeps the best {@link #KEPT}. Pure.
 */
public final class AnnexRecords {
    private AnnexRecords() {}

    public static final int KEPT = 12;

    public static final Comparator<LedgerView.AnnexRecord> HARDEST = Comparator
            .comparingInt(LedgerView.AnnexRecord::tier).reversed()
            .thenComparing(Comparator.comparingDouble((LedgerView.AnnexRecord r) -> KeyRisk.pay(KeyRisk.of(r.risks()))).reversed())
            .thenComparingLong(LedgerView.AnnexRecord::day);

    /** The records with {@code r} among them, hardest first, the best {@link #KEPT} kept. */
    public static List<LedgerView.AnnexRecord> keep(List<LedgerView.AnnexRecord> records, LedgerView.AnnexRecord r) {
        List<LedgerView.AnnexRecord> out = new ArrayList<>(records);
        out.add(r);
        out.sort(HARDEST);
        return new ArrayList<>(out.subList(0, Math.min(KEPT, out.size())));
    }
}
