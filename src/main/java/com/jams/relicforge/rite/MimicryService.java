package com.jams.relicforge.rite;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.mimicry.Library;
import com.jams.relicforge.core.mimicry.LibraryPanel;
import com.jams.relicforge.core.mimicry.MimicryRules;
import com.jams.relicforge.core.mimicry.MimicrySpec;
import com.jams.relicforge.core.mimicry.MoveBook;
import com.jams.relicforge.core.mimicry.Technique;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.rank.RankTraits;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.MimicryRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.role.Roles;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mimicry in the world (rf443): the Minecraft half of {@link MimicryRite}. It watches for moves (vanilla creatures'
 * shots, blasts, strikes and blinks through Forge events; Facsimile, Hegemon, Leviathan and Department Head moves and
 * every relic cast through calls from their own code), counts sightings for each player who has a Mimicry relic
 * equipped and is looking, files a copy into the relic's library once seen often enough, and casts copies.
 *
 * <p>Sightings and {@code read} marks are in memory (a restart forgets half-learned moves); the library is on the
 * relic stack ({@link #LIBRARY}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MimicryService {
    private MimicryService() {}

    /** On the relic stack: the library as JSON (core.mimicry.Library). */
    public static final String LIBRARY = "RelicMimicry";

    /** How far away anyone is checked for when a move is made. */
    private static final double WATCH_RADIUS = 40;
    /** The same move from the same creature counts once in this long, ticks (a guardian's beam hits every tick). */
    private static final int SIGHTING_GAP = 40;
    /** Looking means within about 30 degrees of the eye line. */
    private static final double LOOK_DOT = 0.86;

    private record Seen(Technique technique, int count, int needed, long last) {}

    /** Per player: "relic seed|technique id" to what's been seen of it so far. */
    private static final Map<UUID, Map<String, Seen>> SEEN = new ConcurrentHashMap<>();
    /** Per player: "creature uuid|technique id" to when it last counted (the sighting gap). */
    private static final Map<UUID, Map<String, Long>> LAST_SIGHTING = new ConcurrentHashMap<>();
    /** Creatures a {@code read} payload hit, to the tick the mark fades. */
    private static final Map<UUID, Long> READ = new ConcurrentHashMap<>();
    /** Each creature's last move, for a Mythic library's instant copy on a kill. */
    private static final Map<UUID, LastMove> LAST_MOVE = new ConcurrentHashMap<>();

    private record LastMove(Technique technique, long at) {}

    /** Whether each player had a Mimicry relic equipped when last checked (a cheap gate on every move made). */
    private static final Map<UUID, Long> WATCHERS = new ConcurrentHashMap<>();

    // --- the rite --------------------------------------------------------------------------------

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) {
                boolean next = MimicryRite.NEXT.equals(com.jams.relicforge.cast.PressBindings.taken(p, ctx.genome()));
                fireCopy(p, ctx.genome(), rite, ctx.intensity(), next);
            }
            return Targeting.Hit.none();
        }

        /** Nothing readied, or the copy's delivery gone: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            boolean step = MimicryRite.NEXT.equals(action);
            Library lib = library(ThrallService.relicStack(player, genome.seed()));
            Technique t = (step ? lib.advance() : lib).current();
            if (t == null) return Component.translatable(lib.isEmpty() ? "message.relicforge.mimicry.empty" : "message.relicforge.mimicry.none_ready");
            // Stepping onto a lost copy still steps on (the cast does that), so the next one can be reached.
            if (!step && RelicContent.pool().get(AxisType.DELIVERY, t.delivery()).isEmpty()) {
                return Component.translatable("message.relicforge.mimicry.lost", component(t.label()));
            }
            return null;
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return MimicryRite.actions(library(ThrallService.relicStack(player, genome.seed())).readiedIds().size());
        }

        /** A bound relic's hit: the current copy answers, at whatever it hit. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!Rite.HIT.equals(trigger) || !(ctx.caster() instanceof ServerPlayer p)) return;
            Vec3 at = subject.getBoundingBox().getCenter();
            fireCopy(p, ctx.genome(), rite, ctx.intensity(), false, at.subtract(p.getEyePosition()).normalize());
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            MimicrySpec spec = MimicrySpec.of(rite);
            List<LibraryPanel.Learning> learning = new ArrayList<>();
            String prefix = genome.seed() + "|";
            for (Map.Entry<String, Seen> e : SEEN.getOrDefault(player.getUUID(), Map.of()).entrySet()) {
                if (!e.getKey().startsWith(prefix)) continue;
                Seen s = e.getValue();
                learning.add(new LibraryPanel.Learning(s.technique().label(), s.count(), s.needed()));
            }
            return LibraryPanel.page(library(stack), spec, learning, view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Library lib = library(stack);
            Library next = LibraryPanel.apply(lib, MimicrySpec.of(rite), action, view);
            if (next.equals(lib)) return;
            if (next.fusedCount() > lib.fusedCount()) {
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/mimicry_mythic");
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_PREPARE_MIRROR,
                        SoundSource.PLAYERS, 1.0f, 0.8f);
            }
            setLibrary(stack, next);
        }
    };

    // --- the library on the stack ----------------------------------------------------------------

    public static Library library(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(LIBRARY) ? Library.EMPTY : Library.fromJson(tag.getString(LIBRARY));
    }

    public static void setLibrary(ItemStack stack, Library lib) {
        if (stack.isEmpty()) return;
        if (lib.isEmpty()) stack.removeTagKey(LIBRARY);
        else stack.getOrCreateTag().putString(LIBRARY, lib.toJson());
    }

    // --- casting a copy --------------------------------------------------------------------------

    private static void fireCopy(ServerPlayer p, RelicGenome mimic, Rite rite, double intensity, boolean step) {
        fireCopy(p, mimic, rite, intensity, step, null);
    }

    /** Fires the library's current copy (stepping on first for a sneak-cast) as the mimic relic, then practises it. */
    private static void fireCopy(ServerPlayer p, RelicGenome mimic, Rite rite, double intensity, boolean step, @Nullable Vec3 aim) {
        ItemStack stack = ThrallService.relicStack(p, mimic.seed());
        Library lib = library(stack);
        if (step) lib = lib.advance();
        Technique t = lib.current();
        if (t == null || RelicContent.pool().get(AxisType.DELIVERY, t.delivery()).isEmpty()) {
            if (aim != null) return; // a hit with nothing to answer with just doesn't
            // Nothing readied (or a datapack took the copy's delivery away): say so. A press is refused before it's paid
            // for (the handler's refusal); only a step onto a lost copy gets here, and its press needn't wait.
            com.jams.relicforge.juice.Juice.refused(p, t == null
                    ? Component.translatable(lib.isEmpty() ? "message.relicforge.mimicry.empty" : "message.relicforge.mimicry.none_ready")
                    : Component.translatable("message.relicforge.mimicry.lost", component(t.label())));
            if (step) {
                setLibrary(stack, lib);
                SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
                com.jams.relicforge.effect.RelicScheduler.later(1, () -> SpatialCore.get(p).ifPresent(core -> {
                    for (int i = 0; i < SpatialCore.SEATS; i++) {
                        RelicGenome g = core.genome(i);
                        if (g != null && g.seed() == mimic.seed()) core.setCooldown(i, 0);
                    }
                    core.markStateDirty();
                }));
            }
            return;
        }
        MimicrySpec spec = MimicrySpec.of(rite);
        boolean perfect = mimic.activeModifiers().contains("perfect_copy");
        boolean counterfeit = mimic.activeMotifs().contains("counterfeit");
        RelicGenome copy = genomeOf(mimic, t, counterfeit);
        CastProfile profile = CastProfile.of(copy, RelicContent.pool(), CastContext.book(p));
        CastContext c = CastContext.of(p, copy, profile, intensity * MimicryRules.power(spec, t, perfect, counterfeit), false, 0);
        EffectRunner.fire(aim == null ? c : c.aimed(aim));
        // Read again: the copy may have killed something and a Mythic library copied its move meanwhile.
        setLibrary(stack, library(stack).withNext(lib.next()).practised(t.id()));
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        p.displayClientMessage(Component.translatable("message.relicforge.mimicry.cast", component(t.label()),
                Math.min(MimicryRules.MASTERY_MAX, t.mastery() + 1), MimicryRules.MASTERY_MAX).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        // A copy of a slow move keeps its own wait: after the cast sets the mimic's cooldown, it is raised to the copy's.
        int wait = profile.cooldownTicks();
        if (aim == null) {
            com.jams.relicforge.effect.RelicScheduler.later(1, () -> SpatialCore.get(p).ifPresent(core -> {
                for (int i = 0; i < SpatialCore.SEATS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g != null && g.seed() == mimic.seed() && core.cooldown(i) < wait) {
                        core.setCooldown(i, wait);
                        core.markStateDirty();
                    }
                }
            }));
        }
    }

    /**
     * A copy as a relic of its own: its delivery, form, payloads and elements, at the mimic relic's rarity, level and
     * potency, with its modifiers. No motifs, signature or rank rides along (those are the mimic's own, once a cast).
     */
    public static RelicGenome genomeOf(RelicGenome mimic, Technique t, boolean counterfeit) {
        long seed = Seeds.combine(mimic.seed(), Seeds.ofString(t.id()));
        return new RelicGenome(seed, mimic.rarity(), mimic.level(), mimic.potency(), t.delivery(), t.form(), t.payloads(), List.of(),
                mimic.activeModifiers(), MimicryRules.elements(t, mimic.elements(), counterfeit), List.of(), List.of(), mimic.name(),
                Roles.DEFAULT, "", "", Signature.NONE, RankTraits.NONE);
    }

    // --- watching --------------------------------------------------------------------------------

    /** Whether a creature counts as a boss: its moves are trophies. */
    public static boolean boss(LivingEntity e) {
        var key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return e.getType().is(Tags.EntityTypes.BOSSES) || key != null && MoveBook.VANILLA_BOSSES.contains(key.toString())
                || e instanceof com.jams.relicforge.entity.DepartmentHead || e instanceof com.jams.relicforge.entity.BlightHegemon
                || e instanceof com.jams.relicforge.entity.Leviathan || e instanceof com.jams.relicforge.entity.BlightSovereign
                || e instanceof com.jams.relicforge.entity.MutantFacsimile;
    }

    private static String sourceOf(LivingEntity e) {
        return boss(e) ? Technique.BOSS : e instanceof Player ? Technique.PLAYER : Technique.MOB;
    }

    /** A vanilla creature made a move worth copying (or one that isn't: then nothing happens). */
    public static void witnessVanilla(LivingEntity actor, MoveBook.Event event) {
        if (actor instanceof Player || !anyWatcher(actor)) return;
        var key = ForgeRegistries.ENTITY_TYPES.getKey(actor.getType());
        if (key == null || !key.getNamespace().equals("minecraft")) return;
        MoveBook.Template t = MoveBook.vanilla(key.toString(), event);
        if (t == null) return;
        witness(actor, MoveBook.copy(t, "mob:" + key + "/" + event.name().toLowerCase(java.util.Locale.ROOT),
                actor.getType().getDescriptionId(), sourceOf(actor)));
    }

    /** A Facsimile started a kit move (entity.FacsimileCombat). */
    public static void witnessFacsimile(LivingEntity actor, String move) {
        // A thrall's moves aren't there to be learned: a necromancer would farm their own.
        if (actor instanceof com.jams.relicforge.entity.Facsimile f && (f.isThrall() || f.isMinion()) || !anyWatcher(actor)) return;
        MoveBook.Template t = MoveBook.facsimile(move);
        if (t != null) witness(actor, MoveBook.copy(t, "facsimile:" + move, actor.getType().getDescriptionId(), sourceOf(actor)));
    }

    /** A Blight Hegemon started a move (entity.BlightHegemon). */
    public static void witnessHegemon(LivingEntity actor, String move) {
        if (!anyWatcher(actor)) return;
        MoveBook.Template t = MoveBook.hegemon(move);
        if (t != null) witness(actor, MoveBook.copy(t, "hegemon:" + move, actor.getType().getDescriptionId(), Technique.BOSS));
    }

    /** The Leviathan started a move (entity.Leviathan). */
    public static void witnessLeviathan(LivingEntity actor, String move) {
        if (!anyWatcher(actor)) return;
        MoveBook.Template t = MoveBook.leviathan(move);
        if (t != null) witness(actor, MoveBook.copy(t, "leviathan:" + move, "mimicry.relicforge.who.leviathan", Technique.BOSS));
    }

    /** A Department Head started a room move (entity.DepartmentHead), on its level {@code level} as role {@code role}. */
    public static void witnessHead(LivingEntity actor, String level, String role, String move) {
        if (!anyWatcher(actor)) return;
        MoveBook.Template t = MoveBook.head(level, move, MimicryService::castableDelivery,
                id -> RelicContent.pool().get(AxisType.PAYLOAD, id).isPresent() && !MimicryRules.UNCOPYABLE_PAYLOADS.contains(id));
        witness(actor, MoveBook.copy(t, "head:" + level + "/" + move, "mimicry.relicforge.who." + role, Technique.BOSS));
    }

    /** A relic was cast (cast.EffectRunner): its owner's watchers may copy the cast, if it isn't a rite's. */
    public static void castSeen(CastContext ctx) {
        if (ctx.sustained() || ctx.echo() || ctx.depth() > 0 || ctx.fromAfar() || !anyWatcher(ctx.caster())) return;
        RelicGenome g = ctx.genome();
        if (!g.hasDelivery() || !castableDelivery(g.delivery())) return;
        witness(ctx.caster(), MoveBook.relic(g.seed(), g.name(), sourceOf(ctx.caster()), g.delivery(), g.form(), g.payloads(), g.elements()));
    }

    /** A delivery a copy may cast: a real, instant one, not a rite's or a set piece's (those are their relic's own). */
    static boolean castableDelivery(String id) {
        Set<String> tags = RelicContent.pool().get(AxisType.DELIVERY, id).map(AxisEntry::provides).orElse(null);
        return tags != null && !tags.contains("rite_cast") && !tags.contains("set_piece") && !tags.contains("channel") && !tags.contains("toggle");
    }

    /** The {@code read} payload hit {@code target}: for a while, every sighting of it counts several times. */
    public static void read(CastContext ctx, LivingEntity target) {
        if (!(ctx.caster() instanceof ServerPlayer) || target == ctx.caster()) return;
        READ.put(target.getUUID(), ctx.level().getGameTime() + MimicryRules.READ_TICKS);
        Vec3 c = target.getBoundingBox().getCenter();
        ctx.level().sendParticles(ParticleTypes.ENCHANT, c.x, c.y + target.getBbHeight() * 0.4, c.z, 18, 0.4, 0.5, 0.4, 0.6);
        ctx.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    /** Cheap gate: is any player who could be watching near {@code actor}? */
    private static boolean anyWatcher(LivingEntity actor) {
        if (!(actor.level() instanceof ServerLevel sl) || WATCHERS.isEmpty()) return false;
        for (ServerPlayer p : sl.players()) {
            if (p != actor && WATCHERS.containsKey(p.getUUID()) && p.distanceToSqr(actor) <= WATCH_RADIUS * WATCH_RADIUS) return true;
        }
        return false;
    }

    /** {@code actor} made the move {@code t}: everyone near with a Mimicry relic who is looking at it sees it. */
    public static void witness(LivingEntity actor, Technique t) {
        if (!(actor.level() instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        LAST_MOVE.put(actor.getUUID(), new LastMove(t, now));
        boolean read = READ.getOrDefault(actor.getUUID(), 0L) > now;
        for (ServerPlayer p : sl.players()) {
            if (p == actor || !WATCHERS.containsKey(p.getUUID()) || p.isSpectator()) continue;
            double d2 = p.distanceToSqr(actor);
            if (d2 > WATCH_RADIUS * WATCH_RADIUS || !looking(p, actor)) continue;
            // One sighting of this move from this creature per gap, whatever it hits with it.
            Map<String, Long> gaps = LAST_SIGHTING.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
            String gapKey = actor.getUUID() + "|" + t.id();
            Long last = gaps.get(gapKey);
            if (last != null && now - last < SIGHTING_GAP) continue;
            gaps.put(gapKey, now);
            for (RelicGenome g : SignatureService.equipped(p)) {
                Rite rite = g.signature().rite();
                if (!rite.kind().equals(MimicryRite.ID)) continue;
                MimicrySpec spec = MimicrySpec.of(rite);
                if (d2 > spec.range() * spec.range()) continue;
                if (!MimicryRules.canCopy(spec, t.source())) {
                    if (t.trophy() || Technique.PLAYER.equals(t.source())) {
                        p.displayClientMessage(Component.translatable("message.relicforge.mimicry.too_great").withStyle(ChatFormatting.DARK_GRAY), true);
                    }
                    continue;
                }
                see(p, g, spec, t, read ? MimicryRules.READ_WEIGHT : 1, actor, now);
            }
        }
    }

    /** One sighting (or several, for a read creature) of {@code t} by {@code p}'s Mimicry relic {@code g}. */
    private static void see(ServerPlayer p, RelicGenome g, MimicrySpec spec, Technique t, int weight, LivingEntity actor, long now) {
        ItemStack stack = ThrallService.relicStack(p, g.seed());
        if (stack.isEmpty()) return;
        Library lib = library(stack);
        if (lib.has(t.id())) {
            // Seen again: a little more mastery.
            setLibrary(stack, lib.practised(t.id()));
            SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
            return;
        }
        Map<String, Seen> seen = SEEN.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>());
        String key = g.seed() + "|" + t.id();
        int needed = MimicryRules.sightingsNeeded(spec, t.source(), g.activeModifiers().contains("perfect_copy"));
        Seen s = seen.get(key);
        int count = (s == null ? 0 : s.count()) + weight;
        if (count < needed) {
            seen.put(key, new Seen(t, count, needed, now));
            p.displayClientMessage(Component.translatable("message.relicforge.mimicry.seen", component(t.label()), count, needed)
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
            p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5f,
                    0.8f + 0.4f * count / needed);
            return;
        }
        seen.remove(key);
        learn(p, stack, spec, t, actor);
    }

    private static void learn(ServerPlayer p, ItemStack stack, MimicrySpec spec, Technique t, @Nullable LivingEntity from) {
        Library lib = library(stack);
        if (lib.has(t.id())) return;
        setLibrary(stack, lib.learn(t, spec));
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/mimicry");
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), t.trophy() ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.ILLUSIONER_MIRROR_MOVE,
                SoundSource.PLAYERS, t.trophy() ? 0.7f : 1.0f, 1.2f);
        // A thread of light from what it was copied from into your hand.
        if (from != null && from.isAlive()) {
            Vec3 a = from.getBoundingBox().getCenter(), b = p.getEyePosition().subtract(0, 0.4, 0);
            for (int i = 0; i <= 16; i++) {
                Vec3 q = a.lerp(b, i / 16.0);
                sl.sendParticles(p, ParticleTypes.ENCHANT, true, q.x, q.y, q.z, 2, 0.05, 0.05, 0.05, 0.2);
            }
        }
        if (t.trophy()) { // a boss's move, Mythic only: a milestone, as the other cornerstones' big moments are (rf442)
            com.jams.relicforge.juice.Juice.banner(p, Component.translatable("message.relicforge.mimicry.trophy", component(t.label())),
                    null, com.jams.relicforge.effect.Statuses.colour(com.jams.relicforge.item.RelicNbt.fromStack(stack).orElse(null)), "banner");
        }
        // P4: an ordinary copy is a line over the hotbar; a trophy has its banner, and neither goes to chat.
        else p.displayClientMessage(Component.translatable("message.relicforge.mimicry.learned", component(t.label()))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    private static boolean looking(ServerPlayer p, LivingEntity actor) {
        Vec3 eye = p.getEyePosition();
        Vec3 to = actor.getBoundingBox().getCenter().subtract(eye);
        double len = to.length();
        if (len < 1e-3) return true;
        return to.scale(1 / len).dot(p.getLookAngle()) >= LOOK_DOT && p.hasLineOfSight(actor);
    }

    // --- events ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || WATCHERS.isEmpty()) return;
        Entity e = event.getEntity();
        if (e instanceof Projectile proj && proj.getOwner() instanceof LivingEntity owner) witnessVanilla(owner, MoveBook.Event.SHOT);
        else if (e instanceof EvokerFangs fangs && fangs.getOwner() != null) witnessVanilla(fangs.getOwner(), MoveBook.Event.SHOT);
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Start event) {
        if (event.getLevel().isClientSide() || WATCHERS.isEmpty()) return;
        LivingEntity source = event.getExplosion().getIndirectSourceEntity();
        if (source != null) witnessVanilla(source, MoveBook.Event.BLAST);
    }

    @SubscribeEvent
    public static void onTeleport(EntityTeleportEvent.EnderEntity event) {
        if (!WATCHERS.isEmpty() && !event.getEntityLiving().level().isClientSide()) witnessVanilla(event.getEntityLiving(), MoveBook.Event.BLINK);
    }

    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        if (WATCHERS.isEmpty() || event.getEntity().level().isClientSide()) return;
        if (event.getSource().getEntity() instanceof LivingEntity attacker && event.getSource().getDirectEntity() == attacker) {
            witnessVanilla(attacker, MoveBook.Event.STRIKE);
        }
    }

    /** Mythic: a kill copies the last move the creature made, at once. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        LastMove last = LAST_MOVE.remove(dead.getUUID());
        READ.remove(dead.getUUID());
        if (last == null || !(event.getSource().getEntity() instanceof ServerPlayer killer) || killer == dead) return;
        for (RelicGenome g : SignatureService.equipped(killer)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(MimicryRite.ID)) continue;
            MimicrySpec spec = MimicrySpec.of(rite);
            if (!spec.fuse() || !MimicryRules.canCopy(spec, last.technique().source())) continue;
            ItemStack stack = ThrallService.relicStack(killer, g.seed());
            if (stack.isEmpty()) continue;
            Map<String, Seen> seen = SEEN.get(killer.getUUID());
            if (seen != null) seen.remove(g.seed() + "|" + last.technique().id());
            learn(killer, stack, spec, last.technique(), dead);
        }
    }

    /** Twice a second: who is watching; every half minute, stale sightings, marks and last moves are let go. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        int tick = event.getServer().getTickCount();
        if (tick % 10 == 0) {
            for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
                boolean has = false;
                for (RelicGenome g : SignatureService.equipped(p)) if (g.signature().rite().kind().equals(MimicryRite.ID)) has = true;
                if (has) WATCHERS.put(p.getUUID(), (long) tick);
                else WATCHERS.remove(p.getUUID());
            }
        }
        if (tick % 600 != 0) return;
        long now = event.getServer().overworld().getGameTime();
        LAST_MOVE.values().removeIf(m -> now - m.at() > 1200 || now < m.at());
        READ.values().removeIf(until -> until <= now);
        for (Map<String, Long> gaps : LAST_SIGHTING.values()) gaps.values().removeIf(t -> now - t > SIGHTING_GAP || now < t);
        // Half-learned moves fade after ten minutes unseen.
        for (Map<String, Seen> seen : SEEN.values()) seen.values().removeIf(s -> now - s.last() > 12000 || now < s.last());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        WATCHERS.remove(id);
        LAST_SIGHTING.remove(id);
        SEEN.remove(id);
    }

    /** Sightings, marks and last moves are in memory only: none outlive the server. */
    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        WATCHERS.clear();
        LAST_SIGHTING.clear();
        SEEN.clear();
        READ.clear();
        LAST_MOVE.clear();
    }

    // --- text ------------------------------------------------------------------------------------

    /** A panel text (core.ui.panel.Txt) as a chat component, as the panel screen draws it. */
    static MutableComponent component(Object text) {
        if (!(text instanceof Map<?, ?> m)) return Component.literal(String.valueOf(text));
        MutableComponent c;
        if (m.get("s") != null) {
            c = Component.literal(String.valueOf(m.get("s")));
        } else {
            List<Object> args = new ArrayList<>();
            if (m.get("a") instanceof List<?> as) {
                for (Object a : as) args.add(a instanceof Map<?, ?> ? component(a) : a instanceof Number n
                        ? com.jams.relicforge.core.ui.panel.Txt.number(n.doubleValue()) : String.valueOf(a));
            }
            c = Component.translatable(String.valueOf(m.get("k")), args.toArray());
        }
        if (m.get("c") instanceof Number n) c = c.withStyle(Style.EMPTY.withColor(TextColor.fromRgb(n.intValue())));
        return c;
    }
}
