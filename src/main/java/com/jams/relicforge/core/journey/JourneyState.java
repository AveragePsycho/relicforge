package com.jams.relicforge.core.journey;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the log already knows about one player, rebuilt from their file once at login: the steps they've touched (so
 * each is written once) and their seconds online so far (the most any line says, so a crash costs at most the time
 * since their last line).
 */
public final class JourneyState {
    private final Set<String> steps = new HashSet<>();
    private long online;

    /** Replays a player's lines; malformed ones are skipped. */
    public static JourneyState replay(Iterable<String> lines) {
        JourneyState s = new JourneyState();
        for (String line : lines) {
            Map<String, Object> m = JourneyJson.read(line);
            if (m.isEmpty()) continue;
            s.online = Math.max(s.online, JourneyJson.num(m, "on"));
            if (JourneyLines.STEP.equals(JourneyJson.str(m, "t"))) s.steps.add(JourneyJson.str(m, "id"));
        }
        return s;
    }

    /** Whether the step is already in the log. */
    public boolean has(String step) {
        return steps.contains(step);
    }

    /** Marks the step touched; true the first time (the caller writes its line then). */
    public boolean touch(String step) {
        return steps.add(step);
    }

    /** Seconds online before the current session. */
    public long online() {
        return online;
    }

    /** Sets the seconds online (at session end, so the next session counts on from there). */
    public void online(long seconds) {
        online = Math.max(online, seconds);
    }
}
