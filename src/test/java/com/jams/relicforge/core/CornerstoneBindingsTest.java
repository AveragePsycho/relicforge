package com.jams.relicforge.core;

import com.jams.relicforge.core.arcana.ArcanaRules;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.rite.AtlasRite;
import com.jams.relicforge.core.rite.ContagionRite;
import com.jams.relicforge.core.rite.DreamwalkerRite;
import com.jams.relicforge.core.rite.CovenantRite;
import com.jams.relicforge.core.rite.FortuneRite;
import com.jams.relicforge.core.rite.GroveRite;
import com.jams.relicforge.core.rite.LookingGlassRite;
import com.jams.relicforge.core.rite.MagnetismRite;
import com.jams.relicforge.core.rite.PrismRite;
import com.jams.relicforge.core.rite.FlashMarksRite;
import com.jams.relicforge.core.rite.MimicryRite;
import com.jams.relicforge.core.rite.NullspaceRite;
import com.jams.relicforge.core.rite.PatronRite;
import com.jams.relicforge.core.rite.PuppetryRite;
import com.jams.relicforge.core.rite.SealsRite;
import com.jams.relicforge.core.rite.SonanceRite;
import com.jams.relicforge.core.rite.UmbralRite;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The cornerstone rites' presses, side by side (polish/cornerstone-consistency.md): RiteTest's
 * everyFoldActionIsReachableFromWhereItMatters for each cornerstone whose bindings are pure. Every action a cornerstone
 * lists for a state can be reached from that state by a cast or a sneak-cast, with or without the relic's own sneak-cast
 * secondary beside it, and nothing it lists is left unbound. (Release, Swarm and Manifest have their own such tests.)
 */
class CornerstoneBindingsTest {

    private static final boolean[] TF = {false, true};

    /** Every boolean state of {@code n} flags. */
    private static List<boolean[]> states(int n) {
        List<boolean[]> out = new ArrayList<>();
        for (int bits = 0; bits < 1 << n; bits++) {
            boolean[] s = new boolean[n];
            for (int i = 0; i < n; i++) s[i] = (bits & (1 << i)) != 0;
            out.add(s);
        }
        return out;
    }

    private static Map<String, List<Action>> cases(int flags, Function<boolean[], List<Action>> actions) {
        Map<String, List<Action>> out = new LinkedHashMap<>();
        for (boolean[] s : states(flags)) out.put(java.util.Arrays.toString(s), actions.apply(s));
        return out;
    }

