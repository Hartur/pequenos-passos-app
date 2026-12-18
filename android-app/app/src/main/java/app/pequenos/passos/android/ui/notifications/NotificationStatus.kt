package app.pequenos.passos.android.ui.notifications

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.pequenos.passos.android.R
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

/** Notificações permitidas para o app (permissão da API 33+ e configuração do sistema), relidas ao voltar à tela. */
@Composable
fun rememberNotificationsEnabled(): State<Boolean> {
    val context = LocalContext.current
    val enabled = remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    LifecycleResumeEffect(Unit) {
        enabled.value = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    return enabled
}

fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** Explicação neutra de que as notificações estão desativadas, com atalho para as configurações do sistema. */
@Composable
fun NotificationsOffNote(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.SurfaceSecondary, PpShapes.Card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.notifications_off_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
        Text(stringResource(R.string.notifications_off_body), style = MaterialTheme.typography.bodySmall, color = PpColors.TextLabel)
        TextButton(onClick = { openNotificationSettings(context) }) { Text(stringResource(R.string.notifications_open_settings)) }
    }
}
