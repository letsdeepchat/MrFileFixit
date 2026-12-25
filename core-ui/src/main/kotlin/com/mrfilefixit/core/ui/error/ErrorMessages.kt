package com.mrfilefixit.core.ui.error

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.ui.R
import com.mrfilefixit.core.ui.format.formatBytes

/** User-facing message for an [AppError]. Errors carry no file names, so neither do messages. */
@Composable
@ReadOnlyComposable
fun appErrorMessage(error: AppError): String = when (error) {
    is AppError.FileTooLarge ->
        stringResource(R.string.error_file_too_large, formatBytes(error.actualBytes), formatBytes(error.limitBytes))
    is AppError.DimensionsTooLarge -> stringResource(R.string.error_dimensions_too_large, error.width, error.height)
    is AppError.TooManyPages -> pluralStringResource(
        R.plurals.error_too_many_pages,
        error.pageCount,
        error.pageCount,
        error.limit,
    )
    is AppError.TooManyFiles -> pluralStringResource(
        R.plurals.error_too_many_files,
        error.count,
        error.count,
        error.limit,
    )
    is AppError.UnsupportedFormat -> stringResource(R.string.error_unsupported_format)
    AppError.CorruptFile -> stringResource(R.string.error_corrupt)
    AppError.EmptyFile -> stringResource(R.string.error_empty)
    AppError.PasswordRequired -> stringResource(R.string.error_password_required)
    AppError.WrongPassword -> stringResource(R.string.error_wrong_password)
    is AppError.InvalidPageSelection -> stringResource(R.string.error_invalid_pages, error.pageCount)
    AppError.AllPagesRemoved -> stringResource(R.string.error_all_pages_removed)
    AppError.NoPagesPicked -> stringResource(R.string.error_no_pages_picked)
    is AppError.TargetSizeUnreachable -> stringResource(
        R.string.error_target_unreachable,
        formatBytes(error.minBytes),
        formatBytes(error.maxBytes),
        formatBytes(error.achievedBytes),
    )
    AppError.FileNotFound -> stringResource(R.string.error_not_found)
    AppError.PermissionDenied -> stringResource(R.string.error_permission)
    AppError.StorageFull -> stringResource(R.string.error_storage_full)
    AppError.OutOfMemory -> stringResource(R.string.error_out_of_memory)
    is AppError.FeatureUnavailable -> when (error.feature) {
        AppError.Feature.DOCUMENT_SCANNER -> stringResource(R.string.error_scanner_unavailable)
        else -> stringResource(R.string.error_feature_unavailable)
    }
    AppError.AlreadyOptimized -> stringResource(R.string.error_already_optimized)
    AppError.DocumentProtected -> stringResource(R.string.error_document_protected)
    AppError.DocumentTooComplex -> stringResource(R.string.error_document_too_complex)
    AppError.NoTextFound -> stringResource(R.string.error_no_text_found)
    AppError.NotAResume -> stringResource(R.string.error_not_a_resume)
    AppError.EmptyOutput -> stringResource(R.string.error_empty_output)
    AppError.PhotoRequired -> stringResource(R.string.error_photo_required)
    AppError.NoPersonFound -> stringResource(R.string.error_no_person_found)
    AppError.MetadataNotRemoved -> stringResource(R.string.error_metadata_not_removed)
    // The exception's class name only (never a file name or content), so a report says what failed.
    is AppError.Unexpected ->
        if (error.type.isBlank()) {
            stringResource(R.string.error_unexpected)
        } else {
            stringResource(R.string.error_unexpected_code, error.type)
        }
}

/**
 * Shows [error] in [snackbar] with its real message (not a generic "Something went wrong"), then calls
 * [onShown] so the caller can clear it. Effects that report an [AppError] set it; this turns it into text.
 */
@Composable
fun ErrorSnackbarEffect(error: AppError?, snackbar: SnackbarHostState, onShown: () -> Unit) {
    if (error == null) return
    val message = appErrorMessage(error)
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(error, message) {
        snackbar.showSnackbar(message)
        shown()
    }
}
