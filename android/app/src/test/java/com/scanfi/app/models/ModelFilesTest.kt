package com.scanfi.app.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class ModelFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val good = "hello model".toByteArray()
    private val goodSha = ModelFiles.sha256(ByteArrayInputStream(good))

    @Test fun shaOfKnownString() {
        assertEquals("b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9", ModelFiles.sha256(ByteArrayInputStream("hello world".toByteArray())))
    }

    @Test fun installsMissingModel() {
        val dest = File(tmp.root, "a/b/m.bin")
        ModelFiles.ensureInstalled(dest, goodSha) { ByteArrayInputStream(good) }
        assertTrue(dest.readBytes().contentEquals(good))
    }

    @Test fun repairsCorruptInstalledCopy() {
        val dest = tmp.newFile("m.bin"); dest.writeText("garbage")
        ModelFiles.ensureInstalled(dest, goodSha) { ByteArrayInputStream(good) }
        assertTrue(ModelFiles.isValid(dest, goodSha))
    }

    @Test fun doesNotRewriteValidCopy() {
        val dest = tmp.newFile("m.bin"); dest.writeBytes(good)
        var opened = false
        ModelFiles.ensureInstalled(dest, goodSha) { opened = true; ByteArrayInputStream(good) }
        assertFalse(opened)
    }

    @Test fun corruptSourceFailsAndLeavesNothingBehind() {
        val dest = File(tmp.root, "m.bin")
        try {
            ModelFiles.ensureInstalled(dest, goodSha) { ByteArrayInputStream("tampered".toByteArray()) }
            fail("expected ModelIntegrityException")
        } catch (e: ModelIntegrityException) {
            assertFalse(dest.exists())
            assertFalse(File(tmp.root, ".m.bin.tmp").exists())
        }
    }

    @Test fun truncatedSourceIsRejected() {
        val dest = File(tmp.root, "m.bin")
        try {
            ModelFiles.ensureInstalled(dest, goodSha) { ByteArrayInputStream(good.copyOf(3)) }
            fail("expected failure")
        } catch (e: ModelIntegrityException) { assertFalse(dest.exists()) }
    }

    /** The files in the repo's /models folder must match the checksums the app enforces. */
    @Test fun repoModelFilesMatchCatalogChecksums() {
        val modelsDir = listOf(File("../../models"), File("../models"), File("models")).firstOrNull { it.isDirectory }
        org.junit.Assume.assumeTrue("models dir not found from test working dir", modelsDir != null)
        for (m in BundledModel.entries) {
            val f = File(modelsDir, m.assetPath)
            assertTrue("missing ${f.path}", f.isFile)
            assertEquals("size ${m.name}", m.sizeBytes, f.length())
            assertEquals("sha ${m.name}", m.sha256, ModelFiles.sha256(f))
        }
    }
}
