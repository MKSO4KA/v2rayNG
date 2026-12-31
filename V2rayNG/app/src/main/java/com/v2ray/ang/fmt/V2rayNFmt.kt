package com.v2ray.ang.fmt

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayNShareItem
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils

object V2rayNFmt : FmtBase() {
    /**
     * Разбирает строки v2rayN как v2rayN InnerFmt.Resolve: запись с ConfigType, который мы не
     * умеем представить, пропускается сама по себе (upstream ecfc3891), записи без IndexId
     * сохраняются все, а владельцем профиля становится импортирующая подписка (upstream b6f19bbc).
     */
    fun parse(list: List<String>, subId: String): List<ProfileItem> {
        val idMap = mutableMapOf<String, V2rayNShareItem>()
        val entries = mutableListOf<Pair<V2rayNShareItem, ProfileItem>>()
        list.mapNotNull(::parseShareItem).forEach { item ->
            val profile = item.toProfileItem() ?: return@forEach
            // IndexId необязателен и только связывает членов группы, поэтому не склеивает записи без него.
            val indexId = item.IndexId.orEmpty()
            if (indexId.isEmpty() || idMap.putIfAbsent(indexId, item) == null) {
                entries.add(item to profile)
            }
        }

        return entries.map { (_, profile) ->
            profile.subscriptionId = subId
            profile
        }
    }

    private fun parseShareItem(str: String): V2rayNShareItem? = try {
        JsonUtil.fromJson(Utils.decode(str.substringAfterLast('/')), V2rayNShareItem::class.java)
    } catch (e: Exception) {
        LogUtil.e(AppConfig.TAG, "Failed to parse V2rayN share item", e)
        null
    }
}
