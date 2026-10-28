# ClipFlow AMLL integration

- Upstream: https://github.com/amll-dev/applemusic-like-lyrics
- Version: `@applemusic-like-lyrics/core@0.6.0`
- License: AGPL-3.0-only, see `LICENSE` in this directory.
- Corresponding source revision: `86200dead453bb067e554e989110cbadca8d4756`.

`src/` is the unmodified official Core source. `host/main.js` is ClipFlow's bridge and `host/lyric-player.js` imports only the official DOM lyric player. The Android asset is built with esbuild 0.27.0, with `@ungap/structured-clone` and `bezier-easing` resolved and unused optional Pixi background engines excluded at the module-entry level. No `gl-matrix` dynamic import remains. `import.meta.env.DEV=false` is fixed for production bundling. The host applies saved blur, typography, scale, word-fade and spring settings, reports readiness/errors, and updates the official lyric player every animation frame.

The local HTML, official CSS, source package metadata, and license are included here and in the Android assets. ClipFlow's complete source, including this integration, is available from the project repository at https://github.com/qihe114514/ClipFlow.
