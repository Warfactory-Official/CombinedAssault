package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What of each bed block lies under the track. One thread changes it, any may read. */
public final class BedShape {

    /** Bed above the track line, blocks: one layer. */
    private static final double RISE = 0.125;
    private static final double STATION = 4;
    private static final int CELL = 8;
    /** Half a block's diagonal. */
    private static final double CORNER = 0.75;

    /** Corners in block space, counterclockwise seen from above; the sides {@code cut[i]} from corner i on are the bed's edge. */
    public record Piece(double[] x, double[] y, double[] z, boolean[] cut) {

        public boolean whole() {
            for (boolean each : cut) {
                if (each) {
                    return false;
                }
            }
            return true;
        }
    }

    private record Station(TrackPath path, double at, double x, double z) {
    }

    private final Map<Long, List<Station>> cells = new ConcurrentHashMap<>();

    public void add(TrackPath path) {
        TrackSample s = new TrackSample();
        int n = (int) Math.ceil(path.length() / STATION);
        for (int i = 0; i <= n; i++) {
            double at = path.length() * i / n;
            path.sample(at, s);
            Station station = new Station(path, at, s.x, s.z);
            cells.merge(cell(s.x, s.z, 0, 0), List.of(station), (a, b) -> {
                List<Station> both = new ArrayList<>(a);
                both.addAll(b);
                return List.copyOf(both);
            });
        }
    }

    private static long cell(double x, double z, int i, int j) {
        return RailMap.key((int) Math.floor(x / CELL) + i, (int) Math.floor(z / CELL) + j);
    }

    /** Bed in the block at x, y, z; empty when no track runs there. */
    public List<Piece> at(int x, int y, int z) {
        List<Station> nearest = new ArrayList<>();
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                for (Station s : cells.getOrDefault(cell(x + 0.5, z + 0.5, i, j), List.of())) {
                    int k = 0;
                    while (k < nearest.size() && nearest.get(k).path != s.path) {
                        k++;
                    }
                    if (k == nearest.size()) {
                        nearest.add(s);
                    } else if (Math.hypot(s.x - x - 0.5, s.z - z - 0.5) < Math.hypot(nearest.get(k).x - x - 0.5, nearest.get(k).z - z - 0.5)) {
                        nearest.set(k, s);
                    }
                }
            }
        }
        List<Piece> out = new ArrayList<>();
        List<Piece> past = new ArrayList<>();
        TrackSample s = new TrackSample();
        for (Station station : nearest) {
            double at = station.at;
            double along = 0;
            for (int i = 0; i < 4; i++) {
                station.path.sample(at, s);
                along = (x + 0.5 - s.x) * Math.cos(s.heading) + (z + 0.5 - s.z) * Math.sin(s.heading);
                at = Math.clamp(at + along, 0, station.path.length());
            }
            station.path.sample(at, s);
            along = (x + 0.5 - s.x) * Math.cos(s.heading) + (z + 0.5 - s.z) * Math.sin(s.heading);
            if (Math.abs(along) > CORNER || s.y < y - 0.2 || s.y >= y + 1.2) {
                continue;
            }
            Piece piece = clip(s, x, y, z);
            if (piece == null) {
                continue;
            }
            if (piece.whole() && Math.abs(along) < 0.1) {
                return List.of(piece);
            }
            (Math.abs(along) < 0.1 ? out : past).add(piece);
        }
        return out.isEmpty() ? past : out;
    }

    private static Piece clip(TrackSample s, int x, int y, int z) {
        double rightX = -Math.sin(s.heading);
        double rightZ = Math.cos(s.heading);
        List<double[]> corners = List.of(new double[] {0, 0, 0}, new double[] {0, 1, 0}, new double[] {1, 1, 0}, new double[] {1, 0, 0});
        for (int side = -1; side <= 1; side += 2) {
            List<double[]> kept = new ArrayList<>();
            for (int i = 0; i < corners.size(); i++) {
                double[] a = corners.get(i);
                double[] b = corners.get((i + 1) % corners.size());
                double inA = RailMap.HALF_WIDTH - side * ((x + a[0] - s.x) * rightX + (z + a[1] - s.z) * rightZ);
                double inB = RailMap.HALF_WIDTH - side * ((x + b[0] - s.x) * rightX + (z + b[1] - s.z) * rightZ);
                if (inA >= 0) {
                    kept.add(a);
                }
                if (inA >= 0 != inB >= 0) {
                    double t = inA / (inA - inB);
                    kept.add(new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, inA >= 0 ? 1 : a[2]});
                }
            }
            corners = kept;
        }
        int n = corners.size();
        if (n < 3) {
            return null;
        }
        Piece out = new Piece(new double[n], new double[n], new double[n], new boolean[n]);
        double slope = s.grade / Math.sqrt(1 - s.grade * s.grade);
        for (int i = 0; i < n; i++) {
            double[] c = corners.get(i);
            out.x[i] = c[0];
            out.z[i] = c[1];
            out.cut[i] = c[2] > 0;
            double along = (x + c[0] - s.x) * Math.cos(s.heading) + (z + c[1] - s.z) * Math.sin(s.heading);
            out.y[i] = Math.max(0.01, s.y - y + RISE + slope * along);
        }
        return out;
    }
}
