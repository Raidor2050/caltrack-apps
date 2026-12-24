package com.raiyan.caltrack.data

import com.raiyan.caltrack.data.FoodCategory.*

/**
 * Bundled food database: everyday Bangladeshi / South Asian food first, then common international items.
 * Nutrition is per listed portion (USDA FoodData Central, ICMR-NIN IFCT 2017 and the Bangladesh food
 * composition table as references; mixed dishes are typical home/restaurant recipes, so treat as estimates).
 * priceBdt is a rough 2026 Dhaka price: ingredient cost for home dishes, shop price for street/fast food.
 */
object FoodDb {

    /** Compact builder. tags = space-separated tag vocabulary from Models.kt; kw = comma-separated keywords. */
    private fun f(
        id: String, name: String, cat: FoodCategory, portion: String, grams: Int, kcal: Int,
        p: Double, c: Double, fat: Double, fib: Double, price: Int, emoji: String, tags: String, kw: String
    ) = Food(
        id = id, name = name, category = cat, portion = portion, grams = grams, kcal = kcal,
        protein = p.toFloat(), carbs = c.toFloat(), fat = fat.toFloat(), fiber = fib.toFloat(),
        priceBdt = price, emoji = emoji,
        tags = tags.split(' ').filter { it.isNotBlank() }.toSet(),
        keywords = kw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    )

    // ---------- Rice, grains & breads ----------
    private val grains = listOf(
        f("plain_rice", "Plain rice (bhat)", RICE_GRAINS, "1 cup (160 g)", 160, 205, 4.2, 44.5, 0.4, 0.6, 7, "🍚", "vegan vegetarian", "rice,white rice,bhat,steamed rice"),
        f("plain_rice_plate", "Plain rice, full plate", RICE_GRAINS, "1 plate (300 g)", 300, 385, 8.0, 84.0, 0.8, 1.2, 12, "🍚", "vegan vegetarian", "rice,white rice,bhat,plate"),
        f("brown_rice", "Brown rice", RICE_GRAINS, "1 cup (160 g)", 160, 175, 4.0, 36.0, 1.4, 2.8, 10, "🍚", "vegan vegetarian high_fiber", "rice,brown rice,whole grain"),
        f("panta_bhat", "Panta bhat", RICE_GRAINS, "1 bowl (250 g)", 250, 215, 4.0, 48.0, 0.6, 1.0, 10, "🍚", "vegan vegetarian", "rice,panta,fermented rice"),
        f("khichuri", "Bhuna khichuri", RICE_GRAINS, "1 plate (250 g)", 250, 360, 11.0, 52.0, 12.0, 5.0, 40, "🥘", "vegetarian", "khichuri,rice,lentil,dal,risotto"),
        f("khichuri_beef", "Khichuri with beef", RICE_GRAINS, "1 plate (300 g)", 300, 520, 24.0, 55.0, 22.0, 5.0, 150, "🥘", "beef spicy", "khichuri,rice,beef,lentil"),
        f("polao", "Polao", RICE_GRAINS, "1 plate (200 g)", 200, 375, 6.0, 58.0, 13.0, 1.5, 35, "🍚", "vegetarian dairy", "polao,pulao,pilaf,rice"),
        f("kacchi_biryani", "Kacchi biryani (mutton)", RICE_GRAINS, "1 plate (350 g)", 350, 715, 30.0, 78.0, 31.0, 3.0, 420, "🍛", "mutton dairy spicy high_protein", "biryani,kacchi,rice,mutton"),
        f("chicken_biryani", "Chicken biryani", RICE_GRAINS, "1 plate (300 g)", 300, 555, 26.0, 65.0, 21.0, 2.5, 250, "🍛", "chicken dairy spicy", "biryani,rice,chicken"),
        f("beef_tehari", "Beef tehari", RICE_GRAINS, "1 plate (300 g)", 300, 595, 24.0, 66.0, 26.0, 2.5, 220, "🍛", "beef spicy", "tehari,biryani,rice,beef"),
        f("morog_polao", "Morog polao", RICE_GRAINS, "1 plate (350 g)", 350, 645, 32.0, 70.0, 26.0, 2.0, 280, "🍛", "chicken dairy", "polao,pulao,rice,chicken"),
        f("egg_fried_rice", "Egg fried rice", RICE_GRAINS, "1 plate (250 g)", 250, 420, 11.0, 60.0, 15.0, 2.0, 180, "🍚", "egg soy", "fried rice,rice,egg,chinese"),
        f("chicken_fried_rice", "Chicken fried rice", RICE_GRAINS, "1 plate (300 g)", 300, 520, 22.0, 68.0, 17.0, 2.5, 250, "🍚", "chicken egg soy", "fried rice,rice,chicken,chinese"),
        f("pasta_boiled", "Pasta, boiled", RICE_GRAINS, "1 cup (140 g)", 140, 220, 8.0, 43.0, 1.3, 2.5, 25, "🍝", "vegan vegetarian gluten", "pasta,spaghetti,macaroni,penne"),
        f("pasta_white_sauce", "Chicken pasta, white sauce", RICE_GRAINS, "1 plate (250 g)", 250, 480, 18.0, 55.0, 21.0, 2.5, 280, "🍝", "chicken dairy gluten", "pasta,spaghetti,carbonara,penne,macaroni"),
        f("ruti", "Ruti (atta chapati)", BREAD, "1 piece (40 g)", 40, 110, 3.5, 22.0, 0.8, 3.0, 6, "🫓", "vegan vegetarian gluten", "ruti,roti,chapati,flatbread,bread"),
        f("chaler_ruti", "Chaler ruti (rice-flour roti)", BREAD, "1 piece (50 g)", 50, 115, 2.0, 26.0, 0.5, 0.6, 8, "🫓", "vegan vegetarian", "ruti,roti,rice flour,flatbread"),
        f("paratha", "Paratha, plain", BREAD, "1 piece (70 g)", 70, 265, 5.0, 34.0, 12.0, 2.5, 15, "🫓", "vegetarian gluten", "paratha,porota,flatbread,bread"),
        f("alu_paratha", "Alu paratha", BREAD, "1 piece (110 g)", 110, 290, 6.0, 40.0, 12.0, 3.5, 30, "🫓", "vegetarian gluten", "paratha,potato,flatbread"),
        f("luchi", "Luchi", BREAD, "1 piece (25 g)", 25, 100, 1.8, 11.0, 5.5, 0.4, 5, "🫓", "vegan vegetarian gluten fried", "luchi,puri,fried bread"),
        f("naan", "Naan, plain", BREAD, "1 piece (90 g)", 90, 255, 8.0, 45.0, 5.0, 2.0, 30, "🫓", "vegetarian dairy gluten", "naan,nan,flatbread,bread"),
        f("garlic_naan", "Garlic naan", BREAD, "1 piece (100 g)", 100, 300, 8.0, 48.0, 8.5, 2.0, 60, "🫓", "vegetarian dairy gluten", "naan,garlic,flatbread,bread"),
        f("white_bread", "White bread", BREAD, "1 slice (28 g)", 28, 75, 2.5, 14.0, 1.0, 0.7, 6, "🍞", "vegan vegetarian gluten", "bread,toast,loaf,slice"),
        f("brown_bread", "Brown bread", BREAD, "1 slice (30 g)", 30, 73, 3.5, 12.5, 1.0, 2.0, 8, "🍞", "vegan vegetarian gluten high_fiber", "bread,brown bread,whole wheat,toast"),
        f("butter_toast", "Butter toast", BREAD, "2 slices + butter (66 g)", 66, 220, 5.0, 28.0, 10.0, 1.4, 25, "🍞", "vegetarian dairy gluten", "toast,bread,butter"),
        f("bakarkhani", "Bakarkhani", BREAD, "1 piece (30 g)", 30, 140, 2.5, 17.0, 7.0, 0.5, 10, "🥯", "vegetarian dairy gluten", "bakarkhani,biscuit,bread,old dhaka"),
        f("bun", "Bakery bun", BREAD, "1 bun (60 g)", 60, 170, 5.0, 30.0, 3.5, 1.0, 15, "🥯", "vegetarian dairy gluten", "bun,bread,roll,bagel"),
        f("muri", "Muri (puffed rice)", RICE_GRAINS, "1 cup (15 g)", 15, 58, 1.0, 13.0, 0.1, 0.3, 3, "🍚", "vegan vegetarian low_cal", "muri,puffed rice,rice"),
        f("semai", "Semai (sweet vermicelli)", SWEET, "1 bowl (150 g)", 150, 300, 7.0, 45.0, 10.0, 1.0, 40, "🍜", "vegetarian dairy gluten sweet nuts", "semai,vermicelli,pudding,dessert"),
        f("oats_milk", "Oats porridge with milk", BREAKFAST, "1 bowl (40 g oats + 200 ml milk)", 240, 270, 12.0, 38.0, 8.0, 4.0, 45, "🥣", "vegetarian dairy gluten high_fiber", "oats,oatmeal,porridge,cereal"),
        f("oats_water", "Oats porridge with water", BREAKFAST, "1 bowl (40 g oats)", 240, 150, 5.0, 27.0, 2.8, 4.0, 20, "🥣", "vegan vegetarian gluten high_fiber low_cal", "oats,oatmeal,porridge"),
        f("chira_doi", "Chira with doi & banana", BREAKFAST, "1 bowl (250 g)", 250, 300, 8.0, 58.0, 4.0, 2.0, 50, "🥣", "vegetarian dairy", "chira,flattened rice,poha,yogurt,banana"),
        f("cornflakes_milk", "Cornflakes with milk", BREAKFAST, "30 g + 150 ml milk", 180, 210, 8.0, 34.0, 5.0, 1.0, 55, "🥣", "vegetarian dairy", "cornflakes,cereal,milk"),
        f("muesli_yogurt", "Muesli with yogurt", BREAKFAST, "1 bowl (200 g)", 200, 280, 10.0, 45.0, 7.0, 5.0, 90, "🥣", "vegetarian dairy gluten nuts high_fiber", "muesli,granola,yogurt,cereal"),
        f("nashta_set", "Paratha, fried egg & dal (nashta)", BREAKFAST, "1 set", 260, 495, 17.0, 50.0, 25.0, 5.0, 60, "🍳", "vegetarian egg gluten", "paratha,egg,dal,breakfast"),
        f("ruti_sabji_set", "2 ruti with mixed sabji", BREAKFAST, "1 set (230 g)", 230, 325, 9.0, 52.0, 9.0, 9.0, 35, "🫓", "vegan vegetarian gluten high_fiber", "ruti,roti,vegetable,sabji,breakfast"),
        f("pb_toast", "Peanut butter toast", BREAKFAST, "1 slice + 1 tbsp", 46, 170, 6.5, 16.0, 9.5, 2.0, 30, "🥜", "vegan vegetarian gluten nuts", "toast,peanut butter,bread"),
        f("pancakes", "Pancakes", BREAKFAST, "2 pieces (80 g)", 80, 230, 6.0, 30.0, 9.5, 1.0, 80, "🥞", "vegetarian egg dairy gluten sweet", "pancake,crepe,breakfast"),
        f("french_toast", "Egg toast (French toast)", BREAKFAST, "2 slices (120 g)", 120, 295, 12.0, 30.0, 14.0, 1.5, 45, "🍞", "vegetarian egg dairy gluten", "french toast,egg,toast,bread"),
        f("jam_toast", "Toast with jam", BREAKFAST, "2 slices (76 g)", 76, 205, 5.0, 40.0, 2.5, 1.5, 25, "🍞", "vegan vegetarian gluten sweet", "toast,jam,bread")
    )

