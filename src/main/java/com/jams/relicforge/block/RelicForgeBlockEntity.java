package com.jams.relicforge.block;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.ForgeHint;
import com.jams.relicforge.core.fusion.ForgeOutcome;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.menu.RelicForgeMenu;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The forge station. Holds two to five input relics and one output, plus the mana infused so far.
 *
 * How forging works:
 *  - The dial sets how fast mana flows (a trickle for fine work, a flood to get close quickly).
 *  - "Infuse" channels mana from the player's own pool into the forge while they stay at it.
 *    Infusion is kept between sessions, so large forges can be filled across several pools of mana.
 *  - The forge reports the book's smells as it fills; the target itself is never shown.
 *  - "Seal" commits. In the sweet spot the relics fuse; otherwise the infused mana is lost and the
 *    relics stay put. Changing the inputs spills whatever was infused.
 */
public class RelicForgeBlockEntity extends BlockEntity implements MenuProvider {
    public static final int INPUTS = 5;
    public static final int OUTPUT = 5;
    public static final int SLOTS = 6;

    // ContainerData indices (synced to the open menu as shorts).
    public static final int DATA_INFUSION_TENTHS = 0;
    public static final int DATA_DIAL = 1;
    public static final int DATA_INFUSING = 2;
    public static final int DATA_HINT = 3;
    public static final int DATA_RESULT_RARITY = 4;
    public static final int DATA_INPUT_COUNT = 5;
    public static final int DATA_COUNT = 6;

    // Menu button ids.
    public static final int BUTTON_TOGGLE_INFUSE = 0;
    public static final int BUTTON_SEAL = 1;
    public static final int BUTTON_DIAL_BASE = 1000;

    private static final double MAX_INFUSION = 3000; // fits the short-sized sync (x10)
    private static final double MAX_REACH_SQR = 8 * 8;

    private final ItemStackHandler items = createHandler(this::onSlotChanged);

    private double infusion;
    private int dial = 30;
    private boolean infusing;
    @Nullable private UUID infuser;

