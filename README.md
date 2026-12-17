# Reminder App (Android, Kotlin + Jetpack Compose)

A to-do app that keeps nagging you until a task is done.

## Features
- **Repeating reminders:** each task notifies you at its due time, then again every 1, 2, or 4 hours until you mark it done. The notification has a "Mark done" button.
- **Priorities:** High, Medium, Low. Open tasks sort by priority, then by due time. High-priority notifications stay pinned.
- **Auto-roll:** a daily background job moves unfinished tasks from past days to today, keeping their original time of day.
- **Quiet hours:** reminders between 11 pm and 7 am are pushed to 7 am.
- **Calendar view:** tasks grouped by day.
- **Survives reboots:** alarms are re-armed after the phone restarts.

## Build and run
1. Install Android Studio (Ladybug or newer).
2. Open the `ReminderApp` folder with File > Open.
3. Let Gradle sync. Android Studio will generate the Gradle wrapper if it is missing.
4. Press Run on a phone (Android 8.0 or newer). Allow notifications when asked.
5. On Android 12+ you may need to allow exact alarms: Settings > Apps > Reminder > Alarms & reminders.

## Notes
- The code has not been compiled in this environment. If Gradle reports an error, send me the message and I'll fix it.
- The package name is `com.example.reminder`. Change it in `app/build.gradle.kts` and the Kotlin files if you want your own.
- Some phone makers (Xiaomi, Oppo, Samsung) restrict background alarms. Turn off battery optimization for the app if reminders stop arriving.
