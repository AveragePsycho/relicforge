package com.jams.relicforge.core.archivist.inside.layout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A shelf maze on a grid of cells ({@code w} along, {@code h} across): a recursive backtracker (depth first, rolled
 * order) lays a spanning tree over the cells that are on, so every cell can be reached and corridors run long and
 * winding; then loops are added by opening a share of the remaining walls, so there is more than one way through.
 * Rooms (blocks of cells merged into one) are opened inside and joined to the tree as one cell. Cells that are off
 * (a collapse, a lift's shaft) are left out; the tree spans each piece of what remains.
 */
final class Maze {
    final int w, h;
    final boolean[] on;
    final int[] room;
    /** Open wall from (i, j) to (i + 1, j), and from (i, j) to (i, j + 1). */
    final boolean[] east, south;
    private final List<int[]> rooms = new ArrayList<>();

    Maze(int w, int h) {
        this.w = w;
        this.h = h;
        on = new boolean[w * h];
        room = new int[w * h];
        east = new boolean[w * h];
        south = new boolean[w * h];
        java.util.Arrays.fill(on, true);
        java.util.Arrays.fill(room, -1);
    }

    int at(int i, int j) {
        return i * h + j;
    }

    boolean on(int i, int j) {
        return i >= 0 && j >= 0 && i < w && j < h && on[at(i, j)];
    }

    boolean free(int i, int j) {
        return on(i, j) && room[at(i, j)] < 0;
    }

    /** Merges the cells i0..i0+wi, j0..j0+hj into one room (all on and free, else nothing and false). */
    boolean room(int i0, int j0, int wi, int hj) {
        for (int i = i0; i < i0 + wi; i++) for (int j = j0; j < j0 + hj; j++) if (!free(i, j)) return false;
        int id = rooms.size();
        rooms.add(new int[] {i0, j0, wi, hj});
        for (int i = i0; i < i0 + wi; i++) {
            for (int j = j0; j < j0 + hj; j++) {
                room[at(i, j)] = id;
                if (i + 1 < i0 + wi) east[at(i, j)] = true;
                if (j + 1 < j0 + hj) south[at(i, j)] = true;
            }
        }
        return true;
    }

    /** The room a cell is in: {i0, j0, wi, hj}, or null. */
    int[] roomOf(int i, int j) {
        int r = room[at(i, j)];
        return r < 0 ? null : rooms.get(r);
    }

    boolean open(int i, int j, int ni, int nj) {
        if (ni == i + 1) return east[at(i, j)];
        if (ni == i - 1) return east[at(ni, nj)];
        if (nj == j + 1) return south[at(i, j)];
        return south[at(ni, nj)];
    }

    void setOpen(int i, int j, int ni, int nj, boolean v) {
        if (ni == i + 1) east[at(i, j)] = v;
        else if (ni == i - 1) east[at(ni, nj)] = v;
        else if (nj == j + 1) south[at(i, j)] = v;
        else south[at(ni, nj)] = v;
    }

    /** Lays the tree, then opens each remaining wall between two cells with chance {@code loops}. */
    void carve(Random rnd, double loops) {
        boolean[] seen = new boolean[w * h];
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        List<Integer> order = new ArrayList<>();
        for (int c = 0; c < w * h; c++) order.add(c);
        java.util.Collections.shuffle(order, rnd);
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        for (int start : order) {
            if (!on[start] || seen[start]) continue;
            visit(start / h, start % h, seen, stack);
            while (!stack.isEmpty()) {
                int[] c = stack.peek();
                List<int[]> next = new ArrayList<>();
                for (int[] d : dirs) {
                    int ni = c[0] + d[0], nj = c[1] + d[1];
                    if (on(ni, nj) && !seen[at(ni, nj)]) next.add(new int[] {ni, nj});
                }
                if (next.isEmpty()) {
                    stack.pop();
                    continue;
                }
                int[] n = next.get(rnd.nextInt(next.size()));
                setOpen(c[0], c[1], n[0], n[1], true);
                visit(n[0], n[1], seen, stack);
            }
        }
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) {
                if (!on(i, j)) continue;
                if (on(i + 1, j) && !east[at(i, j)] && rnd.nextDouble() < loops) east[at(i, j)] = true;
                if (on(i, j + 1) && !south[at(i, j)] && rnd.nextDouble() < loops) south[at(i, j)] = true;
            }
        }
    }

    private void visit(int i, int j, boolean[] seen, ArrayDeque<int[]> stack) {
        int[] r = roomOf(i, j);
        if (r == null) {
            seen[at(i, j)] = true;
            stack.push(new int[] {i, j});
            return;
        }
        for (int a = r[0]; a < r[0] + r[2]; a++) {
            for (int b = r[1]; b < r[1] + r[3]; b++) {
                seen[at(a, b)] = true;
                stack.push(new int[] {a, b});
            }
        }
    }
}
