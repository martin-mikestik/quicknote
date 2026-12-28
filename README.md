# quicknote

An Android note box built to open as fast as possible. It floats over the dimmed home screen with the keyboard up, and launching reads nothing from storage.

- **Text field** (top): where you write. Every launch starts a new note, saved as you type. It is read-only whenever the keyboard is hidden; tapping it does not bring the keyboard back, the "Focus text field" action does.
- **Gesture field** (below): where you draw gestures. Up sends the note; down then up opens settings, where actions are assigned to gestures, volume up (short and long press) and volume down (short press). Volume up with nothing assigned still changes the volume.
- **Importance** (1 to 10, default 1): the one fixed gesture. Swipe up, then down, and keep sliding: down raises it, up lowers it, until you lift the finger.
- **Tags**: letters, digits and `-`, each with a color. Swipe left, then right, and keep sliding to step through tags, most recently used first; lift to add or remove the one in the middle. How far to slide per tag is set in settings (sensitivity 1 to 5). The "Find tag" action searches by name, and "Create tag" makes a new one. Tag colors are set in settings. Tags go into the note's front matter, where Obsidian reads them.
- **Share into QuickNote**: share text or a link from any app and pick QuickNote: it opens a new note with it.
- **Lock screen tile**: add the "New note" tile to Quick Settings. On a locked phone it opens a write-only note screen over the lock screen; the random note, previous note and settings ask for an unlock first, and the screen closes as soon as it is hidden.
- **Hold animation**: choose in settings what shows while volume down is held to delete: a ring, a fuse burning around the note, a rising red tide, or the note trembling.
- **Taps**: double tap and triple tap on the gesture field can be given actions like the drawn gestures.
- **Tag filter**: the "Filter previous notes by tag" action picks tags; previous note then only shows notes with at least one of them, until "Show all". The info line shows the filter.
- **Empty notes**: sending or deleting an empty note plays the animation and stores nothing.
- **Delete animation**: choose in settings how a deleted note goes: it turns to dust, vanishes in smoke, or crumples and drops.
- **Smoke**: a note that leaves (sent up, or pushed left or right by the random, previous and history actions) leaves colored smoke in its tags' colors (grey-white without tags), simulated on the GPU. Sent notes fill the whole screen with it; sideways smoke stays within the text field's height. Tune it in `prototype/smoke.html` (open it in a browser), copy its values into `SmokeView.java`, and run `python3 prototype/gen_shaders.py` to copy its shaders.
- **Random note**: shows a stored note, picked with importance as its weight.
- **Previous note**: goes back to the note shown before this one, repeatedly, like a browser's back button. It also works after a relaunch.
- **History** (in settings): the latest notes shown, 50 by default. Tap one to show it.
- **Delete**: hold volume down until the ring fills, 3 seconds by default and settable to a tenth of a second. Let go to cancel.
- **Obsidian** (in settings): pick a vault and a folder in it. Notes changed from then on are copied there when you leave them, named after their creation time. The copy goes one way. A copy edited in Obsidian is never overwritten or deleted; later changes go to a new file.
- **Fonts** (in settings): one for the interface and one for notes, from ten bundled fonts or the phone's own. They come unmodified from Google Fonts under the SIL Open Font License; the licences are in `app/assets/fonts/licenses`.
- Back hides the keyboard, then closes the app. Notes are kept even if not sent; erasing all the text of a note deletes it.
- Notes are Markdown files in `Documents/QuickNote`, with `importance` in the front matter.

Needs Android 11 or newer. Build with `./build.sh <versionCode> <versionName>` (Android SDK and JDK 17, no Gradle).
