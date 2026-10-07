package com.jams.relicforge.core.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 9x9 pixel glyphs for the stack display (rf71), one per stack effect, payoff and state. {@code #} is
 * drawn in the bright tone of the element's colour, {@code +} in its deep tone, {@code .} is empty.
 * Drawn as rectangles, the same way as the core HUD's mana and stamina symbols, so they stay crisp at
 * any GUI scale and need no texture. {@code tools/preview_stack_hud.py} renders them for review.
 */
public final class StackGlyphs {
    private StackGlyphs() {}

    public static final int SIZE = 9;

    private static final Map<String, String[]> GLYPHS = new LinkedHashMap<>();

    private static void g(String id, String... rows) {
        GLYPHS.put(id, rows);
    }

    static {
        // --- signature afflictions -------------------------------------------------------------
        g("slow",                     // hourglass
                "#########",
                ".#+++++#.",
                "..#+++#..",
                "...#+#...",
                "....#....",
                "...#.#...",
                "..#..+#..",
                ".#.+++.#.",
                "#########");
        g("weaken",                   // a blade pointing down, bent
                "...###...",
                "....#....",
                "...#+#...",
                "...#+#...",
                "...#+#...",
                "...#+#...",
                "..#+#....",
                "..#+#....",
                "...#.....");
        g("expose",                   // a cracked shield
                "#########",
                "#+++#+++#",
                "#++#++++#",
                "#+++#+++#",
                ".#++#++#.",
                ".#+#+++#.",
                "..#+#+#..",
                "...#+#...",
                "....#....");
        g("rot",                      // a skull
                "..#####..",
                ".#+++++#.",
                "#+++++++#",
                "#+..+..+#",
                "#+..+..+#",
                ".#+++++#.",
                "..#+.+#..",
                "..#+#+#..",
                "...###...");
        g("shred",                    // claw marks
                "#...#...#",
                "#...#...#",
                ".#...#...",
                ".#...#..#",
                "..#...#.#",
                "..#...#..",
                "...#...#.",
                "...#...#.",
                "....#...#");
        g("leech",                    // two fangs
                "#########",
                "#+++++++#",
                ".#+#.#+#.",
                ".#+#.#+#.",
                ".#+#.#+#.",
                "..#...#..",
                "..#...#..",
                ".........",
                "..+...+..");
        g("sour",                     // a broken heart
                ".##...##.",
                "#++#.#++#",
                "#+++#+++#",
                "#++#++++#",
                ".#++#++#.",
                "..#+#+#..",
                "...#+#...",
                "....#....",
                ".........");
        g("bleed",                    // a drop
                "....#....",
                "...#+#...",
                "...#+#...",
                "..#+++#..",
                ".#+++++#.",
                ".#+#++++#",
                ".#+#+++#.",
                "..#+++#..",
                "...###...");
        g("falter",                   // a dizzy spiral
                "..#####..",
                ".#.....#.",
                "#..###..#",
                "#.#...#.#",
                "#.#.#.#.#",
                "#.#..#..#",
                "#..#....#",
                ".#..###..",
                "..#......");
        g("sting",                    // a stinger
                "....#....",
                "....#....",
                "...#+#...",
                "...#+#...",
                "..#+++#..",
                "..#+++#..",
                ".#+++++#.",
                ".#+#+#+#.",
                "..#.#.#..");
        g("anchor",
                "...###...",
                "...#.#...",
                "...###...",
                "....#....",
                ".#######.",
                "....#....",
                "#...#...#",
                ".#..#..#.",
                "..#####..");
        g("doom",                     // a bell
                "....#....",
                "...###...",
                "..#+++#..",
                "..#+++#..",
                "..#+++#..",
                ".#+++++#.",
                "#########",
                ".........",
                "....#....");
        // --- signature blessings ---------------------------------------------------------------
        g("ward",                     // a shield
                "#########",
                "#+++++++#",
                "#+++++++#",
                "#+++#+++#",
                ".#++#++#.",
                ".#++#++#.",
                "..#+++#..",
                "...#+#...",
                "....#....");
        g("fervor",                   // a flame
                "....#....",
                "...#+#...",
                "...#+#.#.",
                "..#++#+#.",
                ".#+++++#.",
                ".#++#++#.",
                "#++#.#++#",
                "#++#.#++#",
                ".#######.");
        g("quicken",                  // chevrons
                "#...#....",
                ".#...#...",
                "..#...#..",
                "...#...#.",
                "....#...#",
                "...#...#.",
                "..#...#..",
                ".#...#...",
                "#...#....");
        g("mend",                     // a cross
                "...###...",
                "...#+#...",
                "...#+#...",
                "####+####",
                "#+++++++#",
                "####+####",
                "...#+#...",
                "...#+#...",
                "...###...");
        g("spite",                    // a thorn burst
                "....#....",
                "....#....",
                "#..###..#",
                ".#.#+#.#.",
                "..##+##..",
                ".#.#+#.#.",
                "#..###..#",
                "....#....",
                "....#....");
        g("thirst",                   // a goblet
                "#########",
                "#+++++++#",
                ".#+++++#.",
                "..#+++#..",
                "...###...",
                "....#....",
                "....#....",
                "..#####..",
                ".........");
        g("keen",                     // an eye
                ".........",
                "..#####..",
                ".#.....#.",
                "#..###..#",
                "#..#+#..#",
                "#..###..#",
                ".#.....#.",
                "..#####..",
                ".........");
        g("shell",                    // a shell's plates
                "...###...",
                "..#+#+#..",
                ".#+#+#+#.",
                "#++###++#",
                "#+#+++#+#",
                "#++###++#",
                ".#+#+#+#.",
                "..#+#+#..",
                "...###...");
        g("poise",                    // a standing stone
                "....#....",
                "...#+#...",
                "...#+#...",
                "..#+++#..",
                "..#+++#..",
                ".#+++++#.",
                ".#+++++#.",
                "#########",
                "#########");
        g("radiance",                 // a sun
                "#...#...#",
                ".#..#..#.",
                "..#####..",
                "..#+++#..",
                "###+++###",
                "..#+++#..",
                "..#####..",
                ".#..#..#.",
                "#...#...#");
        // --- relic payoffs and states ------------------------------------------------------------
        g("cascade",                  // waves
                ".........",
                ".##...##.",
                "#++#.#++#",
                "....#....",
                ".........",
                ".##...##.",
                "#++#.#++#",
                "....#....",
                ".........");
        g("prison",                   // a snowflake
                "....#....",
                ".#..#..#.",
                "..#.#.#..",
                "...###...",
                "#########",
                "...###...",
                "..#.#.#..",
                ".#..#..#.",
                "....#....");
        g("rupture",                  // a burst
                "#...#...#",
                ".#.....#.",
                "...###...",
                "..#+++#..",
                "#.#+++#.#",
                "..#+++#..",
                "...###...",
                ".#.....#.",
                "#...#...#");
        g("sunder",                   // broken plate
                ".###.###.",
                ".#+#.#+#.",
                ".#+#.#+#.",
                ".#++#++#.",
                ".#+#.++#.",
                "..#+#+#..",
                "..#++.#..",
                "...#+#...",
                "....#....");
        g("dot",                      // embers
                "....#....",
                "...#+....",
                "...#+#...",
                "..#++#...",
                "..#+++#..",
                ".#++#++#.",
                ".#+#.#+#.",
                ".#++.++#.",
                "..#####..");
        // --- vows (rf119): the two rewards no stack effect already draws ------------------------------
        g("thrift_coin",              // a coin
                "..#####..",
                ".#+++++#.",
                "#++###++#",
                "#+#+++++#",
                "#+#+++++#",
                "#+#+++++#",
                "#++###++#",
                ".#+++++#.",
                "..#####..");
        g("celerity_clock",           // a clock face, its hand swept forward
                "..#####..",
                ".#+++++#.",
                "#+++#+++#",
                "#+++#+++#",
                "#+++##++#",
                "#++++++##",
                "#+++++++#",
                ".#+++++#.",
                "..#####..");
        g("stacks",                   // anything else: three bars
                ".........",
                ".#######.",
                ".#+++++#.",
                ".#######.",
                ".........",
                ".#######.",
                ".#+++++#.",
                ".#######.",
                ".........");
    }

    /** Glyph ids that aren't stack effects (states, payoffs and the fallback). */
    public static final Set<String> STATES = Set.of("cascade", "prison", "rupture", "sunder", "dot", "stacks", "thrift_coin",
            "celerity_clock");

    /**
     * Brands and vows (rf119) borrow the glyph of the stack effect they echo: a hobbling brand the slow
     * hourglass, a vow of might fervor's flame.
     */
    private static final Map<String, String> ALIAS = Map.of("exposed", "expose", "hobbled", "slow", "sapped", "weaken",
            "blighted", "sour", "might", "fervor", "aegis", "ward", "swiftness", "quicken", "vigour", "mend",
            "thrift", "thrift_coin", "celerity", "celerity_clock");

    /** The glyph for {@code id}, or the three bars for anything unknown (a datapack's payoff). */
    public static String[] glyph(String id) {
        String[] g = GLYPHS.get(ALIAS.getOrDefault(id, id));
        return g != null ? g : GLYPHS.get("stacks");
    }

    public static boolean has(String id) {
        return GLYPHS.containsKey(ALIAS.getOrDefault(id, id));
    }

    public static Set<String> ids() {
        return GLYPHS.keySet();
    }
}
