package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.GovernorRules;
import com.jams.relicforge.core.rune.works.WorksRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.Map;

/**
 * The Mana Governor at work (Create integration, layer 2; design "Create integration design (1.20.1)"). Each cycle a
 * formed Governor finds the shaft set against its keystone (Create's own shaft becomes a Governor Shaft there), pays for the
 * load that shaft carried over the last cycle, and sets its speed for the next: full while its keystone can pay, then a half
 * and a quarter as Mana runs short, then stopped. Every belt and press on the shaft slows with it, which is the tell.
 * <p>
 * Create's classes are named only behind {@link Driver}, which compat.create.CreateKinetics sets when Create is installed;
 * without it a Governor forms and turns nothing.
 */
public final class Governors {
    private Governors() {}

    /** What the Governor turns: Create's side. */
    public interface Driver {
        /**
         * The Governor Shaft against {@code key}'s {@code face}, making one of a plain shaft on that axis; null when
         * there's no shaft there.
         */
        Shaft at(ServerLevel level, BlockPos key, Direction face);
    }

    /** A Governor Shaft. */
    public interface Shaft {
        /** The load it carried at its current speed (its share of its network's). */
        double carried();

        /** Turns it at {@code rpm} (0 stops it), offering {@code perRpm} stress capacity per rpm, until it stops being driven. */
        void drive(float rpm, float perRpm);

        /** What its Goggles readout shows: the Mana it spends a second and how full its keystone is (0 to 1). */
        void report(double manaPerSecond, double fill);
    }

    private static Driver driver;

    /** Set once at setup by Create's side. */
    public static void driver(Driver d) {
        driver = d;
    }

    public static boolean driven() {
        return driver != null;
    }

    /** What each Governor last knew: the share of full speed it turns at and the load it carries at full speed. */
    private record Known(double share, double full) {}

    private static final Map<Long, Known> KNOWN = new HashMap<>();

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        if (driver == null) {
            m.status = "works.relicforge.status.governor_still";
            return;
        }
        Shaft shaft = driver.at(c.level, n.pos, n.dir);
        if (shaft == null) {
            KNOWN.remove(n.id);
            m.status = "works.relicforge.status.governor_shaft";
            return;
        }
        Known k = KNOWN.getOrDefault(n.id, new Known(1, 0));
        double seconds = WorksRules.CYCLE_TICKS / 20.0;
        // The last cycle's load, paid now (Create only knows the load once the shaft has turned).
        double drawn = shaft.carried();
        double before = n.ins.charge;
        double bill = n.cost(GovernorRules.mana(drawn, seconds));
        n.ins.charge = Math.max(0, n.ins.charge - bill);
        double full = GovernorRules.fullLoad(drawn, k.share(), k.full());
        int tier = m.shape.tier();
        double share = n.on(c.level, c.now) ? GovernorRules.share(n.ins.charge, n.cost(GovernorRules.mana(full, seconds))) : 0;
        shaft.drive((float) (GovernorRules.rpm(tier) * share), GovernorRules.perRpm(tier, m.shape.blocks().size()));
        KNOWN.put(n.id, new Known(share, full));
        shaft.report(bill / seconds, n.ins.charge / Math.max(1, WorksRuntime.cap(n.ins)));
        m.status = !n.on(c.level, c.now) ? "works.relicforge.status.gated"
                : share >= 1 ? "works.relicforge.status.governor_turning"
                : share > 0 ? "works.relicforge.status.governor_slow" : "works.relicforge.status.governor_stopped";
        if (bill > 0) c.data.setDirty();
        WorksRuntime.syncCharge(c, n, before);
    }
}