    // ---------- Curries, dal & lentils ----------
    private val curriesDal = listOf(
        f("egg_curry", "Dim curry (egg curry)", CURRY, "1 egg + gravy (150 g)", 150, 200, 8.0, 6.0, 16.0, 1.0, 30, "🥚", "vegetarian egg spicy", "egg curry,egg,curry,dim"),
        f("dim_bhuna", "Dim bhuna", CURRY, "2 eggs (180 g)", 180, 300, 13.0, 6.0, 25.0, 1.0, 50, "🥚", "vegetarian egg spicy", "egg,curry,bhuna,dim"),
        f("haleem", "Haleem", CURRY, "1 bowl (250 g)", 250, 380, 22.0, 35.0, 17.0, 6.0, 120, "🥣", "beef spicy high_protein gluten", "haleem,stew,lentil,beef"),
        f("nehari", "Nehari", CURRY, "1 bowl (250 g)", 250, 450, 30.0, 8.0, 33.0, 1.0, 200, "🍲", "beef spicy high_protein", "nehari,stew,beef,curry"),
        f("chicken_korma", "Chicken korma", CURRY, "1 serving (200 g)", 200, 380, 26.0, 8.0, 27.0, 1.0, 140, "🍛", "chicken dairy nuts", "korma,chicken,curry"),
        f("mutton_rezala", "Mutton rezala", CURRY, "1 serving (200 g)", 200, 415, 26.0, 8.0, 31.0, 1.0, 280, "🍛", "mutton dairy", "rezala,mutton,curry"),
        f("chana_masala", "Chana masala (chola)", CURRY, "1 bowl (200 g)", 200, 280, 11.0, 38.0, 9.0, 10.0, 35, "🥘", "vegan vegetarian high_fiber spicy", "chickpea,chola,chana,curry"),
        f("paneer_butter", "Paneer butter masala", CURRY, "1 serving (200 g)", 200, 420, 16.0, 14.0, 33.0, 2.0, 180, "🍛", "vegetarian dairy", "paneer,curry,cheese,butter masala"),
        f("alu_dum", "Alu dum", CURRY, "1 bowl (150 g)", 150, 180, 3.0, 24.0, 8.0, 3.0, 25, "🥔", "vegan vegetarian spicy", "potato,alu,curry,dum aloo"),
        f("chicken_jhal_fry", "Chicken jhal fry", CURRY, "1 serving (150 g)", 150, 330, 27.0, 6.0, 22.0, 1.5, 120, "🍗", "chicken spicy high_protein", "chicken,fry,curry,spicy"),
        f("masoor_dal_thin", "Masoor dal (patla)", LENTILS, "1 bowl (200 ml)", 200, 130, 7.5, 18.0, 3.0, 4.0, 10, "🥣", "vegan vegetarian low_cal", "dal,lentil,soup,masoor"),
        f("masoor_dal_thick", "Masoor dal (ghono)", LENTILS, "1 bowl (200 g)", 200, 200, 12.0, 27.0, 5.0, 7.0, 15, "🥣", "vegan vegetarian high_fiber", "dal,lentil,masoor"),
        f("moong_dal", "Moong dal", LENTILS, "1 bowl (200 g)", 200, 180, 11.0, 25.0, 4.0, 6.0, 20, "🥣", "vegan vegetarian", "dal,lentil,moong,mung"),
        f("chana_dal", "Chana dal", LENTILS, "1 bowl (200 g)", 200, 240, 12.0, 32.0, 7.0, 9.0, 20, "🥣", "vegan vegetarian high_fiber", "dal,lentil,chana"),
        f("mashkalai_dal", "Mashkalai dal", LENTILS, "1 bowl (200 g)", 200, 190, 11.0, 26.0, 4.5, 7.0, 20, "🥣", "vegan vegetarian high_fiber", "dal,lentil,urad,mashkalai"),
        f("dal_tadka", "Dal tadka / dal fry", LENTILS, "1 bowl (200 g)", 200, 220, 11.0, 28.0, 7.0, 7.0, 25, "🥣", "vegetarian dairy", "dal,lentil,tadka,fry"),
        f("dal_makhani", "Dal makhani", LENTILS, "1 bowl (200 g)", 200, 330, 12.0, 30.0, 18.0, 8.0, 120, "🥣", "vegetarian dairy", "dal,lentil,makhani,butter"),
        f("chickpeas_boiled", "Boiled chickpeas", LENTILS, "1 cup (160 g)", 160, 270, 14.5, 45.0, 4.0, 12.5, 25, "🫘", "vegan vegetarian high_fiber high_protein", "chickpea,chola,boiled,beans"),
        f("lentil_soup", "Lentil soup", LENTILS, "1 bowl (250 ml)", 250, 160, 10.0, 24.0, 2.5, 7.0, 20, "🍲", "vegan vegetarian low_cal high_fiber", "lentil,soup,dal"),
        f("ghugni", "Ghugni (dried peas curry)", LENTILS, "1 bowl (150 g)", 150, 220, 10.0, 30.0, 6.5, 8.0, 30, "🥘", "vegan vegetarian high_fiber spicy", "ghugni,peas,curry,matar"),
        f("rajma", "Rajma (kidney bean curry)", LENTILS, "1 bowl (200 g)", 200, 250, 12.0, 34.0, 7.0, 11.0, 40, "🫘", "vegan vegetarian high_fiber", "rajma,kidney bean,beans,curry")
    )

