package com.example.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.edit
import com.example.data.model.AppThemeOption

val LocalAppPalette = staticCompositionLocalOf {
    paletteForTheme(AppThemeOption.PURPLE_CUTE)
}

object AppTheme {
    val palette: AppPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalAppPalette.current
}

object ThemePreferences {
    private const val PREFS_NAME = "para_mari_theme_prefs"
    private const val KEY_THEME = "selected_theme"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): AppThemeOption {
        return AppThemeOption.fromName(prefs(context).getString(KEY_THEME, AppThemeOption.PURPLE_CUTE.name))
    }

    fun save(context: Context, option: AppThemeOption) {
        save(prefs(context), option)
    }

    fun save(prefs: SharedPreferences, option: AppThemeOption) {
        prefs.edit { putString(KEY_THEME, option.name) }
    }
}

@Composable
fun ParaMariTheme(
    themeOption: AppThemeOption = AppThemeOption.PURPLE_CUTE,
    content: @Composable () -> Unit
) {
    val palette = remember(themeOption) { paletteForTheme(themeOption) }
    val colorScheme = remember(palette) {
        if (palette.isDark) {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.bubbleUser,
                onPrimaryContainer = palette.bubbleUserText,
                secondary = palette.secondary,
                onSecondary = palette.onPrimary,
                secondaryContainer = palette.surfaceElevated,
                onSecondaryContainer = palette.textPrimary,
                tertiary = palette.mutedAccent,
                background = palette.background,
                onBackground = palette.textPrimary,
                surface = palette.background,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.border,
                outlineVariant = palette.divider,
                error = palette.danger,
                onError = palette.onPrimary
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.bubbleUser,
                onPrimaryContainer = palette.bubbleUserText,
                secondary = palette.secondary,
                onSecondary = palette.onPrimary,
                secondaryContainer = palette.surfaceElevated,
                onSecondaryContainer = palette.textPrimary,
                tertiary = palette.mutedAccent,
                background = palette.background,
                onBackground = palette.textPrimary,
                surface = palette.background,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.border,
                outlineVariant = palette.divider,
                error = palette.danger,
                onError = palette.onPrimary
            )
        }
    }

    CompositionLocalProvider(LocalAppPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
