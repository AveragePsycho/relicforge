package com.jams.relicforge.seal;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.SealsRite;
import com.jams.relicforge.core.seal.SealCase;
import com.jams.relicforge.core.seal.SealPanel;
import com.jams.relicforge.core.seal.SealSpec;
import com.jams.relicforge.core.seal.Sealed;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seals in play (cornerstone idea 26, core.rite.SealsRite). The case is on the relic's stack (core.seal.SealCase); a
 * talisman taken out is a {@link SealTalismanItem} carrying the same {@link Sealed}. Sealing saves what it takes the way
 * the world saves it (an entity's data, a block's state), takes it out of the world, and letting it out puts it back:
 * a shot flies on from your hand where you look (yours now), a creature steps out where you look as it went in, a block
 * or a pool of lava lands where you point, a bolt falls there. A boss's sealed power softens its blows while it's
 * held and strikes whatever you aim it at when it's let out.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SealService {
    private SealService() {}

    /** The stack tag holding the case. */
    public static final String TAG = "RelicSeals";
    /** On a boss: the game time its power was last sealed (one seal a boss each SealSpec.BOSS_REST_SECONDS). */
    static final String BOSS_SEALED = "RelicBossSealed";

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            if (stack.isEmpty()) return Targeting.Hit.none();
            SealSpec spec = SealSpec.of(rite);
            SealCase c = sealCase(stack);
            if (SealsRite.RELEASE.equals(action)) {
                Sealed s = c.chosen();
                if (s != null && release(p, s)) setCase(p, stack, c.remove(c.selected()));
                return Targeting.Hit.none();
            }
            Target t = aim(p, spec);
            if (t == null) return Targeting.Hit.none();
            Sealed s = take(p, ctx, spec, t);
            if (s != null) setCase(p, stack, c.add(s, spec.slots()));
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            SealSpec spec = SealSpec.of(rite);
            SealCase c = sealCase(stack);
            if (SealsRite.RELEASE.equals(action)) return c.chosen() == null ? Component.translatable("message.relicforge.seals.empty") : null;
            if (c.held().size() >= spec.slots()) return Component.translatable("message.relicforge.seals.full");
            Target t = aim(player, spec);
            if (t == null) return Component.translatable("message.relicforge.seals.nothing");
            return why(player, genome, spec, t);
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return SealsRite.actions(sealCase(ThrallService.relicStack(player, genome.seed())).chosen() != null);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return SealPanel.page(SealSpec.of(rite), sealCase(stack), carried(player));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            SealCase c = sealCase(stack);
            String w = action.widget();
            if (w.startsWith(SealPanel.PICK)) {
                Integer i = number(w.substring(SealPanel.PICK.length()));
                if (i != null) setCase(player, stack, c.select(i));
            } else if (w.startsWith(SealPanel.TAKE)) {
                Integer i = number(w.substring(SealPanel.TAKE.length()));
                if (i == null || i < 0 || i >= c.held().size()) return;
                ItemStack item = SealTalismanItem.of(c.held().get(i));
                setCase(player, stack, c.remove(i));
                if (!player.getInventory().add(item)) player.drop(item, false);
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.3f);
            } else if (w.equals(SealPanel.PUT)) {
                SealSpec spec = SealSpec.of(rite);
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    ItemStack it = player.getInventory().getItem(i);
                    Sealed s = SealTalismanItem.sealed(it);
                    if (s == null) continue;
                    SealCase next = c.add(s, spec.slots());
                    if (next == null) return;
                    it.shrink(1);
                    setCase(player, stack, next);
                    RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.8f, 1.2f);
                    return;
                }
            }
        }
    };

    // --- the case on the stack -----------------------------------------------------------------------

    public static SealCase sealCase(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? SealCase.EMPTY : SealCase.fromJson(tag.getString(TAG));
    }

    static void setCase(Player p, ItemStack stack, @Nullable SealCase c) {
        if (c == null || stack.isEmpty() || c.equals(sealCase(stack))) return;
        stack.getOrCreateTag().putString(TAG, c.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    static int carried(Player p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (SealTalismanItem.sealed(p.getInventory().getItem(i)) != null) n++;
        return n;
    }

    @Nullable
    private static Integer number(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // --- aiming ---------------------------------------------------------------------------------------

    /** What a seal would take: one of a shot, a fallen bolt, a boss, a creature, a fluid source or a block. */
    record Target(String kind, @Nullable Entity entity, @Nullable BlockPos pos, @Nullable Vec3 at) {}

    /** What the bearer aims at, most fleeting first: a shot coming, a bolt just fallen, a creature, then a fluid or a block. */
    @Nullable
    static Target aim(ServerPlayer p, SealSpec spec) {
        Projectile shot = shotAimed(p);
        if (shot != null) return new Target(shot instanceof com.jams.relicforge.entity.RelicProjectile ? Sealed.CAST : Sealed.PROJECTILE, shot, null, null);
        if (spec.casts()) {
            Vec3 bolt = recentBolt(p);
            if (bolt != null) return new Target(Sealed.LIGHTNING, null, BlockPos.containing(bolt), bolt);
        }
        LivingEntity e = creatureAimed(p);
        if (e != null) return new Target(EffectPrimitives.boss(e) ? Sealed.BOSS : Sealed.CREATURE, e, null, null);
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(SealSpec.REACH));
        BlockHitResult fluid = p.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
        if (fluid.getType() == HitResult.Type.BLOCK) {
            BlockPos at = fluid.getBlockPos();
            FluidState fs = p.level().getFluidState(at);
            if (fs.isSource() && p.level().getBlockState(at).getBlock() instanceof LiquidBlock) return new Target(Sealed.FLUID, null, at, null);
            BlockState s = p.level().getBlockState(at);
            if (!s.isAir()) return new Target(Sealed.BLOCK, null, at, null);
        }
        return null;
    }

    /** Why the seal can't take {@code t}, or null if it can. */
    @Nullable
    static Component why(ServerPlayer p, RelicGenome genome, SealSpec spec, Target t) {
        if (!spec.opens(t.kind())) return Component.translatable("message.relicforge.seals.beyond");
        switch (t.kind()) {
            case Sealed.CREATURE -> {
                LivingEntity e = (LivingEntity) t.entity();
                if (e instanceof Player || !sealable(p, e)) return Component.translatable("message.relicforge.seals.unsealable");
                if (!spec.holds(Sealed.weightOf(Sealed.CREATURE, e.getMaxHealth()))) return Component.translatable("message.relicforge.seals.too_heavy");
                if (!spec.subdued(e.getHealth(), marked(p, e))) return Component.translatable("message.relicforge.seals.too_strong");
                if (!marked(p, e) && e.distanceTo(p) > SealSpec.REACH + e.getBbWidth()) return Component.translatable("message.relicforge.seals.nothing");
            }
            case Sealed.BOSS -> {
                long last = t.entity().getPersistentData().getLong(BOSS_SEALED);
                if (last > 0 && p.level().getGameTime() - last < SealSpec.BOSS_REST_SECONDS * 20L) return Component.translatable("message.relicforge.seals.boss_spent");
            }
            case Sealed.BLOCK -> {
                BlockState s = p.level().getBlockState(t.pos());
                if (p.level().getBlockEntity(t.pos()) != null || s.getDestroySpeed(p.level(), t.pos()) < 0 || s.is(UNSEALABLE)
                        || !Casters.mayEdit(CastContext.of(p, genome, 1.0), t.pos(), Blocks.AIR.defaultBlockState()))
                    return Component.translatable("message.relicforge.seals.unsealable");
            }
            case Sealed.FLUID -> {
                if (!p.level().mayInteract(p, t.pos())) return Component.translatable("message.relicforge.seals.unsealable");
            }
            default -> {}
        }
        return null;
    }

    /** Blocks no seal lifts into a talisman (audit P2): data tag {@code relicforge:unsealable}. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> UNSEALABLE =
            net.minecraft.tags.BlockTags.create(new net.minecraft.resources.ResourceLocation("relicforge", "unsealable"));

    /** A creature a seal may take: no player, no boss, nothing someone else keeps (a pet, a thrall, a summons). */
    static boolean sealable(ServerPlayer p, LivingEntity e) {
        if (e instanceof Player || EffectPrimitives.boss(e) || !e.isAlive()) return false;
        if (e instanceof net.minecraft.world.entity.npc.AbstractVillager || e.hasCustomName()) return false; // someone's village, someone's named friend
        if (e instanceof TamableAnimal pet && pet.isTame() && !pet.isOwnedBy(p)) return false;
        // A village's golem, or one another player built (audit P2): only golems you stood up yourself.
        if ((e instanceof net.minecraft.world.entity.animal.IronGolem || e instanceof net.minecraft.world.entity.animal.SnowGolem)
                && !p.getUUID().equals(com.jams.relicforge.warband.WarbandService.builder((net.minecraft.world.entity.Mob) e))) return false;
        return !com.jams.relicforge.effect.ItemWorks.bound(e);
    }

    @Nullable
    private static Projectile shotAimed(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Projectile best = null;
        double bestCos = Math.cos(Math.toRadians(25));
        for (Projectile e : p.level().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(SealSpec.REACH),
                e -> e.isAlive() && e.getDeltaMovement().lengthSqr() > 0.0025)) {
            Vec3 to = e.position().subtract(eye);
            double d = to.length();
            if (d > SealSpec.REACH || d < 1e-3) continue;
            double cos = to.dot(look) / d;
            if (cos > bestCos) {
                bestCos = cos;
                best = e;
            }
        }
        return best;
    }

    @Nullable
    private static LivingEntity creatureAimed(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(SealSpec.MARK_REACH));
        BlockHitResult wall = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getLocation();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity raw : p.level().getEntities(p, new AABB(eye, stop).inflate(1), e -> e instanceof LivingEntity || e.isPickable())) {
            LivingEntity e = Targeting.living(raw);
            if (e == null || e == p || !e.isAlive() || e.isSpectator()) continue;
            var hit = raw.getBoundingBox().inflate(0.3).clip(eye, stop);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceTo(eye);
            if (d > SealSpec.REACH && !marked(p, e)) continue;
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    // --- sealing ----------------------------------------------------------------------------------------

    /** Takes {@code t} into a talisman: what was sealed, or null if it couldn't be. */
    @Nullable
    static Sealed take(ServerPlayer p, CastContext ctx, SealSpec spec, Target t) {
        if (why(p, ctx.genome(), spec, t) != null) return null;
        ServerLevel level = p.serverLevel();
        RelicGenome g = ctx.genome();
        Sealed out;
        Vec3 from;
        switch (t.kind()) {
            case Sealed.PROJECTILE, Sealed.CAST -> {
                Entity e = t.entity();
                CompoundTag nbt = new CompoundTag();
                if (!e.saveAsPassenger(nbt)) return null;
                nbt.remove("UUID");
                nbt.putDouble("RelicSealSpeed", e.getDeltaMovement().length());
                from = e.position();
                out = new Sealed(t.kind(), EntityType.getKey(e.getType()).toString(), Txt.of(e.getType().getDescriptionId()),
                        Sealed.weightOf(t.kind(), 0), nbt.toString(), 0, g.seed(), g.rarity().ordinal(), g.elements());
                e.discard();
            }
            case Sealed.LIGHTNING -> {
                from = t.at();
                out = new Sealed(Sealed.LIGHTNING, "minecraft:lightning_bolt", Txt.of("entity.minecraft.lightning_bolt"), Sealed.weightOf(Sealed.LIGHTNING, 0),
                        "", 0, g.seed(), g.rarity().ordinal(), g.elements());
                forgetBolt(level, t.at());
            }
            case Sealed.CREATURE -> {
                LivingEntity e = (LivingEntity) t.entity();
                e.ejectPassengers();
                e.stopRiding();
                CompoundTag nbt = new CompoundTag();
                if (!e.saveAsPassenger(nbt)) return null;
                nbt.remove("UUID");
                from = e.position().add(0, e.getBbHeight() * 0.5, 0);
                Map<String, Object> name = e.hasCustomName() ? Txt.lit(e.getName().getString()) : Txt.of(e.getType().getDescriptionId());
                out = new Sealed(Sealed.CREATURE, EntityType.getKey(e.getType()).toString(), name, Sealed.weightOf(Sealed.CREATURE, e.getMaxHealth()),
                        nbt.toString(), 0, g.seed(), g.rarity().ordinal(), g.elements());
                Visuals.send(level, VfxPacket.Kind.DISSOLVE, g, e.position(), Vec3.ZERO, e.getBbWidth(), e.getBbHeight());
                e.discard();
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/seals");
            }
            case Sealed.BOSS -> {
                LivingEntity e = (LivingEntity) t.entity();
                var atk = e.getAttribute(Attributes.ATTACK_DAMAGE);
                double power = Math.max(SealSpec.BOSS_POWER_MIN, Math.min(SealSpec.BOSS_POWER_MAX, (atk == null ? 8 : atk.getValue()) * SealSpec.BOSS_POWER_TIMES));
                e.getPersistentData().putLong(BOSS_SEALED, level.getGameTime());
                WEAKENED.put(e.getUUID(), level.getGameTime() + SealSpec.BOSS_SECONDS * 20L);
                from = e.position().add(0, e.getBbHeight() * 0.6, 0);
                Map<String, Object> name = e.hasCustomName() ? Txt.lit(e.getName().getString()) : Txt.of(e.getType().getDescriptionId());
                out = new Sealed(Sealed.BOSS, EntityType.getKey(e.getType()).toString(), name, Sealed.weightOf(Sealed.BOSS, 0), "", power,
                        g.seed(), g.rarity().ordinal(), g.elements());
                Visuals.send(level, VfxPacket.Kind.SHATTER, g, from, Vec3.ZERO, e.getBbWidth(), 1);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/seals_mythic");
            }
            case Sealed.FLUID -> {
                FluidState fs = level.getFluidState(t.pos());
                String id = BuiltInRegistries.FLUID.getKey(fs.getType()).toString();
                from = Vec3.atCenterOf(t.pos());
                out = new Sealed(Sealed.FLUID, id, Txt.of(fs.createLegacyBlock().getBlock().getDescriptionId()), Sealed.weightOf(Sealed.FLUID, 0), "", 0,
                        g.seed(), g.rarity().ordinal(), g.elements());
                level.setBlock(t.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            default -> {
                BlockState s = level.getBlockState(t.pos());
                from = Vec3.atCenterOf(t.pos());
                out = new Sealed(Sealed.BLOCK, NbtUtils.writeBlockState(s).toString(), Txt.of(s.getBlock().getDescriptionId()), Sealed.weightOf(Sealed.BLOCK, 0),
                        "", 0, g.seed(), g.rarity().ordinal(), g.elements());
                Visuals.crumble(level, t.pos(), s);
                level.setBlock(t.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        flutter(level, from, p.position().add(0, 1.2, 0));
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 1f, 0.7f);
        RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.9f, 1.5f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        if (!t.kind().equals(Sealed.CREATURE)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/seals");
        return out;
    }

    /** A paper talisman flutters from where something was sealed into the bearer's hand. */
    static void flutter(ServerLevel level, Vec3 from, Vec3 to) {
        var prop = Props.item(level, from, new ItemStack(ModItems.SEAL_TALISMAN.get()), 0.5f, new Quaternionf(), true);
        if (prop == null) return;
        for (int i = 1; i <= 4; i++) {
            final Vec3 at = from.lerp(to, i / 4.0);
            final float spin = i * 1.2f;
            RelicScheduler.later(i * 2, () -> {
                Props.move(prop, at);
                Props.turn(prop, new Quaternionf().rotateY(spin), 0.5f, 2);
            });
        }
        RelicScheduler.later(10, () -> Props.remove(prop));
    }

    // --- letting out ------------------------------------------------------------------------------------------

    /** Lets {@code s} out where {@code p} looks, as it went in. Whether it came out (else it stays sealed). */
    public static boolean release(ServerPlayer p, Sealed s) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(24)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 point = hit.getLocation();
        BlockPos place = hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos().relative(hit.getDirection()) : BlockPos.containing(point);
        boolean out = switch (s.kind()) {
            case Sealed.PROJECTILE, Sealed.CAST -> shoot(p, level, s, eye.add(look.scale(1.2)), look);
            case Sealed.CREATURE -> creature(p, level, s, standing(level, place));
            case Sealed.LIGHTNING -> {
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
                if (bolt == null) yield false;
                bolt.moveTo(Vec3.atBottomCenterOf(place));
                bolt.setCause(p);
                yield level.addFreshEntity(bolt);
            }
            case Sealed.BOSS -> bossPower(p, level, s, eye, look);
            case Sealed.FLUID -> {
                ResourceLocation id = ResourceLocation.tryParse(s.what());
                var fluid = id == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.get(id);
                BlockState wet = fluid.defaultFluidState().createLegacyBlock();
                if (fluid == Fluids.EMPTY || !level.getBlockState(place).canBeReplaced() || !Casters.mayEdit(level, p, place, wet)) yield false;
                yield level.setBlock(place, wet, Block.UPDATE_ALL);
            }
            default -> {
                BlockState state;
                try {
                    state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), TagParser.parseTag(s.what()));
                } catch (Exception e) {
                    yield false;
                }
                if (!level.getBlockState(place).canBeReplaced() || !Casters.mayEdit(level, p, place, state)
                        || !level.getEntitiesOfClass(LivingEntity.class, new AABB(place)).isEmpty()) yield false;
                yield level.setBlock(place, state, Block.UPDATE_ALL);
            }
        };
        if (!out) {
            Juice.refused(p, Component.translatable("message.relicforge.seals.no_room").withStyle(ChatFormatting.GRAY));
            return false;
        }
        Visuals.send(level, VfxPacket.Kind.BURST, s.look(), s.rarity(), SealsRite.DELIVERY, s.elements(), eye.add(look.scale(1.2)), look, 0.6f, 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.2f, 0.6f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.5f, 1.6f);
        return true;
    }

    private static boolean shoot(ServerPlayer p, ServerLevel level, Sealed s, Vec3 from, Vec3 look) {
        CompoundTag nbt;
        try {
            nbt = TagParser.parseTag(s.nbt());
        } catch (Exception e) {
            return false;
        }
        double speed = Math.max(0.8, nbt.getDouble("RelicSealSpeed"));
        nbt.remove("RelicSealSpeed");
        Entity e = EntityType.loadEntityRecursive(nbt, level, en -> {
            en.moveTo(from.x, from.y, from.z, p.getYRot(), p.getXRot());
            return en;
        });
        if (!(e instanceof Projectile shot)) return false;
        shot.setOwner(p);
        shot.setDeltaMovement(look.scale(speed));
        if (shot instanceof AbstractHurtingProjectile fire) {
            fire.xPower = look.x * 0.1;
            fire.yPower = look.y * 0.1;
            fire.zPower = look.z * 0.1;
        }
        return level.addFreshEntity(shot);
    }

    private static boolean creature(ServerPlayer p, ServerLevel level, Sealed s, Vec3 at) {
        CompoundTag nbt;
        try {
            nbt = TagParser.parseTag(s.nbt());
        } catch (Exception e) {
            return false;
        }
        Entity e = EntityType.loadEntityRecursive(nbt, level, en -> {
            en.moveTo(at.x, at.y, at.z, p.getYRot() + 180, 0);
            return en;
        });
        if (e == null) return false;
        if (!level.noCollision(e, e.getBoundingBox())) return false;
        if (!level.addFreshEntity(e)) return false;
        Visuals.send(level, VfxPacket.Kind.SUMMON, s.look(), s.rarity(), SealsRite.DELIVERY, s.elements(), at, Vec3.ZERO, e.getBbWidth(), 1);
        return true;
    }

    /** Where a creature can stand at {@code place}: on the ground below it if it's open air. */
    private static Vec3 standing(ServerLevel level, BlockPos place) {
        BlockPos at = place;
        for (int i = 0; i < 6 && level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty(); i++) at = at.below();
        return Vec3.atBottomCenterOf(at);
    }

    private static boolean bossPower(ServerPlayer p, ServerLevel level, Sealed s, Vec3 eye, Vec3 look) {
        Vec3 end = eye.add(look.scale(32));
        BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getLocation();
        LivingEntity hit = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, stop).inflate(1.5), e -> e != p && e.isAlive() && !Allies.of(p, e))) {
            var at = e.getBoundingBox().inflate(0.5).clip(eye, stop);
            if (at.isPresent() && at.get().distanceToSqr(eye) < best) {
                best = at.get().distanceToSqr(eye);
                hit = e;
            }
        }
        Vec3 to = hit == null ? stop : hit.position().add(0, hit.getBbHeight() * 0.5, 0);
        Visuals.send(level, VfxPacket.Kind.STORM_STRIKE, s.look(), s.rarity(), SealsRite.DELIVERY, s.elements(), eye.add(look), to, 0, 1);
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, s.look(), s.rarity(), SealsRite.DELIVERY, s.elements(), to, Vec3.ZERO, 2.5f, 1);
        RelicSounds.play(level, to.x, to.y, to.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1f, 0.7f);
        if (hit != null && (!(hit instanceof Player) || Allies.pvp(p, hit))) hit.hurt(level.damageSources().indirectMagic(p, p), (float) s.power());
        return true;
    }

    // --- bolts that just fell --------------------------------------------------------------------------------

    private record Bolt(ResourceKey<Level> dim, Vec3 at, long when) {}

    private static final List<Bolt> BOLTS = new ArrayList<>();

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LightningBolt bolt)) return;
        BOLTS.add(new Bolt(event.getLevel().dimension(), bolt.position(), event.getLevel().getGameTime()));
        if (BOLTS.size() > 64) BOLTS.remove(0);
    }

    @Nullable
    private static Vec3 recentBolt(ServerPlayer p) {
        long now = p.level().getGameTime();
        for (int i = BOLTS.size() - 1; i >= 0; i--) {
            Bolt b = BOLTS.get(i);
            if (b.dim() == p.level().dimension() && now - b.when() <= SealSpec.LIGHTNING_TICKS && b.at().distanceTo(p.position()) <= SealSpec.LIGHTNING_REACH)
                return b.at();
        }
        return null;
    }

    private static void forgetBolt(ServerLevel level, Vec3 at) {
        BOLTS.removeIf(b -> b.dim() == level.dimension() && b.at().distanceToSqr(at) < 1e-4);
    }

    // --- a boss's sealed power -----------------------------------------------------------------------------------

    private static final Map<UUID, Long> WEAKENED = new ConcurrentHashMap<>();

    /** A boss whose power is sealed hits softer for a while. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (WEAKENED.isEmpty() || !(event.getSource().getEntity() instanceof LivingEntity by)) return;
        Long until = WEAKENED.get(by.getUUID());
        if (until == null) return;
        if (until < by.level().getGameTime()) {
            WEAKENED.remove(by.getUUID());
            return;
        }
        event.setAmount((float) (event.getAmount() * (1 - SealSpec.BOSS_WEAKEN)));
    }

    // --- the seal mark and laid talismans -------------------------------------------------------------------------

    /** Owner to marked creatures and the game time each mark fades. */
    private static final Map<UUID, Map<UUID, Long>> MARKS = new ConcurrentHashMap<>();

    /** The seal_mark payload: {@code target} is marked for {@code by}'s seals for {@code ticks}. */
    public static void mark(LivingEntity target, LivingEntity by, int ticks) {
        if (!(by instanceof ServerPlayer p) || target == by || target instanceof Player) return;
        MARKS.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>()).put(target.getUUID(), p.level().getGameTime() + ticks);
        target.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, false, false), p);
    }

    static boolean marked(ServerPlayer p, LivingEntity e) {
        Map<UUID, Long> mine = MARKS.get(p.getUUID());
        Long until = mine == null ? null : mine.get(e.getUUID());
        return until != null && until > p.level().getGameTime();
    }

    private record Laid(UUID owner, RelicGenome genome, ResourceKey<Level> dim, Vec3 at, long until, double power, Entity prop) {}

    private static final List<Laid> LAID = new ArrayList<>();

    /** The trap_seal motif: a talisman laid on the ground where the caster looks (or at their feet). */
    public static void trap(CastContext ctx, double power) {
        if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return;
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(24)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 at = hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getLocation() : p.position();
        long mine = LAID.stream().filter(l -> l.owner().equals(p.getUUID())).count();
        if (mine >= SealSpec.TRAPS) {
            for (Iterator<Laid> it = LAID.iterator(); it.hasNext(); ) {
                Laid l = it.next();
                if (!l.owner().equals(p.getUUID())) continue;
                Props.remove(l.prop());
                it.remove();
                break;
            }
        }
        var prop = Props.item(level, at.add(0, 0.02, 0), new ItemStack(ModItems.SEAL_TALISMAN.get()), 0.45f,
                new Quaternionf().rotateX((float) (Math.PI / 2)).rotateZ(level.getRandom().nextFloat() * 6.28f), false);
        if (prop == null) return;
        LAID.add(new Laid(p.getUUID(), ctx.genome(), level.dimension(), at, level.getGameTime() + SealSpec.TRAP_SECONDS * 20L, power, prop));
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    private static void tickLaid(MinecraftServer server) {
        for (Iterator<Laid> it = LAID.iterator(); it.hasNext(); ) {
            Laid l = it.next();
            ServerLevel level = server.getLevel(l.dim());
            ServerPlayer owner = server.getPlayerList().getPlayer(l.owner());
            if (level == null || owner == null || level.getGameTime() >= l.until() || l.prop().isRemoved()) {
                Props.remove(l.prop());
                it.remove();
                continue;
            }
            LivingEntity caught = null;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(l.at(), l.at()).inflate(SealSpec.TRAP_REACH, 1.5, SealSpec.TRAP_REACH),
                    e -> e != owner && e.isAlive() && !Allies.of(owner, e) && (e instanceof Enemy || e instanceof Mob m && m.getTarget() != null
                            || e instanceof Player && Allies.pvp(owner, e)))) {
                caught = e;
                break;
            }
            if (caught == null) continue;
            it.remove();
            Props.remove(l.prop());
            spring(owner, l, caught);
        }
    }

    /** A laid talisman springs: it seals what stepped near if a Seals relic the owner wears can take it, else binds and hurts it. */
    private static void spring(ServerPlayer owner, Laid l, LivingEntity caught) {
        ServerLevel level = (ServerLevel) caught.level();
        Visuals.trap(level, l.genome(), l.at(), SealSpec.TRAP_REACH, true);
        for (RelicGenome g : SignatureService.equipped(owner)) {
            if (!g.signature().rite().kind().equals(SealsRite.ID)) continue;
            SealSpec spec = SealSpec.of(g.signature().rite());
            ItemStack stack = ThrallService.relicStack(owner, g.seed());
            SealCase c = sealCase(stack);
            if (stack.isEmpty() || c.held().size() >= spec.slots()) continue;
            Target t = new Target(Sealed.CREATURE, caught, null, null);
            if (!(caught instanceof Player) && why(owner, g, spec, t) == null) {
                Sealed s = take(owner, CastContext.of(owner, g, 1.0), spec, t);
                if (s != null) {
                    setCase(owner, stack, c.add(s, spec.slots()));
                    return;
                }
            }
        }
        CastContext ctx = CastContext.of(owner, l.genome(), 1.0);
        AfflictionService.damage(ctx, caught, ctx.profile().damage() * l.power());
        caught.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.ROOTED.get(), 50, 0), owner);
        RelicSounds.play(level, caught.getX(), caught.getY(), caught.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1f, 0.6f);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 5 != 0) return;
        if (!LAID.isEmpty()) tickLaid(event.getServer());
        if (event.getServer().getTickCount() % 200 == 0) {
            long now = event.getServer().overworld().getGameTime();
            WEAKENED.values().removeIf(t -> t < now);
            for (Map<UUID, Long> m : MARKS.values()) m.values().removeIf(t -> t < now);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MARKS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Laid l : LAID) Props.remove(l.prop());
        LAID.clear();
        BOLTS.clear();
        WEAKENED.clear();
        MARKS.clear();
    }
}
