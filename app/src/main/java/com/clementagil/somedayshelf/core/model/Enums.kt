package com.clementagil.somedayshelf.core.model

/** Ebook file formats the library can import. Stored by name in Room. */
enum class BookFormat(val extensions: Set<String>) {
    EPUB(setOf("epub")),
    PDF(setOf("pdf")),
    CBZ(setOf("cbz")),
    TXT(setOf("txt")),
    ;

    companion object {
        fun fromExtension(ext: String): BookFormat? =
            entries.firstOrNull { ext.lowercase() in it.extensions }
    }
}

/** Audio file extensions playable by ExoPlayer that we treat as audiobook tracks. */
val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav")

/** Library shelf an item lives on: Someday (unread), Reading now, Finished. */
enum class ReadingStatus { UNREAD, READING, FINISHED }

enum class SessionType { EBOOK, AUDIOBOOK }
