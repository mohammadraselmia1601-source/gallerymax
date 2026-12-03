package com.example

import com.example.feature.archive.ArchiveCompressionLevel
import com.example.feature.archive.ArchiveCreateOptions
import com.example.feature.archive.ArchiveEngine
import com.example.feature.archive.ArchiveOutputFormat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ArchiveEngineTest {

    @Test(expected = SecurityException::class)
    fun `resolveSafeDestination blocks zip slip path traversal`() {
        val engine = ArchiveEngine(null)
        val dest = createTempDirectory("zip_dest").toFile()
        try {
            engine.resolveSafeDestination(dest, "../../etc/passwd")
        } finally {
            dest.deleteRecursively()
        }
    }

    @Test
    fun `create inspect and extract encrypted ZIP archive`() = runTest {
        val engine = ArchiveEngine(null)
        val work = createTempDirectory("archive_zip").toFile()
        try {
            val srcDir = File(work, "src").apply { mkdirs() }
            val f1 = File(srcDir, "hello.txt").apply { writeText("RM GALLERY Archive Content") }
            val outDir = File(work, "out").apply { mkdirs() }

            val created = engine.createArchive(
                sources = listOf(f1),
                destinationDir = outDir,
                options = ArchiveCreateOptions(
                    format = ArchiveOutputFormat.ZIP,
                    compressionLevel = ArchiveCompressionLevel.NORMAL,
                    outputName = "test_secret",
                    password = "pw123",
                    useAes256 = true
                ),
                onProgress = {}
            ).getOrThrow()

            assertTrue(created.exists())
            val inspection = engine.inspectArchive(created, "pw123").getOrThrow()
            assertEquals("ZIP", inspection.formatName)
            assertEquals(1, inspection.totalFiles)
            assertTrue(inspection.isEncrypted)

            val extractDir = File(work, "extracted")
            val count = engine.extractArchive(created, extractDir, "pw123", null) {}.getOrThrow()
            assertEquals(1, count)
            assertEquals("RM GALLERY Archive Content", File(extractDir, "hello.txt").readText())
        } finally {
            work.deleteRecursively()
        }
    }

    @Test
    fun `create and extract 7Z and TAR_GZ archives`() = runTest {
        val engine = ArchiveEngine(null)
        val work = createTempDirectory("archive_multi").toFile()
        try {
            val src = File(work, "notes.md").apply { writeText("# Notes\nArchive test") }
            val outDir = File(work, "out").apply { mkdirs() }

            val sevenZ = engine.createArchive(
                sources = listOf(src),
                destinationDir = outDir,
                options = ArchiveCreateOptions(
                    format = ArchiveOutputFormat.SEVEN_Z,
                    compressionLevel = ArchiveCompressionLevel.NORMAL,
                    outputName = "bundle_7z"
                ),
                onProgress = {}
            ).getOrThrow()
            val ex7z = File(work, "ex_7z")
            engine.extractArchive(sevenZ, ex7z, null, null) {}.getOrThrow()
            assertEquals("# Notes\nArchive test", File(ex7z, "notes.md").readText())

            val tarGz = engine.createArchive(
                sources = listOf(src),
                destinationDir = outDir,
                options = ArchiveCreateOptions(
                    format = ArchiveOutputFormat.TAR_GZ,
                    compressionLevel = ArchiveCompressionLevel.NORMAL,
                    outputName = "bundle_tgz"
                ),
                onProgress = {}
            ).getOrThrow()
            val exTgz = File(work, "ex_tgz")
            engine.extractArchive(tarGz, exTgz, null, null) {}.getOrThrow()
            assertEquals("# Notes\nArchive test", File(exTgz, "notes.md").readText())
        } finally {
            work.deleteRecursively()
        }
    }
}
