package com.jams.relicforge.core.manifest;

import java.util.List;

/**
 * What a Manifest relic has made of its spirit so far (on the relic stack, so it travels with it): the grade spent
 * on each of its four stats, what it has killed, how far along its Mythic deed it is, and whether it has evolved.
 * Grades run from 1 (E) to {@link StandRules#MAX_GRADE} (A), or {@link StandRules#EVOLVED_GRADE} (S) once evolved.
 * Pure and immutable; saved as one short string ({@link #encode}).
 *
 * @param grades power, speed, range, durability, in {@link StandRules#STATS} order
 * @param kills  creatures the spirit's own blows have finished (its training, {@link StandRules#trainedPoints})
 * @param deed   progress towards the relic's named deed (Mythic only)
 */
public record StandState(List<Integer> grades, int kills, double deed, boolean evolved) {
    public static final StandState FRESH = new StandState(List.of(1, 1, 1, 1), 0, 0, false);

    public StandState {
        if (grades == null || grades.size() != StandRules.STATS.size()) grades = FRESH.grades();
        int cap = evolved ? StandRules.EVOLVED_GRADE : StandRules.MAX_GRADE;
        grades = grades.stream().map(g -> Math.max(1, Math.min(cap, g == null ? 1 : g))).toList();
        kills = Math.max(0, kills);
        deed = Math.max(0, deed);
    }

    public int grade(String stat) {
        int i = StandRules.STATS.indexOf(stat);
        return i < 0 ? 1 : grades.get(i);
    }

    /** Points spent above E in every stat. */
    public int spent() {
        int s = 0;
        for (int g : grades) s += g - 1;
        return s;
    }

    public StandState withGrade(String stat, int grade) {
        int i = StandRules.STATS.indexOf(stat);
        if (i < 0) return this;
        java.util.List<Integer> g = new java.util.ArrayList<>(grades);
        g.set(i, grade);
        return new StandState(g, kills, deed, evolved);
    }

    public StandState withKills(int k) {
        return new StandState(grades, k, deed, evolved);
    }

    public StandState withDeed(double d) {
        return new StandState(grades, kills, d, evolved);
    }

    public StandState evolve() {
        return new StandState(grades, kills, deed, true);
    }

    /** "p,s,r,d;kills;deed;evolved". */
    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < grades.size(); i++) sb.append(i == 0 ? "" : ",").append(grades.get(i));
        return sb.append(';').append(kills).append(';').append(Math.round(deed * 100) / 100.0).append(';').append(evolved ? 1 : 0).toString();
    }

    /** The state {@link #encode} wrote; anything unreadable is a fresh spirit. */
    public static StandState decode(String s) {
        if (s == null || s.isEmpty()) return FRESH;
        try {
            String[] parts = s.split(";");
            java.util.List<Integer> g = new java.util.ArrayList<>();
            for (String v : parts[0].split(",")) g.add(Integer.parseInt(v.trim()));
            int kills = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            double deed = parts.length > 2 ? Double.parseDouble(parts[2]) : 0;
            boolean evolved = parts.length > 3 && parts[3].equals("1");
            return new StandState(g, kills, deed, evolved);
        } catch (RuntimeException e) {
            return FRESH;
        }
    }
}
