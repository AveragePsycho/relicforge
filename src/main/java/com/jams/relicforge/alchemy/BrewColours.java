package com.jams.relicforge.alchemy;

import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;

/** The colour of a brew's liquid (rf108): its leading element's, else its first effect's kind. Both sides. */
public final class BrewColours {
    private BrewColours() {}

    public static int of(Brew b) {
        if (!b.element().isEmpty()) return ElementStyle.of(b.element()).color();
        if (b.effects().isEmpty()) return 0x6A8FB8;
        BrewEffect e = b.effects().get(0);
        return switch (e.kind()) {
            case BLESSING -> 0xE8C860;
            case AFFLICTION -> 0x6E8C3A;
            case RESERVE -> switch (e.aspect()) {
                case Aspects.MANA -> 0x3E7BFF;
                case Aspects.STAMINA -> 0xF2B630;
                default -> 0xE0304E;
            };
            case ELIXIR -> 0xC0603A;
            case CLEANSE -> 0xF4F4EE;
            case ODDITY -> 0x5FD0C0;
            case SPECIAL -> 0x888888;
        };
    }
}
