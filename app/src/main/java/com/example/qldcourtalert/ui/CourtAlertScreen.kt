package com.example.qldcourtalert.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.qldcourtalert.AppSettings
import com.example.qldcourtalert.CourtAlertUiState
import com.example.qldcourtalert.CourtAlertViewModel
import com.example.qldcourtalert.NotificationDispatcher
import kotlinx.coroutines.launch

@Composable
fun CourtAlertScreen(
    viewModel: CourtAlertViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val statusCopiedText = stringResource(R.string.status_copied)
    val statusNoBrowserText = stringResource(R.string.status_no_browser_app)
    val statusNoSmsText = stringResource(R.string.status_no_sms_app)
    val statusSavedScheduledText = stringResource(R.string.status_saved_scheduled)
    val statusSavedPausedText = stringResource(R.string.status_saved_paused)
    val statusScanningNowText = stringResource(R.string.status_scanning_now)
    val statusTestEmailSentTemplate = stringResource(R.string.status_test_email_sent)
    val statusTestEmailFailedTemplate = stringResource(R.string.status_test_email_failed)
    val statusSearchAddedTemplate = stringResource(R.string.status_search_added)
    val statusSearchRemovedTemplate = stringResource(R.string.status_search_removed)

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val smsPermissionGrantedText = stringResource(R.string.status_sms_permission_granted)
    val smsPermissionDeniedText = stringResource(R.string.status_sms_permission_denied)
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSmsPermission = granted
        showMessage(if (granted) smsPermissionGrantedText else smsPermissionDeniedText)
    }
    val requestSmsPermission: () -> Unit = {
        smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
    }
    val onNotifySmsChangeWithPermission: (Boolean) -> Unit = { checked ->
        viewModel.onNotifySmsChange(checked)
        if (checked && !hasSmsPermission) {
            requestSmsPermission()
        }
    }

    val copyLog = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Court List Log", state.lastStatus))
        showMessage(statusCopiedText)
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            context.startActivity(intent)
        }.onFailure {
            showMessage(statusNoBrowserText)
        }
    }

    val composeSmsDraft: () -> Unit = {
        val summarySettings = AppSettings(
            fullName = state.fullName.trim(),
            location = state.location.trim(),
            phoneNumber = state.phoneNumber.trim()
        )
        val smsMessage = NotificationDispatcher.buildSmsMessage(summarySettings, state.lastMatches)
        val intent = NotificationDispatcher.buildSmsDraftIntent(state.phoneNumber, smsMessage)
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            showMessage(statusNoSmsText)
        }
    }

    val sendTestEmail: () -> Unit = {
        viewModel.sendTestEmail { result ->
            result.onSuccess { recipient ->
                showMessage(String.format(statusTestEmailSentTemplate, recipient))
            }.onFailure { error ->
                showMessage(
                    String.format(
                        statusTestEmailFailedTemplate,
                        error.localizedMessage ?: "Check your email address and backend address."
                    )
                )
            }
        }
    }

    val statusEmailCodeSentTemplate = stringResource(R.string.status_email_code_sent)
    val statusEmailConfirmedText = stringResource(R.string.status_email_confirmed)
    val statusEmailFailedTemplate = stringResource(R.string.status_email_failed)
    val registerEmail: () -> Unit = {
        viewModel.registerEmail { result ->
            result.onSuccess { recipient ->
                showMessage(String.format(statusEmailCodeSentTemplate, recipient))
            }.onFailure { error ->
                showMessage(String.format(statusEmailFailedTemplate, error.localizedMessage ?: "Try again."))
            }
        }
    }
    val confirmEmail: () -> Unit = {
        viewModel.confirmEmail { result ->
            result.onSuccess {
                showMessage(statusEmailConfirmedText)
            }.onFailure { error ->
                showMessage(String.format(statusEmailFailedTemplate, error.localizedMessage ?: "Try again."))
            }
        }
    }

    val onAddSearch: () -> Unit = {
        viewModel.addSearch { addedName, addedLocation ->
            showMessage(String.format(statusSearchAddedTemplate, addedName, addedLocation))
        }
    }

    val onDeleteSearch: (String) -> Unit = { id ->
        viewModel.deleteSavedSearch(id) { removedName ->
            showMessage(String.format(statusSearchRemovedTemplate, removedName))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        JailGraffitiBackdrop()

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = Color.Transparent
        ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            val isExpanded = maxWidth >= 760.dp

            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.15f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        HeroBannerHeader(
                            scheduleEnabled = state.scheduleEnabled,
                            isScanning = state.isScanning
                        )

                        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            NotificationPermissionCard(
                                onRequestPermission = {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            )
                        }

                        TargetAndScheduleSection(
                            state = state,
                            onFullNameChange = viewModel::onFullNameChange,
                            onLocationChange = viewModel::onLocationChange,
                            onAddSearch = onAddSearch,
                            onScheduleToggle = viewModel::onScheduleToggle
                        )

                        SavedSearchesCard(
                            searches = state.savedSearches,
                            onToggleSearch = viewModel::toggleSavedSearch,
                            onDeleteSearch = onDeleteSearch
                        )

                        AlertChannelsSection(
                            state = state,
                            onNotifyInAppChange = viewModel::onNotifyInAppChange,
                            onNotifySmsChange = onNotifySmsChangeWithPermission,
                            smsPermissionGranted = hasSmsPermission,
                            onRequestSmsPermission = requestSmsPermission,
                            onPhoneNumberChange = viewModel::onPhoneNumberChange,
                            onNotifyEmailChange = viewModel::onNotifyEmailChange,
                            onRecipientEmailChange = viewModel::onRecipientEmailChange,
                            onBackendUrlChange = viewModel::onBackendUrlChange,
                            onEmailConfirmationCodeChange = viewModel::onEmailConfirmationCodeChange,
                            onRegisterEmail = registerEmail,
                            onConfirmEmail = confirmEmail,
                            onSendTestEmail = sendTestEmail
                        )

                        ActionButtonsRow(
                            isScanning = state.isScanning,
                            activeSearchCount = state.activeSavedSearchCount,
                            onSave = {
                                viewModel.saveSettings { active ->
                                    showMessage(
                                        if (active) statusSavedScheduledText else statusSavedPausedText
                                    )
                                }
                            },
                            onSearchNow = {
                                viewModel.searchNow {
                                    showMessage(statusScanningNowText)
                                }
                            }
                        )

                        DisclaimerFooter()
                        Spacer(Modifier.height(16.dp))
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.85f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        StatusAndMatchesPanel(
                            lastStatus = state.lastStatus,
                            matches = state.lastMatches,
                            isScanning = state.isScanning,
                            showSmsAction = state.notifySms || state.phoneNumber.isNotBlank(),
                            onCopyLog = copyLog,
                            onOpenUrl = openUrl,
                            onComposeSms = composeSmsDraft
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 600.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        HeroBannerHeader(
                            scheduleEnabled = state.scheduleEnabled,
                            isScanning = state.isScanning
                        )

                        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            NotificationPermissionCard(
                                onRequestPermission = {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            )
                        }

                        TargetAndScheduleSection(
                            state = state,
                            onFullNameChange = viewModel::onFullNameChange,
                            onLocationChange = viewModel::onLocationChange,
                            onAddSearch = onAddSearch,
                            onScheduleToggle = viewModel::onScheduleToggle
                        )

                        SavedSearchesCard(
                            searches = state.savedSearches,
                            onToggleSearch = viewModel::toggleSavedSearch,
                            onDeleteSearch = onDeleteSearch
                        )

                        AlertChannelsSection(
                            state = state,
                            onNotifyInAppChange = viewModel::onNotifyInAppChange,
                            onNotifySmsChange = onNotifySmsChangeWithPermission,
                            smsPermissionGranted = hasSmsPermission,
                            onRequestSmsPermission = requestSmsPermission,
                            onPhoneNumberChange = viewModel::onPhoneNumberChange,
                            onNotifyEmailChange = viewModel::onNotifyEmailChange,
                            onRecipientEmailChange = viewModel::onRecipientEmailChange,
                            onBackendUrlChange = viewModel::onBackendUrlChange,
                            onEmailConfirmationCodeChange = viewModel::onEmailConfirmationCodeChange,
                            onRegisterEmail = registerEmail,
                            onConfirmEmail = confirmEmail,
                            onSendTestEmail = sendTestEmail
                        )

                        ActionButtonsRow(
                            isScanning = state.isScanning,
                            activeSearchCount = state.activeSavedSearchCount,
                            onSave = {
                                viewModel.saveSettings { active ->
                                    showMessage(
                                        if (active) statusSavedScheduledText else statusSavedPausedText
                                    )
                                }
                            },
                            onSearchNow = {
                                viewModel.searchNow {
                                    showMessage(statusScanningNowText)
                                }
                            }
                        )

                        StatusAndMatchesPanel(
                            lastStatus = state.lastStatus,
                            matches = state.lastMatches,
                            isScanning = state.isScanning,
                            showSmsAction = state.notifySms || state.phoneNumber.isNotBlank(),
                            onCopyLog = copyLog,
                            onOpenUrl = openUrl,
                            onComposeSms = composeSmsDraft
                        )

                        DisclaimerFooter()
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetAndScheduleSection(
    state: CourtAlertUiState,
    onFullNameChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onAddSearch: () -> Unit,
    onScheduleToggle: (Boolean) -> Unit
) {
    var locationExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.section_add_search_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.section_add_search_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = state.fullName,
                onValueChange = onFullNameChange,
                label = { Text(stringResource(R.string.label_full_name)) },
                placeholder = { Text(stringResource(R.string.placeholder_full_name)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = stringResource(R.string.cd_person_icon)
                    )
                },
                isError = state.showValidationErrors && state.fullNameError != null,
                supportingText = {
                    if (state.showValidationErrors && state.fullNameError != null) {
                        Text(state.fullNameError!!)
                    }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("full_name_input")
            )

            ExposedDropdownMenuBox(
                expanded = locationExpanded,
                onExpandedChange = { locationExpanded = !locationExpanded }
            ) {
                OutlinedTextField(
                    value = state.location,
                    onValueChange = {
                        onLocationChange(it)
                        locationExpanded = true
                    },
                    label = { Text(stringResource(R.string.label_court_location)) },
                    placeholder = { Text(stringResource(R.string.placeholder_court_location)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = stringResource(R.string.cd_location_icon)
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.location.isNotEmpty()) {
                                IconButton(
                                    onClick = { onLocationChange("") },
                                    modifier = Modifier.testTag("clear_location_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = stringResource(R.string.cd_clear_location),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = locationExpanded)
                        }
                    },
                    isError = state.showValidationErrors && state.locationError != null,
                    supportingText = {
                        if (state.showValidationErrors && state.locationError != null) {
                            Text(state.locationError!!)
                        } else {
                            Text(stringResource(R.string.supporting_location))
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                        .fillMaxWidth()
                        .testTag("court_location_input")
                )

                if (state.filteredLocations.isNotEmpty()) {
                    ExposedDropdownMenu(
                        expanded = locationExpanded,
                        onDismissRequest = { locationExpanded = false }
                    ) {
                        state.filteredLocations.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    onLocationChange(option)
                                    locationExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            QuickLocationRow(
                selectedLocation = state.location,
                onSelectLocation = { chosen ->
                    onLocationChange(chosen)
                    locationExpanded = false
                }
            )

            FilledTonalButton(
                onClick = onAddSearch,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_search_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_add_search))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_schedule_toggle),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            if (state.scheduleEnabled) R.string.desc_schedule_active
                            else R.string.desc_schedule_inactive
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.scheduleEnabled,
                    onCheckedChange = onScheduleToggle,
                    modifier = Modifier.testTag("schedule_daily_switch")
                )
            }
        }
    }
}

@Composable
private fun AlertChannelsSection(
    state: CourtAlertUiState,
    onNotifyInAppChange: (Boolean) -> Unit,
    onNotifySmsChange: (Boolean) -> Unit,
    smsPermissionGranted: Boolean,
    onRequestSmsPermission: () -> Unit,
    onPhoneNumberChange: (String) -> Unit,
    onNotifyEmailChange: (Boolean) -> Unit,
    onRecipientEmailChange: (String) -> Unit,
    onBackendUrlChange: (String) -> Unit,
    onEmailConfirmationCodeChange: (String) -> Unit,
    onRegisterEmail: () -> Unit,
    onConfirmEmail: () -> Unit,
    onSendTestEmail: () -> Unit
) {

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.section_alerts_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = state.notifyInApp,
                    onCheckedChange = onNotifyInAppChange,
                    modifier = Modifier.testTag("notify_in_app_checkbox")
                )
                Icon(
                    imageVector = Icons.Rounded.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_notify_in_app),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.desc_notify_in_app),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = state.notifySms,
                    onCheckedChange = onNotifySmsChange,
                    modifier = Modifier.testTag("notify_sms_checkbox")
                )
                Icon(
                    imageVector = Icons.Rounded.Sms,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_notify_sms),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.desc_notify_sms),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = state.notifySms) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.phoneNumber,
                        onValueChange = onPhoneNumberChange,
                        label = { Text(stringResource(R.string.label_phone_number)) },
                        placeholder = { Text(stringResource(R.string.placeholder_phone_number)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .testTag("phone_number_input")
                    )
                    if (!smsPermissionGranted) {
                        Text(
                            text = stringResource(R.string.desc_sms_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onRequestSmsPermission,
                            modifier = Modifier.testTag("allow_sms_button")
                        ) {
                            Text(stringResource(R.string.action_allow_sms))
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = state.notifyEmail,
                    onCheckedChange = onNotifyEmailChange,
                    modifier = Modifier.testTag("notify_email_checkbox")
                )
                Icon(
                    imageVector = Icons.Rounded.Email,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_notify_email),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.desc_notify_email),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = state.notifyEmail) {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.desc_email_setup),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = state.recipientEmail,
                        onValueChange = onRecipientEmailChange,
                        label = { Text(stringResource(R.string.label_recipient_email)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recipient_email_input")
                    )
                    if (state.emailConfirmed) {
                        Text(
                            text = stringResource(R.string.status_email_confirmed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        OutlinedButton(
                            onClick = onRegisterEmail,
                            enabled = !state.isRegisteringEmail,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("send_email_code_button")
                        ) {
                            Text(stringResource(R.string.action_send_email_code))
                        }
                        if (state.emailInstallId.isNotBlank()) {
                            OutlinedTextField(
                                value = state.emailConfirmationCode,
                                onValueChange = onEmailConfirmationCodeChange,
                                label = { Text(stringResource(R.string.label_email_code)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("email_code_input")
                            )
                            Button(
                                onClick = onConfirmEmail,
                                enabled = !state.isRegisteringEmail && state.emailConfirmationCode.length == 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("confirm_email_button")
                            ) {
                                Text(stringResource(R.string.action_confirm_email))
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = onSendTestEmail,
                        enabled = !state.isSendingTestEmail,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("send_test_email_button")
                    ) {
                        if (state.isSendingTestEmail) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(
                                if (state.isSendingTestEmail) R.string.action_sending_test_email
                                else R.string.action_send_test_email
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            MessengerAlertsSection()
        }
    }
}

private const val MESSENGER_PAGE_URL = "https://m.me/1567876466405609"

@Composable
private fun MessengerAlertsSection() {
    val context = LocalContext.current
    val shareText = stringResource(R.string.share_messenger_text)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Chat,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.label_messenger_alerts),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(R.string.desc_messenger_alerts),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Button(
            onClick = {
                val intent = Intent(
                    Intent.ACTION_VIEW,
                    "$MESSENGER_PAGE_URL?ref=optin".toUri()
                )
                context.startActivity(intent)
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("messenger_opt_in_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Chat,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_messenger_opt_in))
        }

        OutlinedButton(
            onClick = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    setPackage("com.facebook.orca")
                }
                try {
                    context.startActivity(sendIntent)
                } catch (e: Exception) {
                    // Messenger not installed — fall back to the system share sheet.
                    val fallback = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(fallback, null))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("share_messenger_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_share_messenger))
        }
    }
}

@Composable
private fun ActionButtonsRow(
    isScanning: Boolean,
    activeSearchCount: Int,
    onSave: () -> Unit,
    onSearchNow: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onSave,
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .testTag("save_settings_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.BookmarkAdded,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_save_settings))
        }

        OutlinedButton(
            onClick = onSearchNow,
            enabled = !isScanning,
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .testTag("search_now_button")
        ) {
            if (isScanning) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    isScanning -> stringResource(R.string.action_scanning)
                    activeSearchCount > 1 -> stringResource(R.string.action_search_all_now, activeSearchCount)
                    else -> stringResource(R.string.action_search_now)
                }
            )
        }
    }
}

@Composable
private fun DisclaimerFooter() {
    Text(
        text = stringResource(R.string.disclaimer_text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}
