package com.openjarvis.local

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedModelDownloaderTest {
    private val server = MockWebServer()
    private val temporaryDirectory = Files.createTempDirectory("gemma-model-test").toFile()

    @After
    fun tearDown() {
        server.shutdown()
        temporaryDirectory.deleteRecursively()
    }

    @Test
    fun resumesDownloadAndVerifiesInstalledFile() = runBlocking {
        server.start()
        val modelFile = File(temporaryDirectory, "model.litertlm")
        File(temporaryDirectory, "model.litertlm.part").writeText("ab")
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 2-5/6")
                .setBody("cdef")
        )
        val downloader = downloader(modelFile, expectedBytes = 6)

        downloader.download()

        assertEquals("bytes=2-", server.takeRequest().getHeader("Range"))
        assertArrayEquals("abcdef".toByteArray(), modelFile.readBytes())
        assertTrue(downloader.isInstalledModelValid())
    }

    @Test
    fun rejectsIncompleteDownloadAndKeepsPartialForRetry() = runBlocking {
        server.start()
        val modelFile = File(temporaryDirectory, "model.litertlm")
        server.enqueue(MockResponse().setResponseCode(200).setBody("four"))
        val downloader = downloader(modelFile, expectedBytes = 5)

        try {
            downloader.download()
            throw AssertionError("Expected incomplete model download to fail.")
        } catch (expected: java.io.IOException) {
            assertTrue(expected.message.orEmpty().contains("size mismatch"))
        }

        assertFalse(modelFile.exists())
        assertEquals(4L, downloader.partialFile.length())
    }

    @Test
    fun rejectsChangedInstalledFileWhenItsMetadataChanges() = runBlocking {
        server.start()
        val modelFile = File(temporaryDirectory, "model.litertlm")
        server.enqueue(MockResponse().setResponseCode(200).setBody("abcdef"))
        val downloader = downloader(modelFile, expectedBytes = 6)

        downloader.download()
        modelFile.writeText("xxxxxx")
        modelFile.setLastModified(modelFile.lastModified() + 2_000)

        assertFalse(downloader.isInstalledModelValid())
    }

    private fun downloader(modelFile: File, expectedBytes: Long) =
        PinnedModelDownloader(
            downloadUrl = server.url("/model").toString(),
            modelFile = modelFile,
            expectedBytes = expectedBytes,
            availableBytes = { Long.MAX_VALUE },
        )
}
