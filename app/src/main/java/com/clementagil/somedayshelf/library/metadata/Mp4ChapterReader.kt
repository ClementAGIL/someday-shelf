package com.clementagil.somedayshelf.library.metadata

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset

data class Mp4Chapter(val startMs: Long, val title: String?)

/**
 * Reads chapter markers from an MP4/M4B container. Media3 does not expose them, so this is a minimal
 * ISO-BMFF reader supporting the two formats found in the wild:
 * 1. QuickTime chapter track: the audio track's `tref/chap` points to a text track whose samples are
 *    the chapter titles and whose sample times are the chapter starts (iTunes, most encoders).
 * 2. Nero `moov/udta/chpl` list (older tools, ffmpeg).
 *
 * Only the `moov` box is loaded in memory; chapter title samples are read with positional reads.
 * All parsing is bounds-checked: malformed files yield an empty list, never an exception.
 */
object Mp4ChapterReader {

    private const val MAX_MOOV_BYTES = 32L * 1024 * 1024
    private const val MAX_CHAPTERS = 10_000
    private const val MAX_TITLE_BYTES = 1024

    fun read(channel: FileChannel): List<Mp4Chapter> = try {
        val moov = loadMoov(channel) ?: return emptyList()
        val tracks = parseTracks(moov)
        readQuickTimeChapters(channel, tracks).ifEmpty { readNeroChapters(moov) }
    } catch (_: IOException) {
        emptyList()
    } catch (_: RuntimeException) {
        // BufferUnderflow/IndexOutOfBounds on a malformed file: treat as "no chapters".
        emptyList()
    }

    // --- Box navigation -------------------------------------------------------------------------

    private class Box(val type: String, val payload: ByteBuffer)

    private fun loadMoov(channel: FileChannel): ByteBuffer? {
        val size = channel.size()
        var pos = 0L
        val header = ByteBuffer.allocate(16)
        while (pos + 8 <= size) {
            header.clear().limit(8)
            if (channel.read(header, pos) < 8) return null
            header.flip()
            var boxSize = header.int.toLong() and 0xFFFFFFFFL
            val type = fourCc(header)
            var headerSize = 8
            if (boxSize == 1L) {
                header.clear().limit(8)
                if (channel.read(header, pos + 8) < 8) return null
                header.flip()
                boxSize = header.long
                headerSize = 16
            } else if (boxSize == 0L) {
                boxSize = size - pos
            }
            if (boxSize < headerSize) return null
            if (type == "moov") {
                val payloadSize = boxSize - headerSize
                if (payloadSize > MAX_MOOV_BYTES) return null
                val buffer = ByteBuffer.allocate(payloadSize.toInt())
                var read = 0
                while (buffer.hasRemaining()) {
                    val n = channel.read(buffer, pos + headerSize + read)
                    if (n <= 0) return null
                    read += n
                }
                return buffer.flip() as ByteBuffer
            }
            pos += boxSize
        }
        return null
    }

    /** Lists the direct child boxes of [parent] (whose position is at the first child). */
    private fun children(parent: ByteBuffer): List<Box> {
        val buf = parent.duplicate()
        val boxes = mutableListOf<Box>()
        while (buf.remaining() >= 8) {
            val start = buf.position()
            var size = buf.int.toLong() and 0xFFFFFFFFL
            val type = fourCc(buf)
            if (size == 1L) {
                if (buf.remaining() < 8) break
                size = buf.long
            } else if (size == 0L) {
                size = (buf.limit() - start).toLong()
            }
            val headerSize = buf.position() - start
            if (size < headerSize || start + size > buf.limit()) break
            val payload = buf.duplicate().apply {
                position(start + headerSize)
                limit((start + size).toInt())
            }.slice()
            boxes += Box(type, payload)
            buf.position((start + size).toInt())
        }
        return boxes
    }

    private fun List<Box>.child(type: String): Box? = firstOrNull { it.type == type }

    private fun fourCc(buf: ByteBuffer): String {
        val bytes = ByteArray(4)
        buf.get(bytes)
        return String(bytes, Charsets.ISO_8859_1)
    }

