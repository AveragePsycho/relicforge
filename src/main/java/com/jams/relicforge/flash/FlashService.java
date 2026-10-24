package com.jams.relicforge.flash;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.flash.FlashAim;
import com.jams.relicforge.core.flash.FlashNet;
import com.jams.relicforge.core.flash.FlashPanel;
import com.jams.relicforge.core.flash.FlashSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.FlashMarksRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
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
import java.util.function.Function;

/**
 * Flash Marks in play (cornerstone idea 30, core.rite.FlashMarksRite). Thrown blades fly as item props (cast.Props)
 * stepped by the server; where one sticks is a mark, kept in memory only (a bearer's marks go when they log out). A
 * mark on a creature is the blade riding it, so it goes where the creature goes. Inked weapons are on the relic's stack
 * (core.flash.FlashNet) and in the weapon's own tag; whoever carries an inked weapon (any player online) is a mark.
 * Every flash lands on a spot the body fits, on the near side of walls, and never crosses into or out of the mod's own
 * worlds (dimension.DimensionTravel).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FlashService {
    private FlashService() {}

    /** The stack tag holding the inks on the relic; the tag an inked weapon carries. */
    public static final String TAG = "RelicFlash", INK_TAG = "RelicFlashInk";

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            FlashSpec spec = FlashSpec.of(rite);
            if (FlashMarksRite.FLASH.equals(action)) {
                Target t = target(p, ctx.genome(), spec, true);
                if (t != null) flash(p, ctx, spec, t);
            } else {
                throwBlade(p, ctx, spec);
            }
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (!FlashMarksRite.FLASH.equals(action)) return null;
            return target(player, genome, FlashSpec.of(rite), false) == null ? Component.translatable("message.relicforge.flash_marks.none") : null;
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return FlashMarksRite.actions();
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            FlashSpec spec = FlashSpec.of(rite);
            List<FlashPanel.Spot> spots = new ArrayList<>();
            for (Mark m : marks(player.getUUID())) {
                Entity on = m.creature == null ? null : entity(player.server, m.dim, m.creature);
                Map<String, Object> where;
                if (!m.dim.equals(player.level().dimension())) where = Txt.of("panel.relicforge.flash_marks.elsewhere", Txt.lit(m.dim.location().getPath()));
                else if (on != null) where = Txt.of("panel.relicforge.flash_marks.on", Txt.lit(on.getName().getString()));
                else where = Txt.of("panel.relicforge.flash_marks.away", (int) Math.round(m.at.distanceTo(player.position())));
                spots.add(new FlashPanel.Spot("m" + m.id, where));
            }
            FlashNet net = net(stack);
            List<FlashPanel.Inked> inks = new ArrayList<>();
            for (FlashNet.Ink i : net.inks()) {
                LivingEntity holder = holder(player.server, player.getUUID(), genome.seed(), i.id());
                Map<String, Object> who = holder == null ? null : Txt.lit(holder.getName().getString());
                inks.add(new FlashPanel.Inked(i.id(), i.name(), who));
                if (holder != null && holder != player) {
                    Map<String, Object> where = holder.level() == player.level() ? Txt.of("panel.relicforge.flash_marks.on", Txt.lit(holder.getName().getString()))
                            : Txt.of("panel.relicforge.flash_marks.elsewhere", Txt.lit(holder.level().dimension().location().getPath()));
                    spots.add(new FlashPanel.Spot(FlashPanel.INK + i.id(), where));
                }
            }
            ItemStack held = player.getMainHandItem();
            Map<String, Object> holding = inkable(held) ? Txt.lit(held.getHoverName().getString()) : null;
            return FlashPanel.page(spec, spots, inks, holding, AIMS.getOrDefault(player.getUUID(), FlashPanel.LOOK));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            FlashSpec spec = FlashSpec.of(rite);
            String w = action.widget();
            if (w.equals(FlashPanel.AIM)) {
                AIMS.put(player.getUUID(), action.value());
            } else if (w.startsWith(FlashPanel.PULL)) {
                String id = w.substring(FlashPanel.PULL.length());
                for (Iterator<Mark> it = marks(player.getUUID()).iterator(); it.hasNext(); ) {
                    Mark m = it.next();
                    if (!("m" + m.id).equals(id)) continue;
                    Props.remove(m.prop);
                    it.remove();
                }
            } else if (w.startsWith(FlashPanel.WIPE)) {
                try {
                    setNet(player, stack, net(stack).wipe(Integer.parseInt(w.substring(FlashPanel.WIPE.length()))));
                } catch (NumberFormatException ignored) {
                    // not one of ours
                }
            } else if (w.equals(FlashPanel.INK)) {
                ItemStack held = player.getMainHandItem();
                if (!inkable(held)) return;
                FlashNet net = net(stack);
                CompoundTag ink = new CompoundTag();
                ink.putUUID("Owner", player.getUUID());
                ink.putLong("Relic", genome.seed());
                ink.putInt("Id", net.nextId());
                held.getOrCreateTag().put(INK_TAG, ink);
                setNet(player, stack, net.ink(held.getHoverName().getString(), spec.inks()));
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.7f);
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.6f);
            }
        }
    };

    // --- inks -------------------------------------------------------------------------------------------------------

    public static FlashNet net(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? FlashNet.NEW : FlashNet.fromJson(tag.getString(TAG));
    }

    static void setNet(Player p, ItemStack stack, FlashNet n) {
        if (stack.isEmpty() || n.equals(net(stack))) return;
        stack.getOrCreateTag().putString(TAG, n.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    /** A weapon (or any one-of item that isn't a relic) can take ink. */
    static boolean inkable(ItemStack s) {
        return !s.isEmpty() && s.getMaxStackSize() == 1 && !(s.getItem() instanceof RelicItem);
    }

    private static boolean inked(ItemStack s, UUID owner, long seed, int id) {
        CompoundTag t = s.getTag();
        if (t == null || !t.contains(INK_TAG)) return false;
        CompoundTag ink = t.getCompound(INK_TAG);
        return ink.hasUUID("Owner") && ink.getUUID("Owner").equals(owner) && ink.getLong("Relic") == seed && ink.getInt("Id") == id;
    }

    /** Whoever online carries the weapon with this ink, or null. */
    @Nullable
    static LivingEntity holder(MinecraftServer server, UUID owner, long seed, int id) {
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            if (o.isSpectator()) continue;
            var inv = o.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) if (inked(inv.getItem(i), owner, seed, id)) return o;
        }
        return null;
    }

    // --- marks ------------------------------------------------------------------------------------------------------

    private static final class Mark {
        final int id;
        final ResourceKey<Level> dim;
        final Vec3 at;
        final Direction face;
        @Nullable final UUID creature;
        final long until;
        final Quaternionf turn;
        Entity prop;

        Mark(int id, ResourceKey<Level> dim, Vec3 at, Direction face, @Nullable UUID creature, long until, Quaternionf turn, Entity prop) {
            this.id = id;
            this.dim = dim;
            this.at = at;
            this.face = face;
            this.creature = creature;
            this.until = until;
            this.turn = turn;
            this.prop = prop;
        }
    }

    private static final Map<UUID, List<Mark>> MARKS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> AIMS = new ConcurrentHashMap<>();
    private static int nextMark = 1;

    static List<Mark> marks(UUID owner) {
        return MARKS.computeIfAbsent(owner, k -> new ArrayList<>());
    }

    @Nullable
    private static Entity entity(MinecraftServer server, ResourceKey<Level> dim, UUID id) {
        ServerLevel level = server.getLevel(dim);
        return level == null ? null : level.getEntity(id);
    }

    private static void addMark(ServerPlayer owner, FlashSpec spec, Mark m) {
        List<Mark> mine = marks(owner.getUUID());
        mine.add(m);
        while (mine.size() > spec.marks()) {
            Props.remove(mine.get(0).prop);
            mine.remove(0);
        }
    }

    /** Puts a mark on {@code e} for {@code owner}: the blade, stuck in it, riding along. */
    static void markCreature(ServerPlayer owner, RelicGenome genome, FlashSpec spec, LivingEntity e, Quaternionf turn) {
        if (!(e.level() instanceof ServerLevel level)) return;
        List<Mark> mine = marks(owner.getUUID());
        for (Iterator<Mark> it = mine.iterator(); it.hasNext(); ) {
            Mark m = it.next();
            if (e.getUUID().equals(m.creature)) {
                Props.remove(m.prop);
                it.remove();
            }
        }
        Entity prop = blade(level, e.position(), turn, 0.45f);
        if (prop != null) prop.startRiding(e, true);
        addMark(owner, spec, new Mark(nextMark++, level.dimension(), e.position(), Direction.UP, e.getUUID(), level.getGameTime() + spec.seconds() * 20L, turn, prop));
        Visuals.send(level, VfxPacket.Kind.MARKS, genome, e.position(), e.position().add(0, e.getBbHeight(), 0), e.getBbWidth(), 1);
    }

    @Nullable
    private static Display.ItemDisplay blade(ServerLevel level, Vec3 at, Quaternionf turn, float scale) {
        return Props.item(level, at, new ItemStack(Items.IRON_SWORD), scale, turn, false);
    }

    /** A blade's look along {@code v}: the sword model's diagonal blade laid along +z, then turned to point that way. */
    static Quaternionf along(Vec3 v) {
        Vec3 n = v.lengthSqr() < 1e-9 ? new Vec3(0, 0, 1) : v.normalize();
        Quaternionf base = new Quaternionf().rotateY((float) Math.toRadians(-90)).rotateZ((float) Math.toRadians(-45));
        return new Quaternionf().rotateY((float) Math.atan2(n.x, n.z)).rotateX((float) -Math.asin(Math.max(-1, Math.min(1, n.y)))).mul(base);
    }

    // --- blades in flight ---------------------------------------------------------------------------------------------

    private static final class Blade {
        final UUID owner;
        final CastContext ctx;
        final FlashSpec spec;
        final ResourceKey<Level> dim;
        Vec3 pos, vel;
        int age;
        final Display.ItemDisplay prop;

        Blade(ServerPlayer p, CastContext ctx, FlashSpec spec, Vec3 pos, Vec3 vel, Display.ItemDisplay prop) {
            this.owner = p.getUUID();
            this.ctx = ctx.withIntensity(1.0);
            this.spec = spec;
            this.dim = p.level().dimension();
            this.pos = pos;
            this.vel = vel;
            this.prop = prop;
        }
    }

    private static final List<Blade> BLADES = new ArrayList<>();

    static void throwBlade(ServerPlayer p, CastContext ctx, FlashSpec spec) {
        ServerLevel level = p.serverLevel();
        Vec3 look = p.getLookAngle();
        Vec3 from = p.getEyePosition().add(look.scale(0.5)).subtract(0, 0.15, 0);
        Vec3 vel = look.scale(FlashSpec.SPEED);
        Display.ItemDisplay prop = blade(level, from, along(vel), 0.55f);
        if (prop == null) return;
        BLADES.add(new Blade(p, ctx, spec, from, vel, prop));
        RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.7f, 1.6f);
    }

    private static void tickBlades(MinecraftServer server) {
        for (Iterator<Blade> it = BLADES.iterator(); it.hasNext(); ) {
            Blade b = it.next();
            ServerLevel level = server.getLevel(b.dim);
            ServerPlayer owner = server.getPlayerList().getPlayer(b.owner);
            if (level == null || owner == null || b.prop.isRemoved() || ++b.age > FlashSpec.FLIGHT) {
                Props.remove(b.prop);
                it.remove();
                continue;
            }
            Vec3 to = b.pos.add(b.vel);
            BlockHitResult wall = level.clip(new ClipContext(b.pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            Vec3 end = wall.getType() == HitResult.Type.BLOCK ? wall.getLocation() : to;
            LivingEntity struck = null;
            double best = Double.MAX_VALUE;
            for (LivingEntity e : Targeting.alongRay(b.ctx, b.pos, end, 0.3)) {
                if (e == owner || Allies.mount(owner, e)) continue;
                double d = e.getBoundingBox().getCenter().distanceToSqr(b.pos);
                if (d < best) {
                    best = d;
                    struck = e;
                }
            }
            Quaternionf turn = along(b.vel);
            if (struck != null) {
                if (!Allies.of(owner, struck)) {
                    AfflictionService.damage(b.ctx, struck, b.ctx.profile().damage() * FlashSpec.BLADE_SHARE);
                    RelicSounds.play(level, struck.getX(), struck.getY(), struck.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8f, 1.4f);
                }
                markCreature(owner, b.ctx.genome(), b.spec, struck, turn);
                Props.remove(b.prop);
                it.remove();
                continue;
            }
            if (wall.getType() == HitResult.Type.BLOCK) {
                Vec3 at = wall.getLocation().subtract(b.vel.normalize().scale(-0.15));
                Props.move(b.prop, at);
                Props.turn(b.prop, turn, 0.55f, 0);
                addMark(owner, b.spec, new Mark(nextMark++, b.dim, wall.getLocation(), wall.getDirection(), null, level.getGameTime() + b.spec.seconds() * 20L, turn, b.prop));
                RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.PLAYERS, 0.8f, 1.3f);
                it.remove();
                continue;
            }
            b.pos = to;
            b.vel = b.vel.add(0, -FlashSpec.DROP, 0);
            Props.move(b.prop, b.pos);
            if (b.age % 2 == 0) Props.turn(b.prop, along(b.vel), 0.55f, 2);
        }
    }

    private static void tickMarks(MinecraftServer server) {
        for (Map.Entry<UUID, List<Mark>> en : MARKS.entrySet()) {
            for (Iterator<Mark> it = en.getValue().iterator(); it.hasNext(); ) {
                Mark m = it.next();
                ServerLevel level = server.getLevel(m.dim);
                if (level == null || level.getGameTime() >= m.until) {
                    Props.remove(m.prop);
                    it.remove();
                    continue;
                }
                if (m.creature != null) {
                    Entity e = level.getEntity(m.creature);
                    if (!(e instanceof LivingEntity l) || !l.isAlive()) {
                        // Gone: dead, or out of the world (a player off to another one takes the blade with them)
                        Entity elsewhere = e == null ? anywhere(server, m.creature) : null;
                        if (elsewhere instanceof LivingEntity moved && moved.isAlive()) {
                            Props.remove(m.prop);
                            Mark again = new Mark(m.id, moved.level().dimension(), moved.position(), Direction.UP, m.creature, m.until, m.turn,
                                    blade((ServerLevel) moved.level(), moved.position(), m.turn, 0.45f));
                            if (again.prop != null) again.prop.startRiding(moved, true);
                            en.getValue().set(en.getValue().indexOf(m), again);
                            continue;
                        }
                        Props.remove(m.prop);
                        it.remove();
                        continue;
                    }
                    if (m.prop == null || m.prop.isRemoved() || m.prop.level() != level) {
                        Props.remove(m.prop);
                        m.prop = blade(level, e.position(), m.turn, 0.45f);
                        if (m.prop != null) m.prop.startRiding(e, true);
                    } else if (m.prop.getVehicle() != e && !m.prop.startRiding(e, true)) {
                        Props.move(m.prop, e.position().add(0, e.getBbHeight() * 0.75, 0));
                    }
                } else if ((m.prop == null || m.prop.isRemoved()) && level.isLoaded(BlockPos.containing(m.at))) {
                    m.prop = blade(level, m.at, m.turn, 0.55f);
                }
            }
        }
    }

    @Nullable
    private static Entity anywhere(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    // --- flashing --------------------------------------------------------------------------------------------------------

    /** Where a flash goes: its world, the spot, the creature it's beside (or null), and the thrown mark it uses (or null). */
    private record Target(ServerLevel level, Vec3 dest, @Nullable LivingEntity on, @Nullable Mark mark, float yaw) {}

    /** Where the next flash goes, or null for nowhere. {@code take}: a mark picked on the panel is used up. */
    @Nullable
    static Target target(ServerPlayer p, RelicGenome genome, FlashSpec spec, boolean take) {
        MinecraftServer server = p.server;
        String aim = AIMS.getOrDefault(p.getUUID(), FlashPanel.LOOK);
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        FlashNet net = stack.isEmpty() ? FlashNet.NEW : net(stack);
        // Picked on the panel.
        if (!aim.equals(FlashPanel.LOOK)) {
            Target t = null;
            if (aim.startsWith(FlashPanel.INK)) {
                try {
                    int id = Integer.parseInt(aim.substring(FlashPanel.INK.length()));
                    LivingEntity h = net.has(id) ? holder(server, p.getUUID(), genome.seed(), id) : null;
                    if (h != null && h != p) t = beside(p, h, null);
                } catch (NumberFormatException ignored) {
                    // a stale pick
                }
            } else {
                for (Mark m : marks(p.getUUID())) if (("m" + m.id).equals(aim)) t = toMark(p, m);
            }
            if (t != null && reachable(p, spec, t)) {
                if (take) AIMS.remove(p.getUUID());
                return t;
            }
            if (take) AIMS.remove(p.getUUID());
        }
        // The one nearest the look, in this world.
        List<FlashAim.Candidate> here = new ArrayList<>();
        Map<String, Mark> byId = new java.util.HashMap<>();
        Map<String, LivingEntity> holders = new java.util.HashMap<>();
        for (Mark m : marks(p.getUUID())) {
            if (!m.dim.equals(p.level().dimension())) continue;
            Vec3 at = m.at;
            if (m.creature != null) {
                Entity e = p.serverLevel().getEntity(m.creature);
                if (e == null) continue;
                at = e.getBoundingBox().getCenter();
            }
            here.add(new FlashAim.Candidate("m" + m.id, at.x, at.y, at.z));
            byId.put("m" + m.id, m);
        }
        for (FlashNet.Ink i : net.inks()) {
            LivingEntity h = holder(server, p.getUUID(), genome.seed(), i.id());
            if (h == null || h == p || h.level() != p.level()) continue;
            Vec3 at = h.getBoundingBox().getCenter();
            here.add(new FlashAim.Candidate(FlashPanel.INK + i.id(), at.x, at.y, at.z));
            holders.put(FlashPanel.INK + i.id(), h);
        }
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        String pick = FlashAim.pick(here, eye.x, eye.y, eye.z, look.x, look.y, look.z, FlashSpec.CONE, spec.reach());
        if (pick == null) return null;
        Target t = holders.containsKey(pick) ? beside(p, holders.get(pick), null) : toMark(p, byId.get(pick));
        return t != null && reachable(p, spec, t) ? t : null;
    }

    private static boolean reachable(ServerPlayer p, FlashSpec spec, Target t) {
        if (t.level() == p.level()) return t.dest().distanceTo(p.position()) <= spec.reach() + 4;
        return spec.worlds() && !DimensionTravel.ours(p.level().dimension()) && !DimensionTravel.ours(t.level().dimension());
    }

    @Nullable
    private static Target toMark(ServerPlayer p, Mark m) {
        ServerLevel level = p.server.getLevel(m.dim);
        if (level == null) return null;
        if (m.creature != null) {
            Entity e = level.getEntity(m.creature);
            return e instanceof LivingEntity l && l.isAlive() ? beside(p, l, m) : null;
        }
        if (!level.getWorldBorder().isWithinBounds(BlockPos.containing(m.at))) return null;
        level.getChunk(BlockPos.containing(m.at));
        Vec3 n = Vec3.atLowerCornerOf(m.face.getNormal());
        Vec3 base = switch (m.face) {
            case UP -> m.at;
            case DOWN -> m.at.subtract(0, p.getBbHeight() + 0.1, 0);
            default -> m.at.add(n.scale(0.5 + p.getBbWidth() / 2)).subtract(0, p.getBbHeight() / 2, 0);
        };
        Vec3 fit = fit(level, p, base);
        return fit == null ? null : new Target(level, fit, null, m, p.getYRot());
    }

    /** Beside {@code e} (behind it, for a foe), on its side of any wall. */
    @Nullable
    private static Target beside(ServerPlayer p, LivingEntity e, @Nullable Mark m) {
        if (!(e.level() instanceof ServerLevel level)) return null;
        boolean foe = Allies.foe(p, e) && !(e instanceof Player && Allies.of(p, e));
        Vec3 back = Vec3.directionFromRotation(0, e.yBodyRot).scale(-1);
        Vec3 toward = p.position().subtract(e.position()).multiply(1, 0, 1);
        Vec3 side = foe || e.level() != p.level() || toward.lengthSqr() < 1e-4 ? back : toward.normalize();
        Vec3 dest = e.position().add(side.scale(1.4 + e.getBbWidth() / 2));
        Vec3 fit = fit(level, p, dest);
        if (fit == null) return null;
        BlockHitResult wall = level.clip(new ClipContext(e.getBoundingBox().getCenter(), fit.add(0, p.getBbHeight() / 2, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (wall.getType() != HitResult.Type.MISS) return null;
        Vec3 face = e.position().subtract(fit);
        return new Target(level, fit, e, m, (float) Math.toDegrees(Math.atan2(-face.x, face.z)));
    }

    /** A spot near {@code at} the body fits, loaded and inside the border, trying a little higher and lower; null for none. */
    @Nullable
    static Vec3 fit(ServerLevel level, LivingEntity e, Vec3 at) {
        for (double dy : new double[] {0, 0.5, 1.0, -0.5, 1.5, -1.0}) {
            for (double[] d : new double[][] {{0, 0}, {0.6, 0}, {-0.6, 0}, {0, 0.6}, {0, -0.6}}) {
                Vec3 feet = at.add(d[0], dy, d[1]);
                BlockPos pos = BlockPos.containing(feet);
                if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos) || feet.y <= level.getMinBuildHeight()) continue;
                if (level.noCollision(e, e.getBoundingBox().move(feet.subtract(e.position())))) return feet;
            }
        }
        return null;
    }

    /** Where each bearer last flashed from (the afterimage stays there), and when. */
    private record Origin(ResourceKey<Level> dim, Vec3 at, long tick) {}

    private static final Map<UUID, Origin> ORIGINS = new ConcurrentHashMap<>();

    static void flash(ServerPlayer p, CastContext ctx, FlashSpec spec, Target t) {
        ServerLevel from = p.serverLevel();
        Vec3 was = p.position();
        boolean across = t.level() != from;
        List<LivingEntity> carried = new ArrayList<>();
        if (spec.carry()) {
            for (LivingEntity e : from.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(FlashSpec.TOUCH),
                    e -> e != p && e.isAlive() && !e.isSpectator() && Allies.of(p, e) && !(e instanceof Enemy) && !e.isPassenger()
                            && !com.jams.relicforge.cast.EffectPrimitives.boss(e) && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
                if (e != t.on()) carried.add(e);
            }
        }
        ORIGINS.put(p.getUUID(), new Origin(from.dimension(), was, from.getGameTime()));
        p.stopRiding();
        move(p, t.level(), t.dest(), t.yaw(), p.getXRot());
        for (LivingEntity e : carried) {
            Vec3 off = e.position().subtract(was).multiply(1, 0, 1);
            if (off.length() > 1.5) off = off.normalize().scale(1.5);
            Vec3 spot = fit(t.level(), e, t.dest().add(off));
            if (spot == null) spot = fit(t.level(), e, t.dest());
            if (spot != null) move(e, t.level(), spot, e.getYRot(), e.getXRot());
        }
        Visuals.send(from, VfxPacket.Kind.BLINK, ctx.genome(), was, was, 0.8f, 1);
        Visuals.send(t.level(), VfxPacket.Kind.BLINK, ctx.genome(), t.dest(), t.dest(), 0.8f, 1);
        RelicSounds.play(from, was.x, was.y, was.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.9f, 1.6f);
        RelicSounds.play(t.level(), t.dest().x, t.dest().y, t.dest().z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.9f, 1.2f);
        // A foe's mark is spent with a strike as you arrive behind it.
        if (t.on() != null && t.mark() != null && Allies.foe(p, t.on())) {
            AfflictionService.damage(ctx, t.on(), ctx.profile().damage() * FlashSpec.STRIKE_SHARE);
            Visuals.send(t.level(), VfxPacket.Kind.SWEEP, ctx.genome(), p.getEyePosition(), t.on().getBoundingBox().getCenter(), 1.2f, 1);
            RelicSounds.play(t.level(), t.on().getX(), t.on().getY(), t.on().getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1f, 1.2f);
            Props.remove(t.mark().prop);
            marks(p.getUUID()).remove(t.mark());
        }
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/flash_marks");
        if (across) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/flash_marks_mythic");
    }

    /** Moves {@code e} to {@code at} in {@code level}: within a world as casters move, across one as a waygate sends. */
    static void move(LivingEntity e, ServerLevel level, Vec3 at, float yaw, float pitch) {
        if (e.level() == level) {
            Movement.place(e, level, at, yaw, pitch);
            return;
        }
        if (e instanceof ServerPlayer sp) {
            sp.teleportTo(level, at.x, at.y, at.z, yaw, pitch);
        } else {
            level.getChunk(BlockPos.containing(at));
            e.changeDimension(level, new ITeleporter() {
                @Override
                public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                    return new PortalInfo(at, Vec3.ZERO, yaw, pitch);
                }

                @Override
                public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
                    return false;
                }
            });
        }
        e.fallDistance = 0;
    }

    // --- the payload and the motif --------------------------------------------------------------------------------------

    private static final Map<UUID, Long> BLINKED = new ConcurrentHashMap<>();

    /** flash_mark: you flash to just behind what it hits (at most every {@code every} seconds); a Flash Marks relic you wear marks it. */
    public static void flashMark(CastContext ctx, LivingEntity target, int every) {
        LivingEntity me = ctx.caster();
        if (!(me.level() instanceof ServerLevel level) || ctx.fromAfar()) return;
        long now = level.getGameTime();
        Long last = BLINKED.get(me.getUUID());
        if (last != null && now - last < every * 20L) return;
        BLINKED.put(me.getUUID(), now);
        com.jams.relicforge.effect.Anchors.teleport(ctx, "behind", target, target.position());
        if (me instanceof ServerPlayer p) {
            for (RelicGenome g : SignatureService.equipped(p)) {
                Rite rite = g.signature().rite();
                if (rite != null && FlashMarksRite.ID.equals(rite.kind())) {
                    markCreature(p, ctx.genome(), FlashSpec.of(rite), target, along(target.position().subtract(p.position())));
                    break;
                }
            }
        }
    }

    /** afterimage: an image left where you stood (where you flashed from, if you just did) strikes round it a moment later. */
    public static void afterimage(CastContext ctx, double power) {
        LivingEntity me = ctx.caster();
        if (!(me.level() instanceof ServerLevel level)) return;
        Origin o = ORIGINS.get(me.getUUID());
        ServerLevel there = level;
        Vec3 at = me.position();
        if (o != null && level.getGameTime() - o.tick() <= 2) {
            ServerLevel l = level.getServer().getLevel(o.dim());
            if (l != null) {
                there = l;
                at = o.at();
            }
        }
        final ServerLevel lvl = there;
        final Vec3 spot = at;
        Visuals.send(lvl, VfxPacket.Kind.BLINK, ctx.genome(), spot, spot.add(0, me.getBbHeight(), 0), 0.6f, 0.6f);
        double amount = ctx.profile().damage() * power;
        RelicScheduler.later(FlashSpec.AFTERIMAGE_DELAY, () -> {
            if (!me.isAlive()) return;
            Visuals.send(lvl, VfxPacket.Kind.SWEEP, ctx.genome(), spot.add(0, 1, 0), spot.add(0, 1, 0), (float) FlashSpec.AFTERIMAGE_RADIUS, 1);
            RelicSounds.play(lvl, spot.x, spot.y, spot.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, 1.3f);
            for (LivingEntity e : lvl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(spot, spot).inflate(FlashSpec.AFTERIMAGE_RADIUS),
                    e -> e != me && e.isAlive() && Allies.foe(me, e))) {
                if (e.position().distanceTo(spot) <= FlashSpec.AFTERIMAGE_RADIUS + e.getBbWidth() / 2) AfflictionService.damage(ctx, e, amount);
            }
        });
    }

    // --- events ---------------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (!BLADES.isEmpty()) tickBlades(server);
        if (!MARKS.isEmpty() && server.getTickCount() % 20 == 0) tickMarks(server);
        if (server.getTickCount() % 600 == 0) {
            long now = server.overworld().getGameTime();
            BLINKED.values().removeIf(t -> now - t > 200);
            ORIGINS.values().removeIf(o -> now - o.tick() > 200);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        List<Mark> mine = MARKS.remove(id);
        if (mine != null) for (Mark m : mine) Props.remove(m.prop);
        BLADES.removeIf(b -> {
            if (!b.owner.equals(id)) return false;
            Props.remove(b.prop);
            return true;
        });
        AIMS.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (List<Mark> l : MARKS.values()) for (Mark m : l) Props.remove(m.prop);
        MARKS.clear();
        for (Blade b : BLADES) Props.remove(b.prop);
        BLADES.clear();
        AIMS.clear();
        BLINKED.clear();
        ORIGINS.clear();
    }
}
