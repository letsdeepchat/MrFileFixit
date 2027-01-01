package com.mrfilefixit.feature.files.viewer

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mrfilefixit.core.domain.convert.ConversionRequest
import com.mrfilefixit.core.domain.convert.ConvertDocumentUseCase
import com.mrfilefixit.core.domain.dispatchers.ApplicationScope
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import com.mrfilefixit.core.domain.file.DescribeFileUseCase
import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.file.JobIdGenerator
import com.mrfilefixit.core.domain.file.TempFileStore
import com.mrfilefixit.core.domain.job.JobRunner
import com.mrfilefixit.core.domain.job.JobState
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.flatMap
import com.mrfilefixit.core.domain.result.map
import com.mrfilefixit.core.domain.result.runCatchingApp
import com.mrfilefixit.core.domain.result.success
import com.mrfilefixit.core.domain.viewer.ViewableKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the viewer shows once the file is ready. */
sealed interface ViewerContent {
    /** A PDF to page through: the file itself, or the PDF the converter made from a Word, PowerPoint or Excel file. */
    data class Pdf(val uri: String, val converted: Boolean) : ViewerContent

    data class Image(val uri: String) : ViewerContent

    data class Text(val text: String, val truncated: Boolean) : ViewerContent {
        override fun toString(): String = "Text(chars=${text.length}, truncated=$truncated)"
    }
}

data class ViewerUiState(
    val file: FileRef? = null,
    val kind: ViewableKind? = null,
    val job: JobState<ViewerContent> = JobState.Idle,
) {
    val content: ViewerContent? get() = (job as? JobState.Success)?.value
}

/**
 * The offline viewer for a file opened from another app. PDFs and images are shown straight from their URI; Word,
 * PowerPoint and Excel files are turned into a PDF in the app's private cache by the same converter PDF tools use, so
 * nothing needs the internet or another app. The converted copy is deleted when the viewer closes.
 */
@HiltViewModel(assistedFactory = ViewerViewModel.Factory::class)
class ViewerViewModel @AssistedInject constructor(
    @Assisted("uri") private val uri: String,
    @Assisted("mime") private val mimeType: String?,
    @ApplicationContext private val context: Context,
    private val describeFile: DescribeFileUseCase,
    private val convert: ConvertDocumentUseCase,
    private val tempFiles: TempFileStore,
    private val ids: JobIdGenerator,
    private val dispatchers: DispatcherProvider,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(@Assisted("uri") uri: String, @Assisted("mime") mimeType: String?): ViewerViewModel
    }

    private val mutableState = MutableStateFlow(ViewerUiState())
    val state: StateFlow<ViewerUiState> = mutableState.asStateFlow()

    private val runner = JobRunner<ViewerContent>(viewModelScope)
    private var jobId: String? = null

    init {
        viewModelScope.launch { runner.state.collect { job -> mutableState.update { it.copy(job = job) } } }
        load()
    }

    fun load() {
        discard()
        runner.reset()
        runner.start { progress ->
            describe().flatMap { file ->
                val kind = ViewableKind.detect(mimeType ?: file.mimeType, file.displayName)
                mutableState.update { it.copy(file = file, kind = kind) }
                val conversion = kind?.conversion
                when {
                    kind == null -> failure(AppError.UnsupportedFormat(mimeType ?: file.mimeType))
                    kind == ViewableKind.PDF -> success(ViewerContent.Pdf(file.uri, converted = false))
                    kind == ViewableKind.IMAGE -> success(ViewerContent.Image(file.uri))
                    kind == ViewableKind.TEXT -> readText(file)
                    conversion != null -> {
                        val id = ids.next().also { jobId = it }
                        tempFiles.createJobDir(id).flatMap { dir ->
                            val request = ConversionRequest(file, conversion, dir, file.displayName)
                            convert(request, progress)
                        }.map { outputs -> ViewerContent.Pdf(outputs.first().path, converted = true) }
                    }
                    else -> failure(AppError.UnsupportedFormat(mimeType))
                }
            }
        }
    }

    fun onCancel() = runner.cancel()

    /** `file://` paths (old apps) are described from the file itself; everything else through the content resolver. */
    private suspend fun describe(): AppResult<FileRef> {
        if (!uri.startsWith(FILE_SCHEME)) return describeFile(uri)
        return withContext(dispatchers.io) {
            val file = File(uri.removePrefix(FILE_SCHEME))
            if (file.canRead()) {
                success(FileRef(uri, file.name, mimeType, file.length()))
            } else {
                failure(AppError.FileNotFound)
            }
        }
    }

    /** Plain text, up to [MAX_TEXT_BYTES]; a longer file is cut there and says so. Read as UTF-8. */
    private suspend fun readText(file: FileRef): AppResult<ViewerContent> = withContext(dispatchers.io) {
        runCatchingApp {
            open(file.uri).use { input ->
                val buffer = ByteArray(MAX_TEXT_BYTES + 1)
                var total = 0
                while (total < buffer.size) {
                    val n = input.read(buffer, total, buffer.size - total)
                    if (n < 0) break
                    total += n
                }
                val truncated = total > MAX_TEXT_BYTES
                ViewerContent.Text(String(buffer, 0, total.coerceAtMost(MAX_TEXT_BYTES), Charsets.UTF_8), truncated)
            }
        }
    }

    // Closed by the caller's use {}.
    @Suppress("Recycle")
    private fun open(uri: String): InputStream = if (uri.startsWith(FILE_SCHEME)) {
        File(uri.removePrefix(FILE_SCHEME)).inputStream()
    } else {
        context.contentResolver.openInputStream(uri.toUri()) ?: throw FileNotFoundException()
    }

    private fun discard() {
        val id = jobId ?: return
        jobId = null
        appScope.launch { tempFiles.deleteJobDir(id) }
    }

    override fun onCleared() {
        discard()
        super.onCleared()
    }

    private companion object {
        const val FILE_SCHEME = "file://"
        const val MAX_TEXT_BYTES = 2 * 1024 * 1024
    }
}
