package com.mycash.ussd

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.hardware.fingerprint.FingerprintManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.room.withTransaction
import com.mycash.ussd.data.CustomerEntity
import com.mycash.ussd.data.LocalBackup
import com.mycash.ussd.data.TransactionEntity
import com.mycash.ussd.service.MyCashForegroundService
import com.mycash.ussd.sms.PhoneNormalizer
import com.mycash.ussd.sms.SmsReceiver
import com.mycash.ussd.ui.HomeDashboard
import com.mycash.ussd.ui.OnboardingScreen
import com.mycash.ussd.ui.PermissionHelpers
import com.mycash.ussd.ui.components.EmptyState
import com.mycash.ussd.ui.components.PastelIconBox
import com.mycash.ussd.ui.components.SearchField
import com.mycash.ussd.ui.components.StatusBadge
import com.mycash.ussd.ui.theme.MyCashColors
import com.mycash.ussd.ui.theme.MyCashTheme
import com.mycash.ussd.ussd.UssdQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as MyCashApp
        setContent {
            MyCashTheme {
                val onboardingDone by app.settings.onboardingDone.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current
                var unlocked by remember {
                    mutableStateOf(!app.settings.isAppLockEnabled() || app.settings.getPin().isNullOrEmpty())
                }
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP &&
                            app.settings.isAppLockEnabled() &&
                            !app.settings.getPin().isNullOrEmpty()
                        ) {
                            unlocked = false
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                when {
                    !onboardingDone -> OnboardingScreen(settings = app.settings)
                    !unlocked -> AppLockScreen(
                        expectedPin = app.settings.getPin().orEmpty(),
                        biometricEnabled = app.settings.isBiometricEnabled(),
                        onUnlocked = { unlocked = true }
                    )
                    else -> {
                        LaunchedEffect(Unit) { MyCashForegroundService.start(this@MainActivity) }
                        MainScaffold(app)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as MyCashApp
        MyCashForegroundService.start(this)
        app.queue.recoverQueued()
    }
}

@Composable
private fun MainScaffold(app: MyCashApp) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddCustomer by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val customers by app.database.customerDao().observeAll().collectAsState(initial = emptyList())
    val transactions by app.database.transactionDao().observeRecent().collectAsState(initial = emptyList())
    val autoSend by app.settings.autoSendEnabled.collectAsState()
    val globalLimit by app.settings.globalMaxSendLimit.collectAsState()

    val headerTitle = when (selectedTab) {
        0 -> "Home"
        1 -> "Customers"
        2 -> "Activity"
        else -> "Settings"
    }

    Scaffold(
        containerColor = MyCashColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MyCashColors.HeaderGradient)
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "MYCASH",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.size(12.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (autoSend) Color.White.copy(alpha = 0.18f) else MyCashColors.Amber)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (autoSend) Color(0xFF34D399) else Color(0xFF3B2A00))
                            )
                            Text(
                                text = if (autoSend) "Auto-send ON" else "Paused",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (autoSend) Color.White else Color(0xFF3B2A00),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(
                    onClick = { showAddCustomer = true },
                    containerColor = MyCashColors.BlueMid,
                    contentColor = Color.White,
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add customer")
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MyCashColors.Surface,
                tonalElevation = 4.dp
            ) {
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MyCashColors.BlueMid,
                    selectedTextColor = MyCashColors.BlueMid,
                    indicatorColor = MyCashColors.BlueSoft,
                    unselectedIconColor = MyCashColors.TextSecondary,
                    unselectedTextColor = MyCashColors.TextSecondary
                )
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                    label = { Text("Home") },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.People, contentDescription = null) },
                    label = { Text("Customers") },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.History, contentDescription = null) },
                    label = { Text("Activity") },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                    colors = itemColors
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> HomeDashboard(
                customers = customers,
                transactions = transactions,
                modifier = Modifier.padding(padding),
                onAddCustomer = { showAddCustomer = true },
                onOpenCustomers = { selectedTab = 1 },
                onOpenActivity = { selectedTab = 2 }
            )
            1 -> CustomersTab(
                customers = customers,
                onAddCustomer = { showAddCustomer = true },
                modifier = Modifier.padding(padding),
                onToggle = { customer ->
                    scope.launch {
                        app.database.customerDao().update(customer.copy(isEnabled = !customer.isEnabled))
                    }
                },
                onDelete = { customer ->
                    scope.launch { app.database.customerDao().delete(customer) }
                },
                onEdit = { customer ->
                    editingCustomer = customer
                },
                onManualSend = { customer, amount, channel ->
                    scope.launch {
                        val label = if (channel == "SAHAL") "Sahal" else "MyCash"
                        val rawTarget = if (channel == "SAHAL") customer.sahalNumber else customer.mycashNumber
                        val target = PhoneNormalizer.normalize(rawTarget)
                        if (target.length < 6 || amount <= 0.0 || !amount.isFinite()) {
                            snackbarHostState.showSnackbar("Invalid $label number or amount for ${customer.name}")
                            return@launch
                        }
                        if (!customer.isEnabled) {
                            snackbarHostState.showSnackbar("Cannot send: ${customer.name} is paused.")
                            return@launch
                        }
                        val effectiveLimit = if (customer.maxSendLimit > 0.0) customer.maxSendLimit else globalLimit
                        if (effectiveLimit > 0.0 && amount > effectiveLimit) {
                            snackbarHostState.showSnackbar(
                                "Cannot send: amount exceeds limit of $${"%.2f".format(effectiveLimit)} for ${customer.name}."
                            )
                            return@launch
                        }
                        if (customer.payMode != "BOTH" && customer.payMode != channel) {
                            snackbarHostState.showSnackbar(
                                "Cannot send via $label: ${customer.name} is set to ${customer.payMode.lowercase()} only."
                            )
                            return@launch
                        }
                        val txId = app.database.transactionDao().insert(
                            TransactionEntity(
                                fingerprint = "manual-$channel-${customer.id}-${System.currentTimeMillis()}",
                                customerId = customer.id,
                                customerName = customer.name,
                                provider = "MANUAL",
                                receivingNumber = target,
                                targetNumber = target,
                                amount = amount,
                                status = "QUEUED",
                                note = "Manual transfer",
                                channel = channel
                            )
                        )
                        if (txId > 0L) {
                            app.queue.enqueue(txId)
                            snackbarHostState.showSnackbar("Queued $label $${"%.2f".format(amount)} to ${customer.name}")
                        }
                    }
                }
            )
            2 -> ActivityTab(
                transactions = transactions,
                modifier = Modifier.padding(padding),
                onRetry = { tx ->
                    scope.launch {
                        val dao = app.database.transactionDao()
                        val customerDao = app.database.customerDao()
                        val fresh = dao.getById(tx.id) ?: return@launch

                        // Match only the incoming network column. Never fall back to the other wallet.
                        val resolvedCustomer: CustomerEntity? = when {
                            fresh.customerId != null -> customerDao.getById(fresh.customerId)
                            fresh.provider == "MYCASH" -> {
                                val matches = customerDao.findByMycashNumber(fresh.receivingNumber).distinctBy { it.id }
                                if (matches.size > 1) {
                                    snackbarHostState.showSnackbar("Cannot retry: multiple customers share this MyCash number.")
                                    return@launch
                                }
                                matches.singleOrNull()
                            }
                            else -> {
                                val matches = customerDao.findBySahalNumber(fresh.receivingNumber).distinctBy { it.id }
                                if (matches.size > 1) {
                                    snackbarHostState.showSnackbar("Cannot retry: multiple customers share this Sahal number.")
                                    return@launch
                                }
                                matches.singleOrNull()
                            }
                        }
                        var customerId = resolvedCustomer?.id ?: fresh.customerId
                        var customerName = resolvedCustomer?.name ?: fresh.customerName
                        var target = fresh.targetNumber
                            ?.let { PhoneNormalizer.normalize(it) }
                            ?.takeIf { it.length >= 6 }

                        // Re-resolve target from the customer record so UNMATCHED or missing-target rows
                        // can be retried after adding/fixing the customer.
                        if (target == null && resolvedCustomer != null) {
                            val candidate = if (fresh.channel == "SAHAL") resolvedCustomer.sahalNumber else resolvedCustomer.mycashNumber
                            target = PhoneNormalizer.normalize(candidate).takeIf { it.length >= 6 }
                        }

                        if (target.isNullOrBlank()) {
                            val channelLabel = if (fresh.channel == "SAHAL") "Sahal" else "MyCash"
                            snackbarHostState.showSnackbar(
                                "Cannot retry: no valid $channelLabel target number. Add/fix the customer number first."
                            )
                            return@launch
                        }

                        // Re-check the same safety rules as an incoming SMS before queueing.
                        val holdReason: String? = when {
                            resolvedCustomer == null -> null
                            !resolvedCustomer.isEnabled -> "Customer is paused"
                            fresh.provider != "MANUAL" && !app.settings.autoSendEnabled.value -> "Auto-send is turned off"
                            else -> {
                                val effectiveLimit = if (resolvedCustomer.maxSendLimit > 0.0) {
                                    resolvedCustomer.maxSendLimit
                                } else {
                                    app.settings.getGlobalMaxSendLimit()
                                }
                                val incomingMyCash = fresh.provider == "MYCASH"
                                val routing = SmsReceiver.resolveRouting(
                                    payMode = resolvedCustomer.payMode,
                                    incomingMyCash = incomingMyCash,
                                    mycashNumber = resolvedCustomer.mycashNumber,
                                    sahalNumber = resolvedCustomer.sahalNumber
                                )
                                when {
                                    effectiveLimit > 0.0 && fresh.amount > effectiveLimit ->
                                        "Amount exceeds send limit of $${"%.2f".format(effectiveLimit)}"
                                    !routing.modeAllowed ->
                                        "Send mode mismatch: customer is set to ${resolvedCustomer.payMode.lowercase()} only"
                                    routing.channel != fresh.channel ->
                                        "Wallet channel changed; send via ${routing.channel.lowercase()} instead"
                                    else -> null
                                }
                            }
                        }
                        if (holdReason != null) {
                            dao.pauseForReview(fresh.id, holdReason)
                            snackbarHostState.showSnackbar("Cannot retry: $holdReason")
                            return@launch
                        }

                        // Atomic claim in Room: only one tap can move FAILED/UNMATCHED/PAUSED to QUEUED.
                        val claimed = dao.requeueForRetry(
                            id = fresh.id,
                            customerId = customerId,
                            customerName = customerName,
                            targetNumber = target,
                            note = "Retry requested by user"
                        )
                        if (claimed > 0) {
                            app.queue.enqueue(fresh.id)
                            snackbarHostState.showSnackbar(
                                "Re-queued $${"%.2f".format(fresh.amount)} to $target"
                            )
                        } else {
                            snackbarHostState.showSnackbar(
                                "Not retried: this transfer is already queued, sending, or completed."
                            )
                        }
                    }
                },
                onDismissTx = { tx ->
                    scope.launch {
                        // Atomic SQL transition only from actionable statuses: can never dismiss QUEUED/SENDING/SENT.
                        val dismissed = app.database.transactionDao().dismissForReview(
                            id = tx.id,
                            note = "Dismissed by user — kept in history, will not be sent"
                        )
                        snackbarHostState.showSnackbar(
                            if (dismissed > 0) {
                                "Dismissed $${"%.2f".format(tx.amount)} — it will not be sent"
                            } else {
                                "Not dismissed: this transfer is already queued, sending, or completed."
                            }
                        )
                    }
                }
            )
            3 -> SettingsTab(
                app = app,
                modifier = Modifier.padding(padding),
                onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
            )
        }
    }

    if (showAddCustomer) {
        CustomerDialog(
            title = "Add customer",
            initial = null,
            globalLimit = globalLimit,
            onDismiss = { showAddCustomer = false },
            onSave = { name, mycash, sahal, payMode, maxSendLimit ->
                scope.launch {
                    val m = PhoneNormalizer.normalize(mycash)
                    val s = PhoneNormalizer.normalize(sahal)
                    val duplicateName = app.database.withTransaction {
                        val customerDao = app.database.customerDao()
                        val byMycash = if (m.length >= 6) customerDao.findByMycashNumber(m).firstOrNull() else null
                        val bySahal = if (s.length >= 6) customerDao.findBySahalNumber(s).firstOrNull() else null
                        val duplicate = byMycash ?: bySahal
                        if (duplicate != null) {
                            duplicate.name
                        } else {
                            customerDao.insert(
                                CustomerEntity(
                                    name = name.trim(),
                                    mycashNumber = m,
                                    sahalNumber = s,
                                    payMode = payMode,
                                    maxSendLimit = maxSendLimit
                                )
                            )
                            null
                        }
                    }
                    if (duplicateName != null) {
                        snackbarHostState.showSnackbar("Number already used by $duplicateName")
                    } else {
                        showAddCustomer = false
                    }
                }
            }
        )
    }

    editingCustomer?.let { existing ->
        CustomerDialog(
            title = "Edit customer",
            initial = existing,
            globalLimit = globalLimit,
            onDismiss = { editingCustomer = null },
            onSave = { name, mycash, sahal, payMode, maxSendLimit ->
                scope.launch {
                    val m = PhoneNormalizer.normalize(mycash)
                    val s = PhoneNormalizer.normalize(sahal)
                    val duplicateName = app.database.withTransaction {
                        val customerDao = app.database.customerDao()
                        val byMycash = if (m.length >= 6) {
                            customerDao.findByMycashNumber(m).firstOrNull { it.id != existing.id }
                        } else null
                        val bySahal = if (s.length >= 6) {
                            customerDao.findBySahalNumber(s).firstOrNull { it.id != existing.id }
                        } else null
                        val duplicate = byMycash ?: bySahal
                        if (duplicate != null) {
                            duplicate.name
                        } else {
                            customerDao.update(
                                existing.copy(
                                    name = name.trim(),
                                    mycashNumber = m,
                                    sahalNumber = s,
                                    payMode = payMode,
                                    maxSendLimit = maxSendLimit
                                )
                            )
                            null
                        }
                    }
                    if (duplicateName != null) {
                        snackbarHostState.showSnackbar("Number already used by $duplicateName")
                    } else {
                        editingCustomer = null
                        snackbarHostState.showSnackbar("Updated ${name.trim()}")
                    }
                }
            }
        )
    }
}

