package com.jams.relicforge.menu;

import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.core.pocket.PocketPiles;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PickerOpenPacket;
import com.jams.relicforge.network.PocketContentsPacket;
import com.jams.relicforge.pocket.Drawer;
import com.jams.relicforge.pocket.Pocket;
import com.jams.relicforge.pocket.PocketKey;
import com.jams.relicforge.pocket.Pocketable;
import com.jams.relicforge.registry.ModMenus;
import com.jams.relicforge.spatial.CoreItemHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.spatial.TrinketHandler;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

/**
 * The Sub-space Pocket screen's menu: only the player's inventory is made of slots. The piles aren't slots (they hold
 * far more than a stack); the screen draws them and every click on one travels as a {@code PocketActionPacket}, which
 * lands in {@link #act}. The server is the only one that changes the Pocket; the screen is sent the piles whenever
 * they change while it is open.
 */
public class PocketMenu extends AbstractContainerMenu {
    public static final int WIDTH = 347, HEIGHT = 234;
    public static final int INVENTORY_X = (WIDTH - 162) / 2 + 1, INVENTORY_Y = 154;
    public static final int INV_FIRST = 0;

    @Nullable private final Pocket pocket; // server side only
    private final Player player;

    /** Client side, from the open-screen packet. */
    public PocketMenu(int containerId, Inventory inventory, FriendlyByteBuf buf) {
        this(containerId, inventory, (Pocket) null);
    }

    /** Server side. */
    public PocketMenu(int containerId, Inventory inventory, @Nullable Pocket pocket) {
        super(ModMenus.POCKET.get(), containerId);
        this.pocket = pocket;
        this.player = inventory.player;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, INVENTORY_X + col * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, INVENTORY_X + col * 18, INVENTORY_Y + 58));
    }

    /** Shift-click in the inventory: into the Pocket, if it takes it. */
    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        if (pocket == null) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        if (pocket.stow(stack) > 0) slot.setChanged();
        return ItemStack.EMPTY; // never loop: one stow per click
    }

    @Override
    public boolean stillValid(Player who) {
        return who.isAlive();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (pocket != null && player instanceof ServerPlayer sp && pocket.takeDirty()) {
            send(sp, pocket);
            if (pocket.piles().total() >= 1000) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "workshop/pocket_full");
        }
    }

    public static void send(ServerPlayer sp, Pocket pocket) {
        List<PickerOpenPacket.Entry> piles = new ArrayList<>();
        for (PocketPiles.Pile<PocketKey> p : pocket.piles().piles()) piles.add(new PickerOpenPacket.Entry(p.key.view(), p.count(), p.kept()));
        int stow = 0;
        for (Drawer d : pocket.autoStow()) stow |= 1 << d.ordinal();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new PocketContentsPacket(piles, pocket.tier(),
                pocket.piles().capacity(), pocket.piles().total(), stow, new ArrayList<>(pocket.remembered())));
    }

    // --- actions (server) --------------------------------------------------------------------

    public enum Action { TAKE, TAKE_TO_CURSOR, INSERT_CARRIED, KEEP, STOW_ALL, AUTO_STOW, REMEMBER, EQUIP }

    /** One click on the Pocket's side of the screen. {@code n}: how many (-1 a whole stack); {@code flag}: on or off. */
    public void act(ServerPlayer sp, Action action, ItemStack keyStack, int n, boolean flag, String text) {
        if (pocket == null) return;
        PocketKey key = keyStack.isEmpty() ? null : PocketKey.of(keyStack);
        switch (action) {
            case TAKE -> {
                if (key == null) return;
                int want = n < 0 ? key.view().getMaxStackSize() : n;
                ItemStack out = pocket.take(key, want);
                if (!sp.getInventory().add(out)) {
                    pocket.piles().insert(key, out.getCount(), false); // full: back it goes (room was there a moment ago)
                    pocket.markDirty();
                }
            }
            case TAKE_TO_CURSOR -> {
                if (key == null) return;
                ItemStack carried = getCarried();
                int want = n < 0 ? key.view().getMaxStackSize() : n;
                if (carried.isEmpty()) {
                    setCarried(pocket.take(key, want));
                } else if (ItemStack.isSameItemSameTags(carried, key.view())) {
                    int room = carried.getMaxStackSize() - carried.getCount();
                    ItemStack more = pocket.take(key, Math.min(room, want));
                    carried.grow(more.getCount());
                    setCarried(carried);
                }
            }
            case INSERT_CARRIED -> {
                ItemStack carried = getCarried();
                if (carried.isEmpty()) return;
                if (n == 1) {
                    ItemStack one = carried.split(1);
                    if (pocket.stow(one) == 0) carried.grow(1);
                } else {
                    pocket.stow(carried);
                }
                setCarried(carried);
            }
            case KEEP -> {
                if (key != null) pocket.setKept(key, flag);
            }
            case STOW_ALL -> {
                // The main inventory only: the hotbar, armour and off hand stay as they are.
                Inventory inv = sp.getInventory();
                for (int i = 9; i < 36; i++) {
                    ItemStack s = inv.getItem(i);
                    if (!s.isEmpty() && pocket.stow(s) > 0) inv.setChanged();
                }
            }
            case AUTO_STOW -> {
                if (n >= 0 && n < Drawer.values().length) pocket.setStows(Drawer.values()[n], flag);
            }
            case REMEMBER -> pocket.setRemembered(text, flag);
            case EQUIP -> {
                if (key != null) equip(sp, key);
            }
        }
        broadcastChanges();
    }

    /** A relic into the first free core slot; a trinket into its slot; armour onto the body; else into the inventory. */
    private void equip(ServerPlayer sp, PocketKey key) {
        if (pocket.piles().count(key) <= 0) return;
        ItemStack one = key.stack(1);
        SpatialCore core = SpatialCore.get(sp).orElse(null);
        if (core != null) {
            CoreItemHandler slots = new CoreItemHandler(core);
            for (int i = 0; i < SpatialCore.SLOTS; i++) {
                if (slots.insertItem(i, one, true).isEmpty()) {
                    slots.insertItem(i, pocket.take(key, 1), false);
                    return;
                }
            }
            TrinketHandler trinkets = new TrinketHandler(core);
            for (int i = 0; i < SpatialCore.TRINKETS; i++) {
                if (trinkets.insertItem(i, one, true).isEmpty()) {
                    trinkets.insertItem(i, pocket.take(key, 1), false);
                    return;
                }
            }
        }
        if (one.getItem() instanceof ArtifactItem a) {
            EquipmentSlot slot = ArtifactItem.slotOf(a.kind());
            if (slot != null && slot.getType() == EquipmentSlot.Type.ARMOR && sp.getItemBySlot(slot).isEmpty()) {
                sp.setItemSlot(slot, pocket.take(key, 1));
                return;
            }
        }
        ItemStack out = pocket.take(key, 1);
        if (!sp.getInventory().add(out)) {
            pocket.piles().insert(key, 1, Pocketable.keptByDefault(out));
            pocket.markDirty();
        }
    }
}
