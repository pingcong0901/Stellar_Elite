package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.Entitlements
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.Tier

/**
 * 功能入口拦截：页面照常显示，用户点某个功能时——
 * 1. 还没完成认证 → 弹窗说明未认证，引导去认证；
 * 2. 当前套餐不含该功能 → 弹窗说明哪个套餐包含 / 可否加购，引导去订阅（老板）或联系老板（管理者）。
 * 只是界面引导，真正的限制仍在数据库（RLS / 触发器）。
 */
class AccessGate internal constructor() {
    internal var verified by mutableStateOf(true)
    internal var entitlements by mutableStateOf<Entitlements?>(null)
    internal var canSubscribe by mutableStateOf(false)
    internal var driver by mutableStateOf(false)
    /** 认证都已通过，只是企业入驻申请还在等平台审核（这时不该叫用户“去认证”）。 */
    internal var pendingReview by mutableStateOf(false)
    internal var onVerify: () -> Unit = {}
    internal var onSubscribe: () -> Unit = {}
    internal var prompt by mutableStateOf<Prompt?>(null)

    internal sealed interface Prompt {
        data object Unverified : Prompt
        data object PendingReview : Prompt
        data class Locked(val feature: Feature) : Prompt
    }

    /** 检查通过才执行 [action]。[needsVerification] = 该功能要求已完成认证。 */
    fun run(feature: Feature? = null, needsVerification: Boolean = true, action: () -> Unit) {
        when {
            needsVerification && !verified -> prompt = if (pendingReview) Prompt.PendingReview else Prompt.Unverified
            feature != null && entitlements != null && !entitlements!!.has(feature) -> prompt = Prompt.Locked(feature)
            else -> action()
        }
    }

    fun allows(feature: Feature? = null, needsVerification: Boolean = true) =
        (!needsVerification || verified) && (feature == null || entitlements == null || entitlements!!.has(feature))
}

val LocalAccessGate = staticCompositionLocalOf { AccessGate() }

@Composable
fun rememberAccessGate(
    verified: Boolean,
    entitlements: Entitlements?,
    canSubscribe: Boolean,
    driver: Boolean = false,
    pendingReview: Boolean = false,
    onVerify: () -> Unit,
    onSubscribe: () -> Unit = {},
): AccessGate {
    val gate = remember { AccessGate() }
    gate.verified = verified
    gate.entitlements = entitlements
    gate.canSubscribe = canSubscribe
    gate.driver = driver
    gate.pendingReview = pendingReview
    gate.onVerify = onVerify
    gate.onSubscribe = onSubscribe
    return gate
}

/** 显示拦截弹窗（放在页面框架里一次即可）。 */
@Composable
fun AccessGatePrompts(gate: AccessGate) {
    val w = strings.workspace
    when (val p = gate.prompt) {
        null -> {}
        AccessGate.Prompt.Unverified -> PlatformAlert(
            title = w.notVerifiedTitle,
            message = if (gate.driver) w.notVerifiedDriver else w.notVerifiedCompany,
            actions = listOf(AlertAction(w.later, AlertAction.Style.CANCEL), AlertAction(w.goVerify) { gate.onVerify() }),
            onDismiss = { gate.prompt = null },
        )
        AccessGate.Prompt.PendingReview -> PlatformAlert(
            title = w.pendingReviewTitle,
            message = w.pendingReviewBody,
            actions = listOf(AlertAction(w.gotIt, AlertAction.Style.CANCEL)),
            onDismiss = { gate.prompt = null },
        )
        is AccessGate.Prompt.Locked -> {
            val current = gate.entitlements?.tier
            val lowest = Tier.lowestWith(p.feature)
            val addable = current != null && p.feature in current.addonOptions
            val message = buildString {
                append(w.featureIncludedIn(w.featureName(p.feature), lowest?.let(w::tierName)))
                if (addable) append("\n").append(w.featureAddable(p.feature.addonPrice ?: 0))
                current?.let { append("\n").append(w.yourPlan(w.tierName(it))) }
                if (!gate.canSubscribe) append("\n").append(w.askOwnerToUpgrade)
            }
            PlatformAlert(
                title = w.featureLockedTitle,
                message = message,
                actions = if (gate.canSubscribe) listOf(
                    AlertAction(w.later, AlertAction.Style.CANCEL),
                    AlertAction(if (addable) w.upgradeOrAddon else w.goSubscribe) { gate.onSubscribe() },
                ) else listOf(AlertAction(w.gotIt, AlertAction.Style.CANCEL)),
                onDismiss = { gate.prompt = null },
            )
        }
    }
}
