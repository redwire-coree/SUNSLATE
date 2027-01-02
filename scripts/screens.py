"""Drives the app on an emulator: upgrades from the previous version, uses the features, saves screenshots."""
import re, subprocess, sys, time, os, xml.etree.ElementTree as ET

PKG = "app.sunslate.planner"
OUT = "screens"
os.makedirs(OUT, exist_ok=True)


def adb(*args, check=True):
    return subprocess.run(["adb", *args], capture_output=True, check=check).stdout


def shot(name):
    time.sleep(1.5)
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p"))


def nodes():
    for _ in range(6):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        try:
            return list(ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml")).iter("node"))
        except ET.ParseError:
            time.sleep(1)
    raise SystemExit("could not read the screen")


def find(label):
    for n in nodes():
        if n.get("text") == label or n.get("content-desc") == label:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
            return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def tap(label, required=True):
    for _ in range(4):
        at = find(label)
        for _ in range(3):  # wait for a moving control to settle before tapping it
            if not at:
                break
            time.sleep(0.5)
            again = find(label)
            if again == at:
                break
            at = again
        if at:
            adb("shell", "input", "tap", str(at[0]), str(at[1]))
            time.sleep(1)
            return True
        time.sleep(1)
    if required:
        shot("failure")
        raise SystemExit(f"not on screen: {label}")
    return False


def type_text(text):
    adb("shell", "input", "text", text.replace(" ", "%s"))
    time.sleep(0.5)


def hide_keyboard():
    if b"mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")  # Back closes the keyboard only
        time.sleep(1)


def launch():
    if b"FATAL EXCEPTION" in adb("logcat", "-d", "-s", "AndroidRuntime:E"):
        print(adb("logcat", "-d", "-s", "AndroidRuntime:E").decode(errors="replace")[-4000:])
        raise SystemExit("the app crashed")
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
    time.sleep(3)


def expect(label):
    if not find(label):
        shot("failure")
        raise SystemExit(f"expected on screen: {label}")


def screen(name):
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p"))


def save():
    hide_keyboard()
    for _ in range(3):
        if tap("Save", required=False):
            return
        adb("shell", "input", "swipe", "500", "1800", "500", "700")
    shot("failure")
    raise SystemExit("no Save button")


def scroll_to(label, tries=8):
    for _ in range(tries):
        if find(label):
            return tap(label)
        adb("shell", "input", "swipe", "500", "1700", "500", "700")
        time.sleep(1)
    shot("failure")
    raise SystemExit(f"not found by scrolling: {label}")


def setting(namespace, key, value):
    adb("shell", "settings", "put", namespace, key, value)


def restart():
    adb("shell", "am", "force-stop", PKG)
    launch()
    time.sleep(2)


def check_crash():
    log = adb("logcat", "-d").decode(errors="replace")
    if "FATAL EXCEPTION" in log or "ANR in " + PKG in log:
        print(log[-5000:])
        shot("failure")
        raise SystemExit("the app crashed")


# Upgrade from the previous release, keeping its data.
adb("uninstall", PKG, check=False)
adb("install", "-r", "before.apk")
launch()
time.sleep(5)
tap("Skip setup")
tap("New task"); tap("What needs doing?"); type_text("Upgrade check"); save()
adb("install", "-r", "Sunslate.apk")
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
adb("logcat", "-c")
launch()
expect("Upgrade check")
shot("01-today")

tap("Add"); time.sleep(1)
type_text("Call mom tomorrow 5pm"); shot("02-quick-add")
save()
tap("Start focus"); shot("03-focus")
tap("Start"); time.sleep(3); shot("04-focus-running")
tap("Close"); shot("05-today-focusing")
tap("Open timer"); tap("I finished it"); time.sleep(2); shot("06-finished")
for name in ("Plan", "Habits", "Today"):
    tap(name); shot("07-" + name)
def optional(label, name=None):
    found = tap(label, required=False)
    if found and name:
        shot(name)
    return found


