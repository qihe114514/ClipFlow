# ClipFlow

> 视频无水印解析 + 网易云音乐解析 + Apple Music 风格播放器

复制任意链接粘贴到 ClipFlow：抖音 / 小红书 / B 站自动识别平台，网易云歌曲、歌单、专辑可批量下载并自动封装封面与逐字歌词。界面基于 Jetpack Compose 与液态玻璃效果构建，支持壁纸动态取色、底栏拖动排序和 Android 预测性返回。

<p align="center">
  <img src="https://img.shields.io/badge/version-4.7.0-6B9DFC" alt="版本 4.7.0" />
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84" alt="Android 10+" />
  <img src="https://img.shields.io/badge/license-GPLv3-blue" alt="GPLv3" />
</p>

<p align="center">
  <img src="screenshots/home.jpg" width="46%" alt="ClipFlow 首页" />
  <img src="screenshots/douyin.jpg" width="46%" alt="抖音解析" />
</p>
<p align="center">
  <img src="screenshots/xiaohongshu.jpg" width="46%" alt="小红书解析" />
  <img src="screenshots/bilibili.jpg" width="46%" alt="B 站解析" />
</p>
<p align="center">
  <img src="screenshots/personalization.jpg" width="46%" alt="壁纸与玻璃效果" />
  <img src="screenshots/settings.jpg" width="46%" alt="设置" />
</p>
<p align="center">
  <img src="screenshots/history.jpg" width="46%" alt="解析历史" />
</p>

<p align="center"><sub>截图以 1272×2772 / 450dpi 的 1.5K 屏幕参数拍摄，仓库内缩放为 1000px 宽；首页“核心特性”为横向滑动卡片，截图中的底栏顺序是拖动排序后的示例，默认顺序为“主页 / 抖音 / 小红书 / B 站”。</sub></p>

## 下载