    private static Map<String, Map<String, List<Action>>> everyCornerstone() {
        Map<String, Map<String, List<Action>>> all = new LinkedHashMap<>();
        Map<String, List<Action>> mimicry = new LinkedHashMap<>();
        for (int readied = 0; readied <= 6; readied++) mimicry.put("readied " + readied, MimicryRite.actions(readied));
        all.put("mimicry", mimicry);
        all.put("puppetry", cases(2, s -> PuppetryRite.actions(s[0], s[1])));
        all.put("nullspace", cases(1, s -> NullspaceRite.actions(s[0])));
        all.put("patron", cases(2, s -> PatronRite.actions(s[0], s[1])));
        all.put("contagion", cases(2, s -> ContagionRite.actions(s[0], s[1])));
        all.put("umbral", cases(4, s -> UmbralRite.actions(new UmbralRite.Where(s[0], s[1], s[2], s[3]))));
        all.put("fortune", cases(1, s -> FortuneRite.actions(s[0])));
        all.put("sonance", cases(2, s -> SonanceRite.actions(s[0], s[1])));
        all.put("grove", cases(2, s -> GroveRite.actions(s[0], s[1])));
        all.put("looking_glass", cases(4, s -> LookingGlassRite.actions(new LookingGlassRite.Where(s[0], s[1], s[2], s[3]))));
        Map<String, List<Action>> arcana = new LinkedHashMap<>();
        for (boolean peek : TF) {
            for (int hand = 0; hand <= ArcanaRules.HAND; hand++) {
                arcana.put("hand " + hand + " peek " + peek, ArcanaRules.actions(hand, ArcanaRules.HAND, peek));
            }
        }
        all.put("arcana", arcana);
        all.put("atlas", cases(1, s -> AtlasRite.actions(s[0])));
        all.put("dreamwalker", cases(1, s -> DreamwalkerRite.actions(s[0])));
        all.put("seals", cases(1, s -> SealsRite.actions(s[0])));
        all.put("magnetism", cases(2, s -> MagnetismRite.actions(s[0], s[1])));
        all.put("prism", cases(2, s -> PrismRite.actions(s[0], s[1])));
        all.put("flash_marks", cases(0, s -> FlashMarksRite.actions()));
        all.put("hexcraft", cases(1, s -> com.jams.relicforge.core.rite.HexcraftRite.actions(s[0])));
        all.put("fateweaver", cases(1, s -> com.jams.relicforge.core.rite.FateweaverRite.actions(s[0])));
        all.put("clay_art", cases(2, s -> com.jams.relicforge.core.rite.ClayArtRite.actions(s[0], s[1])));
        all.put("cultivation", cases(1, s -> com.jams.relicforge.core.rite.CultivationRite.actions(s[0])));
        // The rf525 seven (polish P10). The Phoenix has no press: a fatal blow sets it off.
        all.put("ritualist", cases(2, s -> com.jams.relicforge.core.rite.RitualistRite.actions(s[0], s[1])));
        all.put("warband", cases(1, s -> com.jams.relicforge.core.rite.WarbandRite.actions(s[0])));
        all.put("ravenous", cases(1, s -> com.jams.relicforge.core.rite.RavenousRite.actions(s[0])));
        all.put("starchart", cases(2, s -> com.jams.relicforge.core.rite.StarchartRite.actions(s[0], s[1])));
        all.put("mindlink", cases(2, s -> com.jams.relicforge.core.rite.MindlinkRite.actions(s[0], s[1])));
        all.put("barrier", cases(1, s -> com.jams.relicforge.core.rite.BarrierRite.actions(s[0])));
        all.put("rigging", cases(3, s -> com.jams.relicforge.core.rite.RiggingRite.actions(s[0], s[1], s[2])));
        all.put("confiscation", cases(4, s -> com.jams.relicforge.core.rite.ConfiscationRite.actions(s[0], s[1], s[2], s[3])));
        all.put("ballast", cases(2, s -> com.jams.relicforge.core.rite.BallastRite.actions(s[0], s[1])));
        all.put("refile", cases(3, s -> com.jams.relicforge.core.rite.RefileRite.actions(s[0], s[1], s[2])));
        all.put("ablative", cases(3, s -> com.jams.relicforge.core.rite.AblativeRite.actions(s[0], s[1], s[2])));
        all.put("cradle", cases(2, s -> com.jams.relicforge.core.rite.CradleRite.actions(s[0], s[1])));
        all.put("pipework", cases(3, s -> com.jams.relicforge.core.rite.PipeworkRite.actions(s[0], s[1], s[2])));
        return all;
    }

    /**
     * Cornerstones whose presses are checked elsewhere (the fold, Release, Swarm, Manifest, Covenant, Transmutation and
     * Hemomancy in their own tests; necromancy and the Exosuit press outside rite actions) or that have none (the Phoenix,
     * set off by a fatal blow).
     */
    private static final java.util.Set<String> ELSEWHERE = java.util.Set.of("pocket_realm", "necromancy", "manifest", "covenant", "exosuit",
            "hemomancy", "release", "swarm", "transmutation", "phoenix");

    /** Polish P10: a cornerstone added to core.rite.Rites shows up here (or is named in ELSEWHERE), so none drifts again. */
    @Test
    void everyCornerstoneIsHere() {
        java.util.Set<String> listed = everyCornerstone().keySet();
        List<String> missing = new ArrayList<>();
        for (String kind : com.jams.relicforge.core.rite.Rites.cornerstones()) {
            if (!listed.contains(kind) && !ELSEWHERE.contains(kind)) missing.add(kind);
        }
        assertEquals(List.of(), missing, "cornerstones without press rows");
    }

