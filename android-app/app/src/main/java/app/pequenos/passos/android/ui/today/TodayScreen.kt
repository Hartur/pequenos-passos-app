package app.pequenos.passos.android.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.ui.habits.HabitLabels
import app.pequenos.passos.android.ui.habits.InfoDialog
import app.pequenos.passos.android.ui.habits.NoteCard
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.auth.AccountInviteCard
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes
import java.time.LocalDate
import java.util.UUID

/**
 * Hoje, sem conta. [openHabitId] e [openDate] abrem a complementação ao entrar (rota de [TodayRoutes.detail]).
 */
@Composable
fun TodayRoute(
    viewModel: TodayViewModel,
    openHabitId: UUID?,
    openDate: LocalDate?,
    onOpenHabits: () -> Unit,
    onCreateAccount: () -> Unit = {},
    onSignIn: () -> Unit = {},
    /** Veio de uma notificação que não pôde criar registro por causa do limite do dia. */
    showLimitNotice: Boolean = false,
    /** Modo conta no plano gratuito: leva à assinatura a partir da explicação do limite. */
    onSeePremium: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openHabitId, openDate) {
        if (openHabitId != null && !opened) {
            opened = true
            viewModel.openDetail(openHabitId, openDate)
            if (showLimitNotice) viewModel.showLimitNotice()
        }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshToday()
        onPauseOrDispose { }
    }
    TodayScreen(
        state = state,
        onPickDay = viewModel::selectDay,
        onBackToToday = viewModel::backToToday,
        onToggle = viewModel::toggle,
        onDetail = { viewModel.openDetail(it) },
        onOpenHabits = onOpenHabits,
        onCreateAccount = onCreateAccount,
        onSignIn = onSignIn,
        onSeePremium = onSeePremium,
        onDismissNotice = viewModel::dismissNotice,
        onDismissDetail = viewModel::dismissDetail,
        onQuantity = viewModel::onQuantity,
        onStep = viewModel::step,
        onChoose = viewModel::choose,
        onObservation = viewModel::onObservation,
        onSave = viewModel::saveDetail,
    )
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onPickDay: (LocalDate) -> Unit,
    onBackToToday: () -> Unit,
    onToggle: (UUID) -> Unit,
    onDetail: (UUID) -> Unit,
    onOpenHabits: () -> Unit,
    onCreateAccount: () -> Unit,
    onSignIn: () -> Unit,
    onDismissNotice: () -> Unit,
    onDismissDetail: () -> Unit,
    onQuantity: (String) -> Unit,
    onStep: (Int) -> Unit,
    onChoose: (ResultChoice) -> Unit,
    onObservation: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    onSeePremium: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Sem conta: só a data, sem avatar, cumprimento ou nome.
        Text(
            TodayLabels.headerDate(state.today),
            style = MaterialTheme.typography.headlineMedium,
            color = PpColors.BrandDark,
        )
        WeekStrip(state, onPickDay)
        if (state.isPast || state.isFuture) {
            RetroStrip(stringResource(if (state.isFuture) R.string.today_future else R.string.today_retro, TodayLabels.shortDate(state.selected)), onBackToToday)
        }
        when {
            state.loading -> Text(stringResource(R.string.today_loading), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            state.items.isEmpty() -> EmptyState(state.hasActiveHabits, onOpenHabits)
            else -> {
                Summary(state.summary)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.items.forEach { item ->
                        TodayHabitCard(
                            item = item,
                            enabled = !state.isFuture,
                            onToggle = { onToggle(item.habit.id) },
                            onDetail = { onDetail(item.habit.id) },
                            logLimit = state.logLimit,
                        )
                    }
                }
                if (state.items.any { it.logs.size >= state.logLimit }) {
                    NoteCard(pluralStringResource(R.plurals.today_limit_note, state.logLimit, state.logLimit))
                }
            }
        }
        // Convite com os botões de acesso, só sem conta (em modo conta, `onSeePremium` é informado); não interrompe o registro.
        if (onSeePremium == null) {
            AccountInviteCard(stringResource(R.string.today_invite_title), stringResource(R.string.today_invite_body), onCreateAccount, onSignIn)
        }
    }
    state.sheet?.let {
        DetailSheet(
            sheet = it, today = state.today, onDismiss = onDismissDetail, onQuantity = onQuantity,
            onStep = onStep, onChoose = onChoose, onObservation = onObservation, onSave = onSave,
        )
    }
    state.notice?.let { notice ->
        when (notice) {
            TodayNotice.LIMIT_REACHED -> InfoDialog(
                title = stringResource(R.string.today_notice_limit_title),
                text = if (onSeePremium != null && state.logLimit <= 1) {
                    stringResource(R.string.today_notice_limit_body_free_account, state.logLimit)
                } else {
                    pluralStringResource(R.plurals.today_notice_limit_body, state.logLimit, state.logLimit)
                },
                onDismiss = onDismissNotice,
                actionLabel = onSeePremium?.takeIf { state.logLimit <= 1 }?.let { stringResource(R.string.limit_see_premium) },
                onAction = { onDismissNotice(); onSeePremium?.invoke() },
            )
            TodayNotice.NOT_SAVED -> InfoDialog(null, stringResource(R.string.today_notice_not_saved), onDismissNotice)
        }
    }
}

