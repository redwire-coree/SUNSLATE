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


def scroll_to(label):
    for _ in range(8):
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


# Before: the previous release, with data created through its own UI.
adb("uninstall", PKG, check=False)
adb("install", "-r", "before.apk")
launch()
time.sleep(5)
tap("Skip setup")
shot("before-1-empty")
tap("New task"); tap("What needs doing?"); type_text("Upgrade check"); save()
shot("before-2-today")

# Upgrade in place: existing data and the finished onboarding have to survive.
adb("install", "-r", "Sunslate.apk")
adb("logcat", "-c")
launch()
expect("Upgrade check")
shot("04-today")

# Fresh install: onboarding, empty states and a short recording.
adb("shell", "pm", "clear", PKG)
# The emulator action switches animations off; turn them on so the motion is run and filmed.
for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    setting("global", key, "1")
recorder = subprocess.Popen(["adb", "shell", "screenrecord", "--time-limit", "170", "--bit-rate", "4000000", "/sdcard/flow.mp4"])
time.sleep(1)
launch()
time.sleep(5)
shot("01-onboarding")
tap("Continue"); shot("02-onboarding-week")
tap("Continue"); shot("03-onboarding-tips")
tap("Start planning")
shot("empty-today")
tap("Progress"); shot("empty-progress")
tap("Habits"); shot("empty-habits")
tap("Plan"); shot("empty-plan")
tap("Today"); tap("Notes"); shot("empty-notes")
tap("Today"); tap("All tasks"); shot("empty-tasks")
tap("Back to Today")

tap("Add"); time.sleep(3); shot("05-quick-menu")
tap("New task"); tap("What needs doing?"); type_text("Write the weekly report"); hide_keyboard()
shot("06-new-task")
tap("More options"); shot("07-task-options")
adb("shell", "input", "swipe", "500", "1900", "500", "500")
shot("07-task-options-lower")
save()
expect("Write the weekly report")
tap("Mark complete: Write the weekly report"); shot("08-completed")
tap("Undo", required=False)  # the bar may have timed out while the screen was read
tap("Add"); tap("New habit"); tap("Habit name"); type_text("Read ten pages"); save()
for title in ("Maths class", "Study group"):  # both 9 to 10, so they overlap
    tap("Add"); tap("New event"); tap("Event title"); type_text(title); save()
shot("08b-overlap")
tap("Plan"); shot("09-plan-day")
tap("Suggest a plan"); shot("10-suggestion")
tap("Apply plan")
shot("11-planned")
tap("Previous day"); shot("11b-past-day")
tap("Next day")
tap("Month"); shot("12-plan-month")
tap("Habits"); tap("Mark complete: Read ten pages"); shot("13-habits")
tap("Progress"); shot("14-progress")
tap("Today")
recorder.wait(timeout=200)
adb("pull", "/sdcard/flow.mp4", f"{OUT}/flow.mp4", check=False)

tap("All tasks"); shot("14b-tasks-filters")
tap("Back to Today"); tap("Settings"); shot("15-settings")
adb("shell", "input", "swipe", "500", "1900", "500", "500")
shot("15b-settings-lower")
scroll_to("Component gallery"); shot("16-gallery")
for i in range(1, 4):
    adb("shell", "input", "swipe", "500", "1900", "500", "400")
    shot(f"16-gallery-{i}")

adb("shell", "cmd", "uimode", "night", "yes")
time.sleep(2)
restart()
shot("17-dark-today")
tap("Plan"); shot("18-dark-plan")
adb("shell", "cmd", "uimode", "night", "no")
time.sleep(2)

# A long jump with slowed animations: the pill must not smear across the labels.
restart()
target = find("Progress")
setting("global", "animator_duration_scale", "10")
restart()
time.sleep(2)
adb("shell", "input", "tap", str(target[0]), str(target[1]))
time.sleep(0.8)
screen("20-gooey-mid")

# Reduced motion, very large text, a narrow 320dp screen and rapid tab switching.
setting("global", "animator_duration_scale", "0")
for scale, name in (("1.3", "19-font-1_3"), ("2.0", "19-font-2_0")):
    setting("system", "font_scale", scale)
    restart()
    shot(name)
    tap("Add"); tap("New task"); shot(name + "-new-task")
    adb("shell", "input", "keyevent", "4"); time.sleep(1)
    adb("shell", "input", "keyevent", "4"); time.sleep(1)
setting("system", "font_scale", "1.0")
adb("shell", "wm", "density", "540")  # 1080px wide at 540dpi is 320dp
time.sleep(2)
restart()
shot("21-320dp-today")
tap("Plan"); shot("21-320dp-plan")
tap("Today"); tap("All tasks"); shot("21-320dp-tasks")
tap("Back to Today")
adb("shell", "wm", "density", "reset")
time.sleep(2)
restart()
tabs = [find(t) for t in ("Today", "Plan", "Habits", "Progress")]
for _ in range(10):
    for x, y in tabs:
        adb("shell", "input", "tap", str(x), str(y))
tap("Today"); expect("Write the weekly report")

# A large data set: 2,000 tasks, some overdue, timed or done.
adb("root")
adb("wait-for-device")
time.sleep(3)
today = "CAST(julianday('now','start of day') - 2440587.5 AS INTEGER)"
sql = ("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<2000) "
       "INSERT INTO tasks(id,title,notes,priority,due,day,start,duration,repeat,remind,done_on,created,spawned_id) "
       f"SELECT 'bulk'||i, 'Bulk task '||i, '', i%5, NULL, {today} - (i%20) + 10, "
       f"CASE WHEN i%3=0 THEN (i%20)*60 END, 30, 0, 0, CASE WHEN i%7=0 THEN {today} END, {today} - 30, NULL FROM n")
adb("shell", "am", "force-stop", PKG)
adb("shell", f'sqlite3 /data/data/{PKG}/databases/sunslate.db "{sql}"')
adb("logcat", "-c")
restart()
shot("22-large-today")
for name in ("Plan", "Habits", "Progress", "Today"):
    tap(name)
tap("All tasks"); shot("22-large-tasks")

log = adb("logcat", "-d").decode(errors="replace")
open(f"{OUT}/render-times-2000-tasks.txt", "w").write(
    "\n".join(line for line in log.splitlines() if " Sunslate" in line and "render" in line))
open(f"{OUT}/logcat.txt", "w").write(log)
if "FATAL EXCEPTION" in log or "ANR in " + PKG in log:
    print(log[-4000:])
    sys.exit(1)
print("PASS")
