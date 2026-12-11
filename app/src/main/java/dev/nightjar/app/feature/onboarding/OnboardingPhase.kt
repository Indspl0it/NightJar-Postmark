package dev.nightjar.app.feature.onboarding

/**
 * The result of the notification request on the Ready screen, while notifications are not allowed. Android shows the
 * request at most two times; after that only the system notification settings can allow notifications.
 */
enum class NotificationPrompt {
    /** NightJar did not ask in this session, or notifications are allowed. */
    NOT_ASKED,

    /** The user refused. NightJar can ask again. */
    REFUSED,

    /** The user refused and Android does not show the request again. The switch opens the system settings. */
    BLOCKED,
    ;

    companion object {
        fun of(
            granted: Boolean,
            blocked: Boolean,
        ): NotificationPrompt =
            when {
                granted -> NOT_ASKED
                blocked -> BLOCKED
                else -> REFUSED
            }
    }
}

/**
 * The three phases of the flow: Welcome, Setup (root, Xposed framework, module, reboot) and Ready
 * (notifications, detail level). Each [OnboardingStep] is one phase. The step label and the dots show the phase
 * .
 */
enum class OnboardingPhase(
    val number: Int,
) {
    WELCOME(1),
    SETUP(2),
    FINISH(3),
    ;

    companion object {
        const val COUNT: Int = 3

        fun of(step: OnboardingStep): OnboardingPhase =
            when (step) {
                OnboardingStep.WELCOME -> WELCOME
                OnboardingStep.CHECKS -> SETUP
                OnboardingStep.DONE -> FINISH
            }
    }
}
