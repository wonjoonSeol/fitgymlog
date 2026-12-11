package io.fitgymlog.app.ui.history

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitgymlog.app.AppContainer
import io.fitgymlog.app.LOG_TAG
import io.fitgymlog.app.catching
import io.fitgymlog.app.model.ExerciseKind
import io.fitgymlog.app.model.NewExercise
import io.fitgymlog.app.model.defaultRestSeconds
import io.fitgymlog.app.ui.routine.EditorPhase
import io.fitgymlog.app.workout.ActiveWorkout
import io.fitgymlog.app.workout.loggedExercises
import io.fitgymlog.app.workout.toDraft
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WorkoutEditorViewModel(private val workoutId: Long, private val app: AppContainer) : ViewModel() {
    private var opened: ActiveWorkout? = null

    var draft by mutableStateOf<ActiveWorkout?>(null)
        private set
    var phase by mutableStateOf(EditorPhase.LOADING)
        private set
    var failed by mutableStateOf(false)
        private set

    val hasChanges: Boolean get() = draft != opened
    val canSave: Boolean get() = phase == EditorPhase.EDITING && draft?.loggedExercises().orEmpty().isNotEmpty()

    init {
        viewModelScope.launch {
            opened = app.workouts.observe(workoutId).first()?.toDraft()
            draft = opened
            phase = if (opened == null) EditorPhase.MISSING else EditorPhase.EDITING
        }
    }

    fun change(transform: (ActiveWorkout) -> ActiveWorkout) {
        if (phase == EditorPhase.EDITING) draft = draft?.let(transform)
    }

    fun add(exerciseId: String, kind: ExerciseKind) {
        viewModelScope.launch { addWithLastSets(exerciseId, kind) }
    }

    fun createAndAdd(exercise: NewExercise) {
        viewModelScope.launch {
            val created = app.inAppScope { app.exercises.createCustom(exercise) }
            addWithLastSets(created.id, created.kind)
        }
    }

    private suspend fun addWithLastSets(exerciseId: String, kind: ExerciseKind) {
        val sets = app.actions.prefilledSets(exerciseId, kind)
        val rest = kind.defaultRestSeconds(app.settings.settings.value.defaultRestSeconds)
        change { it.addExercise(exerciseId, sets, rest, Instant.now()) }
    }

    fun save() {
        val edited = draft ?: return
        if (!canSave) return
        phase = EditorPhase.BUSY
        viewModelScope.launch {
            val saved = catching { app.inAppScope { app.actions.saveSets(workoutId, edited) } }
                .onFailure { Log.w(LOG_TAG, "Saving an edited workout failed", it) }
            phase = when {
                saved.isSuccess -> EditorPhase.DONE
                app.workouts.observe(workoutId).first() == null -> EditorPhase.MISSING
                else -> EditorPhase.EDITING.also { failed = true }
            }
        }
    }

    fun close() {
        if (phase != EditorPhase.BUSY) phase = EditorPhase.DONE
    }

    fun failureShown() {
        failed = false
    }
}
