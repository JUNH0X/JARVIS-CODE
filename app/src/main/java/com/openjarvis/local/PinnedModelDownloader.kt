package com.openjarvis.local

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource

internal class PinnedModelDownloader(
    private val downloadUrl: String,
    private val modelFile: File,
    private val expectedBytes: Long,
    private val expectedSha256: String,
    private val availableBytes: () -> Long,
    private val client: OkHttpClient = downloadClient,
) {
    val partialFile: File = File(modelFile.parentFile, "${modelFile.name}.part")
    private val checksumFile = File(modelFile.parentFile, "${modelFile.name}.sha256")

    init {
        require(expectedSha256.matches(SHA256_HASH)) {
            "Expected model SHA-256 must contain exactly 64 hexadecimal characters."
        }
    }

    suspend fun download(onProgress: (Long) -> Unit = {}) {
        val directory = modelFile.parentFile
            ?: throw IOException("Model directory is unavailable.")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the model directory.")
        }

        var offset = partialFile.length()
        if (offset > expectedBytes) {
            if (!partialFile.delete()) {
                throw IOException("Could not discard the invalid partial model file.")
            }
            offset = 0L
        }
        if (offset == expectedBytes) {
            installPartial()
            return
        }

        val requiredBytes = expectedBytes - offset + STORAGE_RESERVE_BYTES
        if (availableBytes() < requiredBytes) {
            throw InsufficientModelStorageException()
        }

        val request = Request.Builder()
            .url(downloadUrl)
            .header("Accept-Encoding", "identity")
            .apply {
                if (offset > 0) header("Range", "bytes=$offset-")
            }
            .build()
        execute(request) { response ->
            response.use {
                var append = offset > 0 && response.code == 206
                if (offset > 0 && response.code == 200) {
                    if (partialFile.exists() && !partialFile.delete()) {
                        throw IOException("Could not restart the partial model download.")
                    }
                    offset = 0L
                    append = false
                } else if (!response.isSuccessful) {
                    throw IOException("Model server returned HTTP ${response.code}.")
                }

                if (response.code == 206) {
                    validateContentRange(response, offset)
                }

                val body = response.body ?: throw IOException("Model response had no body.")
                var downloadedBytes = if (append) offset else 0L
                val digest = MessageDigest.getInstance("SHA-256")
                if (append) {
                    updateDigest(partialFile, digest)
                }

                body.source().use { source ->
                    FileOutputStream(partialFile, append).use { output ->
                        downloadedBytes = copyToFile(source, output, digest, downloadedBytes, onProgress)
                    }
                }

                if (downloadedBytes != expectedBytes) {
                    throw IOException(
                        "Model download size mismatch: expected $expectedBytes bytes, got $downloadedBytes."
                    )
                }
                installPartial(digest.digest().toHexString())
            }
        }
    }

    fun isInstalledModelValid(): Boolean {
        if (!modelFile.isFile || modelFile.length() != expectedBytes) return false

        val metadata = checksumFile.takeIf { it.isFile }?.readLines()
        val recordedHash = metadata?.getOrNull(2)
            ?.takeIf { it.matches(SHA256_HASH) }
        val currentSize = modelFile.length().toString()
        val currentModified = modelFile.lastModified().toString()
        if (recordedHash.equals(expectedSha256, ignoreCase = true) &&
            metadata?.getOrNull(0) == currentSize &&
            metadata?.getOrNull(1) == currentModified
        ) {
            return true
        }

        val actualHash = hashFile(modelFile)
        if (!actualHash.equals(expectedSha256, ignoreCase = true)) return false
        writeChecksum(actualHash)
        return true
    }

    fun discardInvalidInstalledFile() {
        if (modelFile.exists() && !modelFile.delete()) {
            throw IOException("Could not remove the invalid model file.")
        }
        if (checksumFile.exists() && !checksumFile.delete()) {
            throw IOException("Could not remove the invalid model checksum.")
        }
    }

    private fun validateContentRange(response: Response, expectedStart: Long) {
        val range = response.header("Content-Range")
            ?: throw IOException("Model server omitted the Content-Range header.")
        val match = CONTENT_RANGE.matchEntire(range)
            ?: throw IOException("Model server returned an invalid Content-Range header.")
        if (match.groupValues[1].toLong() != expectedStart ||
            match.groupValues[3].toLongOrNull() != expectedBytes
        ) {
            throw IOException("Model server returned an unexpected byte range.")
        }
    }

    private fun copyToFile(
        source: BufferedSource,
        output: FileOutputStream,
        digest: MessageDigest,
        initialBytes: Long,
        onProgress: (Long) -> Unit,
    ): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var downloadedBytes = initialBytes
        while (true) {
            val count = source.read(buffer)
            if (count == -1) break
            output.write(buffer, 0, count)
            digest.update(buffer, 0, count)
            downloadedBytes += count
            if (downloadedBytes > expectedBytes) {
                throw IOException("Model download exceeded the expected file size.")
            }
            onProgress(downloadedBytes)
        }
        output.fd.sync()
        return downloadedBytes
    }

    private fun installPartial(hash: String = hashFile(partialFile)) {
        if (!partialFile.isFile || partialFile.length() != expectedBytes) {
            throw IOException("Partial model file does not match the expected size.")
        }
        if (!hash.equals(expectedSha256, ignoreCase = true)) {
            if (!partialFile.delete()) {
                throw ModelIntegrityException(
                    "Downloaded model SHA-256 did not match and the invalid file could not be removed."
                )
            }
            throw ModelIntegrityException(
                "Downloaded model SHA-256 did not match the expected digest."
            )
        }
        if (modelFile.exists() && !modelFile.delete()) {
            throw IOException("Could not replace the old model file.")
        }
        if (!partialFile.renameTo(modelFile)) {
            throw IOException("Could not finalize the downloaded model file.")
        }
        writeChecksum(hash)
    }

    private fun writeChecksum(hash: String) {
        val temporaryFile = File(checksumFile.parentFile, "${checksumFile.name}.tmp")
        FileOutputStream(temporaryFile).use { output ->
            output.write(
                "${modelFile.length()}\n${modelFile.lastModified()}\n$hash\n".toByteArray(Charsets.UTF_8)
            )
            output.fd.sync()
        }
        if (checksumFile.exists() && !checksumFile.delete()) {
            throw IOException("Could not replace the model checksum file.")
        }
        if (!temporaryFile.renameTo(checksumFile)) {
            throw IOException("Could not finalize the model checksum file.")
        }
    }

    private fun updateDigest(file: File, digest: MessageDigest) {
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
    }

    private fun hashFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        updateDigest(file, digest)
        return digest.digest().toHexString()
    }

    private suspend fun execute(request: Request, consume: (Response) -> Unit) {
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resumeFailure(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            consume(response)
                            continuation.resumeSuccess(Unit)
                        } catch (e: Exception) {
                            response.close()
                            continuation.resumeFailure(e)
                        }
                    }
                }
            )
        }
    }

    private fun CancellableContinuation<Unit>.resumeSuccess(value: Unit) {
        resumeWith(Result.success(value))
    }

    private fun CancellableContinuation<Unit>.resumeFailure(error: Throwable) {
        resumeWith(Result.failure(error))
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { byte -> "%02x".format(byte) }

    class InsufficientModelStorageException : IOException(
        "Not enough storage space to download Gemma 4 E4B."
    )

    class ModelIntegrityException(message: String) : IOException(message)

    private companion object {
        const val BUFFER_SIZE = 1024 * 1024
        const val STORAGE_RESERVE_BYTES = 256L * 1024L * 1024L
        val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+)""")
        val SHA256_HASH = Regex("""[0-9a-fA-F]{64}""")
        val downloadClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }
}
