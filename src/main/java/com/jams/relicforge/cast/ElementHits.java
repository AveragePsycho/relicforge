package com.jams.relicforge.cast;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.element.ElementSpec;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a data element's hits do besides their damage (rf255, core.element.ElementSpec.Hit): each element of the relic that
 * has a hit puts its effects on the creature struck, shows its cue, and then spares that creature for the hit's "every"
 * seconds, so a beam or an aura doesn't hold it for good. Only the power's own hits count (not echoes, splinters or
 * chained bursts: depth 0), and a creature that shrugged the hit off (touch_stat_check) is spared it too.
 */
public final class ElementHits {
    private ElementHits() {}

    /** When each creature is free of each element's hit again, in game ticks: "uuid|element". */
    private static final Map<String, Long> SPARED_UNTIL = new ConcurrentHashMap<>();

    /** The longest a creature is ever spared (ElementBook.problem caps "every" at 60 s). */
    private static final long MAX_SPARED = 60 * 20;

    /** Forgets every creature (the server stopped; game times start over in the next world). */
    public static void clear() {
        SPARED_UNTIL.clear();
    }

    public static void onHit(CastContext ctx, LivingEntity target) {
        if (ctx.depth() > 0 || !target.isAlive()) return;
        long now = ctx.level().getGameTime();
        for (String element : ctx.genome().elements()) {
            ElementSpec.Hit hit = ElementBook.hit(element);
            if (hit.isEmpty()) continue;
            String key = target.getUUID() + "|" + element;
            Long until = SPARED_UNTIL.get(key);
            if (until != null && now < until && until <= now + MAX_SPARED) continue;
            SPARED_UNTIL.put(key, now + Math.round(hit.spared() * 20));
            EffectPrimitives.applyToTarget(ctx, hit.effects(), target);
            Visuals.elementHit(ctx, target, element, hit.cue());
        }
        // Past entries go, and so does any from another world's clock (a later game time than a hit could ever set).
        if (SPARED_UNTIL.size() > 512) SPARED_UNTIL.values().removeIf(t -> t < now || t > now + MAX_SPARED);
    }
}
