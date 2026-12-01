# TalkBack oracle

`record.py` records what TalkBack says on an emulator for each accessibility legend pattern in
`sample-android/src/main/java/com/github/takahirom/roborazzi/sample/a11ylegend/A11yLegendPatterns.kt`.
The recordings in `sample-android/src/test/resources/talkback-oracle` are the expected answers of
`A11yLegendTalkBackOracleTest`, which checks the legend of each pattern against them in Robolectric.

Record again when you add a pattern, change one, or want to check a newer TalkBack.

Each pattern has a short id, such as `D5`, and a name that says what it shows, such as
`check-box-switch-and-radio-buttons`. The script takes the id, and the files of the pattern are named
by both, such as `talkback-oracle/D5-check-box-switch-and-radio-buttons.txt`.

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

Afterwards, run the test and check the legend of the changed patterns:

```sh
./gradlew :sample-android:testDebugUnitTest --tests '*A11yLegendTalkBackOracleTest*'
```

The legend of each pattern is pinned in `sample-android/src/test/resources/legend-expected`. When it
changes on purpose, copy the new one from `sample-android/build/legend-actual`.

To read the recordings and the legends side by side, open
`sample-android/src/test/resources/legend-vs-talkback.md`, which `A11yLegendComparisonTableTest`
keeps up to date in the same way.

## Limits

- The script tells elements apart by the id TalkBack logs for each focused element and by what
  TalkBack says, so two elements read the same way are recorded as two stops. It fails when the
  focus comes back to a recorded element before the end.
- The script fails instead of writing a recording when an adb command fails, when the pattern
  doesn't start or crashes (usually the installed test APK doesn't have the pattern), when TalkBack
  doesn't log a swipe, the focus event after it or the hint of the focused element (usually
  TalkBack is off or its log level is not VERBOSE), when the swipe after the focus moved nowhere
  doesn't wrap to a recorded stop, or when a pattern has more than 60 focus stops.
- What TalkBack says first at a stop depends on where the focus came from: it adds the list or
  the window it enters, such as "In list", only when the focus comes from outside it. So the
  script shows pattern A1, one text outside of any list, before each pattern, and moves the focus
  forward from the first element: a recording has what TalkBack says when the user comes from such
  a screen and swipes through the screen in order, whatever was recorded before it. The hint can
  change with where the focus came from too: C1, C6, C9 and E10 were recorded with other hints
  before A1 was shown before each pattern.
- TalkBack 16.0.0.738667889 has put ". " between the things it says for an element and between the
  parts of a hint, and later ", ", on the same emulator with no update of TalkBack, its speech
  engine or Google Play services between them. Why is not known, so the script, and the tests that
  read the recordings, take either.
- Recording a pattern again removes its recording under an earlier name. A recording of a pattern
  that no longer exists is listed at the end, to be removed by hand.
- Turn TalkBack off when done in Settings > Accessibility > TalkBack. When TalkBack is the only
  accessibility service on, `adb -s emulator-5554 shell settings delete secure
  enabled_accessibility_services` does the same; it turns off every other service too.