    // Derived, recomputed when inputs change.
    @Nullable private List<RelicGenome> cachedInputs;
    private ForgeHint hint = ForgeHint.EMPTY;
    private int resultRarity = -1;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_INFUSION_TENTHS -> (int) Math.round(infusion * 10);
                case DATA_DIAL -> dial;
                case DATA_INFUSING -> infusing ? 1 : 0;
                case DATA_HINT -> hint.ordinal();
                case DATA_RESULT_RARITY -> resultRarity;
                case DATA_INPUT_COUNT -> inputs().size();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            // Server is authoritative; the client copy is a SimpleContainerData.
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public RelicForgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RELIC_FORGE.get(), pos, state);
    }

    /** Shared by the block entity and the client-side menu so slot rules match on both sides. */
    public static ItemStackHandler createHandler(Runnable onChange) {
        return new ItemStackHandler(SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                onChange.run();
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return slot < INPUTS && stack.getItem() instanceof RelicItem && RelicNbt.fromStack(stack).isPresent();
            }

            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }
        };
    }

    public ItemStackHandler items() { return items; }

    public ContainerData data() { return data; }

    // --- inputs -------------------------------------------------------------------------------

    private void onSlotChanged() {
        setChanged();
        cachedInputs = null;
        // New inputs, new rune: whatever was infused spills out.
        if (infusion > 0 || infusing) {
            infusion = 0;
            infusing = false;
        }
        refreshHint();
    }

    public List<RelicGenome> inputs() {
        if (cachedInputs == null) {
            List<RelicGenome> list = new ArrayList<>();
            for (int i = 0; i < INPUTS; i++) RelicNbt.fromStack(items.getStackInSlot(i)).ifPresent(list::add);
            cachedInputs = list;
        }
        return cachedInputs;
    }

    private void refreshHint() {
        List<RelicGenome> in = inputs();
        if (in.size() < 2) {
            hint = ForgeHint.EMPTY;
            resultRarity = -1;
            return;
        }
        ForgeEvaluator.Report report = RelicContent.evaluator().evaluate(in, infusion);
        hint = ForgeHint.of(report);
        resultRarity = report.resultRarity().ordinal();
    }

    // --- buttons (from the menu, server side) ------------------------------------------------

    public void handleButton(ServerPlayer player, int id) {
        if (id >= BUTTON_DIAL_BASE && id <= BUTTON_DIAL_BASE + ForgeHint.DIAL_MAX) {
            dial = id - BUTTON_DIAL_BASE;
            setChanged();
        } else if (id == BUTTON_TOGGLE_INFUSE) {
            if (infusing) stopInfusing(null);
            else startInfusing(player);
        } else if (id == BUTTON_SEAL) {
            seal(player);
        }
    }

    private void startInfusing(ServerPlayer player) {
        refreshHint();
        if (!items.getStackInSlot(OUTPUT).isEmpty()) {
            tell(player, Component.translatable("message.relicforge.forge.take_output"), ChatFormatting.YELLOW);
            return;
        }
        if (inputs().size() < 2) {
            tell(player, Component.translatable("message.relicforge.forge.need_two"), ChatFormatting.YELLOW);
            return;
        }
        if (!hint.infusable) {
            tell(player, Component.translatable("hint.relicforge.forge." + hint.id()), ChatFormatting.RED);
            return;
        }
        infusing = true;
        infuser = player.getUUID();
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.6f, 1.6f);
    }

    private void stopInfusing(@Nullable Component reason) {
        if (!infusing) return;
        infusing = false;
        if (reason != null && infuser != null && level.getPlayerByUUID(infuser) instanceof ServerPlayer p) {
            tell(p, reason, ChatFormatting.YELLOW);
        }
        level.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.5f, 1.6f);
    }

    private void seal(ServerPlayer player) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        infusing = false;
        List<RelicGenome> in = inputs();
        if (in.size() < 2 || !items.getStackInSlot(OUTPUT).isEmpty()) return;
        ForgeEvaluator.Report report = RelicContent.evaluator().evaluate(in, infusion);
        Vec3 top = Vec3.atCenterOf(worldPosition).add(0, 0.8, 0);

        if (report.outcome().success) {
            RelicGenome result = RelicContent.fusion().fuse(in, RelicContent.worldSalt(serverLevel.getServer()));
            for (int i = 0; i < INPUTS; i++) items.setStackInSlot(i, ItemStack.EMPTY); // also spills infusion to 0
            items.setStackInSlot(OUTPUT, RelicNbt.toStack(result));
            serverLevel.playSound(null, worldPosition, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8f, 1.4f);
            serverLevel.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.2f, 0.8f);
            Visuals.send(serverLevel, VfxPacket.Kind.RUPTURE, result, top, top, 1.5f, 1);
            tell(player, Component.translatable("message.relicforge.forge.success", Component.literal(result.name())
                    .withStyle(RelicItem.color(result.rarity()))), ChatFormatting.GOLD);
        } else {
            infusion = 0;
            serverLevel.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1f, 0.7f);
            serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE, top.x, top.y, top.z, 25, 0.3, 0.2, 0.3, 0.02);
            ForgeOutcome o = report.outcome();
            tell(player, Component.translatable("message.relicforge.forge.failure", o.smell,
                    Component.translatable("outcome.relicforge." + o.id())), ChatFormatting.RED);
        }
        refreshHint();
        setChanged();
    }

    // --- ticking -------------------------------------------------------------------------------

    public static void serverTick(Level level, BlockPos pos, BlockState state, RelicForgeBlockEntity be) {
        if (!be.infusing || !(level instanceof ServerLevel serverLevel)) return;
        Player p = be.infuser == null ? null : level.getPlayerByUUID(be.infuser);
        if (!(p instanceof ServerPlayer player) || !player.isAlive()
                || !(player.containerMenu instanceof RelicForgeMenu menu) || !menu.isFor(pos)
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_REACH_SQR) {
            be.stopInfusing(null);
            return;
        }
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) {
            be.stopInfusing(null);
            return;
        }
        double want = ForgeHint.flowPerSecond(be.dial) / 20.0;
        double taken = core.pool(ResourceKind.MANA).drain(Math.min(want, MAX_INFUSION - be.infusion));
        core.markStateDirty();
        if (taken <= 0) {
            be.stopInfusing(Component.translatable("message.relicforge.forge.out_of_mana"));
            return;
        }
        be.infusion += taken;
        be.refreshHint();
        be.setChanged();

        if (level.getGameTime() % 5 == 0 && !be.inputs().isEmpty()) {
            Vec3 top = Vec3.atCenterOf(pos).add(0, 0.9, 0);
            float glow = switch (be.hint) {
                case READY -> 1.0f;
                case UNDER, OVER -> 0.6f;
                default -> 0.3f;
            };
            Visuals.send(serverLevel, VfxPacket.Kind.CHARGE, be.inputs().get(0), top, top, 1.2f, glow);
        }
        if (level.getGameTime() % 30 == 0) {
            level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.6f,
                    be.hint == ForgeHint.READY ? 1.4f : 0.9f);
        }
    }

    // --- persistence, menu, drops ------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        tag.putDouble("Infusion", infusion);
        tag.putInt("Dial", dial);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        items.deserializeNBT(tag.getCompound("Items"));
        infusion = tag.getDouble("Infusion");
        dial = tag.contains("Dial") ? tag.getInt("Dial") : 30;
        infusing = false;
        cachedInputs = null;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        refreshHint();
    }

    public void dropContents() {
        if (level == null) return;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (!stack.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, stack);
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.relicforge.relic_forge");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        refreshHint();
        return new RelicForgeMenu(containerId, inventory, this);
    }

    private static void tell(ServerPlayer player, Component message, ChatFormatting color) {
        player.displayClientMessage(message.copy().withStyle(color), true);
    }
}
