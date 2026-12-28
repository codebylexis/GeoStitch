# GeoStitch

[![CI](https://github.com/codebylexis/GeoStitch/actions/workflows/ci.yml/badge.svg)](https://github.com/codebylexis/GeoStitch/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

**GeoStitch turns a 3D model into a written crochet pattern.** Give it a closed OBJ
mesh and a stitch size, and it works out every row, increase and decrease.

![The GeoStitch viewer: a sphere covered in colored stitches, next to the same stitches laid out flat](docs/images/viewer.png)

*The viewer with the bundled sphere. Left: every stitch on the surface. Right: the same
stitches laid out flat, one line per row.*

The start of the pattern for this sphere:

```
Row 1: 6 sc in a magic ring [6]
Row 2: 6 inc [12]
Row 3: (sc, inc) × 6 [18]
Row 4: (2 sc, inc) × 6 [24]
Row 5: (5 sc, inc) × 4 [28]
```

**Contents:** [Quick start](#quick-start) · [How it works](#how-it-works) ·
[Options](#options) · [Which models work](#which-models-work) · [Viewer](#viewer) ·
[Development](#development)

## Quick start

You need a JDK, version 17 or later. Everything else is downloaded on the first run.

```bash
git clone https://github.com/codebylexis/GeoStitch.git
cd GeoStitch
./gradlew run
```

This opens the bundled sphere and prints its pattern. On Windows, use `gradlew.bat`.
For your own model and stitch size:

```bash
./gradlew run --args="model.obj --stitch-width 0.5 --stitch-height 0.45 --export pattern.txt"
```

## How it works

Flattening a curved surface distorts it, so GeoStitch works on the surface itself.

![Four stages on a pear-shaped model: the mesh, the distance from the start, the rows with the seam, and the stitches with increases and decreases](docs/images/pipeline.svg)

1. **Mesh.** The model is checked, and triangles that are large compared to a stitch
   are split.
2. **Distance.** Fast marching computes `f`, the distance of every point from the start
   along the surface.
3. **Rows and seam.** Rows are curves of equal distance, one stitch height apart. The
   surface is cut open along a seam, and a least-squares solver computes `g`, the
   position along each row. Row length divided by stitch width gives the stitch count.
4. **Stitches.** Neighboring rows are matched to place the increases and decreases.

The last step matters for shapes that are not round. Spreading the increases evenly
always gives a round result, and stitches drift away from where they belong. GeoStitch
tracks this drift from row to row and moves the shaping to where the surface needs it:

![Line chart: with evenly spread shaping stitches drift up to 5.4 stitches from their place, with GeoStitch at most 1.3](docs/images/shaping.svg)

The math, the accuracy measurements and the references are in
[ALGORITHMS.md](ALGORITHMS.md).

## Options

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

## Which models work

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

## Viewer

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

## Development

```bash
./gradlew build
```

The tests check the solver gradient against a numerical one, distances and row
lengths against exact values on spheres, independence from position, rotation and
vertex order, the error messages for unsuitable meshes, and that every generated
row adds up. They also follow points through the written stitches to check that these
reproduce the surface. GitHub Actions runs them on Linux, Windows and macOS
([ci.yml](.github/workflows/ci.yml)).

`./gradlew figures` redraws the diagrams in this file from the program's own results.

### Project structure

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
docs/images/          figures for this file
```

## Acknowledgements

The formulation follows *AmiGo: Computational Design of Amigurumi Crochet
Patterns* by Edelstein, Peleg, Itzhaky and Ben-Chen (2022),
[arXiv:2211.01178](https://arxiv.org/abs/2211.01178).

## License

[MIT](LICENSE)
