package de.thonktank.autosecretary

import android.os.Bundle
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import de.thonktank.autosecretary.presentation.editor.TaskEditorComposeHostView
import java.time.LocalDate
import java.time.LocalTime

/** Debug-only host used for Compose side-by-side, semantics and interaction verification. */
class TaskEditorComposeHarnessActivity : ComponentActivity(), TaskEditorComposeHostView.Listener {
    private companion object { const val STATE_EDITOR = "compose_editor_state" }
    lateinit var editor: TaskEditorComposeHostView
        private set
    var state: EditorUiState = EditorUiState.create()
        private set
    private var inputGeneration = 0L
    private val edits = de.thonktank.autosecretary.editor.TaskEditorEdits()
    var palette: DayPalette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT)
        private set
    var today: LocalDate = LocalDate.of(2026, 8, 23)
        private set
    var saveCount: Int = 0
        private set
    var deleteCount: Int = 0
        private set
    var dismissCount: Int = 0
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getBundle(STATE_EDITOR)?.let { restored ->
            state = EditorUiState.fromBundle(restored)
        }
        val root = FrameLayout(this)
        // Espresso must be able to idle after recreation. Keep the same artwork, but
        // leave the unrelated infinite forest animation to ForestBackdropLifecycleTest.
        // Editor transitions still use the device's enabled animation settings.
        val forest = object : View(this) {
            private val artwork = ForestArtworkRenderer().also { it.setPalette(palette) }

            init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                artwork.setSize(w, h)
            }

            override fun onDraw(canvas: Canvas) { artwork.draw(canvas) }
        }
        root.addView(forest, FrameLayout.LayoutParams(-1, -1))
        editor = TaskEditorComposeHostView(this).also { it.id = R.id.task_editor_compose_host }
        root.addView(editor, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (editor.handleBack()) return
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })
        bind()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle(STATE_EDITOR, state.toBundle())
        super.onSaveInstanceState(outState)
    }

    fun render(
        value: EditorUiState,
        palette: DayPalette = this.palette,
        today: LocalDate = this.today,
    ) {
        inputGeneration++
        edits.clear()
        state = value
        this.palette = palette
        this.today = today
        bind()
    }

    override fun onAction(action: TaskEditorAction) {
        if (action !is TaskEditorAction.Input || action.generation != inputGeneration) return
        val transition = edits.reduce(state, action.event, today)
        state = transition.state
        when (transition.effect) {
            TaskEditorStateReducer.Effect.NONE -> Unit
            TaskEditorStateReducer.Effect.SAVE -> {
                saveCount++
                state = TaskEditorStateReducer.saving(state, true)
            }
            TaskEditorStateReducer.Effect.DELETE -> {
                deleteCount++
                state = TaskEditorStateReducer.saving(state, true)
            }
            TaskEditorStateReducer.Effect.DISMISS -> {
                dismissCount++
                inputGeneration++
                state = EditorUiState.closed()
            }
        }
        bind()
    }

    private fun bind() {
        editor.bind(TaskEditorScreenState(state, emptyList(), inputGeneration, null, null, edits.canUndo),
            palette, today, this)
    }

    override fun onDestroy() {
        editor.dispose()
        super.onDestroy()
    }
}
