package com.jams.relicforge.block;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.menu.RelicForgeMenu;
import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.workshop.HearthPlan;
import com.jams.relicforge.workshop.Workshop;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Hearth (depth pass, step 4; it was the forge station, whose mana dial retired with it).
 * Ten input slots and one output. It reads its contents as a {@link HearthPlan}, scans the
 * workshop around it every two seconds, and syncs both to the open screen; "Begin forging" turns
 * the contents into a workpiece in the output slot ({@link WorkshopService#start}).
 */
public class RelicForgeBlockEntity extends BlockEntity implements MenuProvider {
    public static final int INPUTS = 10;
    public static final int OUTPUT = 10;
    public static final int SLOTS = 11;

    // ContainerData indices.
    public static final int DATA_TIER = 0;
    public static final int DATA_STATIONS = 1;
    /** 0 ready; 1 + a {@link HearthPlan.Problem}'s index; or one of the codes below. */
    public static final int DATA_STATUS = 2;
    public static final int DATA_NEED_TIER = 3;
    public static final int DATA_COUNT = 4;
    public static final int STATUS_MISSING = 50, STATUS_TIER = 51, STATUS_OUTPUT = 52;

    public static final int BUTTON_START = 0;

    private static final int SCAN_TICKS = 40;

    private final ItemStackHandler items = createHandler(this::onSlotChanged);
    @Nullable private Workshop.Scan scan;
    private int status = 1 + HearthPlan.Problem.EMPTY.ordinal();
    private int needTier, tier;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_TIER -> tier;
                case DATA_STATIONS -> scan == null ? 0 : scan.mask();
                case DATA_STATUS -> status;
                case DATA_NEED_TIER -> needTier;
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
                return slot < INPUTS && HearthPlan.accepts(stack);
            }
        };
    }

    private final OutputHold hold = new OutputHold();

    /** Who may lift the output out for now (the starter's minute). */
    public OutputHold hold() {
        return hold;
    }

    public ItemStackHandler items() {
        return items;
    }

    public ContainerData data() {
        return data;
    }

    public List<ItemStack> inputs() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < INPUTS; i++) if (!items.getStackInSlot(i).isEmpty()) out.add(items.getStackInSlot(i));
        return out;
    }

    private void onSlotChanged() {
        setChanged();
        refresh(false);
    }

    /** Re-reads the contents (and, with {@code rescan}, the workshop around it) into the synced status. */
    private void refresh(boolean rescan) {
        if (!(level instanceof ServerLevel server)) return;
        if (rescan || scan == null) scan = Workshop.scan(server, worldPosition);
        HearthPlan plan = HearthPlan.of(inputs(), RelicContent.worldSalt(server.getServer()));
        needTier = WorkshopTier.forRarity(plan.rarity()).ordinal();
        // The altar only counts towards the tier when the work will use it.
        tier = scan.tier(!plan.ok() || plan.elements().size() >= 2).ordinal();
        if (!plan.ok()) status = 1 + plan.problem().ordinal();
        else if (!scan.complete(plan.elements().size() >= 2)) status = STATUS_MISSING;
        else if (!scan.tier(plan.elements().size() >= 2).makes(plan.rarity())) status = STATUS_TIER;
        else if (!items.getStackInSlot(OUTPUT).isEmpty()) status = STATUS_OUTPUT;
        else status = 0;
    }

    public void handleButton(ServerPlayer player, int id) {
        if (id != BUTTON_START || !(level instanceof ServerLevel server)) return;
        if (!items.getStackInSlot(OUTPUT).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.relicforge.forge.take_output"), true);
            return;
        }
        // Only what the job uses goes in: an artifact takes three of its material, not the whole stack.
        List<ItemStack> slots = new ArrayList<>();
        for (int i = 0; i < INPUTS; i++) slots.add(items.getStackInSlot(i));
        List<ItemStack> taken = HearthPlan.taken(slots);
        ItemStack piece = WorkshopService.start(player, server, worldPosition, taken);
        if (piece == null) return;
        for (int i = 0; i < INPUTS; i++) {
            ItemStack left = slots.get(i).copy();
            left.shrink(taken.get(i).getCount());
            items.setStackInSlot(i, left.isEmpty() ? ItemStack.EMPTY : left);
        }
        items.setStackInSlot(OUTPUT, piece);
        hold.start(player);
        refresh(true);
    }

    // --- rf769: the kiln's store of molten metal (liquids step 1) ----------------------------------------------

    private final com.jams.relicforge.core.workshop.KilnStore kiln = new com.jams.relicforge.core.workshop.KilnStore();
    /** The kiln as last read (every few seconds): its level, the units its hollow holds, the heat it reaches. */
    public int kilnLevel, kilnCapacity, kilnCeiling, kilnTanks, kilnDucts;
    /** Kiln stones: what the kiln's walls make it (read with the rest, not saved). */
    public com.jams.relicforge.core.workshop.KilnStone.Mix kilnStone = com.jams.relicforge.core.workshop.KilnStone.Mix.NONE;
    public long kilnReadAt = Long.MIN_VALUE;

    public com.jams.relicforge.core.workshop.KilnStore kiln() {
        return kiln;
    }

    private final net.minecraftforge.common.util.LazyOptional<net.minecraftforge.items.IItemHandler> feeder =
            net.minecraftforge.common.util.LazyOptional.of(() -> new com.jams.relicforge.workshop.Kilns.Feeder(this));

    @Override
    public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> cap,
                                                                            @Nullable net.minecraft.core.Direction side) {
        if (cap == net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER) return feeder.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        feeder.invalidate();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RelicForgeBlockEntity be) {
        com.jams.relicforge.workshop.Kilns.tick((ServerLevel) level, pos, be);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        hold.save(tag);
        CompoundTag k = new CompoundTag();
        net.minecraft.nbt.ListTag molten = new net.minecraft.nbt.ListTag(), queue = new net.minecraft.nbt.ListTag();
        for (String m : kiln.encodeMolten()) molten.add(net.minecraft.nbt.StringTag.valueOf(m));
        for (String q : kiln.encodeQueue()) queue.add(net.minecraft.nbt.StringTag.valueOf(q));
        k.put("Molten", molten);
        k.put("Queue", queue);
        k.putInt("Progress", kiln.progress);
        k.putInt("Burn", kiln.burn);
        k.putInt("Lava", kiln.lava);
        k.putDouble("Purity", kiln.purity);
        tag.put("Kiln", k);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        hold.load(tag);
        CompoundTag k = tag.getCompound("Kiln");
        List<String> molten = new ArrayList<>(), queue = new ArrayList<>();
        net.minecraft.nbt.ListTag ml = k.getList("Molten", net.minecraft.nbt.Tag.TAG_STRING), ql = k.getList("Queue", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < ml.size(); i++) molten.add(ml.getString(i));
        for (int i = 0; i < ql.size(); i++) queue.add(ql.getString(i));
        kiln.decode(molten, queue);
        kiln.progress = k.getInt("Progress");
        kiln.burn = k.getInt("Burn");
        kiln.lava = k.getInt("Lava");
        kiln.purity = k.contains("Purity") ? k.getDouble("Purity") : com.jams.relicforge.core.workshop.KilnStore.COLD;
        // Forges from before the workshop held five relics and an output: move them into the new layout.
        ItemStackHandler saved = new ItemStackHandler();
        saved.deserializeNBT(tag.getCompound("Items"));
        for (int i = 0; i < SLOTS; i++) items.setStackInSlot(i, ItemStack.EMPTY);
        if (saved.getSlots() == SLOTS) {
            for (int i = 0; i < SLOTS; i++) items.setStackInSlot(i, saved.getStackInSlot(i));
        } else {
            int old = saved.getSlots();
            for (int i = 0; i < old - 1 && i < INPUTS; i++) items.setStackInSlot(i, saved.getStackInSlot(i));
            if (old > 0) items.setStackInSlot(OUTPUT, saved.getStackInSlot(old - 1));
        }
        scan = null;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // The first tick scans: scanning here could pull in chunks at the edge of the loaded area.
        scan = null;
    }

    /** rf767: hands back whatever an old Hearth still held (its inputs and output); true if there was any. */
    public boolean giveBack(net.minecraft.server.level.ServerPlayer player) {
        boolean any = false;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            items.setStackInSlot(i, ItemStack.EMPTY);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
            any = true;
        }
        if (any) setChanged();
        return any;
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
        refresh(true);
        return new RelicForgeMenu(containerId, inventory, this);
    }
}
