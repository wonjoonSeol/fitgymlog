package io.fitgymlog.app.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.fitgymlog.app.R
import io.fitgymlog.app.container
import io.fitgymlog.app.data.byId
import io.fitgymlog.app.ui.ConfirmDialog
import io.fitgymlog.app.ui.ReadableWidth
import io.fitgymlog.app.ui.exercise.ExercisePickerDialog
import io.fitgymlog.app.ui.routine.EditorPhase
import io.fitgymlog.app.ui.workout.ExerciseSection
import io.fitgymlog.app.ui.workout.SetEditor
import io.fitgymlog.app.ui.workout.SetEditorSaver
import io.fitgymlog.app.ui.workout.SetEditorSheet
import io.fitgymlog.app.workout.barInKg

/** Changes the sets and exercises of a finished workout, such as a treadmill run that was never ticked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutEditorScreen(workoutId: Long, onDone: () -> Unit, onOpenExercise: (String) -> Unit) {
    val app = LocalContext.current.container
    val editor = viewModel { WorkoutEditorViewModel(workoutId, app) }
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val exercises by app.exercises.exercises.collectAsStateWithLifecycle()
    val draft = editor.draft
    val phase = editor.phase
    var picking by rememberSaveable { mutableStateOf(false) }
    var setEditor by rememberSaveable(stateSaver = SetEditorSaver) { mutableStateOf<SetEditor?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val failedText = stringResource(R.string.workout_save_failed)
    val currentOnDone by rememberUpdatedState(onDone)

    LaunchedEffect(phase) {
        if (phase == EditorPhase.DONE) currentOnDone()
    }
    LaunchedEffect(editor.failed) {
        if (editor.failed) {
            snackbar.showSnackbar(failedText)
            editor.failureShown()
        }
    }

    fun leave() {
        if (editor.phase == EditorPhase.EDITING && editor.hasChanges) confirmDiscard = true else editor.close()
    }
    BackHandler(onBack = ::leave)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(stringResource(R.string.edit_workout), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = { TextButton(onClick = editor::save, enabled = editor.canSave) { Text(stringResource(R.string.save)) } },
            )
        },
    ) { padding ->
        if (draft == null) return@Scaffold
        ReadableWidth(Modifier.padding(padding)) { gutter ->
            LazyColumn(contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 24.dp)) {
                itemsIndexed(draft.exercises, key = { _, exercise -> exercise.key }) { index, exercise ->
                    ExerciseSection(
                        index = index,
                        exercise = exercise,
                        info = exercises.byId(exercise.exerciseId),
                        live = null,
                        isLast = index == draft.exercises.lastIndex,
                        unit = settings.unit,
                        barKg = settings.barInKg,
                        logRpe = settings.logRpe,
                        onChange = editor::change,
                        onEditSet = { setEditor = it },
                        onOpenExercise = { onOpenExercise(exercise.exerciseId) },
                    )
                }
                item {
                    OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.add_exercise))
                    }
                }
            }
        }
    }

    setEditor?.let { target ->
        val exercise = draft?.exercises?.getOrNull(target.ref.exerciseIndex)
        val set = exercise?.sets?.getOrNull(target.ref.setIndex)
        if (exercise == null || set == null) {
            LaunchedEffect(target) { setEditor = null }
        } else {
            key(target) {
                SetEditorSheet(
                    editor = target,
                    exercise = exercise,
                    set = set,
                    info = exercises.byId(exercise.exerciseId),
                    previous = emptyList(),
                    settings = settings,
                    updateSettings = app.settings::update,
                    onChange = editor::change,
                ) { setEditor = null }
            }
        }
    }

    if (picking) {
        ExercisePickerDialog(
            exercises = exercises,
            onPick = { id ->
                picking = false
                editor.add(id, exercises.byId(id).kind)
            },
            onCreate = { new ->
                picking = false
                editor.createAndAdd(new)
            },
            onDismiss = { picking = false },
        )
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.routine_discard_title),
            text = stringResource(R.string.workout_discard_changes_text),
            confirm = stringResource(R.string.discard),
            onConfirm = editor::close,
            onDismiss = { confirmDiscard = false },
        )
    }

    if (phase == EditorPhase.MISSING) {
        AlertDialog(
            onDismissRequest = editor::close,
            text = { Text(stringResource(R.string.workout_not_found)) },
            confirmButton = { TextButton(onClick = editor::close) { Text(stringResource(R.string.close)) } },
        )
    }
}
