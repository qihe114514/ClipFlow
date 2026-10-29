# 001 — Reveal the player through a mask and stabilize liquid-button stretching

- **Status**: SUPERSEDED BY REFERENCE-APP IMPLEMENTATION
- **Commit**: 5b3e1a0
- **Severity**: HIGH
- **Category**: Physicality, performance, gesture stability
- **Estimated scope**: 5 production files and focused JVM/UI checks

## Problem

### The full-screen background wins the first drag frame

`app/src/main/java/com/qihe/clipflow/navigation/ClipFlowNavHost.kt:602-681` composes `MiniPlayerBar` before `MusicPlayerScreen`. On the first upward drag, `playerTransitionActive` adds the full player above the mini bar. The mini bar starts fading immediately (`MiniPlayerBar.kt:90`), while `MusicPlayerScreen.kt:83` paints opaque black without expansion-dependent alpha. The result is an abrupt black surface rather than a continuous reveal.

The expansion mask also uses `scaleX` and `scaleY` on the entire player (`ClipFlowNavHost.kt:650-670`). This compresses and stretches its content instead of merely changing the visible window.

### The shared cover has no visible motion

`MusicPlayerScreen.kt:154` keeps the destination cover fully transparent until progress reaches 0.92. The source cover in `MiniPlayerBar.kt:102` fades from the beginning. No shared cover is visible during most of the gesture, so the measured `miniCoverBounds` and `fullCoverBounds` never produce the intended continuous translation and enlargement.

The mini bar uses a continuous 20 dp corner (`MiniPlayerBar.kt:67`), but the full-player mask uses an ad-hoc width-dependent radius (`ClipFlowNavHost.kt:643-649`). At progress zero these shapes do not necessarily match.

### Liquid-button deformation feeds back into its gesture coordinates

`LiquidButton.kt:73-110` applies `drawBackdrop.layerBlock` transformations before `InteractiveHighlight.gestureModifier` samples `change.position`. The sampled point is therefore affected by the very scale and translation it controls. Reversals and large drags can repeatedly alter the sampled offset and cause visible jitter.

`LiquidButton.kt:96-99` also uses a negative `maxDragScale`, so drag distance only shrinks the button. This removes the intended elastic stretch rather than fixing its stability.

## Target

1. The player viewport remains at its laid-out full-screen size. Only its rounded clipping window changes: it interpolates from the mini-player bounds to the full viewport. Never apply expansion scale to the player's children.
2. The full-player background and decorative backdrop reveal with the same monotonic opacity as the expanding mask. At progress zero their alpha is zero; at progress one it is one. The mini bar remains visible above the expanding player until its own short fade finishes.
3. The mask corner at progress zero is exactly the mini bar's `RoundedRectangle(20.dp, RoundedCornerStyle.Continuous)`; it continuously interpolates to zero corner radius at full expansion. Do not derive the starting radius from screen or mini-player width.
4. A separate shared-cover layer interpolates between actual mini-cover and full-cover bounds during both drag and spring settling. It moves and grows uniformly without distorting the image, with corner radius interpolating from 10 dp to 20 dp. The two local cover images are hidden only while valid shared-cover geometry exists. There is no 0.92 visibility threshold.
5. Non-cover player controls fade in later than the shared cover and never scale with the mask. During lyrics display, the existing lightweight cover exit remains independent of expansion.
6. Liquid-button press remains a subtle `0.978f` compression. Drag adds bounded positive extension along the drag axis with smaller perpendicular contraction. Movement uses `tanh` soft saturation; the offset never grows without limit.
7. Pointer positions are sampled in untransformed coordinates. Press/release springs remain interruptible and continue from current values. Moving beyond the drag range cannot flip extension into compression or create alternating jumps.

## Repo conventions to follow

- Preserve `expansion: Animatable<Float>` and velocity-based `settlePlayer` in `ClipFlowNavHost.kt:212-261`; all drag and spring frames use the same progress source.
- Use `graphicsLayer` for opacity/translation and transform-based animation. Do not animate layout width, height, padding, or `animateContentSize`.
- Keep `sceneBackdrop`/`pageBackdrop` separation and the existing primary/secondary navigation composition. Do not introduce route-based bottom-bar visibility.
- Continue using Kyant `RoundedRectangle(..., RoundedCornerStyle.Continuous)` for glass geometry.
- Keep the narrow playback-position subscriptions introduced in v4.8.0; do not restore root collection of the entire player state.
- Reuse spring values already present for player settling: `dampingRatio = 0.88f`, `stiffness = Spring.StiffnessMedium`.

