package com.jams.relicforge.release;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.control.DuelRules;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.release.ReleaseRules;
import com.jams.relicforge.core.release.SpiritBond;
import com.jams.relicforge.core.release.SpiritPanel;
import com.jams.relicforge.core.rite.ReleaseRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.effect.DuelService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The spirit's duels (Release, 2026-10-19): from the relic's spirit page you challenge the blade's spirit for its next
 * stage, or spar it for one more technique of a stage you know. It stands up out of the blade in your shape and its own
 * light, holding the blade as that stage shapes it, and the ground takes you both into the relic's own duel arena
 * (effect.DuelService). Beat it and the stage, or the technique, is yours (and the first time, its name). Lose, or run
 * out of time, and it spares you: you come back with a heart left and it won't fight again for a while.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SpiritTrials {
    private SpiritTrials() {}

    private static final class Trial {
        final UUID player, spirit;
        final RelicGenome genome;
        final Rite rite;
        final int stage;
        final boolean spar;
        final long until;
        long nextTechnique;
        boolean decided;

        Trial(UUID player, UUID spirit, RelicGenome genome, Rite rite, int stage, boolean spar, long until) {
            this.player = player;
            this.spirit = spirit;
            this.genome = genome;
            this.rite = rite;
            this.stage = stage;
            this.spar = spar;
            this.until = until;
        }
    }

    /** By the spirit's id. */
    private static final Map<UUID, Trial> TRIALS = new ConcurrentHashMap<>();

    /** Whether {@code id} is a spirit in a trial now (a spirit nobody's fighting fades: Doppelganger.tick). */
    public static boolean known(UUID id) {
        return TRIALS.containsKey(id);
    }

    @Nullable
    private static Trial of(UUID player) {
        for (Trial t : TRIALS.values()) if (t.player.equals(player)) return t;
        return null;
    }

    /** Challenges (or spars) the spirit of {@code genome}'s blade for {@code stage}. */
    static void challenge(ServerPlayer p, RelicGenome genome, Rite rite, int stage, boolean spar) {
        SpiritBond bond = ReleaseService.bond(p, genome.seed());
        SpiritPanel.Info info = ReleaseService.info(p, genome);
        String why = spar ? SpiritPanel.sparRefusal(bond, rite, info) : SpiritPanel.challengeRefusal(bond, rite, info);
        if (!why.isEmpty() || stage < ReleaseRules.RELEASE || stage > ReleaseRite.stages(rite) || of(p.getUUID()) != null) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.spirit.refused").withStyle(ChatFormatting.GRAY));
            return;
        }
        ServerLevel level = p.serverLevel();
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return;
        Vec3 ahead = p.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 at = p.position().add(ahead.scale(2.5));
        d.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
        d.bind(p, DuelRules.LIMIT_TICKS + 400, 1.0);
        d.makeSpirit(ReleaseService.color(genome), true);
        dress(d, p, ReleaseService.bladeGenome(genome, ReleaseRite.form(rite, stage)), DuelRules.LIMIT_TICKS + 400,
                p.getMaxHealth() * ReleaseRules.SPIRIT_HEALTH[stage] * (1 + 0.04 * (genome.level() - 1)), ReleaseRules.SPIRIT_ATTACK[stage]);
        d.setCustomName(bond.named() ? Component.literal(rite.str("name", ""))
                : Component.translatable("entity.relicforge.blade_spirit"));
        level.addFreshEntity(d);
        Visuals.cue(level, genome, PowerCue.RELEASE, at, at.add(0, 1, 0), d.getBbHeight(), ReleaseRules.SEALED);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.4f, 0.6f);

        long now = level.getGameTime();
        Trial t = new Trial(p.getUUID(), d.getUUID(), genome, rite, stage, spar, now + DuelRules.LIMIT_TICKS);
        t.nextTechnique = now + ReleaseRules.SPIRIT_TECHNIQUE_TICKS[stage];
        TRIALS.put(d.getUUID(), t);
        // The duel itself runs past the trial's own clock, so the trial always ends it first (and takes the spirit away
        // before the arena could send it out into the world).
        if (!DuelService.challenge(CastContext.of(p, genome, 1.0), d, DuelRules.LIMIT_TICKS + 200)) {
            TRIALS.remove(d.getUUID());
            d.discard();
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.spirit.refused").withStyle(ChatFormatting.GRAY));
            return;
        }
        com.jams.relicforge.juice.Juice.banner(p, Component.translatable(spar ? "message.relicforge.spirit.spar" : "message.relicforge.spirit.challenge",
                Component.translatable("release.relicforge.stage." + ReleaseRules.STAGES.get(stage))),
                Component.translatable("message.relicforge.spirit.challenge.line"), ReleaseService.color(genome), "warn");
    }

    /**
     * Arms and sizes a spirit (or Union's ally): copies of {@code owner}'s armour, the blade in hand, and its health and
     * attack. The blade is conjured to the spirit itself, so it can hold it.
     */
    static void dress(Doppelganger d, ServerPlayer owner, RelicGenome blade, int ticks, double health, double attack) {
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            d.setItemSlot(s, owner.getItemBySlot(s).copy());
        }
        Item item = ModItems.conjured(blade.form());
        if (item != null) {
            d.setItemSlot(EquipmentSlot.MAINHAND, ConjuredItem.create(item, blade, d.getUUID(), owner.level().getGameTime(), ticks, 1.0, 1));
        }
        AttributeInstance hp = d.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(Math.max(10, health));
        d.setHealth((float) Math.max(10, health));
        AttributeInstance atk = d.getAttribute(Attributes.ATTACK_DAMAGE);
        if (atk != null) atk.setBaseValue(attack);
    }

    // --- the fight ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRIALS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        ServerLevel arena = server.getLevel(ModDimensions.POCKET);
        long now = server.overworld().getGameTime();
        for (Iterator<Trial> it = TRIALS.values().iterator(); it.hasNext(); ) {
            Trial t = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(t.player);
            LivingEntity spirit = arena != null && arena.getEntity(t.spirit) instanceof LivingEntity l ? l : null;
            if (t.decided) {
                // Kept until the duel has sent everyone home, so the spirit is never mistaken for a stray.
                if (p == null || !DuelService.duelling(p) || now > t.until + 400) it.remove();
                continue;
            }
            if (p == null) {
                // Gone mid-fight: the spirit goes back into its blade, and nothing is learned.
                if (spirit != null) spirit.discard();
                it.remove();
                continue;
            }
            boolean started = DuelService.duelling(p);
            if (!started && now > t.until - DuelRules.LIMIT_TICKS + 100) {
                // Out of the arena some other way (fell, was pulled out): nothing learned, no rest either.
                if (spirit != null) spirit.discard();
                it.remove();
                continue;
            }
            if (now >= t.until) {
                spare(p, t, spirit, "message.relicforge.spirit.time");
                continue;
            }
            if (spirit == null || !spirit.isAlive()) continue;
            if (now % 10 == 0) {
                Visuals.cue(arena, t.genome, PowerCue.RELEASE_AURA, spirit.position(), spirit.getEyePosition(), spirit.getBbHeight(), 0);
            }
            // Now and then it uses the technique the stage teaches, when you're close enough to feel it.
            if (now >= t.nextTechnique && spirit.distanceToSqr(p) < 49 && p.level() == spirit.level()) {
                t.nextTechnique = now + ReleaseRules.SPIRIT_TECHNIQUE_TICKS[t.stage];
                MartialArt art = MartialArt.byId(ReleaseRite.firstArt(t.rite, t.stage));
                if (art != null) {
                    spirit.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
                    com.jams.relicforge.cast.martial.Martial.fire(CastContext.of(spirit, t.genome, ReleaseRules.TECHNIQUE_POWER[t.stage] * 0.6), art);
                }
            }
        }
    }

    /** The spirit falls: what it guarded is yours. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        Trial t = TRIALS.get(event.getEntity().getUUID());
        if (t == null || t.decided || event.getEntity().getServer() == null) return;
        t.decided = true;
        ServerPlayer p = event.getEntity().getServer().getPlayerList().getPlayer(t.player);
        if (p == null) return;
        ItemStack stack = ThrallService.relicStack(p, t.genome.seed());
        if (stack.isEmpty()) return;
        SpiritBond before = ReleaseService.bond(stack);
        SpiritBond after = before.won(t.stage, ReleaseRite.firstArt(t.rite, t.stage), t.genome.seed(), t.rite.flag("alone"));
        ReleaseService.setBond(stack, after);
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
        String name = t.rite.str("name", "");
        Component title;
        Component line;
        if (!before.named()) {
            title = Component.translatable("message.relicforge.spirit.named", name);
            line = Component.translatable("message.relicforge.spirit.named.line", t.rite.str("call", ""), name);
        } else if (after.learned() > before.learned()) {
            title = Component.translatable("message.relicforge.spirit.learned",
                    Component.translatable("release.relicforge.stage." + ReleaseRules.STAGES.get(t.stage)));
            line = Component.literal(name);
        } else {
            title = Component.translatable("message.relicforge.spirit.won");
            line = Component.literal(name);
        }
        // P4: the banner says what was learned (a naming banner doesn't, so its stage goes over the hotbar), and so does a new
        // technique; none of it goes to chat.
        if (after.learned() > before.learned() && !before.named()) {
            p.displayClientMessage(Component.translatable("message.relicforge.spirit.learned",
                    Component.translatable("release.relicforge.stage." + ReleaseRules.STAGES.get(t.stage))).withStyle(ChatFormatting.GOLD), true);
        }
        for (String a : after.techniques(t.stage)) {
            if (!before.techniques(t.stage).contains(a)) p.displayClientMessage(Component.translatable("message.relicforge.spirit.technique",
                    Component.translatable("relicforge.delivery." + a)).withStyle(ChatFormatting.GOLD), true);
        }
        com.jams.relicforge.juice.Juice.banner(p, title, line, ReleaseService.color(t.genome), "banner");
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    /** A blow that would kill the challenger: the spirit stays its hand. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFatal(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Trial t = of(p.getUUID());
        if (t == null || t.decided) return;
        event.setCanceled(true);
        p.setHealth(ReleaseRules.SPARED_HEALTH);
        p.clearFire();
        ServerLevel arena = p.getServer() == null ? null : p.getServer().getLevel(ModDimensions.POCKET);
        LivingEntity spirit = arena != null && arena.getEntity(t.spirit) instanceof LivingEntity l ? l : null;
        spare(p, t, spirit, "message.relicforge.spirit.spared");
    }

    /** The trial is lost: the spirit goes back into the blade, you go home, and it rests. */
    private static void spare(ServerPlayer p, Trial t, @Nullable LivingEntity spirit, String message) {
        t.decided = true;
        if (spirit != null) {
            Visuals.cue((ServerLevel) spirit.level(), t.genome, PowerCue.SEAL, spirit.position(), spirit.getEyePosition(), spirit.getBbHeight(), 0);
            spirit.discard();
        }
        DuelService.yieldFight(p);
        ItemStack stack = ThrallService.relicStack(p, t.genome.seed());
        int rest = ReleaseRules.duelRestTicks(t.spar, t.rite.flag("alone"));
        if (!stack.isEmpty()) ReleaseService.setBond(stack, ReleaseService.bond(stack).lost(p.level().getGameTime() + rest));
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
        p.displayClientMessage(Component.translatable(message, rest / 20).withStyle(ChatFormatting.GRAY), true); // P4: not chat
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.0f, 0.5f);
    }
}
