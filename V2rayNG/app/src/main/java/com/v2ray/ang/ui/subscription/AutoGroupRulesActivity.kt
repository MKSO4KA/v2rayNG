package com.v2ray.ang.ui.subscription

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.v2ray.ang.ui.base.BaseComponentActivity
import kotlinx.coroutines.launch

/**
 * The auto-group rules editor of a subscription, opened from [SubEditActivity] with the
 * subscription id in the `subId` extra.
 *
 * The activity only routes events into [AutoGroupRulesViewModel] and finishes itself; the durable
 * state of the screen (rules, the open draft, the preview) lives in the ViewModel, and the work
 * that reaches storage or the rules provider runs on [kotlinx.coroutines.Dispatchers.IO] inside it.
 */
class AutoGroupRulesActivity : BaseComponentActivity() {
    private val subId by lazy { intent.getStringExtra("subId").orEmpty() }
    private val viewModel: AutoGroupRulesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.load(subId)
    }

    @Composable
    override fun ScreenContent() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        AutoGroupRulesScreen(
            state = state,
            onBackClick = {
                if (viewModel.state.value.editor != null) viewModel.cancelEdit() else finish()
            },
            onAddRule = { viewModel.startAddRule() },
            onEditRule = { ruleId -> viewModel.startEditRule(ruleId) },
            onDeleteRule = { ruleId -> lifecycleScope.launch { viewModel.deleteRule(ruleId) } },
            onDraftChange = { draft -> viewModel.updateDraft(draft) },
            onSaveRule = { lifecycleScope.launch { viewModel.saveDraft() } },
            onRecreateRules = { lifecycleScope.launch { viewModel.recreateSmartPoolRules() } },
            onMessageShown = { viewModel.consumeMessage() }
        )
    }
}
