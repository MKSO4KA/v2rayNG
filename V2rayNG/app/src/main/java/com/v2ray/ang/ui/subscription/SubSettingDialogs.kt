package com.v2ray.ang.ui.subscription

import androidx.annotation.StringRes
import com.v2ray.ang.R

enum class SubscriptionShareAction(@StringRes val labelRes: Int) {
    QRCode(R.string.share_subscription_qrcode),
    Clipboard(R.string.share_subscription_clipboard)
}

data class SubscriptionDeleteTarget(val guid: String, val name: String)