    @Test
    void everyCornerstoneActionIsReachableFromWhereItIsListed() {
        List<String> failures = new ArrayList<>();
        everyCornerstone().forEach((rite, byState) -> byState.forEach((state, acts) -> {
            for (boolean secondary : TF) {
                List<Action> with = new ArrayList<>(acts);
                if (secondary) with.add(Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
                CastBindings.Bindings b = CastBindings.assign(with);
                for (Action a : acts) {
                    // Sonance at full resonance: the world's note takes the sneak-cast and the ping keeps the cast, so the
                    // chord can't strike until the note is spent (pinned in sonanceShadowIsTheKnownOne; for Jams).
                    if (rite.equals("sonance") && a.id().equals(SonanceRite.STRIKE) && state.equals("[true, true]")) continue;
                    if (!b.reachable(a.id())) failures.add(rite + " " + state + (secondary ? " +secondary" : "") + ": " + a.id());
                }
            }
        }));
        assertEquals(List.of(), failures, "listed but unreachable");
    }

    @Test
    void aRelicsSecondaryKeepsTheSneakCastWhenTheRiteHasNoSneakMove() {
        everyCornerstone().forEach((rite, byState) -> byState.forEach((state, acts) -> {
            boolean wantsSneakOnly = acts.stream().anyMatch(a -> a.wants().equals(List.of(Input.SNEAK_CAST)));
            if (wantsSneakOnly) return;
            List<Action> with = new ArrayList<>(acts);
            with.add(Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
            String sneak = CastBindings.assign(with).idFor(Input.SNEAK_CAST);
            // A rite action that takes either press may still fill the sneak-cast when the cast is taken; otherwise it's the secondary's.
            boolean either = acts.stream().anyMatch(a -> a.wants().contains(Input.SNEAK_CAST));
            if (!either) assertEquals(CastBindings.SECONDARY, sneak, rite + " " + state);
        }));
    }

    /** Sonance: with a chord set and the world's note ready, cast pings and sneak-cast sounds the note; strike waits. */
    @Test
    void sonanceShadowIsTheKnownOne() {
        CastBindings.Bindings b = CastBindings.assign(SonanceRite.actions(true, true));
        assertEquals(SonanceRite.PING, b.idFor(Input.CAST));
        assertEquals(SonanceRite.WORLD, b.idFor(Input.SNEAK_CAST));
        assertEquals(SonanceRite.STRIKE, CastBindings.assign(SonanceRite.actions(true, false)).idFor(Input.SNEAK_CAST));
    }

    /**
     * Covenant shadows on purpose: looking at a creature makes sneak-cast a challenge, and at Mythic, with room to call
     * another spirit, the mantle takes the sneak-cast over the recall (cast calls, so recall waits until every spirit
     * allowed is out). Pinned here so a change is a decision (polish/cornerstone-consistency.md lists it for Jams).
     */
    @Test
    void covenantShadowsAreTheKnownOnes() {
        for (boolean[] s : states(4)) {
            boolean out = s[0], more = s[1], aimed = s[2], mantle = s[3];
            List<Action> acts = CovenantRite.actions(out, more, aimed, mantle);
            CastBindings.Bindings b = CastBindings.assign(acts);
            String state = java.util.Arrays.toString(s);
            if (aimed) assertEquals(CovenantRite.CHALLENGE, b.idFor(Input.SNEAK_CAST), state);
            if (more) assertEquals(CovenantRite.CALL, b.idFor(Input.CAST), state);
            for (Action a : acts) {
                boolean known = (a.id().equals(CovenantRite.MANTLE) && aimed)
                        || (a.id().equals(CovenantRite.RECALL) && more && (aimed || mantle));
                assertTrue(known || b.reachable(a.id()), a.id() + " unreachable at " + state);
            }
            // With nothing to call, recall is always on a press.
            if (out && !more) assertTrue(b.reachable(CovenantRite.RECALL), state);
        }
    }
}
