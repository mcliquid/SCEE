package de.westnordost.streetcomplete.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AppBarDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.material.TextField
import androidx.compose.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.poi_photo_ai.EcbUsdEurRateSource
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterKeyCheck
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterKeyCheckResult
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterKeyUsageClient
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterPhotoTagModels
import de.westnordost.streetcomplete.data.poi_photo_ai.formatUsageCostLine
import de.westnordost.streetcomplete.data.poi_photo_ai.supportsPoiPhotoTagAiKeyStorage
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_disclosure_accept
import de.westnordost.streetcomplete.resources.poi_photo_ai_disclosure_body
import de.westnordost.streetcomplete.resources.poi_photo_ai_disclosure_title
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_already_stored
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_clear
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_clear_confirm
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_not_stored
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_required
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_save
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_saved
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_test
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_test_invalid
import de.westnordost.streetcomplete.resources.poi_photo_ai_key_test_ok
import de.westnordost.streetcomplete.resources.poi_photo_ai_model_title
import de.westnordost.streetcomplete.resources.poi_photo_ai_network_error
import de.westnordost.streetcomplete.resources.poi_photo_ai_screen_summary
import de.westnordost.streetcomplete.resources.poi_photo_ai_screen_title
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_dashboard
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_eur_hint
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_month
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_refresh
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_title
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_today
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_total
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_unavailable
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_unset
import de.westnordost.streetcomplete.resources.poi_photo_ai_usage_week
import de.westnordost.streetcomplete.resources.poi_photo_ai_unsupported_platform
import de.westnordost.streetcomplete.ui.ktx.tryOpenUri
import de.westnordost.streetcomplete.resources.quest_generic_confirmation_no
import de.westnordost.streetcomplete.ui.common.BackIcon
import de.westnordost.streetcomplete.ui.common.ToastPopup
import de.westnordost.streetcomplete.ui.common.dialogs.ConfirmationDialog
import de.westnordost.streetcomplete.ui.common.settings.Preference
import de.westnordost.streetcomplete.ui.common.settings.Select
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
private fun UsageRow(label: StringResource, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(label))
        Text(value)
    }
}

