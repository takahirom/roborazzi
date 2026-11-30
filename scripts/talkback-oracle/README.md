# TalkBack oracle

`record.py` records what TalkBack says on an emulator for each accessibility legend pattern in
`sample-android/src/main/java/com/github/takahirom/roborazzi/sample/a11ylegend/A11yLegendPatterns.kt`.
The recordings are in `sample-android/src/test/resources/talkback-oracle`.

Record again when you add a pattern, change one, or want to check a newer TalkBack.

## Setup

1. Start an emulator with Google Play services (the recordings were made on API 36 with TalkBack
   16). The script talks to the emulator console on port 5554, and with adb to `emulator-5554`;
   set `EMULATOR_CONSOLE_PORT` for another one. The console needs
   `~/.emulator_console_auth_token`, which the emulator creates. Pass the same emulator to the adb
   commands below with `-s emulator-<port>` when more than one device is connected.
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
swipes right until the end. At the end the focus moves nowhere, and the next swipe wraps it to the
first element on the screen; the script checks that it does. After a swipe that moves the focus
nowhere, it also watches for a few more seconds for a focus event that came late. Either way a late
focus event fails the recording instead of cutting it short. It writes one line per focus stop:
`<number>. <spoken text> | <hint>`, without ` | <hint>` when TalkBack gives no hint.

Touches are sent through the emulator console, because TalkBack ignores the ones from
`adb shell input`.

## Limits

- The script fails when the focus comes back to an element it recorded before the end, which a
  late focus event can cause; so it also fails for a pattern with two elements TalkBack reads the
  same way. Give the elements of a pattern different texts. TalkBack adds the list, such as "In
  list", to what it says when the focus comes from outside a list, so the script takes `A` and
  `A. B` as the same element; don't give an element a text that starts with the text of another
  one and a period.
- The script fails instead of writing a recording when an adb command fails, when the pattern
  doesn't start, when TalkBack's focus never moves (usually TalkBack is off or its log level is not
  VERBOSE), when the swipe after the focus moved nowhere doesn't wrap to a recorded stop, or when
  a pattern has more than 60 focus stops.
- Turn TalkBack off when done in Settings > Accessibility > TalkBack. When TalkBack is the only
  accessibility service on, `adb -s emulator-5554 shell settings delete secure
  enabled_accessibility_services` does the same; it turns off every other service too.
