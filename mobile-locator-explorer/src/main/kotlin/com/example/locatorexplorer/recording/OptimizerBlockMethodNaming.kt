package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.LocatorKeyExtractor

/** Stable method names from recorded blocks (recording wins over model names). */
object OptimizerBlockMethodNaming {

    fun inferMethodName(block: String): String {
        val blob = block.lowercase()
        val ids = LocatorKeyExtractor.resourceIdsFromText(block)
            .map { LocatorKeyExtractor.simpleName(it).lowercase() }

        fun hasId(vararg tokens: String): Boolean =
            tokens.any { t -> ids.any { id -> id.contains(t) } || blob.contains(t) }

        when {
            hasId("home_signed_out_state_signin_or_join", "signin_or_join") ->
                return "tapSignIn"
            hasId("sign_in_need_help", "sign_in_need_help_list") ->
                return "tapNeedHelpSigningIn"
            hasId("need_help_create_password", "need_to_activate") ||
                blob.contains("need to activate your account") ->
                return "tapNeedToActivateYourAccount"
            hasId("activate_my_account_member_number", "member_number_input") &&
                block.contains("sendKeys", ignoreCase = true) ->
                return "enterMemberNumber"
            hasId("first_name_input") && block.contains("sendKeys", ignoreCase = true) ->
                return "enterFirstName"
            hasId("last_name_input") && block.contains("sendKeys", ignoreCase = true) ->
                return "enterLastName"
            hasId("activate_my_account_continue_button", "continue_button") &&
                (block.contains("click", ignoreCase = true)) ->
                return "tapContinue"
            hasId("password_input") && block.contains("sendKeys", ignoreCase = true) &&
                !hasId("confirm_password_input", "confirm_change_password", "new_password") ->
                return "enterPassword"
            hasId("confirm_password_input") && block.contains("sendKeys", ignoreCase = true) ->
                return "enterConfirmPassword"
            hasId("activate_my_account_step_two_submit", "step_two_submit") ->
                return "tapSubmit"
            hasId("notification_close_button") ->
                return "dismissNotificationCloseIfPresent"
            hasId("mfa_nudge_close") ->
                return "dismissMfaNudgeIfPresent"
            hasId("account") && block.contains("click", ignoreCase = true) &&
                !hasId("activate_my_account") ->
                return "tapAccountTab"
            hasId("profile_image_view") ->
                return "tapProfileImage"
            hasId("elite_status_background") ->
                return if (block.contains("visible", ignoreCase = true)) {
                    "verifyEliteStatusDisplayed"
                } else {
                    "tapEliteStatusBackground"
                }
            hasId("profile_hub_user_menu", "profile_hub_user_menu_options") ->
                return "tapProfileHubUserMenuOption"
            hasId("profile_hub_menu_name_text_view") && blob.contains("security") ->
                return "tapSecurityMenuOption"
            hasId("new_password_edit_text") && block.contains("sendKeys", ignoreCase = true) ->
                return "enterNewPassword"
            hasId("confirm_change_password") && block.contains("sendKeys", ignoreCase = true) ->
                return "enterConfirmChangePassword"
            hasId("button_text_view") && blob.contains("submit") ->
                return "tapSubmitChangePassword"
        }

        return RecordedBlockLift.inferMethodName(block)
    }
}