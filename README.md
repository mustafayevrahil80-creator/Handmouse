# Eye Mouse for Android

Eye Mouse lets you move an on-screen pointer with your eyes and tap by winking
your left eye twice. It uses the front camera and on-device MediaPipe face
landmarks; five-point calibration maps your gaze to the screen.

## Install

Download the latest `app-debug.apk` from the
[Releases page](https://github.com/mustafayevrahil80-creator/Handmouse/releases),
install it on an Android phone (Android 8.0 or later), and open **Eye Mouse**.
Android may ask you to allow installation from your browser or file manager.

## First use

1. In Eye Mouse, open Android Accessibility settings and enable **Eye Mouse
   pointer and click**.
2. Return to the app and tap **Start eye tracking**. Allow camera access.
3. Tap **Calibrate gaze** and look at each of the nine dots. The camera saves a
   dot as soon as it sees a short steady gaze and advances automatically; no
   button press or countdown is required.
4. Return to the screen you want to control. Look to move the pointer; wink
   your left eye twice to tap. Use **Stop eye tracking** when finished.

The phone must remain facing you, with your face visible and reasonably well
lit. Calibration can be repeated if pointer placement is inaccurate. Blink
detection relies on the face model identifying a left-eye wink rather than a
two-eye blink; individual results can vary across phones and users.
The tracker requests a 4K front-camera analysis stream when the device supports
it, falling back to the closest supported resolution. The app throttles analysis
to keep high-resolution tracking from overwhelming the phone; the current
camera resolution appears in the status message.

## Privacy and permissions

The camera is used only while tracking is active. Face landmarks and gaze
coordinates are processed on-device; camera frames are not uploaded or stored.
The accessibility service is used to draw the pointer and dispatch taps. It
does not inspect screen text or content. Android displays an ongoing camera
notification while tracking.

## Build

The GitHub Actions workflow builds a debug APK on pushes to `main`, uploads it
as a workflow artifact, and attaches it to a GitHub Release. To build locally,
install JDK 17, Android SDK platform 35, and Gradle 8.10.2, then run:

```sh
gradle --no-daemon assembleDebug
```

The face landmark model is bundled in `app/src/main/assets/face_landmarker.task`
so inference works without downloading a model at runtime.
The model is from the MediaPipe Face Landmarker project; see the
[MediaPipe license](https://github.com/google-ai-edge/mediapipe/blob/master/LICENSE).
