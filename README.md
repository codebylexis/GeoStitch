# GeoStitch

GeoStitch turns a closed 3D mesh into a written crochet pattern. It computes a
**geodesic parameterization** of the surface, which gives every point a row and a
position along that row, and shows the result in an interactive 3D viewer.

Instead of flattening the mesh, which distorts it, GeoStitch follows its
curvature: rows are curves of equal distance from a starting point, and stitches
are spaced evenly along them. Where the surface widens the pattern increases, and
where it narrows the pattern decreases.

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

1. Read the OBJ file and check that the mesh is suitable.
2. Compute `f` from the lowest vertex, or from a point you choose.
3. Cut the mesh open along a **seam** from the seed to the farthest vertex.
   `g` is 0 on one side of the seam and the full row length on the other.
4. Solve for `g`.
5. Slice the surface into rows at multiples of the stitch height, and divide each
   row length by the stitch width to get its stitch count.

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
| `--seed X,Y,Z` | Start at the vertex closest to this point; default: the lowest vertex |
| `--solver cg\|bfgs` | Solver for `g`; default: `cg`. `bfgs` needs a lot of memory on large meshes |
| `--export FILE` | Write the pattern to a file instead of printing it |
| `--no-view` | Do not open the 3D window |

Model units are the units of the OBJ file. For a model in centimeters, measure a
crochet swatch and enter the size of one stitch in centimeters.

## Which meshes work

The mesh has to be a single closed surface without handles, that is, a deformed
sphere. Files with several groups or materials and polygons of any size are fine.
GeoStitch stops with an explanation if the mesh

- has holes, disconnected parts, zero-area triangles or non-manifold edges;
- has a handle, like a donut or a mug;
- branches into several peaks, such as arms or ears, because its rows would split
  into separate loops. Split such a model into parts and crochet them one by one.

A row can only be as accurate as the mesh: triangles should be smaller than a few
stitches. Patterns are computed from geometry alone and have not been tested by
crocheting them, so expect to adjust for yarn stretch and stuffing.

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

The text at the top left shows whether the computation is running, done or failed.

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
row adds up. GitHub Actions runs them on Linux, Windows and macOS
([ci.yml](.github/workflows/ci.yml)).

## Project structure

```
src/geostitch/
  Main, Options       command line
  Parameterization    the whole computation, without graphics
  mesh/               OBJ reader, validation, triangle mesh
  geodesic/           distances, seed, seam and cut
  solver/             objective, conjugate gradients, BFGS
  pattern/            row slicing and written instructions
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
