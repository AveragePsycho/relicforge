package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.ArtMotion.Phase;
import com.jams.relicforge.core.martial.ArtMotion.Pose;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.martial.WeaponClass;

import java.util.ArrayList;
import java.util.List;

/**
 * The martial arts, played one after another by a smith beside a training dummy: the same keyframes the game poses
 * the body with ({@link ArtMotion}), seen three-quarters on, the weapon's point leaving its trail through every cut.
 * Beside it, the art's name, its rank, how its key works and what it does.
 */
public final class MartialDemo extends Anim {
    private static final float S = 30f;
    private static final float TRAIL = 5f;
    private static final int TRAIL_COLOUR = 0xFFFFD08A, BODY = 0xFF3FA9B5, SKIN = 0xFFC69680, LEGS = 0xFF3A3A8A, BLADE = 0xFFD8D8E8;

    /** One step of an art's demonstration: a phase played for so many ticks. */
    private record Step(Phase phase, int ticks) {}

    private record Act(MartialArt art, List<Step> steps, int length) {}

    private final List<Act> acts = new ArrayList<>();
    private final int total;

    public MartialDemo() {
        int t = 0;
        for (MartialArt a : MartialArt.values()) {
            if (a.bloom()) continue;
            List<Step> steps = steps(a);
            int len = 0;
            for (Step s : steps) len += s.ticks;
            acts.add(new Act(a, steps, len));
            t += len;
        }
        total = t;
    }

    private static List<Step> steps(MartialArt a) {
        int strike = (int) Math.ceil(ArtMotion.of(a, Phase.STRIKE, MartialRules.FLURRY_HITS, false).duration()) + 14;
        return switch (a) {
            case HEAVY_BLOW, SEVERANCE -> List.of(new Step(Phase.DRAW, 24), new Step(Phase.STRIKE, strike));
            case WHIRLWIND -> List.of(new Step(Phase.STRIKE, 40));
            case IMPALE -> List.of(new Step(Phase.DRAW, 10), new Step(Phase.STRIKE, strike));
            case GRAB -> List.of(new Step(Phase.HOLD, 24), new Step(Phase.FOLLOW, 24));
            case LEAP_SLAM -> List.of(new Step(Phase.DRAW, 14), new Step(Phase.FOLLOW, 30));
            case LAUNCHER, REND, RIPOSTE -> List.of(new Step(Phase.STRIKE, Math.min(strike, 22)), new Step(Phase.FOLLOW, 24));
            case WEAPON_THROW -> List.of(new Step(Phase.STRIKE, 24), new Step(Phase.FOLLOW, 20));
            case BLADE_DANCE -> List.of(new Step(Phase.STRIKE, 28));
            default -> List.of(new Step(Phase.STRIKE, strike));
        };
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float now = time(partial) % total;
        Act act = acts.get(0);
        float into = now;
        for (Act a : acts) {
            if (into < a.length) {
                act = a;
                break;
            }
            into -= a.length;
        }
        Step step = act.steps.get(0);
        float at = into;
        for (Step s : act.steps) {
            if (at < s.ticks) {
                step = s;
                break;
            }
            at -= s.ticks;
        }
        WeaponClass weapon = act.art.affinity.isEmpty() ? WeaponClass.BLADE : act.art.affinity.iterator().next();
        boolean two = switch (weapon) {
            case GREATSWORD, BATTLEAXE, HAMMER, POLEARM, SCYTHE, STAFF -> true;
            default -> false;
        };
        ArtMotion motion = ArtMotion.of(act.art, step.phase, MartialRules.FLURRY_HITS, two);

        int ground = y + h - 12, cx = x + 52;
        c.fill(x + 2, ground, x + 150, ground + 2, Draw.FRAME);
        for (int i = 0; i < 6; i++) c.fill(x + 8 + i * 24, ground + 2, x + 20 + i * 24, ground + 3, 0x603A3150);

        // The dummy: it jolts while a blow is landing.
        boolean landing = motion.cutting(at);
        int jolt = landing ? 3 : 0, dx = cx + 66 + jolt;
        c.fill(dx - 1, ground - 40, dx + 1, ground, 0xFF7A5A3A);
        c.fill(dx - 6, ground - 34, dx + 6, ground - 14, landing ? 0xFFE8C88A : 0xFFB89A5A);
        c.fill(dx - 4, ground - 44, dx + 4, ground - 35, 0xFFB89A5A);
        c.fill(dx - 9, ground - 30, dx + 9, ground - 28, 0xFF7A5A3A);

        Pose p = motion.pose(at);
        double length = Math.max(0.35, weapon.length);

        // The trail: where the point has been through the last few ticks of cutting.
        double[] last = null;
        for (float s = Math.max(0, at - TRAIL); s <= at + 1e-3f; s += 0.25f) {
            if (!motion.cutting(s)) {
                last = null;
                continue;
            }
            Pose ps = motion.pose(s);
            double[] wp = ArtMotion.weapon(ps, length, false);
            double[] tip = screen(ps, wp[3], wp[4], wp[5], cx, ground);
            double[] mid = screen(ps, wp[0] + (wp[3] - wp[0]) * 0.4, wp[1] + (wp[4] - wp[1]) * 0.4, wp[2] + (wp[5] - wp[2]) * 0.4, cx, ground);
            double fade = 1 - (at - s) / TRAIL;
            if (last != null && inside(tip, x, y, w, h) && inside(last, x, y, w, h)) {
                Draw.line(c, last[0], last[1], tip[0], tip[1], Draw.alpha(TRAIL_COLOUR, 0.9 * fade), 2);
                if (inside(mid, x, y, w, h)) Draw.line(c, mid[0], mid[1], tip[0], tip[1], Draw.alpha(TRAIL_COLOUR, 0.25 * fade), 1);
            }
            last = tip;
        }

        // The body, back to front: far arm, legs, torso, head, near arm and the weapon.
        double[] wr = ArtMotion.weapon(p, length, false), wl = ArtMotion.weapon(p, 0.2, true);
        double crouch = p.crouch() / 16.0;
        double[] shoulderL = turned(p, 0.3125, 1.375 - crouch, 0), shoulderR = turned(p, -0.3125, 1.375 - crouch, 0);
        double[] hipL = {0.12, 0.75 - crouch, 0}, hipR = {-0.12, 0.75 - crouch, 0};
        double kick = Math.toRadians(p.kick());
        double[] footR = {-0.12, 0.75 - crouch - 0.75 * Math.cos(kick), 0.75 * Math.sin(kick)};
        double[] footL = {0.12, 0, 0};
        limb(c, p, shoulderL, new double[]{wl[0], wl[1], wl[2]}, cx, ground, SKIN, 3, x, y, w, h);
        limb(c, p, hipL, footL, cx, ground, LEGS, 3, x, y, w, h);
        limb(c, p, hipR, footR, cx, ground, LEGS, 3, x, y, w, h);
        limb(c, p, new double[]{0, 0.75 - crouch, 0}, new double[]{0, 1.4 - crouch, 0}, cx, ground, BODY, 6, x, y, w, h);
        double[] head = screen(p, 0, 1.72 - crouch, 0, cx, ground);
        if (inside(head, x, y, w, h)) {
            c.fill((int) head[0] - 4, (int) head[1] - 5, (int) head[0] + 4, (int) head[1] + 4, SKIN);
            c.fill((int) head[0] - 4, (int) head[1] - 5, (int) head[0] + 4, (int) head[1] - 3, 0xFF4A2E1A);
        }
        limb(c, p, shoulderR, new double[]{wr[0], wr[1], wr[2]}, cx, ground, SKIN, 3, x, y, w, h);
        if (weapon != WeaponClass.FISTS) limb(c, p, new double[]{wr[0], wr[1], wr[2]}, new double[]{wr[3], wr[4], wr[5]}, cx, ground, BLADE, 2, x, y, w, h);

        // The art, beside it.
        int tx = x + 156, tw = w - 160;
        MartialArt a = act.art;
        c.text("relicforge.delivery." + a.id, tx, y + 6, Draw.TEXT);
        Draw.rankChip(c, a.minRarity.ordinal(), tx + 4 + c.width("rarity.relicforge." + Draw.RANKS[a.minRarity.ordinal()]) / 2, y + 20);
        String mode = "guide.relicforge.ui.martial." + a.mode.name().toLowerCase(java.util.Locale.ROOT);
        c.text(mode, tx, y + 36, Draw.EMBER);
        c.paragraph("tooltip.relicforge.delivery_hint." + a.id, tx, y + 50, tw, Draw.MUTED);
    }

