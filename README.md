# Quiet Swim

A swim tracker for Wear OS watches, made for the Galaxy Watch 4, that never puts a message over your swim.

<p>
  <img src="app/screenshots/home-44mm.png" width="180" alt="Home screen with Pool swim and Open water buttons">
  <img src="app/screenshots/pool-44mm.png" width="180" alt="Swim in progress showing time, distance and heart rate">
  <img src="app/screenshots/paused-locked-44mm.png" width="180" alt="Paused swim">
  <img src="app/screenshots/summary-44mm.png" width="180" alt="Swim summary">
</p>

## How it works

Starting a swim locks the touchscreen. Water can't press anything, and nothing pops up to tell you the screen is locked.

| Button | What happens |
|---|---|
| Press lower while swimming | Pauses |
| Press lower while paused | Resumes |
| Hold lower for 1.5 seconds | Finishes and saves the swim |
| Hold lower again after finishing | Unlocks touch |
| Press or hold top after pausing or finishing | Unlocks touch, and also does whatever the watch uses that button for |

The top button belongs to the watch, so an app can't take it over or stop its usual action. In the middle of a swim it never unlocks touch. Resuming locks touch again.

This lock is the app's own, not Samsung's Water Lock. Apps have no public way to turn that one on, and it is the one that shows the message.

It buzzes when you start, pause, resume and finish.

While you swim, the screen shows only time, total distance and heart rate. The rest is in the summary afterwards.

It records time, lengths, distance, pace, heart rate, strokes, calories and the time for each length. Open water swims use GPS instead of counting lengths. If the watch doesn't count pool lengths, the app works them out from the distance. Swims are stored only on the watch.

### Screen and battery

**Screen in a swim** on the home screen has three settings:

- **Off until pressed** (default): goes black after 10 seconds. Press the lower button to see your swim, then press again to pause. Holding still finishes. A pause stays visible for 2 minutes.
- **Always on:** easiest to read, uses the most battery.
- **Watch decides:** dims or turns off by the watch's own settings. The first press may only wake it.

"Off" here means every pixel is black at the lowest brightness. The display isn't fully powered down, because then the watch could take the next button press just to wake up.

## Put it on your watch

1. Install [Android Studio](https://developer.android.com/studio) and open this folder in it.
2. On the watch, open **Settings > About watch > Software information** and tap **Software version** until it says developer mode is on.
3. In **Settings > Developer options**, turn on **ADB debugging** and **Wireless debugging**. The watch and computer need to be on the same Wi-Fi.
4. In Android Studio, open **Device Manager > Pair Devices Using Wi-Fi** and pair with the code shown under **Wireless debugging > Pair new device** on the watch.
5. Pick the watch in the device list and press **Run**.

To build a file you can install without Android Studio, run `./gradlew :app:assembleRelease`, then `adb install -r app/build/outputs/apk/release/app-release.apk` with the watch connected.

## Before your first swim

- **Allow the permissions it asks for.** Physical activity is needed to track at all, sensors are for heart rate, and location is only for open water.
- **Turn off automatic swim detection in Samsung Health**, if it is on. Only one app can track a workout at a time, and Samsung Health may otherwise take over and show its own Water Lock message.
- **Check the Back button's setting.** If the watch is set to open recent apps with the lower button, the app never sees the press. Look under **Settings > Advanced features > Customize buttons**.
- **Try it for a couple of lengths first.** Compare the count with your own.

## Limits

- An app can only ignore touches on its own screen. If a swipe opens one of the watch's own panels, the swim keeps recording, and pressing Home and reopening Quiet Swim brings it back.
- Swims don't appear in Samsung Health.

## Development

```bash
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug
```

```bash
./gradlew :app:recordRoborazziDebug
```

The second command redraws the pictures in `app/screenshots`.

- `core` holds the swim logic: the clock, lengths and splits, what each button does, and saved swims. It has no Android code.
- `app` holds the screens, and `SwimService`, which records through Health Services.
