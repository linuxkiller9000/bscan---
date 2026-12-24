package com.scanfi.app.core.update

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The delta applier, exercised against a patch made by `tools/mkdelta.py` from a fixed pair of files.
 *
 * The fixture is committed (old.bin, patch.bin, new.bin) so this runs everywhere without a generator, and the first
 * test is the only one that matters for correctness: applying the patch to the old file must give exactly the new
 * file. The rest are the ways a patch can be wrong, each of which must fail loudly instead of writing a file that
 * only breaks later at install time.
 */
class DeltaPatchTest {

    private fun resource(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("delta/$name")!!.readBytes()

    private fun temp(bytes: ByteArray, name: String): File =
        File.createTempFile(name, ".bin").apply { writeBytes(bytes) }

    private fun apply(old: ByteArray, patch: ByteArray): ByteArray {
        val oldFile = temp(old, "old")
        val patchFile = temp(patch, "patch")
        val out = File.createTempFile("out", ".bin").apply { delete() }
        DeltaPatch.apply(oldFile, patchFile, out)
        return out.readBytes()
    }

    @Test
    fun `applying the patch reproduces the new file exactly`() {
        val result = apply(resource("old.bin"), resource("patch.bin"))
        assertArrayEquals(resource("new.bin"), result)
    }

    @Test
    fun `a truncated patch is refused`() {
        val patch = resource("patch.bin")
        for (cut in intArrayOf(0, 20, 38, patch.size / 2, patch.size - 1)) {
            try {
                apply(resource("old.bin"), patch.copyOf(cut))
                fail("a patch cut to $cut bytes was accepted")
            } catch (e: DeltaPatch.PatchException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }

    @Test
    fun `a patch with the wrong magic is refused`() {
        val patch = resource("patch.bin").copyOf()
        patch[0] = 'X'.code.toByte()
        try {
            apply(resource("old.bin"), patch)
            fail("a patch with the wrong magic was accepted")
        } catch (e: DeltaPatch.PatchException) {
            assertTrue(e.message!!.contains("not a BScan delta patch"))
        }
    }

    @Test
    fun `a patch that claims an impossible size is refused`() {
        val patch = resource("patch.bin").copyOf()
        // 2 GiB declared in the new-size field, far above the 512 MB cap.
        patch[6] = 0; patch[7] = 0; patch[8] = 0; patch[9] = 0x80.toByte()
        try {
            apply(resource("old.bin"), patch)
            fail("an impossible size was accepted")
        } catch (e: DeltaPatch.PatchException) {
            assertTrue(e.message!!.contains("impossible size"))
        }
    }

    @Test
    fun `a patch whose lengths do not add up is refused`() {
        val patch = resource("patch.bin").copyOf()
        // Bump the declared uncompressed diff length by one: the header no longer agrees with itself.
        patch[18] = (patch[18] + 1).toByte()
        try {
            apply(resource("old.bin"), patch)
            fail("a patch with inconsistent lengths was accepted")
        } catch (e: DeltaPatch.PatchException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun `a missing old file is refused instead of producing nonsense`() {
        val patchFile = temp(resource("patch.bin"), "patch")
        val out = File.createTempFile("out", ".bin").apply { delete() }
        try {
            DeltaPatch.apply(File("/nonexistent/installed.apk"), patchFile, out)
            fail("a missing old file was accepted")
        } catch (e: DeltaPatch.PatchException) {
            assertTrue(e.message!!.contains("installed app file"))
        }
    }
}
