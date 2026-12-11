package dev.nightjar.app.screenshot

import org.junit.Test

/**
 * The screens that have no sample object in the app code yet: the launch overlay, the message filter and the
 * self-test sheet. Each state is a private `@Preview` of production code: a stateless
 * content composable with fixed synthetic state. When a preview is renamed or removed, change its line in [CATALOG].
 * When a screen gets a sample object, give it a test class that draws every state and remove its lines here.
 */
class PreviewCatalogScreenshotTest : ScreenshotTestBase() {
    @Test
    fun launch() = shoot("Launch")

    @Test
    fun messagesFilter() = shoot("MessagesFilter")

    @Test
    fun selfTest() = shoot("SelfTest")

    private fun shoot(vararg screens: String) {
        val shots = CATALOG.filter { it.screen in screens }
        check(shots.isNotEmpty()) { "No preview in the catalog for ${screens.joinToString()}" }
        for (shot in shots) {
            capturePreview(shot.screen, shot.state, shot.fileClass, shot.dark, shot.light, shot.variants)
        }
    }
}

private class PreviewShot(
    val screen: String,
    val state: String,
    val fileClass: String,
    val dark: String?,
    val light: String? = null,
    val variants: List<ShotVariant> = ShotVariant.CORE,
)

private const val SELF_TEST = "feature.health.SelfTestSheetKt"

private val CATALOG: List<PreviewShot> =
    listOf(
        PreviewShot("Launch", "overlay", "feature.onboarding.LaunchScreenKt", "LaunchScreenPreview"),
        PreviewShot("MessagesFilter", "ready", "feature.messages.FilterScreenKt", "FilterDarkPreview", "FilterLightPreview"),
        PreviewShot("SelfTest", "picker", SELF_TEST, "SelfTestPickerDarkPreview"),
        PreviewShot("SelfTest", "report", SELF_TEST, "SelfTestReportDarkPreview", "SelfTestReportLightPreview"),
        PreviewShot("SelfTest", "section", SELF_TEST, null, "SelfTestSectionLightPreview"),
    )
