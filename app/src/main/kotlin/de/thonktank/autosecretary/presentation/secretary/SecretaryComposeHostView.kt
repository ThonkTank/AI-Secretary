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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import de.thonktank.autosecretary.R
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.agent.AssistantReview
import de.thonktank.autosecretary.agent.ReviewEdit
import de.thonktank.autosecretary.domain.model.AgentTaskOperation
import java.time.LocalTime

class SecretaryComposeHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    interface Listener {
        fun onSend(message: String): Boolean
        fun onRetry(messageId: String)
        fun onLoadOlderMessages()
        fun onConfirm(proposalId: String)
        fun onReject(proposalId: String)
        fun onOpenTask(key: String)
        fun onEditReview(edit: ReviewEdit) {}
        fun onDecideReview(id: String, revision: Int, confirm: Boolean) {}
        fun onCancelAnalysis() {}
    }

    private var state by mutableStateOf(SecretaryScreenState.empty())
    private var palette by mutableStateOf(DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO))
    // Hide/show can bind the same listener again. A retained click belongs only
    // to the binding that installed it, even when the displayed data is identical.
    private class Binding(var listener: Listener?)
    private var binding by mutableStateOf<Binding?>(null)

    fun unbind() {
        binding?.listener = null
        binding = null
    }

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
        if (binding?.listener !== listener) {
            unbind()
            binding = listener?.let(::Binding)
        }
    }

    @Composable override fun Content() {
        val installed = binding
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val ink = Color(palette.ink)
        val muted = Color(palette.muted)
        val surface = Color(palette.leaf1)
        val edge = Color(palette.leaf1Edge)
        val paper = RoundedCornerShape(7.dp, 28.dp, 7.dp, 20.dp)
        var draft by rememberSaveable { mutableStateOf("") }
        val history = rememberLazyListState()
        var hasShownMessages by rememberSaveable { mutableStateOf(false) }
        val newest = state.messages.lastOrNull()
        val review = state.review
        var showConversation by rememberSaveable(review?.id) { mutableStateOf(false) }
        val showRetry = newest?.role == "user" && !state.sending
        val followNewest = !history.canScrollBackward
        LaunchedEffect(newest?.id, state.pendingProposal?.id, showRetry) {
            if (newest != null) {
                if (!hasShownMessages || followNewest) history.scrollToItem(0)
                hasShownMessages = true
            }
        }
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.text.BasicText("Assistent", Modifier.weight(1f),
                    style = TextStyle(color = colorResource(R.color.journal_canopy_ink), fontSize = 34.sp,
                        fontFamily = FontFamily.Serif))
                if (review != null) TextButton(if (showConversation) "Vorschau" else "Verlauf",
                    colorResource(R.color.journal_canopy_ink)) { showConversation = !showConversation }
            }
            Column(Modifier.fillMaxSize().background(surface, paper).border(1.dp, edge, paper).padding(14.dp)) {
                if (state.error.isNotEmpty())
                    Text(state.error, Color(palette.bad), 13,
                        modifier = Modifier.padding(vertical = 8.dp))
                if (review != null && !showConversation) {
                    ReviewPanel(review, palette, !state.sending, Modifier.weight(1f),
                        edit = { installed?.listener?.onEditReview(it) },
                        decide = { installed?.listener?.onDecideReview(review.id, review.revision, it) })
                    if (showRetry) TextButton("Erneut senden", ink) { installed?.listener?.onRetry(newest.id) }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = history, reverseLayout = true,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top)) {
                    state.pendingProposal?.let { proposal -> item(key = "proposal:${proposal.id}") {
                        ProposalCard(proposal.summary, proposal.operations, palette, enabled = !state.sending,
                            confirm = { installed?.listener?.onConfirm(proposal.id) },
                            reject = { installed?.listener?.onReject(proposal.id) })
                    } }
                    if (showRetry) item(key = "retry") {
                        TextButton("Erneut senden", ink) { installed?.listener?.onRetry(newest.id) }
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
                                var full by rememberSaveable(message.id) { mutableStateOf(false) }
                                androidx.compose.foundation.text.BasicText(if (full || message.body.length <= 800)
                                    message.body else message.body.take(800) + "…",
                                    style = TextStyle(color = ink, fontSize = 15.sp, lineHeight = 22.sp))
                                if (message.body.length > 800) TextButton(if (full) "Einklappen" else "Vollständig anzeigen", ink) {
                                    full = !full
                                }
                            }
                        }
                    }
                    if (state.hasOlderMessages) item(key = "older-messages") {
                        if (state.loadingOlderMessages) {
                            Text("Ältere Nachrichten werden geladen", muted, 14,
                                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp))
                        } else {
                            TextButton("Ältere Nachrichten laden", ink, enabled = !state.sending) {
                                installed?.listener?.onLoadOlderMessages()
                            }
                        }
                    }
                    if (state.messages.isEmpty()) item(key = "empty") {
                        Text("Welche Aufgabe möchtest du planen? Der Assistent arbeitet auf diesem Gerät.", muted, 15, fontStyle = FontStyle.Italic,
                            modifier = Modifier.padding(vertical = 24.dp))
                    }
                }
                if (state.progress.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.progress, muted, 13, modifier = Modifier.weight(1f))
                    TextButton("Abbrechen", ink) { installed?.listener?.onCancelAnalysis() }
                } else if (state.sending) Text("Lokaler Assistent arbeitet …", muted, 13)
                val key = taskKey
                if (key != null && review == null) TextButton("Aufgabe öffnen · " + taskTitle, ink) { installed?.listener?.onOpenTask(key) }
                if (draft.length > AssistantReview.MAX_INPUT) Text("Maximal 100.000 Zeichen pro Nachricht.", Color(palette.bad), 13)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)
                    .background(Color(palette.leaf2), RoundedCornerShape(15.dp))
                    .border(1.dp, edge, RoundedCornerShape(15.dp)).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BasicInput(draft, if (review == null) "Nachricht" else "Antwort oder Korrektur", ink,
                        Color(palette.leaf2), Modifier.weight(1f).heightIn(min = 48.dp, max = 132.dp)) {
                        draft = it
                    }
                    val canSend = !state.sending && draft.isNotBlank() && draft.length <= AssistantReview.MAX_INPUT
                    Box(Modifier.size(48.dp).boundClick(canSend) {
                        val outgoing = draft.trim()
                        if (outgoing.isNotEmpty() && installed?.listener?.onSend(outgoing) == true) {
                            draft = ""
                            focus.clearFocus()
                            showConversation = false
                        }
                    }.semantics { contentDescription = "Senden" }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp).background(Color(palette.accent)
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

// Capture the installed action for accessibility too. The default clickable
// semantics delegate to the node's latest callback, even after a rebind.
private fun Modifier.boundClick(enabled: Boolean, action: () -> Unit): Modifier =
    semantics {
        onClick {
            if (enabled) action()
            enabled
        }
    }.clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = action)

