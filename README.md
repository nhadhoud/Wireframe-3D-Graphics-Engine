# Wireframe 3D Graphics Engine

A JavaFX wireframe viewer with parallel vertex transformations and live projection controls.

![Flat shading and cast shadows on six models in the JavaFX viewer](assets/flat-shading.jpg)

## Run

Install [JDK 21](https://adoptium.net/temurin/releases/?version=21) and unzip the [JavaFX 21 SDK](https://gluonhq.com/products/javafx/) for your platform. In PowerShell, run these commands from the project root. Replace the example SDK path with your own.

```powershell
$fx = 'C:\javafx-sdk-21.0.6\lib'
javac --module-path "$fx" --add-modules javafx.controls -d out Main.java Shape.java ObjFileLoader.java Rasterizer.java
java --module-path "$fx" --add-modules javafx.controls -cp out Main
```

On macOS or Linux, set `fx="/path/to/javafx-sdk/lib"` and reuse both commands.

## Explore a model

Click **Show controls** to open a shortcut guide in a separate window.

Choose **Cube**, **Pyramid**, **Sphere**, **Torus** or **Cylinder**, or click **Open OBJ…** to browse for a mesh. Switch between **Perspective** and **Orthographic** projection.

| Action | Control |
| --- | --- |
| Select or deselect | Click a model or its list entry to select it. Click empty canvas space to deselect. |
| Move or rotate the selected model | Drag to move. Hold the right mouse button and drag to rotate. |
| Orbit or move the camera | Hold the middle mouse button and drag to orbit. Use **WASD** to move the camera. |
| Scale selected model | **Shift+scroll wheel** over the canvas (10%–500%). |
| Zoom | Use the scroll wheel to zoom. Double-click the middle mouse button to restore 1×. |
| Reset the scene | **Clear** removes all models and resets the camera. |

## Manage loaded objects

**Show loaded objects** and **Hide loaded objects** toggle the list. The button appears only when a model is loaded.

- Double-click a name to rename that copy. Press **Enter** or click away to save, or **Esc** to cancel. The OBJ file stays unchanged.
- Click the eye to hide or show a model, the overlapping squares to duplicate it, or the circular close icon to unload it. **Delete** also unloads the selected row when the list has focus.

## Rendering modes

- **Wireframe** draws every edge inside the viewport.
- **Back-face culling** skips polygons facing away from the camera. Front faces use counterclockwise vertex order.
- **Hidden-line removal** makes overlapping objects and complex meshes easier to read. A shared Z-buffer records the nearest surface at each pixel. The renderer skips any part of an edge behind that surface.
- **Flat shading** fills each face with one color. Ambient light keeps shaded faces visible. A directional light brightens faces pointing toward it. Visible models cast shadows on other models. **Shift+drag** to move the light source.
- **Phong shading** smooths normals across neighboring faces and computes diffuse light and glossy highlights per pixel. **Shift+drag** moves the light. Both shaded modes support cast shadows.

## Profiler

Click **Profiler** to see CPU time per redraw, geometry and shadow costs, camera culling, transformed vertices, faces and shaded samples. The mean and peak cover up to 60 redraws and reset when you change projection or rendering mode. The viewer redraws on input. Timings exclude final screen presentation.

Frustum culling skips off-screen models during camera rendering. They can still cast shadows. Wireframe edges are clipped to the canvas. Try rotating a cube, then switching modes without moving it.
