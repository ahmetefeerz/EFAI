package app.efai.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.efai.domain.model.ConnectionState

@Composable
fun connectionLabel(state: ConnectionState): String = stringResource(
    when (state) {
        ConnectionState.UNKNOWN -> R.string.conn_unknown
        ConnectionState.NOT_CONFIGURED -> R.string.conn_not_configured
        ConnectionState.OFFLINE -> R.string.conn_offline
        ConnectionState.CONNECTED -> R.string.conn_connected
        ConnectionState.LIMITED -> R.string.conn_limited
        ConnectionState.QUOTA_EXHAUSTED -> R.string.conn_quota
        ConnectionState.SERVER_UNAVAILABLE -> R.string.conn_server
    },
)

@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun connectionColor(state: ConnectionState): Color = when (state) {
    ConnectionState.CONNECTED -> EfAiColors.success
    ConnectionState.LIMITED, ConnectionState.UNKNOWN -> EfAiColors.gold
    ConnectionState.OFFLINE, ConnectionState.NOT_CONFIGURED -> EfAiColors.textMuted
    ConnectionState.QUOTA_EXHAUSTED, ConnectionState.SERVER_UNAVAILABLE -> EfAiColors.danger
}

/** Small, honest connection indicator; tapping opens the connection explanation. */
@Composable
fun ConnectionChip(state: ConnectionState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(EfAiColors.panel)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.conn_details), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(connectionColor(state))
        Spacer(Modifier.width(8.dp))
        Text(connectionLabel(state), style = MaterialTheme.typography.labelMedium, color = EfAiColors.text)
    }
}
