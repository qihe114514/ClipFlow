package com.qihe.clipflow.ui.video

import android.app.Application
import com.qihe.clipflow.ui.parser.PlatformParseViewModel

/** 合并后的视频解析入口：抖音 / 小红书 / B 站共用，按链接自动识别平台。 */
class VideoParseViewModel(application: Application) :
    PlatformParseViewModel(application, platform = null)