    // --- Tracks -----------------------------------------------------------------------------------

    private class Track(
        val id: Int,
        val handler: String,
        val timescale: Long,
        val chapterTrackIds: List<Int>,
        val sampleDeltas: List<Pair<Long, Long>>, // (count, delta) from stts
        val sampleSizes: List<Long>,
        val chunkOffsets: List<Long>,
        val samplesPerChunk: List<Pair<Long, Long>>, // (firstChunk, samplesPerChunk) from stsc
    )

    private fun parseTracks(moov: ByteBuffer): List<Track> = children(moov).filter { it.type == "trak" }.mapNotNull { trak ->
        val trakChildren = children(trak.payload)
        val tkhd = trakChildren.child("tkhd")?.payload?.duplicate() ?: return@mapNotNull null
        val tkhdVersion = tkhd.get().toInt()
        tkhd.position(if (tkhdVersion == 1) 4 + 16 else 4 + 8)
        val trackId = tkhd.int

        val mdiaChildren = trakChildren.child("mdia")?.payload?.let(::children) ?: return@mapNotNull null
        val mdhd = mdiaChildren.child("mdhd")?.payload?.duplicate() ?: return@mapNotNull null
        val mdhdVersion = mdhd.get().toInt()
        mdhd.position(if (mdhdVersion == 1) 4 + 16 else 4 + 8)
        val timescale = mdhd.int.toLong() and 0xFFFFFFFFL
        val handler = mdiaChildren.child("hdlr")?.payload?.duplicate()?.let { it.position(8); fourCc(it) } ?: ""

        val chapterIds = trakChildren.child("tref")?.payload?.let(::children)?.child("chap")?.payload?.duplicate()
            ?.let { buf -> buildList { while (buf.remaining() >= 4) add(buf.int) } }
            ?: emptyList()

        val stbl = mdiaChildren.child("minf")?.payload?.let(::children)?.child("stbl")?.payload?.let(::children)
            ?: emptyList()
        Track(
            id = trackId,
            handler = handler,
            timescale = timescale,
            chapterTrackIds = chapterIds,
            sampleDeltas = stbl.child("stts")?.payload?.let { readPairs(it) } ?: emptyList(),
            sampleSizes = stbl.child("stsz")?.payload?.let(::readSampleSizes) ?: emptyList(),
            chunkOffsets = stbl.child("co64")?.payload?.let { readOffsets(it, wide = true) }
                ?: stbl.child("stco")?.payload?.let { readOffsets(it, wide = false) }
                ?: emptyList(),
            samplesPerChunk = stbl.child("stsc")?.payload?.let(::readStsc) ?: emptyList(),
        )
    }

    /** stts: full-box header, entry count, then (sampleCount, sampleDelta) pairs. */
    private fun readPairs(payload: ByteBuffer): List<Pair<Long, Long>> {
        val buf = payload.duplicate().apply { position(4) }
        val count = buf.int.coerceIn(0, MAX_CHAPTERS)
        return List(count) { (buf.int.toLong() and 0xFFFFFFFFL) to (buf.int.toLong() and 0xFFFFFFFFL) }
    }

    private fun readSampleSizes(payload: ByteBuffer): List<Long> {
        val buf = payload.duplicate().apply { position(4) }
        val uniformSize = buf.int.toLong() and 0xFFFFFFFFL
        val count = buf.int.coerceIn(0, MAX_CHAPTERS)
        return if (uniformSize != 0L) List(count) { uniformSize } else List(count) { buf.int.toLong() and 0xFFFFFFFFL }
    }

    private fun readOffsets(payload: ByteBuffer, wide: Boolean): List<Long> {
        val buf = payload.duplicate().apply { position(4) }
        val count = buf.int.coerceIn(0, MAX_CHAPTERS)
        return List(count) { if (wide) buf.long else buf.int.toLong() and 0xFFFFFFFFL }
    }

    private fun readStsc(payload: ByteBuffer): List<Pair<Long, Long>> {
        val buf = payload.duplicate().apply { position(4) }
        val count = buf.int.coerceIn(0, MAX_CHAPTERS)
        return List(count) {
            val firstChunk = buf.int.toLong() and 0xFFFFFFFFL
            val perChunk = buf.int.toLong() and 0xFFFFFFFFL
            buf.int // sample description index
            firstChunk to perChunk
        }
    }

