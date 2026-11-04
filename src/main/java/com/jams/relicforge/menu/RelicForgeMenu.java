package com.jams.relicforge.menu;

import com.jams.relicforge.block.RelicForgeBlockEntity;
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
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;

import javax.annotation.Nullable;

/**
 * The Hearth's menu: ten input slots in two rows, the output (the workpiece) on the right, the
 * workshop's status between them and the inventory. "Begin forging" travels as a menu button click.
 */
public class RelicForgeMenu extends AbstractContainerMenu {
    public static final int[][] INPUT_POS = new int[RelicForgeBlockEntity.INPUTS][];
    public static final int OUTPUT_X = 148, OUTPUT_Y = 28;

    static {
        for (int i = 0; i < RelicForgeBlockEntity.INPUTS; i++) INPUT_POS[i] = new int[]{12 + (i % 5) * 20, 18 + (i / 5) * 20};
    }
    public static final int INVENTORY_Y = 154;

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final BlockPos pos;
    @Nullable private final RelicForgeBlockEntity forge; // server side only

    /** Client side, from the open-screen packet. */
    public RelicForgeMenu(int containerId, Inventory inventory, FriendlyByteBuf buf) {
        this(containerId, inventory, RelicForgeBlockEntity.createHandler(() -> {}),
                new SimpleContainerData(RelicForgeBlockEntity.DATA_COUNT), buf.readBlockPos(), null);
    }

    /** Server side. */
    public RelicForgeMenu(int containerId, Inventory inventory, RelicForgeBlockEntity forge) {
        this(containerId, inventory, forge.items(), forge.data(), forge.getBlockPos(), forge);
    }

    private RelicForgeMenu(int containerId, Inventory inventory, IItemHandler items, ContainerData data,
                           BlockPos pos, @Nullable RelicForgeBlockEntity forge) {
        super(ModMenus.RELIC_FORGE.get(), containerId);
        this.access = ContainerLevelAccess.create(inventory.player.level(), pos);
        this.data = data;
        this.pos = pos;
        this.forge = forge;

        for (int i = 0; i < RelicForgeBlockEntity.INPUTS; i++) {
            addSlot(new SlotItemHandler(items, i, INPUT_POS[i][0], INPUT_POS[i][1]));
        }
        addSlot(new SlotItemHandler(items, RelicForgeBlockEntity.OUTPUT, OUTPUT_X, OUTPUT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(net.minecraft.world.entity.player.Player player) {
                return forge == null || forge.hold().mayTake(player);
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, INVENTORY_Y + 58));
        addDataSlots(data);
    }

    /** Whether the inputs take this (the Pocket's picker offers only what they do). */
    public boolean acceptsInput(ItemStack stack) {
        return slots.get(0).mayPlace(stack);
    }

    /** Puts a stack into the inputs as shift-click would; returns what didn't fit (the Pocket's picker, P10). */
    public ItemStack insertInputs(ItemStack stack) {
        moveItemStackTo(stack, 0, RelicForgeBlockEntity.INPUTS, false);
        return stack;
    }

    public boolean isFor(BlockPos blockPos) {
        return pos.equals(blockPos);
    }

    public int get(int dataIndex) {
        return data.get(dataIndex);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (forge != null && player instanceof ServerPlayer serverPlayer) {
            forge.handleButton(serverPlayer, id);
        }
        return true;
    }

    /** Shift-click: relics into the inputs; anything from the forge back to the inventory. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int forgeSlots = RelicForgeBlockEntity.SLOTS;
        if (index < forgeSlots) {
            if (!moveItemStackTo(stack, forgeSlots, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, RelicForgeBlockEntity.INPUTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.RELIC_FORGE.get());
    }
}
