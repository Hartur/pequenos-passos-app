package app.pequenos.passos.android.ui.subscription

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.ui.auth.AccessScaffold
import app.pequenos.passos.android.ui.auth.FormMessage
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LongDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' y", Locale.forLanguageTag("pt-BR"))

internal fun formatLongDate(instant: Instant): String = LongDate.format(instant.atZone(ZoneId.systemDefault()))

/** Assinatura: planos lado a lado, aviso de pagamento simulado antes de qualquer ação e confirmação de cada mudança. */
@Composable
fun SubscriptionRoute(viewModel: SubscriptionViewModel, onBack: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    AccessScaffold(stringResource(R.string.subscription_title), onBack) {
        Text(
            stringResource(if (s.plan.premium) R.string.subscription_current_premium else R.string.subscription_current_free),
            style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary,
        )
        // O aviso vem antes de qualquer botão: nenhuma cobrança é feita.
        FormMessage(s.info?.paymentNotice ?: stringResource(R.string.subscription_payment_notice), error = false)
        if (s.loadFailed) {
            FormMessage(stringResource(R.string.subscription_load_failed), error = true)
            WideButton(stringResource(R.string.subscription_retry), viewModel::load, outlined = true)
        }
        s.error?.let { FormMessage(stringResource(errorRes(it)), error = true) }
        s.done?.let { FormMessage(stringResource(doneRes(it)), error = false) }
        if (s.plan.choicePending) {
            FormMessage(stringResource(R.string.subscription_choice_pending), error = false)
        } else if (!s.plan.premium && s.plan.hiddenHabitCount > 0) {
            FormMessage(hiddenText(s.plan.hiddenHabitCount, s.plan.removalAt), error = false)
        }
        PlanCard(
            name = stringResource(R.string.subscription_plan_free), limits = if (s.plan.premium) PlanLimits.FREE else s.plan.limits,
            current = !s.plan.premium,
        )
        PlanCard(
            name = stringResource(R.string.subscription_plan_premium), limits = if (s.plan.premium) s.plan.limits else PlanLimits.PREMIUM,
            current = s.plan.premium,
        ) {
            val info = s.info
            if (!s.plan.premium) {
                WideButton(stringResource(R.string.subscription_subscribe), { viewModel.request(SubscriptionAction.SUBSCRIBE) }, enabled = !s.busy)
            } else {
                info?.periodEnd?.let { end ->
                    Text(
                        stringResource(if (info.cancelAtPeriodEnd) R.string.subscription_canceled_until else R.string.subscription_valid_until, formatLongDate(end)),
                        style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel,
                    )
                }
                if (info != null) {
                    if (info.cancelAtPeriodEnd) {
                        WideButton(stringResource(R.string.subscription_resume), { viewModel.request(SubscriptionAction.RESUME) }, enabled = !s.busy)
                    } else {
                        WideButton(stringResource(R.string.subscription_cancel), { viewModel.request(SubscriptionAction.CANCEL) }, enabled = !s.busy, outlined = true)
                    }
                }
            }
        }
        Text(stringResource(R.string.subscription_footnote), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
    }
    s.confirming?.let { ConfirmDialog(it, s.busy, viewModel::confirm, viewModel::dismissConfirm) }
}

@Composable
private fun PlanCard(name: String, limits: PlanLimits, current: Boolean, actions: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.Surface, PpShapes.Card)
            .border(1.dp, if (current) PpColors.BrandDark else PpColors.CardBorder, PpShapes.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark, modifier = Modifier.weight(1f))
            if (current) {
                Text(
                    stringResource(R.string.subscription_your_plan), style = MaterialTheme.typography.labelMedium, color = PpColors.BrandDark,
                    modifier = Modifier.clip(PpShapes.Tag).background(PpColors.SageLight).padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
        Text(pluralStringResource(R.plurals.subscription_limit_habits, limits.activeHabits, limits.activeHabits), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
        Text(pluralStringResource(R.plurals.subscription_limit_logs, limits.logsPerHabitPerDay, limits.logsPerHabitPerDay), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
        actions()
    }
}

@Composable
internal fun hiddenText(count: Int, removalAt: Instant?): String =
    if (removalAt != null) {
        pluralStringResource(R.plurals.subscription_hidden_until, count, count, formatLongDate(removalAt))
    } else {
        pluralStringResource(R.plurals.subscription_hidden, count, count)
    }

@Composable
private fun ConfirmDialog(action: SubscriptionAction, busy: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val (title, body, confirm) = when (action) {
        SubscriptionAction.SUBSCRIBE -> Triple(R.string.subscription_confirm_subscribe_title, R.string.subscription_confirm_subscribe_body, R.string.subscription_confirm_subscribe)
        SubscriptionAction.CANCEL -> Triple(R.string.subscription_confirm_cancel_title, R.string.subscription_confirm_cancel_body, R.string.subscription_cancel)
        SubscriptionAction.RESUME -> Triple(R.string.subscription_confirm_resume_title, R.string.subscription_confirm_resume_body, R.string.subscription_resume)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = { TextButton(onClick = onConfirm, enabled = !busy) { Text(stringResource(confirm), color = PpColors.BrandDark) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
        containerColor = PpColors.Surface,
    )
}

@androidx.annotation.StringRes
private fun errorRes(error: SubscriptionError): Int = when (error) {
    SubscriptionError.NOT_ACTIVE -> R.string.subscription_error_not_active
    SubscriptionError.NOT_RESUMABLE -> R.string.subscription_error_not_resumable
    SubscriptionError.PERIOD_ENDED -> R.string.subscription_error_period_ended
    SubscriptionError.NOT_APPROVED -> R.string.subscription_error_not_approved
    SubscriptionError.NETWORK -> R.string.subscription_error_network
    SubscriptionError.SESSION_EXPIRED -> R.string.subscription_error_expired
    SubscriptionError.GENERIC -> R.string.subscription_error_generic
}

@androidx.annotation.StringRes
private fun doneRes(done: SubscriptionDone): Int = when (done) {
    SubscriptionDone.SUBSCRIBED -> R.string.subscription_done_subscribed
    SubscriptionDone.SUBSCRIBED_RESTORED -> R.string.subscription_done_restored
    SubscriptionDone.CANCELED -> R.string.subscription_done_canceled
    SubscriptionDone.RESUMED -> R.string.subscription_done_resumed
}
