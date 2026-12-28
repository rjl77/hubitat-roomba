# Roomba (Rest980 Enhanced) — v1.8.0

This single-map driver supports named rooms, ordered cleaning and reusable local Favorites.
Capturing native iRobot Favorites directly is planned for later.

## Installation

Use a Roomba with Smart Map room support and a working local Rest980 server
with `FIRMWARE_VERSION=2` and `ENABLE_LOCAL=yes`. Keep robot credentials on
the server. The development setup uses a Roomba i8 and Rest980 3.0.0.
The driver targets Hubitat 2.3.4.132 or later. The dashboard and history
require no cloud service. The inherited `RoombaTile` loads icons from GitHub.

For a development checkout, paste the [driver source](roomba-rest980.groovy)
under **Drivers Code → New Driver**. Use a separate entry from the original
`rng` driver. After this version reaches `main`, either method below installs it.

- **Hubitat Package Manager → Install → From a URL** — use
  `https://raw.githubusercontent.com/rjl77/hubitat-roomba/main/drivers/roomba-rest980/packageManifest.json`.
- **Drivers Code → New Driver → Import** — use
  `https://raw.githubusercontent.com/rjl77/hubitat-roomba/main/drivers/roomba-rest980/roomba-rest980.groovy`.

Add a virtual device with type **Roomba (Rest980 Enhanced)** or change the
type of an existing Roomba device to preserve its ID. Record its settings first.
Enter the Rest980 LAN address and published port (default `3000`), save preferences
and check battery and `cleanStatus`. Verify existing rules. Keep the original
driver installed for rollback. Choosing the original package in HPM installs
the standalone driver. The enhanced package uses namespace `rjl77`.

## Mission history

Run **List Mission History** to see the 20 most recent confirmed results in Logs,
newest first. **Last Cleaned** takes a registered name such as `Kitchen` and
updates `roomLastCleaned`. It looks up the last successful job that included
that region on the same map, even after it rolls out of the 20-entry list.
Success applies to the entire mission. Individual room coverage is unverified.

| Attribute | Meaning |
|---|---|
| `lastMission` | Dashboard summary of the latest confirmed outcome |
| `lastMissionOutcome`, `lastMissionMinutes` | Completed, Canceled or Failed, and estimated elapsed minutes |
| `lastSuccessfulJob`, `lastCompletedAt` | Latest successful job and its observed finish time in hub time |
| `successfulMissions`, `canceledMissions`, `failedMissions` | Robot-reported totals, including missions before installation |

History starts with the first observed cleaning mission. Normal polling must
see a mission ID during cleaning and the same ID after cleaning with exactly
one outcome counter increment. Missed or ambiguous transitions may be absent.
The timer uses the robot start time when plausible, otherwise first observation.
It includes pauses, docking and polling delay. If the start command is missing
or stale, a generic entry may be recorded without updating per-room dates.
History stays in device state and is excluded from configuration exports.

## Back up and restore configuration

Use the device commands after configuring a map. File export uses Hubitat File Manager
on platform 2.3.4.132 or later. These commands send no robot requests.

1. Run **Export Configuration**. Find the generated filename in `configurationStatus`,
   for example `roomba-42-1798400000000.json`. Download it from **Settings → File Manager**
   for an off-hub copy. Keep the original filename and treat the file as private.
2. To restore, upload the file to the destination hub's File Manager or copy the JSON
   text. Run **Validate Configuration** with the filename or JSON. Check the counts and
   any mission version warning. This does not replace the saved configuration.
3. Back up the destination first. **Import Configuration** takes the same input,
   validates it again and **replaces** the Smart Map, rooms, Favorite snapshots and
   button assignments together. Wait until tracked jobs, queued work and captures finish.
4. Verify `showMap()`, `listRooms()`, `listFavorites()` and the `favoriteButtons` state
   against your dashboard labels before pressing any job button.

Schema 1 excludes server preferences, credentials, observed map revisions, timers,
job history, queue contents and dashboard layout. Configure the Rest980 endpoint
separately on a new device. The driver rejects a different known map ID. Restoring
an older version of the same map cannot verify physical room boundaries. Check the
stored IDs after map edits. Favorites keep their original region IDs and versions.

Offline tests from the repository root use a simulated hub and File Manager.

```sh
groovy drivers/roomba-rest980/tests/RoomJobs.groovy
groovy drivers/roomba-rest980/tests/Configuration.groovy
groovy drivers/roomba-rest980/tests/History.groovy
```

## Ordered cleaning and reusable groups

After registering rooms, use **Create Favorite** with two string fields. Enter the
job name first and the comma-separated rooms second. These examples are illustrative.

| Favorite name | Rooms in cleaning order |
|---|---|
| Clean Master Areas | Master Bedroom,Master Bathroom |
| Clean Dining Areas | Dining Room,Breakfast Room,Kitchen |
| Clean Guest Areas | Guest Bedroom,Guest Bathroom |

Saving does not start cleaning. `listFavorites()` shows the saved order in Logs.
`availableFavorites` lists names. Reusing a name replaces the job after validation.
`deleteFavorite(name)` removes it locally. Names are case-insensitive.
Favorites preserve the region IDs and order at creation, even if you later rename,
delete or reassign a room. Recreate affected jobs after remapping rooms or updating
the configured mission version. A different observed revision alone is harmless.

**These commands request physical cleaning and can start the robot.**

- `cleanRoom("Kitchen")` requests one room.
- `cleanRooms("Dining Room,Breakfast Room")` requests rooms in the supplied order.
- `runFavorite("Clean Master Areas")` submits a saved group.

