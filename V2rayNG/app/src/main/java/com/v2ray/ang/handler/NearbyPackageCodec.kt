package com.v2ray.ang.handler

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.GzipUtil

/**
 * Turns a [NearbyPackageDto] into the compressed payload two devices exchange over Nearby
 * Connections, and back.
 *
 * The wire format is the one `master` used: GZIP of the Gson JSON of the package, so a build that
 * still has the master screen can read a package written here. The codec is pure — Gson plus
 * [GzipUtil], no storage and no Android API — which is what makes every branch a JVM test.
 *
 * [decode] is lenient with a peer of another version instead of failing like the master screen
 * did: a profile whose `configType` this build does not know (a newer peer, a protocol dropped
 * from the enum) is left out of the package and counted in [Decoded.droppedProfiles], while the
 * rest of the package still arrives. Fields this build does not know at all are ignored by Gson,
 * which is how a legacy `rulesets` section of a master package is skipped.
 *
 * Everything that is broken on the wire — not gzip, not JSON, not a JSON object — decodes to
 * `null`; the payload is small and there is no partial result worth returning in that case.
 */
object NearbyPackageCodec {

    /** A package read from the wire plus what had to be left out of it. */
    data class Decoded(val dto: NearbyPackageDto, val droppedProfiles: Int = 0)

    private val gson = Gson()

    /** GZIP(JSON) of [dto], or `null` when the package cannot be serialised. */
    fun encode(dto: NearbyPackageDto): ByteArray? =
        runCatching { GzipUtil.compress(encodeJson(dto).toByteArray(Charsets.UTF_8)) }.getOrNull()

    /** JSON of [dto] before compression; the readable form of the payload. */
    fun encodeJson(dto: NearbyPackageDto): String = gson.toJson(dto)

    /** Reads a payload produced by [encode]; `null` when the bytes are not a readable package. */
    fun decode(payload: ByteArray?): Decoded? {
        if (payload == null || payload.isEmpty()) return null
        val json = runCatching { String(GzipUtil.decompress(payload), Charsets.UTF_8) }.getOrNull()
        return decodeJson(json)
    }

    /** Reads the JSON of [encodeJson] without the gzip layer. */
    fun decodeJson(json: String?): Decoded? {
        if (json.isNullOrBlank()) return null
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()
        if (root == null || !root.isJsonObject) return null
        val (sanitized, dropped) = withoutUnreadableProfiles(root.asJsonObject)
        val dto = runCatching { gson.fromJson(sanitized, NearbyPackageDto::class.java) }.getOrNull() ?: return null
        return Decoded(dto, dropped)
    }

    /**
     * A copy of [root] whose `profiles` array holds only the entries this build can turn into a
     * [com.v2ray.ang.dto.entities.ProfileItem], plus how many entries were left out. A
     * `configType` written in another case than the enum name is rewritten to that name, because
     * Gson matches an enum value by its exact name.
     */
    private fun withoutUnreadableProfiles(root: JsonObject): Pair<JsonObject, Int> {
        val profiles = root.get("profiles")
        if (profiles == null || !profiles.isJsonArray) return root to 0

        val kept = JsonArray()
        var changed = false
        var dropped = 0
        profiles.asJsonArray.forEach { element ->
            val readable = readableProfile(element)
            if (readable == null) {
                dropped++
                return@forEach
            }
            if (readable !== element) changed = true
            kept.add(readable)
        }
        if (!changed && dropped == 0) return root to 0

        val copy = JsonObject()
        root.entrySet().forEach { (key, value) -> copy.add(key, value) }
        copy.add("profiles", kept)
        return copy to dropped
    }

    private fun readableProfile(element: JsonElement): JsonElement? {
        if (!element.isJsonObject) return null
        val obj = element.asJsonObject
        val configType = obj.get("configType") ?: return null
        if (!configType.isJsonPrimitive || !configType.asJsonPrimitive.isString) return null
        val name = configType.asString
        val type = EConfigType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        if (type.name == name) return element
        val copy = JsonObject()
        obj.entrySet().forEach { (key, value) -> copy.add(key, value) }
        copy.addProperty("configType", type.name)
        return copy
    }
}
