package geostitch;

import geostitch.mesh.MeshRefiner;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.Row;
import geostitch.solver.ConjugateGradientSolver;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class AssemblyTest {

    private static Assembly compute(TriangleMesh mesh, Double size) {
        return Assembly.compute(MeshValidator.validate(mesh), null, size, size, new ConjugateGradientSolver());
    }

    @Test
    void shapesWithoutBranchesStayInOnePiece() {
        Assembly result = compute(TestMeshes.blob(), null);
        assertEquals(1, result.parts().size());
        assertFalse(result.parts().get(0).open());
    }

    @Test
    void hornsAreSewnOnSymmetrically() {
        Assembly result = compute(TestMeshes.horned(), null);
        assertEquals(3, result.parts().size());
        CrochetPattern first = result.parts().get(1).result().pattern();
        CrochetPattern second = result.parts().get(2).result().pattern();
        assertEquals(first.rowCount(), second.rowCount());
        for (Assembly.Part part : result.parts().subList(1, 3)) {
            assertTrue(part.open());
            assertEquals(1, part.seam().part());
            double[] tip = part.result().start();
            assertTrue(Vec3.norm(tip) > 2.2 && tip[1] > 1.5, "starts at the tip");
        }
    }

    @Test
    void teddyIsSplitIntoBodyAndLimbs() {
        TriangleMesh mesh = TestMeshes.teddy();
        Assembly result = compute(mesh, null);
        assertEquals(8, result.parts().size(), "body, head, two arms, two legs and two ears");
        for (int i = 0; i < result.parts().size(); i++) {
            Assembly.Part part = result.parts().get(i);
            assertEquals(i > 0, part.open());
            if (i == 0) continue;
            Assembly.Joint joint = part.seam();
            CrochetPattern target = result.parts().get(joint.part() - 1).result().pattern();
            assertTrue(1 <= joint.firstRow() && joint.firstRow() <= joint.lastRow());
            assertTrue(1 <= joint.row() && joint.row() <= target.rowCount());
            assertTrue(joint.lastRow() <= target.rowCount());
            assertTrue(1 <= joint.stitch() && joint.stitch() <= target.stitches(joint.row() - 1));
        }
        for (Assembly.Part arm : result.parts().subList(4, 6)) {
            Assembly.Joint joint = arm.seam();
            Parameterization body = result.parts().get(joint.part() - 1).result();
            Row row = body.rows().get(joint.row() - 1);
            double along = (joint.stitch() - 0.5) / body.pattern().stitches(joint.row() - 1);
            double[] place = row.at(along * row.length()).position();
            assertTrue(Math.abs(arm.result().start()[0]) > 2, "is an arm");
            assertTrue(place[0] * Math.signum(arm.result().start()[0]) > 0.6, "sewn on at its own side");
        }
        for (int[] pair : new int[][] {{2, 3}, {4, 5}, {6, 7}}) {
            CrochetPattern left = result.parts().get(pair[0]).result().pattern();
            CrochetPattern right = result.parts().get(pair[1]).result().pattern();
            assertSame(left, right, "both use the same instructions");
        }
        // Together, the parts cover the model once, and a little more where limbs are sewn on.
        double area = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) area += mesh.area(t);
        CrochetPattern any = result.parts().get(0).result().pattern();
        double worked = result.totalStitches() * any.stitchWidth() * any.stitchHeight();
        assertEquals(1.12, worked / area, 0.12);
    }

    @Test
    void bundledExampleWorks() {
        Assembly result = compute(ObjReader.read(Path.of("examples", "teddy.obj")), null);
        assertEquals(8, result.parts().size());
        assertTrue(result.warnings().isEmpty(), result.warnings().toString());
    }

    @Test
    void splitDoesNotDependOnTheStitchSize() {
        TriangleMesh mesh = ObjReader.read(Path.of("examples", "teddy.obj"));
        // The last two are the sizes for 20 sc x 22 rows = 10cm and a height of 20 and 50 cm.
        double[][] sizes = {{0.2, 0.2}, {0.12, 0.12}, {0.045, 0.045}, {0.11934, 0.10849}, {0.047736, 0.043396}};
        for (double[] size : sizes) {
            Assembly result = Assembly.compute(MeshValidator.validate(mesh), null, size[0], size[1],
                    new ConjugateGradientSolver());
            assertEquals(List.of("body", "top", "lower left", "lower right", "left", "right", "upper left", "upper right"),
                    result.parts().stream().map(Assembly.Part::place).toList(), "stitch size " + size[0]);
            assertEquals(List.of(1, 2, 3, 3, 5, 5, 7, 7), result.parts().stream().map(Assembly.Part::first).toList());
            assertTrue(result.warnings().isEmpty(), result.warnings().toString());
        }
    }

    @Test
    void pairsAreWrittenOnce() {
        TriangleMesh mesh = MeshValidator.validate(ObjReader.read(Path.of("examples", "teddy.obj")));
        String text = PatternText.write("teddy", mesh, compute(mesh, 0.1), null);
        assertTrue(text.contains("PARTS 5 and 6 (left and right, make 2): "), text);
        assertFalse(text.contains("PART 6"), text);
        assertTrue(text.contains("Sew the open end of part 5 (left) to part 1 "), text);
        assertTrue(text.contains("Sew the open end of part 6 (right) to part 1 "), text);
        assertEquals(3, Pattern.compile("make 2").matcher(text).results().count());
    }

    @Test
    void incompleteSplitsCarryAWarning() {
        Assembly complete = compute(ObjReader.read(Path.of("examples", "teddy.obj")), 0.1);
        List<Assembly.Part> parts = new ArrayList<>(complete.parts());
        parts.remove(5);
        List<String> warnings = new Assembly(parts).warnings();
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("Part 5 (left) has no equal on the other side"), warnings.get(0));
        assertTrue(warnings.get(0).endsWith("Check the numbered parts in the viewer before you start."));
    }

    @Test
    void joiningTextNamesTheParts() {
        TriangleMesh mesh = MeshValidator.validate(TestMeshes.horned());
        String text = PatternText.write("test", mesh, compute(mesh, null), null);
        assertTrue(text.contains("PART 1 (body): "), text);
        assertTrue(text.contains("PARTS 2 and 3 (upper left and upper right, make 2): "), text);
        assertTrue(text.contains("Sew the open end of part 2 (upper left) to part 1 "), text);
        assertTrue(text.contains("leave it open"), text);
    }

    @Test
    void limbRowsLieOnTheModel() {
        TriangleMesh horned = TestMeshes.horned();
        TriangleMesh mesh = MeshRefiner.refine(horned, 0.08);
        for (Assembly.Part part : compute(horned, null).parts().subList(1, 3)) {
            for (Row row : part.result().rows()) {
                for (Row.Point point : row.points()) {
                    double nearest = Double.MAX_VALUE;
                    for (int v = 0; v < mesh.vertexCount(); v++) {
                        nearest = Math.min(nearest, Vec3.distance(mesh.position(v), point.position()));
                    }
                    assertTrue(nearest < 0.08, "distance " + nearest);
                }
            }
        }
    }
}
