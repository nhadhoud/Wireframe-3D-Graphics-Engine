import javafx.scene.canvas.GraphicsContext;
import java.util.Arrays;

public class Shape {
    private final float[][] VERTICES;
    private float[][] transformedVertices;
    private final int[][] FACES;
    private static float defaultOriginX;
    private static float defaultOriginY;
    private float yaw, pitch;
    private double size = 1;

    double size() { return size; }
    void setSize(double value) { size = Math.clamp(value, 0.1, 5.0); }
    private float originX; // position on screen
    private float originY, originZ;
    
    public Shape(float[][] VERTICES, int[][] FACES) {
        this.VERTICES = VERTICES;
        this.FACES = FACES;
        visibleFaces = FACES;
        this.originX = defaultOriginX;
        this.originY = defaultOriginY;
        undoTransformations();
    }
    
    Shape copy() {
        // Share immutable mesh data. Each instance owns its transform and projected vertices.
        Shape copy = new Shape(VERTICES, FACES);
        copy.originX = originX;
        copy.originY = originY;
        copy.originZ = originZ;
        copy.size = size;
        copy.pitch = pitch;
        copy.yaw = yaw;
        copy.viewZ = viewZ;
        return copy;
    }

    void turn(float deltaYaw, float deltaPitch) {
        yaw = (yaw + deltaYaw) % 360;
        pitch = (pitch + deltaPitch) % 360;
    }

    void applyRotation() {
        rotateOnX(pitch);
        rotateOnY(yaw);
    }

    private boolean visible = true;
    boolean isVisible() { return visible; }
    void setVisible(boolean visible) { this.visible = visible; }

    private boolean inView = true;

    private int[][] visibleFaces;
    private static final float NEAR_Z = 2.95f;
    private double viewX, viewY, viewZ;

    // The loader fits every mesh into a unit sphere. Rotate its center into
    // camera space first, so off-screen meshes skip all vertex transforms.
    boolean inFrustum(boolean perspective, double fov, double zoom, double width, double height,
                      float cameraX, float cameraY, float cameraZ, float yaw, float pitch) {
        double scale = height * 0.5;
        if (perspective) scale /= Math.tan(Math.toRadians(fov / 2));
        double x = (originX - cameraX - defaultOriginX) * 3 / scale;
        double y = (defaultOriginY - originY + cameraY) * 3 / scale;
        double z = (originZ - cameraZ) * 3 / scale;
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        viewX = x * Math.cos(a) + z * Math.sin(a);
        double rz = z * Math.cos(a) - x * Math.sin(a);
        viewY = y * Math.cos(b) - rz * Math.sin(b);
        viewZ = y * Math.sin(b) + rz * Math.cos(b);
        // Magnify the projection only, keeping view-space position and depth fixed.
        scale *= zoom;
        double distance = perspective ? 3 - viewZ : 3;
        double rx = perspective ? Math.hypot(scale, width / 2) : scale;
        double ry = perspective ? Math.hypot(scale, height / 2) : scale;
        inView = (!perspective || viewZ - size < NEAR_Z)
                && Math.abs(viewX * scale) <= width / 2 * distance + rx * size + 3
                && Math.abs(viewY * scale) <= height / 2 * distance + ry * size + 3;
        return inView;
    }

    double dragScale(boolean perspective) {
        return perspective ? Math.max(0.05, 3 - viewZ) / 3 : 1;
    }

    void moveBy(float x, float y, float z) {
        originX += x;
        originY += y;
        originZ += z;
    }

    // Unit vector pointing from the surface toward the light in camera space.
    record Light(double x, double y, double z) {
        static Light fromAngles(double azimuth, double elevation) {
            double a = Math.toRadians(azimuth), e = Math.toRadians(elevation);
            return new Light(Math.sin(a) * Math.cos(e), Math.sin(e), Math.cos(a) * Math.cos(e));
        }

        static double[] normal(float[][] vertices, int[] face) {
            // Newell's method uses all polygon edges, including for non-triangular OBJ faces.
            double nx = 0, ny = 0, nz = 0;
            float[] a = vertices[face[face.length - 1]];
            for (int index : face) {
                float[] b = vertices[index];
                nx += (a[1] - b[1]) * (a[2] + b[2]);
                ny += (a[2] - b[2]) * (a[0] + b[0]);
                nz += (a[0] - b[0]) * (a[1] + b[1]);
                a = b;
            }
            double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length == 0) return new double[3];
            return new double[]{nx / length, ny / length, nz / length};
        }