## Steps

1. In `ClipFlowNavHost.kt`, replace full-player non-uniform scaling with a rounded rectangular clip calculated from `expansionBounds(miniPlayerBounds, viewportBounds, expandProgress)`. Implement this as a draw-layer clip/geometry operation that crops the full-size content, not as `scaleX`/`scaleY` on the content. If Compose's shape clip alone cannot translate a fixed-size crop independently of content, add a small dedicated player-reveal modifier in `PlayerExpansionLayer.kt`; do not fall back to content scaling.
2. Put player background opacity under expansion control, with `alpha = expandProgress.coerceIn(0f, 1f)` for the black/album/gradient background group. Keep interactive player controls at full opacity once revealed, except for their own content-entrance alpha. Ensure the mini player is composed after the player reveal surface, or use an explicit layer ordering that keeps it above that surface throughout the gesture.
3. Replace the width-normalized mask-radius expression with interpolation from the exact mini-player 20 dp continuous corner to 0 dp. Apply the same geometry to the reveal surface at progress zero.
4. Add a `SharedPlayerCover` in the player UI layer. It receives `miniCoverBounds`, `fullCoverBounds`, `expandProgress`, track cover URL, and visibility based on `!lyricsVisible`. Draw it above the background and mini bar, using the interpolated bounds, uniform crop, and continuous corners. Guard against zero/invalid rectangles and keep normal rendering when measurements are unavailable.
5. Remove the expansion multiplier `((expansion - 0.92f) / 0.08f)` from `MusicPlayerScreen.kt`. Hide only the local destination cover while shared-cover geometry is active; otherwise let the lyric cover alpha/scale behavior work normally. Do the equivalent for the mini cover in `MiniPlayerBar.kt`.
6. Update `PlayerGestureTarget` geometry so its bounds remain aligned with the visible shared cover during drag, without scaling hit targets from stale coordinates. Preserve tap routing for the mini play button and existing velocity thresholds.
7. In `LiquidButton.kt`, move `InteractiveHighlight.gestureModifier` before the transformed `drawBackdrop` in the modifier chain, while keeping the highlight drawing and clickable behavior correct. Use the original untransformed offset for deformation; do not reintroduce a second competing gesture detector.
8. Replace the drag deformation formula with a bounded elastic model: normalize the untransformed drag by button size, soft-saturate it with `tanh`, then use a positive `maxDragScale` for the drag-aligned axis. Limit total scale to a safe positive range and keep the perpendicular deformation smaller. Keep `0.978f` as the press-only target and preserve release-to-rest springs.
9. Add focused pure-Kotlin tests for expansion bounds, reveal alpha endpoints/monotonicity, corner interpolation, shared-cover midpoint geometry, and bounded elastic deformation at zero, typical, extreme, and reversed drag offsets. Keep geometry helpers independent of Android runtime so they run in the existing JVM suite.

## Boundaries

- Do not change playback, queue, lyric timing, search, downloads, account, or settings behavior.
- Do not change primary/secondary page transitions or bottom-bar composition.
- Do not add a new animation or UI dependency.
- Do not restore per-frame full-state recomposition or layout-driven progress animation.
- Do not hide the mini bar at the start of a drag; its fade must be continuous.
- Do not solve black flashing by making the final player background transparent.
- Do not replace mask reveal with whole-player scaling.
- If the inspected implementation has drifted from commit `5b3e1a0`, preserve unrelated user changes and reconcile only these gesture/rendering paths.

## Verification

- **Mechanical**: run the JVM tests, including new geometry/deformation tests; run Android Lint; compile and assemble the signed release with the project's JDK 21 and local Gradle setup.
- **Gesture check on Android 15 emulator**: start on the mini player, drag slowly upward, pause at roughly 25%, 50%, and 75%, then reverse before release. Confirm no black flash, no squeezed player contents, continuous cover movement/enlargement, and matching initial corners.
- **Release check**: fling upward and downward and interrupt a settling spring with the opposite drag. Progress must continue from its current value with no restart or teleport.
- **Cover check**: repeat expansion with cover art loaded, while album art is still loading, and after switching tracks. No duplicated cover or stale previous-track cover should remain visible.
- **Button check**: drag horizontally, vertically, diagonally, in a circle, and far beyond the button on wide and circular liquid buttons. Confirm bounded stretch, smooth return, no shaking, and no accidental click after a drag.
- **Done when**: every listed gesture remains visually continuous in slow motion, relevant tests/Lint/build pass, independent incremental review reports PASS, and no Critical/High finding remains open.
