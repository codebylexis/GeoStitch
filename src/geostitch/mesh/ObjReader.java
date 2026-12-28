package geostitch.mesh;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the geometry of a Wavefront OBJ file.
 *
 * <p>jMonkeyEngine's own loader splits a file by group and material, and drops
 * polygons with more than four sides. Neither is acceptable here, because a
 * missing piece turns a closed surface into an open one. This reader merges all
 * groups and materials into one mesh and triangulates polygons of any size.
 */
public final class ObjReader {
    private ObjReader() {}

    public static TriangleMesh read(Path file) {
        if (!Files.isRegularFile(file)) throw new MeshException("Mesh file not found: " + file);
        // ISO-8859-1 accepts any byte, so non-ASCII comments and names cannot break the numbers.
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
            return read(reader, file.toString());
        } catch (IOException e) {
            throw new MeshException("Could not read " + file + ": " + e.getMessage(), e);
        }
    }

    /** Reads a mesh bundled with the application. */
    public static TriangleMesh readResource(String name) {
        try (InputStream in = ObjReader.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new MeshException("Bundled mesh not found: " + name);
            return read(new InputStreamReader(in, StandardCharsets.ISO_8859_1), name);
        } catch (IOException e) {
            throw new MeshException("Could not read " + name + ": " + e.getMessage(), e);
        }
    }

    public static TriangleMesh read(Reader source, String name) throws IOException {
        BufferedReader reader = new BufferedReader(source);
        List<double[]> positions = new ArrayList<>();
        List<int[]> triangles = new ArrayList<>();
        int lineNumber = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            int firstLine = ++lineNumber;
            while (line.endsWith("\\")) {
                String next = reader.readLine();
                lineNumber++;
                line = line.substring(0, line.length() - 1) + " " + (next == null ? "" : next);
            }
            int comment = line.indexOf('#');
            String[] words = (comment < 0 ? line : line.substring(0, comment)).trim().split("\\s+");
            try {
                if (words[0].equals("v")) {
                    positions.add(parsePosition(words));
                } else if (words[0].equals("f")) {
                    triangles.addAll(parseFace(words, positions));
                }
            } catch (NumberFormatException e) {
                throw new MeshException(name + " line " + firstLine + ": not a valid number in \"" + line.trim() + "\"", e);
            } catch (MeshException e) {
                throw new MeshException(name + " line " + firstLine + ": " + e.getMessage(), e);
            }
        }
        if (triangles.isEmpty()) throw new MeshException(name + " contains no faces. Is it an OBJ file?");
        return VertexWelder.weld(positions, triangles);
    }

    private static double[] parsePosition(String[] words) {
        if (words.length < 4) throw new MeshException("a vertex needs three coordinates");
        double[] p = new double[3];
        for (int i = 0; i < 3; i++) {
            p[i] = Double.parseDouble(words[i + 1]);
            if (!Double.isFinite(p[i])) throw new MeshException("vertex coordinates must be finite");
        }
        return p;
    }

    private static List<int[]> parseFace(String[] words, List<double[]> positions) {
        if (words.length < 4) throw new MeshException("a face needs at least three corners");
        int[] polygon = new int[words.length - 1];
        for (int i = 0; i < polygon.length; i++) {
            // Corners look like v, v/vt, v//vn or v/vt/vn; negative indices count back from the end.
            int index = Integer.parseInt(words[i + 1].split("/", 2)[0]);
            polygon[i] = index < 0 ? positions.size() + index : index - 1;
            if (index == 0 || polygon[i] < 0 || polygon[i] >= positions.size()) {
                throw new MeshException("face refers to vertex " + index + ", which is not defined");
            }
        }
        List<int[]> triangles = PolygonTriangulator.triangulate(positions, polygon);
        if (triangles == null) throw new MeshException("face crosses itself or has no area");
        return triangles;
    }
}
