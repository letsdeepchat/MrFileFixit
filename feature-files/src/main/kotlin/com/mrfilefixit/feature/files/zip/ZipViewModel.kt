package com.mrfilefixit.feature.files.zip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mrfilefixit.core.domain.archive.ArchiveCompression
import com.mrfilefixit.core.domain.archive.ArchiveEngine
import com.mrfilefixit.core.domain.archive.ArchiveListing
import com.mrfilefixit.core.domain.archive.ArchivePaths
import com.mrfilefixit.core.domain.archive.CreateArchiveRequest
import com.mrfilefixit.core.domain.archive.ExtractArchiveRequest
import com.mrfilefixit.core.domain.archive.ExtractSummary
import com.mrfilefixit.core.domain.dispatchers.ApplicationScope
import com.mrfilefixit.core.domain.file.DescribeFileUseCase
import com.mrfilefixit.core.domain.file.DestinationUri
import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.file.JobIdGenerator
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.file.SaveOutputUseCase
import com.mrfilefixit.core.domain.file.ShareOutputUseCase
import com.mrfilefixit.core.domain.file.TempFileStore
import com.mrfilefixit.core.domain.job.JobRunner
import com.mrfilefixit.core.domain.job.JobState
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.collectAll
import com.mrfilefixit.core.domain.result.flatMap
import com.mrfilefixit.core.domain.result.fold
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ZipMode { CREATE, EXTRACT }

/** What the Extract side is asking for a password for. */
enum class PasswordPrompt { NONE, ASK, WRONG }

data class ZipUiState(
    val mode: ZipMode = ZipMode.CREATE,
    // Create
    val files: List<FileRef> = emptyList(),
    val archiveName: String = DEFAULT_NAME,
    val compression: ArchiveCompression = ArchiveCompression.NORMAL,
    val protect: Boolean = false,
    /** Only in memory for this screen; never saved. */
    val newPassword: String = "",
    val create: JobState<OutputFile> = JobState.Idle,
    // Extract
    val archive: FileRef? = null,
    val listing: ArchiveListing? = null,
    val listingLoading: Boolean = false,
    /** Entry indexes to extract; empty with a listing means every file. */
    val selected: Set<Int> = emptySet(),
    val passwordPrompt: PasswordPrompt = PasswordPrompt.NONE,
    val extract: JobState<ExtractSummary> = JobState.Idle,
    val inputError: AppError? = null,
) {
    val canCreate: Boolean
        get() = files.isNotEmpty() && create !is JobState.Running && (!protect || newPassword.isNotEmpty())
    val nothingSelected: Boolean get() = selected == setOf(NONE_SELECTED)
    val canExtract: Boolean
        get() = listing?.files?.isNotEmpty() == true && extract !is JobState.Running && !nothingSelected

    fun isSelected(index: Int): Boolean = selected.isEmpty() || index in selected

    override fun toString(): String = "ZipUiState(mode=$mode, files=${files.size}, create=$create, extract=$extract)"

    companion object {
        const val DEFAULT_NAME = "archive"

        /** Marks "nothing selected" (no entry has a negative index). */
        const val NONE_SELECTED = -1
    }
}

sealed interface ZipEffect {
    data class Share(val uri: String, val mimeType: String) : ZipEffect

    data class ShowError(val error: AppError) : ZipEffect

    /** Ask the user for the folder to extract into. */
    data object PickFolder : ZipEffect
}

/**
 * ZIP tools: make a ZIP from any files (name, compression level and an optional AES-256 password), or open a ZIP, see
 * what it holds with sizes, and extract all or some files into a folder the user picks. Both run as cancellable jobs
 * with progress; temp files live in a job directory that is deleted when the screen no longer needs them.
 */
