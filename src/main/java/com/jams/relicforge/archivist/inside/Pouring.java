package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Spending the Font inside (I7A): hold use on an iris door, a battery, a spawner or a great eye's lid and a beam of
 * white light pours your share into it ({@link InsideRules#POUR} each time the hand repeats). Sneak and use to splash
 * yourself (or the player you're facing) and wash a Marker's tag off. Out in the overworld while the Return is fought
 * inside, sneak and use on the ground to call a taking under yourself ({@link Boarding#call}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Pouring {
    private Pouring() {}

    /** A hand free to pour: nothing in it, or nothing that places a block. */
    static boolean free(ItemStack held) {
        return held.isEmpty() || !(held.getItem() instanceof BlockItem);
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || p.isSpectator()) return;
        if (!free(p.getMainHandItem())) return;
        if (!Inside.in(p.level())) {
            if (p.isShiftKeyDown() && p.getMainHandItem().isEmpty() && Boarding.call(p)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
            return;
        }
        if (p.isShiftKeyDown()) {
            splash(p, p);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        BlockPos pos = event.getPos();
        int ring = Bands.ring(pos.getZ() + 0.5);
        if (ring == 4) {
            // the Heart's chamber: its ledge batteries charge their Font lances
            if (HeartFight.pour(p, pos)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
            return;
        }
        // ring three's seal gates (G3A): poured open for good
        if (ring == 3 && ScriptoriumGround.pour(p, pos)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        // ring two's ground: a margin note poured into, a marked shelf pulled (StacksGround)
        if (ring == 2 && StacksGround.use(p, pos)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        Feature f;
        if (ring == 2) {
            f = StacksPlan.at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.0, REACH_TWO);
        } else if (ring == 3) {
            f = ScriptoriumPlan.at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.0, REACH_THREE);
        } else {
            if (pos.getY() < RingPlan.FLOOR - 1 || pos.getY() > RingPlan.FLOOR + RingPlan.BULKHEAD) return;
            f = RingPlan.at(RingPlan.wrap(pos.getX()) + 0.5, pos.getZ() + 0.5, 1.0);
            // ring one's crust walls take poured Font too (FleshPlan)
            if (f == null && Flesh.pourCrust(p, pos)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
        }
        if (f == null || f.kind() == Kind.WELL || f.kind() == Kind.PAD) return;
        pour(p, f, pos, ring == 2 || ring == 3 ? ring : 1);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || !Inside.in(p.level())) return;
        if (!p.isShiftKeyDown() || !(event.getTarget() instanceof ServerPlayer other) || !free(p.getMainHandItem())) return;
        splash(p, other);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** How far over a ring two feature's deck its blocks reach (a lamp stands tall; a door's arch taller). */
    static final double REACH_TWO = 12;
    /** How far over ring three's pages its organs reach (a quill rack's tallest quill; a folio door). */
    static final double REACH_THREE = 13;

    /** {@code p} pours into feature {@code f} on ring {@code ring} (the block they're pouring at is {@code pos}). */
    static void pour(ServerPlayer p, Feature f, BlockPos pos, int ring) {
        // the ring's guardian (G5A): the last battery before the spoke wakes it, and none takes Font while it stands
        if (f.kind() == Kind.BATTERY && Guardians.hold(p, f, pos, ring)) return;
        MinecraftServer server = p.server;
        double have = Beyond.share(server, p.getUUID());
        if (have <= 1e-6) {
            if (server.getTickCount() % 10 < 4) p.displayClientMessage(Component.translatable("message.relicforge.inside.no_font"), true);
            return;
        }
        InsideState s = InsideState.of(server);
        RingProgress g = s.ring(ring);
        RingProgress.Poured r = g.pour(f, Math.min(have, InsideRules.POUR), s.time);
        ServerLevel level = p.serverLevel();
        if (r.used() > 0) {
            Beyond.spendShare(p, r.used());
            s.setDirty();
            beam(level, p, pos);
        }
        String name = ring == 3 ? switch (f.kind()) {
            case DOOR -> "folio";
            case BATTERY -> "inkwell";
            case SPAWNER -> "rack";
            case INDEX -> "seal";
            default -> f.kind().name().toLowerCase(java.util.Locale.ROOT);
        } : ring == 2 && f.kind() == Kind.SPAWNER ? "desk" : f.kind().name().toLowerCase(java.util.Locale.ROOT);
        String key = "message.relicforge.inside." + switch (r.outcome()) {
            case POURED -> "poured_" + name;
            case OPENED -> ring == 3 ? "folio_opened" : "door_opened";
            case CLEANSED -> ring == 3 ? "rack_cleansed" : ring == 2 ? "desk_cleansed" : "spawner_cleansed";
            case LIT -> ring == 3 ? "inkwell_lit" : "battery_lit";
            case EYE_OPENED -> ring == 3 ? "eye_opened_three" : "eye_opened";
            case NOT_YET -> ring == 3 ? "eye_not_yet_three" : ring == 2 ? "eye_not_yet_two" : "eye_not_yet";
            case FULL -> "full_" + name;
            case NOTHING -> "no_font";
            case INDEX_LIT -> ring == 3 ? "seal_poured" : "index_lit";
        };
        int pct = (int) Math.round(100 * progressOf(g, f));
        int need = InsideRules.spokeNeeds(Inside.onRing(server, ring).size(), g.battery.length);
        switch (r.outcome()) {
            case OPENED -> {
                level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 3f, 0.5f);
                level.playSound(null, pos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 2f, 0.8f);
                InsideCues.pourBurst(level, Vec3.atBottomCenterOf(pos), InsideCues.DOOR, f.radius());
                p.displayClientMessage(Component.translatable(key), true);
            }
            case CLEANSED -> {
                level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 2f, 1.2f);
                InsideCues.pourBurst(level, Vec3.atBottomCenterOf(pos), InsideCues.SPAWNER, f.radius());
                tellAll(server, Component.translatable(key, f.district() + 1));
                if (g.districtClean(f.district())) tellAll(server, Component.translatable(ring == 3 ? "message.relicforge.inside.district_clean_three"
                        : ring == 2 ? "message.relicforge.inside.district_clean_two" : "message.relicforge.inside.district_clean", f.district() + 1));
            }
            case LIT -> {
                level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2f, 1.0f);
                InsideCues.pourBurst(level, Vec3.atBottomCenterOf(pos), InsideCues.BATTERY, f.radius());
                tellAll(server, Component.translatable(key, g.lit(), need));
            }
            case EYE_OPENED -> {
                for (ServerPlayer o : server.getPlayerList().getPlayers()) {
                    o.serverLevel().playSound(null, o.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 0.7f, 0.5f);
                }
                InsideCues.pourBurst(level, Vec3.atBottomCenterOf(pos), InsideCues.EYE, f.radius());
                tellAll(server, Component.translatable(key, f.district() + 1, g.eyesOpen()));
            }
            case INDEX_LIT -> {
                level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 2f, 0.6f);
                level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.5f, 1.4f);
                InsideCues.pourBurst(level, Vec3.atBottomCenterOf(pos), ring == 3 ? InsideCues.SEAL : InsideCues.INDEX, f.radius());
                tellAll(server, Component.translatable(key, f.district() + 1));
            }
            default -> p.displayClientMessage(Component.translatable(key, pct, g.lit(), need), true);
        }
        if (r.outcome() != RingProgress.Outcome.POURED && r.outcome() != RingProgress.Outcome.NOT_YET
                && r.outcome() != RingProgress.Outcome.FULL && r.outcome() != RingProgress.Outcome.NOTHING) {
            Inside.refresh(level, s);
            Stacks.refresh(level, s);
            Scriptorium.refresh(level, s);
            Inside.syncAll(server, true);
        }
    }

    /** How far a feature has come, 0..1 (a battery its charge). */
    static double progressOf(RingProgress g, Feature f) {
        int d = f.district(), i = f.index();
        return switch (f.kind()) {
            case DOOR -> g.doorOpen[d] ? 1 : g.doorPoured[d] / InsideRules.DOOR;
            case BATTERY -> g.battery(d, i);
            case SPAWNER -> g.spawnerClean(d, i) ? 1 : g.spawnerPoured[d * g.SPAWNERS + i] / InsideRules.SPAWNER;
            case SOCKET -> g.eyeOpen[d] ? 1 : g.eyePoured[d] / InsideRules.EYE;
            case INDEX -> g.indexLit[d] ? 1 : g.indexPoured[d] / InsideRules.INDEX;
            default -> 0;
        };
    }

    /** A beam of white light from the hand to where it pours. */
    static void beam(ServerLevel level, ServerPlayer p, BlockPos pos) {
        Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6)).add(0, -0.35, 0);
        Vec3 to = Vec3.atCenterOf(pos);
        InsideCues.pourBeam(level, from, to);
        if (level.getGameTime() % 8 < 4) level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    /** A splash of Font over {@code who}: a Marker's tag washes off. */
    static void splash(ServerPlayer p, ServerPlayer who) {
        if (!Inside.marked(who)) {
            if (who == p) p.displayClientMessage(Component.translatable("message.relicforge.inside.splash_unneeded"), true);
            return;
        }
        if (Beyond.spendShare(p, InsideRules.SPLASH) < InsideRules.SPLASH - 1e-6) {
            p.displayClientMessage(Component.translatable("message.relicforge.inside.no_font"), true);
            return;
        }
        Inside.unmark(who);
        ServerLevel level = who.serverLevel();
        InsideCues.splash(level, who);
        level.playSound(null, who.blockPosition(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1f, 1.4f);
        who.displayClientMessage(Component.translatable("message.relicforge.inside.washed"), true);
    }

    static void tellAll(MinecraftServer server, Component c) {
        for (ServerPlayer o : Inside.players(server)) o.displayClientMessage(c, false);
    }
}
