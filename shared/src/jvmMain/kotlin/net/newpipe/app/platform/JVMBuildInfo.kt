package net.newpipe.app.platform

import org.koin.core.annotation.Singleton

@Singleton(binds = [BuildInfo::class])
class JVMBuildInfo : BuildInfo {
    override val isReleaseApk: Boolean = false
    // Keep the settings page visible; the updater itself disables actions in development.
    override val supportsAppUpdates: Boolean = true
    override val isDebug: Boolean = false
}
