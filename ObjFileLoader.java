import java.io.*;
import java.util.ArrayList;

public class ObjFileLoader {
    public static Shape loadShape(String fileName) throws IOException {
        var vertices = new ArrayList<float[]>();
        var faces = new ArrayList<int[]>();
        double[] low = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] high = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        try (var reader = new BufferedReader(new FileReader(fileName))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int comment = line.indexOf('#');
                if (comment >= 0) line = line.substring(0, comment);
                String[] parts = line.strip().split("\\s+");
                if (parts[0].equals("v")) {
                    if (parts.length < 4) throw new IllegalArgumentException("Incomplete vertex.");
                    float[] v = {0, 0, 0, 1};
                    for (int i = 0; i < 3; i++) {
                        v[i] = Float.parseFloat(parts[i + 1]);
                        if (!Float.isFinite(v[i])) throw new IllegalArgumentException("Invalid vertex.");
                        low[i] = Math.min(low[i], v[i]);
                        high[i] = Math.max(high[i], v[i]);
                    }
                    vertices.add(v);
                } else if (parts[0].equals("f")) {
                    if (parts.length < 4) throw new IllegalArgumentException("Incomplete face.");
                    int[] face = new int[parts.length - 1];
                    for (int i = 0; i < face.length; i++) {
                        int index = Integer.parseInt(parts[i + 1].split("/", 2)[0]);
                        face[i] = index < 0 ? vertices.size() + index : index - 1;
                    }
                    faces.add(face);
                }
            }
        }
        if (faces.isEmpty()) throw new IllegalArgumentException("No faces found.");
        for (int[] face : faces) {
            for (int index : face) {
                if (index < 0 || index >= vertices.size())
                    throw new IllegalArgumentException("Invalid vertex index.");
            }
        }
        double[] center = new double[3];
        for (int i = 0; i < 3; i++) center[i] = (low[i] + high[i]) / 2;
        double radius = 0;
        for (float[] v : vertices) {
            double squared = 0;
            for (int i = 0; i < 3; i++) {
                double d = v[i] - center[i];
                squared += d * d;
            }
            radius = Math.max(radius, Math.sqrt(squared));
        }
        if (radius == 0) throw new IllegalArgumentException("Mesh has no extent.");
        for (float[] v : vertices) {
            for (int i = 0; i < 3; i++) v[i] = (float) ((v[i] - center[i]) / radius);
        }
        return new Shape(vertices.toArray(float[][]::new), faces.toArray(int[][]::new));
    }
}
