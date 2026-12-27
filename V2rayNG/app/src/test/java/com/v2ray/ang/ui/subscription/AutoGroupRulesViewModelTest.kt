package com.v2ray.ang.ui.subscription

import android.app.Application
import com.v2ray.ang.dto.entities.AutoGroupRule
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

/**
 * State machine of the auto-group rules screen without a device: no MMKV (unit tests never
 * initialize it), no Android main dispatcher — the ViewModel does its work on
 * [Dispatchers.IO] and is awaited with [runBlocking], and the subscription is a fake repository.
 */
class AutoGroupRulesViewModelTest {

    private class FakeRepository(
        initialRules: List<AutoGroupRule> = emptyList(),
        private val candidates: List<ProfileItem> = emptyList(),
        var ensureResult: Int = 0,
        var storageAvailable: Boolean = true
    ) : AutoGroupRulesRepository {
        private val stored = initialRules.toMutableList()
        var saveCalls = 0
        var ensureCalls = 0

        val rules: List<AutoGroupRule> get() = stored.toList()

        override fun loadRules(subId: String): List<AutoGroupRule> = stored.toList()

        override fun saveRules(subId: String, rules: List<AutoGroupRule>): Boolean {
            saveCalls++
            if (!storageAvailable) return false
            stored.clear()
            stored.addAll(rules)
            return true
        }

        override fun loadCandidates(subId: String): List<ProfileItem> = candidates

        override fun ensurePools(subId: String): Int {
            ensureCalls++
            return ensureResult
        }
    }

    private fun viewModel(repository: FakeRepository) =
        AutoGroupRulesViewModel(mock<Application>(), repository)

    private fun node(remarks: String, server: String): ProfileItem = ProfileItem.create(EConfigType.VLESS).apply {
        this.remarks = remarks
        this.server = server
        this.serverPort = "443"
        this.subscriptionId = "sub-a"
    }

    private fun rule(
        id: String = "r1",
        remarks: String = "RU Auto",
        regex: String = "^.*RU.*$",
        type: String = AutoGroupRule.TYPE_LEAST_PING,
        tolerance: Double? = 25.0,
        interval: String? = "1m"
    ): AutoGroupRule = AutoGroupRule(
        id = id,
        remarks = remarks,
        regex = regex,
        type = type,
        tolerance = tolerance,
        interval = interval
    )

    private val validDraft = AutoGroupRulesPlan.Draft(
        remarks = "  RU Auto  ",
        regex = "RU",
        type = AutoGroupRule.TYPE_RANDOM,
        interval = " 1m ",
        tolerance = " 25 "
    )

    @Test
    fun theScreenStartsWithNoRules() {
        val viewModel = viewModel(FakeRepository())

        viewModel.load("sub-a")

        val state = viewModel.state.value
        assertEquals("sub-a", state.subId)
        assertTrue(state.rules.isEmpty())
        assertNull(state.editor)
        assertTrue(state.preview.nodes.isEmpty())
        assertNull(state.message)
        assertFalse(state.isWorking)
    }

    @Test
    fun loadingAssignsADomainIdToARuleThatHasNone() {
        val repository = FakeRepository(initialRules = listOf(rule(id = "")))

        val viewModel = viewModel(repository)
        viewModel.load("sub-a")

        val loaded = viewModel.state.value.rules.single()
        assertTrue(loaded.id.isNotBlank())
        assertEquals(loaded.id, repository.rules.single().id)
    }

    @Test
    fun addingARuleOpensAnEditorWithAFreshDomainId() {
        val repository = FakeRepository(candidates = listOf(node("RU Moscow", "ru.example.com")))
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")

        viewModel.startAddRule()

        val editor = requireNotNull(viewModel.state.value.editor)
        assertTrue(editor.isNew)
        assertTrue(editor.ruleId.isNotBlank())
        assertEquals("", editor.draft.remarks)
        assertEquals(AutoGroupRule.TYPE_LEAST_PING, editor.draft.type)
        assertEquals("RU Moscow", viewModel.state.value.preview.nodes.single().remarks)
    }

    @Test
    fun editingResolvesTheRuleByItsIdAndAnUnknownIdChangesNothing() {
        val repository = FakeRepository(
            initialRules = listOf(rule(id = "r1", remarks = "First"), rule(id = "r2", remarks = "Second"))
        )
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")

        viewModel.startEditRule("r2")
        var editor = requireNotNull(viewModel.state.value.editor)
        assertFalse(editor.isNew)
        assertEquals("r2", editor.ruleId)
        assertEquals("Second", editor.draft.remarks)

        viewModel.cancelEdit()
        assertNull(viewModel.state.value.editor)

        viewModel.startEditRule("r-unknown")
        assertNull(viewModel.state.value.editor)
    }

    @Test
    fun aDraftWithoutARemarksOrRegexIsRejectedWithoutWriting() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository()
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startAddRule()

        viewModel.updateDraft(AutoGroupRulesPlan.Draft(remarks = "  ", regex = "RU"))
        assertFalse(viewModel.saveDraft())

        val editor = requireNotNull(viewModel.state.value.editor)
        assertTrue(editor.errors.remarks)
        assertFalse(editor.errors.regex)
        assertEquals(0, repository.saveCalls)
        assertTrue(repository.rules.isEmpty())
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun aBrokenRegexIsRejectedByItsOwnError() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository()
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startAddRule()

        viewModel.updateDraft(AutoGroupRulesPlan.Draft(remarks = "RU Auto", regex = "[VLESS"))
        assertFalse(viewModel.saveDraft())