    // ---------- Fish & seafood ----------
    private val fish = listOf(
        f("rui_curry", "Rui maachher jhol", FISH, "1 piece + gravy (150 g)", 150, 215, 20.0, 5.0, 13.0, 1.0, 55, "🐟", "fish spicy high_protein", "fish,curry,rui,rohu"),
        f("shorshe_ilish", "Shorshe ilish", FISH, "1 piece (120 g)", 120, 330, 20.0, 4.0, 26.0, 1.0, 230, "🐟", "fish spicy high_protein", "fish,hilsa,ilish,mustard,curry"),
        f("ilish_bhaja", "Ilish bhaja (fried hilsa)", FISH, "1 piece (80 g)", 80, 300, 17.0, 2.0, 25.0, 0.0, 200, "🐟", "fish fried high_protein", "fish,hilsa,ilish,fried"),
        f("pangas_curry", "Pangas curry", FISH, "1 piece (150 g)", 150, 250, 17.0, 5.0, 18.0, 1.0, 40, "🐟", "fish spicy", "fish,curry,pangas,catfish"),
        f("tilapia_fry", "Tilapia fry", FISH, "1 piece (120 g)", 120, 230, 24.0, 5.0, 13.0, 0.3, 45, "🐟", "fish fried high_protein", "fish,tilapia,fried"),
        f("chingri_malaikari", "Chingri malaikari", FISH, "1 serving (150 g)", 150, 290, 20.0, 7.0, 20.0, 1.0, 160, "🦐", "seafood high_protein", "shrimp,prawn,chingri,curry,coconut"),
        f("chingri_bhuna", "Chingri bhuna", FISH, "1 serving (150 g)", 150, 220, 22.0, 6.0, 12.0, 1.5, 140, "🦐", "seafood spicy high_protein", "shrimp,prawn,chingri,bhuna"),
        f("grilled_fish", "Grilled fish (rui/bhetki)", FISH, "1 fillet (150 g)", 150, 190, 28.0, 1.0, 8.0, 0.0, 90, "🐟", "fish high_protein low_cal", "fish,grilled,fillet,baked"),
        f("shutki_bhorta", "Shutki bhorta", FISH, "2 tbsp (40 g)", 40, 92, 10.0, 3.0, 4.5, 0.5, 25, "🐟", "fish spicy high_protein", "shutki,dried fish,bhorta"),
        f("koi_curry", "Koi maachh curry", FISH, "1 fish (150 g)", 150, 240, 19.0, 5.0, 16.0, 1.0, 70, "🐟", "fish spicy", "fish,koi,curry"),
        f("shing_jhol", "Shing / magur jhol", FISH, "1 serving (150 g)", 150, 170, 18.0, 5.0, 8.5, 1.0, 90, "🐟", "fish low_cal high_protein", "fish,shing,magur,catfish,soup"),
        f("mola_chorchori", "Mola / small fish chorchori", FISH, "1 serving (100 g)", 100, 160, 14.0, 4.0, 10.0, 1.0, 50, "🐟", "fish", "fish,small fish,mola,chorchori"),
        f("rupchanda_fry", "Rupchanda (pomfret) fry", FISH, "1 piece (120 g)", 120, 260, 22.0, 4.0, 17.5, 0.0, 180, "🐟", "fish fried high_protein", "fish,pomfret,rupchanda,fried"),
        f("loitta_fry", "Loitta fry", FISH, "1 serving (100 g)", 100, 270, 13.0, 10.0, 20.0, 0.5, 60, "🐟", "fish fried", "fish,loitta,bombay duck,fried"),
        f("tuna_can", "Tuna, canned in water", FISH, "1 can drained (100 g)", 100, 116, 26.0, 0.0, 1.0, 0.0, 250, "🐟", "fish high_protein low_cal", "tuna,fish,canned"),
        f("fish_kofta", "Fish kofta curry", FISH, "3 kofta + gravy (180 g)", 180, 300, 18.0, 12.0, 20.0, 1.5, 80, "🐟", "fish egg spicy", "fish,kofta,ball,curry"),
        f("bhetki_fry", "Bhetki fish fry (crumbed)", FISH, "1 piece (120 g)", 120, 290, 20.0, 15.0, 16.5, 0.5, 180, "🐟", "fish fried gluten egg", "fish,fried,fish fry,fillet")
    )

    // ---------- Meat & poultry ----------
    private val meat = listOf(
        f("chicken_curry", "Chicken curry (murgir jhol)", MEAT, "2 pieces + gravy (150 g)", 150, 275, 24.0, 6.0, 17.0, 1.0, 50, "🍗", "chicken spicy high_protein", "chicken,curry,murgi"),
        f("chicken_roast", "Chicken roast (biye-bari)", MEAT, "1 piece (200 g)", 200, 420, 32.0, 10.0, 28.0, 1.0, 180, "🍗", "chicken dairy nuts high_protein", "chicken,roast,korma"),
        f("beef_bhuna", "Beef bhuna", MEAT, "1 serving (150 g)", 150, 350, 28.0, 5.0, 24.5, 1.0, 130, "🥩", "beef spicy high_protein", "beef,curry,bhuna,meat"),
        f("kala_bhuna", "Kala bhuna (beef)", MEAT, "1 serving (150 g)", 150, 420, 30.0, 6.0, 31.0, 1.0, 160, "🥩", "beef spicy high_protein", "beef,kala bhuna,meat,curry"),
        f("mutton_curry", "Mutton curry", MEAT, "1 serving (150 g)", 150, 380, 26.0, 5.0, 28.5, 1.0, 190, "🍖", "mutton spicy high_protein", "mutton,goat,curry,meat"),
        f("chicken_tikka", "Chicken tikka", MEAT, "6 pieces (150 g)", 150, 240, 34.0, 4.0, 10.0, 0.5, 220, "🍢", "chicken dairy high_protein", "chicken,tikka,kebab,grilled,tandoori"),
        f("chicken_breast_grilled", "Grilled chicken breast", MEAT, "1 breast (120 g)", 120, 195, 37.0, 0.0, 5.0, 0.0, 75, "🍗", "chicken high_protein low_cal", "chicken,breast,grilled"),
        f("tandoori_chicken", "Tandoori chicken", MEAT, "1 quarter (150 g edible)", 150, 260, 32.0, 4.0, 13.0, 0.5, 200, "🍗", "chicken dairy high_protein", "chicken,tandoori,grilled"),
        f("chicken_grill", "Chicken grill (quarter)", MEAT, "1 quarter (200 g)", 200, 380, 38.0, 3.0, 24.0, 0.0, 220, "🍗", "chicken high_protein", "chicken,grill,roast,grilled"),
        f("seekh_kebab", "Beef seekh kebab", MEAT, "2 pieces (100 g)", 100, 260, 18.0, 4.0, 19.0, 0.5, 120, "🍢", "beef spicy high_protein", "kebab,seekh,beef,skewer"),
        f("shami_kebab", "Shami kebab", MEAT, "1 piece (50 g)", 50, 130, 9.0, 6.0, 8.0, 1.0, 35, "🍘", "beef fried egg", "kebab,shami,patty"),
        f("chicken_shashlik", "Chicken shashlik", MEAT, "1 skewer (150 g)", 150, 250, 26.0, 10.0, 12.0, 2.0, 150, "🍢", "chicken high_protein", "chicken,shashlik,skewer,kebab"),
        f("reshmi_kebab", "Chicken reshmi kebab", MEAT, "1 serving (150 g)", 150, 280, 30.0, 4.0, 16.0, 0.3, 200, "🍢", "chicken dairy nuts high_protein", "chicken,kebab,reshmi"),
        f("beef_chap", "Beef chap", MEAT, "1 piece (150 g)", 150, 430, 26.0, 15.0, 30.0, 1.0, 200, "🥩", "beef fried", "beef,chap,fried,steak"),
        f("chicken_liver", "Chicken liver bhuna", MEAT, "1 serving (100 g)", 100, 190, 20.0, 4.0, 10.0, 0.5, 40, "🍗", "chicken high_protein", "liver,chicken,kolija"),
        f("beef_steak", "Beef steak", MEAT, "1 steak (150 g)", 150, 360, 40.0, 0.0, 22.0, 0.0, 450, "🥩", "beef high_protein", "steak,beef,meat"),
        f("duck_curry", "Duck curry (hasher mangsho)", MEAT, "1 serving (150 g)", 150, 380, 22.0, 5.0, 30.5, 1.0, 180, "🦆", "spicy high_protein", "duck,curry,hash"),
        f("beef_keema", "Keema curry (beef mince)", MEAT, "1 serving (150 g)", 150, 330, 24.0, 6.0, 23.5, 1.5, 130, "🍛", "beef spicy high_protein", "keema,mince,beef,curry"),
        f("chicken_soup", "Clear chicken soup", MEAT, "1 bowl (250 ml)", 250, 110, 12.0, 6.0, 4.0, 0.5, 50, "🍲", "chicken low_cal", "soup,chicken,broth"),
        f("boiled_chicken", "Boiled chicken (skinless)", MEAT, "100 g", 100, 165, 31.0, 0.0, 3.6, 0.0, 55, "🍗", "chicken high_protein low_cal", "chicken,boiled,breast"),
        f("beef_kebab_boti", "Beef boti kebab", MEAT, "1 serving (120 g)", 120, 250, 27.0, 3.0, 14.5, 0.5, 180, "🍢", "beef dairy high_protein", "beef,kebab,boti,grilled")
    )

