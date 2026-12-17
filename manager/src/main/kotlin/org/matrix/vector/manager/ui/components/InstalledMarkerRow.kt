package org.matrix.vector.manager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.matrix.vector.manager.R
import org.matrix.vector.ui.theme.Mono

@Composable
fun InstalledMarkerRow(
    versionCode: Long,
    commitsAhead: Int,
    aheadOfMaster: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (aheadOfMaster) colors.tertiary else colors.primary
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(22.dp).height(2.dp).background(accent),
            contentAlignment = Alignment.Center,
        ) {}
        Spacer(Modifier.width(8.dp))
        Text(
            text =
                if (aheadOfMaster) stringResource(R.string.home_custom_build)
                else pluralStringResource(R.plurals.home_commits_ahead, commitsAhead, commitsAhead),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.home_your_build, versionCode),
            style = Mono,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(accent.copy(alpha = 0.45f)))
    }
}
