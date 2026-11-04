package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.HouseClock;
import net.minecraft.server.level.ServerLevel;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.InvestigationClock;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The world's secret (secrets design, step 3 "core rolls"): which roll it is, how hard, which seals are open, and the
 * shared-hours {@link InvestigationClock}. The secret itself ({@link SecretWeb}) is rolled again from the seed whenever
 * it's wanted and never saved or sent whole; players only ever get the clues they have seen.
 *
 * <p>Seasons (S24 A): fate WORLD. A season turn rolls the next secret: new script, new web, new region codes, every seal
 * shut, the clock back to zero ({@link #seasonReroll}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorldSecrets extends SavedData {
    static final String NAME = "relicforge_secrets";

    /**
     * Game rule relicforgeSecrets (S11 A): 0 off (seals open, for packs that want none of it), 1 gentle, 2 standard
     * (default), 3 cryptic. Read when a secret is rolled; changing it takes effect at the next roll, except off, which
     * opens everything at once.
     */
    public static final GameRules.Key<GameRules.IntegerValue> RULE = GameRules.register("relicforgeSecrets",
            GameRules.Category.MISC, GameRules.IntegerValue.create(2));
    /**
     * Game rule relicforgeSecretValveHours (S3 C): shared hours after which the Research seal starts failing by itself.
     * 0 (default) = never: no solve, no outbreak.
     */
    public static final GameRules.Key<GameRules.IntegerValue> VALVE_HOURS = GameRules.register("relicforgeSecretValveHours",
            GameRules.Category.MISC, GameRules.IntegerValue.create(0));

    /** Ticks a player may stand still and still count as playing. */
    static final int IDLE = 5 * 60 * 20;

    /** Which secret this is: 0 for the world's first, one more each season turn. */
    int roll;
    /** The tuning it was rolled with. */
    Tuning tuning;
    /** Open seals by id: when (shared hours, in ticks) and who. */
    final Map<Integer, Opened> opened = new HashMap<>();
    final InvestigationClock clock = new InvestigationClock();
    /** Step 6: Facts answered at their seal's site (a seal opens once all of its are). */
    final java.util.Set<Integer> answered = new java.util.HashSet<>();
    /** Step 4: a copy of every card anyone has seen, for the Research Floor's filing cabinets (newest last). */
    final java.util.List<com.jams.relicforge.core.secret.Evidence> records = new java.util.ArrayList<>();
    static final int RECORDS = 400;

    /** A seal opened: at what point on the clock, by whom (names, for the Hall of Records). */
    public record Opened(long ticks, String by) {}

    /** Audit 2026-11-04 Q3 A: the building's clock offset ({@link HouseClock}); set once, lined up with the sky's day. */
    long houseOffset;
    boolean houseSet;

    /** Rolled from {@link #roll}, {@link #tuning} and the world seed when wanted. Not saved. */
    private SecretWeb web;
    private long webSeed;

    public static WorldSecrets of(MinecraftServer server) {
        WorldSecrets d = server.overworld().getDataStorage().computeIfAbsent(WorldSecrets::load, WorldSecrets::new, NAME);
        if (d.tuning == null) {
            d.tuning = Tuning.of(server.getGameRules().getInt(RULE));
            d.setDirty();
        }
        if (!d.houseSet) {
            ServerLevel ow = server.overworld();
            d.houseOffset = HouseClock.offsetFor(ow.getGameTime(), ow.getDayTime());
            d.houseSet = true;
            d.setDirty();
        }
        return d;
    }

    /**
     * The building's time now (audit 2026-11-04 Q3 A): what every House hour reads (thin walls, knocks, bells, sleep spots,
     * lamps, Echoes, sky lines), read like a day time. Sleeping doesn't skip it.
     */
    public static long houseTime(MinecraftServer server) {
        return HouseClock.time(server.overworld().getGameTime(), of(server).houseOffset);
    }

    /** The House hour now (0 dawn .. 3 midnight). */
    public static int houseHour(MinecraftServer server) {
        return com.jams.relicforge.core.secret.SealRules.timeOfDay(houseTime(server));
    }

    /** The world's clock offset, for the client. */
    public static long houseOffset(MinecraftServer server) {
        return of(server).houseOffset;
    }

    /** Sets the building's time (the test kit's hour commands); the clients hear it with the sky lines. */
    public static void setHouseTime(MinecraftServer server, long time) {
        WorldSecrets d = of(server);
        d.houseOffset = HouseClock.offsetFor(server.overworld().getGameTime(), time);
        d.setDirty();
        SkyGlyphs.send(server, null);
    }

    /** The seed everything in this world's secret rolls from, region codes included. */
    public static long seed(MinecraftServer server) {
        return Seeds.combine(server.getWorldData().worldGenOptions().seed(), Seeds.combine(Seeds.ofString("secret"), of(server).roll));
    }

    /** The world's secret, rolled (and kept) on first ask. */
    public static SecretWeb web(MinecraftServer server) {
        WorldSecrets d = of(server);
        long s = seed(server);
        if (d.web == null || d.webSeed != s || d.web.tuning != d.tuning) {
            d.web = SecretWeb.roll(s, d.tuning);
            d.webSeed = s;
        }
        return d.web;
    }

    /** Whether the game rule has the secrets off: every seal counts as open. */
    public static boolean off(MinecraftServer server) {
        return server.getGameRules().getInt(RULE) == 0;
    }

    /** Whether seal {@code id} is open (always, with the secrets off). */
    public static boolean open(MinecraftServer server, int id) {
        return off(server) || of(server).opened.containsKey(id);
    }

    /** Opens seal {@code id} for the whole world. False if it was already. A main seal starts the breadth rule over. */
    public static boolean openSeal(MinecraftServer server, int id, String by) {
        WorldSecrets d = of(server);
        if (d.opened.containsKey(id)) return false;
        SecretWeb w = web(server);
        if (id < 0 || id >= w.seals.size()) return false;
        d.opened.put(id, new Opened(d.clock.ticks, by));
        if (w.seals.get(id).kind().main) d.clock.mainOpened();
        d.setDirty();
        return true;
    }

    /** The filing cabinets' copies of everyone's cards. */
    public static java.util.List<com.jams.relicforge.core.secret.Evidence> records(MinecraftServer server) {
        return java.util.List.copyOf(of(server).records);
    }

    /** A card someone saw goes in the files too (once per sighting, oldest out first). */
    static void record(MinecraftServer server, com.jams.relicforge.core.secret.Evidence e) {
        WorldSecrets d = of(server);
        String k = e.key();
        for (com.jams.relicforge.core.secret.Evidence r : d.records) if (r.key().equals(k)) return;
        d.records.add(e);
        while (d.records.size() > RECORDS) d.records.remove(0);
        d.setDirty();
    }

    /** The Facts answered so far. */
    public static java.util.Set<Integer> answered(MinecraftServer server) {
        return java.util.Collections.unmodifiableSet(of(server).answered);
    }

    /** A Fact answered at its seal's site. False if it already was. */
    static boolean answer(MinecraftServer server, int fact) {
        WorldSecrets d = of(server);
        if (!d.answered.add(fact)) return false;
        d.setDirty();
        return true;
    }

    /** The open seals' ids. */
    public static java.util.Set<Integer> openSeals(MinecraftServer server) {
        if (off(server)) {
            java.util.Set<Integer> all = new java.util.HashSet<>();
            for (int i = 0; i < web(server).seals.size(); i++) all.add(i);
            return all;
        }
        java.util.Set<Integer> out = new java.util.HashSet<>(of(server).opened.keySet());
        // A cell already broken (a live world migrated, the valve failed, an admin let it out) counts its seal open.
        if (Containment.outCell(server) >= 0) {
            for (com.jams.relicforge.core.secret.SecretWeb.Seal s : web(server).seals)
                if (s.kind() == com.jams.relicforge.core.secret.SealKind.HIVE_CELL) out.add(s.id());
        }
        // Step 10: deep seals a world is already past (no wall for a hatch, the Annex already reached, Act 1 come and gone).
        DeepSeals.passed(server, web(server), out);
        return java.util.Collections.unmodifiableSet(out);
    }

    public static InvestigationClock clock(MinecraftServer server) {
        return of(server).clock;
    }

    public int roll() {
        return roll;
    }

    public Tuning tuning() {
        return tuning;
    }

    public Map<Integer, Opened> opened() {
        return opened;
    }

    /** A real day number, for the clock's daily cap and roster. */
    public static long today() {
        return Math.floorDiv(System.currentTimeMillis(), 86_400_000L);
    }

    /**
     * Season turn (S24 A): the next secret. New script, new web, new region codes; every seal shut; the clock (and the
     * roster's hours) back to zero. The game rule's tuning is read again.
     */
    public static void seasonReroll(MinecraftServer server) {
        WorldSecrets d = of(server);
        d.roll++;
        d.tuning = Tuning.of(server.getGameRules().getInt(RULE));
        d.opened.clear();
        d.answered.clear();
        d.clock.ticks = 0;
        d.clock.hands.clear();
        d.web = null;
        d.setDirty();
    }

    // --- the clock ---------------------------------------------------------------------------------

    /** Where each player last stood and looked, and when that last changed (not saved). */
    private static final Map<UUID, double[]> LAST = new HashMap<>();

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        WorldSecrets d = null;
        long day = today();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator() || idle(p)) continue;
            if (d == null) d = of(server);
            d.clock.add(p.getUUID(), 20, day);
        }
        if (d != null && server.getTickCount() % 1200 == 0) d.setDirty();
        if (server.getTickCount() % 12000 == 0) LAST.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    /** Standing still and looking the same way for {@link #IDLE}: away from the keyboard, not playing. */
    static boolean idle(ServerPlayer p) {
        double[] l = LAST.get(p.getUUID());
        int now = p.server.getTickCount();
        double x = p.getX(), y = p.getY(), z = p.getZ(), yaw = p.getYRot(), pitch = p.getXRot();
        if (l == null || Math.abs(l[0] - x) + Math.abs(l[1] - y) + Math.abs(l[2] - z) > 0.5 || Math.abs(l[3] - yaw) + Math.abs(l[4] - pitch) > 2) {
            LAST.put(p.getUUID(), new double[] {x, y, z, yaw, pitch, now});
            return false;
        }
        return now - l[5] > IDLE;
    }

    // --- saving ------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        tag.putInt("Tuning", tuning == null ? Tuning.STANDARD.ordinal() : tuning.ordinal());
        ListTag seals = new ListTag();
        for (Map.Entry<Integer, Opened> e : opened.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putInt("Seal", e.getKey());
            t.putLong("At", e.getValue().ticks());
            t.putString("By", e.getValue().by());
            seals.add(t);
        }
        tag.put("Opened", seals);
        tag.putLong("Clock", clock.ticks);
        ListTag hands = new ListTag();
        for (Map.Entry<UUID, InvestigationClock.Hand> e : clock.hands.entrySet()) {
            CompoundTag t = new CompoundTag();
            InvestigationClock.Hand h = e.getValue();
            t.putUUID("Id", e.getKey());
            t.putLong("Day", h.day);
            t.putLong("Today", h.today);
            t.putLong("Seen", h.seen);
            t.putLong("Total", h.total);
            t.putLong("SinceMain", h.sinceMain);
            hands.add(t);
        }
        tag.put("Hands", hands);
        ListTag recs = new ListTag();
        for (com.jams.relicforge.core.secret.Evidence e : records) recs.add(Casebook.write(e));
        tag.put("Records", recs);
        tag.putIntArray("Answered", answered.stream().mapToInt(Integer::intValue).toArray());
        if (houseSet) tag.putLong("HouseOffset", houseOffset);
        return tag;
    }

    static WorldSecrets load(CompoundTag tag) {
        WorldSecrets d = new WorldSecrets();
        d.roll = tag.getInt("Roll");
        d.tuning = tag.contains("Tuning") ? Tuning.values()[Math.floorMod(tag.getInt("Tuning"), Tuning.values().length)] : null;
        for (Tag t : tag.getList("Opened", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.opened.put(c.getInt("Seal"), new Opened(c.getLong("At"), c.getString("By")));
        }
        d.clock.ticks = tag.getLong("Clock");
        for (Tag t : tag.getList("Hands", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            InvestigationClock.Hand h = new InvestigationClock.Hand();
            h.day = c.getLong("Day");
            h.today = c.getLong("Today");
            h.seen = c.getLong("Seen");
            h.total = c.getLong("Total");
            h.sinceMain = c.getLong("SinceMain");
            d.clock.hands.put(c.getUUID("Id"), h);
        }
        for (Tag t : tag.getList("Records", Tag.TAG_COMPOUND)) d.records.add(Casebook.read((CompoundTag) t));
        for (int f : tag.getIntArray("Answered")) d.answered.add(f);
        d.houseSet = tag.contains("HouseOffset");
        d.houseOffset = tag.getLong("HouseOffset");
        return d;
    }
}
