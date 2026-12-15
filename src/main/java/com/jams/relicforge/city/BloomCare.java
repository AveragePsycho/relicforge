package com.jams.relicforge.city;

import net.minecraft.server.level.ServerPlayer;

/**
 * What city medicine does to the Bloom in a player (thread D, 2026-12-15; hub rules: levels Exposed, Taking, Rooting,
 * hidden, shown by tells only). The goods call this; whoever owns the player's infection installs the {@link Handler}
 * that keeps the real value. Until one is installed every call does nothing, so the goods work before the infection
 * does.
 */
public final class BloomCare {
    private BloomCare() {}

    /** The infection's side of the medicine. Every method is called on the server thread. */
    public interface Handler {
        /** A dirty rag in a city: the player may become Exposed (no effect if already further on). */
        default void expose(ServerPlayer p) {}

        /** Antiseptic: clears the Bloom only while it is Exposed. True if it cleared it. */
        default boolean clean(ServerPlayer p) {
            return false;
        }

        /** Antifungal: holds the Bloom where it is (Exposed or Taking) for {@code ticks}; it neither climbs nor falls. */
        default void hold(ServerPlayer p, int ticks) {}

        /** Serum: clears the Bloom at any level, Rooting too. */
        default void cure(ServerPlayer p) {}

        /** Water: the Bloom cough stays quiet for {@code ticks} (coughs make noise). */
        default void quietCough(ServerPlayer p, int ticks) {}
    }

    private static final Handler NONE = new Handler() {};
    private static volatile Handler handler = NONE;

    /** Installs the infection's handler (null puts back the one that does nothing). */
    public static void install(Handler h) {
        handler = h == null ? NONE : h;
    }

    public static Handler get() {
        return handler;
    }

    public static void expose(ServerPlayer p) {
        handler.expose(p);
    }

    public static boolean clean(ServerPlayer p) {
        return handler.clean(p);
    }

    public static void hold(ServerPlayer p, int ticks) {
        handler.hold(p, ticks);
    }

    public static void cure(ServerPlayer p) {
        handler.cure(p);
    }

    public static void quietCough(ServerPlayer p, int ticks) {
        handler.quietCough(p, ticks);
    }
}
