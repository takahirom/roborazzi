#!/usr/bin/env python3
"""Record what real TalkBack says for each accessibility legend pattern.

See README.md in this directory for the setup. For each pattern id this script launches
A11yLegendPatternActivity on the emulator, moves TalkBack focus to the first element, then swipes
right through every element and writes the spoken text and hint of each focus stop to
sample-android/src/test/resources/talkback-oracle/<id>-<name>.txt.

usage: record.py [PATTERN_ID ...]   (no ids: every pattern in A11yLegendPatterns.kt)
"""
import os
import re
import socket
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PATTERNS_KT = os.path.join(
    ROOT,
    "sample-android/src/main/java/com/github/takahirom/roborazzi/sample/a11ylegend/A11yLegendPatterns.kt",
)
OUT_DIR = os.path.join(ROOT, "sample-android/src/test/resources/talkback-oracle")
PACKAGE = "com.github.takahirom.roborazzi.sample.test"
ACTIVITY = PACKAGE[: -len(".test")] + ".a11ylegend.A11yLegendPatternActivity"
CONSOLE_PORT = int(os.environ.get("EMULATOR_CONSOLE_PORT", "5554"))
# adb talks to the same emulator as the console, even when others are running.
SERIAL = f"emulator-{CONSOLE_PORT}"
MAX_STOPS = 60
# How long to wait for TalkBack to handle a swipe, then for the focus event when it moved the
# focus, and then for the hint of the focused element. These only bound a wait: whether the focus
# moved is read from TalkBack's log, so a slow event fails the recording instead of changing it.
NAVIGATE_TIMEOUT = 5.0
FOCUS_TIMEOUT = 5.0
HINT_TIMEOUT = 4.0
# How long to wait for each read from the emulator console.
CONSOLE_TIMEOUT = 10.0

# Element ids can be negative, such as the ids of Compose nodes.
FOCUS = re.compile(r"viewAccessibilityFocused: \((-?\d+)\) , ttsOutput=\{(.*)\}, isInitialFocus")
# TalkBack logs the hint of each focused element, with hint={} when it has none, before the focus.
HINT = re.compile(r"speakHintText: \((-?\d+)\) , hint=\{(.*)\}, hintType")
# TalkBack logs whether a swipe moved the focus. At either end of the screen it doesn't, and the next
# swipe wraps the focus to the other end.
NAVIGATE = re.compile(r"execute\(\) success=(true|false) for part=Part= focusDirection= action=NAVIGATE")


def adb(*args):
    result = subprocess.run(["adb", "-s", SERIAL, *args], capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} failed: {result.stderr.strip()}")
    return result.stdout


