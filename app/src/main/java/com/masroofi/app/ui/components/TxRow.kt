package com.masroofi.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.masroofi.app.data.db.AccountEntity
import com.masroofi.app.data.db.CategoryEntity
import com.masroofi.app.data.db.TransactionEntity
import com.masroofi.app.domain.model.*
import com.masroofi.app.ui.iconFor
import com.masroofi.app.ui.iconForKind
import com.masroofi.app.ui.theme.Palette

@Composable
fun TxRow(tx: TransactionEntity, account: AccountEntity?, category: CategoryEntity?, onClick: () -> Unit, showDate: Boolean = false) {
    val credit = tx.direction == TxDirection.CREDIT
    val transfer = tx.treatment == Treatment.TRANSFER
    val amountColor = when {
        tx.status != TxStatus.POSTED || tx.reversedById != null -> MaterialTheme.colorScheme.onSurfaceVariant
        transfer -> MaterialTheme.colorScheme.onSurface
        credit -> Palette.Income
        else -> Palette.Expense
    }
    val tint = category?.let { colorOf(it.colorArgb) } ?: if (credit) Palette.Income else MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(if (category != null && !credit) iconFor(category.iconKey) else iconForKind(tx.kind), tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tx.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    listOfNotNull(account?.name, if (credit) tx.kind.arabic else category?.name, if (showDate) tx.occurredAt.dateText() else tx.occurredAt.timeText()).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                when {
                    tx.reversedById != null -> Pill("معكوسة", Color(0xFF8E8E93))
                    tx.status == TxStatus.PENDING -> Pill("معلقة", Palette.Warn)
                    tx.status == TxStatus.REJECTED -> Pill("مرفوضة", Palette.Expense)
                    transfer -> Pill("تحويل داخلي", MaterialTheme.colorScheme.primary)
                    tx.treatment == Treatment.REFUND -> Pill("استرداد", Palette.Emerald700)
                    tx.kind == TxKind.BALANCE_ADJUSTMENT -> Pill("تسوية", Palette.Gold)
                    tx.treatment == Treatment.EXPENSE && (tx.categoryId == null || category?.name == "أخرى") -> Pill("غير مصنّفة", Palette.Warn)
                }
            }
        }
        val sign = if (tx.status != TxStatus.POSTED || transfer) "" else if (credit) "+" else "-"
        Column(horizontalAlignment = Alignment.End) {
            MoneyText(tx.amount, color = amountColor, sizeSp = 15, signed = false, forceVisible = false)
            if (sign.isNotEmpty() && !LocalHideBalances.current) Text(if (credit) "+ دخل" else "- خرج", style = MaterialTheme.typography.labelSmall, color = amountColor)
        }
    }
}
