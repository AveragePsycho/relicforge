package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * An Incident Board's block entity (secrets step 3): the {@link Board} on its cork and who put the board up (their Crew
 * may unpin and cut; anyone may pin and string, S8 A). Clients get the pins and threads for the board's face in the
 * world; the cork screen gets the whole of it from {@link IncidentBoards}.
 */
public class IncidentBoardBlockEntity extends BlockEntity {
    final Board board = new Board();
    UUID owner;
    String ownerName = "";

    public IncidentBoardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.INCIDENT_BOARD.get(), pos, state);
    }

    public Board board() {
        return board;
    }

    /** A joined board's anchor draws the whole wall's cork (rf655). */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(4);
    }

    /** Saved, and sent on to whoever is looking at the board in the world. */
    void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        write(tag, true);
    }

    /** The board as NBT; {@code full} adds the drawer and the Key (not needed for drawing the face). */
    void write(CompoundTag tag, boolean full) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("OwnerName", ownerName);
        tag.putInt("Next", board.nextId);
        ListTag pins = new ListTag();
        for (Board.Pin p : board.pins) pins.add(pin(p));
        tag.put("Pins", pins);
        int[] th = new int[board.threads.size() * 2];
        for (int i = 0; i < board.threads.size(); i++) {
            th[i * 2] = board.threads.get(i)[0];
            th[i * 2 + 1] = board.threads.get(i)[1];
        }
        tag.putIntArray("Threads", th);
        if (!full) return;
        ListTag drawer = new ListTag();
        for (Board.Drawn d : board.drawer) {
            CompoundTag t = pin(d.pin());
            t.putLong("At", d.at());
            drawer.add(t);
        }
        tag.put("Drawer", drawer);
        tag.putIntArray("Guess", board.guess);
        byte[] ink = new byte[board.inked.length];
        for (int i = 0; i < ink.length; i++) ink[i] = (byte) (board.inked[i] ? 1 : 0);
        tag.putByteArray("Inked", ink);
        tag.putInt("KeyRoll", board.keyRoll);
    }

    private static CompoundTag pin(Board.Pin p) {
        CompoundTag t = new CompoundTag();
        t.putInt("Id", p.id);
        if (p.card != null) t.put("Card", Casebook.write(p.card));
        t.putString("Note", p.note);
        t.putString("By", p.by);
        t.putFloat("X", p.x);
        t.putFloat("Y", p.y);
        t.putInt("Size", p.size);
        return t;
    }

    private static Board.Pin pin(CompoundTag t) {
        Evidence card = t.contains("Card") ? Casebook.read(t.getCompound("Card")) : null;
        Board.Pin p = new Board.Pin(t.getInt("Id"), card, t.getString("Note"), t.getString("By"), t.getFloat("X"), t.getFloat("Y"));
        if (t.contains("Size")) p.size = Math.max(0, Math.min(Board.SIZES - 1, t.getInt("Size")));
        return p;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
        board.nextId = Math.max(1, tag.getInt("Next"));
        board.pins.clear();
        for (Tag t : tag.getList("Pins", Tag.TAG_COMPOUND)) board.pins.add(pin((CompoundTag) t));
        board.threads.clear();
        int[] th = tag.getIntArray("Threads");
        for (int i = 0; i + 1 < th.length; i += 2) board.threads.add(new int[] {th[i], th[i + 1]});
        if (!tag.contains("Guess")) return;
        board.drawer.clear();
        for (Tag t : tag.getList("Drawer", Tag.TAG_COMPOUND))
            board.drawer.add(new Board.Drawn(pin((CompoundTag) t), ((CompoundTag) t).getLong("At")));
        int[] g = tag.getIntArray("Guess");
        for (int i = 0; i < board.guess.length; i++) board.guess[i] = i < g.length ? g[i] : -1;
        byte[] ink = tag.getByteArray("Inked");
        for (int i = 0; i < board.inked.length; i++) board.inked[i] = i < ink.length && ink[i] != 0;
        board.keyRoll = tag.getInt("KeyRoll");
        board.tidy();   // Jams 2026-11-03: boards saved holding a card twice keep it once
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        write(t, false);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
