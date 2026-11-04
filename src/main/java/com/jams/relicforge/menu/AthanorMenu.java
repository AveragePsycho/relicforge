package com.jams.relicforge.menu;

import com.jams.relicforge.alchemy.Lab;
import com.jams.relicforge.block.AthanorBlockEntity;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Athanor's menu (rf113): ten reagent slots in two rows, the bottles beside them, the brew vessel out on the
 * right, the plan's panel under them and the inventory. "Begin brewing" travels as a menu button click.
 */
public class AthanorMenu extends AbstractContainerMenu {
    public static final int[][] INPUT_POS = new int[AthanorBlockEntity.INPUTS][];
    public static final int BOTTLE_X = 116, BOTTLE_Y = 28, OUTPUT_X = 152, OUTPUT_Y = 28;
    /** Where the inventory starts: low enough for the plan's lines, high enough that the screen fits in 240 (rf310). */
    public static final int INVENTORY_Y = 160;

    static {
        for (int i = 0; i < AthanorBlockEntity.INPUTS; i++) INPUT_POS[i] = new int[]{8 + (i % 5) * 20, 18 + (i / 5) * 20};
    }

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final BlockPos pos;
    @Nullable private final AthanorBlockEntity athanor;

    public AthanorMenu(int containerId, Inventory inventory, FriendlyByteBuf buf) {
        this(containerId, inventory, AthanorBlockEntity.createHandler(() -> {}), new SimpleContainerData(AthanorBlockEntity.DATA_COUNT),
                buf.readBlockPos(), null);
    }

    public AthanorMenu(int containerId, Inventory inventory, AthanorBlockEntity athanor) {
        this(containerId, inventory, athanor.items(), athanor.data(), athanor.getBlockPos(), athanor);
    }

    private AthanorMenu(int containerId, Inventory inventory, IItemHandler items, ContainerData data, BlockPos pos,
                        @Nullable AthanorBlockEntity athanor) {
        super(ModMenus.ATHANOR.get(), containerId);
        this.access = ContainerLevelAccess.create(inventory.player.level(), pos);
        this.data = data;
        this.pos = pos;
        this.athanor = athanor;
        for (int i = 0; i < AthanorBlockEntity.INPUTS; i++) addSlot(new SlotItemHandler(items, i, INPUT_POS[i][0], INPUT_POS[i][1]));
        addSlot(new SlotItemHandler(items, AthanorBlockEntity.BOTTLES, BOTTLE_X, BOTTLE_Y));
        addSlot(new SlotItemHandler(items, AthanorBlockEntity.OUTPUT, OUTPUT_X, OUTPUT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(net.minecraft.world.entity.player.Player player) {
                return athanor == null || athanor.hold().mayTake(player);
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, INVENTORY_Y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, INVENTORY_Y + 58));
        addDataSlots(data);
    }

    public BlockPos pos() {
        return pos;
    }

    public int get(int index) {
        return data.get(index);
    }

    public List<ItemStack> inputs() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < AthanorBlockEntity.INPUTS; i++) out.add(getSlot(i).getItem());
        return out;
    }

    public int bottles() {
        return getSlot(AthanorBlockEntity.BOTTLES).getItem().getCount();
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (athanor != null && player instanceof ServerPlayer sp) athanor.handleButton(sp, id);
        return true;
    }

    /** Shift-click: bottles to the bottle slot, reagents to the inputs; anything from the Athanor back to the inventory. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int own = AthanorBlockEntity.SLOTS;
        if (index < own) {
            if (!moveItemStackTo(stack, own, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(Items.GLASS_BOTTLE)) {
            if (!moveItemStackTo(stack, AthanorBlockEntity.BOTTLES, AthanorBlockEntity.BOTTLES + 1, false)) return ItemStack.EMPTY;
        } else if (!Lab.isReagent(stack) || !moveItemStackTo(stack, 0, AthanorBlockEntity.INPUTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.ATHANOR.get());
    }
}
