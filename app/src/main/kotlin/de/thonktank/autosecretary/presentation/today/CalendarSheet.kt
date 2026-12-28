package de.thonktank.autosecretary.presentation.today

import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.RewardAnchorKey
import de.thonktank.autosecretary.ui.leaf.ComposeGrainScope
import de.thonktank.autosecretary.ui.leaf.ComposeGrainSurface
import de.thonktank.autosecretary.ui.leaf.LeafShape
import de.thonktank.autosecretary.ui.today.TaskListControls
import de.thonktank.autosecretary.ui.today.compose.CardText
import de.thonktank.autosecretary.ui.today.compose.Newsreader
import java.time.format.TextStyle
import java.util.Locale
import java.util.function.Consumer

@Composable
internal fun CalendarSheet(input: ListInput, actions: ListActions) {
    val p = input.palette
    val date = input.date
    val scale = LocalDensity.current.fontScale
    ComposeGrainSurface(p, false, Modifier.fillMaxWidth().testTag("today:calendar"),
        LeafShape(8f, 27f, 7f, 24f)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 3.dp)) {
                val stacked = maxWidth < 266.dp * scale
                val compact = !stacked && maxWidth < 300.dp * scale
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                        CardText("date", date.dayOfMonth.toString(), p.ink, if (compact) 36 else 42, p,
                            Modifier.padding(horizontal = if (compact) 3.dp else 5.dp), font = Newsreader)
                        Spacer(Modifier.size(1.dp, 32.dp).background(Color(p.leaf1Edge)))
                        Column(Modifier.weight(1f).padding(start = if (compact) 6.dp else 9.dp)) {
                            CardText("weekday", date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMANY),
                                p.ink, if (compact) 14 else 16, p, bold = true)
                            CardText("month", date.month.getDisplayName(TextStyle.FULL, Locale.GERMANY),
                                p.hint, 13, p)
                        }
                        if (!stacked) Level(input, actions)
                    }
                    if (stacked) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Level(input, actions)
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color(p.leaf1Edge)))
            Controls(input, actions)
        }
    }
}

@Composable
private fun ComposeGrainScope.Level(input: ListInput, actions: ListActions) {
    val p = input.palette
    val xp = input.state.today().xpProgress
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.End) {
            CardText("level", stringResource(R.string.calendar_level), p.ink, 14, p, bold = true)
            CardText("progress", stringResource(R.string.journal_level_progress, xp.inLevel, xp.required),
                p.ink2, 12, p)
            Box(Modifier.padding(top = 3.dp).size(72.dp, 3.dp).background(Color(p.leaf1Edge), CircleShape)) {
                Spacer(Modifier.fillMaxHeight().fillMaxWidth(xp.ratio).background(Color(p.dot), CircleShape))
            }
        }
        // One measured number supplies the growth origin and the reward destination.
        AndroidView(factory = { context -> TextView(context).apply {
            typeface = Typeface.SERIF
            textSize = 27f
            gravity = Gravity.CENTER
            includeFontPadding = false
        } }, modifier = Modifier.padding(start = 7.dp, end = 5.dp)
            .sizeIn(minWidth = 34.dp, minHeight = 34.dp)
            .then(anchorModifier("level-number", xp.level)),
            onRelease = { number ->
                number.animate().cancel()
                actions.rewards.unregister(RewardAnchorKey.head(), number)
            },
            update = { number ->
                number.text = xp.level.toString()
                number.setTextColor(p.ink)
                actions.rewards.registerHead(number) { target, colors ->
                    target.animate().cancel()
                    target.alpha = .45f
                    target.animate().alpha(1f).setDuration(colors.motion.glintDurationMs.toLong()).start()
                }
            })
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ComposeGrainScope.Controls(input: ListInput, actions: ListActions) {
    val context = LocalContext.current
    val p = input.palette
    val current = input.state.today().scope
    val filter = input.catalog.filter
    val active = filter.active() || current.priorityFor(input.order) != (current == TaskListScope.ALL)
    val choose = Consumer<TaskListScope> { actions.today.emit(TodayAction.ChooseScope(it)) }
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (scope in TaskListScope.values()) {
                val selected = current == scope
                val label = stringResource(if (scope == TaskListScope.ALL) R.string.task_list_all
                    else R.string.task_list_today)
                Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("today:tab:" + scope.name)
                    .selectable(selected, role = Role.Tab) {
                        TaskListControls.select(scope, current, filter, input.order, actions.filter, choose)
                    }, contentAlignment = Alignment.Center) {
                    CardText(scope, label, p.ink, 16, p, bold = selected)
                    if (selected) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                        .size(33.dp, 3.dp).background(Color(p.dot), CircleShape))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.heightIn(min = 48.dp).testTag("today:filter").clickable(role = Role.Button) {
                TaskListControls.showFilter(context, current, input.order, filter, p, actions.filter,
                    choose, actions.manage)
            }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.nav_options), null,
                    Modifier.size(18.dp), colorFilter = ColorFilter.tint(Color(p.ink)))
                CardText("filter", stringResource(if (active) R.string.journal_filter_active
                    else R.string.task_list_filter), p.ink, 15, p, Modifier.padding(start = 5.dp))
            }
            val add = stringResource(R.string.content_add_task)
            Box(Modifier.size(48.dp).clickable(role = Role.Button) { actions.add.run() }
                .semantics { contentDescription = add }.testTag("today:add").padding(3.dp)
                .background(Color(p.ink), CircleShape), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                    val stroke = 2.dp.toPx()
                    val color = Color(p.leaf1)
                    drawLine(color, center.copy(x = 0f), center.copy(x = size.width), stroke)
                    drawLine(color, center.copy(y = 0f), center.copy(y = size.height), stroke)
                }
            }
        }
    }
}
