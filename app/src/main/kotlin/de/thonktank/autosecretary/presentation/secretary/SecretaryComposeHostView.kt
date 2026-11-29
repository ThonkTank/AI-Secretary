package de.thonktank.autosecretary.presentation.secretary

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.thonktank.autosecretary.JournalColors
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.domain.model.AgentTaskOperation
import java.time.LocalTime

class SecretaryComposeHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    interface Listener {
        fun onConfigure(endpoint: String, token: String)
        fun onSend(message: String)
        fun onRetry(messageId: String)
        fun onLoadOlderMessages()
        fun onConfirm(proposalId: String)
        fun onReject(proposalId: String)
        fun onOpenTask(key: String)
    }

    private var state by mutableStateOf(SecretaryScreenState.empty(false, ""))
    private var palette by mutableStateOf(DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO))
    private var listener: Listener? = null

    private var taskKey by mutableStateOf<String?>(null)
    private var taskTitle by mutableStateOf("")

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    }

    fun bind(state: SecretaryScreenState, palette: DayPalette, listener: Listener?, key: String?, title: String) {
        taskKey = key
        taskTitle = title
        this.state = state
        this.palette = palette
        this.listener = listener
    }

    @Composable override fun Content() {
        val ink = Color(palette.ink)
        val muted = Color(palette.muted)
        val surface = Color(JournalColors.paper(palette))
        val edge = Color(JournalColors.edge(palette))
        val paper = RoundedCornerShape(7.dp, 28.dp, 7.dp, 20.dp)
        var draft by rememberSaveable { mutableStateOf("") }
        var configuring by remember(state.configured) { mutableStateOf(!state.configured) }
        var endpoint by remember(state.endpoint) { mutableStateOf(state.endpoint) }
        var token by remember { mutableStateOf("") }
        val history = rememberLazyListState()
        var hasShownMessages by rememberSaveable { mutableStateOf(false) }
        val newest = state.messages.lastOrNull()
        val showRetry = newest?.role == "user" && !state.sending && state.configured
        val followNewest = !history.canScrollBackward
        LaunchedEffect(newest?.id, state.pendingProposal?.id, showRetry) {
            if (newest != null) {
                // The empty list can initially be anchored to the connection card.
                if (!hasShownMessages || followNewest) history.scrollToItem(0)
                hasShownMessages = true
            }
        }
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.text.BasicText("Assistent", Modifier.weight(1f),
                    style = TextStyle(color = Color(JournalColors.CREAM), fontSize = 34.sp,
                        fontFamily = FontFamily.Serif))
                if (state.configured) TextButton(if (configuring) "schließen" else "Verbindung",
                    Color(JournalColors.CREAM)) { configuring = !configuring }
            }
            Column(Modifier.fillMaxSize().background(surface, paper).border(1.dp, edge, paper).padding(14.dp)) {
                if (state.error.isNotEmpty())
                    Text(state.error, Color(palette.bad), 13,
                        modifier = Modifier.padding(vertical = 8.dp))
                // Start measuring at the newest end so paging at the top preserves the visible rows.
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = history, reverseLayout = true,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top)) {
                    state.pendingProposal?.let { proposal -> item(key = "proposal:${proposal.id}") {
                        ProposalCard(proposal.summary, proposal.operations, palette,
                            confirm = { listener?.onConfirm(proposal.id) },
                            reject = { listener?.onReject(proposal.id) })
                    } }
                    if (showRetry) item(key = "retry") {
                        TextButton("Erneut senden", ink) { listener?.onRetry(newest.id) }
                    }
                    items(state.messages.asReversed(), key = { "message:${it.id}" }) { message ->
                        val own = message.role == "user"
                        Row(Modifier.fillMaxWidth(),
                            horizontalArrangement = if (own) Arrangement.End else Arrangement.Start) {
                            Column(Modifier.fillMaxWidth(.88f)
                                .background(if (own) Color(palette.leaf2) else Color.Transparent,
                                    RoundedCornerShape(13.dp, 4.dp, 13.dp, 13.dp))
                                .padding(horizontal = if (own) 12.dp else 2.dp, vertical = 8.dp)) {
                                Text(if (own) "Du" else "Assistent", muted, 11, FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                androidx.compose.foundation.text.BasicText(message.body,
                                    style = TextStyle(color = ink, fontSize = 15.sp, lineHeight = 22.sp))
                            }
                        }
                    }
                    if (state.hasOlderMessages) item(key = "older-messages") {
                        if (state.loadingOlderMessages) {
                            Text("Ältere Nachrichten werden geladen", muted, 14,
                                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp))
                        } else {
                            TextButton("Ältere Nachrichten laden", ink, enabled = !state.sending) {
                                listener?.onLoadOlderMessages()
                            }
                        }
                    }
                    if (state.messages.isEmpty() && !configuring) item(key = "empty") {
                        Text("Womit möchtest du anfangen?", muted, 15, fontStyle = FontStyle.Italic,
                            modifier = Modifier.padding(vertical = 24.dp))
                    }
                    if (configuring) item(key = "connection") {
                        ConnectionCard(endpoint, token, palette,
                            onEndpoint = { endpoint = it }, onToken = { token = it }) {
                            listener?.onConfigure(endpoint, token)
                            token = ""
                        }
                    }
                }
                val key = taskKey
                if (key != null) TextButton("Aufgabe öffnen · " + taskTitle, ink) { listener?.onOpenTask(key) }
                if (!configuring) Row(Modifier.fillMaxWidth().padding(top = 6.dp)
                    .background(Color(palette.leaf2), RoundedCornerShape(15.dp))
                    .border(1.dp, edge, RoundedCornerShape(15.dp)).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BasicInput(draft, "Nachricht", ink, Color(palette.leaf2), Modifier.weight(1f).heightIn(min = 48.dp)) {
                        draft = it
                    }
                    val canSend = !state.sending && state.configured && draft.isNotBlank() && draft.trim().length <= 4000
                    Box(Modifier.size(48.dp).clickable(enabled = canSend,
                        role = androidx.compose.ui.semantics.Role.Button) {
                        val outgoing = draft.trim()
                        if (outgoing.isNotEmpty()) draft = ""
                        listener?.onSend(outgoing)
                    }.semantics { contentDescription = "Senden" }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp).background(Color(JournalColors.moss(palette))
                            .copy(alpha = if (canSend) 1f else .55f), RoundedCornerShape(50)),
                            contentAlignment = Alignment.Center) {
                            Text(if (state.sending) "…" else "↑", Color(palette.accentText), 20)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun ConnectionCard(
    endpoint: String,
    token: String,
    palette: DayPalette,
    onEndpoint: (String) -> Unit,
    onToken: (String) -> Unit,
    save: () -> Unit,
) {
    val ink = Color(palette.ink)
    Column(Modifier.fillMaxWidth().background(Color(palette.leaf2), RoundedCornerShape(18.dp))
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Gateway verbinden", ink, 17, FontWeight.SemiBold)
        BasicInput(endpoint, "https://…run.app", ink, Color(palette.background),
            Modifier.fillMaxWidth(), changed = onEndpoint)
        BasicInput(token, "Zugriffstoken", ink, Color(palette.background), Modifier.fillMaxWidth(),
            obscure = true, changed = onToken)
        Text("Beim Senden erhält das Gateway bis zu 20 der jüngsten Nachrichten, den Aufgabenkatalog und die offenen Schritte von heute.",
            Color(palette.muted), 13)
        ActionButton("Speichern", palette, endpoint.isNotBlank() && token.isNotBlank(), save)
    }
}

@Composable private fun ProposalCard(
    summary: String,
    operations: List<AgentTaskOperation>,
    palette: DayPalette,
    confirm: () -> Unit,
    reject: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Color(palette.light), RoundedCornerShape(20.dp))
        .padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Vorgeschlagene Änderungen", Color(palette.lightText), 16, FontWeight.Bold)
        Text(summary, Color(palette.lightText), 15)
        operations.forEach { operation ->
            val title = operation.definition?.title ?: operation.taskId?.value.orEmpty()
            val kind = when (operation.kind) {
                AgentTaskOperation.Kind.CREATE -> "Neu"
                AgentTaskOperation.Kind.UPDATE -> "Ändern"
                AgentTaskOperation.Kind.DELETE -> "Löschen"
            }
            val details = operation.definition?.let {
                "$kind: $title\n${it.recurrence.name.lowercase()}, ${it.fallbackSlot.name.lowercase()}" +
                    (it.estimatedMinutes?.let { minutes -> ", $minutes Min." } ?: "") +
                    if (it.steps.isEmpty()) "" else "\n${it.steps.joinToString(" · ") { step -> step.text }}"
            } ?: "$kind: $title"
            Text(details, Color(palette.lightText), 13,
                modifier = Modifier.fillMaxWidth().background(Color(palette.background).copy(alpha = .28f),
                    RoundedCornerShape(12.dp)).padding(10.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton("Verwerfen", Color(palette.bad), action = reject)
            ActionButton("Bestätigen", palette, true, confirm)
        }
    }
}

@Composable private fun BasicInput(
    value: String,
    hint: String,
    ink: Color,
    background: Color,
    modifier: Modifier,
    obscure: Boolean = false,
    changed: (String) -> Unit,
) {
    Box(modifier.background(background, RoundedCornerShape(14.dp)).padding(13.dp)) {
        if (value.isEmpty()) Text(hint, ink.copy(alpha = .55f), 15)
        BasicTextField(value, changed, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = TextStyle(ink, 15.sp),
            visualTransformation = if (obscure) PasswordVisualTransformation() else VisualTransformation.None)
    }
}

@Composable private fun ActionButton(
    label: String,
    palette: DayPalette,
    enabled: Boolean,
    action: () -> Unit,
) {
    val color = if (enabled) Color(palette.accent) else Color(palette.muted)
    Box(Modifier.heightIn(min = 48.dp).background(color, RoundedCornerShape(14.dp))
        .clickable(enabled = enabled, onClick = action).semantics { contentDescription = label }
        .padding(horizontal = 17.dp), contentAlignment = Alignment.Center) {
        Text(label, Color(palette.accentText), 15, FontWeight.SemiBold)
    }
}

@Composable private fun TextButton(label: String, color: Color, enabled: Boolean = true, action: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClick = action).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) { Text(label, color, 14, FontWeight.SemiBold) }
}

@Composable private fun Text(
    value: String,
    color: Color,
    size: Int,
    weight: FontWeight? = null,
    modifier: Modifier = Modifier,
    fontStyle: FontStyle? = null,
) = androidx.compose.foundation.text.BasicText(value, modifier,
    style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontStyle = fontStyle))