[下载最新版 APK](https://github.com/qihe114514/ClipFlow/releases/latest) · [查看所有版本](https://github.com/qihe114514/ClipFlow/releases)

当前构建：**v4.7.0**（versionCode **120**）· 最低支持：**Android 10（API 29）** · 目标 SDK：**API 37**

Releases 页面上的可下载版本以实际发布记录为准；README 与 `RELEASE_NOTES_v*.md` 描述的是仓库当前构建。

## 功能

### 视频解析（合并入口）

顶栏下的「视频解析」页只有一个粘贴框：抖音、小红书、B 站的链接会被自动识别并交给对应解析器，无需事先切换平台。输入框下方会实时提示「已识别为 XX 链接」，无法识别时给出明确提示。

| 平台 | 支持内容 | 说明 |
| --- | --- | --- |
| 抖音 | 视频、图集、实况照片、音乐 | 主线路解析出的主链接标记为“原画”，实际清晰度取决于平台返回的资源；线路 2 为低清备选 |
| 小红书 | 图文笔记、视频 | 主链接通常无水印；部分作品会额外提供带水印的备用链接；按项下载 |
| B 站 | 普通视频、短链、多分 P | 扫码登录后按当前账号权限列出可用清晰度；DASH 音视频自动合成 MP4 |

“原画”是主链接的标记，不代表应用做了画质增强；首页卡片写作“原画品质下载”，指的也是优先使用主链接的原画资源。最终能否得到 4K，取决于原视频本身和平台返回的资源；普通清晰度的视频不会因为下载工具而变成 4K。

### 音乐解析

- **三种输入**：歌名 / 歌手搜索，粘贴网易云歌曲、歌单、专辑链接，或直接输入歌曲 id；`163cn.tv` 分享短链会自动跟随跳转。
- **批量下载**：歌单和专辑支持全选、加入播放队列、一键下载全部，界面显示整批进度、当前曲目、速度与失败数。
- **元数据封装**：下载完成后写入 ID3v2.3 标签（标题、艺术家、专辑、封面、歌词）。封面 MIME 按图片魔数判断而不是按 URL 后缀，避免网易云返回 PNG 而标签写成 JPEG 导致封面不显示；同时在音频同目录写同名 `.lrc`，并向系统媒体库写入标题与艺术家。
- **逐字歌词**：三级回退——AMLL TTML 词库（CC0 数据）→ 网易云 klyric（YRC 逐字）→ 普通 LRC 并合并翻译 / 音译。边车 `.lrc` 输出逐字内联时间戳（每字前一个时间戳）；写进音频 USLT 标签的是纯行级 LRC，因为不少播放器会把 `<...>` 逐字标签当成歌词文字显示。
- **音源说明**：接口提供网易云标准音质（约 128K），不提供无损；无版权曲目会被网易云 302 到 404，应用会提前识别并提示「这首歌暂无可用音源」。

### 应用内播放器

- 全屏播放器仿 Apple Music：封面高斯模糊铺底、点击封面切换全屏纯歌词、可拖动进度条、随机 / 上一首 / 播放暂停 / 下一首 / 循环（关 / 列表 / 单曲）。
- 逐字歌词使用官方 AMLL Core 0.6.0 本地渲染，新安装默认开启歌词模糊并使用 24 号字，按播放帧同步逐字时间轴，支持翻译、音译和背景和声；可在播放器设置中调整外观、动画及封面模糊 / AMLL 流体背景。
- 迷你播放器支持跟随手指展开，快速短上滑按速度惯性展开；液态玻璃与封面共用同一展开进度，播放页内容随玻璃轮廓揭示。
- 全局迷你播放条常驻底栏上方，任意页面都能暂停、继续或进入播放器；系统返回键先收起播放器。
- 播放器接管音频焦点，来电或其他应用播放时自动让出。

### 下载与保存

- 按清晰度和内容类型选择下载项，图集按图片逐项下载。
- 抖音实况照片会分别保存视频和图片文件（两张独立文件，不生成系统 Live Photo 配对），并归入系统相册。
- 下载由应用进程执行，前台服务负责保活和进度通知；支持取消与完成后直接打开；应用被系统终止时，未完成的下载可能中断。
- 视频、图片、音乐分别保存，可在设置中为三类内容指定不同目录。
- 已保存的下载项会显示完成状态；重新解析不会把旧任务的完成状态带进新结果。

### 界面与个性化

- **液态玻璃**：顶栏、底栏、卡片、弹窗和下载面板使用 Kyant Backdrop 的模糊、折射与高光效果。
- **连续圆角**：卡片、输入框、缩略图、弹窗和分组容器统一使用 G2 / squircle 连续曲率圆角。
- **图标体系**：界面操作图标使用 Lucide 线性图标，保持 24dp / 2dp 描边节奏；底栏的抖音、B 站图标使用同粗细的线性品牌图形，首页与历史卡片使用实心品牌标识。
- **壁纸**：可选择自定义图片，调整透明度与对比度；关闭壁纸时卡片切换为不依赖背景采样的实体表面，并使用实线边框提升对比度。
- **动态取色**：壁纸可见时从当前壁纸提取主题色；关闭壁纸后，Android 12+ 使用系统 Monet 取色，Android 10 / 11 回退到内置品牌色。
- **外观模式**：跟随系统、浅色、深色。
- **页面设置**：可选择启动页；底栏图标支持长按拖动排序，并保留无障碍左移 / 右移操作。
- **预测性返回**：Android 14+ 上，设置、历史、关于等二级页面会跟随返回手势实时过渡，取消手势自动回弹。

### 解析历史

- 每次成功解析都会自动写入本地历史，按日期分组。
- 支持搜索，点击记录可重新打开对应解析结果。
- 历史与设置只保存在本机，不会同步到服务器。

## 使用方法

1. 在抖音、小红书或 B 站中分享作品，选择“复制链接”。
2. 打开 ClipFlow，进入对应平台，点击输入框旁的粘贴按钮，再点击“开始解析”。
3. 选择需要的清晰度或图片，点击下载；完成后可从通知、相册或文件管理器打开。

B 站需要更高清晰度时，先在 B 站页面右上角扫码或使用手机号 / 短信登录。登录会话保存在本机 Keystore 加密存储中，只用于请求当前账号有权访问的资源。

## 默认保存位置

| 内容 | 位置 |
| --- | --- |
| 视频 | `Movies/ClipFlow` |
| 图片 | `Pictures/ClipFlow` |
| 音乐 | `Music/ClipFlow` |

可以在“设置 → 保存路径”中分别修改，或使用右侧按钮恢复默认目录。

## 常见问题

**标注“原画”但清晰度一般？** “原画”表示解析结果指向主链接，并不代表应用进行了超分或码率提升。清晰度由原视频和平台返回的资源决定。

**解析失败怎么办？** 重新复制分享链接，确认网络正常后再试。已删除、仅好友可见、地区受限或临时下架的内容可能无法解析。

**线路 2 是什么？** 抖音的备用解析线路，稳定性更好但通常只提供较低清晰度。切换线路后，已有链接会自动重新解析。

**B 站为什么清晰度不全？** 清晰度由账号权限和视频本身决定。登录后应用会按当前账号能访问的范围列出选项，不绕过付费、地区或会员限制。

**覆盖安装提示签名不一致？** 正式版本使用固定发布证书签名。请从 Releases 页面下载同一来源的 APK；自行构建的版本需要先卸载再用自己的签名安装。

**登录安全吗？** B 站会话保存在本机 Keystore 加密存储中。退出登录会清除本地会话和 WebView Cookie；会话失效时清除本地登录会话，需要重新扫码。

**应用会读剪贴板吗？** 只在你点击粘贴按钮时读取一次剪贴板文本，不会在后台监听，也不会把剪贴板内容上传到 ClipFlow 自有服务。

## 隐私与权限

- 需要网络、网络状态 / Wi-Fi 状态、通知、前台服务与安装未知应用权限；视频、图片和音乐通过 MediaStore / SAF 写入，不需要额外的存储运行时权限。
- 为兼容部分平台的资源 CDN，应用允许明文 HTTP 流量；解析与下载请求请只在可信网络中使用。
- 粘贴的作品链接会发送给第三方解析接口（`api.bugpk.com`、`api-new.ifphp.com`、`douyin.wtf`）；B 站登录与解析请求会发送到 B 站官方接口（`api.bilibili.com`、`passport.bilibili.com`）。
- 解析历史和应用设置保存在本机；下载任务状态只在当前会话内保留，下载文件写入你选择的目录。
- 应用内统计 SDK 在用户同意隐私政策后才初始化；在“关于 → 隐私”中撤回同意会停止后续采集。
- 请只下载自己有权保存和使用的内容，并遵守相关平台的服务条款与版权规定。

## 技术栈

| 类别 | 技术 |
| --- | --- |
| 语言 | Kotlin |
| UI | Jetpack Compose + Material 3 |
| 架构 | MVVM（ViewModel + StateFlow） |
| 导航 | Navigation Compose 2.8.9 |
| 网络 | Retrofit 2 + OkHttp 4 + Gson |
| 图片 | Coil |
| 本地数据 | Room、DataStore |
| 播放与合成 | Media3（ExoPlayer）、Android MediaMuxer |
| 视觉 | Kyant Backdrop、连续曲率圆角、Lucide 图标 |
| 最低 / 目标 SDK | Android 10（29）/ API 37 |
| 构建 | JDK 21 + Android Gradle Plugin，KSP |

## 构建

需要 JDK 21 与 Android SDK 37：

```bash
./gradlew assembleDebug
```

发布构建需要在 `signing/clipflow-release.keystore` 放置签名文件（不入库）。缺少该文件时，构建会回退到 `~/.android/debug.keystore` 的调试签名，生成的 APK 不能用于正式发布：

```bash
./gradlew assembleRelease
```

生成的 APK 位于 `app/build/outputs/apk/release/`。项目路径包含非 ASCII 字符时，`gradle.properties` 中的 `android.overridePathCheck=true` 必须保留。

## 开源信息

- GitHub：[qihe114514/ClipFlow](https://github.com/qihe114514/ClipFlow)
- 许可证：GNU General Public License v3.0（GPLv3），完整协议见 [LICENSE](LICENSE)。
- 第三方组件：Jetpack Compose、AndroidX、Navigation Compose、Room、DataStore、Media3、Retrofit、OkHttp、Gson、Coil、Kyant Backdrop、Accompanist、Lucide（ISC）和友盟 SDK 等，分别遵循各自项目的许可证与使用条款。
- 更新日志见 [CHANGELOG.md](CHANGELOG.md)，各版本说明见根目录的 `RELEASE_NOTES_v*.md`。

ClipFlow 按现状提供，不保证第三方平台接口、资源链接或登录服务持续可用。平台规则、版权归属和内容访问权限由相应平台及权利人决定。
