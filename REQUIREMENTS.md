# AppStop requirements

AppStop limits how much time I spend in selected apps on my Android phone. For example, I can give Reddit five minutes per clock hour during work hours. When I use up those five minutes, AppStop shows `BlockedScreen` over Reddit.

## Schedules

- Each schedule targets one or more installed apps and repeats weekly. Identify apps by package so apps with identical display names remain distinct.
- Select one or more weekdays using seven individual checkboxes. Apply the same hours to every selected day. **All day long** runs from local midnight to the next midnight. Otherwise use one contiguous custom range and reject equal start and end times. Use local time and display times as HH:mm.
- The selected weekday is the **start day**. Monday 18:00–08:00 runs from Monday evening through Tuesday morning, even if Tuesday is unchecked.
- Include the start time and exclude the end time. A schedule is **active** when enabled and inside its range. The app is **blocked** when the active schedule's allowance is exhausted.
- Allow multiple schedules for the same app. Reject overlapping ranges for that app when saving, including overlaps across midnight and the Sunday–Monday boundary. Show the conflicting schedule so the user can adjust the range. Two schedules conflict if their times overlap and they have even one app in common. Disjoint app selections can overlap freely.
- For example, Sunday 18:00–08:00 conflicts with Monday 07:30–09:00 for the same app. Monday 08:00–09:00 is allowed.
- Save schedules locally. Allow editing, disabling, re-enabling and deleting at any time, including during a block. Apply changes immediately.
- Preserve the time already charged to the schedule in the current allowance period across edits and disable/re-enable cycles. Do not charge time while disabled or retroactively count newly added apps. Recalculate remaining time as the new limit minus time already used, floored at zero. Lowering the limit can block immediately. Raising it above usage restores access.

## Usage and limits