@Composable
private fun CustomersTab(
    customers: List<CustomerEntity>,
    onAddCustomer: () -> Unit,
    modifier: Modifier,
    onToggle: (CustomerEntity) -> Unit,
    onDelete: (CustomerEntity) -> Unit,
    onEdit: (CustomerEntity) -> Unit,
    onManualSend: (CustomerEntity, Double, String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var sendTarget by remember { mutableStateOf<CustomerEntity?>(null) }
    var sendAmount by remember { mutableStateOf("") }
    var sendChannel by remember { mutableStateOf("MYCASH") }
    var deleteTarget by remember { mutableStateOf<CustomerEntity?>(null) }

    val filtered = remember(customers, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) customers else customers.filter {
            it.name.lowercase().contains(q) ||
                it.mycashNumber.contains(q) ||
                it.sahalNumber.contains(q)
        }
    }

    val pastelPalette = listOf(
        MyCashColors.BlueMid to MyCashColors.BlueSoft,
        Color(0xFFD97706) to MyCashColors.AmberSoft,
        MyCashColors.Red to MyCashColors.RedSoft,
        MyCashColors.Green to MyCashColors.GreenSoft
    )

    Column(modifier = modifier.fillMaxSize()) {
        SearchField(
            value = search,
            onValueChange = { search = it },
            placeholder = "Search name or number",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.People,
                title = if (customers.isEmpty()) "No customers yet" else "No matching customers",
                message = if (customers.isEmpty()) {
                    "Add a customer's MyCash and Sahal numbers to start sending automatically."
                } else {
                    "Try a different name or number."
                },
                actionLabel = if (customers.isEmpty()) "Add customer" else null,
                onAction = if (customers.isEmpty()) onAddCustomer else null,
                modifier = Modifier.padding(bottom = 88.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { customer ->
                    val (tint, bg) = pastelPalette[Math.floorMod(customer.id.toInt(), pastelPalette.size)]
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
                        border = BorderStroke(1.dp, MyCashColors.Border),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                PastelIconBox(
                                    icon = Icons.Outlined.Person,
                                    tint = tint,
                                    background = bg
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        customer.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MyCashColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (PhoneNormalizer.isMerchantNumber(customer.mycashNumber)) "MyCash: ${customer.mycashNumber} (*926*)"
                                        else "MyCash: ${customer.mycashNumber} (*928*)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (PhoneNormalizer.isMerchantNumber(customer.mycashNumber)) Color(0xFFD97706) else MyCashColors.BlueMid,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        if (PhoneNormalizer.isGolisMerchantNumber(customer.sahalNumber)) "Sahal: ${customer.sahalNumber} (*884*)"
                                        else "Sahal: ${customer.sahalNumber} (*883*)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF047857),
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "Send via: ${when (customer.payMode) { "MYCASH" -> "MyCash only"; "SAHAL" -> "Sahal only"; else -> "Both" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MyCashColors.TextMuted
                                    )
                                }
                                Switch(
                                    checked = customer.isEnabled,
                                    onCheckedChange = { onToggle(customer) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = MyCashColors.Green
                                    )
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        sendAmount = ""
                                        sendChannel = "MYCASH"
                                        sendTarget = customer
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MyCashColors.BlueMid)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    Text("Send", style = MaterialTheme.typography.labelLarge)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onEdit(customer) }) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "Edit",
                                            tint = MyCashColors.BlueMid
                                        )
                                    }
                                    IconButton(onClick = { deleteTarget = customer }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete",
                                            tint = MyCashColors.TextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    sendTarget?.let { customer ->
        val parsed = sendAmount.trim().toDoubleOrNull()
        val canSend = parsed != null && parsed > 0.0 && parsed.isFinite()
        val channel = if (sendChannel == "SAHAL") "SAHAL" else "MYCASH"
        val targetLabel = if (channel == "SAHAL") "Target Sahal: ${customer.sahalNumber}" else "Target MyCash: ${customer.mycashNumber}"
        val amountFocus = remember { FocusRequester() }
        LaunchedEffect(sendTarget) {
            delay(150)
            runCatching { amountFocus.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = { sendTarget = null },
            containerColor = MyCashColors.Surface,
            title = { Text("Send to ${customer.name}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = channel == "MYCASH",
                            onClick = { sendChannel = "MYCASH" },
                            label = { Text("MyCash") },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MyCashColors.BlueMid, selectedLabelColor = Color.White)
                        )
                        FilterChip(
                            selected = channel == "SAHAL",
                            onClick = { sendChannel = "SAHAL" },
                            label = { Text("Sahal") },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MyCashColors.BlueMid, selectedLabelColor = Color.White)
                        )
                    }
                    Text(targetLabel, style = MaterialTheme.typography.bodySmall, color = MyCashColors.TextSecondary)
                    OutlinedTextField(
                        value = sendAmount,
                        onValueChange = { sendAmount = it },
                        label = { Text("Amount (USD)") },
                        isError = sendAmount.isNotBlank() && !canSend,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            if (canSend) {
                                onManualSend(customer, parsed!!, channel)
                                sendTarget = null
                            }
                        }),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(amountFocus)
                    )
                    if (sendAmount.isNotBlank() && !canSend) {
                        Text(
                            "Enter an amount greater than 0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.Red
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (canSend) {
                            onManualSend(customer, parsed!!, channel)
                            sendTarget = null
                        }
                    },
                    enabled = canSend,
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Queue send") }
            },
            dismissButton = {
                TextButton(onClick = { sendTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { customer ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MyCashColors.Surface,
            title = { Text("Delete ${customer.name}?", fontWeight = FontWeight.Bold) },
            text = { Text("This removes the customer and their mapped numbers from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(customer)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MyCashColors.BlueMid),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

private fun isRetryableStatus(status: String): Boolean =
    status == "FAILED" || status == "UNMATCHED" || status == "PAUSED" || status == "UNCONFIRMED"

private fun isDismissibleStatus(status: String): Boolean = isRetryableStatus(status)

@Composable
private fun ActivityTab(
    transactions: List<TransactionEntity>,
    modifier: Modifier,
    onRetry: (TransactionEntity) -> Unit,
    onDismissTx: (TransactionEntity) -> Unit
) {
    var retryCandidateId by remember { mutableStateOf<Long?>(null) }
    var detailTxId by remember { mutableStateOf<Long?>(null) }
    // Look up by id from live Flow data so status/note changes immediately in open dialogs.
    val retryCandidate = retryCandidateId?.let { id -> transactions.firstOrNull { it.id == id } }
    val detailTx = detailTxId?.let { id -> transactions.firstOrNull { it.id == id } }
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<String?>(null) }

    var startOfToday by remember { mutableStateOf(startOfTodayMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            val fresh = startOfTodayMillis()
            if (fresh != startOfToday) startOfToday = fresh
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) startOfToday = startOfTodayMillis()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val todayTx = remember(transactions, startOfToday) {
        transactions.filter { it.timestamp >= startOfToday }
    }
    val todayMyCashTx = todayTx.filter { it.channel != "SAHAL" }
    val todaySahalTx = todayTx.filter { it.channel == "SAHAL" }

    val filtered = remember(transactions, search, statusFilter) {
        val q = search.trim().lowercase()
        transactions.filter { tx ->
            val isUnmatched = tx.status == "UNMATCHED"
            val matchesStatus = when (statusFilter) {
                "UNMATCHED" -> isUnmatched
                null -> !isUnmatched // "All" excludes unmatched/unknown payments per user request
                else -> tx.status == statusFilter
            }
            matchesStatus &&
                (q.isEmpty() ||
                    (tx.customerName?.lowercase()?.contains(q) == true) ||
                    tx.receivingNumber.contains(q) ||
                    (tx.targetNumber?.contains(q) == true))
        }
    }
    Column(modifier = modifier.fillMaxSize()) {
        // Compact side-by-side channel summaries for today
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChannelTotalsCard(
                label = "MyCash Today",
                total = todayMyCashTx.filter { it.status == "SENT" }.sumOf { it.amount },
                sentCount = todayMyCashTx.count { it.status == "SENT" },
                pendingCount = todayMyCashTx.count {
                    it.status == "QUEUED" || it.status == "SENDING" || it.status == "UNCONFIRMED"
                },
                failedCount = todayMyCashTx.count { it.status == "FAILED" },
                background = MyCashColors.HeroCardGradient,
                modifier = Modifier.weight(1f)
            )
            ChannelTotalsCard(
                label = "Sahal Today",
                total = todaySahalTx.filter { it.status == "SENT" }.sumOf { it.amount },
                sentCount = todaySahalTx.count { it.status == "SENT" },
                pendingCount = todaySahalTx.count {
                    it.status == "QUEUED" || it.status == "SENDING" || it.status == "UNCONFIRMED"
                },
                failedCount = todaySahalTx.count { it.status == "FAILED" },
                background = MyCashColors.SahalCardGradient,
                modifier = Modifier.weight(1f)
            )
        }

        SearchField(
            value = search,
            onValueChange = { search = it },
            placeholder = "Search name or number",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val unconfirmedCount = transactions.count { it.status == "UNCONFIRMED" }
            val statuses = listOf(
                null to "All",
                "SENT" to "Sent",
                "UNCONFIRMED" to if (unconfirmedCount > 0) "Unconfirmed ($unconfirmedCount)" else "Unconfirmed",
                "QUEUED" to "Queued",
                "SENDING" to "Sending",
                "FAILED" to "Failed",
                "UNMATCHED" to "Unmatched",
                "PAUSED" to "Paused",
                "DISMISSED" to "Dismissed"
            )
            items(statuses) { (value, label) ->
                FilterChip(
                    selected = statusFilter == value,
                    onClick = { statusFilter = value },
                    label = { Text(label) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MyCashColors.BlueMid,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }
        if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.History,
                title = if (transactions.isEmpty()) "No transactions yet" else "No matching transactions",
                message = if (transactions.isEmpty()) {
                    "Incoming payment SMS and manual sends will appear here."
                } else {
                    "Try another search or change the status filter."
                },
                modifier = Modifier.padding(24.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { tx ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { detailTxId = tx.id },
                        colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
                        border = BorderStroke(1.dp, MyCashColors.Border),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        tx.customerName ?: tx.receivingNumber,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MyCashColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    StatusBadge(tx.status)
                                }
                                Text(
                                    "$${"%.2f".format(tx.amount)} · ${tx.provider} → ${if (tx.channel == "SAHAL") "Sahal" else "MyCash"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (tx.channel == "SAHAL") Color(0xFF047857) else MyCashColors.BlueMid
                                )
                                tx.note?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MyCashColors.TextSecondary
                                    )
                                }
                                Text(
                                    DateFormat.getDateTimeInstance().format(Date(tx.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MyCashColors.TextMuted
                                )
                            }
                            if (isRetryableStatus(tx.status)) {
                                Column(horizontalAlignment = Alignment.End) {
                                    TextButton(
                                        onClick = { retryCandidateId = tx.id },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(4.dp))
                                        Text("Retry", color = MyCashColors.Red, fontWeight = FontWeight.SemiBold)
                                    }
                                    TextButton(
                                        onClick = { onDismissTx(tx) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Dismiss", color = MyCashColors.TextSecondary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    retryCandidate?.let { tx ->
        AlertDialog(
            onDismissRequest = { retryCandidateId = null },
            containerColor = MyCashColors.Surface,
            title = { Text("Retry transfer?", fontWeight = FontWeight.Bold) },
            text = {
                val wallet = if (tx.channel == "SAHAL") "Sahal" else "MyCash"
                Text(
                    "Check your $wallet balance first. Sending $${"%.2f".format(tx.amount)} to ${tx.targetNumber ?: "the customer"} could transfer twice if the earlier attempt went through."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRetry(tx)
                        retryCandidateId = null
                    },
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Retry anyway") }
            },
            dismissButton = {
                TextButton(onClick = { retryCandidateId = null }) { Text("Cancel") }
            }
        )
    }

    detailTx?.let { tx ->
        TransactionDetailDialog(
            tx = tx,
            onDismiss = { detailTxId = null },
            onRetry = {
                detailTxId = null
                retryCandidateId = tx.id
            },
            onDismissReview = {
                onDismissTx(tx)
                detailTxId = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(
    app: MyCashApp,
    modifier: Modifier,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val autoSend by app.settings.autoSendEnabled.collectAsState()
    val hasPin by app.settings.hasPin.collectAsState()
    val hasSahalPin by app.settings.hasSahalPin.collectAsState()
    val globalLimit by app.settings.globalMaxSendLimit.collectAsState()
    val customers by app.database.customerDao().observeAll().collectAsState(initial = emptyList())

    var pinExpanded by remember { mutableStateOf(false) }
    var pinText by remember { mutableStateOf("") }

    var sahalPinExpanded by remember { mutableStateOf(false) }
    var sahalPinText by remember { mutableStateOf("") }

    var appLockExpanded by remember { mutableStateOf(false) }
    var appLockEnabled by remember { mutableStateOf(app.settings.isAppLockEnabled()) }
    var biometricEnabled by remember { mutableStateOf(app.settings.isBiometricEnabled()) }
    var allowSendWhileLocked by remember { mutableStateOf(app.settings.isAllowSendWhileLocked()) }

    var sendersExpanded by remember { mutableStateOf(false) }
    var sahalSender by remember { mutableStateOf(app.settings.getSahalSender()) }
    var evcSender by remember { mutableStateOf(app.settings.getEvcPlusSender()) }
    var zaadSender by remember { mutableStateOf(app.settings.getZaadSender()) }
    var mycashSender by remember { mutableStateOf(app.settings.getMyCashSender()) }

    var notifExpanded by remember { mutableStateOf(false) }
    var notifySent by remember { mutableStateOf(app.settings.isNotifyCustomerSent()) }
    var notifyReceived by remember { mutableStateOf(app.settings.isNotifyPaymentReceived()) }
    var notifyUnknown by remember { mutableStateOf(app.settings.isNotifyUnknownPayment()) }
    var notifyFailed by remember { mutableStateOf(app.settings.isNotifyFailed()) }
    var notifyLowBalance by remember { mutableStateOf(app.settings.isNotifyLowBalance()) }
    var lowBalanceText by remember { mutableStateOf(app.settings.getLowBalanceThreshold().toString()) }
    var globalLimitText by remember { mutableStateOf(globalLimit.let { if (it > 0.0) it.toString() else "" }) }

    var simExpanded by remember { mutableStateOf(false) }
    var selectedSim by remember { mutableIntStateOf(app.settings.getSelectedSimSlot()) }
    var selectedGolisSim by remember { mutableIntStateOf(app.settings.getGolisSimSlot()) }

    var backupExpanded by remember { mutableStateOf(false) }

    var limitFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var thresholdFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showClearSahalConfirm by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = LocalBackup.exportCustomers(customers)
                val out = context.contentResolver.openOutputStream(uri)
                    ?: error("Could not open the selected file")
                out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                customers.size
            }.onSuccess { count ->
                onMessage("Exported $count customers")
            }.onFailure {
                onMessage("Export failed: ${it.message}")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = context.contentResolver.openInputStream(uri)?.use { inp ->
                    inp.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Could not read file")
                val imported = LocalBackup.importCustomers(json)
                // Atomic: read existing + insert non-duplicates in one transaction so a mid-way failure
                // never leaves partial/duplicate customer rows that would turn SMS into UNMATCHED.
                app.database.withTransaction {
                    val plan = LocalBackup.planCustomerImport(
                        existing = app.database.customerDao().getAll(),
                        imported = imported
                    )
                    plan.toInsert.forEach { app.database.customerDao().insert(it) }
                    plan
                }
            }.onSuccess { plan ->
                val skippedNote = if (plan.skippedCount > 0) {
                    val plural = if (plan.skippedCount == 1) "" else "s"
                    " (${plan.skippedCount} duplicate$plural skipped)"
                } else {
                    ""
                }
                onMessage("Imported ${plan.toInsert.size} customers$skippedNote")
            }.onFailure {
                onMessage("Import failed: ${it.message}")
            }
        }
    }

    val globalLimitSavedText = globalLimit.let { if (it > 0.0) it.toString() else "" }
    val limitChanged = globalLimitText.trim() != globalLimitSavedText
    val thresholdSavedText = app.settings.getLowBalanceThreshold().toString()
    val thresholdChanged = lowBalanceText.trim() != thresholdSavedText
    val sendersChanged = sahalSender != app.settings.getSahalSender() ||
        evcSender != app.settings.getEvcPlusSender() ||
        zaadSender != app.settings.getZaadSender() ||
        mycashSender != app.settings.getMyCashSender()

    fun saveGlobalLimit() {
        val raw = globalLimitText.trim()
        val limit = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull()
        if (limit == null || !limit.isFinite() || limit < 0.0) {
            limitFeedback = "Enter a valid limit (0 or more)" to true
            return
        }
        app.settings.setGlobalMaxSendLimit(limit)
        val saved = app.settings.getGlobalMaxSendLimit()
        globalLimitText = if (saved > 0.0) saved.toString() else ""
        limitFeedback = "Saved: ${if (saved > 0.0) "$$saved" else "no limit"}" to false
        onMessage("Global limit saved ($$saved)")
    }

    fun saveThreshold() {
        val raw = lowBalanceText.trim()
        val threshold = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull()
        if (threshold == null || !threshold.isFinite() || threshold < 0.0) {
            thresholdFeedback = "Enter a valid threshold (0 or more)" to true
            return
        }
        app.settings.setLowBalanceThreshold(threshold)
        val saved = app.settings.getLowBalanceThreshold()
        lowBalanceText = saved.toString()
        thresholdFeedback = if (saved > 0.0) "Saved: alert under $$saved" to false else "Saved: alert off" to false
        onMessage("Alert threshold saved ($$saved)")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (app.settings.usingFallback) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MyCashColors.RedSoft),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.Info,
                        tint = MyCashColors.Red,
                        background = Color.White
                    )
                    Text(
                        "Secure storage is unavailable. Settings are saved in standard storage.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MyCashColors.Red
                    )
                }
            }
        }

        // Top status strip: Auto-send switch plus PIN state badges.
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.AccountBalanceWallet,
                        tint = MyCashColors.Green,
                        background = MyCashColors.GreenSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Auto-send MyCash",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Auto-dial *928* (MyCash) or *883* / *884* (Sahal) for matching payments.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = autoSend,
                        onCheckedChange = { app.settings.setAutoSendEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MyCashColors.Green
                        )
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SettingsStatusPill(
                        text = if (hasPin) "MyCash PIN · Saved" else "MyCash PIN · Not set",
                        positive = hasPin
                    )
                    SettingsStatusPill(
                        text = if (hasSahalPin) "Sahal PIN · Saved" else "Sahal PIN · Not set",
                        positive = hasSahalPin
                    )
                }
            }
        }

        SettingsSectionHeader("Payments")

        // Global Max Send Limit Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.AccountBalanceWallet,
                        tint = MyCashColors.BlueMid,
                        background = MyCashColors.BlueSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Global Max Send Limit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Used when a customer has no limit of their own.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    SettingsStatusPill(
                        text = if (globalLimit > 0.0) "Limit · ${"%.2f".format(globalLimit)}" else "No limit",
                        positive = true
                    )
                }
                OutlinedTextField(
                    value = globalLimitText,
                    onValueChange = {
                        globalLimitText = it
                        limitFeedback = null
                    },
                    label = { Text("Global Limit ($ USD)") },
                    placeholder = { Text("0 = no limit") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (limitChanged) saveGlobalLimit() }),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                InlineFeedback(limitFeedback)
                OutlinedButton(
                    onClick = { saveGlobalLimit() },
                    enabled = limitChanged,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Save Global Limit", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        SettingsSectionHeader("Security")

        // Collapsible MyCash PIN
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pinExpanded = !pinExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.Lock,
                        tint = MyCashColors.Red,
                        background = MyCashColors.RedSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "MyCash PIN",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Used for *928* auto-PIN and App lock",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    SettingsStatusPill(
                        text = if (hasPin) "Saved" else "Not set",
                        positive = hasPin
                    )
                    Icon(
                        imageVector = if (pinExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (pinExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = pinExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = pinText,
                            onValueChange = { pinText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("New PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                if (pinText.isNotEmpty()) {
                                    app.settings.setPin(pinText)
                                    pinText = ""
                                    onMessage("MyCash PIN saved")
                                }
                            }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                app.settings.setPin(pinText)
                                pinText = ""
                                onMessage("MyCash PIN saved")
                            },
                            enabled = pinText.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save PIN", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Collapsible Sahal PIN
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sahalPinExpanded = !sahalPinExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.Lock,
                        tint = MyCashColors.Green,
                        background = MyCashColors.GreenSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Sahal PIN",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Required for *883* / *884* Sahal sends (never falls back to MyCash PIN)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    SettingsStatusPill(
                        text = if (hasSahalPin) "Saved" else "Not set",
                        positive = hasSahalPin
                    )
                    Icon(
                        imageVector = if (sahalPinExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (sahalPinExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = sahalPinExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = sahalPinText,
                            onValueChange = { sahalPinText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("New Sahal PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                if (sahalPinText.isNotEmpty()) {
                                    app.settings.setSahalPin(sahalPinText)
                                    sahalPinText = ""
                                    onMessage("Sahal PIN saved")
                                }
                            }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    app.settings.setSahalPin(sahalPinText)
                                    sahalPinText = ""
                                    onMessage("Sahal PIN saved")
                                },
                                enabled = sahalPinText.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Save Sahal PIN", fontWeight = FontWeight.SemiBold)
                            }
                            if (hasSahalPin) {
                                TextButton(
                                    onClick = { showClearSahalConfirm = true },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Clear", color = MyCashColors.Red, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible App lock (PIN + Biometric)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { appLockExpanded = !appLockExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.Security,
                        tint = MyCashColors.BlueMid,
                        background = MyCashColors.BlueSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "App lock",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Require PIN (and biometric if on) to open the app",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    SettingsStatusPill(
                        text = if (appLockEnabled) "Enabled" else "Off",
                        positive = appLockEnabled
                    )
                    Icon(
                        imageVector = if (appLockExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (appLockExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = appLockExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Require PIN to open app",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MyCashColors.TextPrimary
                            )
                            Switch(
                                checked = appLockEnabled,
                                enabled = hasPin,
                                onCheckedChange = {
                                    appLockEnabled = it
                                    app.settings.setAppLockEnabled(it)
                                    onMessage(if (it) "App lock enabled" else "App lock disabled")
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = MyCashColors.BlueMid
                                )
                            )
                        }
                        if (!hasPin) {
                            Text(
                                "Save a MyCash PIN first to enable App lock.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MyCashColors.TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Biometric unlock",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MyCashColors.TextPrimary
                                )
                                Text(
                                    "Allow fingerprint/face on the lock screen",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MyCashColors.TextSecondary
                                )
                            }
                            Switch(
                                checked = biometricEnabled,
                                enabled = appLockEnabled,
                                onCheckedChange = {
                                    biometricEnabled = it
                                    app.settings.setBiometricEnabled(it)
                                    onMessage(if (it) "Biometric unlock enabled" else "Biometric unlock disabled")
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = MyCashColors.BlueMid
                                )
                            )
                        }
                    }
                }
            }
        }

        // Collapsible: send while phone is locked
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Send while phone is locked",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Try to send even if the screen is locked. Uses the USSD dialog if it shows, or the carrier SMS receipt. Risk: lock-screen notifications may be misread.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = allowSendWhileLocked,
                        onCheckedChange = {
                            allowSendWhileLocked = it
                            app.settings.setAllowSendWhileLocked(it)
                            onMessage(if (it) "Send while locked enabled" else "Send while locked disabled")
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MyCashColors.BlueMid
                        )
                    )
                }
            }
        }

        SettingsSectionHeader("SIM & SMS senders")

        // Collapsible SMS senders (3 fields: SAHAL=898, EVCPLUS=192, ZAAD=empty)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sendersExpanded = !sendersExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.Sms,
                        tint = MyCashColors.BlueMid,
                        background = MyCashColors.BlueSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "SMS senders",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "SAHAL, EVCPLUS, ZAAD, MYCASH",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = if (sendersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (sendersExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = sendersExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = sahalSender,
                            onValueChange = { sahalSender = it },
                            label = { Text("SAHAL sender") },
                            placeholder = { Text("898") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = evcSender,
                            onValueChange = { evcSender = it },
                            label = { Text("EVCPLUS sender") },
                            placeholder = { Text("192") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = zaadSender,
                            onValueChange = { zaadSender = it },
                            label = { Text("ZAAD sender") },
                            placeholder = { Text("Leave empty or enter sender") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = mycashSender,
                            onValueChange = { mycashSender = it },
                            label = { Text("MyCash sender (Amtel card received)") },
                            placeholder = { Text("MYCASH") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                app.settings.setProviderSenders(sahalSender, evcSender, zaadSender, mycashSender)
                                onMessage("SMS senders saved")
                            },
                            enabled = sendersChanged,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save senders", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        SettingsSectionHeader("Notifications")

        // Collapsible Notifications
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { notifExpanded = !notifExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.NotificationsActive,
                        tint = Color(0xFFD97706),
                        background = MyCashColors.AmberSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Notifications",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Choose which alerts to show",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = if (notifExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (notifExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = notifExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NotificationToggleRow("Customer sent", notifySent) {
                            notifySent = it
                            app.settings.setNotifyCustomerSent(it)
                        }
                        NotificationToggleRow("Payment received", notifyReceived) {
                            notifyReceived = it
                            app.settings.setNotifyPaymentReceived(it)
                        }
                        NotificationToggleRow("Unknown payment", notifyUnknown) {
                            notifyUnknown = it
                            app.settings.setNotifyUnknownPayment(it)
                        }
                        NotificationToggleRow("Failed transfer", notifyFailed) {
                            notifyFailed = it
                            app.settings.setNotifyFailed(it)
                        }
                        NotificationToggleRow("Low balance alert", notifyLowBalance) {
                            notifyLowBalance = it
                            app.settings.setNotifyLowBalance(it)
                        }
                        OutlinedTextField(
                            value = lowBalanceText,
                            onValueChange = {
                                lowBalanceText = it
                                thresholdFeedback = null
                            },
                            label = { Text("Low balance threshold (USD)") },
                            placeholder = { Text("0 = alert off") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { if (thresholdChanged) saveThreshold() }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        InlineFeedback(thresholdFeedback)
                        OutlinedButton(
                            onClick = { saveThreshold() },
                            enabled = thresholdChanged,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save alert threshold", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Collapsible SIM selection (Amtel for MyCash, Golis for Sahal)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { simExpanded = !simExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.SimCard,
                        tint = MyCashColors.BlueMid,
                        background = MyCashColors.BlueSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "SIM cards",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Amtel: ${if (selectedSim == 0) "SIM 1" else if (selectedSim == 1) "SIM 2" else "Default"} • Golis: ${if (selectedGolisSim == 0) "SIM 1" else if (selectedGolisSim == 1) "SIM 2" else "Default"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = if (simExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (simExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = simExpanded) {
                    Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Amtel SIM (*928* / *926* MyCash)", style = MaterialTheme.typography.bodySmall, color = MyCashColors.TextSecondary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(-1 to "Default", 0 to "SIM 1", 1 to "SIM 2").forEach { (slot, label) ->
                                FilterChip(
                                    selected = selectedSim == slot,
                                    onClick = { selectedSim = slot; app.settings.setSelectedSimSlot(slot); onMessage("Amtel SIM set to $label") },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(50),
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MyCashColors.BlueMid, selectedLabelColor = Color.White)
                                )
                            }
                        }
                        Text("Golis SIM (*883* / *884* Sahal)", style = MaterialTheme.typography.bodySmall, color = MyCashColors.TextSecondary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(-1 to "Default", 0 to "SIM 1", 1 to "SIM 2").forEach { (slot, label) ->
                                FilterChip(
                                    selected = selectedGolisSim == slot,
                                    onClick = { selectedGolisSim = slot; app.settings.setGolisSimSlot(slot); onMessage("Golis SIM set to $label") },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(50),
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MyCashColors.BlueMid, selectedLabelColor = Color.White)
                                )
                            }
                        }
                        Text(
                            "Sends always dial on the selected SIM (Default = system voice SIM) and fail safely instead of switching SIMs if unavailable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                }
            }
        }

        SettingsSectionHeader("Backup")

        // Collapsible Backup & Restore
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { backupExpanded = !backupExpanded }
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PastelIconBox(
                        icon = Icons.Outlined.Backup,
                        tint = MyCashColors.Green,
                        background = MyCashColors.GreenSoft
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Backup & restore",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.TextPrimary
                        )
                        Text(
                            "Offline JSON export / import (${customers.size} customers)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = if (backupExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (backupExpanded) "Collapse" else "Expand",
                        tint = MyCashColors.TextSecondary
                    )
                }
                AnimatedVisibility(visible = backupExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { exportLauncher.launch("mycash-customers-backup.json") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Export customers (JSON)", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Import backup (JSON)")
                        }
                    }
                }
            }
        }

        SettingsSectionHeader("Tools")

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column {
                SettingsLinkRow(
                    icon = Icons.Outlined.Accessibility,
                    tint = MyCashColors.BlueMid,
                    background = MyCashColors.BlueSoft,
                    title = "Accessibility settings",
                    subtitle = "Open the phone's auto-PIN service settings",
                    onClick = { PermissionHelpers.openAccessibilitySettings(context) }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(1.dp)
                        .background(MyCashColors.Border)
                )
                SettingsLinkRow(
                    icon = Icons.Default.Refresh,
                    tint = MyCashColors.Green,
                    background = MyCashColors.GreenSoft,
                    title = "Re-run onboarding",
                    subtitle = "Review permissions, PINs and SIM cards",
                    onClick = { app.settings.setOnboardingDone(false) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        if (showClearSahalConfirm) {
            AlertDialog(
                onDismissRequest = { showClearSahalConfirm = false },
                title = { Text("Clear Sahal PIN?") },
                text = {
                    Text("Sahal sends (*883* / *884*) will fail until a new Sahal PIN is saved. The MyCash PIN is not changed.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearSahalConfirm = false
                            app.settings.setSahalPin("")
                            sahalPinText = ""
                            onMessage("Sahal PIN cleared — Sahal sends will fail until a Sahal PIN is saved")
                        }
                    ) {
                        Text("Clear PIN", color = MyCashColors.Red, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearSahalConfirm = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingsLinkRow(
    icon: ImageVector,
    tint: Color,
    background: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PastelIconBox(
            icon = icon,
            tint = tint,
            background = background
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MyCashColors.TextPrimary
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MyCashColors.TextSecondary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MyCashColors.TextMuted
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MyCashColors.TextPrimary,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
}

@Composable
private fun SettingsStatusPill(text: String, positive: Boolean) {
    val background = if (positive) MyCashColors.GreenSoft else MyCashColors.RedSoft
    val foreground = if (positive) MyCashColors.Green else MyCashColors.Red
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = foreground,
            maxLines = 1
        )
    }
}

@Composable
private fun InlineFeedback(feedback: Pair<String, Boolean>?) {
    if (feedback == null) return
    val isError = feedback.second
    Text(
        text = feedback.first,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MyCashColors.Red else MyCashColors.Green
    )
}

@Composable
private fun ChannelTotalsCard(
    label: String,
    total: Double,
    sentCount: Int,
    pendingCount: Int,
    failedCount: Int,
    background: Brush,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1
        )
        Text(
            "$${"%.2f".format(total)}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "$sentCount sent",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.9f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Pending $pendingCount",
                style = MaterialTheme.typography.labelSmall,
                color = if (pendingCount > 0) Color(0xFFFDE68A) else Color.White.copy(alpha = 0.75f)
            )
            Text(
                "Failed $failedCount",
                style = MaterialTheme.typography.labelSmall,
                color = if (failedCount > 0) Color(0xFFFECACA) else Color.White.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun TransactionDetailDialog(
    tx: TransactionEntity,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onDismissReview: () -> Unit
) {
    val context = LocalContext.current
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp - 48).dp.coerceAtLeast(320.dp)
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (tx.channel == "SAHAL") MyCashColors.SahalCardGradient
                            else MyCashColors.HeroCardGradient
                        )
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tx.customerName ?: tx.receivingNumber,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                            Text(
                                "$${"%.2f".format(tx.amount)} · ${if (tx.channel == "SAHAL") "Sahal" else "MyCash"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DetailRow("Status", tx.status)
                    DetailRow("Received from", "${tx.provider} · ${tx.receivingNumber}")
                    DetailRow("Sending to", tx.targetNumber ?: "—")
                    tx.targetNumber?.takeIf { it.isNotBlank() }?.let { target ->
                        DetailRow(
                            "USSD",
                            UssdQueue.buildUssdCode(tx.channel, target, tx.amount)
                        )
                    }
                    DetailRow("Date", DateFormat.getDateTimeInstance().format(Date(tx.timestamp)))
                    tx.note?.takeIf { it.isNotBlank() }?.let { DetailRow("Note", it) }

                    // Transaction Diagnostics Section (Requirements 12A-G)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MyCashColors.Border),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MyCashColors.Border)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Transaction Diagnostics",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MyCashColors.TextPrimary
                            )
                            DetailRow("Status", tx.status)
                            DetailRow("Provider Response", tx.note ?: "No carrier dialog or error recorded.")
                            DetailRow(
                                "Error Explanation",
                                diagnosticsExplanation(tx.status, tx.note)
                            )
                            DetailRow("Channel", "${tx.channel} (${if (tx.channel == "SAHAL") "Golis SIM" else "Amtel SIM"})")
                            DetailRow("Fingerprint", tx.fingerprint.take(12) + "…")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val report = buildString {
                                append("MyCash USSD Transaction Report\n")
                                append("ID: ${tx.id}\n")
                                append("Status: ${tx.status}\n")
                                append("Provider: ${tx.provider}\n")
                                append("Amount: $${"%.2f".format(tx.amount)}\n")
                                append("Channel: ${tx.channel}\n")
                                append("Sender: ${tx.receivingNumber}\n")
                                append("Target: ${tx.targetNumber ?: "—"}\n")
                                tx.targetNumber?.takeIf { it.isNotBlank() }?.let {
                                    append("USSD Code: ${UssdQueue.buildUssdCode(tx.channel, it, tx.amount)}\n")
                                }
                                append("Timestamp: ${DateFormat.getDateTimeInstance().format(Date(tx.timestamp))}\n")
                                append("Diagnostics / Note: ${tx.note ?: "None"}\n")
                            }
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Transaction Diagnostics", report))
                            android.widget.Toast.makeText(context, "Diagnostics copied to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MyCashColors.TextPrimary)
                    ) {
                        Text("Copy Diagnostics & Error Details", fontWeight = FontWeight.SemiBold)
                    }

                    if (isRetryableStatus(tx.status)) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.size(4.dp))
                            Text("Retry", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (isDismissibleStatus(tx.status)) {
                        OutlinedButton(
                            onClick = onDismissReview,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MyCashColors.Border)
                        ) {
                            Text(
                                "Dismiss (do not send)",
                                fontWeight = FontWeight.SemiBold,
                                color = MyCashColors.TextSecondary
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MyCashColors.BlueMid),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MyCashColors.TextSecondary
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MyCashColors.TextPrimary
        )
    }
}

@Composable
private fun NotificationToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MyCashColors.TextPrimary
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MyCashColors.Green
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomerDialog(
    title: String,
    initial: CustomerEntity?,
    globalLimit: Double,
    onDismiss: () -> Unit,
    onSave: (name: String, mycash: String, sahal: String, payMode: String, maxSendLimit: Double) -> Unit
) {
    fun displayPhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 9 && digits.first() in "679") "0$digits" else digits
    }
    fun isValidMyCash(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return PhoneNormalizer.isMerchantNumber(digits) ||
            (digits.length == 10 && digits.startsWith("0")) ||
            (digits.length == 9 && digits.first() in "679")
    }
    fun isValidSahal(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return PhoneNormalizer.isGolisMerchantNumber(digits) ||
            (digits.length == 10 && digits.startsWith("0")) ||
            (digits.length == 9 && digits.first() in "679")
    }
    fun sanitizePhoneInput(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("00252") && digits.length > 11 -> {
                val n = PhoneNormalizer.normalize(digits)
                if (n.length == 9) "0$n" else n
            }
            digits.startsWith("252") && digits.length > 9 -> {
                val n = PhoneNormalizer.normalize(digits)
                if (n.length == 9) "0$n" else n
            }
            else -> digits.take(10)
        }
    }

    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var mycash by remember(initial) { mutableStateOf(displayPhone(initial?.mycashNumber.orEmpty())) }
    var sahal by remember(initial) { mutableStateOf(displayPhone(initial?.sahalNumber.orEmpty())) }
    var payMode by remember(initial) { mutableStateOf(initial?.payMode ?: "BOTH") }
    var maxSendLimitText by remember(initial) {
        mutableStateOf(
            if (initial != null && initial.maxSendLimit > 0.0) initial.maxSendLimit.toString() else ""
        )
    }

    val isMyCashValid = isValidMyCash(mycash)
    val isSahalValid = isValidSahal(sahal)
    val parsedLimit = if (maxSendLimitText.isBlank()) 0.0 else maxSendLimitText.trim().toDoubleOrNull()
    val limitValid = parsedLimit != null && parsedLimit.isFinite() && parsedLimit >= 0.0
    val canSave = name.isNotBlank() && isMyCashValid && isSahalValid && limitValid

    val nameFocus = remember { FocusRequester() }
    val mycashFocus = remember { FocusRequester() }
    val sahalFocus = remember { FocusRequester() }
    val limitFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { nameFocus.requestFocus() }
    }

    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp - 48).dp.coerceAtLeast(320.dp)
    val subtitle = if (initial == null) "Add a new customer and their wallet numbers" else "Update customer details"

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .imePadding(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MyCashColors.HeaderGradient)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PastelIconBox(
                            icon = Icons.Outlined.Person,
                            tint = Color.White,
                            background = Color.White.copy(alpha = 0.18f),
                            size = 40.dp,
                            iconSize = 20.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.75f),
                                maxLines = 1
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SectionHeader("Customer")
                    CustomerFormField(
                        label = "Customer Name",
                        value = name,
                        onValueChange = { name = it },
                        leadingIcon = Icons.Outlined.Person,
                        required = true,
                        imeAction = ImeAction.Next,
                        onImeAction = { mycashFocus.requestFocus() },
                        focusRequester = nameFocus
                    )

                    SectionHeader("Send mode")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                "MYCASH" to "MyCash only",
                                "SAHAL" to "Sahal only",
                                "BOTH" to "Both"
                            ).forEach { (value, label) ->
                                FilterChip(
                                    selected = payMode == value,
                                    onClick = { payMode = value },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(50),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MyCashColors.BlueMid,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        Text(
                            when (payMode) {
                                "MYCASH" -> "Sends MyCash to their MyCash number when they pay from Sahal/EVC/Zaad. Their MyCash payments are held as Paused."
                                "SAHAL" -> "Sends Sahal to their Sahal number when they pay from MyCash. Their Sahal payments are held as Paused."
                                else -> "Auto-swaps networks: MyCash payment sends Sahal back; Sahal/EVC/Zaad payment sends MyCash back."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MyCashColors.TextSecondary
                        )
                    }

                    SectionHeader("Wallet numbers")
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CustomerFormField(
                            label = "MyCash Number (Amtel)",
                            value = mycash,
                            onValueChange = { mycash = sanitizePhoneInput(it) },
                            keyboardType = KeyboardType.Phone,
                            leadingIcon = Icons.Outlined.AccountBalanceWallet,
                            badge = if (PhoneNormalizer.isMerchantNumber(mycash)) "Merchant (*926*)" else null,
                            errorText = if (mycash.isNotBlank() && !isMyCashValid) "Enter a 10-digit mobile number or 6-digit merchant number" else null,
                            helperText = if (mycash.isBlank()) "10-digit mobile (0...) or 6-digit merchant" else null,
                            imeAction = ImeAction.Next,
                            onImeAction = { sahalFocus.requestFocus() },
                            focusRequester = mycashFocus
                        )
                        CustomerFormField(
                            label = "Sahal Number (Golis)",
                            value = sahal,
                            onValueChange = { sahal = sanitizePhoneInput(it) },
                            keyboardType = KeyboardType.Phone,
                            leadingIcon = Icons.Outlined.AccountBalanceWallet,
                            badge = if (PhoneNormalizer.isGolisMerchantNumber(sahal)) "Merchant (*884*)" else null,
                            errorText = if (sahal.isNotBlank() && !isSahalValid) "Enter a 10-digit mobile number or 6-digit merchant number" else null,
                            helperText = if (sahal.isBlank()) "10-digit mobile (0...) or 6-digit merchant" else null,
                            imeAction = ImeAction.Next,
                            onImeAction = { limitFocus.requestFocus() },
                            focusRequester = sahalFocus
                        )
                    }

                    SectionHeader("Send limit")
                    CustomerFormField(
                        label = "Max Send Limit per Transaction (USD)",
                        value = maxSendLimitText,
                        onValueChange = { maxSendLimitText = it },
                        keyboardType = KeyboardType.Decimal,
                        leadingIcon = Icons.Outlined.AccountBalanceWallet,
                        placeholder = if (globalLimit > 0.0) "Global: ${"%.2f".format(globalLimit)}" else "No limit",
                        errorText = if (maxSendLimitText.isNotBlank() && !limitValid) "Enter 0 or more" else null,
                        helperText = "Leave blank to use the global limit.",
                        imeAction = ImeAction.Done,
                        onImeAction = {
                            if (canSave) onSave(name, mycash, sahal, payMode, parsedLimit ?: 0.0)
                        },
                        focusRequester = limitFocus
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            onSave(name, mycash, sahal, payMode, parsedLimit ?: 0.0)
                        },
                        enabled = canSave,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MyCashColors.BlueMid),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Save Customer", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MyCashColors.TextMuted
    )
}

@Composable
private fun CustomerFormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    badge: String? = null,
    placeholder: String? = null,
    errorText: String? = null,
    helperText: String? = null,
    leadingIcon: ImageVector? = null,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    required: Boolean = false
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (required) "$label *" else label,
                style = MaterialTheme.typography.labelMedium,
                color = MyCashColors.TextSecondary,
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (badge != null) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFB45309),
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MyCashColors.AmberSoft)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder?.let { { Text(it) } },
            isError = errorText != null,
            leadingIcon = leadingIcon?.let { icon ->
                { Icon(imageVector = icon, contentDescription = null, tint = MyCashColors.TextMuted) }
            },
            trailingIcon = if (value.isNotEmpty()) {
                {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = MyCashColors.TextMuted
                        )
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onNext = { onImeAction?.invoke() },
                onDone = { onImeAction?.invoke() }
            ),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MyCashColors.Surface,
                unfocusedContainerColor = MyCashColors.SurfaceAlt,
                unfocusedBorderColor = MyCashColors.Border,
                focusedBorderColor = MyCashColors.BlueMid,
                errorBorderColor = MyCashColors.Red
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
        )
        val message = errorText ?: helperText
        if (message != null) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = if (errorText != null) MyCashColors.Red else MyCashColors.TextMuted
            )
        }
    }
}


