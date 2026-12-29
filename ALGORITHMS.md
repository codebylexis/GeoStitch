# Algorithms and Math

This document explains how GeoStitch assigns two coordinates to every point of a
triangulated surface and turns them into a crochet pattern:

- **f**, the row coordinate: distance from a seed vertex along the surface
- **g**, the stitch coordinate: distance along the row, measured from a seam

The formulation follows AmiGo (Edelstein et al., 2022), which also cuts the
surface open from the seed to the farthest point before solving for `g`.

---

## 1. The mesh

Vertices are identified by index, not by position, so the two sides of the cut in
Section 3 stay distinct. `ObjReader` merges vertices at the same position through
a hash grid, in expected linear time.

`MeshValidator` requires that

- every edge belongs to exactly two triangles (closed and manifold);
- the triangles around each vertex form one ring, and all triangles are connected;
- no triangle has zero area;
- `V − E + F = 2`, which means that the surface has no handles.

It then orients all triangles so that their normals point outward.

### Refinement

Large triangles make every later step inaccurate, and with very few triangles the solver
can fit almost anything. `MeshRefiner` therefore splits edges until none is longer than
two stitches. It always splits the longest edge of the mesh at its midpoint, together
with its two triangles. This does not change the surface, and it keeps the triangles from
becoming thin (Rivara, 1984). It stops with a warning at 60,000 vertices.

### Simplification

Detail much finer than a stitch only costs time. In meshes with more than 5,000 vertices,
`MeshSimplifier` therefore merges the ends of edges shorter than half a stitch, shortest
edge first. One end moves onto the other, so the remaining vertices are still on the
original surface. A merge is skipped if it would change the topology, turn a triangle by
more than about 25° or create a long edge, which keeps creases. A sphere with 164,000
vertices takes about 6 seconds this way, instead of 30.

The result is accepted if both of these errors are at most 15 %: the RMS of
`τ · ∇g − 1` (Section 4), and the difference between the solved and the measured row
lengths. Otherwise the limit is reduced to one stitch and then to half a stitch, and if
that does not help, GeoStitch stops with an error.

### Gradients

A function given at the vertices is extended linearly over each triangle, so its
gradient is constant there. For corners `p₀, p₁, p₂`, unit normal `u` and area `A`,
the gradient of the hat function of corner `k` is

```
∇φₖ = u × (p₍ₖ₊₂₎ − p₍ₖ₊₁₎) / (2A)        (indices modulo 3)
```

and therefore

```
∇f = Σₖ f[k] ∇φₖ          ∇g = Σₖ g[k] ∇φₖ
```

These gradients are exact for linear functions and are **not** normalized. The
length of `∇g` carries the stitch spacing.

---

## 2. Geodesic distance: computing f

Dijkstra's algorithm on the mesh edges overestimates distances, because its paths
have to zigzag, and refining the mesh does not remove the error. `GeodesicDistance`
uses **fast marching** (Kimmel and Sethian, 1998) instead.

Vertices are settled in order of distance, as in Dijkstra's algorithm. In addition,
when corners `a` and `b` of a triangle are settled, the source is placed in the
plane of the triangle at distances `f(a)` and `f(b)` from them. If the straight line
from there to the third corner `c` crosses the edge `ab`, its length is a candidate
for `f(c)`. Otherwise only the edges `ac` and `bc` are used.

At an obtuse corner, the wave can reach `c` before both `a` and `b` are settled.
There, the triangles beyond `ab` are unfolded into the plane until a vertex `d`
splits the angle into two acute parts, and `acd` and `dcb` are used instead.

Largest relative error on a unit sphere, compared with exact great-circle distances:

| Vertices | 162 | 642 | 2562 | 10242 |
|---|---|---|---|---|
| Error | 3.6 % | 1.9 % | 1.0 % | 0.6 % |

**Complexity:** `O(n log n)`. An improved vertex is added to the queue again and its
old entry is skipped later. Removing it from Java's `PriorityQueue` would take
`O(n)` each time.

Unfolding can give a vertex a slightly smaller distance than all of its neighbors. Such
false minima are raised afterwards, so that a path down to the seed exists from everywhere.

**Seed:** the lowest vertex, or the middle of a flat base. If the rows split from there
(Section 6), the two ends of the shape are tried: the vertex farthest from the center,
and the vertex farthest from that one. A long shape is then worked lengthwise. Vertices that
are equally good are told apart by position, so their order in the file does not matter.

---

## 3. The seam

