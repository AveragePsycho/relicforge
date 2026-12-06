package com.jams.relicforge.block.coupling;

import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.rune.Couplings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * What a {@link CouplingBlock} keeps: the stone it replaced, and for each coupled face its port's role and a small
 * buffer. Create's side sees only what fits the port: an Intake face takes items and fluid in, an Outflow face gives
 * them out. The Runeworks side ({@link com.jams.relicforge.rune.WorksRuntime}) reaches the whole buffer.
 */
public class CouplingBlockEntity extends BlockEntity {
    /** What a Coupling stands for if it lost its stone (it never should). */
    public static final BlockState FALLBACK = Blocks.STONE_BRICKS.defaultBlockState();
    public static final ModelProperty<BlockState> HELD = new ModelProperty<>();
    /** Items one face holds at once, and fluid in mB. */
    public static final int ITEMS = 64, FLUID = 1000;

    /** One coupled face: its port's role and its buffer. */
    public final class Face {
        public final boolean intake;
        public final ItemStackHandler items = new ItemStackHandler(1) {
            @Override
            protected void onContentsChanged(int slot) {
                moved();
            }

            @Override
            public int getSlotLimit(int slot) {
                return ITEMS;
            }
        };
        public final FluidTank fluid = new FluidTank(FLUID) {
            @Override
            protected void onContentsChanged() {
                moved();
            }
        };
        private final LazyOptional<IItemHandler> itemCap;
        private final LazyOptional<IFluidHandler> fluidCap;

        Face(boolean intake) {
            this.intake = intake;
            this.itemCap = LazyOptional.of(() -> new SidedItems(this));
            this.fluidCap = LazyOptional.of(() -> new SidedFluid(this));
        }
    }

    private BlockState held = FALLBACK;
    private final Map<Direction, Face> faces = new EnumMap<>(Direction.class);
    /** Client: game time the buffers last changed, for the Coupling's moving parts. */
    public long lastMoved = Long.MIN_VALUE;

    public CouplingBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COUPLING.get(), pos, state);
    }

    public BlockState held() {
        return held;
    }

    public Map<Direction, Face> faces() {
        return faces;
    }

    public @Nullable Face face(Direction d) {
        return faces.get(d);
    }

    /** Set up when swapped in. */
    public void setup(BlockState held, Direction face, boolean intake) {
        this.held = held;
        couple(face, intake);
    }

    public void couple(Direction face, boolean intake) {
        Face was = faces.get(face);
        if (was != null && was.intake == intake) return;
        if (was != null) drop(face, was);
        faces.put(face, new Face(intake));
        changed();
    }

    /** Takes the coupling off one face, its buffer dropped in front. */
    public void uncouple(Direction face) {
        Face was = faces.remove(face);
        if (was == null) return;
        drop(face, was);
        was.itemCap.invalidate();
        was.fluidCap.invalidate();
        changed();
    }

    /** The buffers' items, dropped when the block goes. */
    void spill() {
        for (Map.Entry<Direction, Face> e : faces.entrySet()) drop(e.getKey(), e.getValue());
    }

    private void drop(Direction face, Face f) {
        if (level == null || level.isClientSide) return;
        ItemStack s = f.items.getStackInSlot(0);
        if (!s.isEmpty()) {
            f.items.setStackInSlot(0, ItemStack.EMPTY);
            Block.popResourceFromFace(level, worldPosition, face, s);
        }
    }

    private void moved() {
        setChanged();
        if (level != null && !level.isClientSide) level.blockEvent(worldPosition, getBlockState().getBlock(), 1, 0);
    }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    /** Client: a buffer moved (the server's block event), so the flap or wheel turns. */
    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == 1) {
            if (level != null && level.isClientSide) lastMoved = level.getGameTime();
            return true;
        }
        return super.triggerEvent(id, param);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CouplingBlockEntity c) {
        if ((level.getGameTime() + pos.asLong()) % 20 == 0) Couplings.check((ServerLevel) level, pos, c);
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        Face f = side == null ? null : faces.get(side);
        if (f != null) {
            if (cap == ForgeCapabilities.ITEM_HANDLER) return f.itemCap.cast();
            if (cap == ForgeCapabilities.FLUID_HANDLER) return f.fluidCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        for (Face f : faces.values()) {
            f.itemCap.invalidate();
            f.fluidCap.invalidate();
        }
    }

    @Override
    public @NotNull ModelData getModelData() {
        return ModelData.builder().with(HELD, held).build();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Held", NbtUtils.writeBlockState(held));
        CompoundTag fs = new CompoundTag();
        faces.forEach((d, f) -> {
            CompoundTag t = new CompoundTag();
            t.putBoolean("Intake", f.intake);
            t.put("Items", f.items.serializeNBT());
            t.put("Fluid", f.fluid.writeToNBT(new CompoundTag()));
            fs.put(d.getName(), t);
        });
        tag.put("Faces", fs);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        BlockState was = held;
        held = NbtUtils.readBlockState(level != null ? level.holderLookup(Registries.BLOCK)
                : net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Held"));
        if (held.isAir()) held = FALLBACK;
        faces.clear();
        CompoundTag fs = tag.getCompound("Faces");
        for (String k : fs.getAllKeys()) {
            Direction d = Direction.byName(k);
            if (d == null) continue;
            CompoundTag t = fs.getCompound(k);
            Face f = new Face(t.getBoolean("Intake"));
            f.items.deserializeNBT(t.getCompound("Items"));
            f.fluid.readFromNBT(t.getCompound("Fluid"));
            faces.put(d, f);
        }
        if (level != null && level.isClientSide && !held.equals(was)) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Create's view of an item buffer: an Intake face only takes, an Outflow face only gives. */
    private static final class SidedItems implements IItemHandler {
        private final Face f;

        SidedItems(Face f) {
            this.f = f;
        }

        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return f.items.getStackInSlot(slot);
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return f.intake ? f.items.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return f.intake ? ItemStack.EMPTY : f.items.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return ITEMS;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return f.intake;
        }
    }

    /** Create's view of a tank: an Intake face only fills, an Outflow face only drains. */
    private static final class SidedFluid implements IFluidHandler {
        private final Face f;

        SidedFluid(Face f) {
            this.f = f;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int tank) {
            return f.fluid.getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return FLUID;
        }

        @Override
        public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
            return f.intake;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return f.intake ? f.fluid.fill(resource, action) : 0;
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            return f.intake ? FluidStack.EMPTY : f.fluid.drain(resource, action);
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            return f.intake ? FluidStack.EMPTY : f.fluid.drain(maxDrain, action);
        }
    }
}
