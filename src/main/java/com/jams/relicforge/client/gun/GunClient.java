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
 * fires (held for automatic and rotary locks), R reloads, Shift + R steps the selector, Shift + right mouse racks a bolt
 * or clears a jam. Vanilla's attack and block breaking stay off while it's held; right mouse still opens a door or a
 * station you're looking at. The server decides every shot; this sends the buttons and draws what comes back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GunClient {
    private GunClient() {}

    private static boolean trigger, aiming, racking, usingBlock;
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
            trigger = aiming = racking = usingBlock = driving = false;
            LAST.clear();
            return;
        }
        boolean gun = held() != null && mc.screen == null;
        boolean atk = gun && mc.options.keyAttack.isDown();
        boolean use = gun && mc.options.keyUse.isDown();
        if (!use) usingBlock = false;
        boolean shift = mc.player.isShiftKeyDown();
        boolean aim = use && !shift && !usingBlock;
        aimLast = aimNow;
        aimNow = Math.max(0, Math.min(1, aimNow + (aiming ? 0.25f : -0.2f)));
        if (atk != trigger) send(GunInputPacket.TRIGGER, trigger = atk);
        if (aim != aiming) send(GunInputPacket.AIM, aiming = aim);
        boolean rack = use && shift && !usingBlock;
        if (rack && !racking) send(GunInputPacket.RACK, true);
        racking = rack;
        while (ModKeys.FIRE_MODE.consumeClick()) if (gun) send(GunInputPacket.SELECT, true);
        while (ModKeys.RELOAD.consumeClick()) if (gun) send(GunInputPacket.RELOAD, true);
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
        Vec3 from = self && mc.options.getCameraType().isFirstPerson() && mc.player != null
                ? mc.player.getEyePosition().add(mc.player.getLookAngle().scale(0.7)).add(0, -0.12, 0) : msg.from();
        switch (msg.kind()) {
            case ShotFxPacket.SHOT -> {
                if ((msg.flags() & ShotFxPacket.BEAM) == 0) t[0] = now;
                Vector3f c = new Vector3f(((msg.colour() >> 16) & 255) / 255f, ((msg.colour() >> 8) & 255) / 255f, (msg.colour() & 255) / 255f);
                DustParticleOptions dust = new DustParticleOptions(c, (msg.flags() & ShotFxPacket.HEAVY) != 0 ? 0.9f : 0.55f);
                for (Vec3 end : msg.ends()) tracer(level, from, end, dust, (msg.flags() & ShotFxPacket.BEAM) != 0);
                if ((msg.flags() & ShotFxPacket.MUFFLED) == 0 && (msg.flags() & ShotFxPacket.BEAM) == 0) {
                    level.addParticle(ParticleTypes.FLAME, from.x, from.y, from.z, 0, 0.01, 0);
                    level.addParticle(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 0, 0.02, 0);
                }
                for (int i = 0; i < ((msg.flags() & ShotFxPacket.HEAVY) != 0 ? 3 : 1); i++)
                    level.addParticle(ParticleTypes.SMOKE, from.x, from.y, from.z, (level.random.nextDouble() - 0.5) * 0.02, 0.03, (level.random.nextDouble() - 0.5) * 0.02);
                if (self && mc.player != null && msg.kick() > 0) {
                    mc.player.setXRot(mc.player.getXRot() - msg.kick());
                    mc.player.setYRot(mc.player.getYRot() + (float) (level.random.nextDouble() - 0.5) * msg.kick() * 0.5f);
                }
            }
            case ShotFxPacket.CLICK -> {
                if (shooter != null) level.playLocalSound(shooter.getX(), shooter.getEyeY(), shooter.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5f, 1.6f, false);
            }
            case ShotFxPacket.JAM -> {
                if (shooter != null) level.playLocalSound(shooter.getX(), shooter.getEyeY(), shooter.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6f, 0.6f, false);
                level.addParticle(ParticleTypes.SMOKE, from.x, from.y, from.z, 0, 0.02, 0);
            }
            case ShotFxPacket.CRACK -> {
                for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 0, 0.03, 0);
            }
            case ShotFxPacket.SPRAY -> {
                if (!msg.ends().isEmpty()) spray(level, from, msg.ends().get(0), ((msg.flags() >> 5) & 7) - 1, msg.flags());
            }
            case ShotFxPacket.RACK -> t[1] = now;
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

    /** A thin line of motes from the muzzle to where the round stopped, and a puff where it struck. */
    private static void tracer(net.minecraft.client.multiplayer.ClientLevel level, Vec3 from, Vec3 to, DustParticleOptions dust, boolean beam) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-3) return;
        int n = (int) Math.min(beam ? 40 : 60, Math.ceil(len / (beam ? 0.4 : 0.8)));
        for (int i = 1; i <= n; i++) {
            Vec3 p = from.add(d.scale(i / (double) n));
            level.addParticle(dust, p.x, p.y, p.z, 0, 0, 0);
        }
        level.addParticle(ParticleTypes.CRIT, to.x, to.y, to.z, 0, 0.05, 0);
        level.addParticle(ParticleTypes.SMOKE, to.x, to.y, to.z, 0, 0.02, 0);
    }
}
