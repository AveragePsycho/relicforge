package com.jams.relicforge.core.transmute;

/**
 * One circle drawn in a transmutation relic's book: a shape, its size, and whether it's drawn round you or crawls
 * out across the ground to where you aim ({@code far}). Empty slots hold {@link #EMPTY}.
 */
public record Circle(String shape, int size, boolean far) {
    public static final Circle EMPTY = new Circle("", 1, false);

    public Circle {
        shape = shape == null ? "" : shape;
        size = Math.max(1, Math.min(3, size));
    }

    public boolean empty() {
        return shape.isEmpty() || Shape.byId(shape).isEmpty();
    }

    public Shape kind() {
        return Shape.byId(shape).orElse(Shape.SPEAR);
    }

    public Circle withShape(String s) {
        return new Circle(s, size, far);
    }

    public Circle withSize(int s) {
        return new Circle(shape, s, far);
    }

    public Circle withFar(boolean f) {
        return new Circle(shape, size, f);
    }

    /** "spear:2:far", for the book's JSON. */
    public String encode() {
        return empty() ? "" : shape + ":" + size + ":" + (far ? "far" : "near");
    }

    public static Circle decode(String s) {
        if (s == null || s.isBlank()) return EMPTY;
        String[] p = s.split(":");
        int size = 1;
        try {
            if (p.length > 1) size = Integer.parseInt(p[1]);
        } catch (NumberFormatException e) {
            return EMPTY;
        }
        Circle c = new Circle(p[0], size, p.length > 2 && p[2].equals("far"));
        return c.empty() ? EMPTY : c;
    }
}
