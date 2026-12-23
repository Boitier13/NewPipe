/* SPDX-License-Identifier: GPL-3.0-or-later */
package net.newpipe.app.platform

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import net.newpipe.app.BuildConfig

@Serializable
internal data class UpdatePointer(val version: String, val directory: String)
@Serializable
internal data class UpdateHandoff(
    val pid: Long,
    val base: String,
    val executable: String,
    val previous: String,
    val version: String,
    val directory: String,
    val portableRoot: String?,
    val timeoutSeconds: Int = 120
)

/** Stable launcher: original MSI/ZIP binaries and user profiles are never replaced. */
object DesktopUpdateRuntime {
    internal fun executable(root: File): File = listOf("Boitier Youtube Media.exe", "BoitierTube.exe")
        .map { File(root, it) }.firstOrNull { it.isFile } ?: File(root, "Boitier Youtube Media.exe")
    internal fun imageRoot(): File = File(System.getProperty("java.home")).parentFile.canonicalFile
    internal fun base(): File = (System.getenv("BOITIERTUBE_UPDATE_BASE")?.let(::File) ?: imageRoot()).canonicalFile
    internal fun enabled(): Boolean = runCatching {
        WindowsAppPaths.isWindows && executable(imageRoot()).isFile && executable(base()).isFile
    }.getOrDefault(false)
    internal fun cache(): File {
        val local = System.getenv("LOCALAPPDATA") ?: error("LOCALAPPDATA absent")
        val hash = MessageDigest.getInstance("SHA-256").digest(base().path.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return File(local, "BoitierTubeUpdates/$hash").also { check(it.mkdirs() || it.isDirectory) }
    }
    internal fun managedDirectory(relative: String): File {
        require(Regex("versions/[a-f0-9-]{36}/BoitierTube").matches(relative))
        val root = cache().canonicalFile.toPath()
        return File(cache(), relative).canonicalFile.also { require(it.toPath().startsWith(root)) }
    }

    /** Called before profile initialization. A failed/malformed pointer never searches another profile. */
    fun redirectIfUpdated(): Boolean {
        if (!enabled() || System.getenv("BOITIERTUBE_UPDATE_CHILD") == "1") return false
        return runCatching {
            val pointer = File(cache(), "active.json")
            if (!pointer.isFile) return false
            require(pointer.length() <= 4096)
            val active = DesktopUpdatePackage.json.decodeFromString<UpdatePointer>(pointer.readText().trimStart('\uFEFF'))
            if (!DesktopUpdatePackage.newer(active.version, BuildConfig.VERSION_NAME)) return false
            val exe = executable(managedDirectory(active.directory))
            check(exe.isFile)
            ProcessBuilder(exe.path).apply {
                directory(exe.parentFile)
                environment()["BOITIERTUBE_UPDATE_CHILD"] = "1"
                environment()["BOITIERTUBE_UPDATE_BASE"] = base().path
            }.start()
            true
        }.getOrElse {
            runCatching {
                JVMDownloadController.appendLogLine(File(cache(), "update.log"), "idle : lancement de la version de base ; sélection indisponible")
            }
            false
        }
    }

    /** Only called once UI and database are usable; not a promise that every feature was exercised. */
    fun acknowledgeStartup() {
        if (!enabled()) return
        val raw = System.getenv("BOITIERTUBE_UPDATE_REQUEST") ?: return
        runCatching {
            val request = File(raw).canonicalFile
            require(request.parentFile.parentFile == File(cache(), "sessions").canonicalFile)
            require(request.name == "request.json" && request.length() <= 32768)
            val handoff = DesktopUpdatePackage.json.decodeFromString<UpdateHandoff>(request.readText())
            require(handoff.base == base().path && handoff.version == BuildConfig.VERSION_NAME)
            require(File(handoff.executable).canonicalFile in listOf("Boitier Youtube Media.exe", "BoitierTube.exe")
                .map { File(imageRoot(), it).canonicalFile })
            File(request.parentFile, "ready").writeText(BuildConfig.VERSION_NAME)
            JVMDownloadController.appendLogLine(File(cache(), "update.log"), "relancé après mise à jour : interface et base disponibles")
        }
    }
}
