package com.qihe.clipflow.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.core.glasmioTypography
import io.github.neoruaa.glasmio.core.GlasmioTheme as GlasmioDesignTheme

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

fun resolveDarkTheme(mode: ThemeMode, systemDarkTheme: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDarkTheme
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@androidx.annotation.ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
fun shouldUseDynamicColor(dynamicColor: Boolean, sdkInt: Int): Boolean =
    dynamicColor && sdkInt >= Build.VERSION_CODES.S

private val LightColorScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF102B49),
    secondary = Color(0xFF5D6470),
    onSecondary = Color.White,
    surface = Color(0xFFF7F7F8),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE9E9EB),
    onSurfaceVariant = Color(0xFF626268),
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF1B1B1F),
    outline = Color(0xFF8E8E93),
    outlineVariant = Color(0xFFD1D1D6),
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandBlueDark,
    onPrimary = Color(0xFF092340),
    primaryContainer = Color(0xFF173D67),
    onPrimaryContainer = Color(0xFFDCEBFF),
    secondary = Color(0xFFB5B5BC),
    onSecondary = Color(0xFF26262A),
    surface = Color(0xFF242428),
    onSurface = Color(0xFFF4F4F6),
    surfaceVariant = Color(0xFF343438),
    onSurfaceVariant = Color(0xFFC3C3C9),
    background = Color(0xFF111114),
    onBackground = Color(0xFFF4F4F6),
    outline = Color(0xFF8E8E93),
    outlineVariant = Color(0xFF48484C),
)

@Composable
fun ClipFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val colorScheme: ColorScheme = when {
        !dynamicColor -> baseScheme
        shouldUseDynamicColor(true, Build.VERSION.SDK_INT) -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> baseScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    GlasmioDesignTheme(
        isDark = darkTheme,
        colorScheme = colorScheme,
        typography = glasmioTypography(),
        colors = defaultGlassColors(isDark = darkTheme, accent = colorScheme.primary),
        appearance = GlassAppearance(adaptiveColorScheme = false),
        content = content,
    )
}
