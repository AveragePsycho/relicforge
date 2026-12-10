package com.jams.relicforge.core;

import com.jams.relicforge.core.assembly.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Assemblies step 4: a Lockwork build's firing rules (selector, rates, bursts, racking, heat, jams, reloads). */
class GunRulesTest {
    static Profile build(String lock, String feed) {
        return AssemblyCompiler.compile(AssembliesCoreTest.gun(FrameSize.STANDARD, lock, "standard", feed, "plain", null, null, null));
    }

    static GunState loaded(Profile p) {
        GunState s = new GunState();
        GunRules.loaded(s, GunRules.capacity(p), "iron");
        return s;
    }

    @Test
    void aSemiLockFiresOncePerPressAtItsRate() {
        Profile p = build("semi", "box");
        GunState s = loaded(p);
        assertEquals(GunRules.Outcome.FIRED, GunRules.fire(p, s, 100, 1, 1));
        assertEquals(GunRules.capacity(p) - 1, s.rounds);
        assertEquals(GunRules.Outcome.WAIT, GunRules.fire(p, s, 101, 1, 1), "between shots");
        assertEquals(GunRules.Outcome.FIRED, GunRules.fire(p, s, 100 + GunRules.interval(p), 1, 1));
        assertTrue(GunRules.wants(p, s, true, true));
        assertFalse(GunRules.wants(p, s, false, true), "holding a semi trigger doesn't keep firing");
    }

    @Test
    void anAutoLockFiresWhileHeldAndItsSelectorStepsToBurstAndSingle() {
        Profile p = build("auto", "box");
        GunState s = loaded(p);
        assertEquals(FireMode.AUTO, GunRules.mode(p, s));
        assertTrue(GunRules.wants(p, s, false, true));
        assertTrue(GunRules.select(p, s));
        assertEquals(FireMode.BURST, GunRules.mode(p, s));
        assertTrue(GunRules.select(p, s));
        assertEquals(FireMode.SEMI, GunRules.mode(p, s));
        assertTrue(GunRules.select(p, s));
        assertEquals(FireMode.AUTO, GunRules.mode(p, s));
        assertFalse(GunRules.select(build("semi", "box"), new GunState()), "one mode, nothing to select");
    }

    @Test
    void aBurstFiresItsShotsCloseTogetherThenWaits() {
        Profile p = build("burst", "box");
        GunState s = loaded(p);
        long t = 10;
        int fired = 0;
        for (int i = 0; i < 20; i++, t++) {
            if (GunRules.wants(p, s, i == 0, false) && GunRules.fire(p, s, t, 1, 1) == GunRules.Outcome.FIRED) fired++;
        }
        assertEquals(p.getInt("burst"), fired);
    }

    @Test
    void aBoltWantsRackingAfterEveryShot() {
        Profile p = build("bolt", "box");
        GunState s = loaded(p);
        assertEquals(GunRules.Outcome.FIRED, GunRules.fire(p, s, 0, 1, 1));
        assertEquals(GunRules.Outcome.RACK, GunRules.fire(p, s, 200, 1, 1));
        assertTrue(GunRules.rack(p, s, 200));
        assertEquals(GunRules.Outcome.WAIT, GunRules.fire(p, s, 201, 1, 1), "racking takes a moment");
        assertEquals(GunRules.Outcome.FIRED, GunRules.fire(p, s, 400, 1, 1));
    }

    @Test
    void heatBuildsJamsTheLockAndCoolsOff() {
        Profile p = build("auto", "box");
        GunState s = loaded(p);
        s.rounds = 1000;
        long t = 0;
        while (!s.jammed && t < 2000) {
            GunRules.fire(p, s, t, 1, 1);
            t++;
        }
        assertTrue(s.jammed, "a held auto lock overheats");
        assertEquals(GunRules.Outcome.JAMMED, GunRules.fire(p, s, t + 50, 1, 1));
        assertTrue(GunRules.rack(p, s, t + 50));
        assertFalse(s.jammed);
        assertTrue(s.heat(t + 5000, p.get("cool")) < 1e-9, "it cools in time");
    }

