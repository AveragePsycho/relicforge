package com.jams.relicforge.core;

import com.jams.relicforge.core.form.ArcBody;
import com.jams.relicforge.core.form.BodyFrame;
import com.jams.relicforge.core.form.FormBody;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.form.MeshSink;
import com.jams.relicforge.core.form.VeilForm;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The intangible forms (rf87): which form an element takes, what hurts it, and that every body behaves. */
class VeilFormTest {

    @Test
    void everyElementPicksAForm() {
        for (String e : List.of("water", "fire", "ice", "earth", "corrosive", "force", "psychic", "lightning", "blood", "void",
                "spatial", "necrotic")) {
            assertNotNull(VeilForm.of(e), e);
        }
        assertEquals(VeilForm.SHADE, VeilForm.of("void"));
        assertEquals(VeilForm.GASEOUS, VeilForm.of("fire"));
        assertEquals(VeilForm.LIGHTNING, VeilForm.of("lightning"));
        assertEquals(VeilForm.THOUGHT, VeilForm.of("psychic"));
        assertEquals(VeilForm.SHADE, VeilForm.of(List.of()), "no element: a shade");
        assertEquals(VeilForm.LIGHTNING, VeilForm.of(List.of("lightning", "void")), "the first element decides");
    }

    @Test
    void onlyTheBaneGetsThrough() {
        for (VeilForm f : VeilForm.ALL) {
            assertFalse(f.hurtBy(""), f + " stops plain blows");
            assertEquals(1, f.bane.size());
            for (String b : f.bane) {
                assertTrue(f.hurtBy(b));
                // Only a mind reads a mind: the thought form is the one form its own element can touch.
                if (f != VeilForm.THOUGHT) assertFalse(f.elements.contains(b), f + " isn't its own bane");
            }
        }
        assertTrue(VeilForm.SHADE.hurtBy("fire"));
        assertTrue(VeilForm.GASEOUS.hurtBy("force"));
        assertTrue(VeilForm.LIGHTNING.hurtBy("water"));
        assertTrue(VeilForm.THOUGHT.hurtBy("psychic"));
    }

    @Test
    void aFormIsAParryNeverAState() {
        int last = 0;
        for (Rarity r : Rarity.values()) {
            assertTrue(VeilForm.parryTicks(r) > last, "longer at higher rarity");
            last = VeilForm.parryTicks(r);
            assertTrue(last <= 70, "3.5 seconds at most");
            assertTrue(VeilForm.PARRY_COOLDOWN >= 2 * last, "never immune for more than a third of the time");
        }
    }

    @Test
    void gasFitsAOneBlockGap() {
        assertTrue(VeilForm.GASEOUS.height < 1 && VeilForm.GASEOUS.width < 1);
        assertTrue(VeilForm.GASEOUS.eyeHeight < VeilForm.GASEOUS.height);
    }

    /** Counts what a body draws and checks every point is a real number above the floor. */
    private static final class Count implements MeshSink {
        int quads, glows, puffs;
        double lowest = Double.MAX_VALUE;

        void see(double[]... ps) {
            for (double[] p : ps) {
                for (double c : p) assertTrue(Double.isFinite(c));
                lowest = Math.min(lowest, p[1]);
            }
        }

        public void quad(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
            see(a, b, c, d);
            quads++;
        }

        public void glow(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
            see(a, b, c, d);
            glows++;
        }

        public void puff(double[] c, double r, int rgb, float alpha) {
            see(c);
            puffs++;
        }
    }

    @Test
    void everyBodyFollowsAWalkAndComesApart() {
        FormWorld floor = FormWorld.FLAT;
        for (VeilForm f : VeilForm.ALL) {
            String element = f.elements.iterator().next();
            FormBody body = FormBody.of(f, element, 42, 0x8844CC, 0x331155, 0xEEDDFF);
            double x = 0;
            for (int t = 0; t < 200; t++) {
                x += t < 120 ? 0.15 : 0;
                double lift = f == VeilForm.THOUGHT ? VeilForm.HOVER_HEIGHT : 0;
                body.tick(new BodyFrame(x, lift, 0, -90, -90, 0, t * 0.5, t < 120 ? 1 : 0, 1, false), floor);
                if (t == 150) body.impulse(new double[]{x + 0.3, 1, 0}, 1);
                if (f == VeilForm.LIGHTNING && t == 60) ((ArcBody) body).zip(new double[]{x, 0.9, 0}, new double[]{x + 3, 0.9, 0}, floor);
            }
            Count c = new Count();
            body.draw(c, 0.5);
            assertTrue(c.quads + c.glows + c.puffs > 10, f + " draws something");
            assertTrue(c.lowest > -0.05, f + " stays above the floor: " + c.lowest);
            assertEquals(1.0, body.presence(), 1e-9);
            body.leave();
            for (int t = 0; t < 400 && !body.gone(); t++) body.tick(new BodyFrame(x, 0, 0, -90, -90, 0, 0, 0, 1, false), floor);
            assertTrue(body.gone(), f + " is gone in the end");
        }
    }

    @Test
    void shadeClothDrapesOverTheBodyNotThroughIt() {
        FormBody body = FormBody.of(VeilForm.SHADE, "void", 7, 0x333333, 0x111111, 0x888888);
        BodyFrame still = BodyFrame.standing(0, 0, 0, 0);
        for (int t = 0; t < 120; t++) body.tick(still, FormWorld.FLAT);
        List<double[]> inside = new ArrayList<>();
        body.draw(new MeshSink() {
            public void quad(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
                for (double[] p : new double[][]{a, b}) {
                    double r = Math.hypot(p[0], p[2]);
                    // Between hips and shoulders the column round the spine stays clear (ragged edges aside).
                    if (p[1] > 0.8 && p[1] < 1.3 && r < 0.08) inside.add(p);
                }
            }

            public void puff(double[] c, double r, int rgb, float alpha) {}
        }, 1);
        assertTrue(inside.isEmpty(), inside.size() + " cloth corners inside the body");
    }

    @Test
    void sameSeedSameBody() {
        for (VeilForm f : VeilForm.ALL) {
            String element = f.elements.iterator().next();
            FormBody a = FormBody.of(f, element, 5, 1, 2, 3), b = FormBody.of(f, element, 5, 1, 2, 3);
            BodyFrame still = BodyFrame.standing(0, 0, 0, 30);
            for (int t = 0; t < 40; t++) {
                a.tick(still, FormWorld.FLAT);
                b.tick(still, FormWorld.FLAT);
            }
            Count ca = new Count(), cb = new Count();
            a.draw(ca, 1);
            b.draw(cb, 1);
            assertEquals(ca.quads, cb.quads, f.toString());
            assertEquals(ca.lowest, cb.lowest, 1e-12, f.toString());
        }
    }
}