@Composable
private fun AppLockScreen(
    expectedPin: String,
    biometricEnabled: Boolean,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val mainExecutor = ContextCompat.getMainExecutor(context)
    var pin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var wrongAttempts by remember { mutableStateOf(0) }
    var lockedUntil by remember { mutableStateOf(0L) }
    var cancellationSignal by remember { mutableStateOf<CancellationSignal?>(null) }
    val pinFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(200)
        runCatching { pinFocus.requestFocus() }
    }

    DisposableEffect(Unit) {
        onDispose {
            cancellationSignal?.cancel()
            cancellationSignal = null
        }
    }

    fun biometricUnavailableReason(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return "Biometric unlock needs Android 9 or newer"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bm = context.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager
            return when (bm?.canAuthenticate()) {
                BiometricManager.BIOMETRIC_SUCCESS -> null
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric hardware on this phone"
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Biometrics are unavailable right now"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Add a fingerprint or face in Android Settings first"
                else -> "Biometrics are not available"
            }
        }
        val fm = runCatching {
            context.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager
        }.getOrNull()
        return when {
            fm == null || !fm.isHardwareDetected -> "No fingerprint hardware on this phone"
            !fm.hasEnrolledFingerprints() -> "Add a fingerprint in Android Settings first"
            else -> null
        }
    }

    fun triggerBiometric() {
        val reason = biometricUnavailableReason()
        if (reason != null) {
            error = reason
            return
        }
        cancellationSignal?.cancel()
        val signal = CancellationSignal()
        cancellationSignal = signal
        error = null

        val prompt = BiometricPrompt.Builder(context)
            .setTitle("Unlock MyCash")
            .setSubtitle("Verify with your fingerprint or face")
            .setConfirmationRequired(false)
            .setNegativeButton("Use PIN", mainExecutor) { _, _ ->
                error = null
                info = "Enter your MyCash PIN below"
            }
            .build()
        prompt.authenticate(
            signal,
            mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    cancellationSignal = null
                    onUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    cancellationSignal = null
                    if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    ) {
                        error = errString?.toString() ?: "Biometric unlock failed"
                    }
                }

                override fun onAuthenticationFailed() {
                    error = "Not recognized, try again"
                }
            }
        )
    }

    fun submitPin() {
        val now = System.currentTimeMillis()
        when {
            now < lockedUntil -> error = "Too many attempts. Wait a few seconds."
            MessageDigest.isEqual(
                pin.toByteArray(Charsets.UTF_8),
                expectedPin.toByteArray(Charsets.UTF_8)
            ) -> {
                info = null
                onUnlocked()
            }
            else -> {
                wrongAttempts++
                if (wrongAttempts >= 3) {
                    wrongAttempts = 0
                    lockedUntil = now + 5_000L
                    error = "Too many attempts. Wait 5 seconds."
                } else {
                    error = "Invalid Pin or Password"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MyCashColors.Surface)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Red error banner matching sample "app pin.jpg"
        AnimatedVisibility(visible = error != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MyCashColors.Red)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    error ?: "Invalid Pin or Password",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = Color.White,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { error = null }
                )
            }
        }

        Spacer(Modifier.height(36.dp))

        // Circular white logo badge matching sample
        Box(
            modifier = Modifier
                .size(120.dp)
                .shadow(10.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.08f))
                .clip(CircleShape)
                .background(MyCashColors.Surface),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = MyCashColors.Blue, fontWeight = FontWeight.Bold)) {
                        append("My")
                    }
                    withStyle(SpanStyle(color = MyCashColors.Red, fontWeight = FontWeight.Bold)) {
                        append("Cash")
                    }
                },
                style = MaterialTheme.typography.headlineSmall
            )
        }

        Spacer(Modifier.height(40.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Welcome Back!",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MyCashColors.TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Please enter your MyCash PIN to unlock the app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MyCashColors.TextSecondary
            )
            if (info != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    info.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MyCashColors.BlueMid
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "Enter PIN",
                style = MaterialTheme.typography.labelMedium,
                color = MyCashColors.TextSecondary
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = {
                    pin = it.filter { ch -> ch.isDigit() }
                    error = null
                    info = null
                },
                isError = error == "Invalid Pin or Password",
                visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (pin.isNotEmpty()) submitPin() }),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                trailingIcon = {
                    IconButton(onClick = { showPin = !showPin }) {
                        Icon(
                            imageVector = if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPin) "Hide PIN" else "Show PIN",
                            tint = MyCashColors.TextPrimary
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(pinFocus)
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { submitPin() },
                enabled = pin.isNotEmpty(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MyCashColors.BlueMid),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Verify", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(32.dp))

        if (biometricEnabled) {
            OutlinedButton(
                onClick = { triggerBiometric() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Fingerprint,
                    contentDescription = null,
                    tint = MyCashColors.Red,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Unlock with biometric",
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.Red
                )
            }
        }
    }
}

