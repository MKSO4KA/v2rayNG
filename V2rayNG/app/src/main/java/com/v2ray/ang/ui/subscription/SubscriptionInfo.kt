package com.v2ray.ang.ui.subscription

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.extension.toTrafficString
import com.v2ray.ang.handler.SubscriptionInfoParser
import com.v2ray.ang.ui.compose.dpadFocusRing
import com.v2ray.ang.util.Utils

private const val MILLIS_PER_SECOND = 1000L
internal const val EXPIRY_DATE_PATTERN = "yyyy-MM-dd"

/** Shown instead of the expiry date when the subscription never expires. */
internal const val NO_EXPIRY_SYMBOL = "\u221E"

/** Locale-neutral values the subscription information box renders. */
internal data class SubscriptionInfoUiModel(
    val title: String?,
    val usedBytes: Long,
    /** Traffic quota in bytes; 0 means unlimited. */
    val totalBytes: Long,
    /** Used share of the quota in 0..1; null when the quota is unlimited. */
    val trafficFraction: Float?,
    /** Expiry in epoch milliseconds; null when the subscription never expires. */
    val expireMillis: Long?,
    val expired: Boolean,
    val supportUrl: String?,
    val webPageUrl: String?,
) {
    val trafficLow: Boolean get() = trafficFraction != null && trafficFraction >= TRAFFIC_WARNING_FRACTION

    companion object {
        const val TRAFFIC_WARNING_FRACTION = 0.9f
    }
}

internal fun buildSubscriptionInfoUiModel(
    info: SubscriptionUsageInfo,
    nowMillis: Long,
): SubscriptionInfoUiModel {
    val unlimited = info.total <= 0L
    val expireMillis = info.expire.takeIf { it > 0L }?.let { it * MILLIS_PER_SECOND }
    return SubscriptionInfoUiModel(
        title = info.title,
        usedBytes = info.used,
        totalBytes = if (unlimited) 0L else info.total,
        trafficFraction = if (unlimited) null else (info.used.toDouble() / info.total).toFloat().coerceIn(0f, 1f),
        expireMillis = expireMillis,
        expired = expireMillis != null && expireMillis <= nowMillis,
        supportUrl = info.supportUrl,
        webPageUrl = info.webPageUrl,
    )
}

/** Expiry date text, or [NO_EXPIRY_SYMBOL] when the subscription never expires. */
internal fun expiryLabel(expireMillis: Long?, formatDate: (Long) -> String): String =
    expireMillis?.let(formatDate) ?: NO_EXPIRY_SYMBOL

/**
 * Account information a subscription panel published in the response headers of the
 * subscription URL (traffic of the quota, expiry date, support and page links), shown in the
 * subscription card of [SubSettingActivity]. The caller shows nothing when the panel sent no
 * headers (upstream `b8d13bf5`, `f94e9978`, `6e9dfe2a`; the floating card over the server list
 * was dropped by upstream `591cc251`).
 */
@Composable
internal fun SubscriptionInfoBox(
    model: SubscriptionInfoUiModel,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Figures and the slash between them always read left to right, also in right-to-left languages;
    // otherwise the bidi algorithm swaps "used / total" around the slash.
    val figuresStyle = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr)
    val expiryColor = if (model.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // One semantics node for the read-only figures so TalkBack reads them in one go.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically
            ) {
                val totalText = if (model.totalBytes > 0L) {
                    model.totalBytes.toTrafficString()
                } else {
                    stringResource(R.string.sub_info_unlimited)
                }
                Text(
                    text = stringResource(R.string.sub_info_traffic, model.usedBytes.toTrafficString(), totalText),
                    modifier = Modifier.weight(1f, fill = false),
                    style = figuresStyle,
                    color = if (model.trafficLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.size(8.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_stopwatch_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = expiryColor
                )
                Spacer(Modifier.size(2.dp))
                Text(
                    text = expiryLabel(model.expireMillis) { Utils.formatTimestamp(it, EXPIRY_DATE_PATTERN) },
                    style = figuresStyle,
                    color = expiryColor,
                    maxLines = 1
                )
            }
            model.supportUrl?.let { url ->
                InfoIconButton(
                    iconRes = if (SubscriptionInfoParser.isTelegramLink(url)) {
                        R.drawable.ic_telegram_24dp
                    } else {
                        R.drawable.ic_feedback_24dp
                    },
                    contentDescription = stringResource(R.string.sub_info_open_support),
                    onClick = { onOpenLink(url) }
                )
            }
            model.webPageUrl?.let { url ->
                InfoIconButton(
                    iconRes = R.drawable.ic_about_24dp,
                    contentDescription = stringResource(R.string.sub_info_open_page),
                    onClick = { onOpenLink(url) }
                )
            }
        }
        model.trafficFraction?.let { fraction ->
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .clearAndSetSemantics {},
                color = if (model.trafficLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun InfoIconButton(@DrawableRes iconRes: Int, contentDescription: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp).dpadFocusRing()) {
        Icon(painterResource(iconRes), contentDescription, Modifier.size(20.dp))
    }
}
