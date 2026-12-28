# Wireframe 3D Graphics Engine

A JavaFX wireframe viewer with parallel vertex transformations and live projection controls.

## Run

Install [JDK 21](https://adoptium.net/temurin/releases/?version=21) and unzip the [JavaFX 21 SDK](https://gluonhq.com/products/javafx/) for your platform. Run from the project root in PowerShell.

```powershell
$fx = 'C:\javafx-sdk-21.0.6\lib'
javac --module-path "$fx" --add-modules javafx.controls -d out Main.java Shape.java ObjFileLoader.java Rasterizer.java
java --module-path "$fx" --add-modules javafx.controls -cp out Main
```

On macOS or Linux, set `fx="/path/to/javafx-sdk/lib"` and reuse both commands.

## Explore a model

Choose a built-in shape, click **Open OBJ** to browse, or type `suzanne.obj` in the filename box to load from `assets/`. Models are centered and scaled to fit.

- Double-click a name in **Loaded objects** to rename that instance. Press **Enter** or click away to save, or **Esc** to cancel. The OBJ file stays unchanged.
- Toggle **Loaded objects** to show or hide the list. Click the eye to hide a model or the crossed-out eye to restore it in place. Click the overlapping squares to duplicate a model. The selected copy starts slightly offset. Click the circular close icon beside a model to unload that copy, or select it and press **Delete**.
- Click a model or select it in **Loaded objects** to highlight it in blue. Click empty space to deselect. **Left-drag** anywhere on the canvas to move it or **right-drag** to rotate it independently.
- **Middle-drag** to orbit the camera around the scene, even without a selection. **WASD** pans the camera up, left, down and right. Scroll to magnify the view around its center. Double-click the middle button to restore 1×. **Clear** removes all models and resets the camera.
- Switch between **Perspective** and **Orthographic**.

## Rendering modes

- **Wireframe** draws every edge inside the viewport.
- **Back-face culling** skips polygons facing away from the camera. Front faces use counterclockwise vertex order.
- **Hidden-line removal** makes overlapping objects and complex meshes easier to read. A shared Z-buffer records the nearest surface at each pixel. The renderer skips any part of an edge behind that surface.

All modes skip meshes outside the viewing frustum and clip lines to the canvas. Try rotating a cube, then switching modes without moving it.
