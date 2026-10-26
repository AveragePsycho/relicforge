package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.backrooms.pieces.Atrium;
import com.jams.relicforge.core.backrooms.pieces.Breakroom;
import com.jams.relicforge.core.backrooms.pieces.Closet;
import com.jams.relicforge.core.backrooms.pieces.CopyRoom;
import com.jams.relicforge.core.backrooms.pieces.Cubicles;
import com.jams.relicforge.core.backrooms.pieces.DoorGallery;
import com.jams.relicforge.core.backrooms.pieces.EndlessHall;
import com.jams.relicforge.core.backrooms.pieces.FloodedRoom;
import com.jams.relicforge.core.backrooms.pieces.InsideOutRoom;
import com.jams.relicforge.core.backrooms.pieces.LiftLobby;
import com.jams.relicforge.core.backrooms.pieces.OversizedRoom;
import com.jams.relicforge.core.backrooms.pieces.PenroseStair;
import com.jams.relicforge.core.backrooms.pieces.Shaft;
import com.jams.relicforge.core.backrooms.pieces.StairsToNowhere;
import com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom;
import com.jams.relicforge.core.backrooms.pieces.UpsideDownRoom;

import java.util.List;
import java.util.stream.Stream;

/** Every set piece the layout can place. Add new ones here. */
public final class Pieces {
    private Pieces() {}

    public static final List<Piece> ALL = List.of(
            new PenroseStair(),
            new Atrium(),
            new Closet(),
            new EndlessHall(),
            new UpsideDownRoom(),
            new Cubicles(),
            new FloodedRoom(),
            new DoorGallery(),
            new StairsToNowhere(),
            new CopyRoom(),
            new Shaft(),
            new Breakroom(),
            new LiftLobby(),
            new InsideOutRoom(),
            new OversizedRoom(),
            new UnfinishedRoom()); // never rolled: BackroomsLayout.lair places it

    /** The pieces drawn before rf566, in their old order: what an epoch from before this generation still rolls from. */
    public static final List<Piece> LEGACY = Stream.concat(ALL.subList(0, 9).stream(), Stream.of(ALL.get(ALL.size() - 1))).toList();

    /** The pieces an epoch rolls from. */
    public static List<Piece> rolled(int epoch) {
        return Epochs.modern(epoch) ? ALL : LEGACY;
    }

    public static Piece byId(String id) {
        for (Piece p : ALL) if (p.id().equals(id)) return p;
        return null;
    }
}
