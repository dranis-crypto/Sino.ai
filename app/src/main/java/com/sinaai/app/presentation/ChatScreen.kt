package com.sinaai.app.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sinaai.app.R
import com.sinaai.app.domain.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onToggleLanguage: () -> Unit, vm: ChatViewModel = viewModel()) {
    val state by vm.session.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val conversations by vm.conversations.collectAsStateWithLifecycle(emptyList())
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val rows = state.messages.size + (if (state.loading) 1 else 0) + (if (state.error != null) 1 else 0)
    LaunchedEffect(rows, state.messages.lastOrNull()?.text) { if (rows > 0) list.animateScrollToItem(rows - 1) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { Image(painterResource(R.drawable.logo), null, Modifier.padding(8.dp).size(32.dp)) },
                title = {
                    Column {
                        Text("Sina AI", style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(when {
                            state.loading -> R.string.thinking
                            status.checking -> R.string.checking
                            status.connected -> R.string.connected
                            else -> errorText(status.error ?: AiError.NOT_CONFIGURED)
                        }), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    }
                },
                actions = {
                    IconButton(onClick = { showHistory = true }) { Icon(Icons.Default.History, stringResource(R.string.history)) }
                    IconButton(onClick = { vm.session.newConversation(); draft = "" }) { Icon(Icons.Default.AddComment, stringResource(R.string.new_chat)) }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                })
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding().padding(8.dp)) {
                Text(stringResource(R.string.soon), style = MaterialTheme.typography.labelSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {}, enabled = false) { Icon(Icons.Default.AttachFile, stringResource(R.string.attach)) }
                    OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), maxLines = 4,
                        shape = RoundedCornerShape(24.dp), placeholder = { Text(stringResource(R.string.hint)) },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                    IconButton(onClick = {}, enabled = false) { Icon(Icons.Default.Mic, stringResource(R.string.voice)) }
                    FilledIconButton(onClick = { if (vm.session.send(draft)) draft = "" }, enabled = settings != null && draft.isNotBlank() && !state.loading) {
                        Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send))
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (rows == 0) Text(stringResource(R.string.empty), Modifier.align(Alignment.Center).padding(24.dp))
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.messages, key = { it.id }) { Bubble(it) }
                if (state.loading) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(Modifier.width(96.dp))
                        TextButton(onClick = vm.session::stop) { Text(stringResource(R.string.stop)) }
                    }
                }
                state.error?.let { error ->
                    item {
                        Column {
                            Text(stringResource(errorText(error)), color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = vm.session::retry, enabled = state.retries < 3) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            }
        }
    }

    if (showHistory) AlertDialog(
        onDismissRequest = { showHistory = false },
        title = { Text(stringResource(R.string.history)) },
        text = {
            LazyColumn {
                items(conversations, key = { it.id }) { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.session.open(c.id); showHistory = false }, Modifier.weight(1f)) { Text(c.title, maxLines = 1) }
                        IconButton(onClick = { vm.session.delete(c.id) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showHistory = false }) { Text(stringResource(R.string.close)) } })

    if (showSettings) AlertDialog(
        onDismissRequest = { showSettings = false },
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.mode))
                listOf(AiMode.CLOUD to R.string.cloud, AiMode.LOCAL to R.string.local, AiMode.AUTO to R.string.auto).forEach { (mode, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(settings?.mode == mode, { vm.setMode(mode) })
                        Text(stringResource(label))
                    }
                }
                var endpoint by rememberSaveable { mutableStateOf(settings?.endpoint.orEmpty()) }
                var token by remember { mutableStateOf("") }
                OutlinedTextField(endpoint, { endpoint = it }, label = { Text(stringResource(R.string.endpoint)) }, singleLine = true)
                OutlinedTextField(token, { token = it }, label = { Text(stringResource(R.string.token)) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                TextButton(onClick = { vm.saveCloud(endpoint, token) }) { Text(stringResource(R.string.save)) }
                TextButton(onClick = vm::check) { Text(stringResource(R.string.test)) }
                Text(stringResource(R.string.no_local), style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = onToggleLanguage) { Text(stringResource(R.string.lang)) }
            }
        },
        confirmButton = { TextButton(onClick = { showSettings = false }) { Text(stringResource(R.string.close)) } })
}

@Composable
private fun Bubble(message: Message) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
        Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 300.dp),
            color = if (message.fromUser) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface) {
            val clipboard = LocalClipboardManager.current
            Column(Modifier.padding(12.dp)) {
                Text(message.text, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                IconButton(onClick = { clipboard.setText(AnnotatedString(message.text)) }, Modifier.align(Alignment.End)) {
                    Icon(Icons.Default.ContentCopy, stringResource(R.string.copy), Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun errorText(error: AiError) = when (error) {
    AiError.NOT_CONFIGURED -> R.string.not_configured
    AiError.LOCAL_UNAVAILABLE -> R.string.no_local
    AiError.OFFLINE -> R.string.offline
    AiError.SERVER_UNAVAILABLE -> R.string.server
    AiError.AUTH -> R.string.auth
    AiError.RATE_LIMIT -> R.string.rate
    AiError.API -> R.string.api
    AiError.INVALID_RESPONSE -> R.string.invalid
    AiError.UNEXPECTED -> R.string.unexpected
}
