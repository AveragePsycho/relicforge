package com.jams.relicforge.mind;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.RuleFacts;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.mind.MindlinkPanel;
import com.jams.relicforge.core.mind.MindlinkSpec;
import com.jams.relicforge.core.mind.Web;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.MindlinkRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.Illusions;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mindlink in play (core.rite.MindlinkRite, cornerstone 38). The web (core.mind.Web) is on the relic's stack; once a
 * second the runtime looks up who of it is near ({@link Live}) and carries what each link shares:
 * <ul>
 *   <li>warnings: a linked mind is hurt, the rest hear it, and see what hurt it through walls for a moment;</li>
 *   <li>pain: a share of a blow on one mind is taken by the others instead (never enough to drop them below a heart);</li>
 *   <li>strength: every five seconds the bearer's buffs pass to the links a level weaker, and a linked player's to the
 *       bearer;</li>
 *   <li>sight (Fabled up): monsters near a linked mind are seen through walls by the bearer, and the bearer's by
 *       linked players.</li>
 * </ul>
 * A cast speaks a thought (linked creatures go for the aimed foe, linked players see it marked); sneak-cast at an ally
 * links or cuts it; at Mythic, sneak-cast at nothing makes the web one mind for a few seconds. Intrusions (the intrude
 * payload, a hit-triggered Mindlink relic) are enemies linked for a moment against their will: their bearer sees them
 * and what they're going for.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MindlinkService {
    private MindlinkService() {}

    public static final String TAG = "RelicMindlink";
    static final int MIND_RGB = MindlinkPanel.MIND_RGB;
    static final DustParticleOptions THOUGHT_DUST = new DustParticleOptions(new Vector3f(0.75f, 0.55f, 1f), 1.2f);
    /** Monsters this near a sight-linked mind are seen. */
    static final double SIGHT_RADIUS = 16;
    /** Shared pain (the motif) reaches intruded enemies this near the one hit, and passes on this share. */
    static final double SHARED_PAIN_RADIUS = 8, SHARED_PAIN_SHARE = 0.35;
    /** A warning about the same mind at most this often. */
    static final int WARN_GAP = 60;

    /** One player's Mindlink relic as it stood at the last look. */
    record Live(UUID owner, long seed, MindlinkSpec spec, Web web, List<LivingEntity> near) {
        @Nullable
        Web.Link link(LivingEntity e) {
            int i = web.indexOf(e.getUUID().toString());
            return i < 0 ? null : web.links().get(i);
        }
    }

    record Intrusion(UUID owner, long until, boolean sharedPain) {}

    private static final Map<UUID, List<Live>> LIVE = new ConcurrentHashMap<>();
    /** A linked mind to the webs it's in. */
    private static final Map<UUID, List<Live>> MEMBERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ONE_MIND = new ConcurrentHashMap<>();
    private static final Map<UUID, Intrusion> INTRUDED = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> WARNED = new ConcurrentHashMap<>();
    /** Polish P10: who each Mythic bearer has held under the crosshair, and since when (for the link/cut dwell). */
    record Aim(UUID target, long since) {}
    private static final Map<UUID, Aim> AIM = new ConcurrentHashMap<>();
    /** While a shared blow is dealt (so it isn't shared again). */
    private static boolean sharing;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            boolean oneMind = MindlinkSpec.of(rite).oneMind();
            return MindlinkRite.actions(linkable(player, linkTarget(player, oneMind)), oneMind);
        }

        @Override
        @Nullable
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (MindlinkRite.LINK.equals(action)) {
                LivingEntity aimed = Allies.lookedAt(player);
                Web web = read(ThrallService.relicStack(player, genome.seed()));
                MindlinkSpec spec = MindlinkSpec.of(rite);
                if (aimed != null && !web.has(aimed.getUUID().toString()) && web.size() >= spec.links()) {
                    return Component.translatable("message.relicforge.mindlink.full");
                }
                return null;
            }
            if ((MindlinkRite.THOUGHT.equals(action) || MindlinkRite.ONE_MIND.equals(action)) && nearCount(player, genome.seed()) == 0) {
                return Component.translatable("message.relicforge.mindlink.alone");
            }
            return null;
        }

        /** A hit-triggered Mindlink relic intrudes on what it hit. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (trigger.equals(Rite.HIT)) intrude(ctx, subject, MindlinkSpec.of(rite).intrudeTicks());
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            MindlinkSpec spec = MindlinkSpec.of(rite);
            Set<String> near = new HashSet<>();
            Live l = live(player.getUUID(), genome.seed());
            if (l != null) for (LivingEntity e : l.near()) near.add(e.getUUID().toString());
            return MindlinkPanel.page(read(stack).fitted(spec.links()), spec, near);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Web web = read(stack).fitted(MindlinkSpec.of(rite).links());
            Web after = MindlinkPanel.apply(web, action);
            if (!after.equals(web)) save(player, stack, after);
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    public static Web read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Web.EMPTY : Web.fromJson(tag.getString(TAG));
    }

    static void save(Player p, ItemStack stack, Web web) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG, web.toJson());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    @Nullable
    static Live live(UUID owner, long seed) {
        for (Live l : LIVE.getOrDefault(owner, List.of())) if (l.seed() == seed) return l;
        return null;
    }

    static int nearCount(ServerPlayer p, long seed) {
        Live l = live(p.getUUID(), seed);
        return l == null ? 0 : l.near().size();
    }

    /** Whether {@code p} may link {@code e}: an ally of theirs, and among players only a Crew-mate. */
    static boolean linkable(ServerPlayer p, @Nullable LivingEntity e) {
        if (e == null || e == p || !e.isAlive() || e instanceof ArmorStand) return false;
        if (e instanceof Player) return Crews.same(p, e);
        return Allies.of(p, e);
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        MindlinkSpec spec = MindlinkSpec.of(rite);
        String action = PressBindings.taken(p, ctx.genome());
        if (MindlinkRite.LINK.equals(action)) {
            LivingEntity e = linkTarget(p, spec.oneMind());
            if (!linkable(p, e)) return;
            Web web = read(stack).fitted(spec.links());
            String id = e.getUUID().toString();
            boolean cut = web.has(id);
            Web after = cut ? web.unlinked(id) : web.linked(Web.Link.fresh(id, e.getName().getString(), kindOf(e)), spec.links());
            if (after == web) return;
            save(p, stack, after);
            refresh(p);
            if (!cut) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/mindlink");
            ctx.level().sendParticles(THOUGHT_DUST, e.getX(), e.getY() + e.getBbHeight() * 0.7, e.getZ(), 14, 0.3, 0.4, 0.3, 0);
            p.playNotifySound(cut ? CornerstoneSounds.MINDLINK.end() : CornerstoneSounds.MINDLINK.cast(), SoundSource.PLAYERS, 0.9f, cut ? 0.7f : 1.3f);
            if (e instanceof ServerPlayer mate) mate.playNotifySound(CornerstoneSounds.MINDLINK.cast(), SoundSource.PLAYERS, 0.7f, cut ? 0.7f : 1.3f);
            return;
        }
        Live l = live(p.getUUID(), ctx.genome().seed());
        if (l == null || l.near().isEmpty()) return;
        if (MindlinkRite.ONE_MIND.equals(action)) {
            oneMind(p, l, spec);
            return;
        }
        thought(ctx, p, l);
    }

    /** A thought: linked creatures go for the aimed foe, linked players see where you look. */
    static void thought(CastContext ctx, ServerPlayer p, Live l) {
        LivingEntity aimed = RuleFacts.aimed(ctx);
        Vec3 at = aimed != null ? aimed.position().add(0, aimed.getBbHeight() * 0.6, 0)
                : Targeting.blockEnd(ctx, p.getEyePosition(), p.getLookAngle(), 48);
        boolean foe = aimed != null && Allies.foe(p, aimed);
        List<ServerPlayer> hear = new ArrayList<>();
        hear.add(p);
        for (LivingEntity e : l.near()) {
            if (e instanceof ServerPlayer mate) hear.add(mate);
            else if (foe && e instanceof Mob m) m.setTarget(aimed);
        }
        for (ServerPlayer h : hear) {
            h.serverLevel().sendParticles(h, THOUGHT_DUST, true, at.x, at.y, at.z, 24, 0.35, 0.35, 0.35, 0);
            h.playNotifySound(CornerstoneSounds.MINDLINK.pulse(), SoundSource.PLAYERS, 0.8f, h == p ? 1.4f : 1.1f);
            if (aimed != null && h != p) Illusions.mark(h, List.of(aimed), 100, MIND_RGB);
        }
    }

    static void oneMind(ServerPlayer p, Live l, MindlinkSpec spec) {
        ONE_MIND.put(p.getUUID(), p.level().getGameTime() + spec.oneMindTicks());
        Component title = Component.translatable("message.relicforge.mindlink.one_mind");
        Juice.banner(p, title, null, MIND_RGB, "ready");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/mindlink_mythic");
        for (LivingEntity e : l.near()) {
            if (e instanceof ServerPlayer mate) Juice.banner(mate, title, null, MIND_RGB, "ready");
            ((ServerLevel) e.level()).sendParticles(THOUGHT_DUST, e.getX(), e.getY() + e.getBbHeight() * 0.8, e.getZ(), 18, 0.4, 0.4, 0.4, 0);
        }
    }

    static boolean oneMindUp(UUID owner, long now) {
        Long until = ONE_MIND.get(owner);
        return until != null && until > now;
    }

    // --- intrusions ------------------------------------------------------------------------------------------

    /** The intrude payload: what it hit is linked to its caster for a moment. */
    public static void intrude(CastContext ctx, LivingEntity target, EffectSpec e) {
        intrude(ctx, target, (int) Math.round(20 * e.num("seconds", MindlinkRite.INTRUDE_SECONDS)));
    }

    static void intrude(CastContext ctx, LivingEntity target, int ticks) {
        if (!(ctx.caster() instanceof ServerPlayer p) || !target.isAlive() || !Allies.foe(p, target)) return;
        boolean pain = ctx.genome().activeMotifs().contains(MindlinkRite.SHARED_PAIN);
        INTRUDED.put(target.getUUID(), new Intrusion(p.getUUID(), ctx.level().getGameTime() + ticks, pain));
        Illusions.mark(p, List.of(target), ticks, MIND_RGB);
        ctx.level().sendParticles(THOUGHT_DUST, target.getX(), target.getEyeY(), target.getZ(), 10, 0.25, 0.2, 0.25, 0);
    }

    /**
     * The ally a sneak-cast would link or cut. With one mind on the relic (Mythic) that same sneak-cast is the one mind, so
     * a mind must have stayed under the crosshair for {@link MindlinkRite#LINK_DWELL_TICKS} first: an ally crossing your
     * aim in a group fight is never cut by accident.
     */
    @Nullable
    static LivingEntity linkTarget(ServerPlayer p, boolean oneMind) {
        LivingEntity e = Allies.lookedAt(p);
        if (e == null || !oneMind) return e;
        Aim a = AIM.get(p.getUUID());
        return a != null && a.target().equals(e.getUUID()) && p.level().getGameTime() - a.since() >= MindlinkRite.LINK_DWELL_TICKS ? e : null;
    }

    /** Every other tick: what each Mythic bearer holds under the crosshair. */
    static void aims(MinecraftServer server, long now) {
        for (List<Live> ls : LIVE.values()) {
            if (ls.isEmpty() || ls.stream().noneMatch(l -> l.spec().oneMind())) continue;
            UUID owner = ls.get(0).owner();
            ServerPlayer p = server.getPlayerList().getPlayer(owner);
            LivingEntity e = p == null ? null : Allies.lookedAt(p);
            if (e == null) {
                AIM.remove(owner);
                continue;
            }
            Aim a = AIM.get(owner);
            if (a == null || !a.target().equals(e.getUUID())) AIM.put(owner, new Aim(e.getUUID(), now));
        }
    }

    // --- the web at work -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        if (now % 2 == 0) aims(server, now);
        if (now % 10 == 0) intrusions(server, now);
        if (now % 10 == 5) oneMindOrders(server, now);
        if (now % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) refresh(p);
        rebuildMembers();
        for (List<Live> ls : LIVE.values()) {
            for (Live l : ls) {
                ServerPlayer p = server.getPlayerList().getPlayer(l.owner());
                if (p == null) continue;
                if (l.spec().sight()) sight(p, l);
                if (now % 100 == 0) strength(p, l);
                if (now % 1200 == 0 && !l.near().isEmpty()) grow(p, l);
            }
        }
        ONE_MIND.values().removeIf(t -> t <= now);
        WARNED.values().removeIf(t -> t <= now);
    }

    /** Looks up {@code p}'s Mindlink relics and who of each web is near. */
    static void refresh(ServerPlayer p) {
        List<Live> out = new ArrayList<>();
        for (RelicGenome g : SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(MindlinkRite.ID) || !rite.trigger().equals(Rite.CAST)) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            MindlinkSpec spec = MindlinkSpec.of(rite);
            Web web = read(stack).fitted(spec.links());
            List<LivingEntity> near = new ArrayList<>();
            for (Web.Link k : web.links()) {
                LivingEntity e = resolve(p, k.id());
                if (e != null && e.isAlive() && e.level() == p.level() && e.distanceTo(p) <= spec.range()) near.add(e);
            }
            out.add(new Live(p.getUUID(), g.seed(), spec, web, near));
        }
        if (out.isEmpty()) LIVE.remove(p.getUUID());
        else LIVE.put(p.getUUID(), out);
    }

    @Nullable
    static LivingEntity resolve(ServerPlayer p, String id) {
        UUID u;
        try {
            u = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
        ServerPlayer mate = p.server.getPlayerList().getPlayer(u);
        if (mate != null) return mate;
        Entity e = p.serverLevel().getEntity(u);
        return e instanceof LivingEntity le ? le : null;
    }

    static void rebuildMembers() {
        MEMBERS.clear();
        for (List<Live> ls : LIVE.values()) {
            for (Live l : ls) {
                MEMBERS.computeIfAbsent(l.owner(), k -> new ArrayList<>()).add(l);
                for (LivingEntity e : l.near()) MEMBERS.computeIfAbsent(e.getUUID(), k -> new ArrayList<>()).add(l);
            }
        }
    }

    static void sight(ServerPlayer p, Live l) {
        List<LivingEntity> seen = new ArrayList<>();
        for (LivingEntity e : l.near()) {
            Web.Link k = l.link(e);
            if (k == null || !k.sight()) continue;
            seen.addAll(monstersNear(e, p));
            if (e instanceof ServerPlayer mate) Illusions.mark(mate, monstersNear(p, mate), 30, MIND_RGB);
        }
        if (!seen.isEmpty()) Illusions.mark(p, seen, 30, MIND_RGB);
    }

    private static List<LivingEntity> monstersNear(LivingEntity around, ServerPlayer viewer) {
        return around.level().getEntitiesOfClass(LivingEntity.class, around.getBoundingBox().inflate(SIGHT_RADIUS),
                m -> m instanceof Enemy && m.isAlive() && m != viewer && !Targeting.disguised(m));
    }

    /** Buffs pass along the strength links: the bearer's to each link a level weaker, a linked player's to the bearer. */
    static void strength(ServerPlayer p, Live l) {
        for (LivingEntity e : l.near()) {
            Web.Link k = l.link(e);
            if (k == null || !k.strength()) continue;
            share(p, e, k.strengthShare());
            if (e instanceof ServerPlayer mate) share(mate, p, k.strengthShare());
        }
    }

    private static void share(LivingEntity from, LivingEntity to, double strength) {
        int ticks = (int) Math.round(120 * strength) + 20;
        for (MobEffectInstance fx : List.copyOf(from.getActiveEffects())) {
            if (fx.getEffect().getCategory() != MobEffectCategory.BENEFICIAL || fx.isInfiniteDuration() && fx.isAmbient()) continue;
            int amp = Math.max(0, fx.getAmplifier() - 1);
            MobEffectInstance have = to.getEffect(fx.getEffect());
            if (have != null && (have.getAmplifier() > amp || have.getDuration() > ticks)) continue;
            to.addEffect(new MobEffectInstance(fx.getEffect(), fx.isInfiniteDuration() ? ticks : Math.min(ticks, fx.getDuration()), amp, true, false, true));
        }
    }

    static void grow(ServerPlayer p, Live l) {
        ItemStack stack = ThrallService.relicStack(p, l.seed());
        if (stack.isEmpty()) return;
        Set<String> ids = new HashSet<>();
        for (LivingEntity e : l.near()) ids.add(e.getUUID().toString());
        Web web = read(stack).fitted(l.spec().links());
        Web after = web.held(ids, 1200);
        if (!after.equals(web)) save(p, stack, after);
    }

    static void intrusions(MinecraftServer server, long now) {
        INTRUDED.entrySet().removeIf(en -> en.getValue().until() <= now);
        for (Map.Entry<UUID, Intrusion> en : INTRUDED.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(en.getValue().owner());
            if (p == null) continue;
            Entity e = p.serverLevel().getEntity(en.getKey());
            if (!(e instanceof Mob m) || !m.isAlive()) continue;
            // Its intent: a faint thread from its eyes to what it's going for, shown to its intruder alone.
            LivingEntity goal = m.getTarget();
            if (goal == null || goal.level() != m.level()) continue;
            Vec3 a = m.getEyePosition(), b = goal.position().add(0, goal.getBbHeight() * 0.5, 0);
            int n = (int) Math.min(24, a.distanceTo(b) * 2);
            for (int i = 1; i <= n; i++) {
                Vec3 at = a.lerp(b, i / (double) (n + 1));
                p.serverLevel().sendParticles(p, THOUGHT_DUST, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
    }

    /** While one mind holds, linked creatures fight what their bearer fights. */
    static void oneMindOrders(MinecraftServer server, long now) {
        for (UUID owner : ONE_MIND.keySet()) {
            if (!oneMindUp(owner, now)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(owner);
            if (p == null) continue;
            LivingEntity foe = p.getLastHurtMob();
            if (foe == null || !foe.isAlive() || foe.level() != p.level() || !Allies.foe(p, foe)) continue;
            for (Live l : LIVE.getOrDefault(owner, List.of())) {
                for (LivingEntity e : l.near()) if (e instanceof Mob m && m.getTarget() != foe) m.setTarget(foe);
            }
        }
    }

    // --- blows -----------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (sharing || event.getEntity().level().isClientSide()) return;
        LivingEntity victim = event.getEntity();
        long now = victim.level().getGameTime();
        Entity by = event.getSource().getEntity();

        // One mind: every mind in it hits harder.
        if (by instanceof LivingEntity attacker) {
            for (Live l : MEMBERS.getOrDefault(attacker.getUUID(), List.of())) {
                if (oneMindUp(l.owner(), now)) {
                    event.setAmount(event.getAmount() * (float) (1 + l.spec().oneMindBonus()));
                    break;
                }
            }
            sharedPain(victim, attacker, event.getAmount(), now);
        }

        List<Live> webs = MEMBERS.getOrDefault(victim.getUUID(), List.of());
        if (webs.isEmpty() || event.getAmount() <= 0) return;
        Live l = webs.get(0);
        ServerPlayer owner = victim.getServer() == null ? null : victim.getServer().getPlayerList().getPlayer(l.owner());
        if (owner == null) return;
        if (by instanceof LivingEntity attacker && attacker != owner) warn(owner, l, victim, attacker, now);

        List<LivingEntity> others = new ArrayList<>();
        if (victim != owner) others.add(owner);
        boolean one = oneMindUp(l.owner(), now);
        for (LivingEntity e : l.near()) {
            if (e == victim) continue;
            Web.Link k = l.link(e);
            if (one || k != null && k.pain()) others.add(e);
        }
        others.removeIf(e -> !e.isAlive() || e.level() != victim.level() || e.getHealth() <= 2);
        if (others.isEmpty()) return;
        double share;
        if (one) {
            share = others.size() / (double) (others.size() + 1);
        } else {
            Web.Link vk = l.link(victim);
            if (victim != owner && (vk == null || !vk.pain())) return;
            share = l.spec().pain() * (vk == null ? 1 : vk.strengthShare());
        }
        float moved = (float) (event.getAmount() * share);
        float each = moved / others.size();
        float dealt = 0;
        sharing = true;
        try {
            for (LivingEntity e : others) {
                float take = Math.min(each, e.getHealth() - 1);
                if (take <= 0) continue;
                e.invulnerableTime = 0;
                if (e.hurt(victim.damageSources().magic(), take)) dealt += take;
            }
        } finally {
            sharing = false;
        }
        event.setAmount(Math.max(0, event.getAmount() - dealt));
    }

    /** A linked mind is hurt: its bearer (and linked players) hear it and see what did it. */
    static void warn(ServerPlayer owner, Live l, LivingEntity victim, LivingEntity attacker, long now) {
        Long last = WARNED.get(victim.getUUID());
        if (last != null && last > now) return;
        WARNED.put(victim.getUUID(), now + WARN_GAP);
        List<ServerPlayer> hear = new ArrayList<>();
        if (victim != owner) hear.add(owner);
        for (LivingEntity e : l.near()) if (e instanceof ServerPlayer mate && mate != victim) hear.add(mate);
        for (ServerPlayer h : hear) {
            h.playNotifySound(CornerstoneSounds.MINDLINK.pulse(), SoundSource.PLAYERS, 0.9f, 0.6f);
            Illusions.mark(h, List.of(attacker), 60, MIND_RGB);
        }
    }

    /** The shared_pain motif: a hit on an intruded enemy passes to the others intruded near it. */
    static void sharedPain(LivingEntity victim, LivingEntity attacker, float amount, long now) {
        Intrusion in = INTRUDED.get(victim.getUUID());
        if (in == null || !in.sharedPain() || in.until() <= now || !in.owner().equals(attacker.getUUID()) || amount <= 0) return;
        List<LivingEntity> others = victim.level().getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(SHARED_PAIN_RADIUS), e -> {
            if (e == victim || !e.isAlive()) return false;
            Intrusion o = INTRUDED.get(e.getUUID());
            return o != null && o.owner().equals(in.owner()) && o.until() > now;
        });
        if (others.isEmpty()) return;
        sharing = true;
        try {
            for (LivingEntity e : others) {
                e.invulnerableTime = 0;
                e.hurt(victim.damageSources().indirectMagic(attacker, attacker), amount * (float) SHARED_PAIN_SHARE);
                ((ServerLevel) e.level()).sendParticles(THOUGHT_DUST, e.getX(), e.getEyeY(), e.getZ(), 6, 0.2, 0.2, 0.2, 0);
            }
        } finally {
            sharing = false;
        }
    }

    // --- housekeeping ----------------------------------------------------------------------------------------

    /** A linked creature died: it leaves every web it was in. Players stay linked through death. */
    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        INTRUDED.remove(dead.getUUID());
        if (dead instanceof Player || dead.level().isClientSide()) return;
        List<Live> webs = MEMBERS.remove(dead.getUUID());
        if (webs == null || dead.getServer() == null) return;
        for (Live l : webs) {
            ServerPlayer p = dead.getServer().getPlayerList().getPlayer(l.owner());
            if (p == null) continue;
            ItemStack stack = ThrallService.relicStack(p, l.seed());
            Web web = read(stack);
            Web after = web.unlinked(dead.getUUID().toString());
            if (after != web) {
                save(p, stack, after);
                p.playNotifySound(CornerstoneSounds.MINDLINK.end(), SoundSource.PLAYERS, 1f, 0.5f);
            }
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LIVE.remove(id);
        ONE_MIND.remove(id);
        AIM.remove(id);
        INTRUDED.values().removeIf(i -> i.owner().equals(id));
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        LIVE.clear();
        MEMBERS.clear();
        ONE_MIND.clear();
        AIM.clear();
        INTRUDED.clear();
        WARNED.clear();
    }

    private static String kindOf(Entity e) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return key == null ? "" : key.toString();
    }
}