    /** A body point turned with the torso's twist, as ArtMotion turns the shoulders. */
    private static double[] turned(Pose p, double bx, double by, double bz) {
        double a = Math.toRadians(-p.twist()), co = Math.cos(a), si = Math.sin(a);
        return new double[]{bx * co + bz * si, by, -bx * si + bz * co};
    }

    private static void limb(Canvas c, Pose p, double[] from, double[] to, int cx, int ground, int colour, int width,
                             int x, int y, int w, int h) {
        double[] a = screen(p, from[0], from[1], from[2], cx, ground), b = screen(p, to[0], to[1], to[2], cx, ground);
        if (inside(a, x, y, w, h) && inside(b, x, y, w, h)) Draw.line(c, a[0], a[1], b[0], b[1], colour, width);
    }

    /** The body's own frame (x left, y up, z forward) through the lean and spin, onto the page, seen from the right. */
    private static double[] screen(Pose p, double bx, double by, double bz, int cx, int ground) {
        double lean = Math.toRadians(p.lean()), hip = 0.75;
        double dy = by - hip, z = bz * Math.cos(lean) + dy * Math.sin(lean), yy = hip + dy * Math.cos(lean) - bz * Math.sin(lean);
        double[] wpt = ArtMotion.toWorld(bx, yy, z, p.spin());
        // Facing right (+z to the right); the body's right side (-x) is towards us, so it sits a little lower.
        return new double[]{cx + wpt[2] * S + wpt[0] * S * 0.35, ground - wpt[1] * S - wpt[0] * S * 0.2};
    }

    private static boolean inside(double[] pt, int x, int y, int w, int h) {
        return pt[0] >= x + 3 && pt[0] < x + 150 && pt[1] >= y + 3 && pt[1] < y + h - 3;
    }
}
