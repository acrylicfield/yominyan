package io.github.kraxen72.yominyan.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.kraxen72.yominyan.settings.Settings
import io.github.kraxen72.yominyan.settings.ThemeMode

/** Material 3 Expressive with colors from the wallpaper, or Yominyan's own where that is off or unsupported. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun YominyanTheme(settings: Settings = Settings(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = settings.theme.isDark()
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = when {
        dynamic -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> if (dark) darkColors else lightColors
    }
    MaterialExpressiveTheme(colorScheme = colorScheme, content = content)
}

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}
