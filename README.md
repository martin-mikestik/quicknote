# quicknote

A write-only Android note box built to open as fast as possible. It floats over the dimmed home screen with the keyboard up.

- Every launch starts a new note. It saves as you type; tap outside or go back to close.
- Notes are Markdown files in `Documents/QuickNote` on the phone. The app never reads them.
- The line under the text shows how long the launch took.

Needs Android 11 or newer. Build with `./build.sh <versionCode> <versionName>` (Android SDK and JDK 17, no Gradle).
