package com.jams.relicforge.secret;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.DefenderBodies;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.SecurityRules;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.lab.LabRegistry;
import com.jams.relicforge.secret.lab.LineValveBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Research Floor's production lines running (Jams 2026-11-02, the alien lab step 4; laid by
 * core.secret.ProductionHalls). While someone is within {@link #NEAR} of a line, its parts ride along it: display
 * entities only, moved on a fixed clock so everyone sees the same, never items anyone can take. The defender line is
 * where the alarm's reinforcements come from: while the alarm sounds it walks a new defender off its end every
 * {@link #BUILD_EVERY} ticks, up to {@link #BUILD_MAX} an alarm, and when the alarm's done they walk back onto it.
 * Turning a line's valve shuts it down for the rest of the shift, and the House notices.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ProductionLines {
    private ProductionLines() {}

    static final int NEAR = 48, BUILD_EVERY = 300, BUILD_MAX = 3;
    static final String PART = "relicforge_line_part", UNIT = "relicforge_line_unit";

    /** Each line's shut-down state, for the floor's current layout (Security's epoch). */
    static final class State extends SavedData {
        int epoch = -1;
        long[] shutAt = new long[0];
        int[] built = new int[0];
        /** "A working lab" step 3: pieces each line has dropped into its hopper this shift. */
        int[] made = new int[0];
        long lastBuild;

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Epoch", epoch);
            tag.put("ShutAt", new LongArrayTag(shutAt));
            tag.putIntArray("Built", built);
            tag.putIntArray("Made", made);
            tag.putLong("LastBuild", lastBuild);
            return tag;
        }

        static State load(CompoundTag tag) {
            State s = new State();
            s.epoch = tag.getInt("Epoch");
            s.shutAt = tag.getLongArray("ShutAt");
            s.built = tag.getIntArray("Built");
            s.made = tag.getIntArray("Made");
            s.lastBuild = tag.getLong("LastBuild");
            return s;
        }

        boolean shut(int i) {
            return i < shutAt.length && shutAt[i] > 0;
        }
    }

    static State of(ServerLevel level) {
        State s = level.getDataStorage().computeIfAbsent(State::load, State::new, "relicforge_research_lines");
        int n = ResearchPlan.PLAN.lines.size(), epoch = Security.of(level).epoch;
        if (s.epoch != epoch || s.shutAt.length != n || s.built.length != n || s.made.length != n) {
            s.epoch = epoch;
            s.shutAt = new long[n];
            s.built = new int[n];
            s.made = new int[n];
            s.setDirty();
            dropAll();
        }
        return s;
    }

    // --- the parts riding the lines (this server's memory only; strays from a restart are swept up) ----------

    private static final List<List<Display>> LIVE = new ArrayList<>();
    /** Each line's own clock: it runs only while the line does (on, and its wing's mains carry Mana, FloorMains). */
    private static long[] clock = new long[0];

    /** Step 3: a line drops a finished piece into its hopper this often while it runs, up to this many a shift. */
    static final int MAKE_EVERY = 800, MAKE_CAP = 12;
    private static boolean[] wasRunning = new boolean[0];

    /** Whether line {@code i} is running: not turned off, and its wing has Mana. */
    public static boolean running(ServerLevel level, int i) {
        List<ResearchPlan.Line> lines = ResearchPlan.PLAN.lines;
        return i >= 0 && i < lines.size() && !of(level).shut(i) && powered(level, lines.get(i));
    }

    /** What a line drops into its hopper: salvaged defender parts, etched stone, a vat's leavings. */
    static ItemStack piece(String kind, net.minecraft.util.RandomSource r) {
        int roll = r.nextInt(20);
        return switch (kind) {
            case "defender" -> new ItemStack(roll < 14 ? com.jams.relicforge.registry.ModItems.FACSIMILE_PLATE.get()
                    : roll < 19 ? com.jams.relicforge.registry.ModItems.FACSIMILE_CORD.get() : com.jams.relicforge.registry.ModItems.FACSIMILE_EYE.get());
            case "rune" -> new ItemStack(roll < 14 ? Items.CHISELED_POLISHED_BLACKSTONE : roll < 19 ? Items.AMETHYST_SHARD : Items.ECHO_SHARD);
            default -> new ItemStack(roll < 10 ? com.jams.relicforge.registry.ModItems.FACSIMILE_BILE.get()
                    : roll < 18 ? com.jams.relicforge.registry.ModItems.FACSIMILE_MEMBRANE.get() : com.jams.relicforge.registry.ModItems.BLIGHT_COMB.get());
        };
    }

    /** Line {@code i} finished a piece: into its hopper, if there's room and it hasn't made its shift's worth. */
    private static void make(ServerLevel level, State s, int i) {
        if (i >= ResearchPlan.PLAN.outputs.size() || ResearchPlan.PLAN.outputs.get(i) == null || s.made[i] >= MAKE_CAP) return;
        BlockPos at = ResearchFloor.world(ResearchPlan.PLAN.outputs.get(i));
        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity h)) return;
        ItemStack piece = piece(ResearchPlan.PLAN.lines.get(i).kind(), level.random);
        for (int k = 0; k < h.getContainerSize(); k++) {
            ItemStack in = h.getItem(k);
            if (in.isEmpty()) h.setItem(k, piece);
            else if (ItemStack.isSameItemSameTags(in, piece) && in.getCount() < in.getMaxStackSize()) in.grow(1);
            else continue;
            h.setChanged();
            s.made[i]++;
            s.setDirty();
            level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 0.7f, 1.1f);
            return;
        }
    }

    /** Whether line {@code i} has Mana: its wing's branch of the House's mains is running. */
    static boolean powered(ServerLevel level, ResearchPlan.Line l) {
        int[] b = l.box();
        return FloorMains.powered(level, FloorMains.socketAt((b[0] + b[3]) / 2, (b[2] + b[5]) / 2));
    }

    private static List<Display> live(int i) {
        while (LIVE.size() <= i) LIVE.add(null);
        return LIVE.get(i);
    }

    private static void dropAll() {
        for (List<Display> l : LIVE) if (l != null) for (Display d : l) d.discard();
        LIVE.clear();
    }

    /** How a line's parts ride: blocks apart, blocks a tick. */
    static double spacing(String kind) {
        return switch (kind) { case "specimen" -> 7; case "rune" -> 2.5; default -> 3.5; };
    }

    static double speed(String kind) {
        return switch (kind) { case "specimen" -> 0.02; case "rune" -> 0.05; default -> 0.035; };
    }

    /**
     * Where part {@code k} of {@code count} is along line {@code l} at {@code time} (blocks from its start): evenly
     * spread, all riding at the line's speed, wrapping from the end back to the start. Pure.
     */
    static double along(ResearchPlan.Line l, int k, int count, long time) {
        double len = l.length();
        if (len <= 0 || count <= 0) return 0;
        double gap = len / count;
        return Math.floorMod((long) Math.floor((time * speed(l.kind()) + k * gap) * 1000), (long) Math.floor(len * 1000)) / 1000.0;
    }

    static int count(ResearchPlan.Line l) {
        return Math.max(1, (int) Math.round(l.length() / spacing(l.kind())));
    }

    @Nullable
    private static Display part(ServerLevel level, ResearchPlan.Line l, int k, boolean done) {
        CompoundTag tag = new CompoundTag();
        boolean specimen = l.kind().equals("specimen");
        float scale = specimen ? 0.8f : 0.45f;
        if (specimen) {
            tag.putString("id", "minecraft:block_display");
            CompoundTag bs = new CompoundTag();
            bs.putString("Name", ForgeRegistries.BLOCKS.getKey(LabRegistry.VAT.get()).toString());
            tag.put("block_state", bs);
        } else {
            tag.putString("id", "minecraft:item_display");
            CompoundTag item = new CompoundTag();
            item.putString("id", ForgeRegistries.ITEMS.getKey(look(l.kind(), k, done).getItem()).toString());
            item.putByte("Count", (byte) 1);
            tag.put("item", item);
        }
        CompoundTag tr = new CompoundTag();
        tr.put("left_rotation", floats(0, 0, 0, 1));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        // (a block display draws from its corner: centre it on the track)
        tr.put("translation", specimen ? floats(-scale / 2, -scale / 2, -scale / 2) : floats(0, 0, 0));
        tr.put("scale", floats(scale, scale, scale));
        tag.put("transformation", tr);
        Entity e = EntityType.create(tag, level).orElse(null);
        if (!(e instanceof Display d)) return null;
        d.addTag(PART);
        d.setNoGravity(true);
        double[] at = l.along(along(l, k, count(l), level.getGameTime()));
        d.moveTo(ResearchFloor.ORIGIN.getX() + at[0], ResearchFloor.ORIGIN.getY() + at[1], ResearchFloor.ORIGIN.getZ() + at[2], 0, 0);
        level.addFreshEntity(d);
        return d;
    }

    private static ListTag floats(float... v) {
        ListTag t = new ListTag();
        for (float f : v) t.add(FloatTag.valueOf(f));
        return t;
    }

    /** What part {@code k} of a line looks like, unfinished or done. */
    static ItemStack look(String kind, int k, boolean done) {
        return switch (kind) {
            case "rune" -> new ItemStack(done ? Items.CHISELED_POLISHED_BLACKSTONE : Items.SMOOTH_STONE);
            default -> done ? new ItemStack(Items.OBSERVER) : new ItemStack(switch (k % 3) { case 0 -> Items.IRON_INGOT; case 1 -> Items.CHAIN; default -> Items.LIGHTNING_ROD; });
        };
    }

    private static AABB box(ResearchPlan.Line l) {
        BlockPos o = ResearchFloor.ORIGIN;
        int[] b = l.box();
        return new AABB(o.getX() + b[0], o.getY() + b[1], o.getZ() + b[2], o.getX() + b[3] + 1, o.getY() + b[4] + 1, o.getZ() + b[5] + 1);
    }

    private static boolean near(ServerLevel level, ResearchPlan.Line l) {
        AABB b = box(l).inflate(NEAR);
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && b.contains(p.position())) return true;
        return false;
    }

    private static void sweep(ServerLevel level, ResearchPlan.Line l, @Nullable List<Display> keep) {
        AABB b = box(l);
        if (!level.isLoaded(BlockPos.containing(b.getCenter()))) return;
        for (Display d : level.getEntitiesOfClass(Display.class, b.inflate(2), e -> e.getTags().contains(PART)))
            if (keep == null || !keep.contains(d)) d.discard();
    }

    // --- every tick on the floor ---------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !ResearchFloor.is(level)) return;
        List<ResearchPlan.Line> lines = ResearchPlan.PLAN.lines;
        if (lines.isEmpty() || level.players().isEmpty()) {
            if (!LIVE.isEmpty()) dropAll();
            return;
        }
        long now = level.getGameTime();
        State s = of(level);
        if (clock.length != lines.size()) {
            clock = new long[lines.size()];
            java.util.Arrays.fill(clock, now);
        }
        for (int i = 0; i < lines.size(); i++) {
            ResearchPlan.Line l = lines.get(i);
            boolean running = !s.shut(i) && powered(level, l);
            if (running) clock[i]++;
            if (wasRunning.length != lines.size()) wasRunning = new boolean[lines.size()];
            if (wasRunning[i] != running) {
                wasRunning[i] = running;
                HouseRunes.machine(level, i);
            }
            List<Display> parts = live(i);
            if (now % 20 == 0) {
                boolean on = near(level, l);
                if (on && parts == null) {
                    sweep(level, l, null);
                    parts = new ArrayList<>();
                    for (int k = 0, n = count(l); k < n; k++) {
                        Display d = part(level, l, k, false);
                        if (d != null) parts.add(d);
                    }
                    LIVE.set(i, parts);
                    valveLit(level, l, !s.shut(i));
                } else if (!on && parts != null) {
                    for (Display d : parts) d.discard();
                    LIVE.set(i, parts = null);
                } else if (!on && now % 200 == 0) sweep(level, l, null);
            }
            if (parts == null) continue;
            if (running && (now + i * 97L) % MAKE_EVERY == 0) make(level, s, i);
            long t = clock[i];
            int n = parts.size();
            for (int k = 0; k < n; k++) {
                Display d = parts.get(k);
                if (d.isRemoved()) continue;
                double dist = along(l, k, n, t);
                double[] at = l.along(dist);
                d.setPos(ResearchFloor.ORIGIN.getX() + at[0], ResearchFloor.ORIGIN.getY() + at[1], ResearchFloor.ORIGIN.getZ() + at[2]);
                if (l.change() >= 0 && d instanceof Display.ItemDisplay item) {
                    ItemStack want = look(l.kind(), k, dist >= l.change());
                    if (!item.getSlot(0).get().is(want.getItem())) item.getSlot(0).set(want);
                }
            }
            if (now % 60 == 0 && running) {
                double[] mid = l.along(l.length() / 2);
                level.playSound(null, ResearchFloor.ORIGIN.getX() + mid[0], ResearchFloor.ORIGIN.getY() + mid[1], ResearchFloor.ORIGIN.getZ() + mid[2],
                        SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.6f, 0.55f);
            }
        }
        if (now % 10 == 0) units(level, s, now);
    }

    // --- the defender line: the alarm's reinforcements -------------------------------------------------

    private static void units(ServerLevel level, State s, long now) {
        List<ResearchPlan.Line> lines = ResearchPlan.PLAN.lines;
        boolean alarm = Security.roused(level);
        if (alarm) {
            for (int i = 0; i < lines.size(); i++) {
                ResearchPlan.Line l = lines.get(i);
                if (!l.kind().equals("defender") || s.shut(i) || !powered(level, l) || s.built[i] >= BUILD_MAX || now - s.lastBuild < BUILD_EVERY) continue;
                BlockPos at = ResearchFloor.world(l.end());
                if (!level.isLoaded(at)) continue;
                if (build(level, l, i, s.built[i], at) != null) {
                    s.built[i]++;
                    s.lastBuild = now;
                    s.setDirty();
                }
            }
            return;
        }
        boolean any = false;
        for (int b : s.built) any |= b > 0;
        if (any) {
            s.built = new int[s.built.length];
            s.setDirty();
        }
        // Stood down: each walks back onto its line and is taken in.
        for (Facsimile f : Security.defenders(level)) {
            if (!f.getPersistentData().contains(UNIT)) continue;
            int i = f.getPersistentData().getInt(UNIT);
            if (i < 0 || i >= lines.size()) { f.discard(); continue; }
            BlockPos at = ResearchFloor.world(lines.get(i).end());
            if (f.position().distanceToSqr(at.getCenter()) < 2.5 || f.getPersistentData().getLong(UNIT + "_home") > 0 && now - f.getPersistentData().getLong(UNIT + "_home") > 1200) {
                SceneFx.play(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(f.getX(), f.getY() + 1, f.getZ()), 0.45f, 3); // was ELECTRIC_SPARK
                level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.HOSTILE, 0.7f, 0.6f);
                f.discard();
                continue;
            }
            if (!f.getPersistentData().contains(UNIT + "_home")) f.getPersistentData().putLong(UNIT + "_home", now);
            if (f.getTarget() != null) f.setTarget(null);
            if (f.getNavigation().isDone()) f.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.9);
        }
    }

    /** A defender finished on line {@code i}, stepping off its end at {@code at} into the alarm. */
    @Nullable
    private static Facsimile build(ServerLevel level, ResearchPlan.Line l, int i, int nth, BlockPos at) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, l.yaw(), 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.makeDefender(DefenderBodies.forDock("line", nth), level.getSeed() ^ at.asLong() * 31 + level.getGameTime(), -1);
        f.getPersistentData().putInt(Security.EPOCH, Security.of(level).epoch);
        f.getPersistentData().putInt(UNIT, i);
        f.setYRot(l.yaw());
        f.setYHeadRot(l.yaw());
        f.yBodyRot = l.yaw();
        level.addFreshEntity(f);
        f.provoke(SecurityRules.ALARM_TICKS);
        ServerPlayer near = null;
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && !p.isCreative() && (near == null || p.distanceToSqr(f) < near.distanceToSqr(f))) near = p;
        if (near != null && near.distanceToSqr(f) < 96 * 96) f.setTarget(near);
        SceneFx.play(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5), 0.45f, 5); // was ELECTRIC_SPARK
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.HOSTILE, 1f, 0.5f);
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.HOSTILE, 0.8f, 1.4f);
        return f;
    }

    // --- the valve -------------------------------------------------------------------------------------

    /** Someone turned the valve at {@code pos}: its line winds down for the rest of the shift. */
    public static void turn(ServerLevel level, BlockPos pos, Player player) {
        if (!ResearchFloor.is(level)) return;
        List<ResearchPlan.Line> lines = ResearchPlan.PLAN.lines;
        State s = of(level);
        for (int i = 0; i < lines.size(); i++) {
            ResearchPlan.Line l = lines.get(i);
            if (!ResearchFloor.world(l.valve()).equals(pos)) continue;
            if (s.shut(i)) {
                level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.BLOCKS, 0.3f, 0.5f);
                return;
            }
            s.shutAt[i] = Math.max(1, level.getGameTime());
            s.setDirty();
            valveLit(level, l, false);
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 1.5f, 0.5f);
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.BLOCKS, 1f, 0.4f);
            Security.rouse(level, pos, player);
            return;
        }
    }

    private static void valveLit(ServerLevel level, ResearchPlan.Line l, boolean lit) {
        BlockPos p = ResearchFloor.world(l.valve());
        if (!level.isLoaded(p)) return;
        BlockState st = level.getBlockState(p);
        if (st.is(LabRegistry.LINE_VALVE.get()) && st.getValue(LineValveBlock.LIT) != lit)
            level.setBlock(p, st.setValue(LineValveBlock.LIT, lit), Block.UPDATE_CLIENTS);
    }
}
