/* SPDX-License-Identifier: GPL-3.0-or-later */
package net.newpipe.app.platform

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class DesktopUpdateManifest(
    val schema: Int,
    val version: String,
    val asset: String,
    val size: Long,
    val sha256: String,
    val profileSchema: Int
)

internal object DesktopUpdatePackage {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun version(value: String): List<Int> {
        require(Regex("(?:0|[1-9][0-9]{0,5})\\.(?:0|[1-9][0-9]{0,5})\\.(?:0|[1-9][0-9]{0,5})").matches(value))
        return value.split('.').map(String::toInt)
    }
    fun newer(candidate: String, current: String): Boolean {
        val a = version(candidate); val b = version(current)
        return a.zip(b).firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
    }
    fun validate(manifest: DesktopUpdateManifest, tag: String) {
        version(manifest.version)
        require(tag == "v${manifest.version}" && manifest.schema == 1 && manifest.profileSchema == 1)
        require(manifest.asset == "BoitierTube-windows-x64.zip")
        require(manifest.size in 1..(1024L * 1024 * 1024))
        require(Regex("[a-f0-9]{64}").matches(manifest.sha256))
    }

    /** Fresh destination only; bounded extraction; no profile, absolute path, traversal or duplicate entry. */
    fun extract(archive: File, destination: File): File {
        check(!destination.exists())
        Files.createDirectory(destination.toPath())
        val root = destination.canonicalFile.toPath()
        val seen = mutableSetOf<String>()
        var written = 0L
        var count = 0
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                check(++count <= 60000)
                val name = entry.name.replace('\\', '/')
                val parts = name.trimEnd('/').split('/')
                require(parts.first() == "BoitierTube" && parts.none {
                    it.isBlank() || it == "." || it == ".." || ':' in it || it.endsWith('.') || it.endsWith(' ') ||
                        it.any { ch -> ch.code < 32 || ch in "<>\"|?*" } ||
                        Regex("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?").matches(it)
                })
                require(parts.none { it.equals("data", true) || it.equals("profiles", true) || it.equals("NewPipeDesktop", true) })
                require(seen.add(name.lowercase(java.util.Locale.ROOT)))
                val file = root.resolve(name).normalize()
                require(file.startsWith(root))
                if (entry.isDirectory) Files.createDirectories(file) else {
                    Files.createDirectories(file.parent)
                    Files.newOutputStream(file, java.nio.file.StandardOpenOption.CREATE_NEW).use { output ->
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val size = input.read(buffer)
                                if (size < 0) break
                                written += size
                                check(written <= 3L * 1024 * 1024 * 1024)
                                output.write(buffer, 0, size)
                            }
                        }
                    }
                }
            }
        }
        val app = File(destination, "BoitierTube")
        for (path in listOf("BoitierTube.exe", "app/BoitierTube.cfg", "runtime/bin/java.dll")) check(File(app, path).isFile)
        return app
    }
}
