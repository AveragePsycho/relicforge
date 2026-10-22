package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: "play this visual for this relic here". It carries the relic's visual
 * identity (seed, rarity, delivery, elements) rather than its look; the client derives the look
 * with {@link com.jams.relicforge.core.visual.VisualProfile}, the same way on every machine.
 *
 * @param kind     which visual recipe
 * @param a        primary position (origin, centre, hit point)
 * @param b        secondary position or direction, depending on the kind
 * @param radius   size of area effects
 * @param strength recipe-specific: particle count, stacks, charge fraction, phase...
 */
public record VfxPacket(Kind kind, long seed, int rarity, String delivery, List<String> elements,
                        Vec3 a, Vec3 b, float radius, float strength, boolean muted) {
    /** rf494: muted (a silent piece's property, artifact.Muffle) plays its look with no sound. */
    public VfxPacket(Kind kind, long seed, int rarity, String delivery, List<String> elements, Vec3 a, Vec3 b, float radius, float strength) {
        this(kind, seed, rarity, delivery, elements, a, b, radius, strength,
                com.jams.relicforge.artifact.Muffle.active() || (seed != 0 && com.jams.relicforge.artifact.Muffle.silentSeed(seed)));
    }

    public enum Kind {
        CAST, LINE, BEAM, BURST, IMPACT, RING, CONE, RAIN, ERUPTION, ORBIT, SWIRL,
        ZONE_RAIN, ZONE_PUDDLE, MARKS, PRISON, SUNDER, RUPTURE, SHATTER, CHARGE, HEAL,
        INFUSE, STRIKE, DASH, BLINK, WALL, TRAP, TRAP_TRIGGER, SWEEP, SUMMON,
        CONJURE, DISSOLVE, CHAKRAM, SHOCKWAVE, RISE, TETHER,
        /** Boons and triggers (core.role.BoonCue): strength is the cue, radius the boon's magnitude or the trigger index. */
        BOON,
        /** The tempest rite (rf63): the cloud over the bearer (radius its size) and a strike from it (a to b). */
        STORM_CLOUD, STORM_STRIKE,
        /** A standing portal (rf67): a its centre, b one block along its facing, radius and strength its half width and height. */
        PORTAL, PORTAL_CLOSE,
        /**
         * A conjured block on its way into place (rf82): a its block's corner, b where it starts from (an offset in
         * blocks; zero to grow in place), radius its delay in ticks, strength its block state id.
         */
        CONJURE_RISE,
        /** A conjured block crumbling as it melts or breaks (rf82): a its centre, strength its block state id. */
        CRUMBLE,
        /**
         * Orbiting constructs (rf89; {@code ORBIT} is the ring's state, sent each pulse: a the caster's feet, b
         * (caster entity id, mask of constructs away being hurled, form index + 16 when the ring just formed), radius
         * the ring's). A construct striking something: a where, b the way it was moving, strength the form index (+ 8
         * when it swatted a projectile). One hurled: a from, b to, radius its flight in ticks, strength
         * construct * 16 + 8 if it lands on a block + form index. The ring ending: a the caster's feet, b (entity id, 0, 0).
         */
        ORBIT_HIT, ORBIT_LOOSE, ORBIT_END,
        /**
         * An established domain (rf91). OPEN: a its centre block's corner, radius its radius, strength how long it
         * stands (ticks). CLOSE: the same centre and radius, strength 1 if it was cracked open. STRIKE: a sure-hit
         * shard torn from the wall at a, landing on b after radius ticks.
         */
        DOMAIN_OPEN, DOMAIN_CLOSE, DOMAIN_STRIKE,
        /**
         * The verdant element (rf96): vines holding a creature (a its feet, b (width, height, hold ticks), strength its
         * entity id), and tendrils bursting out of the ground round a strike (a the point, radius its size).
         */
        VINES, SPROUT,
        /** A nullification zone (rf97e): a its centre, radius its size, b.x and b.y its age and life in ticks. */
        NULL_ZONE,
        /** A duel (rf97f): the ground takes someone (a their feet, radius and strength their width and height), the arena
         *  rises (a its centre, radius its size, strength -1 the landing or the wall course) and the ground gives them back. */
        DUEL_TAKE, DUEL_ARENA, DUEL_RETURN,
        /**
         * Element kinesis (rf99, cast.Kinesis): a held mass's state (MASS), material pulled into it (PULL), the mass let go
         * (THROW), cracked as a whip (WHIP), and a borrowed block going back (RETURN). See cast.Visuals for each one's fields.
         */
        KINESIS_MASS, KINESIS_PULL, KINESIS_THROW, KINESIS_WHIP, KINESIS_RETURN,
        /**
         * Martial arts (cast.martial). WAVE: a flying slash from a, b its velocity a tick, radius its half width,
         * strength its flight in ticks. THROW: a weapon in flight from a to b over radius ticks; strength the thrower's
         * entity id * 4 + 0 out, 1 stuck, 2 coming home. SEAM: severance's cut from a to b, radius 0 for the tell or the
         * seam's life in ticks. CUTS: a thousand cuts round a, radius its size, strength its ticks. ROAR: a warcry at a,
         * radius its reach. MARK: a rend mark on the creature at a (strength its entity id, radius the marks it carries),
         * or the marks ruptured (radius -1). GUARD: a riposte's guard at a facing b (radius 0 raised, 1 a parry). STEP:
         * a blade dance's flicker from a to b. SLAM: a creature slammed at a, b the way it was flying, radius its size.
         * LAUNCH: a creature thrown up from a, b its velocity.
         */
        ART_WAVE, ART_THROW, ART_SEAM, ART_CUTS, ART_ROAR, ART_MARK, ART_GUARD, ART_STEP, ART_SLAM, ART_LAUNCH,
        /**
         * Stopped time (rf124, rank.StillTime). OPEN: a its centre, b (caster entity id, ticks, kind: 0 the World Stops,
         * 1 a stasis field), radius its size, strength how hard held blows land. CLOSE: the same centre, b (caster id, 0,
         * kind). HIT: a blow held on a creature at a, struck from b, radius its weight (0 to 4), strength 1 when it lands.
         */
        STILL_OPEN, STILL_CLOSE, STILL_HIT,
        /**
         * Starfall (rf124, rank.Starfall). MARK: a the strike point, b where the star shows in the sky, radius the crater,
         * strength ticks until it lands.
         * FALL: the meteor from a to b, radius the crater, strength its flight in ticks. IMPACT: a the strike point,
         * radius the crater (sent before the ground is taken, so the client can throw it).
         */
        STAR_MARK, STAR_FALL, STAR_IMPACT,
        /** A thrown Armoury weapon striking (rf124): a where, b its motion, radius its form index, strength 1 if it hit a creature. */
        ARMS_LODGE,
        /**
         * An inversion bubble (rf124, rank.Inversion), repeated while it stands: a its centre, b the way gravity
         * points in it scaled by (the caster's entity id + 2), radius its size, strength ticks left (0: it ends).
         * Strength -1 is a creature slamming into what it fell onto instead: a where, b the way back out, radius how hard (0-1).
         */
        INVERSION,
        /**
         * A relic usurped (rf124, rank.Usurp): a where it was taken from, b.x the usurper's entity id, b.y 1 when it
         * breaks into a kept shard, radius the victim's height. The packet's genome is the relic taken.
         */
        USURP,
        /**
         * Unbound (rf125, rank.Unbound), repeated while it lasts: a the player, b.x their entity id, strength ticks
         * left (0: it ends, the gold burns out).
         */
        UNBOUND,
        /**
         * Pantheon (rf125, rank.Pantheon): an ally answering the call, from a to b, radius its height; strength 0 for
         * one called to your side, 1 for an enemy swayed where it stands.
         */
        PANTHEON,
        /**
         * A singularity (rf125, rank.Singularity), repeated while it stands: a its centre, b.x the caster's entity id,
         * radius how hard it pulls, strength ticks left.
         */
        SINGULARITY,
        /** A block torn loose by a singularity: a the block's centre, b the singularity's centre, strength the block state id. */
        SINGULARITY_TEAR,
        /** A singularity collapsing: a its centre, radius how hard it pulled (and so how hard it throws back). */
        SINGULARITY_COLLAPSE,
        /**
         * A Nullspace field (rf445, nullspace.NullspaceService), repeated while it's up: a its centre, b.x the bearer's
         * entity id, b.y its poise (0 to 1), radius its reach, strength ticks to keep it (0: it drops).
         */
        NULL_FIELD,
        /**
         * Something the Nullspace stopped: a where, b the field's centre (or the point's), radius its size; strength 0 a
         * thing held, 1 a shot sent back, 2 a thing unmade (an erasure, or a known creature shut out), 3 the field's poise
         * breaking (a and b its centre, radius its reach).
         */
        NULL_STOP,
        /**
         * A Nullspace point, repeated while it stands: a its centre, b.x the owner's entity id, b.y its kind (0 pull,
         * 1 push, 2 erasure), radius its reach, strength ticks left (0: it ends).
         */
        NULL_POINT,
        /**
         * A fault line (rf125, rank.FaultLine), one column at a time: a the top of the column, b the way the crack runs,
         * radius its width; strength the depth when it opens (sent before the ground is taken), minus the depth when it shuts.
         */
        FAULT,
        /**
         * A tidal wall (rf125, rank.TidalWall), repeated as it rolls: a the front's centre, b its motion per tick (zero
         * while it rises), radius its width, strength how risen (0 to 1), or -1 when it breaks.
         */
        TIDE,
        /** A perfect parry (rf125, rank.Foresight): a where the blow was met, b the way it came from. */
        PERFECT_PARRY,
        /**
         * Blight (rf126, rank.Blight), one column at a time: a the top of the column; b.x 0 when it's eaten (strength
         * the block that was there), 1 when it's covered (strength the new block), 2 when it recedes (strength the
         * blight's block). Strength -1 is where it starts.
         */
        BLIGHT,
        /**
         * Second Sky (rf126, rank.SecondSky), repeated while it holds: a where it was unleashed, b.x the caster's entity
         * id, radius its size, strength ticks left (0: it ends).
         */
        SECOND_SKY,
        /**
         * A doppelganger (rf126, rank.Doppelgangers): a where it stands, b its owner's feet, radius its height; strength
         * 1 as it stands up out of their shadow, 0 as it comes apart.
         */
        DOPPELGANGER,
        /**
         * A familiar (rf126, rank.Familiar): a where it is, b its owner's middle, radius its height; strength 1 as it
         * hatches, 0 as it goes back into the relic.
         */
        FAMILIAR,
        /**
         * Undoing (rf127, rank.Undoing): with strength 0 or more, a the centre, radius its reach, strength the wind's
         * ticks; with strength below 0, one block put back at a (its state id is -1 - strength).
         */
        UNDOING,
        /**
         * Possession (rf127, rank.Possession): a the possessor's eyes (or the creature, as they wake), b the creature's
         * middle (or their body), radius the creature's height; strength 1 as they go in, 0 as they wake.
         */
        POSSESSION,
        /**
         * A Behemoth (rf127, rank.Behemoth): strength 1 it rises at a (radius its width), 2 a slam at a (radius its
         * reach), 0 it crumbles at a (radius its width, b.y its height).
         */
        BEHEMOTH,
        /**
         * A siege engine (rf127, rank.SiegeEngine): strength 3 it rises at a facing b (radius its height); 0 a ballista
         * shot from a along b; 1 a trebuchet's boulder from a to b over radius ticks; 2 the boulder lands at a (radius
         * the blast).
         */
        SIEGE,
        /**
         * Slip Stream (rf127, rank.SlipStream) at a, the player radius tall: strength 0 sinking into a wall facing b,
         * 1 coming out of one facing b, 2 sinking through the floor, 3 rising out of it.
         */
        SLIP,
        /**
         * Twin relics (rf127, rank.TwinBond): strength 0 a twin's echo from a (the eyes) along b; 1 a blow shared
         * along the thread from a to b; 2 the thread between linked bearers, a to b; 3 (to one player only) look
         * through the eyes of entity b.x for radius ticks; 4 a swap, from a to b.
         */
        TWIN,
        /**
         * A shot in flight doing something besides landing (rf201, entity.RelicProjectile); strength says what (the
         * SHOT_* codes in cast.Visuals). Bounce: a where, b the surface's normal, radius how fast it was going. Glance:
         * a where it struck, b its new motion, radius how fast it was going. Stick: a where, b the surface's normal,
         * radius the fuse in ticks. Turn: a where it turns for home. Catch: a the caster's hand, b its motion. Split: a
         * the burst, b the normal it splits round, radius how many fragments. Fizzle: a where it gave out.
         */
        SHOT,
        /**
         * A delivery's own look from its settings (rf257, cast.Visuals.look, client.vfx.DeliveryLooks); strength is the
         * look's index in core.cast.DeliverySpec.LOOKS times 16 plus a variant. Breath: a the mouth, b the aim scaled
         * by the cone's width in degrees, radius its reach. Nova and thorns: a the centre, radius the reach. Rail: a the
         * hand, b where it ends, radius how many it struck. Searing: a the hand, b where the beam ends. Rift: a where the
         * blink began, b where it ended. Meteor: variant 0 the warning (a where it lands, radius the blast, b.x the
         * ticks until it does), variant 1 the landing (a where, radius the blast).
         */
        LOOK,
        /**
         * A newer power's small moment (rf256, core.visual.PowerCue): strength is the cue plus 256 times its theme; a,
         * b and radius as each cue says. A resource cue's seed is the resource's colour.
         */
        CUE,
        /** The world primitives' own cues (rf254): strength says which (the WORKS_* codes in cast.Visuals, with their fields). */
        WORKS,
        /**
         * A data element's hit (rf255, cast.ElementHits): a the creature's feet, b (its width, its height, the cue's index in
         * ElementBook.HIT_CUES or -1), strength its entity id; the packet's one element is the element hitting.
         */
        ELEMENT_HIT,
        /**
         * A Gatehouse's membrane (rf401, rune.Gatehouses): a standing portal filling a rectangular frame, a its centre, b
         * one block along its facing, radius and strength its half width and height. Closed with PORTAL_CLOSE.
         */
        FRAME_PORTAL,
        /**
         * Spilled blood (rf454, hemo.BloodPools): a standing pool at a (on the ground), radius its size, strength its
         * colour (0xRRGGBB). Re-sent every second while it lasts; left alone it soaks away.
         */
        BLOOD_POOL,
        /**
         * The Swarm cornerstone (swarm.SwarmService), one cloud's state, sent every few ticks: a its centre, b (the entity
         * it hangs on, or -1; squad + 16 * mode, core.swarm.SwarmLook; motes), radius its size, strength the entity it is
         * stinging (or -1). The client keeps it until it hears nothing for a while.
         */
        SWARM,
        /**
         * A swarm moment (swarm.SwarmService): a where, b a second point (where a lance lands, where a mote flies from),
         * radius a size, strength which (core.swarm.SwarmLook's FX_ codes).
         */
        SWARM_FX,
        /**
         * A transmutation circle (the Transmutation cornerstone, transmute.TransmuteService): a its centre on the ground,
         * b the way it faces, radius its radius, strength the ground's index (core.transmute.Ground) plus 16 once the
         * ground answers (0: the circle being drawn by the clap).
         */
        TRANSMUTE,
        /**
         * A channelled beam held on (rf476, client.vfx.HeldBeams), sent with every pulse: a the hand, b where it ends,
         * radius its power, index and style packed by core.visual.BeamLook.pack, strength the caster's entity id. The
         * client keeps one beam per caster, relic and index alive between pulses, following the caster's aim.
         */
        HELD_BEAM
    }

    public static void encode(VfxPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeLong(msg.seed);
        buf.writeByte(msg.rarity);
        buf.writeUtf(msg.delivery, 64);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
        writeVec(buf, msg.a);
        writeVec(buf, msg.b);
        buf.writeFloat(msg.radius);
        buf.writeFloat(msg.strength);
        buf.writeBoolean(msg.muted);
    }

    public static VfxPacket decode(FriendlyByteBuf buf) {
        Kind kind = buf.readEnum(Kind.class);
        long seed = buf.readLong();
        int rarity = buf.readByte();
        String delivery = buf.readUtf(64);
        int n = Math.min(8, buf.readVarInt());
        List<String> elements = new ArrayList<>(n);
        for (int i = 0; i < n; i++) elements.add(buf.readUtf(32));
        return new VfxPacket(kind, seed, rarity, delivery, elements, readVec(buf), readVec(buf), buf.readFloat(), buf.readFloat(), buf.readBoolean());
    }

    public static void handle(VfxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        // Lodestone's particle classes are client-only; keep them off dedicated servers.
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.ClientMuffle.run(msg.muted, () -> com.jams.relicforge.client.vfx.RelicVfx.play(msg)));
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}