@Composable
private fun WeekStrip(state: TodayUiState, onPick: (LocalDate) -> Unit) {
    val group = stringResource(R.string.today_week_group)
    Row(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = group },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        state.week.forEachIndexed { index, day ->
            val future = day.isAfter(state.today)
            val dayState = state.weekStates.getOrElse(index) { RecordState.NONE }
            val selected = day == state.selected
            val description = TodayLabels.dayDescription(day, dayState, future)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) PpColors.Surface else Color.Transparent, RoundedCornerShape(14.dp))
                    .border(1.5.dp, if (selected) PpColors.Sage else Color.Transparent, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = { onPick(day) })
                    .semantics { contentDescription = description; this.selected = selected }
                    .padding(top = 8.dp, bottom = 10.dp),
            ) {
                Text(
                    HabitLabels.dayLetter(day.dayOfWeek),
                    style = MaterialTheme.typography.labelSmall,
                    color = PpColors.TextSecondary,
                )
                DayDot(day.dayOfMonth, dayState, future)
            }
        }
    }
}

/** Bolinha do dia: completo (verde), parcial (amarelo), não realizado (cinza com borda) e sem registro (vazia). */
@Composable
private fun DayDot(number: Int, state: RecordState, future: Boolean) {
    val (fill, ink, border) = when {
        future -> Triple(Color.Transparent, PpColors.TextSecondary, PpColors.InactiveBorder)
        state == RecordState.DONE -> Triple(PpColors.Complete, PpColors.PageBackground, PpColors.Complete)
        state == RecordState.PARTIAL -> Triple(PpColors.Partial, Color(0xFF3D2E08), PpColors.Partial)
        state == RecordState.NOT_DONE -> Triple(PpColors.SurfaceSecondary, PpColors.TextLabel, PpColors.TextDisabled)
        else -> Triple(Color.Transparent, PpColors.BrandDark, PpColors.InactiveBorder)
    }
    Box(
        modifier = Modifier.size(32.dp).clip(CircleShape).background(fill, CircleShape)
            .drawBehind {
                val width = 1.5.dp.toPx()
                drawCircle(
                    color = border,
                    radius = (size.minDimension - width) / 2,
                    style = Stroke(width, pathEffect = if (future) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(number.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = if (future) FontWeight.Normal else FontWeight.Bold, color = ink)
    }
}

@Composable
private fun RetroStrip(text: String, onBack: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().clip(PpShapes.Field).background(PpColors.NoticeBackground, PpShapes.Field)
            .padding(start = 14.dp, end = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = PpColors.NoticeText, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier.defaultMinSize(minHeight = 44.dp).clickable(role = Role.Button, onClick = onBack).padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.today_back_to_today), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, color = PpColors.NoticeText, textDecoration = TextDecoration.Underline,
            )
        }
    }
}

@Composable
private fun Summary(summary: DaySummary) {
    val details = buildList {
        if (summary.partial > 0) add(pluralStringResource(R.plurals.today_summary_partial, summary.partial, summary.partial))
        if (summary.notDone > 0) add(pluralStringResource(R.plurals.today_summary_not_done, summary.notDone, summary.notDone))
        if (summary.none > 0) add(pluralStringResource(R.plurals.today_summary_none, summary.none, summary.none))
    }.joinToString(" · ")
    Column {
        Text(
            pluralStringResource(R.plurals.today_summary_title, summary.total, summary.done, summary.total),
            style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark,
        )
        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
        Text(stringResource(R.string.today_summary_hint), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
    }
}

@Composable
private fun EmptyState(hasActiveHabits: Boolean, onOpenHabits: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(if (hasActiveHabits) R.string.today_empty_day_title else R.string.today_empty_none_title),
            style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark,
        )
        Text(
            stringResource(if (hasActiveHabits) R.string.today_empty_day_body else R.string.today_empty_none_body),
            style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary,
        )
        WideButton(
            text = stringResource(if (hasActiveHabits) R.string.today_empty_day_action else R.string.today_empty_none_action),
            onClick = onOpenHabits, outlined = hasActiveHabits,
        )
    }
}
