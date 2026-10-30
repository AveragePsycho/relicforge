package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.utility.StaffKey;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.OfficeDoorBlock;
import com.jams.relicforge.backrooms.OvertimeClock;
import com.jams.relicforge.core.backrooms.Overtime;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * The Lost Ascendancy (New Leaf depth pass, step 5d). Roots: Lobby Legs, Worn Badge, Clocked In (all in the Backrooms).
 * Wayfinder finds the way out (Mapped Halls: sight in the dark; Sure Footing; Known Doors glow faintly; Exit Sense: the
 * nearest door out hums to you through the walls), Night Shift works the late hours (Dark Adapted, Late Hours, Union
 * Rules, Graveyard Shift; Overtimer: every shift of Overtime makes you stronger, not just the floor), Keyholder carries
 * the building's keys (Pass Card: a bare hand opens a locked office door as a way out, once every twenty minutes; Quick
 * Exit; Master Key: once a minute). Trials: a whole Overtime lived through (Lights Out), five floors walked, a Department
 * Head beaten, twenty Findings in the Backrooms. Tells: a yellow glimmer at a door, the lights' hum.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendLost {
    private AscendLost() {}

    static final int YELLOW = 0xE0D070;
    /** Late Hours and Overtimer: everything dealt per shift; Overtimer also taken. */
    static final double LATE_HOURS = 0.03, OVERTIMER_DEALT = 0.08, OVERTIMER_TAKEN = 0.04;
    /** Graveyard Shift: a kill this late or later heals this share. */
    static final int GRAVEYARD_FROM = Overtime.AFTER_HOURS;
    static final double GRAVEYARD = 0.05;
    /** Known Doors and Exit Sense: how far round a door is looked for (blocks across, up and down), and how often (ticks). */
    static final int KNOWN_REACH = 12, SENSE_REACH = 24, RISE = 4, DOORS_EVERY = 60, SENSE_EVERY = 100;
    /** Pass Card and Master Key: how long between bare-handed doors (ticks), and how long a door stays open (seconds). */
    static final int PASS_EVERY = 20 * 60 * 20, MASTER_EVERY = 20 * 60, PASS_SECONDS = 20, MASTER_SECONDS = 40;
    /** Mapped Halls: night vision given, renewed before it runs under ten seconds (it would pulse). */
    static final int SIGHT_TICKS = 400, SIGHT_RENEW = 240;
    /** Quick Exit: what leaving the Backrooms gives (ticks). */
    static final int QUICK_EXIT = 200;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long lastDoor = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.LOST, id);
    }

    /** Union Rules: a late shift's Facsimiles hit this walker no harder than the first shift's. */
    public static boolean union(LivingEntity victim) {
        return victim instanceof ServerPlayer p && has(p, "union_rules");
    }

    private static int shift(ServerPlayer p) {
        return Backrooms.inside(p.level()) ? OvertimeClock.shift(p) : 0;
    }

    // ---- fighting ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        float f = 1;
        if (victim instanceof ServerPlayer p && has(p, "overtimer")) f *= (float) Math.max(0.5, 1 - OVERTIMER_TAKEN * shift(p));
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.LOST)) {
            int s = shift(p);
            if (s > 0) {
                if (has(p, "overtimer")) f *= (float) (1 + OVERTIMER_DEALT * s);
                else if (has(p, "late_hours")) f *= (float) (1 + LATE_HOURS * s);
            }
        }
        if (f != 1) event.setAmount(event.getAmount() * f);
    }

    /** Sure Footing: no falls hurt in the Backrooms. */
    @SubscribeEvent
    public static void fell(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && Backrooms.inside(p.level()) && has(p, "sure_footing")) event.setDamageMultiplier(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.head(dead)) for (ServerPlayer p : AscendKit.walkersNear(dead, Path.LOST)) AscendService.advance(p, "lost_head", 1);
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k != null && has(k, "graveyard_shift") && shift(k) >= GRAVEYARD_FROM) k.heal((float) (k.getMaxHealth() * GRAVEYARD));
    }

    /** A Finding or better made in the Backrooms (from Research). */
    public static void found(ServerPlayer p) {
        if (AscendKit.walks(p, Path.LOST) && Backrooms.inside(p.level())) AscendService.advance(p, "lost_deeds", 1);
    }

    // ---- doors -----------------------------------------------------------------------------------------------------------

    /** Pass Card and Master Key: a bare hand, crouching, turns in a locked office door like a key. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level) || !Backrooms.inside(level)) return;
        if (!p.isCrouching() || !p.getMainHandItem().isEmpty() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        boolean master = has(p, "master_key");
        // Staff's Keycard turns them in as a Pass Card does.
        if (!master && !has(p, "pass_card") && !AscendKit.has(p, Path.STAFF, "keycard")) return;
        BlockState state = level.getBlockState(event.getPos());
        if (!StaffKey.turnsIn(level, state)) return;
        Live l = LIVE.of(p);
        long now = level.getGameTime();
        if (now - l.lastDoor < (master ? MASTER_EVERY : PASS_EVERY)) return;
        if (StaffKey.use(p, level, event.getPos(), master ? MASTER_SECONDS : PASS_SECONDS, null) != InteractionResult.SUCCESS) return;
        l.lastDoor = now;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** Quick Exit: out of the Backrooms, a burst of speed and mending. Five floors walked: the run's tally of floors. */
    @SubscribeEvent
    public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.LOST)) return;
        BackroomsLevels.Def to = BackroomsLevels.of(event.getTo());
        if (to != null) floor(p, to);
        if (to == null && BackroomsLevels.of(event.getFrom()) != null && has(p, "quick_exit")) {
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, QUICK_EXIT, 1, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, QUICK_EXIT, 0, false, false));
        }
    }

    private static void floor(ServerPlayer p, BackroomsLevels.Def d) {
        SpatialCore.get(p).ifPresent(core -> {
            var b = core.stats().leaf().ascend();
            if (b.counter("floor:" + d.id()) > 0) return;
            b.count("floor:" + d.id(), 1);
            core.stats().markDirty();
            AscendService.advance(p, "lost_floors", 1);
        });
    }

    // ---- every so often ---------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 13) return;
        if (!AscendKit.walks(p, Path.LOST) || !p.isAlive() || !(p.level() instanceof ServerLevel level) || !Backrooms.inside(level)) return;
        BackroomsLevels.Def here = BackroomsLevels.of(level);
        if (here != null) floor(p, here);
        if (OvertimeClock.shift(p) >= Overtime.LIGHTS_OUT) AscendService.advance(p, "lost_overtime", 1);
        if (has(p, "mapped_halls")) {
            MobEffectInstance nv = p.getEffect(MobEffects.NIGHT_VISION);
            if (nv == null || nv.getDuration() < SIGHT_RENEW) p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, SIGHT_TICKS, 0, false, false));
        }
        if (has(p, "dark_adapted")) {
            p.removeEffect(MobEffects.DARKNESS);
            p.removeEffect(MobEffects.BLINDNESS);
        }
        boolean known = has(p, "known_doors") && p.tickCount % DOORS_EVERY < 20;
        boolean sense = has(p, "exit_sense") && p.tickCount % SENSE_EVERY < 20;
        if (known || sense) doors(p, level, known, sense);
    }

    /** Known Doors: the ways out close by glimmer for you. Exit Sense: the nearest hums to you through the walls. */
    private static void doors(ServerPlayer p, ServerLevel level, boolean known, boolean sense) {
        int reach = sense ? SENSE_REACH : KNOWN_REACH;
        BlockPos c = p.blockPosition(), nearest = null;
        double best = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((YELLOW >> 16) & 255) / 255f, ((YELLOW >> 8) & 255) / 255f, (YELLOW & 255) / 255f), 1f);
        for (int dy = -RISE; dy <= RISE; dy++) for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
            m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
            if (!level.isLoaded(m)) continue;
            BlockState s = level.getBlockState(m);
            if (!(s.getBlock() instanceof OfficeDoorBlock) || s.getValue(OfficeDoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            if (!s.getValue(OfficeDoorBlock.EXIT) && !s.getValue(OfficeDoorBlock.PASSAGE)) continue;
            double d = m.distSqr(c);
            if (d < best) {
                best = d;
                nearest = m.immutable();
            }
            if (known && Math.abs(dx) <= KNOWN_REACH && Math.abs(dz) <= KNOWN_REACH)
                level.sendParticles(p, dust, true, m.getX() + 0.5, m.getY() + 1.2, m.getZ() + 0.5, 6, 0.25, 0.6, 0.25, 0);
        }
        if (sense && nearest != null)
            p.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.BEACON_AMBIENT), SoundSource.AMBIENT, nearest.getX() + 0.5, nearest.getY() + 1,
                    nearest.getZ() + 0.5, 1.6f, 1.4f, p.getRandom().nextLong()));
    }
}
