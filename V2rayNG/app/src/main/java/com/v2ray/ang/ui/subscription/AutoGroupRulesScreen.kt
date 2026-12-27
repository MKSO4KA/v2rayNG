package com.v2ray.ang.ui.subscription

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.ui.compose.AppTopBar
import com.v2ray.ang.ui.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.compose.FormDropdownField
import com.v2ray.ang.ui.compose.FormTextField
import com.v2ray.ang.ui.compose.ItemDivider
import com.v2ray.ang.ui.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.compose.verticalScrollbar
import com.v2ray.ang.ui.server.SmartPoolMatchedList

/**
 * The auto-group rules editor of one subscription: the stored rules, the form of one rule with the
 * live preview of the proxies it matches, and the action that rebuilds the Smart Pool profiles.
 *
 * Nothing here touches storage or the rules provider — the screen renders
 * [AutoGroupRulesViewModel.state] and reports taps, so every rule is addressed by its domain id.
 */
@Composable
fun AutoGroupRulesScreen(
    state: AutoGroupRulesState,
    onBackClick: () -> Unit,
    onAddRule: () -> Unit,
    onEditRule: (String) -> Unit,
    onDeleteRule: (String) -> Unit,
    onDraftChange: (AutoGroupRulesPlan.Draft) -> Unit,
    onSaveRule: () -> Unit,
    onRecreateRules: () -> Unit,
    onMessageShown: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val recreatedTemplate = stringResource(R.string.auto_group_rules_recreated)

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        when (message) {
            AutoGroupRulesMessage.RuleSaved -> context.toastSuccess(R.string.toast_success)
            AutoGroupRulesMessage.RuleDeleted -> context.toastSuccess(R.string.toast_success)
            AutoGroupRulesMessage.StorageUnavailable ->
                context.toastError(R.string.auto_group_rules_storage_unavailable)
            is AutoGroupRulesMessage.PoolsRecreated ->
                context.toastSuccess(recreatedTemplate.format(message.count))
        }
        onMessageShown()
    }

    val editor = state.editor
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (editor == null) {
                AppTopBar(
                    title = stringResource(R.string.title_auto_group_rules),
                    onBackClick = onBackClick,
                    isLoading = state.isWorking,
                    actions = {
                        IconButton(onClick = onAddRule) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add_24dp),
                                contentDescription = stringResource(R.string.acc_add_auto_group_rule)
                            )
                        }
                    }
                )
            } else {
                AppTopBar(
                    title = stringResource(R.string.title_auto_group_rule),
                    onBackClick = onBackClick,
                    actions = {
                        IconButton(onClick = onSaveRule) {
                            Icon(
                                painter = painterResource(R.drawable.ic_fab_check),
                                contentDescription = stringResource(R.string.acc_save)
                            )
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        if (editor == null) {
            RulesListContent(
                state = state,
                onEditRule = onEditRule,
                onRecreateRules = onRecreateRules,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScrollbar(scrollState)
                    .verticalScroll(scrollState)
            )
        } else {
            RuleEditorContent(
                editor = editor,
                state = state,
                onDraftChange = onDraftChange,
                onDeleteRule = onDeleteRule,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
                    .verticalScrollbar(scrollState)
                    .verticalScroll(scrollState)
            )
        }
    }
}

@Composable
private fun RulesListContent(
    state: AutoGroupRulesState,
    onEditRule: (String) -> Unit,
    onRecreateRules: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        Spacer(modifier = Modifier.height(8.dp))
        if (state.rules.isEmpty()) {
            Text(
                text = stringResource(R.string.auto_group_rules_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        } else {
            state.rules.forEach { rule ->
                key(rule.id) {
                    RuleRow(rule = rule, onClick = { onEditRule(rule.id) })
                    ItemDivider()
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRecreateRules,
            enabled = !state.isWorking,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = stringResource(R.string.auto_group_rules_recreate))
        }
        Spacer(modifier = Modifier.height(24.dp))
        NavigationBarsSpacer()
    }
}

@Composable
private fun RuleRow(
    rule: AutoGroupRule,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = rule.remarks,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (rule.isFromGist) {
                Text(
                    text = stringResource(R.string.auto_group_rules_from_gist),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        val typeText = stringResource(typeLabelRes(rule.type))
        Text(
            text = stringResource(
                R.string.auto_group_rules_summary,
                typeText,
                rule.interval?.ifBlank { AutoGroupRule.DEFAULT_INTERVAL } ?: AutoGroupRule.DEFAULT_INTERVAL,
                (rule.tolerance ?: AutoGroupRule.DEFAULT_TOLERANCE).toString()
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = rule.regex,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RuleEditorContent(
    editor: RuleEditor,
    state: AutoGroupRulesState,
    onDraftChange: (AutoGroupRulesPlan.Draft) -> Unit,
    onDeleteRule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    val draft = editor.draft
    val errors = editor.errors
    val typeValues = AutoGroupRulesPlan.TYPE_OPTIONS
    val typeLabels = listOf(
        stringResource(R.string.auto_group_type_least_ping),
        stringResource(R.string.auto_group_type_least_load),
        stringResource(R.string.auto_group_type_random),
        stringResource(R.string.auto_group_type_round_robin)
    )
    val currentTypeLabel = stringResource(typeLabelRes(draft.type))

    Column(modifier = modifier.padding(vertical = 8.dp)) {
        FormTextField(
            label = stringResource(R.string.auto_group_remarks),
            value = draft.remarks,
            onValueChange = { onDraftChange(draft.copy(remarks = it)) },
            isError = errors.remarks,
            supportingText = if (errors.remarks) stringResource(R.string.auto_group_error_remarks) else null
        )
        FormTextField(
            label = stringResource(R.string.auto_group_regex),
            value = draft.regex,
            onValueChange = { onDraftChange(draft.copy(regex = it)) },
            isError = errors.regex || errors.regexInvalid,
            supportingText = when {
                errors.regex -> stringResource(R.string.auto_group_error_regex)
                errors.regexInvalid -> stringResource(R.string.auto_group_error_regex_invalid)
                else -> null
            },
            placeholder = "^(?=.*{flag:RU}).+$"
        )
        FormDropdownField(
            label = stringResource(R.string.auto_group_type),
            value = currentTypeLabel,
            options = typeLabels,
            onValueChange = { label ->
                val index = typeLabels.indexOf(label)
                if (index >= 0) onDraftChange(draft.copy(type = typeValues[index]))
            }
        )
        FormTextField(
            label = stringResource(R.string.smartpool_interval),
            value = draft.interval,
            onValueChange = { onDraftChange(draft.copy(interval = it)) },
            placeholder = AutoGroupRule.DEFAULT_INTERVAL
        )
        FormTextField(
            label = stringResource(R.string.smartpool_tolerance),
            value = draft.tolerance,
            onValueChange = { onDraftChange(draft.copy(tolerance = it)) },
            isError = errors.tolerance,
            supportingText = if (errors.tolerance) stringResource(R.string.auto_group_error_tolerance) else null
        )
        if (!state.preview.regexInvalid) {
            SmartPoolMatchedList(
                matchedNodes = state.preview.nodes,
                interval = draft.interval.ifBlank { AutoGroupRule.DEFAULT_INTERVAL },
                tolerance = draft.tolerance.ifBlank { AutoGroupRule.DEFAULT_TOLERANCE.toString() }
            )
        }
        if (!editor.isNew) {
            Button(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(text = stringResource(R.string.action_delete))
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        NavigationBarsSpacer()
    }

    if (showDeleteConfirm) {
        DeleteConfirmDialog(
            message = stringResource(R.string.auto_group_rule_delete_confirm),
            itemName = draft.remarks.ifBlank { null },
            onConfirm = { onDeleteRule(editor.ruleId) },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

/** The localized name of a rule strategy; an unknown value shows as the default one. */
private fun typeLabelRes(type: String): Int = when (type) {
    AutoGroupRule.TYPE_LEAST_LOAD -> R.string.auto_group_type_least_load
    AutoGroupRule.TYPE_RANDOM -> R.string.auto_group_type_random
    AutoGroupRule.TYPE_ROUND_ROBIN -> R.string.auto_group_type_round_robin
    else -> R.string.auto_group_type_least_ping
}
