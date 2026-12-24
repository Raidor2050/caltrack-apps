package com.raiyan.caltrack.data

import com.raiyan.caltrack.data.MealType.*

/**
 * Bundled healthy-leaning recipes, Bangladeshi-first, sized for a calorie deficit.
 * Every recipe serves 2; ingredient quantities and BDT prices (rough 2026 Dhaka bazaar prices) are for both servings.
 * Nutrition values are per serving.
 */
object RecipeDb {

    private const val PRODUCE = "Produce"
    private const val MEAT = "Fish & meat"
    private const val DAIRY = "Dairy & eggs"
    private const val GRAINS = "Grains & dal"
    private const val SPICE = "Spices & oil"
    private const val BAKERY = "Bakery"
    private const val OTHER = "Other"

    private fun i(name: String, qty: Double, unit: String, price: Int, aisle: String) =
        Ingredient(name, qty.toFloat(), unit, price, aisle)

    private fun r(
        id: String, name: String, emoji: String, meals: Set<MealType>,
        kcal: Int, p: Double, c: Double, fat: Double, fib: Double, minutes: Int, tags: String,
        ingredients: List<Ingredient>, steps: List<String>
    ) = Recipe(
        id = id, name = name, emoji = emoji, mealTypes = meals, serves = 2,
        kcal = kcal, protein = p.toFloat(), carbs = c.toFloat(), fat = fat.toFloat(), fiber = fib.toFloat(),
        minutes = minutes, tags = tags.split(' ').filter { it.isNotBlank() }.toSet(),
        ingredients = ingredients, steps = steps
    )

    // Shared spice line so recipes stay short.
    private fun basicSpices(price: Int = 8) = i("Turmeric, chilli & cumin powder", 2.0, "tsp", price, SPICE)
    private fun mustardOil(ml: Double, price: Int) = i("Mustard oil", ml, "ml", price, SPICE)
    private fun soyOil(ml: Double, price: Int) = i("Soybean oil", ml, "ml", price, SPICE)

    private val part1 = listOf(
        r("masoor_brown_rice", "Masoor dal, brown rice & salad", "🍚", setOf(LUNCH, DINNER), 515, 19.5, 92.0, 7.5, 10.0, 40,
            "vegan vegetarian high_fiber",
            listOf(
                i("Brown rice", 150.0, "g", 18, GRAINS), i("Masoor dal", 100.0, "g", 14, GRAINS),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Garlic", 4.0, "clove", 3, PRODUCE),
                i("Cucumber", 1.0, "pc", 12, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                basicSpices(), mustardOil(10.0, 3)
            ),
            listOf(
                "Rinse brown rice and cook in 2.5x water for 30 min.",
                "Boil dal with turmeric and salt until soft, about 15 min.",
                "Fry sliced onion and garlic in the oil, pour over the dal.",
                "Dice cucumber and tomato with lemon and salt for a side salad."
            )),
        r("grilled_rui_veg", "Grilled rui with lemon & sautéed veg", "🐟", setOf(LUNCH, DINNER), 240, 28.0, 11.0, 9.0, 4.0, 30,
            "fish high_protein low_cal",
            listOf(
                i("Rui fish fillet", 300.0, "g", 115, MEAT), i("Lemon", 1.0, "pc", 5, PRODUCE),
                i("Mixed veg (beans, carrot, capsicum)", 400.0, "g", 60, PRODUCE), i("Garlic", 3.0, "clove", 2, PRODUCE),
                basicSpices(), mustardOil(10.0, 3)
            ),
            listOf(
                "Rub fish with turmeric, chilli, salt and lemon; rest 10 min.",
                "Grill or pan-sear with a few drops of oil, 4 min per side.",
                "Stir-fry the veg with garlic in the remaining oil for 5 min.",
                "Serve hot with extra lemon."
            )),
        r("light_chicken_bhuna", "Lighter chicken bhuna", "🍗", setOf(LUNCH, DINNER), 265, 32.0, 9.0, 11.0, 2.0, 45,
            "chicken spicy high_protein",
            listOf(
                i("Chicken, skinless curry cut", 400.0, "g", 95, MEAT), i("Onion", 2.0, "pc", 10, PRODUCE),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE),
                basicSpices(10), soyOil(15.0, 3)
            ),
            listOf(
                "Brown sliced onion in the oil on low heat.",
                "Add ginger-garlic, spices and a splash of water; cook 3 min.",
                "Add chicken and tomato, cover and cook 20 min.",
                "Uncover and bhuna on high until the masala clings to the chicken."
            )),
        r("egg_bhurji_ruti", "Egg bhurji with 2 atta ruti", "🍳", setOf(BREAKFAST), 430, 20.5, 48.0, 17.0, 7.0, 20,
            "vegetarian egg gluten",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Atta (whole-wheat flour)", 160.0, "g", 10, GRAINS),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                i("Green chilli & coriander", 1.0, "bunch", 5, PRODUCE), soyOil(10.0, 2)
            ),
            listOf(
                "Knead atta with water and a pinch of salt; roll 4 thin ruti.",
                "Cook ruti on a dry tawa until puffed.",
                "Soften onion, chilli and tomato in the oil, add beaten eggs.",
                "Stir gently until just set; top with coriander."
            )),
        r("oats_khichuri", "Oats & moong dal khichuri", "🥣", setOf(BREAKFAST, LUNCH, DINNER), 325, 13.5, 52.0, 7.5, 10.0, 25,
            "vegan vegetarian high_fiber gluten",
            listOf(
                i("Rolled oats", 80.0, "g", 60, GRAINS), i("Moong dal", 60.0, "g", 9, GRAINS),
                i("Mixed veg (carrot, peas, beans)", 200.0, "g", 30, PRODUCE), i("Onion", 1.0, "pc", 5, PRODUCE),
                basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Dry-roast moong dal until fragrant, then rinse.",
                "Fry onion and spices in the oil, add veg and dal with 3 cups water.",
                "Simmer 12 min, add oats and cook 5 min more until creamy.",
                "Adjust salt and serve with a squeeze of lemon."
            )),
        r("chickpea_chaat", "Chickpea chaat", "🥗", setOf(SNACK, LUNCH), 280, 14.0, 46.0, 4.0, 12.0, 15,
            "vegan vegetarian high_fiber spicy",
            listOf(
                i("Chickpeas (dry, soaked overnight)", 120.0, "g", 14, GRAINS), i("Onion", 1.0, "pc", 5, PRODUCE),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Cucumber", 1.0, "pc", 12, PRODUCE),
                i("Lemon", 1.0, "pc", 5, PRODUCE), i("Chaat masala & tamarind", 1.0, "tbsp", 10, SPICE)
            ),
            listOf(
                "Boil soaked chickpeas until tender (or pressure-cook 3 whistles).",
                "Dice onion, tomato and cucumber finely.",
                "Toss everything with lemon, chaat masala, tamarind and salt."
            )),
        r("lal_shak_garlic", "Garlic lal shak bhaji", "🥬", setOf(LUNCH, DINNER), 95, 3.5, 6.0, 7.0, 3.0, 15,
            "vegan vegetarian low_cal high_fiber",
            listOf(
                i("Lal shak", 1.0, "bunch", 25, PRODUCE), i("Garlic", 5.0, "clove", 3, PRODUCE),
                i("Dried red chilli", 2.0, "pc", 2, SPICE), mustardOil(15.0, 4)
            ),
            listOf(
                "Wash and chop the shak, discarding thick stems.",
                "Fry sliced garlic and red chilli in the oil.",
                "Add shak and salt; stir-fry on high until wilted, 5 min."
            )),
        r("fish_veg_curry", "Fish curry with lots of veg", "🐟", setOf(LUNCH, DINNER), 270, 23.0, 20.0, 10.5, 4.0, 35,
            "fish spicy high_protein",
            listOf(
                i("Rui or tilapia pieces", 250.0, "g", 90, MEAT), i("Lau (bottle gourd)", 300.0, "g", 25, PRODUCE),
                i("Potato", 1.0, "pc", 5, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                i("Green chilli & coriander", 1.0, "bunch", 5, PRODUCE), basicSpices(), mustardOil(15.0, 4)
            ),
            listOf(
                "Rub fish with turmeric and salt; sear lightly and set aside.",
                "In the same pan cook spices with tomato into a paste.",
                "Add diced lau and potato with 1.5 cups water; simmer 12 min.",
                "Slide in the fish and chillies; simmer 5 min and finish with coriander."
            )),
        r("lentil_veg_soup", "Red lentil & pumpkin soup", "🍲", setOf(LUNCH, DINNER), 250, 13.5, 38.0, 5.0, 8.0, 30,
            "vegan vegetarian low_cal high_fiber",
            listOf(
                i("Masoor dal", 100.0, "g", 14, GRAINS), i("Mishti kumra (pumpkin)", 200.0, "g", 15, PRODUCE),
                i("Carrot", 1.0, "pc", 6, PRODUCE), i("Onion", 1.0, "pc", 5, PRODUCE),
                i("Garlic & ginger", 1.0, "tbsp", 5, PRODUCE), basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Soften onion, garlic and ginger in the oil.",
                "Add diced pumpkin, carrot, dal and 4 cups water.",
                "Simmer 20 min until everything is soft.",
                "Blend smooth, season with cumin, pepper and lemon."
            )),
        r("doi_fruit_bowl", "Doi fruit bowl with chia", "🥣", setOf(BREAKFAST, SNACK), 220, 7.5, 33.0, 7.0, 4.5, 5,
            "vegetarian dairy",
            listOf(
                i("Tok doi (plain yogurt)", 300.0, "g", 75, DAIRY), i("Banana", 1.0, "pc", 10, PRODUCE),
                i("Papaya", 200.0, "g", 15, PRODUCE), i("Chia seeds", 12.0, "g", 15, OTHER)
            ),
            listOf(
                "Spoon yogurt into two bowls.",
                "Top with sliced banana and diced papaya.",
                "Sprinkle chia seeds; rest 5 min so they soften."
            ))
    )

