package com.jams.relicforge.puppet;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.puppet.Frame;
import com.jams.relicforge.core.puppet.Puppet;
import com.jams.relicforge.core.puppet.PuppetSpec;
import com.jams.relicforge.core.puppet.Rigs;
import com.jams.relicforge.core.puppet.Troupe;
import com.jams.relicforge.core.puppet.TroupePanel;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PuppetryRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallBodies;
import com.jams.relicforge.core.summon.ThrallSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PuppetStringsPacket;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Puppetry in play (cornerstone idea 7, core.rite.PuppetryRite). The troupe lives on the relic stack
 * ({@link #TROUPE}); a puppet out in the world is a Facsimile thrall wearing the body built for it on the bench,
 * marked with {@link #TAG}, that never times out and never thinks for itself (Facsimile.isPuppet turns its own
 * targeting off). Everything it does comes from here:
 * <ul>
 *   <li><b>Unfurl</b> (cast with none out): every whole puppet drops beside you on its string.</li>
 *   <li><b>Strike</b> (cast): they go for what you aim at; aimed at the ground, they go and hold that spot.</li>
 *   <li><b>Guard</b> (sneak-cast, or once a target falls): back at your side, striking what hits you and what you
 *       hit. Sneak-cast again with them all at your side and they fold back into the relic.</li>
 *   <li><b>Strings</b>: past the rite's range they're dragged back to you; past twice it they're reeled in.</li>
 *   <li><b>Rigs</b>: launchers shoot, poison tanks burst clouds, shields take a share of your hurts, grapnels hook
 *       what they're sent at; the hidden blade motif strikes again from nowhere.</li>
 *   <li><b>Breaking</b>: a puppet at no health doesn't die; it breaks, folds back into the relic, and waits there to
 *       be mended with string on the panel.</li>
 *   <li><b>Frames</b>: whatever a puppeteer (or their puppets) kills leaves a frame on the bench of every puppetry
 *       relic they have equipped; bosses only on a Mythic one.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PuppetService {
    private PuppetService() {}

    /** On the relic stack: the troupe as JSON (core.puppet.Troupe). */
    public static final String TROUPE = "RelicTroupe";
    /** In a puppet's persistent data: which troupe and puppet it is. */
    public static final String TAG = "RelicforgePuppet";
    /** A thrall's lifetime long enough never to run out (a puppet goes back only when it's called or breaks). */
    private static final int FOREVER_SECONDS = 1_000_000;
    /** Ticks a hurt to or by the puppeteer still steers a guarding puppet. */
    private static final int STEER_TICKS = 100;
    /** How often the strings are sent, and conditions written back to the relic, in ticks. */
    private static final int STRING_TICKS = 5, SYNC_TICKS = 40;

    private enum Mode { GUARD, STRIKE, HOLD }

    /** A puppet out on its string. */
    private static final class Active {
        final UUID self, owner;
        final long relic, id;
        final int finger;
        final String rig;
        final double attack;
        Mode mode = Mode.GUARD;
        UUID target;
        Vec3 hold;
        long nextShot, nextSpray;
        boolean hooked;
        double synced;

        Active(UUID self, UUID owner, long relic, long id, int finger, String rig, double attack, double condition) {
            this.self = self;
            this.owner = owner;
            this.relic = relic;
            this.id = id;
            this.finger = finger;
            this.rig = rig;
            this.attack = attack;
            this.synced = condition;
        }
    }

    /** Puppet entity -> its state. Not saved: a restart folds every troupe back (conditions are on the relic). */
    private static final Map<UUID, Active> ACTIVE = new HashMap<>();

    /** A creature tied on by the string payload: whose fingers it hangs from, and until when (game time). */
    private record Strung(UUID owner, long until) {}

    private static final Map<UUID, Strung> STRUNG = new HashMap<>();

    /** The rite's handler: casts, hits and the panel page. */
    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = com.jams.relicforge.cast.PressBindings.taken(p, ctx.genome());
            boolean out = !out(p.getUUID(), ctx.genome().seed()).isEmpty();
            if (action == null) action = out ? PuppetryRite.STRIKE : PuppetryRite.UNFURL;
            switch (action) {
                case PuppetryRite.UNFURL -> unfurl(p, ctx.genome(), rite, false);
                case PuppetryRite.STRIKE -> strike(p, ctx.genome(), rite);
                case PuppetryRite.RECALL -> recall(p, ctx.genome());
                default -> {}
            }
            return Targeting.Hit.none();
        }

        /** rf444: no whole puppet to unfurl (none built yet, or all broken): no cast, nothing spent. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            return PuppetService.refusal(player, genome, action);
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            boolean out = !out(player.getUUID(), genome.seed()).isEmpty();
            Troupe t = troupe(ThrallService.relicStack(player, genome.seed()));
            PuppetSpec spec = PuppetSpec.of(rite);
            boolean any = false;
            for (int i = 0; i < t.puppets().size(); i++) any |= t.playable(i, spec);
            return PuppetryRite.actions(out, any);
        }

        /** A hit rite: the relic's blows unfurl the troupe and send it at what they hit. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!(ctx.caster() instanceof ServerPlayer p) || !subject.isAlive()) return;
            // Quietly: a relic with nothing to unfurl shouldn't say so on every hit.
            if (out(p.getUUID(), ctx.genome().seed()).isEmpty()) unfurl(p, ctx.genome(), rite, true);
            if (fair(p, subject)) order(p, ctx.genome().seed(), subject, null);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            PuppetSpec spec = PuppetSpec.of(rite);
            Troupe t = troupe(stack);
            Draft d = draft(t, spec);
            Set<Long> out = new HashSet<>();
            for (Active a : out(player.getUUID(), genome.seed())) out.add(a.id);
            return TroupePanel.page(t, spec, out, d.body, d.refused, player.getInventory().countItem(Items.STRING), view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            PuppetSpec spec = PuppetSpec.of(rite);
            Troupe t = troupe(stack);
            Draft d = draft(t, spec);
            // A part that won't take would still spend its frame: the page holds Build back until it's taken off.
            if (action.widget().equals(TroupePanel.BUILD) && !d.refused.isEmpty()) return;
            TroupePanel.Outcome o = TroupePanel.apply(t, spec, d.body, action, view);
            for (Long id : o.stow()) stowPuppet(player, genome.seed(), id);
            // Stowing writes the troupe back; read it again so this change lands on top.
            Troupe now = o.stow().isEmpty() ? o.troupe() : reapply(troupe(stack), o.troupe(), o.stow());
            if (o.mend() != 0) now = mend(player, now, o.mend());
            if (action.widget().equals(TroupePanel.BUILD) && now.puppets().size() > t.puppets().size()) {
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.8f, 1.1f);
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/root");
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/puppetry");
                // Mythic: a boss's frame built into a puppet.
                if (now.puppets().stream().anyMatch(pup -> pup.frame().boss() && t.puppet(pup.id()) == null)) {
                    com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/puppetry_mythic");
                }
            }
            if (!now.equals(t)) setTroupe(player, stack, now);
            if (action.widget().equals(TroupePanel.NAME)) {
                // one out on its string answers to its new name at once
                for (Active a : out(player.getUUID(), genome.seed())) {
                    Puppet pup = now.puppet(a.id);
                    Facsimile f = entity(player.serverLevel(), a.self);
                    if (pup != null && f != null) f.setCustomName(nameOf(pup));
                }
            }
        }
    };

    /**
     * Free steering (CastingService, like a Manifest spirit's): with the troupe out, sending it and pulling it back
     * cost nothing and work while the relic recharges; only unfurling it is a cast. False when the press did nothing.
     */
    public static boolean command(ServerPlayer p, RelicGenome relic, String action) {
        Rite rite = relic.signature().rite();
        if (!rite.kind().equals(PuppetryRite.ID) || out(p.getUUID(), relic.seed()).isEmpty()) return false;
        if (action.equals(PuppetryRite.RECALL)) {
            recall(p, relic);
            return true;
        }
        return strike(p, relic, rite);
    }

    /** Why a press would unfurl nothing (none built, or all broken), before it costs anything; null when it would. */
    @Nullable
    private static Component refusal(ServerPlayer p, RelicGenome relic, @Nullable String action) {
        if (action != null && !action.equals(PuppetryRite.UNFURL)) return null;   // the press went to something else
        Rite rite = relic.signature().rite();
        if (!rite.kind().equals(PuppetryRite.ID) || !rite.trigger().equals(Rite.CAST) || !out(p.getUUID(), relic.seed()).isEmpty()) return null;
        Troupe t = troupe(ThrallService.relicStack(p, relic.seed()));
        PuppetSpec spec = PuppetSpec.of(rite);
        for (int i = 0; i < t.puppets().size(); i++) if (t.playable(i, spec)) return null;
        return Component.translatable(emptyKey(t)).withStyle(ChatFormatting.GRAY);
    }

    /** What to tell a puppeteer with nothing to unfurl. */
    private static String emptyKey(Troupe t) {
        if (!t.puppets().isEmpty()) return "message.relicforge.troupe.broken";
        return t.frames().isEmpty() ? "message.relicforge.troupe.no_frames" : "message.relicforge.troupe.empty";
    }

    private static Component nameOf(Puppet pup) {
        return Component.translatable("entity.relicforge.puppet.named", pup.name().isEmpty()
                ? Component.translatable("entity.relicforge.puppet", Component.translatable(pup.frame().name())) : Component.literal(pup.name()));
    }

    /** A scrap or refit computed on the troupe before its puppets were called in, put on the troupe after. */
    private static Troupe reapply(Troupe stowed, Troupe changed, Set<Long> ids) {
        Troupe out = changed;
        for (Long id : ids) {
            Puppet back = stowed.puppet(id);
            if (back != null && out.indexOf(id) >= 0) out = out.withCondition(id, back.condition());
        }
        return out;
    }

    /** The bench's draft as it would be built: its body (null if it can't be) and what the grafting refused. */
    private record Draft(String body, List<String> refused) {}

    private static Draft draft(Troupe t, PuppetSpec spec) {
        if (t.frames().isEmpty() || !RelicContent.bodies().complete()) return new Draft(null, List.of());
        try {
            var pool = RelicContent.bodies();
            List<BodyGenome> bodies = new ArrayList<>();
            for (Frame f : t.frames()) bodies.add(ThrallBodies.of(pool, f.remains()));
            Grafting.Result r = Grafting.build(pool, bodies, t.draft(), spec.parts());
            return new Draft(r.body().toJson(), r.refused());
        } catch (RuntimeException e) {
            return new Draft(null, List.of());
        }
    }

    // --- the troupe on the stack ---------------------------------------------------------------------------

    public static Troupe troupe(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TROUPE) ? Troupe.EMPTY : Troupe.fromJson(tag.getString(TROUPE));
    }

    private static void setTroupe(Player p, ItemStack stack, Troupe t) {
        setTroupe(p, stack, t, true);
    }

    /**
     * @param resync whether the core is marked dirty (its contents resent, an emblem's members written back now);
     *               the running condition sync doesn't, the core saves the seat as it stands anyway
     */
    private static void setTroupe(Player p, ItemStack stack, Troupe t, boolean resync) {
        if (stack.isEmpty()) return;
        if (t.isEmpty()) stack.removeTagKey(TROUPE);
        else stack.getOrCreateTag().putString(TROUPE, t.toJson());
        if (resync) SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Writes puppet {@code id}'s condition back to its relic, if the relic is still to hand. */
    private static void writeCondition(Player owner, long relic, long id, double condition, boolean resync) {
        ItemStack stack = ThrallService.relicStack(owner, relic);
        if (stack.isEmpty()) return;
        Troupe t = troupe(stack);
        Puppet p = t.puppet(id);
        if (p != null && Math.abs(p.condition() - condition) > 1e-4) setTroupe(owner, stack, t.withCondition(id, condition), resync);
    }

    /** Spends string from the player's pack to mend puppet {@code id} whole. */
    private static Troupe mend(ServerPlayer player, Troupe t, long id) {
        Puppet p = t.puppet(id);
        if (p == null) return t;
        int cost = p.mendCost();
        if (cost <= 0 || player.getInventory().countItem(Items.STRING) < cost) return t;
        int left = cost;
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (!s.is(Items.STRING)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
        }
        RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 0.9f, 1.2f);
        return t.withCondition(id, 1);
    }

    // --- frames ---------------------------------------------------------------------------------------------

    /** Whether {@code e} can leave a frame: no players, armour stands, thralls or puppets; bosses only for {@code boss}. */
    public static boolean frameable(LivingEntity e, boolean boss) {
        if (e instanceof Player || e instanceof ArmorStand) return false;
        if (e instanceof Facsimile f && (f.isThrall() || f.isMinion())) return false;
        return boss || !e.getType().is(Tags.EntityTypes.BOSSES);
    }

    /** Files {@code dead}'s frame on the bench of every puppetry relic {@code killer} has equipped. */
    private static void fileFrame(Player killer, LivingEntity dead) {
        Remains r = null;
        for (RelicGenome g : SignatureService.equipped(killer)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(PuppetryRite.ID)) continue;
            PuppetSpec spec = PuppetSpec.of(rite);
            if (!frameable(dead, spec.boss())) continue;
            ItemStack stack = ThrallService.relicStack(killer, g.seed());
            if (stack.isEmpty()) continue;
            if (r == null) r = ThrallService.remainsOf(dead);
            Troupe t = troupe(stack);
            Troupe next = t.withFrame(new Frame(r, dead.getType().is(Tags.EntityTypes.BOSSES)), spec.workshop());
            if (!next.equals(t)) {
                setTroupe(killer, stack, next);
                if (killer instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("message.relicforge.troupe.frame", Component.translatable(r.name()))
                            .withStyle(ChatFormatting.GRAY), true);
                }
            }
        }
    }

    // --- out on the strings ---------------------------------------------------------------------------------

    private static List<Active> out(UUID owner, long relic) {
        List<Active> out = new ArrayList<>();
        for (Active a : ACTIVE.values()) if (a.owner.equals(owner) && a.relic == relic) out.add(a);
        return out;
    }

    @Nullable
    private static Facsimile entity(ServerLevel level, UUID id) {
        return level.getEntity(id) instanceof Facsimile f && f.isAlive() ? f : null;
    }

    /** Drops every whole puppet that isn't out yet beside {@code p}, each on its own finger's string. */
    private static void unfurl(ServerPlayer p, RelicGenome relic, Rite rite, boolean quiet) {
        if (!RelicContent.bodies().complete()) return;
        ItemStack stack = ThrallService.relicStack(p, relic.seed());
        Troupe t = troupe(stack);
        PuppetSpec spec = PuppetSpec.of(rite);
        Set<Long> already = new HashSet<>();
        for (Active a : out(p.getUUID(), relic.seed())) already.add(a.id);
        int dropped = 0;
        ServerLevel level = p.serverLevel();
        for (int i = 0; i < Math.min(t.puppets().size(), spec.fingers()); i++) {
            Puppet pup = t.puppets().get(i);
            if (pup.broken() || already.contains(pup.id())) continue;
            if (spawn(p, relic, spec, pup, i, level) != null) dropped++;
        }
        if (dropped == 0) {
            if (!quiet) p.displayClientMessage(Component.translatable(emptyKey(t)).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    @Nullable
    private static Facsimile spawn(ServerPlayer owner, RelicGenome relic, PuppetSpec spec, Puppet pup, int finger, ServerLevel level) {
        Remains frame = pup.frame().remains();
        BodyGenome body;
        try {
            body = pup.body().isEmpty() ? ThrallBodies.of(RelicContent.bodies(), frame) : BodyGenome.fromJson(pup.body());
        } catch (RuntimeException e) {
            body = ThrallBodies.of(RelicContent.bodies(), frame);
        }
        EntityType<Facsimile> type = switch (frame.habitat()) {
            case Remains.SEA -> ModEntities.SUNKEN_FACSIMILE.get();
            case Remains.AIR -> ModEntities.WINGED_FACSIMILE.get();
            default -> ModEntities.FACSIMILE.get();
        };
        Facsimile f = type.create(level);
        if (f == null) return null;
        Vec3 at = slot(owner, finger, spec.fingers());
        f.moveTo(at.x, owner.getY() + 0.5, at.z, owner.getYRot(), 0);
        double health = spec.health(pup.frame(), pup.rig(), relic.level(), relic.potency());
        double attack = spec.attack(pup.frame(), pup.rig(), relic.level(), relic.potency());
        ThrallSpec as = new ThrallSpec(spec.fingers(), spec.power(), FOREVER_SECONDS, 0, 0, 0, "", 0);
        f.becomeThrall(owner, relic, as, frame, body, health, attack);
        // Not into a wall behind you (it would choke and break): at your feet instead.
        if (!level.noCollision(f, f.getBoundingBox())) f.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), 0);
        f.setHealth((float) Math.max(1, f.getMaxHealth() * pup.condition()));
        f.setCustomName(nameOf(pup));
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Owner", owner.getUUID());
        tag.putLong("Relic", relic.seed());
        tag.putLong("Id", pup.id());
        f.getPersistentData().put(TAG, tag);
        level.addFreshEntity(f);
        ACTIVE.put(f.getUUID(), new Active(f.getUUID(), owner.getUUID(), relic.seed(), pup.id(), finger, pup.rig(), attack, pup.condition()));
        for (String gone : ThrallService.roster(owner.getUUID(), relic.seed()).admit(f.getStringUUID(), level.getGameTime(), spec.fingers())) {
            if (level.getEntity(UUID.fromString(gone)) instanceof Facsimile old) stow(old, false);
        }
        Vec3 hand = Casters.hand(owner);
        Visuals.send(level, VfxPacket.Kind.TETHER, relic, hand, f.getBoundingBox().getCenter(), 0.3f, 1);
        Visuals.summon(level, relic, f.position(), true);
        RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 0.9f, 0.7f + 0.06f * finger);
        return f;
    }

    /** Where finger {@code i} of {@code n} hangs its puppet: fanned out behind its puppeteer. */
    private static Vec3 slot(LivingEntity owner, int i, int n) {
        double spread = Math.min(140, 28.0 * Math.max(1, n - 1));
        double angle = Math.toRadians(owner.getYRot() + 180 + (n <= 1 ? 0 : -spread / 2 + spread * i / (n - 1)));
        double r = 2.2 + 0.3 * (i % 2);
        return owner.position().add(-Math.sin(angle) * r, 0, Math.cos(angle) * r);
    }

    /** The troupe at what the puppeteer aims at; aimed at the ground, to hold that spot. */
    private static boolean strike(ServerPlayer p, RelicGenome relic, Rite rite) {
        PuppetSpec spec = PuppetSpec.of(rite);
        Vec3 eye = p.getEyePosition(), far = eye.add(p.getLookAngle().scale(spec.range() + 8));
        BlockHitResult block = p.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 to = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, to, new AABB(eye, to).inflate(1),
                e -> aimable(p, Targeting.living(e)), 0.4f);
        LivingEntity target = hit == null ? null : Targeting.living(hit.getEntity());
        if (target == null && block.getType() == HitResult.Type.MISS) return false;
        Vec3 spot = block.getLocation();
        if (spot.distanceTo(p.position()) > spec.range() - 1) {
            // no further than the strings reach
            spot = p.position().add(spot.subtract(p.position()).normalize().scale(spec.range() - 1));
        }
        order(p, relic.seed(), target, target == null ? spot : null);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 0.7f, 1.4f);
        return true;
    }

    private static boolean aimable(ServerPlayer p, @Nullable LivingEntity le) {
        return le != null && fair(p, le);
    }

    /**
     * Whether the strings may send anything at {@code e}: never its puppeteer or what's on their side (their pets,
     * thralls, puppets and strung creatures), never a player PvP spares (a puppet's blow is a mob's, which PvP rules
     * wouldn't stop on their own).
     */
    private static boolean fair(Player owner, LivingEntity e) {
        if (e == owner || !e.isAlive() || isPuppetOf(e, owner)) return false;
        Strung s = STRUNG.get(e.getUUID());
        if (s != null && s.owner().equals(owner.getUUID())) return false;
        if (e instanceof Player) return com.jams.relicforge.support.Allies.pvp(owner, e) && !owner.isAlliedTo(e);
        return !com.jams.relicforge.support.Allies.of(owner, e);
    }

    /** Sends the relic's puppets at {@code target}, or to hold {@code spot}. */
    private static void order(ServerPlayer p, long relic, @Nullable LivingEntity target, @Nullable Vec3 spot) {
        for (Active a : out(p.getUUID(), relic)) {
            UUID next = target == null ? null : target.getUUID();
            // A grapnel hooks once per target: a hit relic sending it at the same one again doesn't haul it again.
            a.hooked = a.hooked && next != null && next.equals(a.target);
            a.mode = target != null ? Mode.STRIKE : Mode.HOLD;
            a.target = next;
            a.hold = spot;
            Facsimile f = entity(p.serverLevel(), uuidOf(a));
            if (f != null && target != null) f.setTarget(target);
        }
    }

    /** Pulls the troupe back to guard; when it's all at your side already, folds it into the relic. */
    private static void recall(ServerPlayer p, RelicGenome relic) {
        List<Active> mine = out(p.getUUID(), relic.seed());
        boolean home = true;
        for (Active a : mine) {
            Facsimile f = entity(p.serverLevel(), uuidOf(a));
            if (a.mode != Mode.GUARD || (f != null && f.distanceTo(p) > 5)) home = false;
        }
        if (home) {
            for (Active a : mine) {
                Facsimile f = entity(p.serverLevel(), uuidOf(a));
                if (f != null) stow(f, false);
            }
            RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0f, 0.8f);
            return;
        }
        for (Active a : mine) {
            a.mode = Mode.GUARD;
            a.target = null;
            a.hold = null;
            Facsimile f = entity(p.serverLevel(), uuidOf(a));
            if (f != null) {
                f.setTarget(null);
                Vec3 pull = p.position().subtract(f.position()).normalize().scale(0.6);
                f.setDeltaMovement(f.getDeltaMovement().add(pull.x, 0.25, pull.z));
            }
        }
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1.0f, 0.9f);
    }

    private static UUID uuidOf(Active a) {
        return a.self;
    }

    /** Folds puppet {@code id} of relic {@code relic} back in (to scrap or refit it). */
    private static void stowPuppet(ServerPlayer p, long relic, long id) {
        for (Map.Entry<UUID, Active> e : List.copyOf(ACTIVE.entrySet())) {
            Active a = e.getValue();
            if (a.relic != relic || a.id != id || !a.owner.equals(p.getUUID())) continue;
            if (p.serverLevel().getEntity(e.getKey()) instanceof Facsimile f) stow(f, false);
            else lost(e.getKey(), a);
        }
    }

    /** A puppet whose body isn't to hand: forgotten (it went back as it was; the body discards itself if it loads). */
    private static void lost(UUID self, Active a) {
        ACTIVE.remove(self);
        ThrallService.roster(a.owner, a.relic).remove(self.toString());
    }

    /** Back into the relic: its condition written back (0 when it broke), the body gone from the world. */
    private static void stow(Facsimile f, boolean broke) {
        Active a = ACTIVE.remove(f.getUUID());
        ThrallService.forget(f);
        if (a != null && f.level() instanceof ServerLevel sl) {
            Player owner = sl.getServer().getPlayerList().getPlayer(a.owner);
            double condition = broke ? 0 : f.getHealth() / Math.max(1, f.getMaxHealth());
            if (owner != null) writeCondition(owner, a.relic, a.id, condition, true);
            RelicGenome g = f.thrallGenome();
            Vec3 at = f.getBoundingBox().getCenter();
            if (g != null) {
                Vec3 to = owner != null && owner.level() == sl ? Casters.hand(owner) : at.add(0, 2, 0);
                Visuals.send(sl, VfxPacket.Kind.TETHER, g, at, to, 0.3f, 1);
                if (broke) Visuals.cue(sl, g, PowerCue.THRALL_CRUMBLE, f.position(), f.position(), f.getBbHeight(), 1);
            }
            if (broke) {
                RelicSounds.play(sl, at.x, at.y, at.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.PLAYERS, 0.6f, 1.5f);
                RelicSounds.play(sl, at.x, at.y, at.z, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 1.0f, 1.0f);
                if (owner instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("message.relicforge.troupe.snapped", f.getDisplayName())
                            .withStyle(ChatFormatting.GRAY), true);
                }
            } else {
                RelicSounds.play(sl, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.6f, 1.3f);
            }
            if (owner instanceof ServerPlayer sp && ACTIVE.values().stream().noneMatch(x -> x.owner.equals(a.owner))
                    && STRUNG.values().stream().noneMatch(x -> x.owner().equals(a.owner))) {
                // the last one in: cut the strings now rather than let them fade
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> sp),
                        new PuppetStringsPacket(sp.getId(), 0, new int[0], new byte[0], new byte[0]));
            }
        }
        f.discard();
    }

    /** Every puppet of {@code owner} folds back in (they left, died or changed worlds). */
    private static void stowAll(Player owner) {
        if (!(owner.level() instanceof ServerLevel)) return;
        for (Map.Entry<UUID, Active> e : List.copyOf(ACTIVE.entrySet())) {
            if (!e.getValue().owner.equals(owner.getUUID())) continue;
            Entity ent = null;
            for (ServerLevel l : owner.getServer().getAllLevels()) {
                ent = l.getEntity(e.getKey());
                if (ent != null) break;
            }
            if (ent instanceof Facsimile f) stow(f, false);
            else lost(e.getKey(), e.getValue());
        }
    }

    // --- every tick, per puppet (from Facsimile.tickThrall) ------------------------------------------------------

    /** A puppet's tick: its strings steer it. Server side. */
    public static void tick(Facsimile f) {
        if (!(f.level() instanceof ServerLevel level)) return;
        Active a = ACTIVE.get(f.getUUID());
        Player owner = a == null ? null : level.getPlayerByUUID(a.owner);
        if (a == null) {
            // Left in the world by a restart: it went back into the relic then.
            ThrallService.forget(f);
            f.discard();
            return;
        }
        Rite rite = riteOf(f);
        if (owner == null || !owner.isAlive() || owner.level() != level || rite == null
                || ThrallService.relicStack(owner, a.relic).isEmpty()) {
            stow(f, false);
            return;
        }
        PuppetSpec spec = PuppetSpec.of(rite);
        double d = f.distanceTo(owner);
        if (d > spec.range() * 2) {
            stow(f, false);
            return;
        }
        if (d > spec.range()) {
            // The string goes taut and drags it back.
            Vec3 pull = owner.position().subtract(f.position()).normalize().scale(0.12 * Math.min(4, d - spec.range()));
            f.setDeltaMovement(f.getDeltaMovement().add(pull.x, Math.max(0, pull.y) + 0.04, pull.z));
            f.hurtMarked = true;
            f.resetFallDistance();   // hauled along on its string, it isn't falling
        }
        LivingEntity target = steer(f, a, owner, level);
        f.setTarget(target);
        if (target == null) {
            Vec3 goal = a.mode == Mode.HOLD && a.hold != null ? a.hold : slot(owner, a.finger, spec.fingers());
            if (f.tickCount % 10 == 0 && f.position().distanceTo(goal) > 2.5) f.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.25);
            else if (f.tickCount % 10 == 0 && f.position().distanceTo(goal) <= 1.5) f.getNavigation().stop();
        } else {
            rig(f, a, owner, target, level);
        }
        long now = level.getGameTime();
        if (now % SYNC_TICKS == f.getId() % SYNC_TICKS) {
            double c = f.getHealth() / Math.max(1, f.getMaxHealth());
            if (Math.abs(c - a.synced) > 0.01) {
                // only against a crash: not worth resending the whole core every two seconds of a fight
                writeCondition(owner, a.relic, a.id, c, false);
                a.synced = c;
            }
        }
    }

    /** What the strings send it at now: its order, else what hit or was hit by its puppeteer, else nothing. */
    @Nullable
    private static LivingEntity steer(Facsimile f, Active a, Player owner, ServerLevel level) {
        if (a.mode == Mode.STRIKE) {
            Entity t = a.target == null ? null : level.getEntity(a.target);
            if (t instanceof LivingEntity le && le.isAlive() && f.canAttack(le) && fair(owner, le) && le.distanceTo(owner) < PuppetSpec.of(riteOf(f)).range() * 2) return le;
            a.mode = Mode.GUARD;
            a.target = null;
        }
        int now = owner.tickCount;
        LivingEntity by = owner.getLastHurtByMob();
        if (by != null && by.isAlive() && now - owner.getLastHurtByMobTimestamp() < STEER_TICKS && f.canAttack(by) && fair(owner, by)) return by;
        LivingEntity hit = owner.getLastHurtMob();
        if (hit != null && hit.isAlive() && now - owner.getLastHurtMobTimestamp() < STEER_TICKS && f.canAttack(hit) && fair(owner, hit)) return hit;
        if (a.mode == Mode.HOLD && a.hold != null && f.tickCount % 10 == 0) {
            LivingEntity near = null;
            double best = 36;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(a.hold, a.hold).inflate(6),
                    e -> e instanceof Enemy && e.isAlive() && f.canAttack(e) && fair(owner, e))) {
                double dd = e.distanceToSqr(a.hold);
                if (dd < best) {
                    best = dd;
                    near = e;
                }
            }
            if (near != null) {
                a.mode = Mode.STRIKE;
                a.target = near.getUUID();
                return near;
            }
        }
        LivingEntity cur = f.getTarget();
        return a.mode == Mode.HOLD && cur != null && cur.isAlive() && cur instanceof Enemy && f.canAttack(cur) && fair(owner, cur) ? cur : null;
    }

    private static boolean isPuppetOf(LivingEntity e, Player owner) {
        return e instanceof Facsimile f && owner.getUUID().equals(f.thrallOwner());
    }

    /** The rig's own work against {@code target}: launchers shoot, grapnels hook once per order. */
    private static void rig(Facsimile f, Active a, Player owner, LivingEntity target, ServerLevel level) {
        long now = level.getGameTime();
        double dist = f.distanceTo(target);
        if (a.rig.equals(Rigs.LAUNCHER) && now >= a.nextShot && dist <= Rigs.LAUNCH_RANGE && f.hasLineOfSight(target)) {
            a.nextShot = now + Rigs.LAUNCH_TICKS;
            Arrow arrow = new Arrow(level, f) {
                @Override
                protected boolean canHitEntity(Entity e) {
                    // its bolts fly past its puppeteer, their allies and the rest of the troupe
                    return super.canHitEntity(e) && !f.isAlliedTo(e) && (!(e instanceof LivingEntity le) || fair(owner, le));
                }
            };
            arrow.setOwner(owner);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            Vec3 from = f.getEyePosition().subtract(0, 0.3, 0);
            arrow.setPos(from.x, from.y, from.z);
            Vec3 aim = target.getBoundingBox().getCenter().subtract(from);
            double velocity = 2.0;
            arrow.setBaseDamage(Math.max(1, a.attack / Rigs.attack(Rigs.LAUNCHER) * 0.9 / velocity));
            arrow.shoot(aim.x, aim.y + aim.horizontalDistance() * 0.08, aim.z, (float) velocity, 2f);
            level.addFreshEntity(arrow);
            RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        if (a.rig.equals(Rigs.GRAPNEL) && a.mode == Mode.STRIKE && !a.hooked && dist <= 14 && dist > 3 && f.hasLineOfSight(target)
                && !target.getType().is(Tags.EntityTypes.BOSSES)) {
            a.hooked = true;
            Vec3 pull = f.position().subtract(target.position()).normalize().scale(Math.min(1.6, 0.35 + dist * 0.09));
            target.setDeltaMovement(pull.x, 0.35, pull.z);
            target.hurtMarked = true;
            RelicGenome g = f.thrallGenome();
            if (g != null) Visuals.send(level, VfxPacket.Kind.TETHER, g, f.getBoundingBox().getCenter(), target.getBoundingBox().getCenter(), 0.3f, 1);
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    /** A puppet's blow landed (ThrallService.onThrallHit): the poison tank and the hidden blade. */
    public static void onHit(Facsimile f, LivingEntity owner, LivingEntity target) {
        Active a = ACTIVE.get(f.getUUID());
        if (a == null || !(f.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (a.rig.equals(Rigs.POISON_TANK) && now >= a.nextSpray) {
            a.nextSpray = now + Rigs.POISON_TICKS;
            // A cloud to see, with nothing in it: the poison itself only finds the puppeteer's foes.
            AreaEffectCloud cloud = new AreaEffectCloud(level, target.getX(), target.getY(), target.getZ());
            cloud.setRadius(2.2f);
            cloud.setRadiusPerTick(-0.03f);
            cloud.setDuration(40);
            cloud.setFixedColor(0x5E8F2A);
            level.addFreshEntity(cloud);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(2.2),
                    e -> e.isAlive() && e != owner && e != f && !f.isAlliedTo(e) && !(owner instanceof Player op && !fair(op, e)))) {
                e.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 0), owner);
            }
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.8f, 1.6f);
        }
        Rite rite = riteOf(f);
        if (rite != null && PuppetSpec.of(rite).hiddenBlade()) {
            double extra = a.attack * Rigs.HIDDEN_BLADE;
            com.jams.relicforge.effect.RelicScheduler.later(4, () -> {
                if (!target.isAlive() || !f.isAlive()) return;
                target.invulnerableTime = 0;
                target.hurt(level.damageSources().mobAttack(f), (float) extra);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.6,
                        target.getZ(), 8, target.getBbWidth() * 0.4, 0.2, target.getBbWidth() * 0.4, 0.2);
                RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7f, 1.7f);
            });
        }
    }

    @Nullable
    private static Rite riteOf(Facsimile f) {
        RelicGenome g = f.thrallGenome();
        if (g == null) return null;
        Rite r = g.signature().rite();
        return r.kind().equals(PuppetryRite.ID) ? r : null;
    }

    // --- the string payload ---------------------------------------------------------------------------------

    /**
     * string_up: {@code mob} hangs from the caster's fingers for {@code ticks}: puppeted (it won't turn on them or
     * theirs), and for a player's strings it also fights what they fight and what their troupe is sent at, and
     * leaves a frame if it dies strung.
     */
    public static void stringUp(CastContext ctx, net.minecraft.world.entity.Mob mob, int ticks) {
        LivingEntity caster = ctx.caster();
        com.jams.relicforge.effect.ControlEffects.remember(mob, caster);
        mob.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.PUPPETED.get(), ticks, 0, false, true), caster);
        Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, ctx.genome(), ctx.hand(), mob.getBoundingBox().getCenter(), 0.3f, 1);
        if (caster instanceof Player p) STRUNG.put(mob.getUUID(), new Strung(p.getUUID(), ctx.level().getGameTime() + ticks));
    }

    /** What the puppeteer's strings pull toward now: their troupe's order, else what hit them or what they hit. */
    @Nullable
    private static LivingEntity pulledAt(ServerPlayer owner, LivingEntity self) {
        for (Active a : ACTIVE.values()) {
            if (!a.owner.equals(owner.getUUID()) || a.mode != Mode.STRIKE || a.target == null) continue;
            if (owner.serverLevel().getEntity(a.target) instanceof LivingEntity le && le.isAlive() && le != self && fair(owner, le)) return le;
        }
        int now = owner.tickCount;
        LivingEntity by = owner.getLastHurtByMob();
        if (by != null && by != self && now - owner.getLastHurtByMobTimestamp() < STEER_TICKS && fair(owner, by)) return by;
        LivingEntity hit = owner.getLastHurtMob();
        if (hit != null && hit != self && now - owner.getLastHurtMobTimestamp() < STEER_TICKS && fair(owner, hit)) return hit;
        return null;
    }

    // --- events ---------------------------------------------------------------------------------------------

    /** A puppet at no health breaks instead of dying; anything a puppeteer or their puppets kill leaves a frame. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBreak(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof Facsimile f && f.isPuppet() && f.level() instanceof ServerLevel) {
            event.setCanceled(true);
            f.setHealth(1);
            stow(f, true);
        }
    }

    /** Last, so a death something else saved files no frame. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || !(dead.level() instanceof ServerLevel)) return;
        Entity killer = event.getSource().getEntity();
        ServerLevel sl = (ServerLevel) dead.level();
        Active byPuppet = killer == null ? null : ACTIVE.get(killer.getUUID());
        Strung byStrung = killer == null ? null : STRUNG.get(killer.getUUID());
        if (byPuppet != null) killer = sl.getPlayerByUUID(byPuppet.owner);
        else if (byStrung != null) killer = sl.getPlayerByUUID(byStrung.owner());
        if (killer instanceof Player p && p != dead) fileFrame(p, dead);
        // A creature that dies on someone's string is theirs to build with, whoever struck the blow.
        Strung strung = STRUNG.remove(dead.getUUID());
        Player stringer = strung == null ? null : sl.getPlayerByUUID(strung.owner());
        if (stringer != null && stringer != killer) fileFrame(stringer, dead);
        if (dead instanceof Player p) {
            // whoever hangs from their strings is let go
            STRUNG.values().removeIf(s -> s.owner().equals(p.getUUID()));
        }
    }

    /** A guarding shield puppet near its puppeteer takes a share of what hurts them. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0 || ACTIVE.isEmpty()
                || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;   // not the void or /kill
        for (Map.Entry<UUID, Active> e : ACTIVE.entrySet()) {
            Active a = e.getValue();
            if (!a.owner.equals(p.getUUID()) || !a.rig.equals(Rigs.SHIELD) || a.mode != Mode.GUARD) continue;
            if (!(p.serverLevel().getEntity(e.getKey()) instanceof Facsimile f) || !f.isAlive() || f.distanceTo(p) > Rigs.SHIELD_REACH) continue;
            float share = (float) (event.getAmount() * Rigs.SHIELD_SHARE);
            event.setAmount(event.getAmount() - share);
            RelicGenome g = f.thrallGenome();
            if (g != null) Visuals.send(p.serverLevel(), VfxPacket.Kind.TETHER, g, p.getBoundingBox().getCenter(), f.getBoundingBox().getCenter(), 0.3f, 1);
            RelicSounds.play(p.level(), f.getX(), f.getY(), f.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 1.1f);
            com.jams.relicforge.effect.RelicScheduler.later(1, () -> {
                if (!f.isAlive()) return;
                f.invulnerableTime = 0;   // the share lands even on a puppet already in the thick of it
                f.hurt(p.serverLevel().damageSources().generic(), share);
            });
            return;
        }
    }

    /** Strings to everyone who can see them; puppets whose bodies went missing forgotten. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (ACTIVE.isEmpty() && STRUNG.isEmpty())) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getTickCount() % STRING_TICKS != 0) return;
        Map<UUID, List<Map.Entry<UUID, Active>>> byOwner = new HashMap<>();
        for (Map.Entry<UUID, Active> e : ACTIVE.entrySet()) byOwner.computeIfAbsent(e.getValue().owner, k -> new ArrayList<>()).add(e);
        Map<UUID, List<net.minecraft.world.entity.Mob>> strungBy = new HashMap<>();
        for (Iterator<Map.Entry<UUID, Strung>> it = STRUNG.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Strung> e = it.next();
            ServerPlayer owner = server.getPlayerList().getPlayer(e.getValue().owner());
            Entity ent = owner == null ? null : owner.serverLevel().getEntity(e.getKey());
            if (!(ent instanceof net.minecraft.world.entity.Mob mob) || !mob.isAlive() || owner.serverLevel().getGameTime() > e.getValue().until()
                    || mob.distanceTo(owner) > 32) {
                it.remove();
                continue;
            }
            LivingEntity at = pulledAt(owner, mob);
            if (at != null) mob.setTarget(at);
            strungBy.computeIfAbsent(owner.getUUID(), k -> new ArrayList<>()).add(mob);
            byOwner.computeIfAbsent(owner.getUUID(), k -> new ArrayList<>());
        }
        for (Map.Entry<UUID, List<Map.Entry<UUID, Active>>> o : byOwner.entrySet()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(o.getKey());
            List<Integer> ids = new ArrayList<>();
            List<Byte> fingers = new ArrayList<>(), taut = new ArrayList<>();
            int rgb = 0xD8D0C0;
            List<net.minecraft.world.entity.Mob> strungHere = strungBy.getOrDefault(o.getKey(), List.of());
            for (Iterator<Map.Entry<UUID, Active>> it = o.getValue().iterator(); it.hasNext(); ) {
                Map.Entry<UUID, Active> e = it.next();
                Entity ent = owner == null ? null : owner.serverLevel().getEntity(e.getKey());
                if (!(ent instanceof Facsimile f) || !f.isAlive() || f.isRemoved()) {
                    // Crumbled or pushed out some other way: it went back into the relic as it was.
                    if (owner == null || ent == null || ent.isRemoved()) lost(e.getKey(), e.getValue());
                    continue;
                }
                // Its own tick does this, but not in a chunk that's loaded and no longer ticking (the owner pearled away).
                Rite rite = riteOf(f);
                if (rite == null || !owner.serverLevel().isPositionEntityTicking(f.blockPosition())
                        || f.distanceTo(owner) > PuppetSpec.of(rite).range() * 2) {
                    stow(f, false);
                    continue;
                }
                ids.add(f.getId());
                fingers.add((byte) e.getValue().finger);
                taut.add((byte) (f.getTarget() != null ? 1 : 0));
                RelicGenome g = f.thrallGenome();
                if (g != null && !g.elements().isEmpty()) rgb = ElementStyle.of(g.elements().get(0)).color();
            }
            if (owner == null) continue;
            int k = 0;
            for (net.minecraft.world.entity.Mob mob : strungHere) {
                if (ids.size() >= 16) break;   // the packet carries 16 strings; puppets' first
                ids.add(mob.getId());
                fingers.add((byte) (9 - (k++ % 5)));   // the left hand's, from the little finger in
                taut.add((byte) 1);
            }
            while (ids.size() > 16) {
                ids.remove(ids.size() - 1);
                fingers.remove(fingers.size() - 1);
                taut.remove(taut.size() - 1);
            }
            int[] ps = new int[ids.size()];
            byte[] fs = new byte[ids.size()], ts = new byte[ids.size()];
            for (int i = 0; i < ps.length; i++) {
                ps[i] = ids.get(i);
                fs[i] = fingers.get(i);
                ts[i] = taut.get(i);
            }
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> owner), new PuppetStringsPacket(owner.getId(), rgb, ps, fs, ts));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        stowAll(event.getEntity());
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        stowAll(event.getEntity());
    }

    @SubscribeEvent
    public static void onOwnerDeath(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer p) stowAll(p);
    }

    /** Before the world saves: every troupe folds back in, so no puppet is left standing in it. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) stowAll(p);
        ACTIVE.clear();
        STRUNG.clear();
    }
}
