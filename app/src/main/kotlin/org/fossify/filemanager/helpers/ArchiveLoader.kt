package org.fossify.filemanager.helpers

import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.dialogs.EnterPasswordDialog
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.filemanager.R
import org.fossify.filemanager.extensions.showArchiveError

/** Reads the list of entries, asking for the password until it is right. Calls back on the main thread. */
class ArchiveLoader(
    private val activity: BaseSimpleActivity,
    private val reader: ArchiveReader,
    private val onCancelled: () -> Unit = {},
    private val onFailed: (readSoFar: List<ArchiveItem>) -> Unit,
    private val onLoaded: (items: List<ArchiveItem>, password: String?) -> Unit
) {
    private var passwordDialog: EnterPasswordDialog? = null

    // A damaged or hostile archive can make a parser fail in any way. That must not close the app.
    @Suppress("TooGenericExceptionCaught")
    fun load(password: String? = null) = ensureBackgroundThread {
        val items = ArrayList<ArchiveItem>()
        try {
            reader.forEach(password) { item, _ -> items.add(item) }
            onMainThread {
                closePasswordDialog()
                onLoaded(items, password)
            }
        } catch (_: ArchivePasswordException) {
            onMainThread { askForPassword() }
        } catch (exception: Exception) {
            onMainThread {
                closePasswordDialog()
                activity.showArchiveError(exception)
                onFailed(items)
            }
        }
    }

    private fun onMainThread(action: () -> Unit) = activity.runOnUiThread {
        if (!activity.isFinishing && !activity.isDestroyed) action()
    }

    private fun askForPassword() {
        passwordDialog?.let {
            activity.toast(R.string.invalid_password)
            it.clearPassword()
            return
        }
        passwordDialog = EnterPasswordDialog(
            activity = activity,
            callback = { load(it) },
            cancelCallback = onCancelled
        )
    }

    private fun closePasswordDialog() {
        passwordDialog?.dismiss(notify = false)
        passwordDialog = null
    }
}
