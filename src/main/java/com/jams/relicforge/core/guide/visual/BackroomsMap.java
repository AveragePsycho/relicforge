package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A real stretch of Level 0, top down, from the same layout the dimension is built from: mustard carpet,
 * wallpapered walls, lights (some flickering, some dead), two set pieces (labelled; hover one for what's strange
 * about it), and a lost player walking the shortest way to a rare EXIT door, the view following.
 */
public final class BackroomsMap extends Anim {
    /** A window found offline (seed, corner) with a closet, a Penrose stairwell and an exit in it. */
    private static final long SEED = 12345L;
    private static final int X0 = -882 - 90, Z0 = 423 - 31, W = 180, H = 62, PX = 2;
    private static final int CARPET = 0xFF8C7A3C, CARPET_DARK = 0xFF4A4024, WALL = 0xFFD9C77A, PILLAR = 0xFFBFAE66,
            LIGHT = 0xFFF4EBB0, EXIT = 0xFF4BE07A, DOOR = 0xFF7A5A34, PIECE = 0xFFB76BFF;
    private static final int SPEED = 3;

    private final BackroomsLayout.Column[][] grid = new BackroomsLayout.Column[W][H];
    private final String[][] piece = new String[W][H];
    private final List<int[]> path = new ArrayList<>();
    private final List<int[]> labels = new ArrayList<>();
    private final List<String> labelIds = new ArrayList<>();

    public BackroomsMap() {
        BackroomsLayout.Sampler s = new BackroomsLayout(SEED).sampler(0);
        int ex = -1, ez = -1;
        for (int x = 0; x < W; x++) {
            for (int z = 0; z < H; z++) {
                grid[x][z] = s.at(X0 + x, Z0 + z);
                BackroomsLayout.Placed p = s.pieceAt(X0 + x, Z0 + z);
                piece[x][z] = p == null ? null : p.piece().id();
                if (grid[x][z].door() == BackroomsLayout.Door.EXIT && ex < 0) {
                    ex = x;
                    ez = z;
                }
            }
        }
        // One label per piece, at the middle of what's in view.
        for (int x = 0; x < W; x++) {
            for (int z = 0; z < H; z++) {
                String id = piece[x][z];
                if (id == null || labelIds.contains(id)) continue;
                long sx = 0, sz = 0, n = 0;
                for (int a = 0; a < W; a++) for (int b = 0; b < H; b++) if (id.equals(piece[a][b])) { sx += a; sz += b; n++; }
                labelIds.add(id);
                labels.add(new int[] {(int) (sx / n), (int) (sz / n)});
            }
        }
        if (ex >= 0) findPath(ex, ez);
    }

    /** The shortest walk from the left edge to the exit door, through open floor. */
    private void findPath(int ex, int ez) {
        int[][] from = new int[W * H][];
        boolean[] seen = new boolean[W * H];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {ex, ez});
        seen[ex * H + ez] = true;
        int[] start = null;
        while (!q.isEmpty()) {
            int[] at = q.poll();
            if (at[0] < 6) {
                start = at;
                break;
            }
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = at[0] + d[0], nz = at[1] + d[1];
                if (nx < 0 || nz < 0 || nx >= W || nz >= H || seen[nx * H + nz] || !walkable(nx, nz)) continue;
                seen[nx * H + nz] = true;
                from[nx * H + nz] = at;
                q.add(new int[] {nx, nz});
            }
        }
        for (int[] at = start; at != null; at = from[at[0] * H + at[1]]) path.add(at);
    }

    private boolean walkable(int x, int z) {
        BackroomsLayout.Column c = grid[x][z];
        return c.solid() == BackroomsLayout.Solid.AIR && !c.hole() && piece[x][z] == null;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int viewW = w / PX, viewH = Math.min(H, h / PX);
        int loop = path.size() * SPEED + 60;
        int step = path.isEmpty() ? 0 : Math.min(path.size() - 1, (int) ((t % Math.max(1, loop)) / SPEED));
        int[] me = path.isEmpty() ? new int[] {viewW / 2, viewH / 2} : path.get(step);
        int ox = Math.max(0, Math.min(W - viewW, me[0] - viewW / 2));
        int oy = y + (h - viewH * PX) / 2;
        for (int vx = 0; vx < viewW; vx++) {
            for (int vz = 0; vz < viewH; vz++) {
                BackroomsLayout.Column col = grid[ox + vx][vz];
                int px = x + vx * PX, pz = oy + vz * PX;
                c.fill(px, pz, px + PX, pz + PX, colour(col, piece[ox + vx][vz] != null, t, ox + vx, vz));
            }
        }
        // The walk so far, and the walker.
        for (int i = 0; i <= step && i < path.size(); i++) {
            int[] p = path.get(i);
            if (p[0] < ox || p[0] >= ox + viewW) continue;
            c.fill(x + (p[0] - ox) * PX, oy + p[1] * PX, x + (p[0] - ox) * PX + PX, oy + p[1] * PX + PX, Draw.alpha(0xFF3FA9B5, 0.45));
        }
        int mx = x + (me[0] - ox) * PX, mz = oy + me[1] * PX;
        c.fill(mx - 1, mz - 1, mx + 3, mz + 3, 0xFF3FA9B5);
        c.fill(mx, mz, mx + 2, mz + 2, Draw.WHITE);
        if (!path.isEmpty() && step == path.size() - 1) Draw.pill(c, "guide.relicforge.ui.backrooms.exit", mx + 1, mz > y + 18 ? mz - 14 : mz + 8, EXIT);
        for (int i = 0; i < labels.size(); i++) {
            int lx = labels.get(i)[0] - ox, lz = labels.get(i)[1];
            if (lx < 8 || lx > viewW - 8) continue;
            String key = "guide.relicforge.ui.backrooms.piece." + labelIds.get(i);
            int kw = c.width(key);
            int ly = Math.max(y + 3, Math.min(y + h - 12, oy + lz * PX - 4));
            int lcx = Math.max(x + kw / 2 + 5, Math.min(x + w - kw / 2 - 6, x + lx * PX));
            Draw.pill(c, key, lcx, ly, PIECE);
            c.tip(lcx - kw / 2 - 3, ly - 2, kw + 6, 12, key + ".tip");
        }
    }

    private static int colour(BackroomsLayout.Column col, boolean inPiece, float t, int x, int z) {
        if (col.door() == BackroomsLayout.Door.EXIT) return ((int) t / 8) % 2 == 0 ? EXIT : Draw.lerp(EXIT, 0xFF000000, 0.3);
        if (col.door() == BackroomsLayout.Door.FAKE) return DOOR;
        if (col.solid() == BackroomsLayout.Solid.WALL || col.lintel()) return inPiece ? Draw.lerp(WALL, PIECE, 0.45) : WALL;
        if (col.solid() == BackroomsLayout.Solid.PILLAR) return PILLAR;
        if (col.hole()) return 0xFF000000;
        boolean dark = col.mood() == BackroomsLayout.Mood.DARK;
        int floor = dark ? CARPET_DARK : CARPET;
        if (inPiece) floor = Draw.lerp(floor, PIECE, 0.3);
        switch (col.light()) {
            case ON -> floor = LIGHT;
            case FLICKER -> floor = ((int) (t + x * 7 + z * 13) % 23) < 4 ? CARPET_DARK : LIGHT;
            case DEAD -> floor = 0xFF5A5040;
            default -> { }
        }
        return floor;
    }
}
