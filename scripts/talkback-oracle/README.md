# TalkBack oracle

`record.py` records what TalkBack says on an emulator for each accessibility legend pattern in
`sample-android/src/main/java/com/github/takahirom/roborazzi/sample/a11ylegend/A11yLegendPatterns.kt`.
The recordings are in `sample-android/src/test/resources/talkback-oracle`.

Record again when you add a pattern, change one, or want to check a newer TalkBack.

## Setup

1. Start an emulator with Google Play services (the recordings were made on API 36 with TalkBack
   16). The script talks to the emulator console on port 5554; set `EMULATOR_CONSOLE_PORT` for
   another one. The console needs `~/.emulator_console_auth_token`, which the emulator creates.
2. Turn on TalkBack in Settings > Accessibility > TalkBack, and press Allow.
3. In TalkBack settings > Advanced settings > Developer settings, set Log output level to VERBOSE.
   The script reads what TalkBack says and hints from logcat.
4. Build and install the patterns:

   ```sh
   ./gradlew :sample-android:assembleDebugAndroidTest
   adb install -r sample-android/build/outputs/apk/androidTest/debug/sample-android-debug-androidTest.apk
   ```

## Record

```sh
python3 -I scripts/talkback-oracle/record.py          # every pattern
python3 -I scripts/talkback-oracle/record.py B4 C9    # some patterns
```

For each pattern the script opens the pattern, moves the TalkBack focus to the first element, and
swipes right until the focus stays or wraps to the first element. It writes one line per focus
stop: `<number>. <spoken text> | <hint>`.

Touches are sent through the emulator console, because TalkBack ignores the ones from
`adb shell input`.

## Limits

- The script stops when TalkBack says the same text twice in a row, so two adjacent elements with
  the same text end the recording early. Give the elements of a pattern different texts.
- Turn TalkBack off when done: `adb shell settings delete secure enabled_accessibility_services`.
