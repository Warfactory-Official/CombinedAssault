package com.wf.combinedassault.cargo.fill;

import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the items of a filled box lie. Box frame: x, z about the middle, y from the floor.
 *
 * <p>Columns on a grid; column height = {@code height * clamp(f - SLOPE * d * (1 - f), 0, 1)}, d = 0 middle .. 1
 * rim: peak = {@code f * height}, full = flat at the box top. Position, turn and kind of a layer depend on its column and
 * layer only => a fuller hold moves nothing already there.
 */
public final class CargoHeap {

    private static final float MIN_CELL = 0.42f;
    /** Columns the footprint is cut into, about. */
    private static final int COLUMNS = 100;
    /** Height of a loose item. */
    private static final float THICKNESS = 0.13f;
    private static final float WIDTH = 1.3f;
    /** Droop to the rim; 1 => a quarter-full hold shows 1 % of the volume. */
    private static final float SLOPE = 0.25f;
    private static final float TILT = (float) Math.toRadians(8);
    /** Blocks: side over the column's width, tilt, layers between two drawn ones. */
    private static final float CUBE = 0.72f;
    private static final float CUBE_TILT = (float) Math.toRadians(20);
    private static final int CUBE_GAP = 3;

    /**
     * @param cube tumbled as blocks, else lying flat
     * @param x    footprint along x / the larger of the two, (0, 1]
     * @param z    as {@code x}
     */
    public record Shape(boolean cube, float x, float z) {
    }

    /**
     * @param filler plain box under strewn items
     * @param w      size before the turn, as {@code h}, {@code d}
     */
    public record Piece(int kind, boolean filler, float x, float y, float z, float yaw, float pitch, float roll,
                        float w, float h, float d) {

        public Matrix3f turn() {
            return new Matrix3f().rotationYXZ(yaw, pitch, roll);
        }

        /** Half size of the turned box. */
        public Vector3f extent() {
            return halfExtent(yaw, pitch, roll, w, h, d);
        }
    }

    private static Vector3f halfExtent(float yaw, float pitch, float roll, float w, float h, float d) {
        Matrix3f m = new Matrix3f().rotationYXZ(yaw, pitch, roll);
        return new Vector3f(Math.abs(m.m00) * w + Math.abs(m.m10) * h + Math.abs(m.m20) * d,
                Math.abs(m.m01) * w + Math.abs(m.m11) * h + Math.abs(m.m21) * d,
                Math.abs(m.m02) * w + Math.abs(m.m12) * h + Math.abs(m.m22) * d).mul(0.5f);
    }

    private CargoHeap() {
    }

