package com.v2ray.ang.ui.subscription

import android.app.Application
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.smartpool.MimicryPresets
import com.v2ray.ang.smartpool.MimicryProfile
import com.v2ray.ang.ui.base.BaseViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SubEditViewModel(application: Application) : BaseViewModel(application) {
    private val _mimicryPresets = MutableStateFlow(MmkvManager.decodeMimicryPresets().toList())
    val mimicryPresets: StateFlow<List<MimicryProfile>> = _mimicryPresets.asStateFlow()

    fun saveMimicryPreset(preset: MimicryProfile): Boolean {
        if (preset.name.isBlank()) return false
        val updated = MimicryPresets.upsert(_mimicryPresets.value, preset)
        if (!MmkvManager.encodeMimicryPresets(updated)) return false
        _mimicryPresets.value = updated.toList()
        return true
    }

    fun deleteMimicryPreset(name: String): Boolean {
        val updated = MimicryPresets.remove(_mimicryPresets.value, name)
        if (updated.size == _mimicryPresets.value.size) return false
        if (!MmkvManager.encodeMimicryPresets(updated)) return false
        _mimicryPresets.value = updated.toList()
        return true
    }
}
