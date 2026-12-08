package app.ninetraits.offline

import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class OfflineSmokeTest {
    @get:Rule val device = createAndroidComposeRule<MainActivity>()

    @Test
    fun lookupImportClipboardAndUndo() {
        lateinit var model: PlannerViewModel
        device.runOnIdle { model = ViewModelProvider(device.activity)[PlannerViewModel::class.java] }
        val knownCode = "0241942d4003f44074113fc438418000TFTSet19"
        device.onNodeWithTag("import-open").performSemanticsAction(SemanticsActions.OnClick)
        device.onNodeWithTag("code-input").performTextInput(knownCode)
        device.onNodeWithTag("code-confirm").performSemanticsAction(SemanticsActions.OnClick)
        device.waitUntil(45_000) {
            (model.computation.value?.result as? Result.Owned)?.current?.score == 10
        }
        device.onNodeWithTag("plan-page").performScrollToNode(hasTestTag("copy-code"))
        device.onAllNodesWithTag("copy-code")[0].performSemanticsAction(SemanticsActions.OnClick)
        val clipboard = device.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        var code = ""
        device.waitUntil(10_000) {
            device.runOnIdle { code = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }
            code == knownCode
        }
        device.onNodeWithTag("nav-HEROES").performSemanticsAction(SemanticsActions.OnClick)
        device.onNodeWithTag("owned-count").assertIsDisplayed()
        device.waitUntil(20_000) {
            device.onAllNodesWithTag("portrait-Mel", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        device.onNodeWithTag("nav-SETTINGS").performSemanticsAction(SemanticsActions.OnClick)
        device.onNodeWithTag("language-ENGLISH").performSemanticsAction(SemanticsActions.OnClick)
        device.onNodeWithTag("new-round").performSemanticsAction(SemanticsActions.OnClick)
        device.onNodeWithText("Undo").performSemanticsAction(SemanticsActions.OnClick)
        device.activityRule.scenario.recreate()
        device.onNodeWithTag("nav-HEROES").performSemanticsAction(SemanticsActions.OnClick)
        device.onNodeWithTag("owned-count").assertIsDisplayed()
        device.onNodeWithText("0 / 9 deployed").assertDoesNotExist()
    }
}
