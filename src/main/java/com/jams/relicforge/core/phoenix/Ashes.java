package com.jams.relicforge.core.phoenix;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Phoenix relic carries (cornerstone 36, core.rite.PhoenixRite), kept on its stack: how long it still sleeps
 * after its last rebirth (in ticks of its bearer's online play, nothing shortens it), the ember stacks its rebirths
 * left (each makes its bearer's fire hotter until they rest), the ash of the deaths it has cheated (what killed its
 * bearer, kept for the resistance it gives every later life; at most {@link #MAX_ASH}, oldest dropped) and how many
 * times it has risen. Pure and immutable.
 */
public record Ashes(int sleepTicks, int embers, List<String> ash, int rebirths) {

    public static final Ashes FRESH = new Ashes(0, 0, List.of(), 0);
    /** Ash kept at once; a sixth death pushes the oldest out. */
    public static final int MAX_ASH = 5;
    /** Ember stacks at most. */
    public static final int MAX_EMBERS = 5;

    public Ashes {
        sleepTicks = Math.max(0, sleepTicks);
        embers = Math.max(0, Math.min(MAX_EMBERS, embers));
        List<String> a = new ArrayList<>();
        if (ash != null) for (String s : ash) if (s != null && !s.isBlank()) a.add(s);
        while (a.size() > MAX_ASH) a.remove(0);
        ash = List.copyOf(a);
        rebirths = Math.max(0, rebirths);
    }

    /** Whether it sleeps (no rebirth until it wakes). */
    public boolean asleep() {
        return sleepTicks > 0;
    }

    /**
     * It rose: it sleeps for {@code sleep} ticks, one more ember, and (with ash gifts) the cause of death joins the ash.
     */
    public Ashes reborn(int sleep, String cause, boolean gifts) {
        List<String> a = new ArrayList<>(ash);
        if (gifts && cause != null && !cause.isBlank()) a.add(cause);
        return new Ashes(sleep, embers + 1, a, rebirths + 1);
    }

    /** {@code ticks} of online play went by. */
    public Ashes slept(int ticks) {
        return ticks <= 0 || sleepTicks == 0 ? this : new Ashes(sleepTicks - ticks, embers, ash, rebirths);
    }

    /** Its bearer rested (slept the night through): the embers go out. */
    public Ashes rested() {
        return embers == 0 ? this : new Ashes(sleepTicks, 0, ash, rebirths);
    }

    /** One ember spent (a nest ends Ashen early at that cost). */
    public Ashes spentEmber() {
        return new Ashes(sleepTicks, embers - 1, ash, rebirths);
    }

    /** The ash without its {@code i}th record (scattered from the panel). */
    public Ashes scattered(int i) {
        if (i < 0 || i >= ash.size()) return this;
        List<String> a = new ArrayList<>(ash);
        a.remove(i);
        return new Ashes(sleepTicks, embers, a, rebirths);
    }

    /** Records of {@code cause} in the ash. */
    public int records(String cause) {
        int n = 0;
        for (String s : ash) if (s.equals(cause)) n++;
        return n;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sleep", (double) sleepTicks);
        m.put("embers", (double) embers);
        m.put("ash", new ArrayList<Object>(ash));
        m.put("rebirths", (double) rebirths);
        return Json.write(m);
    }

    public static Ashes fromJson(String text) {
        if (text == null || text.isBlank()) return FRESH;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<String> a = new ArrayList<>();
            if (m.get("ash") instanceof List<?> l) for (Object o : l) a.add(String.valueOf(o));
            return new Ashes((int) num(m, "sleep"), (int) num(m, "embers"), a, (int) num(m, "rebirths"));
        } catch (RuntimeException e) {
            return FRESH;
        }
    }

    private static double num(Map<String, Object> m, String k) {
        return m.get(k) instanceof Number n ? n.doubleValue() : 0;
    }
}
