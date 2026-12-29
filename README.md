# Sunslate

An offline daily planner for Android: tasks, a day timeline with suggested scheduling, calendar, habits, notes and insights.

## Get the APK
Every push to `main` runs the tests (lint is advisory), builds `Sunslate.apk`, and attaches it to a GitHub release.

## Design (0.2.0)
Cabinet Grotesk and Switzer (Fontshare, ITF Free Font License), downloaded at build time by `scripts/fetch-fonts.sh`,
embedded in the APK and not stored in this repository. Motion components are native Kotlin recreations inspired by
React Bits (gooey navigation, staggered menu, animated list, stepper, count-up, waves, specular button);
no React code is included. For a local build, run the font script first.

## Features include
Tasks (priority, deadline, scheduled slot, daily/weekly repeat, undo), events and time blocks with overlap warnings,
suggest-then-approve scheduling, month calendar, habits with schedule-aware streaks, notes, search and filters,
reminders, basic insights, JSON backup and restore, light and dark theme.

## Not yet built
Goals, projects and milestones; routines; subtasks, tags, categories and dependencies; week and agenda views;
multi-day events and single-occurrence edits; templates; reviews; focus sessions; CSV export; onboarding;
dashboard customisation; drag to move or resize blocks or to dismiss sheets.

## Known limitations
- Reminders use inexact alarms, so Android may delay them.
- Screens are rebuilt on each change and do not use RecyclerView; very large datasets have not been profiled.
- Storage uses SQLite directly rather than Room. There are no UI or database instrumentation tests.
- The APK is debug-signed with a test key: fine for trying it out, not for the Play Store.

## 0.3.0
- One definition of late: Overdue (deadline passed) or Reschedule (planned day passed).
- Backups are checked fully before restoring and now include settings; version 1 files still restore.
- New logo lettering, launcher and splash art, empty-state illustrations and a component gallery.
- One message bar, wrapping choices, themed confirmations, optional sound, vibration setting.
- Database tests on an emulator; lint must pass.

See [components](docs/components.md) and [brand assets](docs/brand-assets/README.md).
