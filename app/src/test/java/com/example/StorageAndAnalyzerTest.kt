package com.example

import com.example.core.preferences.ConflictPolicy
import com.example.core.storage.FileSystemRepository
import com.example.core.storage.HashUtils
import com.example.feature.analyzer.StorageAnalyzerRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class StorageAndAnalyzerTest {

    @Test
    fun `hash utils computes exact MD5 SHA1 and SHA256`() = runTest {
        val dir = createTempDirectory("hash_test").toFile()
        try {
            val f = File(dir, "abc.txt").apply { writeText("abc") }
            val hashes = HashUtils.computeHashes(f)
            assertEquals("900150983cd24fb0d6963f7d28e17f72", hashes.md5)
            assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", hashes.sha1)
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hashes.sha256)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `storage analyzer detects exact duplicates and empty folders`() = runTest {
        val fsRepo = FileSystemRepository(null)
        val analyzer = StorageAnalyzerRepository(null, fsRepo)
        val dir = createTempDirectory("analyzer_test").toFile()
        try {
            File(dir, "copy1.txt").writeText("identical payload 12345")
            File(dir, "copy2.txt").writeText("identical payload 12345")
            File(dir, "unique.txt").writeText("different payload")
            File(dir, "empty_sub").mkdirs()

            val report = analyzer.analyzeDirectory(dir, includeDuplicates = true)
            assertEquals(1, report.duplicateGroups.size)
            assertEquals(2, report.duplicateGroups.first().files.size)
            assertEquals(1, report.emptyFolders.size)
            assertEquals("empty_sub", report.emptyFolders.first().name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `filesystem copy respects KEEP_BOTH conflict policy`() = runTest {
        val fsRepo = FileSystemRepository(null)
        val dir = createTempDirectory("fs_conflict").toFile()
        try {
            val srcDir = File(dir, "src").apply { mkdirs() }
            val destDir = File(dir, "dest").apply { mkdirs() }
            val srcFile = File(srcDir, "photo.jpg").apply { writeText("new-content") }
            File(destDir, "photo.jpg").writeText("existing-content")

            val count = fsRepo.copyOrMove(
                sources = listOf(fsRepo.fileToNode(srcFile)),
                destinationDirPath = destDir.absolutePath,
                move = false,
                conflictPolicy = ConflictPolicy.KEEP_BOTH,
                onProgress = {}
            ).getOrThrow()

            assertEquals(1, count)
            assertTrue(File(destDir, "photo.jpg").exists())
            assertTrue(File(destDir, "photo (1).jpg").exists())
            assertEquals("existing-content", File(destDir, "photo.jpg").readText())
            assertEquals("new-content", File(destDir, "photo (1).jpg").readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
