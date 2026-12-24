package com.raiyan.caltrack.data

/**
 * Bundled no-equipment home exercises. MET values follow the Compendium of Physical Activities
 * (calisthenics light 2.8 / moderate 3.8 / vigorous 8.0; stretching ~2.3; stair stepping ~5).
 * Pose frames: 11 joints (x,y) in a 100x100 box, ground y = 92 (see PoseAnim). Side-on moves face right.
 * Frames were authored with a small kinematics script so limb lengths stay constant across frames.
 */
object ExerciseDb {

    private fun f(vararg v: Float): FloatArray = v

    private fun ex(
        id: String, name: String, kind: ExerciseKind, emoji: String, met: Float,
        sets: Int, reps: Int, seconds: Int, level: Int, targets: List<String>, cues: List<String>,
        periodMs: Int, vararg frames: FloatArray
    ) = Exercise(id, name, kind, emoji, met, sets, reps, seconds, level, targets, cues, PoseAnim(periodMs, frames.toList()))

    private val part1 = listOf(
        ex("squat", "Bodyweight squat", ExerciseKind.STRENGTH, "🦵", 5.0f, 3, 12, 0, 1,
            listOf("legs", "glutes"),
            listOf("Feet shoulder-width, toes slightly out", "Sit hips back and down like into a chair", "Knees track over toes", "Drive up through your heels"),
            1800,
            f(46.0f, 18.5f, 46.0f, 24.5f, 47.9f, 38.4f, 50.7f, 51.1f, 47.0f, 38.5f, 48.8f, 51.3f, 46.0f, 52.5f, 50.0f, 72.1f, 48.0f, 92.0f, 48.6f, 72.3f, 45.0f, 92.0f),
            f(51.3f, 40.9f, 49.2f, 46.5f, 63.2f, 46.0f, 76.2f, 45.6f, 63.2f, 47.0f, 76.2f, 47.0f, 34.0f, 70.0f, 53.8f, 72.9f, 48.0f, 92.0f, 53.6f, 73.9f, 45.0f, 92.0f)
        ),
        ex("lunge", "Reverse lunge", ExerciseKind.STRENGTH, "🦿", 4.0f, 3, 10, 0, 2,
            listOf("legs", "glutes"),
            listOf("Step back and lower the back knee toward the floor", "Front knee stays over the ankle", "Keep your chest tall", "10 reps per leg"),
            2000,
            f(46.0f, 22.5f, 46.0f, 28.5f, 45.0f, 42.5f, 51.0f, 54.0f, 43.4f, 42.3f, 49.0f, 54.0f, 46.0f, 56.5f, 38.8f, 75.1f, 28.0f, 92.0f, 58.2f, 72.4f, 62.0f, 92.0f),
            f(48.0f, 36.0f, 48.0f, 42.0f, 48.0f, 56.0f, 53.0f, 68.0f, 46.3f, 55.9f, 51.0f, 68.0f, 48.0f, 70.0f, 47.0f, 90.0f, 27.1f, 92.1f, 67.8f, 72.9f, 62.0f, 92.0f)
        ),
        ex("glute_bridge", "Glute bridge", ExerciseKind.STRENGTH, "🍑", 3.5f, 3, 15, 0, 1,
            listOf("glutes", "hamstrings", "core"),
            listOf("Lie on your back, feet flat near your hips", "Squeeze glutes and lift hips", "Body forms a line from shoulders to knees", "Lower slowly"),
            2000,
            f(17.0f, 89.0f, 23.0f, 89.5f, 37.0f, 89.5f, 50.0f, 89.5f, 37.0f, 90.0f, 50.0f, 90.0f, 51.0f, 88.5f, 62.9f, 72.4f, 67.0f, 92.0f, 62.5f, 72.2f, 65.0f, 92.0f),
            f(18.6f, 86.9f, 24.2f, 89.0f, 38.2f, 87.5f, 51.2f, 87.1f, 38.2f, 88.0f, 51.2f, 87.5f, 50.0f, 78.0f, 69.1f, 72.1f, 67.0f, 92.0f, 69.2f, 72.4f, 65.0f, 92.0f)
        ),
        ex("push_up", "Push-up", ExerciseKind.STRENGTH, "💪", 3.8f, 3, 8, 0, 2,
            listOf("chest", "arms", "core"),
            listOf("Hands under shoulders, body straight", "Lower chest close to the floor", "Elbows about 45° from your body", "Push the floor away"),
            1800,
            f(83.5f, 62.6f, 78.0f, 65.0f, 78.0f, 79.0f, 78.0f, 92.0f, 77.0f, 79.0f, 76.0f, 91.9f, 52.3f, 76.1f, 34.1f, 84.3f, 15.6f, 92.0f, 33.8f, 83.7f, 15.3f, 91.3f),
            f(89.1f, 83.5f, 83.1f, 84.0f, 69.2f, 82.4f, 78.0f, 92.0f, 69.5f, 80.7f, 76.0f, 92.0f, 55.3f, 87.3f, 35.5f, 90.3f, 15.6f, 92.0f, 35.4f, 89.5f, 15.6f, 91.8f)
        ),
        ex("knee_push_up", "Knee push-up", ExerciseKind.STRENGTH, "🙌", 3.5f, 3, 10, 0, 1,
            listOf("chest", "arms"),
            listOf("Knees on a mat, hips in line with your body", "Lower chest between your hands", "Push back up smoothly"),
            1800,
            f(78.9f, 61.7f, 74.0f, 65.0f, 73.4f, 79.0f, 74.0f, 92.0f, 72.9f, 79.0f, 72.0f, 92.0f, 50.8f, 80.8f, 34.3f, 92.0f, 17.0f, 82.0f, 34.3f, 92.0f, 16.3f, 83.3f),
            f(87.6f, 83.5f, 81.6f, 84.0f, 68.1f, 80.4f, 74.0f, 92.0f, 68.3f, 79.5f, 72.0f, 92.0f, 54.0f, 88.7f, 34.3f, 92.0f, 17.9f, 80.5f, 34.3f, 92.0f, 17.1f, 81.7f)
        ),
        ex("plank", "Forearm plank", ExerciseKind.CORE, "⏱️", 3.8f, 3, 0, 30, 1,
            listOf("core", "shoulders"),
            listOf("Elbows under shoulders", "Squeeze glutes and brace your belly", "Don't let hips sag or pike", "Breathe steadily"),
            3000,
            f(83.9f, 76.8f, 78.0f, 78.0f, 78.0f, 92.0f, 91.0f, 92.0f, 78.0f, 92.0f, 91.0f, 91.5f, 50.6f, 83.8f, 31.1f, 87.9f, 11.5f, 92.0f, 31.0f, 87.7f, 11.4f, 91.6f),
            f(83.8f, 75.5f, 77.9f, 76.8f, 77.9f, 90.8f, 90.9f, 90.8f, 77.9f, 90.8f, 90.9f, 90.4f, 50.6f, 83.2f, 31.1f, 87.6f, 11.6f, 92.0f, 31.1f, 87.4f, 11.5f, 91.6f)
        ),
        ex("side_plank", "Side plank", ExerciseKind.CORE, "📐", 3.8f, 2, 0, 20, 2,
            listOf("obliques", "core", "shoulders"),
            listOf("Hand under shoulder, feet stacked", "Lift hips into a straight line", "Reach the top arm to the ceiling", "Do both sides"),
            2600,
            f(81.5f, 62.6f, 76.0f, 65.0f, 62.6f, 69.2f, 51.1f, 75.2f, 76.0f, 79.0f, 76.0f, 92.0f, 50.3f, 76.1f, 32.0f, 84.1f, 13.6f, 92.0f, 31.7f, 83.4f, 13.1f, 90.7f),
            f(81.5f, 62.6f, 76.0f, 65.0f, 76.0f, 51.0f, 76.0f, 38.0f, 76.0f, 79.0f, 76.0f, 92.0f, 50.3f, 76.1f, 32.0f, 84.1f, 13.6f, 92.0f, 31.7f, 83.4f, 13.1f, 90.7f)
        ),
        ex("mountain_climber", "Mountain climber", ExerciseKind.CARDIO, "⛰️", 8.0f, 3, 0, 30, 2,
            listOf("core", "cardio", "shoulders"),
            listOf("Start in a high plank", "Drive one knee toward your chest", "Switch legs quickly", "Keep hips level"),
            700,
            f(83.5f, 62.6f, 78.0f, 65.0f, 78.0f, 79.0f, 78.0f, 92.0f, 77.0f, 79.0f, 76.0f, 91.9f, 52.3f, 76.1f, 71.6f, 81.3f, 54.0f, 90.7f, 34.1f, 84.3f, 15.6f, 92.0f),
            f(83.5f, 62.6f, 78.0f, 65.0f, 78.0f, 79.0f, 78.0f, 92.0f, 77.0f, 79.0f, 76.0f, 91.9f, 52.3f, 76.1f, 34.1f, 84.3f, 15.6f, 92.0f, 71.6f, 81.3f, 54.0f, 90.7f)
        ),
        ex("jumping_jack", "Jumping jack", ExerciseKind.CARDIO, "⭐", 8.0f, 3, 0, 30, 1,
            listOf("cardio", "full body"),
            listOf("Jump feet wide as arms sweep overhead", "Jump back together", "Land softly on the balls of your feet", "Step it out for a low-impact version"),
            900,
            f(50.0f, 18.5f, 50.0f, 24.5f, 47.1f, 38.2f, 45.7f, 51.1f, 52.9f, 38.2f, 54.3f, 51.1f, 50.0f, 52.5f, 48.6f, 72.5f, 47.9f, 92.4f, 51.4f, 72.5f, 52.1f, 92.4f),
            f(50.0f, 20.5f, 50.0f, 26.5f, 41.0f, 15.8f, 37.6f, 3.2f, 59.0f, 15.8f, 62.4f, 3.2f, 50.0f, 54.5f, 41.9f, 72.8f, 34.4f, 91.3f, 58.1f, 72.8f, 65.6f, 91.3f)
        ),
        ex("high_knees", "High knees", ExerciseKind.CARDIO, "🏃", 8.0f, 3, 0, 30, 2,
            listOf("cardio", "legs", "core"),
            listOf("Run on the spot", "Bring knees up to hip height", "Pump your arms", "Stay light on your feet"),
            600,
            f(50.0f, 18.5f, 50.0f, 24.5f, 42.0f, 36.0f, 46.4f, 48.2f, 61.5f, 32.5f, 65.9f, 20.3f, 50.0f, 52.5f, 70.0f, 51.8f, 70.7f, 71.8f, 49.3f, 72.5f, 49.3f, 92.5f),
            f(50.0f, 18.5f, 50.0f, 24.5f, 61.5f, 32.5f, 65.9f, 20.3f, 42.0f, 36.0f, 46.4f, 48.2f, 50.0f, 52.5f, 49.3f, 72.5f, 49.3f, 92.5f, 70.0f, 51.8f, 70.7f, 71.8f)
        ),
        ex("burpee", "Burpee", ExerciseKind.CARDIO, "🔥", 8.0f, 3, 8, 0, 3,
            listOf("full body", "cardio"),
            listOf("Squat and place hands on the floor", "Jump or step feet back to a plank", "Return feet to hands", "Stand and jump with arms up"),
            2600,
            f(50.0f, 18.5f, 50.0f, 24.5f, 51.5f, 38.4f, 53.7f, 51.2f, 50.5f, 38.5f, 51.8f, 51.4f, 50.0f, 52.5f, 53.6f, 72.2f, 51.0f, 92.0f, 52.6f, 72.3f, 49.0f, 92.0f),
            f(74.3f, 60.3f, 69.7f, 64.2f, 70.9f, 78.1f, 71.9f, 91.1f, 69.9f, 78.2f, 70.0f, 91.2f, 46.0f, 79.0f, 65.5f, 74.4f, 56.0f, 92.0f, 65.7f, 75.8f, 54.0f, 92.0f),
            f(77.5f, 62.6f, 72.0f, 65.0f, 72.0f, 79.0f, 72.0f, 92.0f, 71.0f, 79.0f, 70.0f, 91.9f, 46.3f, 76.1f, 28.1f, 84.3f, 9.6f, 92.0f, 27.8f, 83.7f, 9.3f, 91.3f),
            f(50.0f, 16.0f, 50.0f, 22.0f, 59.9f, 12.1f, 65.4f, 0.3f, 60.6f, 12.8f, 66.9f, 1.4f, 50.0f, 50.0f, 49.0f, 70.0f, 50.0f, 89.9f, 51.0f, 70.0f, 50.0f, 89.9f)
        ),
        ex("wall_sit", "Wall sit", ExerciseKind.STRENGTH, "🧱", 2.8f, 3, 0, 30, 2,
            listOf("legs", "glutes"),
            listOf("Back flat against a wall", "Slide down until knees are about 90°", "Knees over ankles", "Hold and breathe"),
            3000,
            f(38.0f, 38.0f, 38.0f, 44.0f, 52.0f, 44.0f, 65.0f, 44.0f, 52.0f, 44.5f, 65.0f, 44.5f, 38.0f, 72.0f, 58.0f, 72.0f, 58.0f, 92.0f, 58.0f, 72.7f, 58.7f, 92.7f),
            f(38.0f, 38.0f, 38.0f, 44.0f, 51.9f, 42.3f, 64.8f, 40.7f, 51.9f, 42.8f, 64.8f, 41.2f, 38.0f, 72.0f, 58.0f, 72.0f, 58.0f, 92.0f, 58.0f, 72.7f, 58.7f, 92.7f)
        )
    )

