package com.jams.relicforge.block;

import com.jams.relicforge.alchemy.Lab;
import com.jams.relicforge.alchemy.LabService;
import com.jams.relicforge.core.alchemy.BrewPlan;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.menu.AthanorMenu;
import com.jams.relicforge.registry.ModBlockEntities;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Athanor (rf113): the alchemy lab's hub. Ten reagent slots (one of them the base), a slot of glass bottles,
 * and the output. It reads its contents as a {@link BrewPlan}, scans the lab around it every two seconds, and syncs
 * both to the open screen; "Begin brewing" takes what the plan uses and hands out the brew vessel
 * ({@link LabService#start}).
 */
public class AthanorBlockEntity extends BlockEntity implements MenuProvider {
    public static final int INPUTS = 10, BOTTLES = 10, OUTPUT = 11, SLOTS = 12;

    public static final int DATA_TIER = 0, DATA_STATIONS = 1, DATA_STATUS = 2, DATA_NEED_TIER = 3, DATA_COUNT = 4;
    /** Status: 0 ready; 1 + a {@link BrewPlan.Problem}'s index; or one of these. */
    public static final int STATUS_MISSING = 50, STATUS_TIER = 51, STATUS_OUTPUT = 52;

    public static final int BUTTON_START = 0;

    private static final int SCAN_TICKS = 40;

    private final ItemStackHandler items = createHandler(this::onSlotChanged);
    @Nullable private Lab.Scan scan;
    private int status = 1 + BrewPlan.Problem.EMPTY.ordinal();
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
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public AthanorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ATHANOR.get(), pos, state);
    }

    public static ItemStackHandler createHandler(Runnable onChange) {
        return new ItemStackHandler(SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                onChange.run();
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                if (slot < INPUTS) return Lab.isReagent(stack);
                return slot == BOTTLES && stack.is(Items.GLASS_BOTTLE);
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
        for (int i = 0; i < INPUTS; i++) out.add(items.getStackInSlot(i));
        return out;
    }

    public int bottles() {
        return items.getStackInSlot(BOTTLES).getCount();
    }

    private void onSlotChanged() {
        setChanged();
        refresh(false);
    }

    private void refresh(boolean rescan) {
        if (!(level instanceof ServerLevel server)) return;
        if (rescan || scan == null) scan = Lab.scan(server, worldPosition);
        BrewPlan loose = Lab.plan(inputs(), bottles(), WorkshopTier.RESONANT);
        boolean res = loose.resonant();
        tier = scan.tier(res).ordinal();
        needTier = WorkshopTier.forRarity(loose.rarity()).ordinal();
        BrewPlan plan = Lab.plan(inputs(), bottles(), scan.tier(res));
        if (plan.problem() == BrewPlan.Problem.TIER) status = STATUS_TIER;
        else if (!plan.ok()) status = 1 + plan.problem().ordinal();
        else if (!scan.complete(res)) status = STATUS_MISSING;
        else if (!items.getStackInSlot(OUTPUT).isEmpty()) status = STATUS_OUTPUT;
        else status = 0;
    }

    public void handleButton(ServerPlayer player, int id) {
        if (id != BUTTON_START || !(level instanceof ServerLevel server)) return;
        if (!items.getStackInSlot(OUTPUT).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.relicforge.forge.take_output"), true);
            return;
        }
        ItemStack vessel = LabService.start(player, server, worldPosition, items);
        if (vessel == null) return;
        items.setStackInSlot(OUTPUT, vessel);
        hold.start(player);
        refresh(true);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AthanorBlockEntity be) {
        if (be.scan == null || (level.getGameTime() + pos.asLong()) % SCAN_TICKS == 0) be.refresh(true);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        hold.save(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        hold.load(tag);
        ItemStackHandler saved = new ItemStackHandler();
        saved.deserializeNBT(tag.getCompound("Items"));
        for (int i = 0; i < Math.min(SLOTS, saved.getSlots()); i++) items.setStackInSlot(i, saved.getStackInSlot(i));
        scan = null;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        scan = null;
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
        return Component.translatable("block.relicforge.athanor");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        refresh(true);
        return new AthanorMenu(containerId, inventory, this);
    }
}