Going once around a row, `g` grows from 0 to the length of the row. It cannot be
continuous on the closed surface, so the surface is cut open (`Seam`, `CutMesh`).

The seam runs along mesh edges from the seed to the farthest vertex. It is traced
backwards by steepest descent of `f`, so `f` strictly increases along it and every
row crosses it exactly once.

Every seam vertex except the two ends is duplicated, and the triangles on one side
are attached to the copies:

- on the start side and at both ends, `g` is fixed to 0;
- on the end side, `g` is free and becomes the length of the row.

---

## 4. The objective

On each triangle, the direction along the row is

```
τ = u × ∇f / |∇f|
```

where `u` is the triangle's own normal, so this works for any shape. `g` should
grow by one unit per unit of length in this direction, `τ · ∇g = 1`. With the error
`eₜ = τₜ · ∇gₜ − 1`, the objective is

```
F(g) = Σₜ Aₜ eₜ²
```

Triangles where `∇f` is zero have no row direction and are skipped. The component of
`∇g` across the rows is left free, because rows of different length cannot line up.

A vertex influences all triangles around it, so

```
∂F/∂gₖ = Σ_{t touching k}  2 Aₜ eₜ (τₜ · ∇φₖ)
```

The entries of fixed vertices are 0, and those vertices never move.

---

## 5. Solving for g

`F` is quadratic, so its minimum solves the linear system `H g = −∇F(0)`, with the
sparse, constant Hessian `H`. Both solvers stop when `|∇F|` has fallen to `1e-8` of
its initial value. They report whether they converged, reached the iteration limit,
found no decrease or ran into non-finite values. Only converged results are used.

### Conjugate gradients (default)

`ConjugateGradientSolver` uses the diagonal of `H` as preconditioner. It needs only
products of `H` with a vector, which are computed triangle by triangle, so memory is
`O(n)`.

### BFGS

`BfgsSolver` builds an approximation `B` of the inverse Hessian from the steps taken.
It finds the same minimum, but `B` is a dense `n × n` matrix. A run takes 15 to 20 seconds
at 2,500 vertices, compared to well under a second for conjugate gradients, so it is limited to
3,000 vertices. Each iteration does the following:

1. **Direction:** `p = −B ∇F`. If `∇F · p ≥ 0`, reset `B` to the identity and use `p = −∇F`.
2. **Line search:** starting at `α = 1`, halve `α` until the Armijo condition holds:

   ```
   F(g + αp) ≤ F(g) + c α (∇F · p),      c = 1e-4
   ```

   One `α` applies to the whole vector, and the number of halvings is limited. The
   difference `F(g + αp) − F(g)` is evaluated directly as `Σ Aₜ δₜ (2eₜ + δₜ)` with
   `δₜ = α τₜ · ∇pₜ`, which avoids cancellation close to the minimum.
3. **Step:** `s = αp`, `g ← g + s`, `y = ∇F_new − ∇F`.
4. **Update:**

   ```
   B ← B + (1 + yᵀBy / yᵀs) / (yᵀs) · s sᵀ − (By sᵀ + s yᵀB) / (yᵀs)
   ```

   Afterwards `B y = s`, the secant condition. The update is skipped unless `yᵀs` is
   clearly positive, since `B` would otherwise stop being positive definite.

### Accuracy

On a unit sphere, the jump of `g` across the seam should equal the circumference
`2π sin f`. Largest relative error for rows at least 0.4 away from both poles:

| Vertices | 162 | 642 | 2562 | 10242 |
|---|---|---|---|---|
| Error | 10 % | 6.2 % | 3.8 % | 2.4 % |

The first and last rows next to a pole are only a few triangles around at any
resolution, and can be off by about 12 %.

---

## 6. Rows

`RowSlicer` slices the surface where `f` equals 1, 2, 3, … times the stitch height.
Each row is followed through the triangles from the start side of the seam to the
end side. Rows do not have to pass through vertices, so the number of rows depends
on the stitch height and not on the mesh.

If a slice contains another loop at least one stitch long, the surface branches and
another starting point is needed. Shorter loops are treated as surface noise, and so are
bumps at most 1.5 rows high and a quarter of the row around. A split
within the last two rows is accepted if few stitches are left there, because the opening
is closed anyway.

---

## 7. The pattern

The stitch count of a row is `round(row length / stitch width)`. The length is measured
along the row on the surface. The jump of `g` across the seam is nearly the same, but it
carries the error of the least-squares fit, which can cost or add a stitch in some rows.

### Even shaping

