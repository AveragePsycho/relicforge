package com.jams.relicforge.hex;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.hex.Effigy;
import com.jams.relicforge.core.hex.Hex;
import com.jams.relicforge.core.hex.HexAct;
import com.jams.relicforge.core.hex.HexCurse;
import com.jams.relicforge.core.hex.HexPanel;
import com.jams.relicforge.core.hex.HexSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.HexcraftRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.Aim;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Hexcraft rite in play (core.rite.HexcraftRite, cornerstone 42). The relic's shelf and pouch (core.hex.Hex) live on
 * its stack; this service takes locks from what its bearer strikes, works effigies on their creatures wherever they are
 * in reach (a cast of the doll, or a button on the panel), and keeps the wasting curse's grip (nothing heals a wasted
 * creature) in memory.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HexService {
    private HexService() {}

    /** On the relic stack: its shelf as JSON (core.hex.Hex). */
    public static final String TAG = "RelicHex";
    public static final int HEX_RGB = HexPanel.HEX_RGB;

    /** Creatures under the wasting curse: until when (game time). Nothing heals them meanwhile. */
    private static final Map<UUID, Long> WASTING = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            HexSpec spec = HexSpec.of(rite);
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            Hex h = read(stack, spec, player.level().getGameTime());
            CastContext ctx = CastContext.of(player, genome, 1.0);
            if (HexcraftRite.WORK.equals(action)) return workRefusal(player, h, spec, h.readied(), h.readiedAct());
            // A snip (or a plain cast with nothing on the shelf): something in reach, or on a Mythic doll the place itself.
            if (snipTarget(ctx, spec) != null || (spec.mythic() && HexcraftRite.SNIP.equals(action))) return null;
            return Component.translatable("message.relicforge.rite.hexcraft.snip_none");
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            boolean shelved = !stack.isEmpty() && !read(stack, HexSpec.of(rite), player.level().getGameTime()).shelf().isEmpty();
            return HexcraftRite.actions(shelved);
        }

        /** The relic's own hit (any relic but a doll): by chance, a lock of what it struck. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!trigger.equals(Rite.HIT) || !(ctx.caster() instanceof ServerPlayer p) || subject == null) return;
            takeLock(p, ctx.genome().seed(), HexSpec.of(rite), subject, Effigy.LOCK);
        }

        @Override
        public double hitChance(Rite rite, LivingEntity target) {
            return HexSpec.of(rite).lockChance();
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            HexSpec spec = HexSpec.of(rite);
            long now = player.level().getGameTime();
            Hex h = read(stack, spec, now);
            List<Integer> reach = new ArrayList<>();
            for (Effigy e : h.shelf()) reach.add(reach(player, e, spec));
            return HexPanel.page(h, spec, reach, now);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            HexSpec spec = HexSpec.of(rite);
            long now = player.level().getGameTime();
            Hex h = read(stack, spec, now);
            HexPanel.Result r = HexPanel.apply(h, spec, action, now);
            Hex after = r.after();
            if (r.change() != null && r.change().what().equals(HexPanel.ACT)) {
                Component no = workRefusal(player, h, spec, r.change().index(), r.change().act());
                if (no != null) {
                    Juice.refused(player, no.copy().withStyle(ChatFormatting.GRAY));
                    return;
                }
                after = work(CastContext.of(player, genome, 1.0), genome, h, spec, r.change().index(), r.change().act());
            } else if (r.change() != null && r.change().what().equals(HexPanel.PLACE)) {
                after = shapePlace(player, genome, h, spec);
            } else if (action.widget().startsWith(HexPanel.MAKE) && !after.equals(h)) {
                made(player, after.readiedEffigy());
            }
            if (!after.equals(h)) write(stack, after);
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    public static Hex read(ItemStack stack, HexSpec spec, long now) {
        CompoundTag tag = stack.getTag();
        Hex h = tag == null || !tag.contains(TAG) ? Hex.EMPTY : Hex.fromJson(tag.getString(TAG));
        return h.fitted(spec, now);
    }

    public static void write(ItemStack stack, Hex h) {
        stack.getOrCreateTag().putString(TAG, h.toJson());
    }

    /** A player's first equipped Hexcraft relic: its genome, rite and spec, or null. */
    record Held(RelicGenome genome, Rite rite, HexSpec spec) {}

    @Nullable
    static Held held(Player p) {
        for (RelicGenome g : com.jams.relicforge.effect.SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (rite.kind().equals(HexcraftRite.ID)) return new Held(g, rite, HexSpec.of(rite));
        }
        return null;
    }

    // --- locks -----------------------------------------------------------------------------------------------

    /**
     * The lock_of_hair payload: a hit takes a lock of {@code target} for the bearer's Hexcraft relic (its first equipped
     * one), whatever relic struck.
     */
    public static void lockOfHair(LivingEntity caster, LivingEntity target) {
        if (!(caster instanceof ServerPlayer p)) return;
        Held h = held(p);
        if (h != null) takeLock(p, h.genome().seed(), h.spec(), target, Effigy.LOCK);
    }

    /** Whether {@code target} gives up a lock to {@code p} at all: a living creature, not theirs, not a player PvP spares. */
    static boolean lockable(ServerPlayer p, LivingEntity target) {
        if (target == p || !target.isAlive() || target instanceof ArmorStand || target.isSpectator()) return false;
        return harmable(p, target);
    }

    /** Whether {@code p}'s hexes may touch {@code e}: a player only where PvP allows, anything else that isn't theirs. */
    static boolean harmable(ServerPlayer p, LivingEntity e) {
        if (e == p || e.isSpectator() || e instanceof ArmorStand) return false;
        return e instanceof Player ? Allies.pvp(p, e) : !Allies.of(p, e);
    }

    /**
     * Takes a lock of {@code target} for relic {@code seed}: {@code base} grade, or heart's blood from something near death.
     * A boss gives up nothing to a Rare relic, and nothing less than a tooth to any. Shows the snip; returns whether the
     * pouch took it.
     */
    static boolean takeLock(ServerPlayer p, long seed, HexSpec spec, LivingEntity target, int base) {
        if (!lockable(p, target)) return false;
        boolean boss = EffectPrimitives.boss(target);
        int grade = Hex.gradeFor(base, target.getHealth() / Math.max(1, target.getMaxHealth()));
        if (boss && (!spec.fabled() || grade < Effigy.TOOTH)) return false;
        ItemStack stack = ThrallService.relicStack(p, seed);
        if (stack.isEmpty()) return false;
        long now = p.level().getGameTime();
        Hex h = read(stack, spec, now);
        String kind = String.valueOf(EntityType.getKey(target.getType()));
        Hex after = h.withLock(Effigy.lock(target.getUUID().toString(), kind, target.getDisplayName().getString(), grade, boss,
                target instanceof Player, now));
        if (after == h || after.equals(h)) return false;
        write(stack, after);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        if (target.level() instanceof ServerLevel level) {
            Vec3 c = target.getBoundingBox().getCenter();
            level.sendParticles(grade == Effigy.BLOOD ? ParticleTypes.DAMAGE_INDICATOR : ParticleTypes.CRIT, c.x, c.y, c.z, 4, 0.2, 0.2, 0.2, 0.05);
            RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.6f, grade == Effigy.TOOTH ? 0.7f : 1.3f);
        }
        if (boss) Juice.banner(p, Component.translatable("message.relicforge.rite.hexcraft.boss_lock", target.getDisplayName()),
                null, HEX_RGB, "drop_rare");
        return true;
    }

    /** The creature a snip would take a tooth from: in reach, lockable; or null. */
    @Nullable
    static LivingEntity snipTarget(CastContext ctx, HexSpec spec) {
        if (!(ctx.caster() instanceof ServerPlayer p)) return null;
        LivingEntity aimed = Aim.creature(ctx, HexcraftRite.SNIP_REACH);
        return aimed != null && lockable(p, aimed) ? aimed : null;
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer player, Rite rite) {
        HexSpec spec = HexSpec.of(rite);
        ItemStack stack = ThrallService.relicStack(player, ctx.genome().seed());
        if (stack.isEmpty()) return;
        long now = ctx.level().getGameTime();
        Hex h = read(stack, spec, now);
        String action = PressBindings.taken(player, ctx.genome());
        if (HexcraftRite.WORK.equals(action) && h.readiedEffigy() != null) {
            Component no = workRefusal(player, h, spec, h.readied(), h.readiedAct());
            if (no != null) {
                Juice.refused(player, no.copy().withStyle(ChatFormatting.GRAY));
                return;
            }
            write(stack, work(ctx, ctx.genome(), h, spec, h.readied(), h.readiedAct()));
            return;
        }
        LivingEntity aimed = snipTarget(ctx, spec);
        if (aimed != null) {
            // A snip is a nick: a scratch of damage and the tooth.
            Vec3 hand = Aim.hand(player);
            Visuals.tether(ctx, hand, aimed.getBoundingBox().getCenter());
            if (!takeLock(player, ctx.genome().seed(), spec, aimed, Effigy.TOOTH)) {
                RelicSounds.play(ctx.level(), hand.x, hand.y, hand.z, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.5f, 0.6f);
            }
            return;
        }
        if (spec.mythic() && HexcraftRite.SNIP.equals(action)) {
            write(stack, shapePlace(player, ctx.genome(), h, spec));
            return;
        }
        Juice.refused(player, Component.translatable("message.relicforge.rite.hexcraft.snip_none").withStyle(ChatFormatting.GRAY));
    }

    /** Why effigy {@code index} can't take {@code act} now (no such effigy, worn too thin, its creature out of reach), or null. */
    @Nullable
    static Component workRefusal(ServerPlayer player, Hex h, HexSpec spec, int index, HexAct act) {
        if (index < 0 || index >= h.shelf().size()) return Component.translatable("message.relicforge.rite.hexcraft.shelf_empty");
        Effigy e = h.shelf().get(index);
        if (act == null || !spec.can(act)) return Component.translatable("message.relicforge.rite.hexcraft.cant");
        if (!Hex.affords(e, act, spec)) return Component.translatable("message.relicforge.rite.hexcraft.worn", e.charges(), act.cost);
        int r = reach(player, e, spec);
        if (r == HexPanel.FAR) return Component.translatable("message.relicforge.rite.hexcraft.far");
        if (r == HexPanel.LOST) return Component.translatable("message.relicforge.rite.hexcraft.lost");
        return null;
    }

    /**
     * Polish P10: a player worked through their effigy feels the pin, and sees which way it came from: a short trail of
     * hex motes from them toward the hexer, for their eyes only, and a needle's prick.
     */
    static void pinTell(ServerPlayer victim, ServerPlayer hexer) {
        Vec3 from = victim.getBoundingBox().getCenter();
        Vec3 way = hexer.getBoundingBox().getCenter().subtract(from);
        if (way.lengthSqr() < 1e-4) return;
        way = way.normalize();
        for (int i = 1; i <= 8; i++) {
            Vec3 at = from.add(way.scale(0.4 * i));
            victim.serverLevel().sendParticles(victim, ParticleTypes.WITCH, true, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
        }
        victim.playNotifySound(SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.6f, 1.8f);
    }

    /** Blocks from {@code p} to effigy {@code e}'s creature (or spot), {@link HexPanel#FAR}, or {@link HexPanel#LOST}. */
    static int reach(ServerPlayer p, Effigy e, HexSpec spec) {
        if (e.place()) {
            if (!e.dim().equals(p.level().dimension().location().toString())) return HexPanel.LOST;
            double d = Math.sqrt(p.distanceToSqr(e.x() + 0.5, e.y(), e.z() + 0.5));
            return spec.reaches(d) ? (int) Math.round(d) : HexPanel.FAR;
        }
        LivingEntity c = creature(p, e);
        if (c == null) return HexPanel.LOST;
        double d = c.distanceTo(p);
        return spec.reaches(d, c instanceof Player) ? (int) Math.round(d) : HexPanel.FAR;
    }

    /** The living creature an effigy is of, in {@code p}'s dimension, or null. */
    @Nullable
    static LivingEntity creature(ServerPlayer p, Effigy e) {
        if (e.place() || e.target().isEmpty()) return null;
        try {
            Entity found = p.serverLevel().getEntity(UUID.fromString(e.target()));
            return found instanceof LivingEntity le && le.isAlive() ? le : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Works effigy {@code index} with {@code act} (already checked): it happens to its creature (and, with sympathy, its
     * kin around it), or to every foe in its place. Returns the hex after the charges are spent.
     */
    static Hex work(CastContext ctx, RelicGenome genome, Hex h, HexSpec spec, int index, HexAct act) {
        ServerPlayer p = (ServerPlayer) ctx.caster();
        Effigy e = h.shelf().get(index);
        double link = e.link(spec);
        doll(p, act);
        if (e.place()) {
            Vec3 c = new Vec3(e.x() + 0.5, e.y() + 0.5, e.z() + 0.5);
            Visuals.tinted(ctx.level(), HEX_RGB, PowerCue.SIGIL_SWEEP, c, c, e.radius(), 0);
            for (LivingEntity f : ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(e.radius()),
                    x -> x.isAlive() && x.distanceToSqr(c) <= e.radius() * e.radius() && foe(p, x))) {
                befall(ctx, f, act, link, h.curse());
            }
        } else {
            LivingEntity target = creature(p, e);
            if (target == null) return h;
            if (target instanceof Player other && !Allies.pvp(p, other)) return h;
            if (target instanceof Player && !spec.reaches(target.distanceTo(p), true)) return h;
            befall(ctx, target, act, link, h.curse());
            if (target instanceof ServerPlayer victim) pinTell(victim, p);
            if (genome.activeMotifs().contains(HexcraftRite.SYMPATHY)) {
                int kin = 0;
                for (LivingEntity k : target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(HexcraftRite.SYMPATHY_RADIUS),
                        x -> x != target && x.isAlive() && x.getType() == target.getType() && foe(p, x))) {
                    if (kin++ >= HexcraftRite.SYMPATHY_KIN) break;
                    Visuals.tinted(ctx.level(), HEX_RGB, PowerCue.ARC_HOP, target.getBoundingBox().getCenter(), k.getBoundingBox().getCenter(), 0.4f, 0);
                    befall(ctx, k, act, link * HexcraftRite.SYMPATHY_SHARE, h.curse());
                }
            }
        }
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/hexcraft");
        if (e.place()) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/hexcraft_mythic");
        Hex after = h.spend(index, act.cost);
        if (after.shelf().size() < h.shelf().size()) {
            // Worn through: it falls apart in the hand.
            Vec3 hand = Aim.hand(p);
            p.serverLevel().sendParticles(ParticleTypes.ASH, hand.x, hand.y, hand.z, 12, 0.15, 0.15, 0.15, 0.02);
            RelicSounds.play(p.level(), hand.x, hand.y, hand.z, SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        return after;
    }

    /** The doll in the caster's hand takes it first: what everyone near sees and hears of the act. */
    private static void doll(ServerPlayer p, HexAct act) {
        Vec3 hand = Aim.hand(p);
        ServerLevel level = p.serverLevel();
        switch (act) {
            case PIN -> {
                level.sendParticles(ParticleTypes.CRIT, hand.x, hand.y, hand.z, 4, 0.05, 0.05, 0.05, 0.1);
                RelicSounds.play(level, hand.x, hand.y, hand.z, SoundEvents.WOOL_HIT, SoundSource.PLAYERS, 0.8f, 1.6f);
            }
            case BURN -> {
                level.sendParticles(ParticleTypes.SMALL_FLAME, hand.x, hand.y, hand.z, 6, 0.08, 0.08, 0.08, 0.01);
                RelicSounds.play(level, hand.x, hand.y, hand.z, SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            case SOAK -> {
                level.sendParticles(ParticleTypes.SPLASH, hand.x, hand.y, hand.z, 10, 0.1, 0.1, 0.1, 0.1);
                RelicSounds.play(level, hand.x, hand.y, hand.z, SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.5f, 1.4f);
            }
            case BIND -> {
                level.sendParticles(ParticleTypes.ENCHANTED_HIT, hand.x, hand.y, hand.z, 5, 0.08, 0.08, 0.08, 0.02);
                RelicSounds.play(level, hand.x, hand.y, hand.z, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8f, 0.6f);
            }
            case CURSE -> {
                level.sendParticles(ParticleTypes.WITCH, hand.x, hand.y, hand.z, 8, 0.1, 0.1, 0.1, 0.02);
                RelicSounds.play(level, hand.x, hand.y, hand.z, SoundEvents.WITCH_AMBIENT, SoundSource.PLAYERS, 0.5f, 0.7f);
            }
        }
    }

    /** What an act does to one creature at link {@code link}. */
    static void befall(CastContext ctx, LivingEntity target, HexAct act, double link, String curse) {
        ServerLevel level = ctx.level();
        Vec3 c = target.getBoundingBox().getCenter();
        float w = target.getBbWidth();
        boolean boss = EffectPrimitives.boss(target);
        double hit = ctx.profile().damage();
        switch (act) {
            case PIN -> {
                AfflictionService.damage(ctx, target, hit * act.share(link), "piercing");
                if (!boss) effect(target, MobEffects.MOVEMENT_SLOWDOWN, act.ticks(link), 1, ctx.caster());
                Visuals.tinted(level, HEX_RGB, PowerCue.CRIT, c, c, w, 0);
                level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 10, w * 0.3, 0.3, w * 0.3, 0.2);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.9f, 0.7f);
            }
            case BURN -> {
                target.setSecondsOnFire(Math.max(1, act.ticks(link) / 20));
                AfflictionService.damage(ctx, target, hit * act.share(link), "scalding");
                level.sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 16, w * 0.35, 0.4, w * 0.35, 0.03);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7f, 1.1f);
            }
            case SOAK -> {
                target.clearFire();
                double share = act.share(link) * (target.isSensitiveToWater() ? 3 : 1);
                AfflictionService.damage(ctx, target, hit * share, "cold");
                effect(target, MobEffects.MOVEMENT_SLOWDOWN, act.ticks(link), 0, ctx.caster());
                effect(target, MobEffects.WEAKNESS, act.ticks(link), 0, ctx.caster());
                level.sendParticles(ParticleTypes.SPLASH, c.x, c.y + target.getBbHeight() * 0.4, c.z, 24, w * 0.4, 0.3, w * 0.4, 0.2);
                level.sendParticles(ParticleTypes.FALLING_WATER, c.x, c.y + target.getBbHeight() * 0.5, c.z, 16, w * 0.4, 0.2, w * 0.4, 0);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            case BIND -> {
                if (!boss) effect(target, ModEffects.ROOTED.get(), act.ticks(link), 0, ctx.caster());
                Visuals.tinted(level, HEX_RGB, PowerCue.SEAL, target.position(), target.position(), w, 0);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8f, 0.8f);
            }
            case CURSE -> {
                int ticks = act.ticks(link);
                switch (HexCurse.byId(curse)) {
                    case FRAILTY -> effect(target, ModEffects.VULNERABLE.get(), ticks, 0, ctx.caster());
                    case WASTING -> {
                        effect(target, MobEffects.WITHER, ticks, 0, ctx.caster());
                        WASTING.merge(target.getUUID(), level.getGameTime() + ticks, Math::max);
                    }
                    case DREAD -> {
                        effect(target, MobEffects.WEAKNESS, ticks, 1, ctx.caster());
                        effect(target, MobEffects.MOVEMENT_SLOWDOWN, ticks, 0, ctx.caster());
                        if (!boss) effect(target, ModEffects.FEARED.get(), 60, 0, ctx.caster());
                    }
                }
                Visuals.tinted(level, HEX_RGB, PowerCue.GRAVE_MARK, c, c, w, 0);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.WITCH_CELEBRATE, SoundSource.PLAYERS, 0.5f, 0.6f);
            }
        }
    }

    /** A harmful effect, short on players as the mod's control effects are. */
    private static void effect(LivingEntity target, MobEffect effect, int ticks, int amp, LivingEntity source) {
        if (!target.isAlive()) return;
        if (target instanceof Player) ticks = Math.min(ticks, effect == ModEffects.ROOTED.get() ? 50 : effect == ModEffects.FEARED.get() ? 40 : 200);
        target.addEffect(new MobEffectInstance(effect, ticks, amp, false, true), source);
    }

    static boolean foe(ServerPlayer p, LivingEntity e) {
        return harmable(p, e);
    }

    // --- Mythic: a place ---------------------------------------------------------------------------------------

    /** An effigy of the ground the player stands on, readied. */
    static Hex shapePlace(ServerPlayer p, RelicGenome genome, Hex h, HexSpec spec) {
        if (!spec.mythic()) return h;
        long now = p.level().getGameTime();
        Effigy place = Effigy.place(p.level().dimension().location().toString(), p.blockPosition().getX(), p.blockPosition().getY(),
                p.blockPosition().getZ(), spec.placeRadius(), now);
        Vec3 c = p.position();
        Visuals.tinted(p.serverLevel(), HEX_RGB, PowerCue.SIGIL_GROW, c, c, spec.placeRadius(), 0);
        RelicSounds.play(p.level(), c.x, c.y, c.z, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
        RelicSounds.play(p.level(), c.x, c.y, c.z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 0.8f, 0.8f);
        Juice.banner(p, Component.translatable("message.relicforge.rite.hexcraft.place_made"), null, HEX_RGB, "banner");
        return h.withPlace(place, spec);
    }

    /** A lock made into an effigy on the panel: a soft stitch. */
    private static void made(ServerPlayer p, @Nullable Effigy e) {
        if (e == null) return;
        Vec3 hand = Aim.hand(p);
        RelicSounds.play(p.level(), hand.x, hand.y, hand.z, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    // --- the wasting curse -------------------------------------------------------------------------------------

    /** Nothing heals a wasted creature. */
    @SubscribeEvent
    public static void heal(LivingHealEvent event) {
        if (WASTING.isEmpty()) return;
        LivingEntity e = event.getEntity();
        Long until = WASTING.get(e.getUUID());
        if (until == null) return;
        if (e.level().getGameTime() >= until) {
            WASTING.remove(e.getUUID());
            return;
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WASTING.isEmpty()) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getTickCount() % 100 != 0) return;
        long now = server.overworld().getGameTime();
        WASTING.values().removeIf(until -> until <= now);
    }

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        WASTING.clear();
    }
}
