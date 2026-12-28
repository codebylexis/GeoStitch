package geostitch;

import geostitch.mesh.MeshException;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import geostitch.viewer.Viewer;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.StandardOpenOption;

/** Entry point: reads the mesh, computes the pattern and shows the result. */
public final class Main {
    private static final int SUCCESS = 0;
    private static final int FAILURE = 1;
    private static final int WRONG_USAGE = 2;

    private Main() {}

    public static void main(String[] args) {
        System.exit(run(args));
    }

    /** Runs the program and returns its exit status. With a window, this waits until it is closed. */
    static int run(String... args) {
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage() + "\n\n" + Options.USAGE);
            return WRONG_USAGE;
        }
        if (options.help()) {
            System.out.print(Options.USAGE);
            return SUCCESS;
        }
        TriangleMesh mesh;
        try {
            mesh = load(options);
        } catch (MeshException e) {
            System.err.println("Error: " + e.getMessage());
            return FAILURE;
        }
        if (options.view()) {
            return new Viewer(mesh, () -> compute(mesh, options), result -> deliver(result, options)).open()
                    ? SUCCESS : FAILURE;
        }
        try {
            return deliver(compute(mesh, options), options) == null ? SUCCESS : FAILURE;
        } catch (RuntimeException e) {
            System.err.println("Error: " + e.getMessage());
            return FAILURE;
        }
    }

    /** Reads the mesh and makes all triangles face outward, for the computation and the viewer alike. */
    static TriangleMesh load(Options options) {
        return MeshValidator.validate(options.mesh() == null
                ? ObjReader.readResource("sphere.obj") : ObjReader.read(options.mesh()));
    }

    private static Parameterization compute(TriangleMesh mesh, Options options) {
        return Parameterization.compute(mesh, options.seed(),
                options.stitchWidth(), options.stitchHeight(), options.solver());
    }

    /** Prints or exports the pattern. Returns null, or a message if the file could not be written. */
    private static String deliver(Parameterization result, Options options) {
        String title = options.mesh() == null ? "sphere" : options.mesh().getFileName().toString();
        String text = result.pattern().toText(title);
        if (options.export() == null) {
            // The pattern contains a multiplication sign, which default Windows encodings can garble.
            new PrintStream(System.out, true, StandardCharsets.UTF_8).print(text);
            return null;
        }
        for (String warning : result.pattern().warnings()) System.err.println("Warning: " + warning);
        OpenOption[] mode = options.force()
                ? new OpenOption[] {StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE}
                : new OpenOption[] {StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE};
        try {
            Files.writeString(options.export(), text, mode);
            System.out.println("Pattern written to " + options.export());
            return null;
        } catch (IOException e) {
            String reason = e instanceof FileAlreadyExistsException ? "the file already exists"
                    : e instanceof NoSuchFileException ? "the folder does not exist" : e.toString();
            String message = "Could not write " + options.export() + ": " + reason;
            System.err.println("Error: " + message);
            return message;
        }
    }
}