    // ---------- Eggs, dairy, veg ----------
    private val eggDairyVeg = listOf(
        f("boiled_egg", "Boiled egg", EGG_DAIRY, "1 large (50 g)", 50, 78, 6.3, 0.6, 5.3, 0.0, 14, "🥚", "vegetarian egg high_protein low_cal", "egg,boiled egg"),
        f("egg_whites", "Boiled egg whites", EGG_DAIRY, "2 whites (66 g)", 66, 34, 7.2, 0.5, 0.1, 0.0, 28, "🥚", "vegetarian egg high_protein low_cal", "egg,egg white"),
        f("fried_egg", "Fried egg (dim bhaji)", EGG_DAIRY, "1 egg", 50, 100, 6.3, 0.4, 8.0, 0.0, 16, "🍳", "vegetarian egg fried", "egg,fried egg,sunny side"),
        f("omelette", "Omelette (onion & chilli)", EGG_DAIRY, "2 eggs (120 g)", 120, 200, 13.0, 3.0, 15.0, 0.5, 35, "🍳", "vegetarian egg high_protein", "omelette,omelet,egg"),
        f("egg_bhurji", "Egg bhurji", EGG_DAIRY, "2 eggs (130 g)", 130, 220, 13.0, 4.0, 17.0, 1.0, 38, "🍳", "vegetarian egg high_protein", "egg,scrambled,bhurji"),
        f("milk_whole", "Milk, full cream", EGG_DAIRY, "1 glass (250 ml)", 250, 152, 8.0, 12.0, 8.0, 0.0, 28, "🥛", "vegetarian dairy", "milk,glass of milk"),
        f("milk_lowfat", "Milk, low-fat", EGG_DAIRY, "1 glass (250 ml)", 250, 90, 8.5, 12.5, 0.5, 0.0, 35, "🥛", "vegetarian dairy low_cal", "milk,skim milk,low fat"),
        f("doi_plain", "Tok doi (plain yogurt)", EGG_DAIRY, "1 cup (150 g)", 150, 95, 5.5, 7.0, 5.0, 0.0, 40, "🥣", "vegetarian dairy low_cal", "yogurt,doi,curd"),
        f("greek_yogurt", "Greek yogurt, plain", EGG_DAIRY, "1 cup (150 g)", 150, 142, 15.0, 6.0, 6.5, 0.0, 130, "🥣", "vegetarian dairy high_protein", "yogurt,greek yogurt,curd"),
        f("paneer", "Paneer (chhana)", EGG_DAIRY, "100 g", 100, 265, 18.0, 3.5, 20.0, 0.0, 120, "🧀", "vegetarian dairy high_protein", "paneer,cheese,cottage cheese"),
        f("cheese_slice", "Cheese slice", EGG_DAIRY, "1 slice (20 g)", 20, 66, 4.0, 1.0, 5.2, 0.0, 25, "🧀", "vegetarian dairy", "cheese,slice"),
        f("butter", "Butter", EGG_DAIRY, "1 tbsp (14 g)", 14, 100, 0.1, 0.0, 11.3, 0.0, 25, "🧈", "vegetarian dairy", "butter"),
        f("ghee", "Ghee", EGG_DAIRY, "1 tsp (5 g)", 5, 45, 0.0, 0.0, 5.0, 0.0, 10, "🧈", "vegetarian dairy", "ghee,clarified butter"),
        f("alu_bhorta", "Alu bhorta", VEG, "1 scoop (100 g)", 100, 140, 2.0, 18.0, 7.0, 2.0, 10, "🥔", "vegan vegetarian spicy", "potato,mashed potato,alu,bhorta"),
        f("begun_bhorta", "Begun bhorta", VEG, "1 scoop (100 g)", 100, 110, 1.5, 8.0, 8.0, 3.0, 15, "🍆", "vegan vegetarian", "eggplant,brinjal,begun,bhorta"),
        f("tomato_bhorta", "Tomato bhorta", VEG, "1 scoop (100 g)", 100, 70, 1.0, 6.0, 5.0, 1.5, 12, "🍅", "vegan vegetarian low_cal", "tomato,bhorta,chutney"),
        f("lal_shak", "Lal shak bhaji", VEG, "1 serving (100 g)", 100, 70, 3.0, 6.0, 4.0, 3.0, 12, "🥬", "vegan vegetarian low_cal high_fiber", "spinach,greens,shak,amaranth,leaf"),
        f("palong_shak", "Palong shak bhaji", VEG, "1 serving (100 g)", 100, 65, 3.0, 4.0, 4.5, 2.5, 12, "🥬", "vegan vegetarian low_cal", "spinach,greens,shak,palong,leaf"),
        f("lau_curry", "Lau (bottle gourd) curry", VEG, "1 bowl (150 g)", 150, 80, 1.5, 8.0, 5.0, 2.0, 15, "🥒", "vegan vegetarian low_cal", "gourd,lau,vegetable,curry"),
        f("mixed_sabji", "Mixed sabji", VEG, "1 bowl (150 g)", 150, 120, 3.0, 14.0, 6.0, 4.0, 25, "🥗", "vegan vegetarian low_cal high_fiber", "vegetable,sabji,mixed veg,curry"),
        f("alu_bhaji", "Alu bhaji (potato stir-fry)", VEG, "1 serving (100 g)", 100, 160, 2.0, 20.0, 8.0, 2.0, 10, "🍟", "vegan vegetarian", "potato,alu,fry,stir fry"),
        f("dharosh_bhaji", "Dharosh (okra) bhaji", VEG, "1 serving (100 g)", 100, 90, 2.0, 8.0, 6.0, 3.5, 15, "🥒", "vegan vegetarian low_cal high_fiber", "okra,ladies finger,dharosh,bhindi"),
        f("korola_bhaji", "Korola (bitter gourd) bhaji", VEG, "1 serving (100 g)", 100, 90, 1.5, 6.0, 7.0, 3.0, 15, "🥒", "vegan vegetarian low_cal", "bitter gourd,korola,karela"),
        f("phulkopi_curry", "Phulkopi (cauliflower) curry", VEG, "1 bowl (150 g)", 150, 112, 3.0, 11.0, 6.5, 3.5, 25, "🥦", "vegan vegetarian low_cal", "cauliflower,phulkopi,gobi,vegetable"),
        f("badhakopi_bhaji", "Badhakopi (cabbage) bhaji", VEG, "1 bowl (150 g)", 150, 102, 2.5, 10.0, 6.0, 3.5, 20, "🥬", "vegan vegetarian low_cal", "cabbage,badhakopi,vegetable"),
        f("potol_bhaji", "Potol / jhinge bhaji", VEG, "1 serving (100 g)", 100, 80, 1.5, 6.0, 5.5, 2.5, 15, "🥒", "vegan vegetarian low_cal", "pointed gourd,potol,ridge gourd,vegetable"),
        f("kachkola_bhorta", "Kachkola (green banana) bhorta", VEG, "1 scoop (100 g)", 100, 120, 1.3, 20.0, 4.0, 2.5, 12, "🍌", "vegan vegetarian", "green banana,plantain,bhorta"),
        f("green_salad", "Green salad (shosha, tomato, onion)", VEG, "1 bowl (150 g)", 150, 32, 1.3, 6.5, 0.2, 2.0, 25, "🥗", "vegan vegetarian low_cal", "salad,cucumber,tomato,vegetable"),
        f("cucumber", "Cucumber (shosha)", VEG, "1 medium (200 g)", 200, 30, 1.3, 6.0, 0.2, 1.0, 15, "🥒", "vegan vegetarian low_cal", "cucumber,shosha,vegetable"),
        f("carrot", "Carrot (gajor)", VEG, "1 medium (70 g)", 70, 29, 0.7, 6.7, 0.2, 2.0, 6, "🥕", "vegan vegetarian low_cal", "carrot,gajor,vegetable"),
        f("sweet_potato", "Sweet potato (mishti alu), boiled", VEG, "1 medium (130 g)", 130, 115, 2.0, 27.0, 0.2, 3.8, 15, "🍠", "vegan vegetarian high_fiber", "sweet potato,potato,yam"),
        f("boiled_potato", "Boiled potato", VEG, "1 medium (150 g)", 150, 130, 3.0, 30.0, 0.2, 3.0, 8, "🥔", "vegan vegetarian", "potato,alu,boiled"),
        f("moong_sprouts", "Moong sprouts", VEG, "1 cup (100 g)", 100, 30, 3.0, 4.5, 0.2, 1.8, 15, "🌱", "vegan vegetarian low_cal high_protein", "sprouts,moong,bean sprout,salad"),
        f("stir_fry_veg", "Stir-fried vegetables", VEG, "1 bowl (150 g)", 150, 110, 3.0, 12.0, 5.5, 4.0, 40, "🥦", "vegan vegetarian low_cal high_fiber soy", "vegetable,stir fry,broccoli,chinese"),
        f("mushroom_fry", "Mushroom stir-fry", VEG, "1 bowl (150 g)", 150, 112, 5.0, 8.0, 7.0, 2.5, 60, "🍄", "vegan vegetarian low_cal", "mushroom,stir fry,vegetable"),
        f("corn_cob", "Boiled corn (bhutta)", VEG, "1 ear (100 g)", 100, 100, 3.4, 19.0, 1.5, 2.4, 30, "🌽", "vegan vegetarian", "corn,maize,bhutta,cob"),
        f("pumpkin_curry", "Mishti kumra (pumpkin) curry", VEG, "1 bowl (150 g)", 150, 100, 2.0, 12.0, 5.0, 2.5, 15, "🎃", "vegan vegetarian low_cal", "pumpkin,kumra,squash,curry"),
        f("kochu_shak", "Kochu shak (taro leaves)", VEG, "1 serving (100 g)", 100, 85, 3.0, 7.0, 5.0, 3.5, 15, "🥬", "vegan vegetarian low_cal high_fiber", "greens,shak,taro,kochu,leaf")
    )