    @Test
    void overStrainMisfiresAndJamsAndAnEmptyFeedClicks() {
        Profile p = build("semi", "box");
        p.set("misfire", 0.5);
        GunState s = loaded(p);
        assertEquals(GunRules.Outcome.MISFIRE, GunRules.fire(p, s, 0, 0.1, 1));
        assertTrue(s.jammed);
        GunState e = new GunState();
        assertEquals(GunRules.Outcome.EMPTY, GunRules.fire(build("semi", "box"), e, 0, 1, 1));
    }

    @Test
    void aReloadTakesItsTimeAndFillsTheFeed() {
        Profile p = build("semi", "box");
        GunState s = new GunState();
        assertTrue(GunRules.startReload(p, s, 0));
        assertFalse(GunRules.startReload(p, s, 1), "already reloading");
        assertEquals(GunRules.Outcome.WAIT, GunRules.fire(p, s, 1, 1, 1));
        assertFalse(GunRules.reloadDone(s, p.getInt("reload") - 1));
        assertTrue(GunRules.reloadDone(s, p.getInt("reload")));
        GunRules.loaded(s, GunRules.capacity(p), "gold");
        assertEquals(GunRules.Outcome.FIRED, GunRules.fire(p, s, p.getInt("reload") + 1, 1, 1));
        assertFalse(GunRules.startReload(p, loaded(p), 0), "a full feed doesn't reload");
    }

    @Test
    void aimingTightensTheConeAndAHeavyFrameKicksUnlessBraced() {
        Profile p = build("semi", "box");
        GunState s = new GunState();
        assertTrue(GunRules.spread(p, s, 0, true, false, false) < GunRules.spread(p, s, 0, false, false, false));
        assertTrue(GunRules.spread(p, s, 0, false, true, false) > GunRules.spread(p, s, 0, false, false, false));
        Profile heavy = AssemblyCompiler.compile(AssembliesCoreTest.gun(FrameSize.HEAVY, "auto", "standard", "box", null, null, null, null));
        assertEquals(Hands.HIP, heavy.hands);
        assertTrue(GunRules.kick(heavy, false) > GunRules.kick(heavy, true) * 2);
    }

    @Test
    void swayIsBoundedAndNarrowsAimedAndCrouched() {
        Profile p = build("semi", "box");
        double hip = 0, aimed = 0, crouched = 0, moving = 0;
        for (int t = 0; t < 2000; t += 7) {
            hip = Math.max(hip, Math.abs(GunRules.sway(p, 42, t, false, false, false)[0]));
            aimed = Math.max(aimed, Math.abs(GunRules.sway(p, 42, t, true, false, false)[0]));
            crouched = Math.max(crouched, Math.abs(GunRules.sway(p, 42, t, true, false, true)[0]));
            moving = Math.max(moving, Math.abs(GunRules.sway(p, 42, t, true, true, false)[0]));
        }
        assertTrue(aimed < hip, "aiming steadies the barrel");
        assertTrue(crouched < aimed, "crouching steadies it more");
        assertTrue(moving > aimed, "walking shakes it");
        assertTrue(hip < 5, "never wild: " + hip);
        assertTrue(aimed > 0.05, "aimed still drifts");
    }

    @Test
    void theStateTravelsOnTheStack() {
        GunState s = new GunState();
        s.rounds = 7;
        s.setHeat(0.42, 99);
        s.jammed = true;
        s.chambered = false;
        s.selector = 2;
        s.spin = 5;
        s.next = 120;
        s.burst = 1;
        s.reloadAt = 140;
        s.metal = "gold";
        GunState d = GunState.decode(s.encode());
        assertEquals(s.encode(), d.encode());
        assertEquals(0, GunState.decode("nonsense").rounds);
    }
}
