package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where each player's presses stand (rf236, core.cast.PressRules): a timed press waiting to be a tap or a hold, the
 * step a kit is on, and an aimed relic's mark. Kept per player and slot, in memory: logging out or the server
 * stopping lets them all go. CastingService decides what a press does; this only remembers.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Presses {
    private Presses() {}

    public record Hold(long seed, long start) {}

    private record Combo(long seed, int step, int steps, long at) {}

    public record Mark(long seed, Vec3 at, long until) {}

    private record Key(UUID player, int slot) {}

    private static final Map<Key, Hold> HOLDS = new HashMap<>();
    private static final Map<Key, Combo> COMBOS = new HashMap<>();
    private static final Map<Key, Mark> MARKS = new HashMap<>();

    private static Key key(ServerPlayer p, int slot) {
        return new Key(p.getUUID(), slot);
    }

    private static long now(ServerPlayer p) {
        return p.level().getGameTime();
    }

    // --- tap and hold ------------------------------------------------------------------------------

    public static void startHold(ServerPlayer p, int slot, long seed) {
        HOLDS.put(key(p, slot), new Hold(seed, now(p)));
        sync(p, slot);
    }

    @Nullable
    public static Hold holding(ServerPlayer p, int slot) {
        return HOLDS.get(key(p, slot));
    }

    @Nullable
    public static Hold endHold(ServerPlayer p, int slot) {
        Hold h = HOLDS.remove(key(p, slot));
        if (h != null) sync(p, slot);
        return h;
    }

    // --- kits --------------------------------------------------------------------------------------

    /** The step this press of a {@code steps}-step kit is (1 for a relic that isn't one). */
    public static int nextStep(ServerPlayer p, int slot, long seed, int steps) {
        Combo c = COMBOS.get(key(p, slot));
        if (c == null || c.seed() != seed) return 1;
        return PressRules.nextStep(c.step(), steps, now(p) - c.at());
    }

    public static void stepped(ServerPlayer p, int slot, long seed, int step, int steps) {
        COMBOS.put(key(p, slot), new Combo(seed, step, steps, now(p)));
        sync(p, slot);
    }

    public static void endCombo(ServerPlayer p, int slot) {
        if (COMBOS.remove(key(p, slot)) != null) sync(p, slot);
    }

    // --- aim then confirm --------------------------------------------------------------------------

    @Nullable
    public static Mark mark(ServerPlayer p, int slot, long seed) {
        Mark m = MARKS.get(key(p, slot));
        if (m == null || m.seed() != seed || m.until() <= now(p)) return null;
        return m;
    }

    public static void unmark(ServerPlayer p, int slot) {
        if (MARKS.remove(key(p, slot)) != null) sync(p, slot);
    }

    /** The first press of an aimed relic: marks the spot looked at within the aim's range, or says nothing's in reach. */
    public static void aim(ServerPlayer p, int slot, RelicGenome genome, CastProfile profile, EffectSpec aim) {
        double range = aim.num("range", 32);
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(range));
        BlockHitResult hit = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) {
            p.displayClientMessage(Component.translatable("message.relicforge.aim.nothing", genome.name()).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Vec3 at = hit.getLocation();
        MARKS.put(key(p, slot), new Mark(genome.seed(), at, now(p) + Math.round(aim.num("window", 5) * 20)));
        sync(p, slot);
        CastContext ctx = CastContext.of(p, genome, profile, 1.0, false, 0);
        // rf256: a reticle locks onto the ground, with a light standing up from it and a sound of its own.
        Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.AIM_MARK, at, at, (float) Math.max(2, profile.radius()), 0);
        p.displayClientMessage(Component.translatable("message.relicforge.aim.marked", genome.name()).withStyle(ChatFormatting.GOLD), true);
    }

    /**
     * Once a tick: a kit whose window lapsed waits out the rest of its cooldown (less the time since its last step),
     * and each mark still waiting is telegraphed where it lies; one left too long fades.
     */
    static void lapse(ServerPlayer p, SpatialCore core) {
        if (COMBOS.isEmpty() && MARKS.isEmpty()) return; // nobody mid-kit or aiming: no keys to build
        long now = now(p);
        for (int slot = 0; slot < SpatialCore.SEATS; slot++) {
            Key k = key(p, slot);
            Combo c = COMBOS.get(k);
            if (c != null && now - c.at() > PressRules.COMBO_WINDOW_TICKS) {
                COMBOS.remove(k);
                sync(p, slot);
                CastProfile profile = core.profile(slot);
                RelicGenome genome = core.genome(slot);
                if (profile != null && genome != null && genome.seed() == c.seed()) {
                    core.setCooldown(slot, (int) Math.max(core.cooldown(slot), profile.cooldownTicks() - (now - c.at())));
                }
            }
            Mark m = MARKS.get(k);
            if (m == null) continue;
            RelicGenome genome = core.genome(slot);
            CastProfile profile = core.profile(slot);
            if (m.until() <= now || genome == null || profile == null || genome.seed() != m.seed() || !p.isAlive()) {
                MARKS.remove(k);
                sync(p, slot);
                continue;
            }
            if ((now - m.until()) % 10 == 0) {
                // rf256: the reticle turns and closes in as the window runs out, ticking at the end.
                Visuals.cue(CastContext.of(p, genome, profile, 1.0, false, 0), com.jams.relicforge.core.visual.PowerCue.AIM_HELD, m.at(), m.at(),
                        (float) Math.max(2, profile.radius()), (int) Math.min(100, m.until() - now));
            }
        }
    }

    private static void forget(UUID id) {
        HOLDS.keySet().removeIf(k -> k.player().equals(id));
        COMBOS.keySet().removeIf(k -> k.player().equals(id));
        MARKS.keySet().removeIf(k -> k.player().equals(id));
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        // rf251: a kit left mid-way waits out its full cooldown, as if its window had lapsed, so relogging doesn't skip it.
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> {
            for (int slot = 0; slot < SpatialCore.SEATS; slot++) {
                Combo c = COMBOS.get(key(p, slot));
                CastProfile profile = core.profile(slot);
                RelicGenome genome = core.genome(slot);
                if (c != null && profile != null && genome != null && genome.seed() == c.seed()) {
                    core.setCooldown(slot, (int) Math.max(core.cooldown(slot), profile.cooldownTicks() - (now(p) - c.at())));
                }
            }
        });
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        // A mark is a spot in the world left behind; holds and kits carry on.
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        for (int slot = 0; slot < SpatialCore.SEATS; slot++) unmark(p, slot);
    }

    /** rf258: tells the player's core HUD where this slot's presses stand (network.PressStatePacket). */
    private static void sync(ServerPlayer p, int slot) {
        Key k = key(p, slot);
        Hold h = HOLDS.get(k);
        Combo c = COMBOS.get(k);
        Mark m = MARKS.get(k);
        com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                new com.jams.relicforge.network.PressStatePacket(slot, h == null ? -1 : h.start(), c == null ? 0 : c.step(),
                        c == null ? 0 : c.steps(), c == null ? 0 : c.at(), m == null ? Vec3.ZERO : m.at(), m == null ? 0 : m.until()));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        HOLDS.clear();
        COMBOS.clear();
        MARKS.clear();
    }
}