- Each schedule has a Daily or Hourly limit. Hourly accepts 0–59 whole minutes. Daily accepts 0 h 00 min through 23 h 59 min. Zero blocks all selected apps throughout the active range. At an hour boundary, a zero-minute block continues without interruption.
- Pool the allowance across all apps in a schedule. With five minutes shared by Reddit and X, four minutes on Reddit leaves one minute total. Spending it on X blocks both apps. Switching between them never resets the balance.
- Each schedule has an independent allowance. Reddit schedules at 09:00–09:20 and 09:30–10:00 each start with their full allowance.
- Match [Android Digital Wellbeing screen time](https://support.google.com/android/answer/9346420?hl=en). Count time on screen, including reading without interaction. Exclude screen-off time, background audio and time covered by AppStop's block screen. Compare split-screen and picture-in-picture against Digital Wellbeing on the target phone because Google's overview does not specify these cases.
- Accumulate usage across sessions. Leaving and reopening an app does not reset the allowance.
- Count only usage during an active range. In Hourly mode, give the full allowance even for a partial hour. Reset at the top of each local clock hour, with no carryover.
- Daily resets at local midnight with no carryover, including during overnight ranges. All active portions of the same schedule on one calendar day share that day’s allowance. Changing modes uses the usage already recorded for that schedule within the newly selected period.
- For example, with a five-minute Hourly limit from 09:30–10:15, use at 09:10 costs nothing. Continuous use from 09:30 triggers a block at 09:35. Use can resume at 10:00. If blocked again at 10:05, the block ends at 10:15.
- Enforce the limit while the app is already open and whenever the user returns to it. For a positive limit, stop enforcing at the next allowance reset or the range end, whichever comes first. For zero, count down to the range end.

## User interface

### Permissions

Use only Android Usage Access for monitoring and Display over other apps for the blocking overlay. Do not use an accessibility service. On launch, check both permissions. Explain missing permissions and guide the user to grant them. Recheck on return from Android settings. If access is denied, show an error dialog explaining how to retry. Open the main screen once access is available.

### Main screen

Show a list of schedules and a **+ Add** button. When empty, explain how to add the first schedule.

Each `BlockScheduleCard` uses the schedule name as its title. Show the selected app icons, a status icon and an explicit active or inactive label. For active schedules, show the range end (e.g. “Active until 17:00”), the selected mode and one live shared balance (e.g. “4m27 remaining”). At zero, indicate that the app is blocked. Distinguish disabled schedules from those outside their time range.

### Schedule editor

Open the editor from **+ Add** or an existing card. Match the [reference screenshot](docs/schedule-editor-reference.png) for both creating and editing schedules. Use a pale blue background with a soft blue and lavender gradient at the top, a circular back button, white cards with large rounded corners, bold black labels, grey secondary text and bright blue selected controls. Use consistent 16 dp outer margins and gaps. Let the form scroll so every control remains reachable.

Arrange the controls from top to bottom.

1. **Schedule name** — An editable field in a white rounded card. Until apps are selected, show “Schedule name” as the placeholder. Default to every selected app name joined by a comma and space in picker order, e.g. “Reddit, X”. Update the generated name as selections change. Preserve a custom name across selection changes and reopening the editor. Clearing it restores automatic naming.
2. **Apps** — A full-width tappable white row matching the Times card. Place “Apps” on the left and the selected app icons followed by a right chevron on the right. Show “Select apps” when empty. If the icons exceed the available width, show the first few and a further count such as “+3”. Tap anywhere in the row to open the app picker.
3. **Limit** — At the top of the tall white card, place a **Daily / Hourly** segmented control on a light grey pill with the selected half blue and its label white. Default to Hourly. Below it, use a vertical snapping wheel. Show seven values where possible, fading and shrinking away from the centre. Highlight the selected value in bold black on a light grey rounded strip, e.g. “15 min”. In Hourly mode, allow 0–59 minutes and centre “per hour” below the wheel. In Daily mode, show adjacent hours (0–23) and minutes (0–59) wheels with a shared selection strip and “per day” below.
4. **Times** — Place “Times” on the left and “All day long” with a blue switch on the right. When on, hide the time pickers. When off, expand the card to show start and end times. Retain the custom times if the switch is toggled twice.
5. **Days** — Show the label and a right-aligned summary such as “Every Wednesday” or “Every day”. Style the seven independent checkboxes as circles labelled M T W T F S S. Use blue with white letters when checked and light grey with grey letters otherwise. Expose full weekday names and checked states to accessibility tools.
6. **Enabled** — Keep the schedule switch separate from the time controls. Offer Delete when editing an existing schedule.
7. **Continue** — A full-width blue pill with bold white text. Validate the draft, show errors next to invalid controls and save only when valid. Return to the schedule list on success. Back from the editor discards unsaved changes.

### App picker

Open a child screen listing installed apps with launcher entries alphabetically, once per package, with each app's icon, name and checkbox. Show package names for duplicate labels. Pre-check the draft's current selection. Tapping a row toggles its checkbox without closing the picker. Back returns to the editor with the updated selection, preserving all other draft fields. The user can temporarily clear all selections, but saving requires at least one app.

### Monitoring notification

While an app has an active allowance, show its name and a live countdown in the ongoing low-priority AppStop notification, e.g. “12m 21s left in schedule New schedule”. Use AppStop’s icon and update silently. Return to the general monitoring message when leaving the app, locking the phone or exhausting the allowance. Request notification permission on Android 13 and later. Blocking must still work if notifications are denied.

### BlockedScreen

- Show the blocked app's icon and name, e.g. “You've blocked Reddit”.
- Show a live countdown to the end of the block, e.g. “Block ends in 34m17”. Dismiss the screen when the block ends.
- **Okay** takes the user to the Android launcher. There is no override on this screen. Back must not reveal a still-blocked app. Other apps remain accessible.

## Performance

- Keep `BlockedScreen` lightweight. Show it promptly over the app without a blank screen or a multi-second delay between the app disappearing and the block appearing.
- Keep background CPU and battery use low during continuous monitoring. Avoid frequent polling while the phone is locked or no schedule is active.

## On-device acceptance checks

- Select Reddit and X. Verify the generated name “Reddit, X” and both icons. Rename the schedule, change the selection and verify the custom name survives saving and reopening.
- Set a Daily allowance of 10 minutes for Monday 18:00–Tuesday 08:00. Exhaust it by 23:50 and verify the countdown ends at midnight. Tuesday starts with 10 fresh minutes even if Tuesday is unchecked. With a zero limit, blocking continues through midnight until 08:00.
- Measure the delay from exhausting the shared allowance to seeing the overlay, then from reopening another blocked app to seeing its overlay. Check both for visible gaps and verify that switching to an unrelated app removes the overlay.
- With four minutes used, lower a five-minute limit to three. Verify immediate blocking, including after disabling and re-enabling. Raise it to six and verify two minutes remain.
- Keep a selected app open across a schedule start, an hour boundary and a schedule end. Verify counting starts and stops on time. Repeat with a zero-minute limit and check that the hour boundary never exposes the app.
- Compare background battery use with the phone locked, with no active schedule and during active monitoring. Record the polling interval alongside observed blocking delays.

## Out of scope

- Blocking websites or counting browser use toward a corresponding app's allowance.
- Platforms other than Android.
- Play Store distribution. This app is for personal use.
