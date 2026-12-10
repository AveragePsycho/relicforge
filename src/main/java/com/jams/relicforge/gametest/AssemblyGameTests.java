package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.AssemblyCompiler;
import com.jams.relicforge.core.assembly.EnchantSeat;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.FrameSize;
import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.core.assembly.Mount;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.core.assembly.PartKind;
import com.jams.relicforge.core.assembly.Rigs;
import com.jams.relicforge.core.assembly.Seat;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.gun.GunService;
import com.jams.relicforge.gun.RigService;
import com.jams.relicforge.network.GunInputPacket;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.workshop.Frames;
import com.jams.relicforge.workshop.RigStacks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Assemblies step 7: one in-game test per family, each firing at a dummy (a husk that stands still) in the empty
 * workshop plot. They drive the server side the way a player's inputs and ticks do, and read the dummy's health.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class AssemblyGameTests {
    private AssemblyGameTests() {}

    private static final String PLOT = "workshop_empty";

    private static void check(GameTestHelper t, boolean ok, String what) {
        if (!ok) t.fail(what);
    }

    private static Part part(PartKind k, String variant, Mount m) {
        return Part.of(k, variant, m, "minecraft:iron_ingot", 0.9, 3).seated(Seat.SNUG);
    }

    /** A dummy at x 6, and a smith at x 2 facing it, holding {@code stack}. */
    private static ServerPlayer smith(GameTestHelper t, ItemStack stack) {
        // a fake player: GameTestHelper's mock player needs a live channel, which a Forge test server doesn't give it
        ServerPlayer p = net.minecraftforge.common.util.FakePlayerFactory.get(t.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "assembly-test"));
        Vec3 at = t.absoluteVec(new Vec3(2.5, 2, 4.5));
        p.moveTo(at.x, at.y, at.z, -90, 0);
        p.setYHeadRot(-90);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return p;
    }

    private static LivingEntity dummy(GameTestHelper t) {
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) t.setBlock(x, 1, z, Blocks.STONE);
        Mob m = t.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(6.5, 2, 4.5));
        m.setPersistenceRequired();
        return m;
    }

    private static void tick(ServerPlayer p, int n) {
        for (int i = 0; i < n; i++) {
            TickEvent.PlayerTickEvent e = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p);
            GunService.onTick(e);
            RigService.onTick(e);
        }
    }

    /** Lockwork: a plain semi-auto rifle, loaded, fired at the dummy, hurts it. */
    @GameTest(template = PLOT, timeoutTicks = 100)
    public static void aLockworkRifleShootsTheDummy(GameTestHelper t) {
        Mount m = Mount.STANDARD;
        Assembly a = Assembly.frame(Family.LOCKWORK, FrameSize.STANDARD, Rarity.RARE, "minecraft:iron_ingot", 0.9)
                .with("chamber", part(PartKind.CHAMBER, "plain", m)).with("lock", part(PartKind.LOCK, "semi", m))
                .with("feed", part(PartKind.FEED, "box", m)).with("grip", part(PartKind.GRIP, "plain", m))
                .with("barrel", part(PartKind.BARREL, "standard", m)).with("stock", part(PartKind.STOCK, "full", m));
        check(t, AssemblyCompiler.compile(a).ready(), "the rifle is whole");
        ItemStack gun = new ItemStack(ModItems.artifact(ArtifactKind.LOCKWORK));
        Frames.write(gun, a);
        GunState s = new GunState();
        s.rounds = 10;
        s.metal = "iron";
        gun.getOrCreateTag().putString(GunService.STATE, s.encode());
        LivingEntity target = dummy(t);
        ServerPlayer p = smith(t, gun);
        float before = target.getHealth();
        for (int shot = 0; shot < 5 && target.getHealth() >= before; shot++) {
            GunService.input(p, new GunInputPacket(GunInputPacket.TRIGGER, true));
            tick(p, 1);
            GunService.input(p, new GunInputPacket(GunInputPacket.TRIGGER, false));
            tick(p, 10);
        }
        check(t, target.getHealth() < before, "the dummy was shot");
        t.succeed();
    }

    /** Bellows: a tank of lava held open on the dummy sets it burning. */
    @GameTest(template = PLOT, timeoutTicks = 100)
    public static void aBellowsSprayerBurnsTheDummy(GameTestHelper t) {
        Mount m = Mount.STANDARD;
        Assembly a = Assembly.frame(Family.BELLOWS, FrameSize.STANDARD, Rarity.RARE, "minecraft:iron_ingot", 0.9)
                .with("tank", part(PartKind.TANK, "standard", m)).with("pump", part(PartKind.PUMP, "hand", m))
                .with("nozzle", part(PartKind.NOZZLE, "cone", m)).with("grip", part(PartKind.GRIP, "plain", m));
        check(t, AssemblyCompiler.compile(a).ready(), "the sprayer is whole");
        ItemStack bellows = new ItemStack(ModItems.artifact(ArtifactKind.BELLOWS));
        Frames.write(bellows, a);
        GunState s = new GunState();
        s.rounds = 1000;
        s.metal = "lava";
        bellows.getOrCreateTag().putString(GunService.STATE, s.encode());
        LivingEntity target = dummy(t);
        ServerPlayer p = smith(t, bellows);
        float before = target.getHealth();
        GunService.input(p, new GunInputPacket(GunInputPacket.TRIGGER, true));
        // the spray lands every few game ticks, so the smith is ticked along with the world
        t.onEachTick(() -> tick(p, 1));
        t.succeedWhen(() -> {
            if (!target.isOnFire() && target.getHealth() >= before) throw new net.minecraft.gametest.framework.GameTestAssertException("the dummy was sprayed");
        });
    }

    /** Drive: a chain held on the dummy grinds it. */
    @GameTest(template = PLOT, timeoutTicks = 100)
    public static void aChainDriveGrindsTheDummy(GameTestHelper t) {
        Assembly a = Rigs.bare(Family.DRIVE, Rarity.RARE, "minecraft:iron_ingot", 0.9)
                .with("drive", part(PartKind.DRIVE, "chain", Mount.STANDARD));
        ItemStack blade = new ItemStack(Items.IRON_SWORD);
        blade.getOrCreateTag().putString(RigStacks.TAG, a.encode());
        blade.getOrCreateTag().putString(RigStacks.RIG, AssemblyCompiler.compile(a).encode());
        LivingEntity target = dummy(t);
        // close enough to touch
        target.moveTo(t.absoluteVec(new Vec3(4.2, 2, 4.5)));
        ServerPlayer p = smith(t, blade);
        float before = target.getHealth();
        RigService.input(p, true);
        // the chain bites every few game ticks, so the smith is ticked along with the world
        t.onEachTick(() -> tick(p, 1));
        t.succeedWhen(() -> {
            if (target.getHealth() >= before) throw new net.minecraft.gametest.framework.GameTestAssertException("the chain bit the dummy");
        });
    }

    /** Tool: Widen on an Efficiency seat mines the 3x3 round the struck block. */
    @GameTest(template = PLOT, timeoutTicks = 100)
    public static void aWidenedSeatMinesASquare(GameTestHelper t) {
        Part seat = new Part(PartKind.SEAT, "enchant", Mount.STANDARD, EnchantSeat.material("minecraft:efficiency", 5), 0.9, 3,
                java.util.List.of(), "", Seat.SNUG, false).cut(new com.jams.relicforge.core.assembly.Cut("widen", 1));
        Assembly a = Rigs.bare(Family.TOOL, Rarity.RARE, "minecraft:iron_ingot", 0.9).with("seat", seat);
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.getOrCreateTag().putString(RigStacks.TAG, a.encode());
        pick.getOrCreateTag().putString(RigStacks.RIG, AssemblyCompiler.compile(a).encode());
        // a wall of stone across x 4, facing the smith
        for (int y = 2; y <= 4; y++) for (int z = 3; z <= 5; z++) t.setBlock(4, y, z, Blocks.STONE);
        ServerPlayer p = smith(t, pick);
        BlockPos mid = t.absolutePos(new BlockPos(4, 3, 4));
        p.gameMode.destroyBlock(mid);
        int left = 0;
        for (int y = 2; y <= 4; y++) for (int z = 3; z <= 5; z++) if (!t.getBlockState(new BlockPos(4, y, z)).isAir()) left++;
        check(t, left == 0, "the square came down, " + left + " left");
        t.succeed();
    }
}
