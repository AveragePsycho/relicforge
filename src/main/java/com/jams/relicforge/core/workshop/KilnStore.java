package com.jams.relicforge.core.workshop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * rf769 (liquids step 1, Jams 2026-11-07: "further development of the liquid mechanics ... the standard of modern tinkers
 * construct"): the metal a kiln holds. What is fed in waits in the {@link #queue} and melts one unit at a time while the
 * kiln has fuel, into the {@link #molten} store, one entry per material in the order they first melted (the layers). The
 * store keeps one purity for the whole melt: each unit melted while the bellows are being worked comes in purer. A cast
 * takes units out; nothing is lost while the metal waits. Pure: the block entity saves it, the casting service spends it.
 */
public final class KilnStore {
    /** Ticks one unit takes to melt at kiln level 1; each level above is 25% faster, a stoked kiln twice as fast. */
    public static final int MELT_TICKS = 120;
    /** How long a pump of the bellows keeps the kiln stoked. */
    public static final int STOKE_TICKS = 60;
    /** A unit's purity melted cold, and stoked. */
    public static final double COLD = 0.5, STOKED = 0.82;
    /**
     * rf771 (liquids step 3, L2 A): the heat a feed needs before only a lava fire melts it (Fabled and Mythic metal), and
     * how much faster a lava fire melts anything.
     */
    public static final int LAVA_HEAT = 5;
    public static final double LAVA_PACE = 1.5;
    /** rf772 (L4 A): what each attached kiln, joined by a Kiln Duct, adds to the melt's pace. */
    public static final double DUCT_PACE = 0.5;

    /** One fed item waiting to melt: its material, the item to show for it, its units and the heat it needs. */
    public record Feed(String material, String item, int units, int heat) {}

    /**
     * rf773 (L7 A): a relic shard melts to one unit of essence of its rank, a layer keyed by this prefix and the rank's id
     * ("@essence:rare"); a matrix cast draws it as it would shards of that rank.
     */
    public static final String ESSENCE = "@essence:";

    public static boolean essence(String layer) {
        return layer != null && layer.startsWith(ESSENCE);
    }

    public final Map<String, Integer> molten = new LinkedHashMap<>();
    /** The item shown for each material's layer (the first one melted into it). */
    public final Map<String, String> icons = new LinkedHashMap<>();
    public final Deque<Feed> queue = new ArrayDeque<>();
    public int progress, burn;
    /** Of {@link #burn}, the ticks that are lava (it burns first). */
    public int lava;
    public double purity = COLD;
    public long stokedUntil;

    public int units() {
        int n = 0;
        for (int u : molten.values()) n += u;
        return n;
    }

    public int queued() {
        int n = 0;
        for (Feed f : queue) n += f.units;
        return n;
    }

    /** Whether {@code f} can be fed into a kiln of {@code capacity} units that reaches heat {@code ceiling}. */
    public boolean accepts(Feed f, int capacity, int ceiling) {
        return f.units > 0 && f.heat <= ceiling && units() + queued() + f.units <= capacity;
    }

    public boolean stoked(long now) {
        return now < stokedUntil;
    }

    /** Whether lava is burning: hotter, faster, and the only fire that melts Fabled and Mythic metal. */
    public boolean hot() {
        return lava > 0 && burn > 0;
    }

    /** Whether the kiln's fire can melt a feed needing {@code heat} now. */
    public boolean hotEnough(int heat) {
        return heat < LAVA_HEAT || hot();
    }

    /** Ticks the next unit takes at this kiln level, stoked or not. */
    public static int meltTicks(int level, boolean stoked) {
        return meltTicks(level, stoked, false);
    }

    /** The same, on a lava fire or not. */
    public static int meltTicks(int level, boolean stoked, boolean hot) {
        double t = MELT_TICKS / (1 + 0.25 * Math.max(0, level - 1));
        if (stoked) t /= 2;
        if (hot) t /= LAVA_PACE;
        return (int) Math.max(10, Math.round(t));
    }

    /**
     * One tick of the kiln: with something waiting and fuel left, it burns a tick of fuel and works on the next item;
     * when that item's units are done it joins the store. Returns true on a tick something melted.
     */
    public boolean tick(long now, int level) {
        return tick(now, level, 1);
    }

    /** rf772: the same, {@code pace} times as fast (each attached kiln adds {@link #DUCT_PACE}). */
    public boolean tick(long now, int level, double pace) {
        return tick(now, level, pace, KilnStone.Quirk.PLAIN);
    }

    /** Fuel burnt in part this tick, carried to the next (a stone that burns faster or slower than one a tick). */
    private double burnt;

    /**
     * Kiln stones (K5 A): the same in a kiln whose walls give it {@code stone}: its pace, how fast it burns coal and lava,
     * the purity its units come in at, and (netherrack) a slow melt with no fuel at all.
     */
    public boolean tick(long now, int level, double pace, KilnStone.Quirk stone) {
        if (queue.isEmpty()) return false;
        boolean fuelled = burn > 0;
        if (!fuelled && stone.selfFuel() <= 0) return false;
        Feed f = queue.peekFirst();
        if (!hotEnough(f.heat)) return false; // it waits for a lava fire, burning nothing
        boolean hot = hot();
        boolean stokedNow = stoked(now);
        if (fuelled) {
            burnt += stone.draught() == 1 && stone.lavaDraught() == 1 ? 1 : lava > 0 ? stone.lavaDraught() : stone.draught();
            while (burnt >= 1 && burn > 0) {
                burnt -= 1;
                burn--;
                if (lava > 0) lava--;
            }
            lava = Math.min(lava, burn);
        }
        boolean ess = essence(f.material);
        double eff = pace * stone.pace() * (stokedNow ? 1 : stone.coldPace()) * (fuelled ? 1 : stone.selfFuel())
                * (ess ? stone.essencePace() : 1);
        progress++;
        if (progress < Math.max(1, Math.round(meltTicks(level, stokedNow, hot) / Math.max(0.05, eff))) * f.units) return false;
        queue.pollFirst();
        progress = 0;
        int had = units();
        double p = KilnStone.purity(stone, stokedNow, ess);
        purity = (purity * had + p * f.units) / (had + f.units);
        molten.merge(f.material, f.units, Integer::sum);
        icons.putIfAbsent(f.material, f.item);
        return true;
    }

    /** Takes {@code want} (material to units) out of the store; false, taking nothing, if it isn't all there. */
    public boolean take(Map<String, Integer> want) {
        for (Map.Entry<String, Integer> e : want.entrySet()) if (molten.getOrDefault(e.getKey(), 0) < e.getValue()) return false;
        for (Map.Entry<String, Integer> e : want.entrySet()) {
            int left = molten.get(e.getKey()) - e.getValue();
            if (left <= 0) {
                molten.remove(e.getKey());
                icons.remove(e.getKey());
            } else {
                molten.put(e.getKey(), left);
            }
        }
        if (molten.isEmpty()) purity = COLD;
        return true;
    }

    /** rf772 (L5 A): the layer a pour draws first (the bottom one), or null if nothing is molten. */
    public String bottom() {
        return molten.isEmpty() ? null : molten.keySet().iterator().next();
    }

    /** Turns the layers at the faucet: the bottom one goes to the top. */
    public void turn() {
        String b = bottom();
        if (b == null || molten.size() < 2) return;
        int u = molten.remove(b);
        molten.put(b, u);
        String icon = icons.remove(b);
        if (icon != null) icons.put(b, icon);
    }

    /** Puts units back (a cast given up before its pour); the purity they had stays the store's. */
    public void putBack(Map<String, Integer> units, Map<String, String> icons) {
        units.forEach((k, v) -> molten.merge(k, v, Integer::sum));
        icons.forEach(this.icons::putIfAbsent);
    }

    /** The store as text, for saving: "material=units=item" per layer, then the queue as "material=units=item=heat". */
    public List<String> encodeMolten() {
        List<String> out = new ArrayList<>();
        molten.forEach((k, v) -> out.add(k + "=" + v + "=" + icons.getOrDefault(k, "")));
        return out;
    }

    public List<String> encodeQueue() {
        List<String> out = new ArrayList<>();
        for (Feed f : queue) out.add(f.material + "=" + f.units + "=" + f.item + "=" + f.heat);
        return out;
    }

    public void decode(List<String> molten, List<String> queue) {
        this.molten.clear();
        this.icons.clear();
        this.queue.clear();
        for (String s : molten) {
            String[] p = s.split("=", -1);
            if (p.length < 3) continue;
            try {
                int u = Integer.parseInt(p[1]);
                if (u > 0) {
                    this.molten.put(p[0], u);
                    this.icons.put(p[0], p[2]);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        for (String s : queue) {
            String[] p = s.split("=", -1);
            if (p.length < 4) continue;
            try {
                this.queue.add(new Feed(p[0], p[2], Integer.parseInt(p[1]), Integer.parseInt(p[3])));
            } catch (NumberFormatException ignored) {
            }
        }
    }
}
