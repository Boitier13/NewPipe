/* SPDX-License-Identifier: GPL-3.0-or-later */
package net.newpipe.app.platform

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import net.newpipe.app.extensions.settingsModule
import net.newpipe.app.extensions.withKoin
import net.newpipe.app.screen.settings.SettingsHomeScreenContent
import net.newpipe.app.screen.settings.model.SettingsCategory
import net.newpipe.app.screen.settings.model.SettingsCategoryType
import net.newpipe.app.viewmodel.settings.SettingsViewModel
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.settings_category_updates_title
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class DesktopUpdatesVisibilityTest {
    @Test fun desktopSettingsExposeUpdatesWithoutPretendingToBeAnApk() {
        val build = JVMBuildInfo()
        assertFalse(build.isReleaseApk)
        assertTrue(build.supportsAppUpdates)
        val visible = SettingsViewModel(build).categories.value
        assertTrue(SettingsCategoryType.UPDATES in visible)
        assertFalse(SettingsCategoryType.DEBUG in visible)
    }

    @Test fun actualDesktopCategoryListDisplaysAClickableUpdateEntry() = runComposeUiTest {
        var clicked = false
        val categories = SettingsViewModel(JVMBuildInfo()).categories.value.map { type ->
            SettingsCategory(type.title, type.icon, onClick = {
                if (type == SettingsCategoryType.UPDATES) clicked = true
            })
        }
        withKoin(
            modules = listOf(settingsModule()),
            content = { SettingsHomeScreenContent(categories = categories) },
            onContent = {
                onNodeWithText(getString(Res.string.settings_category_updates_title))
                    .performScrollTo().assertIsDisplayed().performClick()
                assertTrue(clicked)
            }
        )
    }
}
