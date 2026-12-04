# Glasmio source snapshot

Upstream: [NEORUAA/Glasmio](https://github.com/NEORUAA/Glasmio)

This source snapshot is pinned to the `v0.1.6` release, commit
`611819ef9d62a65ebe7cff01275d234a450bf958`. Only the `glasmio-icons` artifact is
substituted into the application dependency graph. The published Glasmio UI, glass,
and core artifacts remain on version `0.1.6`. The local source snapshot retains only
the icons module, which is built from source.

The SFCompose packaging task scans the retained icons module and application source
through `glasmio.sfcompose.sourceRoots`. The published Glasmio components are not
available to that source scan, so `glasmio.sfcompose.keep` in the application Gradle
properties records their canonical symbols alongside those used by the app. This
keeps the generated catalog limited to the symbols needed by the application and
Glasmio components. See `LICENSE` and `THIRD_PARTY_NOTICES.md` for upstream
attribution.