    private val part2 = listOf(
        ex("superman", "Superman", ExerciseKind.STRENGTH, "🦸", 2.8f, 3, 12, 0, 1,
            listOf("lower back", "glutes"),
            listOf("Lie face down, arms forward", "Lift arms, chest and legs together", "Look at the floor to keep your neck long", "Pause 2 seconds, lower slowly"),
            2200,
            f(76.5f, 89.0f, 70.5f, 89.5f, 84.5f, 89.0f, 97.5f, 88.8f, 84.5f, 89.5f, 97.5f, 89.5f, 42.5f, 89.5f, 22.5f, 89.8f, 2.5f, 89.8f, 22.5f, 89.2f, 2.5f, 88.8f),
            f(75.1f, 80.2f, 69.7f, 82.7f, 82.6f, 77.5f, 95.0f, 73.5f, 82.8f, 77.9f, 95.3f, 74.4f, 42.5f, 89.5f, 23.1f, 84.7f, 3.3f, 81.9f, 22.9f, 85.3f, 3.1f, 82.9f)
        ),
        ex("bird_dog", "Bird dog", ExerciseKind.CORE, "🐦", 2.8f, 3, 10, 0, 1,
            listOf("core", "lower back", "glutes"),
            listOf("Hands under shoulders, knees under hips", "Reach one arm forward and the opposite leg back", "Keep hips square to the floor", "Alternate sides"),
            3600,
            f(76.9f, 63.7f, 71.0f, 64.7f, 70.5f, 78.7f, 70.0f, 91.7f, 69.5f, 78.6f, 68.0f, 91.6f, 44.0f, 72.0f, 44.0f, 92.0f, 24.0f, 92.0f, 42.0f, 91.9f, 22.0f, 92.0f),
            f(76.9f, 63.7f, 71.0f, 64.7f, 85.0f, 63.3f, 97.9f, 62.4f, 69.5f, 78.6f, 68.0f, 91.6f, 44.0f, 72.0f, 44.0f, 92.0f, 24.0f, 92.0f, 24.0f, 72.0f, 4.0f, 72.0f),
            f(76.9f, 63.7f, 71.0f, 64.7f, 70.5f, 78.7f, 70.0f, 91.7f, 69.5f, 78.6f, 68.0f, 91.6f, 44.0f, 72.0f, 44.0f, 92.0f, 24.0f, 92.0f, 42.0f, 91.9f, 22.0f, 92.0f),
            f(76.9f, 63.7f, 71.0f, 64.7f, 70.5f, 78.7f, 70.0f, 91.7f, 85.0f, 63.3f, 97.9f, 62.4f, 44.0f, 72.0f, 24.0f, 72.0f, 4.0f, 72.0f, 42.0f, 91.9f, 22.0f, 92.0f)
        ),
        ex("dead_bug", "Dead bug", ExerciseKind.CORE, "🐞", 2.8f, 3, 10, 0, 1,
            listOf("core"),
            listOf("Lie on your back, arms up, knees at 90°", "Press your lower back into the floor", "Lower the opposite arm and leg slowly", "Alternate sides"),
            3600,
            f(22.0f, 89.0f, 28.0f, 89.5f, 28.0f, 75.5f, 28.0f, 62.5f, 28.5f, 75.5f, 28.9f, 62.5f, 56.0f, 89.0f, 56.0f, 69.0f, 76.0f, 69.0f, 56.7f, 69.0f, 76.7f, 69.0f),
            f(22.0f, 89.0f, 28.0f, 89.5f, 14.1f, 87.6f, 1.3f, 85.3f, 28.5f, 75.5f, 28.9f, 62.5f, 56.0f, 89.0f, 56.0f, 69.0f, 76.0f, 69.0f, 76.0f, 87.6f, 95.9f, 86.6f),
            f(22.0f, 89.0f, 28.0f, 89.5f, 28.0f, 75.5f, 28.0f, 62.5f, 28.5f, 75.5f, 28.9f, 62.5f, 56.0f, 89.0f, 56.0f, 69.0f, 76.0f, 69.0f, 56.7f, 69.0f, 76.7f, 69.0f),
            f(22.0f, 89.0f, 28.0f, 89.5f, 28.0f, 75.5f, 28.0f, 62.5f, 14.1f, 87.6f, 1.3f, 85.3f, 56.0f, 89.0f, 76.0f, 87.6f, 95.9f, 86.6f, 56.7f, 69.0f, 76.7f, 69.0f)
        ),
        ex("calf_raise", "Calf raise", ExerciseKind.STRENGTH, "🦶", 2.8f, 3, 15, 0, 1,
            listOf("calves"),
            listOf("Stand tall, hold a wall for balance", "Rise onto the balls of your feet", "Pause at the top", "Lower slowly"),
            1400,
            f(50.0f, 18.5f, 50.0f, 24.5f, 50.5f, 38.5f, 54.0f, 51.0f, 48.7f, 38.4f, 52.0f, 51.0f, 50.0f, 52.5f, 53.6f, 72.2f, 51.0f, 92.0f, 52.6f, 72.3f, 49.0f, 92.0f),
            f(50.5f, 14.5f, 50.5f, 20.5f, 51.0f, 34.5f, 54.5f, 47.0f, 49.2f, 34.4f, 52.5f, 47.0f, 50.5f, 48.5f, 51.5f, 68.5f, 52.5f, 88.5f, 50.5f, 68.5f, 50.5f, 88.5f)
        ),
        ex("march_in_place", "Brisk march in place", ExerciseKind.CARDIO, "🚶", 3.5f, 1, 0, 600, 1,
            listOf("cardio", "legs"),
            listOf("March briskly on the spot", "Swing your arms", "Lift knees to a comfortable height", "Great between meals or during TV ads"),
            1000,
            f(50.0f, 19.0f, 50.0f, 25.0f, 44.1f, 37.7f, 43.0f, 50.6f, 57.0f, 37.1f, 69.6f, 40.5f, 50.0f, 53.0f, 64.1f, 67.1f, 62.4f, 87.1f, 49.0f, 73.0f, 49.0f, 93.0f),
            f(50.0f, 19.0f, 50.0f, 25.0f, 57.0f, 37.1f, 69.6f, 40.5f, 44.1f, 37.7f, 43.0f, 50.6f, 50.0f, 53.0f, 49.0f, 73.0f, 49.0f, 93.0f, 64.1f, 67.1f, 62.4f, 87.1f)
        ),
        ex("step_up", "Stair step-up", ExerciseKind.STRENGTH, "🪜", 5.0f, 3, 12, 0, 2,
            listOf("legs", "glutes", "cardio"),
            listOf("Use the bottom stair, hold the rail", "Step up with the whole foot", "Drive through the top heel to stand tall", "Step down with control, switch legs"),
            2000,
            f(50.3f, 20.3f, 49.9f, 26.3f, 47.5f, 40.1f, 47.5f, 53.1f, 53.5f, 39.8f, 59.0f, 51.6f, 46.0f, 54.0f, 51.2f, 73.3f, 44.0f, 92.0f, 65.6f, 58.1f, 64.0f, 78.0f),
            f(62.0f, 5.0f, 62.0f, 11.0f, 64.4f, 24.8f, 67.8f, 37.3f, 59.1f, 24.7f, 57.7f, 37.6f, 62.0f, 39.0f, 65.3f, 58.7f, 60.0f, 78.0f, 67.3f, 58.3f, 64.0f, 78.0f)
        ),
        ex("cat_cow", "Cat-cow", ExerciseKind.MOBILITY, "🐈", 2.5f, 1, 10, 0, 1,
            listOf("spine", "back"),
            listOf("Start on hands and knees", "Breathe in: drop the belly, look up", "Breathe out: round the back, tuck the chin", "Move slowly with your breath"),
            4000,
            f(74.4f, 61.0f, 71.4f, 66.2f, 66.7f, 79.4f, 70.0f, 92.0f, 66.0f, 79.2f, 68.0f, 92.0f, 44.0f, 72.2f, 44.0f, 92.2f, 24.0f, 92.0f, 42.0f, 92.1f, 22.0f, 92.0f),
            f(74.8f, 67.8f, 70.9f, 63.2f, 70.5f, 77.2f, 70.1f, 90.2f, 69.5f, 77.2f, 68.2f, 90.1f, 44.0f, 71.0f, 44.0f, 91.0f, 24.0f, 92.0f, 42.0f, 90.9f, 22.0f, 92.0f)
        ),
        ex("hamstring_stretch", "Seated hamstring stretch", ExerciseKind.MOBILITY, "🧘", 2.3f, 2, 0, 30, 1,
            listOf("hamstrings", "lower back"),
            listOf("Sit with legs straight", "Hinge forward from the hips", "Reach toward your toes, no bouncing", "Hold and breathe"),
            4000,
            f(26.0f, 56.0f, 26.0f, 62.0f, 40.0f, 62.0f, 53.0f, 62.0f, 40.0f, 62.5f, 53.0f, 62.5f, 26.0f, 90.0f, 46.0f, 90.0f, 66.0f, 90.0f, 46.0f, 90.0f, 66.0f, 90.3f),
            f(55.3f, 72.9f, 49.7f, 75.2f, 63.7f, 75.2f, 66.0f, 88.0f, 63.7f, 75.5f, 64.0f, 88.5f, 26.0f, 90.0f, 46.0f, 90.0f, 66.0f, 90.0f, 46.0f, 90.0f, 66.0f, 90.3f)
        ),
        ex("hip_flexor_stretch", "Kneeling hip flexor stretch", ExerciseKind.MOBILITY, "🧎", 2.3f, 2, 0, 30, 1,
            listOf("hip flexors", "quads"),
            listOf("Kneel on one knee, other foot in front", "Tuck your pelvis and shift hips forward", "Reach arms overhead", "Switch sides; great after long sitting"),
            4000,
            f(47.0f, 38.0f, 47.0f, 44.0f, 48.0f, 30.0f, 48.4f, 17.0f, 48.9f, 30.1f, 49.9f, 17.2f, 47.0f, 72.0f, 39.6f, 90.6f, 19.6f, 90.6f, 67.0f, 72.0f, 66.0f, 92.0f),
            f(47.7f, 40.8f, 48.1f, 46.8f, 46.6f, 32.8f, 44.4f, 20.0f, 47.6f, 32.8f, 46.3f, 19.9f, 52.0f, 74.5f, 40.1f, 90.6f, 20.1f, 90.6f, 71.9f, 72.9f, 66.0f, 92.0f)
        ),
        ex("childs_pose", "Child's pose", ExerciseKind.MOBILITY, "🙇", 2.3f, 1, 0, 60, 1,
            listOf("back", "hips", "shoulders"),
            listOf("Kneel and sit hips back to heels", "Walk hands forward and rest your forehead down", "Breathe slowly into your back"),
            4500,
            f(77.1f, 64.4f, 71.2f, 65.4f, 69.9f, 79.4f, 73.0f, 92.0f, 68.7f, 79.2f, 71.0f, 92.0f, 44.0f, 72.0f, 44.0f, 92.0f, 24.0f, 92.0f, 42.0f, 91.9f, 22.0f, 92.0f),
            f(60.7f, 89.5f, 54.7f, 88.9f, 68.7f, 88.4f, 81.7f, 88.0f, 68.7f, 88.7f, 81.7f, 88.4f, 27.0f, 85.0f, 46.1f, 91.0f, 26.1f, 91.0f, 45.9f, 91.7f, 25.9f, 91.7f)
        ),
        ex("crunch", "Crunch", ExerciseKind.CORE, "🔄", 3.8f, 3, 15, 0, 1,
            listOf("abs"),
            listOf("Lie with knees bent, feet flat", "Curl shoulders off the floor, reaching to knees", "Keep your neck relaxed", "Lower slowly"),
            1800,
            f(22.0f, 89.0f, 28.0f, 89.5f, 26.3f, 75.6f, 37.0f, 83.0f, 26.0f, 75.6f, 36.0f, 84.0f, 56.0f, 89.0f, 68.6f, 73.4f, 76.0f, 92.0f, 67.9f, 72.9f, 74.0f, 92.0f),
            f(26.4f, 72.4f, 31.3f, 75.9f, 45.1f, 73.4f, 57.9f, 71.2f, 45.1f, 73.9f, 58.0f, 72.1f, 56.0f, 89.0f, 68.6f, 73.4f, 76.0f, 92.0f, 67.9f, 72.9f, 74.0f, 92.0f)
        ),
        ex("arm_circles", "Arm circles", ExerciseKind.MOBILITY, "🌀", 2.8f, 2, 0, 30, 1,
            listOf("shoulders"),
            listOf("Arms straight out to the sides", "Make small controlled circles", "Reverse direction halfway"),
            1200,
            f(50.0f, 18.5f, 50.0f, 24.5f, 36.1f, 26.4f, 23.5f, 29.6f, 63.9f, 26.4f, 76.5f, 29.6f, 50.0f, 52.5f, 48.6f, 72.5f, 47.9f, 92.4f, 51.4f, 72.5f, 52.1f, 92.4f),
            f(50.0f, 18.5f, 50.0f, 24.5f, 36.0f, 24.5f, 23.0f, 24.5f, 64.0f, 24.5f, 77.0f, 24.5f, 50.0f, 52.5f, 48.6f, 72.5f, 47.9f, 92.4f, 51.4f, 72.5f, 52.1f, 92.4f),
            f(50.0f, 18.5f, 50.0f, 24.5f, 36.1f, 22.6f, 23.5f, 19.4f, 63.9f, 22.6f, 76.5f, 19.4f, 50.0f, 52.5f, 48.6f, 72.5f, 47.9f, 92.4f, 51.4f, 72.5f, 52.1f, 92.4f),
            f(50.0f, 18.5f, 50.0f, 24.5f, 36.0f, 24.5f, 23.0f, 24.5f, 64.0f, 24.5f, 77.0f, 24.5f, 50.0f, 52.5f, 48.6f, 72.5f, 47.9f, 92.4f, 51.4f, 72.5f, 52.1f, 92.4f)
        )
    )

    val exercises: List<Exercise> = part1 + part2

    private val index: Map<String, Exercise> by lazy { exercises.associateBy { it.id } }

    fun byId(id: String): Exercise? = index[id]
}
