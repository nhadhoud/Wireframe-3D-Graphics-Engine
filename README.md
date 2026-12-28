# Wireframe 3D Graphics Engine

3D wireframe renderer in JavaFX with parallel vertex transformations. The built-in shapes use perspective projection; OBJ files loaded through the filename field use orthographic projection.

## Run

Install a [JDK 21](https://adoptium.net/temurin/releases/?version=21) and download the [JavaFX 21 SDK](https://gluonhq.com/products/javafx/) for your OS and architecture. Unzip the SDK and point `PATH_TO_FX` at its `lib` directory. On Linux, JavaFX 21 also requires GTK 3 and a graphical session.

Run these commands from the repository root, where `Main.java` and `assets/` are located.

**Windows (PowerShell)**

```powershell
$env:PATH_TO_FX = "C:\path\to\javafx-sdk-21\lib"
New-Item -ItemType Directory -Force out | Out-Null
javac --module-path "$env:PATH_TO_FX" --add-modules javafx.controls -d out Main.java Shape.java ObjFileLoader.java
java --module-path "$env:PATH_TO_FX" --add-modules javafx.controls -cp out Main
```

**Linux and macOS**

```sh
export PATH_TO_FX="/path/to/javafx-sdk-21/lib"
mkdir -p out
javac --module-path "$PATH_TO_FX" --add-modules javafx.controls -d out Main.java Shape.java ObjFileLoader.java
java --module-path "$PATH_TO_FX" --add-modules javafx.controls -cp out Main
```

## Controls

- Click **Cube**, **Pyramid**, **Sphere**, **Torus** or **Cylinder** to add a built-in shape.
- Enter `suzanne.obj` or `teapot.obj` and click **Load**. For your own mesh, save it under `assets/` and enter its filename. The loader reads vertex and face records with positive vertex indices, separated by spaces or tabs.
- Drag on the canvas to rotate, scroll to zoom, and press **W**, **A**, **S** or **D** to move the shapes. Click **Clear** to remove them.

## Troubleshooting

- If `javac` is not found, install the JDK (not just the runtime) and put its `bin` directory on your PATH.
- If `javafx.controls` is not found, check that `PATH_TO_FX` points to the extracted SDK's `lib` directory.
- If an OBJ is rejected as invalid, check that face indices are positive and refer to vertices in the file.
- If a model cannot be found, launch from the repository root and check that the filename matches the file under `assets/`, including case and the `.obj` extension.
