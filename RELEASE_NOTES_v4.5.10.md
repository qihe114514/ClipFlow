# ClipFlow v4.5.10

## 紧急修复：打开即闪退（原生崩溃）

v4.5.9 在 OnePlus PLK110 / Android 17 上 100% 必现：冷启动约 1 秒后进程被
`SIGSEGV` 杀死，没有 Java 异常，重启无效。

### 根因

不是驱动、不是 Vulkan，也不是页面布局，而是**图层自引用**：

v4.5.3 为了修复「预测性返回预览时底栏消失」，把悬浮底栏移进了
`contentLayerBackdrop(sceneBackdrop)` 的录制子树（z 序低于 NavHost，交给二级页遮挡）。
但底栏自己的玻璃效果仍然写的是 `backdrop = sceneBackdrop`。

`layerBackdrop` 在绘制子树时，会把内容录进一个 `GraphicsLayer`；底栏在这个被录制的
子树里，又去绘制同一个图层来采样「背后」——即录制 A 的过程中把 A 画进 A。
RenderNode 于是出现自引用环，hwui 的 `RenderNode::prepareTreeImpl` 无限自我递归，
256 层后打穿 RenderThread 的 8MB 栈，在 `LinearAllocator::allocImpl` 写栈时触发
`SIGSEGV / SEGV_ACCERR`。

线上 tombstone 与这个判断完全吻合：512 帧里 `prepareTreeImpl` 与它的 lambda
两两重复、崩溃发生在首帧 `performDraw`、`Process uptime: 1s`、
换成 `debug.hwui.renderer=skiagl` 依然崩（排除 RHI 层）。

同一隐患也存在于全局下载药丸：它同样在录制子树里采样 `sceneBackdrop`，
只是 `AnimatedVisibility` 不可见时不绘制，所以下载时才可能触发。

### 修复

把「主页面内容」单独录一层 `pageBackdrop`（只含 `MainPager`，不含任何悬浮控件）。
底栏与下载药丸改为采样 `floatingBackdrop = combined(壁纸层, pageBackdrop)` ——
这恰好就是它们在视觉上覆盖的内容，且永远画不到自己。

玻璃观感（模糊、折射、亮度自适应、壁纸透出）与修复前一致：底栏看到的仍是
壁纸 + 页面内容，只是不再包含它自己。

### 顺手补的防线

`BottomBarSourceGuardTest` 新增两条结构性断言：
- 底栏的 `backdrop` 参数必须是 `floatingBackdrop`；
- 下载药丸外层的 `LocalLiquidBackdrop` 必须 provide `floatingBackdrop`。

两条都实测过有效性：把实现改回 `sceneBackdrop` 后对应测试立刻失败，改回后通过。
药丸那条尤其重要——它默认不可见，接回旧图层不会在启动时崩，而是要等用户
真正下载、药丸首次绘制时才崩，排查成本高得多。

## 变更

- 修复首帧原生崩溃（图层自引用导致的 RenderThread 栈溢出）
- 修复下载药丸同源的潜在崩溃
- 新增图层自引用回归防线测试

版本：4.5.10 (versionCode 116)