    private val part2 = listOf(
        r("overnight_oats", "Peanut butter overnight oats", "🥜", setOf(BREAKFAST), 350, 14.0, 50.0, 10.5, 6.0, 5,
            "vegetarian dairy gluten nuts",
            listOf(
                i("Rolled oats", 80.0, "g", 60, GRAINS), i("Low-fat milk", 300.0, "ml", 35, DAIRY),
                i("Banana", 1.0, "pc", 10, PRODUCE), i("Peanut butter", 2.0, "tbsp", 40, OTHER)
            ),
            listOf(
                "Mix oats and milk in two jars.",
                "Stir in peanut butter; refrigerate overnight.",
                "Top with sliced banana in the morning."
            )),
        r("grilled_chicken_salad", "Grilled chicken salad, yogurt dressing", "🥗", setOf(LUNCH, DINNER), 265, 35.0, 11.0, 9.5, 3.0, 25,
            "chicken dairy high_protein low_cal",
            listOf(
                i("Chicken breast, boneless", 300.0, "g", 120, MEAT), i("Lettuce or cabbage", 200.0, "g", 30, PRODUCE),
                i("Cucumber", 1.0, "pc", 12, PRODUCE), i("Tomato", 2.0, "pc", 16, PRODUCE),
                i("Tok doi (plain yogurt)", 60.0, "g", 15, DAIRY), i("Lemon", 1.0, "pc", 5, PRODUCE),
                soyOil(10.0, 2)
            ),
            listOf(
                "Season chicken with salt, pepper and chilli; pan-grill 6 min per side.",
                "Rest 5 min, then slice.",
                "Whisk yogurt with lemon, salt and a pinch of cumin.",
                "Toss the chopped veg, top with chicken and drizzle dressing."
            )),
        r("chicken_tikka_home", "Pan chicken tikka with mint doi", "🍢", setOf(LUNCH, DINNER, SNACK), 315, 48.0, 8.0, 10.5, 1.5, 40,
            "chicken dairy high_protein",
            listOf(
                i("Chicken breast, boneless", 400.0, "g", 160, MEAT), i("Tok doi (plain yogurt)", 100.0, "g", 25, DAIRY),
                i("Onion & capsicum", 100.0, "g", 20, PRODUCE), i("Mint leaves", 1.0, "bunch", 10, PRODUCE),
                i("Tikka masala / ginger-garlic", 1.0, "tbsp", 12, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Cube chicken; marinate in half the yogurt, masala and salt for 30 min.",
                "Thread with onion and capsicum, or lay flat in a pan.",
                "Cook on high with the oil, turning, until charred and cooked through.",
                "Blend remaining yogurt with mint for the dip."
            )),
        r("egg_fried_brown_rice", "Egg fried brown rice", "🍚", setOf(LUNCH, DINNER), 440, 16.0, 55.0, 17.0, 5.0, 25,
            "vegetarian egg soy",
            listOf(
                i("Brown rice", 120.0, "g", 15, GRAINS), i("Eggs", 3.0, "pc", 42, DAIRY),
                i("Mixed veg (carrot, peas, beans)", 200.0, "g", 30, PRODUCE), i("Spring onion", 1.0, "bunch", 10, PRODUCE),
                i("Soy sauce", 1.0, "tbsp", 6, SPICE), soyOil(15.0, 3)
            ),
            listOf(
                "Cook rice a day ahead or cool it fully.",
                "Scramble eggs in a little oil; set aside.",
                "Stir-fry veg on high, add rice and soy sauce.",
                "Fold in eggs and spring onion."
            )),
        r("bhapa_rui", "Bhapa rui (steamed mustard fish)", "🐟", setOf(LUNCH, DINNER), 238, 27.5, 4.0, 12.5, 1.0, 30,
            "fish dairy high_protein low_cal spicy",
            listOf(
                i("Rui fish pieces", 300.0, "g", 115, MEAT), i("Mustard seeds", 16.0, "g", 5, SPICE),
                i("Tok doi (plain yogurt)", 40.0, "g", 10, DAIRY), i("Green chilli", 4.0, "pc", 3, PRODUCE),
                mustardOil(10.0, 3), basicSpices(5)
            ),
            listOf(
                "Grind mustard seeds with chilli, salt and a little water.",
                "Mix paste with yogurt, turmeric and oil; coat the fish.",
                "Steam in a covered steel box over boiling water for 15 min."
            )),
        r("palong_paneer", "Palong shak paneer", "🧀", setOf(LUNCH, DINNER), 295, 18.0, 12.0, 19.5, 4.0, 30,
            "vegetarian dairy",
            listOf(
                i("Paneer", 150.0, "g", 120, DAIRY), i("Palong shak (spinach)", 2.0, "bunch", 40, PRODUCE),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                i("Garlic & ginger", 1.0, "tbsp", 5, PRODUCE), basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Blanch spinach 2 min, cool and blend to a purée.",
                "Cook onion, garlic, ginger and tomato with spices.",
                "Add the purée and simmer 5 min.",
                "Add cubed paneer and warm through."
            )),
        r("moong_chilla", "Moong dal chilla (savoury pancakes)", "🥞", setOf(BREAKFAST), 285, 14.5, 40.0, 7.5, 9.0, 25,
            "vegan vegetarian high_fiber",
            listOf(
                i("Moong dal (soaked 4 h)", 120.0, "g", 17, GRAINS), i("Onion", 1.0, "pc", 5, PRODUCE),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Green chilli & coriander", 1.0, "bunch", 5, PRODUCE),
                i("Ginger", 1.0, "tsp", 2, PRODUCE), soyOil(15.0, 3)
            ),
            listOf(
                "Grind soaked dal with ginger, chilli and a little water to a batter.",
                "Stir in chopped onion, tomato, coriander and salt.",
                "Spread thin on a hot oiled pan; cook 2 min per side.",
                "Serve with tomato chutney or doi."
            )),
        r("beef_veg_stirfry", "Lean beef & vegetable stir-fry", "🥩", setOf(LUNCH, DINNER), 315, 30.0, 13.0, 16.0, 4.0, 30,
            "beef soy high_protein",
            listOf(
                i("Lean beef, thin strips", 250.0, "g", 205, MEAT), i("Capsicum, carrot, cabbage", 400.0, "g", 60, PRODUCE),
                i("Garlic & ginger", 1.0, "tbsp", 5, PRODUCE), i("Soy sauce", 1.5, "tbsp", 8, SPICE),
                soyOil(15.0, 3)
            ),
            listOf(
                "Marinate beef with soy sauce, garlic and pepper for 15 min.",
                "Sear beef in a very hot pan in two batches; remove.",
                "Stir-fry veg 3 min, return beef and toss together."
            )),
        r("chicken_shorba", "Chicken & vegetable shorba", "🍲", setOf(LUNCH, DINNER), 230, 26.0, 10.0, 9.0, 3.0, 40,
            "chicken low_cal high_protein",
            listOf(
                i("Chicken, curry cut", 300.0, "g", 70, MEAT), i("Carrot, papaya, beans", 300.0, "g", 40, PRODUCE),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Garlic & ginger", 1.0, "tbsp", 5, PRODUCE),
                i("Whole spices (bay, cinnamon, pepper)", 1.0, "tsp", 5, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Fry whole spices and onion in the oil.",
                "Add chicken, ginger-garlic and 4 cups water; simmer 20 min.",
                "Add chopped veg and cook 10 min more.",
                "Season with salt, pepper and lemon."
            )),
        r("veg_khichuri_light", "Light vegetable khichuri", "🥘", setOf(LUNCH, DINNER), 390, 12.5, 66.0, 8.0, 7.0, 35,
            "vegan vegetarian",
            listOf(
                i("Chinigura or brown rice", 100.0, "g", 14, GRAINS), i("Moong dal", 60.0, "g", 9, GRAINS),
                i("Cauliflower, potato, peas", 300.0, "g", 40, PRODUCE), i("Onion", 1.0, "pc", 5, PRODUCE),
                basicSpices(), soyOil(15.0, 3)
            ),
            listOf(
                "Dry-roast dal, rinse with the rice.",
                "Fry onion and spices, add veg and stir 3 min.",
                "Add rice, dal and 4 cups water; simmer covered 20 min.",
                "Rest 5 min; serve with a side salad instead of fries or bhaja."
            ))
    )

    private val part3 = listOf(
        r("egg_veg_roll", "Egg & veg ruti roll", "🌯", setOf(BREAKFAST, SNACK), 250, 11.0, 27.0, 10.5, 4.0, 20,
            "vegetarian egg gluten",
            listOf(
                i("Atta (whole-wheat flour)", 80.0, "g", 5, GRAINS), i("Eggs", 2.0, "pc", 28, DAIRY),
                i("Onion, cucumber, carrot", 150.0, "g", 20, PRODUCE), i("Tomato sauce or chutney", 2.0, "tbsp", 8, OTHER),
                soyOil(10.0, 2)
            ),
            listOf(
                "Make 2 thin ruti.",
                "Pour a beaten egg over each ruti on the tawa; flip to cook.",
                "Fill with sliced veg and chutney and roll up tightly."
            )),
        r("tuna_sandwich", "Tuna & cucumber brown-bread sandwich", "🥪", setOf(LUNCH, SNACK), 248, 24.0, 29.0, 4.0, 4.5, 10,
            "fish dairy gluten high_protein",
            listOf(
                i("Brown bread", 4.0, "slice", 32, BAKERY), i("Tuna in water", 1.0, "can", 250, OTHER),
                i("Tok doi (plain yogurt)", 60.0, "g", 15, DAIRY), i("Cucumber & tomato", 150.0, "g", 15, PRODUCE)
            ),
            listOf(
                "Mix drained tuna with yogurt, pepper and a little salt.",
                "Spread on bread and layer cucumber and tomato.",
                "Close, press and cut in half."
            )),
        r("masala_omelette_toast", "Masala omelette & brown toast", "🍳", setOf(BREAKFAST), 275, 16.5, 15.0, 16.5, 2.5, 15,
            "vegetarian egg gluten high_protein",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Brown bread", 2.0, "slice", 16, BAKERY),
                i("Onion, chilli, tomato", 100.0, "g", 10, PRODUCE), soyOil(10.0, 2)
            ),
            listOf(
                "Beat eggs with chopped onion, chilli, tomato and salt.",
                "Cook in a lightly oiled pan, folding when almost set.",
                "Serve with dry-toasted brown bread."
            )),
        r("chira_pulao", "Chira pulao with peanuts & veg", "🥣", setOf(BREAKFAST), 290, 7.0, 43.0, 10.0, 3.0, 15,
            "vegan vegetarian nuts",
            listOf(
                i("Chira (flattened rice)", 100.0, "g", 10, GRAINS), i("Peanuts", 20.0, "g", 4, OTHER),
                i("Onion, peas, carrot", 100.0, "g", 15, PRODUCE), i("Lemon", 1.0, "pc", 5, PRODUCE),
                basicSpices(5), soyOil(10.0, 2)
            ),
            listOf(
                "Rinse chira and drain; it softens as it rests.",
                "Fry peanuts, onion and veg with turmeric and chilli.",
                "Fold in chira and salt; steam 2 min covered.",
                "Finish with lemon juice."
            )),
        r("sprout_chana_salad", "Sprout & chana salad", "🌱", setOf(SNACK, LUNCH), 186, 10.0, 22.0, 6.5, 7.0, 10,
            "vegan vegetarian nuts high_fiber low_cal",
            listOf(
                i("Moong sprouts", 200.0, "g", 30, PRODUCE), i("Boiled chickpeas", 100.0, "g", 10, GRAINS),
                i("Cucumber, tomato, onion", 160.0, "g", 18, PRODUCE), i("Roasted peanuts", 20.0, "g", 4, OTHER),
                i("Lemon", 1.0, "pc", 5, PRODUCE)
            ),
            listOf(
                "Steam sprouts for 2 min if you prefer them softer.",
                "Toss with chickpeas and chopped veg.",
                "Season with lemon, salt and chilli; top with peanuts."
            )),
        r("banana_pb_smoothie", "Banana oat smoothie", "🍌", setOf(BREAKFAST, SNACK), 330, 13.5, 49.0, 9.5, 4.5, 5,
            "vegetarian dairy nuts gluten",
            listOf(
                i("Banana", 2.0, "pc", 20, PRODUCE), i("Low-fat milk", 400.0, "ml", 45, DAIRY),
                i("Peanut butter", 2.0, "tbsp", 40, OTHER), i("Rolled oats", 30.0, "g", 22, GRAINS)
            ),
            listOf(
                "Add everything to a blender with a few ice cubes.",
                "Blend 1 min until smooth.",
                "Drink straight away."
            )),
        r("light_egg_curry", "Light dim curry with potato", "🥚", setOf(LUNCH, DINNER), 260, 14.0, 14.0, 16.0, 2.0, 30,
            "vegetarian egg spicy",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Potato", 1.0, "pc", 5, PRODUCE),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Hard-boil the eggs, peel and score them.",
                "Cook onion, tomato and spices into a thick masala.",
                "Add cubed potato and 1 cup water; simmer until tender.",
                "Add eggs and simmer 5 min."
            )),
        r("chicken_ruti_wrap", "Chicken tikka ruti wrap", "🌯", setOf(LUNCH, DINNER), 352, 37.0, 28.0, 10.0, 4.0, 30,
            "chicken dairy gluten high_protein",
            listOf(
                i("Chicken breast, boneless", 250.0, "g", 100, MEAT), i("Atta (whole-wheat flour)", 80.0, "g", 5, GRAINS),
                i("Onion, lettuce, cucumber", 150.0, "g", 20, PRODUCE), i("Tok doi (plain yogurt)", 60.0, "g", 15, DAIRY),
                i("Tikka masala", 1.0, "tsp", 5, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Marinate chicken strips in masala and half the yogurt.",
                "Pan-grill on high until charred.",
                "Make 2 ruti, fill with chicken, veg and the rest of the yogurt; roll."
            )),
        r("tomato_tilapia_jhol", "Tomato tilapia jhol", "🐟", setOf(LUNCH, DINNER), 235, 27.5, 12.0, 9.0, 2.5, 30,
            "fish spicy high_protein low_cal",
            listOf(
                i("Tilapia pieces", 300.0, "g", 80, MEAT), i("Tomato", 2.0, "pc", 16, PRODUCE),
                i("Potato", 1.0, "pc", 5, PRODUCE), i("Green chilli & coriander", 1.0, "bunch", 5, PRODUCE),
                basicSpices(), mustardOil(15.0, 4)
            ),
            listOf(
                "Rub fish with turmeric and salt; sear 2 min per side.",
                "Cook chopped tomato with spices until jammy.",
                "Add sliced potato and 1.5 cups water; simmer 10 min.",
                "Add fish and chillies; simmer 5 min."
            )),
        r("chingri_lau", "Chingri lau (shrimp & bottle gourd)", "🦐", setOf(LUNCH, DINNER), 180, 21.0, 8.0, 7.5, 2.5, 30,
            "seafood high_protein low_cal",
            listOf(
                i("Shrimp, peeled", 200.0, "g", 180, MEAT), i("Lau (bottle gourd)", 400.0, "g", 30, PRODUCE),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Green chilli", 3.0, "pc", 2, PRODUCE),
                basicSpices(), soyOil(15.0, 3)
            ),
            listOf(
                "Sauté shrimp with turmeric 2 min; remove.",
                "Fry onion, add julienned lau and salt; cover and cook 10 min in its own water.",
                "Return shrimp with chillies; cook 3 min uncovered."
            ))
    )

    private val part4 = listOf(
        r("lean_beef_bhuna", "Lean beef bhuna (less oil)", "🥩", setOf(LUNCH, DINNER), 300, 32.0, 8.0, 15.5, 2.0, 70,
            "beef spicy high_protein",
            listOf(
                i("Lean beef (no fat)", 300.0, "g", 250, MEAT), i("Onion", 2.0, "pc", 10, PRODUCE),
                i("Ginger-garlic paste", 1.5, "tbsp", 8, SPICE), i("Garam masala", 1.0, "tsp", 5, SPICE),
                basicSpices(10), soyOil(10.0, 2)
            ),
            listOf(
                "Marinate beef with pastes, spices and salt for 30 min.",
                "Brown onion in the oil, add beef and cook on high 5 min.",
                "Add a little water, cover and cook on low 45 min.",
                "Uncover and bhuna until dry and dark; add garam masala."
            )),
        r("chicken_rice_bowl", "Chicken & brown rice power bowl", "🍱", setOf(LUNCH), 420, 35.0, 50.0, 9.0, 5.5, 35,
            "chicken dairy high_protein",
            listOf(
                i("Brown rice", 100.0, "g", 12, GRAINS), i("Chicken breast, boneless", 250.0, "g", 100, MEAT),
                i("Cucumber, carrot, tomato, cabbage", 300.0, "g", 40, PRODUCE), i("Tok doi (plain yogurt)", 60.0, "g", 15, DAIRY),
                basicSpices(5), soyOil(10.0, 2)
            ),
            listOf(
                "Cook the rice.",
                "Season and pan-grill chicken; slice.",
                "Arrange rice, chicken and raw veg in bowls.",
                "Top with spiced yogurt."
            )),
        r("bhorta_platter", "Begun & tomato bhorta with brown rice", "🍆", setOf(LUNCH, DINNER), 362, 7.0, 58.0, 11.0, 7.0, 35,
            "vegan vegetarian",
            listOf(
                i("Brown rice", 120.0, "g", 15, GRAINS), i("Begun (eggplant), large", 1.0, "pc", 30, PRODUCE),
                i("Tomato", 2.0, "pc", 16, PRODUCE), i("Onion, chilli, coriander", 100.0, "g", 12, PRODUCE),
                mustardOil(20.0, 6)
            ),
            listOf(
                "Cook the rice.",
                "Char begun and tomatoes over a flame until soft; peel.",
                "Mash each with raw onion, chilli, coriander, salt and mustard oil.",
                "Serve a scoop of each beside the rice."
            )),
        r("soya_chunk_curry", "Soya chunk curry", "🥘", setOf(LUNCH, DINNER), 245, 23.0, 22.0, 7.0, 8.0, 30,
            "vegan vegetarian soy high_protein spicy",
            listOf(
                i("Soya chunks", 80.0, "g", 40, OTHER), i("Green peas", 60.0, "g", 10, PRODUCE),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE), basicSpices(), soyOil(15.0, 3)
            ),
            listOf(
                "Soak soya chunks in hot water 10 min; squeeze dry.",
                "Cook onion, tomato, paste and spices into a masala.",
                "Add chunks, peas and 1 cup water; simmer 10 min."
            )),
        r("roasted_chola", "Roasted spiced chola", "🫘", setOf(SNACK), 168, 8.0, 24.0, 4.5, 7.0, 40,
            "vegan vegetarian high_fiber",
            listOf(
                i("Chickpeas (dry, soaked overnight)", 80.0, "g", 9, GRAINS), i("Chaat masala & chilli", 1.0, "tsp", 4, SPICE),
                soyOil(5.0, 1)
            ),
            listOf(
                "Boil soaked chickpeas 15 min, drain and pat very dry.",
                "Toss with oil and spices.",
                "Dry-roast in a pan or air-fry 20 min until crunchy."
            )),
        r("fruit_chaat", "Peyara & fruit chaat", "🍐", setOf(SNACK), 162, 3.0, 36.0, 1.0, 9.0, 10,
            "vegan vegetarian low_cal high_fiber",
            listOf(
                i("Guava", 2.0, "pc", 30, PRODUCE), i("Apple", 1.0, "pc", 45, PRODUCE),
                i("Papaya", 200.0, "g", 15, PRODUCE), i("Lemon", 1.0, "pc", 5, PRODUCE),
                i("Bit lobon & chilli flakes", 1.0, "tsp", 3, SPICE)
            ),
            listOf(
                "Cube all the fruit.",
                "Toss with lemon juice, bit lobon and chilli.",
                "Chill 10 min before eating."
            )),
        r("egg_chana_salad", "Egg & chickpea salad", "🥚", setOf(SNACK, LUNCH), 303, 20.5, 26.0, 13.0, 7.0, 15,
            "vegetarian egg high_protein high_fiber",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Boiled chickpeas", 160.0, "g", 15, GRAINS),
                i("Onion, tomato, cucumber", 160.0, "g", 18, PRODUCE), i("Lemon", 1.0, "pc", 5, PRODUCE)
            ),
            listOf(
                "Hard-boil eggs 9 min; cool and quarter.",
                "Mix chickpeas with the chopped veg.",
                "Season with lemon, salt, pepper and chilli; top with eggs."
            )),
        r("chicken_stew", "Dhaka-style chicken stew", "🍲", setOf(BREAKFAST, LUNCH, DINNER), 272, 30.0, 17.0, 9.5, 3.0, 40,
            "chicken low_cal high_protein",
            listOf(
                i("Chicken, curry cut", 300.0, "g", 70, MEAT), i("Potato", 1.0, "pc", 5, PRODUCE),
                i("Carrot & green papaya", 200.0, "g", 25, PRODUCE), i("Onion", 1.0, "pc", 5, PRODUCE),
                i("Whole spices & black pepper", 1.0, "tsp", 5, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Fry whole spices and sliced onion lightly in the oil.",
                "Add chicken and 3 cups water; simmer 15 min.",
                "Add chunky potato, carrot and papaya; cook 15 min.",
                "Season with plenty of black pepper and salt."
            )),
        r("mutton_lau", "Mutton & lau curry (light)", "🍖", setOf(LUNCH, DINNER), 285, 23.0, 7.0, 18.5, 2.0, 75,
            "mutton spicy high_protein",
            listOf(
                i("Mutton, lean pieces", 240.0, "g", 290, MEAT), i("Lau (bottle gourd)", 300.0, "g", 25, PRODUCE),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE),
                basicSpices(10), soyOil(10.0, 2)
            ),
            listOf(
                "Trim visible fat from the mutton.",
                "Brown onion, add mutton, paste and spices; cook 5 min.",
                "Add water, cover and cook on low 50 min until tender.",
                "Add cubed lau and cook 10 min more."
            )),
        r("banana_oat_pancakes", "Banana oat pancakes", "🥞", setOf(BREAKFAST), 300, 12.0, 41.0, 10.0, 4.5, 20,
            "vegetarian egg gluten",
            listOf(
                i("Rolled oats", 80.0, "g", 60, GRAINS), i("Eggs", 2.0, "pc", 28, DAIRY),
                i("Banana", 1.0, "pc", 10, PRODUCE), i("Cinnamon", 0.5, "tsp", 3, SPICE),
                soyOil(5.0, 1)
            ),
            listOf(
                "Blend oats into flour, then blend with eggs, banana and cinnamon.",
                "Rest the batter 5 min.",
                "Cook small pancakes on a lightly oiled pan, 2 min per side."
            ))
    )

    private val part5 = listOf(
        r("corn_chaat", "Boiled corn chaat", "🌽", setOf(SNACK), 120, 3.5, 21.0, 2.5, 2.5, 15,
            "vegan vegetarian low_cal",
            listOf(
                i("Corn on the cob", 2.0, "pc", 60, PRODUCE), i("Lemon", 1.0, "pc", 5, PRODUCE),
                i("Onion & coriander", 50.0, "g", 5, PRODUCE), i("Chaat masala & chilli", 1.0, "tsp", 4, SPICE)
            ),
            listOf(
                "Boil corn 10 min and cut the kernels off.",
                "Mix with onion, coriander, lemon and spices."
            )),
        r("doi_murgi_light", "Doi murgi (light yogurt chicken)", "🍗", setOf(LUNCH, DINNER), 280, 35.0, 9.0, 11.5, 1.5, 45,
            "chicken dairy high_protein",
            listOf(
                i("Chicken, skinless curry cut", 400.0, "g", 95, MEAT), i("Tok doi (plain yogurt)", 120.0, "g", 30, DAIRY),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE),
                basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Marinate chicken in yogurt, paste and spices for 30 min.",
                "Soften onion in the oil.",
                "Add chicken with marinade; cover and cook on low 25 min, stirring."
            )),
        r("veg_chorchori", "Mixed vegetable chorchori", "🥕", setOf(LUNCH, DINNER), 180, 3.5, 20.0, 9.5, 6.0, 30,
            "vegan vegetarian low_cal high_fiber",
            listOf(
                i("Pumpkin, potato, begun, beans", 500.0, "g", 50, PRODUCE), i("Panch phoron", 1.0, "tsp", 3, SPICE),
                i("Green chilli", 3.0, "pc", 2, PRODUCE), basicSpices(5), mustardOil(20.0, 6)
            ),
            listOf(
                "Cut veg into thin batons.",
                "Temper panch phoron and chilli in the oil.",
                "Add veg, turmeric and salt; cover and cook on low 15 min, stirring now and then."
            )),
        r("bhetki_tikka", "Bhetki fish tikka", "🐟", setOf(SNACK, DINNER), 212, 30.0, 4.0, 8.5, 0.5, 30,
            "fish dairy high_protein low_cal",
            listOf(
                i("Bhetki or tilapia fillet", 300.0, "g", 180, MEAT), i("Tok doi (plain yogurt)", 80.0, "g", 20, DAIRY),
                i("Lemon", 1.0, "pc", 5, PRODUCE), i("Tikka masala", 1.0, "tsp", 5, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Cube fish; marinate in yogurt, masala, lemon and salt for 20 min.",
                "Grill or pan-sear on high, 3 min per side.",
                "Serve with sliced onion and lemon."
            )),
        r("apple_yogurt_parfait", "Apple-cinnamon yogurt parfait", "🍎", setOf(BREAKFAST, SNACK), 215, 11.5, 23.0, 9.0, 3.0, 5,
            "vegetarian dairy nuts",
            listOf(
                i("Greek yogurt", 200.0, "g", 170, DAIRY), i("Apple", 1.0, "pc", 45, PRODUCE),
                i("Walnuts", 14.0, "g", 50, OTHER), i("Honey", 2.0, "tsp", 10, OTHER), i("Cinnamon", 0.5, "tsp", 3, SPICE)
            ),
            listOf(
                "Dice apple and toss with cinnamon.",
                "Layer yogurt, apple and chopped walnuts in glasses.",
                "Drizzle with honey."
            )),
        r("kala_chana_ghugni", "Kala chana ghugni", "🫘", setOf(SNACK, LUNCH), 290, 13.0, 42.0, 8.0, 11.0, 40,
            "vegan vegetarian high_fiber spicy",
            listOf(
                i("Kala chana (soaked overnight)", 120.0, "g", 15, GRAINS), i("Onion", 1.0, "pc", 5, PRODUCE),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Ginger", 1.0, "tsp", 2, PRODUCE),
                basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Pressure-cook chana until soft (4-5 whistles).",
                "Cook onion, ginger, tomato and spices.",
                "Add chana with some cooking water; simmer 10 min until thick."
            )),
        r("light_jhalmuri", "Sprout jhalmuri (lighter)", "🥜", setOf(SNACK), 185, 5.5, 27.0, 6.5, 2.5, 5,
            "vegan vegetarian nuts low_cal spicy",
            listOf(
                i("Muri (puffed rice)", 50.0, "g", 8, GRAINS), i("Moong sprouts", 60.0, "g", 9, PRODUCE),
                i("Roasted peanuts", 16.0, "g", 3, OTHER), i("Cucumber, onion, tomato, chilli", 120.0, "g", 12, PRODUCE),
                mustardOil(5.0, 2)
            ),
            listOf(
                "Chop the veg very finely.",
                "Toss muri, sprouts, peanuts and veg with mustard oil, salt and chilli.",
                "Eat immediately while crunchy."
            )),
        r("masoor_dal_egg", "Masoor dal with boiled egg & ruti", "🥣", setOf(DINNER, LUNCH), 410, 23.0, 50.0, 12.5, 11.0, 30,
            "vegetarian egg gluten high_fiber",
            listOf(
                i("Masoor dal", 100.0, "g", 14, GRAINS), i("Eggs", 2.0, "pc", 28, DAIRY),
                i("Atta (whole-wheat flour)", 80.0, "g", 5, GRAINS), i("Onion & garlic", 80.0, "g", 8, PRODUCE),
                basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Boil dal with turmeric and salt until soft.",
                "Temper with fried onion and garlic.",
                "Boil eggs 9 min and halve.",
                "Serve dal and eggs with one fresh ruti each."
            )),
        r("prawn_veg_noodles", "Prawn & veg whole-wheat noodles", "🍜", setOf(LUNCH, DINNER), 390, 26.0, 52.0, 9.0, 6.0, 25,
            "seafood gluten soy high_protein",
            listOf(
                i("Whole-wheat noodles", 140.0, "g", 70, GRAINS), i("Shrimp, peeled", 150.0, "g", 135, MEAT),
                i("Cabbage, carrot, capsicum", 300.0, "g", 45, PRODUCE), i("Soy sauce & chilli sauce", 2.0, "tbsp", 10, SPICE),
                soyOil(10.0, 2)
            ),
            listOf(
                "Boil noodles until just tender; rinse in cold water.",
                "Stir-fry shrimp 2 min, add veg and fry 3 min more.",
                "Add noodles and sauces; toss on high heat."
            )),
        r("rui_kalia_light", "Rui kalia (lighter, baked fish)", "🐟", setOf(LUNCH, DINNER), 262, 27.0, 9.0, 13.0, 2.0, 40,
            "fish dairy spicy high_protein",
            listOf(
                i("Rui fish pieces", 300.0, "g", 115, MEAT), i("Onion", 2.0, "pc", 10, PRODUCE),
                i("Tok doi (plain yogurt)", 60.0, "g", 15, DAIRY), i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE),
                i("Garam masala", 0.5, "tsp", 3, SPICE), basicSpices(), soyOil(15.0, 3)
            ),
            listOf(
                "Rub fish with turmeric and salt; bake or air-fry 12 min instead of deep-frying.",
                "Cook onion paste, ginger-garlic and spices until oil separates.",
                "Stir in whisked yogurt and a little water, then the fish.",
                "Simmer 5 min; finish with garam masala."
            ))
    )

    private val part6 = listOf(
        r("shak_dal_chorchori", "Pui shak with moong dal", "🥬", setOf(LUNCH, DINNER), 175, 10.0, 22.0, 5.5, 7.0, 30,
            "vegan vegetarian low_cal high_fiber",
            listOf(
                i("Pui shak (Malabar spinach)", 1.0, "bunch", 30, PRODUCE), i("Moong dal", 60.0, "g", 9, GRAINS),
                i("Onion & garlic", 80.0, "g", 8, PRODUCE), i("Kalojira & dried chilli", 1.0, "tsp", 3, SPICE),
                mustardOil(10.0, 3)
            ),
            listOf(
                "Boil dal until just soft, keeping it a bit firm.",
                "Temper kalojira, chilli, onion and garlic in the oil.",
                "Add chopped shak and stems; cook 6 min.",
                "Fold in dal and simmer 3 min."
            )),
        r("chicken_kebab_salad", "Chicken boti kebab & kachumber", "🍢", setOf(DINNER, LUNCH), 300, 38.0, 12.0, 11.0, 3.0, 40,
            "chicken dairy high_protein low_cal",
            listOf(
                i("Chicken breast, boneless", 350.0, "g", 140, MEAT), i("Tok doi (plain yogurt)", 60.0, "g", 15, DAIRY),
                i("Cucumber, tomato, onion", 300.0, "g", 30, PRODUCE), i("Kebab masala", 1.0, "tbsp", 10, SPICE),
                i("Lemon", 1.0, "pc", 5, PRODUCE), soyOil(10.0, 2)
            ),
            listOf(
                "Marinate chicken cubes in yogurt, masala and lemon.",
                "Grill on skewers or a hot pan until charred.",
                "Dice veg for kachumber with lemon, salt and chilli.",
                "Serve kebab on a bed of kachumber."
            )),
        r("paneer_bhurji_ruti", "Paneer bhurji with ruti", "🧀", setOf(BREAKFAST, DINNER), 410, 22.0, 34.0, 20.5, 6.0, 20,
            "vegetarian dairy gluten high_protein",
            listOf(
                i("Paneer", 150.0, "g", 120, DAIRY), i("Atta (whole-wheat flour)", 80.0, "g", 5, GRAINS),
                i("Onion, tomato, capsicum", 200.0, "g", 25, PRODUCE), basicSpices(), soyOil(10.0, 2)
            ),
            listOf(
                "Make 2 ruti.",
                "Soften onion, capsicum and tomato with spices.",
                "Crumble in paneer and stir 3 min.",
                "Serve with the ruti."
            )),
        r("ilish_steamed_light", "Steamed ilish with green chilli (small portion)", "🐟", setOf(LUNCH, DINNER), 290, 19.0, 3.0, 22.5, 0.5, 30,
            "fish high_protein",
            listOf(
                i("Ilish pieces", 200.0, "g", 400, MEAT), i("Mustard seeds", 16.0, "g", 5, SPICE),
                i("Green chilli", 6.0, "pc", 4, PRODUCE), basicSpices(5), mustardOil(5.0, 2)
            ),
            listOf(
                "Grind mustard with chilli and salt.",
                "Coat ilish with the paste, turmeric and a few drops of oil.",
                "Steam covered 15 min. Hilsa is rich, so one piece is a full portion."
            )),
        r("veg_egg_soup", "Egg drop vegetable soup", "🍲", setOf(DINNER, SNACK), 140, 9.0, 10.0, 7.0, 3.0, 15,
            "vegetarian egg low_cal soy",
            listOf(
                i("Eggs", 2.0, "pc", 28, DAIRY), i("Cabbage, carrot, mushroom", 250.0, "g", 45, PRODUCE),
                i("Garlic & ginger", 1.0, "tbsp", 5, PRODUCE), i("Soy sauce", 1.0, "tbsp", 6, SPICE),
                i("Cornflour", 1.0, "tbsp", 3, OTHER), soyOil(5.0, 1)
            ),
            listOf(
                "Sauté garlic and ginger, add shredded veg and 4 cups water.",
                "Simmer 8 min; add soy sauce and cornflour slurry.",
                "Drizzle in beaten eggs while stirring; season with pepper."
            ))
    )

    // Gentle on the gut: low-FODMAP (no onion or garlic, small dal portions, low-FODMAP fruit) and lactose-free.
    private fun infusedOil(ml: Double, price: Int) = i("Garlic-infused oil", ml, "ml", price, SPICE)
    private fun springOnion() = i("Spring onion greens", 1.0, "bunch", 10, PRODUCE)

    private val part7 = listOf(
        r("gentle_rui_jhol", "Rui jhol with ginger, tomato & rice", "🐟", setOf(LUNCH, DINNER), 505, 31.0, 68.0, 9.5, 3.0, 35,
            "fish high_protein low_fodmap",
            listOf(
                i("Rui fish pieces", 300.0, "g", 115, MEAT), i("Rice (miniket)", 150.0, "g", 14, GRAINS),
                i("Potato", 1.0, "pc", 5, PRODUCE), i("Tomato", 2.0, "pc", 16, PRODUCE),
                i("Ginger paste", 1.0, "tbsp", 5, SPICE), springOnion(), basicSpices(), infusedOil(10.0, 5)
            ),
            listOf(
                "Rub fish with turmeric and salt; sear lightly in half the oil and set aside.",
                "Warm the rest of the oil, add ginger, cumin and chopped tomato; cook 3 min.",
                "Add potato wedges and 2 cups water; simmer 10 min, then the fish for 6 min.",
                "Finish with spring onion greens; serve with steamed rice."
            )),
        r("gentle_chicken_jhol", "Ginger-tomato chicken jhol", "🍗", setOf(LUNCH, DINNER), 320, 34.0, 22.0, 11.0, 3.0, 40,
            "chicken high_protein low_fodmap",
            listOf(
                i("Chicken, skinless curry cut", 400.0, "g", 95, MEAT), i("Potato", 2.0, "pc", 10, PRODUCE),
                i("Tomato", 2.0, "pc", 16, PRODUCE), i("Ginger paste", 2.0, "tbsp", 8, SPICE),
                springOnion(), i("Coriander leaves", 1.0, "bunch", 5, PRODUCE), basicSpices(), infusedOil(15.0, 7)
            ),
            listOf(
                "Brown chicken in the oil with ginger, turmeric and cumin, 5 min.",
                "Add tomato and cook until soft, then potato and 2½ cups water.",
                "Cover and simmer 25 min until the chicken is tender.",
                "Top with spring onion greens and coriander."
            )),
        r("gentle_dim_alu", "Egg & potato curry with ginger", "🥚", setOf(LUNCH, DINNER), 300, 14.5, 22.0, 17.0, 3.0, 30,
            "vegetarian egg low_fodmap",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Potato", 2.0, "pc", 10, PRODUCE),
                i("Tomato", 2.0, "pc", 16, PRODUCE), i("Ginger paste", 1.0, "tbsp", 5, SPICE),
                springOnion(), basicSpices(), infusedOil(10.0, 5)
            ),
            listOf(
                "Hard-boil the eggs, peel and score them; fry briefly with turmeric.",
                "Cook ginger and tomato in the oil, add cubed potato and 1½ cups water.",
                "Simmer 12 min until the potato is soft, add the eggs for 3 min.",
                "Finish with spring onion greens."
            )),
        r("gentle_moong_khichuri", "Gentle moong khichuri", "🥘", setOf(BREAKFAST, LUNCH, DINNER), 405, 12.5, 72.0, 8.0, 5.0, 30,
            "vegetarian dairy low_fodmap",
            listOf(
                i("Rice (chinigura or miniket)", 120.0, "g", 14, GRAINS), i("Moong dal", 60.0, "g", 9, GRAINS),
                i("Carrot", 1.0, "pc", 8, PRODUCE), i("Potato", 1.0, "pc", 5, PRODUCE),
                i("Ginger paste", 1.0, "tbsp", 5, SPICE), i("Ghee", 1.0, "tbsp", 20, SPICE),
                i("Cumin seeds & bay leaf", 1.0, "tsp", 3, SPICE)
            ),
            listOf(
                "Dry-roast the moong dal until fragrant, then rinse it with the rice.",
                "Warm the ghee, add cumin, bay leaf and ginger, then the rice and dal.",
                "Add diced carrot and potato, turmeric, salt and 4 cups water.",
                "Simmer covered 20 min until soft; a small bowl of dal like this is gut-friendly."
            )),
        r("gentle_grilled_fish", "Lemon grilled fish with rice & cucumber", "🍋", setOf(LUNCH, DINNER), 465, 33.0, 60.0, 9.0, 2.5, 30,
            "fish high_protein low_fodmap",
            listOf(
                i("Tilapia or pomfret fillet", 300.0, "g", 130, MEAT), i("Rice (miniket)", 140.0, "g", 13, GRAINS),
                i("Lemon", 1.0, "pc", 5, PRODUCE), i("Cucumber", 1.0, "pc", 12, PRODUCE), i("Carrot", 1.0, "pc", 8, PRODUCE),
                i("Ginger paste", 1.0, "tsp", 3, SPICE), i("Turmeric & black pepper", 1.0, "tsp", 4, SPICE), infusedOil(10.0, 5)
            ),
            listOf(
                "Marinate fish in lemon juice, ginger, turmeric, pepper, salt and half the oil for 10 min.",
                "Cook the rice.",
                "Grill or pan-sear the fish 3–4 min a side.",
                "Serve with rice and a cucumber-carrot salad dressed with lemon and the rest of the oil."
            )),
        r("gentle_fruit_bowl", "Papaya, orange & banana bowl", "🍊", setOf(BREAKFAST, SNACK), 175, 2.5, 42.0, 0.6, 6.0, 5,
            "vegan vegetarian low_cal high_fiber low_fodmap",
            listOf(
                i("Ripe papaya", 300.0, "g", 30, PRODUCE), i("Malta / orange", 2.0, "pc", 40, PRODUCE),
                i("Firm banana", 1.0, "pc", 10, PRODUCE), i("Lime & a pinch of black salt", 1.0, "pc", 4, PRODUCE)
            ),
            listOf(
                "Cube the papaya, segment the oranges and slice the banana.",
                "Toss with lime juice and a pinch of black salt."
            )),
        r("gentle_yogurt_oats", "Lactose-free yogurt, oats & banana", "🥣", setOf(BREAKFAST, SNACK), 345, 13.0, 48.0, 11.0, 6.0, 5,
            "vegetarian dairy nuts gluten high_fiber low_fodmap",
            listOf(
                i("Lactose-free yogurt (or coconut yogurt)", 300.0, "g", 130, DAIRY), i("Rolled oats", 60.0, "g", 45, GRAINS),
                i("Firm banana", 1.0, "pc", 10, PRODUCE), i("Chia seeds", 1.0, "tbsp", 15, OTHER), i("Walnuts", 15.0, "g", 25, OTHER)
            ),
            listOf(
                "Stir oats and chia into the yogurt; rest 10 min (or overnight in the fridge).",
                "Top with sliced banana and chopped walnuts."
            )),
        r("gentle_chicken_rice_soup", "Ginger chicken & rice soup", "🍲", setOf(LUNCH, DINNER), 360, 33.0, 36.0, 8.0, 1.5, 35,
            "chicken high_protein low_fodmap",
            listOf(
                i("Chicken breast, boneless", 250.0, "g", 100, MEAT), i("Rice (miniket)", 80.0, "g", 8, GRAINS),
                i("Carrot", 1.0, "pc", 8, PRODUCE), i("Ginger, sliced", 1.0, "tbsp", 5, PRODUCE),
                springOnion(), i("Black pepper", 1.0, "tsp", 2, SPICE), infusedOil(5.0, 3)
            ),
            listOf(
                "Simmer chicken and ginger in 5 cups water for 15 min; lift out and shred the chicken.",
                "Add rinsed rice and diced carrot to the broth; simmer 15 min until soft.",
                "Return the chicken, season with salt and pepper, drizzle with the oil.",
                "Finish with spring onion greens."
            ))
    )

    // The household's own meal plan: staples (brown bread, Greek yogurt, chicken, tuna, eggs, vegetables, atta ruti,
    // lentil soup), salads, egg variations and favourite dishes. Tagged "core" so the planner builds most weeks from them.
    private fun greekYogurt(g: Double, price: Int) = i("Greek yogurt, plain", g, "g", price, DAIRY)
    private fun brownBread(slices: Double) = i("Brown bread", slices, "slice", (slices * 8).toInt(), BAKERY)

    private val part8 = listOf(
        r("core_egg_toast", "Brown-bread egg toast with tomato", "🍳", setOf(BREAKFAST), 345, 20.0, 29.0, 15.0, 5.0, 12,
            "core vegetarian egg gluten high_protein",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), brownBread(4.0),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Cucumber", 1.0, "pc", 12, PRODUCE),
                i("Black pepper", 1.0, "tsp", 2, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Toast the brown bread in a dry pan or toaster.",
                "Fry or poach the eggs in a lightly oiled pan until the whites are set.",
                "Put an egg on each toast, season with salt and black pepper.",
                "Serve with sliced tomato and cucumber on the side."
            )),
        r("core_yogurt_bowl", "Greek yogurt bowl with fruit & basil seeds", "🥣", setOf(BREAKFAST, SNACK), 260, 17.0, 30.0, 8.0, 5.0, 20,
            "core vegetarian dairy nuts high_protein",
            listOf(
                greekYogurt(300.0, 240), i("Firm banana", 1.0, "pc", 10, PRODUCE), i("Ripe papaya", 150.0, "g", 15, PRODUCE),
                i("Basil seeds (sabja / tokma)", 2.0, "tsp", 6, OTHER), i("Walnuts", 15.0, "g", 25, OTHER)
            ),
            listOf(
                "Soak the basil seeds in 4 tbsp water for 15 minutes until they swell into a gel.",
                "Spoon the yogurt into two bowls.",
                "Top with sliced banana, cubed papaya and the soaked seeds.",
                "Finish with chopped walnuts."
            )),
        r("core_cheese_omelette", "Cheese omelette with brown toast", "🧀", setOf(BREAKFAST), 345, 22.0, 15.0, 22.0, 2.5, 12,
            "core vegetarian egg dairy gluten high_protein",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Cheddar cheese, grated", 40.0, "g", 60, DAIRY),
                i("Tomato", 1.0, "pc", 8, PRODUCE), springOnion(), brownBread(2.0), soyOil(10.0, 2)
            ),
            listOf(
                "Beat the eggs with salt, pepper and chopped spring onion greens.",
                "Pour into a lightly oiled pan on medium heat and let it set at the edges.",
                "Scatter the cheese and diced tomato over one half, fold and cook 1 minute more.",
                "Serve with a slice of brown toast each."
            )),
        r("core_scrambled_eggs", "Soft scrambled eggs on brown toast", "🍳", setOf(BREAKFAST), 335, 20.0, 27.0, 16.0, 4.5, 10,
            "core vegetarian egg dairy gluten high_protein",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), i("Butter", 10.0, "g", 15, DAIRY), brownBread(4.0),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Black pepper", 1.0, "tsp", 2, SPICE)
            ),
            listOf(
                "Beat the eggs with a pinch of salt.",
                "Melt the butter on low heat, add the eggs and stir slowly with a spatula.",
                "Take off the heat while still a little soft; they finish cooking on the plate.",
                "Pile on brown toast with pepper and sliced tomato."
            )),
        r("core_devilled_eggs", "Devilled eggs with Greek yogurt", "🥚", setOf(SNACK), 165, 14.0, 3.0, 10.0, 0.5, 20,
            "core vegetarian egg dairy high_protein low_cal",
            listOf(
                i("Eggs", 4.0, "pc", 56, DAIRY), greekYogurt(40.0, 32), i("Mustard (paste)", 1.0, "tsp", 4, SPICE),
                i("Paprika or chilli powder", 0.5, "tsp", 2, SPICE), springOnion(), i("Cucumber", 1.0, "pc", 12, PRODUCE)
            ),
            listOf(
                "Hard-boil the eggs for 10 minutes, cool in cold water and peel.",
                "Halve them and mash the yolks with yogurt, mustard, salt and pepper.",
                "Spoon the filling back into the whites.",
                "Dust with paprika, top with spring onion greens; serve with cucumber sticks."
            )),
        r("core_tuna_bread", "Tuna salad on brown bread", "🥪", setOf(LUNCH, DINNER), 395, 41.0, 31.0, 9.0, 5.5, 10,
            "core fish dairy gluten high_protein",
            listOf(
                i("Tuna in water", 2.0, "can", 500, OTHER), greekYogurt(60.0, 48), brownBread(4.0),
                i("Cucumber & tomato", 200.0, "g", 20, PRODUCE), i("Lettuce", 1.0, "head", 20, PRODUCE),
                i("Lemon", 1.0, "pc", 5, PRODUCE), i("Olive oil", 10.0, "ml", 12, SPICE)
            ),
            listOf(
                "Drain the tuna and flake it into a bowl.",
                "Mix with yogurt, lemon juice, olive oil, black pepper and diced cucumber.",
                "Toast the bread and layer lettuce and tomato on it.",
                "Pile the tuna salad on top and serve open-faced."
            )),
        r("core_chicken_veg", "Pan-grilled chicken with vegetables & brown rice", "🍗", setOf(LUNCH, DINNER), 590, 52.0, 58.0, 12.0, 7.0, 35,
            "core chicken high_protein low_fodmap",
            listOf(
                i("Chicken breast, boneless", 400.0, "g", 160, MEAT),
                i("Mixed veg (green beans, carrot, capsicum)", 400.0, "g", 60, PRODUCE),
                i("Brown rice", 120.0, "g", 15, GRAINS), i("Lemon", 1.0, "pc", 5, PRODUCE),
                i("Paprika & black pepper", 1.0, "tsp", 4, SPICE), infusedOil(15.0, 7)
            ),
            listOf(
                "Cook the brown rice in 2.5x water for about 30 minutes.",
                "Flatten the chicken, rub with lemon, paprika, pepper, salt and half the oil; rest 10 minutes.",
                "Pan-grill 5–6 minutes a side until cooked through, then rest and slice.",
                "Stir-fry the vegetables in the rest of the oil for 4–5 minutes; serve with the chicken and rice."
            )),
        r("core_atta_roti_chicken", "Brown atta ruti with chicken & vegetable curry", "🫓", setOf(LUNCH, DINNER), 585, 41.0, 68.0, 16.0, 12.0, 45,
            "core chicken gluten high_protein high_fiber",
            listOf(
                i("Lal atta (brown whole-wheat flour)", 160.0, "g", 12, GRAINS), i("Chicken, skinless curry cut", 350.0, "g", 85, MEAT),
                i("Mixed veg (lau, carrot, beans)", 300.0, "g", 40, PRODUCE), i("Onion", 1.0, "pc", 5, PRODUCE),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE),
                basicSpices(), soyOil(15.0, 3)
            ),
            listOf(
                "Knead the atta with water and a pinch of salt; rest 10 minutes and roll 4 ruti.",
                "Soften the onion in the oil, add ginger-garlic paste, spices and tomato; cook 3 minutes.",
                "Add the chicken and vegetables with a cup of water; cover and simmer 20 minutes.",
                "Cook the ruti on a dry tawa until puffed and serve 2 each with the curry."
            )),
        r("core_lentil_soup", "Healthy red lentil soup", "🥣", setOf(LUNCH, DINNER, SNACK), 305, 16.0, 44.0, 6.0, 10.0, 30,
            "core vegan vegetarian high_fiber",
            listOf(
                i("Masoor dal (red lentils)", 120.0, "g", 17, GRAINS), i("Carrot", 1.0, "pc", 8, PRODUCE),
                i("Tomato", 1.0, "pc", 8, PRODUCE), i("Onion", 1.0, "pc", 5, PRODUCE), i("Garlic", 3.0, "clove", 2, PRODUCE),
                i("Spinach (palong)", 100.0, "g", 10, PRODUCE), i("Ginger, cumin & lemon", 1.0, "tbsp", 8, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Soften the chopped onion, garlic and ginger in the oil with cumin.",
                "Add rinsed lentils, diced carrot, tomato and 4 cups water; simmer 20 minutes.",
                "Stir in the spinach for the last 2 minutes and blend roughly if you like it smooth.",
                "Season with salt, pepper and a squeeze of lemon."
            )),
        r("core_som_tam", "Thai green papaya salad (som tam)", "🥗", setOf(SNACK), 165, 6.0, 24.0, 6.0, 6.0, 20,
            "core fish nuts spicy low_cal high_fiber",
            listOf(
                i("Green (unripe) papaya", 400.0, "g", 30, PRODUCE), i("Carrot", 1.0, "pc", 8, PRODUCE),
                i("Tomato", 2.0, "pc", 16, PRODUCE), i("Long beans (borboti)", 100.0, "g", 15, PRODUCE),
                i("Garlic", 2.0, "clove", 2, PRODUCE), i("Green chilli", 3.0, "pc", 3, PRODUCE), i("Lime", 2.0, "pc", 10, PRODUCE),
                i("Fish sauce", 2.0, "tbsp", 25, OTHER), i("Brown sugar", 2.0, "tsp", 2, OTHER),
                i("Roasted peanuts", 30.0, "g", 12, OTHER)
            ),
            listOf(
                "Peel the green papaya and carrot and shred them into thin strips.",
                "Pound the garlic and chilli lightly with the sugar in a mortar.",
                "Add the beans and tomato and bruise them, then the lime juice and fish sauce.",
                "Toss with the papaya and carrot; top with crushed peanuts."
            )),
        r("core_salsa_salad", "Fresh salsa salad with corn", "🍅", setOf(SNACK), 140, 4.0, 20.0, 5.5, 4.5, 15,
            "core vegan vegetarian low_cal high_fiber",
            listOf(
                i("Tomato", 3.0, "pc", 24, PRODUCE), i("Cucumber", 1.0, "pc", 12, PRODUCE), i("Red onion", 1.0, "pc", 5, PRODUCE),
                i("Capsicum", 1.0, "pc", 20, PRODUCE), i("Sweet corn, boiled", 100.0, "g", 25, PRODUCE),
                i("Coriander & green chilli", 1.0, "bunch", 8, PRODUCE), i("Lime", 1.0, "pc", 5, PRODUCE), i("Olive oil", 10.0, "ml", 12, SPICE)
            ),
            listOf(
                "Dice the tomato, cucumber, onion and capsicum small.",
                "Add the corn, chopped coriander and chilli.",
                "Dress with lime juice, olive oil and salt; rest 5 minutes before serving."
            )),
        r("core_coleslaw", "Healthy coleslaw with Greek-yogurt dressing", "🥬", setOf(SNACK), 110, 6.5, 16.0, 2.0, 5.0, 15,
            "core vegetarian dairy low_cal high_fiber",
            listOf(
                i("Cabbage (badhakopi), shredded", 300.0, "g", 20, PRODUCE), i("Carrot", 2.0, "pc", 16, PRODUCE),
                greekYogurt(100.0, 80), i("Lemon", 1.0, "pc", 5, PRODUCE), i("Mustard (paste)", 1.0, "tsp", 4, SPICE),
                i("Black pepper", 1.0, "tsp", 2, SPICE)
            ),
            listOf(
                "Shred the cabbage finely and grate the carrots.",
                "Whisk the yogurt with lemon juice, mustard, salt and pepper.",
                "Toss the vegetables in the dressing and chill 10 minutes."
            )),
        r("core_chicken_dumplings", "Steamed chicken & vegetable dumplings", "🥟", setOf(LUNCH, DINNER), 490, 37.0, 50.0, 14.0, 3.0, 50,
            "core chicken gluten soy high_protein",
            listOf(
                i("Atta (whole-wheat flour, for wrappers)", 200.0, "g", 12, GRAINS), i("Chicken mince", 300.0, "g", 120, MEAT),
                i("Carrot", 1.0, "pc", 8, PRODUCE), springOnion(), i("Garlic", 2.0, "clove", 2, PRODUCE),
                i("Ginger paste", 1.0, "tsp", 3, SPICE), i("Soy sauce", 1.5, "tbsp", 10, SPICE), i("Sesame oil", 5.0, "ml", 10, SPICE)
            ),
            listOf(
                "Knead the atta with water into a smooth dough; rest 15 minutes.",
                "Mix the chicken with grated carrot, spring onion greens, garlic, ginger, soy sauce and sesame oil.",
                "Roll small thin circles, fill each with a spoon of filling and pinch closed (about 20).",
                "Steam on an oiled plate for 12–15 minutes; serve with a soy-vinegar-chilli dip."
            )),
        r("core_japanese_curry", "Chicken Japanese curry with vegetables & brown rice", "🍛", setOf(LUNCH, DINNER), 630, 38.0, 85.0, 16.0, 7.0, 50,
            "core chicken gluten soy",
            listOf(
                i("Chicken thigh, boneless skinless", 300.0, "g", 120, MEAT), i("Onion", 2.0, "pc", 10, PRODUCE),
                i("Carrot", 2.0, "pc", 16, PRODUCE), i("Potato", 1.0, "pc", 5, PRODUCE), i("Garlic", 2.0, "clove", 2, PRODUCE),
                i("Ginger paste", 1.0, "tsp", 3, SPICE), i("Apple, grated", 0.5, "pc", 15, PRODUCE),
                i("Curry powder", 2.0, "tbsp", 10, SPICE), i("Atta (to thicken)", 20.0, "g", 2, GRAINS),
                i("Soy sauce", 1.0, "tbsp", 6, SPICE), i("Brown rice", 140.0, "g", 18, GRAINS), soyOil(15.0, 3)
            ),
            listOf(
                "Start the brown rice in 2.5x water (about 30 minutes).",
                "Brown the chicken pieces in the oil, then add sliced onion, garlic and ginger and cook until soft.",
                "Stir in the atta and curry powder for 1 minute, then add carrot, potato, grated apple and 2½ cups water.",
                "Simmer 20 minutes until thick and glossy, season with soy sauce and serve over the rice."
            )),
        r("core_tandoori_chicken", "Oven or air-fryer tandoori chicken", "🍗", setOf(LUNCH, DINNER), 430, 55.0, 10.0, 17.0, 1.5, 40,
            "core chicken dairy spicy high_protein",
            listOf(
                i("Chicken legs & breast, skinless", 600.0, "g", 150, MEAT), i("Tok doi (plain yogurt)", 150.0, "g", 35, DAIRY),
                i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE), i("Tandoori masala", 2.0, "tbsp", 15, SPICE),
                i("Lemon", 1.0, "pc", 5, PRODUCE), mustardOil(10.0, 3), i("Onion rings & cucumber", 150.0, "g", 15, PRODUCE)
            ),
            listOf(
                "Slash the chicken and rub with lemon juice and salt.",
                "Mix the yogurt, ginger-garlic paste, tandoori masala and oil; coat the chicken and rest at least 1 hour.",
                "Air-fry at 200 °C for 18–20 minutes, or bake at 220 °C for 25–30 minutes, turning once.",
                "Serve with onion rings, cucumber and lemon wedges."
            )),
        r("core_miso_soup", "Miso soup with tofu & greens", "🍜", setOf(SNACK), 190, 18.0, 7.0, 9.0, 2.0, 15,
            "core vegan vegetarian soy low_cal high_protein low_fodmap",
            listOf(
                i("White miso paste", 2.0, "tbsp", 55, OTHER), i("Firm tofu", 200.0, "g", 120, OTHER),
                i("Spinach (palong) or bok choy", 100.0, "g", 15, PRODUCE), springOnion(), i("Ginger, sliced", 1.0, "tsp", 2, PRODUCE)
            ),
            listOf(
                "Simmer 3 cups water with the ginger for 5 minutes.",
                "Add cubed tofu and the greens; simmer 2 minutes.",
                "Take off the heat and whisk in the miso (don't boil it after this).",
                "Top with spring onion greens and serve hot."
            )),
        r("core_palak_paneer", "Lighter palak paneer with atta ruti", "🥬", setOf(LUNCH, DINNER), 475, 26.0, 35.0, 26.0, 9.0, 40,
            "core vegetarian dairy gluten high_protein high_fiber",
            listOf(
                i("Spinach (palong)", 2.0, "bunch", 40, PRODUCE), i("Paneer", 150.0, "g", 90, DAIRY),
                i("Onion", 1.0, "pc", 5, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE), i("Garlic", 3.0, "clove", 2, PRODUCE),
                i("Ginger & green chilli", 1.0, "tbsp", 5, PRODUCE), i("Single cream (optional)", 2.0, "tbsp", 20, DAIRY),
                i("Atta (for 2 ruti)", 80.0, "g", 6, GRAINS), i("Cumin & garam masala", 1.0, "tsp", 4, SPICE), soyOil(10.0, 2)
            ),
            listOf(
                "Blanch the spinach 2 minutes, cool in cold water and blend with ginger and chilli.",
                "Fry cumin, chopped onion and garlic in the oil until soft, then add tomato and cook down.",
                "Stir in the spinach purée and garam masala, simmer 5 minutes, then add paneer cubes and the cream.",
                "Serve with one thin atta ruti each."
            )),
        r("core_combo_tandoori", "Tandoori chicken, salsa salad & atta ruti", "🍽️", setOf(LUNCH, DINNER), 640, 56.0, 66.0, 15.0, 11.0, 50,
            "core chicken dairy gluten spicy high_protein high_fiber",
            listOf(
                i("Chicken legs & breast, skinless", 500.0, "g", 125, MEAT), i("Tok doi (plain yogurt)", 120.0, "g", 28, DAIRY),
                i("Ginger-garlic paste", 1.0, "tbsp", 6, SPICE), i("Tandoori masala", 2.0, "tbsp", 15, SPICE),
                i("Tomato", 2.0, "pc", 16, PRODUCE), i("Cucumber", 1.0, "pc", 12, PRODUCE), i("Red onion", 1.0, "pc", 5, PRODUCE),
                i("Coriander, lime & chilli", 1.0, "bunch", 10, PRODUCE), i("Lal atta (brown whole-wheat flour)", 140.0, "g", 10, GRAINS),
                mustardOil(10.0, 3)
            ),
            listOf(
                "Marinate the chicken in yogurt, ginger-garlic paste, tandoori masala, lemon and oil for an hour.",
                "Air-fry at 200 °C for 18–20 minutes or bake at 220 °C for 25–30 minutes.",
                "Dice tomato, cucumber and onion with coriander, lime, chilli and salt for the salsa.",
                "Make 4 atta ruti on a dry tawa and serve everything together."
            )),
        r("core_combo_soup_tuna", "Lentil soup with tuna-salad brown toast", "🍲", setOf(LUNCH, DINNER), 385, 33.0, 42.0, 7.5, 8.0, 30,
            "core fish dairy gluten high_protein high_fiber",
            listOf(
                i("Masoor dal (red lentils)", 80.0, "g", 12, GRAINS), i("Carrot", 1.0, "pc", 8, PRODUCE), i("Tomato", 1.0, "pc", 8, PRODUCE),
                i("Ginger & cumin", 1.0, "tsp", 4, SPICE), springOnion(), i("Tuna in water", 1.0, "can", 250, OTHER),
                greekYogurt(40.0, 32), i("Cucumber", 1.0, "pc", 12, PRODUCE), brownBread(2.0), infusedOil(10.0, 5)
            ),
            listOf(
                "Simmer the lentils with diced carrot, tomato, ginger and cumin in 3 cups water for 20 minutes.",
                "Mix the drained tuna with yogurt, diced cucumber, pepper and a little salt.",
                "Toast the bread and top with the tuna salad.",
                "Finish the soup with the oil, salt and spring onion greens; serve together."
            )),
        r("core_combo_dumpling_miso", "Chicken dumplings with miso soup", "🥟", setOf(LUNCH, DINNER), 470, 38.0, 40.0, 15.0, 3.0, 50,
            "core chicken gluten soy high_protein",
            listOf(
                i("Atta (whole-wheat flour, for wrappers)", 140.0, "g", 9, GRAINS), i("Chicken mince", 250.0, "g", 100, MEAT),
                i("Carrot", 1.0, "pc", 8, PRODUCE), springOnion(), i("Ginger paste", 2.0, "tsp", 5, SPICE),
                i("Soy sauce", 1.0, "tbsp", 6, SPICE), i("White miso paste", 1.0, "tbsp", 28, OTHER), i("Firm tofu", 100.0, "g", 60, OTHER),
                i("Spinach (palong)", 80.0, "g", 10, PRODUCE)
            ),
            listOf(
                "Make a soft atta dough and rest it; mix the chicken with grated carrot, ginger, soy sauce and spring onion greens.",
                "Roll small circles, fill and pinch closed (about 14), then steam 12–15 minutes.",
                "Meanwhile simmer 2½ cups water with tofu cubes and spinach for 3 minutes.",
                "Off the heat, whisk in the miso and serve the soup with the dumplings."
            ))
    )

    val recipes: List<Recipe> = part1 + part2 + part3 + part4 + part5 + part6 + part7 + part8

    private val index: Map<String, Recipe> by lazy { recipes.associateBy { it.id } }

    fun byId(id: String): Recipe? = index[id]
}
