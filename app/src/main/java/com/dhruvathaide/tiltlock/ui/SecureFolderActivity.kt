package com.dhruvathaide.tiltlock.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.AccessLogRepository
import com.dhruvathaide.tiltlock.data.SecureFile
import com.dhruvathaide.tiltlock.data.SecureFileRepository
import com.dhruvathaide.tiltlock.security.UnlockSession
import com.dhruvathaide.tiltlock.utils.addItemAnimations
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

private const val STATE_EXPORT_PATH: String = "export_path"
private const val STATE_EXPORT_NAME: String = "export_name"
private const val STATE_PICKED_IMPORTS: String = "picked_imports"
private const val STATE_PICKED_DESTINATION: String = "picked_destination"
private const val FAILED_ATTEMPTS_MS: Int = 10_000

/** The vault file chosen for export. */
private data class ExportSource(val path: String, val name: String)

class SecureFolderActivity : AppCompatActivity() {

    private lateinit var viewModel: SecureFolderViewModel
    private lateinit var adapter: SecureFileAdapter
    private lateinit var emptyState: View
    private lateinit var recyclerView: RecyclerView
    private var isGridView = true // Default to Grid
    private lateinit var prefs: android.content.SharedPreferences
    private var eventsJob: Job? = null
    private var openingFile: Job? = null

    /** Thumbnails decrypt files, so their work is cancelled while the screen is away. */
    private val thumbnailScope: CoroutineScope = MainScope()
    private var thumbnailsCancelled: Boolean = false

