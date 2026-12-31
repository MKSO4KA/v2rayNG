package com.v2ray.ang.ui.subscription

import android.app.Application
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.SubscriptionUpdateMessage
import com.v2ray.ang.dto.SubscriptionUpdateResult
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.handler.AngConfigManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared subscription update logic (upstream `30431ec2`, `10a9843d`, `bb59a71c`): the quick local
 * update of one or all subscriptions with loading state and result toast, and the background
 * update through [com.v2ray.ang.service.SubscriptionUpdateService] with the subscriptions the
 * caller selected in [SubscriptionUpdateDialog].
 */
class SubscriptionUpdateViewModel(application: Application) : BaseViewModel(application) {

    fun getUpdatableSubscriptions(): List<SubscriptionCache> =
        MmkvManager.decodeSubscriptions()
            .filter { it.subscription.enabled && it.subscription.url.isNotEmpty() }

    /**
     * Update the selected subscription, or every subscription when [subId] is null, on this side
     * of the service: the loading indicator of the owning screen follows [onLoadingStateChanged],
     * [onUpdated] runs once the result is known.
     */
    fun updateSubscriptionsOnly(
        subId: String? = null,
        onLoadingStateChanged: ((Boolean) -> Unit)? = null,
        onUpdated: (() -> Unit)? = null
    ) {
        launchLoading {
            onLoadingStateChanged?.invoke(true)
            try {
                val result = withContext(Dispatchers.IO) {
                    if (subId != null) {
                        val subCache = MmkvManager.decodeSubscriptions().find { it.guid == subId }
                        if (subCache != null) {
                            AngConfigManager.updateConfigViaSub(subCache)
                        } else {
                            SubscriptionUpdateResult()
                        }
                    } else {
                        AngConfigManager.updateConfigViaSubAll()
                    }
                }

                when {
                    result.successCount + result.failureCount + result.skipCount == 0 ->
                        toast(R.string.title_update_subscription_no_subscription)

                    result.successCount > 0 && result.failureCount + result.skipCount == 0 ->
                        toast(
                            getQuantityString(
                                R.plurals.title_update_config_count,
                                result.configCount,
                                result.configCount,
                            )
                        )

                    else ->
                        toast(
                            getString(
                                R.string.title_update_subscription_result,
                                result.configCount,
                                result.successCount,
                                result.failureCount,
                                result.skipCount
                            )
                        )
                }
                if (result.configCount > 0) {
                    // The group tabs of the main screen hold the old profile names and counts.
                    SettingsChangeManager.makeSetupGroupTab()
                }
                onUpdated?.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Subscription update failed", e)
                toastError(R.string.toast_failure)
            } finally {
                onLoadingStateChanged?.invoke(false)
            }
        }
    }

    /**
     * Start the background update of [subIds] (all updatable subscriptions when null or empty)
     * through [com.v2ray.ang.service.SubscriptionUpdateService]: it applies the update, test,
     * cleanup and sorting switches of the update dialog.
     */
    fun updateSubscriptionsMore(
        subIds: List<String>? = null,
        onUpdated: (() -> Unit)? = null
    ) {
        val targets = subIds?.takeIf { it.isNotEmpty() }
        if (targets == null) {
            onUpdated?.invoke()
            return
        }

        SettingsChangeManager.makeSetupGroupTab()
        MessageHelper.sendMsg2SubscriptionService(
            app,
            SubscriptionUpdateMessage(AppConfig.MSG_SUB_UPDATE_START, false, targets)
        )

        toast(R.string.subscription_updater_job_tips)
        onUpdated?.invoke()
    }
}
