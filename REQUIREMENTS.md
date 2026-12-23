# AppStop requirements

AppStop limits how much time I spend in selected apps on my Android phone. For example, I can give Reddit five minutes per clock hour during work hours. When I use up those five minutes, AppStop shows `BlockedScreen` over Reddit.

## Schedules

- Each schedule targets one or more installed apps and repeats weekly. Identify apps by package so apps with identical display names remain distinct.
- Select one or more weekdays using seven individual checkboxes. One contiguous time range applies to every selected day. Reject equal start and end times. Use local time and display times as HH:mm.
- The selected weekday is the **start day**. Monday 18:00–08:00 runs from Monday evening through Tuesday morning, even if Tuesday is unchecked.
- Include the start time and exclude the end time. A schedule is **active** when enabled and inside its range. The app is **blocked** when the active schedule's allowance is exhausted.
- Allow multiple schedules for the same app. Reject overlapping ranges for that app when saving, including overlaps across midnight and the Sunday–Monday boundary. Show the conflicting schedule so the user can adjust the range. Two schedules conflict if their times overlap and they have even one app in common. Disjoint app selections can overlap freely.
- For example, Sunday 18:00–08:00 conflicts with Monday 07:30–09:00 for the same app. Monday 08:00–09:00 is allowed.
- Save schedules locally. Allow editing, disabling, re-enabling and deleting at any time, including during a block. Apply changes immediately.
- Preserve the time already charged to the schedule this clock hour across edits and disable/re-enable cycles. Do not charge time while disabled or retroactively count newly added apps. Recalculate remaining time as the new limit minus time already used, floored at zero. Lowering the limit can block immediately. Raising it above usage restores access.

## Hourly usage

- Set a limit of 0–59 whole minutes per schedule. Zero blocks all selected apps throughout the active range. At an hour boundary, a zero-minute block continues without interruption.
- Pool the allowance across all apps in a schedule. With five minutes shared by Reddit and X, four minutes on Reddit leaves one minute total. Spending it on X blocks both apps. Switching between them never resets the balance.
- Each schedule has an independent allowance. Reddit schedules at 09:00–09:20 and 09:30–10:00 each start with their full allowance.
- Match [Android Digital Wellbeing screen time](https://support.google.com/android/answer/9346420?hl=en). Count time on screen, including reading without interaction. Exclude screen-off time, background audio and time covered by AppStop's block screen. Compare split-screen and picture-in-picture against Digital Wellbeing on the target phone because Google's overview does not specify these cases.
- Accumulate usage across sessions. Leaving and reopening an app does not reset the allowance.
- Count only usage during an active range. Give the full allowance even for a partial hour. Reset at the top of each local clock hour, with no carryover.
- For example, with a five-minute limit from 09:30–10:15, use at 09:10 costs nothing. Continuous use from 09:30 triggers a block at 09:35. Use can resume at 10:00. If blocked again at 10:05, the block ends at 10:15.
- Enforce the limit while the app is already open and whenever the user returns to it. For a positive limit, stop enforcing at the next hour or the range end, whichever comes first. For zero, count down to the range end.

## User interface

### Permissions

Use only Android Usage Access for monitoring and Display over other apps for the blocking overlay. Do not use an accessibility service. On launch, check both permissions. Explain missing permissions and guide the user to grant them. Recheck on return from Android settings. If access is denied, show an error dialog explaining how to retry. Open the main screen once access is available.

### Main screen

Show a list of schedules and a **+ Add** button. When empty, explain how to add the first schedule.

Each `BlockScheduleCard` shows the selected app names, a status icon and an explicit active or inactive label. For active schedules, show the range end (e.g. “Active until 17:00”) and one live shared hourly balance (e.g. “4m27 remaining”). At zero, indicate that the app is blocked. Distinguish disabled schedules from those outside their time range.

### Schedule editor

Open the editor from **+ Add** or an existing card. Include a multi-select app picker with names and icons, weekday checkboxes, start and end times, the hourly limit and an enabled switch. Show validation errors before saving. Allow cancelling without changes and deleting an existing schedule.

### BlockedScreen

- Show the blocked app's icon and name, e.g. “You've blocked Reddit”.
- Show a live countdown to the end of the block, e.g. “Block ends in 34m17”. Dismiss the screen when the block ends.
- **Okay** takes the user to the Android launcher. There is no override on this screen. Back must not reveal a still-blocked app. Other apps remain accessible.

## Performance

- Keep `BlockedScreen` lightweight. Show it promptly over the app without a blank screen or a multi-second delay between the app disappearing and the block appearing.
- Keep background CPU and battery use low during continuous monitoring. Avoid frequent polling while the phone is locked or no schedule is active.

## On-device acceptance checks

- Measure the delay from exhausting the shared allowance to seeing the overlay, then from reopening another blocked app to seeing its overlay. Check both for visible gaps and verify that switching to an unrelated app removes the overlay.
- With four minutes used, lower a five-minute limit to three. Verify immediate blocking, including after disabling and re-enabling. Raise it to six and verify two minutes remain.
- Keep a selected app open across a schedule start, an hour boundary and a schedule end. Verify counting starts and stops on time. Repeat with a zero-minute limit and check that the hour boundary never exposes the app.
- Compare background battery use with the phone locked, with no active schedule and during active monitoring. Record the polling interval alongside observed blocking delays.

## Out of scope

- Blocking websites or counting browser use toward a corresponding app's allowance.
- Platforms other than Android. The multiplatform layout comes from the Kotlin Toolchain template.
- Play Store distribution. This app is for personal use.
