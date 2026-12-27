# Roomba (Rest980 Enhanced) — v1.6.0 development

This single-map driver supports named rooms, ordered cleaning and reusable local Favorites.
Capturing native iRobot Favorites directly is planned for later.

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

The driver handles pushes directly. Do not also bind these buttons to cleaning rules.
For a separate Rule Machine trigger use **Run Custom Action**, **Actuator**, the Roomba
device, `runFavorite` and one string containing the job name.
Avoid using the Roomba's own switch for a group because On starts generic cleaning.
Use `cleanStatus` for robot activity. `lastJobResult` reports submission or validation
results. Submission does not confirm completion. Check the robot after timeouts before
retrying. The driver never retries automatically.

## Install the development version

Use a locally configured Rest980 server with firmware API v2 and local access enabled.
Keep robot credentials on the server. In **Drivers Code → New Driver**, paste the
[Groovy source](roomba-rest980.groovy) and save it separately from the original driver.
The import URL targets the fork's `main` branch and will only provide this version after publication.
The existing package manifest and upstream installation links below install the original driver.

Record the device preferences, change the existing device type to **Roomba (Rest980 Enhanced)**
and save. Verify the Rest980 host and published port, save preferences and check battery and
`cleanStatus`. This keeps the device ID. Verify existing rules and retain the original type for rollback.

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

## Original standalone driver reference

[![Buy me a beer](https://img.shields.io/badge/Buy%20me%20a%20beer-PayPal-f5a623?logo=paypal&logoColor=white)](https://www.paypal.com/donate/?business=rngarcia%40gmail.com&currency_code=USD)

Standalone Roomba driver that talks to a local Rest980 server, with no parent app. Concepts from Aaron Ward's Roomba integration.

## Installation

**Hubitat Package Manager:** Install → Search by Keywords, search for `Roomba (Rest980)`. Or Install → From a URL with:
`https://raw.githubusercontent.com/rngarcia/hubitat/main/drivers/roomba-rest980/packageManifest.json`

**Manual:** Drivers Code → New Driver → Import, paste `https://raw.githubusercontent.com/rngarcia/hubitat/main/drivers/roomba-rest980/roomba-rest980.groovy` and Save. Later updates use the same **Import** button.

## Support

If this driver is useful to you, you can [buy me a beer](https://www.paypal.com/donate/?business=rngarcia%40gmail.com&currency_code=USD) 🍺.

## License

Apache License 2.0. See [LICENSE](../../LICENSE).
