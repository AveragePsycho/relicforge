package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.horde.FlowField;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.entity.BloomedProxy;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.GameType;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/**
 * The horde (outbreak brief B) on a real level: its terrain reader sees the plot's blocks as the core's tests assume
 * (stand on a floor, a pane is a wall, a 3-high wall is a climb), and a field spread across them reaches round it.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class HordeGameTests {
    private HordeGameTests() {}

    @GameTest(template = "testbench_empty", timeoutTicks = 100)
    public static void theHordeReadsARealLevel(GameTestHelper t) {
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0));
        var level = t.getLevel();
        for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++) level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        for (int z = 0; z < 32; z++)
            for (int y = 0; y < 3; y++) level.setBlock(o.offset(16, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        level.setBlock(o.offset(4, 0, 4), Blocks.GLASS_PANE.defaultBlockState(), 2);
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(o.getX() - 2, o.getY() - 3, o.getZ() - 2, o.getX() + 34, o.getY() + 8, o.getZ() + 34));
        try {
            var nav = in.director.nav;
            for (int cx = o.getX() >> 4; cx <= (o.getX() + 31) >> 4; cx++)
                for (int cz = o.getZ() >> 4; cz <= (o.getZ() + 31) >> 4; cz++) nav.build(cx, cz);
            int a = nav.find(o.getX() + 2, o.getY(), o.getZ() + 2);
            if (a < 0) t.fail("no stand on the stone floor");
            if (nav.find(o.getX() + 4, o.getY(), o.getZ() + 4) >= 0) t.fail("stood inside a glass pane");
            int b = nav.find(o.getX() + 15, o.getY(), o.getZ() + 10);
            if (nav.linkDy(b, 0) != 3) t.fail("the 3-high wall should be a climb of 3, was " + nav.linkDy(b, 0));
            FlowField f = new FlowField(nav);
            int target = nav.find(o.getX() + 2, o.getY(), o.getZ() + 2);
            f.buildNow(new int[]{target}, new int[]{0}, 1, 2000);
            if (f.dist(nav.find(o.getX() + 12, o.getY(), o.getZ() + 12)) == Integer.MAX_VALUE) t.fail("field did not spread");
        } finally {
            HordeService.stop(level);
        }
        t.succeed();
    }

    /**
     * Hit proxies (W4) on a real level, one creative player among 60 crowd bodies: 48 of them get a proxy (the cap)
     * and keep it while the crowd shuffles round the player (the keep rank is 64); each proxy stands exactly on its
     * agent and nothing else moves it; a sword blow and an arrow on a proxy take the agent's hp; a kill pays once
     * (one kill counted, XP dropped, the agent gone, the proxy gone); a saved Bloomed coming into the level turns
     * into an agent. Its own batch: the horde is one per level.
     */
    @GameTest(template = "testbench_empty", timeoutTicks = 300, batch = "horde_proxies")
    public static void bloomedProxiesStandForTheCrowd(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0)).offset(-16, 0, -16);   // the plot's own (ticking) chunks
        for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++) {
                level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 4; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
        ServerPlayer p = MockPlayers.inLevel(t);
        p.setGameMode(GameType.CREATIVE);   // chased, never struck
        p.teleportTo(level, o.getX() + 16.5, o.getY(), o.getZ() + 16.5, 0, 0);
        level.getChunkSource().move(p);   // its connection isn't ticked, so the chunks round it must be told (entities tick there)
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(o.getX() - 2, o.getY() - 3, o.getZ() - 2, o.getX() + 34, o.getY() + 8, o.getZ() + 34));
        Runnable cleanup = () -> {
            HordeService.stop(level);
            level.getServer().getPlayerList().remove(p);
        };
        Horde h = in.director.horde;
        for (int cx = o.getX() >> 4; cx <= (o.getX() + 31) >> 4; cx++)
            for (int cz = o.getZ() >> 4; cz <= (o.getZ() + 31) >> 4; cz++) in.director.nav.build(cx, cz);
        for (int k = 0; k < 60; k++) {   // two rings round the player; seeds of Turned Dwellers (never elites)
            double a = k * 0.7, r = k < 30 ? 7 : 13;
            if (h.add((float) (o.getX() + 16.5 + Math.cos(a) * r), o.getY(), (float) (o.getZ() + 16.5 + Math.sin(a) * r),
                    0x1000L + k, in.director.tune.health) < 0) { cleanup.run(); t.fail("no nav for agent " + k); }
        }
        Set<Integer> first = new HashSet<>();
        int[] before = new int[3];
        BloomedProxy[] hit = new BloomedProxy[3];
        BloomedFacsimile[] saved = new BloomedFacsimile[1];
        t.startSequence()
                .thenExecuteAfter(40, guard(cleanup, () -> {
                    if (in.proxyCount() != 48) throw fail("proxies in use " + in.proxyCount() + ", expected the cap of 48");
                    for (int i = 0; i < h.size(); i++) if (h.proxied(i)) first.add(h.id(i));
                    if (first.size() != 48) throw fail("agents marked proxied " + first.size());
                    standOnAgents(in, h);
                }))
                .thenExecuteAfter(20, guard(cleanup, () -> {
                    // The crowd moved round the player; with 60 bodies inside the keep rank and radius none let go.
                    Set<Integer> now = new HashSet<>();
                    for (int i = 0; i < h.size(); i++) if (h.proxied(i)) now.add(h.id(i));
                    if (!now.equals(first)) throw fail("proxies churned: " + first.size() + " then " + now.size() + ", "
                            + now.stream().filter(id -> !first.contains(id)).count() + " new");
                    standOnAgents(in, h);
                    int n = 0;
                    for (int id : first) {
                        if (n == 3) break;
                        hit[n] = in.proxyOf(id);
                        before[n] = id;
                        n++;
                    }
                    // A sword blow (the player's melee damage source) and an arrow.
                    float hp0 = h.hp(h.index(before[0]));
                    if (!hit[0].hurt(level.damageSources().playerAttack(p), 3f)) throw fail("the sword blow was refused");
                    if (h.hp(h.index(before[0])) >= hp0) throw fail("a sword blow left the agent at " + hp0);
                    float hp1 = h.hp(h.index(before[1]));
                    Arrow arrow = new Arrow(level, p);
                    arrow.setPos(hit[1].getX() - 2, hit[1].getY() + 1.2, hit[1].getZ());
                    arrow.setDeltaMovement(2, 0, 0);
                    if (!hit[1].hurt(level.damageSources().arrow(arrow, p), 3f)) throw fail("the arrow was refused");
                    arrow.discard();
                    if (h.hp(h.index(before[1])) >= hp1) throw fail("an arrow left the agent at " + hp1);
                    // A kill: vanilla's death takes the agent, once.
                    before[2] = in.kills();
                    if (!hit[2].hurt(level.damageSources().playerAttack(p), 1000f)) throw fail("the killing blow was refused");
                    if (h.index(first.stream().skip(2).findFirst().get()) >= 0) throw fail("the killed proxy's agent lives on");
                }))
                .thenExecuteAfter(3, guard(cleanup, () -> {
                    if (in.kills() != before[2] + 1) throw fail("kills went " + before[2] + " -> " + in.kills() + ", expected one");
                    if (!hit[2].isRemoved()) throw fail("the dead proxy is still in the level (dead " + hit[2].isDeadOrDying()
                            + ", ticks " + hit[2].tickCount + ", entity ticking there " + level.isPositionEntityTicking(hit[2].blockPosition()) + ")");
                    if (level.getEntitiesOfClass(ExperienceOrb.class, hit[2].getBoundingBox().inflate(4)).isEmpty())
                        throw fail("the kill dropped no XP");
                    if (hit[2].hurt(level.damageSources().playerAttack(p), 5f)) throw fail("a dead proxy took a blow");
                    // A saved Bloomed (an egg, a chunk saved before W4) turns into an agent where it stands.
                    BloomedFacsimile b = ModEntities.BLOOMED.get().create(level);
                    if (b == null) throw fail("no Bloomed entity");
                    b.moveTo(o.getX() + 3.5, o.getY(), o.getZ() + 3.5, 0, 0);
                    b.bloom(0x2345L);
                    before[0] = h.size();
                    saved[0] = b;
                    level.addFreshEntity(b);
                }))
                .thenExecuteAfter(3, guard(cleanup, () -> {
                    if (!saved[0].isRemoved()) throw fail("the saved Bloomed is still an entity");
                    if (h.size() != before[0] + 1) throw fail("crowd went " + before[0] + " -> " + h.size() + ", expected one more");
                    cleanup.run();
                }))
                .thenSucceed();
    }

    /**
     * Crowd gore (R5) end to end on a real level: a player's sword blows on a proxy's left arm Break it (the HIT says
     * so, with the sword's style and family), the next blow takes it (a LOST event with the arm's bit), the body lives
     * on, and the wire the clients read carries the lost arm. The rules are the creatures' (LimbRules: an arm is 15%
     * of max health, Broken first, then gone); each blow here is 30% of max health. Its own batch: one horde a level.
     */
    @GameTest(template = "testbench_empty", timeoutTicks = 200, batch = "horde_limbs")
    public static void aProxysArmComesOff(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0)).offset(-16, 0, -16);
        for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++) {
                level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 4; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
        ServerPlayer p = MockPlayers.inLevel(t);
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(level, o.getX() + 16.5, o.getY(), o.getZ() + 16.5, 0, 0);
        level.getChunkSource().move(p);
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(o.getX() - 2, o.getY() - 3, o.getZ() - 2, o.getX() + 34, o.getY() + 8, o.getZ() + 34));
        Runnable cleanup = () -> {
            HordeService.stop(level);
            level.getServer().getPlayerList().remove(p);
        };
        Horde h = in.director.horde;
        for (int cx = o.getX() >> 4; cx <= (o.getX() + 31) >> 4; cx++)
            for (int cz = o.getZ() >> 4; cz <= (o.getZ() + 31) >> 4; cz++) in.director.nav.build(cx, cz);
        int id = h.add((float) (o.getX() + 19.5), o.getY(), (float) (o.getZ() + 16.5), 0x1000L, in.director.tune.health);
        if (id < 0) { cleanup.run(); t.fail("no nav for the agent"); return; }
        t.startSequence()
                .thenExecuteAfter(30, guard(cleanup, () -> {
                    BloomedProxy px = in.proxyOf(id);
                    if (px == null) throw fail("the agent got no proxy");
                    int i = h.index(id);
                    // It faces -x; its left is +z. The player stands 2 blocks to its front-left and looks at its upper arm.
                    h.setFace(id, (float) Math.PI);
                    double ax = h.x(i), ay = h.y(i), az = h.z(i);
                    p.teleportTo(level, ax - 2, ay, az + 0.25, 0, 0);
                    p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                            new net.minecraft.world.phys.Vec3(ax - 0.3, ay + 1.2, az + 0.25));
                    float blow = px.getMaxHealth() * 0.3f;
                    var log = h.combat().log;
                    int from = log.n;
                    if (!px.hurt(level.damageSources().playerAttack(p), blow)) throw fail("the first blow was refused");
                    int hit = find(log, from, id, com.jams.relicforge.core.horde.AgentEvents.HIT);
                    if (hit < 0) throw fail("no HIT event");
                    int arg = log.arg[hit];
                    if (com.jams.relicforge.core.horde.AgentEvents.hitLimb(arg) != com.jams.relicforge.core.horde.AgentEvents.LOST_ARM_L)
                        throw fail("the blow landed on limb bit " + com.jams.relicforge.core.horde.AgentEvents.hitLimb(arg) + ", not the left arm");
                    if (!com.jams.relicforge.core.horde.AgentEvents.hitBroken(arg)) throw fail("30% of max health didn't Break the arm");
                    if (com.jams.relicforge.core.horde.AgentEvents.hitFamily(arg) == 0) throw fail("the HIT carries no wound family");
                    if (h.lostParts(i) != 0) throw fail("one blow under 250% of the arm took it off");
                    from = log.n;
                    px.invulnerableTime = 0;
                    if (!px.hurt(level.damageSources().playerAttack(p), blow)) throw fail("the second blow was refused");
                    int lost = find(log, from, id, com.jams.relicforge.core.horde.AgentEvents.LOST);
                    if (lost < 0) throw fail("a blow on a Broken arm sent no LOST");
                    if ((log.arg[lost] & com.jams.relicforge.core.horde.AgentEvents.LOST_ARM_L) == 0)
                        throw fail("LOST carried " + log.arg[lost] + ", not the left arm");
                    if (h.index(id) < 0) throw fail("two 30% blows killed it");
                    // The wire the clients read: the lost arm rides on the body's state.
                    com.jams.relicforge.core.horde.HordeWire w = new com.jams.relicforge.core.horde.HordeWire();
                    w.write((int) ax, (int) az, 1, h, new int[]{id}, 1, k -> true);
                    var snap = com.jams.relicforge.core.horde.HordeWire.read(w.bytes());
                    if (snap.n != 1 || (snap.lost[0] & com.jams.relicforge.core.horde.AgentEvents.LOST_ARM_L) == 0)
                        throw fail("the wire lost " + (snap.n == 1 ? snap.lost[0] : -1) + ", not the left arm");
                    cleanup.run();
                }))
                .thenSucceed();
    }

    /**
     * Crowd wounds: a proxy struck on the leg for 25% of max health (past a leg's 20%, under 250% of it) has that leg
     * Broken, not lost: the HIT says so, the agent keeps the blow and limps (its walking pace drops to legBrokenPace
     * of what it was), and the wire carries the Broken mask so every client plays the limp. Its own batch.
     */
    @GameTest(template = "testbench_empty", timeoutTicks = 200, batch = "horde_limbs_leg")
    public static void aBrokenLegLimps(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos o = t.absolutePos(new BlockPos(0, 1, 0)).offset(-16, 0, -16);
        for (int x = 0; x < 32; x++)
            for (int z = 0; z < 32; z++) {
                level.setBlock(o.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 4; y++) level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
        ServerPlayer p = MockPlayers.inLevel(t);
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(level, o.getX() + 16.5, o.getY(), o.getZ() + 16.5, 0, 0);
        level.getChunkSource().move(p);
        HordeService.Instance in = HordeService.start(level, o.getY() - 3, o.getY() + 8,
                new AABB(o.getX() - 2, o.getY() - 3, o.getZ() - 2, o.getX() + 34, o.getY() + 8, o.getZ() + 34));
        Runnable cleanup = () -> {
            HordeService.stop(level);
            level.getServer().getPlayerList().remove(p);
        };
        Horde h = in.director.horde;
        for (int cx = o.getX() >> 4; cx <= (o.getX() + 31) >> 4; cx++)
            for (int cz = o.getZ() >> 4; cz <= (o.getZ() + 31) >> 4; cz++) in.director.nav.build(cx, cz);
        int id = h.add((float) (o.getX() + 19.5), o.getY(), (float) (o.getZ() + 16.5), 0x1000L, in.director.tune.health);
        if (id < 0) { cleanup.run(); t.fail("no nav for the agent"); return; }
        t.startSequence()
                .thenExecuteAfter(30, guard(cleanup, () -> {
                    BloomedProxy px = in.proxyOf(id);
                    if (px == null) throw fail("the agent got no proxy");
                    int i = h.index(id);
                    // It faces -x; its left is +z. The player stands 2 blocks to its front-left and looks at its left knee.
                    h.setFace(id, (float) Math.PI);
                    double ax = h.x(i), ay = h.y(i), az = h.z(i);
                    double before = h.movePace(i);
                    p.teleportTo(level, ax - 2, ay, az + 0.12, 0, 0);
                    p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                            new net.minecraft.world.phys.Vec3(ax - 0.3, ay + 0.45, az + 0.12));
                    var log = h.combat().log;
                    int from = log.n;
                    if (!px.hurt(level.damageSources().playerAttack(p), px.getMaxHealth() * 0.25f)) throw fail("the blow was refused");
                    int hit = find(log, from, id, com.jams.relicforge.core.horde.AgentEvents.HIT);
                    if (hit < 0) throw fail("no HIT event");
                    int arg = log.arg[hit];
                    int limb = com.jams.relicforge.core.horde.AgentEvents.hitLimb(arg);
                    int legs = com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_L | com.jams.relicforge.core.horde.AgentEvents.LOST_LEG_R;
                    if ((limb & legs) == 0) throw fail("the blow landed on limb bit " + limb + ", not a leg");
                    if (!com.jams.relicforge.core.horde.AgentEvents.hitBroken(arg)) throw fail("25% of max health didn't Break the leg");
                    i = h.index(id);
                    if (i < 0) throw fail("one 25% blow killed it");
                    if (h.lostParts(i) != 0) throw fail("the leg came off");
                    if ((h.brokenParts(i) & limb) == 0) throw fail("the agent doesn't keep the Broken leg");
                    if (h.keptHits(i) != 1 || h.keptHit(i, 0) != arg) throw fail("the blow isn't kept");
                    double after = h.movePace(i);
                    double want = before * in.director.tune.legBrokenPace;
                    // (At most: the blow may also hold it back a moment.)
                    if (after > want + 1e-6 || after <= 0) throw fail("pace " + after + " with a Broken leg, wanted " + want);
                    com.jams.relicforge.core.horde.HordeWire w = new com.jams.relicforge.core.horde.HordeWire();
                    w.write((int) ax, (int) az, 1, h, new int[]{id}, 1, k -> false);
                    var snap = com.jams.relicforge.core.horde.HordeWire.read(w.bytes());
                    if (snap.n != 1 || (snap.broken[0] & limb) == 0) throw fail("the wire doesn't carry the Broken leg");
                    if (snap.hits[0] == null || snap.hits[0].length != 1 || snap.hits[0][0] != arg)
                        throw fail("a late viewer doesn't get the kept blow");
                    cleanup.run();
                }))
                .thenSucceed();
    }

    /** The first entry from {@code from} on for agent id of the type given, or -1. */
    private static int find(com.jams.relicforge.core.horde.Combat.Log log, int from, int id, byte type) {
        for (int k = from; k < log.n; k++) if (log.id[k] == id && log.type[k] == type) return k;
        return -1;
    }

    /** Every proxy in use stands on its agent's spot (nothing but the horde moves it). */
    private static void standOnAgents(HordeService.Instance in, Horde h) {
        for (int i = 0; i < h.size(); i++) {
            if (!h.proxied(i)) continue;
            BloomedProxy px = in.proxyOf(h.id(i));
            if (px == null) throw fail("agent " + h.id(i) + " is marked proxied with no proxy");
            double d = Math.abs(px.getX() - h.x(i)) + Math.abs(px.getY() - h.y(i)) + Math.abs(px.getZ() - h.z(i));
            if (d > 1e-3) throw fail("proxy of agent " + h.id(i) + " is " + d + " off its agent");
            if (px.getDeltaMovement().lengthSqr() > 1e-6) throw fail("proxy of agent " + h.id(i) + " has motion " + px.getDeltaMovement());
        }
    }

    private static net.minecraft.gametest.framework.GameTestAssertException fail(String m) {
        return new net.minecraft.gametest.framework.GameTestAssertException(m);
    }

    /** A step that lets the horde and the mock player go when it fails, so the next batch starts clean. */
    private static Runnable guard(Runnable cleanup, Runnable step) {
        return () -> {
            try {
                step.run();
            } catch (RuntimeException e) {
                cleanup.run();
                throw e;
            }
        };
    }
}