    /**
     * @param size   box
     * @param level  0..{@link CargoSummary#LEVELS}
     * @param shares per kind, parallel to {@code shapes}
     */
    public static List<Piece> lay(Vector3f size, int level, Shape[] shapes, int[] shares) {
        List<Piece> pieces = new ArrayList<>();
        if (level <= 0 || shapes.length == 0) {
            return pieces;
        }
        float cell = Math.max(MIN_CELL, (float) Math.sqrt(size.x * size.z / COLUMNS));
        int nx = Math.max(1, Math.round(size.x / cell));
        int nz = Math.max(1, Math.round(size.z / cell));
        float cw = size.x / nx;
        float cl = size.z / nz;
        float thick = size.y / Math.max(1, Math.round(size.y / THICKNESS));
        float fill = (float) level / CargoSummary.LEVELS;

        int columns = nx * nz;
        float[] rim = new float[columns];
        float lowest = Float.MAX_VALUE;
        for (int k = 0; k < columns; k++) {
            float x = ((k % nx + 0.5f) * cw) / size.x * 2 - 1;
            float z = ((k / nx + 0.5f) * cl) / size.z * 2 - 1;
            rim[k] = Math.max(Math.abs(x), Math.abs(z)) + 0.15f * noise(k, -1, 0);
            lowest = Math.min(lowest, rim[k]);
        }
        int[] kinds = new int[columns];
        int[] layers = new int[columns];
        float[] heights = new float[columns];
        for (int k = 0; k < columns; k++) {
            kinds[k] = kind(k % nx, k / nx, shares);
            float d = Math.min(1, rim[k] - lowest);
            float h = size.y * Math.clamp(fill - SLOPE * d * (1 - fill), 0, 1);
            // The middle shows from the first item on.
            layers[k] = d == 0 ? Math.max(1, Math.round(h / thick)) : Math.round(h / thick);
            heights[k] = layers[k] * thick;
        }
        // The rim noise sinks single columns into square pits.
        float[] sunk = heights.clone();
        for (int j = 1; j < nz - 1; j++) {
            for (int i = 1; i < nx - 1; i++) {
                int k = j * nx + i;
                float around = Math.min(Math.min(sunk[k - 1], sunk[k + 1]), Math.min(sunk[k - nx], sunk[k + nx]));
                layers[k] = Math.max(layers[k], (int) (around / thick + 1.0e-3f));
                heights[k] = layers[k] * thick;
            }
        }
        for (int k = 0; k < columns; k++) {
            int top = layers[k];
            if (top == 0) {
                continue;
            }
            int kind = kinds[k];
            Shape shape = shapes[kind];
            int i = k % nx;
            int j = k / nx;
            float x = (i + 0.5f) * cw - size.x / 2;
            float z = (j + 0.5f) * cl - size.z / 2;
            if (top > 1) {
                float under = (top - 1) * thick;
                pieces.add(new Piece(kind, true, x, under / 2, z, 0, 0, 0, cw * 0.85f, under, cl * 0.85f));
            }
            if (shape.cube()) {
                float side = CUBE * Math.min(cw, cl);
                // One tilt per column => a layer more never lowers its top.
                float pitch = CUBE_TILT * signed(k, 0, 5);
                float roll = CUBE_TILT * signed(k, 0, 6);
                float half = halfExtent(0, pitch, roll, side, side, side).y;
                for (int l = top - 1; l >= Math.max(0, top - 1 - CUBE_GAP); l -= CUBE_GAP) {
                    pieces.add(fit(size, kind,
                            x + 0.25f * cw * signed(k, l, 2), (l + 1) * thick - half, z + 0.25f * cl * signed(k, l, 3),
                            (float) Math.PI * signed(k, l, 4), pitch, roll,
                            side, side, side));
                }
                continue;
            }
            float wide = WIDTH * Math.min(cw, cl);
            for (int l = Math.max(0, top - 2); l < top; l++) {
                pieces.add(fit(size, kind,
                        x + 0.12f * cw * signed(k, l, 2), (l + 0.5f) * thick, z + 0.12f * cl * signed(k, l, 3),
                        (float) Math.PI * signed(k, l, 4), TILT * signed(k, l, 5), TILT * signed(k, l, 6),
                        wide * shape.x(), thick, wide * shape.z()));
            }
        }
        return pieces;
    }

    /** Turned piece moved inside the box. */
    private static Piece fit(Vector3f size, int kind, float x, float y, float z, float yaw, float pitch, float roll,
                             float w, float h, float d) {
        Vector3f e = halfExtent(yaw, pitch, roll, w, h, d);
        float scale = Math.min(1, Math.min(size.x / (2 * e.x), Math.min(size.y / (2 * e.y), size.z / (2 * e.z))));
        e.mul(scale);
        return new Piece(kind, false, within(x, e.x - size.x / 2, size.x / 2 - e.x), within(y, e.y, size.y - e.y),
                within(z, e.z - size.z / 2, size.z / 2 - e.z), yaw, pitch, roll, w * scale, h * scale, d * scale);
    }

    private static float within(float v, float low, float high) {
        return Math.min(Math.max(v, low), Math.max(low, high));
    }

    /** Low-discrepancy in both axes: any patch of columns holds every kind near its share, without stripes. */
    private static int kind(int i, int j, int[] shares) {
        int total = 0;
        for (int share : shares) {
            total += share;
        }
        // Jitter: the bare sequence reads as a chequerboard.
        double at = (i * 0.7548776662466927 + j * 0.5698402909980532 + 0.35 * noise(i, j, 7)) % 1 * total;
        for (int k = 0; k < shares.length - 1; k++) {
            at -= shares[k];
            if (at < 0) {
                return k;
            }
        }
        return shares.length - 1;
    }

    /** [0, 1). */
    private static float noise(int column, int layer, int salt) {
        long v = (column * 73856093L) ^ (layer * 19349663L) ^ (salt * 83492791L);
        v = (v ^ (v >>> 33)) * 0xff51afd7ed558ccdL;
        v = (v ^ (v >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return ((v ^ (v >>> 33)) >>> 40) / (float) (1 << 24);
    }

    private static float signed(int column, int layer, int salt) {
        return 2 * noise(column, layer, salt) - 1;
    }
}
