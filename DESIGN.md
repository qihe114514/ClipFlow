# ClipFlow Visual Identity

## Product and use scene

ClipFlow turns a shared video or music link into a clear preview, a download choice, and a saved local file. People use it one-handed while moving between a social app and ClipFlow, so the interface should make link entry, platform recognition, and download status immediately legible.

## Visual direction

- **Structure:** Material 3 app bars, navigation, text fields, buttons, dialogs, sheets, and touch feedback. Glasmio grouped lists organize compact preference and destination rows.
- **Surfaces:** use the app background and standard tonal surfaces. Reserve contained surfaces for media previews, the mini player, and temporary download status. Decorative blur, refraction, and scene sampling are not part of the app interface.
- **Shape:** Material theme shapes for buttons, fields, sheets, and dialogs. Use restrained rounded corners on media artwork and thumbnails.
- **Color:** use Material color roles and Android 12+ dynamic color when enabled. Preserve recognizable Douyin cyan, Xiaohongshu red, Bilibili blue, and NetEase Music red for platform-specific information.
- **Typography:** Roboto through the Material type scale. Establish hierarchy with size and weight, not decorative shadows or condensed display text.
- **Icons:** Lucide line icons at a consistent 24dp rhythm, with dedicated platform marks where recognition matters.
- **Motion:** keep page transitions and the mini-player expansion tied to user navigation. Use short fades for transient status and respect system animation settings.

## Layout

- Use edge-to-edge layout with status, navigation, display-cutout, and keyboard insets respected.
- Keep the 3-destination navigation bar on compact screens and retain the user's saved destination order.
- Use vertical lists for settings, history, music collections, and results. Separate related rows with spacing or dividers rather than stacked cards.
- Maintain a 48dp minimum interactive area and leave room for system text scaling.
- Give the parser input and its primary action the first visual priority. Show platform recognition directly below the input.

## Accessibility and states

- Controls need clear labels and descriptions, visible disabled states, and accessible selected states.
- Loading, empty, error, and completed download states use concise text and standard progress indicators.
- Light and dark themes use Material color roles. Dynamic color can be turned off from Appearance settings.

## Third-party attribution

Glasmio is licensed under Apache-2.0. Its published `THIRD_PARTY_NOTICES.md` attributes included adaptations from AndroidLiquidGlass, Capsule, Shapes, and other projects. ClipFlow no longer declares those Kyant artifacts directly and no longer contains their copied local renderer files. Those upstream adaptations still arrive inside Glasmio as its notices describe.