    // ---------- Fruit, nuts & seeds ----------
    private val fruitNuts = listOf(
        f("banana", "Banana (sagor kola)", FRUIT, "1 medium (118 g)", 118, 105, 1.3, 25.0, 0.4, 3.1, 10, "🍌", "vegan vegetarian", "banana,fruit,kola"),
        f("mango", "Mango (himsagar)", FRUIT, "1 medium (200 g edible)", 200, 120, 1.6, 28.0, 0.8, 3.2, 40, "🥭", "vegan vegetarian", "mango,fruit,aam"),
        f("guava", "Guava (peyara)", FRUIT, "1 medium (100 g)", 100, 68, 2.6, 14.0, 1.0, 5.4, 15, "🍐", "vegan vegetarian low_cal high_fiber", "guava,fruit,peyara"),
        f("papaya", "Papaya (pepe)", FRUIT, "1 cup (150 g)", 150, 65, 0.7, 16.0, 0.4, 2.5, 20, "🍈", "vegan vegetarian low_cal", "papaya,fruit,pepe"),
        f("jackfruit", "Jackfruit (kathal)", FRUIT, "1 cup (150 g)", 150, 143, 2.6, 33.0, 1.0, 2.3, 30, "🍈", "vegan vegetarian", "jackfruit,fruit,kathal"),
        f("litchi", "Litchi", FRUIT, "10 pieces (100 g)", 100, 66, 0.8, 16.5, 0.4, 1.3, 50, "🍒", "vegan vegetarian low_cal", "litchi,lychee,fruit"),
        f("apple", "Apple", FRUIT, "1 medium (180 g)", 180, 95, 0.5, 25.0, 0.3, 4.4, 45, "🍎", "vegan vegetarian low_cal high_fiber", "apple,fruit"),
        f("malta", "Malta / orange", FRUIT, "1 medium (140 g)", 140, 65, 1.3, 15.5, 0.2, 3.0, 30, "🍊", "vegan vegetarian low_cal", "orange,malta,fruit,citrus"),
        f("watermelon", "Watermelon (tormuj)", FRUIT, "2 cups (300 g)", 300, 90, 1.8, 21.0, 0.5, 1.2, 30, "🍉", "vegan vegetarian low_cal", "watermelon,fruit,tormuj"),
        f("pineapple", "Pineapple (anaros)", FRUIT, "1 cup (165 g)", 165, 82, 0.9, 20.0, 0.2, 2.3, 30, "🍍", "vegan vegetarian low_cal", "pineapple,fruit,anaros"),
        f("dates", "Dates (khejur)", FRUIT, "3 pieces (24 g)", 24, 67, 0.6, 16.5, 0.1, 1.9, 25, "🌴", "vegan vegetarian sweet", "dates,khejur,dried fruit"),
        f("pomegranate", "Pomegranate (dalim)", FRUIT, "half (87 g)", 87, 72, 1.5, 16.0, 1.0, 3.5, 60, "🍎", "vegan vegetarian low_cal", "pomegranate,dalim,fruit"),
        f("grapes", "Grapes (angur)", FRUIT, "1 cup (150 g)", 150, 104, 1.0, 27.0, 0.2, 1.4, 80, "🍇", "vegan vegetarian", "grapes,fruit,angur"),
        f("coconut_flesh", "Fresh coconut (narikel)", FRUIT, "50 g", 50, 177, 1.7, 7.6, 16.7, 4.5, 25, "🥥", "vegan vegetarian", "coconut,narikel,fruit"),
        f("dragon_fruit", "Dragon fruit", FRUIT, "1 fruit (200 g)", 200, 115, 2.4, 26.0, 0.8, 6.0, 120, "🐉", "vegan vegetarian high_fiber", "dragon fruit,pitaya,fruit"),
        f("pomelo", "Jambura (pomelo)", FRUIT, "1 cup (190 g)", 190, 72, 1.4, 18.0, 0.0, 1.9, 30, "🍊", "vegan vegetarian low_cal", "pomelo,jambura,citrus,fruit"),
        f("fruit_bowl", "Mixed fruit bowl", FRUIT, "1 bowl (200 g)", 200, 112, 1.5, 27.0, 0.5, 4.0, 60, "🍓", "vegan vegetarian low_cal", "fruit,fruit salad,bowl"),
        f("raisins", "Raisins (kishmish)", FRUIT, "2 tbsp (20 g)", 20, 60, 0.6, 15.0, 0.1, 0.7, 15, "🍇", "vegan vegetarian sweet", "raisins,kishmish,dried fruit"),
        f("amloki", "Amloki (Indian gooseberry)", FRUIT, "5 pieces (50 g)", 50, 24, 0.4, 5.5, 0.1, 1.7, 15, "🍏", "vegan vegetarian low_cal", "amla,amloki,gooseberry,fruit"),
        f("peanuts", "Roasted peanuts (china badam)", NUTS_SEEDS, "1 handful (30 g)", 30, 175, 7.5, 5.0, 14.5, 2.5, 15, "🥜", "vegan vegetarian nuts", "peanut,nuts,badam"),
        f("almonds", "Almonds (kath badam)", NUTS_SEEDS, "23 pieces (28 g)", 28, 165, 6.0, 6.0, 14.0, 3.5, 80, "🌰", "vegan vegetarian nuts", "almond,nuts"),
        f("cashews", "Cashews", NUTS_SEEDS, "1 handful (28 g)", 28, 157, 5.2, 8.6, 12.4, 0.9, 90, "🥜", "vegan vegetarian nuts", "cashew,nuts,kaju"),
        f("walnuts", "Walnuts", NUTS_SEEDS, "7 halves (28 g)", 28, 185, 4.3, 3.9, 18.5, 1.9, 100, "🌰", "vegan vegetarian nuts", "walnut,nuts,akhrot"),
        f("pistachios", "Pistachios", NUTS_SEEDS, "1 handful (28 g)", 28, 160, 5.7, 7.7, 12.8, 3.0, 140, "🥜", "vegan vegetarian nuts", "pistachio,nuts,pesta"),
        f("chia_seeds", "Chia seeds", NUTS_SEEDS, "1 tbsp (12 g)", 12, 58, 2.0, 5.0, 3.7, 4.0, 30, "🌱", "vegan vegetarian high_fiber", "chia,seeds"),
        f("flaxseed", "Flaxseed (tishi)", NUTS_SEEDS, "1 tbsp (10 g)", 10, 53, 1.8, 2.9, 4.2, 2.7, 10, "🌱", "vegan vegetarian high_fiber", "flaxseed,tishi,linseed,seeds"),
        f("peanut_butter", "Peanut butter", NUTS_SEEDS, "1 tbsp (16 g)", 16, 95, 3.6, 3.5, 8.0, 1.0, 25, "🥜", "vegan vegetarian nuts", "peanut butter,spread"),
        f("pumpkin_seeds", "Pumpkin seeds", NUTS_SEEDS, "1 handful (28 g)", 28, 160, 8.5, 4.0, 13.9, 1.7, 80, "🌰", "vegan vegetarian high_protein", "pumpkin seeds,seeds"),
        f("mixed_nuts", "Mixed nuts", NUTS_SEEDS, "1 handful (30 g)", 30, 180, 5.0, 6.0, 16.0, 2.0, 90, "🥜", "vegan vegetarian nuts", "nuts,mixed nuts,trail mix")
    )

