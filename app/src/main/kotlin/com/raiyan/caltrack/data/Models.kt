package com.raiyan.caltrack.data

// ---------- Static content (bundled databases) ----------

enum class FoodCategory(val label: String, val emoji: String) {
    RICE_GRAINS("Rice & grains", "🍚"), BREAD("Breads", "🫓"), CURRY("Curries", "🍛"),
    LENTILS("Dal & lentils", "🥣"), FISH("Fish & seafood", "🐟"), MEAT("Meat & poultry", "🍗"),
    EGG_DAIRY("Eggs & dairy", "🥚"), VEG("Vegetables", "🥦"), FRUIT("Fruit", "🍎"),
    SNACK("Snacks & street food", "🥟"), SWEET("Sweets & desserts", "🍮"), DRINK("Drinks", "🥤"),
    FAST_FOOD("Fast food", "🍔"), BREAKFAST("Breakfast", "🍳"), NUTS_SEEDS("Nuts & seeds", "🥜")
}

/**
 * One food at one typical portion. Nutrition is for that portion.
 * tags: diet/allergen tags used by the planner's filters. Use only these:
 *  "vegetarian","vegan","beef","mutton","chicken","fish","seafood","pork","egg","dairy",
 *  "gluten","nuts","soy","spicy","fried","sweet","high_protein","high_fiber","low_cal",
 *  "low_fodmap" (recipes: no onion/garlic, small dal portions, low-FODMAP fruit, lactose-free; gentle for IBS),
 *  "core" (recipes only: the household's own staples and favourite dishes; the planner builds most of each week from them)
 * keywords: lower-case words matched against on-device photo labels and search (e.g. "rice","curry","noodle").
 */
data class Food(
    val id: String,
    val name: String,
    val category: FoodCategory,
    val portion: String,        // e.g. "1 plate (200 g)"
    val grams: Int,             // grams (or ml for drinks) in that portion
    val kcal: Int,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val fiber: Float,
    val priceBdt: Int,          // rough Dhaka price for that portion, home-cooked or shop
    val emoji: String,
    val tags: Set<String> = emptySet(),
    val keywords: List<String> = emptyList()
)

enum class MealType(val label: String, val emoji: String, val hour: Int) {
    BREAKFAST("Breakfast", "🌅", 8), LUNCH("Lunch", "☀️", 13), SNACK("Snack", "🍎", 17), DINNER("Dinner", "🌙", 20)
}

/** A grocery ingredient line for a recipe that serves `Recipe.serves` people. */
data class Ingredient(val name: String, val qty: Float, val unit: String, val priceBdt: Int, val aisle: String)

/** Aisle values to use: "Produce","Fish & meat","Dairy & eggs","Grains & dal","Spices & oil","Bakery","Other" */
data class Recipe(
    val id: String,
    val name: String,
    val emoji: String,
    val mealTypes: Set<MealType>,
    val serves: Int,            // ingredients are for this many servings
    val kcal: Int,              // per serving
    val protein: Float, val carbs: Float, val fat: Float, val fiber: Float, // per serving
    val minutes: Int,           // prep + cook
    val tags: Set<String>,      // same tag vocabulary as Food
    val ingredients: List<Ingredient>,
    val steps: List<String>
)

enum class ExerciseKind(val label: String) { CARDIO("Cardio"), STRENGTH("Strength"), CORE("Core"), MOBILITY("Mobility") }

/**
 * Stick-figure animation. Each frame is 22 floats = 11 joints (x,y) in a 100x100 box, y grows down,
 * ground at y=92. Joint order: 0 head, 1 neck, 2 left elbow, 3 left hand, 4 right elbow, 5 right hand,
 * 6 hip, 7 left knee, 8 left foot, 9 right knee, 10 right foot. Shoulders are at the neck; the
 * figure faces the viewer (left = viewer's left) unless the move is better shown side-on.
 * Frames loop; the player eases between consecutive frames over periodMs / frames.size each.
 */
class PoseAnim(val periodMs: Int, val frames: List<FloatArray>)

data class Exercise(
    val id: String,
    val name: String,
    val kind: ExerciseKind,
    val emoji: String,
    val met: Float,             // MET value; kcal/min = met * 3.5 * kg / 200
    val defaultSets: Int,
    val defaultReps: Int,       // 0 if timed
    val defaultSeconds: Int,    // 0 if reps-based
    val level: Int,             // 1 easy .. 3 hard
    val targets: List<String>,  // e.g. "legs","glutes","core"
    val cues: List<String>,     // 2-4 short form cues
    val anim: PoseAnim
)

/** A short evidence-based tip shown in the app's Learn cards. */
data class Tip(val id: String, val title: String, val body: String, val topic: String, val source: String)
