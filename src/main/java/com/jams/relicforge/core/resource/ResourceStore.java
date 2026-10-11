package com.jams.relicforge.core.resource;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One player's data resources (rf238, {@link ResourceRules}): what each holds, how long since it last moved (for its
 * delay), and how long an overheated one stays locked. Keyed by {@link ResourceRules#key}: the resource's id, or its
 * id and a relic's seed for one each relic has. A key never touched holds its resource's start.
 */
public final class ResourceStore {
    private static final class Pool {
        double value;
        int idle;
        int locked;
        /** How much it held when the lock began, so it vents down evenly. */
        double ventFrom;

        Pool(double value) {
            this.value = value;
        }
    }

    private final Map<String, Pool> pools = new LinkedHashMap<>();

    private Pool pool(String key, ResourceSpec spec) {
        return pools.computeIfAbsent(key, k -> new Pool(spec.start()));
    }

    public double get(String key, ResourceSpec spec) {
        Pool p = pools.get(key);
        return p == null ? spec.start() : p.value;
    }

    /** Ticks it stays locked from overheating (0: it isn't). */
    public int locked(String key) {
        Pool p = pools.get(key);
        return p == null ? 0 : p.locked;
    }

    /** Takes exactly {@code amount}, if it's there and not locked. */
    public boolean spend(String key, ResourceSpec spec, double amount) {
        Pool p = pool(key, spec);
        if (p.locked > 0 || p.value + 1e-9 < amount) return false;
        p.value = Math.max(0, p.value - amount);
        p.idle = 0;
        return true;
    }

    /**
     * Adds {@code amount} (nothing while locked); reaching the most of a resource that overheats locks it for its
     * overheat seconds. Returns whether it overheated just now.
     */
    public boolean gain(String key, ResourceSpec spec, double amount) {
        Pool p = pool(key, spec);
        if (p.locked > 0 || amount <= 0) return false;
        p.value = Math.min(spec.max(), p.value + amount);
        p.idle = 0;
        if (spec.overheat() > 0 && p.value >= spec.max() - 1e-9) {
            p.locked = (int) Math.max(1, Math.round(spec.overheat() * 20));
            p.ventFrom = p.value;
            return true;
        }
        return false;
    }

    /** Sets it outright (a command, a test), clamped to its most. */
    public void set(String key, ResourceSpec spec, double value) {
        Pool p = pool(key, spec);
        p.value = Math.max(0, Math.min(spec.max(), value));
        p.idle = 0;
    }

    /**
     * One tick: a locked resource vents evenly to nothing over its lock; any other regens (or fades) once it has sat
     * still for its delay. Returns whether its amount changed.
     */
    public boolean tick(String key, ResourceSpec spec) {
        Pool p = pool(key, spec);
        double before = p.value;
        if (p.locked > 0) {
            int total = (int) Math.max(1, Math.round(spec.overheat() * 20));
            p.locked--;
            p.value = p.ventFrom * p.locked / total;
            if (p.locked == 0) {
                p.value = 0;
                p.idle = 0;
            }
            return p.value != before;
        }
        if (p.value > spec.max()) p.value = spec.max();
        if (p.idle < Integer.MAX_VALUE) p.idle++;
        if (spec.regen() == 0 || p.idle < Math.round(spec.delay() * 20)) return p.value != before;
        p.value = Math.max(0, Math.min(spec.max(), p.value + spec.regen() / 20.0));
        return p.value != before;
    }

    /** Lets go of every key {@code drop} picks (a death that doesn't keep it, a relic long gone): it holds its start again. */
    public void forget(Predicate<String> drop) {
        pools.keySet().removeIf(drop);
    }

    public Set<String> keys() {
        return pools.keySet();
    }

    /** Keeps no more than {@code most} of the keys {@code loose} picks, dropping the oldest. */
    public void trim(Predicate<String> loose, int most) {
        int n = 0;
        for (String k : pools.keySet()) if (loose.test(k)) n++;
        if (n <= most) return;
        int drop = n - most;
        var it = pools.keySet().iterator();
        while (it.hasNext() && drop > 0) {
            if (loose.test(it.next())) {
                it.remove();
                drop--;
            }
        }
    }

    // --- saving -----------------------------------------------------------------------------

    /** What each key holds and how long it stays locked, for saving. */
    public Map<String, double[]> snapshot() {
        Map<String, double[]> out = new LinkedHashMap<>();
        pools.forEach((k, p) -> out.put(k, new double[] {p.value, p.locked, p.ventFrom}));
        return out;
    }

    public void restore(Map<String, double[]> saved) {
        pools.clear();
        saved.forEach((k, v) -> {
            Pool p = new Pool(v.length > 0 ? v[0] : 0);
            p.locked = v.length > 1 ? (int) v[1] : 0;
            p.ventFrom = v.length > 2 ? v[2] : p.value;
            pools.put(k, p);
        });
    }

    /** Copies the keys {@code keep} picks from {@code other} (a respawn), dropping the rest. */
    public void copyFrom(ResourceStore other, Predicate<String> keep) {
        restore(other.snapshot());
        pools.keySet().removeIf(keep.negate());
    }

    public Collection<String> lockedKeys() {
        return pools.entrySet().stream().filter(e -> e.getValue().locked > 0).map(Map.Entry::getKey).toList();
    }
}