        int shade(float[][] vertices, int[] face, boolean selected) {
            double[] n = normal(vertices, face);
            double diffuse = Math.clamp(n[0]*x + n[1]*y + n[2]*z, 0, 1);
            return color(selected, diffuse);
        }

        static int color(boolean selected, double diffuse) {
            double brightness = 0.24 + 0.76 * diffuse;
            int red = (int)((selected ? 60 : 190) * brightness);
            int green = (int)((selected ? 170 : 205) * brightness);
            int blue = (int)((selected ? 255 : 221) * brightness);
            return 0xff000000 | (red << 16) | (green << 8) | blue;
        }
    }

    int vertexCount() { return VERTICES.length; }

    // Smooth neighboring faces up to a 60 degree crease. Each corner keeps
    // its own normal so sharp rims and cube edges remain sharp.
    private double[][][] corners;
    private void buildNormals(boolean perspective) {
        int count = visibleFaces.length;
        double[][] normals = new double[count][];
        int[] degree = new int[transformedVertices.length];
        for (int i = 0; i < count; i++) {
            normals[i] = Light.normal(transformedVertices, visibleFaces[i]);
            for (int v : visibleFaces[i]) degree[v]++;
        }
        int[][] neighbors = new int[degree.length][];
        for (int v = 0; v < degree.length; v++) neighbors[v] = new int[degree[v]];
        for (int i = 0; i < count; i++)
            for (int v : visibleFaces[i]) neighbors[v][--degree[v]] = i;
        corners = new double[count][][];
        for (int i = 0; i < count; i++) {
            int[] face = visibleFaces[i];
            double[] n = normals[i];
            corners[i] = new double[face.length][3];
            for (int j = 0; j < face.length; j++) {
                int v = face[j];
                double[] sum = corners[i][j];
                for (int neighbor : neighbors[v]) {
                    double[] m = normals[neighbor];
                    if (n[0]*m[0] + n[1]*m[1] + n[2]*m[2] >= 0.5)
                        for (int k = 0; k < 3; k++) sum[k] += m[k];
                }
                double length = Math.sqrt(sum[0]*sum[0] + sum[1]*sum[1] + sum[2]*sum[2]);
                // Perspective-correct interpolation. The common reciprocal
                // depth cancels when the pixel normal is normalized.
                if (perspective) length *= 3 - transformedVertices[v][2];
                if (length > 0) for (int k = 0; k < 3; k++) sum[k] /= length;
            }
        }
    }

    int fillPhong(Rasterizer raster, Rasterizer.Phong shader) {
        for (int i = 0; i < visibleFaces.length; i++)
            raster.fill(this, transformedVertices, visibleFaces[i], 0, corners[i], shader);
        return visibleFaces.length;
    }

    private int[] faceColors = new int[0];

    void project(boolean perspective, double fov, double zoom, double height) {
        project(perspective, fov, zoom, height, null, false, false);
    }

    void project(boolean perspective, double fov, double zoom, double height, Light light, boolean selected, boolean phong) {
        double scale = height * 0.5 * zoom;
        if (perspective) scale /= Math.tan(Math.toRadians(fov / 2));
        visibleFaces = FACES;
        for (float[] v : transformedVertices) {
            v[0] = (float)(v[0] * size + viewX);
            v[1] = (float)(v[1] * size + viewY);
            v[2] = (float)(v[2] * size + viewZ);
        }
        if (perspective && viewZ + size >= NEAR_Z) clipNear();
        if (phong) buildNormals(perspective);
        else if (light != null) {
            if (faceColors.length < visibleFaces.length) faceColors = new int[visibleFaces.length];
            for (int i = 0; i < visibleFaces.length; i++)
                faceColors[i] = light.shade(transformedVertices, visibleFaces[i], selected);
        }
        for (float[] v : transformedVertices) {
            if (perspective && v[2] > NEAR_Z) continue;
            double factor = scale / (perspective ? 3 - v[2] : 3);
            v[0] = (float) (defaultOriginX + v[0] * factor);
            v[1] = (float) (defaultOriginY - v[1] * factor);
            if (perspective) v[2] = 1f / (3 - v[2]);
        }
    }

    // Clip crossing polygons before the perspective divide when orbiting
    // brings the camera close to a displaced object.
    private void clipNear() {
        var vertices = new java.util.ArrayList<>(Arrays.asList(transformedVertices));
        var faces = new java.util.ArrayList<int[]>();
        for (int[] face : visibleFaces) {
            int[] clipped = new int[face.length * 2];
            int n = 0;
            float[] a = transformedVertices[face[face.length - 1]];
            for (int index : face) {
                float[] b = transformedVertices[index];
                if ((a[2] <= NEAR_Z) != (b[2] <= NEAR_Z)) {
                    float t = (NEAR_Z - a[2]) / (b[2] - a[2]);
                    clipped[n++] = vertices.size();
                    vertices.add(new float[]{a[0] + t * (b[0] - a[0]),
                            a[1] + t * (b[1] - a[1]), NEAR_Z, 1});
                }
                if (b[2] <= NEAR_Z) clipped[n++] = index;
                a = b;
            }
            if (n >= 3) faces.add(Arrays.copyOf(clipped, n));
        }
        transformedVertices = vertices.toArray(float[][]::new);
        visibleFaces = faces.toArray(int[][]::new);
    }

    // Screen Y increases downwards, so front faces have negative signed area.
    private boolean frontFacing(int[] face) {
        double area = 0;
        float[] prev = transformedVertices[face[face.length - 1]];
        for (int index : face) {
            float[] next = transformedVertices[index];
            area += (double) prev[0] * next[1] - (double) prev[1] * next[0];
            prev = next;
        }
        return area < -1e-6;
    }

    // Test projected polygons so gaps in the mesh remain clickable empty space.
    boolean containsPoint(double x, double y, boolean cull) {
        if (!visible || !inView) return false;
        for (int[] face : visibleFaces) {
            if (cull && !frontFacing(face)) continue;
            boolean inside = false;
            float[] a = transformedVertices[face[face.length - 1]];
            for (int index : face) {
                float[] b = transformedVertices[index];
                double dx = b[0] - a[0], dy = b[1] - a[1];
                double lengthSquared = dx * dx + dy * dy;
                if (lengthSquared > 0) {
                    // Allow four pixels of tolerance when clicking a thin wire.
                    double t = Math.clamp(((x - a[0]) * dx + (y - a[1]) * dy) / lengthSquared, 0, 1);
                    double ex = x - a[0] - t * dx, ey = y - a[1] - t * dy;
                    if (ex * ex + ey * ey <= 16) return true;
                }
                if ((a[1] > y) != (b[1] > y) && x < a[0] + (y - a[1]) * dx / dy)
                    inside = !inside;
                a = b;
            }
            if (inside) return true;
        }
        return false;
    }

    // Keep a light-space copy before projection and near-plane clipping.
    private float[][] lightVertices;
    void prepareShadow(Rasterizer.Shadows shadows) {
        if (lightVertices == null) lightVertices = new float[VERTICES.length][3];
        for (int i = 0; i < transformedVertices.length; i++)
            shadows.project(transformedVertices[i], lightVertices[i]);
    }

    void castShadow(Rasterizer.Shadows shadows, Rasterizer target, Shape selected) {
        shadows.cast(this, lightVertices, FACES, viewX, viewY, viewZ, target, selected);
    }

    int fillShaded(Rasterizer raster) {
        for (int i = 0; i < visibleFaces.length; i++)
            raster.fill(this, transformedVertices, visibleFaces[i], faceColors[i]);
        return visibleFaces.length;
    }

    void fillDepth(Rasterizer raster) {
        if (!inView) return;
        for (int[] face : visibleFaces) raster.fill(this, transformedVertices, face);
    }

    int draw(GraphicsContext gc, boolean cull, Rasterizer raster, boolean hidden) {
        if (!inView) return 0;
        int count = 0;
        for (int[] face : visibleFaces) {
            if (cull && !frontFacing(face)) continue;
            count++;
            float[] prev = transformedVertices[face[face.length - 1]];
            for (int index : face) {
                float[] next = transformedVertices[index];
                raster.edge(gc, prev, next, hidden);
                prev = next;
            }
        }
        return count;
    }

    public void translate(float tx, float ty, float tz) {
        if (tx == 0 && ty == 0 && tz == 0) {
            return;
        }
        
        float[][] transformationMatrix = {
            {1, 0, 0, 0},
            {0, 1, 0, 0},
            {0, 0, 1, 0},
            {tx, ty, tz, 1}
        };
        
        transform(transformationMatrix);
    }
    
    public void scale(float sx, float sy, float sz) {
        if (sx == 0 && sy == 0 && sz == 0) {
            return;
        }
        
        float[][] transformationMatrix = {
            {sx, 0, 0, 0},
            {0, sy, 0, 0},
            {0, 0, sz, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }

    public void rotateOnX(float theta) {
        if (theta == 0 || theta % 360 == 0) {
            return;
        }
        
        double thetaRad = Math.toRadians(theta);
        float sinTheta = (float) Math.sin(thetaRad);
        float cosTheta = (float) Math.cos(thetaRad);
        
        float[][] transformationMatrix = {
            {1, 0, 0, 0},
            {0, cosTheta, sinTheta, 0},
            {0, -sinTheta, cosTheta, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }
    
    public void rotateOnY(float theta) {
        if (theta == 0 || theta % 360 == 0) {
            return;
        }
        
        double thetaRad = Math.toRadians(theta);
        float sinTheta = (float) Math.sin(thetaRad);
        float cosTheta = (float) Math.cos(thetaRad);
        
        float[][] transformationMatrix = {
            {cosTheta, 0, -sinTheta, 0},
            {0, 1, 0, 0},
            {sinTheta, 0, cosTheta, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }
    
    public void rotateOnZ(float theta) {
        if (theta == 0 || theta % 360 == 0) {
            return;
        }
        
        double thetaRad = Math.toRadians(theta);
        float sinTheta = (float) Math.sin(thetaRad);
        float cosTheta = (float) Math.cos(thetaRad);
        
        float[][] transformationMatrix = {
            {cosTheta, -sinTheta, 0, 0},
            {sinTheta, cosTheta, 0, 0},
            {0, 0, 1, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }
    
    public void shearOnX(float sy, float sz) {
        if (sy == 0 && sz == 0) {
            return;
        }
        
        float[][] transformationMatrix = {
            {1, sy, sz, 0},
            {0, 1, 0, 0},
            {0, 0, 1, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }
    
    public void shearOnY(float sx, float sz) {
        if (sx == 0 && sz == 0) {
            return;
        }
        
        float[][] transformationMatrix = {
            {1, 0, 0, 0},
            {sx, 1, sz, 0},
            {0, 0, 1, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }
    
    public void shearOnZ(float sx, float sy) {
        if (sx == 0 && sy == 0) {
            return;
        }
        
        float[][] transformationMatrix = {
            {1, 0, 0, 0},
            {0, 1, 0, 0},
            {sx, sy, 1, 0},
            {0, 0, 0, 1}
        };
        
        transform(transformationMatrix);
    }
    
    private void transform(float[][] transformationMatrix) {
        //process matrix multiplication of VERTICES in parallel
        transformedVertices = Arrays.stream(transformedVertices).parallel().map(vertex -> vectorMatrixMultiplication(vertex, transformationMatrix)).toArray(float[][]::new);
    }
    
    private float[] vectorMatrixMultiplication(float[] vector, float[][] matrix) {
        int vectorCols = vector.length;
        int matrixCols = matrix[0].length;
        float[] result = new float[vectorCols];
        
        for (int i = 0; i < matrixCols; i++) {
            for (int j = 0; j < vectorCols; j++) {
                result[i] += vector[j] * matrix[j][i];
            }
        }
        
        return result;
    }
    
    public void undoTransformations() {
        transformedVertices = new float[VERTICES.length][VERTICES[0].length];
        for (int i = 0; i < VERTICES.length; i++) {
            transformedVertices[i] = VERTICES[i].clone();
        }
    }
    
    private void printMatrix(float[][] matrix) {
        System.out.println("");
        for (int i = 0; i < matrix.length; i++) {
            for (int j = 0; j < matrix[0].length; j++) {
                System.out.print(matrix[i][j] + " ");
            }
            System.out.println("");
        }
    }
    
    public static void setDefaultOriginX(float newDefaultOriginX) {
        defaultOriginX = newDefaultOriginX;
    }
    
    public static void setDefaultOriginY(float newDefaultOriginY) {
        defaultOriginY = newDefaultOriginY;
    }
    
    public void setOriginX(float newOriginX) {
        originX = newOriginX;
    }
    
    public void setOriginY(float newOriginY) {
        originY = newOriginY;
    }
    
    public float getOriginX() {
        return originX;
    }
    
    public float getOriginY() {
        return originY;
    }
}
