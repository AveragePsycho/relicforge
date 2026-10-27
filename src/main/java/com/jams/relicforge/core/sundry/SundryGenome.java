package com.jams.relicforge.core.sundry;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Objects;

/**
 * One sundry (design v2.1): a relic genome in a body you use up. The relic is rolled from the sundry pool
 * ({@link SundryPool}) and fires as a relic of its rank; the chassis is what it rolled into ({@link Chassis#of}).
 *
 * @param relic    what it fires, at level 1 (sundries never level, S14 A)
 * @param chassis  its body
 * @param maxUses  uses when full ({@link SundryRules#uses})
 * @param quality  the forging's or the loot roll's quality (more uses)
 * @param setPiece a set piece's id ({@link SetPiece}), "" for a rolled sundry
 * @param wound    made with a Mainspring (S15 A): a small brass winding key on its model
 * @param made     forged or pressed by a player: its tooltip reads plainly from the start (S7 A)
 */
public record SundryGenome(RelicGenome relic, Chassis chassis, int maxUses, Quality quality, String setPiece, boolean wound,
                           boolean made) {
    public SundryGenome {
        Objects.requireNonNull(relic);
        Objects.requireNonNull(chassis);
        quality = quality == null ? Quality.PLAIN : quality;
        setPiece = setPiece == null ? "" : setPiece;
        maxUses = Math.max(1, Math.min(SundryRules.MAX_USES, maxUses));
    }

    public Rarity rarity() {
        return relic.rarity();
    }

    public boolean isSetPiece() {
        return !setPiece.isEmpty();
    }

    public SundryGenome asMade() {
        return new SundryGenome(relic, chassis, maxUses, quality, setPiece, wound, true);
    }

    public SundryGenome asWound() {
        return new SundryGenome(relic, chassis, maxUses, quality, setPiece, true, true);
    }
}
