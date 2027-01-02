package com.mycash.ussd.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mycash.ussd.data.SettingsStore
import com.mycash.ussd.ui.theme.MyCashColors

@Composable
fun OnboardingScreen(
    settings: SettingsStore
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var runtimeGranted by remember { mutableStateOf(PermissionHelpers.hasRuntimePermissions(context)) }
    var accessibilityEnabled by remember { mutableStateOf(PermissionHelpers.isAccessibilityEnabled(context)) }
    var batteryIgnored by remember { mutableStateOf(PermissionHelpers.isIgnoringBatteryOptimizations(context)) }
    var pinText by remember { mutableStateOf("") }
    var pinSaved by remember { mutableStateOf(!settings.getPin().isNullOrEmpty()) }
    var sahalPinText by remember { mutableStateOf("") }
    var sahalPinSaved by remember { mutableStateOf(!settings.getSahalPin().isNullOrEmpty()) }
    var selectedSim by remember { mutableIntStateOf(settings.getSelectedSimSlot()) }
    var selectedGolisSim by remember { mutableIntStateOf(settings.getGolisSimSlot()) }
    var showSkipConfirm by remember { mutableStateOf(false) }
    val missingSteps = buildList {
        if (!runtimeGranted) add("SMS/Phone/Notification permissions")
        if (!accessibilityEnabled) add("Accessibility auto-PIN")
        if (!pinSaved) add("MyCash PIN")
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            runtimeGranted = PermissionHelpers.hasRuntimePermissions(context)
            accessibilityEnabled = PermissionHelpers.isAccessibilityEnabled(context)
            batteryIgnored = PermissionHelpers.isIgnoringBatteryOptimizations(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        runtimeGranted = PermissionHelpers.hasRuntimePermissions(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MyCashColors.Background)
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .background(MyCashColors.HeaderGradient)
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "MyCash USSD",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    "100% offline. Automatically sends MyCash (*928*) or Sahal (*883*) when a matching payment SMS arrives.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }

        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

        val readySteps = listOf(
            runtimeGranted,
            accessibilityEnabled,
            batteryIgnored,
            pinSaved,
            sahalPinSaved
        ).count { it }
        val totalSteps = 5
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Setup progress",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MyCashColors.TextPrimary
                    )
                    Text(
                        "$readySteps of $totalSteps ready",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (readySteps == totalSteps) MyCashColors.Green else MyCashColors.TextSecondary
                    )
                }
                LinearProgressIndicator(
                    progress = { readySteps / totalSteps.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = MyCashColors.Green,
                    trackColor = MyCashColors.SurfaceVariant
                )
            }
        }

        PermissionStepCard(
            title = "1. SMS, Phone & Notifications",
            description = "Read incoming payment SMS, dial *928* / *883* codes, and show status notifications.",
            done = runtimeGranted,
            actionLabel = "Grant permissions",
            onAction = { permissionLauncher.launch(PermissionHelpers.runtimePermissions()) }
        )

        PermissionStepCard(
            title = "2. Accessibility auto-PIN",
            description = "Enable \"mycash ussd auto-PIN\" so the app can type your PIN into the MyCash / Sahal USSD window and tap Send.",
            done = accessibilityEnabled,
            actionLabel = "Open Accessibility",
            onAction = { PermissionHelpers.openAccessibilitySettings(context) }
        )

        PermissionStepCard(
            title = "3. Battery optimization",
            description = "Keep background SMS detection reliable.",
            done = batteryIgnored,
            actionLabel = "Allow unrestricted",
            onAction = { PermissionHelpers.requestIgnoreBatteryOptimizations(context) }
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "4. MyCash PIN (stored encrypted offline)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                OutlinedTextField(
                    value = pinText,
                    onValueChange = { pinText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Enter MyCash PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        if (pinText.isNotEmpty()) {
                            settings.setPin(pinText)
                            pinSaved = true
                            pinText = ""
                        }
                    },
                    enabled = pinText.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (pinSaved) "Update PIN" else "Save PIN")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "5. Sahal PIN (stored encrypted offline)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                Text(
                    "Required for *883* / *884* Sahal sends. Never falls back to the MyCash PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MyCashColors.TextSecondary
                )
                OutlinedTextField(
                    value = sahalPinText,
                    onValueChange = { sahalPinText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Enter Sahal PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        if (sahalPinText.isNotEmpty()) {
                            settings.setSahalPin(sahalPinText)
                            sahalPinSaved = true
                            sahalPinText = ""
                        }
                    },
                    enabled = sahalPinText.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (sahalPinSaved) "Update Sahal PIN" else "Save Sahal PIN")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
            border = BorderStroke(1.dp, MyCashColors.Border),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "6. SIM cards (dual-SIM phones)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary
                )
                Text(
                    "Amtel SIM (*928* / *926* MyCash codes)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MyCashColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(-1 to "Default", 0 to "SIM 1", 1 to "SIM 2").forEach { (slot, label) ->
                        FilterChip(
                            selected = selectedSim == slot,
                            onClick = {
                                selectedSim = slot
                                settings.setSelectedSimSlot(slot)
                            },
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
                    "Golis SIM (*883* / *884* Sahal codes)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MyCashColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(-1 to "Default", 0 to "SIM 1", 1 to "SIM 2").forEach { (slot, label) ->
                        FilterChip(
                            selected = selectedGolisSim == slot,
                            onClick = {
                                selectedGolisSim = slot
                                settings.setGolisSimSlot(slot)
                            },
                            label = { Text(label) },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MyCashColors.BlueMid,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (missingSteps.isEmpty()) {
                    settings.setOnboardingDone(true)
                } else {
                    showSkipConfirm = true
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text(
                if (missingSteps.isEmpty()) "Finish setup" else "Continue to app",
                fontWeight = FontWeight.SemiBold
            )
        }
        }
    }

    if (showSkipConfirm) {
        AlertDialog(
            onDismissRequest = { showSkipConfirm = false },
            title = { Text("Setup is not complete") },
            text = {
                Text(
                    "Still missing: ${missingSteps.joinToString(", ")}. " +
                        "Auto-send will not work until these steps are done. Continue anyway?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSkipConfirm = false
                    settings.setOnboardingDone(true)
                }) { Text("Continue anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showSkipConfirm = false }) { Text("Go back") }
            }
        )
    }
}

@Composable
private fun PermissionStepCard(
    title: String,
    description: String,
    done: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MyCashColors.Surface),
        border = BorderStroke(1.dp, if (done) MyCashColors.GreenSoft else MyCashColors.Border),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (done) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (done) MyCashColors.Green else MyCashColors.TextMuted
                )
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MyCashColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (done) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MyCashColors.GreenSoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "Done",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MyCashColors.Green
                        )
                    }
                }
            }
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MyCashColors.TextSecondary
            )
            if (!done) {
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
