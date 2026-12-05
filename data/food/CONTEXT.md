# data/food: meal recognition and barcodes

**Owns:** `FoodRecognizer.kt` (on-device model via ML Kit GenAI) and `OpenFoodFacts.kt` (barcode lookup, off by
default, sends the barcode digits only).

**May depend on:** `:analytics`. **Check:** `./gradlew :data-food:testDebugUnitTest` (`OpenFoodFactsTest`).
