package com.mrfilefixit.feature.player.trim

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Cuts 1.0 s to 2.5 s out of real 3-second files (made with ffmpeg) and reads the results back. */
class AudioCutterTest {
    @TempDir
    lateinit var dir: Path

    @ParameterizedTest
    @ValueSource(strings = ["t.mp3", "vbr.mp3", "t.aac", "t.ac3", "t.eac3"])
    fun `frame formats keep the chosen time and whole frames only`(name: String) {
        val cut = cut(name)
        val parser = FrameParser.entries.first { it.matches(source(cut), source(cut).afterId3()) }
        var at = source(cut).afterId3()
        var samples = 0L
        var rate = 1
        while (at < cut.length()) {
            val header = source(cut).read(at, FrameParser.HEADER)
            val frame = checkNotNull(parser.parse(header)) { "no frame at $at" }
            if (!(parser == FrameParser.MP3 && samples == 0L && Mp3.isIndex(header))) samples += frame.samples
            rate = frame.sampleRate
            at += frame.size
        }
        assertEquals(cut.length(), at)
        // Partly chosen frames at both ends stay, so up to two frames more than asked.
        assertEquals(1.5, samples.toDouble() / rate, 0.08)
        assertTrue(samples.toDouble() / rate >= 1.5)
    }

    @Test
    fun `wav is cut to the sample`() {
        val cut = cut("t.wav").readBytes()
        assertTrue(cut.startsWith("RIFF"))
        val whole = resource("t.wav").readBytes()
        val samples = 12_000 * 2
        assertEquals(samples + 44, cut.size)
        assertEquals(cut.size - 8, cut.u8(4) or (cut.u8(5) shl 8) or (cut.u8(6) shl 16))
        // One second of 8 kHz 16-bit sound into the data.
        val data = String(whole, Charsets.ISO_8859_1).indexOf("data") + 8
        val chosen = whole.copyOfRange(data + 16_000, data + 16_000 + samples)
        assertTrue(chosen.contentEquals(cut.copyOfRange(44, cut.size)))
    }

    @Test
    fun `flac frames are renumbered from zero with valid checksums`() {
        val bytes = cut("t.flac").readBytes()
        val frames = ArrayList<Int>()
        for (i in 42 until bytes.size - 6) {
            val header = FlacCutter.Header.parse(bytes.copyOfRange(i, minOf(i + 16, bytes.size)))
            if (header != null && header.number == frames.size.toLong()) frames += i
        }
        val blocks = frames.zip(frames.drop(1) + bytes.size) { from, to -> bytes.copyOfRange(from, to) }
        blocks.forEach { frame ->
            val stored = (frame.u8(frame.size - 2) shl 8) or frame.u8(frame.size - 1)
            assertEquals(stored, FlacCutter.crc16(frame.copyOf(frame.size - 2)))
        }
        val samples = blocks.sumOf { checkNotNull(FlacCutter.Header.parse(it)).blockSize }
        val total = (22..25).fold(0) { sum, i -> (sum shl 8) or bytes.u8(i) }
        assertEquals(samples, total)
        assertEquals(1.5, samples / 44_100.0, 0.21)
    }

    @Test
    fun `numbers are written like the format reads them`() {
        for (value in listOf(0L, 127, 128, 2047, 2048, 65_535, 65_536, 2_097_152, 67_108_864, 2_147_483_648)) {
            val coded = FlacCutter.encodeNumber(value)
            val head = byteArrayOf(0xFF.toByte(), 0xF8.toByte(), 0xC9.toByte(), 0x18) + coded
            val parsed = FlacCutter.Header.parse(head + FlacCutter.crc8(head, head.size).toByte())
            assertEquals(value, parsed?.number)
        }
    }

    @Test
    fun `other files are left to the exporter`() {
        val text = dir.resolve("notes.ogg").toFile().apply { writeText("OggS" + "x".repeat(9000)) }
        RandomAccessFile(dir.resolve("out").toFile(), "rw").use { out ->
            assertFalse(AudioCutter.cut(channel(text), out, 0, 1_000_000) {})
        }
    }

    private fun cut(name: String): File {
        val out = dir.resolve("cut_$name").toFile()
        RandomAccessFile(out, "rw").use {
            assertTrue(AudioCutter.cut(channel(resource(name)), it, 1_000_000, 2_500_000) {})
        }
        System.getenv("KEEP_CUTS")?.let { out.copyTo(File(it, out.name), overwrite = true) }
        return out
    }

    private fun source(file: File) = ByteSource(channel(file))

    private fun channel(file: File): FileChannel = FileChannel.open(file.toPath(), StandardOpenOption.READ)

    private fun resource(name: String) = File(checkNotNull(javaClass.getResource("/trim/$name")).toURI())
}
