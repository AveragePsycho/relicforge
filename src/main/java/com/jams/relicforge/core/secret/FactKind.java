package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;

import static com.jams.relicforge.core.secret.Carrier.*;

/**
 * The Fact templates (secrets design, "The Fact web"): each rolls a line of House Script tokens, something true about
 * this world that a seal checks. A token is a {@link Word} ordinal, or {@link #RAW} plus a bare glyph for names, codes
 * and writ words that mean nothing in the vocabulary. The carriers are where its clues may ride. Pure.
 */
public enum FactKind {
    /** A bell struck in a pattern: the Hotel's desk bell, the School bell, the Lobby's service bell. */
    BELL_SEQUENCE(1, SOUND, TORN_PAGE, SIGNAGE, FACSIMILE) {
        int[] roll(SeededRandom r) {
            int[] lv = {1, 3, 0};
            int n = 3 + r.nextInt(3);
            int[] out = new int[3 + n];
            out[0] = w(Word.level(lv[r.nextInt(3)]));
            out[1] = w(Word.BELL);
            out[2] = w(Word.RING);
            for (int i = 0; i < n; i++) out[3 + i] = w(Word.digit(1 + r.nextInt(6)));
            return out;
        }
    },
    /** A wall that is thin from one side at one time of day: knock there. */
    THIN_WALL(1, TORN_PAGE, SIGNAGE, MIMIC, LIGHT, SOUND) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.level(r.nextInt(8))), w(Word.direction(r.nextInt(4))), w(Word.WALL), w(Word.time(r.nextInt(4))), w(Word.KNOCK)};
        }
    },
    /** A name in the script: three or four glyphs that mean nothing until they're someone. */
    NAME(2, TORN_PAGE, BINDER, INDEX, LEDGER, FACSIMILE) {
        int[] roll(SeededRandom r) {
            return raws(r, 3 + r.nextInt(2));
        }
    },
    /** A real spot near spawn: a bearing and a distance in tens of blocks (a fourth digit, silent on the carriers). */
    PLACE(2, TORN_PAGE, SKY, MIMIC, BINDER, INDEX) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.direction(r.nextInt(4))), w(Word.digit(1 + r.nextInt(4))), w(Word.digit(r.nextInt(10))), w(Word.digit(r.nextInt(6)))};
        }
    },
    /** Do something with something somewhere: burn a page in the third furnace. */
    RITE(2, TORN_PAGE, LEDGER, FACSIMILE, SIGNAGE) {
        int[] roll(SeededRandom r) {
            Word verb = Word.verb(r.nextInt(6));
            int digit = r.nextInt(10), level = r.nextInt(8);
            // Audit Q2 A: a bell's rite rolls where there are bells (the Lobby, the Hotel, the School).
            if (verb == Word.RING) level = BELL_LEVELS[level % BELL_LEVELS.length];
            return new int[] {w(verb), w(Word.digit(digit)), w(Word.level(level)), w(Word.digit(1 + r.nextInt(5)))};
        }
    },
    /** A word to cut on a writ: three to five glyphs. */
    WRIT_WORD(2, WRIT_WALL, TORN_PAGE, SKY, INDEX) {
        int[] roll(SeededRandom r) {
            return raws(r, 3 + r.nextInt(3));
        }
    },
    /** Three stars on the dome that point at something at one hour. */
    STAR_LINE(2, SKY, TORN_PAGE, LIGHT, BINDER) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.digit(r.nextInt(10))), w(Word.digit(r.nextInt(10))), w(Word.digit(r.nextInt(10))), w(Word.time(r.nextInt(4)))};
        }
    },
    /** A region's split-flap code in one level: where a seal lives. */
    REGION_CODE(1, PLAQUE, TORN_PAGE, SIGNAGE, LEDGER) {
        int[] roll(SeededRandom r) {
            int[] c = raws(r, 3);
            return new int[] {w(Word.level(r.nextInt(8))), c[0], c[1], c[2]};
        }
    },
    /** Knocks with gaps: the count of each group. */
    KNOCK_PATTERN(1, SOUND, FACSIMILE, TORN_PAGE, MIMIC) {
        int[] roll(SeededRandom r) {
            int n = 3 + r.nextInt(2);
            int[] out = new int[1 + n];
            out[0] = w(Word.KNOCK);
            for (int i = 0; i < n; i++) out[1 + i] = w(Word.digit(1 + r.nextInt(4)));
            return out;
        }
    },
    /** A level and the time of day something there happens. */
    HOUR(1, SIGNAGE, SKY, TORN_PAGE, SOUND) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.level(r.nextInt(8))), w(Word.time(r.nextInt(4))), w(Word.WAIT), w(Word.DOOR)};
        }
    },
    /** A room number on a door in one level. */
    ROOM_NUMBER(1, SIGNAGE, TORN_PAGE, LEDGER, MIMIC) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.level(r.nextInt(8))), w(Word.DOOR), w(Word.digit(1 + r.nextInt(9))), w(Word.digit(r.nextInt(10))), w(Word.digit(r.nextInt(10)))};
        }
    },
    /** One Department Head's rolled tell: which of its moves leaves it open, or doesn't. */
    HEAD_TELL(1, TORN_PAGE, SIGNAGE, FACSIMILE, LEDGER) {
        int[] roll(SeededRandom r) {
            int[] out = {w(Word.level(r.nextInt(8))), w(Word.digit(r.nextInt(4))), w(Word.OPEN), w(Word.digit(r.nextInt(4)))};
            if (r.chance(0.3)) out[2] = w(Word.NOT);
            return out;
        }
    },
    /** A forging rhythm: light, medium and heavy strikes in order. */
    FORGE_SEQUENCE(3, TORN_PAGE, LEDGER, INDEX, BINDER) {
        int[] roll(SeededRandom r) {
            int n = 4 + r.nextInt(3);
            int[] out = new int[n];
            for (int i = 0; i < n; i++) out[i] = w(Word.digit(1 + r.nextInt(3)));
            return out;
        }
    },
    /** A floor the directory lists but the lift won't stop at. */
    MISSING_FLOOR(1, SIGNAGE, TORN_PAGE, PLAQUE, LEDGER) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.level(r.nextInt(8))), w(Word.FLOOR), w(Word.digit(r.nextInt(8))), w(Word.NOT), w(Word.OPEN)};
        }
    },
    /** Where and when to sleep to dream the right thing. */
    SLEEP_SPOT(2, MIMIC, TORN_PAGE, FACSIMILE, SOUND) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.SLEEP), w(Word.level(r.nextInt(8))), w(Word.direction(r.nextInt(4))), w(Word.time(r.nextInt(4)))};
        }
    },
    /** Two materials and the alloy's name. */
    ALLOY_WORD(2, LEDGER, TORN_PAGE, BINDER, INDEX) {
        int[] roll(SeededRandom r) {
            int[] n = raws(r, 2);
            return new int[] {w(Word.digit(r.nextInt(10))), w(Word.digit(r.nextInt(10))), n[0], n[1]};
        }
    },
    /** Three reagents in order and how long to wait. */
    BREW_ORDER(2, TORN_PAGE, LEDGER, SIGNAGE, BINDER) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.digit(1 + r.nextInt(9))), w(Word.digit(1 + r.nextInt(9))), w(Word.digit(1 + r.nextInt(9))), w(Word.WAIT), w(Word.digit(1 + r.nextInt(9)))};
        }
    },
    /** A shadow that falls into a glyph on a wall at one hour. */
    SHADOW(2, LIGHT, SKY, TORN_PAGE, BINDER) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.time(r.nextInt(4))), w(Word.direction(r.nextInt(4))), w(Word.WALL), raws(r, 1)[0]};
        }
    },
    /** How many of something a level has where it shouldn't. */
    COUNT(1, SIGNAGE, TORN_PAGE, MIMIC, SOUND) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.level(r.nextInt(8))), w(Word.DOOR), w(Word.digit(r.nextInt(10))), w(Word.digit(r.nextInt(10)))};
        }
    },
    /** Stand still this long, here, and something comes. */
    WAIT_TIME(1, TORN_PAGE, SIGNAGE, FACSIMILE, LEDGER) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.WAIT), w(Word.digit(1 + r.nextInt(9))), w(Word.digit(r.nextInt(10))), w(Word.level(r.nextInt(8)))};
        }
    },
    /** Floors called on a lift's call plate in order, in one level (audit Q6 A: done there, not keyed). */
    LIFT_CALL(1, SIGNAGE, TORN_PAGE, SOUND, PLAQUE) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.level(r.nextInt(8))), w(r.chance(0.5) ? Word.UP : Word.DOWN),
                    w(Word.digit(r.nextInt(8))), w(Word.digit(r.nextInt(8))), w(Word.digit(r.nextInt(8)))};
        }
    },
    /**
     * The Withheld Index (Jams 2026-11-05: the secrets lead to each Vault): where a Vault stands. A Place line in another
     * frame: the words before its bearing name the dimension it counts in (none: the overworld, from spawn; DOWN: the
     * Plenum, from its middle; SKY: the Interstice, from the Knot; core.withheld.Suite#frame). Then the bearing, the
     * distance in tens of blocks. The roll here is the overworld's; SecretWeb#withVaults puts the frame on and keeps the
     * distance clear of the anchor.
     */
    WAY(2, TORN_PAGE, SKY, MIMIC, BINDER, INDEX) {
        int[] roll(SeededRandom r) {
            return new int[] {w(Word.direction(r.nextInt(4))), w(Word.digit(1 + r.nextInt(4))), w(Word.digit(r.nextInt(10)))};
        }
    };

    /** Knock patterns run to this many groups; forging rhythms to this many blows (Jams 2026-11-01: longer combinations). */
    public static final int KNOCK_GROUPS_MIN = 5, KNOCK_GROUPS_MAX = 6, FORGE_BLOWS_MIN = 7, FORGE_BLOWS_MAX = 9;

    /**
     * Jams 2026-11-01: longer knock patterns and forging rhythms. The line {@link #roll} made is drawn out to the longer
     * length from a random of its own ({@code seed}: the world's and the Fact's), so the web's shared draws, and every
     * other Fact of every world, stay as they were. Other kinds come back as they are.
     */
    public static int[] lengthen(FactKind k, int[] line, long seed) {
        int min, max, top, head;
        switch (k) {
            case KNOCK_PATTERN -> { min = KNOCK_GROUPS_MIN; max = KNOCK_GROUPS_MAX; top = 4; head = 1; }
            case FORGE_SEQUENCE -> { min = FORGE_BLOWS_MIN; max = FORGE_BLOWS_MAX; top = 3; head = 0; }
            default -> { return line; }
        }
        SeededRandom r = new SeededRandom(com.jams.relicforge.core.random.Seeds.combine(seed, 0x4C4F4E47L));
        int want = head + min + r.nextInt(max - min + 1);
        if (line.length >= want) return line;
        int[] out = java.util.Arrays.copyOf(line, want);
        for (int i = line.length; i < want; i++) out[i] = w(Word.digit(1 + r.nextInt(top)));
        return out;
    }

    /** The levels with bells to ring (level word indexes): the Lobby, the Hotel, the School. */
    static final int[] BELL_LEVELS = {0, 1, 3};

    /**
     * Audit rf675 (Q2 A, Q3 A): tokens a line still rolls (so every world keeps its numbers) that no check reads and no
     * carrier shows: a rite's "which one", a brew's wait, a place's landmark.
     */
    public boolean silent(int index) {
        return switch (this) {
            case RITE -> index == 1;
            case BREW_ORDER -> index >= 3;
            case PLACE -> index == 3;
            default -> false;
        };
    }

    /** Tokens at or above this are bare glyphs ({@code RAW + glyph}), below it Word ordinals. */
    public static final int RAW = 1000;

    /** The depth layer it belongs to (1 noticed, 2 connected, 3 deciphered). */
    public final int layer;
    /** Where its clues may ride. */
    public final Carrier[] carriers;

    FactKind(int layer, Carrier... carriers) {
        this.layer = layer;
        this.carriers = carriers;
    }

    /** Rolls its line. */
    abstract int[] roll(SeededRandom r);

    static int w(Word word) {
        return word.ordinal();
    }

    static int[] raws(SeededRandom r, int n) {
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = RAW + r.nextInt(HouseScript.COUNT);
        return out;
    }

    /** Whether a token is a bare glyph. */
    public static boolean raw(int token) {
        return token >= RAW;
    }

    /** A token as the glyph that writes it in {@code script}. */
    public static int glyph(Script script, int token) {
        return raw(token) ? token - RAW : script.glyph(Word.values()[token]);
    }

    /** A token for admin readouts: the English word, or #glyph. */
    public static String english(int token) {
        return raw(token) ? "#" + (token - RAW) : Word.values()[token].english();
    }
}
