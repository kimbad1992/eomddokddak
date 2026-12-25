package dev.glassomui

/**
 * Non-invasive compile shim for GlassomUI v3.5.0 upstream `GlassomComposeKit.kt`,
 * which references `Bitmap` at line 208 (`wallpaper: Bitmap?`) while omitting
 * `import android.graphics.Bitmap`. Keeps all 4 exported kit files 100% unmodified.
 */
typealias Bitmap = android.graphics.Bitmap