To go from `m` to `n` stitches, let `k = min(m, n)`, `q = ⌊max(m, n) / k⌋` and
`r = max(m, n) mod k`. Then `r` of the `k` groups join `q + 1` stitches and the
others `q`. With `q = 1` these are increases (or decreases) and plain stitches. Each
increase follows a run of plain stitches, and the lengths of the runs differ by at
most one. In every other row, half of the first run moves to the end. Otherwise the
increases would line up, which makes a ball look like a polygon.

### Shaping that follows the surface

Even shaping makes a round shape. If the surface bulges on one side, the increases have
to be there. `StitchMatcher` uses the positions of the stitches on the surface for this,
like AmiGo:

1. Each stitch is projected onto the next row. The difference from a uniform stretch,
   without its mean, is how far even shaping would misplace it. The mean only turns the
   whole row, which does not change the shape.
2. These differences are carried from row to row and added up. A slight bulge is
   invisible between two rows, but not in the sum. If the sum stays below two stitches or
   6 % of the row, the shape is round and all shaping is even. On pieces at most 30 stitches
   around, such as arms, 20 % is accepted, because plain rows matter more there.
3. Otherwise the drift of every stitch is tracked, including rounding. Rows in which even
   shaping would leave a stitch more than one stitch (or 2 % of the row) from its place
   are aligned by **dynamic time warping**: among all sequences of plain stitches,
   increases and decreases that use up both rows, it finds the one with the smallest sum of
   squared distances to the target places, plus a fixed cost for each increase or decrease.

The tests follow points through the written stitches and along the surface. On an
irregular shape about 90 stitches around, they end up 1.5 stitches apart (RMS, worst row),
compared to 3.2 with even shaping.

### The end

Rows at the far end with fewer than three stitches are left out, and so are last rows that
would have to join three or more stitches when the row before has at most 14. After a
longer row, up to 28 stitches, the last row joins every two stitches instead. The opening is
then gathered.

---

## 8. Models with several parts

If no starting point works, the shape branches, and `LimbFinder` looks for limbs. Their tips
are the local maxima of the distance from the lowest point, and the two ends of the shape.

Around a tip, let `L` be the length of the curve at a certain distance and `A` the area
inside it. On a ball, `L² / A` falls steadily from `4π` at the tip to `2π` at the equator.
Along a limb it falls further, because `A` grows while `L` stays about the same, and it
rises again once the curve has passed the joint and spreads over the body. The joint is the
first minimum that is at most 7.5 and followed by a rise of at least 10 %. If the parts
do not all work, the split is repeated with a rise of 20 % and then 30 %, and finally with
larger and smaller steps.

The limb with the smallest area is cut off first, so ears are removed before the head they
sit on. Before cutting,

- the tip is moved to the point opposite the joint, so it does not depend on where the
  distances were measured from;
- a limb similar to an earlier one gets the same length, so that pairs come out equal.

The curves are examined at steps of 1/30 of the size of the model, or of one row if that is
more, and lower bumps are ignored. The cuts are then repeated after whole rows. The
same model is therefore split in the same way with small and with large stitches.

`MeshCutter` splits the triangles along the curve and closes both sides with a flat cap.
This is repeated until no limb is left. What remains of a limb at its joint stays on the
body, unless the body cannot be worked with it. The limbs are worked from the tip to the
joint and stay open there. The body is worked closed, and limbs are sewn onto it. The rows
and the stitch given for a joint are the ones closest to the curve of the cut.

Limbs with equally many rows, in which no row differs by more than two stitches or 15 %, are
worked from the same instructions: those with the least shaping. The pattern contains a warning
if a small limb on the left or right has no such partner, or if a part has a row with less than
90 % of the stitches of wider rows before and after it, as at a neck.

---

## References

- Edelstein, M., Peleg, H., Itzhaky, S. & Ben-Chen, M. (2022). *AmiGo: Computational
  Design of Amigurumi Crochet Patterns.* [arXiv:2211.01178](https://arxiv.org/abs/2211.01178).
- Kimmel, R. & Sethian, J. A. (1998). *Computing geodesic paths on manifolds.*
  Proceedings of the National Academy of Sciences, 95(15), 8431–8435.
- Rivara, M.-C. (1984). *Algorithms for refining triangular grids suitable for adaptive
  and multigrid techniques.* International Journal for Numerical Methods in Engineering, 20.
- Nocedal, J. & Wright, S. J. (2006). *Numerical Optimization* (2nd ed.). Springer.
  Chapter 3 (line search), Chapter 5 (conjugate gradients), Chapter 6 (quasi-Newton).
