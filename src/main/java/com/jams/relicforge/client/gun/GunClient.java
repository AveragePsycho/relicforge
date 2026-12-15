package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ModKeys;
import com.jams.relicforge.core.assembly.Profile;
import com.jams.relicforge.network.GunInputPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShotFxPacket;
import com.jams.relicforge.workshop.Frames;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Assemblies step 4 (Q24 A): a held Lockwork piece takes over the mouse. Right mouse aims (the sight's zoom), left mouse
 * fires (held for automatic and rotary locks), R reloads, Alt + R steps the selector, R also clears a jam or
 * works the bolt or pump when the chamber is empty (Jams 2026-12-12: Shift + right mouse stays free for crouched aiming). Vanilla's attack and block breaking stay off while it's held; right mouse still opens a door or a
 * station you're looking at. The server decides every shot; this sends the buttons and draws what comes back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GunClient {
    private GunClient() {}

    private static boolean trigger, aiming, usingBlock;

    /** Whether the held gun has a jam to clear or an empty chamber to rack. */
    static boolean needsRack(ItemStack stack) {
        var st = com.jams.relicforge.gun.GunService.state(stack);
        return st.jammed || !st.chambered && st.rounds > 0;
    }
    /** How far the gun has come up to the eye, 0..1, this tick and last (the held model lerps between them). */
    private static float aimNow, aimLast;
    /** Per shooter: the game time of their last shot, rack and reload, for the held model's flash and motion (step 4c). */
    private static final Map<Integer, long[]> LAST = new HashMap<>();
    private static ItemStack cachedStack = ItemStack.EMPTY;
    private static Profile cached;

    /** The held gun's build, or null when none is held. */
    public static Profile held() {
        var p = Minecraft.getInstance().player;
        if (p == null) return null;
        ItemStack s = p.getMainHandItem();
        if (!Frames.is(s)) return null;
        if (s != cachedStack || cached == null) {
            cachedStack = s;
            cached = Frames.profile(s);
        }
        return cached;
    }

    public static boolean aiming() {
        return aiming;
    }

    /** How far up to the eye the held gun is, 0 at the hip to 1 sighted, at {@code pt} through the tick. */
    public static float aim(float pt) {
        float a = aimLast + (aimNow - aimLast) * pt;
        return a * a * (3 - 2 * a);
    }

    /** Ticks since shooter {@code id}'s last event of {@code kind} (0 shot, 1 rack, 2 reload), or a large number. */
    public static long since(int id, int kind, long now) {
        long[] t = LAST.get(id);
        return t == null || t[kind] == 0 ? 10_000 : now - t[kind];
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            trigger = aiming = usingBlock = driving = false;
            LAST.clear();
            return;
        }
        reloadBeats(mc);
        later(mc);
        casesDue(mc);
        boolean gun = held() != null && mc.screen == null;
        boolean atk = gun && mc.options.keyAttack.isDown();
        boolean use = gun && mc.options.keyUse.isDown();
        if (!use) usingBlock = false;
        // Jams 2026-12-12: Shift + right mouse is free for crouching while aiming and firing; R clears a jam or works
        // an empty chamber's bolt or pump when one needs it, and reloads otherwise
        boolean aim = use && !usingBlock;
        aimLast = aimNow;
        aimNow = Math.max(0, Math.min(1, aimNow + (aiming ? 0.25f : -0.2f)));
        if (atk != trigger) send(GunInputPacket.TRIGGER, trigger = atk);
        if (aim != aiming) send(GunInputPacket.AIM, aiming = aim);
        while (ModKeys.FIRE_MODE.consumeClick()) if (gun) send(GunInputPacket.SELECT, true);
        while (ModKeys.RELOAD.consumeClick())
            if (gun) send(needsRack(mc.player.getMainHandItem()) ? GunInputPacket.RACK : GunInputPacket.RELOAD, true);
        // Assemblies step 6: right mouse held with a chain or piston Drive (doors, chests and stations still take it)
        boolean drive = mc.screen == null && driveHeld(mc.player.getMainHandItem());
        boolean down = drive && mc.options.keyUse.isDown() && (driving || !usesBlock(mc));
        if (down != driving) send(GunInputPacket.DRIVE, driving = down);
        if (mc.level != null && mc.level.getGameTime() % 200 == 0) LAST.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }

    private static boolean driving;

    /** A forged weapon rigged with a drive that right mouse works (chain grinds, piston charges). */
    static boolean driveHeld(net.minecraft.world.item.ItemStack stack) {
        var t = stack.getTag();
        if (t == null || !t.contains(com.jams.relicforge.workshop.RigStacks.RIG)) return false;
        Profile p = Profile.decode(t.getString(com.jams.relicforge.workshop.RigStacks.RIG));
        if (p == null || p.family != com.jams.relicforge.core.assembly.Family.DRIVE || !p.ready()) return false;
        String d = com.jams.relicforge.core.assembly.Rigs.drive(p);
        return d.equals("chain") || d.equals("piston");
    }

    private static void send(int op, boolean down) {
        ModNetwork.CHANNEL.sendToServer(new GunInputPacket(op, down));
    }

    /** With a gun in hand the mouse buttons are the gun's: no swing, no block breaking, no item use. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (held() == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.isUseItem() && !aiming && usesBlock(mc)) {
            usingBlock = true; // a door, a chest, the Assembly Bench: right mouse still works them
            return;
        }
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private static boolean usesBlock(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK || mc.level == null) return false;
        BlockPos pos = b.getBlockPos();
        BlockState st = mc.level.getBlockState(pos);
        if (mc.level.getBlockEntity(pos) != null || st.getMenuProvider(mc.level, pos) != null) return true;
        if (st.getBlock() instanceof DoorBlock || st.getBlock() instanceof TrapDoorBlock || st.getBlock() instanceof FenceGateBlock
                || st.getBlock() instanceof ButtonBlock || st.getBlock() instanceof LeverBlock) return true;
        var id = ForgeRegistries.BLOCKS.getKey(st.getBlock());
        return id != null && id.getNamespace().equals(RelicForge.MODID); // the mod's stations
    }

    /** Aiming looks down the sight: its zoom (iron sights a little). */
    @SubscribeEvent
    public static void onFov(ComputeFovModifierEvent event) {
        Profile p = held();
        if (p == null || !aiming) return;
        double zoom = Math.max(1.15, p.get("zoom", 1));
        // a picture-in-picture scope magnifies only its own picture: the world round it barely closes in
        if (zoom > 1.5 && ScopeView.pip()) zoom = 1.15;
        event.setNewFovModifier((float) (event.getNewFovModifier() / zoom));
    }

    // --- what comes back --------------------------------------------------------------------------------

    public static void shot(ShotFxPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        Entity shooter = level.getEntity(msg.shooter());
        boolean self = shooter == mc.player;
        long now = level.getGameTime();
        long[] t = LAST.computeIfAbsent(msg.shooter(), k -> new long[3]);
        Vec3 from = self && mc.options.getCameraType().isFirstPerson() ? muzzleWorld(msg.from()) : wornMuzzle(shooter, msg.from());
        Vec3 look = shooter == null ? new Vec3(0, 0, 1) : shooter.getLookAngle();
        switch (msg.kind()) {
            case ShotFxPacket.SHOT -> {
                boolean beam = (msg.flags() & ShotFxPacket.BEAM) != 0, heavy = (msg.flags() & ShotFxPacket.HEAVY) != 0;
                boolean muffled = (msg.flags() & ShotFxPacket.MUFFLED) != 0, compact = (msg.flags() & ShotFxPacket.COMPACT) != 0;
                if (!beam) t[0] = now;
                Vec3 aim = msg.ends().isEmpty() ? look : msg.ends().get(0).subtract(from).normalize();
                boolean hider = (msg.flags() & ShotFxPacket.HIDER) != 0;
                if (!beam) GunFx.muzzleFlash(level, from, aim, msg.colour(), heavy, compact, muffled, hider, self);
                if (self && (msg.flags() & ShotFxPacket.SOUND) != 0) ownReport(mc);
                for (Vec3 end : msg.ends()) {
                    GunFx.tracer(level, from, end, msg.colour(), heavy, beam);
                    GunFx.impact(level, from, end, msg.colour(), heavy);
                }
                if (!beam && shooter != null) {
                    // the case leaves with the action: a semi/auto at the shot, a pump as its forend runs back, a bolt
                    // only when it's worked (the rack)
                    String lock = lockOf(shooter);
                    if (lock.equals("pump")) casingLater(shooter, from, aim, compact, (int) (GunActions.PUMP_DELAY + 0.3f * GunActions.PUMP_TICKS));
                    else if (!lock.equals("bolt")) GunFx.casing(level, GunCases.kindOf(shooter), port(shooter, from, aim, compact), aim, right(shooter));
                }
                if (self && msg.kick() > 0) {
                    kickPitch += msg.kick();
                    kickYaw += (float) (level.random.nextDouble() - 0.5) * msg.kick() * 0.5f;
                }
            }
            case ShotFxPacket.CLICK -> {
                if (shooter != null) handSound(mc, shooter, "dry", 0.7f, 1f);
            }
            case ShotFxPacket.JAM -> {
                if (shooter != null) handSound(mc, shooter, "jam", 0.8f, 1f);
                GunFx.puff(level, from, 2, 0.2f);
            }
            case ShotFxPacket.CRACK -> GunFx.puff(level, from, 7, 0.45f);
            case ShotFxPacket.SPRAY -> {
                if (!msg.ends().isEmpty()) spray(level, from, msg.ends().get(0), ((msg.flags() >> 5) & 7) - 1, msg.flags());
            }
            case ShotFxPacket.RACK -> {
                t[1] = now;
                // a worked bolt or pump throws its spent case; a charging handle throws the one caught in the port
                if (shooter instanceof net.minecraft.world.entity.LivingEntity le) {
                    String lock = lockOf(shooter);
                    float at = lock.equals("bolt") ? 0.45f : lock.equals("pump") ? 0.3f : 0.32f;
                    if (!lock.isEmpty() && !lock.equals("rotary") && !lock.equals("valve"))
                        casingLater(shooter, from, look, false, Math.round(at * GunActions.rackTicks(le.getMainHandItem())));
                }
            }
            case ShotFxPacket.RELOAD -> t[2] = now;
            default -> {
            }
        }
    }

    /** A Bellows piece's stream (Assemblies step 5): its fuel thrown out along a widening cone, falling short where it struck. */
    private static void spray(net.minecraft.client.multiplayer.ClientLevel level, Vec3 from, Vec3 to, int fuel, int flags) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        boolean beam = (flags & ShotFxPacket.BEAM) != 0;
        double speed = Math.min(1.2, len / 8);
        var r = level.random;
        int n = beam ? 6 : 10;
        for (int i = 0; i < n; i++) {
            double w = beam ? 0.03 : 0.12;
            double vx = dir.x * speed + (r.nextDouble() - 0.5) * w * speed * 4;
            double vy = dir.y * speed + (r.nextDouble() - 0.5) * w * speed * 4;
            double vz = dir.z * speed + (r.nextDouble() - 0.5) * w * speed * 4;
            double k = r.nextDouble() * 0.3;
            double x = from.x + d.x * k * 0.2, y = from.y + d.y * k * 0.2, z = from.z + d.z * k * 0.2;
            switch (fuel) {
                case 0 -> { // lava: flame
                    level.addParticle(r.nextInt(4) == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.FLAME, x, y, z, vx, vy, vz);
                    if (r.nextInt(5) == 0) level.addParticle(ParticleTypes.SMOKE, x, y, z, vx * 0.5, vy * 0.5 + 0.02, vz * 0.5);
                }
                case 1 -> level.addParticle(r.nextBoolean() ? ParticleTypes.SPLASH : ParticleTypes.BUBBLE_POP, x, y, z, vx, vy, vz); // water
                case 2 -> { // molten metal: glowing slag that sets
                    level.addParticle(new DustParticleOptions(new Vector3f(1f, 0.45f + r.nextFloat() * 0.2f, 0.1f), 1.0f), x, y, z, vx, vy, vz);
                    if (r.nextInt(3) == 0) level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
                }
                default -> { // a brew or potion: a coloured mist
                    int c = fuel == 3 ? 0xB070E0 : 0x70C0E0;
                    level.addParticle(ParticleTypes.ENTITY_EFFECT, x + vx * 2, y + vy * 2, z + vz * 2,
                            ((c >> 16) & 255) / 255.0, ((c >> 8) & 255) / 255.0, (c & 255) / 255.0);
                }
            }
        }
        if (fuel == 1 || fuel == 2) level.addParticle(fuel == 1 ? ParticleTypes.SPLASH : ParticleTypes.SMOKE, to.x, to.y, to.z, 0, 0.05, 0);
    }

    /** Brought to the eye, the sights do the aiming: the crosshair steps aside (not for a heavy frame at the hip). */
    @SubscribeEvent
    public static void onOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        if (!event.getOverlay().id().equals(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id())) return;
        var player = Minecraft.getInstance().player;
        GunModels.GunModel g = player == null ? null : GunModels.of(player.getMainHandItem());
        if (g != null && g.hands != com.jams.relicforge.core.assembly.Hands.HIP && aim(event.getPartialTick()) > 0.5f) event.setCanceled(true);
    }

    // --- recoil --------------------------------------------------------------------------------------------

    /** Kick still to be put into the view: it lands over the next few frames, quickly at first, rather than as a jump. */
    private static float kickPitch, kickYaw;
    private static long kickLast;

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        calmBob(event.phase == TickEvent.Phase.START, event.renderTickTime);
        if (event.phase != TickEvent.Phase.START) return;
        long t = System.nanoTime();
        float dt = kickLast == 0 ? 0 : Math.min(0.1f, (t - kickLast) / 1e9f);
        kickLast = t;
        var player = Minecraft.getInstance().player;
        if (player == null) {
            kickPitch = kickYaw = 0;
            turnSeen = false;
            return;
        }
        slowTurn(player, event.renderTickTime);
        if (Math.abs(kickPitch) < 1e-3f && Math.abs(kickYaw) < 1e-3f) kickPitch = kickYaw = 0;
        else {
            float f = 1 - (float) Math.exp(-dt * 30);
            float p = kickPitch * f, y = kickYaw * f;
            kickPitch -= p;
            kickYaw -= y;
            player.setXRot(Mth.clamp(player.getXRot() - p, -90, 90));
            player.setYRot(player.getYRot() + y);
            player.xRotO = player.getXRot();
            player.yRotO = player.getYRot();
        }
        turnYaw = player.getYRot();
        turnPitch = player.getXRot();
        turnSeen = true;
    }

    private static float turnYaw, turnPitch;
    private static boolean turnSeen;

    /**
     * ADS sensitivity (Jams 2026-12-11): while aimed, the mouse's turn since the last frame is scaled down, by more the
     * stronger the sight (sights and dots to 0.75, a scope about 1.1 / its power: 2x 0.55, 4x 0.28, 8x 0.14), eased in
     * with the aim. Done on the player's turn after the fact (vanilla has no hook for it), so a large jump (a teleport,
     * a mount) is left alone; the previous-frame angles move with it so nothing jumps between frames.
     */
    private static void slowTurn(net.minecraft.client.player.LocalPlayer player, float pt) {
        Profile p = held();
        float a = p == null ? 0 : aim(pt);
        if (!turnSeen || a <= 0.01f || Minecraft.getInstance().screen != null) return;
        double zoom = Math.max(1, p.get("zoom", 1));
        double target = zoom > 1.5 ? Math.min(0.75, 1.1 / zoom) : 0.75;
        float k = (float) (1 - a * (1 - target));
        float dy = Mth.wrapDegrees(player.getYRot() - turnYaw), dp = player.getXRot() - turnPitch;
        if (Math.abs(dy) > 45 || Math.abs(dp) > 45) return;
        float yaw = turnYaw + dy * k, pitch = Mth.clamp(turnPitch + dp * k, -90, 90);
        player.yRotO += yaw - player.getYRot();
        player.xRotO += pitch - player.getXRot();
        player.setYRot(yaw);
        player.setXRot(pitch);
    }

    /**
     * The shooter's own report (Jams 2026-12-11: turning or walking while firing swung the shot round the head): played
     * in the head, not placed in the world, so it sounds the same whichever way you turn or step.
     */
    private static void ownReport(Minecraft mc) {
        var stack = mc.player.getMainHandItem();
        Profile p = com.jams.relicforge.workshop.Frames.profile(stack);
        if (p == null) return;
        String name = com.jams.relicforge.gun.GunService.nearSound(p, stack);
        float pitch = 1 + (mc.player.getRandom().nextFloat() - 0.5f) * 0.06f;
        mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(
                com.jams.relicforge.registry.ModSounds.gun(name).getLocation(), SoundSource.PLAYERS, 1f, pitch,
                net.minecraft.util.RandomSource.create(), false, 0, net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,
                0, 0, 0, true));
    }

    // --- sounds on the hands' beats ------------------------------------------------------------------------

    private static final java.util.Map<Integer, Float> BEAT = new java.util.HashMap<>();

    /**
     * The hands' sounds through a reload, for every player near enough to hear, on the beats the animation shows them
     * (GunModels.MAG_OUT, MAG_IN, the rack): read from the gun on their hand, which carries its reload in its state.
     */
    private static void reloadBeats(Minecraft mc) {
        if (mc.level == null) return;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (var pl : mc.level.players()) {
            if (pl.distanceToSqr(mc.player) > 40 * 40) continue;
            ItemStack stack = pl.getMainHandItem();
            Profile p = Frames.is(stack) ? Frames.profile(stack) : null;
            if (p == null || p.family != com.jams.relicforge.core.assembly.Family.LOCKWORK
                    || com.jams.relicforge.core.assembly.GunRules.singles(p)) continue;
            float r = GunModels.reloadProgress(stack, 0);
            if (r < 0) continue;
            seen.add(pl.getId());
            float was = BEAT.getOrDefault(pl.getId(), -1f);
            if (was > r) was = -1;
            BEAT.put(pl.getId(), r);
            float out = GunModels.MAG_OUT, in = GunModels.MAG_IN;
            if (crossed(was, r, out)) beat(mc, pl, "mag_out");
            if (crossed(was, r, in)) beat(mc, pl, "mag_in");
            if (crossed(was, r, 0.84f)) beat(mc, pl, "rack");
        }
        BEAT.keySet().retainAll(seen);
    }

    private static boolean crossed(float was, float now, float at) {
        return was < at && now >= at;
    }

    private static void beat(Minecraft mc, Entity who, String name) {
        handSound(mc, who, name, 0.8f, 0.97f + mc.level.random.nextFloat() * 0.06f);
    }

    /** A sound of the hands on a gun: in the head for your own, placed at the holder for anyone else's. */
    static void handSound(Minecraft mc, Entity who, String name, float volume, float pitch) {
        var ev = com.jams.relicforge.registry.ModSounds.gun(name);
        if (who == mc.player) {
            mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(ev.getLocation(),
                    SoundSource.PLAYERS, volume, pitch, net.minecraft.util.RandomSource.create(), false, 0,
                    net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        } else mc.level.playLocalSound(who.getX(), who.getY() + 1.2, who.getZ(), ev, SoundSource.PLAYERS, volume, pitch, false);
    }

    /** The lock on the gun {@code who} holds (bolt, pump, semi...), or "". */
    static String lockOf(Entity who) {
        if (!(who instanceof net.minecraft.world.entity.LivingEntity le)) return "";
        var a = com.jams.relicforge.workshop.Frames.assembly(le.getMainHandItem());
        var lock = a == null ? null : a.part("lock");
        return lock == null ? "" : lock.variant();
    }

    private static Vec3 right(Entity shooter) {
        float yaw = shooter.getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
    }

    /** About where the ejection port is: back from the muzzle along the aim. */
    private static Vec3 port(Entity shooter, Vec3 from, Vec3 aim, boolean compact) {
        return from.add(aim.scale(-(compact ? 0.25 : 0.5))).add(0, 0.04, 0);
    }

    /** A case thrown a few ticks from now, from the port as the shooter then stands. */
    private record CaseLater(long at, int shooter, Vec3 offset, Vec3 aim) {}

    private static final java.util.List<CaseLater> CASES = new java.util.ArrayList<>();

    static void casingLater(Entity shooter, Vec3 from, Vec3 aim, boolean compact, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || CASES.size() > 32) return;
        Vec3 off = port(shooter, from, aim, compact).subtract(shooter.position());
        CASES.add(new CaseLater(mc.level.getGameTime() + Math.max(1, ticks), shooter.getId(), off, aim));
    }

    private static void casesDue(Minecraft mc) {
        if (mc.level == null || CASES.isEmpty()) return;
        long now = mc.level.getGameTime();
        for (var it = CASES.iterator(); it.hasNext(); ) {
            CaseLater c = it.next();
            if (c.at > now) continue;
            it.remove();
            Entity who = mc.level.getEntity(c.shooter);
            if (who == null) continue;
            GunFx.casing(mc.level, GunCases.kindOf(who), who.position().add(c.offset), c.aim, right(who));
        }
    }

    /** Sounds set to play a moment later: a spent case reaching the ground. */
    private record Later(long at, Vec3 pos, String name, float volume) {}

    private static final java.util.List<Later> LATER = new java.util.ArrayList<>();

    static void soundLater(Vec3 pos, String name, float volume, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || LATER.size() > 64) return;
        LATER.add(new Later(mc.level.getGameTime() + ticks, pos, name, volume));
    }

    private static void later(Minecraft mc) {
        if (mc.level == null || LATER.isEmpty()) return;
        long now = mc.level.getGameTime();
        for (var it = LATER.iterator(); it.hasNext(); ) {
            Later l = it.next();
            if (l.at > now) continue;
            it.remove();
            mc.level.playLocalSound(l.pos.x, l.pos.y, l.pos.z, com.jams.relicforge.registry.ModSounds.gun(l.name), SoundSource.PLAYERS,
                    l.volume, 0.95f + mc.level.random.nextFloat() * 0.1f, false);
        }
    }

    /** The player's step bob as the tick left it, put back after the frame so the game's own easing is untouched. */
    private static float bobKept, oBobKept;
    private static boolean bobCalmed;

    /**
     * Vanilla's walking view bob, cut down while a gun is held (Jams 2026-12-10: it, not the gun's sway, was the walking
     * wobble): to a third at the hip and none at all aimed, for this frame only (both the view and the hand read it).
     */
    private static void calmBob(boolean start, float pt) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (!start) {
            if (bobCalmed) {
                player.bob = bobKept;
                player.oBob = oBobKept;
                bobCalmed = false;
            }
            return;
        }
        if (held() == null) return;
        float k = 0.35f * (1 - aim(pt));
        bobKept = player.bob;
        oBobKept = player.oBob;
        player.bob *= k;
        player.oBob *= k;
        bobCalmed = true;
    }

    // --- sway ---------------------------------------------------------------------------------------------

    /**
     * The held gun's drift now, degrees {yaw right, pitch down} (GunRules.sway, as the server fires along it), blended
     * between the hip and aimed loops as the gun comes up so nothing jumps.
     */
    public static double[] sway(float pt) {
        var mc = Minecraft.getInstance();
        Profile p = held();
        if (p == null || mc.player == null || mc.level == null) return new double[2];
        double t = mc.level.getGameTime() + pt;
        boolean moving = mc.player.getDeltaMovement().horizontalDistanceSqr() > 0.003;
        boolean crouched = mc.player.isCrouching();
        double heat = com.jams.relicforge.core.assembly.GunRules.swayHeat(p,
                com.jams.relicforge.gun.GunService.state(mc.player.getMainHandItem()), mc.level.getGameTime());
        double[] hip = com.jams.relicforge.core.assembly.GunRules.sway(p, mc.player.getId(), t, false, moving, crouched, heat);
        double[] aim = com.jams.relicforge.core.assembly.GunRules.sway(p, mc.player.getId(), t, true, moving, crouched, heat);
        float a = aim(pt);
        double[] want = {hip[0] + (aim[0] - hip[0]) * a, hip[1] + (aim[1] - hip[1]) * a};
        // eased toward, so a step in its size (starting to walk, crouching, a shot's heat) glides instead of jumping
        long now = System.nanoTime();
        if (now - swayAt > 250_000_000L) System.arraycopy(want, 0, swaySeen, 0, 2);
        else if (now != swayAt) {
            double k = 1 - Math.exp(-(now - swayAt) / 1e9 * 10);
            swaySeen[0] += (want[0] - swaySeen[0]) * k;
            swaySeen[1] += (want[1] - swaySeen[1]) * k;
        }
        swayAt = now;
        return swaySeen.clone();
    }

    private static final double[] swaySeen = new double[2];
    private static long swayAt;

    /** The world's field of view this frame, degrees. */
    public static double fov() {
        return worldFov;
    }

    // --- where the muzzle is on screen ----------------------------------------------------------------------

    /** The world's field of view this frame (the hand is drawn at a fixed 70, so screen points need rescaling). */
    private static double worldFov = 70;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onViewFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov() && !ScopeView.drawing) worldFov = event.getFOV();
    }

    /**
     * In first person, the world point that sits under the drawn muzzle: the hand's camera-space muzzle, pushed out to
     * the world's field of view, laid along the camera's axes. Elsewhere, or before the hand has been drawn, the server's
     * guess.
     */
    /** The level view matrix's inverse and the camera this frame, to take a drawn point back into the world. */
    private static final org.joml.Matrix4f VIEW_INV = new org.joml.Matrix4f();
    private static Vec3 viewCam = Vec3.ZERO;
    private static final java.util.Map<Integer, Vec3> WORN = new java.util.HashMap<>();
    private static final java.util.Map<Integer, Long> WORN_AT = new java.util.HashMap<>();

    @SubscribeEvent
    public static void onLevelStage(net.minecraftforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY || ScopeView.drawing) return;
        VIEW_INV.set(event.getPoseStack().last().pose()).invert();
        viewCam = event.getCamera().getPosition();
    }

    /**
     * A third-person gun's muzzle as drawn (GunModel's transform, model pixels {@code muzzle}), noted for the entity whose
     * arms were just posed. A gun drawn anywhere else (the inventory's player) lands far from that entity and is ignored.
     */
    static void noteWornMuzzle(org.joml.Matrix4f pose, double[] muzzle) {
        Minecraft mc = Minecraft.getInstance();
        int id = GunPoses.drawing;
        if (id < 0 || mc.level == null || ScopeView.drawing) return;
        org.joml.Vector4f v = new org.joml.Vector4f((float) (muzzle[0] / 16 - 0.5), (float) (muzzle[1] / 16 - 0.5), (float) (muzzle[2] / 16 - 0.5), 1);
        pose.transform(v);
        VIEW_INV.transform(v);
        Vec3 w = new Vec3(viewCam.x + v.x, viewCam.y + v.y, viewCam.z + v.z);
        var e = mc.level.getEntity(id);
        if (e == null || e.position().distanceToSqr(w) > 9) return;
        WORN.put(id, w.subtract(e.position()));
        WORN_AT.put(id, System.nanoTime());
    }

    /** Where {@code shooter}'s drawn muzzle is now, if it was drawn in the last few frames; else {@code fallback}. */
    static Vec3 wornMuzzle(net.minecraft.world.entity.Entity shooter, Vec3 fallback) {
        if (shooter == null) return fallback;
        Long at = WORN_AT.get(shooter.getId());
        if (at == null || System.nanoTime() - at > 250_000_000L) return fallback;
        return shooter.position().add(WORN.get(shooter.getId()));
    }

    static Vec3 muzzleWorld(Vec3 fallback) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || mc.level == null) return fallback;
        Vector3f m = GunPoses.muzzleSeen;
        if (m == null || mc.level.getGameTime() - GunPoses.muzzleAt > 2) return fallback;
        var cam = mc.gameRenderer.getMainCamera();
        double k = Math.tan(Math.toRadians(worldFov) / 2) / Math.tan(Math.toRadians(70) / 2);
        double x = m.x * k, y = m.y * k, z = m.z;
        Vector3f left = cam.getLeftVector(), up = cam.getUpVector(), fwd = cam.getLookVector();
        Vec3 c = cam.getPosition();
        return new Vec3(c.x - left.x * x + up.x * y - fwd.x * z,
                c.y - left.y * x + up.y * y - fwd.y * z,
                c.z - left.z * x + up.z * y - fwd.z * z);
    }
}
