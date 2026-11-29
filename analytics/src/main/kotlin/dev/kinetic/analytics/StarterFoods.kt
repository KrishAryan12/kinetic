package dev.kinetic.analytics

/**
 * Kinetic starter table v1: approximate per-100 g values for common home-style dishes, compiled by the developer
 * as typical values. NOT taken from IFCT (whose licence doesn't allow bundling) and not a lab measurement.
 * Every entry is shown as "approximate", calories always as a range, and your own saved dishes take priority.
 * Columns: id, name, aliases, kcal, protein, carbs, fat (per 100 g), portion name, portion grams, spread.
 */
object StarterFoods {
    const val VERSION = 1
    private fun d(id: String, name: String, aliases: String, kcal: Double, p: Double, c: Double, f: Double, portion: String, g: Double, spread: Double = 0.25) =
        Dish("s:$id", name, aliases.split(',').map { it.trim() }.filter { it.isNotEmpty() }, kcal, p, c, f, portion, g, spread, FoodSource.STARTER)

    val all: List<Dish> = listOf(
        // Breads
        d("roti", "Roti", "chapati, phulka, chapathi, fulka", 297.0, 9.8, 55.0, 3.7, "1 roti (40 g)", 40.0, 0.2),
        d("paratha", "Plain paratha", "parantha, lachha paratha", 320.0, 7.0, 45.0, 13.0, "1 paratha (80 g)", 80.0, 0.3),
        d("aloo_paratha", "Aloo paratha", "potato paratha", 260.0, 5.5, 36.0, 10.5, "1 paratha (120 g)", 120.0, 0.3),
        d("naan", "Naan", "butter naan, garlic naan", 300.0, 9.0, 50.0, 7.0, "1 naan (90 g)", 90.0, 0.25),
        d("puri", "Puri", "poori", 380.0, 7.0, 45.0, 19.0, "1 puri (25 g)", 25.0, 0.3),
        d("bhatura", "Bhatura", "bhature", 360.0, 7.5, 46.0, 16.0, "1 bhatura (80 g)", 80.0, 0.3),
        d("bread", "Bread slice", "white bread, brown bread, toast", 265.0, 9.0, 49.0, 3.2, "1 slice (28 g)", 28.0, 0.15),
        // Rice
        d("rice", "Steamed rice", "plain rice, white rice, chawal, boiled rice", 130.0, 2.7, 28.0, 0.3, "1 plate (200 g)", 200.0, 0.2),
        d("jeera_rice", "Jeera rice", "cumin rice", 165.0, 3.0, 28.0, 4.5, "1 plate (200 g)", 200.0, 0.25),
        d("veg_biryani", "Veg biryani", "vegetable biryani, veg pulao, pulao, pulav", 170.0, 3.8, 26.0, 5.5, "1 plate (250 g)", 250.0, 0.3),
        d("chicken_biryani", "Chicken biryani", "biryani, hyderabadi biryani, dum biryani", 200.0, 9.5, 22.0, 8.0, "1 plate (300 g)", 300.0, 0.3),
        d("curd_rice", "Curd rice", "dahi chawal, thayir sadam", 120.0, 3.5, 18.0, 3.5, "1 bowl (200 g)", 200.0, 0.25),
        d("lemon_rice", "Lemon rice", "chitranna", 175.0, 3.0, 28.0, 5.5, "1 plate (200 g)", 200.0, 0.25),
        d("khichdi", "Khichdi", "khichri, dal khichdi", 125.0, 4.5, 20.0, 3.0, "1 bowl (250 g)", 250.0, 0.25),
        d("fried_rice", "Fried rice", "veg fried rice, egg fried rice", 175.0, 4.0, 27.0, 5.5, "1 plate (250 g)", 250.0, 0.3),
        // Dals and legumes
        d("dal", "Dal", "dal tadka, yellow dal, toor dal, arhar dal, moong dal, masoor dal, dal fry", 105.0, 5.5, 13.0, 3.5, "1 katori (150 g)", 150.0, 0.3),
        d("dal_makhani", "Dal makhani", "maa ki dal, black dal", 150.0, 5.5, 13.0, 8.5, "1 katori (150 g)", 150.0, 0.3),
        d("rajma", "Rajma", "rajma masala, kidney bean curry", 125.0, 5.5, 15.0, 4.5, "1 katori (150 g)", 150.0, 0.3),
        d("chole", "Chole", "chana masala, chickpea curry, chhole", 150.0, 6.0, 18.0, 6.0, "1 katori (150 g)", 150.0, 0.3),
        d("sambar", "Sambar", "sambhar", 70.0, 3.0, 9.0, 2.5, "1 katori (150 g)", 150.0, 0.3),
        d("rasam", "Rasam", "saaru", 35.0, 1.2, 5.0, 1.2, "1 katori (150 g)", 150.0, 0.3),
        d("kadhi", "Kadhi", "kadhi pakora, punjabi kadhi", 95.0, 3.0, 8.0, 5.5, "1 katori (150 g)", 150.0, 0.3),
        // Vegetable curries
        d("paneer_butter_masala", "Paneer butter masala", "paneer makhani, shahi paneer", 230.0, 9.0, 9.0, 18.0, "1 katori (150 g)", 150.0, 0.3),
        d("palak_paneer", "Palak paneer", "saag paneer", 160.0, 8.0, 6.0, 12.0, "1 katori (150 g)", 150.0, 0.3),
        d("kadai_paneer", "Kadai paneer", "paneer bhurji, matar paneer", 190.0, 9.0, 8.0, 14.0, "1 katori (150 g)", 150.0, 0.3),
        d("aloo_gobi", "Aloo gobi", "aloo gobhi, gobi sabzi", 105.0, 2.5, 12.0, 5.5, "1 katori (150 g)", 150.0, 0.3),
        d("aloo_sabzi", "Aloo sabzi", "potato curry, aloo bhaji, jeera aloo, batata bhaji", 120.0, 2.0, 16.0, 5.5, "1 katori (150 g)", 150.0, 0.3),
        d("bhindi", "Bhindi masala", "okra, bhindi fry, lady finger", 110.0, 2.5, 9.0, 7.0, "1 katori (120 g)", 120.0, 0.3),
        d("mixed_veg", "Mixed veg sabzi", "mix veg, vegetable curry, sabzi, sabji, poriyal", 95.0, 2.5, 9.0, 5.5, "1 katori (150 g)", 150.0, 0.35),
        d("baingan", "Baingan bharta", "brinjal, eggplant curry", 95.0, 2.0, 8.0, 6.0, "1 katori (150 g)", 150.0, 0.3),
        d("malai_kofta", "Malai kofta", "kofta curry", 210.0, 5.0, 12.0, 16.0, "1 katori (150 g)", 150.0, 0.3),
        // Non-veg
        d("butter_chicken", "Butter chicken", "murgh makhani, chicken makhani", 200.0, 14.0, 6.0, 13.0, "1 katori (150 g)", 150.0, 0.3),
        d("chicken_curry", "Chicken curry", "chicken masala, kadai chicken, chicken gravy", 165.0, 15.0, 5.0, 9.5, "1 katori (150 g)", 150.0, 0.3),
        d("tandoori_chicken", "Tandoori chicken", "chicken tikka, grilled chicken", 165.0, 25.0, 3.0, 6.0, "2 pieces (150 g)", 150.0, 0.25),
        d("mutton_curry", "Mutton curry", "rogan josh, goat curry, mutton masala", 200.0, 15.0, 4.0, 14.0, "1 katori (150 g)", 150.0, 0.3),
        d("fish_curry", "Fish curry", "machli, meen curry, fish masala", 135.0, 13.0, 4.0, 7.5, "1 katori (150 g)", 150.0, 0.3),
        d("fish_fry", "Fish fry", "fried fish", 220.0, 20.0, 6.0, 13.0, "1 piece (100 g)", 100.0, 0.3),
        d("egg_curry", "Egg curry", "anda curry", 150.0, 8.5, 5.0, 11.0, "2 eggs with gravy (200 g)", 200.0, 0.3),
        d("boiled_egg", "Boiled egg", "egg, anda", 155.0, 12.6, 1.1, 10.6, "1 egg (50 g)", 50.0, 0.1),
        d("omelette", "Omelette", "masala omelette, egg bhurji, scrambled eggs", 180.0, 11.0, 2.0, 14.0, "2-egg omelette (120 g)", 120.0, 0.25),
        // South Indian / breakfast
        d("idli", "Idli", "idly", 130.0, 4.0, 27.0, 0.5, "2 idlis (100 g)", 100.0, 0.2),
        d("dosa", "Plain dosa", "dosai", 165.0, 3.8, 26.0, 5.0, "1 dosa (90 g)", 90.0, 0.3),
        d("masala_dosa", "Masala dosa", "masala dosai", 175.0, 3.5, 25.0, 7.0, "1 dosa (180 g)", 180.0, 0.3),
        d("vada", "Medu vada", "vadai, uddina vada", 290.0, 9.0, 28.0, 16.0, "1 vada (50 g)", 50.0, 0.3),
        d("upma", "Upma", "rava upma, uppittu", 150.0, 3.5, 22.0, 5.5, "1 plate (200 g)", 200.0, 0.3),
        d("poha", "Poha", "kanda poha, aval, chivda", 160.0, 3.0, 27.0, 4.5, "1 plate (180 g)", 180.0, 0.3),
        d("uttapam", "Uttapam", "uthappam", 170.0, 4.5, 27.0, 5.0, "1 uttapam (150 g)", 150.0, 0.3),
        d("coconut_chutney", "Coconut chutney", "chutney, nariyal chutney", 200.0, 2.5, 8.0, 18.0, "2 tbsp (40 g)", 40.0, 0.35),
        d("pongal", "Ven pongal", "pongal", 155.0, 4.5, 22.0, 5.5, "1 bowl (200 g)", 200.0, 0.3),
        // Snacks / street food
        d("samosa", "Samosa", "aloo samosa", 300.0, 5.0, 32.0, 17.0, "1 samosa (80 g)", 80.0, 0.3),
        d("pakora", "Pakora", "pakoda, bhajji, bhaji, onion pakoda", 320.0, 7.0, 28.0, 20.0, "5 pieces (100 g)", 100.0, 0.35),
        d("pav_bhaji", "Pav bhaji", "bhaji pav", 190.0, 4.5, 26.0, 7.5, "1 plate (2 pav + bhaji, 300 g)", 300.0, 0.3),
        d("vada_pav", "Vada pav", "wada pav", 280.0, 6.0, 38.0, 11.0, "1 vada pav (130 g)", 130.0, 0.3),
        d("pani_puri", "Pani puri", "golgappa, puchka", 180.0, 3.5, 30.0, 5.0, "6 pieces (120 g)", 120.0, 0.35),
        d("dhokla", "Dhokla", "khaman", 160.0, 6.0, 25.0, 4.0, "4 pieces (100 g)", 100.0, 0.25),
        d("momos", "Momos", "dumplings, veg momos, chicken momos", 200.0, 7.0, 28.0, 6.5, "6 pieces (150 g)", 150.0, 0.3),
        d("maggi", "Instant noodles", "maggi, noodles", 190.0, 4.5, 27.0, 7.5, "1 packet cooked (220 g)", 220.0, 0.2),
        d("chips", "Potato chips", "wafers, crisps", 540.0, 6.5, 53.0, 34.0, "1 small pack (50 g)", 50.0, 0.1),
        d("biscuits", "Biscuits", "cookies, marie, parle g", 450.0, 7.0, 72.0, 15.0, "4 biscuits (30 g)", 30.0, 0.2),
        // Dairy / sides
        d("curd", "Curd", "dahi, yogurt, yoghurt", 60.0, 3.5, 4.7, 3.3, "1 katori (150 g)", 150.0, 0.15),
        d("raita", "Raita", "boondi raita, cucumber raita", 70.0, 3.0, 6.0, 3.5, "1 katori (120 g)", 120.0, 0.25),
        d("paneer", "Paneer", "cottage cheese", 300.0, 18.0, 3.5, 24.0, "100 g", 100.0, 0.15),
        d("milk", "Milk", "doodh, toned milk", 60.0, 3.2, 4.8, 3.2, "1 glass (250 ml)", 250.0, 0.15),
        d("salad", "Green salad", "salad, kachumber, cucumber, tomato onion salad", 25.0, 1.0, 5.0, 0.2, "1 bowl (100 g)", 100.0, 0.3),
        d("pickle", "Pickle", "achar", 200.0, 1.5, 8.0, 18.0, "1 tbsp (15 g)", 15.0, 0.4),
        d("papad", "Papad", "papadum, appalam", 370.0, 22.0, 55.0, 4.0, "1 papad (12 g)", 12.0, 0.3),
        // Drinks
        d("chai", "Chai with milk and sugar", "tea, masala chai, cutting chai", 50.0, 1.5, 7.5, 1.6, "1 cup (150 ml)", 150.0, 0.3),
        d("coffee", "Filter coffee with milk", "coffee, cappuccino, latte", 55.0, 2.0, 6.5, 2.2, "1 cup (150 ml)", 150.0, 0.3),
        d("lassi", "Sweet lassi", "lassi", 95.0, 3.0, 15.0, 2.8, "1 glass (250 ml)", 250.0, 0.3),
        d("buttermilk", "Buttermilk", "chaas, chhach, mor", 25.0, 1.5, 2.5, 1.0, "1 glass (250 ml)", 250.0, 0.25),
        d("juice", "Fruit juice", "orange juice, mosambi juice, juice", 45.0, 0.5, 10.5, 0.1, "1 glass (250 ml)", 250.0, 0.2),
        d("soft_drink", "Soft drink", "cola, coke, pepsi, soda, thums up", 42.0, 0.0, 10.6, 0.0, "1 can (330 ml)", 330.0, 0.05),
        d("beer", "Beer", "lager", 43.0, 0.5, 3.6, 0.0, "1 pint (500 ml)", 500.0, 0.15),
        // Sweets
        d("gulab_jamun", "Gulab jamun", "jamun", 320.0, 4.5, 50.0, 12.0, "2 pieces (80 g)", 80.0, 0.3),
        d("rasgulla", "Rasgulla", "rosogolla", 185.0, 4.0, 38.0, 1.8, "2 pieces (100 g)", 100.0, 0.3),
        d("kheer", "Kheer", "payasam, rice pudding", 150.0, 4.0, 22.0, 5.0, "1 katori (150 g)", 150.0, 0.3),
        d("halwa", "Halwa", "sooji halwa, sheera, gajar halwa", 330.0, 4.0, 45.0, 15.0, "1 katori (100 g)", 100.0, 0.35),
        d("ladoo", "Ladoo", "laddu, besan ladoo, boondi ladoo", 450.0, 7.0, 55.0, 22.0, "1 ladoo (40 g)", 40.0, 0.3),
        d("ice_cream", "Ice cream", "kulfi", 210.0, 3.5, 24.0, 11.0, "1 scoop (70 g)", 70.0, 0.25),
        // Fruit / other
        d("banana", "Banana", "kela", 89.0, 1.1, 23.0, 0.3, "1 medium (120 g)", 120.0, 0.15),
        d("apple", "Apple", "seb", 52.0, 0.3, 14.0, 0.2, "1 medium (180 g)", 180.0, 0.15),
        d("mango", "Mango", "aam", 60.0, 0.8, 15.0, 0.4, "1 cup (165 g)", 165.0, 0.2),
        d("oats", "Oats porridge", "oatmeal, porridge, daliya", 85.0, 3.0, 14.0, 1.8, "1 bowl (250 g)", 250.0, 0.25),
        d("sandwich", "Veg sandwich", "sandwich, grilled sandwich", 220.0, 6.5, 30.0, 8.0, "1 sandwich (150 g)", 150.0, 0.3),
        d("pizza", "Pizza", "cheese pizza", 265.0, 11.0, 33.0, 10.0, "2 slices (200 g)", 200.0, 0.3),
        d("burger", "Burger", "veg burger, chicken burger", 250.0, 11.0, 28.0, 10.5, "1 burger (180 g)", 180.0, 0.3),
        d("nuts", "Mixed nuts", "almonds, cashews, peanuts, badam, kaju", 600.0, 20.0, 20.0, 50.0, "1 handful (30 g)", 30.0, 0.15),
    )
}
