package com.jams.relicforge.core.assembly;

/**
 * Assemblies step 4: how a built Lockwork piece fires, from its compiled {@link Profile} and its {@link GunState}. Pure
 * rules (the server rolls the dice and passes them in), so the client and the tests agree with the server.
 *
 * <p>Controls (Q24 A): hold right mouse to aim, left mouse fires (held for automatic and rotary locks), R reloads,
 * B steps the fire selector, Shift + right mouse racks a bolt or clears a jam. Nothing here is ever told to the player in
 * words: a jam is a dead click and a bolt sitting back, heat is the barrel's glow.
 */
public final class GunRules {
    private GunRules() {}

    public enum Outcome {
        /** A shot left the barrel. */
        FIRED,
        /** Not yet: between shots, mid-reload, a burst's gap, a rotary spinning up. */
        WAIT,
        /** A dry click: the feed is empty. */
        EMPTY,
        /** A dead click: jammed until it's cleared. */
        JAMMED,
        /** A bolt or pump wants racking first. */
        RACK,
        /** The round didn't go off; the lock jammed on it (strain over budget). */
        MISFIRE,
        /** Far over its strain budget, the frame cracked on the shot (a hard hit to its durability, and a jam). */
        CRACKED,
        /** Missing a part it needs to fire at all. */
        NOT_READY
    }

    /** Ticks between bursts' shots. */
    public static final int BURST_GAP = 2;
    /** Ticks a rack or a jam's clearing takes when the lock names none. */
    public static final int RACK = 12;
    /** Heat at which a shot jams the lock (unless it's jam-free). */
    public static final double OVERHEAT = 1.0;

    /** The mode the selector is on. */
    public static FireMode mode(Profile p, GunState s) {
        FireMode[] m = p.mode.selectable();
        return m[Math.floorMod(s.selector, m.length)];
    }

    /** Steps the selector; true if it moved (a lock with one mode has nothing to select). */
    public static boolean select(Profile p, GunState s) {
        if (p.mode.selectable().length < 2) return false;
        s.selector = Math.floorMod(s.selector + 1, p.mode.selectable().length);
        s.burst = 0;
        return true;
    }

    /** Ticks between shots (or bursts) at the lock's rate, in shots (or bursts) a second. */
    public static int interval(Profile p) {
        double rate = Math.max(0.1, p.get("rate", 4));
        return Math.max(1, (int) Math.round(20 / rate));
    }

    /** Whether the trigger asks for a shot this tick: {@code pressed} just went down, {@code held} is down. */
    public static boolean wants(Profile p, GunState s, boolean pressed, boolean held) {
        return switch (mode(p, s)) {
            case AUTO, HELD -> held;
            case ROTARY -> held && s.spin >= p.getInt("spin");
            case BURST -> pressed || s.burst > 0;
            default -> pressed;
        };
    }

    /** A tick with the trigger {@code held}: a rotary spins up while held, and down twice as fast when let go. */
    public static void spin(Profile p, GunState s, boolean held) {
        if (mode(p, s) != FireMode.ROTARY) {
            s.spin = 0;
            return;
        }
        int max = Math.max(1, p.getInt("spin"));
        s.spin = held ? Math.min(max, s.spin + 1) : Math.max(0, s.spin - 2);
    }

