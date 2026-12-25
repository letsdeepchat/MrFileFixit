package com.mrfilefixit.core.storage.files

import android.content.Context
import com.mrfilefixit.core.domain.file.OutputFile
import java.io.File

/** Resolves [output] only if it really lives in the app's job cache (defence against path tricks). */
internal fun Context.jobFileOf(output: OutputFile): File? {
    val root = File(cacheDir, CacheTempFileStore.JOBS_DIR).canonicalFile
    val file = File(output.path).canonicalFile
    return file.takeIf { it.isFile && it.path.startsWith(root.path + File.separator) }
}
