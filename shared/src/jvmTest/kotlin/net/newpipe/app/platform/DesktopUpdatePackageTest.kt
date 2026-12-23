/* SPDX-License-Identifier: GPL-3.0-or-later */
package net.newpipe.app.platform

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopUpdatePackageTest {
    @Test fun versionsAreNumericStrictAndNeverDowngrade() {
        assertTrue(DesktopUpdatePackage.newer("0.30.0", "0.29.4"))
        assertTrue(DesktopUpdatePackage.newer("0.29.10", "0.29.9"))
        assertFalse(DesktopUpdatePackage.newer("0.29.4", "0.29.4"))
        assertFalse(DesktopUpdatePackage.newer("0.29.3", "0.29.4"))
        for (version in listOf("v0.29.5", "0.29", "0.29.5-beta", "00.29.5", "9999999.0.0")) {
            assertFailsWith<IllegalArgumentException> { DesktopUpdatePackage.version(version) }
        }
    }
    @Test fun manifestRequiresExactTagAssetDigestSizeAndCompatibleProfile() {
        val valid = DesktopUpdateManifest(1, "0.29.5", "BoitierTube-windows-x64.zip", 123, "a".repeat(64), 1)
        DesktopUpdatePackage.validate(valid, "v0.29.5")
        for (bad in listOf(valid.copy(schema = 2), valid.copy(profileSchema = 2), valid.copy(size = 0),
            valid.copy(asset = "https://example.com/package.zip"), valid.copy(sha256 = "invalid"))) {
            assertFailsWith<IllegalArgumentException> { DesktopUpdatePackage.validate(bad, "v0.29.5") }
        }
        assertFailsWith<IllegalArgumentException> { DesktopUpdatePackage.validate(valid, "v0.29.6") }
    }
    @Test fun freshExtractionRequiresCompleteApplicationAndPreservesNeighboringProfile() {
        val root = Files.createTempDirectory("update-extract-").toFile()
        val profile = File(root, "data/private.txt").apply { parentFile.mkdirs(); writeText("keep") }
        val zip = archive(root, listOf("BoitierTube/BoitierTube.exe", "BoitierTube/app/BoitierTube.cfg", "BoitierTube/runtime/bin/java.dll"))
        val destination = File(root, "new")
        val app = DesktopUpdatePackage.extract(zip, destination)
        assertTrue(File(app, "BoitierTube.exe").isFile)
        assertEquals("keep", profile.readText())
        assertFailsWith<IllegalStateException> { DesktopUpdatePackage.extract(zip, destination) }
    }
    @Test fun malformedArchivesNeverEscapeOrImportProfiles() {
        for (name in listOf("../outside", "BoitierTube/../../outside", "/BoitierTube/x", "BoitierTube/C:/x",
            "BoitierTube/data/newpipe.db", "BoitierTube/profiles/one", "BoitierTube/../outside")) {
            val root = Files.createTempDirectory("update-reject-").toFile()
            val zip = archive(root, listOf(name))
            assertFailsWith<IllegalArgumentException> { DesktopUpdatePackage.extract(zip, File(root, "new")) }
            assertFalse(File(root, "outside").exists())
        }
    }
    @Test fun caseCollisionsAndIncompletePackagesAreRejected() {
        val root = Files.createTempDirectory("update-case-").toFile()
        assertFailsWith<IllegalArgumentException> {
            DesktopUpdatePackage.extract(archive(root, listOf("BoitierTube/A", "BoitierTube/a")), File(root, "one"))
        }
        assertFailsWith<IllegalStateException> {
            DesktopUpdatePackage.extract(archive(root, listOf("BoitierTube/readme.txt")), File(root, "two"))
        }
    }
    @Test fun handoffSerializesDefaultsRequiredByTheWindowsHelper() {
        val request = UpdateHandoff(1, "base", "new.exe", "old.exe", "0.29.5",
            "versions/00000000-0000-0000-0000-000000000000/BoitierTube", null)
        val encoded = DesktopUpdatePackage.json.encodeToString(request)
        assertTrue(encoded.contains("\"timeoutSeconds\":120"))
        assertTrue(encoded.contains("\"portableRoot\":null"))
        assertEquals(request, DesktopUpdatePackage.json.decodeFromString<UpdateHandoff>(encoded))
    }
    @Test fun permanentDisplayNamePrefersTheNewExecutableButAcceptsTheLegacyBridge() {
        val root = Files.createTempDirectory("update-brand-").toFile()
        val old = File(root, "BoitierTube.exe").apply { writeText("legacy") }
        assertEquals(old, DesktopUpdateRuntime.executable(root))
        val current = File(root, "Boitier Youtube Media.exe").apply { writeText("current") }
        assertEquals(current, DesktopUpdateRuntime.executable(root))
    }
    private fun archive(root: File, names: List<String>): File = File(root, "input-${System.nanoTime()}.zip").also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            names.forEach { out.putNextEntry(ZipEntry(it)); out.write("test".toByteArray()); out.closeEntry() }
        }
    }
}
