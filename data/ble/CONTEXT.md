# data/ble: live heart rate over Bluetooth

**Owns:** `HeartRateBle.kt`, a standard Heart Rate Service (0x180D) client and its parser.

**May depend on:** coroutines only. **Check:** `./gradlew :data-ble:testDebugUnitTest` (`HrParserTest`).
