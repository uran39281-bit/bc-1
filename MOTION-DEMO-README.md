# BLACK ICE Simple Demo

A separate Android demo based on the real BLACK ICE 1.5.14 editor, with a simpler **Edit → Animate → More** panel. It uses native layers, the real timeline, ICE Lite preview and native video export.

## Start in four steps

1. Install **BLACK-ICE-Simple-Demo.apk** and open **BLACK ICE Simple Demo**. Tap **Open motion demo** and choose **Headline** in the layer selector.
2. In **Edit**, change the text and tap **Apply text**. Drag the object in the preview to move it.
3. Open **Animate**, choose a speed, then try **Fade in**, **Slide up** or **Pop in**. Tap **Preview animation** to watch.
4. Tap **Save project** to keep editing later, or **Export** to make a video.

The home screen also has a short **Quick tutorial**. Every press of **Open motion demo** creates a fresh project. Your saved edits remain in **Your projects**.

## Edit your scene

Use the layer selector or the timeline to choose an object. The **Edit** section shows controls for that object:

- **Text:** Change the words and tap **Apply text**.
- **Color:** Choose a new layer color.
- **Move & resize:** Open the native transform controls. You can also drag in the preview; corner handles resize and the round handle rotates.
- **Route:** Tap **Edit route points**, drag existing points or tap to add one, then tap **Save route**.

Use **+ Add** to add text, a shape, an image or a route. **Undo** and **Redo** let you try changes and step back.

**Rename layer** changes the timeline label. Use **Apply text** to change the words visible in the video.

## Add animation

The **Animate** section gives you simple choices:

| Choice | Result |
| --- | --- |
| **Fade in** | The object appears gradually. |
| **Slide up** | The object rises into place. |
| **Pop in** | The object grows into place. |
| **Draw route** | A route is revealed over time. |

Choose **Fast**, **Normal** or **Slow** for the animation speed, then tap the animation you want. **Preview animation** plays it. Use **Undo** to restore the previous motion.

The sample's **Moving marker** has separate position keys. Reshaping the route does not automatically change the marker's movement.

## Extra controls

Open **More** when you need exact keyframes, easing, layer timing or layer management. **Backward / Forward** changes visual stacking; **Duplicate / Delete layer** manages objects.

To make custom movement, open **More → Advanced keyframes**. Choose a property, set a time and tap **Seek**, then enter a value and tap **Save key**. Repeat at a later time with another value. **Two-key motion** enters both values together; **Keys & easing** adjusts saved keys. **Save key** adds or updates a key.

## Start your own project

**Start blank motion project** creates a six-second 16:9 project with an editable background. Use **+ Add** to build your scene. New objects begin at the playhead, so move it to the beginning first if the object should last the whole scene.

The demo supports 20 graphic layers; the example uses 18. Its map and **2.4 km** value are illustrative sample content.

## Save and export

- **Save project** keeps your editable layers and animation in this demo app.
- **Export** creates a video through the native editor.
- **Export project (.ice)** makes an editable backup. Keep its chosen passphrase with your own records.

This app installs as **BLACK ICE Simple Demo**, using **com.blackice.bc1.motiondemo.simple** and its own project storage. It installs alongside regular BLACK ICE and the earlier BLACK ICE Motion Demo. Their projects stay in those apps; no uninstall is needed.

Earlier browser-demo JSON files use a different format. Start with the Android sample or a blank project here.

## Development build

The `bc1MotionDemo` variant uses the separate debug key at `.motion-demo-signing/simple-demo-debug.keystore` in the repository root. CI restores that key from its dedicated cache and creates it only when absent. Standard BLACK ICE signing is unchanged.

For a local build, create the demo key once from the repository root:

```bash
mkdir -p .motion-demo-signing
keytool -genkeypair -noprompt -keystore .motion-demo-signing/simple-demo-debug.keystore \
  -storetype JKS -storepass android -keypass android -alias androiddebugkey \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

Then run `gradle -p BC-1 -Pbc1MotionDemo -Pbc1Lite assembleDebug`. Keep the same demo key for subsequent updates to that installation; do not commit the keystore.
