package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Scavenging;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.StaffMemoItem;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Searching a Backrooms floor's fixtures (audit D, core.backrooms.Scavenging): a desk's drawers or a filing cabinet in
 * the Lobby (its vending machine for almond water), a car's glovebox on the Parkade, the plant's goods in the Boiler
 * Rooms, the lifeguard's stand in the Pool Rooms, a till in the Mall, a wardrobe, nightstand or writing desk in the
 * Hotel, a locker or a lunch tray in the School, a catalogue drawer or the issue desk in the Library. Each once, until its
 * region shuffles (the find is kept against the region's epoch). Empty-handed only, so a block can still be placed on it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Scavenge extends SavedData {
    static final String NAME = "relicforge_scavenged";

    /** Searched fixtures: their position and the epoch of their region when they were. */
    private final Map<Long, Integer> searched = new HashMap<>();

    static Scavenge get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Scavenge::load, Scavenge::new, NAME);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || player.isShiftKeyDown()) return;
        if (!Backrooms.inside(level) || player.isSpectator()) return;
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        if (def == null || Scavenging.provision(def.id()) == null) return;
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        SoundEvent sound = searchable(def.id(), state);
        if (sound == null) return;
        Scavenge data = get(level);
        int epoch = epoch(def, pos);
        Integer was = data.searched.get(pos.asLong());
        if (was != null && was == epoch) return;   // searched already: the fixture does what it always did
        data.searched.put(pos.asLong(), epoch);
        if (data.searched.size() > 20000) data.searched.clear();
        data.setDirty();
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.8f, 0.9f + level.random.nextFloat() * 0.2f);
        ItemStack found = find(level, player, def.id());
        if (found.isEmpty()) return;
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 1.2f);
        if (!player.getInventory().add(found)) player.drop(found, false);
    }

    private static ItemStack find(ServerLevel level, ServerPlayer player, String floor) {
        String memo = Scavenging.nextMemo(floor, m -> com.jams.relicforge.advancement.CodeAdvancements.has(player,
                Scavenging.MEMO_ADVANCEMENT, Scavenging.criterion(m)));
        return switch (Scavenging.roll(level.random.nextDouble(), memo != null)) {
            case PROVISION -> new ItemStack(ModItems.PROVISIONS.get(Scavenging.provision(floor).item()).get());
            case MEMO -> StaffMemoItem.of(memo);
            case KEY -> com.jams.relicforge.loot.UtilityLootModifier.floorKey(level, Rarity.UNCOMMON, null, level.random.nextLong())
                    .orElse(ItemStack.EMPTY);
            case NOTHING -> ItemStack.EMPTY;
        };
    }

    /** The sound searching {@code state} makes on {@code floor}, or null if it isn't one to search there. */
    static SoundEvent searchable(String floor, BlockState state) {
        switch (floor) {
            case "lobby" -> {
                if (state.is(ModBlocks.OFFICE_DESK.get())) return SoundEvents.CHISELED_BOOKSHELF_PICKUP;
                if (state.is(ModBlocks.LOBBY_FURNITURE.get())) {
                    int p = BackroomsFurnitureBlock.piece(state);
                    if (p == Tile.OFU_FILING) return SoundEvents.IRON_TRAPDOOR_OPEN;
                    if (p == Tile.OFU_VENDING || p == Tile.OFU_VENDING_TOP) return SoundEvents.DISPENSER_DISPENSE;
                }
            }
            case "parkade" -> {
                if (state.is(ModBlocks.PARKED_CAR.get())) return SoundEvents.IRON_DOOR_OPEN;
            }
            case "boiler_rooms" -> {
                if (state.is(ModBlocks.LINE_GOODS.get())) return SoundEvents.ARMOR_EQUIP_IRON;
            }
            case "pool_rooms" -> {
                if (state.is(ModBlocks.POOL_FIXTURE.get()) && BackroomsFurnitureBlock.piece(state) == Tile.POOL_STAND) return SoundEvents.CHEST_OPEN;
            }
            case "mall" -> {
                if (state.is(ModBlocks.MALL_FIXTURE.get()) && BackroomsFurnitureBlock.piece(state) == Tile.FIX_COUNTER) return SoundEvents.CHAIN_PLACE;
            }
            case "hotel" -> {
                if (state.is(ModBlocks.HOTEL_FURNITURE.get())) {
                    int p = BackroomsFurnitureBlock.piece(state);
                    if (p == Tile.FURN_WARDROBE || p == Tile.FURN_WARDROBE_TOP) return SoundEvents.WOODEN_DOOR_OPEN;
                    if (p == Tile.FURN_NIGHTSTAND || p == Tile.FURN_DESK) return SoundEvents.CHISELED_BOOKSHELF_PICKUP;
                }
            }
            case "school" -> {
                if (state.is(ModBlocks.LOCKER.get())) return SoundEvents.IRON_TRAPDOOR_OPEN;
                if (state.is(ModBlocks.SCHOOL_FIXTURE.get()) && BackroomsFurnitureBlock.piece(state) == Tile.SCH_LUNCH) return SoundEvents.ARMOR_EQUIP_GENERIC;
            }
            case "library" -> {
                if (state.is(ModBlocks.LIBRARY_FIXTURE.get())) {
                    int p = BackroomsFurnitureBlock.piece(state);
                    if (p == Tile.LIB_CATALOGUE || p == Tile.LIB_DESK) return SoundEvents.CHISELED_BOOKSHELF_PICKUP;
                }
            }
            default -> {}
        }
        return null;
    }

    /** The epoch of the region {@code pos} is in (a shuffle moves it on, and the fixture is full again). */
    static int epoch(BackroomsLevels.Def def, BlockPos pos) {
        LevelPlan plan = BackroomsLevels.plan(def.id());
        if (plan == null) return 0;
        return BackroomsLevels.epochs(def.id()).epoch(plan.regionOf(pos.getX()), plan.regionOf(pos.getZ()));
    }

    // --- saving -----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        long[] at = new long[searched.size()];
        int[] ep = new int[searched.size()];
        int i = 0;
        for (Map.Entry<Long, Integer> e : searched.entrySet()) {
            at[i] = e.getKey();
            ep[i++] = e.getValue();
        }
        tag.putLongArray("At", at);
        tag.putIntArray("Epoch", ep);
        return tag;
    }

    static Scavenge load(CompoundTag tag) {
        Scavenge d = new Scavenge();
        long[] at = tag.getLongArray("At");
        int[] ep = tag.getIntArray("Epoch");
        for (int i = 0; i < Math.min(at.length, ep.length); i++) d.searched.put(at[i], ep[i]);
        return d;
    }
}
