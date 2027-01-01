package org.fossify.filemanager.activities

import android.net.Uri
import android.os.Bundle
import org.fossify.commons.dialogs.FilePickerDialog
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getFilenameFromUri
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getRealPathFromURI
import org.fossify.commons.extensions.internalStoragePath
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.filemanager.R
import org.fossify.filemanager.adapters.DecompressItemsAdapter
import org.fossify.filemanager.databinding.ActivityDecompressBinding
import org.fossify.filemanager.extensions.config
import org.fossify.filemanager.extensions.openPath
import org.fossify.filemanager.extensions.showArchiveError
import org.fossify.filemanager.helpers.ArchiveExtractor
import org.fossify.filemanager.helpers.ArchiveItem
import org.fossify.filemanager.helpers.ArchiveLoader
import org.fossify.filemanager.helpers.ArchivePreview
import org.fossify.filemanager.helpers.ArchiveReader
import org.fossify.filemanager.helpers.ArchiveSelection
import org.fossify.filemanager.helpers.ArchiveTree
import org.fossify.filemanager.models.ListItem
import java.io.File

class DecompressActivity : SimpleActivity() {
    companion object {
        private const val PASSWORD = "password"
        private const val CURRENT_PATH = "current_path"
    }

    private val binding by viewBinding(ActivityDecompressBinding::inflate)
    private val preview by lazy { ArchivePreview(this) }
    private lateinit var uri: Uri
    private lateinit var reader: ArchiveReader
    private var items: List<ArchiveItem> = emptyList()
    private var tree = ArchiveTree(emptyList())
    private var currentPath = ""
    private var password: String? = null
    private var isBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupOptionsMenu()
        binding.apply {
            setupEdgeToEdge(padBottomSystem = listOf(decompressList))
            setupMaterialScrollListener(binding.decompressList, binding.decompressAppbar)
        }

        val source = intent.data
        if (source == null) {
            toast(R.string.unknown_error_occurred)
            finish()
            return
        }

        uri = source
        password = savedInstanceState?.getString(PASSWORD, null)
        currentPath = savedInstanceState?.getString(CURRENT_PATH).orEmpty()

        val filename = getRealPathFromURI(uri)?.getFilenameFromPath() ?: getFilenameFromUri(uri)
        binding.decompressToolbar.title = filename
        reader = ArchiveReader(filename) { contentResolver.openInputStream(uri) }
        ensureBackgroundThread { preview.removeOld() }
        loadItems()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.decompressAppbar, NavigationIcon.Arrow)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PASSWORD, password)
        outState.putString(CURRENT_PATH, currentPath)
    }

    private fun setupOptionsMenu() {
        binding.decompressToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.decompress -> extract(null)
                else -> return@setOnMenuItemClickListener false
            }
            return@setOnMenuItemClickListener true
        }
    }

    override fun onBackPressedCompat(): Boolean {
        return if (currentPath.isEmpty()) {
            false
        } else {
            showFolder(if (currentPath.contains("/")) currentPath.getParentPath() else "")
            true
        }
    }

    private fun setBusy(busy: Boolean) {
        isBusy = busy
        binding.progressIndicator.apply { if (busy) show() else hide() }
    }

    private fun loadItems() {
        setBusy(true)
        ArchiveLoader(
            activity = this,
            reader = reader,
            onCancelled = { finish() },
            onFailed = { readSoFar -> showItems(readSoFar) },
            onLoaded = { items, password ->
                this.password = password
                showItems(items)
            }
        ).load(password)
    }

    private fun showItems(items: List<ArchiveItem>) {
        setBusy(false)
        this.items = items
        tree = ArchiveTree(items)
        showFolder(currentPath)
    }

    private fun showFolder(path: String) {
        currentPath = path
        val listItems = tree.children(path).map {
            ListItem(
                mPath = it.path,
                mName = it.path.getFilenameFromPath(),
                mIsDirectory = it.isDirectory,
                mChildren = 0,
                mSize = 0L,
                mModified = it.modified,
                isSectionTitle = false,
                isGridTypeDivider = false
            )
        }
        binding.decompressList.adapter = DecompressItemsAdapter(
            activity = this,
            listItems = listItems,
            recyclerView = binding.decompressList,
            onExtract = { paths -> extract(ArchiveSelection(path, paths)) }
        ) {
            val item = it as ListItem
            if (item.isDirectory) showFolder(item.path) else openFile(item.path)
        }
    }

    /** Extract the given selection, or the whole archive when there is none. */
    private fun extract(selection: ArchiveSelection?) {
        if (isBusy || items.isEmpty()) return
        val archivePath = getRealPathFromURI(uri)?.takeUnless { it.startsWith(cacheDir.path) }
        FilePickerDialog(
            activity = this,
            currPath = archivePath ?: internalStoragePath,
            pickFile = false,
            showHidden = config.showHidden,
            showFAB = true,
            canAddShowHiddenButton = true,
            showFavoritesButton = true
        ) { destination ->
            handleSAFDialog(destination) {
                if (it && !isBusy) extractTo(destination, selection)
            }
        }
    }

    private fun extractTo(destination: String, selection: ArchiveSelection?) {
        ArchiveExtractor(this, reader, password).extract(
            items = items,
            parent = File(destination),
            selection = selection,
            onStarted = { setBusy(true) },
            onFinished = { success ->
                setBusy(false)
                if (success) {
                    toast(R.string.decompression_successful)
                    if (selection == null) finish()
                }
            }
        )
    }

    private fun openFile(path: String) {
        if (isBusy) return
        setBusy(true)
        ensureBackgroundThread {
            val result = runCatching { preview.extract(reader, password, path) }
            runOnUiThread {
                setBusy(false)
                result.onSuccess { openPath(it.path, false) }.onFailure { showArchiveError(it) }
            }
        }
    }
}
