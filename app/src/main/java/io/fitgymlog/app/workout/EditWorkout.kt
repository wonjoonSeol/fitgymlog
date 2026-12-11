package io.fitgymlog.app.workout

import io.fitgymlog.app.model.Workout
import io.fitgymlog.app.model.WorkoutExercise
import io.fitgymlog.app.model.WorkoutSet
import java.time.Instant

/** The sets a finished workout already has count as done, so the ones added to the draft stand apart as open. */
fun Workout.toDraft(): ActiveWorkout = ActiveWorkout(
    copy(exercises = exercises.map { exercise -> exercise.copy(sets = exercise.sets.map { it.copy(completedAt = it.completedAt ?: endedAt ?: startedAt) }) }),
)

/** What saving the draft keeps: an added set left blank is dropped, and so is an exercise with no sets left. */
fun ActiveWorkout.loggedExercises(): List<WorkoutExercise> = exercises
    .map { exercise -> exercise.copy(sets = exercise.sets.filter { it.isCompleted || !it.isBlank }) }
    .filter { it.sets.isNotEmpty() }

private val WorkoutSet.isBlank: Boolean get() = reps == null && durationSeconds == null && distanceMeters == null

/**
 * An added set is taken as done right after the sets listed before it, a timed one once its time has passed, so an hour on
 * the treadmill added last moves the end. Imported workouts have no set times, and stay without them.
 */
fun Workout.withSetsOf(draft: ActiveWorkout, now: Instant): Workout {
    val logged = draft.loggedExercises()
    if (timeBounds().earliestEnd == null) {
        return copy(exercises = logged.map { exercise -> exercise.copy(sets = exercise.sets.map { it.copy(completedAt = null) }) })
    }
    var latest = startedAt
    val timed = logged.map { exercise ->
        exercise.copy(
            sets = exercise.sets.map { set ->
                val completedAt = set.completedAt ?: minOf(latest.plusSeconds(set.durationSeconds?.toLong() ?: 0), now)
                latest = maxOf(latest, completedAt)
                set.copy(completedAt = completedAt)
            },
        )
    }
    return copy(exercises = timed, endedAt = maxOf(endedAt ?: latest, latest))
}
