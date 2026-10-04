package com.jams.relicforge.core.cast;

/** A regenerating resource (Mana or Stamina). Max and regen come from attributes each tick. */
public final class ResourcePool {
    private double current;

    public ResourcePool(double current) {
        this.current = current;
    }

    public double current() {
        return current;
    }

    public void set(double value, double max) {
        current = Math.max(0, Math.min(max, value));
    }

    public boolean canAfford(double amount) {
        return current + 1e-9 >= amount;
    }

    /** Spends {@code amount} if affordable. */
    public boolean trySpend(double amount) {
        if (!canAfford(amount)) return false;
        current = Math.max(0, current - amount);
        return true;
    }

    /** Takes up to {@code amount}, returning how much was actually taken (for drains). */
    public double drain(double amount) {
        double taken = Math.min(current, Math.max(0, amount));
        current -= taken;
        return taken;
    }

    /** One tick of regeneration at {@code perSecond}, clamped to {@code max}. */
    public void regen(double perSecond, double max) {
        current = Math.min(max, current + perSecond / 20.0);
        if (current > max) current = max;
    }
}