class Console:
    """Touches sent through the emulator console reach TalkBack; `adb shell input` ones don't."""

    def __init__(self):
        self.sock = socket.create_connection(("127.0.0.1", CONSOLE_PORT), timeout=CONSOLE_TIMEOUT)
        self.pending = b""
        token = open(os.path.expanduser("~/.emulator_console_auth_token")).read().strip()
        self._reply()  # The greeting, which ends with OK.
        self.sock.sendall(f"auth {token}\n".encode())
        reply = self._reply()
        if not reply.endswith("OK"):
            raise RuntimeError(f"The emulator console refused the auth token: {reply}")
        size = adb("shell", "wm", "size").split()[-1]
        self.width, self.height = (int(v) for v in size.split("x"))

    def _reply(self):
        """The lines the console sends up to and including the one that starts with OK or KO, which
        ends each reply. A read can return any part of a reply, so this reads until that line."""
        lines = []
        while True:
            while b"\n" not in self.pending:
                chunk = self.sock.recv(4096)
                if not chunk:
                    raise RuntimeError(f"The emulator console closed the connection after: {lines}")
                self.pending += chunk
            line, self.pending = self.pending.split(b"\n", 1)
            line = line.decode(errors="replace").rstrip("\r")
            lines.append(line)
            if line.startswith(("OK", "KO")):
                return "\n".join(lines)

    def _send(self, events):
        self.sock.sendall(("event send " + events + "\n").encode())

    def _xy(self, x, y):
        return (
            f"EV_ABS:ABS_MT_POSITION_X:{x * 32767 // self.width} "
            f"EV_ABS:ABS_MT_POSITION_Y:{y * 32767 // self.height}"
        )

    def swipe(self, direction):
        """One-finger horizontal swipe: right moves TalkBack focus to the next element."""
        y = self.height * 2 // 3
        x0, x1 = (self.width // 4, self.width * 3 // 4)
        if direction == "left":
            x0, x1 = x1, x0
        self._send(
            f"EV_ABS:ABS_MT_SLOT:0 EV_ABS:ABS_MT_TRACKING_ID:200 {self._xy(x0, y)} "
            "EV_ABS:ABS_MT_PRESSURE:50 EV_KEY:BTN_TOUCH:1 0:0:0"
        )
        steps = 10
        for i in range(1, steps + 1):
            time.sleep(0.012)
            self._send(f"{self._xy(x0 + (x1 - x0) * i // steps, y)} 0:0:0")
        time.sleep(0.012)
        self._send("EV_ABS:ABS_MT_TRACKING_ID:-1 EV_KEY:BTN_TOUCH:0 0:0:0")


def focus_events():
    """Focus stops in the log since the last clear, as (element id, spoken text, hint). The hint is
    None until TalkBack logs it. TalkBack logs the same id each time it focuses an element, until
    the pattern is opened again."""
    log = adb("logcat", "-d")
    hints = {m.group(1): m.group(2) for m in HINT.finditer(log)}
    return [(m.group(1), m.group(2), hints.get(m.group(1))) for m in FOCUS.finditer(log)]


def swipe_and_read(console, direction):
    """The focus stop TalkBack moves to, or None when it moves nowhere."""
    adb("logcat", "-c")
    console.swipe(direction)
    deadline = time.time() + NAVIGATE_TIMEOUT
    moved = NAVIGATE.findall(adb("logcat", "-d"))
    while not moved:
        if time.time() > deadline:
            raise RuntimeError(f"TalkBack didn't handle the swipe {direction} in {NAVIGATE_TIMEOUT}s")
        time.sleep(0.2)
        moved = NAVIGATE.findall(adb("logcat", "-d"))
    if moved[0] == "false":
        return None
    stop = wait_for_stop()
    if stop is None:
        raise RuntimeError(f"TalkBack moved the focus {direction} but no focus event came in {FOCUS_TIMEOUT}s")
    return stop


def wait_for_stop():
    """Waits for a focus event, then for the hint of the last one, which TalkBack usually logs
    just before it. None when no focus event comes; fails when the hint doesn't, so that a slow
    hint is never recorded as no hint."""
    deadline = time.time() + FOCUS_TIMEOUT
    events = focus_events()
    while not events and time.time() < deadline:
        time.sleep(0.2)
        events = focus_events()
    if not events:
        return None
    deadline = time.time() + HINT_TIMEOUT
    while events[-1][2] is None:
        if time.time() > deadline:
            raise RuntimeError(f"No hint logged for {events[-1][1]!r} in {HINT_TIMEOUT}s")
        time.sleep(0.2)
        events = focus_events()
    return events[-1]


# A pattern of one text outside of any list, shown before each pattern. What TalkBack says first
# depends on where the focus comes from, such as "In list" when it comes from outside the list, so
# the focus always comes from here, not from whatever the screen showed before.
ENTRY_PATTERN = "A1"


def start(pattern_id):
    adb("logcat", "-c")
    # Replaces the pattern shown before, which the activity would otherwise keep.
    out = adb(
        "shell", "am", "start", "-W", "--activity-clear-task", "-n", f"{PACKAGE}/{ACTIVITY}",
        "--es", "pattern", pattern_id,
    )
    if "Status: ok" not in out:
        raise RuntimeError(f"{pattern_id}: the pattern didn't start. Is the test APK installed?\n{out}")
    time.sleep(2)
    # An id the installed APK doesn't know crashes the activity.
    if subprocess.run(["adb", "-s", SERIAL, "shell", "pidof", PACKAGE], capture_output=True).returncode != 0:
        raise RuntimeError(f"{pattern_id}: the pattern crashed. Is the test APK built from this checkout?")
    return wait_for_stop()


def record(console, pattern_id):
    adb("shell", "am", "force-stop", PACKAGE)
    if start(ENTRY_PATTERN) is None:
        raise RuntimeError(
            f"{ENTRY_PATTERN}: no focus event in logcat. Is TalkBack on, with the log level VERBOSE?"
        )
    first = start(pattern_id)
    # Walk back to the first element of the window.
    for _ in range(MAX_STOPS):
        stop = swipe_and_read(console, "left")
        if stop is None:
            break
        first = stop
    else:
        raise RuntimeError(f"{pattern_id}: still moving back after {MAX_STOPS} swipes")
    if first is None:
        first = swipe_and_read(console, "right")
    if first is None:
        raise RuntimeError(
            f"{pattern_id}: no focus event in logcat. Is TalkBack on, with the log level VERBOSE?"
        )
    stops = [first]
    for _ in range(MAX_STOPS):
        stop = swipe_and_read(console, "right")
        # At the end TalkBack moves the focus nowhere, or refocuses the only element.
        if stop is None or same_element(stop, stops[-1]):
            if reached_end(console, stops):
                return stops
            raise RuntimeError(
                f"{pattern_id}: the focus stayed after stop {len(stops)} but then didn't wrap to"
                " a recorded stop"
            )
        if any(same_element(stop, recorded) for recorded in stops):
            raise RuntimeError(
                f"{pattern_id}: the focus came back to {stop[1]!r} after stop {len(stops)}"
                " without reaching the end"
            )
        stops.append(stop)
    raise RuntimeError(f"{pattern_id}: more than {MAX_STOPS} focus stops")


def reached_end(console, stops):
    """Whether the focus stayed because it is at the end: then the next swipe wraps it to the
    first element on the screen, or keeps it on the only one, which are both recorded."""
    stop = swipe_and_read(console, "right")
    if stop is None:
        stop = swipe_and_read(console, "right")
    return stop is not None and any(same_element(stop, recorded) for recorded in stops)


# What TalkBack puts between the things it says for an element.
SEPARATORS = (". ", ", ")


def same_element(stop, other):
    """The same id, and the same text but for the list TalkBack adds, such as "In list", when the
    focus comes from outside it. A RecyclerView gives the id of a row it reuses to another item, which
    the text tells apart."""
    (stop_id, text, _), (other_id, other_text, _) = stop, other
    return stop_id == other_id and (
        text == other_text
        or any(
            longer.startswith(shorter + separator)
            for longer, shorter in ((text, other_text), (other_text, text))
            # The same TalkBack version has joined them with either.
            for separator in SEPARATORS
        )
    )


def talkback_version():
    out = adb("shell", "dumpsys", "package", "com.google.android.marvin.talkback")
    match = re.search(r"versionName=(\S+)", out)
    return match.group(1) if match else "unknown"


def main():
    names = dict(re.findall(r'A11yLegendPattern\.\w+\("(\w+)", "([\w-]+)"\)', open(PATTERNS_KT).read()))
    if not names:
        sys.exit(f"No patterns found in {PATTERNS_KT}")
    ids = sys.argv[1:] or list(names)
    unknown = [pattern_id for pattern_id in ids if pattern_id not in names]
    if unknown:
        sys.exit(f"Unknown patterns: {' '.join(unknown)}")
    os.makedirs(OUT_DIR, exist_ok=True)
    header = (
        f"# TalkBack {talkback_version()}, API {adb('shell', 'getprop', 'ro.build.version.sdk').strip()}"
        ", recorded by scripts/talkback-oracle/record.py\n"
        "# One line per focus stop: spoken text, then | and the hint if TalkBack gives one\n"
    )
    console = Console()
    for pattern_id in ids:
        stops = record(console, pattern_id)
        lines = [f"{i + 1}. {text}" + (f" | {hint}" if hint else "") for i, (_, text, hint) in enumerate(stops)]
        path = os.path.join(OUT_DIR, f"{pattern_id}-{names[pattern_id]}.txt")
        # A recording of the pattern under an earlier name.
        for name in os.listdir(OUT_DIR):
            if name.startswith(f"{pattern_id}-") and os.path.join(OUT_DIR, name) != path:
                os.remove(os.path.join(OUT_DIR, name))
        with open(path, "w") as f:
            f.write(header + "\n".join(lines) + "\n")
        print(f"== {pattern_id}\n" + "\n".join(lines), flush=True)
    stale = [n for n in os.listdir(OUT_DIR) if n.endswith(".txt") and n.split("-")[0] not in names]
    if stale:
        print(f"Recordings of patterns that no longer exist: {' '.join(sorted(stale))}", flush=True)


if __name__ == "__main__":
    main()