    /**
     * Tries a shot at {@code now}. {@code misfireRoll} and {@code crackRoll} are uniform 0..1 draws. On {@link Outcome#FIRED}
     * the state has spent a round and taken the heat; the caller fires {@code pellets} rays.
     */
    public static Outcome fire(Profile p, GunState s, long now, double misfireRoll, double crackRoll) {
        if (!p.ready()) return Outcome.NOT_READY;
        if (s.reloading(now) || now < s.next) return Outcome.WAIT;
        if (s.jammed) return Outcome.JAMMED;
        FireMode m = mode(p, s);
        if ((m == FireMode.BOLT || m == FireMode.PUMP) && !s.chambered) return Outcome.RACK;
        if (s.rounds <= 0) {
            s.burst = 0;
            return Outcome.EMPTY;
        }
        if (misfireRoll < p.get("misfire")) {
            s.rounds--;
            s.jammed = true;
            s.burst = 0;
            return Outcome.MISFIRE;
        }
        if (crackRoll < p.get("crack")) {
            s.jammed = true;
            s.burst = 0;
            return Outcome.CRACKED;
        }
        s.rounds--;
        double h = s.heat(now, p.get("cool", AssemblyCompiler.COOL)) + p.get("heat", 0.05);
        s.setHeat(h, now);
        if (h >= OVERHEAT && !p.is("jam_free")) s.jammed = true; // the round goes, the lock seizes behind it
        int gap = interval(p);
        switch (m) {
            case BOLT -> s.chambered = false;
            case PUMP -> gap = Math.max(gap, p.getInt("rack") > 0 ? p.getInt("rack") : RACK); // works itself after a pause
            case BURST -> {
                if (s.burst <= 0) s.burst = Math.max(1, p.getInt("burst")) - 1;
                else s.burst--;
                if (s.burst > 0) gap = BURST_GAP;
            }
            default -> {
            }
        }
        s.next = now + gap;
        return Outcome.FIRED;
    }

    /** Shift + right mouse: racks a bolt or pump, or clears a jam (the stuck round is thrown out). False if nothing to do. */
    public static boolean rack(Profile p, GunState s, long now) {
        if (s.reloading(now)) return false;
        int t = p.getInt("rack") > 0 ? p.getInt("rack") : RACK;
        if (s.jammed) {
            s.jammed = false;
            if (s.rounds > 0) s.rounds--;
            s.chambered = true;
            s.next = Math.max(s.next, now + t);
            // a jam from heat stays hot: clearing it doesn't cool the barrel
            return true;
        }
        FireMode m = mode(p, s);
        if ((m == FireMode.BOLT || m == FireMode.PUMP) && !s.chambered) {
            s.chambered = true;
            s.next = Math.max(s.next, now + t);
            return true;
        }
        return false;
    }

    /** Starts a reload if there's room in the feed; false if full or already reloading. */
    public static boolean startReload(Profile p, GunState s, long now) {
        if (s.reloading(now) || s.rounds >= capacity(p)) return false;
        s.reloadAt = now + reloadTicks(p);
        s.burst = 0;
        return true;
    }

    /**
     * Whether the feed is loaded a round at a time (a tube now; bolt actions and revolvers later, Jams 2026-12-10): each
     * round is its own short reload, and the trigger or reload key stops it between rounds.
     */
    public static boolean singles(Profile p) {
        return p.is("singles");
    }

    /** Ticks one reload takes: the whole feed, or for a feed loaded singly, one round of it. */
    public static int reloadTicks(Profile p) {
        int whole = Math.max(1, p.getInt("reload"));
        return singles(p) ? Math.max(6, whole / capacity(p)) : whole;
    }

    /** A reload stopped partway (Jams 2026-12-10): nothing more goes in, what's already in stays. */
    public static boolean cancelReload(GunState s, long now) {
        if (!s.reloading(now)) return false;
        s.reloadAt = 0;
        return true;
    }

    /** One round of a singly loaded feed is in; true if another follows (room left and a round to hand). */
    public static boolean loadedOne(Profile p, GunState s, String metal, boolean more, long now) {
        s.rounds = Math.min(capacity(p), s.rounds + 1);
        if (metal != null && !metal.isEmpty()) s.metal = metal;
        s.chambered = true;
        if (more && s.rounds < capacity(p)) {
            s.reloadAt = now + reloadTicks(p);
            return true;
        }
        s.reloadAt = 0;
        return false;
    }

    /** Whether a reload in hand has just finished (the caller fills the feed, then calls {@link #loaded}). */
    public static boolean reloadDone(GunState s, long now) {
        return s.reloadAt > 0 && now >= s.reloadAt;
    }

    /** A finished reload: {@code rounds} now in the feed, a round chambered. */
    public static void loaded(GunState s, int rounds, String metal) {
        s.rounds = rounds;
        s.metal = metal == null ? "" : metal;
        s.reloadAt = 0;
        s.chambered = true;
    }

