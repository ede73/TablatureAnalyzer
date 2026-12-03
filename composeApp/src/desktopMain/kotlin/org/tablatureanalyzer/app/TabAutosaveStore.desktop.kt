package org.tablatureanalyzer.app

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Stores lossless desktop autosaves without Java Preferences' per-value size limit. */
internal class TabAutosaveStore(private val file: File) {
    fun read(): String? = file.takeIf(File::isFile)?.readText(Charsets.UTF_8)

    fun write(contents: String) {
        val parent = file.parentFile ?: error("Autosave path has no parent directory.")
        check(parent.isDirectory || parent.mkdirs()) { "Could not create autosave directory." }
        val temporaryFile = File(parent, "${file.name}.tmp")
        try {
            temporaryFile.writeText(contents, Charsets.UTF_8)
            try {
                Files.move(temporaryFile.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporaryFile.toPath(), file.toPath(), REPLACE_EXISTING)
            }
        } finally {
            temporaryFile.delete()
        }
    }
}
