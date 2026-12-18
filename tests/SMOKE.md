# Re-run the API 36 swipe regression
Use an idle Apple Silicon Mac with Google's API 36 ARM64 google_apis image and Android SDK tools already installed. Do not use an existing AVD or a physical device. The helper expects **a new private temporary folder containing nothing except the preview named app.apk**. It builds a temporary AVD there, runs it headlessly with an isolated ADB server and emulator address, uses synthetic sensors, exercises Start/swipe/revoke, stops the AVD and private server. The helper does not delete the caller's folder. After checking that its private ports (5049, 5588, 5589) have closed, remove only the temporary test folder you created.

    T=$(mktemp -d /private/tmp/atlas-swipe.XXXXXXXX)
    cp /path/to/AtlasMotion-0.1.1-preview.apk "$T/app.apk"
    bash tests/mac-swipe-smoke.sh "$T"

Expected: service active before swipe; absent after swipe; history contains 'Stopped: notification dismissed', interrupted-burst and end markers; post-dismissal movement/GPS does not increase count; explicit restart followed by revoking notification permission ends recording; reopening leaves it off.