    // ---------- Snacks & street food ----------
    private val snacks = listOf(
        f("singara", "Singara", SNACK, "1 piece (50 g)", 50, 150, 3.0, 18.0, 7.5, 1.5, 10, "🥟", "vegan vegetarian gluten fried", "singara,samosa,fried,snack"),
        f("chicken_samosa", "Chicken samosa", SNACK, "1 piece (50 g)", 50, 140, 5.0, 15.0, 7.0, 1.0, 12, "🥟", "chicken gluten fried", "samosa,fried,snack,chicken"),
        f("dal_puri", "Dal puri", SNACK, "1 piece (40 g)", 40, 130, 3.5, 16.0, 6.0, 1.5, 10, "🫓", "vegan vegetarian gluten fried", "puri,dal puri,fried bread,snack"),
        f("alu_puri", "Alu puri", SNACK, "1 piece (50 g)", 50, 150, 3.0, 19.0, 7.0, 1.5, 10, "🫓", "vegan vegetarian gluten fried", "puri,potato,fried bread,snack"),
        f("piyaju", "Piyaju", SNACK, "3 pieces (45 g)", 45, 150, 5.0, 13.0, 9.0, 3.0, 15, "🧆", "vegan vegetarian fried", "piyaju,fritter,lentil,falafel"),
        f("beguni", "Beguni", SNACK, "2 pieces (60 g)", 60, 150, 2.5, 12.0, 10.5, 2.0, 15, "🍆", "vegan vegetarian fried", "beguni,fritter,eggplant,pakora"),
        f("alur_chop", "Alur chop", SNACK, "1 piece (60 g)", 60, 150, 2.5, 20.0, 7.0, 1.5, 10, "🥔", "vegan vegetarian fried", "chop,potato,fritter,croquette"),
        f("fuchka", "Fuchka", SNACK, "1 plate, 8 pieces (150 g)", 150, 300, 8.0, 45.0, 10.0, 6.0, 80, "🧆", "vegetarian egg gluten fried spicy", "fuchka,pani puri,golgappa,street food"),
        f("chotpoti", "Chotpoti", SNACK, "1 plate (200 g)", 200, 278, 11.0, 40.0, 8.0, 9.0, 70, "🥣", "vegetarian egg spicy high_fiber", "chotpoti,chickpea,street food"),
        f("jhalmuri", "Jhalmuri", SNACK, "1 cone (60 g)", 60, 220, 5.0, 35.0, 7.0, 3.0, 30, "🥜", "vegan vegetarian spicy nuts", "jhalmuri,puffed rice,muri,snack"),
        f("chanachur", "Chanachur", SNACK, "1 handful (30 g)", 30, 162, 4.5, 14.0, 10.0, 2.0, 15, "🥜", "vegan vegetarian fried nuts spicy", "chanachur,namkeen,mix,snack"),
        f("chicken_roll", "Chicken roll", SNACK, "1 roll (150 g)", 150, 378, 16.0, 42.0, 16.0, 2.0, 120, "🌯", "chicken egg gluten", "roll,wrap,chicken,kathi roll"),
        f("veg_roll", "Vegetable roll", SNACK, "1 piece (80 g)", 80, 200, 4.0, 24.0, 10.0, 2.0, 25, "🌯", "vegan vegetarian gluten fried", "roll,spring roll,vegetable,fried"),
        f("chicken_patties", "Chicken patties", SNACK, "1 piece (90 g)", 90, 300, 9.0, 26.0, 18.0, 1.0, 50, "🥐", "chicken gluten dairy", "patties,puff,pastry,chicken"),
        f("popcorn", "Popcorn, plain", SNACK, "3 cups (24 g)", 24, 93, 3.0, 19.0, 1.0, 3.5, 30, "🍿", "vegan vegetarian high_fiber low_cal", "popcorn,snack"),
        f("marie_biscuit", "Marie biscuits", SNACK, "4 pieces (28 g)", 28, 125, 2.0, 21.0, 3.8, 0.5, 10, "🍪", "vegetarian gluten dairy sweet", "biscuit,cookie,marie"),
        f("potato_chips", "Potato chips", SNACK, "1 small pack (25 g)", 25, 135, 1.7, 13.0, 8.8, 1.0, 20, "🥔", "vegan vegetarian fried", "chips,crisps,potato,snack"),
        f("chickpea_chaat", "Chickpea chaat", SNACK, "1 cup (150 g)", 150, 200, 9.0, 30.0, 4.5, 8.0, 40, "🥗", "vegan vegetarian high_fiber spicy", "chaat,chickpea,salad"),
        f("nimki", "Nimki", SNACK, "1 handful (30 g)", 30, 160, 2.5, 17.0, 9.0, 0.6, 10, "🥨", "vegan vegetarian gluten fried", "nimki,crackers,snack"),
        f("chitoi_pitha", "Chitoi pitha", SNACK, "1 piece (60 g)", 60, 118, 2.0, 26.0, 0.5, 0.5, 10, "🥮", "vegan vegetarian", "pitha,rice cake,chitoi"),
        f("vapa_pitha", "Bhapa pitha", SWEET, "1 piece (80 g)", 80, 200, 3.0, 38.0, 4.0, 1.5, 20, "🥮", "vegan vegetarian sweet", "pitha,rice cake,bhapa,steamed"),
        f("patishapta", "Patishapta pitha", SWEET, "1 piece (70 g)", 70, 190, 3.5, 30.0, 6.5, 1.0, 20, "🥞", "vegetarian dairy gluten sweet", "pitha,crepe,patishapta"),
        f("egg_chop", "Dimer chop (egg chop)", SNACK, "1 piece (90 g)", 90, 220, 9.0, 14.0, 14.0, 1.0, 30, "🥚", "vegetarian egg fried gluten", "egg,chop,fried,scotch egg"),
        f("halim_cup", "Haleem cup (street)", SNACK, "1 cup (150 g)", 150, 230, 13.0, 21.0, 10.0, 3.5, 60, "🥣", "beef spicy gluten", "haleem,cup,stew,street food")
    )

    // ---------- Sweets ----------
    private val sweets = listOf(
        f("roshogolla", "Roshogolla", SWEET, "1 piece (50 g)", 50, 95, 2.5, 19.0, 1.0, 0.0, 20, "⚪", "vegetarian dairy sweet", "roshogolla,rasgulla,sweet,dessert"),
        f("chomchom", "Chomchom", SWEET, "1 piece (60 g)", 60, 200, 4.0, 32.0, 6.5, 0.0, 30, "🍡", "vegetarian dairy sweet", "chomchom,sweet,dessert,mishti"),
        f("kalojam", "Kalojam", SWEET, "1 piece (50 g)", 50, 190, 3.0, 28.0, 7.5, 0.0, 25, "🟤", "vegetarian dairy sweet fried", "kalojam,gulab jamun,sweet,dessert"),
        f("shondesh", "Shondesh", SWEET, "1 piece (30 g)", 30, 110, 3.5, 15.0, 4.0, 0.0, 20, "🍥", "vegetarian dairy sweet", "sandesh,shondesh,sweet,dessert"),
        f("mishti_doi", "Mishti doi", SWEET, "1 cup (100 g)", 100, 136, 4.0, 21.0, 4.0, 0.0, 40, "🍮", "vegetarian dairy sweet", "mishti doi,sweet yogurt,yogurt,dessert"),
        f("payesh", "Payesh", SWEET, "1 bowl (150 g)", 150, 230, 6.0, 35.0, 7.5, 0.5, 40, "🍚", "vegetarian dairy sweet", "payesh,kheer,rice pudding,dessert"),
        f("jilapi", "Jilapi", SWEET, "2 pieces (50 g)", 50, 204, 1.5, 35.0, 6.5, 0.3, 20, "🥨", "vegetarian gluten fried sweet", "jilapi,jalebi,sweet"),
        f("suji_halua", "Suji halua", SWEET, "1 bowl (100 g)", 100, 300, 4.0, 40.0, 14.0, 1.0, 25, "🍮", "vegetarian dairy gluten sweet nuts", "halua,halwa,semolina,dessert"),
        f("firni", "Firni", SWEET, "1 bowl (150 g)", 150, 220, 6.0, 32.0, 7.5, 0.3, 50, "🍮", "vegetarian dairy sweet nuts", "firni,pudding,dessert"),
        f("sponge_cake", "Cake slice", SWEET, "1 slice (60 g)", 60, 230, 3.5, 32.0, 10.0, 0.5, 60, "🍰", "vegetarian egg dairy gluten sweet", "cake,pastry,dessert"),
        f("chocolate_milk_bar", "Milk chocolate bar", SWEET, "1 bar (40 g)", 40, 215, 3.0, 24.0, 12.0, 1.5, 100, "🍫", "vegetarian dairy sweet", "chocolate,candy,bar"),
        f("dark_chocolate", "Dark chocolate (70%)", SWEET, "2 squares (20 g)", 20, 120, 1.6, 9.0, 8.5, 2.2, 60, "🍫", "vegan vegetarian sweet", "chocolate,dark chocolate"),
        f("ice_cream", "Ice cream", SWEET, "1 scoop (70 g)", 70, 145, 2.5, 17.0, 7.5, 0.5, 60, "🍨", "vegetarian dairy sweet", "ice cream,dessert,gelato"),
        f("laddu", "Boondi laddu", SWEET, "1 piece (40 g)", 40, 180, 3.0, 22.0, 9.0, 0.5, 20, "🟠", "vegetarian dairy sweet fried", "laddu,ladoo,sweet"),
        f("doughnut", "Doughnut", SWEET, "1 piece (60 g)", 60, 250, 4.0, 30.0, 13.0, 1.0, 80, "🍩", "vegetarian egg dairy gluten fried sweet", "donut,doughnut,pastry"),
        f("custard", "Custard / pudding", SWEET, "1 bowl (150 g)", 150, 180, 5.0, 27.0, 5.5, 0.0, 40, "🍮", "vegetarian dairy egg sweet", "custard,pudding,caramel,dessert"),
        f("falooda", "Falooda", SWEET, "1 glass (300 g)", 300, 400, 9.0, 62.0, 13.0, 1.0, 150, "🍧", "vegetarian dairy sweet nuts", "falooda,dessert,ice cream,drink"),
        f("brownie", "Chocolate brownie", SWEET, "1 piece (60 g)", 60, 260, 3.5, 34.0, 12.5, 1.5, 90, "🍫", "vegetarian egg dairy gluten sweet", "brownie,chocolate,cake,dessert"),
        f("kulfi", "Malai kulfi", SWEET, "1 stick (70 g)", 70, 160, 4.0, 18.0, 8.0, 0.0, 40, "🍦", "vegetarian dairy sweet nuts", "kulfi,ice cream,dessert")
    )

