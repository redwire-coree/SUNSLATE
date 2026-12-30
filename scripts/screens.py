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

# Fresh install with animations off (the emulator default) so every step is deterministic.
adb("shell", "pm", "clear", PKG)
launch()
time.sleep(3)
shot("01-onboarding")
tap("Continue"); shot("02-onboarding-week")
tap("Continue"); shot("03-onboarding-tips")
tap("Start planning")
shot("empty-today")
tap("Habits"); shot("empty-habits")
tap("Plan"); shot("empty-plan")
tap("Today")


def add(kind, title):
    tap("Add")
    time.sleep(1)
    if kind != "Task":
        tap(kind)
    hint = {"Task": "What needs doing?", "Event": "What is happening?", "Habit": "What do you want to repeat?"}[kind]
    tap(hint)
    type_text(title)


add("Task", "Write the weekly report"); hide_keyboard()
shot("05-add-task")
tap("More options"); shot("06-task-options")
tap("Add time", required=False); shot("07-clock")
if tap("Set time", required=False):
    shot("07-time-set")
save()
expect("Write the weekly report")

# A task for tomorrow must not be completable today.
add("Task", "Call the bank"); hide_keyboard(); tap("Tomorrow"); save()
tap("Plan"); tap("Month"); shot("08-month")
tap("Week")
tomorrow = time.strftime("%A %-d %B", time.localtime(time.time() + 86400))
tomorrow = adb("shell", "date -d @$(($(date +%s)+86400)) '+%A %-d %B'").decode().strip() or tomorrow
if not tap(tomorrow + ", has items", required=False):
    tap("Next week"); tap(tomorrow + ", has items")
expect("Locked: Call the bank")
tap("Locked: Call the bank")
shot("09-future-locked")
expect("Do today")
tap("Today")
tap("Mark complete: Write the weekly report"); shot("10-completed")
add("Habit", "Read ten pages"); hide_keyboard(); save()
for title in ("Maths class", "Study group"):  # both 9 to 10, so they overlap
    add("Event", title); save()
shot("11-today-full")
tap("Plan"); shot("12-plan-day")
tap("Previous week"); shot("13-past-week")
tap("Back to today")
tap("Habits"); tap("Mark complete: Read ten pages"); shot("14-habits")
tap("Today"); shot("04b-today")
scroll_to("All tasks"); shot("14b-tasks-filters")
tap("Back to Today"); tap("Settings"); shot("15-settings")
scroll_to("Notes"); shot("empty-notes")
tap("Back to Today"); tap("Settings")
adb("shell", "input", "swipe", "500", "1900", "500", "300")
adb("shell", "input", "swipe", "500", "1900", "500", "300")
shot("15b-settings-lower")
tap("Back to Today", required=False)

# Animations on: film a tour of the motion. Taps use positions so a moving view cannot stall the script.
restart()
spots = {t: find(t) for t in ("Today", "Plan", "Habits", "Add")}
for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    setting("global", key, "1")
adb("shell", "am", "force-stop", PKG)
recorder = subprocess.Popen(["adb", "shell", "screenrecord", "--time-limit", "45", "--bit-rate", "4000000", "/sdcard/flow.mp4"])
time.sleep(1)
launch()
time.sleep(1)
for name in ("Plan", "Habits", "Today"):
    adb("shell", "input", "tap", str(spots[name][0]), str(spots[name][1]))
    time.sleep(2.5)
    screen("anim-" + name)
adb("shell", "input", "tap", str(spots["Add"][0]), str(spots["Add"][1]))
time.sleep(3)
screen("anim-add")
for _ in range(2):
    adb("shell", "input", "keyevent", "4")
    time.sleep(1)
recorder.wait(timeout=90)
adb("pull", "/sdcard/flow.mp4", f"{OUT}/flow.mp4", check=False)
for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    setting("global", key, "0")

adb("shell", "cmd", "uimode", "night", "yes")
time.sleep(2)
restart()
shot("17-dark-today")
tap("Add"); time.sleep(1); shot("17b-dark-add"); adb("shell", "input", "keyevent", "4"); time.sleep(1); adb("shell", "input", "keyevent", "4"); time.sleep(1)
tap("Plan"); shot("18-dark-plan")
adb("shell", "cmd", "uimode", "night", "no")
time.sleep(2)

# A long jump with slowed animations: the pill must not smear across the labels.
restart()
target = find("Habits")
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
    tap("Add"); time.sleep(1); shot(name + "-add")
    adb("shell", "input", "keyevent", "4"); time.sleep(1)
    adb("shell", "input", "keyevent", "4"); time.sleep(1)
setting("system", "font_scale", "1.0")
adb("shell", "wm", "density", "540")  # 1080px wide at 540dpi is 320dp
time.sleep(2)
restart()
shot("21-320dp-today")
tap("Plan"); shot("21-320dp-plan")
tap("Today"); scroll_to("All tasks"); shot("21-320dp-tasks")
tap("Back to Today")
adb("shell", "wm", "density", "reset")
time.sleep(2)
restart()
tabs = [find(t) for t in ("Today", "Plan", "Habits")]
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
for name in ("Plan", "Habits", "Today"):
    tap(name)
scroll_to("All tasks", 60); shot("22-large-tasks")

log = adb("logcat", "-d").decode(errors="replace")
open(f"{OUT}/render-times-2000-tasks.txt", "w").write(
    "\n".join(line for line in log.splitlines() if " Sunslate" in line and "render" in line))
open(f"{OUT}/logcat.txt", "w").write(log)
if "FATAL EXCEPTION" in log or "ANR in " + PKG in log:
    print(log[-4000:])
    sys.exit(1)
print("PASS")