    // A picker sits above this screen, so anyone who reopens the app can finish choosing in
    // it. What it returns is only acted on once the vault is unlocked, and it is part of the
    // saved state because the picker may outlive this activity.
    private var exportSource: ExportSource? = null
    private var pickedImports: List<Uri> = emptyList()
    private var pickedDestination: Uri? = null
    private var exportDialog: AlertDialog? = null
    private var namesDialog: AlertDialog? = null
    private var fileDialogs: List<AlertDialog> = emptyList()

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickedImports += uri
    }

    private val exportLauncher = registerForActivityResult(CreateTypedDocument()) { destination ->
        pickedDestination = destination
        if (destination == null) exportSource = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated screen has already taken the intent's file, and saved it if pending.
        if (savedInstanceState == null) takeImport(intent) else restorePickerState(savedInstanceState)
        window.blockScreenshots()
        setContentViewEdgeToEdge(R.layout.activity_secure_folder)

        prefs = getSharedPreferences("secure_prefs", MODE_PRIVATE)
        isGridView = prefs.getBoolean("is_grid_view", true)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        toolbar.inflateMenu(R.menu.menu_secure_folder)
        // The menu is written for grid view, so match it to the saved mode.
        updateToggleIcon(toolbar.menu.findItem(R.id.action_toggle_view))
        toolbar.setOnMenuItemClickListener { handleMenu(it) }

        emptyState = findViewById(R.id.emptyState)
        setupRecyclerView()

        findViewById<FloatingActionButton>(R.id.fabAdd).setOnClickListener { pickFileToImport() }
        findViewById<View>(R.id.btnImportFirst).setOnClickListener { pickFileToImport() }

        // The view model outlives this activity, so it must not hold on to it.
        val repo = SecureFileRepository(applicationContext)
        val factory = SecureFolderViewModelFactory(repo)
        viewModel = ViewModelProvider(this, factory)[SecureFolderViewModel::class.java]

        viewModel.files.observe(this) { files ->
            adapter.submitList(files)
            emptyState.isVisible = files.isEmpty()
        }

        val progress = findViewById<View>(R.id.progress)
        viewModel.isBusy.observe(this) { busy -> progress.isVisible = busy }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeImport(intent)
    }

    /** A file picked from the widget, imported like any other once unlocked. */
    private fun takeImport(intent: Intent) {
        if (intent.action != ACTION_IMPORT) return
        intent.data?.let { pickedImports += it }
    }

    private fun pickFileToImport() {
        importLauncher.launch(arrayOf("*/*"))
        UnlockSession.lock()
    }

    override fun onResume() {
        super.onResume()
        // Back from a viewer, its plaintext copy is no longer needed. Skip while one is
        // still being written.
        if (openingFile?.isActive != true) viewModel.removeViewingCopies()
        // Results and errors wait until the screen is unlocked before they are shown.
        if (enforceUnlocked()) {
            eventsJob = lifecycleScope.launch { viewModel.events.collect(::showEvent) }
            viewModel.loadFilesIfNeeded()
            handlePickerResults()
            reportFailedAttempts()
            reloadCancelledThumbnails()
        }
    }

    private fun reloadCancelledThumbnails() {
        if (!thumbnailsCancelled) return
        thumbnailsCancelled = false
        adapter.reloadThumbnails()
    }

    private fun reportFailedAttempts() {
        val failures = AccessLogRepository(this).takeUnseenFailures()
        if (failures == 0) return
        val fab = findViewById<View>(R.id.fabAdd)
        val text = resources.getQuantityString(R.plurals.msg_failed_attempts, failures, failures)
        // The bar places itself above the button, which needs the button's final position.
        fab.doOnLayout { showAboveButton(fab, text) }
    }

    private fun showAboveButton(fab: View, text: String) {
        Snackbar.make(fab, text, FAILED_ATTEMPTS_MS)
            .setAnchorView(fab)
            .setBackgroundTint(ContextCompat.getColor(this, R.color.surface_elevated))
            .setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            .setActionTextColor(ContextCompat.getColor(this, R.color.neon_cyan))
            .setAction(R.string.action_view) {
                startActivity(Intent(this, BreakInLogActivity::class.java))
            }
            .show()
    }

    private fun handlePickerResults() {
        pickedImports.forEach(viewModel::importFile)
        pickedImports = emptyList()
        val destination = pickedDestination ?: return
        val source = checkNotNull(exportSource) { "No file was chosen for export to $destination" }
        // It may still be up from before the screen was left.
        if (exportDialog?.isShowing != true) exportDialog = confirmExport(source, destination)
    }

    // Whoever unlocked may not be who chose the destination, so say what is about to happen.
    // The choice stays pending until it is answered, so a recreated screen asks again.
    private fun confirmExport(source: ExportSource, destination: Uri): AlertDialog =
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_export_title)
            .setMessage(getString(R.string.dialog_export_message, source.name))
            .setPositiveButton(R.string.action_export) { _, _ ->
                if (enforceUnlocked()) {
                    forgetExportChoice()
                    viewModel.exportFile(File(source.path), destination)
                }
            }
            .setNegativeButton(R.string.action_cancel) { _, _ -> abandonExport(destination) }
            .setOnCancelListener { abandonExport(destination) }
            .showSecurely()

    private fun abandonExport(destination: Uri) {
        forgetExportChoice()
        viewModel.discardExportDestination(destination)
    }

    private fun forgetExportChoice() {
        pickedDestination = null
        exportSource = null
    }

    override fun onDestroy() {
        dismissDialogs()
        thumbnailScope.cancel()
        super.onDestroy()
    }

    override fun onPause() {
        eventsJob?.cancel()
        super.onPause()
    }

    override fun onStop() {
        // Leaving the app locks it, so a copy still being decrypted must not be finished.
        if (!isChangingConfigurations) openingFile?.cancel()
        thumbnailScope.coroutineContext.cancelChildren()
        thumbnailsCancelled = true
        super.onStop()
        // Dialogs are windows of their own, which hiding the content does not cover.
        if (!UnlockSession.isUnlocked) dismissDialogs()
    }

    // Dismissing does not count as cancelling, so a pending export is asked about again.
    private fun dismissDialogs() {
        (fileDialogs + listOfNotNull(exportDialog, namesDialog)).forEach(AlertDialog::dismiss)
        fileDialogs = emptyList()
    }

    private fun showEvent(event: VaultEvent) {
        when (event) {
            VaultEvent.NamesUnreadable -> offerListWithoutNames()
            is VaultEvent.Message -> Toast.makeText(this, event.textId, Toast.LENGTH_LONG).show()
            is VaultEvent.OfferDeleteOriginal -> offerToDeleteOriginal(event)
        }
    }

    private fun offerToDeleteOriginal(offer: VaultEvent.OfferDeleteOriginal) {
        fileDialogs += MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_original_title)
            .setMessage(getString(R.string.dialog_original_message, offer.name))
            .setPositiveButton(R.string.action_delete_original) { _, _ ->
                if (enforceUnlocked()) viewModel.deleteOriginal(offer.original)
            }
            .setNegativeButton(R.string.action_keep_original, null)
            .showSecurely()
    }

    private fun offerListWithoutNames() {
        // Listing is retried on return, which can report this while it is still being asked.
        if (namesDialog?.isShowing == true) return
        namesDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_names_title)
            .setMessage(R.string.dialog_names_message)
            .setPositiveButton(R.string.action_continue_without_names) { _, _ ->
                if (enforceUnlocked()) viewModel.continueWithoutNames()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSecurely()
    }

    private fun setupRecyclerView() {
        recyclerView = findViewById(R.id.recyclerView)
        adapter = SecureFileAdapter(
            scope = thumbnailScope,
            loadThumbnail = { file, targetPx -> viewModel.thumbnail(file, targetPx) },
            onItemClick = { file -> openFile(file) },
            onMoreClick = { file, anchor -> showFileMenu(file, anchor) }
        )
        updateLayoutManager()
        recyclerView.adapter = adapter
        recyclerView.addItemAnimations()
    }
    
    private fun showFileMenu(file: SecureFile, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.inflate(R.menu.menu_file_item)
        popup.setOnMenuItemClickListener { item ->
            if (!enforceUnlocked()) return@setOnMenuItemClickListener true
            when (item.itemId) {
                R.id.action_export -> {
                    exportTo(file)
                    true
                }
                R.id.action_delete -> {
                    confirmDelete(file)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun exportTo(file: SecureFile) {
        exportSource = ExportSource(file.file.path, file.name)
        exportLauncher.launch(file.name)
        UnlockSession.lock()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        exportSource?.let {
            outState.putString(STATE_EXPORT_PATH, it.path)
            outState.putString(STATE_EXPORT_NAME, it.name)
        }
        outState.putStringArrayList(STATE_PICKED_IMPORTS, ArrayList(pickedImports.map(Uri::toString)))
        outState.putString(STATE_PICKED_DESTINATION, pickedDestination?.toString())
    }

    private fun restorePickerState(state: Bundle) {
        val path = state.getString(STATE_EXPORT_PATH)
        val name = state.getString(STATE_EXPORT_NAME)
        exportSource = if (path != null && name != null) ExportSource(path, name) else null
        pickedImports = state.getStringArrayList(STATE_PICKED_IMPORTS).orEmpty().map(Uri::parse)
        pickedDestination = state.getString(STATE_PICKED_DESTINATION)?.let(Uri::parse)
    }

    private fun confirmDelete(file: SecureFile) {
        fileDialogs += MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_title)
            .setMessage(getString(R.string.dialog_delete_message, file.name))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                if (enforceUnlocked()) viewModel.deleteFile(file)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSecurely()
    }
    
    private fun updateLayoutManager() {
        if (isGridView) {
            recyclerView.layoutManager = GridLayoutManager(this, 2)
        } else {
            recyclerView.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        }
        adapter.setGridView(isGridView)
    }
    
    private fun toggleViewMode() {
        isGridView = !isGridView
        prefs.edit().putBoolean("is_grid_view", isGridView).apply()
        updateLayoutManager()
        
        // Update Icon
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        val item = toolbar.menu.findItem(R.id.action_toggle_view)
        if (item != null) updateToggleIcon(item)
    }

    private fun updateToggleIcon(item: MenuItem) {
        if (isGridView) {
            item.setIcon(R.drawable.ic_view_list) // Show List icon to switch TO List
            item.title = getString(R.string.menu_list_view)
        } else {
            item.setIcon(R.drawable.ic_view_module) // Show Grid icon to switch TO Grid
            item.title = getString(R.string.menu_grid_view)
        }
    }

    private fun openFile(secureFile: SecureFile) {
        // A second tap while a large file is still decrypting must not open it twice.
        if (openingFile?.isActive == true) return
        openingFile = lifecycleScope.launch {
            try {
                val copy = viewModel.decryptFile(secureFile)
                // The user may have left the app while the file was decrypting.
                val inFront = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                if (inFront && UnlockSession.isUnlocked) viewFile(copy) else copy.delete()
            } catch (e: IOException) {
                reportOpenFailure(e)
            } catch (e: GeneralSecurityException) {
                reportOpenFailure(e)
            } catch (e: ProviderException) {
                reportOpenFailure(e)
            }
        }
    }

    private fun viewFile(copy: File) {
        val uri = FileProvider.getUriForFile(this, "com.dhruvathaide.tiltlock.fileprovider", copy)
        // The viewer gets a task of its own. In this one it would sit above the vault, and
        // coming back to TiltLock would show the file without the lock screen.
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeTypeOf(copy.name) ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            .addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        try {
            startActivity(intent)
            UnlockSession.lock()
        } catch (e: ActivityNotFoundException) {
            copy.delete()
            reportOpenFailure(e)
        }
    }

    private fun reportOpenFailure(cause: Exception) {
        Log.e("SecureFolder", "Cannot open a vault file", cause)
        Toast.makeText(this, R.string.msg_open_failed, Toast.LENGTH_SHORT).show()
    }
    
    private fun handleMenu(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_toggle_view -> {
                toggleViewMode()
                true
            }
            R.id.action_change_gesture -> {
                changeGesture()
                true
            }
            R.id.action_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            else -> false
        }
    }
}
