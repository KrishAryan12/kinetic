# Phase 6: Food

## What to look at
1. **Log → Meal** opens "Add a meal". Your options are Take photo, From gallery, Type it in, or Scan barcode.
2. **Photo.** Gemini Nano reads the photo on the phone and lists the dishes and portions it sees. The first time,
   it may need a one-time download (there's a button for it). You then get **Check your meal**:
   - Each item shows its calorie range, grams with −/+ steppers, what the model called it, its confidence, and
     where the numbers came from.
   - "Not this" swaps the dish and "Remove" drops it. Anything the model saw that isn't in the food table asks you
     to choose a dish or skip it.
   - The total is shown as a range, with protein, carbs and fat. Nothing is saved until you tap **Save meal**.
3. **Your corrections stick.** A dish you pick or enter is saved as yours, and the model's name for it becomes an
   alias, so the next photo of mom's dal finds your dal.
4. **Barcode.** Switch on "Barcode lookup" first; it's off by default. Only the barcode number goes to Open Food
   Facts.
5. **Repeat from yesterday:** one tap copies a meal from yesterday to today at the same time.
6. **Photos** are kept in Kinetic's private storage, and you can remove the photo from any meal.

## Honest notes
- The calorie numbers come from your saved dishes first, then a **starter table of approximate typical values**.
- I couldn't bundle IFCT 2017: ICMR-NIN reserves all rights. INDB is derived from IFCT and has no licence, so it's
  out too. If you'd like the official values, NIN sells or distributes IFCT on request. Entering your regular
  dishes once each is the most accurate option anyway.
- I haven't run Gemini Nano on your phone. Wireless adb dropped before I could install this build. The PROMPT's
  20-real-meal accuracy test is still to do.

## Tested
- 127 unit tests in total. New ones cover the starter table's consistency, search and aliases, model-reply
  parsing (JSON and fallbacks), portion logic, calorie ranges, Open Food Facts parsing and the request (barcode
  digits only), meal save, saved-dish priority, repeat, and photo deletion.

## Not tested
- The camera, the gallery picker, the barcode scanner UI and Gemini Nano on the Pixel.
