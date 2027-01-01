import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import java.io.File;
import java.io.IOException;
import javafx.beans.binding.Bindings;
import java.util.Locale;

public class Main extends Application {
    private final Canvas canvas = new Canvas(1200, 690);
    private static final class Model {
        private String name;
        private final Shape shape;

        Model(String name, Shape shape) {
            this.name = name;
            this.shape = shape;
        }

        Shape shape() { return shape; }
        @Override public String toString() { return name; }
    }
    private final ListView<Model> models = new ListView<>();
    private static final int VISIBLE_ROWS = 12;
    private final ChoiceBox<String> projection = new ChoiceBox<>();
    private static final double FOV_DEGREES = 60;
    private final ChoiceBox<String> mode = new ChoiceBox<>();
    private final Rasterizer.Shadows shadows = new Rasterizer.Shadows();
    private final Rasterizer raster = new Rasterizer((int)canvas.getWidth(), (int)canvas.getHeight());
    private static final String PHONG = "Phong shading";
    private final ToggleButton profile = new ToggleButton("Profiler");
    private final Label stats = new Label();
    private final double[] samples = new double[60];
    private int sampleCount, sampleIndex;
    private static final String FLAT = "Flat shading";
    private double lightAzimuth = -35, lightElevation = 40;
    private static final String BACK = "Back-face culling";
    private static final String HIDDEN = "Hidden-line removal";
    private final Label status = new Label();
    private final Label faceCount = new Label();
    private boolean clearOnRelease;
    private double previousX, previousY;
    private float cameraX, cameraY, cameraZ, cameraYaw, cameraPitch;
    private double zoom = 1;

    public static void main(String[] args) { launch(args); }

