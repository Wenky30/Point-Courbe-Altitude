package org.elge.spaceup.ui;

import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Priority;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.service.*;
import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;

import javafx.beans.property.SimpleStringProperty;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TcgUi extends Application {

    // Services
    private final CsvReaderService csvService = new CsvReaderService();
    private final TriangulationService triangulationService = new TriangulationService();
    private final ContourService contourService = new ContourService();
    private final ExportService dxfExportService = new ExportService();
    private final PdfExportService pdfExportService = new PdfExportService();

    // Data
    private List<Point> points;
    private List<Triangle> triangles;
    private List<ContourSegment> contours;

    // View State
    private double zoom = 10.0;
    private double offsetX = 100;
    private double offsetY = 100;
    private double equidistance = 0.25;
    private java.util.Map<String, List<Point>> groupedPoints = new java.util.HashMap<>();
    private java.util.Map<String, Color> descriptionColors = new java.util.HashMap<>();
    private java.util.Set<String> closedLoops = new java.util.HashSet<>();
    private boolean useSmoothing = false;
    private boolean showAltitudes = true;
    private boolean showDescriptions = true;
    private boolean showPointIds = true;
    private String projectTitle = "PLAN TOPOGRAPHIQUE";
    private String surveyorName = "Expert TCG";
    private double exportScale = 500;
    private boolean exportShowGrid = true;
    private boolean exportCenterData = true;
    private boolean exportShowGrads = true;
    private boolean exportShowTin = false; // Par défaut, non affiché dans le PDF
    private String exportPaperSize = "A3";
    private boolean exportLandscape = true;
    private String exportWatermark = "";
    private String exportCoordSystem = "WGS84 / UTM zone 31N";
    private boolean is3DMode = false;
    private double yaw = 0;   // Rotation Z
    private double pitch = 0; // Inclinaison X
    private double roll = 0;  // Rotation Y (Roulis)
    private double zExaggeration = 5.0;
    private double shadingOpacity = 0.7;
    private String shadingPalette = "Terrain";
    private boolean showShading = true;
    private double tinLineOpacity = 0.3;
    private boolean showGrid = true;
    private boolean showMap = false;
    private boolean showMajorContours = true;
    private boolean showMinorContours = true;
    private boolean showMajorContourLabels = true;
    private boolean showMinorContourLabels = false;
    private boolean showInterpolationCotes = false;
    private double originLat = 48.8584; // Par défaut: Tour Eiffel
    private double originLon = 2.2945;
    private double northRotation = 0;
    private final java.util.Map<String, javafx.scene.image.Image> tileCache = new ConcurrentHashMap<>();
    private final ExecutorService tileLoader = Executors.newFixedThreadPool(4);
    private final java.util.Set<String> loadingTiles = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private boolean isMeasurementMode = false;
    private boolean isPanMode = false;
    private record MeasurePoint(double x, double y, double z) {}
    private record MeasurementResult(MeasurePoint start, MeasurePoint end) {}
    private MeasurePoint measureStart = null;
    private MeasurePoint currentMouseCoords = null;
    private Object selectedEntity = null;
    private VBox linksContainer;
    private VBox entityInfoBox;

    // UI Components
    private Canvas canvas;
    private Label statusLabel;
    private TableView<Point> pointTable;

    @Override
    public void start(Stage primaryStage) {
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
        
        BorderPane root = new BorderPane();
        // Appliquer la police et la taille globale style SketchUp
        root.setStyle("-fx-font-family: 'Segoe UI', sans-serif; -fx-font-size: 12px;");

        // 1. MenuBar & ToolBar (Top)
        VBox topContainer = new VBox();
        MenuBar menuBar = createMenuBar();
        ToolBar toolBar = createToolBar();
        topContainer.getChildren().addAll(menuBar, toolBar);
        root.setTop(topContainer);

        // 2. Sidebar & Canvas in SplitPane
        VBox sidebar = createSidebar();

        Pane canvasContainer = new Pane();
        canvas = new Canvas(800, 600);
        canvas.widthProperty().bind(canvasContainer.widthProperty());
        canvas.heightProperty().bind(canvasContainer.heightProperty());
        canvasContainer.getChildren().add(canvas);
        canvasContainer.setStyle("-fx-background-color: transparent;"); // Plus de blanc forcé
        
        SplitPane splitPane = new SplitPane();
        splitPane.getItems().addAll(canvasContainer, sidebar);
        splitPane.setDividerPositions(0.75);
        SplitPane.setResizableWithParent(sidebar, false);
        
        root.setCenter(splitPane);

        // 3. Status Bar
        HBox statusBar = createStatusBar();
        root.setBottom(statusBar);

        // Interactions
        setupInteractions();

        // Scene
        Scene scene = new Scene(root, 1200, 600);
        
        // Charger le CSS personnalisé pour forcer la police
        URL cssUrl = getClass().getResource("/custom.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }

        primaryStage.setTitle("TG - Topographic Generator PRO");
        primaryStage.setScene(scene);
        primaryStage.show();

        // Initial Load
        refreshData();
    }

    private MenuBar createMenuBar() {
        MenuBar menuBar = new MenuBar();

        // --- MENU FICHIER ---
        Menu fileMenu = new Menu("Fichier");
        MenuItem openItem = new MenuItem("Importer des points...");
        openItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.O, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        openItem.setOnAction(e -> openFile());

        MenuItem saveItem = new MenuItem("Enregistrer Projet");
        saveItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.S, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        
        MenuItem exportPdfItem = new MenuItem("Exporter Rapport PDF...");
        exportPdfItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.P, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        exportPdfItem.setOnAction(e -> exportPdf());

        MenuItem exportDxfItem = new MenuItem("Exporter Plan DXF...");
        exportDxfItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.D, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        exportDxfItem.setOnAction(e -> exportDxf());

        MenuItem exitItem = new MenuItem("Quitter");
        exitItem.setOnAction(e -> javafx.application.Platform.exit());

        fileMenu.getItems().addAll(openItem, saveItem, new SeparatorMenuItem(), exportPdfItem, exportDxfItem, new SeparatorMenuItem(), exitItem);

        // --- MENU ÉDITION ---
        Menu editMenu = new Menu("Édition");
        MenuItem deleteItem = new MenuItem("Supprimer l'entité");
        deleteItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.DELETE));
        deleteItem.setOnAction(e -> {
            if (selectedEntity instanceof Point) {
                points.remove(selectedEntity);
                refreshAfterEdit();
            }
        });
        
        MenuItem settingsItem = new MenuItem("Paramètres du projet...");
        editMenu.getItems().addAll(deleteItem, new SeparatorMenuItem(), settingsItem);

        // --- MENU AFFICHAGE ---
        Menu viewMenu = new Menu("Affichage");
        MenuItem zoomExtentsItem = new MenuItem("Zoom Étendu");
        zoomExtentsItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.E, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        zoomExtentsItem.setOnAction(e -> {
            if (points != null && !points.isEmpty()) {
                double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
                double maxX = points.stream().mapToDouble(Point::getX).max().orElse(0);
                double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
                double maxY = points.stream().mapToDouble(Point::getY).max().orElse(0);
                double pad = 20;
                double scaleX = (canvas.getWidth() - pad * 2) / (maxX - minX);
                double scaleY = (canvas.getHeight() - pad * 2) / (maxY - minY);
                zoom = Math.min(scaleX, scaleY);
                offsetX = pad - (minX * zoom);
                offsetY = pad - (minY * zoom);
                redraw();
            }
        });

        CheckMenuItem gridItem = new CheckMenuItem("Afficher la Grille");
        gridItem.setSelected(showGrid);
        gridItem.setOnAction(e -> { showGrid = gridItem.isSelected(); redraw(); });

        MenuItem refreshItem = new MenuItem("Actualiser");
        refreshItem.setOnAction(e -> redraw());

        viewMenu.getItems().addAll(zoomExtentsItem, new SeparatorMenuItem(), gridItem, refreshItem);

        // --- MENU TOPOGRAPHIE ---
        Menu topoMenu = new Menu("Topographie");
        MenuItem triangulateItem = new MenuItem("Recalculer le TIN");
        triangulateItem.setOnAction(e -> {
            triangles = triangulationService.triangulate(points);
            redraw();
        });

        MenuItem contoursItem = new MenuItem("Générer Courbes");
        contoursItem.setOnAction(e -> {
            refreshContours();
            redraw();
        });

        topoMenu.getItems().addAll(triangulateItem, contoursItem);

        // --- MENU AIDE ---
        Menu helpMenu = new Menu("Aide");
        helpMenu.getItems().add(new MenuItem("Guide de l'utilisateur"));
        helpMenu.getItems().add(new MenuItem("À propos"));

        menuBar.getMenus().addAll(fileMenu, editMenu, viewMenu, topoMenu, helpMenu);
        return menuBar;
    }

    private ToolBar createToolBar() {
        ToolBar toolBar = new ToolBar();

        Button btnOpen = new Button("📂 Importer");
        btnOpen.setOnAction(e -> openFile());
        Button btnSave = new Button("💾 Enregistrer");
        Button btnRefresh = new Button("🔄 Actualiser");
        btnRefresh.setOnAction(e -> redraw());
        
        Separator sep1 = new Separator();
        
        ToggleGroup toolGroup = new ToggleGroup();
        
        ToggleButton btnSelect = new ToggleButton("👆 Sélectionner");
        btnSelect.setToggleGroup(toolGroup);
        btnSelect.setSelected(true);
        btnSelect.setOnAction(e -> {
            isMeasurementMode = false;
            isPanMode = false;
            canvas.setCursor(javafx.scene.Cursor.DEFAULT);
        });
        
        ToggleButton btnMeasure = new ToggleButton("📏 Mesurer");
        btnMeasure.setToggleGroup(toolGroup);
        btnMeasure.setOnAction(e -> {
            isMeasurementMode = true;
            isPanMode = false;
            measureStart = null;
            currentMouseCoords = null;
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            statusLabel.setText("Mode Mesure actif: Cliquez pour définir le point de départ.");
        });

        ToggleButton btnPan = new ToggleButton("✋ Panoramique");
        btnPan.setToggleGroup(toolGroup);
        btnPan.setOnAction(e -> {
            isMeasurementMode = false;
            isPanMode = true;
            canvas.setCursor(javafx.scene.Cursor.HAND);
            statusLabel.setText("Mode Panoramique actif: Faites glisser pour vous déplacer.");
        });
        
        Separator sep2 = new Separator();
        
        ToggleButton btn3D = new ToggleButton("🧊 Mode 3D");
        btn3D.setOnAction(e -> {
            is3DMode = btn3D.isSelected();
            redraw();
        });

        Button btnZoomIn = new Button("➕ Zoom In");
        btnZoomIn.setOnAction(e -> { zoom *= 1.2; redraw(); });
        
        Button btnZoomOut = new Button("➖ Zoom Out");
        btnZoomOut.setOnAction(e -> { zoom *= 0.8; redraw(); });

        Separator sep3 = new Separator();

        Button btnPdf = new Button("📄 Exporter PDF");
        btnPdf.setOnAction(e -> exportPdf());
        
        Button btnDxf = new Button("📐 Exporter DXF");
        btnDxf.setOnAction(e -> exportDxf());

        toolBar.getItems().addAll(
            btnOpen, btnSave, btnRefresh, sep1,
            btnSelect, btnMeasure, btnPan, sep2,
            btn3D, btnZoomIn, btnZoomOut, sep3,
            btnPdf, btnDxf
        );
        
        // Apparence façon SketchUp
        toolBar.setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #ccc; -fx-border-width: 0 0 1 0; -fx-padding: 4 8 4 8;");
        
        for (javafx.scene.Node node : toolBar.getItems()) {
            if (node instanceof ButtonBase) {
                ButtonBase btn = (ButtonBase) node;
                // Style des labels similaire à SketchUp (Segoe UI, petit, propre)
                btn.setStyle("-fx-font-family: 'Segoe UI', sans-serif; -fx-font-size: 12px; -fx-text-fill: #333333;");
                btn.getStyleClass().addAll("flat", "small"); // Utilise les classes AtlantaFX pour un rendu plat et petit
            }
        }
        
        return toolBar;
    }

    private String formatDMS(double decimalDegrees) {
        int d = (int) decimalDegrees;
        double minDouble = Math.abs(decimalDegrees - d) * 60;
        int m = (int) minDouble;
        double s = (minDouble - m) * 60;
        return String.format(java.util.Locale.US, "%d° %02d' %02.0f\"", d, m, s);
    }

    private void updateEntityPanel() {
        if (entityInfoBox == null) return;
        entityInfoBox.getChildren().clear();
        
        if (selectedEntity == null) {
            entityInfoBox.getChildren().add(new Label("Aucun objet sélectionné."));
            return;
        }

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(5);

        if (selectedEntity instanceof Point) {
            Point p = (Point) selectedEntity;
            grid.addRow(0, new Label("Type:"), new Label("Point Topographique"));
            grid.addRow(1, new Label("Catégorie:"), new Label("Levé Terrain"));
            Label lblId = new Label(p.getId());
            lblId.setStyle("-fx-font-weight: bold;");
            grid.addRow(2, new Label("ID:"), lblId);
            grid.addRow(3, new Label("Desc:"), new Label(p.getDescription() != null ? p.getDescription() : "N/A"));
            grid.addRow(4, new Label("X:"), new Label(String.format(java.util.Locale.US, "%.3f", p.getX())));
            grid.addRow(5, new Label("Y:"), new Label(String.format(java.util.Locale.US, "%.3f", p.getY())));
            
            TextField zField = new TextField(String.format(java.util.Locale.US, "%.4f", p.getZ()));
            zField.setPrefWidth(80);
            zField.setOnAction(e -> {
                try {
                    p.setZ(Double.parseDouble(zField.getText()));
                    refreshAfterEdit();
                } catch (Exception ex) {}
            });
            grid.addRow(6, new Label("Z (Alt):"), zField);
        } else if (selectedEntity instanceof Triangle) {
            Triangle t = (Triangle) selectedEntity;
            grid.addRow(0, new Label("Type:"), new Label("Face (TIN)"));
            grid.addRow(1, new Label("Sommets:"), new Label(t.getP1().getId() + ", " + t.getP2().getId() + ", " + t.getP3().getId()));
            double zAvg = (t.getP1().getZ() + t.getP2().getZ() + t.getP3().getZ()) / 3.0;
            grid.addRow(2, new Label("Z Moyen:"), new Label(String.format(java.util.Locale.US, "%.4f m", zAvg)));
            
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            double area2D = Math.abs((p1.getX()*(p2.getY()-p3.getY()) + p2.getX()*(p3.getY()-p1.getY()) + p3.getX()*(p1.getY()-p2.getY())) / 2.0);
            grid.addRow(3, new Label("Surface 2D:"), new Label(String.format(java.util.Locale.US, "%.2f m²", area2D)));
            
            double v1x = p2.getX() - p1.getX(), v1y = p2.getY() - p1.getY(), v1z = p2.getZ() - p1.getZ();
            double v2x = p3.getX() - p1.getX(), v2y = p3.getY() - p1.getY(), v2z = p3.getZ() - p1.getZ();
            double nx = v1y * v2z - v1z * v2y;
            double ny = v1z * v2x - v1x * v2z;
            double nz = v1x * v2y - v1y * v2x;
            
            double area3D = Math.sqrt(nx*nx + ny*ny + nz*nz) / 2.0;
            grid.addRow(4, new Label("Surface 3D:"), new Label(String.format(java.util.Locale.US, "%.2f m²", area3D)));
            
            double pente = (nz != 0) ? (Math.sqrt(nx*nx + ny*ny) / Math.abs(nz)) * 100 : 0;
            grid.addRow(5, new Label("Pente:"), new Label(String.format(java.util.Locale.US, "%.1f %%", pente)));
            
            double aspect = (Math.toDegrees(Math.atan2(-nx, -ny)) + 360) % 360;
            grid.addRow(6, new Label("Exposition (Azimut):"), new Label(formatDMS(aspect)));
        } else if (selectedEntity instanceof ContourSegment) {
            ContourSegment s = (ContourSegment) selectedEntity;
            grid.addRow(0, new Label("Type:"), new Label("Ligne de Contour"));
            grid.addRow(1, new Label("Altitude:"), new Label(String.format(java.util.Locale.US, "%.3f m", s.getZ())));
            grid.addRow(2, new Label("Nature:"), new Label(s.isMajor() ? "Maîtresse" : "Normale"));
            double len = Math.sqrt(Math.pow(s.getX2()-s.getX1(), 2) + Math.pow(s.getY2()-s.getY1(), 2));
            grid.addRow(3, new Label("Longueur:"), new Label(String.format(java.util.Locale.US, "%.2f m", len)));
            double azimut = (Math.toDegrees(Math.atan2(s.getX2() - s.getX1(), s.getY2() - s.getY1())) + 360) % 360;
            if (azimut >= 180) azimut -= 180; // Tracé non orienté
            grid.addRow(4, new Label("Orientation:"), new Label(formatDMS(azimut)));
        } else if (selectedEntity instanceof TinEdge) {
            TinEdge e = (TinEdge) selectedEntity;
            grid.addRow(0, new Label("Type:"), new Label("Arête TIN (Côté)"));
            grid.addRow(1, new Label("Reliant:"), new Label("ID " + e.p1().getId() + " ↔ ID " + e.p2().getId()));
            
            double dx = e.p2().getX() - e.p1().getX();
            double dy = e.p2().getY() - e.p1().getY();
            double dz = e.p2().getZ() - e.p1().getZ();
            double len2D = Math.sqrt(dx*dx + dy*dy);
            grid.addRow(2, new Label("Longueur 2D:"), new Label(String.format(java.util.Locale.US, "%.2f m", len2D)));
            
            double pente = (len2D != 0) ? (Math.abs(dz) / len2D) * 100 : 0;
            grid.addRow(3, new Label("Pente locale:"), new Label(String.format(java.util.Locale.US, "%.1f %%", pente)));
            
            double dist3D = Math.sqrt(dx*dx + dy*dy + dz*dz);
            grid.addRow(4, new Label("Distance 3D:"), new Label(String.format(java.util.Locale.US, "%.2f m", dist3D)));
            grid.addRow(5, new Label("Dénivelé (ΔZ):"), new Label(String.format(java.util.Locale.US, "%.3f m", Math.abs(dz))));
            double azimut = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;
            grid.addRow(6, new Label("Azimut:"), new Label(formatDMS(azimut)));
        } else if (selectedEntity instanceof ContourNode) {
            ContourNode n = (ContourNode) selectedEntity;
            grid.addRow(0, new Label("Type:"), new Label("Nœud d'Interpolation"));
            grid.addRow(1, new Label("Altitude (Z):"), new Label(String.format(java.util.Locale.US, "%.4f m", n.z())));
            grid.addRow(2, new Label("Coord X:"), new Label(String.format(java.util.Locale.US, "%.3f", n.x())));
            grid.addRow(3, new Label("Coord Y:"), new Label(String.format(java.util.Locale.US, "%.3f", n.y())));
            if (n.edgeP1() != null && n.edgeP2() != null) {
                grid.addRow(4, new Label("Sur l'arête:"), new Label(n.edgeP1().getId() + " ↔ " + n.edgeP2().getId()));
                
                Point lowest = n.edgeP1().getZ() < n.edgeP2().getZ() ? n.edgeP1() : n.edgeP2();
                double distLowest = Math.sqrt(Math.pow(n.x() - lowest.getX(), 2) + Math.pow(n.y() - lowest.getY(), 2));
                grid.addRow(5, new Label("Alt. pt bas (" + lowest.getId() + "):"), new Label(String.format(java.util.Locale.US, "%.4f m", lowest.getZ())));
                grid.addRow(6, new Label("Dist. pt bas:"), new Label(String.format(java.util.Locale.US, "%.2f m", distLowest)));
                
                Point highest = lowest == n.edgeP1() ? n.edgeP2() : n.edgeP1();
                double distHighest = Math.sqrt(Math.pow(n.x() - highest.getX(), 2) + Math.pow(n.y() - highest.getY(), 2));
                grid.addRow(7, new Label("Alt. pt haut (" + highest.getId() + "):"), new Label(String.format(java.util.Locale.US, "%.4f m", highest.getZ())));
                grid.addRow(8, new Label("Dist. pt haut:"), new Label(String.format(java.util.Locale.US, "%.2f m", distHighest)));
                
                double ratio = distLowest / (distLowest + distHighest) * 100;
                grid.addRow(9, new Label("Position relative:"), new Label(String.format(java.util.Locale.US, "%.1f %% du bas", ratio)));
            }
        } else if (selectedEntity instanceof MeasurementResult) {
            MeasurementResult res = (MeasurementResult) selectedEntity;
            grid.addRow(0, new Label("Type:"), new Label("📍 MESURE TOPOGRAPHIQUE"));
            
            double dx = res.end().x() - res.start().x();
            double dy = res.end().y() - res.start().y();
            double dz = res.end().z() - res.start().z();
            double dist2D = Math.sqrt(dx*dx + dy*dy);
            double dist3D = Math.sqrt(dx*dx + dy*dy + dz*dz);
            double pente = (dist2D != 0) ? (Math.abs(dz) / dist2D) * 100 : 0;
            double azimut = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;

            grid.addRow(1, new Label("Distance 2D:"), new Label(String.format(java.util.Locale.US, "%.3f m", dist2D)));
            grid.addRow(2, new Label("Distance 3D:"), new Label(String.format(java.util.Locale.US, "%.3f m", dist3D)));
            grid.addRow(3, new Label("Dénivelé (ΔZ):"), new Label(String.format(java.util.Locale.US, "%.3f m", Math.abs(dz))));
            grid.addRow(4, new Label("Pente moyenne:"), new Label(String.format(java.util.Locale.US, "%.2f %%", pente)));
            grid.addRow(5, new Label("Azimut:"), new Label(formatDMS(azimut)));
            
            grid.addRow(6, new Label("Départ (Z):"), new Label(String.format(java.util.Locale.US, "%.4f m", res.start().z())));
            grid.addRow(7, new Label("Arrivée (Z):"), new Label(String.format(java.util.Locale.US, "%.4f m", res.end().z())));
        }
        
        entityInfoBox.getChildren().add(grid);
    }

    private void selectEntity(Object entity) {
        if (selectedEntity == entity) return;
        selectedEntity = entity;
        updateEntityPanel();
        
        // Sync with point table if it's a point
        if (entity instanceof Point) {
            pointTable.getSelectionModel().select((Point) entity);
            pointTable.scrollTo((Point) entity);
        } else {
            pointTable.getSelectionModel().clearSelection();
        }
        
        redraw();
    }

    private VBox createSidebar() {
        VBox sidebar = new VBox();
        sidebar.setPrefWidth(320);
        sidebar.setMinWidth(260); // Empêche la barre de se déformer/rétrécir trop
        sidebar.setMaxWidth(500); // Optionnel : limite la largeur maximale
        sidebar.setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #a0a0a0; -fx-border-width: 0 0 0 1;");

        // En-tête "Palette par défaut" (SketchUp style)
        HBox paletteHeader = new HBox();
        paletteHeader.setAlignment(Pos.CENTER_LEFT);
        paletteHeader.setStyle("-fx-background-color: #c4d5e9; -fx-border-color: #a0a0a0; -fx-border-width: 0 0 1 0; -fx-padding: 4 8 4 8;");
        Label paletteTitle = new Label("Palette par défaut");
        paletteTitle.setStyle("-fx-font-weight: bold; -fx-text-fill: #333; -fx-font-size: 12px;");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button btnPin = new Button("📌");
        btnPin.setStyle("-fx-background-color: transparent; -fx-padding: 2; -fx-font-size: 10px; -fx-border-color: #999; -fx-border-radius: 2;");
        Button btnCloseHeader = new Button("✖");
        btnCloseHeader.setStyle("-fx-background-color: transparent; -fx-padding: 2; -fx-font-size: 10px; -fx-border-color: #999; -fx-border-radius: 2;");
        HBox headerButtons = new HBox(4, btnPin, btnCloseHeader);
        paletteHeader.getChildren().addAll(paletteTitle, spacer, headerButtons);

        VBox accordionContainer = new VBox(0);
        accordionContainer.setStyle("-fx-background-color: #f0f0f0;");

        ScrollPane scrollPane = new ScrollPane(accordionContainer);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background: #f0f0f0; -fx-padding: 0;");

        // --- INFOS SUR L'ENTITÉ (Propriétés dynamiques) ---
        entityInfoBox = new VBox(8);
        TitledPane paneEntityInfo = new TitledPane("Infos sur l'entité", entityInfoBox);
        paneEntityInfo.setExpanded(true);
        updateEntityPanel();

        // Equidistance Slider
        Label eqLabel = new Label("Équidistance: 0.25m");
        Slider eqSlider = new Slider(0.05, 2.0, 0.25);
        eqSlider.setShowTickMarks(true);
        eqSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            equidistance = Math.round(newVal.doubleValue() * 20.0) / 20.0; // Round to 0.05
            eqLabel.setText("Équidistance: " + equidistance + "m");
            refreshContours();
        });

        // Export Buttons
        Button btnPdf = new Button("📄 EXPORTER PDF");
        btnPdf.setMaxWidth(Double.MAX_VALUE);
        btnPdf.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 5; -fx-cursor: hand;");
        btnPdf.setOnAction(e -> exportPdf());

        Button btnDxf = new Button("📐 EXPORTER DXF");
        btnDxf.setMaxWidth(Double.MAX_VALUE);
        btnDxf.setStyle("-fx-background-color: #64748b; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 5; -fx-cursor: hand;");
        btnDxf.setOnAction(e -> exportDxf());

        Button btnInter = new Button("📊 TABLEAU INTERPOLATION");
        btnInter.setMaxWidth(Double.MAX_VALUE);
        btnInter.setStyle("-fx-background-color: #8e44ad; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 5; -fx-cursor: hand;");
        btnInter.setOnAction(e -> exportInterpolationTable());

        linksContainer = new VBox(8);
        linksContainer.setPadding(new Insets(5));
        
        // Contrôles d'affichage globaux
        VBox displayControls = new VBox(5);
        CheckBox altCb = new CheckBox("Afficher Altitudes");
        altCb.setSelected(true);
        altCb.selectedProperty().addListener((obs, old, val) -> { showAltitudes = val; redraw(); });

        CheckBox descCb = new CheckBox("Afficher Descriptions");
        descCb.setSelected(true);
        descCb.selectedProperty().addListener((obs, old, val) -> { showDescriptions = val; redraw(); });

        CheckBox idCb = new CheckBox("Afficher IDs");
        idCb.setSelected(true);
        idCb.selectedProperty().addListener((obs, old, val) -> { showPointIds = val; redraw(); });
        
        CheckBox majorCurvesCb = new CheckBox("Afficher Courbes Maîtresses");
        majorCurvesCb.setSelected(true);
        majorCurvesCb.selectedProperty().addListener((obs, old, val) -> { showMajorContours = val; redraw(); });

        CheckBox minorCurvesCb = new CheckBox("Afficher Courbes Secondaires");
        minorCurvesCb.setSelected(true);
        minorCurvesCb.selectedProperty().addListener((obs, old, val) -> { showMinorContours = val; redraw(); });
        
        CheckBox majorLabelsCb = new CheckBox("Étiquettes Courbes Maîtresses");
        majorLabelsCb.setSelected(true);
        majorLabelsCb.selectedProperty().addListener((obs, old, val) -> { showMajorContourLabels = val; redraw(); });
        
        CheckBox minorLabelsCb = new CheckBox("Étiquettes Courbes Secondaires");
        minorLabelsCb.setSelected(false);
        minorLabelsCb.selectedProperty().addListener((obs, old, val) -> { showMinorContourLabels = val; redraw(); });
        
        CheckBox interpolationCotesCb = new CheckBox("Coter les points d'interpolation");
        interpolationCotesCb.setSelected(false);
        interpolationCotesCb.selectedProperty().addListener((obs, old, val) -> { showInterpolationCotes = val; redraw(); });
        
        displayControls.getChildren().addAll(altCb, descCb, idCb, majorCurvesCb, minorCurvesCb, majorLabelsCb, minorLabelsCb, interpolationCotesCb);

        CheckBox smoothCb = new CheckBox("Lissage des lignes (Spline)");
        smoothCb.selectedProperty().addListener((obs, old, val) -> {
            useSmoothing = val;
            redraw();
        });

        TextField searchFilter = new TextField();
        searchFilter.setPromptText("Filtrer les codes...");
        searchFilter.textProperty().addListener((obs, old, val) -> filterLinks(val));

        ScrollPane linksScroll = new ScrollPane(linksContainer);
        linksScroll.setFitToWidth(true);
        linksScroll.setPrefHeight(250);
        linksScroll.setStyle("-fx-background-color: #fafafa; -fx-background-radius: 5;");

        CheckBox mode3DCb = new CheckBox("🌐 MODE 3D PERSPECTIVE");
        mode3DCb.setStyle("-fx-font-weight: bold; -fx-text-fill: #2980b9;");
        
        VBox controls3D = new VBox(10);
        controls3D.setVisible(false);
        controls3D.setManaged(false);

        Slider yawSlider = new Slider(-180, 180, 0);
        Slider pitchSlider = new Slider(0, 90, 45);
        Slider rollSlider = new Slider(-180, 180, 0);
        Slider zExagSlider = new Slider(1, 20, 5);
        
        mode3DCb.selectedProperty().addListener((obs, old, val) -> {
            is3DMode = val;
            controls3D.setVisible(val);
            controls3D.setManaged(val);
            if (val) { pitch = pitchSlider.getValue(); yaw = yawSlider.getValue(); roll = rollSlider.getValue(); }
            else { pitch = 0; yaw = 0; roll = 0; }
            redraw();
        });

        yawSlider.valueProperty().addListener((obs, old, val) -> { yaw = val.doubleValue(); redraw(); });
        pitchSlider.valueProperty().addListener((obs, old, val) -> { pitch = val.doubleValue(); redraw(); });
        rollSlider.valueProperty().addListener((obs, old, val) -> { roll = val.doubleValue(); redraw(); });
        zExagSlider.valueProperty().addListener((obs, old, val) -> { zExaggeration = val.doubleValue(); redraw(); });

        controls3D.getChildren().addAll(
            new Label("🔄 Rotation (Yaw):"), yawSlider,
            new Label("📐 Inclinaison (Pitch):"), pitchSlider,
            new Label("🌀 Roulis (Roll):"), rollSlider,
            new Label("🏔️ Exagération Z:"), zExagSlider
        );

        // Tableau des points (Interaction & Recherche)
        TextField searchPoint = new TextField();
        searchPoint.setPromptText("🔍 Rechercher un point (ID ou Desc)...");
        
        pointTable = new TableView<>();
        pointTable.setPrefHeight(300);
        
        TableColumn<Point, String> colId = new TableColumn<>("ID");
        colId.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getId()));
        colId.setPrefWidth(50);
        
        TableColumn<Point, String> colX = new TableColumn<>("X");
        colX.setCellValueFactory(data -> new SimpleStringProperty(String.format(java.util.Locale.US, "%.3f", data.getValue().getX())));
        colX.setPrefWidth(80);

        TableColumn<Point, String> colY = new TableColumn<>("Y");
        colY.setCellValueFactory(data -> new SimpleStringProperty(String.format(java.util.Locale.US, "%.3f", data.getValue().getY())));
        colY.setPrefWidth(80);

        TableColumn<Point, String> colZ = new TableColumn<>("Alt (Z)");
        colZ.setCellValueFactory(data -> new SimpleStringProperty(String.format(java.util.Locale.US, "%.4f", data.getValue().getZ())));
        colZ.setPrefWidth(70);

        TableColumn<Point, String> colDesc = new TableColumn<>("Code/Desc");
        colDesc.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getDescription()));
        colDesc.setPrefWidth(100);

        pointTable.getColumns().addAll(colId, colX, colY, colZ, colDesc);
        pointTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        pointTable.getSelectionModel().selectedItemProperty().addListener((obs, old, val) -> {
            if (selectedEntity != val) { // Evite la boucle infinie
                selectEntity(val);
                if (val != null) {
                    double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
                    double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
                    offsetX = -((val.getX() - minX) * zoom) + (canvas.getWidth()/2);
                    offsetY = -((val.getY() - minY) * zoom) + (canvas.getHeight()/2);
                    redraw();
                }
            }
        });

        // Recherche dynamique "Expert" (Supporte les opérateurs z>, z<, x>, y>, code:)
        searchPoint.textProperty().addListener((obs, old, val) -> {
            if (points == null) return;
            String filter = val.trim().toLowerCase();
            if (filter.isEmpty()) {
                pointTable.getItems().setAll(points);
                return;
            }

            List<Point> filtered;
            try {
                if (filter.startsWith("z>") || filter.startsWith("z<")) {
                    double threshold = Double.parseDouble(filter.substring(2).replace(",", "."));
                    boolean isGreater = filter.startsWith("z>");
                    filtered = points.stream().filter(p -> isGreater ? p.getZ() > threshold : p.getZ() < threshold).toList();
                } else if (filter.startsWith("x>") || filter.startsWith("x<")) {
                    double threshold = Double.parseDouble(filter.substring(2).replace(",", "."));
                    boolean isGreater = filter.startsWith("x>");
                    filtered = points.stream().filter(p -> isGreater ? p.getX() > threshold : p.getX() < threshold).toList();
                } else if (filter.startsWith("y>") || filter.startsWith("y<")) {
                    double threshold = Double.parseDouble(filter.substring(2).replace(",", "."));
                    boolean isGreater = filter.startsWith("y>");
                    filtered = points.stream().filter(p -> isGreater ? p.getY() > threshold : p.getY() < threshold).toList();
                } else if (filter.startsWith("code:") || filter.startsWith("c:")) {
                    String codePart = filter.substring(filter.indexOf(":") + 1);
                    filtered = points.stream().filter(p -> p.getDescription().toLowerCase().contains(codePart)).toList();
                } else if (filter.contains(",")) { // Recherche multiple OR
                    String[] parts = filter.split(",");
                    filtered = points.stream().filter(p -> {
                        for (String part : parts) {
                            String pTrim = part.trim();
                            if (!pTrim.isEmpty() && (p.getId().toLowerCase().contains(pTrim) || p.getDescription().toLowerCase().contains(pTrim))) return true;
                        }
                        return false;
                    }).toList();
                } else {
                    // Recherche standard intelligente
                    filtered = points.stream()
                        .filter(p -> p.getId().toLowerCase().contains(filter) || p.getDescription().toLowerCase().contains(filter))
                        .toList();
                }
                pointTable.getItems().setAll(filtered);
                statusLabel.setText("Résultats: " + filtered.size() + " points trouvés.");
            } catch (Exception e) {
                // En cas d'erreur de parsing (pendant la frappe), on ne change rien
            }
        });

        // Outils d'édition
        HBox editTools = new HBox(10);
        Button btnDelete = new Button("🗑️ Suppr.");
        btnDelete.setStyle("-fx-background-color: #e74c3c; -fx-text-fill: white;");
        TextField altEdit = new TextField();
        altEdit.setPromptText("Alt...");
        altEdit.setPrefWidth(60);
        Button btnApply = new Button("✅");
        
        btnDelete.setOnAction(e -> {
            Point sel = pointTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                if (sel.equals(selectedEntity)) {
                    selectEntity(null);
                }
                points.remove(sel);
                refreshAfterEdit();
            }
        });

        btnApply.setOnAction(e -> {
            Point sel = pointTable.getSelectionModel().getSelectedItem();
            if (sel != null && !altEdit.getText().isEmpty()) {
                try {
                    sel.setZ(Double.parseDouble(altEdit.getText()));
                    refreshAfterEdit();
                } catch (Exception ex) {}
            }
        });

        editTools.getChildren().addAll(altEdit, btnApply, btnDelete);

        ToggleButton measureBtn = new ToggleButton("📏 MESURER");
        measureBtn.setMaxWidth(Double.MAX_VALUE);
        measureBtn.selectedProperty().addListener((obs, old, val) -> {
            isMeasurementMode = val;
            measureStart = null;
            currentMouseCoords = null;
            statusLabel.setText(val ? "Mode Mesure actif: Cliquez pour définir le point de départ." : "Prêt");
        });

        // Réglages Couleurs Dynamiques
        VBox colorSettings = new VBox(5);
        ComboBox<String> paletteBox = new ComboBox<>();
        paletteBox.getItems().addAll("Terrain", "Heatmap", "Gris Technique");
        paletteBox.setValue("Terrain");
        paletteBox.setMaxWidth(Double.MAX_VALUE);
        paletteBox.setOnAction(e -> { shadingPalette = paletteBox.getValue(); redraw(); });

        Slider opacitySlider = new Slider(0, 1, 0.7);
        opacitySlider.valueProperty().addListener((obs, old, val) -> { shadingOpacity = val.doubleValue(); redraw(); });

        CheckBox shadingCb = new CheckBox("Activer Ombrage (Z)");
        shadingCb.setSelected(true);
        shadingCb.selectedProperty().addListener((obs, old, val) -> { showShading = val; redraw(); });

        CheckBox gridCb = new CheckBox("Afficher la Grille");
        gridCb.setSelected(true);
        gridCb.selectedProperty().addListener((obs, old, val) -> { showGrid = val; redraw(); });

        Slider tinOpacitySlider = new Slider(0, 1, 0.3);
        tinOpacitySlider.valueProperty().addListener((obs, old, val) -> { tinLineOpacity = val.doubleValue(); redraw(); });

        colorSettings.getChildren().addAll(
            new Label("🎨 Palette:"), paletteBox, 
            new Label("🕯️ Opacité Surface TIN:"), opacitySlider, 
            new Label("✏️ Opacité Lignes TIN:"), tinOpacitySlider,
            shadingCb, gridCb
        );

        VBox section1 = new VBox(10, displayControls, mode3DCb, controls3D, new Separator(), colorSettings, new Separator(), eqLabel, eqSlider);
        TitledPane paneDisplay = new TitledPane("Affichage & Vue", section1);
        
        VBox section2 = new VBox(10, smoothCb, searchFilter, linksScroll);
        TitledPane paneLinks = new TitledPane("Liaisons & Filtres", section2);

        VBox section3 = new VBox(10, searchPoint, pointTable, editTools);
        TitledPane paneExplorer = new TitledPane("Explorateur & Édition", section3);

        // --- SECTION GÉORÉFÉRENCEMENT (Expert) ---
        VBox geoBox = new VBox(10);
        CheckBox mapCb = new CheckBox("Activer Fond de Carte (OSM)");
        mapCb.selectedProperty().addListener((obs, old, val) -> { showMap = val; redraw(); });

        TextField latField = new TextField(String.valueOf(originLat));
        TextField lonField = new TextField(String.valueOf(originLon));
        Slider northSlider = new Slider(-180, 180, 0);
        
        latField.setPromptText("Latitude...");
        lonField.setPromptText("Longitude...");
        
        Button btnApplyGeo = new Button("📍 Caler le Projet");
        btnApplyGeo.setMaxWidth(Double.MAX_VALUE);
        btnApplyGeo.setOnAction(e -> {
            try {
                originLat = Double.parseDouble(latField.getText());
                originLon = Double.parseDouble(lonField.getText());
                northRotation = northSlider.getValue();
                redraw();
            } catch (Exception ex) { statusLabel.setText("Erreur coordonnées"); }
        });

        geoBox.getChildren().addAll(mapCb, new Label("Lat Origin (0,0):"), latField, 
                                   new Label("Lon Origin (0,0):"), lonField, 
                                   new Label("🧭 Rotation Nord (°)"), northSlider, btnApplyGeo);
        TitledPane paneGeo = new TitledPane("Géoréférencement", geoBox);
        paneGeo.setExpanded(false);

        VBox section4 = new VBox(10, measureBtn, new Separator(), btnPdf, btnDxf, btnInter);
        TitledPane paneExport = new TitledPane("Outils & Export", section4);

        accordionContainer.getChildren().addAll(
            stylePane(paneEntityInfo),
            stylePane(paneDisplay), 
            stylePane(paneLinks), 
            stylePane(paneExplorer), 
            stylePane(paneGeo), 
            stylePane(paneExport)
        );

        VBox.setVgrow(scrollPane, Priority.ALWAYS);
        sidebar.getChildren().addAll(paletteHeader, scrollPane);
        return sidebar;
    }

    private TitledPane stylePane(TitledPane pane) {
        pane.setAnimated(false); // SketchUp is instantaneous
        pane.getStyleClass().add("sketchup-pane");

        // Bouton de fermeture
        Button closeBtn = new Button("✖");
        closeBtn.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cccccc; -fx-border-radius: 2; -fx-padding: 1 4 1 4; -fx-font-size: 9px; -fx-text-fill: #666; -fx-cursor: hand;");
        closeBtn.setOnAction(e -> {
            ((VBox) pane.getParent()).getChildren().remove(pane);
        });
        
        Label titleLabel = new Label(pane.getText());
        titleLabel.setStyle("-fx-text-fill: #333333; -fx-font-size: 12px;");
        
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        
        HBox header = new HBox(titleLabel, spacer, closeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.prefWidthProperty().bind(pane.widthProperty().subtract(40)); // Laisser la place à la flèche
        
        pane.setText("");
        pane.setGraphic(header);

        if (pane.getContent() instanceof VBox) {
            VBox content = (VBox) pane.getContent();
            content.setSpacing(8);
            content.setPadding(new Insets(10));
            content.setStyle("-fx-background-color: #ffffff;");
        }
        return pane;
    }

    private HBox createStatusBar() {
        HBox statusBar = new HBox(10);
        statusBar.setPadding(new Insets(10, 15, 10, 15));
        statusBar.setAlignment(Pos.CENTER_LEFT);
        
        statusLabel = new Label("✨ SYSTÈME PRÊT");
        statusLabel.setStyle("-fx-text-fill: #38bdf8; -fx-font-weight: bold; -fx-font-family: 'Monospaced';");
        
        statusBar.getChildren().add(statusLabel);
        return statusBar;
    }

    private void setupInteractions() {
        canvas.setOnScroll(event -> {
            double mouseX = event.getX();
            double mouseY = event.getY();
            
            // Coordonnées mondiales avant le zoom
            double beforeZoomX = (mouseX - offsetX) / zoom;
            double beforeZoomY = (canvas.getHeight() - mouseY - offsetY) / zoom;

            double zoomFactor = (event.getDeltaY() > 0) ? 1.1 : 0.9;
            zoom *= zoomFactor;

            // Ajustement des offsets pour que le point sous la souris reste au même endroit
            offsetX = mouseX - (beforeZoomX * zoom);
            offsetY = (canvas.getHeight() - mouseY) - (beforeZoomY * zoom);

            redraw();
        });

        final double[] lastMouse = new double[2];
        canvas.setOnMousePressed(event -> {
            lastMouse[0] = event.getX();
            lastMouse[1] = event.getY();

            // Détection de clic sur une entité (Point, Triangle, etc.)
            Object clicked = findEntityAt(event);
            
            if (isPanMode) return; // En mode Panoramique, on ne déclenche pas de sélection au clic
            
            if (isMeasurementMode) {
                double worldX, worldY, worldZ;
                
                if (clicked instanceof Point) {
                    Point p = (Point) clicked;
                    worldX = p.getX(); worldY = p.getY(); worldZ = p.getZ();
                } else if (clicked instanceof ContourNode) {
                    ContourNode n = (ContourNode) clicked;
                    worldX = n.x(); worldY = n.y(); worldZ = n.z();
                } else {
                    double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
                    double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
                    worldX = (event.getX() - offsetX) / zoom + minX;
                    worldY = (canvas.getHeight() - event.getY() - offsetY) / zoom + minY;
                    worldZ = interpolateZ(worldX, worldY); 
                }
                
                if (Double.isNaN(worldZ)) {
                    statusLabel.setText("❌ Mesure impossible : Cliquez à l'intérieur de la surface TIN.");
                    return;
                }
                
                MeasurePoint pt = new MeasurePoint(worldX, worldY, worldZ);
                if (measureStart == null) {
                    measureStart = pt;
                    statusLabel.setText("Mesure - Point 1 fixé. Survolez et cliquez sur le point 2.");
                } else {
                    selectedEntity = new MeasurementResult(measureStart, pt);
                    measureStart = null;
                    isMeasurementMode = false;
                    updateEntityPanel();
                    redraw();
                    statusLabel.setText("Mesure terminée. Résultats dans le panneau latéral.");
                }
                return;
            }

            if (clicked != null) {
                selectEntity(clicked);
            } else {
                selectEntity(null);
            }
        });

        canvas.setOnMouseDragged(e -> {
            double dx = e.getX() - lastMouse[0];
            double dy = e.getY() - lastMouse[1];

            if (e.isSecondaryButtonDown() || isPanMode) {
                // Pan 1:1 (ou rotation en 3D si mode 3D)
                if (is3DMode && e.isSecondaryButtonDown()) {
                    yaw += dx * 0.5;
                    pitch = Math.max(0, Math.min(90, pitch + dy * 0.5));
                } else {
                    offsetX += dx;
                    offsetY -= dy;
                }
            } else if (!isMeasurementMode) {
                // En mode sélection (par défaut), le clic gauche ne pan pas
                // Sauf si l'utilisateur le souhaite ? Généralement en CAO, on Pan avec bouton milieu ou outil dédié
            }
            
            lastMouse[0] = e.getX();
            lastMouse[1] = e.getY();
            redraw();
        });

        canvas.setOnMouseMoved(event -> {
            if (points == null || points.isEmpty() || is3DMode) return;
            
            double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
            double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
            
            double worldX = (event.getX() - offsetX) / zoom + minX;
            double worldY = (canvas.getHeight() - event.getY() - offsetY) / zoom + minY;
            double worldZ = interpolateZ(worldX, worldY);
            
            if (isMeasurementMode) {
                currentMouseCoords = new MeasurePoint(worldX, worldY, Double.isNaN(worldZ) ? 0 : worldZ);
                if (measureStart != null) {
                    double dist2D = Math.hypot(worldX - measureStart.x(), worldY - measureStart.y());
                    statusLabel.setText(String.format(java.util.Locale.US, "📏 Mesure en cours... Distance 2D: %.2f m", dist2D));
                    redraw();
                }
            } else {
                if (Double.isNaN(worldZ)) {
                    statusLabel.setText(String.format(java.util.Locale.US, "📌 Survol: X: %.4f | Y: %.4f | Z: ---", worldX, worldY));
                } else {
                    statusLabel.setText(String.format(java.util.Locale.US, "📌 Survol: X: %.4f | Y: %.4f | Z Interpolé: %.4f m", worldX, worldY, worldZ));
                }
            }
        });

        canvas.widthProperty().addListener(e -> redraw());
        canvas.heightProperty().addListener(e -> redraw());
    }

    private double interpolateZ(double worldX, double worldY) {
        if (triangles == null) return Double.NaN;
        for (Triangle t : triangles) {
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            // Point in triangle test 2D
            double dX = worldX - p3.getX();
            double dY = worldY - p3.getY();
            double dX21 = p3.getX() - p2.getX();
            double dY12 = p2.getY() - p3.getY();
            double D = dY12 * (p1.getX() - p3.getX()) + dX21 * (p1.getY() - p3.getY());
            double s = dY12 * dX + dX21 * dY;
            double tParam = (p3.getY() - p1.getY()) * dX + (p1.getX() - p3.getX()) * dY;
            
            if (D < 0) { s = -s; tParam = -tParam; D = -D; }
            
            if (s >= 0 && tParam >= 0 && (s + tParam) <= D) {
                // Interpolation Plane Z
                double v1x = p2.getX() - p1.getX(), v1y = p2.getY() - p1.getY(), v1z = p2.getZ() - p1.getZ();
                double v2x = p3.getX() - p1.getX(), v2y = p3.getY() - p1.getY(), v2z = p3.getZ() - p1.getZ();
                double a = v1y * v2z - v1z * v2y;
                double b = v1z * v2x - v1x * v2z;
                double c = v1x * v2y - v1y * v2x;
                double d = -(a * p1.getX() + b * p1.getY() + c * p1.getZ());
                if (c != 0) return -(a * worldX + b * worldY + d) / c;
            }
        }
        return Double.NaN;
    }

    private Object checkEdgeHit(double sx, double sy, Point p1, Point p2, double minX, double minY, double zoom, double w, double h) {
        double[] scr1 = project(p1.getX(), p1.getY(), p1.getZ(), minX, minY, zoom, w, h);
        double[] scr2 = project(p2.getX(), p2.getY(), p2.getZ(), minX, minY, zoom, w, h);
        
        double l2 = Math.pow(scr1[0] - scr2[0], 2) + Math.pow(scr1[1] - scr2[1], 2);
        if (l2 == 0) return null;
        
        double tParam = ((sx - scr1[0]) * (scr2[0] - scr1[0]) + (sy - scr1[1]) * (scr2[1] - scr1[1])) / l2;
        tParam = Math.max(0, Math.min(1, tParam));
        double projX = scr1[0] + tParam * (scr2[0] - scr1[0]);
        double projY = scr1[1] + tParam * (scr2[1] - scr1[1]);
        
        if (Math.pow(sx - projX, 2) + Math.pow(sy - projY, 2) < 49) { // Rayon 7px
            return new TinEdge(p1, p2);
        }
        return null;
    }

    private ContourNode findContourNode(double x, double y, double z) {
        if (triangles != null) {
            for (Triangle t : triangles) {
                if (isPointOnSegment(x, y, t.getP1(), t.getP2())) return new ContourNode(x, y, z, t.getP1(), t.getP2());
                if (isPointOnSegment(x, y, t.getP2(), t.getP3())) return new ContourNode(x, y, z, t.getP2(), t.getP3());
                if (isPointOnSegment(x, y, t.getP3(), t.getP1())) return new ContourNode(x, y, z, t.getP3(), t.getP1());
            }
        }
        return new ContourNode(x, y, z, null, null); 
    }

    private boolean isPointOnSegment(double px, double py, Point p1, Point p2) {
        double d1 = Math.sqrt(Math.pow(px - p1.getX(), 2) + Math.pow(py - p1.getY(), 2));
        double d2 = Math.sqrt(Math.pow(px - p2.getX(), 2) + Math.pow(py - p2.getY(), 2));
        double d3 = Math.sqrt(Math.pow(p1.getX() - p2.getX(), 2) + Math.pow(p1.getY() - p2.getY(), 2));
        return Math.abs(d1 + d2 - d3) < 0.01; // Marge d'erreur de 1 cm
    }

    private Object findEntityAt(javafx.scene.input.MouseEvent event) {
        if (points == null) return null;
        double sx = event.getX();
        double sy = event.getY();
        boolean isCtrl = event.isControlDown();
        boolean isShift = event.isShiftDown();

        double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
        double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
        double w = canvas.getWidth();
        double h = canvas.getHeight();

        // 1. FORÇAGE SHIFT : Nœud d'intersection (Extrémité de contour)
        if (isShift && contours != null) {
            for (ContourSegment s : contours) {
                double[] p1 = project(s.getX1(), s.getY1(), s.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(s.getX2(), s.getY2(), s.getZ(), minX, minY, zoom, w, h);
                
                if (Math.pow(p1[0] - sx, 2) + Math.pow(p1[1] - sy, 2) < 25) { // 5px
                    return findContourNode(s.getX1(), s.getY1(), s.getZ());
                }
                if (Math.pow(p2[0] - sx, 2) + Math.pow(p2[1] - sy, 2) < 25) {
                    return findContourNode(s.getX2(), s.getY2(), s.getZ());
                }
            }
            return null; // Si Shift est enfoncé, on s'arrête là
        }

        // 2. FORÇAGE CTRL : Arête TIN
        if (isCtrl && triangles != null) {
            for (Triangle t : triangles) {
                Object edge = checkEdgeHit(sx, sy, t.getP1(), t.getP2(), minX, minY, zoom, w, h);
                if (edge != null) return edge;
                edge = checkEdgeHit(sx, sy, t.getP2(), t.getP3(), minX, minY, zoom, w, h);
                if (edge != null) return edge;
                edge = checkEdgeHit(sx, sy, t.getP3(), t.getP1(), minX, minY, zoom, w, h);
                if (edge != null) return edge;
            }
            return null; // Si Ctrl est enfoncé, on s'arrête là
        }

        // 3. Priorité aux Points (Rayon 10px)
        for (Point p : points) {
            double[] scr = project(p.getX(), p.getY(), p.getZ(), minX, minY, zoom, w, h);
            double dx = scr[0] - sx;
            double dy = scr[1] - sy;
            if (dx*dx + dy*dy < 100) return p;
        }
        
        // 4. Priorité aux Lignes de Contour (Distance < 5px)
        if (contours != null) {
            for (ContourSegment s : contours) {
                double[] p1 = project(s.getX1(), s.getY1(), s.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(s.getX2(), s.getY2(), s.getZ(), minX, minY, zoom, w, h);
                
                double l2 = Math.pow(p1[0] - p2[0], 2) + Math.pow(p1[1] - p2[1], 2);
                if (l2 == 0) continue;
                
                double tParam = ((sx - p1[0]) * (p2[0] - p1[0]) + (sy - p1[1]) * (p2[1] - p1[1])) / l2;
                tParam = Math.max(0, Math.min(1, tParam));
                double projX = p1[0] + tParam * (p2[0] - p1[0]);
                double projY = p1[1] + tParam * (p2[1] - p1[1]);
                
                double dist2 = Math.pow(sx - projX, 2) + Math.pow(sy - projY, 2);
                if (dist2 < 25) { // Rayon de 5px
                    return s;
                }
            }
        }
        
        // 5. Priorité aux Triangles (Faces TIN)
        if (triangles != null) {
            for (Triangle t : triangles) {
                double[] p1 = project(t.getP1().getX(), t.getP1().getY(), t.getP1().getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(t.getP2().getX(), t.getP2().getY(), t.getP2().getZ(), minX, minY, zoom, w, h);
                double[] p3 = project(t.getP3().getX(), t.getP3().getY(), t.getP3().getZ(), minX, minY, zoom, w, h);
                
                // Test Point in Triangle (Coordonnées Barycentriques)
                double dX = sx - p3[0];
                double dY = sy - p3[1];
                double dX21 = p3[0] - p2[0];
                double dY12 = p2[1] - p3[1];
                double D = dY12 * (p1[0] - p3[0]) + dX21 * (p1[1] - p3[1]);
                double sParam = dY12 * dX + dX21 * dY;
                double t_bar = (p3[1] - p1[1]) * dX + (p1[0] - p3[0]) * dY;
                
                if (D < 0) {
                    sParam = -sParam;
                    t_bar = -t_bar;
                    D = -D;
                }
                
                if (sParam >= 0 && t_bar >= 0 && (sParam + t_bar) <= D) {
                    return t;
                }
            }
        }
        
        return null;
    }



    private void openFile() {
        javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
        fileChooser.setTitle("Importer des points topographiques");
        fileChooser.getExtensionFilters().addAll(
            new javafx.stage.FileChooser.ExtensionFilter("Formats de points (*.csv, *.txt, *.xyz, *.pts, *.asc, *.dat)", "*.csv", "*.txt", "*.xyz", "*.pts", "*.asc", "*.dat"),
            new javafx.stage.FileChooser.ExtensionFilter("Fichiers CSV (*.csv)", "*.csv"),
            new javafx.stage.FileChooser.ExtensionFilter("Fichiers Texte (*.txt)", "*.txt"),
            new javafx.stage.FileChooser.ExtensionFilter("Fichiers XYZ (*.xyz)", "*.xyz"),
            new javafx.stage.FileChooser.ExtensionFilter("Tous les fichiers", "*.*")
        );
        java.io.File file = fileChooser.showOpenDialog(canvas.getScene().getWindow());
        if (file != null) {
            try {
                points = csvService.readPoints(file.getAbsolutePath());
                if (statusLabel != null) {
                    statusLabel.setText("Importé " + points.size() + " points depuis " + file.getName());
                }
                refreshAfterEdit();
            } catch (Exception ex) { 
                if (statusLabel != null) {
                    statusLabel.setText("Erreur d'importation: " + ex.getMessage());
                }
                ex.printStackTrace();
            }
        }
    }

    private void refreshAfterEdit() {
        if (pointTable != null && points != null) {
            pointTable.getItems().setAll(points);
        }
        groupPointsByDescription();
        triangles = triangulationService.triangulate(points);
        refreshContours();
        updateDescriptionLinks();
        pointTable.refresh();
        redraw();
    }

    private void refreshData() {
        try {
            points = csvService.readPoints("points.csv");
            if (pointTable != null) {
                pointTable.getItems().setAll(points);
            }
            groupPointsByDescription();
            triangles = triangulationService.triangulate(points);
            refreshContours();
            updateDescriptionLinks();
            statusLabel.setText("Données chargées: " + points.size() + " points.");
        } catch (Exception e) {
            statusLabel.setText("Erreur: " + e.getMessage());
        }
    }

    private void groupPointsByDescription() {
        groupedPoints.clear();
        for (Point p : points) {
            groupedPoints.computeIfAbsent(p.getDescription(), k -> new java.util.ArrayList<>()).add(p);
        }
        // Tri de chaque groupe par ID pour un tracé logique
        groupedPoints.values().forEach(list -> list.sort(java.util.Comparator.comparing(Point::getId)));
    }

    private void updateDescriptionLinks() {
        linksContainer.getChildren().clear();
        if (points == null) return;

        List<String> descriptions = points.stream()
                .map(Point::getDescription)
                .filter(d -> d != null && !d.isEmpty())
                .distinct()
                .sorted()
                .toList();

        for (String desc : descriptions) {
            HBox row = new HBox(5);
            row.setAlignment(Pos.CENTER_LEFT);
            
            CheckBox cb = new CheckBox(desc);
            cb.setStyle("-fx-text-fill: #333; -fx-font-weight: bold;");
            
            ColorPicker cp = new ColorPicker(Color.web("#27ae60"));
            cp.getStyleClass().add(ColorPicker.STYLE_CLASS_BUTTON);
            cp.setPrefWidth(40);

            CheckBox loopCb = new CheckBox("Loop");
            loopCb.setTooltip(new Tooltip("Fermer le contour"));
            
            cb.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) descriptionColors.put(desc, cp.getValue());
                else descriptionColors.remove(desc);
                redraw();
            });
            
            loopCb.selectedProperty().addListener((obs, old, newVal) -> {
                if (newVal) closedLoops.add(desc);
                else closedLoops.remove(desc);
                redraw();
            });

            cp.valueProperty().addListener((obs, old, newVal) -> {
                if (cb.isSelected()) {
                    descriptionColors.put(desc, newVal);
                    redraw();
                }
            });

            row.getChildren().addAll(cb, cp, loopCb);
            linksContainer.getChildren().add(row);
        }
    }

    private void filterLinks(String text) {
        String filter = text.toLowerCase();
        linksContainer.getChildren().forEach(node -> {
            if (node instanceof HBox row) {
                CheckBox cb = (CheckBox) row.getChildren().get(0);
                node.setVisible(cb.getText().toLowerCase().contains(filter));
                node.setManaged(node.isVisible());
            }
        });
    }

    private void refreshContours() {
        if (triangles != null) {
            contours = contourService.generateContours(triangles, groupedPoints, equidistance);
            redraw();
        }
    }

    // Moteur de Projection 3D (Rotation centrée)
    private double[] project(double wx, double wy, double wz, double minX, double minY, double zoom, double w, double h) {
        if (!is3DMode) {
            double sx = (wx - minX) * zoom + offsetX;
            double sy = h - ((wy - minY) * zoom + offsetY);
            return new double[]{sx, sy};
        }

        double maxX = points.stream().mapToDouble(Point::getX).max().orElse(0);
        double maxY = points.stream().mapToDouble(Point::getY).max().orElse(0);
        double midX = (minX + maxX) / 2.0;
        double midY = (minY + maxY) / 2.0;

        // Translation au centre du terrain
        double x = (wx - midX) * zoom;
        double y = (wy - midY) * zoom;
        double z = (wz - points.get(0).getZ()) * zoom * (zExaggeration / 10.0);

        // Rotation Yaw (Z)
        double radYaw = Math.toRadians(yaw);
        double x1 = x * Math.cos(radYaw) - y * Math.sin(radYaw);
        double y1 = x * Math.sin(radYaw) + y * Math.cos(radYaw);

        // Rotation Pitch (X)
        double radPitch = Math.toRadians(pitch);
        double y2 = y1 * Math.cos(radPitch) + z * Math.sin(radPitch);
        double z2 = -y1 * Math.sin(radPitch) + z * Math.cos(radPitch);

        // Rotation Roll (Y)
        double radRoll = Math.toRadians(roll);
        double xFinal = x1 * Math.cos(radRoll) + z2 * Math.sin(radRoll);
        
        return new double[]{xFinal + offsetX, h - (y2 + offsetY)};
    }

    private void redraw() {
        if (points == null || canvas == null) return;

        double w = canvas.getWidth();
        double h = canvas.getHeight();
        GraphicsContext gc = canvas.getGraphicsContext2D();

        double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
        double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);

        gc.clearRect(0, 0, w, h);
        if (showMap && !is3DMode) drawMapBackground(gc, w, h, minX, minY);
        
        drawGrid(gc, w, h);

        if (triangles != null) {
            gc.setLineWidth(0.5);
            double minZ = points.stream().mapToDouble(Point::getZ).min().orElse(0);
            double maxZ = points.stream().mapToDouble(Point::getZ).max().orElse(0);
            double zRange = maxZ - minZ;

            for (Triangle t : triangles) {
                double avgZ = (t.getP1().getZ() + t.getP2().getZ() + t.getP3().getZ()) / 3.0;
                double[] p1 = project(t.getP1().getX(), t.getP1().getY(), t.getP1().getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(t.getP2().getX(), t.getP2().getY(), t.getP2().getZ(), minX, minY, zoom, w, h);
                double[] p3 = project(t.getP3().getX(), t.getP3().getY(), t.getP3().getZ(), minX, minY, zoom, w, h);
                
                // Coloration
                if (t.equals(selectedEntity)) {
                    gc.setFill(Color.web("#f1c40f", 0.8)); // Jaune semi-transparent pour sélection
                    gc.fillPolygon(new double[]{p1[0], p2[0], p3[0]}, new double[]{p1[1], p2[1], p3[1]}, 3);
                } else if (showShading) {
                    Color baseColor = getHypsometricColor(avgZ, minZ, zRange);
                    gc.setFill(Color.color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), shadingOpacity));
                    gc.fillPolygon(new double[]{p1[0], p2[0], p3[0]}, new double[]{p1[1], p2[1], p3[1]}, 3);
                }
                
                if (t.equals(selectedEntity)) {
                    gc.setStroke(Color.web("#f39c12")); // Bordure jaune orangé plus visible
                    gc.setLineWidth(1.5);
                } else {
                    gc.setStroke(Color.web("#2c3e50", tinLineOpacity)); // Bordure dynamique
                    gc.setLineWidth(0.5);
                }
                gc.strokePolygon(new double[]{p1[0], p2[0], p3[0]}, new double[]{p1[1], p2[1], p3[1]}, 3);
            }
        }

        // Courbes de niveau
        java.util.Map<Double, double[]> lastLabelPos = new java.util.HashMap<>();
        
        for (ContourSegment s : contours) {
            if ((!showMajorContours && s.isMajor()) || (!showMinorContours && !s.isMajor())) {
                continue;
            }

            if (s.equals(selectedEntity)) {
                gc.setStroke(Color.web("#f1c40f")); // Jaune pour sélection
                gc.setLineWidth(3.0);
            } else {
                gc.setStroke(s.isMajor() ? Color.web("#d35400") : Color.web("#3498db"));
                gc.setLineWidth(1.0);
            }
            double[] p1 = project(s.getX1(), s.getY1(), s.getZ(), minX, minY, zoom, w, h);
            double[] p2 = project(s.getX2(), s.getY2(), s.getZ(), minX, minY, zoom, w, h);
            gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            
            if ((showMajorContourLabels && s.isMajor()) || (showMinorContourLabels && !s.isMajor())) {
                double midX = (p1[0] + p2[0]) / 2;
                double midY = (p1[1] + p2[1]) / 2;
                
                // Ne dessiner que si visible à l'écran
                if (midX >= 0 && midX <= w && midY >= 0 && midY <= h) {
                    double[] lastPos = lastLabelPos.get(s.getZ());
                    // Espacement intelligent : 250 pixels minimum entre deux étiquettes de même altitude
                    if (lastPos == null || Math.hypot(midX - lastPos[0], midY - lastPos[1]) > 250) {
                        
                        if (s.isMajor()) {
                            gc.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontWeight.BOLD, 10));
                        } else {
                            gc.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontWeight.NORMAL, 9));
                        }
                        
                        double angle = Math.toDegrees(Math.atan2(p2[1] - p1[1], p2[0] - p1[0]));
                        if (angle > 90 || angle < -90) angle += 180; // Garder le texte à l'endroit
                        
                        gc.save();
                        gc.translate(midX, midY);
                        gc.rotate(angle);
                        String lbl = String.format(java.util.Locale.US, "%.4f", s.getZ());
                        
                        // Fond blanc semi-transparent pour lisibilité
                        double txtW = lbl.length() * (s.isMajor() ? 6 : 5); // Approximation
                        gc.setFill(Color.web("#ffffff", 0.7));
                        gc.fillRect(-txtW/2 - 2, -10, txtW + 4, 12);
                        
                        if (s.isMajor()) {
                            gc.setFill(Color.web("#d35400")); // Orange foncé
                        } else {
                            gc.setFill(Color.web("#2980b9")); // Bleu plus soutenu
                        }
                        gc.fillText(lbl, -txtW/2, 0);
                        gc.restore();
                        
                        lastLabelPos.put(s.getZ(), new double[]{midX, midY});
                    }
                }
            }
        }
        gc.setLineWidth(1.0);

        // Cotes d'implantation (Expert - OPTIMISÉ)
        if (showInterpolationCotes && contourService != null) {
            double adaptiveFontSize = 4 + (zoom / 20.0);
            if (adaptiveFontSize >= 4) { // Seuil abaissé à 4 pour plus de visibilité
                if (adaptiveFontSize > 8.5) adaptiveFontSize = 8.5;
                gc.setFont(javafx.scene.text.Font.font("Segoe UI", adaptiveFontSize));
                gc.setFill(Color.web("#8e44ad"));
                
                double dotSize = Math.max(1.5, Math.min(3, zoom / 30.0));

                for (InterpolationRecord r : contourService.getLastInterpolations()) {
                    if ("✅ PASSANT".equals(r.getStatus()) && r.getInterX() != null) {
                        double dLow = r.getDistFromP1();
                        double dHigh = r.getTotalDist() - dLow;
                        
                        // 1. Filtrage intelligent (proximité noeud)
                        if (dLow < 0.3 || dHigh < 0.3) continue;

                        // 2. Projection
                        double[] scr = project(r.getInterX(), r.getInterY(), r.getzContour(), minX, minY, zoom, w, h);
                        
                        // 3. Culling Ecran (Évite le rendu si hors vue)
                        if (scr[0] < -50 || scr[0] > w + 50 || scr[1] < -50 || scr[1] > h + 50) continue;

                        // 4. Calcul d'angle (monde vers écran)
                        double worldAngle = Math.atan2(-(r.getY2() - r.getY1()), r.getX2() - r.getX1());
                        double degAngle = Math.toDegrees(worldAngle);
                        if (degAngle > 90) degAngle -= 180;
                        if (degAngle < -90) degAngle += 180;

                        String distText = String.format(java.util.Locale.US, "(%.2f ; %.2f)", dLow, dHigh);

                        gc.save();
                        gc.translate(scr[0], scr[1]);
                        gc.rotate(degAngle);
                        gc.fillText(distText, 2, -1); 
                        gc.restore();
                        
                        gc.fillOval(scr[0] - dotSize/2, scr[1] - dotSize/2, dotSize, dotSize);
                    }
                }
            }
        }

        // Surlignage d'Arête TIN (TinEdge)
        if (selectedEntity instanceof TinEdge) {
            TinEdge e = (TinEdge) selectedEntity;
            double[] scr1 = project(e.p1().getX(), e.p1().getY(), e.p1().getZ(), minX, minY, zoom, w, h);
            double[] scr2 = project(e.p2().getX(), e.p2().getY(), e.p2().getZ(), minX, minY, zoom, w, h);
            gc.setStroke(Color.web("#e74c3c")); // Rouge vif pour l'arête TIN
            gc.setLineWidth(4.0);
            gc.strokeLine(scr1[0], scr1[1], scr2[0], scr2[1]);
        }
        
        // Surlignage de Nœud de Contour (ContourNode)
        if (selectedEntity instanceof ContourNode) {
            ContourNode n = (ContourNode) selectedEntity;
            double[] scr = project(n.x(), n.y(), n.z(), minX, minY, zoom, w, h);
            gc.setFill(Color.web("#00cec9")); // Cyan vif pour l'intersection
            gc.fillOval(scr[0] - 6, scr[1] - 6, 12, 12);
            gc.setStroke(Color.BLACK);
            gc.setLineWidth(2.0);
            gc.strokeOval(scr[0] - 6, scr[1] - 6, 12, 12);
        }

        // Liaisons
        descriptionColors.forEach((desc, color) -> {
            drawLinksForDescription(gc, desc, color, minX, minY, zoom, w, h);
        });

        // Points
        boolean isDark = Application.getUserAgentStylesheet().contains("PrimerDark");
        for (Point p : points) {
            double[] scr = project(p.getX(), p.getY(), p.getZ(), minX, minY, zoom, w, h);
            
            if (p.equals(selectedEntity)) {
                gc.setFill(Color.web("#f1c40f")); // Jaune pour point sélectionné
                gc.fillOval(scr[0] - 6, scr[1] - 6, 12, 12); // Plus grand
                gc.setStroke(Color.BLACK);
                gc.setLineWidth(1.5);
                gc.strokeOval(scr[0] - 6, scr[1] - 6, 12, 12);
            } else {
                gc.setFill(Color.web("#e74c3c")); // Rouge vif pour les points
                gc.fillOval(scr[0] - 2, scr[1] - 2, 4, 4);
            }
            
            if (showPointIds || showAltitudes || showDescriptions || p.equals(selectedEntity)) {
                StringBuilder label = new StringBuilder();
                if (showPointIds) label.append(p.getId()).append(" ");
                if (showAltitudes) label.append("(").append(String.format("%.4f", p.getZ())).append("m) ");
                if (showDescriptions) label.append("- ").append(p.getDescription());

                gc.setFill(isDark ? Color.web("#cbd5e1") : Color.web("#2c3e50"));
                gc.setFont(Font.font("Arial", 9));
                gc.fillText(label.toString().trim(), scr[0] + 5, scr[1] - 5);
            }
        }

        if (is3DMode) {
            drawAxisHelper(gc, w, h);
        }

        // --- DESSIN DES MESURES (EXPERT) ---
        if (isMeasurementMode && measureStart != null && currentMouseCoords != null) {
            double[] p1 = project(measureStart.x(), measureStart.y(), measureStart.z(), minX, minY, zoom, w, h);
            double[] p2 = project(currentMouseCoords.x(), currentMouseCoords.y(), currentMouseCoords.z(), minX, minY, zoom, w, h);
            
            gc.setStroke(Color.web("#e74c3c"));
            gc.setLineWidth(1.5);
            gc.setLineDashes(5.0);
            gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            gc.setLineDashes(null);
            
            // Petit point sur le curseur
            gc.setFill(Color.web("#e74c3c"));
            gc.fillOval(p2[0]-3, p2[1]-3, 6, 6);
        }

        if (selectedEntity instanceof MeasurementResult) {
            MeasurementResult res = (MeasurementResult) selectedEntity;
            double[] p1 = project(res.start().x(), res.start().y(), res.start().z(), minX, minY, zoom, w, h);
            double[] p2 = project(res.end().x(), res.end().y(), res.end().z(), minX, minY, zoom, w, h);
            
            gc.setStroke(Color.web("#e74c3c"));
            gc.setLineWidth(3.0);
            gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            
            gc.setFill(Color.web("#e74c3c"));
            gc.fillOval(p1[0]-4, p1[1]-4, 8, 8);
            gc.fillOval(p2[0]-4, p2[1]-4, 8, 8);
            
            // Label de distance sur la ligne
            double midX = (p1[0] + p2[0]) / 2;
            double midY = (p1[1] + p2[1]) / 2;
            double dist2D = Math.hypot(res.end().x() - res.start().x(), res.end().y() - res.start().y());
            
            gc.setFill(Color.web("#ffffff", 0.8));
            gc.fillRect(midX - 30, midY - 20, 60, 15);
            gc.setFill(Color.BLACK);
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            gc.fillText(String.format(java.util.Locale.US, "%.2f m", dist2D), midX - 25, midY - 9);
        }
    }

    private void drawAxisHelper(GraphicsContext gc, double w, double h) {
        double ax = 60, ay = h - 60, len = 40;
        gc.setLineWidth(2.0);

        // Utilisation de Object[][] pour stocker des types mixtes
        Object[][] axes = {
            {1.0, 0.0, 0.0, Color.RED, "X"},
            {0.0, 1.0, 0.0, Color.GREEN, "Y"},
            {0.0, 0.0, 1.0, Color.BLUE, "Z"}
        };

        for (Object[] a : axes) {
            double x = (double) a[0];
            double y = (double) a[1];
            double z = (double) a[2];
            Color col = (Color) a[3];
            String label = (String) a[4];
            
            // Rotation Yaw
            double radYaw = Math.toRadians(yaw);
            double x1 = x * Math.cos(radYaw) - y * Math.sin(radYaw);
            double y1 = x * Math.sin(radYaw) + y * Math.cos(radYaw);
            // Rotation Pitch
            double radPitch = Math.toRadians(pitch);
            double y2 = y1 * Math.cos(radPitch) - z * Math.sin(radPitch);
            double z2 = y1 * Math.sin(radPitch) + z * Math.cos(radPitch);
            // Rotation Roll
            double radRoll = Math.toRadians(roll);
            double x3 = x1 * Math.cos(radRoll) + z2 * Math.sin(radRoll);

            gc.setStroke(col);
            gc.strokeLine(ax, ay, ax + x3 * len, ay - y2 * len);
            gc.setFill(isDarkMode() ? Color.WHITE : Color.BLACK); // Texte contrasté pour la boussole
            gc.fillText(label, ax + x3 * len + 5, ay - y2 * len);
        }
    }

    private void drawLinksForDescription(GraphicsContext gc, String desc, Color color, double minX, double minY, double zoom, double w, double h) {
        List<Point> descPoints = groupedPoints.get(desc);
        if (descPoints == null || descPoints.size() < 2) return;

        gc.setStroke(color);
        gc.setLineWidth(2.5);
        
        if (useSmoothing && descPoints.size() >= 3) {
            drawSmoothLine(gc, descPoints, desc, minX, minY, zoom, w, h);
        } else {
            gc.beginPath();
            for (int i = 0; i < descPoints.size(); i++) {
                Point p = descPoints.get(i);
                double[] scr = project(p.getX(), p.getY(), p.getZ(), minX, minY, zoom, w, h);
                if (i == 0) gc.moveTo(scr[0], scr[1]);
                else gc.lineTo(scr[0], scr[1]);
            }
            if (closedLoops.contains(desc)) gc.closePath();
            gc.stroke();
        }
    }

    private void drawSmoothLine(GraphicsContext gc, List<Point> pts, String desc, double minX, double minY, double zoom, double w, double h) {
        gc.beginPath();
        int size = pts.size();
        int iterations = closedLoops.contains(desc) ? size : size - 1;

        for (int i = 0; i < iterations; i++) {
            Point p0 = pts.get((i - 1 + size) % size);
            Point p1 = pts.get(i % size);
            Point p2 = pts.get((i + 1) % size);
            Point p3 = pts.get((i + 2) % size);

            for (double t = 0; t <= 1; t += 0.1) {
                double x = catmullRom(p0.getX(), p1.getX(), p2.getX(), p3.getX(), t);
                double y = catmullRom(p0.getY(), p1.getY(), p2.getY(), p3.getY(), t);
                double z = catmullRom(p0.getZ(), p1.getZ(), p2.getZ(), p3.getZ(), t);
                double[] scr = project(x, y, z, minX, minY, zoom, w, h);
                if (i == 0 && t == 0) gc.moveTo(scr[0], scr[1]);
                else gc.lineTo(scr[0], scr[1]);
            }
        }
        if (closedLoops.contains(desc)) gc.closePath();
        gc.stroke();
    }

    private double catmullRom(double p0, double p1, double p2, double p3, double t) {
        return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t);
    }

    private void drawGrid(GraphicsContext gc, double w, double h) {
        boolean isDark = isDarkMode();
        // Couleurs de fond Premium
        Color bgCol = isDark ? Color.web("#0f172a") : Color.web("#f8fafc");
        Color axisXCol = Color.web("#38bdf8", 0.6); // Blue Sky
        Color axisYCol = Color.web("#10b981", 0.6); // Emerald
        Color labelCol = isDark ? Color.web("#64748b") : Color.web("#94a3b8");
        
        gc.setFill(bgCol);
        gc.fillRect(0, 0, w, h);

        if (!showGrid) return;

        if (points == null || points.isEmpty()) return;

        double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
        double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);

        if (!is3DMode) {
            // --- GRILLE 2D MILLIMÉTRÉE (Bordures fixes) ---
            double leftW = (0 - offsetX) / zoom + minX;
            double rightW = (w - offsetX) / zoom + minX;
            double bottomW = ((h - h) - offsetY) / zoom + minY;
            double topW = ((h - 0) - offsetY) / zoom + minY;

            // Couleurs de grille adaptatives
            Color colSubmm = isDark ? Color.web("#1e293b") : Color.web("#f1f5f9");
            Color col1mm  = isDark ? Color.web("#334155", 0.4) : Color.web("#e2e8f0");
            Color col5mm  = isDark ? Color.web("#475569", 0.6) : Color.web("#cbd5e1");
            Color col10mm = isDark ? Color.web("#38bdf8", 0.3) : Color.web("#94a3b8");

            if (zoom > 8) {
                gc.setStroke(colSubmm);
                gc.setLineWidth(0.2);
                for (double wx = Math.floor(leftW * 2) / 2.0; wx <= rightW; wx += 0.5) {
                    double sx = (wx - minX) * zoom + offsetX;
                    gc.strokeLine(sx, 0, sx, h);
                }
                for (double wy = Math.floor(bottomW * 2) / 2.0; wy <= topW; wy += 0.5) {
                    double sy = h - ((wy - minY) * zoom + offsetY);
                    gc.strokeLine(0, sy, w, sy);
                }
            }

            if (zoom > 2) {
                gc.setStroke(col1mm);
                gc.setLineWidth(0.4);
                for (double wx = Math.floor(leftW); wx <= rightW; wx += 1.0) {
                    double sx = (wx - minX) * zoom + offsetX;
                    gc.strokeLine(sx, 0, sx, h);
                }
                for (double wy = Math.floor(bottomW); wy <= topW; wy += 1.0) {
                    double sy = h - ((wy - minY) * zoom + offsetY);
                    gc.strokeLine(0, sy, w, sy);
                }
            }

            gc.setStroke(col5mm);
            gc.setLineWidth(0.7);
            gc.setFont(Font.font("Monospaced", 9));
            gc.setFill(labelCol);
            for (double wx = Math.floor(leftW / 5.0) * 5.0; wx <= rightW; wx += 5.0) {
                double sx = (wx - minX) * zoom + offsetX;
                gc.strokeLine(sx, 0, sx, h);
                if (sx > 0 && sx < w) gc.fillText(String.format("%.0f", wx), sx + 2, 12);
            }
            for (double wy = Math.floor(bottomW / 5.0) * 5.0; wy <= topW; wy += 5.0) {
                double sy = h - ((wy - minY) * zoom + offsetY);
                gc.strokeLine(0, sy, w, sy);
                if (sy > 0 && sy < h) gc.fillText(String.format("%.0f", wy), 2, sy - 2);
            }

            gc.setStroke(col10mm);
            gc.setLineWidth(1.0);
            for (double wx = Math.floor(leftW / 10.0) * 10.0; wx <= rightW; wx += 10.0) {
                double sx = (wx - minX) * zoom + offsetX;
                gc.strokeLine(sx, 0, sx, h);
            }
            for (double wy = Math.floor(bottomW / 10.0) * 10.0; wy <= topW; wy += 10.0) {
                double sy = h - ((wy - minY) * zoom + offsetY);
                gc.strokeLine(0, sy, w, sy);
            }

            // Axes Origine (0,0) Stylisés
            double originX = (0 - minX) * zoom + offsetX;
            double originY = h - ((0 - minY) * zoom + offsetY);
            
            gc.setLineWidth(1.5);
            gc.setStroke(axisXCol);
            if (originX > 0 && originX < w) gc.strokeLine(originX, 0, originX, h);
            
            gc.setStroke(axisYCol);
            if (originY > 0 && originY < h) gc.strokeLine(0, originY, w, originY);
        } else {
            // --- GRILLE 3D FLOTTANTE (Détachée) ---
            isDark = isDarkMode();
            Color mainCol = isDark ? Color.web("#f8fafc") : Color.web("#2c3e50");
            Color gridCol = isDark ? Color.web("#334155", 0.5) : Color.web("#dcdde1", 0.5);

            gc.setStroke(gridCol);
            gc.setLineWidth(0.8);
            
            double maxX = points.stream().mapToDouble(Point::getX).max().orElse(0);
            double maxY = points.stream().mapToDouble(Point::getY).max().orElse(0);
            double baseZ = points.get(0).getZ() - 5.0; // Socle sous le terrain

            // Lignes X
            for (double x = Math.floor(minX / 10) * 10; x <= maxX + 10; x += 10) {
                double[] p1 = project(x, minY - 10, baseZ, minX, minY, zoom, w, h);
                double[] p2 = project(x, maxY + 10, baseZ, minX, minY, zoom, w, h);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                
                gc.setFill(isDark ? Color.web("#94a3b8") : Color.web("#7f8c8d"));
                gc.fillText(String.format("%.0f", x), p1[0], p1[1] + 12);
            }

            // Lignes Y
            for (double y = Math.floor(minY / 10) * 10; y <= maxY + 10; y += 10) {
                double[] p1 = project(minX - 10, y, baseZ, minX, minY, zoom, w, h);
                double[] p2 = project(maxX + 10, y, baseZ, minX, minY, zoom, w, h);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                
                gc.setFill(isDark ? Color.web("#94a3b8") : Color.web("#7f8c8d"));
                gc.fillText(String.format("%.0f", y), p1[0] - 30, p1[1]);
            }

            // --- AXE Z GRADUÉ (Règle d'altitude) ---
            gc.setStroke(Color.BLUE);
            gc.setLineWidth(2.0);
            double maxZ = points.stream().mapToDouble(Point::getZ).max().orElse(0);
            
            // Tracer la règle au coin (minX-10, minY-10)
            double rx = minX - 10, ry = minY - 10;
            double[] bZ = project(rx, ry, baseZ, minX, minY, zoom, w, h);
            double[] tZ = project(rx, ry, maxZ + 2, minX, minY, zoom, w, h);
            gc.strokeLine(bZ[0], bZ[1], tZ[0], tZ[1]);

            // Graduations de l'axe Z
            gc.setFill(Color.BLUE);
            gc.setFont(Font.font("Arial", 9));
            for (double z = Math.floor(baseZ); z <= maxZ + 2; z += 1.0) {
                double[] pZ = project(rx, ry, z, minX, minY, zoom, w, h);
                gc.strokeLine(pZ[0], pZ[1], pZ[0] - 5, pZ[1]); // Petit tick
                gc.fillText(String.format("%.1f m", z), pZ[0] - 35, pZ[1] + 3);
            }
        }
    }

    private void drawTriangle(GraphicsContext gc, Triangle t, double minX, double minY, double h) {
        double x1 = (t.getP1().getX() - minX) * zoom + offsetX;
        double y1 = h - ((t.getP1().getY() - minY) * zoom + offsetY);
        double x2 = (t.getP2().getX() - minX) * zoom + offsetX;
        double y2 = h - ((t.getP2().getY() - minY) * zoom + offsetY);
        double x3 = (t.getP3().getX() - minX) * zoom + offsetX;
        double y3 = h - ((t.getP3().getY() - minY) * zoom + offsetY);
        gc.strokePolygon(new double[]{x1, x2, x3}, new double[]{y1, y2, y3}, 3);
    }

    private void drawSegment(GraphicsContext gc, ContourSegment s, double minX, double minY, double h) {
        double x1 = (s.getX1() - minX) * zoom + offsetX;
        double y1 = h - ((s.getY1() - minY) * zoom + offsetY);
        double x2 = (s.getX2() - minX) * zoom + offsetX;
        double y2 = h - ((s.getY2() - minY) * zoom + offsetY);
        gc.strokeLine(x1, y1, x2, y2);
    }

    private void exportPdf() {
        if (showExportSettingsDialog("Configuration PDF Haute Précision")) {
            try {
                pdfExportService.exportToPdf(points, contours, triangles, groupedPoints, descriptionColors, 
                        closedLoops, "plan_topo.pdf", exportScale, showAltitudes, showDescriptions, showPointIds,
                        exportShowGrid, exportCenterData, exportShowGrads, showShading, shadingPalette, (float)shadingOpacity,
                        projectTitle, surveyorName,
                        exportPaperSize, exportLandscape, exportWatermark, exportCoordSystem,
                        showInterpolationCotes, contourService.getLastInterpolations(),
                        equidistance, exportShowTin, (float)tinLineOpacity);
                statusLabel.setText("Document PDF Professionnel généré.");
            } catch (IOException e) {
                statusLabel.setText("Erreur PDF: " + e.getMessage());
            }
        }
    }

    private void exportDxf() {
        if (showExportSettingsDialog("Configuration DXF")) {
            try {
                dxfExportService.export(points, contours, groupedPoints, "plan_topo.dxf");
                statusLabel.setText("Plan DXF exporté avec succès.");
            } catch (IOException e) {
                statusLabel.setText("Erreur DXF: " + e.getMessage());
            }
        }
    }

    private void exportInterpolationTable() {
        java.util.List<org.elge.spaceup.model.InterpolationRecord> records = contourService.getLastInterpolations();
        if (records.isEmpty()) {
            statusLabel.setText("Aucune donnée d'interpolation. Générez les courbes d'abord.");
            return;
        }

        // Tri "Guide de Marche" : Par Station (p1Id) puis par visée (p2Id)
        records.sort(java.util.Comparator
                .comparing(org.elge.spaceup.model.InterpolationRecord::getP1Id)
                .thenComparing(org.elge.spaceup.model.InterpolationRecord::getP2Id)
                .thenComparing(org.elge.spaceup.model.InterpolationRecord::getzContour));

        try {
            String fileName = "carnet_report_expert.pdf";
            pdfExportService.exportInterpolationToPdf(records, fileName, projectTitle);
            
            statusLabel.setText(String.format("Carnet PDF généré: %d arêtes traitées.", records.stream().map(org.elge.spaceup.model.InterpolationRecord::getEdgeId).distinct().count()));
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().open(new java.io.File(fileName));
            }
        } catch (java.io.IOException e) {
            statusLabel.setText("Erreur d'export PDF : " + e.getMessage());
        }
    }

    private boolean showExportSettingsDialog(String title) {
        Stage dialog = new Stage();
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle(title);

        VBox layout = new VBox(20);
        layout.setPadding(new Insets(25));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label header = new Label(title);
        header.setStyle("-fx-font-size: 18; -fx-font-weight: bold; -fx-text-fill: #2c3e50;");

        GridPane grid = new GridPane();
        grid.setHgap(15);
        grid.setVgap(15);

        // Champs de texte techniques
        TextField titleField = new TextField(projectTitle);
        TextField surveyorField = new TextField(surveyorName);
        TextField watermarkField = new TextField(exportWatermark);
        watermarkField.setPromptText("Ex: BROUILLON, CONFIDENTIEL...");
        TextField coordField = new TextField(exportCoordSystem);
        
        ComboBox<Double> scaleBox = new ComboBox<>();
        scaleBox.getItems().addAll(100.0, 200.0, 500.0, 1000.0, 2500.0);
        scaleBox.setValue(exportScale);

        ComboBox<String> paperBox = new ComboBox<>();
        paperBox.getItems().addAll("A4", "A3");
        paperBox.setValue(exportPaperSize);

        ComboBox<String> orientBox = new ComboBox<>();
        orientBox.getItems().addAll("Paysage", "Portrait");
        orientBox.setValue(exportLandscape ? "Paysage" : "Portrait");

        // Options de mise en page
        CheckBox gridCb = new CheckBox("Grille technique");
        gridCb.setSelected(exportShowGrid);
        CheckBox centerCb = new CheckBox("Centrage auto");
        centerCb.setSelected(exportCenterData);
        CheckBox gradsCb = new CheckBox("Coordonnées (X,Y)");
        gradsCb.setSelected(exportShowGrads);
        CheckBox cotesCb = new CheckBox("Coter l'interpolation (Bas;Haut)");
        cotesCb.setSelected(showInterpolationCotes);
        CheckBox tinCb = new CheckBox("Afficher le maillage TIN");
        tinCb.setSelected(exportShowTin);

        // Organisation du Grid (Expert)
        grid.add(new Label("📂 Projet:"), 0, 0); grid.add(titleField, 1, 0);
        grid.add(new Label("👷 Géomètre:"), 0, 1); grid.add(surveyorField, 1, 1);
        grid.add(new Label("🌐 Système:"), 0, 2); grid.add(coordField, 1, 2);
        grid.add(new Label("📏 Échelle:"), 0, 3); grid.add(scaleBox, 1, 3);
        grid.add(new Label("📄 Papier:"), 0, 4); grid.add(paperBox, 1, 4);
        grid.add(new Label("🔄 Orient.:"), 0, 5); grid.add(orientBox, 1, 5);
        grid.add(new Label("🕯️ Filigrane:"), 0, 6); grid.add(watermarkField, 1, 6);
        
        VBox optionsBox = new VBox(10, new Label("⚙️ RÉGLAGES AVANCÉS:"), new HBox(15, gridCb, centerCb, gradsCb, cotesCb, tinCb));
        optionsBox.setStyle("-fx-background-color: #f1f4f9; -fx-padding: 10; -fx-background-radius: 5;");

        Button btnGen = new Button("🚀 GÉNÉRER LE PLAN TECHNIQUE");
        btnGen.setMaxWidth(Double.MAX_VALUE);
        btnGen.setPrefHeight(45);
        btnGen.setStyle("-fx-background-color: #2ecc71; -fx-text-fill: white; -fx-font-weight: bold; -fx-cursor: hand;");
        
        final boolean[] confirmed = {false};
        btnGen.setOnAction(e -> {
            projectTitle = titleField.getText();
            surveyorName = surveyorField.getText();
            exportCoordSystem = coordField.getText();
            exportScale = scaleBox.getValue();
            exportPaperSize = paperBox.getValue();
            exportLandscape = "Paysage".equals(orientBox.getValue());
            exportWatermark = watermarkField.getText();
            exportShowGrid = gridCb.isSelected();
            exportCenterData = centerCb.isSelected();
            exportShowGrads = gradsCb.isSelected();
            showInterpolationCotes = cotesCb.isSelected();
            exportShowTin = tinCb.isSelected();
            confirmed[0] = true;
            dialog.close();
        });

        layout.getChildren().addAll(header, new Separator(), grid, optionsBox, new Separator(), btnGen);

        dialog.setScene(new Scene(layout, 480, 650));
        dialog.showAndWait();
        return confirmed[0];
    }

    private void drawMapBackground(GraphicsContext gc, double w, double h, double minX, double minY) {
        int osmZoom = (int) Math.max(0, Math.min(19, Math.round(Math.log(zoom) / Math.log(2) + 10)));
        
        double cx = (w / 2 - offsetX) / zoom + minX;
        double cy = (h / 2 - offsetY) / zoom + minY;

        double lat = originLat + (cy / 111320.0);
        double lon = originLon + (cx / (111320.0 * Math.cos(Math.toRadians(originLat))));

        double n = Math.pow(2, osmZoom);
        int xtile = (int)((lon + 180.0) / 360.0 * n);
        int ytile = (int)((1.0 - Math.log(Math.tan(Math.toRadians(lat)) + (1.0 / Math.cos(Math.toRadians(lat)))) / Math.PI) / 2.0 * n);

        for (int x = xtile - 2; x <= xtile + 2; x++) {
            for (int y = ytile - 2; y <= ytile + 2; y++) {
                String url = String.format("https://tile.openstreetmap.org/%d/%d/%d.png", osmZoom, x, y);
                
                javafx.scene.image.Image tile = tileCache.get(url);
                if (tile == null) {
                    loadTileAsync(url);
                } else {
                    double lonLeft = x * 360.0 / n - 180.0;
                    double latTop = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / n))));
                    double worldX = (lonLeft - originLon) * (111320.0 * Math.cos(Math.toRadians(originLat)));
                    double worldY = (latTop - originLat) * 111320.0;
                    double sx = (worldX - minX) * zoom + offsetX;
                    double sy = h - ((worldY - minY) * zoom + offsetY);
                    double nextLon = (x + 1) * 360.0 / n - 180.0;
                    double tileSize = (nextLon - lonLeft) * (111320.0 * Math.cos(Math.toRadians(originLat))) * zoom;
                    gc.drawImage(tile, sx, sy, tileSize, tileSize);
                }
            }
        }
    }

    private void loadTileAsync(String url) {
        if (loadingTiles.contains(url)) return;
        loadingTiles.add(url);
        
        tileLoader.submit(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) TCG-Topography-Expert/1.0");
                conn.connect();
                
                if (conn.getResponseCode() == 200) {
                    try (InputStream is = conn.getInputStream()) {
                        javafx.scene.image.Image img = new javafx.scene.image.Image(is);
                        tileCache.put(url, img);
                        javafx.application.Platform.runLater(this::redraw);
                    }
                }
            } catch (Exception e) {
                // Silently fail for tiles
            } finally {
                loadingTiles.remove(url);
            }
        });
    }

    private Color getHypsometricColor(double z, double minZ, double range) {
        if (range <= 0.001) return Color.web("#2ecc71");
        double norm = (z - minZ) / range;

        switch (shadingPalette) {
            case "Heatmap":
                return Color.hsb((1.0 - norm) * 240, 0.8, 0.9); // Bleu -> Rouge
            case "Gris Technique":
                return Color.gray(0.3 + norm * 0.6); // Gris foncé -> Gris clair
            default: // Terrain
                if (norm < 0.2) return Color.web("#27ae60"); // Vert profond
                if (norm < 0.4) return Color.web("#2ecc71"); // Vert clair
                if (norm < 0.6) return Color.web("#f1c40f"); // Jaune
                if (norm < 0.8) return Color.web("#e67e22"); // Orange
                return Color.web("#ecf0f1"); // Blanc/Sommet
        }
    }

    private boolean isDarkMode() {
        return false; // Forcé en mode clair
    }

    // Entités de sélection virtuelles
    public record TinEdge(Point p1, Point p2) {}
    public record ContourNode(double x, double y, double z, Point edgeP1, Point edgeP2) {}
}
