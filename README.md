# GeoStitch

[![CI](https://github.com/codebylexis/GeoStitch/actions/workflows/ci.yml/badge.svg)](https://github.com/codebylexis/GeoStitch/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

**GeoStitch turns a 3D model into a written crochet pattern.** Give it a closed OBJ
mesh and your gauge, and it works out every row, increase and decrease. Models with arms,
legs or ears are split into parts, with instructions for sewing them together.

![The GeoStitch viewer: a teddy bear covered in colored stitches, next to the flat charts of its eight numbered parts](docs/images/teddy.png)

*The viewer with [examples/teddy.obj](examples/teddy.obj), split into eight parts. Left: every
stitch on the surface. Right: the same stitches laid out flat, one line per row.*

<img src="docs/images/yarn.png" width="520" alt="Computer rendering of the teddy bear in brown and cream yarn, with one V for every stitch">

*Rendering of the finished teddy.*

A ball gives a simple pattern. This is the start of the one for the bundled sphere:

```
Row 1: 6 sc in a magic ring [6]
Row 2: 6 inc [12]
Row 3: (sc, inc) × 6 [18]
Row 4: (2 sc, inc) × 6 [24]
Row 5: 3 sc, inc, (5 sc, inc) × 3, 2 sc [28]
```

**Contents:** [Quick start](#quick-start) · [How it works](#how-it-works) ·
[Options](#options) · [Which models work](#which-models-work) · [Viewer](#viewer) ·
[Development](#development)

## Quick start

**Download:** get `GeoStitch.zip` from the
[latest release](https://github.com/codebylexis/GeoStitch/releases/latest), unpack it, and run
`bin/GeoStitch`, or `bin\GeoStitch.bat` on Windows. You need Java 17 or later.

**From source:** you need a JDK, version 17 or later. Everything else is downloaded on the
first run.

```bash
git clone https://github.com/codebylexis/GeoStitch.git
cd GeoStitch
./gradlew run
```

This opens the bundled sphere and prints its pattern. On Windows, use `gradlew.bat`.
For a teddy bear 25 cm high, with the gauge of your own yarn and hook:

```bash
./gradlew run --args="examples/teddy.obj --gauge '20 sc x 22 rows = 10cm' --height 25cm --export teddy.txt"
```

To find your gauge, crochet a small flat piece and count the stitches and rows in 10 cm.
The pattern then also lists the finished size and a rough yarn estimate.

## How it works

Flattening a curved surface distorts it, so GeoStitch works on the surface itself.

![Four stages on a pear-shaped model: the mesh, the distance from the start, the rows with the seam, and the stitches with increases and decreases](docs/images/pipeline.svg)

1. **Mesh.** The model is checked. Triangles that are large compared to a stitch are
   split, and very dense meshes are simplified.
2. **Distance.** Fast marching computes `f`, the distance of every point from the start
   along the surface.
3. **Rows and seam.** Rows are curves of equal distance, one stitch height apart. The
   surface is cut open along a seam, and a least-squares solver computes `g`, the
   position along each row. The length of the row, measured on the surface, divided by the
   stitch width gives the stitch count.
4. **Stitches.** Neighboring rows are matched to place the increases and decreases.

The last step matters for shapes that are not round. Spreading the increases evenly
always gives a round result, and stitches drift away from where they belong. GeoStitch
tracks this drift from row to row and moves the shaping to where the surface needs it:

![Line chart: with evenly spread shaping stitches drift up to 3.2 stitches from their place, with GeoStitch at most 1.5](docs/images/shaping.svg)

If the rows would split into separate loops, the model branches. GeoStitch then looks for
the narrow places where arms, legs, ears or a head meet the rest, cuts there, and makes a
pattern for each part. Similar parts share their instructions:

```
PARTS 5 and 6 (left and right, make 2): 15 rows, 267 stitches each
...
Sew the open end of part 5 (left) to part 1 between rows 24 and 28, centered on stitch 11 of row 26.
Sew the open end of part 6 (right) to part 1 between rows 23 and 27, centered on stitch 44 of row 27.
```

The math, the accuracy measurements and the references are in
[ALGORITHMS.md](ALGORITHMS.md).

## Options

| Option | Meaning |
|---|---|
| `mesh.obj` | Mesh to use; without it, the bundled sphere |
| `--gauge "G"` | Your gauge, such as `"20 sc x 22 rows = 10cm"` or `"16 sc x 18 rows = 4in"`; needs `--height` |
| `--height L` | Height of the finished piece, such as `15cm` or `6in` |
| `--stitch-width W` | Stitch width in model units; default: same as the height |
| `--stitch-height H` | Stitch height in model units; default: about 20 rows, or 30 for a model with several parts |
| `--seed X,Y,Z` | Start at the vertex closest to this point; default: chosen automatically. Ignored if the model is split into parts |
| `--solver cg\|bfgs` | Solver for `g`; default: `cg`. `bfgs` finds the same result but is slow (15 to 20 s at 2,500 vertices) and limited to 3,000 vertices |
| `--export FILE` | Write the pattern to a new file instead of printing it |
| `--force` | Let `--export` replace an existing file. The mesh itself is never replaced |
| `--no-view` | Do not open the 3D window |

Give either `--gauge` with `--height`, or stitch sizes in the units of the OBJ file, or
neither. The height is measured along the y axis.

The program exits with status 0 on success, 1 if something failed and 2 if the options
are wrong. With a window, that is when the window is closed. Closing it before the pattern
is ready counts as a failure.

To make a version that runs without Gradle, use `./gradlew installDist` and start
`build/install/GeoStitch/bin/GeoStitch`. It needs Java 17 or later.

## Which models work

The mesh has to be a single closed surface without handles, that is, a deformed
sphere. Files with several groups or materials and polygons of any size are fine.
Low-poly models work too, because large triangles are split automatically. GeoStitch
stops with an explanation if the mesh

- has holes, disconnected parts, zero-area triangles or non-manifold edges;
- has a handle, like a donut or a mug;
- branches in a way that cannot be split automatically. This works best for limbs that
  are at least two rows long and get narrower where they meet the body.

Round shapes such as balls, eggs and bottles give simple, regular rows. Lopsided shapes
give longer instructions, because the increases and decreases have to sit in particular
places. Long rows show the number of stitches worked so far in braces, like `5 sc {12}`.
Sharp edges, as on a cube, come out rounded. Try a stitch about as high as it is wide: very
different sizes lead to instructions that are hard to work, and the pattern then contains a
warning.

### Limitations

- **Yarn stretches.** Patterns are computed from the shape of the model, so expect to adjust
  a little for your yarn and stuffing.
- **Splitting into parts is not perfect.** Stretched or tilted versions of the example teddy
  sometimes come out with fewer or more than 8 parts, for example with an ear left on the
  head. The pattern usually warns you if a part seems to be missing or looks like two parts
  in one, but less reliably if the model is tilted, so let it stand upright. Compare the
  numbered parts in the viewer before you start.
- **Stitches still drift a little on irregular shapes**, by up to 1.5 stitches in the example
  above.
- **The yarn estimate is rough.** It assumes 7.5 stitch widths of yarn per single crochet, so
  buy some extra.

Patterns use US crochet terms.

## Viewer

![The viewer with the bundled sphere, its seam in blue, and the flat chart](docs/images/viewer.png)

| Object | Description |
|---|---|
| **Gray surface** | The input mesh |
| **Colored dots on it** | Every stitch. The hue follows the position along the row, the lightness the row |
| **Blue line** | The seam of each part, where rows start and end |
| **Red arrows** | Gradient of `g` along the middle row of each part |
| **Colored dots on the right** | The same stitches laid out flat, with `g` to the right and `f` upwards |
| **Numbers** | The parts, as in the written pattern |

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
reproduce the surface, and split the example teddy into its parts. GitHub Actions runs them on Linux, Windows and macOS
([ci.yml](.github/workflows/ci.yml)), and also opens the real window on Linux.
`./gradlew windowCheck` does the same on your computer.

Pushing a tag such as `v1.0` publishes a download on GitHub
([release.yml](.github/workflows/release.yml)).

`./gradlew figures` redraws the diagrams and the yarn rendering in this file from the
program's own results.

### Project structure

```
src/geostitch/
  Main, Options       command line
  Assembly            splits a model into parts if needed, and places the joints
  Parameterization    the whole computation for one part, without graphics
  PatternText         the complete written pattern
  mesh/               OBJ reader, validation, refining, simplifying and cutting
  geodesic/           distances, seed, seam, cut and limbs
  solver/             objective, conjugate gradients, BFGS
  pattern/            row slicing, stitch matching, gauge and instructions
  viewer/             jMonkeyEngine window
res/                  bundled sphere (482 vertices, 960 triangles)
examples/             teddy bear, a model with several parts
test/geostitch/       tests, in the same packages
docs/images/          figures for this file
```

## Acknowledgements

The formulation follows *AmiGo: Computational Design of Amigurumi Crochet
Patterns* by Edelstein, Peleg, Itzhaky and Ben-Chen (2022),
[arXiv:2211.01178](https://arxiv.org/abs/2211.01178).

## License

[MIT](LICENSE)