    public static int capacity(Profile p) {
        return Math.max(1, p.getInt("capacity"));
    }

    /**
     * The cone a shot leaves in, in degrees (Jams 2026-12-10: little bloom; the miss comes from {@link #sway} instead): the
     * barrel's spread, tight aimed, a little wider on the move or as the barrel heats.
     */
    public static double spread(Profile p, GunState s, long now, boolean aiming, boolean moving, boolean crouched) {
        double base = p.get("spread", 2);
        double d = base * (aiming ? 0.12 : 0.5);
        if (moving) d *= p.hands == Hands.HIP ? 1.1 : 1.2;
        if (crouched) d *= 0.9;
        d += 0.8 * Math.min(1, s.heat(now, p.get("cool", AssemblyCompiler.COOL)));
        return d;
    }

    /**
     * Where the barrel has drifted from the look, in degrees {yaw, pitch}, at {@code ticks} (game time, fractional on the
     * client): a slow loop as the holder breathes, wider at the hip, on the move and for a loose build ("sway"), narrow
     * aimed and crouched. Shots leave along it, and the held gun, the sights and a scope's picture show it, so it's read
     * and corrected by eye (Insurgency: Sandstorm, per Jams) rather than rolled away as bloom. {@code seed} keeps two
     * shooters out of step.
     */
    public static double[] sway(Profile p, long seed, double ticks, boolean aiming, boolean moving, boolean crouched) {
        return sway(p, seed, ticks, aiming, moving, crouched, 0);
    }

    /**
     * As above with {@code heat} (0..1, the barrel's heat from sustained fire): Jams 2026-12-10 wanted more drift at rest
     * and growing the longer a gun is fired, and less of it from walking.
     */
    public static double[] sway(Profile p, long seed, double ticks, boolean aiming, boolean moving, boolean crouched, double heat) {
        double a = p.get("sway", 1) * (aiming ? 0.75 : 1.9);
        if (p.hands == Hands.ONE) a *= 1.3;
        if (p.hands == Hands.HIP) a *= aiming ? 2.0 : 1.2;
        a *= 1 + 1.6 * Math.max(0, Math.min(1, heat));
        if (moving) a *= 1.08; // Jams 2026-12-10: walking barely adds (twice cut)
        if (crouched) a *= 0.6;
        double ph = (seed % 1000) * 0.0137;
        double t = ticks / 20.0 + ph;
        // sustained fire adds a quicker shake on top (a fixed frequency: scaling the loop's own frequency by heat made the
        // phase leap whenever heat changed, the jerk Jams saw at high sway)
        double h = Math.max(0, Math.min(1, heat));
        double yaw = a * (0.7 * Math.sin(t * 0.9) + 0.3 * Math.sin(t * 2.3 + 1.0) + 0.12 * h * Math.sin(t * 6.1 + ph));
        double pitch = a * 0.75 * (0.7 * Math.sin(t * 1.3 + 2.0) + 0.3 * Math.sin(t * 3.1 + ph) + 0.12 * h * Math.sin(t * 5.3 + 2.4));
        if (moving) pitch += a * 0.025 * Math.sin(t * 9.0); // the step's bob, barely
        return new double[]{yaw, pitch};
    }

    /** The barrel's heat as sway reads it, 0..1. */
    public static double swayHeat(Profile p, GunState s, long now) {
        return Math.max(0, Math.min(1, s.heat(now, p.get("cool", AssemblyCompiler.COOL))));
    }

    /**
     * How far a shot throws the muzzle up, in degrees: the build's recoil, halved braced or crouched; a heavy frame kicks
     * twice as hard unless it's braced or the shooter is crouched.
     */
    public static double kick(Profile p, boolean crouched) {
        double k = 1.6 * p.get("recoil", 1);
        boolean braced = p.is("braced");
        if (p.is("kick") && !braced && !crouched) k *= 2;
        else if (braced || crouched) k *= 0.6;
        return k;
    }
}
