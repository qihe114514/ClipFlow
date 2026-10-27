package com.qihe.clipflow.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.ArrowDown
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ArrowUp
import com.composables.icons.lucide.BadgeCheck
import com.composables.icons.lucide.BookHeart
import com.composables.icons.lucide.Bookmark
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.CheckCheck
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleHelp
import com.composables.icons.lucide.CircleUser
import com.composables.icons.lucide.Clapperboard
import com.composables.icons.lucide.ClipboardPaste
import com.composables.icons.lucide.CodeXml
import com.composables.icons.lucide.Database
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Droplets
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FileDown
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Film
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.Hand
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.History
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Images
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Library
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.ListMusic
import com.composables.icons.lucide.LogOut
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Music
import com.composables.icons.lucide.Music2
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.QrCode
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Repeat
import com.composables.icons.lucide.Repeat1
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Scale
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.Shuffle
import com.composables.icons.lucide.SkipBack
import com.composables.icons.lucide.SkipForward
import com.composables.icons.lucide.SlidersHorizontal
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.Tv
import com.composables.icons.lucide.Upload
import com.composables.icons.lucide.Video
import com.composables.icons.lucide.Volume2
import com.composables.icons.lucide.VolumeX
import com.composables.icons.lucide.X

/**
 * Single semantic icon vocabulary for ClipFlow.
 *
 * The actual glyphs come from Lucide (ISC, https://lucide.dev) so that every
 * surface shares the same 24dp / 2dp-stroke visual rhythm. Screens should
 * reference these names instead of importing icon-pack glyphs directly.
 */
object ClipFlowIcons {
    val Home = Lucide.House
    val Douyin = Lucide.Music2
    val Xiaohongshu = Lucide.BookHeart
    val Bilibili = Lucide.Tv
    val DouyinBrand = BrandIcons.Douyin
    val BilibiliBrand = BrandIcons.Bilibili
    val DouyinLine = BrandIcons.DouyinLine
    val BilibiliLine = BrandIcons.BilibiliLine

    val Back = Lucide.ArrowLeft
    val Close = Lucide.X
    val History = Lucide.History
    val Settings = Lucide.Settings
    val Account = Lucide.CircleUser

    val Paste = Lucide.ClipboardPaste
    val Error = Lucide.CircleAlert
    val Info = Lucide.Info
    val Help = Lucide.CircleHelp
    val Warning = Lucide.TriangleAlert

    val Video = Lucide.Video
    val Image = Lucide.Image
    val Images = Lucide.Images
    val Audio = Lucide.Music2
    val Music = Lucide.Music
    val Film = Lucide.Film
    val Clapperboard = Lucide.Clapperboard

    val Download = Lucide.Download
    val Upload = Lucide.Upload
    val FileDown = Lucide.FileDown
    val FileText = Lucide.FileText
    val FolderOpen = Lucide.FolderOpen

    val Check = Lucide.Check
    val CheckAll = Lucide.CheckCheck
    val Delete = Lucide.Trash2

    val ChevronRight = Lucide.ChevronRight
    val ChevronUp = Lucide.ChevronUp
    val ChevronDown = Lucide.ChevronDown
    val ArrowUp = Lucide.ArrowUp
    val ArrowDown = Lucide.ArrowDown

    val Palette = Lucide.Palette
    val Sparkles = Lucide.Sparkles
    val Badge = Lucide.BadgeCheck
    val Sliders = Lucide.SlidersHorizontal
    val Restore = Lucide.RotateCcw
    val Refresh = Lucide.RefreshCw

    val Favorite = Lucide.Heart
    val Comment = Lucide.MessageCircle
    val Bookmark = Lucide.Bookmark
    val Share = Lucide.Share2
    val ExternalLink = Lucide.ExternalLink

    val Code = Lucide.CodeXml
    val Scale = Lucide.Scale
    val Library = Lucide.Library
    val Database = Lucide.Database
    val Security = Lucide.ShieldCheck

    val Play = Lucide.Play
    val Pause = Lucide.Pause
    val Replay = Lucide.RotateCcw
    val VolumeOn = Lucide.Volume2
    val VolumeOff = Lucide.VolumeX
    val Expand = Lucide.Maximize

    // 播放器控制（与 Apple Music 的控制条语义一致）
    val Previous = Lucide.SkipBack
    val Next = Lucide.SkipForward
    val Shuffle = Lucide.Shuffle
    val RepeatAll = Lucide.Repeat
    val RepeatOne = Lucide.Repeat1

    val Message = Lucide.MessageSquare
    val QrCode = Lucide.QrCode
    val Hand = Lucide.Hand
    val WaterDrop = Lucide.Droplets

    val Plus = Lucide.Plus
    val Logout = Lucide.LogOut
    /** 底栏「音乐解析」用歌单图标，和「视频解析」的抖音图标区分开。 */
    val Playlist = Lucide.ListMusic
}
