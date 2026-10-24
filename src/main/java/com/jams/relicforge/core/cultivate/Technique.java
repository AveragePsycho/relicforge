package com.jams.relicforge.core.cultivate;

import java.util.Locale;

/**
 * A cultivator's techniques (core.rite.CultivationRite): each opens at a realm, some only on one path. The readied one
 * is what a cast of the relic performs.
 * <ul>
 *   <li>{@link #QI_PALM} (realm 1): a palm of qi thrown ahead, striking and throwing what it meets.</li>
 *   <li>{@link #IRON_SKIN} (body, 2): skin like iron for a while: far less harm, nothing throws you.</li>
 *   <li>{@link #SWORD_QI} (sword, 2): a crescent of sword qi flying straight ahead, through everything in its way.</li>
 *   <li>{@link #SPIRIT_SURGE} (spirit, 2): qi turned inward: mends a share of your health and purges what poisons you.</li>
 *   <li>{@link #LIGHT_STEP} (realm 3): a step across the air where you look, landing softly.</li>
 *   <li>{@link #MOUNTAIN_STOMP} (body, 5): a stamp that splits the ground around you and throws everything up.</li>
 *   <li>{@link #SWORD_RAIN} (sword, 5): swords of qi falling on where you look.</li>
 *   <li>{@link #SPIRIT_BIND} (spirit, 5): a weight on every foe's spirit around you: rooted, and hurt.</li>
 *   <li>{@link #HEAVENLY_PALM} (realm 7): a palm the size of a house pressed down out of the sky.</li>
 * </ul>
 */
public enum Technique {
    QI_PALM(1, null, 1.2),
    IRON_SKIN(2, CultivatePath.BODY, 0),
    SWORD_QI(2, CultivatePath.SWORD, 1.5),
    SPIRIT_SURGE(2, CultivatePath.SPIRIT, 0),
    LIGHT_STEP(3, null, 0),
    MOUNTAIN_STOMP(5, CultivatePath.BODY, 2.0),
    SWORD_RAIN(5, CultivatePath.SWORD, 0.7),
    SPIRIT_BIND(5, CultivatePath.SPIRIT, 1.0),
    HEAVENLY_PALM(7, null, 3.5);

    /** The realm it opens at. */
    public final int realm;
    /** Its path (null: any path, or none). */
    public final CultivatePath path;
    /** Its blow as a share of a relic hit (0: it strikes nothing). */
    public final double share;

    Technique(int realm, CultivatePath path, double share) {
        this.realm = realm;
        this.path = path;
        this.share = share;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Technique byId(String id) {
        for (Technique t : values()) if (t.id().equals(id)) return t;
        return null;
    }

    /** Whether a cultivator at {@code realm} on {@code path} knows it. */
    public boolean opens(int realm, CultivatePath path) {
        return realm >= this.realm && (this.path == null || this.path == path);
    }
}
