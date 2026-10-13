package com.jams.relicforge.core.blight.ledger;

import java.util.Set;

/** A contract a player has taken: the offer as it stood, the risks they picked, how far along it is. */
public record Contract(Board.Offer offer, int mods, int progress, long taken) {
    /** The risks taken on it, less any that don't fit its kind (a contract saved before risks were matched to kinds). */
    public Set<Modifier> modifiers() {
        Set<Modifier> s = Modifier.of(mods);
        s.removeIf(m -> !m.fits(offer));
        return s;
    }

    public boolean done() {
        return progress >= offer.goal();
    }

    public Contract advanced(int by) {
        return new Contract(offer, mods, Math.min(offer.goal(), progress + by), taken);
    }

    public Pay pay() {
        return Pay.of(offer.kind(), offer.strain(), offer.goal(), modifiers());
    }
}
