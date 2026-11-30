# TalkBack oracle

`record.py` records what TalkBack says on an emulator for each accessibility legend pattern in
`sample-android/src/main/java/com/github/takahirom/roborazzi/sample/a11ylegend/A11yLegendPatterns.kt`.
The recordings are in `sample-android/src/test/resources/talkback-oracle`.

Record again when you add a pattern, change one, or want to check a newer TalkBack.

## Setup

1. Start an emulator with Google Play services (the recordings were made on API 36 with TalkBack
   16). The script talks to the emulator console on port 5554, and with adb to `emulator-5554`;
   set `EMULATOR_CONSOLE_PORT` for another one. The console needs
   `~/.emulator_console_auth_token`, which the emulator creates. The adb commands below use
   `-s emulator-5554`; replace 5554 with the port of your emulator.
2. Turn on TalkBack in Settings > Accessibility > TalkBack, and press Allow.
3. In TalkBack settings > Advanced settings > Developer settings, set Log output level to VERBOSE.
   The script reads what TalkBack says and hints from logcat.
4. Build and install the patterns:

   ```sh
   ./gradlew :sample-android:assembleDebugAndroidTest
   adb -s emulator-5554 install -r sample-android/build/outputs/apk/androidTest/debug/sample-android-debug-androidTest.apk
   ```

## Record

```sh
python3 -I scripts/talkback-oracle/record.py          # every pattern
python3 -I scripts/talkback-oracle/record.py B4 C9    # some patterns
```

For each pattern the script opens the pattern, moves the TalkBack focus to the first element, and
swipes right until the end. Whether a swipe moved the focus is read from TalkBack's log
(`execute() success=… action=NAVIGATE`), not from a timeout, so a slow focus event fails the
recording instead of cutting it short. At the end the focus moves nowhere, and the next swipe wraps
it to the first element on the screen; the script checks that it does. It writes one line per focus stop:
`<number>. <spoken text> | <hint>`, without ` | <hint>` when TalkBack gives no hint.

Touches are sent through the emulator console, because TalkBack ignores the ones from
`adb shell input`.

## Limits

- The script fails when the focus comes back to an element it recorded before the end, so it
  fails for a pattern with two elements TalkBack reads the same way. The one case it can't tell
  is a pattern whose first two elements are read the same way: TalkBack also says the text of the
  only element again at the end, so the script records one stop. Give the elements of a pattern
  different texts. TalkBack adds the list, such as "In list", to what it says when the focus comes from outside a list, so the script takes `A` and
  `A. B` as the same element; don't give an element a text that starts with the text of another
  one and a period.
- The script fails instead of writing a recording when an adb command fails, when the pattern
  doesn't start, when TalkBack doesn't log a swipe or the focus event after it (usually TalkBack is
  off or its log level is not VERBOSE), when the swipe after the focus moved nowhere doesn't wrap to a recorded stop, or when
  a pattern has more than 60 focus stops.
- Turn TalkBack off when done in Settings > Accessibility > TalkBack. When TalkBack is the only
  accessibility service on, `adb -s emulator-5554 shell settings delete secure
  enabled_accessibility_services` does the same; it turns off every other service too.
