package com.jams.relicforge.ritual;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RitualistRite;
import com.jams.relicforge.core.ritual.Grimoire;
import com.jams.relicforge.core.ritual.Ritual;
import com.jams.relicforge.core.ritual.RitualMath;
import com.jams.relicforge.core.ritual.RitualPanel;
import com.jams.relicforge.core.ritual.RitualSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Ritualist in play (core.rite.RitualistRite, cornerstone 32). The grimoire (core.ritual.Grimoire) is on the relic's
 * stack; circles and vigils live here, in memory (a relog lets a circle go), and what lasts past a ritual is kept in the
 * world: wards against monsters (in memory, minutes long), guardians (iron golems that carry their binding in their own
 * data) and great rites (saved with the world, so the land comes back after its day even across a restart).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RitualService {
    private RitualService() {}

    public static final String TAG = "RelicRitual";
    static final String GUARDIAN = "RelicforgeGuardian";
    static final UUID GUARDIAN_HEALTH = UUID.fromString("3f9a2b71-8c4d-4e05-b6a3-1d7e9c2f4a58");
    static final int CANDLE_RGB = RitualPanel.CANDLE_RGB;
    /** A day of the world clock: rain, guardians and great rites last this long. */
    static final int DAY = 24000;
    /** Blocks above and below the circle's floor that candles are counted in. */
    static final int CANDLE_HEIGHT = 2;
    /** A guardian strays at most this far from its circle. */
    static final double GUARDIAN_LEASH = 10;
    /** How near a Crew-mate must stand for a page to be copied to them. */
    static final double SHARE_REACH = 8;

    /** A drawn circle. */
    static final class Circle {
        final UUID owner;
        final long seed;
        final ServerLevel level;
        final Vec3 center;
        final double radius;
        final boolean vigil;
        int blood;

        Circle(UUID owner, long seed, ServerLevel level, Vec3 center, double radius, boolean vigil) {
            this.owner = owner;
            this.seed = seed;
            this.level = level;
            this.center = center;
            this.radius = radius;
            this.vigil = vigil;
        }

        boolean holds(Entity e) {
            return e.level() == level && Math.abs(e.getY() - center.y) < 3 && e.position().subtract(center).horizontalDistanceSqr() <= radius * radius;
        }

        boolean holds(BlockPos pos) {
            double dx = pos.getX() + 0.5 - center.x, dz = pos.getZ() + 0.5 - center.z;
            return dx * dx + dz * dz <= radius * radius && Math.abs(pos.getY() - center.y) <= CANDLE_HEIGHT;
        }
    }

    record Vigil(Ritual ritual, long until, long seed, RitualSpec spec) {}

    record Ward(ServerLevel level, Vec3 center, double radius, long until) {}

    /** A Rain Call's cloud (audit P2, Q22 A): rain over the circle's reach only, never the whole dimension's weather. */
    record Cloud(ServerLevel level, Vec3 center, double radius, long until, boolean thunder, long seed) {}

    private static final List<Cloud> CLOUDS = new CopyOnWriteArrayList<>();

    private static final Map<UUID, Circle> CIRCLES = new ConcurrentHashMap<>();
    private static final Map<UUID, Vigil> VIGILS = new ConcurrentHashMap<>();
    private static final List<Ward> WARDS = new CopyOnWriteArrayList<>();
    private static final Map<UUID, Long> ANOINTED = new ConcurrentHashMap<>();
    private static final Map<UUID, IronGolem> GUARDIANS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            Circle c = CIRCLES.get(player.getUUID());
            return RitualistRite.actions(c != null && c.holds(player), c != null);
        }

        @Override
        @Nullable
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (!RitualistRite.PERFORM.equals(action)) return null;
            Circle c = CIRCLES.get(player.getUUID());
            if (c == null) return null;
            if (VIGILS.containsKey(player.getUUID())) return Component.translatable("message.relicforge.ritual.busy");
            Grimoire g = read(ThrallService.relicStack(player, genome.seed())).fitted(genome.rarity());
            Ritual r = g.chosenRitual();
            if (r == null) return Component.translatable("message.relicforge.ritual.no_page");
            if (!r.window().open(player.level().getDayTime())) return Component.translatable("message.relicforge.ritual.wrong_time");
            if (candles(c) < r.candles()) return Component.translatable("message.relicforge.ritual.candles");
            if (RitualMath.offerings(r, offerings(c)) <= 0) return Component.translatable("message.relicforge.ritual.offerings");
            return null;
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            Grimoire g = read(stack).fitted(genome.rarity());
            Circle c = CIRCLES.get(player.getUUID());
            return RitualPanel.page(g, RitualSpec.of(rite), genome.rarity(), c == null ? -1 : candles(c), !mates(player).isEmpty());
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Grimoire g = read(stack).fitted(genome.rarity());
            RitualPanel.Result r = RitualPanel.apply(g, action);
            if (r.shared() != null) share(player, r.shared());
            if (!r.after().equals(read(stack))) save(player, stack, r.after());
        }
    };

    // --- state -----------------------------------------------------------------------------------------------

    public static Grimoire read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Grimoire.EMPTY : Grimoire.fromJson(tag.getString(TAG));
    }

    static void save(Player p, ItemStack stack, Grimoire g) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG, g.toJson());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Crew-mates near {@code p} with a Ritualist relic seated, with that relic. */
    static List<Map.Entry<ServerPlayer, RelicGenome>> mates(ServerPlayer p) {
        List<Map.Entry<ServerPlayer, RelicGenome>> out = new ArrayList<>();
        for (ServerPlayer mate : Crews.near(p, p.position(), SHARE_REACH)) {
            if (mate == p) continue;
            for (RelicGenome g : SignatureService.equipped(mate)) {
                if (g.signature().rite().kind().equals(RitualistRite.ID)) out.add(Map.entry(mate, g));
            }
        }
        return out;
    }

    static void share(ServerPlayer p, Ritual r) {
        boolean any = false;
        for (Map.Entry<ServerPlayer, RelicGenome> m : mates(p)) {
            ItemStack stack = ThrallService.relicStack(m.getKey(), m.getValue().seed());
            Grimoire g = read(stack).fitted(m.getValue().rarity());
            Grimoire after = g.taught(r, m.getValue().rarity());
            if (after == g) continue;
            save(m.getKey(), stack, after);
            m.getKey().playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.9f);
            any = true;
        }
        if (any) p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1.2f);
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        RitualSpec spec = RitualSpec.of(rite);
        String action = PressBindings.taken(p, ctx.genome());
        if (RitualistRite.WIPE.equals(action)) {
            if (CIRCLES.remove(p.getUUID()) != null) p.playNotifySound(SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
            VIGILS.remove(p.getUUID());
            return;
        }
        Circle c = CIRCLES.get(p.getUUID());
        if (RitualistRite.PERFORM.equals(action) && c != null && c.holds(p)) {
            Grimoire g = read(stack).fitted(ctx.genome().rarity());
            Ritual r = g.chosenRitual();
            if (r == null || VIGILS.containsKey(p.getUUID())) return;
            VIGILS.put(p.getUUID(), new Vigil(r, ctx.level().getGameTime() + Math.round(spec.vigilSeconds() * 20), ctx.genome().seed(), spec));
            ctx.level().playSound(null, c.center.x, c.center.y, c.center.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1f, 0.6f);
            return;
        }
        // Draw the circle at your feet (the last one is gone).
        Vec3 at = new Vec3(p.getX(), Math.floor(p.getY()), p.getZ());
        CIRCLES.put(p.getUUID(), new Circle(p.getUUID(), ctx.genome().seed(), ctx.level(), at, spec.radius(), spec.vigil()));
        VIGILS.remove(p.getUUID());
        ring(ctx.level(), at, spec.radius(), 48, true);
        ctx.level().playSound(null, at.x, at.y, at.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.7f);
    }

    static void ring(ServerLevel level, Vec3 at, double radius, int n, boolean bright) {
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            level.sendParticles(bright ? ParticleTypes.END_ROD : ParticleTypes.ENCHANT, at.x + Math.cos(a) * radius, at.y + 0.1, at.z + Math.sin(a) * radius,
                    1, 0, bright ? 0.02 : 0.2, 0, 0);
        }
    }

    /** Lit candles in the circle (a lit cake with a candle counts one). */
    static int candles(Circle c) {
        int n = 0;
        int r = (int) Math.ceil(c.radius);
        BlockPos base = BlockPos.containing(c.center);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-r, -CANDLE_HEIGHT, -r), base.offset(r, CANDLE_HEIGHT, r))) {
            if (!c.holds(pos)) continue;
            BlockState s = c.level.getBlockState(pos);
            if (s.getBlock() instanceof CandleBlock && s.getValue(CandleBlock.LIT)) n += s.getValue(CandleBlock.CANDLES);
            else if (s.getBlock() instanceof CandleCakeBlock && s.getValue(CandleCakeBlock.LIT)) n++;
        }
        return n;
    }

    static List<ItemEntity> items(Circle c) {
        AABB box = new AABB(c.center, c.center).inflate(c.radius, 2, c.radius);
        return c.level.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && c.holds(e));
    }

    /** What lies in the circle: item id to count. */
    static Map<String, Integer> offerings(Circle c) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (ItemEntity e : items(c)) out.merge(BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString(), e.getItem().getCount(), Integer::sum);
        return out;
    }

    /** Takes the offerings {@code r} wants from the circle (as many as count). */
    static void consume(Circle c, Ritual r) {
        int left = RitualMath.MAX_OFFERINGS;
        for (ItemEntity e : items(c)) {
            if (left <= 0) break;
            String id = BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString();
            if (!r.offerings().containsKey(id)) continue;
            int take = Math.min(left, e.getItem().getCount());
            e.getItem().shrink(take);
            if (e.getItem().isEmpty()) e.discard();
            left -= take;
            c.level.sendParticles(ParticleTypes.FLAME, e.getX(), e.getY() + 0.2, e.getZ(), 6, 0.1, 0.1, 0.1, 0.02);
        }
    }

    // --- the vigil and what a ritual does --------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        if (now % 10 == 0) {
            for (Circle c : CIRCLES.values()) ring(c.level, c.center, c.radius, (int) Math.max(12, c.radius * 6), false);
            for (Map.Entry<UUID, Vigil> en : VIGILS.entrySet()) vigil(server, en.getKey(), en.getValue());
        }
        if (now % 40 == 0) guardians(now);
        if (!CLOUDS.isEmpty() && now % 4 == 0) {
            CLOUDS.removeIf(o -> o.level().getGameTime() > o.until());
            for (Cloud o : CLOUDS) rain(o, now);
        }
        if (now % 200 == 0) {
            WARDS.removeIf(w -> w.level().getGameTime() > w.until());
            GreatRites.of(server).expire(server);
        }
    }

    /** A Rain Call cloud rains on what's under it: clouds and falling rain drawn, farmland soaked, cauldrons filled, fires put out. */
    static void rain(Cloud o, long now) {
        ServerLevel level = o.level();
        BlockPos mid = BlockPos.containing(o.center());
        if (!level.isPositionEntityTicking(mid)) return;
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, mid.getX(), mid.getZ());
        Vec3 cloud = new Vec3(o.center().x, Math.max(top, mid.getY()) + 14, o.center().z);
        com.jams.relicforge.cast.Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.STORM_CLOUD, o.seed(), 3, "", List.of("water"),
                cloud, cloud, (float) o.radius() * 0.8f, 1);
        double spread = o.radius() * 0.6;
        level.sendParticles(ParticleTypes.FALLING_WATER, cloud.x, cloud.y - 1.5, cloud.z, (int) (o.radius() * 3), spread, 0.4, spread, 0);
        if (now % 40 == 0) level.playSound(null, cloud.x, mid.getY() + 4, cloud.z, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, 0.6f, 1f);
        if (o.thunder() && level.random.nextInt(150) == 0) {
            net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
            if (bolt != null) {
                // A thunderhead's lightning shows and booms, but strikes nothing (no fires, no hurt neighbours).
                bolt.setVisualOnly(true);
                bolt.moveTo(cloud.x + (level.random.nextDouble() - 0.5) * spread * 2, top, cloud.z + (level.random.nextDouble() - 0.5) * spread * 2);
                level.addFreshEntity(bolt);
            }
        }
        if (now % 20 != 0) return;
        double r2 = o.radius() * o.radius();
        for (int i = 0; i < (int) Math.max(8, o.radius() * 2); i++) {
            double dx = (level.random.nextDouble() * 2 - 1) * o.radius(), dz = (level.random.nextDouble() * 2 - 1) * o.radius();
            if (dx * dx + dz * dz > r2) continue;
            BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                    BlockPos.containing(o.center().x + dx, 0, o.center().z + dz));
            BlockState below = level.getBlockState(at.below());
            if (below.getBlock() instanceof net.minecraft.world.level.block.FarmBlock && below.getValue(net.minecraft.world.level.block.FarmBlock.MOISTURE) < 7) {
                level.setBlock(at.below(), below.setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7), 2);
            }
            BlockState here = level.getBlockState(at);
            here.getBlock().handlePrecipitation(here, level, at, Biome.Precipitation.RAIN);
            below.getBlock().handlePrecipitation(below, level, at.below(), Biome.Precipitation.RAIN);
        }
        AABB under = new AABB(o.center(), o.center()).inflate(o.radius(), 24, o.radius());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, under, e -> e.isOnFire() && level.canSeeSky(e.blockPosition()))) e.clearFire();
    }

    static void vigil(MinecraftServer server, UUID owner, Vigil v) {
        ServerPlayer p = server.getPlayerList().getPlayer(owner);
        Circle c = CIRCLES.get(owner);
        if (p == null || c == null || !p.isAlive() || !c.holds(p)) {
            // A broken vigil: nothing is spent.
            VIGILS.remove(owner);
            if (p != null) Juice.sound(p, "refuse", 0.8f, 0.8f);
            return;
        }
        long now = c.level.getGameTime();
        c.level.sendParticles(ParticleTypes.ENCHANT, p.getX(), p.getY() + 1.5, p.getZ(), 6, 0.4, 0.4, 0.4, 0.5);
        if (now < v.until()) return;
        VIGILS.remove(owner);
        complete(p, c, v);
    }

    static void complete(ServerPlayer p, Circle c, Vigil v) {
        Ritual r = v.ritual();
        double offered = RitualMath.offerings(r, offerings(c));
        int lit = candles(c);
        if (offered <= 0 || lit < r.candles() || !r.window().open(c.level.getDayTime())) {
            Juice.sound(p, "refuse", 0.8f, 0.8f);
            return;
        }
        List<ServerPlayer> performers = new ArrayList<>();
        for (ServerPlayer o : c.level.players()) if (c.holds(o) && o.isAlive()) performers.add(o);
        double s = RitualMath.strength(r, offered, lit, performers.size(), c.blood);
        consume(c, r);
        c.blood = 0;
        perform(p, c, v, r, s, performers);
        ItemStack stack = ThrallService.relicStack(p, v.seed());
        Grimoire g = read(stack);
        save(p, stack, g.done());
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ritualist");
        if (r == Ritual.GREAT_RITE) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ritualist_mythic");
        for (ServerPlayer o : performers) {
            Juice.banner(o, Component.translatable("panel.relicforge.ritual.name." + r.id()), null, CANDLE_RGB, "ready");
        }
        c.level.playSound(null, c.center.x, c.center.y, c.center.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 0.8f);
        ring(c.level, c.center, c.radius, 64, true);
    }

    static void perform(ServerPlayer p, Circle c, Vigil v, Ritual r, double s, List<ServerPlayer> performers) {
        ServerLevel level = c.level;
        double reach = v.spec().reach();
        switch (r) {
            case KINDLING -> {
                for (ServerPlayer o : performers) {
                    o.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, (int) (3000 * s), 0));
                    o.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, (int) (3000 * s), s >= 2.5 ? 1 : 0));
                }
            }
            case MENDING -> {
                for (ServerPlayer o : performers) {
                    o.setHealth(o.getMaxHealth());
                    for (MobEffectInstance fx : List.copyOf(o.getActiveEffects())) {
                        if (fx.getEffect().getCategory() == MobEffectCategory.HARMFUL) o.removeEffect(fx.getEffect());
                    }
                    o.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) (600 * s), 0));
                }
            }
            case BOUNTY -> bounty(p, c, reach, s);
            case WARDING_LIGHT -> WARDS.add(new Ward(level, c.center, reach * 1.5, level.getGameTime() + (long) (6000 * s)));
            case RAIN_CALL -> {
                if (level.dimensionType().hasSkyLight()) {
                    CLOUDS.removeIf(o -> o.level() == level && o.center().distanceTo(c.center) < 4);
                    CLOUDS.add(new Cloud(level, c.center, Math.max(8, reach * 1.5), level.getGameTime() + (long) (DAY * Math.min(2, s)), s >= 2.5, v.seed()));
                }
            }
            case HEX -> {
                AABB box = new AABB(c.center, c.center).inflate(reach * 1.5, 16, reach * 1.5);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e instanceof Enemy && e.isAlive())) {
                    int ticks = (int) (2400 * s * (com.jams.relicforge.blight.Blight.get(e) != null ? 2 : 1));
                    e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1));
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 0));
                    level.sendParticles(ParticleTypes.WITCH, e.getX(), e.getY() + e.getBbHeight(), e.getZ(), 6, 0.2, 0.2, 0.2, 0);
                }
            }
            case GUARDIAN -> guardian(c, s);
            case GREAT_RITE -> {
                Grimoire g = read(ThrallService.relicStack(p, v.seed()));
                GreatRites.of(p.server).begin(level, p, c.center, reach, g.biome(), level.getGameTime() + DAY);
            }
        }
    }

    static void bounty(ServerPlayer p, Circle c, double reach, double s) {
        ServerLevel level = c.level;
        int r = (int) reach, grown = 0, passes = (int) Math.ceil(2 * s);
        BlockPos base = BlockPos.containing(c.center);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-r, -4, -r), base.offset(r, 4, r))) {
            if (grown >= 400) break;
            BlockState st = level.getBlockState(pos);
            if (!(st.getBlock() instanceof BonemealableBlock b) || st.getBlock() instanceof net.minecraft.world.level.block.GrassBlock) continue;
            if (!(st.getBlock() instanceof net.minecraft.world.level.block.CropBlock || st.getBlock() instanceof net.minecraft.world.level.block.StemBlock
                    || st.getBlock() instanceof net.minecraft.world.level.block.SweetBerryBushBlock || st.getBlock() instanceof net.minecraft.world.level.block.CocoaBlock)) continue;
            BlockPos at = pos.immutable();
            for (int i = 0; i < passes; i++) {
                BlockState now = level.getBlockState(at);
                if (!(now.getBlock() instanceof BonemealableBlock bb) || !bb.isValidBonemealTarget(level, at, now, false)) break;
                bb.performBonemeal(level, level.random, at, now);
            }
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 2, 0.3, 0.2, 0.3, 0);
            grown++;
        }
    }

    static void guardian(Circle c, double s) {
        IronGolem g = EntityType.IRON_GOLEM.create(c.level);
        if (g == null) return;
        g.moveTo(c.center.x, c.center.y, c.center.z, 0, 0);
        g.setPlayerCreated(true);
        g.setPersistenceRequired();
        var health = g.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && s > 1) health.addPermanentModifier(new AttributeModifier(GUARDIAN_HEALTH, "Ritual guardian", s - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
        g.setHealth(g.getMaxHealth());
        CompoundTag t = new CompoundTag();
        t.putDouble("x", c.center.x);
        t.putDouble("y", c.center.y);
        t.putDouble("z", c.center.z);
        t.putLong("until", c.level.getGameTime() + DAY);
        g.getPersistentData().put(GUARDIAN, t);
        c.level.addFreshEntity(g);
        c.level.sendParticles(ParticleTypes.END_ROD, c.center.x, c.center.y + 1, c.center.z, 30, 0.6, 1, 0.6, 0.05);
    }

    /** Guardians keep to their circle, and go when their day is over. */
    static void guardians(long now) {
        for (IronGolem g : GUARDIANS.values()) {
            if (!g.isAlive() || g.isRemoved()) {
                GUARDIANS.remove(g.getUUID());
                continue;
            }
            CompoundTag t = g.getPersistentData().getCompound(GUARDIAN);
            if (g.level().getGameTime() > t.getLong("until")) {
                ((ServerLevel) g.level()).sendParticles(ParticleTypes.POOF, g.getX(), g.getY() + 1, g.getZ(), 20, 0.5, 1, 0.5, 0.02);
                g.discard();
                GUARDIANS.remove(g.getUUID());
                continue;
            }
            Vec3 home = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
            double d = g.position().distanceTo(home);
            if (d > GUARDIAN_LEASH * 2) g.teleportTo(home.x, home.y, home.z);
            else if (d > GUARDIAN_LEASH && (g.getTarget() == null || g.getTarget().position().distanceTo(home) > GUARDIAN_LEASH)) {
                g.setTarget(null);
                g.getNavigation().moveTo(home.x, home.y, home.z, 1.0);
            }
        }
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof IronGolem g && g.getPersistentData().contains(GUARDIAN)) {
            GUARDIANS.put(g.getUUID(), g);
        }
    }

    /** Warding light: no monster rises round the circle while it lasts. */
    @SubscribeEvent
    public static void spawning(MobSpawnEvent.SpawnPlacementCheck event) {
        if (WARDS.isEmpty() || event.getEntityType().getCategory() != MobCategory.MONSTER) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Vec3 at = Vec3.atCenterOf(event.getPos());
        for (Ward w : WARDS) {
            if (w.level() == level && w.center().distanceToSqr(at) <= w.radius() * w.radius()) {
                event.setResult(Event.Result.DENY);
                return;
            }
        }
    }

    // --- anointing and the vigil motif -----------------------------------------------------------------------

    /** The anoint payload: what it hits is an offering for a while. */
    public static void anoint(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (!target.isAlive() || target instanceof Player) return;
        ANOINTED.put(target.getUUID(), ctx.level().getGameTime() + Math.round(e.num("seconds", RitualistRite.ANOINT_SECONDS) * 20));
        ctx.level().sendParticles(ParticleTypes.WAX_ON, target.getX(), target.getY() + target.getBbHeight(), target.getZ(), 5, 0.2, 0.1, 0.2, 0);
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        Long until = ANOINTED.remove(event.getEntity().getUUID());
        LivingEntity dead = event.getEntity();
        if (until == null || dead.level().getGameTime() > until) return;
        for (Circle c : CIRCLES.values()) {
            if (c.holds(dead)) {
                c.blood++;
                c.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, dead.getX(), dead.getY() + 0.5, dead.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
                return;
            }
        }
    }

    /** The vigil motif: standing in your own vigil circle, your relics hit harder. */
    public static double hitMultiplier(CastContext ctx, LivingEntity target) {
        if (!(ctx.caster() instanceof ServerPlayer p)) return 1;
        Circle c = CIRCLES.get(p.getUUID());
        return c != null && c.vigil && c.holds(p) ? 1 + RitualSpec.VIGIL_BONUS : 1;
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CIRCLES.remove(event.getEntity().getUUID());
        VIGILS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        CIRCLES.clear();
        VIGILS.clear();
        WARDS.clear();
        CLOUDS.clear();
        ANOINTED.clear();
        GUARDIANS.clear();
    }

    // --- the great rite --------------------------------------------------------------------------------------

    /** Great rites under way, saved with the world: where, how far, what land, and when it comes back. */
    static final class GreatRites extends SavedData {
        static final String NAME = "relicforge_great_rites";
        final List<CompoundTag> rites = new ArrayList<>();

        static GreatRites of(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(GreatRites::load, GreatRites::new, NAME);
        }

        void begin(ServerLevel level, @Nullable LivingEntity by, Vec3 center, double radius, String biome, long until) {
            Holder<Biome> to = biome(level, biome);
            if (to == null) return;
            // Claims hold (audit P2): a chunk whose ground the performer may not edit keeps its land.
            long[] kept = refused(level, by, center.x, center.z, radius);
            CompoundTag t = new CompoundTag();
            t.putLongArray("kept", kept);
            t.putString("dim", level.dimension().location().toString());
            t.putDouble("x", center.x);
            t.putDouble("z", center.z);
            t.putDouble("r", radius);
            t.putLong("until", until);
            rites.add(t);
            setDirty();
            change(level, center.x, center.z, radius, (x, y, z, sampler) -> to, kept);
        }

        /** The chunks in the rite's reach whose middle ground {@code by} may not edit (claims, spawn protection). */
        static long[] refused(ServerLevel level, @Nullable LivingEntity by, double cx, double cz, double radius) {
            List<Long> out = new ArrayList<>();
            int minX = (int) Math.floor(cx - radius) >> 4, maxX = (int) Math.floor(cx + radius) >> 4;
            int minZ = (int) Math.floor(cz - radius) >> 4, maxZ = (int) Math.floor(cz + radius) >> 4;
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos mid = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            new BlockPos((x << 4) + 8, 0, (z << 4) + 8)).below();
                    if (!com.jams.relicforge.cast.Casters.mayEdit(level, by, mid, null)) out.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
                }
            }
            return out.stream().mapToLong(Long::longValue).toArray();
        }

        void expire(MinecraftServer server) {
            boolean any = false;
            for (CompoundTag t : List.copyOf(rites)) {
                ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(t.getString("dim"))));
                if (level == null) {
                    rites.remove(t);
                    any = true;
                    continue;
                }
                if (level.getGameTime() < t.getLong("until")) continue;
                // The land as the world made it.
                var source = level.getChunkSource().getGenerator().getBiomeSource();
                change(level, t.getDouble("x"), t.getDouble("z"), t.getDouble("r"), source::getNoiseBiome, t.getLongArray("kept"));
                rites.remove(t);
                any = true;
            }
            if (any) setDirty();
        }

        /** Every 4x4 biome cell within {@code radius} of the centre (all heights) takes the biome {@code to} gives. */
        static void change(ServerLevel level, double cx, double cz, double radius, BiomeResolver to, long[] kept) {
            java.util.Set<Long> skip = new java.util.HashSet<>();
            for (long k : kept) skip.add(k);
            var sampler = level.getChunkSource().randomState().sampler();
            List<ChunkAccess> changed = new ArrayList<>();
            int minX = (int) Math.floor(cx - radius) >> 4, maxX = (int) Math.floor(cx + radius) >> 4;
            int minZ = (int) Math.floor(cz - radius) >> 4, maxZ = (int) Math.floor(cz + radius) >> 4;
            double r2 = radius * radius;
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (skip.contains(net.minecraft.world.level.ChunkPos.asLong(x, z))) continue;
                    ChunkAccess chunk = level.getChunk(x, z);
                    chunk.fillBiomesFromNoise((qx, qy, qz, s) -> {
                        double dx = (qx << 2) + 2 - cx, dz = (qz << 2) + 2 - cz;
                        return dx * dx + dz * dz <= r2 ? to.getNoiseBiome(qx, qy, qz, sampler) : chunk.getNoiseBiome(qx, qy, qz);
                    }, sampler);
                    chunk.setUnsaved(true);
                    changed.add(chunk);
                }
            }
            level.getChunkSource().chunkMap.resendBiomesForChunks(changed);
        }

        @Nullable
        static Holder<Biome> biome(ServerLevel level, String id) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) return null;
            return level.registryAccess().registryOrThrow(Registries.BIOME).getHolder(ResourceKey.create(Registries.BIOME, rl)).orElse(null);
        }

        static GreatRites load(CompoundTag tag) {
            GreatRites g = new GreatRites();
            for (Tag t : tag.getList("rites", Tag.TAG_COMPOUND)) g.rites.add((CompoundTag) t);
            return g;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag l = new ListTag();
            l.addAll(rites);
            tag.put("rites", l);
            return tag;
        }
    }
}
