import javafx.scene.canvas.GraphicsContext;
import java.util.Arrays;

/** Screen-space clipping and a shared, two-pass software depth buffer. */
final class Rasterizer {
    private final int width, height;
    private final float[] depth;
    private final Shape[] owners;
    private double[] xs = new double[8], zs = new double[8];

    Rasterizer(int width, int height) {
        this.width = width;
        this.height = height;
        depth = new float[width * height];
        owners = new Shape[depth.length];
        clear();
    }

    void clear() {
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        Arrays.fill(owners, null);
    }

    Shape ownerAt(int x, int y) {
        return x < 0 || y < 0 || x >= width || y >= height ? null : owners[y * width + x];
    }

    // Even-odd scanline fill supports concave polygons without drawing diagonals.
    // Depth is reciprocal camera distance in perspective, linear Z in orthographic.
    void fill(Shape owner, float[][] vertices, int[] face) {
        if (face.length > xs.length) {
            xs = new double[face.length];
            zs = new double[face.length];
        }
        double low = height, high = 0;
        for (int index : face) {
            low = Math.min(low, vertices[index][1]);
            high = Math.max(high, vertices[index][1]);
        }
        int end = Math.min(height, (int)Math.ceil(high - 0.5));
        for (int y = Math.max(0, (int)Math.ceil(low - 0.5)); y < end; y++) {
            double row = y + 0.5;
            int n = 0;
            float[] a = vertices[face[face.length - 1]];
            for (int index : face) {
                float[] b = vertices[index];
                if ((a[1] > row) != (b[1] > row)) {
                    double t = (row - a[1]) / (b[1] - a[1]);
                    double x = a[0] + t * (b[0] - a[0]);
                    int j = n++;
                    while (j > 0 && xs[j - 1] > x) {
                        xs[j] = xs[j - 1];
                        zs[j] = zs[j - 1];
                        j--;
                    }
                    xs[j] = x;
                    zs[j] = a[2] + t * (b[2] - a[2]);
                }
                a = b;
            }
            for (int i = 0; i + 1 < n; i += 2) {
                int left = Math.max(0, (int)Math.ceil(xs[i] - 0.5));
                int right = Math.min(width, (int)Math.ceil(xs[i + 1] - 0.5));
                if (left >= right) continue;
                double slope = (zs[i + 1] - zs[i]) / (xs[i + 1] - xs[i]);
                double z = zs[i] + (left + 0.5 - xs[i]) * slope;
                for (int x = left; x < right; x++, z += slope) {
                    int at = y * width + x;
                    if (z >= depth[at]) {
                        depth[at] = (float)z;
                        owners[at] = owner;
                    }
                }
            }
        }
    }

    // Liang-Barsky interval for the segment, including its depth parameter.
    private double enter, exit;

    private boolean clip(double p, double q) {
        if (p == 0) return q >= 0;
        if (p < 0) enter = Math.max(enter, q / p);
        else exit = Math.min(exit, q / p);
        return enter <= exit;
    }

    void edge(GraphicsContext gc, float[] a, float[] b, boolean hidden) {
        double x = a[0], y = a[1], dx = b[0] - x, dy = b[1] - y;
        enter = 0;
        exit = 1;
        if (!clip(-dx, x) || !clip(dx, width - x) ||
            !clip(-dy, y) || !clip(dy, height - y)) return;
        if (!hidden) {
            gc.strokeLine(x + enter * dx, y + enter * dy, x + exit * dx, y + exit * dy);
            return;
        }
        // Test subpixel intervals, combining consecutive visible portions into one stroke.
        int steps = Math.max(1, (int)Math.ceil((exit - enter) * Math.hypot(dx, dy) * 2));
        double step = (exit - enter) / steps;
        double start = -1;
        for (int i = 0; i <= steps; i++) {
            double t = enter + (i + 0.5) * step;
            boolean draw = i < steps && visible(x + t * dx, y + t * dy, a[2] + t * (b[2] - a[2]));
            if (draw && start < 0) start = enter + i * step;
            if (!draw && start >= 0) {
                double stop = enter + i * step;
                gc.strokeLine(x + start * dx, y + start * dy, x + stop * dx, y + stop * dy);
                start = -1;
            }
        }
    }

    private boolean visible(double x, double y, double z) {
        // Compare adjacent pixel centers to keep silhouettes on sloping faces intact.
        int left = (int)Math.floor(x - 0.5), top = (int)Math.floor(y - 0.5);
        for (int j = Math.max(0, top); j <= Math.min(height - 1, top + 1); j++) {
            for (int i = Math.max(0, left); i <= Math.min(width - 1, left + 1); i++) {
                if (z + 1e-5 >= depth[j * width + i]) return true;
            }
        }
        return false;
    }
}
