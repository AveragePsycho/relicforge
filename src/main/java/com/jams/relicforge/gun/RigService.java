package com.jams.relicforge.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.Profile;
import com.jams.relicforge.core.assembly.Rigs;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.workshop.Frames;
import com.jams.relicforge.workshop.RigStacks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Assemblies step 6: what a rig does in the hand. A Drive on a forged weapon: the chain grinds while right mouse is held
 * (foes and blocks), the piston charges on right mouse and strikes on release, the flywheel lands every combo's last hit
 * at its blow, the arc coil jumps a hit to a second foe for a charge. A Tool frame's seat lays its enchantment on the
 * piece (RigStacks); here it mines Widen's square, follows a Repeat vein, smelts (Kindle), pulls drops home (Pull),
 * reaches further (Extend), and makes each past-cap block cost a charge, falling back to the cap when dry.
 * The reservoir refills by itself, slowly (a Mana coil faster): never from the player's own pool.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RigService {
    private RigService() {}

    /** Who is holding right mouse with a rigged weapon, and since when. */
    private static final Map<UUID, Long> DOWN = new HashMap<>();
    private static final Map<UUID, BlockPos> GRINDING = new HashMap<>();
    private static final Map<UUID, Float> GRIND_PROGRESS = new HashMap<>();
    private static final Map<UUID, long[]> SPIN = new HashMap<>();
    private static final UUID REACH = UUID.fromString("5e1f7a0c-6a1d-4d1c-9f0e-7a11c0de0006");
    /** Re-entry guard: blocks this service breaks itself, and hits it lands itself. */
    private static boolean busy;

    /** Right mouse down or up with a rigged piece (GunInputPacket.DRIVE). */
    public static void input(ServerPlayer player, boolean down) {
        Profile p = drive(player.getMainHandItem());
        if (p == null) {
            DOWN.remove(player.getUUID());
            return;
        }
        long now = player.serverLevel().getGameTime();
        if (down) {
            DOWN.putIfAbsent(player.getUUID(), now);
            if ("piston".equals(Rigs.drive(p)))
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.5f, 0.7f);
            return;
        }
        Long from = DOWN.remove(player.getUUID());
        stopGrind(player);
        if (from != null && "piston".equals(Rigs.drive(p))) piston(player, p, (int) (now - from));
    }

    public static void forget(UUID id) {
        DOWN.remove(id);
        GRINDING.remove(id);
        GRIND_PROGRESS.remove(id);
        SPIN.remove(id);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    /** A Drive rig on the stack, ready (it has its drive), or null. */
    static Profile drive(ItemStack stack) {
        Profile p = RigStacks.profile(stack);
        return p != null && p.family == Family.DRIVE && p.ready() ? p : null;
    }

    static Profile tool(ItemStack stack) {
        Profile p = RigStacks.profile(stack);
        return p != null && p.family == Family.TOOL ? p : null;
    }

    // --- every tick --------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        ItemStack stack = player.getMainHandItem();
        Profile p = RigStacks.profile(stack);
        long now = player.serverLevel().getGameTime();
        reach(player, p != null && p.family == Family.TOOL ? p.get("reach") : 0);
        if (p == null) {
            if (DOWN.remove(player.getUUID()) != null) stopGrind(player);
            return;
        }
        int cap = Rigs.capacity(p);
        int charge = RigStacks.charge(stack);
        if (cap > 0 && charge < cap && now % Rigs.refillTicks(p) == 0) RigStacks.charge(stack, ++charge);
        if (p.family == Family.TOOL && now % 10 == 0 && Rigs.pastCap(p)) {
            boolean dry = charge <= 0;
            if (dry != RigStacks.dry(stack)) RigStacks.enchant(stack, p, dry);
        }
        if (p.family == Family.DRIVE && p.ready() && DOWN.containsKey(player.getUUID())) {
            String d = Rigs.drive(p);
            if ("chain".equals(d)) grind(player, stack, p, now);
            else if ("piston".equals(d) && (now - DOWN.get(player.getUUID())) % 5 == 0)
                player.serverLevel().sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1, player.getZ(), 1, 0.2, 0.1, 0.2, 0.01);
        }
    }

    /** Extend on a seat: the piece reaches a block further, only while held. */
    private static void reach(ServerPlayer player, double extra) {
        AttributeInstance a = player.getAttribute(ForgeMod.BLOCK_REACH.get());
        if (a == null) return;
        AttributeModifier m = a.getModifier(REACH);
        if (extra <= 0) {
            if (m != null) a.removeModifier(REACH);
            return;
        }
        if (m != null && m.getAmount() == extra) return;
        if (m != null) a.removeModifier(REACH);
        a.addTransientModifier(new AttributeModifier(REACH, "relicforge rig reach", extra, AttributeModifier.Operation.ADDITION));
    }

    // --- drives ------------------------------------------------------------------------------------------

    /** The stand-in relic a rig's own hits go through, so allies, PvP, mounts and pets are spared as relic hits spare them. */
    static CastContext context(ServerPlayer player, Profile p) {
        RelicGenome g = new RelicGenome(Frames.seed(player.getMainHandItem(), player), com.jams.relicforge.core.relic.Rarity.COMMON, 1, 1.0,
                "cleave", "", List.of(), List.of(), List.of(), p.elements, List.of(), List.of(), "", List.of(), "", "", null);
        return CastContext.of(player, g, 1.0);
    }

    private static double attack(ServerPlayer player) {
        return Math.max(1, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
    }

    /** Chain drive: bites what it's held against every few ticks, foes first, else the block in front. */
    private static void grind(ServerPlayer player, ItemStack stack, Profile p, long now) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        double reach = Math.min(4.5, player.getBlockReach());
        CastContext ctx = context(player, p);
        if (now % Rigs.grindEvery(p) == 0) {
            List<LivingEntity> hit = Targeting.alongRay(ctx, eye, eye.add(look.scale(reach)), 0.6);
            boolean any = false;
            for (LivingEntity t : hit) {
                if (t == player || !Targeting.isValidTarget(ctx, t) || !GunService.wanted(p, t)) continue;
                busy = true;
                try {
                    AfflictionService.damage(ctx, t, Rigs.grindDamage(attack(player)));
                } finally {
                    busy = false;
                }
                elements(player, p, t);
                level.sendParticles(ParticleTypes.CRIT, t.getX(), t.getY() + t.getBbHeight() * 0.6, t.getZ(), 4, 0.2, 0.2, 0.2, 0.1);
                any = true;
                break;
            }
            level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), any ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.MINECART_RIDING,
                    SoundSource.PLAYERS, any ? 0.5f : 0.25f, any ? 1.6f : 2.0f);
            if (any) {
                stopGrind(player);
                if (player.getRandom().nextFloat() < 0.3f && !player.getAbilities().instabuild)
                    stack.hurtAndBreak(1, player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
                return;
            }
        }
        // no foe in reach: chew into the block in front
        BlockHitResult b = level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (b.getType() != HitResult.Type.BLOCK) {
            stopGrind(player);
            return;
        }
        BlockPos pos = b.getBlockPos();
        BlockState st = level.getBlockState(pos);
        float hardness = st.getDestroySpeed(level, pos);
        if (hardness < 0) return;
        if (!pos.equals(GRINDING.get(player.getUUID()))) {
            stopGrind(player);
            GRINDING.put(player.getUUID(), pos.immutable());
        }
        // a chain chews like the piece's own edge, a little faster than a swing
        float speed = player.getDestroySpeed(st) * 1.3f;
        float step = hardness == 0 ? 1 : speed / hardness / (player.hasCorrectToolForDrops(st) ? 30 : 100);
        float done = GRIND_PROGRESS.merge(player.getUUID(), step, Float::sum);
        if (now % 4 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), b.getLocation().x, b.getLocation().y,
                b.getLocation().z, 3, 0.05, 0.05, 0.05, 0.15);
        if (done >= 1) {
            stopGrind(player);
            busy = true;
            try {
                player.gameMode.destroyBlock(pos);
            } finally {
                busy = false;
            }
        } else level.destroyBlockProgress(player.getId(), pos, (int) (done * 10) - 1);
    }

    private static void stopGrind(ServerPlayer player) {
        BlockPos was = GRINDING.remove(player.getUUID());
        GRIND_PROGRESS.remove(player.getUUID());
        if (was != null) player.serverLevel().destroyBlockProgress(player.getId(), was, -1);
    }

    /** Piston drive, let go: a heavy blow in front that knocks back and shakes the ground (two charges). */
    private static void piston(ServerPlayer player, Profile p, int held) {
        ItemStack stack = player.getMainHandItem();
        ServerLevel level = player.serverLevel();
        int charge = RigStacks.charge(stack);
        double blow = Rigs.blow(p, attack(player), held);
        if (blow <= 0) return;
        if (charge < 2 && !player.getAbilities().instabuild) {
            level.playSound(null, player.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 0.6f);
            return;
        }
        if (!player.getAbilities().instabuild) RigStacks.charge(stack, charge - 2);
        Vec3 look = player.getLookAngle();
        Vec3 at = player.position().add(look.x * 1.6, 0, look.z * 1.6);
        CastContext ctx = context(player, p);
        for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(2.2, 1.5, 2.2), e -> e != player && e.isAlive())) {
            if (!Targeting.isValidTarget(ctx, t) || !GunService.wanted(p, t)) continue;
            busy = true;
            try {
                AfflictionService.damage(ctx, t, blow);
            } finally {
                busy = false;
            }
            elements(player, p, t);
            Vec3 push = t.position().subtract(player.position()).normalize().scale(1.1);
            t.push(push.x, 0.35, push.z);
            t.hurtMarked = true;
        }
        BlockState under = level.getBlockState(BlockPos.containing(at).below());
        if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), at.x, at.y + 0.1, at.z, 40, 1.2, 0.1, 1.2, 0.2);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1f, 0.5f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 0.6f);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        if (!player.getAbilities().instabuild) stack.hurtAndBreak(2, player, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
    }

    /** What the drive's runes add to its own hits: Kindle burns, Chill slows, Surge jumps (as the arc coil). */
    private static void elements(ServerPlayer player, Profile p, LivingEntity t) {
        if (p.elements.contains("fire")) t.setSecondsOnFire(3);
        if (p.elements.contains("ice")) t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1));
        if (p.get("push") != 0) {
            Vec3 d = t.position().subtract(player.position()).normalize().scale(0.4 * p.get("push"));
            t.push(d.x, 0.1, d.z);
            t.hurtMarked = true;
        }
        if (p.get("mend") > 0) player.heal((float) (0.5 * p.get("mend")));
    }

    /** A melee swing with a rigged weapon: the flywheel's combo and the arc coil's jump. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (busy || !(event.getSource().getEntity() instanceof ServerPlayer player) || event.getSource().getDirectEntity() != player
                || !event.getSource().is(DamageTypes.PLAYER_ATTACK)) return;
        ItemStack stack = player.getMainHandItem();
        Profile p = drive(stack);
        if (p == null) return;
        ServerLevel level = player.serverLevel();
        LivingEntity target = event.getEntity();
        long now = level.getGameTime();
        String d = Rigs.drive(p);
        if ("flywheel".equals(d)) {
            long[] s = SPIN.computeIfAbsent(player.getUUID(), k -> new long[2]);
            s[0] = now - s[1] <= Rigs.COMBO_GAP ? s[0] + 1 : 1;
            s[1] = now;
            double m = Rigs.spin(p, (int) s[0]);
            if (m > 1) {
                event.setAmount((float) (event.getAmount() * m));
                level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.5f, 1.6f);
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 1, 0, 0, 0, 0);
            } else level.playSound(null, player.blockPosition(), SoundEvents.MINECART_RIDING, SoundSource.PLAYERS, 0.2f, 1.2f + 0.2f * (float) s[0]);
        }
        elements(player, p, target);
        if ("arc_coil".equals(d) || p.elements.contains("lightning")) arc(player, stack, p, target, event.getAmount());
    }

    /** Arc coil: a charge jumps half the hit to the nearest other foe. */
    private static void arc(ServerPlayer player, ItemStack stack, Profile p, LivingEntity from, double dealt) {
        int charge = RigStacks.charge(stack);
        if (charge <= 0 && !player.getAbilities().instabuild) return;
        ServerLevel level = player.serverLevel();
        CastContext ctx = context(player, p);
        LivingEntity next = null;
        double best = Rigs.ARC_RANGE * Rigs.ARC_RANGE;
        for (LivingEntity t : level.getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(Rigs.ARC_RANGE),
                e -> e != player && e != from && e.isAlive())) {
            double d2 = t.distanceToSqr(from);
            if (d2 < best && Targeting.isValidTarget(ctx, t) && GunService.wanted(p, t)) {
                best = d2;
                next = t;
            }
        }
        if (next == null) return;
        if (!player.getAbilities().instabuild) RigStacks.charge(stack, charge - 1);
        busy = true;
        try {
            AfflictionService.damage(ctx, next, Rigs.arc(dealt), "lightning");
        } finally {
            busy = false;
        }
        Vec3 a = from.getBoundingBox().getCenter(), b = next.getBoundingBox().getCenter(), step = b.subtract(a);
        for (int i = 0; i <= 10; i++) {
            Vec3 q = a.add(step.scale(i / 10.0));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0.05, 0.05, 0.05, 0);
        }
        level.playSound(null, next.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.25f, 1.8f);
    }

    // --- tool seats --------------------------------------------------------------------------------------

    /** Where a rigged tool just broke a block: its drops are smelted or pulled home as they land. */
    private record Broke(ServerLevel level, BlockPos pos, UUID player, boolean smelt, boolean magnet, long at) {}

    private static final List<Broke> BROKE = new ArrayList<>();

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) return;
        ItemStack stack = player.getMainHandItem();
        Profile p = tool(stack);
        if (p == null) return;
        long now = level.getGameTime();
        BROKE.removeIf(b -> b.at < now - 1);
        if (p.is("autosmelt") || p.is("magnet"))
            BROKE.add(new Broke(level, event.getPos().immutable(), player.getUUID(), p.is("autosmelt"), p.is("magnet"), now));
        if (busy) return; // a block this service broke: no square or vein of its own
        if (Rigs.pastCap(p) && !player.getAbilities().instabuild) {
            int c = RigStacks.charge(stack);
            if (c > 0) RigStacks.charge(stack, c - 1);
        }
        BlockState st = event.getState();
        if (Rigs.mines(p)) square(player, level, event.getPos(), st, Rigs.area(p));
        if (p.is("vein") && (st.is(Tags.Blocks.ORES) || st.is(BlockTags.LOGS))) vein(player, level, event.getPos(), st);
    }

    /** Widen on Efficiency: the square round the struck block, across the face it was struck on. */
    private static void square(ServerPlayer player, ServerLevel level, BlockPos centre, BlockState st, int r) {
        BlockHitResult hit = level.clip(new ClipContext(player.getEyePosition(), player.getEyePosition().add(player.getLookAngle().scale(6)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        Direction face = hit.getType() == HitResult.Type.BLOCK ? hit.getDirection() : Direction.UP;
        float hard = st.getDestroySpeed(level, centre);
        busy = true;
        try {
            for (int a = -r; a <= r; a++) {
                for (int b = -r; b <= r; b++) {
                    if (a == 0 && b == 0) continue;
                    BlockPos q = switch (face.getAxis()) {
                        case X -> centre.offset(0, a, b);
                        case Y -> centre.offset(a, 0, b);
                        case Z -> centre.offset(a, b, 0);
                    };
                    BlockState s = level.getBlockState(q);
                    float h = s.getDestroySpeed(level, q);
                    if (s.isAir() || h < 0 || h > hard * 1.5f + 0.5f || !player.hasCorrectToolForDrops(s)) continue;
                    if (player.getMainHandItem().isEmpty()) return;
                    player.gameMode.destroyBlock(q);
                }
            }
        } finally {
            busy = false;
        }
    }

    /** Repeat on a seat: the rest of an ore vein or a trunk, up to a cap. */
    private static void vein(ServerPlayer player, ServerLevel level, BlockPos start, BlockState st) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(start);
        seen.add(start);
        int broke = 0;
        busy = true;
        try {
            while (!open.isEmpty() && broke < Rigs.VEIN_MAX) {
                BlockPos at = open.poll();
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            BlockPos q = at.offset(dx, dy, dz);
                            if (!seen.add(q) || !level.getBlockState(q).is(st.getBlock())) continue;
                            open.add(q);
                        }
                if (at.equals(start)) continue;
                if (player.getMainHandItem().isEmpty()) return;
                if (player.gameMode.destroyBlock(at)) broke++;
            }
        } finally {
            busy = false;
        }
    }

    /** Kindle on a seat smelts what drops; Pull brings it to the pack. */
    @SubscribeEvent
    public static void onDrop(EntityJoinLevelEvent event) {
        if (BROKE.isEmpty() || !(event.getEntity() instanceof ItemEntity item) || !(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        for (Broke b : BROKE) {
            if (b.level != level || b.at < now - 1 || item.position().distanceToSqr(Vec3.atCenterOf(b.pos)) > 2.25) continue;
            ItemStack s = item.getItem();
            if (b.smelt) {
                var c = new net.minecraft.world.SimpleContainer(s);
                var r = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, c, level);
                if (r.isPresent()) {
                    ItemStack out = r.get().getResultItem(level.registryAccess()).copy();
                    if (!out.isEmpty()) {
                        out.setCount(out.getCount() * s.getCount());
                        item.setItem(out);
                        level.sendParticles(ParticleTypes.FLAME, item.getX(), item.getY() + 0.2, item.getZ(), 3, 0.1, 0.1, 0.1, 0.01);
                    }
                }
            }
            if (b.magnet && level.getPlayerByUUID(b.player) instanceof ServerPlayer player) {
                ItemStack left = item.getItem().copy();
                player.getInventory().add(left);
                if (left.isEmpty()) event.setCanceled(true);
                else item.setItem(left);
            }
            return;
        }
    }
}
