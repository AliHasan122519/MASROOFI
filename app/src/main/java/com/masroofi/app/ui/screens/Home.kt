package com.masroofi.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.masroofi.app.core.Periods
import com.masroofi.app.data.db.AccountEntity
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.AppViewModel
import com.masroofi.app.ui.Banks
import com.masroofi.app.ui.components.*
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.theme.Palette

@Composable
fun StatTile(title: String, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, content: @Composable () -> Unit) {
    SoftCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint, 34); Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp)); content()
    }
}

@Composable
fun AccountCard(a: AccountEntity, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bank = Banks.byCode(a.bankCode)
    val base = colorOf(a.colorArgb)
    Box(
        modifier.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(base, base.copy(alpha = .78f), Palette.Emerald900))).clickable(onClick = onClick).padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.bankName, color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1)
                Icon(if (a.type == AccountType.CASH) Icons.Rounded.Payments else Icons.Rounded.Contactless, null, tint = Palette.Gold, modifier = Modifier.size(22.dp))
            }
            Text(a.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Spacer(Modifier.height(14.dp))
            if (a.id in LocalPendingBaselines.current) Text("الرصيد يُحدَّد من أول إشعار", color = Palette.GoldSoft, style = MaterialTheme.typography.bodyMedium)
            else MoneyText(a.currentBalance, color = Color.White, sizeSp = 22)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a.last4?.let { "•••• $it" } ?: "—", color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Text(a.type.arabic, color = Palette.GoldSoft, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

