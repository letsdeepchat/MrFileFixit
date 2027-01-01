package com.mrfilefixit.core.domain.viewer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class ViewableKindTest {
    @ParameterizedTest
    @CsvSource(
        "application/pdf, x, PDF",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document, x, WORD",
        "application/vnd.ms-powerpoint, x, SLIDES",
        "text/csv, x, SHEET",
        "application/x-zip-compressed, x, ZIP",
        "image/heic, x, IMAGE",
        "video/x-matroska, x, VIDEO",
        "audio/flac, x, AUDIO",
        "text/plain; charset=utf-8, x, TEXT",
        "application/octet-stream, Report.DOCX, WORD",
        "application/octet-stream, movie.mkv, VIDEO",
        ", song.opus, AUDIO",
        "application/octet-stream, backup.zip, ZIP",
    )
    fun `mime type first, then the extension`(mime: String?, name: String, expected: ViewableKind) {
        assertEquals(expected, ViewableKind.detect(mime, name))
    }

    @ParameterizedTest
    @CsvSource("application/octet-stream, setup.exe", "application/json, data")
    fun `files the viewer cannot show are refused`(mime: String, name: String) {
        assertNull(ViewableKind.detect(mime, name))
    }
}
