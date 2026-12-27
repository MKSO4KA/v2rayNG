package com.v2ray.ang.ui.subscription

import android.app.Application
import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.smartpool.gist.GistAutoRuleProvider
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Storage and pool materialisation of the auto-group rules screen.
 *
 * The screen talks to the subscription only through this seam, so the ViewModel is testable on the
 * JVM with an in-memory implementation; [MmkvAutoGroupRulesRepository] is the real one.
 */
interface AutoGroupRulesRepository {
    fun loadRules(subId: String): List<AutoGroupRule>
    fun saveRules(subId: String, rules: List<AutoGroupRule>): Boolean
    fun loadCandidates(subId: String): List<ProfileItem>
    fun ensurePools(subId: String): Int
}

/** The real repository: rules live in `SubscriptionItem.autoGroupRules`, pools in the SmartPool group. */
object MmkvAutoGroupRulesRepository : AutoGroupRulesRepository {
    override fun loadRules(subId: String): List<AutoGroupRule> {
        if (subId.isBlank() || !MmkvManager.isInitialized) return emptyList()
        return MmkvManager.decodeSubscription(subId)?.autoGroupRules?.toList().orEmpty()
    }

    override fun saveRules(subId: String, rules: List<AutoGroupRule>): Boolean {
        if (subId.isBlank() || !MmkvManager.isInitialized) return false
        val subItem = MmkvManager.decodeSubscription(subId) ?: return false
        subItem.autoGroupRules = rules.toMutableList()
        MmkvManager.encodeSubscription(subId, subItem)
        return true
    }

    override fun loadCandidates(subId: String): List<ProfileItem> {
        if (subId.isBlank() || !MmkvManager.isInitialized) return emptyList()
        return MmkvManager.decodeServerList(subId).mapNotNull { MmkvManager.decodeServerConfig(it) }
    }

    override fun ensurePools(subId: String): Int {
        if (subId.isBlank() || !MmkvManager.isInitialized) return 0
        return GistAutoRuleProvider.ensureSmartPoolRulesFor(subId)
    }
}

/** One-shot outcome of an action of the screen, reported once as a toast. */
sealed interface AutoGroupRulesMessage {
    data object RuleSaved : AutoGroupRulesMessage
    data object RuleDeleted : AutoGroupRulesMessage
    data object StorageUnavailable : AutoGroupRulesMessage
    data class PoolsRecreated(val count: Int) : AutoGroupRulesMessage
}

/** The rule that is open in the editor: its domain id, whether it is new, and the form as typed. */
data class RuleEditor(
    val ruleId: String,
    val isNew: Boolean,
    val draft: AutoGroupRulesPlan.Draft = AutoGroupRulesPlan.Draft(),
    val errors: AutoGroupRulesPlan.Errors = AutoGroupRulesPlan.Errors()
)

/** Everything the rules screen renders; owned and published by [AutoGroupRulesViewModel]. */
data class AutoGroupRulesState(
    val subId: String = "",
    val rules: List<AutoGroupRule> = emptyList(),
    val editor: RuleEditor? = null,
    val preview: AutoGroupRulesPlan.Preview = AutoGroupRulesPlan.Preview(),
    val isWorking: Boolean = false,
    val message: AutoGroupRulesMessage? = null
)

/**
 * State and actions of the auto-group rules editor of one subscription.
 *
 * Rules are addressed by their domain id everywhere: the editor holds [RuleEditor.ruleId], saving
 * replaces the rule with that id and deleting removes the rule with that id, so a list order or a
 * recomposition can never point an action at another rule.
 */
class AutoGroupRulesViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AutoGroupRulesRepository = MmkvAutoGroupRulesRepository
) : BaseViewModel(application) {

    private val _state = MutableStateFlow(AutoGroupRulesState())
    val state: StateFlow<AutoGroupRulesState> = _state.asStateFlow()

    private var candidates: List<ProfileItem> = emptyList()

    /** Reads the rules and the proxy nodes of [subId]; safe without a storage (empty rules). */
    fun load(subId: String) {
        val stored = repository.loadRules(subId)
        val normalized = AutoGroupRulesPlan.withIds(stored) { Utils.getUuid() }
        if (normalized != stored) repository.saveRules(subId, normalized)
        candidates = repository.loadCandidates(subId)
        _state.value = AutoGroupRulesState(subId = subId, rules = normalized)
    }

    /** Opens the editor for a new rule; the fresh id is the identity the rule is stored under. */
    fun startAddRule() {
        val editor = RuleEditor(
            ruleId = Utils.getUuid(),
            isNew = true,
            draft = AutoGroupRulesPlan.Draft(),
            errors = AutoGroupRulesPlan.errorsOf(AutoGroupRulesPlan.Draft())
        )
        _state.update {
            it.copy(editor = editor, preview = AutoGroupRulesPlan.preview(candidates, editor.draft.regex))
        }
    }

    /** Opens the editor for the rule with [ruleId]; an unknown id changes nothing. */
    fun startEditRule(ruleId: String) {
        val rule = AutoGroupRulesPlan.findById(_state.value.rules, ruleId) ?: return
        val draft = AutoGroupRulesPlan.draftOf(rule)
        _state.update {
            it.copy(
                editor = RuleEditor(
                    ruleId = rule.id,
                    isNew = false,
                    draft = draft,
                    errors = AutoGroupRulesPlan.errorsOf(draft)
                ),
                preview = AutoGroupRulesPlan.preview(candidates, draft.regex)
            )
        }
    }

    /** Takes the typed form, revalidates it and refreshes the live preview. */
    fun updateDraft(draft: AutoGroupRulesPlan.Draft) {
        val editor = _state.value.editor ?: return
        _state.update {
            it.copy(
                editor = editor.copy(draft = draft, errors = AutoGroupRulesPlan.errorsOf(draft)),
                preview = AutoGroupRulesPlan.preview(candidates, draft.regex)
            )
        }
    }

    /** Closes the editor and drops the uncommitted draft. */
    fun cancelEdit() {
        _state.update { it.copy(editor = null, preview = AutoGroupRulesPlan.Preview()) }
    }

    /**
     * Stores the draft as a rule of the subscription and materialises its Smart Pool profiles.
     *
     * An invalid draft is rejected, stays open and reports its errors; a storage that is not
     * available is reported through [AutoGroupRulesMessage.StorageUnavailable] and changes nothing.
     */
    suspend fun saveDraft(): Boolean = withContext(Dispatchers.IO) {
        val current = _state.value
        val editor = current.editor ?: return@withContext false
        val errors = AutoGroupRulesPlan.errorsOf(editor.draft)
        if (errors.hasAny) {
            _state.update { it.copy(editor = editor.copy(errors = errors)) }
            return@withContext false
        }
        val existing = if (editor.isNew) null else AutoGroupRulesPlan.findById(current.rules, editor.ruleId)
        val rule = AutoGroupRulesPlan.toRule(editor.draft, editor.ruleId, existing)
        val updated = AutoGroupRulesPlan.upsert(current.rules, rule)
        if (!repository.saveRules(current.subId, updated)) {
            _state.update { it.copy(message = AutoGroupRulesMessage.StorageUnavailable) }
            return@withContext false
        }
        repository.ensurePools(current.subId)
        _state.update {
            it.copy(
                rules = resolvedRules(current.subId, updated),
                editor = null,
                preview = AutoGroupRulesPlan.Preview(),
                message = AutoGroupRulesMessage.RuleSaved
            )
        }
        SettingsChangeManager.makeSetupGroupTab()
        LogUtil.i(SmartPoolConstants.TAG, "[AutoGroupRules] Rule saved, SmartPool profiles ensured")
        true
    }

    /** Removes the rule with [ruleId] and rebuilds the Smart Pool profiles from what is left. */
    suspend fun deleteRule(ruleId: String): Boolean = withContext(Dispatchers.IO) {
        val current = _state.value
        if (AutoGroupRulesPlan.findById(current.rules, ruleId) == null) return@withContext false
        val updated = AutoGroupRulesPlan.remove(current.rules, ruleId)
        if (!repository.saveRules(current.subId, updated)) {
            _state.update { it.copy(message = AutoGroupRulesMessage.StorageUnavailable) }
            return@withContext false
        }
        repository.ensurePools(current.subId)
        _state.update {
            it.copy(
                rules = resolvedRules(current.subId, updated),
                editor = it.editor?.takeIf { open -> open.ruleId != ruleId },
                preview = if (it.editor?.ruleId == ruleId) AutoGroupRulesPlan.Preview() else it.preview,
                message = AutoGroupRulesMessage.RuleDeleted
            )
        }
        SettingsChangeManager.makeSetupGroupTab()
        LogUtil.i(SmartPoolConstants.TAG, "[AutoGroupRules] Rule deleted")
        true
    }

    /**
     * Recreates the Smart Pool profiles of the stored rules: local rules plus the rules of the
     * subscription Gist, mapped into `EConfigType.SMART_POOL` profiles by
     * [GistAutoRuleProvider.ensureSmartPoolRulesFor] on [Dispatchers.IO] (the provider may fetch the
     * Gist). Returns the number of pool profiles written and reports it to the screen.
     */
    suspend fun recreateSmartPoolRules(): Int = withContext(Dispatchers.IO) {
        val subId = _state.value.subId
        _state.update { it.copy(isWorking = true) }
        val count = runCatching { repository.ensurePools(subId) }
            .onFailure { LogUtil.e(SmartPoolConstants.TAG, "[AutoGroupRules] Failed to ensure SmartPool profiles", it) }
            .getOrDefault(0)
        _state.update {
            it.copy(
                rules = resolvedRules(subId, it.rules),
                isWorking = false,
                message = AutoGroupRulesMessage.PoolsRecreated(count)
            )
        }
        SettingsChangeManager.makeSetupGroupTab()
        LogUtil.i(SmartPoolConstants.TAG, "[AutoGroupRules] SmartPool profiles recreated from rules: $count")
        count
    }

    /** Clears the one-shot message after the screen has shown it. */
    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /** After the provider ran, the stored rules may also hold the ones it resolved from the Gist. */
    private fun resolvedRules(subId: String, fallback: List<AutoGroupRule>): List<AutoGroupRule> {
        val stored = runCatching { repository.loadRules(subId) }.getOrDefault(emptyList())
        if (stored.isEmpty()) return fallback
        return AutoGroupRulesPlan.withIds(stored) { Utils.getUuid() }
    }
}
