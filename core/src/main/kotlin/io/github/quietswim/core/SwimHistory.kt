package io.github.quietswim.core

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Finished swims, newest first, plus the swim in progress so a crash does not lose it. */
class SwimHistory(private val dir: File) {
    @Serializable
    private data class Saved(val swims: List<SwimState>)

    private val json = Json { ignoreUnknownKeys = true }
    private val historyFile = File(dir, "swims.json")
    private val currentFile = File(dir, "current.json")

    @Synchronized
    fun all(): List<SwimState> = read(historyFile) { json.decodeFromString<Saved>(it).swims }.orEmpty()

    @Synchronized
    fun add(swim: SwimState) {
        val others = all().filter { it.startedAtMs != swim.startedAtMs }
        val swims = (others + swim).sortedByDescending { it.startedAtMs }
        write(historyFile, json.encodeToString(Saved.serializer(), Saved(swims)))
        currentFile.delete()
    }

    @Synchronized
    fun delete(startedAtMs: Long) {
        val swims = all().filter { it.startedAtMs != startedAtMs }
        write(historyFile, json.encodeToString(Saved.serializer(), Saved(swims)))
    }

    @Synchronized
    fun saveCurrent(swim: SwimState) = write(currentFile, json.encodeToString(SwimState.serializer(), swim))

    @Synchronized
    fun current(): SwimState? = read(currentFile) { json.decodeFromString<SwimState>(it) }

    @Synchronized
    fun discardCurrent() {
        currentFile.delete()
    }

    private fun <T> read(file: File, parse: (String) -> T): T? {
        if (!file.exists()) return null
        return try {
            parse(file.readText())
        } catch (e: SerializationException) {
            // Keep the unreadable file for inspection instead of overwriting it on the next save.
            move(file, File(dir, "${file.name}.unreadable"))
            null
        }
    }

    private fun write(file: File, text: String) {
        dir.mkdirs()
        val temp = File(dir, "${file.name}.tmp")
        temp.writeText(text)
        move(temp, file)
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