private fun startOfTodayMillis(): Long =
    Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

internal fun diagnosticsExplanation(status: String, note: String?): String {
    val text = note.orEmpty()
    val wrongPin = Regex(
        """\b(?:wrong|incorrect|invalid)\s+pin\b|\bpin\s+(?:is\s+)?(?:wrong|incorrect|invalid|blocked)\b""",
        RegexOption.IGNORE_CASE
    )
    val lowBalance = Regex(
        """\binsufficient\s+(?:balance|funds)\b|\bnot\s+enough\b|\blow\s+balance\b""",
        RegexOption.IGNORE_CASE
    )
    return when {
        status == "SENT" -> "Success. Carrier confirmed the transaction."
        status == "UNCONFIRMED" -> "Timeout / Unknown outcome. PIN was submitted, but the carrier reply was not read in time."
        status == "FAILED" && text.contains("Phone is locked", ignoreCase = true) -> "Phone locked. Older transfers stopped here; current ones stay queued and send automatically when the screen unlocks."
        status == "FAILED" && text.contains("Another app is open", ignoreCase = true) -> "Another app was in front. It can hide the USSD PIN dialog. Close it and tap Retry."
        status == "FAILED" && wrongPin.containsMatchIn(text) -> "Incorrect PIN. Carrier rejected the transaction because of a wrong PIN."
        status == "FAILED" && lowBalance.containsMatchIn(text) -> "Insufficient balance. Carrier rejected the transaction because the wallet balance is too low."
        status == "FAILED" && text.contains("timeout", ignoreCase = true) -> "Timeout. The PIN dialog or carrier reply did not finish in time."
        status == "FAILED" -> "Provider or app error. Check the note for details."
        status == "PAUSED" -> "App rule hold (auto-send off, customer paused, limit, or wallet mode)."
        status == "UNMATCHED" -> "Customer lookup failed. No unique customer matches this number."
        else -> "Pending or queued for execution."
    }
}
