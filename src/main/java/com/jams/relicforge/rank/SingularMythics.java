package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * Singular Mythics (rf124, Jams's 4A: a rule, off by default): with the game rule
 * {@code relicforgeSingularMythics} on, each calamity belongs to one relic in the world, the one forged
 * last. Any older relic carrying it goes quiet: it still casts, but its calamity won't come.
 * Claims are made when a relic is forged (or, for a relic nobody forged since the rule was set, on its
 * first unleash).
 */
public final class SingularMythics extends SavedData {
    public static final GameRules.Key<GameRules.BooleanValue> RULE = GameRules.register("relicforgeSingularMythics",
            GameRules.Category.MISC, GameRules.BooleanValue.create(false));

    private static final String NAME = RelicForge.MODID + "_singular_mythics";
    private final Map<String, Long> owners = new HashMap<>();

    /** Loads the rule (called once from mod construction so it's registered before worlds load). */
    public static void init() {}

    public static boolean on(MinecraftServer server) {
        return server.getGameRules().getBoolean(RULE);
    }

    static SingularMythics of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(SingularMythics::load, SingularMythics::new, NAME);
    }

    /** A season turn (season soft wipe, Q7 B): every calamity is free for the next relic forged with it. */
    public static void seasonClear(MinecraftServer server) {
        SingularMythics s = of(server);
        s.owners.clear();
        s.setDirty();
    }

    private static SingularMythics load(CompoundTag tag) {
        SingularMythics s = new SingularMythics();
        for (String k : tag.getAllKeys()) s.owners.put(k, tag.getLong(k));
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        owners.forEach(tag::putLong);
        return tag;
    }

    /** A relic was just forged: if it carries a calamity, it takes it from whoever had it. */
    public static void forged(MinecraftServer server, RelicGenome g) {
        if (!g.rank().hasCalamity()) return;
        SingularMythics s = of(server);
        s.owners.put(g.rank().calamity().kind(), g.seed());
        s.setDirty();
    }

    /** Whether this relic's calamity has gone quiet because a newer relic holds it (always false with the rule off). */
    public static boolean quiet(MinecraftServer server, RelicGenome g) {
        if (!on(server) || !g.rank().hasCalamity()) return false;
        SingularMythics s = of(server);
        Long owner = s.owners.get(g.rank().calamity().kind());
        if (owner == null) {
            s.owners.put(g.rank().calamity().kind(), g.seed());
            s.setDirty();
            return false;
        }
        return owner != g.seed();
    }
}
