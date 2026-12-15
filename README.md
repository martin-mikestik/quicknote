# quicknote

An Android note box built to open as fast as possible. It floats over the dimmed home screen with the keyboard up, and launching reads nothing from storage.

- **Text field** (top): where you write. Every launch starts a new note, saved as you type. It is read-only whenever the keyboard is hidden; tapping it does not bring the keyboard back, the "Focus text field" action does.
- **Gesture field** (below): where you draw gestures. Up sends the note; down then up opens settings, where all gestures but one, and short and long presses of the volume buttons, can be assigned. A volume button with nothing assigned still changes the volume.
- **Importance** (1 to 10, default 1): the one fixed gesture. Swipe up, then down, and keep sliding: down raises it, up lowers it, until you lift the finger.
- **Random note**: shows a stored note, picked with importance as its weight.
- **Previous note**: goes back to the note shown before this one, repeatedly, like a browser's back button. It also works after a relaunch.
- **History** (in settings): the latest notes shown, 50 by default. Tap one to show it.
- Back hides the keyboard, then closes the app. Notes are kept even if not sent; erasing all the text of a note deletes it.
- Notes are Markdown files in `Documents/QuickNote`, with `importance` in the front matter.

Needs Android 11 or newer. Build with `./build.sh <versionCode> <versionName>` (Android SDK and JDK 17, no Gradle).
