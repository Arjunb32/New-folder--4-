package com.festphotobooth.booth.data

import android.content.Context
import com.festphotobooth.booth.model.LocalSessionMetadata
import com.festphotobooth.booth.model.UploadStatuses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class LocalSessionStore(
    private val context: Context,
    private val eventId: String
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun root(): File = File(context.getExternalFilesDir(null), "photo-booth/$eventId")

    fun sessionsRoot(): File = File(root(), "sessions")

    fun sessionDir(sessionId: String): File = File(sessionsRoot(), sessionId)

    fun metadataFile(sessionId: String): File = File(sessionDir(sessionId), "metadata.json")

    fun originalFile(sessionId: String, index: Int): File = File(sessionDir(sessionId), "original_$index.jpg")

    fun replacedDir(sessionId: String): File = File(sessionDir(sessionId), "replaced_retakes")

    fun availableBytes(): Long {
        val dir = sessionsRoot()
        if (!dir.exists()) dir.mkdirs()
        return dir.usableSpace
    }

    suspend fun ensureSessionDirectory(sessionId: String): File = withContext(Dispatchers.IO) {
        sessionDir(sessionId).also { it.mkdirs() }
    }

    suspend fun writeMetadata(metadata: LocalSessionMetadata) = withContext(Dispatchers.IO) {
        ensureSessionDirectory(metadata.sessionId)
        metadataFile(metadata.sessionId).writeText(json.encodeToString(metadata))
    }

    suspend fun readMetadata(sessionId: String): LocalSessionMetadata? = withContext(Dispatchers.IO) {
        val file = metadataFile(sessionId)
        if (!file.exists()) return@withContext null
        json.decodeFromString<LocalSessionMetadata>(file.readText())
    }

    suspend fun scanRecoverableSessions(): List<LocalSessionMetadata> = withContext(Dispatchers.IO) {
        val root = sessionsRoot()
        if (!root.exists()) return@withContext emptyList()

        root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val file = File(dir, "metadata.json")
                if (!file.exists()) return@mapNotNull null
                runCatching { json.decodeFromString<LocalSessionMetadata>(file.readText()) }.getOrNull()
            }
            ?.filter { it.uploadStatus != UploadStatuses.UPLOADED }
            ?.sortedBy { it.capturedAt }
            ?: emptyList()
    }

    suspend fun markUploadStatus(sessionId: String, uploadStatus: String) {
        val existing = readMetadata(sessionId) ?: return
        writeMetadata(existing.copy(uploadStatus = uploadStatus))
    }

    suspend fun preserveCurrentOriginalsForRetake(metadata: LocalSessionMetadata): LocalSessionMetadata =
        withContext(Dispatchers.IO) {
            val replaced = replacedDir(metadata.sessionId).also { it.mkdirs() }
            val movedFiles = mutableListOf<String>()
            metadata.localFiles.forEachIndexed { index, name ->
                val source = File(sessionDir(metadata.sessionId), name)
                if (source.exists()) {
                    val target = File(replaced, "retake_${metadata.retakesUsed}_${index + 1}.jpg")
                    source.copyTo(target, overwrite = true)
                    movedFiles.add(target.name)
                }
            }
            val updated = metadata.copy(
                replacedLocalFiles = metadata.replacedLocalFiles + movedFiles,
                localFiles = emptyList()
            )
            writeMetadata(updated)
            updated
        }
}

