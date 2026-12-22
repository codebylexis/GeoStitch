import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VertexTest {

    private static Vertex vertexAt(float x, float y, float z) {
        Vertex v = new Vertex();
        v.pos = new Vector3f(x, y, z);
        return v;
    }

    @Test
    void equals_samePosition_isEqualWithSameHash() {
        Vertex a = vertexAt(1f, 2f, 3f);
        Vertex b = vertexAt(1f, 2f, 3f);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void equals_differentPosition_isNotEqual() {
        assertNotEquals(vertexAt(1f, 2f, 3f), vertexAt(3f, 2f, 1f));
    }

    @Test
    void toString_includesPosition() {
        assertTrue(vertexAt(1f, 2f, 3f).toString().contains("pos=(1.0, 2.0, 3.0)"));
    }
}
