package com.jams.relicforge.core.rune.works;

/** A block position in the works core (Runeworks): pure, so shapes and channels are testable without a world. */
public record Cell(int x, int y, int z) {
    public Cell step(Side s) {
        return new Cell(x + s.dx, y + s.dy, z + s.dz);
    }

    public Cell step(Side s, int n) {
        return new Cell(x + s.dx * n, y + s.dy * n, z + s.dz * n);
    }

    public Cell add(int dx, int dy, int dz) {
        return new Cell(x + dx, y + dy, z + dz);
    }

    /** One carved face: a block and the side it was cut into. */
    public record Face(Cell cell, Side side) {
        /** The block in front of the face (the air it looks into). */
        public Cell front() {
            return cell.step(side);
        }
    }

    public Face face(Side s) {
        return new Face(this, s);
    }
}
