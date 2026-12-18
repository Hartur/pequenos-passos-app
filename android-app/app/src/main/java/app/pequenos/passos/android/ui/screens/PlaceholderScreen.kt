package app.pequenos.passos.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pequenos.passos.android.R

/** Tela provisória de cada destino, até os incrementos que a implementam. */
@Composable
fun PlaceholderScreen(title: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp)) {
        Text(text = title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        Text(
            text = stringResource(R.string.placeholder_in_progress),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
