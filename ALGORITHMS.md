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

**Seed:** the lowest vertex by default, or the middle of a flat base.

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
It finds the same minimum, but `B` is a dense `n × n` matrix, about 800 MB at 10,000
vertices. Each iteration does the following:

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
the mesh is rejected. Shorter loops are treated as surface noise.

---

## 7. The pattern

The stitch count of a row is `round(row length / stitch width)`, where the length is
the jump of `g` across the seam.

To go from `m` to `n` stitches, let `k = min(m, n)`, `q = ⌊max(m, n) / k⌋` and
`r = max(m, n) mod k`. Then `r` of the `k` groups join `q + 1` stitches and the
others `q`. With `q = 1` these are increases (or decreases) and plain stitches. Each
increase follows a run of plain stitches, and the lengths of the runs differ by at
most one, which spreads the shaping evenly.

Rows at the far end with fewer than three stitches are left out, and the opening is
gathered instead.

---

## References

- Edelstein, M., Peleg, H., Itzhaky, S. & Ben-Chen, M. (2022). *AmiGo: Computational
  Design of Amigurumi Crochet Patterns.* [arXiv:2211.01178](https://arxiv.org/abs/2211.01178).
- Kimmel, R. & Sethian, J. A. (1998). *Computing geodesic paths on manifolds.*
  Proceedings of the National Academy of Sciences, 95(15), 8431–8435.
- Nocedal, J. & Wright, S. J. (2006). *Numerical Optimization* (2nd ed.). Springer.
  Chapter 3 (line search), Chapter 5 (conjugate gradients), Chapter 6 (quasi-Newton).
