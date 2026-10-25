package com.jams.relicforge.clay;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.advancement.CodeAdvancements;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.clay.ClayBook;
import com.jams.relicforge.core.clay.ClayDesign;
import com.jams.relicforge.core.clay.ClayPanel;
import com.jams.relicforge.core.clay.ClaySpec;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ClayArtRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.ClayFigure;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rank.Earthworks;
import com.jams.relicforge.rite.Aim;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The Clay Art rite in play (core.rite.ClayArtRite, cornerstone 45). The sculpture book and pouch (core.clay.ClayBook)
 * live on the relic's stack; this service looses figures (entity.ClayFigure) and walks them to their marks, bursts them,
 * digs and kneads clay, and keeps the clay seeds the {@code clay_seed} payload leaves on what it strikes. Blasts never
 * touch their maker or anyone their maker may not hurt; ground they tear out grows back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ClayService {
    private ClayService() {}

    /** On the relic stack: its book as JSON (core.clay.ClayBook). */
    public static final String TAG = "RelicClay";
    public static final int CLAY_RGB = ClayPanel.CLAY_RGB;

    /** Each maker's figures out, oldest first. */
    private static final Map<UUID, List<ClayFigure>> FIGURES = new ConcurrentHashMap<>();
    /** Clay seeds stuck on creatures, waiting to go off. */
    private static final List<Seed> SEEDS = new CopyOnWriteArrayList<>();

    /** A clay seed on {@code target}: its maker's cast, its blast, when it goes off by itself. */
    private record Seed(CastContext ctx, UUID owner, LivingEntity target, double blast, long at) {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (ClayArtRite.DETONATE.equals(action)) return anyOut(player) ? null : Component.translatable("message.relicforge.rite.clay_art.nothing_out");
            ClaySpec spec = ClaySpec.of(rite);
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            ClayBook b = read(stack, spec);
            if (ClayArtRite.DIG.equals(action)) {
                if (b.room(spec) <= 0) return Component.translatable("message.relicforge.rite.clay_art.pouch_full");
                return diggable(CastContext.of(player, genome, 1.0)) != null ? null : Component.translatable("message.relicforge.rite.clay_art.dig_none");
            }
            return releaseRefusal(b, spec, player.level().getGameTime());
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return ClayArtRite.actions(anyOut(player), diggable(CastContext.of(player, genome, 1.0)) != null);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            ClaySpec spec = ClaySpec.of(rite);
            ClayBook b = read(stack, spec);
            return ClayPanel.page(b, spec, player.level().getGameTime(), b.element().isEmpty() ? null : elementName(b.element()));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            ClaySpec spec = ClaySpec.of(rite);
            ClayBook b = read(stack, spec);
            ClayPanel.Result r = ClayPanel.apply(b, spec, action);
            ClayBook after = r.after();
            if (r.change() != null && r.change().what().equals(ClayPanel.KNEAD)) after = knead(player, b, spec);
            else if (r.change() != null && r.change().what().equals(ClayPanel.MIX)) after = mix(player, b);
            else {
                switch (r.touch()) {
                    case PICK -> handSound(player, SoundEvents.MUD_HIT, 0.3f, 1.4f);
                    case DROP -> handSound(player, SoundEvents.MUD_STEP, 0.25f, 1.2f);
                    case MOVE -> handSound(player, SoundEvents.MUD_PLACE, 0.35f, 1.3f);
                    case CRUMBLE -> handSound(player, SoundEvents.MUD_BREAK, 0.45f, 1.1f);
                    case SCORE -> handSound(player, SoundEvents.BRUSH_GENERIC, 0.4f, 1.5f);
                    default -> {}
                }
                if (r.fired()) handSound(player, SoundEvents.FIRECHARGE_USE, 0.5f, 1.4f);
                else if (action.widget().equals(ClayPanel.DAMPEN) && !after.equals(b)) handSound(player, SoundEvents.BUCKET_EMPTY, 0.3f, 1.6f);
                else if (action.widget().equals(ClayPanel.SQUASH) && !after.equals(b)) handSound(player, SoundEvents.SLIME_SQUISH, 0.4f, 0.9f);
            }
            if (!after.equals(b)) write(stack, after);
        }
    };

    private static void handSound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    // --- the relic's state -----------------------------------------------------------------------------------

    public static ClayBook read(ItemStack stack, ClaySpec spec) {
        CompoundTag tag = stack.getTag();
        ClayBook b = tag == null || !tag.contains(TAG) ? ClayBook.EMPTY : ClayBook.fromJson(tag.getString(TAG));
        return b.fitted(spec);
    }

    public static void write(ItemStack stack, ClayBook b) {
        stack.getOrCreateTag().putString(TAG, b.toJson());
    }

    private static Map<String, Object> elementName(String element) {
        return Txt.of("relicforge.element." + element);
    }

    /** Why the readied design can't be loosed now (not sculpted, too little clay, the portrait resting), or null. */
    @Nullable
    static Component releaseRefusal(ClayBook b, ClaySpec spec, long now) {
        ClayDesign d = b.readiedDesign();
        if (d == null || !b.sculpted(d)) return Component.translatable("message.relicforge.rite.clay_art.unsculpted");
        if (b.clay() < spec.cost(d)) return Component.translatable("message.relicforge.rite.clay_art.no_clay", spec.cost(d));
        if (d == ClayDesign.PORTRAIT && !b.portraitReady(spec, now)) return Component.translatable("message.relicforge.rite.clay_art.portrait_rest");
        return null;
    }

    static boolean anyOut(Player p) {
        List<ClayFigure> out = FIGURES.get(p.getUUID());
        if (out != null && !out.isEmpty()) return true;
        for (Seed s : SEEDS) if (s.owner().equals(p.getUUID())) return true;
        return false;
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer player, Rite rite) {
        String action = PressBindings.taken(player, ctx.genome());
        if (ClayArtRite.DETONATE.equals(action)) {
            detonate(player);
            return;
        }
        ClaySpec spec = ClaySpec.of(rite);
        ItemStack stack = ThrallService.relicStack(player, ctx.genome().seed());
        if (stack.isEmpty()) return;
        ClayBook b = read(stack, spec);
        if (ClayArtRite.DIG.equals(action)) {
            ClayBook after = dig(ctx, player, b, spec);
            if (after != b) write(stack, after);
            return;
        }
        long now = ctx.level().getGameTime();
        Component no = releaseRefusal(b, spec, now);
        if (no != null) {
            Juice.refused(player, no.copy().withStyle(ChatFormatting.GRAY));
            return;
        }
        ClayDesign d = b.readiedDesign();
        String element = b.element();
        write(stack, b.spend(d, spec, now));
        SpatialCore.get(player).ifPresent(SpatialCore::markAllDirty);
        release(ctx, player, d, b.quality(d), spec, element);
    }

    /** Looses design {@code d} at what the caster looks at; the oldest figure bursts if too many are out. */
    static void release(CastContext ctx, ServerPlayer p, ClayDesign d, double quality, ClaySpec spec, String element) {
        ServerLevel level = ctx.level();
        List<ClayFigure> out = FIGURES.computeIfAbsent(p.getUUID(), k -> new CopyOnWriteArrayList<>());
        out.removeIf(f -> f.isRemoved() || f.burst);
        while (out.size() >= spec.out()) burst(out.get(0));
        ClayFigure f = ClayContent.FIGURE.get().create(level);
        if (f == null) return;
        int tint = ClayBook.tint(element);
        f.setup(p, ctx.genome(), d, tint);
        f.blast = ctx.profile().damage() * d.share * spec.power() * ClaySpec.qualityMult(quality);
        f.radius = d.radius * (0.9 + 0.2 * quality);
        f.element = element;
        f.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(d.speed);
        LivingEntity aimed = Aim.creature(ctx, ClayArtRite.AIM);
        if (aimed != null && harmable(p, aimed)) f.target = aimed.getUUID();
        f.mark = aimed != null ? aimed.position() : Aim.point(ctx, ClayArtRite.AIM);
        Vec3 from = d == ClayDesign.OWL || d == ClayDesign.PORTRAIT ? p.position() : Aim.hand(p).subtract(0, f.getBbHeight() * 0.5, 0);
        f.moveTo(from.x, from.y, from.z, p.getYRot(), 0);
        f.yBodyRot = f.yHeadRot = p.getYRot();
        if (d.move == ClayDesign.Move.FLY) f.setDeltaMovement(ctx.look().scale(d.speed));
        level.addFreshEntity(f);
        out.add(f);
        if (d == ClayDesign.OWL) {
            p.startRiding(f, true);
            f.ridden = true;
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), from.x, from.y + 0.3, from.z,
                8 * d.size, 0.2 * d.size, 0.2, 0.2 * d.size, 0.05);
        RelicSounds.play(level, from.x, from.y, from.z, d.size >= 3 ? SoundEvents.MUD_BRICKS_PLACE : SoundEvents.MUD_PLACE, SoundSource.PLAYERS,
                0.8f + 0.1f * d.size, 1.3f - 0.15f * d.size);
        if (d == ClayDesign.PORTRAIT) RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 0.6f, 0.5f);
        CodeAdvancements.award(p, "cornerstones/clay_art");
    }

    /** Every figure and seed of {@code p}'s, set off at once (the nearest first, a beat apart). */
    static void detonate(ServerPlayer p) {
        List<ClayFigure> out = FIGURES.get(p.getUUID());
        List<ClayFigure> figures = out == null ? List.of() : new ArrayList<>(out);
        figures.sort((a, b) -> Double.compare(a.distanceToSqr(p), b.distanceToSqr(p)));
        int k = 0;
        for (ClayFigure f : figures) {
            if (f.burst) continue;
            if (f.getControllingPassenger() == p) leap(p);
            f.fuse = 1 + k++;
        }
        for (Seed s : SEEDS) {
            if (!s.owner().equals(p.getUUID())) continue;
            SEEDS.remove(s);
            seedBurst(s);
        }
        Vec3 hand = Aim.hand(p);
        RelicSounds.play(p.level(), hand.x, hand.y, hand.z, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    /** A rider thrown clear of the owl bursting under them: up and away, falling softly. */
    private static void leap(ServerPlayer p) {
        p.stopRiding();
        p.setDeltaMovement(p.getDeltaMovement().add(p.getLookAngle().scale(0.4)).add(0, 0.9, 0));
        p.hurtMarked = true;
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 80, 0, false, false, true));
        p.fallDistance = 0;
    }

    // --- clay in -----------------------------------------------------------------------------------------------

    /** The block a dig would take clay from: clay, mud or terracotta in reach; or null. */
    @Nullable
    static BlockPos diggable(CastContext ctx) {
        BlockHitResult hit = Aim.block(ctx, ClayArtRite.DIG_REACH, false);
        if (hit == null) return null;
        return clayIn(ctx.level().getBlockState(hit.getBlockPos())) > 0 ? hit.getBlockPos() : null;
    }

    /** Clay a block gives dug out: clay most, mud and terracotta some, anything else none. */
    static int clayIn(BlockState s) {
        if (s.is(Blocks.CLAY)) return ClayBook.DUG_CLAY;
        if (s.is(Blocks.MUD) || s.is(Blocks.PACKED_MUD) || s.is(BlockTags.TERRACOTTA)) return ClayBook.DUG_OTHER;
        return 0;
    }

    static ClayBook dig(CastContext ctx, ServerPlayer p, ClayBook b, ClaySpec spec) {
        BlockPos pos = diggable(ctx);
        if (pos == null || b.room(spec) <= 0) {
            Juice.refused(p, Component.translatable(pos == null ? "message.relicforge.rite.clay_art.dig_none"
                    : "message.relicforge.rite.clay_art.pouch_full").withStyle(ChatFormatting.GRAY));
            return b;
        }
        BlockState s = ctx.level().getBlockState(pos);
        if (!Casters.mayEdit(ctx, pos, Blocks.AIR.defaultBlockState())) {
            Juice.refused(p, Component.translatable("message.relicforge.rite.clay_art.dig_none").withStyle(ChatFormatting.GRAY));
            return b;
        }
        int gain = clayIn(s);
        ctx.level().destroyBlock(pos, false, p);
        Vec3 c = Vec3.atCenterOf(pos);
        RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.MUD_BREAK, SoundSource.PLAYERS, 0.8f, 0.9f);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        return b.withClay(gain, spec);
    }

    /** Clay balls, then clay blocks, out of the pack into the pouch. */
    static ClayBook knead(ServerPlayer p, ClayBook b, ClaySpec spec) {
        int room = b.room(spec);
        int got = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && got < room; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.CLAY_BALL)) continue;
            int take = Math.min(s.getCount(), room - got);
            s.shrink(take);
            got += take * ClayBook.BALL;
        }
        for (int i = 0; i < inv.getContainerSize() && room - got >= ClayBook.BLOCK; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.CLAY)) continue;
            int take = Math.min(s.getCount(), (room - got) / ClayBook.BLOCK);
            s.shrink(take);
            got += take * ClayBook.BLOCK;
        }
        if (got == 0) {
            Juice.refused(p, Component.translatable("message.relicforge.rite.clay_art.knead_none").withStyle(ChatFormatting.GRAY));
            return b;
        }
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.MUD_STEP, SoundSource.PLAYERS, 0.9f, 0.8f);
        return b.withClay(got, spec);
    }

    /** The first relic shard in the pack with a known element, ground into the clay: the next figures burst with it. */
    static ClayBook mix(ServerPlayer p, ClayBook b) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!(s.getItem() instanceof RelicShardItem)) continue;
            for (String a : RelicShardItem.affinity(s)) {
                if (!a.startsWith("element:")) continue;
                String e = a.substring("element:".length());
                if (!ElementBook.known(e)) continue;
                s.shrink(1);
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.6f, 1.3f);
                return b.mixedWith(e);
            }
        }
        Juice.refused(p, Component.translatable("message.relicforge.rite.clay_art.mix_none").withStyle(ChatFormatting.GRAY));
        return b;
    }

    // --- figures on their way ----------------------------------------------------------------------------------

    /** A figure's tick, on the server: its fuse, its life, its way to its mark. */
    public static void tick(ClayFigure f) {
        if (f.burst || f.genome == null) {
            if (f.genome == null && f.tickCount > 2) f.discard(); // never set up (a stray copy): nothing to burst with
            return;
        }
        Player owner = f.owner();
        if (owner == null || !owner.isAlive()) {
            crumble(f);
            return;
        }
        if (f.fuse > 0 && --f.fuse == 0) {
            burst(f);
            return;
        }
        if (--f.life <= 0) {
            burst(f);
            return;
        }
        ClayDesign d = f.design();
        ServerLevel level = (ServerLevel) f.level();
        LivingEntity target = target(f);
        if (f.target != null && target == null) f.target = null;
        Vec3 dest = target != null ? target.getBoundingBox().getCenter() : f.mark;
        switch (d.move) {
            case FLY -> {
                if (dest != null) {
                    Vec3 want = dest.subtract(f.getBoundingBox().getCenter()).normalize().scale(d.speed);
                    f.setDeltaMovement(f.getDeltaMovement().lerp(want, 0.25));
                }
                face(f, f.getDeltaMovement());
                if (f.horizontalCollision || f.verticalCollision || arrived(f, target, dest, 1.0)) burst(f);
                else if (f.tickCount % 3 == 0) trail(level, f);
            }
            case CRAWL, SLITHER -> {
                if (dest == null) break;
                if (f.tickCount % 10 == 1 || f.getNavigation().isDone()) f.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.0);
                if (d.move == ClayDesign.Move.SLITHER && f.onGround() && target != null && f.distanceTo(target) < 5 && f.tickCount % 8 == 0) {
                    Vec3 leap = target.position().subtract(f.position()).normalize().scale(0.7).add(0, 0.42, 0);
                    f.setDeltaMovement(leap);
                    RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.SLIME_JUMP_SMALL, SoundSource.PLAYERS, 0.5f, 1.4f);
                }
                if (arrived(f, target, dest, d == ClayDesign.CENTIPEDE ? 1.2 : 0.9)) burst(f);
            }
            case RIDE -> {
                if (f.getControllingPassenger() != null) {
                    f.ridden = true;
                    if (f.horizontalCollision && f.getDeltaMovement().horizontalDistance() > 0.5) burst(f);
                } else if (f.ridden) {
                    // Flown and left: it glides on and bursts where it comes down.
                    Vec3 v = f.getDeltaMovement();
                    f.setDeltaMovement(v.x, Math.max(-0.6, v.y - 0.03), v.z);
                    face(f, v);
                    if (f.onGround() || f.horizontalCollision || f.isInWater()) burst(f);
                } else {
                    f.ridden = true;
                }
                if (f.tickCount % 4 == 0) trail(level, f);
            }
            case WALK -> {
                int swell = f.swell();
                if (swell > 0) {
                    f.getNavigation().stop();
                    f.setSwell(swell + 1);
                    if (swell % 10 == 0) RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 0.9f, 0.4f + swell / 100f);
                    if (swell >= PORTRAIT_SWELL) burst(f);
                    break;
                }
                if (dest != null && f.tickCount % 10 == 1) f.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.0);
                if (f.tickCount >= PORTRAIT_WALK || arrived(f, target, dest, 3.0) || (dest != null && f.getNavigation().isDone() && f.tickCount > 20)) {
                    f.setSwell(1);
                }
            }
        }
    }

    /** Ticks a self-portrait walks before it stops to swell, and ticks it swells. */
    static final int PORTRAIT_WALK = 100, PORTRAIT_SWELL = 60;

    @Nullable
    private static LivingEntity target(ClayFigure f) {
        if (f.target == null) return null;
        Entity e = ((ServerLevel) f.level()).getEntity(f.target);
        return e instanceof LivingEntity le && le.isAlive() ? le : null;
    }

    private static boolean arrived(ClayFigure f, @Nullable LivingEntity target, @Nullable Vec3 dest, double slack) {
        if (target != null) return f.getBoundingBox().inflate(slack).intersects(target.getBoundingBox());
        return dest != null && f.getBoundingBox().getCenter().distanceToSqr(dest) <= (slack + 0.6) * (slack + 0.6);
    }

    private static void face(ClayFigure f, Vec3 v) {
        if (v.horizontalDistanceSqr() < 1e-4) return;
        float yaw = (float) (Math.atan2(-v.x, v.z) * 180 / Math.PI);
        f.setYRot(yaw);
        f.yBodyRot = f.yHeadRot = yaw;
    }

    private static void trail(ServerLevel level, ClayFigure f) {
        Vec3 c = f.getBoundingBox().getCenter();
        level.sendParticles(new DustParticleOptions(rgb(f.tint()), 0.8f), c.x, c.y, c.z, 1, 0.05, 0.05, 0.05, 0);
    }

    /** Struck by anything: it goes off a beat later. */
    public static void struck(ClayFigure f) {
        if (!f.burst && f.fuse == 0) f.fuse = 1;
    }

    /** A figure gone from the world without bursting. */
    public static void forget(ClayFigure f) {
        f.ownerId().ifPresent(id -> {
            List<ClayFigure> out = FIGURES.get(id);
            if (out != null) {
                out.remove(f);
                if (out.isEmpty()) FIGURES.remove(id, out);
            }
        });
    }

    /** Its maker gone: it slumps into a heap of clay, harmless. */
    static void crumble(ClayFigure f) {
        f.burst = true;
        if (f.level() instanceof ServerLevel level) {
            Vec3 c = f.getBoundingBox().getCenter();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), c.x, c.y, c.z, 10, 0.2, 0.2, 0.2, 0.05);
        }
        f.ejectPassengers();
        f.discard();
    }

    // --- bursting ------------------------------------------------------------------------------------------------

    /** The figure goes off where it is: a centipede segment by segment, the rest at once. */
    public static void burst(ClayFigure f) {
        if (f.burst) return;
        f.burst = true;
        Player owner = f.owner();
        if (!(owner instanceof ServerPlayer p) || !(f.level() instanceof ServerLevel level)) {
            crumble(f);
            return;
        }
        ClayDesign d = f.design();
        CastContext ctx = CastContext.of(p, f.genome, 1.0);
        Vec3 c = f.getBoundingBox().getCenter();
        double blast = f.blast * f.chained, radius = f.radius * Math.sqrt(f.chained);
        Entity rider = f.getControllingPassenger();
        if (rider instanceof ServerPlayer sp) leap(sp);
        f.ejectPassengers();
        f.discard();
        if (d == ClayDesign.CENTIPEDE) {
            Vec3 back = Vec3.directionFromRotation(0, f.getYRot()).scale(-1.1);
            for (int i = 0; i < 4; i++) {
                Vec3 at = c.add(back.scale(i));
                RelicScheduler.later(i * 4, () -> blast(ctx, p, level, at, radius * 0.8, blast * 0.45, f.element, d, f.genome));
            }
        } else {
            blast(ctx, p, level, c, radius, blast, f.element, d, f.genome);
        }
        if (d == ClayDesign.PORTRAIT) com.jams.relicforge.juice.Juice.mythic(p, "clay_art", 0xD08A5A);
    }

    /**
     * One blast at {@code c}: every foe of the maker's within {@code radius} hurt (less at the edge) and thrown, the
     * element's rider on top; big blasts tear the ground out (where the maker may build) and it grows back.
     */
    static void blast(CastContext ctx, ServerPlayer p, ServerLevel level, Vec3 c, double radius, double damage, String element, ClayDesign d,
                      RelicGenome genome) {
        String type = element.isEmpty() ? "kinetic" : ElementBook.damageType(element);
        String base = element.isEmpty() ? "" : ElementBook.base(element);
        double throwBy = (d == ClayDesign.SNAKE ? 0.9 : 0.45) * (0.6 + 0.2 * d.size);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius),
                x -> x.isAlive() && harmable(p, x) && x.getBoundingBox().getCenter().distanceTo(c) <= radius + x.getBbWidth() * 0.5)) {
            double dist = e.getBoundingBox().getCenter().distanceTo(c);
            double fall = 1 - 0.5 * Math.min(1, dist / Math.max(0.1, radius));
            AfflictionService.damage(ctx, e, damage * fall, type);
            if (!EffectPrimitives.boss(e)) {
                Vec3 push = e.position().subtract(c).normalize().scale(throwBy * fall).add(0, 0.25 * fall + 0.1, 0);
                e.push(push.x, push.y, push.z);
                e.hurtMarked = true;
            }
            rider(e, base, p);
        }
        // Seeds and other figures of the maker's nearby go off with it, a link bigger each, under chain blast.
        if (genome.activeMotifs().contains(ClayArtRite.CHAIN_BLAST)) chain(p, c, radius * ClayArtRite.CHAIN_REACH);
        if (d.size >= 2) crater(ctx, c, d);
        int rgb = element.isEmpty() ? CLAY_RGB : ElementBook.color(element);
        level.sendParticles(d.size >= 3 ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, c.x, c.y, c.z, d.size >= 3 ? 1 : 2,
                radius * 0.25, radius * 0.15, radius * 0.25, 0);
        level.sendParticles(new DustParticleOptions(rgb(rgb), 1.4f), c.x, c.y, c.z, (int) (10 * radius), radius * 0.4, radius * 0.3, radius * 0.4, 0.02);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), c.x, c.y, c.z, (int) (6 * radius),
                radius * 0.3, radius * 0.2, radius * 0.3, 0.15);
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, genome, c, c, (float) radius, 1);
        RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, (float) Math.min(4, 0.6 + 0.4 * d.size),
                (float) (1.5 - 0.2 * d.size));
    }

    /** What the mixed element adds to a blast. */
    private static void rider(LivingEntity e, String base, ServerPlayer p) {
        switch (base) {
            case "fire" -> e.setSecondsOnFire(4);
            case "ice" -> e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), p);
            case "corrosive" -> e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0), p);
            case "necrotic" -> e.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0), p);
            case "psychic" -> e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0), p);
            case "water" -> e.clearFire();
            default -> {}
        }
    }

    /** The maker's other figures and seeds within {@code reach} of {@code c}, set off a beat later and a link bigger. */
    private static void chain(ServerPlayer p, Vec3 c, double reach) {
        List<ClayFigure> out = FIGURES.get(p.getUUID());
        if (out != null) for (ClayFigure f : List.copyOf(out)) {
            if (f.burst || f.fuse > 0 || f.getBoundingBox().getCenter().distanceTo(c) > reach) continue;
            f.chained *= ClayArtRite.CHAIN_GROWTH;
            f.fuse = 4;
        }
        for (Seed s : SEEDS) {
            if (!s.owner().equals(p.getUUID()) || s.target().position().distanceTo(c) > reach) continue;
            SEEDS.remove(s);
            RelicScheduler.later(4, () -> seedBurst(new Seed(s.ctx(), s.owner(), s.target(), s.blast() * ClayArtRite.CHAIN_GROWTH, s.at())));
        }
    }

    /** A bowl of ground torn out under a big blast, growing back after. */
    private static void crater(CastContext ctx, Vec3 c, ClayDesign d) {
        double r = d == ClayDesign.PORTRAIT ? 4.5 : d.size >= 3 ? 2.5 : 1.5;
        BlockPos at = BlockPos.containing(c);
        List<BlockPos> cells = new ArrayList<>();
        int n = (int) Math.ceil(r);
        for (int dx = -n; dx <= n; dx++) for (int dy = -n; dy <= 0; dy++) for (int dz = -n; dz <= n; dz++) {
            if (dx * dx + dy * dy * 2.5 + dz * dz <= r * r) cells.add(at.offset(dx, dy, dz));
        }
        List<Earthworks.Taken> taken = Earthworks.take(ctx, cells);
        if (!Earthworks.keeps(ctx)) Earthworks.regrow(ctx, taken, 160);
    }

    /** Who a blast of {@code p}'s may touch: a player only where PvP allows, anything else that isn't theirs; never a figure. */
    static boolean harmable(ServerPlayer p, LivingEntity e) {
        if (e == p || e.isSpectator() || e instanceof ArmorStand || e instanceof ClayFigure) return false;
        return e instanceof Player ? Allies.pvp(p, e) : !Allies.of(p, e);
    }

    // --- clay seeds ------------------------------------------------------------------------------------------------

    /** The clay_seed payload: a lump of clay on {@code target} that goes off in {@code ticks} (or when its maker says). */
    public static void seed(CastContext ctx, LivingEntity target, int ticks, double share) {
        if (!(ctx.caster() instanceof ServerPlayer p) || !harmable(p, target)) return;
        for (Seed s : SEEDS) if (s.target() == target && s.owner().equals(p.getUUID())) return; // one lump each
        SEEDS.add(new Seed(ctx, p.getUUID(), target, ctx.profile().damage() * share, ctx.level().getGameTime() + Math.max(10, ticks)));
        Vec3 c = target.getBoundingBox().getCenter();
        ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), c.x, c.y, c.z, 6, 0.2, 0.2, 0.2, 0.05);
        RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.MUD_PLACE, SoundSource.PLAYERS, 0.6f, 1.5f);
    }

    private static void seedBurst(Seed s) {
        if (!(s.ctx().caster() instanceof ServerPlayer p) || p.isRemoved() || !s.target().isAlive()) return;
        if (s.target().level() != p.level()) return;
        Vec3 c = s.target().getBoundingBox().getCenter();
        blast(s.ctx(), p, p.serverLevel(), c, ClayArtRite.SEED_RADIUS, s.blast(), "", ClayDesign.SPARROW, s.ctx().genome());
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SEEDS.isEmpty()) return;
        for (Seed s : SEEDS) {
            if (!s.target().isAlive() || s.ctx().caster().isRemoved()) {
                SEEDS.remove(s);
                continue;
            }
            long now = s.target().level().getGameTime();
            if (now >= s.at()) {
                SEEDS.remove(s);
                seedBurst(s);
            } else if (now % 10 == 0 && s.target().level() instanceof ServerLevel level) {
                Vec3 c = s.target().getBoundingBox().getCenter();
                level.sendParticles(new DustParticleOptions(rgb(CLAY_RGB), 1f), c.x, c.y, c.z, 2, s.target().getBbWidth() * 0.3, 0.2,
                        s.target().getBbWidth() * 0.3, 0);
            }
        }
    }

    // --- cleanup -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        dropAll(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        dropAll(event.getEntity().getUUID());
    }

    private static void dropAll(UUID owner) {
        List<ClayFigure> out = FIGURES.remove(owner);
        if (out != null) for (ClayFigure f : List.copyOf(out)) crumble(f);
        SEEDS.removeIf(s -> s.owner().equals(owner));
    }

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        FIGURES.clear();
        SEEDS.clear();
    }

    // --- colour --------------------------------------------------------------------------------------------------

    private static Vector3f rgb(int c) {
        return new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f);
    }
}
