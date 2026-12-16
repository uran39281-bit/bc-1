# BLACK ICE Motion Demo

A separate Android demo based on the real BLACK ICE 1.5.14 editor. It uses native layers, the real timeline, ICE Lite preview and native video export.

## Install and start

1. Install the supplied **BLACK ICE Motion Demo** APK.
2. Open **BLACK ICE Motion Demo** in your app drawer. It has a separate application identity and project storage from regular BLACK ICE.
3. Press **Continue** on the demo introduction, then **Open motion demo**.
4. The editor opens a fresh twelve-second project at 1.5 seconds. Press **Beginning**, then **Play / pause**, to watch the whole scene.

Each press of **Open motion demo** creates a new project. Existing demo edits remain in **Your projects**.

## Make the first change

Select **Headline** in the timeline or through the **Layer** button in Motion Lab. Change **Text shown on canvas** and press **Apply text**. The title on the canvas updates.

Use **Color** to change its fill. Drag the object in the preview to move it. The corner handles resize it; the round handle rotates it. **Move & transform** opens exact native controls.

**Rename layer** only changes its timeline label. Use the text field to change the visible words.

## Try the route

1. Select **Route**.
2. Press **Edit route points**.
3. Drag an existing point or tap to add a point. **Remove point** removes the selected point.
4. Press **Save route**.
5. Use **Route style** to change the stroke width, arrow tip or closed-path settings.
6. Press **Animate route reveal**, then play from the beginning.

The filled **West district** and **East district** layers also have editable points. Their colors, shape and timing can all change.

The sample's **Moving marker** has its own X and Y keyframes. Its original motion matches the original route. After reshaping the route, adjust the marker's position keys if you want it to follow your new shape.

## Build a movement with two keyframes

1. Select a layer, choose **X position**, and enter a starting time in **Time (s)**.
2. Press **Seek**, enter the starting position, and press **Save key**.
3. Seek to a later time, enter a different position, and press **Save key** again.
4. Return to the beginning and play.

**Two-key motion** lets you enter both times and values together. **Keys & easing** edits the saved points and the motion between them. **Animate entrance** adds a fade and upward slide. **Clear property keys** makes the chosen property static at its current value.

Motion Lab's **Save key** always adds or updates a key. In the advanced native property controls, a filled diamond toggles that key off.

## Build your own scene

Choose **Start blank motion project** on the home screen. It opens a six-second 16:9 project with one editable background. Add text, shapes, pictures or routes with the Motion Lab buttons.

Use **Backward / Forward** for visual stacking, **Layer timing** for start and end times, and **Duplicate / Delete layer** to manage objects. The demo supports up to 20 graphic overlays; the sample uses 18.

New objects begin at the playhead. Return to the beginning before adding an object that should appear for the whole scene.

## Save and export

- **Save project** keeps your editable layers and animation in this demo installation.
- **Export** renders a finished video through the native editor.
- **Export project (.ice)** creates a portable editable project backup. Keep the chosen passphrase with your own records.

The earlier browser demo's JSON file uses a different project format. Start this Android demo with the built-in sample or a blank project.

## About the sample

The twelve-second scene contains a title entrance, two editable map regions, an animated route, a moving marker, a callout and a growing chart bar. Timeline landmarks identify those stages.

The map and **2.4 km** number are illustrative sample content. Replace them with your own media and verified information for a real story.

This is a demo installation with its own app ID, **com.blackice.bc1.motiondemo**. Regular BLACK ICE remains a separate app with its own data.
