package com.v2ray.ang.dto

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.smartpool.MimicryProfile

data class NearbyPackageDto(
    val profiles: List<ProfileItem>?,
    val subscriptions: List<SubscriptionCache>?,
    val settings: Map<String, String>?,
    val mimicryPresets: List<MimicryProfile>?
)
