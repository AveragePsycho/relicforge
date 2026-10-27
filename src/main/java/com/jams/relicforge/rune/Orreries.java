package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.nav.SandTable;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Scrying Orreries at work (grand works step 3, rf404; design automation/grand-runeworks-design.md 2.3). A frame plinth
 * carved on top, a whole floor ring round it 9 to 15 across, a glass dome over the lot, at least two lenses (glass panes
 * or ice) framed on the ring and a Lattice Ingot framed on the plinth. Its carver stands on the plinth and presses Scry on
 * its Works page: their body lies down on the plinth (a husk in their skin) and their sight leaves it, flying free as a
 * spectator within its reach (2,000 blocks at 9 across, 5,000 at 15; same dimension). The G key brings the page back up
 * wherever they are: fix a bearing where their sight is (a blank Bearing written, for a Lodestar Gate), sense round it
 * (a sand table with the ore veins, caches, creatures and Hives below), or come back. Scrying costs Mana a second from
 * the keystone, more the further out, and wears the lenses (one breaks every ten minutes). A blow on the body, the
 * keystone running dry, the work breaking or its chunk unloading, or leaving: they wake in their body.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Orreries {
    private Orreries() {}

    /** On the player while they scry (survives a crash): where their body lies and their game mode to go back to. */
    static final String TAG = RelicForge.MODID + ".scrying";
    /** Works setting: how long its lenses have been worn (ticks), toward the next one breaking. */
    static final String WEAR = "lens_wear";

    static final class Scry {
        final ServerPlayer player;
        final Gatehouses.End key;
        final Doppelganger husk;
        final Vec3 seat;
        final float yaw;
        final GameType was;
        final double reach;
        boolean ending;
        /** Where the sight last was out in the open: it goes no further into walls than that. */
        Vec3 open;
        /** Chunks the sight may cross, as judged so far (audit 2026-10-25, P3): ground walked before, no one's claim. */
        final Map<Long, Boolean> mayCross = new HashMap<>();

        Scry(ServerPlayer player, Gatehouses.End key, Doppelganger husk, Vec3 seat, float yaw, GameType was, double reach) {
            this.player = player;
            this.key = key;
            this.husk = husk;
            this.seat = seat;
            this.yaw = yaw;
            this.was = was;
            this.reach = reach;
        }
    }

    private static final Map<UUID, Scry> ACTIVE = new HashMap<>();
    private static long ticks;

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        String why = problem(c.level, n.pos, n.ins);
        n.ins.module.status = why != null ? why : scrying(Gatehouses.End.of(c.level, n.pos, n.dir)) ? "works.relicforge.status.orrery_scrying"
                : "works.relicforge.status.orrery_ready";
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Gatehouses.End here = Gatehouses.End.of(c.level, n.pos, n.dir);
        for (Scry s : List.copyOf(ACTIVE.values())) if (s.key.equals(here)) end(s, "message.relicforge.orrery.broke");
    }

    /** Why a formed, awake Orrery can't be scried from (a status key), or null when it can. */
    static String problem(ServerLevel level, BlockPos pos, Inscription ins) {
        ModuleState m = ins.module;
        if (m == null || m.shape == null || !m.shape.ok() || m.shape.kind() != ModuleKind.ORRERY) return "works.relicforge.status.orrery_unformed";
        if (!m.awake) return "works.relicforge.status.grand_waking";
        if (!GrandWorks.enabled(ModuleKind.ORRERY)) return "works.relicforge.status.grand_off";
        int r = m.shape.size();
        if (dome(level, pos, r) < GrandRules.SCRY_DOME) return "works.relicforge.status.orrery_dome";
        if (lenses(level, pos, r).size() < GrandRules.SCRY_LENSES) return "works.relicforge.status.orrery_lenses";
        if (!cored(level, pos)) return "works.relicforge.status.orrery_core";
        return null;
    }

    /** How much of the dome over a ring of radius {@code r} round the plinth at {@code pos} is glass (0 to 1). */
    static double dome(ServerLevel level, BlockPos pos, int r) {
        int glass = 0, all = 0;
        for (Cell c : Shapes.orreryDome(WorksTerrain.cell(pos), r)) {
            all++;
            if (level.getBlockState(WorksTerrain.pos(c)).is(Tags.Blocks.GLASS)) glass++;
        }
        return all == 0 ? 0 : glass / (double) all;
    }

    static boolean isLens(ItemStack s) {
        return s.is(Tags.Items.GLASS_PANES) || s.is(Items.ICE) || s.is(Items.PACKED_ICE) || s.is(Items.BLUE_ICE);
    }

    /** The item frames on its floor ring holding a lens. */
    static List<ItemFrame> lenses(ServerLevel level, BlockPos pos, int r) {
        List<ItemFrame> out = new ArrayList<>();
        java.util.Set<BlockPos> ring = new java.util.HashSet<>();
        for (int[] uv : Shapes.ring(r)) ring.add(pos.offset(uv[0], 0, uv[1]));
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(r + 2, 2, r + 2))) {
            if (ring.contains(f.getPos().relative(f.getDirection().getOpposite())) && isLens(f.getItem())) out.add(f);
        }
        return out;
    }

    /** Whether a Lattice Ingot is framed on a side of the plinth. */
    static boolean cored(ServerLevel level, BlockPos pos) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
            if (f.getDirection().getAxis().isHorizontal() && f.getPos().relative(f.getDirection().getOpposite()).equals(pos)
                    && f.getItem().is(ModItems.LATTICE_INGOT.get())) return true;
        }
        return false;
    }

    static boolean isOrrery(Inscription ins) {
        return ins != null && ins.worksRole() == Works.Role.MODULE && Works.module(ins.compiled().program()) == ModuleKind.ORRERY;
    }

    private static boolean scrying(Gatehouses.End key) {
        for (Scry s : ACTIVE.values()) if (s.key.equals(key)) return true;
        return false;
    }

    // --- its page --------------------------------------------------------------------------------------------

    /** A button on an Orrery's Works page. */
    static void action(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Inscription ins, String widget) {
        Scry s = ACTIVE.get(player.getUUID());
        switch (widget) {
            case WorksPanel.SCRY -> {
                if (s != null) end(s, "message.relicforge.orrery.back");
                else start(player, level, pos, face, ins);
            }
            case WorksPanel.FIX -> {
                if (s == null) Gatehouses.tell(player, "message.relicforge.orrery.not_scrying");
                else fix(s);
            }
            case WorksPanel.SENSE -> {
                if (s == null) Gatehouses.tell(player, "message.relicforge.orrery.not_scrying");
                else sense(s);
            }
            default -> {}
        }
    }

    /** The G key while scrying brings up the Orrery's page, wherever their sight is. True if it did. */
    public static boolean openPanel(ServerPlayer player) {
        Scry s = ACTIVE.get(player.getUUID());
        if (s == null) return false;
        InscriptionService.openSlate(player, s.key.pos(), s.key.face());
        return true;
    }

    public static boolean scrying(ServerPlayer player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    /** Whether {@code player} is scrying from the Orrery keystone at {@code pos, face} in {@code level}. */
    public static boolean scryingFrom(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face) {
        Scry s = ACTIVE.get(player.getUUID());
        return s != null && s.key.equals(Gatehouses.End.of(level, pos, face));
    }

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        if (m.shape == null || !m.shape.ok()) return;
        int r = m.shape.size();
        notes.add(Txt.of("works.relicforge.note.orrery_reach", (double) Math.round(GrandRules.scryReach(r)), (double) Math.round(GrandRules.SCRY)));
        notes.add(Txt.of("works.relicforge.note.orrery_lenses", (double) lenses(level, pos, r).size(),
                (double) Math.round(Math.max(0, GrandRules.SCRY_LENS_TICKS - wear(ins)) / 1200.0)));
        notes.add(Txt.of("works.relicforge.note.orrery_dome", (double) Math.round(dome(level, pos, r) * 100)));
    }

    private static int wear(Inscription ins) {
        try {
            return Integer.parseInt(ins.settings.getOrDefault(WEAR, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // --- scrying ---------------------------------------------------------------------------------------------

    private static void start(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        String why = problem(level, pos, ins);
        if (why != null) {
            player.displayClientMessage(Component.translatable(why).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Vec3 plinth = Vec3.atBottomCenterOf(pos.above());
        if (player.level() != level || player.position().distanceTo(plinth) > 1.6) {
            Gatehouses.tell(player, "message.relicforge.orrery.stand");
            return;
        }
        if (player.isSpectator() || player.isPassenger() || com.jams.relicforge.rank.Possession.possessing(player)) return;
        if (ins.charge < GrandRules.SCRY * 5) {
            Gatehouses.tell(player, "message.relicforge.orrery.no_mana");
            return;
        }
        Doppelganger husk = ModEntities.DOPPELGANGER.get().create(level);
        if (husk == null) return;
        husk.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
        husk.bind(player, 200, 0);
        for (EquipmentSlot slot : EquipmentSlot.values()) husk.setItemSlot(slot, player.getItemBySlot(slot).copy());
        var hp = husk.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(Math.max(1, player.getMaxHealth()));
        husk.setHealth(husk.getMaxHealth());
        husk.setCustomName(player.getDisplayName());
        husk.makeHusk();
        level.addFreshEntity(husk);
        GameType was = player.gameMode.getGameModeForPlayer();
        CompoundTag t = new CompoundTag();
        t.putString("Dim", level.dimension().location().toString());
        t.putDouble("X", player.getX());
        t.putDouble("Y", player.getY());
        t.putDouble("Z", player.getZ());
        t.putFloat("Yaw", player.getYRot());
        t.putInt("Mode", was.getId());
        player.getPersistentData().put(TAG, t);
        Scry s = new Scry(player, Gatehouses.End.of(level, pos, face), husk, player.position(), player.getYRot(), was,
                GrandRules.scryReach(ins.module.shape.size()));
        ACTIVE.put(player.getUUID(), s);
        // The plinth's chunks stay loaded while the body lies there (the sight goes far beyond them).
        Gatehouses.ticket(level, pos, true);
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(player.getX(), player.getY() + 1.2, player.getZ());
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2f, 0.6f);
        level.playSound(null, pos, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.4f, 0.8f);
        Gatehouses.tell(player, "message.relicforge.orrery.away", (double) Math.round(s.reach), Component.keybind("key.relicforge.panel"));
        player.closeContainer();
    }

    /**
     * Whether the sight may be in the chunk it's in: one loaded now that a player has spent time near (a chunk only a
     * sight or the edge of someone's view ever reached has none), on ground the scryer could break as themselves.
     */
    private static boolean mayCross(Scry s, ServerLevel level, ServerPlayer p) {
        ChunkPos c = p.chunkPosition();
        Boolean known = s.mayCross.get(c.toLong());
        if (known != null) return known;
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(c.x, c.z);
        // Not loaded yet, or never lived in: not now (asked again when it is).
        if (chunk == null || chunk.getInhabitedTime() <= 0) return false;
        BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.blockPosition()).below();
        BlockState state = level.getBlockState(ground);
        boolean ok = state.isAir() || InscriptionService.probe(() -> !net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
                new net.minecraftforge.event.level.BlockEvent.BreakEvent(level, ground, state, p)));
        s.mayCross.put(c.toLong(), ok);
        return ok;
    }

    /** Back in their body: their game mode as it was, standing where it lay. */
    static void end(Scry s, String why) {
        end(s, why, true);
    }

    /** {@code restore}: put their game mode back (not when someone else has just set it). */
    static void end(Scry s, String why, boolean restore) {
        if (s.ending) return;
        s.ending = true;
        ACTIVE.remove(s.player.getUUID());
        ServerPlayer p = s.player;
        MinecraftServer server = p.server;
        ServerLevel home = server.getLevel(s.key.dim());
        Vec3 body = !s.husk.isRemoved() ? s.husk.position() : s.seat;
        if (!s.husk.isRemoved()) s.husk.discard();
        if (home != null) Gatehouses.ticket(home, s.key.pos(), false);
        p.getPersistentData().remove(TAG);
        if (p.getCamera() != p) p.setCamera(p);
        if (restore) p.setGameMode(s.was);
        if (home != null) p.teleportTo(home, body.x, body.y, body.z, s.yaw, p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false));
        if (home != null) home.playSound(null, BlockPos.containing(body), SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 1f, 0.8f);
        if (why != null) p.displayClientMessage(Component.translatable(why).withStyle(ChatFormatting.DARK_AQUA), true);
    }

    private static void fix(Scry s) {
        ServerPlayer p = s.player;
        ServerLevel level = p.serverLevel();
        Inscription ins = keystone(s);
        if (ins == null) return;
        if (ins.charge < GrandRules.SCRY_FIX) {
            Gatehouses.tell(p, "message.relicforge.orrery.no_mana");
            return;
        }
        BlockPos at = p.blockPosition();
        String why = Bearings.closed(level, at);
        if (why != null) {
            p.displayClientMessage(Component.translatable("message.relicforge.bearing.closed." + why).withStyle(ChatFormatting.RED), true);
            return;
        }
        var inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (!st.is(ModItems.BEARING.get()) || Bearings.read(st) != null) continue;
            // The written one goes in the pack: never dropped out here, where the sight is.
            if (st.getCount() > 1 && inv.getFreeSlot() < 0) {
                Gatehouses.tell(p, "message.relicforge.orrery.no_room");
                return;
            }
            ItemStack one = st.split(1);
            Bearings.write(one, level, at);
            if (!inv.add(one)) p.drop(one, false);
            ins.charge -= GrandRules.SCRY_FIX;
            InscriptionData.get(server(s)).setDirty();
            p.playNotifySound(SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, 1.2f);
            Gatehouses.tell(p, "message.relicforge.bearing.written", at.getX(), at.getY(), at.getZ(), level.dimension().location().getPath());
            return;
        }
        Gatehouses.tell(p, "message.relicforge.orrery.no_blank");
    }

    private static void sense(Scry s) {
        ServerPlayer p = s.player;
        Inscription ins = keystone(s);
        if (ins == null) return;
        if (ins.charge < GrandRules.SCRY_SENSE) {
            Gatehouses.tell(p, "message.relicforge.orrery.no_mana");
            return;
        }
        ins.charge -= GrandRules.SCRY_SENSE;
        InscriptionData.get(server(s)).setDirty();
        double radius = GrandRules.SCRY_SENSE_RADIUS;
        List<SandTable.Pin> extra = new ArrayList<>();
        for (Hives.Hive h : Hives.of(p.serverLevel()).all()) {
            double dx = h.heart.getX() - p.getX(), dz = h.heart.getZ() - p.getZ();
            if (Math.abs(dx) < radius && Math.abs(dz) < radius) {
                extra.add(new SandTable.Pin(SandTable.PinKind.BLIGHT, -1, h.heart.getX() + 0.5, h.heart.getZ() + 0.5));
            }
        }
        if (GrandWorks.enabled(ModuleKind.WELLSPRING)) extra.addAll(Wellsprings.pins(p.serverLevel(), p.getX(), p.getZ(), radius));
        com.jams.relicforge.nav.Survey.scry(p, radius, 0x8FD0F8, s.key.pos().asLong(), extra);
    }

    private static ServerLevel server(Scry s) {
        ServerLevel l = s.player.server.getLevel(s.key.dim());
        return l == null ? s.player.serverLevel() : l;
    }

    private static Inscription keystone(Scry s) {
        ServerLevel level = s.player.server.getLevel(s.key.dim());
        if (level == null) return null;
        Inscription ins = InscriptionData.get(level).get(s.key.pos(), s.key.face());
        return isOrrery(ins) ? ins : null;
    }

    // --- every tick ------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        ticks++;
        for (Scry s : List.copyOf(ACTIVE.values())) {
            ServerPlayer p = s.player;
            if (p.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                // Someone (an op) set their game mode: it stays as they set it.
                end(s, "message.relicforge.orrery.back", false);
                continue;
            }
            if (p.isRemoved() || !p.isAlive() || p.level().dimension() != s.key.dim()) {
                end(s, "message.relicforge.orrery.back");
                continue;
            }
            // Its sight is its own: it rides no one else's eyes.
            if (p.getCamera() != p) p.setCamera(p);
            // It passes no walls (no looking into others' rooms) and stays in the world.
            ServerLevel here = p.serverLevel();
            BlockPos eye = BlockPos.containing(p.getEyePosition());
            boolean walled = !here.getBlockState(eye).getCollisionShape(here, eye).isEmpty()
                    || !here.getBlockState(p.blockPosition()).getCollisionShape(here, p.blockPosition()).isEmpty();
            // Audit 2026-10-25 (P3): it keeps to ground people have walked (a sight flying out mustn't make the world as it
            // goes) and off claims its scryer couldn't build in.
            if (!walled && !mayCross(s, here, p)) walled = true;
            // Nor does it jump (a spectator's teleport to another player): it is sent back where it was.
            if (s.open != null && p.position().distanceTo(s.open) > 24) walled = true;
            if (walled && s.open != null) {
                p.teleportTo(s.open.x, s.open.y, s.open.z);
                p.setDeltaMovement(Vec3.ZERO);
            } else if (!walled) {
                s.open = p.position();
            }
            if (p.getY() < here.getMinBuildHeight() + 1 || p.getY() > here.getMaxBuildHeight() + 64) {
                p.teleportTo(p.getX(), Math.max(here.getMinBuildHeight() + 1, Math.min(here.getMaxBuildHeight() + 64, p.getY())), p.getZ());
            }
            if (s.husk.isRemoved() || !s.husk.isAlive()) {
                end(s, "message.relicforge.orrery.body");
                continue;
            }
            // Its sight goes no further than the Orrery reaches.
            double dx = p.getX() - s.seat.x, dz = p.getZ() - s.seat.z, out = Math.sqrt(dx * dx + dz * dz);
            if (out > s.reach) {
                double k = (s.reach - 1) / out;
                p.teleportTo(s.seat.x + dx * k, p.getY(), s.seat.z + dz * k);
                p.displayClientMessage(Component.translatable("message.relicforge.orrery.edge").withStyle(ChatFormatting.GRAY), true);
            }
            if (ticks % 20 != 0) continue;
            s.husk.bind(p, 200, 0);
            Inscription ins = keystone(s);
            ServerLevel level = server(s);
            if (ins == null || problem(level, s.key.pos(), ins) != null) {
                end(s, "message.relicforge.orrery.broke");
                continue;
            }
            double cost = GrandWorks.upkeep(ins, GrandRules.scryCost(Math.min(out, s.reach)));
            if (ins.charge < cost) {
                end(s, "message.relicforge.orrery.no_mana");
                continue;
            }
            ins.charge -= cost;
            int wear = wear(ins) + 20;
            if (wear >= GrandRules.SCRY_LENS_TICKS) {
                wear = 0;
                List<ItemFrame> lenses = lenses(level, s.key.pos(), ins.module.shape.size());
                if (!lenses.isEmpty()) {
                    ItemFrame f = lenses.get(0);
                    f.setItem(ItemStack.EMPTY);
                    level.playSound(null, f.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1f, 1.2f);
                }
            }
            ins.settings.put(WEAR, String.valueOf(wear));
            InscriptionData.get(level).setDirty();
        }
    }

    /** A blow on the body lands on them, and wakes them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (ACTIVE.isEmpty() || !(event.getEntity() instanceof Doppelganger d) || !d.husk() || d.level().isClientSide()) return;
        for (Scry s : List.copyOf(ACTIVE.values())) {
            if (s.husk != d) continue;
            event.setCanceled(true);
            var source = event.getSource();
            float amount = event.getAmount();
            end(s, "message.relicforge.orrery.body");
            // A blow lands on them; the body simply being removed (a /kill) doesn't.
            if (!source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) s.player.hurt(source, amount);
            return;
        }
    }

    // A scrying sight only looks: it opens, uses, strikes and jumps to nothing.

    private static boolean ghost(net.minecraft.world.entity.player.Player p) {
        return p instanceof ServerPlayer sp && ACTIVE.containsKey(sp.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUseBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (ghost(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUseItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (ghost(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHitBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
        if (ghost(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUseEntity(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (ghost(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUseEntityAt(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific event) {
        if (ghost(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onStrike(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        if (ghost(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onOpen(net.minecraftforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer p && ghost(p)) p.closeContainer();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Scry s = ACTIVE.get(event.getEntity().getUUID());
        if (s != null) end(s, null);
    }

    /** Someone who was scrying when the server went down wakes in their body, as they were. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || ACTIVE.containsKey(p.getUUID())) return;
        CompoundTag t = p.getPersistentData().getCompound(TAG);
        if (t.isEmpty()) return;
        p.getPersistentData().remove(TAG);
        p.setGameMode(GameType.byId(t.getInt("Mode")));
        ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
        ServerLevel home = dim == null ? null : p.server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (home != null) p.teleportTo(home, t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z"), t.getFloat("Yaw"), p.getXRot());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Scry s : List.copyOf(ACTIVE.values())) end(s, null);
        ACTIVE.clear();
    }
}