@Composable
fun PhotoTagAiSettingsScreen(onClickBack: () -> Unit) {
    val prefs: Preferences = koinInject()
    val keyStore: OpenRouterApiKeyStore = koinInject()
    val keyCheck: OpenRouterKeyCheck = koinInject()
    val usageClient: OpenRouterKeyUsageClient = koinInject()
    val ecbRate: EcbUsdEurRateSource = koinInject()
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope { Dispatchers.Main }
    var keyInput by remember { mutableStateOf("") }
    var keyStored by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<StringResource?>(null) }
    var modelExpanded by remember { mutableStateOf(false) }
    var showDisclosure by remember { mutableStateOf(false) }
    var confirmDeleteKey by remember { mutableStateOf(false) }
    var testingKey by remember { mutableStateOf(false) }
    var usageLoading by remember { mutableStateOf(false) }
    var usageFailed by remember { mutableStateOf(false) }
    var usageToday by remember { mutableStateOf<String?>(null) }
    var usageWeek by remember { mutableStateOf<String?>(null) }
    var usageMonth by remember { mutableStateOf<String?>(null) }
    var usageTotal by remember { mutableStateOf<String?>(null) }
    var showEurHint by remember { mutableStateOf(false) }
    var usageFetchGen by remember { mutableStateOf(0) }

    suspend fun refreshUsage() {
        if (!keyStored || testingKey) return
        val gen = usageFetchGen
        usageLoading = true
        usageFailed = false
        try {
            val key = withContext(Dispatchers.IO) { runCatching { keyStore.get() }.getOrNull() } ?: return
            val costs = withContext(Dispatchers.IO) { usageClient.fetch(key) }
            val usdPerEur = withContext(Dispatchers.IO) { ecbRate.usdPerEur() }
            if (gen != usageFetchGen) return
            if (costs == null || !costs.hasAny) {
                usageFailed = true
                usageToday = null
                usageWeek = null
                usageMonth = null
                usageTotal = null
            } else {
                val unset = "—"
                usageToday = formatUsageCostLine(costs.todayUsd, usdPerEur) ?: unset
                usageWeek = formatUsageCostLine(costs.weekUsd, usdPerEur) ?: unset
                usageMonth = formatUsageCostLine(costs.monthUsd, usdPerEur) ?: unset
                usageTotal = formatUsageCostLine(costs.totalUsd, usdPerEur) ?: unset
                showEurHint = usdPerEur != null
            }
        } catch (_: Exception) {
            if (gen == usageFetchGen) usageFailed = true
        } finally {
            if (gen == usageFetchGen) usageLoading = false
        }
    }
    var enabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.POI_PHOTO_AI_ENABLED, false))
    }
    var selectedModel by remember {
        mutableStateOf(
            OpenRouterPhotoTagModels.resolveStoredModelId(prefs.getStringOrNull(Prefs.POI_PHOTO_AI_MODEL))
                ?: OpenRouterPhotoTagModels.defaultModel,
        )
    }

    LaunchedEffect(Unit) {
        keyStored = withContext(Dispatchers.IO) { keyStore.has() }
        if (enabled && !prefs.getBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, false)) {
            showDisclosure = true
        }
    }
    LaunchedEffect(keyStored) {
        if (keyStored) refreshUsage()
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(Res.string.poi_photo_ai_screen_title)) },
            windowInsets = AppBarDefaults.topAppBarWindowInsets,
            navigationIcon = { IconButton(onClick = onClickBack) { BackIcon() } },
        )
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        ) {
            Text(
                stringResource(Res.string.poi_photo_ai_screen_summary),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (!supportsPoiPhotoTagAiKeyStorage) {
                Text(
                    stringResource(Res.string.poi_photo_ai_unsupported_platform),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                Preference(
                    name = stringResource(Res.string.poi_photo_ai_screen_title),
                    onClick = {},
                    value = {
                        Switch(
                            checked = enabled,
                            onCheckedChange = { on ->
                                if (on && !prefs.getBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, false)) {
                                    showDisclosure = true
                                } else {
                                    enabled = on
                                    prefs.putBoolean(Prefs.POI_PHOTO_AI_ENABLED, on)
                                }
                            },
                        )
                    },
                )
                Text(
                    stringResource(
                        if (keyStored) Res.string.poi_photo_ai_key_already_stored
                        else Res.string.poi_photo_ai_key_not_stored,
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    minLines = 1,
                )
                TextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text("OpenRouter API key") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    enabled = !testingKey,
                )
                Preference(
                    name = stringResource(Res.string.poi_photo_ai_key_save),
                    onClick = {
                        if (testingKey) return@Preference
                        scope.launch {
                            val trimmed = keyInput.trim()
                            if (trimmed.isEmpty()) {
                                toast = Res.string.poi_photo_ai_key_required
                                return@launch
                            }
                            try {
                                withContext(Dispatchers.IO) { keyStore.set(trimmed) }
                                keyInput = ""
                                keyStored = true
                                usageFetchGen++
                                usageFailed = false
                                usageToday = null
                                usageWeek = null
                                usageMonth = null
                                usageTotal = null
                                showEurHint = false
                                refreshUsage()
                                toast = Res.string.poi_photo_ai_key_saved
                            } catch (_: Exception) {
                                toast = Res.string.poi_photo_ai_key_test_invalid
                            }
                        }
                    },
                )
                Preference(
                    name = stringResource(Res.string.poi_photo_ai_key_test),
                    onClick = {
                        if (testingKey) return@Preference
                        scope.launch {
                            testingKey = true
                            try {
                                val key = keyInput.trim().ifBlank { null }
                                    ?: withContext(Dispatchers.IO) { runCatching { keyStore.get() }.getOrNull() }
                                val result = if (key == null) OpenRouterKeyCheckResult.Unauthorized
                                else withContext(Dispatchers.IO) { keyCheck.check(key) }
                                toast = when (result) {
                                    OpenRouterKeyCheckResult.Valid -> Res.string.poi_photo_ai_key_test_ok
                                    OpenRouterKeyCheckResult.NetworkError -> Res.string.poi_photo_ai_network_error
                                    OpenRouterKeyCheckResult.Unauthorized -> Res.string.poi_photo_ai_key_test_invalid
                                }
                            } finally {
                                testingKey = false
                            }
                        }
                    },
                    value = {
                        if (testingKey) {
                            CircularProgressIndicator(strokeWidth = 2.dp)
                        }
                    },
                )
                Preference(
                    name = stringResource(Res.string.poi_photo_ai_model_title),
                    onClick = { if (!testingKey) modelExpanded = true },
                    value = {
                        Select(
                            items = OpenRouterPhotoTagModels.all,
                            selectedItem = selectedModel,
                            onSelected = { model ->
                                selectedModel = model
                                prefs.putString(Prefs.POI_PHOTO_AI_MODEL, model.modelId)
                                modelExpanded = false
                            },
                            expanded = modelExpanded,
                            onDismissRequest = { modelExpanded = false },
                        ) { Text(it.displayName) }
                    },
                )
                if (keyStored) {
                    Text(
                        stringResource(Res.string.poi_photo_ai_usage_title),
                        style = MaterialTheme.typography.subtitle1,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    if (usageFailed && !usageLoading) {
                        Text(
                            stringResource(Res.string.poi_photo_ai_usage_unavailable),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    usageToday?.let { UsageRow(Res.string.poi_photo_ai_usage_today, it) }
                    usageWeek?.let { UsageRow(Res.string.poi_photo_ai_usage_week, it) }
                    usageMonth?.let { UsageRow(Res.string.poi_photo_ai_usage_month, it) }
                    usageTotal?.let { UsageRow(Res.string.poi_photo_ai_usage_total, it) }
                    if (showEurHint) {
                        Text(
                            stringResource(Res.string.poi_photo_ai_usage_eur_hint),
                            style = MaterialTheme.typography.caption,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    Preference(
                        name = stringResource(Res.string.poi_photo_ai_usage_refresh),
                        onClick = { if (!usageLoading && !testingKey) scope.launch { refreshUsage() } },
                        value = {
                            if (usageLoading) {
                                CircularProgressIndicator(strokeWidth = 2.dp)
                            }
                        },
                    )
                    Preference(
                        name = stringResource(Res.string.poi_photo_ai_usage_dashboard),
                        onClick = { uriHandler.tryOpenUri("https://openrouter.ai/activity") },
                    )
                    Text(
                        stringResource(Res.string.poi_photo_ai_key_clear),
                        color = MaterialTheme.colors.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !testingKey) { confirmDeleteKey = true }
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                    )
                }
            }
        }
    }
    if (showDisclosure) {
        ConfirmationDialog(
            onDismissRequest = {
                if (!prefs.getBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, false)) {
                    prefs.putBoolean(Prefs.POI_PHOTO_AI_ENABLED, false)
                    enabled = false
                }
                showDisclosure = false
            },
            onConfirmed = {
                prefs.putBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, true)
                prefs.putBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_ACCEPTED, true)
                prefs.putBoolean(Prefs.POI_PHOTO_AI_ENABLED, true)
                enabled = true
            },
            title = { Text(stringResource(Res.string.poi_photo_ai_disclosure_title)) },
            text = { Text(stringResource(Res.string.poi_photo_ai_disclosure_body)) },
            confirmButtonText = stringResource(Res.string.poi_photo_ai_disclosure_accept),
        )
    }
    if (confirmDeleteKey) {
        ConfirmationDialog(
            onDismissRequest = { confirmDeleteKey = false },
            onConfirmed = {
                confirmDeleteKey = false
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { keyStore.clear() }
                        keyInput = ""
                        keyStored = false
                    } catch (_: Exception) {
                        toast = Res.string.poi_photo_ai_key_test_invalid
                    }
                }
            },
            title = { Text(stringResource(Res.string.poi_photo_ai_key_clear)) },
            text = { Text(stringResource(Res.string.poi_photo_ai_key_clear_confirm)) },
            confirmButtonText = stringResource(Res.string.poi_photo_ai_key_clear),
            cancelButtonText = stringResource(Res.string.quest_generic_confirmation_no),
        )
    }
    toast?.let { res ->
        ToastPopup(text = stringResource(res), onDismissRequest = { toast = null })
    }
}