package app.pequenos.passos.android.ui.more

import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.ui.auth.AccountInviteCard
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.notifications.NotificationsOffNote
import app.pequenos.passos.android.ui.notifications.rememberNotificationsEnabled
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

@Composable
fun MoreRoute(
    viewModel: MoreViewModel,
    onCreateAccount: () -> Unit = {},
    onSignIn: () -> Unit = {},
    /** No modo conta: sincronização, pendências e saída da conta no lugar do convite. */
    account: AccountMoreViewModel? = null,
    onOpenSubscription: () -> Unit = {},
    onOpenMyData: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    val notificationsEnabled by rememberNotificationsEnabled()
    if (account == null) {
        MoreScreen(
            state, version, viewModel::setOpenDetailsAfterNotification,
            notificationsOff = state.remindersActive && !notificationsEnabled,
            onCreateAccount = onCreateAccount, onSignIn = onSignIn,
        )
    } else {
        val accountState by account.state.collectAsStateWithLifecycle()
        MoreScreen(
            state, version, viewModel::setOpenDetailsAfterNotification,
            notificationsOff = state.remindersActive && !notificationsEnabled,
            accountMode = true,
            accountSync = {
                SubscriptionCard(state.premium, onOpenSubscription)
                AccountSyncSection(accountState, account::syncNow, onSignIn, account::dismissIssue)
                MyDataCard(onOpenMyData)
            },
            accountActions = { AccountActionsSection(accountState, account::requestSignOut, account::requestDelete) },
        )
        AccountExitDialogs(accountState, account)
    }
}

@Composable
fun MoreScreen(
    state: MoreUiState,
    version: String,
    onOpenDetails: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Há lembretes ligados, mas as notificações estão desativadas no aparelho. */
    notificationsOff: Boolean = false,
    onCreateAccount: () -> Unit = {},
    onSignIn: () -> Unit = {},
    /** Modo conta: sem aviso de "somente no aparelho" nem convite; o plano mostra "Com conta". */
    accountMode: Boolean = false,
    accountSync: @Composable () -> Unit = {},
    accountActions: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.nav_more), style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() },
        )
        if (accountMode) {
            PlanCard(state, accountMode = true)
            accountSync()
        } else {
            DeviceCard()
            PlanCard(state)
            SyncRow()
            AccountInviteCard(stringResource(R.string.more_invite_title), stringResource(R.string.more_invite_body), onCreateAccount, onSignIn)
        }
        if (notificationsOff) NotificationsOffNote()
        Column(
            modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
                .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(vertical = 4.dp),
        ) {
            // Só as preferências começam abertas: é onde está o único controle desta tela.
            Accordion(stringResource(R.string.more_group_settings), initiallyOpen = true) {
                SettingSwitch(
                    stringResource(R.string.more_setting_open_details), stringResource(R.string.more_setting_open_details_hint),
                    state.openDetailsAfterNotification, onOpenDetails,
                )
            }
            HorizontalDivider(color = PpColors.CardBorder)
            Accordion(stringResource(R.string.more_group_about), initiallyOpen = false) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.more_about_body), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
                    if (version.isNotEmpty()) {
                        Text(stringResource(R.string.more_about_version, version), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
                    }
                }
            }
        }
        if (accountMode) accountActions()
    }
}

@Composable
private fun DeviceCard() {
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.SurfaceSecondary, PpShapes.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.more_device_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
        Text(stringResource(R.string.more_device_body), style = MaterialTheme.typography.bodySmall, color = PpColors.TextLabel)
    }
}

@Composable
private fun PlanCard(state: MoreUiState, accountMode: Boolean = false) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.BrandDark, PpShapes.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.more_usage, state.activeLimit, state.activeHabits, state.activeLimit),
                style = MaterialTheme.typography.titleMedium, color = PpColors.PageBackground, modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(if (!accountMode) R.string.plan_free_no_account else if (state.premium) R.string.more_plan_premium else R.string.more_plan_account), style = MaterialTheme.typography.labelMedium, color = PpColors.BrandDark,
                modifier = Modifier.clip(PpShapes.Tag).background(PpColors.SageLight).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        Text(stringResource(R.string.more_plan_caption), style = MaterialTheme.typography.bodySmall, color = PpColors.SageLight)
    }
}

/** Modo conta: plano atual e entrada para a assinatura (pagamento simulado). */
@Composable
private fun SubscriptionCard(premium: Boolean, onOpen: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
            .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.more_subscription_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
        Text(
            stringResource(if (premium) R.string.more_subscription_premium else R.string.more_subscription_free),
            style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel,
        )
        WideButton(stringResource(if (premium) R.string.more_subscription_open_premium else R.string.more_subscription_open), onOpen, outlined = true)
    }
}

/** Modo conta: pedir uma cópia dos dados da conta (LGPD), em qualquer plano. */
@Composable
private fun MyDataCard(onOpen: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
            .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.more_mydata_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
        Text(stringResource(R.string.more_mydata_body), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
        WideButton(stringResource(R.string.more_mydata_open), onOpen, outlined = true)
    }
}

@Composable
private fun SyncRow() {
    Row(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
            .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(R.string.more_sync_label), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextPrimary)
        Text(stringResource(R.string.more_sync_value), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
    }
}

@Composable
private fun Accordion(title: String, initiallyOpen: Boolean, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
                .semantics { stateDescription = if (open) "Aberto" else "Fechado" }
                .clickable(role = Role.Button) { open = !open }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = PpColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(if (open) "−" else "+", style = MaterialTheme.typography.titleMedium, color = PpColors.TextSecondary)
        }
        AnimatedVisibility(open) { content() }
    }
}

@Composable
private fun SettingSwitch(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = PpColors.TextPrimary)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        }
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = PpColors.BrandDark, checkedThumbColor = PpColors.PageBackground),
        )
    }
}
