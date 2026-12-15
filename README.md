# quicknote

A write-only Android note box built to open as fast as possible. It floats over the dimmed home screen with the keyboard up.

- Every launch starts a new note, saved as you type.
- The slider at the bottom left sets importance from 1 (top, the default) to 10.
- Draw gestures in the rectangle beside it: up sends the note, up then down opens settings. Ten more are recognized but do nothing yet.
- Back hides the keyboard, then closes the app. The note is kept even if you did not send it.
- Notes are Markdown files in `Documents/QuickNote` on the phone, with `importance` in the front matter. The app never reads them.

Needs Android 11 or newer. Build with `./build.sh <versionCode> <versionName>` (Android SDK and JDK 17, no Gradle).
