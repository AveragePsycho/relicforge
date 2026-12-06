package com.jams.relicforge.strange;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.backrooms.HouseRule;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.OffPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strange side SB9, the Tenant: half the Redacted floors ({@link HouseRule#tenant}) have one keeping their House Rule.
 * It lives in one piece of the floor among its five pieces of furniture, roams, and comes for whoever breaks the rule
 * (in place of what a broken rule would bring). It can't be killed: blows only stagger it. Pick up a piece of its
 * furniture (use or hit it) and you carry it overhead, slowly; take it out of its piece and the piece is gone for good.
 * It hunts whoever carries; caught, the piece goes back. Carry all five out and it leaves the floor (the count is kept
 * with the floor's slot, {@code OffPlan.evict}). Its body and furniture are put up again from that count after a
 * restart.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Tenants {
    private Tenants() {}

    /** On the Tenant's body; on each piece's hitbox, with the floor's slot. */
    public static final String TAG = "relicforge_tenant", PIECE = "relicforge_tenant_piece", SLOT = "relicforge_tenant_slot:";

    private static final BlockState[] FURNITURE = {
            Blocks.BARREL.defaultBlockState(), Blocks.LECTERN.defaultBlockState(), Blocks.LOOM.defaultBlockState(),
            Blocks.COMPOSTER.defaultBlockState(), Blocks.BOOKSHELF.defaultBlockState()};

    private static final class Piece {
        final int index;
        final Vec3 home;
        @Nullable Display look;
        @Nullable Interaction box;
        @Nullable ServerPlayer carrier;

        Piece(int index, Vec3 home) {
            this.index = index;
            this.home = home;
        }
    }

    private static final class Home {
        final int slot;
        final int[] window;   // world x0, z0, x1, z1 (exclusive)
        @Nullable UUID body;
        final List<Piece> pieces = new ArrayList<>();
        @Nullable UUID hunting;
        int huntFor;

        Home(int slot, int[] window) {
            this.slot = slot;
            this.window = window;
        }

        boolean inside(Entity e) {
            return e.getX() >= window[0] && e.getX() < window[2] && e.getZ() >= window[1] && e.getZ() < window[3];
        }
    }

    private static final Map<Integer, Home> HOMES = new HashMap<>();
    private static final List<ServerPlayer> DRAW_LATER = new ArrayList<>();

    /**
     * A rule broken by {@code p}: if their floor has a Tenant, it comes for them (out of sight behind them) and nothing
     * else is brought; whether it did.
     */
    public static boolean draw(ServerLevel level, ServerPlayer p) {
        Home h = home(level, p.getX(), p.getZ());
        LivingEntity t = h == null ? null : body(level, h);
        if (t == null) return false;
        Vec3 back = p.getLookAngle().multiply(-1, 0, -1).normalize().scale(9);
        BlockPos at = FloorRules.stand(level, p.getX() + back.x, p.getY(), p.getZ() + back.z);
        if (at != null && t.distanceTo(p) > 12) {
            SceneFx.play(level, SceneVerb.SEEP, SceneLook.HOUSE_INK, new Vec3(t.getX(), t.getY() + 1, t.getZ()), 0.45f, 7); // was SQUID_INK
            t.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }
        hunt(h, t, p, 600);
        level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.HOSTILE, 1.2f, 0.4f);
        return true;
    }

    /** As {@link #draw}, a moment later (after a door has taken them somewhere else). */
    static void drawLater(ServerPlayer p) {
        DRAW_LATER.add(p);
    }

    private static void hunt(Home h, LivingEntity t, ServerPlayer p, int ticks) {
        h.hunting = p.getUUID();
        h.huntFor = ticks;
        if (t instanceof Facsimile f) f.setTarget(p);
    }

    // --- its home ----------------------------------------------------------------------------------

    /** The Tenant's home on the floor under (x, z), made the first time it's asked for; null if the floor has none or it left. */
    @Nullable
    private static Home home(ServerLevel level, double x, double z) {
        OffPlanLevel.Floor f = OffPlan.floorAt(level, x, z);
        if (HouseRule.of(f) == null || !HouseRule.tenant(f.seed)) return null;
        int slot = OffPlanLevel.slotOf((int) Math.floor(x), (int) Math.floor(z));
        if (OffPlan.evicted(level.getServer(), slot) >= HouseRule.FURNITURE) return null;
        Home h = HOMES.get(slot);
        if (h != null) return h;
        OffPlanLevel.Patch p = f.patches.get(HouseRule.tenantPiece(f.seed, f.patches.size()));
        int[] o = OffPlanLevel.origin(slot);
        int x0 = o[0] + f.base + p.wx(), z0 = o[1] + f.base + p.wz();
        h = new Home(slot, new int[] {x0, z0, x0 + p.size(), z0 + p.size()});
        HOMES.put(slot, h);
        return h;
    }

    @Nullable
    private static LivingEntity body(ServerLevel level, Home h) {
        Entity e = h.body == null ? null : level.getEntity(h.body);
        if (e instanceof LivingEntity l && l.isAlive()) return l;
        return null;
    }

    /** Its body and the furniture it has left, put up in its piece (it needs someone near to load it). */
    private static void moveIn(ServerLevel level, Home h) {
        int gone = OffPlan.evicted(level.getServer(), h.slot);
        if (h.pieces.isEmpty()) {
            for (int i = gone; i < HouseRule.FURNITURE; i++) {
                BlockPos at = spotIn(level, h);
                if (at == null) continue;
                Piece pc = new Piece(i, Vec3.atBottomCenterOf(at));
                place(level, h, pc);
                h.pieces.add(pc);
            }
        }
        if (body(level, h) == null) {
            // One already standing here (it was saved; this server forgot it in a restart) is it.
            var box = new net.minecraft.world.phys.AABB(h.window[0], 0, h.window[1], h.window[2], OffPlanLevel.HEIGHT, h.window[3]).inflate(24, 0, 24);
            for (Facsimile f : level.getEntitiesOfClass(Facsimile.class, box, x -> x.getTags().contains(TAG) && x.isAlive())) {
                if (h.body == null) h.body = f.getUUID();
                else if (!f.getUUID().equals(h.body)) f.discard();
            }
            if (body(level, h) != null) return;
            BlockPos at = spotIn(level, h);
            if (at == null) return;
            Facsimile t = ModEntities.FACSIMILE.get().create(level);
            if (t == null) return;
            t.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            t.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            t.addTag(TAG);
            t.setPersistenceRequired();
            var max = t.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if (max != null) max.setBaseValue(Math.max(max.getBaseValue(), 200));
            t.setHealth(t.getMaxHealth());
            level.addFreshEntity(t);
            h.body = t.getUUID();
        }
    }

    @Nullable
    private static BlockPos spotIn(ServerLevel level, Home h) {
        for (int tries = 0; tries < 16; tries++) {
            double x = h.window[0] + 1 + level.getRandom().nextInt(Math.max(1, h.window[2] - h.window[0] - 2));
            double z = h.window[1] + 1 + level.getRandom().nextInt(Math.max(1, h.window[3] - h.window[1] - 2));
            for (int y = 1; y < OffPlanLevel.HEIGHT - 2; y++) {
                BlockPos b = FloorRules.stand(level, x, y, z);
                if (b != null) return b;
            }
        }
        return null;
    }

    private static void place(ServerLevel level, Home h, Piece pc) {
        Props.remove(pc.look);
        Props.remove(pc.box);
        pc.look = Props.block(level, pc.home.add(0, 0.45, 0), FURNITURE[pc.index % FURNITURE.length], 0.9f, new Quaternionf(), false);
        pc.box = Props.hitbox(level, pc.home, 1.0f, 1.0f, PIECE, SLOT + h.slot);
    }

    // --- carrying ----------------------------------------------------------------------------------

    private static void pickUp(ServerLevel level, Interaction box, ServerPlayer p) {
        for (String t : box.getTags()) {
            if (!t.startsWith(SLOT)) continue;
            Home h = HOMES.get(Integer.parseInt(t.substring(SLOT.length())));
            if (h == null) return;
            for (Piece pc : h.pieces) {
                if (pc.box != box || pc.carrier != null) continue;
                for (Piece other : h.pieces) if (other.carrier == p) return;   // one at a time
                pc.carrier = p;
                Props.remove(pc.box);
                pc.box = null;
                level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 1.0f, 0.6f);
                LivingEntity body = body(level, h);
                if (body != null) hunt(h, body, p, 1200);
                return;
            }
        }
    }

    private static void carry(ServerLevel level, Home h) {
        for (Iterator<Piece> it = h.pieces.iterator(); it.hasNext(); ) {
            Piece pc = it.next();
            ServerPlayer p = pc.carrier;
            if (p == null) continue;
            if (!p.isAlive() || p.isRemoved() || p.level() != level || p.isSpectator()) {
                pc.carrier = null;
                place(level, h, pc);
                continue;
            }
            // Heavy: slow, no sprinting, the piece held over their head.
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 1, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 15, 1, false, false));
            p.setSprinting(false);
            if (pc.look != null) Props.move(pc.look, p.position().add(0, p.getBbHeight() + 0.5, 0));
            if (!h.inside(p)) {
                // Out of its piece: gone for good.
                it.remove();
                Props.remove(pc.look);
                level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOD_BREAK, SoundSource.PLAYERS, 1.4f, 0.5f);
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, new Vec3(p.getX(), p.getY() + p.getBbHeight() + 0.5, p.getZ()), 0.45f, 5); // was POOF
                if (OffPlan.evict(level.getServer(), h.slot) >= HouseRule.FURNITURE) leave(level, h);
            }
        }
    }

    /** Caught carrying: the piece drops and goes home. */
    private static void caught(ServerLevel level, Home h, ServerPlayer p) {
        for (Piece pc : h.pieces) {
            if (pc.carrier != p) continue;
            pc.carrier = null;
            place(level, h, pc);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOD_FALL, SoundSource.PLAYERS, 1.2f, 0.6f);
        }
    }

    /** Its last piece gone: it walks off the floor for good. */
    private static void leave(ServerLevel level, Home h) {
        LivingEntity t = body(level, h);
        if (t != null) {
            level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.HOSTILE, 2.0f, 0.3f);
            SceneFx.play(level, SceneVerb.SEEP, SceneLook.HOUSE_INK, new Vec3(t.getX(), t.getY() + 1, t.getZ()), 0.6f, 13); // was SQUID_INK
            t.discard();
        }
        for (Piece pc : h.pieces) {
            Props.remove(pc.look);
            Props.remove(pc.box);
        }
        HOMES.remove(h.slot);
    }

    // --- ticking -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !level.dimension().equals(OffPlan.level())) return;
        for (ServerPlayer p : DRAW_LATER) if (p.isAlive() && p.level() == level) draw(level, p);
        DRAW_LATER.clear();
        if (level.getGameTime() % 20 == 0) {
            // Someone on a Tenant's floor: it's at home.
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator()) continue;
                Home h = home(level, p.getX(), p.getZ());
                if (h != null) moveIn(level, h);
            }
        }
        for (Home h : new ArrayList<>(HOMES.values())) {
            carry(level, h);
            if (HOMES.get(h.slot) != h) continue;   // it left
            LivingEntity t = body(level, h);
            if (t == null) continue;
            if (h.hunting != null && --h.huntFor <= 0) h.hunting = null;
            // It goes for whoever carries first, then whoever broke the rule; otherwise it keeps to its rooms.
            ServerPlayer carrier = null;
            for (Piece pc : h.pieces) if (pc.carrier != null) carrier = pc.carrier;
            if (carrier != null && t instanceof Facsimile f && f.getTarget() != carrier) f.setTarget(carrier);
            if (carrier == null && h.hunting == null && t instanceof Facsimile f && f.getTarget() != null && !h.inside(t)) {
                f.setTarget(null);
                f.getNavigation().moveTo((h.window[0] + h.window[2]) / 2.0, t.getY(), (h.window[1] + h.window[3]) / 2.0, 1.0);
            }
        }
    }

    /** It can't be killed: a blow only staggers it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) return;
        if (e.getTags().contains(TAG)) {
            event.setAmount(0);
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2, false, false));
            return;
        }
        // Its blow on a carrier makes them drop what they carry.
        if (e instanceof ServerPlayer p && event.getSource().getEntity() instanceof LivingEntity by && by.getTags().contains(TAG)
                && p.level() instanceof ServerLevel level) {
            for (Home h : HOMES.values()) caught(level, h, p);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().getTags().contains(TAG) && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            event.getEntity().setHealth(1);
        }
    }

    @Nullable
    private static Interaction piece(Entity e) {
        return e instanceof Interaction i && i.getTags().contains(PIECE) ? i : null;
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        Interaction i = piece(event.getTarget());
        if (i == null) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel level) pickUp(level, i, p);
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.EntityInteract event) {
        Interaction i = piece(event.getTarget());
        if (i == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer p && p.level() instanceof ServerLevel level)
            pickUp(level, i, p);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        HOMES.clear();
        DRAW_LATER.clear();
    }
}
