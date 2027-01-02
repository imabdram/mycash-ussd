package com.mycash.ussd.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mycash.ussd.data.CustomerEntity
import com.mycash.ussd.data.TransactionEntity
import com.mycash.ussd.ui.components.PastelIconBox
import com.mycash.ussd.ui.components.StatusBadge
import com.mycash.ussd.ui.theme.MyCashColors
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeDashboard(
    customers: List<CustomerEntity>,
    transactions: List<TransactionEntity>,
    modifier: Modifier = Modifier,
    onAddCustomer: () -> Unit,
    onOpenCustomers: () -> Unit,
    onOpenActivity: () -> Unit
) {
    var dayStart by remember { mutableStateOf(startOfDayMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            val fresh = startOfDayMillis()
            if (fresh != dayStart) dayStart = fresh
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) dayStart = startOfDayMillis()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val monthStart = remember(dayStart) { startOfMonthMillis() }
    val sentToday = remember(transactions, dayStart) {
        transactions.filter { it.timestamp >= dayStart && it.status == "SENT" }.sumOf { it.amount }
    }
    val sentTodayCount = remember(transactions, dayStart) {
        transactions.count { it.timestamp >= dayStart && it.status == "SENT" }
    }
    val monthTx = remember(transactions, monthStart) {
        transactions.filter { it.timestamp >= monthStart }
    }
    val sentMonth = remember(monthTx) {
        monthTx.filter { it.status == "SENT" }.sumOf { it.amount }
    }
    val sentMonthCount = remember(monthTx) {
        monthTx.count { it.status == "SENT" }
    }
    val pendingCount = remember(transactions) {
        transactions.count { it.status == "QUEUED" || it.status == "SENDING" || it.status == "UNCONFIRMED" }
    }
    val failedCount = remember(transactions) {
        transactions.count { it.status == "FAILED" }
    }
    val enabledCustomers = remember(customers) { customers.count { it.isEnabled } }

    val last7Days = remember(transactions, dayStart) {
        val labels = SimpleDateFormat("EEE", Locale.getDefault())
        (6 downTo 0).map { offset ->
            val start = dayStart - offset * DAY_MS
            val end = start + DAY_MS
            val total = transactions
                .filter { it.status == "SENT" && it.timestamp >= start && it.timestamp < end }
                .sumOf { it.amount }
            labels.format(Date(start)) to total
        }
    }
    val chartMax = remember(last7Days) { last7Days.maxOfOrNull { it.second } ?: 0.0 }

    val myCashMonth = remember(monthTx) {
        monthTx.filter { it.status == "SENT" && it.channel != "SAHAL" }.sumOf { it.amount }
    }
    val sahalMonth = remember(monthTx) {
        monthTx.filter { it.status == "SENT" && it.channel == "SAHAL" }.sumOf { it.amount }
    }

    val topCustomers = remember(monthTx) {
        monthTx.filter { it.status == "SENT" }
            .groupBy { it.customerName?.takeIf { n -> n.isNotBlank() } ?: it.receivingNumber }
            .map { (name, list) -> name to list.sumOf { it.amount } }
            .sortedByDescending { it.second }
            .take(4)
    }
    val recent = remember(transactions) { transactions.take(4) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(2.dp))

        // Hero balance card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MyCashColors.HeroCardGradient)
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "TOTAL SENT TODAY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.7f)
                )
                Text(
                    "$${"%.2f".format(sentToday)}",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "$sentTodayCount transfer${if (sentTodayCount == 1) "" else "s"} today",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "This month",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Text(
                            "$${"%.2f".format(sentMonth)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "Transfers",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Text(
                            "$sentMonthCount",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "Customers",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Text(
                            "$enabledCustomers/${customers.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Quick actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onAddCustomer,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MyCashColors.BlueMid),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add customer", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onOpenCustomers,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MyCashColors.Border),
                contentPadding = PaddingValues(vertical = 12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MyCashColors.Surface,
                    contentColor = MyCashColors.TextPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Send,
                    contentDescription = null,
                    tint = MyCashColors.BlueMid,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Send money", fontWeight = FontWeight.SemiBold)
            }
        }

        // 2x2 stat tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatTile(
                label = "Sent today",
                value = "$${"%.2f".format(sentToday)}",
                sub = "$sentTodayCount sent",
                icon = Icons.Outlined.AccountBalanceWallet,
                tint = MyCashColors.Green,
                background = MyCashColors.GreenSoft,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "This month",
                value = "$${"%.2f".format(sentMonth)}",
                sub = "$sentMonthCount sent",
                icon = Icons.Outlined.History,
                tint = MyCashColors.BlueMid,
                background = MyCashColors.BlueSoft,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatTile(
                label = "Pending",
                value = "$pendingCount",
                sub = if (pendingCount == 0) "Nothing waiting" else "In queue",
                icon = Icons.Outlined.Schedule,
                tint = Color(0xFFB45309),
                background = MyCashColors.AmberSoft,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "Failed",
                value = "$failedCount",
                sub = if (failedCount == 0) "All clear" else "Check activity",
                icon = Icons.Outlined.ErrorOutline,
                tint = MyCashColors.BlueMid,
                background = MyCashColors.BlueSoft,
                modifier = Modifier.weight(1f)
            )
        }

        // 7-day chart
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Last 7 days",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                Text(
                    "$${"%.2f".format(last7Days.sumOf { it.second })}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextSecondary
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                last7Days.forEachIndexed { index, (dayLabel, total) ->
                    val fraction = if (chartMax > 0.0) (total / chartMax).toFloat() else 0f
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (total > 0.0) "$${"%.0f".format(total)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MyCashColors.TextMuted,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(70.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.68f)
                                    .height((70f * fraction.coerceAtLeast(if (total > 0.0) 0.08f else 0.03f)).dp)
                                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                    .background(
                                        if (index == last7Days.lastIndex) MyCashColors.BlueMid
                                        else if (total > 0.0) MyCashColors.Indigo
                                        else MyCashColors.ChartTrack
                                    )
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            dayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (index == last7Days.lastIndex) MyCashColors.TextPrimary else MyCashColors.TextMuted,
                            fontWeight = if (index == last7Days.lastIndex) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        // Channel mix
        if (myCashMonth + sahalMonth > 0.0) {
            SectionCard {
                Text(
                    "This month by wallet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                Spacer(Modifier.height(14.dp))
                val total = myCashMonth + sahalMonth
                ChannelBar(
                    label = "MyCash",
                    amount = myCashMonth,
                    fraction = (myCashMonth / total).toFloat(),
                    color = MyCashColors.BlueMid
                )
                Spacer(Modifier.height(12.dp))
                ChannelBar(
                    label = "Sahal",
                    amount = sahalMonth,
                    fraction = (sahalMonth / total).toFloat(),
                    color = MyCashColors.Teal
                )
            }
        }

        // Top customers
        if (topCustomers.isNotEmpty()) {
            SectionCard {
                Text(
                    "Top customers this month",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                Spacer(Modifier.height(12.dp))
                topCustomers.forEachIndexed { index, (name, total) ->
                    if (index > 0) Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MyCashColors.IndigoSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                name.firstOrNull()?.uppercase() ?: "?",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MyCashColors.Indigo
                            )
                        }
                        Text(
                            name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MyCashColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "$${"%.2f".format(total)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                    }
                }
            }
        }

        // Recent activity
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Recent activity",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                TextButton(
                    onClick = onOpenActivity,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                ) {
                    Text("See all", color = MyCashColors.BlueMid, fontWeight = FontWeight.SemiBold)
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MyCashColors.BlueMid,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (recent.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.People,
                        tint = MyCashColors.BlueMid,
                        background = MyCashColors.BlueSoft
                    )
                    Column {
                        Text(
                            "No transactions yet",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Incoming SMS and manual sends show here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(6.dp))
                recent.forEachIndexed { index, tx ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .height(1.dp)
                                .background(MyCashColors.Border)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenActivity)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tx.customerName ?: tx.receivingNumber,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MyCashColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(tx.timestamp))} · ${if (tx.channel == "SAHAL") "Sahal" else "MyCash"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MyCashColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "$${"%.2f".format(tx.amount)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MyCashColors.TextPrimary
                            )
                            StatusBadge(tx.status)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
        border = BorderStroke(1.dp, MyCashColors.Border),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    sub: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    background: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
        border = BorderStroke(1.dp, MyCashColors.Border),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PastelIconBox(
                    icon = icon,
                    tint = tint,
                    background = background,
                    size = 34.dp,
                    iconSize = 18.dp
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MyCashColors.TextSecondary,
                    maxLines = 1
                )
            }
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MyCashColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = MyCashColors.TextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ChannelBar(
    label: String,
    amount: Double,
    fraction: Float,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MyCashColors.TextPrimary
            )
            Text(
                "$${"%.2f".format(amount)} · ${"%.0f".format(fraction * 100)}%",
                style = MaterialTheme.typography.labelSmall,
                color = MyCashColors.TextSecondary
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(MyCashColors.ChartTrack)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

private const val DAY_MS = 24 * 60 * 60 * 1000L

private fun startOfDayMillis(): Long =
    Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

private fun startOfMonthMillis(): Long =
    Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