@Composable private fun ProposalCard(
    summary: String,
    operations: List<AgentTaskOperation>,
    palette: DayPalette,
    enabled: Boolean,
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
            TextButton("Verwerfen", Color(palette.bad), enabled, reject)
            ActionButton("Bestätigen", palette, enabled, confirm)
        }
    }
}

@Composable private fun BasicInput(
    value: String,
    hint: String,
    ink: Color,
    background: Color,
    modifier: Modifier,
    changed: (String) -> Unit,
) {
    Box(modifier.background(background, RoundedCornerShape(14.dp)).padding(13.dp)) {
        if (value.isEmpty()) Text(hint, ink.copy(alpha = .55f), 15)
        BasicTextField(value, changed, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = TextStyle(ink, 15.sp))
    }
}

@Composable internal fun ActionButton(
    label: String,
    palette: DayPalette,
    enabled: Boolean,
    action: () -> Unit,
) {
    val color = if (enabled) Color(palette.accent) else Color(palette.muted)
    Box(Modifier.heightIn(min = 48.dp).background(color, RoundedCornerShape(14.dp))
        .boundClick(enabled, action).semantics { contentDescription = label }
        .padding(horizontal = 17.dp), contentAlignment = Alignment.Center) {
        Text(label, Color(palette.accentText), 15, FontWeight.SemiBold)
    }
}

@Composable internal fun TextButton(label: String, color: Color, enabled: Boolean = true, action: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).boundClick(enabled, action).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) { Text(label, color, 14, FontWeight.SemiBold) }
}

@Composable internal fun Text(
    value: String,
    color: Color,
    size: Int,
    weight: FontWeight? = null,
    modifier: Modifier = Modifier,
    fontStyle: FontStyle? = null,
) = androidx.compose.foundation.text.BasicText(value, modifier,
    style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontStyle = fontStyle))
