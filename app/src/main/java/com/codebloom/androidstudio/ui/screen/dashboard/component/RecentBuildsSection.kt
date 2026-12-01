package com.codebloom.androidstudio.ui.screen.dashboard.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.data.repository.BuildRecord
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// [PERF-SDF-HOIST]
private val RELATIVE_TIME_FMT = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("MMM d", Locale.US)
}

/**
 * build
 */
@Composable
fun RecentBuildsSection(
    records: List<BuildRecord>,
    modifier: Modifier = Modifier
) {
    if (records.isEmpty()) return

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Recent builds",
                color = TextSecond,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "(${records.size})",
                color = TextMuted,
                fontSize = 11.sp
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(records.take(10), key = { "${it.projectId}-${it.timestamp}" }) { record ->
                BuildRecordChip(record)
            }
        }
    }
}

@Composable
private fun BuildRecordChip(record: BuildRecord) {
    val accent = if (record.success) Success else ErrorRed
    val icon = if (record.success) Icons.Default.CheckCircle else Icons.Default.Cancel
    val variantColor = when (record.variant) {
        BuildVariant.RELEASE -> Success
        BuildVariant.DEBUG -> Accent
    }
    val variantLabel = when (record.variant) {
        BuildVariant.RELEASE -> "REL"
        BuildVariant.DEBUG -> "DBG"
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(variantColor.copy(alpha = 0.18f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                variantLabel,
                color = variantColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            formatRelativeTime(record.timestamp),
            color = TextMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun formatRelativeTime(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < 60_000 -> "now"
        diff < 3600_000 -> "${diff / 60_000}m"
        diff < 24 * 3600_000L -> "${diff / 3600_000}h"
        else -> RELATIVE_TIME_FMT.get()!!.format(Date(timestamp))
    }
}
