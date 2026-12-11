package io.fitgymlog.app.workout

import io.fitgymlog.app.model.Workout
import io.fitgymlog.app.model.WorkoutExercise
import io.fitgymlog.app.model.WorkoutSet
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class EditWorkoutTest {
    private val start = Instant.parse("2026-12-10T18:00:00Z")

    private fun at(minutes: Long): Instant = start.plusSeconds(minutes * 60)

    private val now = at(600)

    private val hourOnTreadmill = listOf(WorkoutSet(durationSeconds = 60 * 60))

    private val autoSaved = Workout(
        uuid = "w-1",
        title = "Day A",
        startedAt = at(0),
        endedAt = at(90),
        exercises = listOf(
            WorkoutExercise(
                key = 1,
                exerciseId = "squat_barbell",
                restSeconds = 120,
                sets = listOf(WorkoutSet(weightKg = 60.0, reps = 5, completedAt = at(70)), WorkoutSet(weightKg = 60.0, reps = 5, completedAt = at(90))),
            ),
        ),
    )

    private fun Workout.edited(change: (ActiveWorkout) -> ActiveWorkout): Workout = withSetsOf(change(toDraft()), now)

    private fun Workout.ticks(): List<List<Instant?>> = exercises.map { exercise -> exercise.sets.map { it.completedAt } }

    @Test
    fun `an hour on the treadmill added last comes after the lifts and moves the end`() {
        val edited = autoSaved.edited { it.addExercise("treadmill", hourOnTreadmill, restSeconds = 0, now = now) }

        assertEquals(listOf(listOf(at(70), at(90)), listOf(at(150))), edited.ticks())
        assertEquals(at(150), edited.endedAt)
    }

    @Test
    fun `cardio moved above the lifts is taken as done before them, inside the same times`() {
        val edited = autoSaved.edited { it.addExercise("treadmill", hourOnTreadmill, restSeconds = 0, now = now).moveExercise(1, 0) }

        assertEquals(listOf(listOf(at(60)), listOf(at(70), at(90))), edited.ticks())
        assertEquals(at(90), edited.endedAt)
    }

    @Test
    fun `an added set never ends in the future`() {
        val draft = autoSaved.toDraft().addExercise("treadmill", hourOnTreadmill, restSeconds = 0, now = at(100))

        assertEquals(at(100), autoSaved.withSetsOf(draft, at(100)).endedAt)
    }

    @Test
    fun `changed and removed sets leave the other set times and the end alone`() {
        val edited = autoSaved.edited { it.setRepsFromHere(SetRef(0, 0), 4).removeSet(SetRef(0, 1)) }

        assertEquals(listOf(WorkoutSet(weightKg = 60.0, reps = 4, targetReps = 5, completedAt = at(70))), edited.exercises.single().sets)
        assertEquals(at(90), edited.endedAt)
    }

    @Test
    fun `added sets left blank and exercises with no sets left are dropped`() {
        val edited = autoSaved.edited {
            it.addExercise("bench_press_barbell", listOf(WorkoutSet(weightKg = 40.0, reps = 5), WorkoutSet(weightKg = 40.0)), restSeconds = 120, now = now)
                .addExercise("treadmill", listOf(WorkoutSet()), restSeconds = 0, now = now)
                .removeSet(SetRef(0, 1))
                .removeSet(SetRef(0, 0))
        }

        assertEquals(listOf("bench_press_barbell" to 1), edited.exercises.map { it.exerciseId to it.sets.size })
    }

    @Test
    fun `an imported workout keeps every set and stays without set times`() {
        val imported = autoSaved.copy(exercises = autoSaved.exercises.map { exercise -> exercise.copy(sets = exercise.sets.map { it.copy(completedAt = null) } + WorkoutSet()) })

        val edited = imported.edited { it.setRepsFromHere(SetRef(0, 0), 4).addExercise("treadmill", hourOnTreadmill, restSeconds = 0, now = now) }

        assertEquals(listOf(listOf(4, 5, null), listOf(null)), edited.exercises.map { exercise -> exercise.sets.map { it.reps } })
        assertEquals(listOf(listOf(null, null, null), listOf(null)), edited.ticks())
        assertEquals(at(90), edited.endedAt)
    }
}