        val editor = requireNotNull(viewModel.state.value.editor)
        assertTrue(editor.errors.regexInvalid)
        assertEquals(0, repository.saveCalls)
        assertTrue(viewModel.state.value.preview.regexInvalid)
    }

    @Test
    fun savingAValidDraftStoresTheRuleAndRebuildsItsPool() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(
            candidates = listOf(node("RU Moscow", "ru.example.com"), node("DE Berlin", "de.example.com")),
            ensureResult = 1
        )
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startAddRule()
        val ruleId = requireNotNull(viewModel.state.value.editor).ruleId

        viewModel.updateDraft(validDraft)
        assertEquals(listOf("RU Moscow"), viewModel.state.value.preview.nodes.map { it.remarks })
        assertTrue(viewModel.saveDraft())

        val state = viewModel.state.value
        assertNull(state.editor)
        assertEquals(AutoGroupRulesMessage.RuleSaved, state.message)
        val saved = state.rules.single()
        assertEquals(ruleId, saved.id)
        assertEquals("RU Auto", saved.remarks)
        assertEquals("RU", saved.regex)
        assertEquals(AutoGroupRule.TYPE_RANDOM, saved.type)
        assertEquals("1m", saved.interval)
        assertEquals(25.0, saved.tolerance!!, 0.001)
        assertEquals(ruleId, repository.rules.single().id)
        assertEquals(1, repository.ensureCalls)
    }

    @Test
    fun editingAStoredRuleKeepsItsIdAndUpdatesItInPlace() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(
            initialRules = listOf(rule(id = "r1", remarks = "First"), rule(id = "r2", remarks = "Second")),
            candidates = listOf(node("DE Berlin", "de.example.com"))
        )
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startEditRule("r2")

        viewModel.updateDraft(
            AutoGroupRulesPlan.draftOf(rule(id = "r2", remarks = "Second")).copy(regex = ".*DE.*")
        )
        assertTrue(viewModel.saveDraft())

        val rules = viewModel.state.value.rules
        assertEquals(listOf("r1", "r2"), rules.map { it.id })
        assertEquals("First", rules[0].remarks)
        assertEquals(".*DE.*", rules[1].regex)
        assertEquals("Second", rules[1].remarks)
    }

    @Test
    fun deletingARuleRemovesItByIdAndIgnoresAnUnknownId() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(
            initialRules = listOf(rule(id = "r1", remarks = "First"), rule(id = "r2", remarks = "Second")),
            ensureResult = 1
        )
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")

        assertTrue(viewModel.deleteRule("r2"))
        assertEquals(AutoGroupRulesMessage.RuleDeleted, viewModel.state.value.message)
        assertEquals(listOf("r1"), viewModel.state.value.rules.map { it.id })
        assertEquals(listOf("r1"), repository.rules.map { it.id })
        assertEquals(1, repository.ensureCalls)

        assertFalse(viewModel.deleteRule("r-unknown"))
        assertEquals(listOf("r1"), viewModel.state.value.rules.map { it.id })
        assertEquals(1, repository.ensureCalls)
    }

    @Test
    fun deletingTheRuleThatIsOpenClosesItsEditor() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(initialRules = listOf(rule(id = "r1")))
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startEditRule("r1")
        assertNotNull(viewModel.state.value.editor)

        assertTrue(viewModel.deleteRule("r1"))

        assertNull(viewModel.state.value.editor)
        assertTrue(viewModel.state.value.preview.nodes.isEmpty())
        assertTrue(viewModel.state.value.rules.isEmpty())
    }

    @Test
    fun aStorageThatCannotWriteKeepsTheRulesAndReportsIt() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(storageAvailable = false)
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startAddRule()
        viewModel.updateDraft(validDraft)

        assertFalse(viewModel.saveDraft())

        assertEquals(AutoGroupRulesMessage.StorageUnavailable, viewModel.state.value.message)
        assertTrue(viewModel.state.value.rules.isEmpty())
        assertNotNull(viewModel.state.value.editor)
        assertEquals(0, repository.ensureCalls)
    }

    @Test
    fun recreatingPoolsReportsTheNumberOfProfilesWritten() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(initialRules = listOf(rule(id = "r1")), ensureResult = 3)
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")

        assertEquals(3, viewModel.recreateSmartPoolRules())

        val state = viewModel.state.value
        assertEquals(AutoGroupRulesMessage.PoolsRecreated(3), state.message)
        assertFalse(state.isWorking)
        assertEquals(listOf("r1"), state.rules.map { it.id })
        assertEquals(1, repository.ensureCalls)
    }

    @Test
    fun theMessageIsShownOnce() = runBlocking(Dispatchers.IO) {
        val repository = FakeRepository(ensureResult = 1)
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.recreateSmartPoolRules()
        assertNotNull(viewModel.state.value.message)

        viewModel.consumeMessage()

        assertNull(viewModel.state.value.message)
    }

    @Test
    fun thePreviewFollowsTheTypedRegex() {
        val repository = FakeRepository(
            candidates = listOf(node("RU Moscow", "ru.example.com"), node("DE Berlin", "de.example.com"))
        )
        val viewModel = viewModel(repository)
        viewModel.load("sub-a")
        viewModel.startAddRule()

        viewModel.updateDraft(AutoGroupRulesPlan.Draft(remarks = "DE", regex = "DE"))
        assertEquals(listOf("DE Berlin"), viewModel.state.value.preview.nodes.map { it.remarks })

        viewModel.updateDraft(AutoGroupRulesPlan.Draft(remarks = "DE", regex = "[VLESS"))
        assertTrue(viewModel.state.value.preview.regexInvalid)
        assertTrue(viewModel.state.value.preview.nodes.isEmpty())

        viewModel.updateDraft(AutoGroupRulesPlan.Draft(remarks = "DE", regex = ""))
        assertEquals(listOf("RU Moscow", "DE Berlin"), viewModel.state.value.preview.nodes.map { it.remarks })
    }
}
