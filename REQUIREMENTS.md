## Requirements

This app AppStop is an app for limiting how much I use certain apps on my Android smartphone. I want to be able to set up block schedules, each of which is a per-hour limit for an app of my choice (X, Reddit, etc) and a time range that applies to. Usage example: 5 mins of use of Reddit in the current hour, then AppStop's `BlockedScreen` appears on top (see its UI outline). The limit resets on the hour.

1.1) The block UI (`BlockedScreen`) should be lightweight, so the block screen appears swiftly, without some hitching like the blocked app disappears, nothing happens for a few seconds before the block shows.

1.2) Background resource usage should be low, since this app will be running in the background constantly.

## Non-requirements

- Doesn't need to block the websites corresponding to the blocked apps (eg: reddit.com doesn't need to be blocked or counted in usage for Reddit app)
- Doesn't need to be multi-platform, assume Android-only. The project structure is only like this because I chose Kotlin Toolchain
- This is an app only for personal usage, doesn't need make consideration for releasing on Play Store for instance.

## UI Outline

When opening the app, it first checks if any required permissions are missing (eg: app usage data), and requests them if so, or shows an error dialog if they're denied.

Then open a main screen, which is a list of configured Schedules, with a "+ Add" button, empty state, and list of BlockScheduleCard.

BlockScheduleCard:
- Icon + 'active'/'inactive' showing if this block schedule is currently in effect
- Name of app
- 'Active until 17:00'
- '4m27 remaining'

BlockedScreen:
- Blocked app icon
- "You've blocked Reddit"
- "Block ends in 34m17"
- "Okay" button, which takes the user to the launcher
