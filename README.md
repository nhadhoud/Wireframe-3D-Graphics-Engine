# Wireframe 3D Graphics Engine

A JavaFX wireframe viewer with parallel vertex transformations and live projection controls.

## Run

Install [JDK 21](https://adoptium.net/temurin/releases/?version=21) and unzip the [JavaFX 21 SDK](https://gluonhq.com/products/javafx/) for your platform. In PowerShell, run these commands from the project root. Replace the example SDK path with your own.

```powershell
$fx = 'C:\javafx-sdk-21.0.6\lib'
javac --module-path "$fx" --add-modules javafx.controls -d out Main.java Shape.java ObjFileLoader.java Rasterizer.java
java --module-path "$fx" --add-modules javafx.controls -cp out Main
```

On macOS or Linux, set `fx="/path/to/javafx-sdk/lib"` and reuse both commands.

## Explore a model

Choose **Cube**, **Pyramid**, **Sphere**, **Torus** or **Cylinder**, or click **Open OBJ…** to browse for a mesh. Switch between **Perspective** and **Orthographic** projection.

| Action | Control |
| --- | --- |
| Select or deselect | Click a model or its list entry to select it. Click empty canvas space to deselect. |
| Move or rotate the selected model | Left-drag to move. Right-drag to rotate. |
| Orbit or pan the camera | Middle-drag to orbit. Use **WASD** to pan. |
| Zoom | Scroll to zoom. Double-click the middle mouse button to restore 1×. |
| Reset the scene | **Clear** removes all models and resets the camera. |

## Manage loaded objects

**Show loaded objects** and **Hide loaded objects** toggle the list. The button appears only when a model is loaded.

- Double-click a name to rename that copy. Press **Enter** or click away to save, or **Esc** to cancel. The OBJ file stays unchanged.
- Click the eye to hide or show a model, the overlapping squares to duplicate it, or the circular close icon to unload it. **Delete** also unloads the selected row when the list has focus.

## Rendering modes

- **Wireframe** draws every edge inside the viewport.
- **Back-face culling** skips polygons facing away from the camera. Front faces use counterclockwise vertex order.
- **Hidden-line removal** makes overlapping objects and complex meshes easier to read. A shared Z-buffer records the nearest surface at each pixel. The renderer skips any part of an edge behind that surface.

All modes use frustum culling and clip lines to the canvas. Try rotating a cube, then switching modes without moving it.
