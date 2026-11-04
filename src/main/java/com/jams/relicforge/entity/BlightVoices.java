package com.jams.relicforge.entity;

import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.entity.MobVoice.Cue;
import net.minecraft.sounds.SoundEvents;

import static com.jams.relicforge.entity.MobVoice.cue;
import static com.jams.relicforge.entity.MobVoice.l;

/**
 * The Blight's bodies' voices (rf312, polish package 13), layered like a Facsimile's ({@link MobVoice}): the Works are
 * light, glass and chain where a Facsimile is bone and wet flesh, so each body speaks in that grain, and an Annex
 * Construct or Hegemon also in its own body's (legs, a hover, a coil, a wheel, an orrery, a tower).
 */
public final class BlightVoices {
    private BlightVoices() {}

    /**
     * Polish P6: a Hegemon's and a Sovereign's own lead layer ({@code blight.<boss>.<cue>}, tools/gen_blight_boss_sounds.py),
     * where the Warden's heartbeat and the Ravager's roar used to lead.
     */
    static net.minecraft.sounds.SoundEvent own(String cue) {
        return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(com.jams.relicforge.RelicForge.id("blight." + cue));
    }

    // A Construct (Lancets folded into one body): chains, a low hum, the Tenders clicking inside.
    static final Cue CONSTRUCT_AMBIENT = cue("construct.idle", l(SoundEvents.CHAIN_STEP, 0.8f, 0.5f, 0),
            l(SoundEvents.BEACON_AMBIENT, 0.35f, 0.6f, 2), l(SoundEvents.SCULK_CLICKING, 0.45f, 0.8f, 6));
    static final Cue CONSTRUCT_HURT = cue("construct.hurt", l(SoundEvents.NETHERITE_BLOCK_HIT, 0.8f, 0.6f, 0),
            l(SoundEvents.CHAIN_HIT, 0.7f, 0.5f, 0), l(SoundEvents.AMETHYST_BLOCK_HIT, 0.5f, 0.7f, 1));
    static final Cue CONSTRUCT_DEATH = cue("construct.death", l(SoundEvents.CHAIN_BREAK, 1f, 0.5f, 0),
            l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9f, 0.6f, 2), l(SoundEvents.SCULK_CLICKING, 0.8f, 0.9f, 6),
            l(SoundEvents.CHAIN_BREAK, 0.8f, 0.7f, 10));
    static final Cue CONSTRUCT_STEP = cue(null, l(SoundEvents.CHAIN_STEP, 0.6f, 0.6f, 0), l(SoundEvents.NETHERITE_BLOCK_STEP, 0.5f, 0.5f, 0));

    // A sentry: a lit core in two rings, glass and a thin beacon whine.
    static final Cue SENTRY_AMBIENT = cue("sentry.idle", l(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7f, 1.2f, 0),
            l(SoundEvents.BEACON_AMBIENT, 0.3f, 1.6f, 1));
    static final Cue SENTRY_HURT = cue("sentry.hurt", l(SoundEvents.AMETHYST_BLOCK_HIT, 0.8f, 1.1f, 0), l(SoundEvents.GLASS_HIT, 0.6f, 1.3f, 0));
    static final Cue SENTRY_DEATH = cue("sentry.death", l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9f, 1.1f, 0),
            l(SoundEvents.GLASS_BREAK, 0.7f, 1.4f, 1), l(SoundEvents.BEACON_DEACTIVATE, 0.5f, 1.7f, 3));

    // A Hegemon's bud out on its own: a small piece of the big one.
    static final Cue BUD_HURT = cue("bud.hurt", l(SoundEvents.AMETHYST_BLOCK_HIT, 0.8f, 0.9f, 0), l(SoundEvents.CHAIN_HIT, 0.5f, 0.8f, 1));
    static final Cue BUD_DEATH = cue("bud.death", l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9f, 0.9f, 0),
            l(SoundEvents.SCULK_SHRIEKER_BREAK, 0.6f, 1.2f, 1), l(SoundEvents.BEACON_DEACTIVATE, 0.4f, 1.4f, 4));
    static final Cue BUD_CHARGE = cue("bud.charge", l(SoundEvents.BEACON_POWER_SELECT, 0.6f, 1.8f, 0),
            l(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1.3f, 0), l(SoundEvents.PHANTOM_SWOOP, 0.4f, 1.2f, 2));
    static final Cue BUD_STRIKE = cue("bud.strike", l(SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, 1.3f, 0),
            l(SoundEvents.BEACON_POWER_SELECT, 0.6f, 1.7f, 0), l(SoundEvents.SCULK_CLICKING, 0.5f, 1.2f, 2));

    // A printed copy: a player's voice, a little wrong, with the Hive's clicking under it.
    static final Cue COPY_HURT = cue("copy.hurt", l(SoundEvents.PLAYER_HURT, 0.8f, 0.85f, 0), l(SoundEvents.SCULK_CLICKING, 0.35f, 0.8f, 2));
    static final Cue COPY_DEATH = cue("copy.death", l(SoundEvents.PLAYER_DEATH, 0.9f, 0.85f, 0),
            l(SoundEvents.SCULK_CATALYST_BREAK, 0.8f, 0.7f, 4), l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.5f, 0.8f, 8));
    static final Cue COPY_UNMADE = cue("copy.unmade", l(SoundEvents.SCULK_CATALYST_BREAK, 0.8f, 0.7f, 0),
            l(SoundEvents.PLAYER_HURT, 0.4f, 0.6f, 3), l(SoundEvents.SAND_BREAK, 0.7f, 0.6f, 6));

    // A thrown flask bursting, and a mortar's shard on its way down.
    static final Cue FLASK_BURST = cue("flask.burst", l(SoundEvents.SPLASH_POTION_BREAK, 1f, 0.95f, 0),
            l(SoundEvents.GLASS_BREAK, 0.45f, 1.3f, 0), l(SoundEvents.BREWING_STAND_BREW, 0.5f, 1.4f, 2));
    static final Cue SHARD_INCOMING = cue("shard.incoming", l(SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, 1.8f, 0),
            l(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.5f, 0.6f, 4), l(SoundEvents.AMETHYST_BLOCK_CHIME, 0.9f, 1.4f, 8));

    // A Sovereign (Q37 A): a Throne's weight, chain and chitin under a low bellow; its host's own voice is a quiet layer
    // added under these where it sounds (BlightSovereign.withHost).
    static final Cue SOVEREIGN_AMBIENT = cue("sovereign.idle", l(own("sovereign.idle"), 0.9f, 1f, 0),
            l(SoundEvents.SCULK_CATALYST_BLOOM, 0.5f, 0.5f, 3), l(SoundEvents.CHAIN_STEP, 0.5f, 0.4f, 6));
    static final Cue SOVEREIGN_HURT = cue("sovereign.hurt", l(own("sovereign.hurt"), 1f, 1f, 0),
            l(SoundEvents.NETHERITE_BLOCK_HIT, 0.6f, 0.5f, 0), l(SoundEvents.AMETHYST_BLOCK_HIT, 0.4f, 0.5f, 1));
    static final Cue SOVEREIGN_ROAR = cue("sovereign.roar", l(own("sovereign.roar"), 1f, 1f, 0),
            l(SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.6f, 0.5f, 6));
    static final Cue SOVEREIGN_DEATH = cue("sovereign.death", l(own("sovereign.death"), 1f, 1f, 0),
            l(SoundEvents.CHAIN_BREAK, 0.9f, 0.4f, 8),
            l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8f, 0.5f, 12));
    static final Cue SOVEREIGN_STEP = cue(null, l(SoundEvents.RAVAGER_STEP, 0.8f, 0.5f, 0), l(SoundEvents.NETHERITE_BLOCK_STEP, 0.5f, 0.4f, 0));

    // rf724: the first Blight bosses' own moves (the Lord's Feeding and creep, a Warden's Reel and Knot, a Sovereign's
    // Lances and scars), in the same grain: chitin, chain, glass and a low pulse.
    public static final Cue LORD_FEED = cue("hive_lord.feed", l(SoundEvents.SCULK_CATALYST_BLOOM, 1f, 0.5f, 0),
            l(SoundEvents.HONEY_DRINK, 0.8f, 0.5f, 3), l(SoundEvents.SCULK_VEIN_PLACE, 0.7f, 0.6f, 8));
    public static final Cue LORD_FEED_CUT = cue("hive_lord.feed_cut", l(SoundEvents.SCULK_SHRIEKER_BREAK, 1f, 0.7f, 0),
            l(SoundEvents.CHAIN_BREAK, 0.8f, 0.6f, 1), l(SoundEvents.SLIME_SQUISH, 0.6f, 0.5f, 3));
    public static final Cue LORD_CREEP = cue("hive_lord.creep", l(SoundEvents.SCULK_VEIN_PLACE, 1f, 0.5f, 0),
            l(SoundEvents.SCULK_BLOCK_SPREAD, 0.8f, 0.6f, 4));
    public static final Cue WARDEN_REEL = cue("hold_warden.reel", l(SoundEvents.CHAIN_PLACE, 1f, 0.5f, 0),
            l(SoundEvents.FISHING_BOBBER_RETRIEVE, 0.8f, 0.5f, 4), l(SoundEvents.SCULK_CLICKING, 0.7f, 0.5f, 10));
    public static final Cue WARDEN_REEL_HIT = cue("hold_warden.reel_hit", l(SoundEvents.CHAIN_BREAK, 1f, 0.5f, 0),
            l(SoundEvents.NETHERITE_BLOCK_HIT, 0.8f, 0.5f, 1));
    public static final Cue WARDEN_KNOT = cue("hold_warden.knot", l(SoundEvents.SCULK_CATALYST_BLOOM, 0.9f, 0.7f, 0),
            l(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 0.5f, 2));
    public static final Cue WARDEN_KNOT_BURST = cue(null, l(SoundEvents.SCULK_SHRIEKER_BREAK, 0.9f, 0.6f, 0),
            l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.6f, 0.5f, 1));
    public static final Cue SOVEREIGN_LANCE = cue("sovereign.lance", l(SoundEvents.BEACON_POWER_SELECT, 1f, 0.5f, 0),
            l(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 0.6f, 4), l(SoundEvents.CHAIN_STEP, 0.6f, 0.5f, 10));
    public static final Cue SOVEREIGN_LANCE_FIRE = cue("sovereign.lance_fire", l(SoundEvents.TRIDENT_THROW, 1f, 0.5f, 0),
            l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8f, 0.6f, 1), l(SoundEvents.GLASS_BREAK, 0.5f, 0.5f, 2));
    public static final Cue SOVEREIGN_SCAR = cue("sovereign.scar", l(SoundEvents.SLIME_SQUISH, 1f, 0.5f, 0),
            l(SoundEvents.SCULK_VEIN_PLACE, 0.8f, 0.5f, 2));

    /** Plays one of these at a place, hostile, with no body's pitch under it. */
    public static void play(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, Cue cue, float loudness) {
        MobVoice.playAt(level, at.x, at.y, at.z, cue, net.minecraft.sounds.SoundSource.HOSTILE, loudness, 1f);
    }

    // --- Annex Constructs: one grain (light, glass, iron), a layer in its body's own --------------------------------

    /** What an Annex Construct of a body says, idle, hurt and dying. */
    static Cue annex(Locomotion body, int which) {
        return ANNEX[body.ordinal()][which];
    }

    static final int IDLE = 0, HURT = 1, DEATH = 2;

    private static final Cue[][] ANNEX = new Cue[Locomotion.values().length][];

    static {
        for (Locomotion b : Locomotion.values()) {
            MobVoice.Layer own = switch (b) {
                case STRIDER -> l(SoundEvents.IRON_GOLEM_STEP, 0.5f, 0.6f, 4);
                case DRIFTER -> l(SoundEvents.CONDUIT_AMBIENT_SHORT, 0.6f, 0.7f, 3);
                case COIL -> l(SoundEvents.CHAIN_STEP, 0.7f, 0.5f, 3);
                case ROLLER -> l(SoundEvents.GRINDSTONE_USE, 0.35f, 0.5f, 3);
                case ORRERY -> l(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6f, 0.7f, 4);
                case ANCHOR -> l(SoundEvents.WOOD_STEP, 0.6f, 0.5f, 3);
            };
            MobVoice.Layer ownHurt = switch (b) {
                case STRIDER -> l(SoundEvents.IRON_GOLEM_DAMAGE, 0.5f, 0.8f, 1);
                case DRIFTER -> l(SoundEvents.GLASS_HIT, 0.7f, 0.7f, 1);
                case COIL -> l(SoundEvents.CHAIN_HIT, 0.7f, 0.5f, 1);
                case ROLLER -> l(SoundEvents.ANVIL_HIT, 0.4f, 0.6f, 1);
                case ORRERY -> l(SoundEvents.AMETHYST_BLOCK_HIT, 0.7f, 0.6f, 1);
                case ANCHOR -> l(SoundEvents.WOOD_HIT, 0.7f, 0.5f, 1);
            };
            MobVoice.Layer ownDeath = switch (b) {
                case STRIDER -> l(SoundEvents.IRON_GOLEM_DEATH, 0.7f, 0.7f, 6);
                case DRIFTER -> l(SoundEvents.CONDUIT_DEACTIVATE, 0.8f, 0.6f, 6);
                case COIL -> l(SoundEvents.CHAIN_BREAK, 0.9f, 0.5f, 6);
                case ROLLER -> l(SoundEvents.ANVIL_LAND, 0.4f, 0.5f, 6);
                case ORRERY -> l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9f, 0.6f, 6);
                case ANCHOR -> l(SoundEvents.WOOD_BREAK, 1f, 0.5f, 6);
            };
            ANNEX[b.ordinal()] = new Cue[]{
                    cue("annex_construct.idle", l(SoundEvents.BEACON_AMBIENT, 0.6f, 0.8f, 0), own,
                            l(SoundEvents.AMETHYST_BLOCK_CHIME, 0.35f, 0.6f, 8)),
                    cue("annex_construct.hurt", l(SoundEvents.IRON_GOLEM_HURT, 0.6f, 0.8f, 0), l(SoundEvents.GLASS_HIT, 0.5f, 0.6f, 0), ownHurt),
                    cue("annex_construct.death", l(SoundEvents.BEACON_DEACTIVATE, 1f, 0.7f, 0), l(SoundEvents.GLASS_BREAK, 0.8f, 0.6f, 3), ownDeath,
                            l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8f, 0.5f, 12))};
        }
    }

    // Its moves: the tell (the vein to the part lights), then each move's own blow.
    static final Cue ANNEX_TELL = cue("annex_construct.tell", l(SoundEvents.BEACON_POWER_SELECT, 0.8f, 1.6f, 0),
            l(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6f, 1.2f, 0), l(SoundEvents.SCULK_CLICKING, 0.4f, 1.1f, 3));
    static final Cue ANNEX_BEAM = cue("annex_construct.beam", l(SoundEvents.GUARDIAN_ATTACK, 0.9f, 1.4f, 0),
            l(SoundEvents.BEACON_ACTIVATE, 0.5f, 1.8f, 0), l(SoundEvents.GLASS_BREAK, 0.3f, 1.6f, 2));
    static final Cue ANNEX_PULSE = cue("annex_construct.pulse", l(SoundEvents.WARDEN_SONIC_BOOM, 0.7f, 1.6f, 0),
            l(SoundEvents.BEACON_DEACTIVATE, 0.6f, 1.2f, 0), l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.5f, 0.8f, 2));
    static final Cue ANNEX_LANCE = cue("annex_construct.lance", l(SoundEvents.TRIDENT_THROW, 0.9f, 0.6f, 0),
            l(SoundEvents.CHAIN_PLACE, 0.6f, 0.6f, 0), l(SoundEvents.AMETHYST_BLOCK_HIT, 0.6f, 0.8f, 2));
    static final Cue ANNEX_SLAM = cue("annex_construct.slam", l(SoundEvents.ANVIL_LAND, 0.8f, 0.5f, 0),
            l(SoundEvents.GENERIC_EXPLODE, 0.4f, 1.2f, 0), l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7f, 0.6f, 1));
    static final Cue ANNEX_LASH = cue("annex_construct.lash", l(SoundEvents.PLAYER_ATTACK_SWEEP, 0.9f, 0.6f, 0),
            l(SoundEvents.CHAIN_HIT, 0.7f, 0.6f, 0), l(SoundEvents.GLASS_HIT, 0.5f, 0.8f, 1));
    static final Cue ANNEX_TETHER = cue("annex_construct.tether", l(SoundEvents.FISHING_BOBBER_RETRIEVE, 0.9f, 0.5f, 0),
            l(SoundEvents.CHAIN_STEP, 0.8f, 0.6f, 0), l(SoundEvents.BEACON_POWER_SELECT, 0.4f, 1.4f, 2));
    static final Cue ANNEX_VOLLEY = cue("annex_construct.volley", l(SoundEvents.ARROW_SHOOT, 0.9f, 0.5f, 0),
            l(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1.5f, 0), l(SoundEvents.ARROW_SHOOT, 0.6f, 0.7f, 2));
    static final Cue ANNEX_DIVE = cue("annex_construct.dive", l(SoundEvents.RAVAGER_ROAR, 0.6f, 1.4f, 0),
            l(SoundEvents.BEACON_ACTIVATE, 0.6f, 1.6f, 0), l(SoundEvents.PHANTOM_SWOOP, 0.7f, 0.6f, 2));

    // --- Hegemons: the Works' whole weight ---------------------------------------------------------------------------

    static Cue hegemon(Locomotion body, int which) {
        return HEGEMON[body.ordinal()][which];
    }

    private static final Cue[][] HEGEMON = new Cue[Locomotion.values().length][];

    static {
        for (Locomotion b : Locomotion.values()) {
            Cue[] annex = ANNEX[b.ordinal()];
            // Its body's layer is the Construct's, an octave down.
            MobVoice.Layer own = deeper(annex[IDLE].layers()[1]), ownHurt = deeper(annex[HURT].layers()[2]),
                    ownDeath = deeper(annex[DEATH].layers()[2]);
            HEGEMON[b.ordinal()] = new Cue[]{
                    cue("hegemon.idle", l(own("hegemon.idle"), 1f, 1f, 0), l(SoundEvents.BEACON_AMBIENT, 0.6f, 0.5f, 2), own,
                            l(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.5f, 0.5f, 8)),
                    cue("hegemon.hurt", l(own("hegemon.hurt"), 1f, 1f, 0), l(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.6f, 0.5f, 1), ownHurt),
                    cue("hegemon.death", l(own("hegemon.death"), 1f, 1f, 0), l(SoundEvents.BEACON_DEACTIVATE, 1f, 0.5f, 4),
                            ownDeath, l(SoundEvents.GLASS_BREAK, 1f, 0.5f, 10), l(SoundEvents.AMETHYST_CLUSTER_BREAK, 1f, 0.5f, 16),
                            l(SoundEvents.SCULK_SHRIEKER_BREAK, 1f, 0.5f, 24))};
        }
    }

    private static MobVoice.Layer deeper(MobVoice.Layer l) {
        return MobVoice.l(l.sound(), l.volume(), Math.max(0.5f, l.pitch() * 0.8f), l.delay());
    }
}
