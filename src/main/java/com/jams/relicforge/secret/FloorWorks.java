package com.jams.relicforge.secret;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.secret.lab.HouseSlipItem;
import com.jams.relicforge.secret.lab.LabRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * "A working lab" step 4 (Jams 2026-11-04): the floor's room machines running off the House's mains (laid by
 * core.secret.LabWorks), and the two old wings that now draw on them. Twice a second while anyone is on the floor:
 *
 * <ul>
 *   <li>each machine runs while its wing's branch carries Mana: its writ lit, its effects playing near a player, what it
 *       makes dropping into its output hopper now and then (capped a shift). The Physics lens array's beam stands up
 *       out of its cradle with every lens's ray turned on it, and burns whoever steps into it; the Linguistics loom
 *       press prints House Slips, one House word to a slip.</li>
 *   <li>Containment's slowing wards draw on its wing's branch. Cut off, their rings gutter out over {@link #STARVE}
 *       seconds; then the Hive cell gives (an outbreak, M4 A), put down to whoever turned that wing's valve.</li>
 *   <li>Security's docks charge their defenders from their wing (the lobby's from the Core). A dock that's gone dry goes
 *       dark, and its defender is slow and weak.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FloorWorks {
    private FloorWorks() {}

    static final int NEAR = 48;
    /** A machine drops one piece into its hopper this often (ticks) while it runs, up to {@link #cap} a shift. */
    static final int MAKE_EVERY = 1000;
    /** Seconds Containment's wards hold with no Mana before the Hive cell gives. */
    static final int STARVE = 90;
    static final String BEAM = "relicforge_beam";

    static final class State extends SavedData {
        int epoch = -1;
        int[] made = new int[0];
        /** Step 5: lens arrays overloaded this shift (burnt out until the next). */
        boolean[] burnt = new boolean[0];
        int starve;

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Epoch", epoch);
            tag.putIntArray("Made", made);
            tag.putInt("Starve", starve);
            byte[] b = new byte[burnt.length];
            for (int i = 0; i < b.length; i++) b[i] = (byte) (burnt[i] ? 1 : 0);
            tag.putByteArray("Burnt", b);
            return tag;
        }

        static State load(CompoundTag tag) {
            State s = new State();
            s.epoch = tag.getInt("Epoch");
            s.made = tag.getIntArray("Made");
            s.starve = tag.getInt("Starve");
            byte[] b = tag.getByteArray("Burnt");
            s.burnt = new boolean[b.length];
            for (int i = 0; i < b.length; i++) s.burnt[i] = b[i] != 0;
            return s;
        }
    }

    static State of(ServerLevel level) {
        State s = level.getDataStorage().computeIfAbsent(State::load, State::new, "relicforge_house_works");
        int n = ResearchPlan.PLAN.works.size(), epoch = Security.of(level).epoch;
        if (s.epoch != epoch || s.made.length != n || s.burnt.length != n) {
            s.epoch = epoch;
            s.made = new int[n];
            s.burnt = new boolean[n];
            s.starve = 0;
            s.setDirty();
            dropBeams();
        }
        return s;
    }

    /** The socket whose wing room machine {@code w} stands in. */
    public static int socket(ResearchPlan.Works w) {
        int[] b = w.box();
        return FloorMains.socketAt((b[0] + b[3]) / 2, (b[2] + b[5]) / 2);
    }

    /** Whether room machine {@code i} is running: its wing has Mana. */
    public static boolean running(ServerLevel level, int i) {
        List<ResearchPlan.Works> ws = ResearchPlan.PLAN.works;
        return i >= 0 && i < ws.size() && FloorMains.powered(level, socket(ws.get(i))) && !of(level).burnt[i];
    }

    /** Step 5: whether the Core's lift is charged: a lens array's beam stands somewhere on the floor. */
    public static boolean liftCharged(ServerLevel level) {
        List<ResearchPlan.Works> ws = ResearchPlan.PLAN.works;
        for (int i = 0; i < ws.size(); i++) if (ws.get(i).kind().equals("beam") && running(level, i)) return true;
        return false;
    }

    /** How many pieces machine {@code kind} makes a shift (M3 A: real loot, capped). */
    static int cap(String kind) {
        return kind.equals("press") ? 6 : 12;
    }

    /** What machine {@code kind} drops into its hopper (null: nothing). */
    static ItemStack piece(ServerLevel level, String kind) {
        int roll = level.random.nextInt(20);
        return switch (kind) {
            case "press" -> {
                Word w = Word.values()[level.random.nextInt(Word.values().length)];
                var web = WorldSecrets.web(level.getServer());
                yield HouseSlipItem.of(LabRegistry.HOUSE_SLIP.get(), w, web.script.glyph(w), WorldSecrets.of(level.getServer()).roll());
            }
            case "typesetter" -> new ItemStack(roll < 17 ? Items.PAPER : Items.INK_SAC);
            case "incubator" -> new ItemStack(roll < 15 ? Items.SLIME_BALL : com.jams.relicforge.registry.ModItems.FACSIMILE_MEMBRANE.get());
            case "attuner" -> new ItemStack(roll < 14 ? Items.AMETHYST_SHARD : roll < 19 ? Items.GLOWSTONE_DUST : Items.ECHO_SHARD);
            case "test_rig" -> new ItemStack(roll < 12 ? Items.IRON_NUGGET : roll < 18 ? Items.REDSTONE : com.jams.relicforge.registry.ModItems.FACSIMILE_CORD.get());
            default -> ItemStack.EMPTY;
        };
    }

    // --- twice a second ------------------------------------------------------------------------------

    private static boolean[] wasRunning = new boolean[0];

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !ResearchFloor.is(level)) return;
        if (ResearchPlan.PLAN.layout == null) return;
        if (level.players().isEmpty()) {
            if (!BEAMS.isEmpty()) dropBeams();
            return;
        }
        long now = level.getGameTime();
        if (now % 10 != 3) return;
        State s = of(level);
        List<ResearchPlan.Works> ws = ResearchPlan.PLAN.works;
        if (wasRunning.length != ws.size()) {
            wasRunning = new boolean[ws.size()];
            for (int i = 0; i < ws.size(); i++) wasRunning[i] = running(level, i);
        }
        for (int i = 0; i < ws.size(); i++) {
            ResearchPlan.Works w = ws.get(i);
            boolean running = running(level, i);
            BlockPos focus = ResearchFloor.world(w.focus());
            if (wasRunning[i] != running) {
                wasRunning[i] = running;
                HouseRunes.works(level, i);
                if (level.isLoaded(focus)) level.playSound(null, focus, running ? BuildingSounds.HUM_BACK : BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 1.2f, 0.6f);
            }
            boolean near = running && near(level, w);
            if (w.kind().equals("beam")) beam(level, i, w, near, now);
            if (!near) continue;
            fx(level, w, now);
            if ((now / 10 + i * 13L) % (MAKE_EVERY / 10) == 0) make(level, s, i);
        }
        if (now % 20 == 3) {
            containment(level, s);
            docks(level);
        }
    }

    private static AABB box(ResearchPlan.Works w) {
        BlockPos o = ResearchFloor.ORIGIN;
        int[] b = w.box();
        return new AABB(o.getX() + b[0], o.getY() + b[1], o.getZ() + b[2], o.getX() + b[3] + 1, o.getY() + b[4] + 1, o.getZ() + b[5] + 1);
    }

    private static boolean near(ServerLevel level, ResearchPlan.Works w) {
        AABB b = box(w).inflate(NEAR);
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && b.contains(p.position())) return true;
        return false;
    }

    /** Machine {@code i} finished a piece: into its hopper, if there's room and it hasn't made its shift's worth. */
    private static void make(ServerLevel level, State s, int i) {
        ResearchPlan.Works w = ResearchPlan.PLAN.works.get(i);
        if (w.output() == null || s.made[i] >= cap(w.kind())) return;
        BlockPos at = ResearchFloor.world(w.output());
        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity h)) return;
        ItemStack piece = piece(level, w.kind());
        if (piece.isEmpty()) return;
        for (int k = 0; k < h.getContainerSize(); k++) {
            ItemStack in = h.getItem(k);
            if (in.isEmpty()) h.setItem(k, piece);
            else if (ItemStack.isSameItemSameTags(in, piece) && in.getCount() < in.getMaxStackSize()) in.grow(1);
            else continue;
            h.setChanged();
            s.made[i]++;
            s.setDirty();
            level.playSound(null, at, w.kind().equals("press") ? SoundEvents.BOOK_PAGE_TURN : BuildingSounds.CLANK, SoundSource.BLOCKS, 0.8f, 1.0f);
            return;
        }
    }

    // --- what each machine looks and sounds like while it runs ---------------------------------------------

    private static void fx(ServerLevel level, ResearchPlan.Works w, long now) {
        List<int[]> parts = w.parts();
        BlockPos focus = ResearchFloor.world(w.focus());
        if (!level.isLoaded(focus)) return;
        var r = level.random;
        switch (w.kind()) {
            case "beam" -> {
                if (now % 40 == 3) level.playSound(null, focus.above(3), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.6f, 0.5f);
            }
            case "press" -> {
                // The press comes down every three seconds: a thump, dust out of the mould; the looms clack between.
                if (now % 60 == 3) {
                    level.playSound(null, focus, BuildingSounds.CLANK, SoundSource.BLOCKS, 1.6f, 0.5f);
                    level.playSound(null, focus, BuildingSounds.GRIND, SoundSource.BLOCKS, 0.6f, 1.3f);
                    SceneFx.play(level, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(focus.getX() + 0.5, focus.getY() + 1.1, focus.getZ() + 0.5), 1.8f, 4); // was CLOUD
                } else if (!parts.isEmpty() && r.nextInt(2) == 0) {
                    BlockPos l = ResearchFloor.world(parts.get(r.nextInt(parts.size())));
                    level.playSound(null, l, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.4f, 1.6f);
                    SceneFx.play(level, SceneVerb.PUFF, SceneLook.CHALK, new Vec3(l.getX() + 0.5, l.getY() + 2, l.getZ() + 0.5), 1.5f, 2); // was WHITE_ASH
                }
            }
            case "capacitor" -> {
                // Arcs between neighbouring stacks; anyone leaning on one gets a jolt.
                if (parts.size() > 1) for (int k = 0; k < 2; k++) {
                    int a = r.nextInt(parts.size());
                    int[] p = parts.get(a), q = null;
                    for (int[] o : parts) if (o != p && Math.abs(o[0] - p[0]) + Math.abs(o[2] - p[2]) == 3) { q = o; if (r.nextBoolean()) break; }
                    if (q == null) continue;
                    arc(level, ResearchFloor.world(p).getCenter(), ResearchFloor.world(q).getCenter(), SceneLook.TUBE_LIGHT);
                    if (r.nextInt(3) == 0) level.playSound(null, ResearchFloor.world(p), SoundEvents.BEEHIVE_WORK, SoundSource.BLOCKS, 0.5f, 1.8f);
                }
                for (int[] p : parts) {
                    Vec3 c = ResearchFloor.world(p).getCenter();
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c.x - 0.9, c.y - 3.5, c.z - 0.9, c.x + 0.9, c.y + 0.5, c.z + 0.9))) {
                        if (e instanceof ServerPlayer sp && (sp.isCreative() || sp.isSpectator())) continue;
                        if (e.hurt(level.damageSources().lightningBolt(), 2)) {
                            SceneFx.play(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(e.getX(), e.getY() + 1, e.getZ()), 0.45f, 3); // was ELECTRIC_SPARK
                            level.playSound(null, e.blockPosition(), SoundEvents.BEEHIVE_WORK, SoundSource.BLOCKS, 1f, 2f);
                        }
                    }
                }
            }
            case "typesetter" -> {
                if (!parts.isEmpty() && r.nextInt(3) == 0) {
                    BlockPos l = ResearchFloor.world(parts.get(r.nextInt(parts.size())));
                    level.playSound(null, l, BuildingSounds.TICK, SoundSource.BLOCKS, 0.5f, 1.4f + r.nextFloat() * 0.3f);
                }
            }
            case "incubator" -> {
                for (int k = 0; k < 2 && !parts.isEmpty(); k++) {
                    BlockPos v = ResearchFloor.world(parts.get(r.nextInt(parts.size())));
                    SceneFx.play(level, SceneVerb.BURST, SceneLook.SPECIMEN, new Vec3(v.getX() + 0.5, v.getY() + 0.6, v.getZ() + 0.5), 0.3f, 1); // was BUBBLE_POP
                }
                if (now % 80 == 3) level.playSound(null, focus, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.7f, 0.6f);
            }
            case "attuner" -> {
                // Each bench's work drawn off to the lens.
                if (!parts.isEmpty()) {
                    BlockPos l = ResearchFloor.world(parts.get(r.nextInt(parts.size())));
                    arc(level, l.getCenter().add(0, 0.6, 0), focus.getCenter().add(0, 1, 0), SceneLook.PAPER);
                }
                if (now % 80 == 3) level.playSound(null, focus, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8f, 0.7f);
            }
            default -> {   // the test rig
                if (!parts.isEmpty() && r.nextInt(2) == 0) {
                    BlockPos c = ResearchFloor.world(parts.get(r.nextInt(parts.size())));
                    SceneFx.play(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(c.getX() + 0.5, c.getY() + 0.9, c.getZ() + 0.5), 0.375f, 2); // was ELECTRIC_SPARK
                    level.playSound(null, c, BuildingSounds.CLANK, SoundSource.BLOCKS, 0.5f, 1.5f);
                }
            }
        }
    }

    /** A line from a to b: one trail cue. */
    private static void arc(ServerLevel level, Vec3 a, Vec3 b, SceneLook look) {
        SceneFx.play(level, SceneVerb.TRAIL, look, a, b, 0.2f, 2);
    }

    // --- the lens array's beam -------------------------------------------------------------------------------

    /** Each lens array's beam displays while it stands (this server's memory; strays from a restart are swept up). */
    private static final java.util.Map<Integer, List<Display>> BEAMS = new java.util.HashMap<>();

    private static void dropBeams() {
        for (List<Display> l : BEAMS.values()) for (Display d : l) d.discard();
        BEAMS.clear();
    }

    /** Lens array {@code i}: its beam put up or taken down; and while it stands, it burns whoever's in it. */
    private static void beam(ServerLevel level, int i, ResearchPlan.Works w, boolean on, long now) {
        List<Display> have = BEAMS.get(i);
        BlockPos foot = ResearchFloor.world(w.focus());
        if (!level.isLoaded(foot)) return;
        double cx = foot.getX() + 0.5, cz = foot.getZ() + 0.5, y0 = foot.getY(), y1 = ResearchFloor.ORIGIN.getY() + w.box()[4] - 1;
        if (!on) {
            if (have != null) {
                for (Display d : have) d.discard();
                BEAMS.remove(i);
            }
            return;
        }
        if (have == null) {
            for (Display d : level.getEntitiesOfClass(Display.class, box(w), e -> e.getTags().contains(BEAM))) d.discard();
            have = new ArrayList<>();
            float h = (float) (y1 - y0);
            add(have, display(level, "minecraft:light_blue_stained_glass", new Vec3(cx, y0, cz), new Quaternionf(), new Vector3f(0.7f, h, 0.7f), new Vector3f(-0.35f, 0, -0.35f)));
            add(have, display(level, "minecraft:white_concrete", new Vec3(cx, y0, cz), new Quaternionf(), new Vector3f(0.26f, h, 0.26f), new Vector3f(-0.13f, 0, -0.13f)));
            for (int[] l : w.parts()) {
                Vec3 from = ResearchFloor.world(l).getCenter();
                Vec3 to = new Vec3(cx, Math.max(y0 + 1, Math.min(y1 - 1, from.y)), cz);
                Vec3 dir = to.subtract(from);
                float len = (float) dir.length() - 0.5f;
                if (len <= 0) continue;
                Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), new Vector3f((float) dir.x, (float) dir.y, (float) dir.z).normalize());
                Vector3f off = q.transform(new Vector3f(-0.06f, -0.06f, 0.5f));
                add(have, display(level, "minecraft:cyan_stained_glass", from, q, new Vector3f(0.12f, 0.12f, len), off));
            }
            BEAMS.put(i, have);
            level.playSound(null, foot, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.4f, 0.6f);
        }
        // The beam burns.
        AABB col = new AABB(cx - 0.45, y0, cz - 0.45, cx + 0.45, y1, cz + 0.45);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, col)) {
            if (e instanceof ServerPlayer sp && (sp.isCreative() || sp.isSpectator())) continue;
            if (e.hurt(level.damageSources().magic(), 3)) {
                e.setSecondsOnFire(2);
                SceneFx.play(level, SceneVerb.RISE, SceneLook.TUBE_LIGHT, new Vec3(e.getX(), e.getY() + 1, e.getZ()), 0.3f, 2); // was END_ROD
            }
        }
        if (now % 20 == 3) SceneFx.play(level, SceneVerb.RISE, SceneLook.TUBE_LIGHT, new Vec3(cx, y0 + level.random.nextDouble() * (y1 - y0), cz), 0.2f, 1); // was END_ROD
        // Step 5 (M8 A): an amethyst shard in the beam takes the whole array's focus. It comes out a Seared Lens, and the
        // array burns out for the rest of the shift.
        for (net.minecraft.world.entity.item.ItemEntity it : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, col.inflate(0.3, 0, 0.3))) {
            if (!it.getItem().is(Items.AMETHYST_SHARD)) continue;
            it.getItem().shrink(1);
            if (it.getItem().isEmpty()) it.discard();
            overload(level, i, foot, new Vec3(cx, y0 + 1, cz));
            return;
        }
    }

    /** Lens array {@code i} overloads: a flash, a scalding burst round its foot, a Seared Lens thrown out, the array dark. */
    private static void overload(ServerLevel level, int i, BlockPos foot, Vec3 at) {
        State s = of(level);
        s.burnt[i] = true;
        s.setDirty();
        SceneFx.play(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(at.x, at.y + 2, at.z), 2f, 6); // was FLASH
        SceneFx.play(level, SceneVerb.RISE, SceneLook.TUBE_LIGHT, new Vec3(at.x, at.y + 2, at.z), 2.25f, 15); // was END_ROD
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(at.x, at.y + 1, at.z), 1.5f, 10); // was LARGE_SMOKE
        level.playSound(null, foot, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 1.2f, 1.4f);
        level.playSound(null, foot, BuildingSounds.CRACK, SoundSource.BLOCKS, 1.6f, 0.7f);
        net.minecraft.world.entity.player.Player culprit = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(at) > 36) continue;
            p.hurt(level.damageSources().magic(), 6);
            culprit = p;
        }
        if (culprit == null) culprit = level.getNearestPlayer(at.x, at.y, at.z, 32, false);
        if (culprit != null) Security.rouse(level, foot, culprit);
        var lens = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + 0.5, at.z, new ItemStack(LabRegistry.SEARED_LENS.get()));
        lens.setDeltaMovement(level.random.nextGaussian() * 0.15, 0.35, level.random.nextGaussian() * 0.15);
        lens.setDefaultPickUpDelay();
        level.addFreshEntity(lens);
    }

    private static void add(List<Display> l, Display d) {
        if (d != null) l.add(d);
    }

    private static Display display(ServerLevel level, String block, Vec3 at, Quaternionf rot, Vector3f scale, Vector3f translation) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:block_display");
        CompoundTag bs = new CompoundTag();
        bs.putString("Name", block);
        tag.put("block_state", bs);
        CompoundTag tr = new CompoundTag();
        tr.put("left_rotation", floats(rot.x, rot.y, rot.z, rot.w));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        tr.put("translation", floats(translation.x, translation.y, translation.z));
        tr.put("scale", floats(scale.x, scale.y, scale.z));
        tag.put("transformation", tr);
        CompoundTag light = new CompoundTag();
        light.putInt("sky", 15);
        light.putInt("block", 15);
        tag.put("brightness", light);
        Entity e = EntityType.create(tag, level).orElse(null);
        if (!(e instanceof Display d)) return null;
        d.addTag(BEAM);
        d.setNoGravity(true);
        d.moveTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(d);
        return d;
    }

    private static ListTag floats(float... v) {
        ListTag t = new ListTag();
        for (float f : v) t.add(FloatTag.valueOf(f));
        return t;
    }

    // --- Containment's wards ----------------------------------------------------------------------------

    /** Once a second: with Containment's wing cut off, its rings gutter out, and when they're spent the Hive cell gives. */
    private static void containment(ServerLevel level, State s) {
        List<ResearchPlan.Cell> cells = ResearchPlan.PLAN.cells;
        if (cells.isEmpty() || WorldSecrets.off(level.getServer())) return;
        ResearchPlan.Cell c0 = cells.get(0);
        int sock = FloorMains.socketAt((c0.x0() + c0.x1()) / 2, (c0.z0() + c0.z1()) / 2);
        if (sock < 0) return;
        Containment d = Containment.of(level.getServer());
        // Zombie outbreak brief C: while the city outbreak holds the floor, the wards never gutter (nothing can give).
        if (FloorMains.powered(level, sock) || d.out >= 0 || com.jams.relicforge.city.CityOutbreak.holdsFloor(level.getServer())) {
            if (s.starve > 0) {
                s.starve = 0;
                s.setDirty();
                for (ResearchPlan.Cell c : cells) if (c.valve() != null) HouseRunes.ring(level, c.index(), 0);
            }
            return;
        }
        s.starve++;
        s.setDirty();
        float f = Math.min(1f, s.starve / (float) STARVE);
        for (ResearchPlan.Cell c : cells) if (c.valve() != null) HouseRunes.ring(level, c.index(), f);
        if (level.random.nextFloat() < f) ResearchFloor.crack(level.getServer(), 0, f);
        if (s.starve < STARVE) return;
        s.starve = 0;
        for (ResearchPlan.Cell c : cells)
            if (c.specimen() == ResearchPlan.Specimen.HIVE && Containment.release(level.getServer(), c.index(), FloorMains.cutBy(sock))) {
                HouseRunes.ring(level, c.index(), 0);
                break;
            }
    }

    // --- Security's docks ---------------------------------------------------------------------------------

    /** Each dock as last shown: 1 charged, 0 dry, -1 not yet shown (this server's memory). */
    private static byte[] dockShown = new byte[0];

    /** Once a second: a dock whose wing (or, in the lobby, the Core) has no Mana is dark, and its defender slow and weak. */
    private static void docks(ServerLevel level) {
        List<ResearchPlan.Dock> docks = ResearchPlan.PLAN.docks;
        if (dockShown.length != docks.size()) {
            dockShown = new byte[docks.size()];
            java.util.Arrays.fill(dockShown, (byte) -1);
        }
        Security.State sec = Security.of(level);
        for (int i = 0; i < docks.size(); i++) {
            ResearchPlan.Dock d = docks.get(i);
            int sock = FloorMains.socketAt(d.x(), d.z());
            boolean live = sock < 0 ? FloorMains.coreLive(level) : FloorMains.powered(level, sock);
            if (dockShown[i] != (live ? 1 : 0) && dockLamps(level, d, live)) dockShown[i] = (byte) (live ? 1 : 0);
            if (live || i >= sec.docked.length || sec.docked[i] == null) continue;
            if (level.getEntity(sec.docked[i]) instanceof LivingEntity f) {
                f.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, false));
                f.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 1, false, false));
            }
        }
    }

    /** A dock's lamps (its lit back and the alcove's ceiling) lit or dark; false if its chunk isn't in. */
    private static boolean dockLamps(ServerLevel level, ResearchPlan.Dock d, boolean lit) {
        int ix = d.yaw() == 270f ? -1 : d.yaw() == 90f ? 1 : 0, iz = d.yaw() == 180f ? 1 : d.yaw() == 0f ? -1 : 0;   // into the wall
        int sx = iz != 0 ? 1 : 0, sz = ix != 0 ? 1 : 0;
        BlockPos at = ResearchFloor.ORIGIN.offset(d.x(), d.y(), d.z());
        if (!level.isLoaded(at)) return false;
        List<BlockPos> lamps = new ArrayList<>();
        for (int y = 0; y <= 3; y++) lamps.add(at.offset(ix, y, iz));
        for (int k = 0; k <= 1; k++) for (int s = -1; s <= 1; s++) lamps.add(at.offset(-ix * k + sx * s, 4, -iz * k + sz * s));
        BlockState on = LabRegistry.LAMP.get().defaultBlockState(), off = LabRegistry.ALLOY_TRIM.get().defaultBlockState();
        for (BlockPos p : lamps) {
            BlockState st = level.getBlockState(p);
            if (lit && st.is(off.getBlock())) level.setBlock(p, on, Block.UPDATE_ALL);
            else if (!lit && st.is(on.getBlock())) level.setBlock(p, off, Block.UPDATE_ALL);
        }
        level.playSound(null, at, lit ? BuildingSounds.HUM_BACK : BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 0.5f, 0.9f);
        return true;
    }
}
