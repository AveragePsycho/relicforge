package com.jams.relicforge.core.infected;

/**
 * A Bloomed's numbers, by strain and stage (they don't come from its parts, as an ordinary Facsimile's do). The newly
 * Turned are quick and frail; the Fruiting slow, heavy and hard-hitting. A Bulwark's shell and club make it the tank; the
 * Blind hear further than the others follow.
 *
 * @param speed  movement speed attribute (a vanilla zombie's is 0.23)
 * @param follow how far it tracks a target, blocks
 */
public record BloomStats(double health, double speed, double attack, double armor, double knockbackResistance, double follow) {

    public static BloomStats of(BloomKind k) {
        int st = k.stage();
        double health = new double[]{20, 26, 34}[st - 1];
        double speed = new double[]{0.29, 0.245, 0.2}[st - 1];
        double attack = new double[]{3, 4, 6}[st - 1];
        double armor = st - 1;
        double kb = new double[]{0, 0.15, 0.35}[st - 1];
        double follow = 32;
        switch (k.strain()) {
            case BULWARK -> {
                health += 4 * (st - 1);
                armor = 2 + 2 * st;
                attack += st >= 2 ? 2 : 0;
                speed -= 0.015;
                kb += 0.2;
            }
            case WARD -> health += st == 3 ? 4 : 0;
            case BLIND -> {
                speed = Math.max(speed, 0.26);
                follow = 44;
            }
            case STACK -> attack += st == 3 ? 1 : 0;
            default -> {}
        }
        return new BloomStats(health, speed, attack, armor, Math.min(1, kb), follow);
    }
}
