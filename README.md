# Sunslate

An offline daily planner for Android: tasks, a day timeline with suggested scheduling, calendar, habits, notes and insights.

## Get the APK
Every push to `main` runs the tests (lint is advisory), builds `Sunslate.apk`, and attaches it to a GitHub release.

## Version 0.1.0 includes
Tasks (priority, deadline, scheduled slot, daily/weekly repeat, undo), events and time blocks with overlap warnings,
suggest-then-approve scheduling, month calendar, habits with schedule-aware streaks, notes, search and filters,
reminders, basic insights, JSON backup and restore, light and dark theme.

## Not yet built
Goals, projects and milestones; routines; subtasks, tags, categories and dependencies; week and agenda views;
multi-day events and single-occurrence edits; templates; reviews; focus sessions; CSV export; onboarding;
dashboard customisation; drag to move or resize blocks.

## Known limitations
- Reminders use inexact alarms, so Android may delay them.
- Screens are rebuilt on each change and do not use RecyclerView; very large datasets have not been profiled.
- Storage uses SQLite directly rather than Room. There are no UI or database instrumentation tests.
- The APK is debug-signed with a test key: fine for trying it out, not for the Play Store.
