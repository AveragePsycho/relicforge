package com.jams.relicforge.network;

import com.jams.relicforge.core.workshop.Stage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: open a workshop stage's minigame for the workpiece in {@code offhand ? off : main}
 * hand, at the station at {@code pos}. Carries everything the screen needs to play it.
 *
 * @param window   the station tier's window (the client multiplies in its accessibility setting)
 * @param options  the anvil's patterns (artifact kinds or delivery families), or the quench media on offer
 * @param choices  per rune at the inscription table, the candidates a clean trace can pick from (first is the roll)
 * @param heat     the work's heat now (the quench starts from it)
 * @param aids     what widened this stage's window (flux, blaze powder, the smith's mastery), to show the player
 * @param glyphs   the inscription table's script (rf191): each rune as {@code RuneScript.Glyph.encode} writes it
 * @param practice a practice run (rf191): nothing is held and no result goes back
 * @param twist    the twist the station's wheel lands on (rf516, {@code Twist.id()}; "none" for none)
 * @param rig      expandable stations: what the station is built as ({@code Rig.encode}; "" for a bare core)
 */
public record StageOpenPacket(BlockPos pos, Stage stage, boolean offhand, double window, long seed, double volatility,
                              List<String> elements, List<String> options, List<List<Choice>> choices, double heat,
                              int job, int rarity, List<Component> aids, List<String> glyphs, boolean practice, String twist, String rig) {
    public StageOpenPacket(BlockPos pos, Stage stage, boolean offhand, double window, long seed, double volatility, List<String> elements,
                           List<String> options, List<List<Choice>> choices, double heat, int job, int rarity, List<Component> aids,
                           List<String> glyphs, boolean practice, String twist) {
        this(pos, stage, offhand, window, seed, volatility, elements, options, choices, heat, job, rarity, aids, glyphs, practice, twist, "");
    }

    public StageOpenPacket(BlockPos pos, Stage stage, boolean offhand, double window, long seed, double volatility, List<String> elements,
                           List<String> options, List<List<Choice>> choices, double heat, int job, int rarity, List<Component> aids,
                           List<String> glyphs, boolean practice) {
        this(pos, stage, offhand, window, seed, volatility, elements, options, choices, heat, job, rarity, aids, glyphs, practice, "none");
    }

    /** Expandable stations: what the station is built as. */
    public com.jams.relicforge.core.workshop.Rig rigOf() {
        return com.jams.relicforge.core.workshop.Rig.decode(rig);
    }

    /** rf516: the twist this stage meets. */
    public com.jams.relicforge.core.workshop.Twist twistKind() {
        return com.jams.relicforge.core.workshop.Twist.byId(twist);
    }

    /** A candidate: its id, label, and its weave aspect at the inscription table ("" for none). */
    public record Choice(String id, Component label, String tag) {
        public Choice(String id, Component label) {
            this(id, label, "");
        }
    }

    /** The job index a brew carried to the Resonance Altar opens with (alchemy, rf113). */
    public static final int BREW_JOB = 99;

    public static void encode(StageOpenPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeEnum(p.stage);
        buf.writeBoolean(p.offhand);
        buf.writeDouble(p.window);
        buf.writeLong(p.seed);
        buf.writeDouble(p.volatility);
        buf.writeCollection(p.elements, FriendlyByteBuf::writeUtf);
        buf.writeCollection(p.options, FriendlyByteBuf::writeUtf);
        buf.writeVarInt(p.choices.size());
        for (List<Choice> l : p.choices) {
            buf.writeVarInt(l.size());
            for (Choice c : l) {
                buf.writeUtf(c.id);
                buf.writeComponent(c.label);
                buf.writeUtf(c.tag);
            }
        }
        buf.writeDouble(p.heat);
        buf.writeVarInt(p.job);
        buf.writeVarInt(p.rarity);
        buf.writeCollection(p.aids, FriendlyByteBuf::writeComponent);
        buf.writeCollection(p.glyphs, FriendlyByteBuf::writeUtf);
        buf.writeBoolean(p.practice);
        buf.writeUtf(p.twist == null ? "none" : p.twist, 32);
        buf.writeUtf(p.rig == null ? "" : p.rig, 512);
    }

    public static StageOpenPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Stage stage = buf.readEnum(Stage.class);
        boolean offhand = buf.readBoolean();
        double window = buf.readDouble();
        long seed = buf.readLong();
        double vol = buf.readDouble();
        List<String> elements = buf.readList(FriendlyByteBuf::readUtf);
        List<String> options = buf.readList(FriendlyByteBuf::readUtf);
        int n = Math.min(8, buf.readVarInt());
        List<List<Choice>> choices = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int m = Math.min(8, buf.readVarInt());
            List<Choice> l = new ArrayList<>();
            for (int k = 0; k < m; k++) l.add(new Choice(buf.readUtf(), buf.readComponent(), buf.readUtf(16)));
            choices.add(l);
        }
        double heat = buf.readDouble();
        int job = buf.readVarInt(), rarity = buf.readVarInt();
        int na = Math.min(8, buf.readVarInt());
        List<Component> aids = new ArrayList<>();
        for (int i = 0; i < na; i++) aids.add(buf.readComponent());
        List<String> glyphs = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 16), b -> b.readUtf(128));
        boolean practice = buf.readBoolean();
        String twist = buf.readUtf(32);
        String rig = buf.readUtf(512);
        return new StageOpenPacket(pos, stage, offhand, window, seed, vol, elements, options, choices, heat, job, rarity, aids, glyphs, practice, twist, rig);
    }

    public static void handle(StageOpenPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.client.workshop.ClientWorkshop.open(msg);
    }
}
