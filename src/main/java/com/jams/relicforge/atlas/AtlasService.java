package com.jams.relicforge.atlas;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.atlas.AtlasMap;
import com.jams.relicforge.core.atlas.AtlasPanel;
import com.jams.relicforge.core.atlas.AtlasSpec;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.AtlasRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rank.Earthworks;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Atlas in play (cornerstone idea 24, core.rite.AtlasRite). The map is kept on the relic's stack (core.atlas.AtlasMap);
 * the regions it has charted with the world (AtlasCharts). While the relic is worn it charts the region round its
 * bearer every two seconds, and finds an ink where the world keeps one (inside a structure, the Backrooms, a Blight Hold
 * or the Annex). A cast gives the mark the pen rests on its order: a storm over it (its chunk held loaded while it rages),
 * a trap on it (which bites whatever hostile comes near while its owner is about), a fold onto it, or (Mythic) the land
 * round it levelled or raised, through Earthworks so claims hold and it grows back unless the relic keeps terrain.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AtlasService {
    private AtlasService() {}

    /** The stack tag holding the map. */
    public static final String TAG = "RelicAtlas";
    /** Holds a storm's chunk while it rages (let go by hand when it ends; never saved). */
    static final TicketType<ChunkPos> STORM_TICKET = TicketType.create("relicforge_atlas_storm", Comparator.comparingLong(ChunkPos::toLong));
    /** Charting and ink finding run this often (ticks), traps every {@link #TRAP_EVERY}. */
    static final int CHART_EVERY = 40, TRAP_EVERY = 10;
    /** Landing a fold looks this far round the mark for room to stand. */
    static final int LANDING_REACH = 4;
    /** Redrawn land waits this long (ticks) before it grows back as it was. */
    static final int REDRAW_LASTS = 1200;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            if (AtlasRite.ORDER.equals(action)) order(p, ctx, rite);
            else ink(p, ctx.genome(), rite);
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            AtlasSpec spec = AtlasSpec.of(rite);
            AtlasMap map = map(stack);
            if (!AtlasRite.ORDER.equals(action)) {
                return map.marks().size() >= spec.capacity(map.charted()) ? Component.translatable("message.relicforge.atlas.full") : null;
            }
            String creature = map.selectedCreature();
            if (creature != null) {
                if (charted(player, creature) == null) return Component.translatable("message.relicforge.atlas.lost");
                if (!AtlasRite.orderFits(spec, map.order(), true)) return Component.translatable("message.relicforge.atlas.not_creature");
                return null;
            }
            AtlasMap.Landmark l = map.selectedMark();
            if (l == null) return Component.translatable("message.relicforge.atlas.no_mark");
            if (!l.dimension().equals(player.level().dimension().location().toString())) return Component.translatable("message.relicforge.atlas.elsewhere");
            if (!AtlasRite.orderFits(spec, map.order(), false)) return Component.translatable("message.relicforge.atlas.cannot");
            if (map.order().equals(AtlasMap.TRAP) && l.trapped(player.level().getGameTime())) return Component.translatable("message.relicforge.atlas.trap_set");
            if (map.order().equals(AtlasMap.STORM) && storming(player.getUUID(), genome.seed())) return Component.translatable("message.relicforge.atlas.storming");
            return null;
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            AtlasMap map = map(ThrallService.relicStack(player, genome.seed()));
            return AtlasRite.actions(!map.selected().isEmpty());
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            AtlasSpec spec = AtlasSpec.of(rite);
            return AtlasPanel.page(spec, map(stack), view(player, genome.seed()), player.level().getGameTime());
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            AtlasMap map = map(stack);
            String w = action.widget();
            if (w.equals(AtlasPanel.ORDER)) setMap(player, stack, map.withOrder(action.value()));
            else if (w.equals(AtlasPanel.INK)) setMap(player, stack, map.withInk(action.value()));
            else if (w.startsWith(AtlasPanel.PICK)) {
                Integer id = number(w.substring(AtlasPanel.PICK.length()));
                if (id != null && map.mark(id) != null) {
                    setMap(player, stack, map.select("m:" + id));
                    RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.1f);
                }
            } else if (w.startsWith(AtlasPanel.ERASE)) {
                Integer id = number(w.substring(AtlasPanel.ERASE.length()));
                if (id != null) {
                    setMap(player, stack, map.erase(id));
                    forgetTrap(player.getUUID(), genome.seed(), id);
                    RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 0.5f, 1.5f);
                }
            } else if (w.startsWith(AtlasPanel.CREATURE)) {
                Integer i = number(w.substring(AtlasPanel.CREATURE.length()));
                List<AtlasPanel.Creature> cs = creatures(player);
                if (i != null && i >= 0 && i < cs.size()) {
                    AtlasMap next = map.select("c:" + cs.get(i).uuid());
                    if (!AtlasSpec.of(rite).creatureOrders().contains(next.order())) next = next.withOrder(AtlasMap.STORM);
                    setMap(player, stack, next);
                }
            }
        }
    };

    // --- the map on the stack ------------------------------------------------------------------------

    public static AtlasMap map(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? AtlasMap.NEW : AtlasMap.fromJson(tag.getString(TAG));
    }

    static void setMap(Player p, ItemStack stack, AtlasMap map) {
        if (stack.isEmpty() || map.equals(map(stack))) return;
        stack.getOrCreateTag().putString(TAG, map.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    @Nullable
    private static Integer number(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** What the page needs from the world: where the bearer is, the regions charted round them and the creatures charted. */
    static AtlasPanel.View view(ServerPlayer p, long seed) {
        AtlasCharts charts = AtlasCharts.get(p.server);
        String dim = p.level().dimension().location().toString();
        int side = 2 * AtlasPanel.REACH + 1;
        boolean[] cells = new boolean[side * side];
        int rx = AtlasCharts.region(p.getX()), rz = AtlasCharts.region(p.getZ());
        for (int dz = -AtlasPanel.REACH; dz <= AtlasPanel.REACH; dz++) {
            for (int dx = -AtlasPanel.REACH; dx <= AtlasPanel.REACH; dx++) {
                cells[(dz + AtlasPanel.REACH) * side + dx + AtlasPanel.REACH] = charts.charted(seed, dim, rx + dx, rz + dz);
            }
        }
        return new AtlasPanel.View(dim, p.getX(), p.getZ(), p.getYRot(), cells, creatures(p));
    }

    // --- inking --------------------------------------------------------------------------------------

    /** Inks a mark where the bearer points (or stands, pointing at nothing near). */
    static void ink(ServerPlayer p, RelicGenome genome, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        AtlasSpec spec = AtlasSpec.of(rite);
        AtlasMap map = map(stack);
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Vec3 aim = level.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(look.scale(AtlasSpec.INK_REACH)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getLocation();
        BlockPos at = eye.distanceTo(aim) < AtlasSpec.INK_REACH - 0.1 ? BlockPos.containing(aim.subtract(look.scale(0.2))) : p.blockPosition();
        String biome = level.getBiome(at).unwrapKey().map(k -> k.location().toString()).orElse("");
        AtlasMap inked = map.ink(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ(), biome, spec.capacity(map.charted()));
        if (inked == null) {
            Juice.refused(p, Component.translatable("message.relicforge.atlas.full").withStyle(ChatFormatting.GRAY));
            return;
        }
        setMap(p, stack, inked);
        Vec3 c = Vec3.atBottomCenterOf(at);
        Visuals.cue(level, genome, PowerCue.AIM_MARK, c.add(0, 0.6, 0), c, 0.8f, 0);
        Visuals.send(level, VfxPacket.Kind.RING, genome, c.add(0, 0.05, 0), Vec3.ZERO, 1.2f, 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 0.9f, 1.0f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
    }

    // --- orders ----------------------------------------------------------------------------------------

    static void order(ServerPlayer p, CastContext ctx, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        AtlasSpec spec = AtlasSpec.of(rite);
        AtlasMap map = map(stack);
        String creature = map.selectedCreature();
        ServerLevel level = p.serverLevel();
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/atlas");
        if (creature != null) {
            LivingEntity e = charted(p, creature);
            if (e == null) return;
            if (map.order().equals(AtlasMap.FOLD) && spec.fold()) fold(p, ctx, e.blockPosition(), false);
            else storm(p, ctx, spec, e.position(), e, false);
            return;
        }
        AtlasMap.Landmark l = map.selectedMark();
        if (l == null || !l.dimension().equals(level.dimension().location().toString())) return;
        BlockPos at = new BlockPos(l.x(), l.y(), l.z());
        switch (map.order()) {
            case AtlasMap.TRAP -> {
                long until = level.getGameTime() + spec.trapMinutes() * 1200L;
                setMap(p, stack, map.trap(l.id(), until));
                setTrap(p, ctx.genome(), l, until, spec);
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIPWIRE_ATTACH, SoundSource.PLAYERS, 0.9f, 0.8f);
            }
            case AtlasMap.FOLD -> {
                if (spec.fold()) fold(p, ctx, at, l.ink().equals(AtlasMap.LIMINAL));
            }
            case AtlasMap.LEVEL, AtlasMap.RAISE -> {
                if (spec.redraw()) redraw(p, ctx, at, map.order().equals(AtlasMap.RAISE));
            }
            default -> storm(p, ctx, spec, Vec3.atBottomCenterOf(at), null, l.ink().equals(AtlasMap.BLIGHT));
        }
    }

    // --- storms ----------------------------------------------------------------------------------------

    private static final class Storm {
        final UUID owner;
        final long seed;
        final CastContext ctx;
        final ServerLevel level;
        final AtlasSpec spec;
        final boolean blight;
        @Nullable final UUID follows;
        Vec3 centre;
        final long until;
        long next;
        final ChunkPos held;

        Storm(ServerPlayer p, CastContext ctx, AtlasSpec spec, Vec3 centre, @Nullable LivingEntity follows, boolean blight, long now) {
            this.owner = p.getUUID();
            this.seed = ctx.genome().seed();
            this.ctx = ctx.withIntensity(1.0);
            this.level = p.serverLevel();
            this.spec = spec;
            this.blight = blight;
            this.follows = follows == null ? null : follows.getUUID();
            this.centre = centre;
            this.until = now + spec.stormSeconds() * 20L;
            this.next = now + 20;
            this.held = new ChunkPos(BlockPos.containing(centre));
        }
    }

    private static final List<Storm> STORMS = new ArrayList<>();

    static boolean storming(UUID owner, long seed) {
        for (Storm s : STORMS) if (s.owner.equals(owner) && s.seed == seed) return true;
        return false;
    }

    /** A storm called down over {@code centre} (following {@code follows} if a creature): a bolt a second for its length. */
    static void storm(ServerPlayer p, CastContext ctx, AtlasSpec spec, Vec3 centre, @Nullable LivingEntity follows, boolean blight) {
        if (storming(p.getUUID(), ctx.genome().seed())) return;
        long now = p.level().getGameTime();
        Storm s = new Storm(p, ctx, spec, centre, follows, blight, now);
        s.level.getChunkSource().addRegionTicket(STORM_TICKET, s.held, 2, s.held);
        STORMS.add(s);
        Vec3 cloud = cloud(s);
        Visuals.send(s.level, VfxPacket.Kind.STORM_CLOUD, ctx.genome(), cloud, cloud, (float) (1.2 + spec.stormRadius() * 0.3), 1);
        RelicSounds.play(s.level, centre.x, centre.y, centre.z, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.WEATHER, 1.2f, 0.7f, 120);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.7f);
    }

    private static Vec3 cloud(Storm s) {
        return s.centre.add(0, 9, 0);
    }

    private static void tickStorms(MinecraftServer server) {
        for (Iterator<Storm> it = STORMS.iterator(); it.hasNext(); ) {
            Storm s = it.next();
            long now = s.level.getGameTime();
            ServerPlayer owner = server.getPlayerList().getPlayer(s.owner);
            if (owner == null || now >= s.until) {
                it.remove();
                s.level.getChunkSource().removeRegionTicket(STORM_TICKET, s.held, 2, s.held);
                continue;
            }
            if (s.follows != null && s.level.getEntity(s.follows) instanceof LivingEntity e && e.isAlive()) s.centre = e.position();
            Vec3 cloud = cloud(s);
            if (now % 4 == 0) Visuals.send(s.level, VfxPacket.Kind.STORM_CLOUD, s.ctx.genome(), cloud, cloud, (float) (1.0 + s.spec.stormRadius() * 0.3), 1);
            if (now < s.next) continue;
            s.next = now + 20;
            bolt(s, owner);
        }
    }

    /** One bolt: on what's hostile under the storm if there is any, else somewhere round its middle. */
    private static void bolt(Storm s, ServerPlayer owner) {
        double r = s.spec.stormRadius();
        List<LivingEntity> under = Targeting.around(s.ctx, s.centre, r + 1).stream().filter(e -> fairGame(owner, e)).toList();
        Vec3 at;
        if (!under.isEmpty()) {
            at = under.get(s.level.getRandom().nextInt(under.size())).position();
        } else {
            double a = s.level.getRandom().nextDouble() * Math.PI * 2, d = Math.sqrt(s.level.getRandom().nextDouble()) * r;
            int x = (int) Math.floor(s.centre.x + Math.cos(a) * d), z = (int) Math.floor(s.centre.z + Math.sin(a) * d);
            at = new Vec3(x + 0.5, Math.min(s.centre.y + 6, s.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)), z + 0.5);
        }
        Visuals.send(s.level, VfxPacket.Kind.STORM_STRIKE, s.ctx.genome(), cloud(s), at.add(0, 0.5, 0), 0, 1);
        RelicSounds.play(s.level, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 0.9f, 1.3f);
        double share = s.spec.stormShare();
        for (LivingEntity e : Targeting.around(s.ctx, at, AtlasSpec.BOLT_REACH)) {
            if (!fairGame(owner, e)) continue;
            AfflictionService.damage(s.ctx, e, s.ctx.profile().damage() * share);
            if (s.blight) e.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0), owner);
        }
    }

    /** What a storm or trap may hurt: something hostile, or a player PvP allows; never the owner's own side. */
    static boolean fairGame(ServerPlayer owner, LivingEntity e) {
        if (e == owner || !e.isAlive() || Allies.of(owner, e)) return false;
        if (e instanceof Player) return Allies.pvp(owner, e);
        return e instanceof Enemy || e instanceof Mob m && m.getTarget() != null;
    }

    // --- traps ---------------------------------------------------------------------------------------------

    private record Trap(UUID owner, long seed, RelicGenome genome, ResourceKey<Level> dim, int id, BlockPos at, long until, boolean ruin,
                        double share) {}

    private static final Map<String, Trap> TRAPS = new ConcurrentHashMap<>();

    private static String trapKey(UUID owner, long seed, int id) {
        return owner + "|" + seed + "|" + id;
    }

    static void setTrap(ServerPlayer p, RelicGenome genome, AtlasMap.Landmark l, long until, AtlasSpec spec) {
        ResourceLocation dim = ResourceLocation.tryParse(l.dimension());
        if (dim == null) return;
        boolean ruin = l.ink().equals(AtlasMap.RUIN);
        Trap t = new Trap(p.getUUID(), genome.seed(), genome, ResourceKey.create(Registries.DIMENSION, dim), l.id(), new BlockPos(l.x(), l.y(), l.z()),
                until, ruin, spec.trapShare());
        TRAPS.put(trapKey(p.getUUID(), genome.seed(), l.id()), t);
        ServerLevel level = p.server.getLevel(t.dim());
        if (level != null && !ruin && !spec.fineNib() && level.isLoaded(t.at())) {
            Visuals.trap(level, genome, Vec3.atBottomCenterOf(t.at()), AtlasSpec.TRAP_REACH, false);
        }
    }

    static void forgetTrap(UUID owner, long seed, int id) {
        TRAPS.remove(trapKey(owner, seed, id));
    }

    private static void tickTraps(MinecraftServer server) {
        for (Iterator<Map.Entry<String, Trap>> it = TRAPS.entrySet().iterator(); it.hasNext(); ) {
            Trap t = it.next().getValue();
            ServerLevel level = server.getLevel(t.dim());
            if (level == null || level.getGameTime() >= t.until()) {
                it.remove();
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(t.owner());
            if (owner == null || owner.level() != level || !level.isLoaded(t.at())) continue;
            Vec3 c = Vec3.atBottomCenterOf(t.at());
            LivingEntity caught = level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(AtlasSpec.TRAP_REACH, 2, AtlasSpec.TRAP_REACH),
                    e -> fairGame(owner, e)).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(c))).orElse(null);
            if (caught == null) continue;
            it.remove();
            spring(owner, t, caught);
        }
    }

    private static void spring(ServerPlayer owner, Trap t, LivingEntity caught) {
        CastContext ctx = CastContext.of(owner, t.genome(), 1.0);
        ServerLevel level = (ServerLevel) caught.level();
        Visuals.trap(level, t.genome(), Vec3.atBottomCenterOf(t.at()), AtlasSpec.TRAP_REACH, true);
        RelicSounds.play(level, caught.getX(), caught.getY(), caught.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 1f, 0.8f);
        AfflictionService.damage(ctx, caught, ctx.profile().damage() * t.share() * (t.ruin() ? 2 : 1));
        caught.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.ROOTED.get(), AtlasSpec.TRAP_ROOT_SECONDS * 20, 0), owner);
        // The mark on the map shows its trap gone.
        ItemStack stack = ThrallService.relicStack(owner, t.seed());
        if (!stack.isEmpty()) setMap(owner, stack, map(stack).trap(t.id(), 0));
        Juice.sound(owner, "ready", 0.7f, 0.6f);
    }

    // --- folding ---------------------------------------------------------------------------------------

    /** Steps the bearer onto {@code at} (the map folded), with the allies beside them in liminal ink. */
    static void fold(ServerPlayer p, CastContext ctx, BlockPos at, boolean liminal) {
        ServerLevel level = p.serverLevel();
        level.getChunkAt(at); // loads it: the landing must be looked at
        Vec3 land = landing(level, p, at);
        if (land == null) {
            Juice.refused(p, Component.translatable("message.relicforge.atlas.no_room").withStyle(ChatFormatting.GRAY));
            return;
        }
        Vec3 from = p.position();
        List<LivingEntity> carried = new ArrayList<>();
        if (liminal) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(3),
                    e -> e != p && !e.isPassenger() && !e.isVehicle() && Allies.of(p, e) && !com.jams.relicforge.cast.EffectPrimitives.boss(e))) carried.add(e);
        }
        Visuals.send(level, VfxPacket.Kind.PORTAL, ctx.genome(), from.add(0, 1, 0), from.add(p.getLookAngle().multiply(1, 0, 1)), 0.7f, 1.1f);
        RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.2f, 0.5f);
        Movement.place(p, level, land, p.getYRot(), p.getXRot());
        int i = 0;
        for (LivingEntity e : carried) {
            double a = (i++) * 2.1;
            Vec3 by = land.add(Math.cos(a) * 1.2, 0, Math.sin(a) * 1.2);
            Movement.place(e, level, level.noCollision(e, e.getBoundingBox().move(by.subtract(e.position()))) ? by : land, e.getYRot(), e.getXRot());
        }
        Visuals.send(level, VfxPacket.Kind.PORTAL, ctx.genome(), land.add(0, 1, 0), land.add(p.getLookAngle().multiply(1, 0, 1)), 0.7f, 1.1f);
        Visuals.blink(ctx, land, land, 1.2);
        RelicSounds.play(level, land.x, land.y, land.z, SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    /** Somewhere near {@code at} the bearer fits standing on solid ground, nearest first; null if there's no such place. */
    @Nullable
    static Vec3 landing(ServerLevel level, ServerPlayer p, BlockPos at) {
        for (int ring = 0; ring <= LANDING_REACH; ring++) {
            for (int dy : new int[] {0, 1, -1, 2, -2, 3}) {
                for (int dx = -ring; dx <= ring; dx++) {
                    for (int dz = -ring; dz <= ring; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                        BlockPos feet = at.offset(dx, dy, dz);
                        if (!level.getWorldBorder().isWithinBounds(feet) || !level.isInWorldBounds(feet)) continue;
                        BlockState below = level.getBlockState(feet.below());
                        if (below.getCollisionShape(level, feet.below()).isEmpty() || !below.getFluidState().isEmpty()) continue;
                        Vec3 spot = Vec3.atBottomCenterOf(feet);
                        if (level.noCollision(p, p.getBoundingBox().move(spot.subtract(p.position())))
                                && level.getBlockState(feet).getFluidState().isEmpty()) return spot;
                    }
                }
            }
        }
        return null;
    }

    // --- redrawing (Mythic) ----------------------------------------------------------------------------

    /** The land round a mark levelled to it (everything above cut away) or raised into a mound of its own ground. */
    static void redraw(ServerPlayer p, CastContext ctx, BlockPos at, boolean raise) {
        ServerLevel level = p.serverLevel();
        level.getChunkAt(at);
        int r = AtlasSpec.REDRAW_RADIUS;
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/atlas_mythic");
        RelicSounds.play(level, at.getX(), at.getY(), at.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.4f, 0.5f);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 1f, 0.6f);
        if (!raise) {
            List<BlockPos> cut = new ArrayList<>();
            for (int dy = AtlasSpec.REDRAW_HEIGHT; dy >= 1; dy--) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (dx * dx + dz * dz <= r * r + 1) cut.add(at.offset(dx, dy, dz));
                    }
                }
            }
            List<Earthworks.Taken> taken = Earthworks.take(ctx, cut);
            for (int i = 0; i < taken.size(); i += 6) Visuals.crumble(level, taken.get(i).pos(), taken.get(i).state());
            if (!Earthworks.keeps(ctx)) Earthworks.regrow(ctx, taken, REDRAW_LASTS);
            return;
        }
        // Raised: a mound of the mark's own ground, highest in the middle.
        BlockState ground = groundOf(level, at);
        List<BlockPos> placed = new ArrayList<>();
        int delay = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                int h = (int) Math.round(AtlasSpec.RAISE_HEIGHT * (1 - d / (r + 1)));
                if (h <= 0) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() + dx, at.getZ() + dz);
                if (Math.abs(top - (at.getY() + 1)) > 4) continue; // a cliff or a pit: the mound keeps to the mark's own level
                for (int y = 0; y < h; y++) {
                    BlockPos pos = new BlockPos(at.getX() + dx, top + y, at.getZ() + dz);
                    if (!level.getBlockState(pos).canBeReplaced() || !com.jams.relicforge.cast.Casters.mayEdit(ctx, pos, ground)) continue;
                    if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) continue;
                    placed.add(pos);
                    final int wait = delay + y * 2;
                    Visuals.send(level, VfxPacket.Kind.CONJURE_RISE, ctx.genome(), Vec3.atLowerCornerOf(pos), new Vec3(0, -1, 0), wait, Block.getId(ground));
                }
            }
            delay++;
        }
        RelicScheduler.later(com.jams.relicforge.core.visual.ConjureMotion.placeDelay(0) + 2, () -> {
            for (BlockPos pos : placed) if (level.getBlockState(pos).canBeReplaced()) level.setBlock(pos, ground, Block.UPDATE_ALL);
        });
        if (!Earthworks.keeps(ctx)) {
            RelicScheduler.later(REDRAW_LASTS, () -> {
                for (BlockPos pos : placed) {
                    if (level.isLoaded(pos) && level.getBlockState(pos) == ground) {
                        Visuals.crumble(level, pos, ground);
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            });
        }
    }

    /** The ground a mound is raised from: the mark's own top block when it's a plain full block, else dirt. */
    private static BlockState groundOf(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at.below());
        if (s.isAir() || level.getBlockEntity(at.below()) != null || !s.isCollisionShapeFullBlock(level, at.below()) || !s.getFluidState().isEmpty()
                || s.getDestroySpeed(level, at.below()) < 0) return Blocks.DIRT.defaultBlockState();
        return s.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : s;
    }

    // --- the charted payload and the cartographer motif ------------------------------------------------

    /** Owner to creature (UUID) to the game time it falls off the map. */
    private static final Map<UUID, Map<UUID, Long>> CHARTED = new ConcurrentHashMap<>();

    /** The charted payload: {@code target} shows on {@code by}'s Atlas for {@code ticks}. */
    public static void chart(LivingEntity target, LivingEntity by, int ticks) {
        if (!(by instanceof ServerPlayer p) || target == by || target instanceof Player && !Allies.pvp(p, target)) return;
        CHARTED.computeIfAbsent(p.getUUID(), k -> new LinkedHashMap<>()).put(target.getUUID(), p.level().getGameTime() + ticks);
    }

    /** A charted creature by its UUID, still on the map and in the bearer's world, or null. */
    @Nullable
    static LivingEntity charted(ServerPlayer p, String uuid) {
        Map<UUID, Long> mine = CHARTED.get(p.getUUID());
        UUID id;
        try {
            id = UUID.fromString(uuid);
        } catch (IllegalArgumentException e) {
            return null;
        }
        Long until = mine == null ? null : mine.get(id);
        if (until == null || until < p.level().getGameTime()) return null;
        return p.serverLevel().getEntity(id) instanceof LivingEntity e && e.isAlive() ? e : null;
    }

    /** The creatures on the bearer's map now, nearest first. */
    static List<AtlasPanel.Creature> creatures(ServerPlayer p) {
        Map<UUID, Long> mine = CHARTED.get(p.getUUID());
        if (mine == null) return List.of();
        long now = p.level().getGameTime();
        List<AtlasPanel.Creature> out = new ArrayList<>();
        mine.entrySet().removeIf(e -> e.getValue() < now);
        for (Map.Entry<UUID, Long> e : mine.entrySet()) {
            if (!(p.serverLevel().getEntity(e.getKey()) instanceof LivingEntity c) || !c.isAlive()) continue;
            Map<String, Object> name = c.hasCustomName() ? Txt.lit(c.getName().getString()) : Txt.of(c.getType().getDescriptionId());
            out.add(new AtlasPanel.Creature(e.getKey().toString(), name, c.getX(), c.getZ(), (int) Math.ceil((e.getValue() - now) / 20.0)));
        }
        out.sort(Comparator.comparingDouble(c -> Math.hypot(c.x() - p.getX(), c.z() - p.getZ())));
        return out.size() > 6 ? out.subList(0, 6) : out;
    }

    /**
     * The cartographer motif: this cast lands on the bearer's Atlas mark too, fired straight down onto it from above,
     * at {@code power} of its strength. Nothing without an Atlas worn whose pen rests on a mark in this world that's loaded.
     */
    public static void echo(CastContext ctx, double power) {
        if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0 || ctx.fromAfar()) return;
        for (RelicGenome g : SignatureService.equipped(p)) {
            if (!g.signature().rite().kind().equals(AtlasRite.ID) || g.seed() == ctx.genome().seed()) continue;
            AtlasMap map = map(ThrallService.relicStack(p, g.seed()));
            Vec3 at = null;
            String creature = map.selectedCreature();
            if (creature != null) {
                LivingEntity e = charted(p, creature);
                if (e != null) at = e.position();
            } else {
                AtlasMap.Landmark l = map.selectedMark();
                if (l != null && l.dimension().equals(p.level().dimension().location().toString())) at = Vec3.atBottomCenterOf(new BlockPos(l.x(), l.y(), l.z()));
            }
            if (at == null || !p.level().isLoaded(BlockPos.containing(at)) || at.distanceTo(p.position()) < 8) return;
            Vec3 feet = at.add(0, 7, 0);
            Visuals.send(ctx.level(), VfxPacket.Kind.STORM_CLOUD, g, feet.add(0, 1.8, 0), feet.add(0, 1.8, 0), 0.8f, 1);
            EffectRunner.fire(ctx.from(feet, new Vec3(0.001, -1, 0.001).normalize()).asEcho().withIntensity(ctx.intensity() * power));
            return;
        }
    }

    // --- charting ----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % CHART_EVERY != 0) return;
        List<RelicGenome> atlases = null;
        for (RelicGenome g : SignatureService.equipped(p)) {
            if (!g.signature().rite().kind().equals(AtlasRite.ID)) continue;
            if (atlases == null) atlases = new ArrayList<>();
            atlases.add(g);
        }
        if (atlases == null) return;
        AtlasCharts charts = AtlasCharts.get(p.server);
        String dim = p.level().dimension().location().toString();
        String ink = inkHere(p);
        long now = p.level().getGameTime();
        for (RelicGenome g : atlases) {
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            AtlasMap map = map(stack);
            boolean fresh = charts.chart(g.seed(), dim, p.getX(), p.getZ());
            AtlasMap next = map.withCharted(charts.count(g.seed()));
            if (ink != null) next = next.found(ink);
            AtlasSpec spec = AtlasSpec.of(g.signature().rite());
            next = next.fit(spec.capacity(next.charted()));
            if (!next.inks().equals(map.inks())) {
                Juice.banner(p, Component.translatable("message.relicforge.atlas.ink_found"),
                        Component.translatable("panel.relicforge.atlas.ink." + ink), AtlasPanel.inkColour(ink), null);
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 1f, 1.3f);
            }
            if (fresh && spec.capacity(next.charted()) > spec.capacity(map.charted())) Juice.sound(p, "ready", 1.2f, 0.5f);
            setMap(p, stack, next);
            // Traps on the map that the server forgot (a restart) wait again.
            for (AtlasMap.Landmark l : next.marks()) {
                if (l.trapped(now) && !TRAPS.containsKey(trapKey(p.getUUID(), g.seed(), l.id()))) setTrap(p, g, l, l.trapUntil(), spec);
            }
        }
    }

    /** The special ink where the bearer stands, if any: inside a structure, the Backrooms, a Blight Hold or the Annex. */
    @Nullable
    static String inkHere(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (Backrooms.inside(level)) return AtlasMap.LIMINAL;
        if (level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX) || com.jams.relicforge.blight.Holds.within(level, p.blockPosition())) {
            return AtlasMap.BLIGHT;
        }
        BlockPos pos = p.blockPosition();
        if (!level.structureManager().hasAnyStructureAt(pos)) return null;
        for (var s : level.structureManager().getAllStructuresAt(pos).keySet()) {
            if (level.structureManager().getStructureWithPieceAt(pos, s).isValid()) return AtlasMap.RUIN;
        }
        return null;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!STORMS.isEmpty()) tickStorms(event.getServer());
        if (!TRAPS.isEmpty() && event.getServer().getTickCount() % TRAP_EVERY == 0) tickTraps(event.getServer());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHARTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Storm s : STORMS) s.level.getChunkSource().removeRegionTicket(STORM_TICKET, s.held, 2, s.held);
        STORMS.clear();
        TRAPS.clear();
        CHARTED.clear();
    }
}