    // ---------- Drinks (grams = ml) ----------
    private val drinks = listOf(
        f("milk_tea", "Cha (milk & sugar)", DRINK, "1 cup (150 ml)", 150, 75, 1.5, 12.0, 2.3, 0.0, 12, "☕", "vegetarian dairy sweet", "tea,chai,cha,milk tea,cup"),
        f("black_tea", "Lal cha, no sugar", DRINK, "1 cup (150 ml)", 150, 2, 0.0, 0.5, 0.0, 0.0, 5, "🍵", "vegan vegetarian low_cal", "tea,black tea,red tea,cup"),
        f("lemon_tea", "Lebu cha (1 tsp sugar)", DRINK, "1 cup (150 ml)", 150, 20, 0.0, 5.0, 0.0, 0.0, 10, "🍋", "vegan vegetarian low_cal", "tea,lemon tea,cup"),
        f("green_tea", "Green tea", DRINK, "1 cup (200 ml)", 200, 2, 0.0, 0.4, 0.0, 0.0, 10, "🍵", "vegan vegetarian low_cal", "green tea,tea,cup"),
        f("black_coffee", "Black coffee / americano", DRINK, "1 cup (240 ml)", 240, 5, 0.3, 0.0, 0.1, 0.0, 150, "☕", "vegan vegetarian low_cal", "coffee,americano,espresso,cup"),
        f("cappuccino", "Cappuccino", DRINK, "1 cup (240 ml)", 240, 120, 6.5, 10.0, 6.0, 0.0, 250, "☕", "vegetarian dairy", "coffee,cappuccino,cup,espresso"),
        f("latte", "Café latte", DRINK, "1 large (350 ml)", 350, 190, 10.0, 15.0, 10.0, 0.0, 300, "☕", "vegetarian dairy", "coffee,latte,cup"),
        f("iced_coffee", "Iced coffee, sweetened", DRINK, "1 glass (350 ml)", 350, 218, 5.0, 35.0, 6.5, 0.0, 250, "🧋", "vegetarian dairy sweet", "coffee,iced coffee,cold coffee"),
        f("instant_coffee", "Instant coffee with milk & sugar", DRINK, "1 cup (150 ml)", 150, 70, 2.0, 10.0, 2.5, 0.0, 20, "☕", "vegetarian dairy sweet", "coffee,instant coffee,cup"),
        f("lassi", "Lassi, sweet", DRINK, "1 glass (250 ml)", 250, 218, 7.0, 34.0, 6.0, 0.0, 60, "🥛", "vegetarian dairy sweet", "lassi,yogurt drink,smoothie"),
        f("borhani", "Borhani", DRINK, "1 glass (250 ml)", 250, 90, 4.5, 12.0, 2.8, 0.0, 50, "🥛", "vegetarian dairy spicy", "borhani,yogurt drink,buttermilk"),
        f("matha", "Matha / ghol (buttermilk)", DRINK, "1 glass (250 ml)", 250, 58, 3.5, 6.0, 2.2, 0.0, 30, "🥛", "vegetarian dairy low_cal", "buttermilk,matha,ghol,lassi"),
        f("cola", "Cola", DRINK, "1 glass (250 ml)", 250, 105, 0.0, 26.5, 0.0, 0.0, 40, "🥤", "vegan vegetarian sweet", "cola,soda,soft drink,coke"),
        f("cola_500", "Cola, bottle", DRINK, "1 bottle (500 ml)", 500, 210, 0.0, 53.0, 0.0, 0.0, 60, "🥤", "vegan vegetarian sweet", "cola,soda,soft drink,bottle"),
        f("diet_cola", "Diet / zero cola", DRINK, "1 can (250 ml)", 250, 1, 0.0, 0.0, 0.0, 0.0, 50, "🥤", "vegan vegetarian low_cal", "cola,diet,zero,soda"),
        f("mango_drink", "Mango juice drink (packaged)", DRINK, "1 pack (250 ml)", 250, 128, 0.0, 32.0, 0.0, 0.0, 40, "🧃", "vegan vegetarian sweet", "juice,mango juice,drink,pack"),
        f("orange_juice", "Fresh orange / malta juice", DRINK, "1 glass (250 ml)", 250, 112, 1.7, 25.0, 0.5, 0.5, 120, "🧃", "vegan vegetarian", "juice,orange juice,malta"),
        f("sugarcane_juice", "Sugarcane juice (akher rosh)", DRINK, "1 glass (250 ml)", 250, 180, 0.0, 45.0, 0.0, 0.0, 30, "🥤", "vegan vegetarian sweet", "sugarcane,juice,akh"),
        f("lemon_sharbat", "Lebur shorbot (with sugar)", DRINK, "1 glass (250 ml)", 250, 60, 0.0, 15.0, 0.0, 0.0, 15, "🍋", "vegan vegetarian sweet", "lemonade,lemon,sharbat,shorbot"),
        f("coconut_water", "Daab (coconut water)", DRINK, "1 coconut (300 ml)", 300, 57, 2.0, 11.0, 0.6, 3.0, 120, "🥥", "vegan vegetarian low_cal", "coconut water,daab,coconut"),
        f("energy_drink", "Energy drink", DRINK, "1 can (250 ml)", 250, 110, 0.0, 27.5, 0.0, 0.0, 80, "⚡", "vegan vegetarian sweet", "energy drink,can,soda"),
        f("rooh_afza", "Rooh Afza / sharbat", DRINK, "1 glass (250 ml)", 250, 100, 0.0, 25.0, 0.0, 0.0, 20, "🍹", "vegan vegetarian sweet", "sharbat,syrup,rose drink"),
        f("whey_water", "Protein shake (whey + water)", DRINK, "1 scoop in 300 ml", 330, 121, 24.0, 3.0, 1.5, 0.0, 150, "🥤", "vegetarian dairy high_protein", "protein shake,whey,shake"),
        f("whey_milk", "Protein shake with milk", DRINK, "1 scoop + 250 ml milk", 280, 270, 32.0, 15.0, 9.0, 0.0, 180, "🥤", "vegetarian dairy high_protein", "protein shake,whey,milkshake"),
        f("banana_smoothie", "Banana smoothie", DRINK, "1 glass (300 ml)", 300, 222, 8.0, 38.0, 4.5, 3.0, 80, "🍌", "vegetarian dairy", "smoothie,banana,shake"),
        f("milkshake", "Chocolate milkshake", DRINK, "1 glass (350 ml)", 350, 398, 10.0, 58.0, 14.0, 1.0, 220, "🥤", "vegetarian dairy sweet", "milkshake,shake,chocolate"),
        f("soy_milk", "Soy milk, unsweetened", DRINK, "1 glass (250 ml)", 250, 99, 7.0, 8.0, 4.3, 1.0, 120, "🥛", "vegan vegetarian soy", "soy milk,milk,plant milk")
    )

