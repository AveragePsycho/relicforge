package com.jams.relicforge.sonance;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.SonanceRite;
import com.jams.relicforge.core.sonance.Notes;
import com.jams.relicforge.core.sonance.Tuning;
import com.jams.relicforge.core.sonance.TuningLibrary;
import com.jams.relicforge.core.sonance.TuningPanel;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.Illusions;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.panel.Panels;
import com.jams.relicforge.panel.RelicPanels;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Sonance in play (the sound cornerstone, core.rite.SonanceRite). The tuning library lives on the relic stack
 * ({@link #TAG}, core.sonance.TuningLibrary); its panel page is core.sonance.TuningPanel.
 *
 * <ul>
 *   <li>Ping (cast): a sonar wave rolls out; every creature in reach and every block the library knows shows through
 *       walls; whatever you look at is heard once.</li>
 *   <li>Strike (sneak-cast, or cast when nothing else wants it): the chord sounds. Creatures of a struck kind are hurt
 *       as sonic damage and stunned; blocks of a struck kind shatter (within the rite's hardness, never
 *       a block entity, never where the world or a claim refuses). A strike that finds its kind builds resonance.</li>
 *   <li>The world's note (Mythic, sneak-cast at full resonance): a quake that hurts and throws every foe around and
 *       shatters every kind the library knows.</li>
 *   <li>Ring (a hit rite on any other relic): the struck creature's kin nearby are hurt and stunned.</li>
 * </ul>
 * Every creature its bearer hurts, by any means, is heard ({@link #onHurt}); the {@code echo} motif rings strikes and rings again a
 * second later at half strength.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SonanceService {
    private SonanceService() {}

    /** On the relic stack: the tuning library as JSON. */
    public static final String TAG = "RelicTunings";
    /** How far a ping listens to what you look at. */
    static final double LISTEN_RANGE = 24;
    /** A creature kind is heard at most once this often per relic (a flurry is one hearing). */
    static final int LISTEN_GAP_TICKS = 10;
    static final int ECHO_DELAY = 20;
    static final int WORLD_BLOCKS = 64;
    static final double WORLD_STUN = 3;

    /** player + relic + kind -> game time it was last heard. */
    private static final Map<String, Long> HEARD = new ConcurrentHashMap<>();
    /** Sonar waves rolling out, and echoes waiting to ring. */
    private static final List<Wave> WAVES = new CopyOnWriteArrayList<>();
    private static final List<Echo> ECHOES = new CopyOnWriteArrayList<>();

    private record Wave(ServerLevel level, Vec3 center, double radius, int ticks, int color, boolean notes, long start) {}

    private record Echo(CastContext ctx, Rite rite, List<Tuning> chord, Vec3 center, double power, long at, @Nullable LivingEntity source) {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            TuningLibrary lib = library(stack).within(rite.integer("chord", 1));
            if (SonanceRite.WORLD.equals(action) && rite.integer("world", 0) > 0 && lib.resonant()) return worldNote(ctx, p, rite, stack, lib);
            if (SonanceRite.STRIKE.equals(action) && !lib.chord().isEmpty()) return strike(ctx, p, rite, stack, lib);
            ping(ctx, p, rite, stack, lib);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            TuningLibrary lib = library(ThrallService.relicStack(player, genome.seed()));
            return SonanceRite.actions(!lib.chord().isEmpty(), rite.integer("world", 0) > 0 && lib.resonant());
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (trigger.equals(Rite.HIT)) ring(ctx, rite, subject, 1.0);
        }

        /** Known kinds ring twice as often: the roll here is doubled, and {@link #ring} lets unknown kinds through half the time. */
        @Override
        public double hitChance(Rite rite, LivingEntity target) {
            return Math.min(1, 2 * rite.num("chance", Rite.DEFAULT_HIT_CHANCE));
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return TuningPanel.page(library(stack), rite, view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            TuningLibrary lib = library(stack);
            TuningLibrary next = TuningPanel.apply(lib, rite, action, view);
            if (!next.equals(lib)) {
                setLibrary(stack, next);
                if (!next.chord().equals(lib.chord())) chordSound(player.serverLevel(), player.position(), next.chordTunings(), 0.7f);
            }
        }
    };

    // --- the library on the stack ----------------------------------------------------------------------

    public static TuningLibrary library(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? TuningLibrary.EMPTY : TuningLibrary.fromJson(tag.getString(TAG));
    }

    public static void setLibrary(ItemStack stack, TuningLibrary lib) {
        if (stack.isEmpty()) return;
        if (lib.isEmpty() && lib.resonance() == 0) stack.removeTagKey(TAG);
        else stack.getOrCreateTag().putString(TAG, lib.toJson());
    }

    private static void saved(ServerPlayer p, long seed, ItemStack stack, TuningLibrary lib) {
        setLibrary(stack, lib);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        Panels.refresh(p.server, RelicPanels.PREFIX + seed);
    }

    // --- hearing -----------------------------------------------------------------------------------------

    /**
     * A player hurt a creature, by any means (a sword, an arrow, a power): every Sonance relic they have equipped hears
     * it, once per {@link #LISTEN_GAP_TICKS} for each kind.
     */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || target instanceof Player || target == p || !target.isAlive()) return;
        for (RelicGenome g : com.jams.relicforge.effect.SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (rite.kind().equals(SonanceRite.ID)) listen(p, g, rite, target);
        }
    }

    /** {@code p}'s relic {@code genome} hears {@code target}. */
    public static void listen(ServerPlayer p, RelicGenome genome, Rite rite, LivingEntity target) {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
        if (key == null) return;
        String gate = p.getUUID() + "|" + genome.seed() + "|" + key;
        long now = p.level().getGameTime();
        Long last = HEARD.get(gate);
        if (last != null && now - last < LISTEN_GAP_TICKS && now >= last) return;
        HEARD.put(gate, now);
        hear(p, genome, rite, Tuning.CREATURE, key.toString(), target.getType().getDescriptionId(), target.getBoundingBox().getCenter());
    }

    private static void hear(ServerPlayer p, RelicGenome genome, Rite rite, String kind, String id, String name, Vec3 at) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        TuningLibrary lib = library(stack);
        TuningLibrary.Result r = lib.hear(kind, id, name, rite.integer("need", SonanceRite.NEED), rite.integer("library", 6));
        if (!r.library().equals(lib)) saved(p, genome.seed(), stack, r.library());
        ServerLevel level = p.serverLevel();
        float pitch = Notes.pitch(r.tuning().note());
        switch (r.heard()) {
            case LEARNED -> {
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/sonance");
                p.displayClientMessage(Component.translatable("message.relicforge.sonance.learned", Component.translatable(name),
                        Notes.name(r.tuning().note())).withStyle(ChatFormatting.GOLD), true);
                note(level, at, SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2f, pitch);
                note(level, p.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, pitch);
                level.sendParticles(ParticleTypes.NOTE, at.x, at.y + 0.6, at.z, 0, r.tuning().note() / 24.0, 0, 0, 1);
            }
            case HEARING -> {
                p.displayClientMessage(Component.translatable("message.relicforge.sonance.hearing", Component.translatable(name),
                        r.tuning().heard(), rite.integer("need", SonanceRite.NEED)).withStyle(ChatFormatting.GRAY), true);
                note(level, at, SoundEvents.NOTE_BLOCK_BIT.value(), 0.5f, pitch);
            }
            case FULL -> p.displayClientMessage(Component.translatable("message.relicforge.sonance.full", Component.translatable(name))
                    .withStyle(ChatFormatting.GRAY), true);
            default -> {
            }
        }
    }

    // --- ping ----------------------------------------------------------------------------------------------

    static void ping(CastContext ctx, ServerPlayer p, Rite rite, ItemStack stack, TuningLibrary lib) {
        ServerLevel level = ctx.level();
        int radius = rite.integer("ping_radius", 16);
        int seconds = rite.integer("ping_seconds", 6);
        Illusions.reveal(ctx, EffectSpec.of("reveal", "what", "creatures", "radius", radius, "seconds", seconds, "target", "self"), seconds * 20);
        List<String> blocks = new ArrayList<>();
        for (Tuning t : lib.learned()) if (t.block()) blocks.add(t.id());
        if (!blocks.isEmpty()) {
            Illusions.reveal(ctx, EffectSpec.of("reveal", "what", "blocks", "radius", Math.min(radius, 16), "seconds", seconds, "target", "self",
                    "blocks", blocks), seconds * 20);
        }
        int color = color(ctx);
        WAVES.add(new Wave(level, p.position().add(0, 1.0, 0), radius, 14, color, false, level.getGameTime()));
        note(level, p.position(), SoundEvents.BELL_RESONATE, 0.5f, 1.6f);
        note(level, p.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 0.6f);

        // Listen to whatever is looked at.
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(LISTEN_RANGE));
        BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
        EntityHitResult seen = ProjectileUtil.getEntityHitResult(level, p, eye, stop, new AABB(eye, stop).inflate(1),
                e -> e instanceof LivingEntity l && l.isAlive() && !(e instanceof Player) && !e.isSpectator(), (float) eye.distanceToSqr(stop));
        if (seen != null && seen.getEntity() instanceof LivingEntity target) {
            ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
            if (key != null) hear(p, ctx.genome(), rite, Tuning.CREATURE, key.toString(), target.getType().getDescriptionId(), target.getBoundingBox().getCenter());
        } else if (wall.getType() == HitResult.Type.BLOCK) {
            BlockState state = level.getBlockState(wall.getBlockPos());
            ResourceLocation key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
            if (key != null && !state.isAir()) hear(p, ctx.genome(), rite, Tuning.BLOCK, key.toString(), state.getBlock().getDescriptionId(),
                    Vec3.atCenterOf(wall.getBlockPos()));
        }
    }

    // --- strike ------------------------------------------------------------------------------------------

    static Targeting.Hit strike(CastContext ctx, ServerPlayer p, Rite rite, ItemStack stack, TuningLibrary lib) {
        List<Tuning> chord = lib.chordTunings();
        double power = Notes.chordPower(Notes.notes(chord));
        Vec3 center = p.position();
        List<LivingEntity> struck = sound(ctx, rite, chord, center, power, true);
        if (rite.integer("echo", 0) > 0) ECHOES.add(new Echo(ctx, rite, chord, center, power * 0.5, ctx.level().getGameTime() + ECHO_DELAY, null));
        if (!struck.isEmpty() && rite.integer("world", 0) > 0) {
            TuningLibrary next = lib.resonate(SonanceRite.RESONANCE_PER_STRIKE);
            if (next.resonant() && !lib.resonant()) {
                p.displayClientMessage(Component.translatable("message.relicforge.sonance.world_ready").withStyle(ChatFormatting.LIGHT_PURPLE), true);
                note(ctx.level(), center, SoundEvents.BELL_BLOCK, 1.0f, 0.5f);
            }
            saved(p, ctx.genome().seed(), stack, library(stack).withResonance(next.resonance()));
        }
        return struck.isEmpty() ? Targeting.Hit.none() : new Targeting.Hit(struck, center, 1.0, true);
    }

    /**
     * The chord sounding at {@code center}: struck kinds of creature hurt and stunned, struck kinds of block shattered
     * ({@code blocks}: an echo leaves blocks be). Returns the creatures it found.
     */
    static List<LivingEntity> sound(CastContext ctx, Rite rite, List<Tuning> chord, Vec3 center, double power, boolean blocks) {
        ServerLevel level = ctx.level();
        double radius = rite.num("radius", 6);
        List<LivingEntity> struck = new ArrayList<>();
        java.util.Set<String> kinds = new java.util.HashSet<>();
        for (Tuning t : chord) if (!t.block()) kinds.add(t.id());
        if (!kinds.isEmpty()) {
            double r2 = radius * radius;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                    e -> e.isAlive() && e.getBoundingBox().getCenter().distanceToSqr(center) <= r2 && foe(ctx.caster(), e))) {
                ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
                if (key == null || !kinds.contains(key.toString())) continue;
                AfflictionService.damage(ctx, e, ctx.profile().damage() * rite.num("share", 0.6) * power, "sonic");
                EffectPrimitives.apply(ctx, EffectSpec.of("stun", "seconds", rite.num("stun", 1.5) * Math.min(1, power)), e, e.position());
                level.sendParticles(ParticleTypes.SONIC_BOOM, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 1, 0, 0, 0, 0);
                struck.add(e);
            }
        }
        if (blocks) shatter(ctx, chord, center, radius, rite.integer("blocks", 12), rite.num("hardness", 3));
        // Each note of the chord, and the wave.
        chordSound(level, center, chord, (float) Math.min(1.5, 0.8 + 0.3 * power));
        note(level, center, SoundEvents.WARDEN_SONIC_CHARGE, 0.4f, 1.6f);
        for (Tuning t : chord) {
            level.sendParticles(ParticleTypes.NOTE, center.x, center.y + 2.2, center.z, 0, t.note() / 24.0, 0, 0, 1);
        }
        WAVES.add(new Wave(level, center.add(0, 0.8, 0), radius, 8, color(ctx), true, level.getGameTime()));
        Visuals.send(level, VfxPacket.Kind.RING, ctx.genome(), center, center, (float) radius, -1);
        return struck;
    }

    /** Shatters up to {@code cap} blocks of the struck kinds within {@code radius}, nearest first. */
    static int shatter(CastContext ctx, List<Tuning> tunings, Vec3 center, double radius, int cap, double hardness) {
        java.util.Set<net.minecraft.world.level.block.Block> kinds = new java.util.HashSet<>();
        for (Tuning t : tunings) {
            if (!t.block()) continue;
            ResourceLocation id = ResourceLocation.tryParse(t.id());
            var b = id == null ? null : ForgeRegistries.BLOCKS.getValue(id);
            if (b != null && b != Blocks.AIR) kinds.add(b);
        }
        if (kinds.isEmpty() || cap <= 0 || !Casters.mayAlterTerrain(ctx)) return 0;
        ServerLevel level = ctx.level();
        BlockPos c = BlockPos.containing(center);
        int r = (int) Math.ceil(radius);
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (pos.distToCenterSqr(center) > radius * radius) continue;
            BlockState s = level.getBlockState(pos);
            if (!kinds.contains(s.getBlock()) || s.hasBlockEntity()) continue;
            float h = s.getDestroySpeed(level, pos);
            if (h < 0 || h > hardness) continue;
            found.add(pos.immutable());
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(center)));
        int broken = 0;
        for (BlockPos pos : found) {
            if (broken >= cap) break;
            if (!Casters.mayEdit(ctx, pos, null)) continue;
            if (level.destroyBlock(pos, true, ctx.caster())) broken++;
        }
        return broken;
    }

    // --- the world's note --------------------------------------------------------------------------------

    static Targeting.Hit worldNote(CastContext ctx, ServerPlayer p, Rite rite, ItemStack stack, TuningLibrary lib) {
        ServerLevel level = ctx.level();
        Vec3 center = p.position();
        double radius = SonanceRite.QUAKE_RADIUS, r2 = radius * radius;
        List<LivingEntity> hit = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> e.isAlive() && e.position().distanceToSqr(center) <= r2 && foe(p, e))) {
            AfflictionService.damage(ctx, e, ctx.profile().damage() * SonanceRite.QUAKE_SHARE, "sonic");
            EffectPrimitives.apply(ctx, EffectSpec.of("stun", "seconds", WORLD_STUN), e, e.position());
            Vec3 away = e.position().subtract(center).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? Vec3.ZERO : away.normalize().scale(0.5);
            if (!EffectPrimitives.boss(e)) {
                e.setDeltaMovement(e.getDeltaMovement().add(away.x, 0.75, away.z));
                e.hurtMarked = true;
            }
            hit.add(e);
        }
        shatter(ctx, lib.learned(), center, radius, WORLD_BLOCKS, rite.num("hardness", 50));
        saved(p, ctx.genome().seed(), stack, lib.withResonance(0));
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/sonance_mythic");
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, ctx.genome(), center, center, (float) radius, 1);
        WAVES.add(new Wave(level, center.add(0, 0.4, 0), radius, 18, color(ctx), true, level.getGameTime()));
        WAVES.add(new Wave(level, center.add(0, 2.0, 0), radius * 0.7, 12, color(ctx), false, level.getGameTime() + 4));
        note(level, center, SoundEvents.WARDEN_SONIC_BOOM, 2.0f, 0.6f);
        note(level, center, SoundEvents.BELL_BLOCK, 2.0f, 0.5f);
        chordSound(level, center, lib.learned(), 1.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.sonance.world").withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return hit.isEmpty() ? Targeting.Hit.none() : new Targeting.Hit(hit, center, 1.0, true);
    }

    // --- ring (a hit rite on any other relic) ------------------------------------------------------------

    static void ring(CastContext ctx, Rite rite, LivingEntity subject, double power) {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(subject.getType());
        if (key == null || subject instanceof Player) return;
        boolean known = ctx.caster() instanceof ServerPlayer p
                && library(ThrallService.relicStack(p, ctx.genome().seed())).knows(Tuning.CREATURE, key.toString());
        // hitChance doubled the roll; an unknown kind rings only half of those times.
        if (power >= 1 && !known && ctx.level().getRandom().nextBoolean()) return;
        ServerLevel level = ctx.level();
        double radius = rite.num("radius", 6), r2 = radius * radius;
        Vec3 at = subject.getBoundingBox().getCenter();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                e -> e != subject && e.isAlive() && e.getType() == subject.getType() && e.position().distanceToSqr(at) <= r2 && foe(ctx.caster(), e))) {
            AfflictionService.damage(ctx, e, ctx.profile().damage() * rite.num("share", 0.4) * power, "sonic");
            EffectPrimitives.apply(ctx, EffectSpec.of("stun", "seconds", rite.num("stun", 1.0)), e, e.position());
            level.sendParticles(ParticleTypes.SONIC_BOOM, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 1, 0, 0, 0, 0);
        }
        int n = Notes.of(key.toString());
        note(level, at, SoundEvents.NOTE_BLOCK_BELL.value(), (float) (1.2 * power), Notes.pitch(n));
        level.sendParticles(ParticleTypes.NOTE, at.x, at.y + subject.getBbHeight() * 0.6, at.z, 0, n / 24.0, 0, 0, 1);
        WAVES.add(new Wave(level, at, radius, 8, color(ctx), true, level.getGameTime()));
        if (power >= 1 && rite.integer("echo", 0) > 0) {
            ECHOES.add(new Echo(ctx, rite, List.of(), at, 0.5, level.getGameTime() + ECHO_DELAY, subject));
        }
    }

    // --- ticking: waves and echoes -------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!WAVES.isEmpty()) {
            List<Wave> done = new ArrayList<>();
            for (Wave w : WAVES) {
                long age = w.level().getGameTime() - w.start();
                if (age < 0) continue;
                if (age > w.ticks() || w.level().getServer() == null) {
                    done.add(w);
                    continue;
                }
                drawWave(w, (age + 1) / (double) (w.ticks() + 1));
            }
            WAVES.removeAll(done);
        }
        if (!ECHOES.isEmpty()) {
            List<Echo> done = new ArrayList<>();
            for (Echo e : ECHOES) {
                ServerLevel level = e.ctx().level();
                if (level.getGameTime() < e.at()) continue;
                done.add(e);
                if (Casters.gone(e.ctx().caster())) continue;
                if (e.source() != null) {
                    if (e.source().isAlive()) ring(e.ctx(), e.rite(), e.source(), e.power());
                } else {
                    sound(e.ctx(), e.rite(), e.chord(), e.center(), e.power(), false);
                }
            }
            ECHOES.removeAll(done);
        }
        if (HEARD.size() > 4096) HEARD.clear();
    }

    /** Waves and echoes hold their level and caster: none outlive the server (a single-player world closed). */
    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        WAVES.clear();
        ECHOES.clear();
        HEARD.clear();
    }

    /** One step of a wave rolling out: a ring of sculk pops (a ping) or of coloured dust (a strike). */
    private static void drawWave(Wave w, double t) {
        double r = Math.max(0.6, w.radius() * t);
        int points = (int) Math.min(96, Math.max(12, r * 5));
        int c = w.color();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f),
                1.4f);
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points;
            double x = w.center().x + Math.cos(a) * r, z = w.center().z + Math.sin(a) * r;
            if (w.notes()) w.level().sendParticles(dust, x, w.center().y, z, 1, 0, 0.05, 0, 0);
            else w.level().sendParticles(ParticleTypes.SCULK_CHARGE_POP, x, w.center().y, z, 1, 0, 0.02, 0, 0);
        }
    }

    // --- helpers ---------------------------------------------------------------------------------------------

    /** Whether the caster's sound may hurt {@code e}: never themselves, their allies, pets and servants, nor a player PvP spares. */
    static boolean foe(LivingEntity caster, LivingEntity e) {
        if (e == caster || e.isSpectator()) return false;
        if (caster instanceof Player) return Allies.foe(caster, e);
        return !Casters.spares(caster, e);
    }

    private static int color(CastContext ctx) {
        RelicGenome g = ctx.genome();
        return com.jams.relicforge.core.visual.VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
    }

    /** Every note of a chord at once, each on its own instrument so none drowns another. */
    static void chordSound(ServerLevel level, Vec3 at, List<Tuning> chord, float volume) {
        SoundEvent[] voices = {SoundEvents.NOTE_BLOCK_BELL.value(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundEvents.NOTE_BLOCK_PLING.value()};
        for (int i = 0; i < chord.size(); i++) note(level, at, voices[i % voices.length], volume, Notes.pitch(chord.get(i).note()));
    }

    /** A sound straight to the level: notes at different pitches must never be gated as repeats. */
    private static void note(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }
}
