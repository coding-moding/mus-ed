# MusEd - Music Notation Editor

A Kotlin Android app for handwritten music notation with TensorFlow Lite recognition.

MusEd lets a user write notes directly on one or more treble staffs with a stylus (or
finger). After a short pause the handwritten stroke is recognized and replaced by a
vector-drawn note. The score can be played back and exported as MusicXML.

## Original request

create project in mus-ed folder.
1. use tensorflow lite.
2. no camera & opencv needed. image preparation not needed - user write with stylus.
3. user writes music notes in a bar and sheet music recognized lazily (in 1-2 seconds) and handwritten notes replaced by recognized ones (vector images)
4. use multi-staff representation.
5. enable zoom by gestures.
6. menu to save file as musicxml.
7. options menu.
8. play/pause button.
9. use 2-space tabs (indentation) for source files. keep 4-space tabs for existing code, they will be formatted later.

## Implemented features

- Multi-staff notation (2-6 treble staves, configurable in options).
- Handwritten note recognition with TensorFlow Lite. If no compatible
  `note_model.tflite` asset is present, a built-in heuristic recognizer is used.
- Lazy recognition: a stroke is recognized 0.8-2.0 seconds after it is finished
  (default 1.2 s). The gray stroke is removed and a vector note is drawn instead.
- Vector note rendering (note heads, stems, flags) with Compose Canvas.
- Stylus/finger input with single-stroke drawing and two-finger pinch zoom
  (0.5x-4x), plus zoom buttons.
- Play/pause/resume playback of the recognized score using synthesized PCM audio.
- Save/export as MusicXML through the Android document picker.
- Options menu with a settings dialog for tempo, staff count, and recognition delay.
- Clear-all action.
- No camera, OpenCV, or image preprocessing.

## Recognition model

The app uses `org.tensorflow:tensorflow-lite:2.16.1`. To use a real model, place a
compatible model at:

```
app/src/main/assets/note_model.tflite
```

Expected model contract:

- Input: float32 tensor shaped `[1, 128, 128, 1]`, ink in `[0, 1]` on a black
  background (the stroke is rasterized and fitted with padding).
- Output: float32 tensor shaped `[1, 18]`:
  - `[0..11]` pitch-class logits (C, C#, D, D#, E, F, F#, G, G#, A, A#, B)
  - `[12..16]` duration logits (whole, half, quarter, eighth, sixteenth)
  - `[17]` stem-up logit

The octave is chosen from the stroke's vertical position within the staff. If the
model is missing, has an incompatible shape, or inference fails, the heuristic
recognizer estimates pitch from the Y position and duration from the number of
stroke points.

## MusicXML export

Export creates a MusicXML 4.0 partwise score with one part per staff, 4/4 time,
C major, treble clef, and 4 divisions per quarter note. Notes are placed by their
recognized horizontal position; rests fill gaps, overlapping notes are shifted to
keep the part sequential, and notes split across bar lines use ties. Whole, half,
quarter, eighth, and sixteenth notes are supported.

## Playback

Playback synthesizes a mono 44.1 kHz 16-bit PCM mix of all notes on an
`AudioTrack` and supports play, pause, and resume. The tempo setting (40-240 BPM)
controls note timing.

## Build

Requirements: JDK 17 and an Android SDK with compile SDK 34.

```bash
./gradlew assembleDebug
```

The debug APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

A GitHub Actions workflow is provided in `.github/workflows/build.yml`.

## Project structure

```
mus-ed/
├── app/
│   ├── src/main/
│   │   ├── java/com/mus_ed/
│   │   │   ├── MainActivity.kt
│   │   │   ├── model/
│   │   │   │   ├── Note.kt
│   │   │   │   └── StaffLayout.kt
│   │   │   ├── recognition/
│   │   │   │   ├── NoteRecognitionEngine.kt
│   │   │   │   ├── TfliteNoteRecognizer.kt
│   │   │   │   └── HeuristicNoteRecognizer.kt
│   │   │   ├── playback/
│   │   │   │   └── PlaybackEngine.kt
│   │   │   ├── musicxml/
│   │   │   │   └── MusicXmlExporter.kt
│   │   │   └── ui/
│   │   │       ├── EditorViewModel.kt
│   │   │       ├── MusicEditorScreen.kt
│   │   │       └── StaffCanvas.kt
│   │   ├── res/
│   │   │   ├── assets/.gitkeep
│   │   │   ├── drawable/ic_launcher.xml
│   │   │   └── values/
│   │   │       ├── colors.xml
│   │   │       ├── strings.xml
│   │   │       └── themes.xml
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── .github/workflows/build.yml
├── gradle/wrapper/
├── gradlew
├── gradlew.bat
├── settings.gradle.kts
├── build.gradle.kts
└── gradle.properties
```

## Notes

- New source files use 2-space indentation.
- The TensorFlow Lite model is optional; the heuristic fallback keeps the app
  usable without training or bundling a model. Improving recognition accuracy and
  adding rests/accidentals remain future work.
- Stylus and touch input are both supported; pinch gestures zoom the score.