package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * The inside's visual cues, server side: one method per cue, each sending a small {@link InsideFxPacket} to whoever is
 * near enough to see it (or to one player, for the per-player sights the ring's wrap-around needs), drawn with Lodestone
 * by client.archivist.inside.InsideVfx. Nothing here changes play.
 */
public final class InsideCues {
    private InsideCues() {}

    // ---- cue ids (InsideVfx switches on these) ------------------------------------------------------------------------
    public static final int POUR_BEAM = 0, POUR_BURST = 1, SPLASH = 2, WELL = 3, PAD_STAND = 4, PAD_LIGHT = 5, INDEX_TRAIL = 6,
            PAGE_WALL = 7, LIFT_GATHER = 8, LIFT_RIDER = 9, GAZE = 10, SWALLOWED = 11, FEVER_RISING = 12, FEVER_SURGE = 13,
            FEVER_SHIELD = 14, BOARD_CALL = 15, BOARD_RING = 16, LANCE = 17, RECALL = 18, FINALE = 19, CELL_SPAWN = 20,
            CELL_GILD = 21, CELL_CRUMBLE = 22, CELL_WEAK = 23, CELL_DRINK = 24, INK_SPLASH = 25, INK_TRAIL = 26, INK_ERASE = 27,
            INK_DEATH = 28, ENGULF = 29, CENSOR_EDGE = 30, CENSOR_DEATH = 31, NET_BURST = 32, NET_HOLD = 33, MENDER = 34,
            HEART_SHED = 35, HEART_ROUSE = 36, HEART_DUST = 37, HEART_STUN = 38, HEART_LAND = 39, HEART_WALL = 40,
            HEART_SLAM = 41, HEART_SQUEEZE = 42, HEART_BURST_UP = 43, HEART_BURST_RING = 44, TENDRIL_SWEEP_TELL = 45,
            TENDRIL_TELL = 46, TENDRIL_SLAM = 47, TENDRIL_DEATH = 48;
    // ring two, the Stacks' ground (its seeded library, G3A/G4A): ids from 120 so the rings' blocks don't collide
    public static final int BOOK_LIFT = 120, STACK_CREAK = 121, STACK_FALL = 122, RESHELVE = 123, READING_WAKE = 124,
            MARK_HINT = 125, SHELF_PULL = 126, INDEX_PATH = 127;
    /** Ring one's obstacles (the flesh ring, FleshPlan): numbered from 100 to keep clear of the other rings' cues. */
    public static final int GATE_BEAT = 100, CRUST_BURN = 101, CYST_BURST = 102, CANAL_FLOW = 103;

    /** {@link #POUR_BURST} kinds: what the Font just finished. */
    public static final int DOOR = 0, BATTERY = 1, SPAWNER = 2, EYE = 3, INDEX = 4, SEAL = 5;
    /** Cell looks for {@link #CELL_SPAWN}: blighted, gold, ink (ring three), sculk (the Heart's room). */
    public static final int BLIGHT = 0, GOLD = 1, INK = 2, SCULK = 3;

    /** How far an everyday cue is seen; the Heart's room and the great eyes carry further. */
    public static final double NEAR = 64, FAR = 128;

    // ---- the Font --------------------------------------------------------------------------------------------------

    /** A stream of Font from the hand to where it pours. */
    public static void pourBeam(ServerLevel level, Vec3 from, Vec3 to) {
        near(level, POUR_BEAM, from, NEAR, 0, 0, 0, to);
    }

    /** A poured feature gives: a door opens, a battery lights, a spawner is cleansed, a great eye opens, an index or seal is lit. */
    public static void pourBurst(ServerLevel level, Vec3 at, int kind, double radius) {
        near(level, POUR_BURST, at, kind == EYE ? FAR : NEAR, (float) radius, 0, kind);
    }

    /** Font splashed over a player: a Marker's tag washes off. */
    public static void splash(ServerLevel level, Entity who) {
        near(level, SPLASH, who.position(), NEAR, who.getBbHeight(), 0, 0);
    }

    /** Drinking from a well: the Font drawn up into the drinker. */
    public static void well(ServerLevel level, Entity who) {
        near(level, WELL, who.position(), NEAR, who.getBbHeight(), 0, 0);
    }

    /** Standing on a lit put-back pad: light gathering round the stander. */
    public static void padStand(ServerLevel level, Entity who) {
        near(level, PAD_STAND, who.position(), NEAR, who.getBbHeight(), 0, 0);
    }

    /** A lit pad seen from far off: a column of light over (x, y, z), for one player. */
    public static void padLight(ServerPlayer p, double x, double y, double z) {
        to(p, PAD_LIGHT, x, y, z, 0, 0, 0);
    }

    /** A lit index stone's trail toward its great eye, for one player: motes every other block, the lit ones by {@code phase}. */
    public static void indexTrail(ServerPlayer p, Vec3 from, Vec3 to, int phase) {
        to(p, INDEX_TRAIL, from.x, from.y, from.z, 0, 0, phase, to);
    }

    // ---- the rings' dangers -----------------------------------------------------------------------------------------

    /** The Page-turn's edge at (x, y, z), {@code halfHeight} tall each way and {@code halfWidth} across the ring, for one player. */
    public static void pageWall(ServerPlayer p, double x, double y, double z, double halfHeight, double halfWidth) {
        to(p, PAGE_WALL, x, y, z, (float) halfHeight, (float) halfWidth, 0);
    }

    /** A lift gathering round a great eye at (x, y, z), {@code radius} across; {@code phase} turns the ring, for one player. */
    public static void liftGather(ServerPlayer p, double x, double y, double z, double radius, double phase) {
        to(p, LIFT_GATHER, x, y, z, (float) radius, (float) phase, 0);
    }

    /** Someone riding a lift up: they trail soft light. */
    public static void liftRider(ServerLevel level, Entity who) {
        near(level, LIFT_RIDER, who.position(), NEAR, 0, 0, 0);
    }

    /** The Gaze's burning column on the floor at (x, y, z), {@code radius} across, for one player. */
    public static void gaze(ServerPlayer p, double x, double y, double z, double radius) {
        to(p, GAZE, x, y, z, (float) radius, 0, 0);
    }

    /** Swallowed by a rift and spat back up at (x, y, z). */
    public static void swallowed(ServerLevel level, double x, double y, double z) {
        near(level, SWALLOWED, new Vec3(x, y, z), NEAR, 0, 0, 0);
    }

    /** The fever rising round a player: heat shimmer and drifting ash. */
    public static void feverRising(ServerLevel level, Entity who) {
        near(level, FEVER_RISING, who.position(), NEAR, 0, 0, 0);
    }

    /** The fever's surge round a player: licking flame, or the shield's crackle if they stand within a lit battery's reach. */
    public static void feverSurge(ServerLevel level, Entity who, boolean shielded) {
        near(level, FEVER_SURGE, who.position(), NEAR, 0, 0, shielded ? 1 : 0);
    }

    /** A lit battery's shield ring at (x, y, z), {@code radius} across, while the fever runs; {@code phase} 0 or 1 staggers it. */
    public static void feverShield(ServerLevel level, double x, double y, double z, double radius, int phase) {
        near(level, FEVER_SHIELD, new Vec3(x, y, z), FAR, (float) radius, phase, 0);
    }

    // ---- boarding ---------------------------------------------------------------------------------------------------

    /** A player calls the Archivist to a core: light bursts up round them. */
    public static void boardCall(ServerLevel level, Entity who) {
        near(level, BOARD_CALL, who.position(), FAR, 0, 0, 0);
    }

    /** The ring round a core the Archivist is reaching for, at (x, y, z), {@code radius} across. */
    public static void boardRing(ServerLevel level, double x, double y, double z, double radius, double phase) {
        near(level, BOARD_RING, new Vec3(x, y, z), Math.max(FAR, radius + 64), (float) radius, (float) phase, 0);
    }

    // ---- the Heart --------------------------------------------------------------------------------------------------

    /** A Font lance's beam from its ledge to {@code to}. */
    public static void lance(ServerLevel level, Vec3 from, Vec3 to) {
        near(level, LANCE, from, FAR, 0, 0, 0, to);
    }

    /** The Recall: every Finding given back, light pouring into the Heart's middle. */
    public static void recall(ServerLevel level, Vec3 c) {
        near(level, RECALL, c, FAR, 0, 0, 0);
    }

    /** All six lances at once: the Heart breaks. */
    public static void finale(ServerLevel level, Vec3 c) {
        near(level, FINALE, c, FAR, 0, 0, 0);
    }

    /** The Heart's plates come away: {@code big} when it sheds a stage of its armour, otherwise the cage giving as it falls. */
    public static void heartShed(ServerLevel level, Vec3 at, boolean big) {
        near(level, HEART_SHED, at, FAR, 0, 0, big ? 1 : 0);
    }

    /** The Heart rises for its last stand. */
    public static void heartRouse(ServerLevel level, Vec3 at) {
        near(level, HEART_ROUSE, at, FAR, 0, 0, 0);
    }

    /** The Heart's feet churn the floor ({@code under} the block beneath), {@code spread} across. */
    public static void heartDust(ServerLevel level, Vec3 at, BlockState under, double spread) {
        near(level, HEART_DUST, at, FAR, (float) spread, 0, Block.getId(under));
    }

    /** The Heart reels, stunned: dizzy motes over its head at {@code at}. */
    public static void heartStun(ServerLevel level, Vec3 at) {
        near(level, HEART_STUN, at, FAR, 0, 0, 0);
    }

    /** The Heart lands from its fall: a burst and a ring of shock out to {@code radius}. */
    public static void heartLand(ServerLevel level, Vec3 at, double radius) {
        near(level, HEART_LAND, at, FAR, (float) radius, 0, 0);
    }

    /** The Heart charges into a wall at {@code at}: its plating shatters there. */
    public static void heartWall(ServerLevel level, Vec3 at) {
        near(level, HEART_WALL, at, FAR, 0, 0, 0);
    }

    /** The Heart slams the floor at {@code at}: rings of broken floor out to {@code radius}. */
    public static void heartSlam(ServerLevel level, Vec3 at, double radius, BlockState under) {
        near(level, HEART_SLAM, at, FAR, (float) radius, 0, Block.getId(under));
    }

    /** The Heart squeezes whoever it holds. */
    public static void heartSqueeze(ServerLevel level, Entity who) {
        near(level, HEART_SQUEEZE, who.position().add(0, who.getBbHeight() * 0.5, 0), FAR, 0, 0, 0);
    }

    /** The last stand's burst winding up at {@code at}. */
    public static void heartBurstUp(ServerLevel level, Vec3 at) {
        near(level, HEART_BURST_UP, at, FAR, 0, 0, 0);
    }

    /** The last stand's burst ring at radius {@code radius} round (x, floor, z); {@code phase} staggers its motes. */
    public static void heartBurstRing(ServerLevel level, double x, double floor, double z, double radius, int phase) {
        near(level, HEART_BURST_RING, new Vec3(x, floor, z), FAR + radius, (float) radius, phase, 0);
    }

    /** A tendril's sweep, about to come: its path lit on the floor (up to {@link InsideFxPacket#MAX_POINTS} points). */
    public static void tendrilSweepTell(ServerLevel level, Vec3[] path) {
        if (path.length == 0) return;
        near(level, TENDRIL_SWEEP_TELL, path[0], FAR, 0, 0, 0, path);
    }

    /** The spot a tendril is about to slam, ringed on the floor at {@code radius}; {@code age} turns the ring. */
    public static void tendrilTell(ServerLevel level, Vec3 at, double radius, int age) {
        near(level, TENDRIL_TELL, at, FAR, (float) radius, age, 0);
    }

    /** A tendril's slam lands. */
    public static void tendrilSlam(ServerLevel level, Vec3 at, BlockState under) {
        near(level, TENDRIL_SLAM, at, FAR, 0, 0, Block.getId(under));
    }

    /** A tendril dies or withers. */
    public static void tendrilDeath(ServerLevel level, Vec3 at) {
        near(level, TENDRIL_DEATH, at, FAR, 0, 0, 0);
    }

    // ---- cells ------------------------------------------------------------------------------------------------------

    /** A cell comes into being, in one of the looks {@link #BLIGHT}, {@link #GOLD}, {@link #INK}, {@link #SCULK}. */
    public static void cellSpawn(ServerLevel level, Entity c, int look) {
        near(level, CELL_SPAWN, mid(c), NEAR, c.getBbWidth(), c.getBbHeight(), look);
    }

    /** A cell turns gold: its spawner, desk or rack is cleansed. */
    public static void cellGild(ServerLevel level, Entity c) {
        near(level, CELL_GILD, mid(c), NEAR, c.getBbWidth(), c.getBbHeight(), 0);
    }

    /** A cell crumbles away when its desk or rack is cleansed: to wax and ash, or ({@code ink}) to ink and ash. */
    public static void cellCrumble(ServerLevel level, Entity c, boolean ink) {
        near(level, CELL_CRUMBLE, mid(c), NEAR, c.getBbWidth(), c.getBbHeight(), ink ? 1 : 0);
    }

    /** A weakened cell sheds flakes of the seal's wax. */
    public static void cellWeak(ServerLevel level, Entity c) {
        near(level, CELL_WEAK, mid(c), NEAR, c.getBbWidth(), c.getBbHeight(), 0);
    }

    /** A cell drinks from a well. */
    public static void cellDrink(ServerLevel level, Entity c) {
        near(level, CELL_DRINK, mid(c), NEAR, c.getBbWidth(), 0, 0);
    }

    /** Ink thrown over {@code e} (a Redactor's strike, a Quill's pin); {@code size} 0..1 how much. */
    public static void inkSplash(ServerLevel level, Entity e, double size) {
        near(level, INK_SPLASH, e.position().add(0, e.getBbHeight() * 0.55, 0), NEAR, (float) size, e.getBbHeight(), 0);
    }

    /** A drip of ink behind a diving Quill. */
    public static void inkTrail(ServerLevel level, Vec3 at) {
        near(level, INK_TRAIL, at, NEAR, 0, 0, 0);
    }

    /** A placed block struck out by a Redactor (its middle at {@code at}). */
    public static void inkErase(ServerLevel level, Vec3 at) {
        near(level, INK_ERASE, at, NEAR, 0, 0, 0);
    }

    /** An ink cell dies: a Redactor's slab ({@code halfWidth} across) or a Quill ({@code flakes}: with ash). */
    public static void inkDeath(ServerLevel level, Vec3 at, double halfWidth, boolean flakes) {
        near(level, INK_DEATH, at, NEAR, (float) halfWidth, 0, flakes ? 1 : 0);
    }

    /** An Engulfer digests whoever it holds. */
    public static void engulf(ServerLevel level, Entity who) {
        near(level, ENGULF, who.position().add(0, who.getBbHeight() * 0.5, 0), NEAR, 0, 0, 0);
    }

    /** A Censor's blank, edged at {@code radius} round {@code c}. */
    public static void censorEdge(ServerLevel level, Vec3 c, double radius) {
        near(level, CENSOR_EDGE, c, NEAR, (float) radius, 0, 0);
    }

    /** A Censor dies and its blank lifts. */
    public static void censorDeath(ServerLevel level, Vec3 c, double radius) {
        near(level, CENSOR_DEATH, c, NEAR, (float) radius, 0, 0);
    }

    /** A Swarmer's net flung over the floor at {@code at}, {@code radius} across. */
    public static void netBurst(ServerLevel level, Vec3 at, double radius, boolean gold) {
        near(level, NET_BURST, at, NEAR, (float) radius, 0, gold ? 1 : 0);
    }

    /** A net holding: its strands glint; {@code time} turns them. */
    public static void netHold(ServerLevel level, Vec3 at, double radius, boolean gold, long time) {
        near(level, NET_HOLD, at, NEAR, (float) radius, (float) (time % 100000), gold ? 1 : 0);
    }

    /** A Mender at work: sealing a door ({@code sealing}) or draining a battery. */
    public static void mender(ServerLevel level, Entity m, boolean sealing) {
        near(level, MENDER, m.position(), NEAR, 0, 0, sealing ? 1 : 0);
    }

    // ---- ring three's seeded ground (G3A): ids 200.. kept apart from the other rings' ------------------------------------
    public static final int THREE_INK = 200, THREE_BLOT = 201, THREE_FOLD = 202, THREE_GATE = 203;

    /**
     * Ink in a gutter along (x0, z0)-(x1, z1) at y, for one player: welling up before the tide ({@code deep} false), or
     * risen, its glossy surface rippling.
     */
    public static void threeInk(ServerPlayer p, double x0, double y, double z0, double x1, double z1, boolean deep) {
        to(p, THREE_INK, x0, y, z0, 0, 0, deep ? 1 : 0, new Vec3(x1, y, z1));
    }

    /** A blot over (x0, z0)-(x1, z1) at y, for one player: its written words fading before it's erased ({@code back} false), or written back. */
    public static void threeBlot(ServerPlayer p, double x0, double y, double z0, double x1, double z1, boolean back) {
        to(p, THREE_BLOT, x0, y, z0, 0, 0, back ? 1 : 0, new Vec3(x1, y, z1));
    }

    /** A folding leaf's crease along (x0, z0)-(x1, z1) at y, for one player: creaking before it lifts (0), or folding (1). */
    public static void threeFold(ServerPlayer p, double x0, double y, double z0, double x1, double z1, int phase) {
        to(p, THREE_FOLD, x0, y, z0, 0, 0, phase, new Vec3(x1, y, z1));
    }

    /** A seal gate poured open: its wax passage (corner to corner, a to b) melts away. */
    public static void threeGate(ServerLevel level, Vec3 a, Vec3 b) {
        near(level, THREE_GATE, a, NEAR, 0, 0, 0, b);
    }

    // ---- ring two, the Stacks' ground --------------------------------------------------------------------------------

    /** A book lift's platform at (x, y, z): light gathering as {@code progress} (0..1) fills, a column up (or down) the shaft {@code height} tall. */
    public static void bookLift(ServerLevel level, double x, double y, double z, double height, float progress, boolean up) {
        near(level, BOOK_LIFT, new Vec3(x, y, z), NEAR, (float) height, progress, up ? 1 : 0);
    }

    /**
     * Falling stacks about to come down: dust and loose pages shaken off the shelf's face at (x, y, z), {@code halfLen}
     * along, a few chips of books slipping out toward {@code out} (+1 / -1 along z, 0 a gap's lintel), for one player.
     */
    public static void stackCreak(ServerPlayer p, double x, double y, double z, float halfLen, float out) {
        to(p, STACK_CREAK, x, y, z, halfLen, out, 0);
    }

    /**
     * Falling stacks down over the box from {@code a} to {@code b}: the stack tipping out of its shelf and the books
     * landing, for one player. {@code tip}: 1 it tips from the box's low-z side toward +z, 2 from its high-z side toward
     * -z, 0 a gap's lintel dropping straight in.
     */
    public static void stackFall(ServerPlayer p, Vec3 a, Vec3 b, int tip) {
        to(p, STACK_FALL, a.x, a.y, a.z, 0, 0, tip, b);
    }

    /** A reshelving section sliding to its next arrangement: dust along the box from {@code a} to {@code b}, for one player. */
    public static void reshelve(ServerPlayer p, Vec3 a, Vec3 b) {
        to(p, RESHELVE, a.x, a.y, a.z, 0, 0, 0, b);
    }

    /** A reading room woken by noise: a ring of the Archivist's script rushing out from {@code at}, {@code radius} across. */
    public static void readingWake(ServerLevel level, Vec3 at, double radius) {
        near(level, READING_WAKE, at, NEAR, (float) radius, 0, 0);
    }

    /** A margin note flashing its place in the catalogue's order at (x, y, z): {@code pulses} rings (its place), gold if lit, for one player. */
    public static void markHint(ServerPlayer p, double x, double y, double z, int pulses, boolean lit) {
        to(p, MARK_HINT, x, y, z, lit ? 1 : 0, 0, pulses);
    }

    /** A shelf pulled out across a gap, from {@code a} to {@code b}: glints running along it. */
    public static void shelfPull(ServerLevel level, Vec3 a, Vec3 b) {
        near(level, SHELF_PULL, a, NEAR, 0, 0, 0, b);
    }

    /** A lit index stone's way through the maze to its eye, turn by turn (at most {@link InsideFxPacket#MAX_POINTS} + 1 points), for one player. */
    public static void indexPath(ServerPlayer p, Vec3[] pts, int phase) {
        if (pts.length < 2) return;
        Vec3[] more = java.util.Arrays.copyOfRange(pts, 1, Math.min(pts.length, InsideFxPacket.MAX_POINTS + 1));
        to(p, INDEX_PATH, pts[0].x, pts[0].y, pts[0].z, 0, 0, phase, more);
    }

    // ---- ring one's obstacles (the flesh ring) ----------------------------------------------------------------------

    /** A sphincter gate on the beat: its leaf {@code width} across at {@code c} gaping open, or clenching shut. */
    public static void gateBeat(ServerLevel level, Vec3 c, double width, boolean open) {
        near(level, GATE_BEAT, c, NEAR, (float) width, 0, open ? 1 : 0);
    }

    /** Font poured into a crust wall: it sizzles where the beam lands; burnt through, fire runs {@code width} across it. */
    public static void crustBurn(ServerLevel level, Vec3 at, double width, boolean through) {
        near(level, CRUST_BURN, at, through ? FAR : NEAR, (float) width, 0, through ? 1 : 0);
    }

    /** A cyst bursts, {@code radius} round: a gout of the Blight's fluid and smoke. */
    public static void cystBurst(ServerLevel level, Vec3 at, double radius) {
        near(level, CYST_BURST, at, NEAR, (float) radius, 0, 0);
    }

    /** A canal's current past someone standing in it, the way it runs along the ring ({@code dir} +1 or -1). */
    public static void canalFlow(ServerLevel level, Vec3 at, int dir) {
        near(level, CANAL_FLOW, at, NEAR, dir, 0, dir > 0 ? 0 : 1);
    }

    // ---- the guardians (G6A) ----------------------------------------------------------------------------------------
    /** The guardians' shared cues; each guardian's own cues are numbered in its own block (PhagocyteCues, CuratorCues, ScrivenerCues). */
    public static final int GUARD_WAKE = 300, GUARD_FALL = 301, GUARD_HELD = 302;
    public static final int PHAGOCYTE_CUES = 310, CURATOR_CUES = 330, SCRIVENER_CUES = 350;
    /** The Heart's fight polished (Region 7): its own cue file, archivist.inside.heart.HeartCues, thirty ids from here. */
    public static final int HEART_CUES = 370;

    /** Ring {@code ring}'s guardian wakes at (its battery) {@code at}; the shockwave runs {@code radius}. */
    public static void guardWake(ServerLevel level, Vec3 at, double radius, int ring) {
        near(level, GUARD_WAKE, at, FAR, (float) radius, 0, ring);
    }

    /** A guardian falls at {@code at}, {@code size} tall: the Font bursts out. */
    public static void guardFall(ServerLevel level, Vec3 at, double size, int ring) {
        near(level, GUARD_FALL, at, FAR, (float) size, 0, ring);
    }

    /** A pour into a held battery sputters. */
    public static void guardHeld(ServerLevel level, Vec3 at) {
        near(level, GUARD_HELD, at, NEAR, 0, 0, 0);
    }

    // ---- sending ----------------------------------------------------------------------------------------------------

    private static Vec3 mid(Entity e) {
        return e.position().add(0, e.getBbHeight() * 0.5, 0);
    }

    /** Sends cue {@code cue} to everyone within {@code range} of {@code at} (the guardians' own cue files go through here too). */
    public static void near(ServerLevel level, int cue, Vec3 at, double range, float a, float b, int c, Vec3... more) {
        InsideFxPacket m = new InsideFxPacket(cue, at.x, at.y, at.z, offsets(at.x, at.y, at.z, more), a, b, c);
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(at.x, at.y, at.z, range, level.dimension())), m);
    }

    public static void to(ServerPlayer p, int cue, double x, double y, double z, float a, float b, int c, Vec3... more) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new InsideFxPacket(cue, x, y, z, offsets(x, y, z, more), a, b, c));
    }

    private static float[] offsets(double x, double y, double z, Vec3[] more) {
        int n = Math.min(InsideFxPacket.MAX_POINTS, more.length);
        float[] pts = new float[n * 3];
        for (int i = 0; i < n; i++) {
            pts[i * 3] = (float) (more[i].x - x);
            pts[i * 3 + 1] = (float) (more[i].y - y);
            pts[i * 3 + 2] = (float) (more[i].z - z);
        }
        return pts;
    }
}