    // --- QuickTime chapter track ------------------------------------------------------------------

    private fun readQuickTimeChapters(channel: FileChannel, tracks: List<Track>): List<Mp4Chapter> {
        val chapterTrackId = tracks.firstOrNull { it.handler == "soun" && it.chapterTrackIds.isNotEmpty() }
            ?.chapterTrackIds?.first() ?: return emptyList()
        val track = tracks.firstOrNull { it.id == chapterTrackId && it.handler == "text" } ?: return emptyList()
        if (track.timescale <= 0) return emptyList()

        val starts = mutableListOf<Long>()
        var time = 0L
        for ((count, delta) in track.sampleDeltas) {
            repeat(count.coerceAtMost(MAX_CHAPTERS.toLong()).toInt()) {
                if (starts.size < MAX_CHAPTERS) starts += time * 1000 / track.timescale
                time += delta
            }
        }
        val offsets = sampleFileOffsets(track)
        return starts.mapIndexed { i, startMs ->
            val title = offsets.getOrNull(i)?.let { readTextSample(channel, it, track.sampleSizes.getOrNull(i)) }
            Mp4Chapter(startMs, title)
        }
    }

    /** Expands stsc + stco + stsz into the absolute file offset of every sample. */
    private fun sampleFileOffsets(track: Track): List<Long> {
        val result = mutableListOf<Long>()
        var sample = 0
        track.chunkOffsets.forEachIndexed { chunkIndex, chunkOffset ->
            val chunkNumber = chunkIndex + 1L
            val perChunk = track.samplesPerChunk.lastOrNull { it.first <= chunkNumber }?.second ?: 1L
            var offset = chunkOffset
            repeat(perChunk.coerceAtMost(MAX_CHAPTERS.toLong()).toInt()) {
                if (sample >= track.sampleSizes.size || result.size >= MAX_CHAPTERS) return result
                result += offset
                offset += track.sampleSizes[sample]
                sample++
            }
        }
        return result
    }

    /** A QuickTime text sample: big-endian UInt16 length followed by UTF-8 or BOM-marked UTF-16 text. */
    private fun readTextSample(channel: FileChannel, offset: Long, sampleSize: Long?): String? {
        val header = ByteBuffer.allocate(2)
        if (channel.read(header, offset) < 2) return null
        val length = (header.flip() as ByteBuffer).short.toInt() and 0xFFFF
        if (length == 0 || length > MAX_TITLE_BYTES || (sampleSize != null && length + 2 > sampleSize)) return null
        val text = ByteBuffer.allocate(length)
        if (channel.read(text, offset + 2) < length) return null
        return decodeTitle(text.array())
    }

    // --- Nero chpl ----------------------------------------------------------------------------------

    /** chpl payload: version, flags(3), [reserved(4) if version 1], count(1), then (start 100ns, len, title). */
    private fun readNeroChapters(moov: ByteBuffer): List<Mp4Chapter> {
        val chpl = children(moov).child("udta")?.payload?.let(::children)?.child("chpl")?.payload?.duplicate()
            ?: return emptyList()
        val version = chpl.get().toInt()
        chpl.position(chpl.position() + 3)
        if (version != 0) chpl.position(chpl.position() + 4)
        val count = chpl.get().toInt() and 0xFF
        return buildList {
            repeat(count) {
                if (chpl.remaining() < 9) return@buildList
                val start100ns = chpl.long
                val length = chpl.get().toInt() and 0xFF
                if (chpl.remaining() < length) return@buildList
                val bytes = ByteArray(length).also { chpl.get(it) }
                add(Mp4Chapter(start100ns / 10_000, decodeTitle(bytes)))
            }
        }
    }

    private fun decodeTitle(bytes: ByteArray): String? {
        val isUtf16 = bytes.size >= 2 &&
            ((bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) || (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()))
        val charset: Charset = if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8
        return String(bytes, charset).trim().takeIf { it.isNotEmpty() }
    }
}
