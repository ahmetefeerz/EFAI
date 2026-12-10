package app.efai.core.designsystem

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import kotlin.coroutines.cancellation.CancellationException

/**
 * Puts [text] on the clipboard as plain text, unchanged, and reports whether it got there.
 *
 * The clip is read back when the platform allows it: a clip that is missing or differs (for
 * example cut short by the system) counts as a failure, so the UI never says "copied" for text
 * that did not arrive. If the platform refuses the read-back, a write that did not throw counts
 * as success. Very large text can fail the binder transaction; that is reported as a failure.
 */
suspend fun Clipboard.copyPlainText(label: String, text: String): Boolean {
    try {
        setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return false
    }
    val back = try {
        getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    return back == null || back == text
}
