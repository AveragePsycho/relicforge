package com.jams.relicforge.core.perf;

/**
 * The sections the horde benchmark (W0) records itself. Later packages register their own {@code horde.<area>}
 * sections with {@link PerfProbe#section}; the bench reports every section that has rows.
 */
public final class BenchSections {
    private BenchSections() {}

    // Server thread (PerfProbe.SERVER, a row per server tick).
    /** Whole server tick, ServerTickEvent START to END. */
    public static final int SERVER_TICK = PerfProbe.section("server.tick");
    /** HordeService.Instance.tick, whole (director + hits + entities + network). */
    public static final int HORDE_INSTANCE = PerfProbe.section("horde.instance");
    public static final int HORDE_NAV = PerfProbe.section("horde.nav");
    public static final int HORDE_FIELD = PerfProbe.section("horde.field");
    public static final int HORDE_CROWD = PerfProbe.section("horde.crowd");
    public static final int HORDE_TIERS = PerfProbe.section("horde.tiers");
    public static final int BLOOM_DRESSING = PerfProbe.section("bloom.dressing");
    /** Agents in the sim at the end of the tick. */
    public static final int COUNT_AGENTS = PerfProbe.counter("count.agents");
    /** Bloomed entities the horde has out at the end of the tick. */
    public static final int COUNT_ENTITIES = PerfProbe.counter("count.entities");

    // Render thread (PerfProbe.CLIENT, a row per frame).
    /** Frame time: between consecutive RenderTickEvent STARTs. */
    public static final int FRAME = PerfProbe.section("frame");
    /** FacsimileRenderer.render for Bloomed. */
    public static final int RENDER_BODIES = PerfProbe.section("horde.render.bodies");
    /** HordeClient.render (crowd figures). */
    public static final int RENDER_CROWD = PerfProbe.section("horde.render.crowd");
    /** FarCrowd.render (distant cells). */
    public static final int RENDER_FAR = PerfProbe.section("horde.render.far");
    /** Bloomed entities drawn this frame. */
    public static final int COUNT_BODIES = PerfProbe.counter("count.bodies");
    /** Crowd figures drawn this frame. */
    public static final int COUNT_CROWD = PerfProbe.counter("count.crowd");

    // Client thread (PerfProbe.CLIENT_TICK, a row per client tick).
    /** Time inside BloomedFacsimile.tick on the client, summed over the tick. */
    public static final int CLIENT_TICK = PerfProbe.section("horde.client.tick");

    /** Touch to register everything above before a probe is enabled. */
    public static void init() {}
}
