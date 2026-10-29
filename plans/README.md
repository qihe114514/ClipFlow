# Animation improvement plans

| Plan | Title | Severity | Status |
| --- | --- | --- | --- |
| 001 | Reveal the player through a mask and stabilize liquid-button stretching | HIGH | SUPERSEDED |

The initial mask-only proposal was replaced after reviewing the user's Vanilla Music recording and decompiling its APK. The implementation now uses a continuously expanding liquid-glass container, independent artwork curves, spring page transitions, and nested-scroll boundary physics. Validate slow drags and release continuity on a device before delivery; geometry tests alone cannot establish visual continuity.
