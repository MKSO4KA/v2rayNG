package com.v2ray.ang.dto

import com.v2ray.ang.dto.entities.SubscriptionUsageInfo

data class GroupMapItem(
    var id: String,
    var remarks: String,
    // Carried for the future subscription info box (upstream b8d13bf5); no UI reads it yet.
    val usageInfo: SubscriptionUsageInfo? = null,
)