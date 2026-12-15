# Eye Mouse and Hand Mouse for Android

This project publishes six separate Android apps:

- **Eye Mouse** moves an on-screen pointer with your eyes and taps after two
  left-eye winks.
- **Hand Mouse** moves the pointer with your hand and clicks when you pinch
  your thumb and index finger together.
- **Phone UI Simulator** provides an original iPhone-inspired home screen,
  animated settings, working calculator, camera, calendar, and Control Center.
- **Photo Companion** shows on-device face landmarks on a selected photo or
  live front-camera preview, with optional text/voice chat to a clearly labeled
  AI using your own compatible provider credentials.
- **Street Drive** is an original low-poly 3D city driving game with pedestrians,
  three vehicle types, two switchable original characters, and touch controls.
- **SK Vision Cast** receives a screen cast from a compatible PeerJS sender.

## Install

Download **eye-mouse.apk**, **hand-mouse.apk**, **phone-ui-simulator.apk**,
**photo-companion.apk**, **street-drive.apk**, or **sk-vision-cast.apk** from the
[Releases page](https://github.com/mustafayevrahil80-creator/Handmouse/releases).
Install the selected APK (Android 8.0 or later); Android may ask you to allow
installation from your browser or file manager. The apps can be installed
independently or together.

The simulator uses original icons and styling rather than Apple logos. It does
not add a simulated notch. Control Center radio toggles are visual simulator
controls and do not change the Android device radios.

## Phone UI Simulator

Swipe down from the top of the screen for Control Center, swipe up from the
bottom to return home, and swipe horizontally to change home pages. The
calculator performs basic arithmetic, calendar dates and months are selectable,
and the camera previews and saves photos to `Pictures/PhoneSimulator`.

## Photo Companion

Choose a photo you own or have permission to use to display detected facial
landmark dots. With the optional voice mode, it overlays a simple, labeled mouth
animation while a generic device TTS voice reads replies; it does not clone
the pictured person's voice. Its
optional live front-camera view tracks landmarks on-device and does not record
or upload frames. Chat is a separate, clearly identified AI and never receives
the selected photo or camera frames. Configure a compatible HTTPS
chat-completions endpoint, model, and your own API key in chat settings; API
charges may apply. The key is kept in memory only and cleared when the app
closes. Without a key, a basic offline responder is available, but it is not a
generative AI. Chat replies use the device's text-to-speech voice; the mouth
effect is a simple animation on a still photo, not realistic generated video.
Voice input uses the device speech-recognition activity and follows that
service's privacy settings. If speech playback is unavailable, the app offers
Android's TTS settings and voice-data installer. It is not a FaceTime-style
live AI video call; generated real-time avatar video requires a separate
third-party service and credentials.

## Street Drive

Play in landscape. Drag the left joystick up/down to move and left/right to
turn; the right ▲/▼ buttons also drive forward/reverse. Drag on the open right
side of the scene to orbit the camera and look around. Walk close to a parked
car for its **GET IN** button; use the same button to exit. Tap **SWITCH** to
change between Mara and Nico. Explore the procedural city, meet pedestrians,
and try the coupe, SUV, and pickup. This is an original small-scale low-poly
game, not a recreation of GTA or its characters, map, or assets.

## SK Vision Cast

Open **SK Vision Cast** on Android, enter the four-digit code shown by the
casting host, and tap **Connect**. It receives the PeerJS video stream and
displays it full-screen. The host can be the standalone `sk-vision-cast.html`
page or a compatible SK Vision sender. Both devices need internet access for
PeerJS signaling; direct video uses WebRTC and works best on the same Wi-Fi.

## Hand Mouse

1. Open **Hand Mouse**, enable **Hand Mouse pointer and click** in Android
   Accessibility settings, and allow camera access.
2. Tap **Start hand tracking** and show one open hand to the front camera.
3. Move your hand left/right/up/down to move the pointer. Touch your thumb and
   index finger to click once; separate them before pinching again.
4. Use **Stop hand tracking** when finished.

Keep your hand visible and palm facing the camera. Point with your index finger
and curl your other fingers; the pointer hides when this gesture is not visible.
Moving the pointing finger left/right/up/down moves the pointer in the same
direction. The pointer uses smoothing to reduce jitter; the selected camera
resolution is shown in the status.

## Eye Mouse

1. Enable **Eye Mouse pointer and click** in Android Accessibility settings.
2. Start eye tracking and allow camera access.
3. Calibrate gaze by following all nine on-screen dots. It automatically saves
   each dot when the camera sees a short steady gaze.
4. Look to move the pointer and wink the left eye twice to tap.

## Privacy and permissions

Each app uses the front camera only while tracking. Hand/face landmarks are
processed on-device; camera frames are not uploaded or stored. Each app has an
independent accessibility service used only to draw its pointer and dispatch
clicks; it does not inspect screen text or content. Android displays an
ongoing camera notification while tracking.

## Build

The GitHub Actions workflow tests and builds all apps on pushes to `main`,
uploads the APKs as workflow artifacts, and attaches them to a GitHub Release.
To build locally, install JDK 17, Android SDK platform 35, and Gradle 8.10.2,
then run:

```sh
gradle --no-daemon assembleDebug
```

The face and hand landmark models are bundled in `app/src/main/assets` and
`handmouse/src/main/assets`, respectively, so inference works without model
downloads at runtime. Both use MediaPipe models; see the
[MediaPipe license](https://github.com/google-ai-edge/mediapipe/blob/master/LICENSE).
