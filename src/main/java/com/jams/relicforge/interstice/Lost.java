package com.jams.relicforge.interstice;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.Slipstream;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Lost between rooms (Nether/End expansion 4.2, NE14, step 5): the mod's accidents get a rare new outcome. Falling into
 * the void, falling out of a Backrooms level (or a fold in one), or a slipstream walk carried past the edge of the
 * world: now and then you come to in the Interstice instead, standing on a Strand, preferably one of the room you fell
 * out of. No word of it; the way on is a Seam. Under {@code backrooms.entry} and {@code interstice.accidents}.
 */
public final class Lost {
    private Lost() {}

    /** Of the overworld's void falls that would drop you into the Backrooms, this share lands you here instead. */
    public static final double VOID_SHARE = 0.25;
    /** Falling out of the bottom of a Backrooms level. */
    public static final double BACKROOMS_FALL = 0.2;
    /** A slipstream walk past the edge of the world. */
    public static final double SLIP_EDGE = 0.15;
    /** How many web cells out from the middle a landing may be (never the main island's own). */
    static final int CELLS = 3;

    public static boolean on() {
        return Backrooms.accidents() && ServerConfig.intersticeStrands() && ServerConfig.intersticeAccidents();
    }

    /** Rolls {@code chance}, and on a hit loses {@code p} into the Interstice. True if they went. */
    public static boolean roll(ServerPlayer p, double chance) {
        return on() && p.getRandom().nextDouble() < chance && lose(p);
    }

    /** A slipstream exit: lost if the walk carried them past the world's edge and the roll says so. */
    public static boolean slip(ServerPlayer p) {
        if (!on()) return false;
        DimensionTravel.Point from = DimensionTravel.returnPoint(p).orElse(null);
        ServerLevel level = from == null ? null : p.server.getLevel(from.dimension());
        if (level == null || !Slipstream.pastEdge(level, from, Slipstream.drift(p))) return false;
        return roll(p, SLIP_EDGE);
    }

    /** Sends {@code p} to the top of a Strand, out along it, slow-falling in case it was cut there. */
    public static boolean lose(ServerPlayer p) {
        ServerLevel end = p.server.getLevel(Level.END);
        if (end == null || p.isSpectator()) return false;
        Room from = Traffic.room(p.level().dimension());
        StrandWeb.Strand s = pick(IntersticeWorld.web(end.getSeed()), from, p.getRandom());
        if (s == null) return false;
        RandomSource rng = p.getRandom();
        for (int tries = 0; tries < 8; tries++) {
            int u = (int) Math.round(s.u(0.25 + rng.nextDouble() * 0.5));
            int[] c = s.corner(u);
            if (StrandWeb.cleared(s.alongZ ? c[0] : u, s.alongZ ? u : c[0])) continue;
            BlockPos top = Splicers.top(s, u);
            boolean ours = DimensionTravel.ours(p.level().dimension());
            p.stopRiding();
            p.fallDistance = 0;
            if (!DimensionTravel.send(p, Level.END, Vec3.atBottomCenterOf(top), rng.nextFloat() * 360)) return false;
            if (ours) DimensionTravel.clearReturn(p);
            p.setDeltaMovement(Vec3.ZERO);
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, false, false));
            NetherEndDeeds.award(p, "interstice/lost");
            return true;
        }
        return false;
    }

    /** A Strand round the middle of the web: one of {@code room}'s if any, else any. */
    @Nullable
    static StrandWeb.Strand pick(StrandWeb web, @Nullable Room room, RandomSource rng) {
        List<StrandWeb.Strand> all = web.strandsAround(0, 0, CELLS), mine = new ArrayList<>();
        if (all.isEmpty()) return null;
        for (StrandWeb.Strand s : all) if (s.room == room) mine.add(s);
        List<StrandWeb.Strand> from = mine.isEmpty() ? all : mine;
        return from.get(rng.nextInt(from.size()));
    }
}