# A habit, so the Habits screen has something on it.
tap("Add"); time.sleep(1)
if optional("Habit"):
    optional("What do you want to repeat?"); type_text("Read 10 pages"); save()
    optional("Habits", "07-habit-added"); optional("Today", "07-today-with-habit")
if optional("Plan"):
    optional("Month", "07-month"); optional("Week"); optional("Next week", "07-next-week"); optional("Back to today"); optional("Today")
if optional("Settings", "14-settings"):
    for n in (1, 2, 3):
        adb("shell", "input", "swipe", "500", "1800", "500", "500"); time.sleep(1); shot(f"14-settings-{n}")
    restart()
for _ in range(4):
    if find("All tasks"):
        break
    adb("shell", "input", "swipe", "500", "1700", "500", "600"); time.sleep(1)
shot("15-today-bottom")
optional("All tasks", "15-tasks")
restart()
tap("Your profile"); shot("10-profile")
optional("Long hair", "11-profile-chosen")
for chip in ("Face", "Hair", "Eyes", "Brows"):
    optional(chip, "11b-studio-" + chip)
tap("Your name"); type_text("Thor"); shot("11d-typing"); hide_keyboard()
optional("Done"); shot("12-greeting")
setting("system", "font_scale", "1.3"); restart(); shot("12b-greeting-large-text")
tap("Add"); time.sleep(1); type_text("8 Hours Study Focus In Focus Pill"); save(); shot("12c-long-task")
setting("system", "font_scale", "1.0"); restart()
check_crash()

adb("shell", "wm", "density", "480"); setting("system", "font_scale", "1.15"); restart()
if optional("Plan", "21-plan-narrow"):
    optional("Month", "22-month-narrow")
adb("shell", "wm", "density", "reset"); setting("system", "font_scale", "1.0"); restart()

# Tomorrow arrives: unfinished work is left over on Today and Plan, and one tap moves it.
adb("root", check=False); time.sleep(4)
setting("global", "auto_time", "0")
later = time.strftime("%m%d%H%M%Y", time.gmtime(int(adb("shell", "date", "+%s").decode()) + 86400))
adb("shell", "date", "-u", later, check=False); restart()
shot("23-late-today")
if optional("Plan", "24-late-plan"):
    for _ in range(2):
        if optional("Move it to today", "25-moved") or find("Undo"):
            break
        adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
setting("global", "auto_time", "1"); time.sleep(5); restart()
check_crash()

# Text shared from another app, and the home screen widget.
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity", "-a", "android.intent.action.SEND",
    "-t", "text/plain", "--es", "android.intent.extra.TEXT", "'Pay rent tomorrow 5pm'")
time.sleep(2); shot("16-shared"); save(); restart()
if optional("Settings"):
    for _ in range(5):
        if find("Home screen widget"):
            break
        adb("shell", "input", "swipe", "500", "1700", "500", "900"); time.sleep(1)
if optional("Home screen widget", "17-widget-ask"):
    if optional("ADD TO HOME SCREEN") or optional("Add to home screen") or optional("Add automatically"):
        adb("shell", "input", "keyevent", "3"); time.sleep(3); shot("18-widget")
        if optional("Finish 8 Hours Study Focus In Focus Pill"):
            time.sleep(3); shot("19-widget-ticked")
            if optional("Undo"):
                time.sleep(3); shot("20-widget-undone")
restart()
check_crash()

# The same screens with animation on, which is how a phone runs them.
for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    setting("global", key, "1")
restart()
shot("08-animated-today")
spots = {t: find(t) for t in ("Today", "Plan", "Habits", "Add")}
for name in ("Plan", "Habits", "Today", "Add"):
    if spots[name]:
        adb("shell", "input", "tap", str(spots[name][0]), str(spots[name][1]))
        time.sleep(3)
        screen("09-animated-" + name)
check_crash()
print("PASS")
