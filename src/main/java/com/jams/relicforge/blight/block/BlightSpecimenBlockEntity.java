package com.jams.relicforge.blight.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What a specimen case holds (rf217): a kind of creature the Hive has eaten (its type id), or a player's effigy
 * ("player", with their name, id and the armour they fell in). Set by the Index (HiveWorks); the case's renderer draws
 * it Salvaged, turning slowly over its label.
 */
public class BlightSpecimenBlockEntity extends BlockEntity {
    private String kind = "";
    private String name = "";
    private @Nullable UUID player;
    private final List<ItemStack> armour = new ArrayList<>();
    private int colour = 0x46F0C8;
    /** A body in a wall (rf219): the way it faces out of the wall, and its Hive (for the beat it breathes on). */
    private @Nullable net.minecraft.core.Direction facing;
    private long hive;

    public BlightSpecimenBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLIGHT_SPECIMEN.get(), pos, state);
    }

    public String kind() {
        return kind;
    }

    public String name() {
        return name;
    }

    public @Nullable UUID player() {
        return player;
    }

    public List<ItemStack> armour() {
        return armour;
    }

    public int colour() {
        return colour;
    }

    public @Nullable net.minecraft.core.Direction facing() {
        return facing;
    }

    public long hive() {
        return hive;
    }

    /** A body in a wall (rf219): a kind of creature fused into the wall's face toward {@code facing}. */
    public void body(String kind, int colour, net.minecraft.core.Direction facing, long hive) {
        if (facing == this.facing && hive == this.hive && kind.equals(this.kind) && colour == this.colour) return;
        this.facing = facing;
        this.hive = hive;
        this.kind = "";
        set(kind, "", null, List.of(), colour);
    }

    /** Holds a kind of creature. */
    public void hold(String kind, int colour) {
        set(kind, "", null, List.of(), colour);
    }

    /** Holds a player's effigy, in the armour they fell in. */
    public void holdPlayer(String name, UUID id, List<ItemStack> armour, int colour) {
        set("player", name, id, armour, colour);
    }

    private void set(String kind, String name, @Nullable UUID id, List<ItemStack> armour, int colour) {
        if (kind.equals(this.kind) && name.equals(this.name) && java.util.Objects.equals(id, player) && colour == this.colour) return;
        this.kind = kind;
        this.name = name;
        this.player = id;
        this.armour.clear();
        for (ItemStack s : armour) this.armour.add(s.copy());
        this.colour = colour;
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Kind", kind);
        tag.putString("Name", name);
        if (player != null) tag.putUUID("Player", player);
        ListTag a = new ListTag();
        for (ItemStack s : armour) a.add(s.save(new CompoundTag()));
        tag.put("Armour", a);
        tag.putInt("Colour", colour);
        if (facing != null) tag.putString("Facing", facing.getName());
        tag.putLong("Hive", hive);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        kind = tag.getString("Kind");
        name = tag.getString("Name");
        player = tag.hasUUID("Player") ? tag.getUUID("Player") : null;
        armour.clear();
        for (Tag t : tag.getList("Armour", Tag.TAG_COMPOUND)) armour.add(ItemStack.of((CompoundTag) t));
        colour = tag.contains("Colour") ? tag.getInt("Colour") : 0x46F0C8;
        facing = tag.contains("Facing") ? net.minecraft.core.Direction.byName(tag.getString("Facing")) : null;
        hive = tag.getLong("Hive");
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).expandTowards(0, 1, 0).inflate(1);
    }
}
