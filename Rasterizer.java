import javafx.scene.canvas.GraphicsContext;
import java.util.Arrays;

/** Screen-space clipping and a shared, two-pass software depth buffer. */
final class Rasterizer {
    private final int width, height;
    private final float[] depth;
    private final int[] pixels;
    private final Shape[] owners;
    private double[] xs = new double[8], zs = new double[8];

    Rasterizer(int width, int height) {
        this.width = width;
        this.height = height;
        depth = new float[width * height];
        pixels = new int[depth.length];
        owners = new Shape[depth.length];
        clear();
    }

    void clear() {
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        Arrays.fill(owners, null);
    }

    void beginShading() {
        clear();
        Arrays.fill(pixels, 0);
    }

    void present(GraphicsContext gc) {
        gc.getPixelWriter().setPixels(0, 0, width, height,
                javafx.scene.image.PixelFormat.getIntArgbPreInstance(), pixels, 0, width);
    }

    Shape ownerAt(int x, int y) {
        return x < 0 || y < 0 || x >= width || y >= height ? null : owners[y * width + x];
    }

    // Even-odd scanline fill supports concave polygons without drawing diagonals.
    // Depth is reciprocal camera distance in perspective, linear Z in orthographic.
    void fill(Shape owner, float[][] vertices, int[] face) {
        fill(owner, vertices, face, 0);
    }

    void fill(Shape owner, float[][] vertices, int[] face, int color) {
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
                        if (color != 0) pixels[at] = color;
                    }
                }
            }
        }
    }

    // A reusable, object-local shadow map keeps resolution independent of scene size.
    static final class Shadows {
        private static final int SIZE = 512;
        private static final double SCALE = SIZE / 2 - 1;
        private final Rasterizer map = new Rasterizer(SIZE, SIZE);
        private Shape.Light light;
        private double ux, uz, vx, vy, vz, inverseScale;
        private boolean perspective;

        void configure(Shape.Light direction, boolean perspective, double screenScale) {
            this.light = direction;
            this.perspective = perspective;
            inverseScale = 1 / screenScale;
            double length = Math.hypot(light.x(), light.z());
            ux = length < 1e-8 ? 1 : light.z() / length;
            uz = length < 1e-8 ? 0 : -light.x() / length;
            vx = light.y() * uz;
            vy = light.z() * ux - light.x() * uz;
            vz = -light.y() * ux;
        }

        void project(float[] v, float[] out) {
            out[0] = (float)(SIZE / 2 + SCALE * (ux*v[0] + uz*v[2]));
            out[1] = (float)(SIZE / 2 + SCALE * (vx*v[0] + vy*v[1] + vz*v[2]));
            out[2] = (float)(light.x()*v[0] + light.y()*v[1] + light.z()*v[2]);
        }

        void cast(Shape caster, float[][] vertices, int[][] faces, double cx, double cy, double cz,
                  Rasterizer target, Shape selected) {
            // The caster map is built in unscaled mesh space.
            double invSize = 1 / caster.size();
            map.clear();
            for (int[] face : faces) map.fill(caster, vertices, face);
            for (int y = 0; y < target.height; y++) {
                double sy = (target.height * 0.5 - y - 0.5) * inverseScale;
                for (int x = 0; x < target.width; x++) {
                    int at = y * target.width + x;
                    Shape receiver = target.owners[at];
                    if (receiver == null || receiver == caster) continue;
                    // Undo the camera projection to locate the visible surface relative to the caster.
                    double depth = target.depth[at];
                    double distance = perspective ? 1 / depth : 3;
                    double dx = (x + 0.5 - target.width * 0.5) * inverseScale * distance - cx;
                    double dy = sy * distance - cy;
                    double dz = (perspective ? 3 - distance : depth) - cz;
                    dx *= invSize;
                    dy *= invSize;
                    dz *= invSize;
                    double u = SIZE / 2 + SCALE * (ux*dx + uz*dz);
                    double v = SIZE / 2 + SCALE * (vx*dx + vy*dy + vz*dz);
                    if (u < 0 || v < 0 || u >= SIZE || v >= SIZE) continue;
                    double z = light.x()*dx + light.y()*dy + light.z()*dz;
                    if (map.depth[(int)v * SIZE + (int)u] > z + 0.002)
                        target.pixels[at] = Shape.Light.color(receiver == selected, 0);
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
