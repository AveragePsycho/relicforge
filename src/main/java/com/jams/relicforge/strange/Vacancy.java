package com.jams.relicforge.strange;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Strange side SB1, the Vacancy: a room that is missing, and the room is the boss. Its Head is nowhere to be seen (it
 * keeps the bar, the stages and the loot). Its walls hold fixtures, lamps with a switch, a key, a thermostat under
 * them, far apart round the room; hitting or using one puts it out, and after a while it clicks back on. Put every
 * one out at once and the room loses a third of itself; the third blackout ends it. While its lights are on the room
 * throws its furniture (it rattles on the wall first) and slams doors on whoever stands by a wall, and the walls close
 * in a step a stage. Nothing here is saved: after a restart the fixtures are put up again from its stage.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Vacancy {
    /** On every fixture's hitbox; a second tag names its room's Head. */
    public static final String TAG = "relicforge_vacancy", OF = "relicforge_vacancy_of:";

    private static final BlockState[] CONTROLS = {
            Blocks.LEVER.defaultBlockState(), Blocks.TRIPWIRE_HOOK.defaultBlockState(), Blocks.DAYLIGHT_DETECTOR.defaultBlockState(),
            Blocks.STONE_BUTTON.defaultBlockState()};
    private static final BlockState[] FURNITURE = {
            Blocks.BARREL.defaultBlockState(), Blocks.BOOKSHELF.defaultBlockState(), Blocks.CHEST.defaultBlockState(),
            Blocks.LECTERN.defaultBlockState(), Blocks.CRAFTING_TABLE.defaultBlockState(), Blocks.CAULDRON.defaultBlockState()};

    private static final class Fixture {
        final Vec3 at;
        final BlockState control;
        boolean lit = true;
        int relightIn;
        @Nullable Display lamp, look;
        @Nullable Interaction box;

        Fixture(Vec3 at, BlockState control) {
            this.at = at;
            this.control = control;
        }
    }

    private static final class Thrown {
        final Display prop;
        final BlockState state;
        final Vec3 from;
        Vec3 to;
        final ServerPlayer at;
        int tick;

        Thrown(Display prop, BlockState state, Vec3 from, ServerPlayer at) {
            this.prop = prop;
            this.state = state;
            this.from = from;
            this.to = at.position();
            this.at = at;
        }
    }

    private static final class Slam {
        final ServerPlayer who;
        @Nullable final Display door;
        int tell = StrangeBosses.SLAM_TELL, after = 8;

        Slam(ServerPlayer who, @Nullable Display door) {
            this.who = who;
            this.door = door;
        }
    }

    private final DepartmentHead head;
    private final List<Fixture> fixtures = new ArrayList<>();
    private final List<Thrown> thrown = new ArrayList<>();
    private final List<Slam> slams = new ArrayList<>();
    /** Who put a light out since the last blackout (they share its credit). */
    private final Set<UUID> switchers = new LinkedHashSet<>();
    private int blackouts, darkFor, throwIn = 80, slamIn = StrangeBosses.SLAM_GAP;

    public Vacancy(DepartmentHead head) {
        this.head = head;
        this.blackouts = head.stage();
    }

    /** Its part in the fight, every tick while it has someone to fight. */
    public void tick(ServerLevel sl) {
        int[] a = head.arena();
        if (a == null) return;
        List<ServerPlayer> in = players(sl);
        if (darkFor > 0) {
            if (--darkFor == 0) place(sl, a, in.size());
            return;
        }
        if (fixtures.isEmpty()) place(sl, a, in.size());
        int lit = 0;
        for (Fixture f : fixtures) {
            if (!f.lit && --f.relightIn <= 0) relight(sl, f);
            if (f.lit) lit++;
        }
        if (lit > 0) {
            if (--throwIn <= 0 && !in.isEmpty()) {
                throwIn = StrangeBosses.throwGap(lit, fixtures.size(), head.stage());
                throwAt(sl, a, in.get(head.getRandom().nextInt(in.size())));
            }
            if (--slamIn <= 0) {
                slamIn = StrangeBosses.SLAM_GAP - 25 * head.stage();
                double reach = StrangeBosses.slamReach(head.stage());
                for (ServerPlayer p : in) if (edge(a, p.position()) < reach) slamOn(sl, a, p);
            }
        }
        flights(sl);
        doors(sl, a);
    }

    /** {@code p} put out the fixture behind {@code box}. */
    private void switchOff(ServerLevel sl, Interaction box, ServerPlayer p) {
        if (darkFor > 0) return;
        for (Fixture f : fixtures) {
            if (f.box != box || !f.lit) continue;
            f.lit = false;
            f.relightIn = StrangeBosses.relight(players(sl).size(), head.stage());
            switchers.add(p.getUUID());
            sl.playSound(null, f.at.x, f.at.y, f.at.z, SoundEvents.LEVER_CLICK, SoundSource.HOSTILE, 1.0f, 0.6f);
            lamp(sl, f);
            break;
        }
        for (Fixture f : fixtures) if (f.lit) return;
        blackout(sl);
    }

    private void blackout(ServerLevel sl) {
        blackouts++;
        Vec3 c = head.position();
        sl.playSound(null, c.x, c.y, c.z, com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.HOSTILE, 2.5f, 0.5f);
        sl.playSound(null, c.x, c.y, c.z, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.HOSTILE, 2.0f, 0.4f);
        for (ServerPlayer p : players(sl)) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, StrangeBosses.DARK_TICKS + 20, 0, false, false));
        clear();
        darkFor = StrangeBosses.DARK_TICKS;
        Set<UUID> by = new LinkedHashSet<>(switchers);
        switchers.clear();
        head.vacancyBlackout(sl, by, blackouts);
    }

    // --- its fixtures --------------------------------------------------------------------------------

    private void place(ServerLevel sl, int[] a, int players) {
        clearFixtures();
        int n = StrangeBosses.fixtures(players);
        List<double[]> at = StrangeBosses.fixturePlaces(a, n, Seeds.combine(head.seed(), blackouts));
        for (int i = 0; i < at.size(); i++) {
            Vec3 spot = stand(sl, a, at.get(i)[0], at.get(i)[1]);
            if (spot == null) continue;
            Fixture f = new Fixture(spot, CONTROLS[Math.floorMod(i + blackouts, CONTROLS.length)]);
            f.look = Props.block(sl, spot.add(0, 0.25, 0), f.control, 0.4f, new Quaternionf(), false);
            f.box = Props.hitbox(sl, spot.add(0, -0.2, 0), 0.9f, 1.5f, TAG, OF + head.getUUID());
            lamp(sl, f);
            fixtures.add(f);
        }
        sl.playSound(null, head.getX(), head.getY(), head.getZ(), com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.HOSTILE, 1.5f, 0.7f);
    }

    /** A fixture's lamp, drawn lit or out. */
    private static void lamp(ServerLevel sl, Fixture f) {
        Props.remove(f.lamp);
        f.lamp = Props.block(sl, f.at.add(0, 0.85, 0), Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, f.lit),
                0.5f, new Quaternionf(), f.lit);
    }

    private static void relight(ServerLevel sl, Fixture f) {
        f.lit = true;
        sl.playSound(null, f.at.x, f.at.y, f.at.z, SoundEvents.LEVER_CLICK, SoundSource.HOSTILE, 1.0f, 1.4f);
        SceneFx.play(sl, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(f.at.x, f.at.y + 0.85, f.at.z), 0.3f, 3); // was ELECTRIC_SPARK
        lamp(sl, f);
    }

    /**
     * Where a fixture stands near the wall point {@code x, z}: walked in towards the middle until there is head room over
     * a floor (the room's walls aren't always on its box). Null if none.
     */
    @Nullable
    private static Vec3 stand(ServerLevel sl, int[] a, double x, double z) {
        double cx = (a[0] + a[3] + 1) / 2.0, cz = (a[2] + a[5] + 1) / 2.0;
        double dx = cx - x, dz = cz - z, len = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        for (double s = 0; s < Math.min(10, len); s += 0.5) {
            double px = x + dx / len * s, pz = z + dz / len * s;
            for (int y = a[1]; y < a[4]; y++) {
                BlockPos b = BlockPos.containing(px, y, pz);
                if (sl.getBlockState(b).isAir() && sl.getBlockState(b.above()).isAir() && !sl.getBlockState(b.below()).isAir())
                    return new Vec3(px, y + 0.7, pz);
            }
        }
        return null;
    }

    // --- what the room does ----------------------------------------------------------------------

    /** A piece of furniture pulled off one of its walls: it rattles there, then flies at {@code p}. */
    private void throwAt(ServerLevel sl, int[] a, ServerPlayer p) {
        double[] w = StrangeBosses.fixturePlaces(a, 1, Seeds.combine(head.seed(), head.tickCount)).get(0);
        Vec3 from = stand(sl, a, w[0], w[1]);
        if (from == null) return;
        from = from.add(0, 0.6, 0);
        BlockState s = FURNITURE[head.getRandom().nextInt(FURNITURE.length)];
        Display d = Props.block(sl, from, s, 0.8f, new Quaternionf(), false);
        if (d == null) return;
        sl.playSound(null, from.x, from.y, from.z, SoundEvents.CHEST_LOCKED, SoundSource.HOSTILE, 1.4f, 0.6f);
        thrown.add(new Thrown(d, s, from, p));
    }

    private void flights(ServerLevel sl) {
        double dmg = head.getAttributeValue(Attributes.ATTACK_DAMAGE);
        for (Iterator<Thrown> it = thrown.iterator(); it.hasNext(); ) {
            Thrown t = it.next();
            if (t.prop.isRemoved()) {
                it.remove();
                continue;
            }
            int k = ++t.tick;
            if (k <= StrangeBosses.THROW_TELL) {
                // The rattle: it shakes on the wall, a knock every few ticks.
                if (k % 2 == 0) Props.turn(t.prop, new Quaternionf().rotateZ((k % 4 == 0 ? 1 : -1) * 0.18f), 0.8f, 1);
                if (k % 5 == 0) sl.playSound(null, t.from.x, t.from.y, t.from.z, SoundEvents.WOOD_HIT, SoundSource.HOSTILE, 1.0f, 0.7f);
                if (k == StrangeBosses.THROW_TELL) t.to = t.at.position();   // it aims where they stand as it lets go
                continue;
            }
            double f = (double) (k - StrangeBosses.THROW_TELL) / StrangeBosses.THROW_FLIGHT;
            Vec3 at = t.from.lerp(t.to, f).add(0, Math.sin(Math.PI * f) * 2.5, 0);
            Props.move(t.prop, at);
            if (k % 3 == 0) Props.turn(t.prop, new Quaternionf().rotateXYZ(k * 0.4f, k * 0.25f, 0), 0.8f, 3);
            if (f < 1) continue;
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1.6f, 0.6f);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, t.state), at.x, at.y, at.z, 30, 0.5, 0.4, 0.5, 0.1);
            for (ServerPlayer p : players(sl)) {
                if (p.position().distanceTo(t.to) < StrangeBosses.THROW_REACH)
                    p.hurt(head.damageSources().mobAttack(head), (float) (dmg * StrangeBosses.THROW_SHARE));
            }
            Props.remove(t.prop);
            it.remove();
        }
    }

    /** A door swings open on the wall at {@code p}'s side; if they're still by it when it shuts, it shuts on them. */
    private void slamOn(ServerLevel sl, int[] a, ServerPlayer p) {
        for (Slam s : slams) if (s.who == p) return;
        Vec3 w = wallBy(a, p.position());
        Display door = Props.block(sl, w.add(0, 0.5, 0), Blocks.OAK_DOOR.defaultBlockState(), 1.0f,
                new Quaternionf().rotateY((float) Math.toRadians(90)), false);
        sl.playSound(null, w.x, w.y, w.z, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.HOSTILE, 1.4f, 0.5f);
        slams.add(new Slam(p, door));
    }

    private void doors(ServerLevel sl, int[] a) {
        double reach = StrangeBosses.slamReach(head.stage()), dmg = head.getAttributeValue(Attributes.ATTACK_DAMAGE);
        for (Iterator<Slam> it = slams.iterator(); it.hasNext(); ) {
            Slam s = it.next();
            if (s.tell > 0 && --s.tell == 0) {
                Vec3 w = wallBy(a, s.who.position());
                if (s.door != null) Props.turn(s.door, new Quaternionf(), 1.0f, 3);
                sl.playSound(null, w.x, w.y, w.z, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.HOSTILE, 2.0f, 0.5f);
                if (s.who.isAlive() && head.inRoom(s.who, 0) && edge(a, s.who.position()) < reach) {
                    s.who.hurt(head.damageSources().mobAttack(head), (float) (dmg * StrangeBosses.SLAM_SHARE));
                    s.who.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1));
                }
            } else if (s.tell == 0 && --s.after <= 0) {
                Props.remove(s.door);
                it.remove();
            }
        }
    }

    /** How far {@code at} is from the nearest of the room's walls. */
    private static double edge(int[] a, Vec3 at) {
        return Math.min(Math.min(at.x - a[0], a[3] + 1 - at.x), Math.min(at.z - a[2], a[5] + 1 - at.z));
    }

    /** The point on the nearest wall level with {@code at}. */
    private static Vec3 wallBy(int[] a, Vec3 at) {
        double w = at.x - a[0], e = a[3] + 1 - at.x, n = at.z - a[2], s = a[5] + 1 - at.z;
        double m = Math.min(Math.min(w, e), Math.min(n, s));
        if (m == w) return new Vec3(a[0] + 0.5, at.y, at.z);
        if (m == e) return new Vec3(a[3] + 0.5, at.y, at.z);
        if (m == n) return new Vec3(at.x, at.y, a[2] + 0.5);
        return new Vec3(at.x, at.y, a[5] + 0.5);
    }

    private List<ServerPlayer> players(ServerLevel sl) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && head.inRoom(p, 0)) out.add(p);
        return out;
    }

    // --- clearing up -------------------------------------------------------------------------------

    private void clearFixtures() {
        for (Fixture f : fixtures) {
            Props.remove(f.lamp);
            Props.remove(f.look);
            Props.remove(f.box);
        }
        fixtures.clear();
    }

    /** Everything it put up taken down (a reset, its end, its unloading). */
    public void clear() {
        clearFixtures();
        for (Thrown t : thrown) Props.remove(t.prop);
        thrown.clear();
        for (Slam s : slams) Props.remove(s.door);
        slams.clear();
    }

    // --- players at its fixtures -----------------------------------------------------------------

    @Nullable
    private static Vacancy of(Entity e) {
        if (!(e instanceof Interaction) || !e.getTags().contains(TAG) || !(e.level() instanceof ServerLevel sl)) return null;
        for (String t : e.getTags()) {
            if (!t.startsWith(OF)) continue;
            try {
                if (sl.getEntity(UUID.fromString(t.substring(OF.length()))) instanceof DepartmentHead h) return h.vacancy();
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        Vacancy v = of(event.getTarget());
        if (v == null) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel sl) v.switchOff(sl, (Interaction) event.getTarget(), p);
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.EntityInteract event) {
        Vacancy v = of(event.getTarget());
        if (v == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel sl)
            v.switchOff(sl, (Interaction) event.getTarget(), p);
    }
}
