package geostitch;

import geostitch.pattern.Gauge;
import geostitch.solver.BfgsSolver;
import geostitch.solver.ConjugateGradientSolver;
import geostitch.solver.Solver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Command-line options. Null fields were not given. */
public record Options(Path mesh, Double stitchWidth, Double stitchHeight, Gauge gauge, Gauge.Length height,
                      double[] seed, Solver solver, Path export, boolean force, boolean view, boolean help) {

    public static final String USAGE = """
            Usage: geostitch [mesh.obj] [options]

              --gauge "G"         your gauge, such as "20 sc x 22 rows = 10cm"; needs --height
              --height L          height of the finished piece, such as 15cm or 6in
              --stitch-width W    stitch width in model units (default: same as the height)
              --stitch-height H   stitch height in model units (default: about 20 rows, or 30 with several parts)
              --seed X,Y,Z        start at the vertex closest to this point (default: chosen automatically)
              --solver cg|bfgs    solver for the stitch coordinate (default: cg)
              --export FILE       write the pattern to a text file
              --force             let --export replace an existing file
              --no-view           do not open the 3D window
              --help              show this text

            Give either --gauge with --height, or stitch sizes, or neither.
            Without a mesh file, the bundled sphere is used.
            """;

    public static Options parse(String... args) {
        Path mesh = null;
        Double width = null;
        Double height = null;
        Gauge gauge = null;
        Gauge.Length finished = null;
        double[] seed = null;
        Solver solver = new ConjugateGradientSolver();
        Path export = null;
        boolean force = false;
        boolean view = true;
        boolean help = false;
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            switch (option) {
                case "--stitch-width" -> width = size(option, value(args, ++i));
                case "--stitch-height" -> height = size(option, value(args, ++i));
                case "--gauge" -> gauge = Gauge.parse(value(args, ++i));
                case "--height" -> finished = Gauge.parseLength(value(args, ++i));
                case "--seed" -> seed = point(value(args, ++i));
                case "--solver" -> solver = solver(value(args, ++i));
                case "--export" -> export = path(value(args, ++i));
                case "--force" -> force = true;
                case "--no-view" -> view = false;
                case "--help" -> help = true;
                default -> {
                    if (option.startsWith("-")) throw new IllegalArgumentException("Unknown option " + option);
                    if (mesh != null) throw new IllegalArgumentException("Only one mesh file can be given");
                    mesh = path(option);
                }
            }
        }
        if ((gauge == null) != (finished == null)) {
            throw new IllegalArgumentException("--gauge and --height have to be used together");
        }
        if (gauge != null && (width != null || height != null)) {
            throw new IllegalArgumentException("Use either --gauge or --stitch-width and --stitch-height, not both");
        }
        if (export != null) checkExport(export, mesh, force);
        return new Options(mesh, width, height, gauge, finished, seed, solver, export, force, view, help);
    }

    private static void checkExport(Path export, Path mesh, boolean force) {
        if (mesh != null && sameFile(export, mesh)) {
            throw new IllegalArgumentException("--export would overwrite the mesh " + mesh);
        }
        if (Files.isDirectory(export)) throw new IllegalArgumentException(export + " is a folder, not a file");
        if (Files.exists(export) && !force) {
            throw new IllegalArgumentException(export + " already exists. Add --force to replace it");
        }
    }

    private static boolean sameFile(Path a, Path b) {
        try {
            // Also recognizes links and different spellings of the same path.
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
        }
    }

    private static String value(String[] args, int i) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(args[i - 1] + " needs a value");
        return args[i];
    }

    private static Path path(String text) {
        try {
            return Path.of(text);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Not a valid file name: " + text, e);
        }
    }

    private static double number(String option, String text) {
        try {
            double number = Double.parseDouble(text.trim());
            if (Double.isFinite(number)) return number;
        } catch (NumberFormatException e) {
            // Reported below together with infinite values.
        }
        throw new IllegalArgumentException(option + " needs a number, not \"" + text + "\"");
    }

    private static double size(String option, String text) {
        double size = number(option, text);
        if (size <= 0) throw new IllegalArgumentException(option + " must be greater than 0");
        return size;
    }

    private static double[] point(String text) {
        String[] parts = text.split(",");
        if (parts.length != 3) throw new IllegalArgumentException("--seed needs three numbers, such as 0,-1,0");
        return new double[] {number("--seed", parts[0]), number("--seed", parts[1]), number("--seed", parts[2])};
    }

    private static Solver solver(String name) {
        return switch (name) {
            case "cg" -> new ConjugateGradientSolver();
            case "bfgs" -> new BfgsSolver();
            default -> throw new IllegalArgumentException("--solver must be cg or bfgs, not " + name);
        };
    }
}
