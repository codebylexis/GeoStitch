package geostitch;

import geostitch.mesh.MeshException;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import geostitch.pattern.PatternException;
import geostitch.viewer.Viewer;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Callable;

/** Entry point: reads the mesh, computes the pattern and shows the result. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        int status = run(args);
        // The viewer keeps the JVM alive on its own; only leave explicitly on failure.
        if (status != 0) System.exit(status);
    }

    static int run(String... args) {
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage() + "\n\n" + Options.USAGE);
            return 2;
        }
        if (options.help()) {
            System.out.print(Options.USAGE);
            return 0;
        }
        try {
            TriangleMesh mesh = options.mesh() == null
                    ? ObjReader.readResource("sphere.obj") : ObjReader.read(options.mesh());
            Callable<Parameterization> computation = () -> compute(mesh, options);
            if (options.view()) {
                new Viewer(mesh, computation).open();
            } else {
                computation.call();
            }
            return 0;
        } catch (MeshException | PatternException | IllegalArgumentException | IllegalStateException
                | UncheckedIOException e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Parameterization compute(TriangleMesh mesh, Options options) {
        Parameterization result = Parameterization.compute(mesh, options.seed(),
                options.stitchWidth(), options.stitchHeight(), options.solver());
        String title = options.mesh() == null ? "sphere" : options.mesh().getFileName().toString();
        String text = result.pattern().toText(title);
        if (options.export() == null) {
            // The pattern contains a multiplication sign, which default Windows encodings can garble.
            new PrintStream(System.out, true, StandardCharsets.UTF_8).print(text);
        } else {
            try {
                Files.writeString(options.export(), text);
            } catch (IOException e) {
                throw new UncheckedIOException("Could not write " + options.export() + ": " + e, e);
            }
            System.out.println("Pattern written to " + options.export());
        }
        return result;
    }
}
