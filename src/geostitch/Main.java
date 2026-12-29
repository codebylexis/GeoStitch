package geostitch;

import geostitch.mesh.MeshException;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.ModelException;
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
        PatternText.FinishedSize size = options.gauge() == null ? null
                : PatternText.FinishedSize.of(mesh, options.gauge(), options.height());
        if (options.view()) {
            Viewer viewer = new Viewer(mesh, () -> compute(mesh, options, size),
                    result -> deliver(mesh, result, options, size));
            if (viewer.open()) return SUCCESS;
            if (viewer.closedEarly()) System.err.println("Error: The window was closed before the pattern was ready.");
            return FAILURE;
        }
        try {
            return deliver(mesh, compute(mesh, options, size), options, size) == null ? SUCCESS : FAILURE;
        } catch (ModelException e) {
            System.err.println("Error: " + e.getMessage());
            return FAILURE;
        } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
            System.err.println("Error: Something went wrong inside GeoStitch.");
            e.printStackTrace();
            return FAILURE;
        }
    }

    /** Reads the mesh and makes all triangles face outward, for the computation and the viewer alike. */
    static TriangleMesh load(Options options) {
        return MeshValidator.validate(options.mesh() == null
                ? ObjReader.readResource("sphere.obj") : ObjReader.read(options.mesh()));
    }

    private static Assembly compute(TriangleMesh mesh, Options options, PatternText.FinishedSize size) {
        return Assembly.compute(mesh, options.seed(),
                size == null ? options.stitchWidth() : (Double) size.stitchWidth(),
                size == null ? options.stitchHeight() : (Double) size.stitchHeight(), options.solver());
    }

    /** Prints or exports the pattern. Returns null, or a message if the file could not be written. */
    private static String deliver(TriangleMesh mesh, Assembly result, Options options, PatternText.FinishedSize size) {
        String title = options.mesh() == null ? "sphere" : options.mesh().getFileName().toString();
        String text = PatternText.write(title, mesh, result, size);
        if (options.export() == null) {
            // The pattern contains a multiplication sign, which default Windows encodings can garble.
            new PrintStream(System.out, true, StandardCharsets.UTF_8).print(text);
            return null;
        }
        for (String warning : result.warnings()) System.err.println("Warning: " + warning);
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
