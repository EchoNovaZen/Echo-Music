package echo.music.iad1tya.utils

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Icon
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream

/**
 * Custom home-screen shortcut with a photo from the gallery and a free name.
 *
 * Honest Android limit: a gallery photo can NEVER become the real launcher
 * icon, and a free-typed name can NEVER become the real launcher label —
 * both are build-time resources inside the signed APK. The only thing
 * Android allows at runtime is a *pinned shortcut*: a second icon on the
 * home screen carrying [Icon.createWithAdaptiveBitmap] and a free
 * [ShortcutInfo.setShortLabel]. The original "Echo Music" launcher icon
 * stays in the app drawer and in Settings > Apps. Preset launcher names
 * (Echo / موسيقى) are the only way to rename the real launcher entry; see
 * [AppIconType.NAME_ECHO] / [AppIconType.NAME_MUSIC] and the
 * `MainActivityName*` aliases in AndroidManifest.xml.
 *
 * The gallery Uri is never kept: its permission is temporary. The cropped
 * photo is decoded, centre-cropped to a square, scaled to 432x432 and saved
 * as a PNG in internal storage ([CUSTOM_ICON_FILE_NAME]), so the shortcut
 * survives the gallery permission expiring.
 */
object CustomLauncherShortcut {
  const val CUSTOM_SHORTCUT_ID = "custom_echo_music_shortcut"
  const val CUSTOM_ICON_FILE_NAME = "custom_icon.png"

  /** Adaptive-icon bitmap size used for [Icon.createWithAdaptiveBitmap]. */
  const val CUSTOM_ICON_SIZE_PX = 432

  /** Launchers usually cut short labels at ~10 characters; warn above this. */
  const val SHORT_LABEL_WARN_LENGTH = 10

  /** Short labels longer than this are truncated before pinning. */
  const val SHORT_LABEL_MAX_LENGTH = 25

  const val DEFAULT_SHORTCUT_NAME = "Echo Music"

  sealed interface PinResult {
    /** This launcher does not support pinned shortcuts at all. */
    data object Unsupported : PinResult

    /** No custom photo has been chosen/saved yet. */
    data object NoIcon : PinResult

    /** The system confirmation dialog was shown; the user still has to accept it. */
    data object Requested : PinResult

    /** The pin request was rejected (e.g. rate-limited by the launcher). */
    data object Failed : PinResult
  }

  fun isPinShortcutSupported(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return false
    return shortcutManager.isRequestPinShortcutSupported
  }

  fun customIconFile(context: Context): File = File(context.filesDir, CUSTOM_ICON_FILE_NAME)

  fun hasCustomIcon(context: Context): Boolean = customIconFile(context).exists()

  fun loadCustomIconBitmap(context: Context): Bitmap? =
    runCatching { BitmapFactory.decodeFile(customIconFile(context).absolutePath) }.getOrNull()

  fun deleteCustomIcon(context: Context): Boolean =
    runCatching { customIconFile(context).delete() }.getOrDefault(false)

  /**
   * Decodes [sourceUri], centre-crops it to a square, scales it to
   * [CUSTOM_ICON_SIZE_PX] and saves it as a PNG in internal storage.
   * Returns the saved file, or null on failure. Runs on the caller's thread;
   * call from Dispatchers.IO.
   */
  fun saveCustomIcon(context: Context, sourceUri: Uri): File? {
    val sampled =
      runCatching {
        // First pass: bounds only, so a huge gallery photo is sampled down
        // instead of being decoded at full size on a weak device.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use {
          BitmapFactory.decodeStream(it, null, bounds)
        }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxSide / sampleSize > 1024) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(sourceUri)?.use {
          BitmapFactory.decodeStream(it, null, options)
        }
      }.getOrNull() ?: return null

    val side = minOf(sampled.width, sampled.height)
    if (side <= 0) {
      sampled.recycle()
      return null
    }
    val square =
      Bitmap.createBitmap(sampled, (sampled.width - side) / 2, (sampled.height - side) / 2, side, side)
    val scaled = Bitmap.createScaledBitmap(square, CUSTOM_ICON_SIZE_PX, CUSTOM_ICON_SIZE_PX, true)
    if (square != sampled) square.recycle()
    if (sampled != scaled) sampled.recycle()

    val outFile = customIconFile(context)
    val saved =
      runCatching {
        FileOutputStream(outFile).use { out ->
          scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
          out.flush()
        }
        scaled.recycle()
        outFile
      }.getOrNull()
    return saved
  }

  /**
   * Pins a home-screen shortcut with the saved custom photo and [name].
   * Returns [PinResult.Requested] when the system dialog was shown — the
   * shortcut only appears after the user accepts it there.
   */
  fun pinShortcut(context: Context, name: String): PinResult {
    if (!isPinShortcutSupported(context)) return PinResult.Unsupported
    val bitmap = loadCustomIconBitmap(context) ?: return PinResult.NoIcon
    val shortcutManager =
      context.getSystemService(ShortcutManager::class.java) ?: return PinResult.Unsupported

    val label = name.trim().ifBlank { DEFAULT_SHORTCUT_NAME }
    val launchIntent =
      context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: Intent(Intent.ACTION_MAIN)
          .addCategory(Intent.CATEGORY_LAUNCHER)
          .setPackage(context.packageName)
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    val shortcut =
      ShortcutInfo.Builder(context, CUSTOM_SHORTCUT_ID)
        .setShortLabel(label.take(SHORT_LABEL_MAX_LENGTH))
        .setLongLabel(label)
        .setIcon(Icon.createWithAdaptiveBitmap(bitmap))
        .setIntent(launchIntent)
        .build()

    val requested =
      runCatching { shortcutManager.requestPinShortcut(shortcut, null) }.getOrDefault(false)
    return if (requested) PinResult.Requested else PinResult.Failed
  }
}
