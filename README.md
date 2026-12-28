# GeoStitch

GeoStitch turns a closed 3D mesh into a written crochet pattern. It computes a
**geodesic parameterization** of the surface, which gives every point a row and a
position along that row, and shows the result in an interactive 3D viewer.

Instead of flattening the mesh, which distorts it, GeoStitch follows its
curvature: rows are curves of equal distance from a starting point, and stitches
are spaced evenly along them. Where the surface widens the pattern increases, and
where it narrows the pattern decreases. On shapes that are not round, the shaping is
placed where the surface needs it.

```
Row 1: 6 sc in a magic ring [6]
Row 2: 6 inc [12]
Row 3: (sc, inc) × 6 [18]
Row 4: (2 sc, inc) × 6 [24]
Row 5: (5 sc, inc) × 4 [28]
```

> The math is explained in [ALGORITHMS.md](ALGORITHMS.md).

---

## How it works

| Field | Meaning | How |
|---|---|---|
| **f** | Row coordinate: distance from the seed vertex along the surface | Fast marching |
| **g** | Stitch coordinate: distance along the row, starting at the seam | Linear least squares (conjugate gradients, or BFGS) |

1. Read the OBJ file, check that the mesh is suitable and split triangles that are
   large compared to a stitch.
2. Compute `f` from the lowest vertex. If the rows would split from there, start at one
   end of the shape instead. You can also choose the starting point.
3. Cut the mesh open along a **seam** from the seed to the farthest vertex.
   `g` is 0 on one side of the seam and the full row length on the other.
4. Solve for `g`.
5. Slice the surface into rows at multiples of the stitch height, and divide each
   row length by the stitch width to get its stitch count.
6. Match the stitches of neighboring rows to place the increases and decreases.

---

## Requirements

A JDK that can run Gradle 9 (17 or later). The Gradle wrapper is included, and
Java 17, jMonkeyEngine and JUnit are downloaded on the first build if needed.

## Build and run

```bash
./gradlew run
```

This opens the bundled sphere and prints its pattern. On Windows, use
`gradlew.bat`. To use your own mesh and stitch size:

```bash
./gradlew run --args="bunny.obj --stitch-width 0.5 --stitch-height 0.45 --export bunny.txt"
```

| Option | Meaning |
|---|---|
| `mesh.obj` | Mesh to use; without it, the bundled sphere |
| `--stitch-width W` | Stitch width in model units; default: same as the height |
| `--stitch-height H` | Stitch height in model units; default: about 20 rows |
| `--seed X,Y,Z` | Start at the vertex closest to this point; default: chosen automatically |
| `--solver cg\|bfgs` | Solver for `g`; default: `cg`. `bfgs` finds the same result but is slow (15 to 20 s at 2,500 vertices) and limited to 3,000 vertices |
| `--export FILE` | Write the pattern to a new file instead of printing it |
| `--force` | Let `--export` replace an existing file. The mesh itself is never replaced |
| `--no-view` | Do not open the 3D window |

The program exits with status 0 on success, 1 if something failed and 2 if the options
are wrong. With a window, that is when the window is closed.

To make a version that runs without Gradle, use `./gradlew installDist` and start
`build/install/GeoStitch/bin/GeoStitch`. It needs Java 17 or later.

Model units are the units of the OBJ file. For a model in centimeters, measure a
crochet swatch and enter the size of one stitch in centimeters.

## Which meshes work

The mesh has to be a single closed surface without handles, that is, a deformed
sphere. Files with several groups or materials and polygons of any size are fine.
Low-poly models work too, because large triangles are split automatically. GeoStitch
stops with an explanation if the mesh

- has holes, disconnected parts, zero-area triangles or non-manifold edges;
- has a handle, like a donut or a mug;
- branches into several peaks, such as arms or ears, because its rows would split
  into separate loops. Split such a model into parts and crochet them one by one.

Round shapes such as balls, eggs and bottles give simple, regular rows. Lopsided shapes
give longer instructions, because the increases and decreases have to sit in particular
places. Sharp edges, as on a cube, come out rounded. Try a stitch about as high as it is
wide: very different sizes lead to instructions that are hard to work, and the pattern
then contains a warning.

Patterns use US crochet terms. They are computed from geometry alone and have not been
tested by crocheting them, so expect to adjust for yarn stretch and stuffing.

---

## Viewer

```
[surface with stitches]   [chart of the same stitches]
```

| Object | Description |
|---|---|
| **Gray surface** | The input mesh |
| **Colored dots on it** | Every stitch. The hue follows the position along the row, the lightness the row |
| **Blue line** | The seam, where rows start and end |
| **Red arrows** | Gradient of `g` along the middle row |
| **Colored dots on the right** | The same stitches laid out flat, with `g` to the right and `f` upwards |

The text at the top left shows whether the computation is running, done or failed, and
any warnings about the pattern.

| Input | Action |
|---|---|
| W / A / S / D | Move forward / left / back / right |
| Q / Z | Move up / down |
| Left-click + drag, or arrow keys | Rotate the camera |
| Scroll wheel | Zoom |

---

## Tests

```bash
./gradlew build
```

The tests check the solver gradient against a numerical one, distances and row
lengths against exact values on spheres, independence from position, rotation and
vertex order, the error messages for unsuitable meshes, and that every generated
row adds up. They also follow points through the written stitches to check that these
reproduce the surface. GitHub Actions runs them on Linux, Windows and macOS
([ci.yml](.github/workflows/ci.yml)).

## Project structure

```
src/geostitch/
  Main, Options       command line
  Parameterization    the whole computation, without graphics
  mesh/               OBJ reader, validation, refinement, triangle mesh
  geodesic/           distances, seed, seam and cut
  solver/             objective, conjugate gradients, BFGS
  pattern/            row slicing, stitch matching and written instructions
  viewer/             jMonkeyEngine window
res/                  bundled sphere (482 vertices, 960 triangles)
test/geostitch/       tests, in the same packages
```

## Acknowledgements

The formulation follows *AmiGo: Computational Design of Amigurumi Crochet
Patterns* by Edelstein, Peleg, Itzhaky and Ben-Chen (2022),
[arXiv:2211.01178](https://arxiv.org/abs/2211.01178).

## License

[MIT](LICENSE)
