package com.v2ray.ang.smartpool

object MimicryPresets {

    fun label(preset: MimicryProfile): String =
        preset.name.ifBlank { preset.userAgent.ifBlank { preset.model } }

    fun upsert(presets: List<MimicryProfile>, preset: MimicryProfile): MutableList<MimicryProfile> {
        val name = preset.name.trim()
        val updated = presets.toMutableList()
        if (name.isEmpty()) return updated
        val normalized = preset.copy(name = name)
        val index = updated.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        if (index >= 0) updated[index] = normalized else updated.add(normalized)
        return updated
    }

    fun remove(presets: List<MimicryProfile>, name: String): MutableList<MimicryProfile> {
        val target = name.trim()
        if (target.isEmpty()) return presets.toMutableList()
        return presets.filterNot { it.name.equals(target, ignoreCase = true) }.toMutableList()
    }
}