    // ---------- Fast food & restaurant ----------
    private val fastFood = listOf(
        f("beef_burger", "Beef burger", FAST_FOOD, "1 burger (200 g)", 200, 516, 26.0, 40.0, 28.0, 2.0, 350, "🍔", "beef gluten dairy egg", "burger,hamburger,beef,sandwich"),
        f("chicken_burger", "Crispy chicken burger", FAST_FOOD, "1 burger (180 g)", 180, 480, 22.0, 44.0, 24.0, 2.0, 280, "🍔", "chicken gluten fried egg", "burger,chicken,sandwich"),
        f("pizza_slice", "Pizza slice (chicken & cheese)", FAST_FOOD, "1 slice (110 g)", 110, 292, 12.0, 34.0, 12.0, 2.0, 180, "🍕", "chicken dairy gluten", "pizza,slice,cheese"),
        f("fried_chicken", "Fried chicken", FAST_FOOD, "1 piece (130 g)", 130, 334, 22.0, 12.0, 22.0, 0.5, 180, "🍗", "chicken fried gluten", "fried chicken,chicken,drumstick,crispy"),
        f("fries", "French fries", FAST_FOOD, "medium (117 g)", 117, 363, 4.0, 44.0, 19.0, 4.0, 150, "🍟", "vegan vegetarian fried", "fries,french fries,chips,potato"),
        f("chowmein", "Chicken chowmein", FAST_FOOD, "1 plate (250 g)", 250, 428, 16.0, 55.0, 16.0, 3.0, 200, "🍜", "chicken egg gluten soy", "noodle,chowmein,chow mein,chinese"),
        f("instant_noodles", "Instant noodles", FAST_FOOD, "1 pack (70 g dry)", 300, 310, 6.5, 43.0, 12.5, 2.0, 30, "🍜", "vegetarian gluten fried", "noodle,instant noodles,ramen,maggi"),
        f("club_sandwich", "Club sandwich", FAST_FOOD, "1 sandwich (200 g)", 200, 450, 25.0, 38.0, 22.0, 2.5, 250, "🥪", "chicken egg gluten dairy", "sandwich,club sandwich"),
        f("egg_sandwich", "Egg sandwich", FAST_FOOD, "1 sandwich (130 g)", 130, 289, 13.0, 30.0, 13.0, 2.0, 80, "🥪", "vegetarian egg gluten", "sandwich,egg"),
        f("grilled_chicken_sandwich", "Grilled chicken sandwich (whole wheat)", FAST_FOOD, "1 sandwich (180 g)", 180, 326, 28.0, 34.0, 8.5, 5.0, 220, "🥪", "chicken gluten high_protein", "sandwich,chicken,grilled,whole wheat"),
        f("shawarma", "Chicken shawarma", FAST_FOOD, "1 roll (250 g)", 250, 517, 28.0, 45.0, 25.0, 3.0, 200, "🌯", "chicken gluten dairy", "shawarma,wrap,roll,chicken"),
        f("chicken_wings", "Chicken wings", FAST_FOOD, "6 pieces (180 g)", 180, 481, 36.0, 10.0, 33.0, 0.5, 300, "🍗", "chicken fried spicy", "wings,chicken wings,chicken"),
        f("chicken_nuggets", "Chicken nuggets", FAST_FOOD, "6 pieces (100 g)", 100, 290, 15.0, 16.0, 18.5, 1.0, 200, "🍗", "chicken fried gluten", "nuggets,chicken,fried"),
        f("sub_sandwich", "Chicken sub, 6-inch", FAST_FOOD, "1 sub (230 g)", 230, 374, 25.0, 46.0, 10.0, 4.0, 350, "🥖", "chicken gluten", "sub,sandwich,baguette,hoagie"),
        f("caesar_salad", "Chicken caesar salad", FAST_FOOD, "1 bowl (250 g)", 250, 384, 28.0, 14.0, 24.0, 3.0, 350, "🥗", "chicken dairy egg gluten", "salad,caesar,chicken"),
        f("momo", "Chicken momo, steamed", FAST_FOOD, "6 pieces (150 g)", 150, 268, 15.0, 33.0, 8.5, 1.5, 180, "🥟", "chicken gluten", "momo,dumpling,dimsum"),
        f("thai_soup", "Thai soup (restaurant)", FAST_FOOD, "1 bowl (300 ml)", 300, 178, 12.0, 18.0, 6.5, 1.0, 150, "🍲", "chicken seafood egg", "soup,thai soup,tom yum"),
        f("corn_soup", "Chicken corn soup", FAST_FOOD, "1 bowl (250 ml)", 250, 150, 8.0, 18.0, 5.0, 1.0, 120, "🍲", "chicken egg", "soup,corn soup,chicken"),
        f("hot_dog", "Hot dog", FAST_FOOD, "1 hot dog (100 g)", 100, 290, 10.0, 24.0, 17.0, 1.0, 120, "🌭", "chicken gluten", "hot dog,sausage,bun"),
        f("chicken_pizza_full", "Pizza, medium (8\")", FAST_FOOD, "4 slices (440 g)", 440, 1170, 48.0, 136.0, 48.0, 8.0, 650, "🍕", "chicken dairy gluten", "pizza,whole pizza,cheese")
    )

    // ---------- The household's staples & favourite dishes (match the "core" recipes) ----------
    private val core = listOf(
        f("lal_atta_ruti", "Lal atta ruti (brown atta)", BREAD, "1 piece (40 g)", 40, 105, 3.8, 21.0, 0.7, 3.5, 5, "🫓", "vegan vegetarian gluten high_fiber", "ruti,roti,chapati,lal atta,brown atta,whole wheat,ata roti"),
        f("egg_brown_toast", "Egg on brown toast", BREAKFAST, "1 slice + 1 egg (80 g)", 80, 150, 9.5, 12.5, 6.5, 2.0, 22, "🍳", "vegetarian egg gluten high_protein", "egg toast,toast,egg,brown bread"),
        f("greek_yogurt_bowl", "Greek yogurt bowl with fruit & basil seeds", BREAKFAST, "1 bowl (250 g)", 250, 260, 17.0, 30.0, 8.0, 5.0, 150, "🥣", "vegetarian dairy nuts high_protein", "yogurt,greek yogurt,fruit bowl,basil seed,sabja,parfait"),
        f("tuna_salad_bread", "Tuna salad on brown bread", FISH, "2 slices + tuna (220 g)", 220, 395, 41.0, 31.0, 9.0, 5.5, 300, "🥪", "fish dairy gluten high_protein", "tuna,sandwich,tuna salad,brown bread,toast"),
        f("chicken_veg_plate", "Grilled chicken with vegetables", MEAT, "1 plate (350 g)", 350, 375, 47.0, 15.0, 12.0, 5.0, 120, "🍗", "chicken high_protein", "chicken,grilled chicken,vegetables,chicken and veg"),
        f("ruti_chicken_veg", "2 lal atta ruti with chicken & veg curry", CURRY, "1 plate (400 g)", 400, 585, 41.0, 68.0, 16.0, 12.0, 85, "🫓", "chicken gluten high_protein high_fiber", "ruti,roti,chicken curry,vegetables,chapati"),
        f("thai_papaya_salad", "Thai papaya salad (som tam)", VEG, "1 plate (200 g)", 200, 165, 6.0, 24.0, 6.0, 6.0, 70, "🥗", "fish nuts spicy low_cal high_fiber", "som tam,papaya salad,thai salad,green papaya,salad"),
        f("salsa_salad", "Salsa salad", VEG, "1 bowl (200 g)", 200, 140, 4.0, 20.0, 5.5, 4.5, 55, "🍅", "vegan vegetarian low_cal high_fiber", "salsa,salad,tomato,corn"),
        f("coleslaw_yogurt", "Healthy coleslaw", VEG, "1 bowl (200 g)", 200, 110, 6.5, 16.0, 2.0, 5.0, 60, "🥬", "vegetarian dairy low_cal high_fiber", "coleslaw,slaw,cabbage,salad"),
        f("cheese_omelette", "Cheese omelette", EGG_DAIRY, "2 eggs + 20 g cheese (140 g)", 140, 270, 18.0, 2.0, 21.0, 0.3, 60, "🧀", "vegetarian egg dairy high_protein", "omelette,omelet,cheese omelette,egg,cheese"),
        f("scrambled_eggs", "Scrambled eggs", EGG_DAIRY, "2 eggs (120 g)", 120, 185, 13.0, 1.5, 14.0, 0.0, 33, "🍳", "vegetarian egg dairy high_protein", "scrambled eggs,scrambled egg,egg,scramble"),
        f("devilled_eggs", "Devilled eggs", EGG_DAIRY, "4 halves (2 eggs, 110 g)", 110, 160, 14.0, 2.0, 10.0, 0.2, 45, "🥚", "vegetarian egg dairy high_protein low_cal", "devilled eggs,deviled eggs,stuffed eggs,egg"),
        f("chicken_dumplings", "Steamed chicken dumplings (home-made)", SNACK, "10 pieces (250 g)", 250, 470, 36.0, 50.0, 13.0, 3.0, 90, "🥟", "chicken gluten soy high_protein", "dumpling,dumplings,momo,dimsum,steamed"),
        f("japanese_curry", "Japanese chicken curry with rice", CURRY, "1 plate (450 g)", 450, 630, 38.0, 85.0, 16.0, 7.0, 120, "🍛", "chicken gluten soy", "japanese curry,curry rice,kare,chicken curry,curry"),
        f("miso_soup", "Miso soup with tofu", VEG, "1 bowl (300 ml)", 300, 95, 9.0, 4.0, 4.5, 1.0, 95, "🍜", "vegan vegetarian soy low_cal", "miso,miso soup,soup,tofu,japanese"),
        f("palak_paneer", "Palak paneer (lighter)", CURRY, "1 bowl (220 g)", 220, 330, 18.0, 12.0, 24.0, 5.0, 80, "🥬", "vegetarian dairy high_protein", "palak paneer,saag paneer,spinach,paneer,palong"),
        f("tandoori_combo", "Tandoori chicken, salsa & 2 ruti", MEAT, "1 plate (450 g)", 450, 640, 56.0, 66.0, 15.0, 11.0, 120, "🍽️", "chicken dairy gluten spicy high_protein high_fiber", "tandoori,chicken,ruti,salsa,combo"),
        f("psyllium_water", "Isabgol (psyllium husk) in water", DRINK, "1 tsp in a 250 ml glass", 255, 18, 0.1, 4.5, 0.0, 3.5, 4, "🥛", "vegan vegetarian high_fiber low_cal", "isabgol,isabgul,psyllium,bhushi,husk,fibre"),
        f("basil_seed_water", "Basil-seed (sabja) water", DRINK, "1 tsp soaked in a 250 ml glass", 255, 18, 0.6, 2.4, 1.0, 1.6, 4, "🌱", "vegan vegetarian high_fiber low_cal", "basil seed,basil seeds,sabja,tokma,falooda seed")
    )

    val foods: List<Food> = grains + curriesDal + fish + meat + eggDairyVeg + fruitNuts + snacks + sweets + drinks + fastFood + core

    private val index: Map<String, Food> by lazy { foods.associateBy { it.id } }

    fun byId(id: String): Food? = index[id]
}