@Suppress("TooManyFunctions") // One small function per user intent on two screens (create and extract).
@HiltViewModel(assistedFactory = ZipViewModel.Factory::class)
class ZipViewModel @AssistedInject constructor(
    @Assisted initialArchive: String?,
    private val describeFile: DescribeFileUseCase,
    private val engine: ArchiveEngine,
    private val saveOutput: SaveOutputUseCase,
    private val shareOutput: ShareOutputUseCase,
    private val tempFiles: TempFileStore,
    private val ids: JobIdGenerator,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(initialArchive: String?): ZipViewModel
    }

    private val mutableState = MutableStateFlow(ZipUiState())
    val state: StateFlow<ZipUiState> = mutableState.asStateFlow()

    private val effectChannel = Channel<ZipEffect>(Channel.BUFFERED)
    val effects: Flow<ZipEffect> = effectChannel.receiveAsFlow()

    private val createRunner = JobRunner<OutputFile>(viewModelScope)
    private val extractRunner = JobRunner<ExtractSummary>(viewModelScope)
    private var createJobId: String? = null
    private var listJob: Job? = null

    /** Held only while a password-protected extraction waits for the password. */
    private var pendingTree: String? = null
    private var archivePassword: CharArray? = null

    init {
        viewModelScope.launch { createRunner.state.collect { job -> mutableState.update { it.copy(create = job) } } }
        viewModelScope.launch { extractRunner.state.collect { job -> mutableState.update { it.copy(extract = job) } } }
        initialArchive?.let { onArchivePicked(it) }
    }

    fun onMode(mode: ZipMode) = mutableState.update { it.copy(mode = mode) }

    // ---- Create ----

    fun onFilesPicked(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            when (val described = uris.map { describeFile(it) }.collectAll()) {
                is Result.Failure -> effectChannel.send(ZipEffect.ShowError(described.error))
                is Result.Success -> {
                    resetCreate()
                    val known = state.value.files.map { it.uri }.toSet()
                    val added = described.value.filterNot { it.uri in known }
                    mutableState.update { s ->
                        val name = if (s.files.isEmpty() && s.archiveName == ZipUiState.DEFAULT_NAME) {
                            added.singleOrNull()?.displayName?.substringBeforeLast('.') ?: s.archiveName
                        } else {
                            s.archiveName
                        }
                        s.copy(files = s.files + added, archiveName = name)
                    }
                }
            }
        }
    }

    fun onRemoveFile(uri: String) {
        resetCreate()
        mutableState.update { s -> s.copy(files = s.files.filterNot { it.uri == uri }) }
    }

    fun onArchiveName(name: String) = mutableState.update { it.copy(archiveName = name.take(MAX_NAME)) }

    fun onCompression(level: ArchiveCompression) = mutableState.update { it.copy(compression = level) }

    fun onProtect(protect: Boolean) = mutableState.update { it.copy(protect = protect, newPassword = "") }

    fun onNewPassword(password: String) = mutableState.update { it.copy(newPassword = password.take(MAX_PASSWORD)) }

    fun onCreate() {
        val s = state.value
        if (!s.canCreate) return
        discardCreated()
        val jobId = ids.next()
        createJobId = jobId
        val password = if (s.protect) s.newPassword.toCharArray() else null
        val name = s.archiveName.ifBlank { ZipUiState.DEFAULT_NAME }
        createRunner.start(cleanup = {
            password?.fill('\u0000')
            if (createRunner.state.value !is JobState.Success) tempFiles.deleteJobDir(jobId)
        }) { progress ->
            tempFiles.createJobDir(jobId).flatMap { dir ->
                engine.create(CreateArchiveRequest(s.files, dir, name, s.compression, password), progress)
            }
        }
    }

    fun onSave(destination: String) {
        val output = (state.value.create as? JobState.Success)?.value ?: return
        viewModelScope.launch {
            saveOutput(output, DestinationUri(destination)).fold({}, { effectChannel.send(ZipEffect.ShowError(it)) })
        }
    }

    fun onShare() {
        val output = (state.value.create as? JobState.Success)?.value ?: return
        viewModelScope.launch {
            shareOutput(output).fold(
                onSuccess = { effectChannel.send(ZipEffect.Share(it, output.mimeType)) },
                onFailure = { effectChannel.send(ZipEffect.ShowError(it)) },
            )
        }
    }

    fun onStartOver() {
        resetCreate()
        mutableState.update { it.copy(files = emptyList(), archiveName = ZipUiState.DEFAULT_NAME, newPassword = "") }
    }

    // ---- Extract ----

    fun onArchivePicked(uri: String) {
        listJob?.cancel()
        extractRunner.cancel()
        extractRunner.reset()
        forgetPassword()
        mutableState.update {
            it.copy(
                mode = ZipMode.EXTRACT,
                archive = null,
                listing = null,
                selected = emptySet(),
                inputError = null,
                listingLoading = true,
                passwordPrompt = PasswordPrompt.NONE,
            )
        }
        listJob = viewModelScope.launch {
            val result = describeFile(uri).flatMap { ref ->
                mutableState.update { it.copy(archive = ref) }
                engine.list(ref, null)
            }
            when (result) {
                is Result.Success -> mutableState.update { it.copy(listing = result.value, listingLoading = false) }
                is Result.Failure -> mutableState.update { it.copy(inputError = result.error, listingLoading = false) }
            }
        }
    }

    fun onToggleEntry(index: Int) = mutableState.update { s ->
        val all = s.listing?.files?.map { it.index }?.toSet().orEmpty()
        val current = when {
            s.selected.isEmpty() -> all
            s.nothingSelected -> emptySet()
            else -> s.selected
        }
        val next = if (index in current) current - index else current + index
        // Everything picked again reads as "all"; nothing picked is allowed and disables Extract.
        s.copy(selected = if (next == all) emptySet() else next.ifEmpty { setOf(ZipUiState.NONE_SELECTED) })
    }

    fun onSelectAll(all: Boolean) = mutableState.update {
        it.copy(selected = if (all) emptySet() else setOf(ZipUiState.NONE_SELECTED))
    }

    /** Extract was tapped: pick the folder first. */
    fun onExtract() {
        if (!state.value.canExtract) return
        viewModelScope.launch { effectChannel.send(ZipEffect.PickFolder) }
    }

    fun onFolderPicked(tree: String?) {
        if (tree == null) return
        pendingTree = tree
        if (state.value.listing?.encrypted == true && archivePassword == null) {
            mutableState.update { it.copy(passwordPrompt = PasswordPrompt.ASK) }
        } else {
            runExtract()
        }
    }

    fun onPasswordEntered(password: String) {
        archivePassword?.fill('\u0000')
        archivePassword = password.toCharArray()
        mutableState.update { it.copy(passwordPrompt = PasswordPrompt.NONE) }
        runExtract()
    }

    fun onPasswordDismissed() {
        pendingTree = null
        mutableState.update { it.copy(passwordPrompt = PasswordPrompt.NONE) }
    }

    private fun runExtract() {
        val s = state.value
        val archive = s.archive ?: return
        val tree = pendingTree ?: return
        val entries = s.selected
        val password = archivePassword
        extractRunner.start { progress ->
            val result = engine.extract(
                ExtractArchiveRequest(archive, tree, ArchivePaths.folderFor(archive.displayName), entries, password),
                progress,
            )
            if (result is Result.Failure) onExtractFailed(result.error)
            result
        }
    }

    private fun onExtractFailed(error: AppError) {
        when (error) {
            AppError.PasswordRequired -> mutableState.update { it.copy(passwordPrompt = PasswordPrompt.ASK) }
            AppError.WrongPassword -> {
                forgetPassword()
                mutableState.update { it.copy(passwordPrompt = PasswordPrompt.WRONG) }
            }
            else -> Unit
        }
    }

    fun onCancel() {
        createRunner.cancel()
        extractRunner.cancel()
    }

    fun onExtractDone() {
        extractRunner.reset()
        pendingTree = null
    }

    private fun forgetPassword() {
        archivePassword?.fill('\u0000')
        archivePassword = null
        pendingTree = null
    }

    private fun resetCreate() {
        createRunner.cancel()
        createRunner.reset()
        discardCreated()
    }

    private fun discardCreated() {
        val id = createJobId ?: return
        createJobId = null
        appScope.launch { tempFiles.deleteJobDir(id) }
    }

    override fun onCleared() {
        forgetPassword()
        discardCreated()
        super.onCleared()
    }

    private companion object {
        const val MAX_NAME = 80
        const val MAX_PASSWORD = 128
    }
}