    @Override
    public void start(Stage stage) {
        Shape.setDefaultOriginX((float) canvas.getWidth() / 2);
        Shape.setDefaultOriginY((float) canvas.getHeight() / 2);
        HBox tools = new HBox(10);
        tools.setAlignment(Pos.CENTER_LEFT);
        tools.setPadding(new Insets(10));
        for (String name : new String[]{"Cube", "Pyramid", "Sphere", "Torus", "Cylinder"}) {
            Button button = new Button(name);
            button.setOnAction(e -> addModel(new File("assets", name.toLowerCase(Locale.ROOT) + ".obj")));
            tools.getChildren().add(button);
        }
        Button open = new Button("Open OBJ…");
        open.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Open a Wavefront mesh");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Wavefront OBJ", "*.obj", "*.OBJ"));
            File assets = new File("assets");
            if (assets.isDirectory()) chooser.setInitialDirectory(assets.getAbsoluteFile());
            File file = chooser.showOpenDialog(stage);
            if (file != null) addModel(file);
        });
        Button clear = new Button("Clear");
        clear.setOnAction(e -> {
            models.getItems().clear();
            cameraX = cameraY = cameraZ = cameraYaw = cameraPitch = 0;
            zoom = 1;
            redraw();
        });
        projection.getItems().addAll("Perspective", "Orthographic");
        projection.getSelectionModel().selectFirst();
        projection.setOnAction(e -> resetProfile());
        mode.getItems().addAll("Wireframe", BACK, HIDDEN, FLAT, PHONG);
        mode.getSelectionModel().selectFirst();
        mode.setOnAction(e -> resetProfile());
        profile.setOnAction(e -> resetProfile());
        stats.visibleProperty().bind(profile.selectedProperty());
        stats.managedProperty().bind(stats.visibleProperty());
        stats.setMouseTransparent(true);
        stats.setStyle("-fx-background-color: rgba(18,29,43,0.91); -fx-text-fill: white;"
                + "-fx-font-family: Consolas; -fx-font-size: 13px; -fx-padding: 12; -fx-background-radius: 6;");
        tools.getChildren().addAll(open, clear, new Separator(javafx.geometry.Orientation.VERTICAL),
                projection, mode, profile);
        canvas.setOnScroll(e -> {
            if (e.isShiftDown()) {
                Model selected = models.getSelectionModel().getSelectedItem();
                if (selected == null || !selected.shape().isVisible()) return;
                double delta = e.getDeltaY() != 0 ? e.getDeltaY() : e.getDeltaX();
                Shape shape = selected.shape();
                shape.setSize(shape.size() * Math.exp(delta / 400));
            } else {
                zoom = Math.clamp(zoom * Math.exp(e.getDeltaY() / 400), 0.1, 10);
            }
            e.consume();
            redraw();
        });
        canvas.setOnMousePressed(e -> {
            canvas.requestFocus();
            if (e.isMiddleButtonDown() && e.getClickCount() == 2) {
                zoom = 1;
                redraw();
            }
            clearOnRelease = false;
            if (e.isPrimaryButtonDown() && !(e.isShiftDown() && isShaded())) {
                Model hit = pick(e.getX(), e.getY());
                if (hit == null) {
                    clearOnRelease = true;
                } else {
                    selectModel(hit);
                }
            }
            previousX = e.getX();
            previousY = e.getY();
        });
        canvas.setOnMouseReleased(e -> {
            if (clearOnRelease) models.getSelectionModel().clearSelection();
            clearOnRelease = false;
        });
        canvas.setOnMouseDragged(e -> {
            clearOnRelease = false;
            float dx = (float) (e.getX() - previousX);
            float dy = (float) (e.getY() - previousY);
            Model selected = models.getSelectionModel().getSelectedItem();
            if (isShaded() && e.isShiftDown() && e.isPrimaryButtonDown()) {
                lightAzimuth = (lightAzimuth + dx * 0.5) % 360;
                lightElevation = Math.clamp(lightElevation - dy * 0.5, -90, 90);
            } else if (e.isMiddleButtonDown()) {
                cameraYaw = (cameraYaw + dx * 0.4f) % 360;
                cameraPitch = Math.clamp(cameraPitch + dy * 0.4f, -89f, 89f);
            } else if (selected != null && selected.shape().isVisible() && e.isSecondaryButtonDown()) {
                selected.shape().turn(dx * 0.4f, dy * 0.4f);
            } else if (selected != null && selected.shape().isVisible() && e.isPrimaryButtonDown()) {
                moveInView(selected.shape(), dx, dy);
            }
            previousX = e.getX();
            previousY = e.getY();
            redraw();
        });
        status.setPadding(new Insets(6, 10, 8, 10));
        TextField filename = new TextField();
        filename.setPromptText("Filename in assets/");
        Button load = new Button("Load");
        load.setOnAction(e -> addModel(new File("assets", filename.getText().strip())));
        filename.setOnAction(e -> load.fire());
        status.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(status, Priority.ALWAYS);
        faceCount.setMinWidth(Region.USE_PREF_SIZE);
        faceCount.setMouseTransparent(true);
        Button controls = new Button("Show controls");
        controls.setId("show-controls");
        controls.setStyle("-fx-focus-color: transparent; -fx-faint-focus-color: transparent;");
        Stage guide = createControlsWindow(stage);
        controls.setOnAction(e -> {
            canvas.requestFocus();
            guide.setIconified(false);
            guide.show();
            guide.toFront();
            guide.requestFocus();
        });
        HBox footer = new HBox(8, filename, load, controls, status, faceCount);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(4, 10, 8, 10));
        ToggleButton objects = new ToggleButton();
        objects.textProperty().bind(Bindings.when(objects.selectedProperty())
                .then("Hide loaded objects").otherwise("Show loaded objects"));
        objects.visibleProperty().bind(Bindings.isNotEmpty(models.getItems()));
        objects.managedProperty().bind(objects.visibleProperty());
        objects.setSelected(true);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        tools.getChildren().addAll(spacer, objects);

        models.getSelectionModel().selectedItemProperty().addListener((obs, old, current) -> redraw());
        models.setCellFactory(view -> new ModelCell());
        models.setFixedCellSize(36);
        models.prefHeightProperty().bind(Bindings.min(VISIBLE_ROWS, Bindings.size(models.getItems()))
                .multiply(models.getFixedCellSize()).add(2));
        models.setPrefWidth(274);
        models.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        models.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        models.visibleProperty().bind(objects.selectedProperty().and(objects.visibleProperty()));
        models.managedProperty().bind(models.visibleProperty());
        models.setOnKeyPressed(e -> {
            if (e.getTarget() instanceof TextInputControl) return;
            if (e.getCode() == javafx.scene.input.KeyCode.DELETE)
                unload(models.getSelectionModel().getSelectedItem());
        });
        // Overlay only the controls. Space between them belongs to the canvas.
        tools.setPickOnBounds(false);
        footer.setPickOnBounds(false);
        spacer.setMouseTransparent(true);
        status.setMouseTransparent(true);
        tools.setMaxHeight(Region.USE_PREF_SIZE);
        footer.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane viewport = new StackPane(canvas, tools, footer, models, stats);
        StackPane.setAlignment(stats, Pos.TOP_LEFT);
        StackPane.setMargin(stats, new Insets(52, 0, 0, 10));
        StackPane.setAlignment(tools, Pos.TOP_CENTER);
        StackPane.setAlignment(footer, Pos.BOTTOM_LEFT);
        StackPane.setAlignment(models, Pos.TOP_RIGHT);
        StackPane.setMargin(models, new Insets(50, 10, 0, 0));
        Scene scene = new Scene(viewport);
        scene.setOnKeyPressed(e -> {
            if (e.getTarget() instanceof TextInputControl || scene.getFocusOwner() instanceof TextInputControl) return;
            int dx = 0, dy = 0;
            switch (e.getCode()) {
                case W -> dy = -20;
                case S -> dy = 20;
                case A -> dx = -20;
                case D -> dx = 20;
                default -> { return; }
            }
            moveInView(null, dx, dy);
            e.consume();
            redraw();
        });
        redraw();
        stage.setTitle("3D Graphics Engine");
        stage.getIcons().add(new Image("file:assets/cube.png"));
        stage.setScene(scene);
        stage.setResizable(false);
        stage.show();
    }

    private Stage createControlsWindow(Stage owner) {
        Stage window = new Stage();
        window.initOwner(owner);
        window.setTitle("Graphics engine controls");
        GridPane grid = new GridPane();
        grid.setHgap(24);
        grid.setVgap(7);
        grid.setPadding(new Insets(16, 24, 22, 24));
        String[][] entries = {
            {"Objects"},
            {"Click model or list row", "Select"},
            {"Click empty space", "Deselect"},
            {"Drag / Right drag", "Move / Rotate"},
            {"Shift + scroll", "Scale"},
            {"Camera and light"},
            {"Middle drag", "Orbit"},
            {"WASD", "Move camera"},
            {"Scroll / Double middle click", "Zoom / Reset zoom"},
            {"Shift + drag", "Move light in Flat or Phong shading"},
            {"Loaded objects"},
            {"Double-click name", "Rename · Enter saves · Esc cancels"},
            {"Eye / Overlapping squares", "Show or hide / Duplicate"},
            {"Close icon / Delete", "Unload"}
        };
        for (int i = 0; i < entries.length; i++) {
            String[] item = entries[i];
            Label key = new Label(item[0]);
            if (item.length == 1) {
                key.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-padding: 6 0 1 0;");
                grid.add(key, 0, i, 2, 1);
            } else {
                Label action = new Label(item[1]);
                action.setWrapText(true);
                action.setPrefWidth(230);
                grid.addRow(i, key, action);
            }
        }
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(465);
        scroll.setPrefViewportHeight(Math.min(425, javafx.stage.Screen.getPrimary().getVisualBounds().getHeight() * 0.8));
        Scene scene = new Scene(scroll);
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) window.hide();
        });
        window.setScene(scene);
        return window;
    }

    private void selectModel(Model model) {
        models.getSelectionModel().select(model);
        // JavaFX scrollTo places the requested row at the top, even for a short list.
        int lastPage = models.getItems().size() - VISIBLE_ROWS;
        if (lastPage > 0) {
            models.scrollTo(Math.min(models.getSelectionModel().getSelectedIndex(), lastPage));
        }
    }

    // Undo camera pitch and yaw so dragging and panning follow the screen axes.
    private void moveInView(Shape shape, float dx, float dy) {
        double a = Math.toRadians(cameraYaw), b = Math.toRadians(cameraPitch);
        double scale = shape == null ? 1 : shape.dragScale("Perspective".equals(projection.getValue()));
        scale /= zoom;
        double z = dy * Math.sin(b);
        float worldX = (float) ((dx * Math.cos(a) - z * Math.sin(a)) * scale);
        float worldY = (float) (dy * Math.cos(b) * scale);
        float worldZ = (float) ((dx * Math.sin(a) + z * Math.cos(a)) * scale);
        if (shape == null) {
            cameraX += worldX;
            cameraY += worldY;
            cameraZ += worldZ;
        } else {
            shape.moveBy(worldX, worldY, worldZ);
        }
    }

    private Model pick(double x, double y) {
        if (HIDDEN.equals(mode.getValue()) || isShaded()) {
            Shape nearest = raster.ownerAt((int)x, (int)y);
            if (nearest != null) {
                for (Model model : models.getItems()) if (model.shape() == nearest) return model;
            }
        }
        // Keep a list-selected object draggable even when two meshes coincide.
        Model selected = models.getSelectionModel().getSelectedItem();
        if (selected != null && selected.shape().containsPoint(x, y, BACK.equals(mode.getValue()))) return selected;
        for (Model model : models.getItems().reversed()) {
            if (model != selected && model.shape().containsPoint(x, y, BACK.equals(mode.getValue()))) return model;
        }
        return null;
    }

    private void duplicate(Model source) {
        if (source == null) return;
        Shape copy = source.shape().copy();
        moveInView(copy, 32, 24);
        Model model = new Model(source.name, copy);
        models.getItems().add(model);
        selectModel(model);
        redraw();
    }

    private void unload(Model model) {
        if (model == null || !models.getItems().remove(model)) return;
        if (models.getItems().size() == VISIBLE_ROWS) models.scrollTo(0);
        redraw();
    }

    private final class ModelCell extends ListCell<Model> {
        private final Label name = new Label();
        private final TextField editor = new TextField();
        private Model editingModel;
        private final Button eye = new Button();
        private final javafx.scene.shape.SVGPath eyeIcon = new javafx.scene.shape.SVGPath();
        private final Button duplicateButton = new Button();
        private final Button remove = new Button();
        private final HBox row = new HBox(6, name, eye, duplicateButton, remove);

        ModelCell() {
            name.setMinWidth(0);
            name.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(name, Priority.ALWAYS);
            editor.setMinWidth(0);
            editor.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(editor, Priority.ALWAYS);
            name.setOnMouseClicked(e -> {
                if (e.getClickCount() != 2 || e.getButton() != javafx.scene.input.MouseButton.PRIMARY) return;
                editingModel = getItem();
                if (editingModel == null) return;
                editor.setText(editingModel.name);
                row.getChildren().set(0, editor);
                editor.requestFocus();
                editor.selectAll();
                e.consume();
            });
            editor.setOnAction(e -> finishRename(true));
            editor.setOnKeyPressed(e -> {
                if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                    finishRename(false);
                    e.consume();
                }
            });
            editor.focusedProperty().addListener((obs, old, focused) -> {
                if (!focused) finishRename(true);
            });
            eyeIcon.setFill(null);
            eyeIcon.setStroke(javafx.scene.paint.Color.web("#30363D"));
            eyeIcon.setStrokeWidth(1.4);
            eyeIcon.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
            eye.setGraphic(eyeIcon);
            eye.setMinWidth(28);
            eye.setOnAction(e -> {
                Model model = getItem();
                if (model == null) return;
                model.shape().setVisible(!model.shape().isVisible());
                updateEye(model);
                redraw();
            });
            var icon = new javafx.scene.shape.SVGPath();
            icon.setContent("M3 10 H1 V1 H10 V3 M5 5 H14 V14 H5 Z");
            icon.setFill(null);
            icon.setStroke(javafx.scene.paint.Color.web("#30363D"));
            icon.setStrokeWidth(1.4);
            duplicateButton.setGraphic(icon);
            duplicateButton.setTooltip(new Tooltip("Duplicate"));
            duplicateButton.setMinWidth(28);
            duplicateButton.setOnAction(e -> duplicate(getItem()));
            var closeIcon = new javafx.scene.shape.SVGPath();
            closeIcon.setContent("M8 1 A7 7 0 1 1 8 15 A7 7 0 1 1 8 1 Z M5.5 5.5 L10.5 10.5 M10.5 5.5 L5.5 10.5");
            closeIcon.setFill(null);
            closeIcon.setStroke(javafx.scene.paint.Color.web("#30363D"));
            closeIcon.setStrokeWidth(1.4);
            closeIcon.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
            remove.setGraphic(closeIcon);
            remove.setTooltip(new Tooltip("Unload"));
            remove.setMinWidth(28);
            remove.setOnAction(e -> unload(getItem()));
            row.setAlignment(Pos.CENTER_LEFT);
            row.prefWidthProperty().bind(widthProperty().subtract(18));
            setPadding(new Insets(2, 6, 2, 6));
        }

        private void finishRename(boolean commit) {
            if (editingModel == null) return;
            Model target = editingModel;
            editingModel = null;
            String text = editor.getText().strip();
            if (commit && !text.isEmpty()) target.name = text;
            row.getChildren().set(0, name);
            if (target == getItem()) updateLabels(target);
        }

        private void updateEye(Model model) {
            boolean shown = model.shape().isVisible();
            String action = shown ? "Hide" : "Show";
            eyeIcon.setContent("M1 8 Q8 -2 15 8 Q8 18 1 8 Z "
                    + (shown ? "M10 8 A2 2 0 1 1 6 8 A2 2 0 1 1 10 8" : "M2 2 L14 14"));
            eye.setTooltip(new Tooltip(action));
            eye.setAccessibleText(action + " " + model);
            name.setOpacity(shown ? 1 : 0.6);
        }

        @Override protected void updateItem(Model model, boolean empty) {
            if (editingModel != model || empty) finishRename(true);
            super.updateItem(model, empty);
            if (empty || model == null) {
                setGraphic(null);
                return;
            }
            updateLabels(model);
            setGraphic(row);
        }

        private void updateLabels(Model model) {
            updateEye(model);
            name.setText(model.toString());
            name.setTooltip(new Tooltip(model.toString()));
            duplicateButton.setAccessibleText("Duplicate " + model);
            remove.setAccessibleText("Unload " + model);
        }
    }

    void addModel(File file) {
        try {
            Shape shape = ObjFileLoader.loadShape(file.getPath());
            shape.moveBy(cameraX, cameraY, cameraZ);
            Model model = new Model(file.getName(), shape);
            models.getItems().add(model);
            selectModel(model);
            redraw();
        } catch (IOException | IllegalArgumentException ex) {
            Alert alert = new Alert(Alert.AlertType.ERROR, ex.getMessage());
            alert.setHeaderText("Cannot open " + file.getName());
            alert.showAndWait();
        }
    }

    private boolean isShaded() {
        return FLAT.equals(mode.getValue()) || PHONG.equals(mode.getValue());
    }

    private void resetProfile() {
        sampleCount = sampleIndex = 0;
        redraw();
    }

    private void updateProfile(long start, long geometry, long shadowTime, int vertices,
                               int faces, int culled, int visible, int pixels) {
        long elapsed = System.nanoTime() - start;
        samples[sampleIndex] = elapsed / 1e6;
        sampleIndex = (sampleIndex + 1) % samples.length;
        sampleCount = Math.min(samples.length, sampleCount + 1);
        double sum = 0, peak = 0;
        for (int i = 0; i < sampleCount; i++) {
            sum += samples[i];
            peak = Math.max(peak, samples[i]);
        }
        stats.setText(String.format(Locale.ROOT,
                "RENDER PROFILER    %7.2f ms%n" +
                "Mean %6.2f   Peak %6.2f ms%n" +
                "Last %d redraws%n%n" +
                "Geometry          %8.2f ms%n" +
                "Draw + transfer   %8.2f ms%n" +
                "Shadows           %8.2f ms%n%n" +
                "Camera culled     %7d / %d%n" +
                "Vertices          %,11d%n" +
                "Faces             %,11d%n" +
                "Shaded samples    %,11d",
                elapsed / 1e6, sum / sampleCount, peak, sampleCount, geometry / 1e6,
                (elapsed - geometry - shadowTime) / 1e6, shadowTime / 1e6,
                culled, visible, vertices, faces, pixels));
    }

    private void redraw() {
        boolean measure = profile.isSelected();
        long start = measure ? System.nanoTime() : 0, geometry = 0;
        int vertices = 0, visible = 0, culled = 0;
        var gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
        boolean perspective = "Perspective".equals(projection.getValue());
        boolean hidden = HIDDEN.equals(mode.getValue());
        boolean shaded = isShaded();
        boolean phong = PHONG.equals(mode.getValue());
        Shape.Light light = shaded ? Shape.Light.fromAngles(lightAzimuth, lightElevation) : null;
        int faces = 0;
        boolean castShadows = shaded && models.getItems().stream()
                .filter(model -> model.shape().isVisible()).limit(2).count() == 2;
        double scale = canvas.getHeight() * 0.5 * zoom;
        if (perspective) scale /= Math.tan(Math.toRadians(FOV_DEGREES / 2));
        if (castShadows) shadows.configure(light, perspective, scale);
        if (shaded) raster.beginShading();
        else if (hidden) raster.clear();
        for (Model model : models.getItems()) {
            Shape shape = model.shape();
            if (!shape.isVisible()) continue;
            visible++;
            long before = measure ? System.nanoTime() : 0;
            boolean onScreen = shape.inFrustum(perspective, FOV_DEGREES, zoom, canvas.getWidth(), canvas.getHeight(),
                    cameraX, cameraY, cameraZ, cameraYaw, cameraPitch);
            // A caster outside the camera view can still shadow a visible surface.
            if (!onScreen) culled++;
            if (!onScreen && !castShadows) {
                if (measure) geometry += System.nanoTime() - before;
                continue;
            }
            vertices += shape.vertexCount();
            shape.undoTransformations();
            shape.applyRotation();
            shape.rotateOnY(cameraYaw);
            shape.rotateOnX(cameraPitch);
            if (castShadows) shape.prepareShadow(shadows);
            boolean selected = model == models.getSelectionModel().getSelectedItem();
            if (onScreen) shape.project(perspective, FOV_DEGREES, zoom, canvas.getHeight(), light, selected, phong);
            if (measure) geometry += System.nanoTime() - before;
            if (!onScreen) continue;
            if (phong) faces += shape.fillPhong(raster, new Rasterizer.Phong(light, selected, perspective, scale));
            else if (shaded) faces += shape.fillShaded(raster);
            if (hidden) shape.fillDepth(raster);
        }
        long shadowStart = measure && castShadows ? System.nanoTime() : 0;
        // Finish all depth writes before testing any edges, including other models.
        if (castShadows) {
            Model active = models.getSelectionModel().getSelectedItem();
            for (Model model : models.getItems()) {
                if (model.shape().isVisible())
                    model.shape().castShadow(shadows, raster, active == null ? null : active.shape());
            }
        }
        long shadowTime = measure && castShadows ? System.nanoTime() - shadowStart : 0;
        if (shaded) raster.present(gc);
        else for (Model model : models.getItems()) {
            if (!model.shape().isVisible()) continue;
            gc.setStroke(model == models.getSelectionModel().getSelectedItem()
                    ? javafx.scene.paint.Color.DODGERBLUE : javafx.scene.paint.Color.BLACK);
            faces += model.shape().draw(gc, BACK.equals(mode.getValue()), raster, hidden);
        }
        if (measure) updateProfile(start, geometry, shadowTime, vertices, faces, culled, visible, shaded ? raster.shadedSamples : 0);
        Model activeModel = models.getSelectionModel().getSelectedItem();
        faceCount.setText(models.getItems().isEmpty() ? "" : "Faces processed: " + faces);
        if (activeModel != null && activeModel.shape().isVisible()) {
            status.setText("Drag: move   •   Right click drag: rotate   •   Shift+scroll wheel: scale ("
                    + Math.round(activeModel.shape().size() * 100) + "%)");
        } else {
            status.setText("Click on object to select   •   Scroll wheel: zoom   •   WASD: move camera   •   Middle drag: orbit"
                    + (shaded ? "   •   Shift+drag: move light source" : ""));
        }
    }
}