## Job queue

The default **Queue** mode stores up to eight waiting jobs in tap order. Each job
captures its room IDs at submission. A state GET checks availability before dispatch.
The driver requires Rest980 mission counters in `bbmssn`. After a mission, polling
must see one additional success, no new failures or cancellations, cycle `none`
and a ready robot. A separate job can require a full dock cycle and another poll.
For one continuous trip, use an ordered multi-room Favorite instead.

**Ignore** rejects busy requests. **Replace** forwards a new start during cleaning
without guaranteeing the robot will switch jobs. Preferences apply to named jobs.
Stop, dock, generic start, initialization (including Save Preferences), detected
failure or cancellation, three polling failures and a 12-hour timeout clear queued
work. Pause retains it. Use `clearQueue()` to discard waiting jobs without stopping
an active robot or recalling an already transmitted request.

Dashboard attributes include `queueStatus`, `currentJob`, `nextJob` and
`jobsRemaining` (waiting only). Existing missions detected on first use are
shown as **Existing mission**. The queue does not reconstruct earlier job names.

## Hubitat Dashboard

Use **Assign Favorite Button** on the device with a number from 1 through 8 and a saved
Favorite name. Assignment does not start cleaning. Add a **Button** tile for the Roomba
with action **Push** and the same number. Pushing it immediately starts the assigned job.
Deleting a Favorite clears its button assignments. Reassigning a slot requires updating
any custom dashboard label manually. Check `favoriteButtons` under State Variables.

| Button number | Action |
|---|---|
| 1–8 | User-assigned Favorites |
| 9 | Pause |
| 10 | Resume |
| 11 | Stop |
| 12 | Dock |
| 13 | Clear waiting jobs |
| 14 | Clear picks without changing the queue |
| 15 | Submit the selected rooms as one ordered job |
| 16–23 | Add the rooms from Favorite buttons 1–8 respectively |
| 24 + region ID | Toggle a room (canonical numeric IDs 0–999) |

### Build a single job

In a room picker, tap a group to append its rooms in saved order. Existing picks
keep their positions. Tap a room to add it, tap again to remove it, or remove
and re-add it to move it to the end. Check **Cleaning Order** before pressing
**Start Selected**. The regular Favorite buttons still submit immediately.

For example, a Favorite assigned to button 4 can be added with button 19.
Follow it with a single room button, then press 15 to request one continuous
mission subject to the busy mode. Button 14 only clears the draft.

To build a picker on another hub, use Dashboard Button tiles set to Push and
an Attribute tile showing `selectionTile` (numbered HTML) or `roomSelection`
(plain text). Use `listRooms()` for the region numbers. The equivalent driver
commands are `addFavoriteToSelection(name)`, `toggleRoom(name)`, `clearSelection()`
and `startSelection()`. The draft is shared by everyone using the device.
Initialization, configuration restore and room edits clear it. Dashboard tiles,
labels, styling and temporary picks are outside the configuration backup.
Verify labels after changing room mappings or Favorite button assignments.

The driver handles pushes directly. Do not also bind these buttons to cleaning rules.
For a separate Rule Machine trigger use **Run Custom Action**, **Actuator**, the Roomba
device, `runFavorite` and one string containing the job name.
Avoid using the Roomba's own switch for a group because On starts generic cleaning.
Use `cleanStatus` for robot activity. `lastJobResult` reports submission or validation
results. Submission does not confirm completion. Check the robot after timeouts before
retrying. The driver never retries automatically.

## Register rooms

1. In the iRobot app, prepare a room-only job with a known cleaning order.
   Starting it physically runs the robot. Capture while it is actively cleaning.
2. Run `captureRooms` with one comma-separated string such as `Kitchen,Hallway,Office`.
   Supply exactly one name per room in app order. The driver cannot verify which name belongs
   to which ID. It captures the map and merges mappings by case-insensitive name.
3. Check `availableRooms` and use `listRooms` for IDs in Logs. Use `deleteRoom(name)` to
   remove a mapping. To rename, delete the old name before reusing its ID.
4. For manual setup, run `captureMap()` during an app room job and then
   `addRoom(name, regionId)` for each verified numeric ID. Reusing a name updates its ID.

Capture expects an app start (`rmtApp`), phase `run`, cycle `clean`, and command and mission
start timestamps within 120 seconds of each other. Bulk capture also requires `ordered=1`.
Only `rid` rooms are supported. A missing command, unsupported zone or failed validation
leaves mappings intact. Check Logs and retry during a fresh app room job.

`showMap()` logs the configured mission version and last observed map revisions.
Different versions for the same map ID are allowed. `mapStatus` is `unconfigured`,
`configured`, or `reviewRequired` when a reported map list omits the configured ID.
After map edits, use `captureMap()` explicitly to update the version and verify all mappings.
Changing map IDs requires removing old mappings first.

For a dashboard, `cleanStatus` exposes `cleaning`, `charging` and `docking` (returning home)
among other states. The existing switch starts a generic cleaning job when turned on.

## Attribution

[![Buy me a beer](https://img.shields.io/badge/Buy%20me%20a%20beer-PayPal-f5a623?logo=paypal&logoColor=white)](https://www.paypal.com/donate/?business=rngarcia%40gmail.com&currency_code=USD)

Based on Ricardo Nogueira Garcia's [standalone driver](https://github.com/rngarcia/hubitat/tree/main/drivers/roomba-rest980)
and concepts from Aaron Ward's Roomba integration. Enhanced by rjl77.
The donation link above supports the original author.

## License

Apache License 2.0. See [LICENSE](../../LICENSE).
