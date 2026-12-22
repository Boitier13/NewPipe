/* SPDX-License-Identifier: GPL-3.0-or-later */
package net.newpipe.app.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class DesktopUpdatePhase { IDLE, CHECKING, AVAILABLE, DOWNLOADING, READY, INSTALLING, ERROR, DISABLED }
data class DesktopUpdateState(
    val phase: DesktopUpdatePhase = DesktopUpdatePhase.IDLE,
    val version: String? = null,
    val progress: Float = 0f,
    val message: String = "Aucune vérification effectuée."
)

interface UpdateActions {
    val state: StateFlow<DesktopUpdateState> get() = unsupportedUpdates
    fun checkForUpdates()
    fun downloadUpdate() {}
    fun installUpdate() {}
    fun startAutomaticChecks() {}
}
private val unsupportedUpdates = MutableStateFlow(DesktopUpdateState(DesktopUpdatePhase.DISABLED,
    message = "Les mises à jour ne sont pas disponibles sur cette plateforme."))
internal object NoOpUpdateActions : UpdateActions {
    override fun checkForUpdates() = Unit
}
