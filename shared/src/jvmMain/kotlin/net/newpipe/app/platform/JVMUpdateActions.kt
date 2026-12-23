/* SPDX-License-Identifier: GPL-3.0-or-later */
package net.newpipe.app.platform

import com.russhwolf.settings.Settings
import java.io.File
import java.io.Flushable
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import net.newpipe.app.BuildConfig
import net.newpipe.app.model.DownloadStatus
import net.newpipe.app.preferences.UpdatePreferences
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.core.annotation.Singleton

@Singleton(binds = [UpdateActions::class])
class JVMUpdateActions(private val settings: Settings, private val downloads: DownloadController) : UpdateActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean()
    private val scheduled = AtomicBoolean()
    private val mutable = MutableStateFlow(DesktopUpdateState())
    override val state = mutable.asStateFlow()
    private var offer: DesktopUpdateManifest? = null
    private var assetUrl: String? = null
    private var prepared: File? = null
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            check(url.scheme == "https" && url.host in setOf("api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            chain.proceed(chain.request())
        }.build()

    private fun publish(phase: DesktopUpdatePhase, message: String, version: String? = offer?.version, progress: Float = 0f) {
        mutable.value = DesktopUpdateState(phase, version, progress, message)
        runCatching {
            if (DesktopUpdateRuntime.enabled()) JVMDownloadController.appendLogLine(File(DesktopUpdateRuntime.cache(), "update.log"),
                "${phase.name.lowercase()} : $message")
        }
    }
    private fun action(block: suspend () -> Unit) {
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (!DesktopUpdateRuntime.enabled()) publish(DesktopUpdatePhase.DISABLED, "Mises à jour désactivées en développement ou hors Windows.")
                else block()
            } catch (_: Exception) {
                publish(if (prepared == null) DesktopUpdatePhase.ERROR else DesktopUpdatePhase.READY,
                    "Opération interrompue. Terminez les téléchargements et réessayez. Si Windows bloque le script, consultez helper.log sans modifier sa politique de sécurité. Votre version est conservée.")
            } finally { busy.set(false) }
        }
    }
    override fun startAutomaticChecks() {
        if (!scheduled.compareAndSet(false, true)) return
        scope.launch {
            if (!DesktopUpdateRuntime.enabled()) {
                publish(DesktopUpdatePhase.DISABLED, "Mises à jour désactivées en développement ou hors Windows.")
                return@launch
            }
            delay(12000)
            while (true) {
                if (settings.getBoolean(UpdatePreferences.KEY_UPDATE_APP, UpdatePreferences.DEFAULT_UPDATE_APP) &&
                    state.value.phase in setOf(DesktopUpdatePhase.IDLE, DesktopUpdatePhase.ERROR)) checkForUpdates()
                delay(6 * 60 * 60 * 1000L)
            }
        }
    }
    override fun checkForUpdates() = action {
        if (prepared != null) return@action
        publish(DesktopUpdatePhase.CHECKING, "Vérification des mises à jour…")
        val release = request("https://api.github.com/repos/Boitier13/NewPipe/releases/latest", allowMissing = true)
        if (release == null) {
            publish(DesktopUpdatePhase.IDLE, "Aucune version officielle avec mise à jour disponible.", version = null)
            return@action
        }
        val data = DesktopUpdatePackage.json.parseToJsonElement(release).jsonObject
        check(data["draft"]?.jsonPrimitive?.boolean == false && data["prerelease"]?.jsonPrimitive?.boolean == false)
        val tag = data.getValue("tag_name").jsonPrimitive.content
        val assets = data.getValue("assets").jsonArray.map { it.jsonObject }
        val manifestAsset = assets.single { it["name"]?.jsonPrimitive?.content == "latest.json" }
        val manifestUrl = assetLocation(manifestAsset, tag, "latest.json")
        val text = request(manifestUrl)!!
        check(digest(text.toByteArray(Charsets.UTF_8)) == manifestAsset.getValue("digest").jsonPrimitive.content.removePrefix("sha256:"))
        val manifest = DesktopUpdatePackage.json.decodeFromString<DesktopUpdateManifest>(text)
        DesktopUpdatePackage.validate(manifest, tag)
        if (!DesktopUpdatePackage.newer(manifest.version, BuildConfig.VERSION_NAME)) {
            publish(DesktopUpdatePhase.IDLE, "Boitier Youtube Media est à jour.", version = null)
            return@action
        }
        val archive = assets.single { it["name"]?.jsonPrimitive?.content == manifest.asset }
        check(archive.getValue("size").jsonPrimitive.long == manifest.size)
        check(archive.getValue("digest").jsonPrimitive.content == "sha256:${manifest.sha256}")
        assetUrl = assetLocation(archive, tag, manifest.asset)
        offer = manifest
        publish(DesktopUpdatePhase.AVAILABLE, "Version ${manifest.version} disponible (${manifest.size / 1048576} Mo). Aucun téléchargement sans votre accord.")
    }
    private fun assetLocation(asset: JsonObject, tag: String, name: String): String {
        require(Regex("v[0-9]+\\.[0-9]+\\.[0-9]+").matches(tag))
        val expected = "https://github.com/Boitier13/NewPipe/releases/download/$tag/$name"
        check(asset.getValue("browser_download_url").jsonPrimitive.content == expected)
        return expected
    }
    private fun request(url: String, allowMissing: Boolean = false): String? {
        val call = client.newCall(Request.Builder().url(url).header("User-Agent", "BoitierTube-Updater").build())
        call.timeout().timeout(60, TimeUnit.SECONDS)
        call.execute().use { response ->
            if (allowMissing && response.code == 404) return null
            check(response.isSuccessful)
            val bytes = response.body.byteStream().use { it.readNBytes(262145) }
            require(bytes.size <= 262144)
            return bytes.decodeToString(throwOnInvalidSequence = true)
        }
    }
    override fun downloadUpdate() = action {
        val manifest = offer ?: return@action
        if (prepared != null) return@action
        publish(DesktopUpdatePhase.DOWNLOADING, "Téléchargement de ${manifest.version}…")
        val folder = File(DesktopUpdateRuntime.cache(), "versions/${UUID.randomUUID()}")
        check(folder.mkdirs())
        check(folder.usableSpace >= manifest.size * 4) { "Espace insuffisant pour préparer la version sans remplacer l’ancienne." }
        val archive = File(folder, "package.part")
        val hash = MessageDigest.getInstance("SHA-256")
        client.newCall(Request.Builder().url(checkNotNull(assetUrl)).header("User-Agent", "BoitierTube-Updater").build()).execute().use { response ->
            check(response.isSuccessful)
            var received = 0L
            var last = 0L
            archive.outputStream().use { output ->
                response.body.byteStream().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        received += n
                        require(received <= manifest.size)
                        hash.update(buffer, 0, n); output.write(buffer, 0, n)
                        val now = System.currentTimeMillis()
                        if (now - last >= 1000) {
                            last = now
                            val progress = received.toFloat() / manifest.size
                            publish(DesktopUpdatePhase.DOWNLOADING, "Téléchargement : ${(progress * 100).toInt()} %", progress = progress)
                        }
                    }
                }
            }
            check(received == manifest.size && hex(hash.digest()) == manifest.sha256)
        }
        val extracted = DesktopUpdatePackage.extract(archive, File(folder, "payload"))
        val finalApp = File(folder, "BoitierTube")
        Files.move(extracted.toPath(), finalApp.toPath())
        prepared = finalApp
        publish(DesktopUpdatePhase.READY, "Version vérifiée et prête. Enregistrez votre travail avant de confirmer le redémarrage.", progress = 1f)
    }
    override fun installUpdate() = action {
        val app = prepared ?: return@action
        check(downloads.tasks.value.none { it.status in setOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.MUXING, DownloadStatus.TRANSCODING) })
        (settings as? Flushable)?.flush()
        val session = File(DesktopUpdateRuntime.cache(), "sessions/${UUID.randomUUID()}").also { check(it.mkdirs()) }
        val helper = File(session, "activate.ps1")
        javaClass.getResourceAsStream("/boitiertube-update.ps1")!!.use { input -> helper.outputStream().use { input.copyTo(it) } }
        val request = UpdateHandoff(ProcessHandle.current().pid(), DesktopUpdateRuntime.base().path,
            DesktopUpdateRuntime.executable(app).canonicalPath, DesktopUpdateRuntime.executable(DesktopUpdateRuntime.imageRoot()).path,
            checkNotNull(offer).version, app.relativeTo(DesktopUpdateRuntime.cache()).invariantSeparatorsPath,
            System.getenv("BOITIERTUBE_PORTABLE_ROOT"))
        val file = File(session, "request.json").apply { writeText(DesktopUpdatePackage.json.encodeToString(request)) }
        val powershell = File(System.getenv("SystemRoot"), "System32/WindowsPowerShell/v1.0/powershell.exe")
        ProcessBuilder(powershell.path, "-NoProfile", "-NonInteractive", "-File", helper.path, "-Request", file.path)
            .redirectOutput(File(session, "helper.log")).redirectErrorStream(true).start()
        repeat(50) {
            if (!File(session, "waiting").isFile) delay(100)
        }
        check(File(session, "waiting").isFile)
        // UI performs an explicit full exit, never minimize-to-tray.
        publish(DesktopUpdatePhase.INSTALLING, "Redémarrage demandé. L’ancienne version reste conservée.")
    }
    private fun digest(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
}
