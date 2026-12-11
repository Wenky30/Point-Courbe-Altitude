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
import org.elge.spaceup.app.ApplicationContext;
import org.elge.spaceup.core.PointSearchFilter;
import org.elge.spaceup.core.TopographicSpatialIndex;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.DimensionAnnotation;
import org.elge.spaceup.model.DraftingStyle;
import org.elge.spaceup.model.LayoutSheetConfig;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.TopoBlockType;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.service.*;
import javafx.concurrent.Task;
import java.util.concurrent.atomic.AtomicLong;
import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import javafx.beans.property.SimpleStringProperty;
import javafx.stage.FileChooser;
import org.elge.spaceup.model.Project;
import org.elge.spaceup.model.ProjectMetadata;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

public class TcgUi extends Application {

    private static final Logger LOGGER = Logger.getLogger(TcgUi.class.getName());
    private static final String APP_VERSION = "1.0.0";

    // Services (résolus via le conteneur ApplicationContext)
    private final ApplicationContext appContext = ApplicationContext.getInstance();
    private final CsvReaderService csvService = appContext.get(CsvReaderService.class);
    private final TriangulationService triangulationService = appContext.get(TriangulationService.class);
    private final ContourService contourService = appContext.get(ContourService.class);
    private final ExportService dxfExportService = appContext.get(ExportService.class);
    private final PdfExportService pdfExportService = appContext.get(PdfExportService.class);
    private final UpdateService updateService = appContext.get(UpdateService.class);
    private final TerrainAnalysisService terrainAnalysisService = appContext.get(TerrainAnalysisService.class);
    private final ProfileService profileService = appContext.get(ProfileService.class);
    private final SurfaceModelingService surfaceModelingService = appContext.get(SurfaceModelingService.class);
    private final TerrainQaService terrainQaService = appContext.get(TerrainQaService.class);
    private final GisExportService gisExportService = appContext.get(GisExportService.class);
    private final LandXmlDxfImportService landXmlDxfImportService = appContext.get(LandXmlDxfImportService.class);
    private final ObjectMapper projectMapper = createProjectMapper();
    private File lastDirectory;
    private File currentProjectFile;
    private Stage primaryStageRef;
    private SplitPane mainSplitPane;
    private VBox sidebarPane;
    private CheckMenuItem sidebarMenuItem;

    // Data
    private List<Point> points;
    private List<Triangle> triangles;
    private List<ContourSegment> contours;
    private List<InterpolationRecord> lastInterpolations = new ArrayList<>();
    private List<Triangle> comparisonTriangles = null;
    private String comparisonSurfaceName = null;
    private TerrainAnalysisService.SurfaceComparisonResult lastSurfaceComparison = null;
    private volatile TopographicSpatialIndex spatialIndex = TopographicSpatialIndex.empty();
    private final AtomicLong calculationVersion = new AtomicLong(0);
    private final ExecutorService processingExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tcg-terrain-worker");
        t.setDaemon(true);
        return t;
    });
    private record TerrainComputationResult(
            long version,
            List<Triangle> triangles,
            List<ContourSegment> contours,
            List<InterpolationRecord> interpolations,
            TopographicSpatialIndex spatialIndex,
            TerrainAnalysisService.SurfaceComparisonResult comparisonResult,
            int duplicateCount) {}

    // View State
    private double zoom = 10.0;
    private double offsetX = 100;
    private double offsetY = 100;
    private double equidistance = 0.25;
    private java.util.Map<String, List<Point>> groupedPoints = new java.util.HashMap<>();
    private java.util.Map<String, Color> descriptionColors = new java.util.HashMap<>();
    private java.util.Set<String> closedLoops = new java.util.HashSet<>();
    private java.util.Set<String> breaklineDescriptions = new java.util.HashSet<>();
    private final List<List<Point>> customBreaklines = new ArrayList<>();
    private final List<Point> breaklineDraft = new ArrayList<>();
    private final List<AlignmentAxis> axes = new ArrayList<>();
    private final List<Parcel> parcels = new ArrayList<>();
    private final List<Point> parcelDraft = new ArrayList<>();
    private final List<Point> outerBoundary = new ArrayList<>();
    private final List<List<Point>> holePolygons = new ArrayList<>();
    private final java.util.Set<String> deletedTriangleKeys = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> swappedEdgeKeys = new java.util.LinkedHashSet<>();
    private final List<DimensionAnnotation> dimensions = new ArrayList<>();
    private final List<LayoutSheetConfig> layoutConfigs = new ArrayList<>();
    private final java.util.Map<Tab, Runnable> layoutTabRefreshers = new java.util.IdentityHashMap<>();
    private final java.util.Map<LayoutSheetConfig, Tab> layoutConfigTabs = new java.util.IdentityHashMap<>();
    private final java.util.Map<LayoutSheetConfig, PaperSpaceCanvas> layoutPaperSpaces = new java.util.IdentityHashMap<>();
    private final java.util.Map<LayoutSheetConfig, Runnable> layoutToolbarSyncers = new java.util.IdentityHashMap<>();
    private TabPane workspaceTabPane;
    private Tab modelTab;
    private Tab addLayoutTab;
    private TabPane ribbonTabPane;
    private Tab homeRibbonTab;
    private Tab layoutRibbonTab;
    private ToggleButton ribbonSpaceModeBtn;
    private ToggleButton ribbonLockVpBtn;
    private ComboBox<String> ribbonScaleBox;
    private Label ribbonActiveSheetLbl;
    private boolean isSyncingRibbon = false;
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
    private boolean showBlocks = true;
    private boolean showDimensions = true;
    private DraftingStyle currentDraftingStyle = DraftingStyle.STANDARD;
    private String clientName = "Maître d'Ouvrage";
    private String planNumber = "TOPO-01";
    private String planRevision = "A";
    private String cartoucheNotes = "";
    private boolean includePointTable = true;
    private boolean includeVolumeTable = true;
    private double originLat = 48.8584; // Par défaut: Tour Eiffel
    private double originLon = 2.2945;
    private double northRotation = 0;
    private final java.util.Map<String, javafx.scene.image.Image> tileCache = new ConcurrentHashMap<>();
    private final ExecutorService tileLoader = Executors.newFixedThreadPool(4);
    private final java.util.Set<String> loadingTiles = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private boolean isMeasurementMode = false;
    private boolean isPanMode = false;
    private boolean isProfileMode = false;
    private boolean isBreaklineMode = false;
    private boolean isParcelMode = false;
    private boolean isAddPointMode = false;
    private double maxTinEdgeLength = 0.0;
    private final List<Point> profileAlignment = new ArrayList<>();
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
    private ProgressIndicator busyIndicator;
    private TableView<Point> pointTable;
    private ProjectExplorerPane projectExplorerPane;
    private Label eqLabel;
    private Slider eqSlider;
    private TextField maxEdgeField;
    private ComboBox<String> paletteBox;
    private Slider opacitySlider;
    private Slider tinOpacitySlider;
    private CheckBox altCb, descCb, idCb, majorCurvesCb, minorCurvesCb, majorLabelsCb, minorLabelsCb, interpolationCotesCb, smoothCb, shadingCb, gridCb, blocksCb, dimensionsCb;
    private ComboBox<DraftingStyle> styleBox;
    private TextField latField;
    private TextField lonField;
    private Slider northSlider;
    private CheckBox mode3DCb;
    private ToggleButton btn3D;
    private MenuItem undoItem;
    private MenuItem redoItem;
    private boolean isSyncingControls = false;
    private final java.util.Deque<List<Point>> undoStack = new java.util.ArrayDeque<>();
    private final java.util.Deque<List<Point>> redoStack = new java.util.ArrayDeque<>();
    private static final int MAX_UNDO_HISTORY = 30;

    @Override
    public void start(Stage primaryStage) {
        this.primaryStageRef = primaryStage;
        configureFileLogging();
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
        
        BorderPane root = new BorderPane();
        // Appliquer la police et la taille globale style SketchUp
        root.setStyle("-fx-font-family: 'Segoe UI', sans-serif; -fx-font-size: 12px;");

        // 1. MenuBar & Tabbed Pro Ribbon (Top)
        VBox topContainer = new VBox();
        MenuBar menuBar = createMenuBar();
        ribbonTabPane = createTabbedRibbon();
        topContainer.getChildren().addAll(menuBar, ribbonTabPane);
        root.setTop(topContainer);

        // 2. Sidebar & Canvas in SplitPane
        sidebarPane = createSidebar();

        Pane canvasContainer = new Pane();
        canvas = new Canvas(800, 600);
        canvas.widthProperty().bind(canvasContainer.widthProperty());
        canvas.heightProperty().bind(canvasContainer.heightProperty());
        canvasContainer.getChildren().add(canvas);
        canvasContainer.setStyle("-fx-background-color: transparent;"); // Plus de blanc forcé

        workspaceTabPane = new TabPane();
        workspaceTabPane.setSide(javafx.geometry.Side.BOTTOM);
        workspaceTabPane.getStyleClass().add("tcg-workspace-tabs");
        modelTab = new Tab("Modèle", canvasContainer);
        modelTab.setClosable(false);
        ContextMenu modelTabMenu = new ContextMenu();
        MenuItem miMgr = new MenuItem("⚙️ Gestionnaire de mise en page...");
        miMgr.setOnAction(e -> openPageSetupManager(getSelectedLayoutConfigOrFirst()));
        MenuItem miGoLayout = new MenuItem("Activer la mise en page");
        miGoLayout.setOnAction(e -> showLayoutAndPrintDialog());
        modelTabMenu.getItems().addAll(miGoLayout, new SeparatorMenuItem(), miMgr);
        modelTab.setContextMenu(modelTabMenu);
        addLayoutTab = new Tab("+");
        addLayoutTab.setClosable(false);
        addLayoutTab.setTooltip(new Tooltip("Ajouter une nouvelle Mise en page"));
        workspaceTabPane.getTabs().addAll(modelTab, addLayoutTab);
        initializeDefaultLayoutTabs();

        workspaceTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == null) return;
            if (newTab == addLayoutTab) {
                int nextIdx = layoutConfigs.size() + 1;
                LayoutSheetConfig extra = new LayoutSheetConfig("Mise en page " + nextIdx, "A3", true, exportScale, String.format("TOPO-%02d", nextIdx));
                Tab created = addLayoutTabInternal(extra, true);
                workspaceTabPane.getSelectionModel().select(created);
                return;
            }
            if (newTab == modelTab) {
                redraw();
                if (ribbonTabPane != null && ribbonTabPane.getSelectionModel().getSelectedItem() == layoutRibbonTab) {
                    ribbonTabPane.getSelectionModel().select(homeRibbonTab);
                }
                if (statusLabel != null) statusLabel.setText("Vue Terrain (Modèle) active");
            } else {
                Runnable refresher = layoutTabRefreshers.get(newTab);
                if (refresher != null) refresher.run();
                syncContextualLayoutRibbon();
                if (ribbonTabPane != null) {
                    ribbonTabPane.getSelectionModel().select(layoutRibbonTab);
                }
                if (statusLabel != null) statusLabel.setText("Mise en page (" + newTab.getText() + ") active");
            }
        });
        
        mainSplitPane = new SplitPane();
        mainSplitPane.getItems().addAll(workspaceTabPane, sidebarPane);
        mainSplitPane.setDividerPositions(0.75);
        SplitPane.setResizableWithParent(sidebarPane, false);
        
        root.setCenter(mainSplitPane);

        // 3. Status Bar
        HBox statusBar = createStatusBar();
        root.setBottom(statusBar);

        // Interactions
        setupInteractions();

        // Scene
        Scene scene = new Scene(root, 1200, 720);
        
        // Charger le CSS personnalisé pour forcer la police
        URL cssUrl = getClass().getResource("/custom.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }

        primaryStage.setTitle("TG - Topographic Generator PRO v" + APP_VERSION);
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> shutdownResources());
        primaryStage.show();

        // Initial Load
        refreshData();
        zoomExtents();
    }

    @Override
    public void stop() {
        shutdownResources();
    }

    private void shutdownResources() {
        if (tileLoader != null && !tileLoader.isShutdown()) {
            tileLoader.shutdownNow();
        }
        if (processingExecutor != null && !processingExecutor.isShutdown()) {
            processingExecutor.shutdownNow();
        }
    }

    private static ObjectMapper createProjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.enable(SerializationFeature.INDENT_OUTPUT);
        return mapper;
    }

    private void configureFileLogging() {
        try {
            Path logDir = Paths.get(System.getProperty("user.home"), ".spaceup", "logs");
            Files.createDirectories(logDir);
            FileHandler handler = new FileHandler(logDir.resolve("tcg.log").toString(), 1024 * 1024, 3, true);
            handler.setFormatter(new SimpleFormatter());
            Logger rootLogger = Logger.getLogger("org.elge.spaceup");
            rootLogger.addHandler(handler);
            rootLogger.setLevel(Level.INFO);
        } catch (Exception ignored) {
            // Do not fail startup if log directory is not writable
        }
    }

    private MenuBar createMenuBar() {
        MenuBar menuBar = new MenuBar();

        // --- MENU FICHIER ---
        Menu fileMenu = new Menu("Fichier");
        MenuItem openItem = new MenuItem("Importer des points...");
        openItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.O, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        openItem.setOnAction(e -> openFile());

        MenuItem importCadItem = new MenuItem("Importer DXF / LandXML...");
        importCadItem.setOnAction(e -> importCadOrLandXml());

        MenuItem openProjectItem = new MenuItem("Ouvrir Projet...");
        openProjectItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.O, javafx.scene.input.KeyCombination.CONTROL_DOWN, javafx.scene.input.KeyCombination.SHIFT_DOWN));
        openProjectItem.setOnAction(e -> openProject());

        MenuItem saveItem = new MenuItem("Enregistrer Projet...");
        saveItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.S, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        saveItem.setOnAction(e -> saveProject());
        
        MenuItem exportPdfItem = new MenuItem("Exporter Rapport PDF...");
        exportPdfItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.P, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        exportPdfItem.setOnAction(e -> exportPdf());

        MenuItem exportDxfItem = new MenuItem("Exporter Plan DXF...");
        exportDxfItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.D, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        exportDxfItem.setOnAction(e -> exportDxf());

        MenuItem exportCsvItem = new MenuItem("Exporter Points CSV...");
        exportCsvItem.setOnAction(e -> exportPointsCsv());

        MenuItem exportGeoJsonItem = new MenuItem("Exporter GeoJSON (QGIS)...");
        exportGeoJsonItem.setOnAction(e -> exportGeoJson());

        MenuItem exportKmlItem = new MenuItem("Exporter KML (Google Earth)...");
        exportKmlItem.setOnAction(e -> exportKml());

        MenuItem layoutPrintItem = new MenuItem("📐 Mise en Page (Layout) & Impression...");
        layoutPrintItem.setOnAction(e -> showLayoutAndPrintDialog());

        MenuItem pageSetupMgrItem = new MenuItem("⚙️ Gestionnaire de mise en page...");
        pageSetupMgrItem.setOnAction(e -> openPageSetupManager(getSelectedLayoutConfigOrFirst()));

        MenuItem exitItem = new MenuItem("Quitter");
        exitItem.setOnAction(e -> {
            shutdownResources();
            javafx.application.Platform.exit();
        });

        fileMenu.getItems().addAll(
                openItem, importCadItem, openProjectItem, saveItem, new SeparatorMenuItem(),
                layoutPrintItem, pageSetupMgrItem, exportPdfItem, exportDxfItem, exportCsvItem, exportGeoJsonItem, exportKmlItem,
                new SeparatorMenuItem(), exitItem
        );

        // --- MENU ÉDITION ---
        Menu editMenu = new Menu("Édition");
        undoItem = new MenuItem("Annuler");
        undoItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.Z, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        undoItem.setDisable(true);
        undoItem.setOnAction(e -> undo());

        redoItem = new MenuItem("Rétablir");
        redoItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.Y, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        redoItem.setDisable(true);
        redoItem.setOnAction(e -> redo());

        MenuItem deleteItem = new MenuItem("Supprimer l'entité");
        deleteItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.DELETE));
        deleteItem.setOnAction(e -> {
            if (selectedEntity instanceof Point && points != null) {
                pushUndoSnapshot();
                points.remove(selectedEntity);
                selectEntity(null);
                refreshAfterEdit();
            }
        });
        
        MenuItem settingsItem = new MenuItem("Paramètres du projet...");
        settingsItem.setOnAction(e -> {
            if (showExportSettingsDialog("Paramètres du projet")) {
                redraw();
                if (statusLabel != null) {
                    statusLabel.setText("Paramètres du projet mis à jour.");
                }
            }
        });
        editMenu.getItems().addAll(undoItem, redoItem, new SeparatorMenuItem(), deleteItem, new SeparatorMenuItem(), settingsItem);

        // --- MENU AFFICHAGE ---
        Menu viewMenu = new Menu("Affichage");
        MenuItem zoomExtentsItem = new MenuItem("Zoom Étendu");
        zoomExtentsItem.setAccelerator(new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.E, javafx.scene.input.KeyCombination.CONTROL_DOWN));
        zoomExtentsItem.setOnAction(e -> zoomExtents());

        CheckMenuItem gridItem = new CheckMenuItem("Afficher la Grille");
        gridItem.setSelected(showGrid);
        gridItem.setOnAction(e -> { showGrid = gridItem.isSelected(); redraw(); });

        sidebarMenuItem = new CheckMenuItem("Afficher la Palette");
        sidebarMenuItem.setSelected(true);
        sidebarMenuItem.setOnAction(e -> toggleSidebar(sidebarMenuItem.isSelected()));

        MenuItem refreshItem = new MenuItem("Actualiser");
        refreshItem.setOnAction(e -> redraw());

        viewMenu.getItems().addAll(zoomExtentsItem, new SeparatorMenuItem(), gridItem, sidebarMenuItem, refreshItem);

        // --- MENU TOPOGRAPHIE ---
        Menu topoMenu = new Menu("Topographie");
        MenuItem triangulateItem = new MenuItem("Recalculer le TIN");
        triangulateItem.setOnAction(e -> {
            if (points == null || points.size() < 3) {
                showError("Triangulation impossible", "Au moins 3 points sont nécessaires pour calculer le maillage TIN.");
                return;
            }
            scheduleTerrainRecalculation(true, "TIN recalculé");
        });

        MenuItem contoursItem = new MenuItem("Générer Courbes");
        contoursItem.setOnAction(e -> refreshContours());

        MenuItem earthworkItem = new MenuItem("Cubatures & Analyse MNT...");
        earthworkItem.setOnAction(e -> showEarthworkAndStatsDialog());

        MenuItem compareMntItem = new MenuItem("Comparer 2 MNT (TN vs Projet)...");
        compareMntItem.setOnAction(e -> showMntComparisonDialog());

        MenuItem qaAuditItem = new MenuItem("🔍 Audit Qualité (Doublons / Outliers Z)...");
        qaAuditItem.setOnAction(e -> showQaAuditDialog());

        MenuItem profileItem = new MenuItem("Profil en Long...");
        profileItem.setOnAction(e -> showProfileDialog(null, "Profil en long"));

        MenuItem crossSecItem = new MenuItem("📊 Profils en Travers (PK)...");
        crossSecItem.setOnAction(e -> showCrossSectionsDialog(null));

        MenuItem loopsAreaItem = new MenuItem("Surfaces & Périmètres (Boucles)...");
        loopsAreaItem.setOnAction(e -> showClosedLoopsSummaryDialog());

        MenuItem clearBreaklinesItem = new MenuItem("Effacer les lignes de rupture");
        clearBreaklinesItem.setOnAction(e -> {
            if (breaklineDescriptions.isEmpty() && customBreaklines.isEmpty()) {
                statusLabel.setText("Aucune ligne de rupture active.");
                return;
            }
            breaklineDescriptions.clear();
            customBreaklines.clear();
            breaklineDraft.clear();
            updateDescriptionLinks();
            refreshExplorerTree();
            scheduleTerrainRecalculation(true, "Lignes de rupture effacées et TIN recalculé");
        });

        MenuItem rebuildSurfaceItem = new MenuItem("Reconstruire le MNT complet");
        rebuildSurfaceItem.setOnAction(e -> {
            if (points == null || points.size() < 3) {
                showError("Reconstruction impossible", "Au moins 3 points sont nécessaires.");
                return;
            }
            scheduleTerrainRecalculation(true, "MNT reconstruit (TIN + ruptures + limites + trous + éditions)");
        });

        MenuItem clearBoundaryItem = new MenuItem("Effacer la Limite TIN");
        clearBoundaryItem.setOnAction(e -> {
            if (outerBoundary.isEmpty()) {
                statusLabel.setText("Aucune limite extérieure définie.");
                return;
            }
            outerBoundary.clear();
            scheduleTerrainRecalculation(true, "Limite extérieure TIN effacée");
        });

        MenuItem clearHolesItem = new MenuItem("Effacer les Trous TIN");
        clearHolesItem.setOnAction(e -> {
            if (holePolygons.isEmpty()) {
                statusLabel.setText("Aucun trou TIN défini.");
                return;
            }
            holePolygons.clear();
            scheduleTerrainRecalculation(true, "Trous d'exclusion TIN effacés");
        });

        MenuItem resetSurfaceEditsItem = new MenuItem("Réinitialiser éditions de surface (suppr./inversions)");
        resetSurfaceEditsItem.setOnAction(e -> {
            if (deletedTriangleKeys.isEmpty() && swappedEdgeKeys.isEmpty()) {
                statusLabel.setText("Aucune édition manuelle de triangle ou d'arête active.");
                return;
            }
            deletedTriangleKeys.clear();
            swappedEdgeKeys.clear();
            scheduleTerrainRecalculation(true, "Éditions manuelles du TIN réinitialisées");
        });

        topoMenu.getItems().addAll(
                triangulateItem, rebuildSurfaceItem, contoursItem,
                new SeparatorMenuItem(), earthworkItem, compareMntItem, profileItem, crossSecItem, loopsAreaItem, qaAuditItem,
                new SeparatorMenuItem(), clearBreaklinesItem, clearBoundaryItem, clearHolesItem, resetSurfaceEditsItem
        );

        // --- MENU AIDE ---
        Menu helpMenu = new Menu("Aide");
        MenuItem guideItem = new MenuItem("Guide de l'utilisateur");
        guideItem.setOnAction(e -> showUserGuide());
        MenuItem updateItem = new MenuItem("Vérifier les mises à jour...");
        updateItem.setOnAction(e -> checkForUpdates());
        MenuItem updateConfigItem = new MenuItem("Configurer la source de mise à jour...");
        updateConfigItem.setOnAction(e -> showUpdateSettingsDialog());
        MenuItem aboutItem = new MenuItem("À propos");
        aboutItem.setOnAction(e -> showAboutDialog());
        helpMenu.getItems().addAll(guideItem, new SeparatorMenuItem(), updateItem, updateConfigItem, new SeparatorMenuItem(), aboutItem);

        menuBar.getMenus().addAll(fileMenu, editMenu, viewMenu, topoMenu, helpMenu);
        return menuBar;
    }

    private void ensureModelTabActive() {
        if (workspaceTabPane != null && modelTab != null
                && workspaceTabPane.getSelectionModel().getSelectedItem() != modelTab) {
            workspaceTabPane.getSelectionModel().select(modelTab);
        }
    }

    private HBox createRibbonGroup(String title, javafx.scene.Node... contentColumns) {
        HBox cols = new HBox(4, contentColumns);
        cols.setAlignment(Pos.CENTER_LEFT);
        Label lbl = new Label(title);
        lbl.getStyleClass().add("tcg-ribbon-group-title");
        lbl.setMaxWidth(Double.MAX_VALUE);
        lbl.setAlignment(Pos.CENTER);
        VBox groupBox = new VBox(2, cols, lbl);
        groupBox.getStyleClass().add("tcg-ribbon-group");
        groupBox.setAlignment(Pos.BOTTOM_CENTER);
        return new HBox(groupBox);
    }

    private Button ribbonLargeBtn(String icon, String label, String tooltip, Runnable action) {
        Button b = new Button(icon + "\n" + label);
        b.getStyleClass().add("tcg-ribbon-btn-large");
        b.setMinHeight(48);
        b.setPrefHeight(50);
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    private ToggleButton ribbonLargeToggle(String icon, String label, ToggleGroup group, String tooltip, Runnable action) {
        ToggleButton b = new ToggleButton(icon + "\n" + label);
        b.getStyleClass().add("tcg-ribbon-btn-large");
        b.setMinHeight(48);
        b.setPrefHeight(50);
        if (group != null) b.setToggleGroup(group);
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    private Button ribbonSmallBtn(String text, String tooltip, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("tcg-ribbon-btn-small");
        b.setMaxWidth(Double.MAX_VALUE);
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    private ToggleButton ribbonSmallToggle(String text, ToggleGroup group, String tooltip, Runnable action) {
        ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("tcg-ribbon-btn-small");
        b.setMaxWidth(Double.MAX_VALUE);
        if (group != null) b.setToggleGroup(group);
        if (tooltip != null) b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    private VBox ribbonStack(javafx.scene.Node top, javafx.scene.Node bottom) {
        VBox box = new VBox(2, top, bottom);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private HBox makeRibbonBody(javafx.scene.Node... groups) {
        HBox body = new HBox(4, groups);
        body.getStyleClass().add("tcg-ribbon-body");
        body.setAlignment(Pos.CENTER_LEFT);
        return body;
    }

    private TabPane createTabbedRibbon() {
        TabPane ribbon = new TabPane();
        ribbon.setSide(javafx.geometry.Side.TOP);
        ribbon.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        ribbon.getStyleClass().add("tcg-ribbon");

        ToggleGroup toolGroup = new ToggleGroup();

        Runnable enterSelectMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = false;
            isPanMode = false;
            isProfileMode = false;
            isBreaklineMode = false;
            isParcelMode = false;
            isAddPointMode = false;
            breaklineDraft.clear();
            parcelDraft.clear();
            canvas.setCursor(javafx.scene.Cursor.DEFAULT);
            redraw();
        };

        Runnable enterAddPointMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = false;
            isPanMode = false;
            isProfileMode = false;
            isBreaklineMode = false;
            isParcelMode = false;
            isAddPointMode = true;
            breaklineDraft.clear();
            parcelDraft.clear();
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            if (statusLabel != null) statusLabel.setText("Mode Ajout Point : cliquez sur le plan pour placer un point.");
            redraw();
        };

        Runnable enterMeasureMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = true;
            isPanMode = false;
            isProfileMode = false;
            isBreaklineMode = false;
            isParcelMode = false;
            isAddPointMode = false;
            breaklineDraft.clear();
            parcelDraft.clear();
            measureStart = null;
            currentMouseCoords = null;
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            if (statusLabel != null) statusLabel.setText("Mode Mesure actif : cliquez deux points pour mesurer.");
            redraw();
        };

        Runnable enterPanMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = false;
            isPanMode = true;
            isProfileMode = false;
            isBreaklineMode = false;
            isParcelMode = false;
            isAddPointMode = false;
            breaklineDraft.clear();
            parcelDraft.clear();
            canvas.setCursor(javafx.scene.Cursor.HAND);
            if (statusLabel != null) statusLabel.setText("Mode Panoramique actif : faites glisser le plan.");
            redraw();
        };

        Runnable enterProfileMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = false;
            isPanMode = false;
            isProfileMode = true;
            isBreaklineMode = false;
            isParcelMode = false;
            isAddPointMode = false;
            breaklineDraft.clear();
            parcelDraft.clear();
            profileAlignment.clear();
            currentMouseCoords = null;
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            if (statusLabel != null) statusLabel.setText("Mode Axe & Profil : cliquez les sommets, double-clic pour valider.");
            redraw();
        };

        Runnable enterBreaklineMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = false;
            isPanMode = false;
            isProfileMode = false;
            isBreaklineMode = true;
            isParcelMode = false;
            isAddPointMode = false;
            profileAlignment.clear();
            parcelDraft.clear();
            breaklineDraft.clear();
            currentMouseCoords = null;
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            if (statusLabel != null) statusLabel.setText("Mode Ligne de rupture : cliquez les sommets, double-clic pour contraindre le TIN.");
            redraw();
        };

        Runnable enterParcelMode = () -> {
            ensureModelTabActive();
            isMeasurementMode = false;
            isPanMode = false;
            isProfileMode = false;
            isBreaklineMode = false;
            isParcelMode = true;
            isAddPointMode = false;
            profileAlignment.clear();
            breaklineDraft.clear();
            parcelDraft.clear();
            currentMouseCoords = null;
            canvas.setCursor(javafx.scene.Cursor.CROSSHAIR);
            if (statusLabel != null) statusLabel.setText("Mode Parcelle : cliquez au moins 3 sommets, double-clic pour fermer.");
            redraw();
        };

        // --- TAB 1 : ACCUEIL ---
        ToggleButton tbSelect = ribbonLargeToggle("👆", "Sélectionner", toolGroup, "Sélectionner des points, triangles ou courbes", enterSelectMode);
        tbSelect.setSelected(true);
        ToggleButton tbPoint = ribbonSmallToggle("➕ Point", toolGroup, "Ajouter un point topographique au clic", enterAddPointMode);
        ToggleButton tbMeasure = ribbonSmallToggle("📏 Mesurer", toolGroup, "Mesurer une distance ou poser une cotation", enterMeasureMode);
        ToggleButton tbPan = ribbonSmallToggle("✋ Panoramique", toolGroup, "Déplacer la vue Terrain", enterPanMode);
        ToggleButton tbBreak = ribbonSmallToggle("⚡ Rupture", toolGroup, "Tracer une ligne de rupture contraignant le TIN", enterBreaklineMode);
        ToggleButton tbAxis = ribbonSmallToggle("📈 Axe / Profil", toolGroup, "Tracer un axe avec chaînage PK et profil", enterProfileMode);
        ToggleButton tbParcel = ribbonSmallToggle("⬠ Parcelle", toolGroup, "Tracer une parcelle fermée (surface & périmètre)", enterParcelMode);

        btn3D = ribbonSmallToggle("🧊 Mode 3D", null, "Basculer l'affichage 2D / 3D", () -> ensureModelTabActive());

        homeRibbonTab = new Tab("Accueil", makeRibbonBody(
                createRibbonGroup("Projet",
                        ribbonLargeBtn("📂", "Importer", "Importer un relevé de points (CSV, TXT, XYZ...)", this::openFile),
                        ribbonStack(
                                ribbonSmallBtn("💾 Enregistrer", "Enregistrer le projet (.tcg)", this::saveProject),
                                ribbonSmallBtn("📁 Ouvrir projet", "Ouvrir un projet .tcg existant", this::openProject)
                        ),
                        ribbonStack(
                                ribbonSmallBtn("🔄 Actualiser", "Rafraîchir l'affichage", this::redraw),
                                ribbonSmallBtn("⚙️ Paramètres", "Paramètres généraux du projet", () -> {
                                    if (showExportSettingsDialog("Paramètres du projet")) redraw();
                                })
                        )
                ),
                createRibbonGroup("Outils & Dessin",
                        tbSelect,
                        ribbonStack(tbPoint, tbMeasure),
                        ribbonStack(tbPan, tbBreak),
                        ribbonStack(tbAxis, tbParcel)
                ),
                createRibbonGroup("Navigation 2D/3D",
                        ribbonLargeBtn("⛶", "Tout voir", "Ajuster la vue à l'ensemble du levé", () -> { ensureModelTabActive(); zoomExtents(); }),
                        ribbonStack(
                                ribbonSmallBtn("➕ Zoom +", "Zoom avant", () -> { ensureModelTabActive(); zoom *= 1.2; redraw(); }),
                                ribbonSmallBtn("➖ Zoom -", "Zoom arrière", () -> { ensureModelTabActive(); zoom *= 0.8; redraw(); })
                        ),
                        ribbonStack(
                                btn3D,
                                ribbonSmallBtn("🗂️ Palette", "Afficher / masquer la palette latérale", () -> toggleSidebar(!mainSplitPane.getItems().contains(sidebarPane)))
                        )
                ),
                createRibbonGroup("Sortie & Système",
                        ribbonLargeBtn("🖨️", "Mises en page", "Basculer vers les feuilles de mise en page et impression", this::showLayoutAndPrintDialog),
                        ribbonStack(
                                ribbonSmallBtn("📄 Exporter PDF", "Exporter le plan en PDF", this::exportPdf),
                                ribbonSmallBtn("📐 Exporter DXF", "Exporter le plan en DXF", this::exportDxf)
                        ),
                        ribbonStack(
                                ribbonSmallBtn("🔄 Mise à jour", "Vérifier les mises à jour de l'application", this::checkForUpdates),
                                ribbonSmallBtn("❓ Guide", "Ouvrir le guide de l'utilisateur", this::showUserGuide)
                        )
                )
        ));

        // --- TAB 2 : TERRAIN & SURFACE ---
        ToggleButton tbBreakSurf = ribbonLargeToggle("⚡", "Ligne rupture", toolGroup, "Tracer une ligne de rupture sur le MNT", enterBreaklineMode);
        MenuButton styleMenuBtn = new MenuButton("🎨 Styles de dessin");
        styleMenuBtn.getStyleClass().add("tcg-ribbon-btn-small");
        for (DraftingStyle st : DraftingStyle.values()) {
            MenuItem mi = new MenuItem(st.getDisplayName());
            mi.setOnAction(e -> { applyDraftingStyle(st); ensureModelTabActive(); });
            styleMenuBtn.getItems().add(mi);
        }

        Tab surfaceRibbonTab = new Tab("Terrain & Surface", makeRibbonBody(
                createRibbonGroup("Modélisation MNT",
                        ribbonLargeBtn("🔺", "Reconstruire", "Reconstruire le MNT complet (TIN + ruptures + limites + trous)", () -> {
                            ensureModelTabActive();
                            if (points == null || points.size() < 3) {
                                showError("Reconstruction impossible", "Au moins 3 points sont nécessaires.");
                                return;
                            }
                            scheduleTerrainRecalculation(true, "MNT reconstruit (TIN + ruptures + limites + trous + éditions)");
                        }),
                        ribbonStack(
                                ribbonSmallBtn("🔄 Recalculer TIN", "Recalculer la triangulation Delaunay", () -> {
                                    ensureModelTabActive();
                                    if (points == null || points.size() < 3) {
                                        showError("Triangulation impossible", "Au moins 3 points sont nécessaires.");
                                        return;
                                    }
                                    scheduleTerrainRecalculation(true, "TIN recalculé");
                                }),
                                ribbonSmallBtn("〰️ Courbes niveau", "Régénérer les courbes de niveau", () -> { ensureModelTabActive(); refreshContours(); })
                        )
                ),
                createRibbonGroup("Contraintes & Édition",
                        tbBreakSurf,
                        ribbonStack(
                                ribbonSmallBtn("🧹 Effacer ruptures", "Supprimer toutes les lignes de rupture actives", () -> {
                                    breaklineDescriptions.clear();
                                    customBreaklines.clear();
                                    breaklineDraft.clear();
                                    updateDescriptionLinks();
            refreshExplorerTree();
                                    scheduleTerrainRecalculation(true, "Lignes de rupture effacées et TIN recalculé");
                                }),
                                ribbonSmallBtn("🚧 Effacer limites", "Supprimer la limite extérieure et les trous TIN", () -> {
                                    outerBoundary.clear();
                                    holePolygons.clear();
                                    scheduleTerrainRecalculation(true, "Limites et trous TIN effacés");
                                })
                        ),
                        ribbonStack(
                                ribbonSmallBtn("↩️ Réinit. TIN", "Rétablir triangles supprimés et arêtes inversées", () -> {
                                    deletedTriangleKeys.clear();
                                    swappedEdgeKeys.clear();
                                    scheduleTerrainRecalculation(true, "Éditions manuelles du TIN réinitialisées");
                                }),
                                styleMenuBtn
                        )
                ),
                createRibbonGroup("Contrôle Qualité",
                        ribbonLargeBtn("🔍", "Audit QA/QC", "Détecter doublons, altitudes aberrantes (outliers) et triangles plats", this::showQaAuditDialog)
                )
        ));

        // --- TAB 3 : CONCEPTION & ANALYSE ---
        ToggleButton tbAxisDesign = ribbonLargeToggle("📈", "Tracer un axe", toolGroup, "Tracer un axe avec chaînage PK", enterProfileMode);
        ToggleButton tbParcelDesign = ribbonLargeToggle("⬠", "Tracer parcelle", toolGroup, "Tracer une parcelle fermée", enterParcelMode);

        Tab designRibbonTab = new Tab("Conception & Analyse", makeRibbonBody(
                createRibbonGroup("Axes & Profils",
                        tbAxisDesign,
                        ribbonStack(
                                ribbonSmallBtn("📉 Profil en long...", "Générer et exporter le profil en long", () -> showProfileDialog(null, "Profil en long")),
                                ribbonSmallBtn("📊 Profils en travers...", "Calculer et exporter les profils en travers (PK)", () -> showCrossSectionsDialog(null))
                        )
                ),
                createRibbonGroup("Parcelles & Volumes",
                        tbParcelDesign,
                        ribbonStack(
                                ribbonSmallBtn("📐 Boucles & Surfaces", "Synthèse des surfaces et périmètres", this::showClosedLoopsSummaryDialog),
                                ribbonSmallBtn("⛰️ Cubatures & MNT...", "Statistiques terrain et volumes déblai/remblai", this::showEarthworkAndStatsDialog)
                        )
                ),
                createRibbonGroup("Comparaison Multi-MNT",
                        ribbonLargeBtn("⚖️", "Comparer 2 MNT", "Comparer Terrain Naturel vs Projet (déblais/remblais séparés)", this::showMntComparisonDialog)
                )
        ));

        // --- TAB 4 : IMPORT / EXPORT & SIG ---
        Tab ioRibbonTab = new Tab("Import / Export", makeRibbonBody(
                createRibbonGroup("CAO & Relevés",
                        ribbonLargeBtn("📥", "Importer CAO", "Importer points et polylignes depuis DXF ou LandXML", this::importCadOrLandXml),
                        ribbonStack(
                                ribbonSmallBtn("📐 Exporter DXF", "Exporter vers AutoCAD / CAO (R12)", this::exportDxf),
                                ribbonSmallBtn("📊 Exporter CSV", "Exporter la liste des points en CSV", this::exportPointsCsv)
                        )
                ),
                createRibbonGroup("Plans & SIG",
                        ribbonLargeBtn("📄", "Exporter PDF", "Exporter le plan topographique en PDF", this::exportPdf),
                        ribbonStack(
                                ribbonSmallBtn("🌍 Exporter GeoJSON", "Exporter vers QGIS (WGS84 RFC 7946)", this::exportGeoJson),
                                ribbonSmallBtn("🗺️ Exporter KML", "Exporter vers Google Earth", this::exportKml)
                        )
                )
        ));

        // --- TAB 5 : MISE EN PAGE (ONGLET CONTEXTUEL ACTIF SUR LES FEUILLES) ---
        ribbonSpaceModeBtn = ribbonLargeToggle("📄", "Vue Feuille", null, "Basculer entre Vue Feuille et Vue Terrain (ou double-clic dans le cadre)", () -> {
            LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
            PaperSpaceCanvas psc = cfg != null ? layoutPaperSpaces.get(cfg) : null;
            if (psc != null) {
                PaperSpaceCanvas.SpaceMode next = psc.getSpaceMode() == PaperSpaceCanvas.SpaceMode.PAPER
                        ? PaperSpaceCanvas.SpaceMode.MODEL_VIEWPORT
                        : PaperSpaceCanvas.SpaceMode.PAPER;
                psc.setSpaceMode(next);
            }
        });

        ribbonLockVpBtn = ribbonSmallToggle("🔓 Cadre libre", null, "Figer l'échelle et le cadrage du terrain sur cette feuille", () -> {
            if (isSyncingRibbon) return;
            LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
            if (cfg == null) return;
            boolean locked = ribbonLockVpBtn.isSelected();
            cfg.setViewportLocked(locked);
            PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
            if (psc != null) {
                if (locked && psc.getSpaceMode() == PaperSpaceCanvas.SpaceMode.MODEL_VIEWPORT) {
                    psc.setSpaceMode(PaperSpaceCanvas.SpaceMode.PAPER);
                } else {
                    psc.render();
                }
            }
            syncContextualLayoutRibbon();
        });

        ribbonScaleBox = new ComboBox<>();
        ribbonScaleBox.setEditable(true);
        ribbonScaleBox.setPrefWidth(80);
        ribbonScaleBox.getItems().addAll("100", "200", "250", "500", "1000", "2000", "2500");
        ribbonScaleBox.setValue("500");
        Runnable applyRibbonScale = () -> {
            if (isSyncingRibbon) return;
            LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
            if (cfg == null) return;
            String scTxt = ribbonScaleBox.getEditor().getText();
            if (scTxt == null || scTxt.isBlank()) scTxt = ribbonScaleBox.getValue();
            if (scTxt != null) {
                try {
                    double parsed = Double.parseDouble(scTxt.replace(",", ".").replaceAll("[^0-9.]", ""));
                    if (parsed >= 10.0) {
                        cfg.setScale(parsed);
                        PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
                        if (psc != null) psc.setSceneData(buildPaperSpaceSceneData());
                    }
                } catch (NumberFormatException ignored) {}
            }
        };
        ribbonScaleBox.setOnAction(e -> applyRibbonScale.run());
        ribbonScaleBox.getEditor().setOnAction(e -> applyRibbonScale.run());

        ribbonActiveSheetLbl = new Label("Feuille : Mise en page 1");
        ribbonActiveSheetLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #2c3e50; -fx-font-size: 11px;");
        HBox scaleRow = new HBox(4, new Label("Échelle 1:"), ribbonScaleBox);
        scaleRow.setAlignment(Pos.CENTER_LEFT);

        layoutRibbonTab = new Tab("Mise en page", makeRibbonBody(
                createRibbonGroup("Navigation Feuille",
                        ribbonSpaceModeBtn,
                        ribbonStack(
                                ribbonLockVpBtn,
                                ribbonSmallBtn("⛶ Ajuster feuille", "Ajuster toute la feuille à l'écran", () -> {
                                    LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
                                    PaperSpaceCanvas psc = cfg != null ? layoutPaperSpaces.get(cfg) : null;
                                    if (psc != null) psc.zoomToPaperExtents();
                                })
                        ),
                        ribbonStack(
                                ribbonSmallBtn("🎯 Ajuster terrain", "Centrer et ajuster le terrain dans le cadre", () -> {
                                    LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
                                    PaperSpaceCanvas psc = cfg != null ? layoutPaperSpaces.get(cfg) : null;
                                    if (psc != null) {
                                        psc.fitTerrainInViewport();
                                        syncContextualLayoutRibbon();
                                    }
                                }),
                                ribbonSmallBtn("📥 Vue Modèle", "Reprendre le cadrage de l'onglet Modèle", () -> {
                                    if (points == null || points.isEmpty() || canvas == null) return;
                                    LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
                                    PaperSpaceCanvas psc = cfg != null ? layoutPaperSpaces.get(cfg) : null;
                                    if (psc == null) return;
                                    double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
                                    double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
                                    double w = canvas.getWidth(), h = canvas.getHeight();
                                    double wxCenter = minX + (w / 2.0 - offsetX) / Math.max(1e-6, zoom);
                                    double wyCenter = minY + (h / 2.0 - offsetY) / Math.max(1e-6, zoom);
                                    psc.centerViewportOn(wxCenter, wyCenter);
                                })
                        )
                ),
                createRibbonGroup("Configuration & Feuilles",
                        ribbonLargeBtn("⚙️", "Gestionnaire", "Ouvrir le Gestionnaire de mise en page complet", () -> openPageSetupManager(getSelectedLayoutConfigOrFirst())),
                        ribbonStack(ribbonActiveSheetLbl, scaleRow),
                        ribbonStack(
                                ribbonSmallBtn("➕ Nouvelle feuille", "Ajouter une nouvelle feuille de mise en page", () -> {
                                    int nextIdx = layoutConfigs.size() + 1;
                                    LayoutSheetConfig base = getSelectedLayoutConfigOrFirst();
                                    Tab created = addLayoutTabInternal(new LayoutSheetConfig(
                                            "Mise en page " + nextIdx,
                                            base != null ? base.getPaperSize() : exportPaperSize,
                                            base == null || base.isLandscape(),
                                            base != null ? base.getScale() : exportScale,
                                            String.format("TOPO-%02d", nextIdx)), true);
                                    if (workspaceTabPane != null) workspaceTabPane.getSelectionModel().select(created);
                                }),
                                ribbonSmallBtn("📋 Dupliquer", "Dupliquer la feuille active", () -> {
                                    LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
                                    if (cfg == null) return;
                                    int nextIdx = layoutConfigs.size() + 1;
                                    Tab created = addLayoutTabInternal(cfg.copy(cfg.getName() + " (copie)", String.format("TOPO-%02d", nextIdx)), true);
                                    if (workspaceTabPane != null) workspaceTabPane.getSelectionModel().select(created);
                                })
                        )
                ),
                createRibbonGroup("Impression & PDF",
                        ribbonLargeBtn("📄", "Exporter PDF", "Exporter cette mise en page au format PDF", () -> {
                            LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
                            if (cfg != null) exportLayoutPdf(cfg);
                        }),
                        ribbonLargeBtn("🖨️", "Imprimer", "Imprimer directement cette feuille", () -> {
                            LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
                            PaperSpaceCanvas psc = cfg != null ? layoutPaperSpaces.get(cfg) : null;
                            if (psc != null) printLayoutCanvas(psc.getCanvas());
                        })
                )
        ));
        layoutRibbonTab.getStyleClass().add("tcg-ribbon-contextual");

        ribbon.getTabs().addAll(homeRibbonTab, surfaceRibbonTab, designRibbonTab, ioRibbonTab, layoutRibbonTab);

        // Selecting the contextual "Mise en page" ribbon tab automatically activates the Layout workspace tab
        ribbon.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (isSyncingRibbon) return;
            if (newTab == layoutRibbonTab) {
                showLayoutAndPrintDialog();
                syncContextualLayoutRibbon();
            }
        });

        return ribbon;
    }

    private void syncContextualLayoutRibbon() {
        if (ribbonScaleBox == null || ribbonLockVpBtn == null || ribbonSpaceModeBtn == null) return;
        LayoutSheetConfig cfg = getSelectedLayoutConfigOrFirst();
        if (cfg == null) return;
        PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
        isSyncingRibbon = true;
        try {
            if (ribbonActiveSheetLbl != null) {
                ribbonActiveSheetLbl.setText(cfg.getName() + " (" + cfg.getPaperSize() + ")");
            }
            String scStr = String.valueOf((int) Math.round(cfg.getScale()));
            ribbonScaleBox.setValue(scStr);
            ribbonScaleBox.getEditor().setText(scStr);
            ribbonLockVpBtn.setSelected(cfg.isViewportLocked());
            ribbonLockVpBtn.setText(cfg.isViewportLocked() ? "🔒 Cadre figé" : "🔓 Cadre libre");
            boolean isObj = psc != null && psc.getSpaceMode() == PaperSpaceCanvas.SpaceMode.MODEL_VIEWPORT;
            ribbonSpaceModeBtn.setSelected(isObj);
            ribbonSpaceModeBtn.setText(isObj ? "🗺️\nVue Terrain" : "📄\nVue Feuille");
        } finally {
            isSyncingRibbon = false;
        }
    }

    private String formatDMS(double decimalDegrees) {
        int d = (int) decimalDegrees;
        double minDouble = Math.abs(decimalDegrees - d) * 60;
        int m = (int) minDouble;
        double s = (minDouble - m) * 60;
        return String.format(java.util.Locale.US, "%d° %02d' %02.0f\"", d, m, s);
    }

    private GridPane createPropGrid() {
        GridPane grid = new GridPane();
        grid.getStyleClass().add("tcg-prop-grid");
        grid.setMaxWidth(Double.MAX_VALUE);

        javafx.scene.layout.ColumnConstraints colKey = new javafx.scene.layout.ColumnConstraints();
        colKey.setPercentWidth(43);
        colKey.setHgrow(Priority.SOMETIMES);

        javafx.scene.layout.ColumnConstraints colVal = new javafx.scene.layout.ColumnConstraints();
        colVal.setPercentWidth(57);
        colVal.setHgrow(Priority.ALWAYS);

        grid.getColumnConstraints().addAll(colKey, colVal);
        return grid;
    }

    private int addPropHeader(GridPane grid, int row, String title) {
        Label lbl = new Label(title);
        lbl.getStyleClass().add("tcg-prop-section");
        lbl.setMaxWidth(Double.MAX_VALUE);
        grid.add(lbl, 0, row, 2, 1);
        return row + 1;
    }

    private int addPropRow(GridPane grid, int row, String key, String value) {
        Label kLbl = new Label(key);
        kLbl.getStyleClass().add("tcg-prop-key");
        kLbl.setMaxWidth(Double.MAX_VALUE);
        kLbl.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        kLbl.setTooltip(new Tooltip(key));

        String safeVal = value != null ? value : "";
        Label vLbl = new Label(safeVal);
        vLbl.getStyleClass().add("tcg-prop-val");
        vLbl.setMaxWidth(Double.MAX_VALUE);
        vLbl.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        vLbl.setTooltip(new Tooltip(safeVal));

        grid.addRow(row, kLbl, vLbl);
        return row + 1;
    }

    private int addPropField(GridPane grid, int row, String key, String initialValue, java.util.function.Consumer<String> onCommit) {
        Label kLbl = new Label(key);
        kLbl.getStyleClass().add("tcg-prop-key");
        kLbl.setMaxWidth(Double.MAX_VALUE);
        kLbl.setMaxHeight(Double.MAX_VALUE);
        kLbl.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        kLbl.setTooltip(new Tooltip(key));

        String baseVal = initialValue != null ? initialValue : "";
        TextField tf = new TextField(baseVal);
        tf.getStyleClass().add("tcg-prop-input");
        tf.setMaxWidth(Double.MAX_VALUE);
        tf.setMinWidth(40);
        final String[] lastCommitted = {baseVal};
        Runnable commit = () -> {
            String cur = tf.getText() != null ? tf.getText().trim() : "";
            if (!cur.equals(lastCommitted[0])) {
                lastCommitted[0] = cur;
                onCommit.accept(cur);
            }
        };
        tf.setOnAction(e -> commit.run());
        tf.focusedProperty().addListener((o, was, isNow) -> {
            if (!isNow) commit.run();
        });

        grid.addRow(row, kLbl, tf);
        return row + 1;
    }

    private void updateEntityPanel() {
        if (entityInfoBox == null) return;
        entityInfoBox.getChildren().clear();

        GridPane grid = createPropGrid();
        int row = 0;

        if (selectedEntity == null) {
            row = addPropHeader(grid, row, "Résumé du modèle");
            row = addPropRow(grid, row, "Points", String.valueOf(points != null ? points.size() : 0));
            row = addPropRow(grid, row, "Triangles TIN", String.valueOf(triangles != null ? triangles.size() : 0));
            row = addPropRow(grid, row, "Courbes", String.valueOf(contours != null ? contours.size() : 0));
            row = addPropRow(grid, row, "Axes / Parcelles", axes.size() + " / " + parcels.size());
            entityInfoBox.getChildren().add(grid);

            Label hint = new Label("Cliquez sur un objet du plan pour modifier ses propriétés.");
            hint.setWrapText(true);
            hint.setStyle("-fx-text-fill: #64748b; -fx-font-size: 11px;");
            entityInfoBox.getChildren().add(hint);
            return;
        }

        if (selectedEntity instanceof Point p) {
            row = addPropHeader(grid, row, "Point Topographique");
            row = addPropField(grid, row, "ID", p.getId(), val -> {
                pushUndoSnapshot();
                p.setId(val);
                refreshAfterEdit();
            });
            row = addPropField(grid, row, "Groupe / Code", p.getDescription(), val -> {
                pushUndoSnapshot();
                p.setDescription(val);
                refreshAfterEdit();
            });

            row = addPropHeader(grid, row, "Géométrie");
            row = addPropField(grid, row, "X (m)", String.format(java.util.Locale.US, "%.3f", p.getX()), val -> {
                try {
                    double nx = parseFrenchDouble(val);
                    pushUndoSnapshot();
                    p.setX(nx);
                    refreshAfterEdit();
                } catch (Exception ex) {
                    if (statusLabel != null) statusLabel.setText("Valeur X invalide : " + val);
                }
            });
            row = addPropField(grid, row, "Y (m)", String.format(java.util.Locale.US, "%.3f", p.getY()), val -> {
                try {
                    double ny = parseFrenchDouble(val);
                    pushUndoSnapshot();
                    p.setY(ny);
                    refreshAfterEdit();
                } catch (Exception ex) {
                    if (statusLabel != null) statusLabel.setText("Valeur Y invalide : " + val);
                }
            });
            row = addPropField(grid, row, "Z Altitude (m)", String.format(java.util.Locale.US, "%.4f", p.getZ()), val -> {
                try {
                    double nz = parseFrenchDouble(val);
                    pushUndoSnapshot();
                    p.setZ(nz);
                    refreshAfterEdit();
                } catch (Exception ex) {
                    if (statusLabel != null) statusLabel.setText("Valeur Z invalide : " + val);
                }
            });

            entityInfoBox.getChildren().add(grid);

            Button btnDelPt = new Button("🗑️ Supprimer le point");
            btnDelPt.setMaxWidth(Double.MAX_VALUE);
            btnDelPt.setOnAction(ev -> {
                if (points != null) {
                    pushUndoSnapshot();
                    points.remove(p);
                    selectEntity(null);
                    refreshAfterEdit();
                }
            });
            entityInfoBox.getChildren().add(btnDelPt);
        } else if (selectedEntity instanceof AlignmentAxis axis) {
            List<ProfileService.ChainageMark> marks = ProfileService.computeChainage(axis);
            row = addPropHeader(grid, row, "Axe d'Alignement");
            row = addPropField(grid, row, "Nom", axis.getName(), val -> {
                if (!val.isBlank()) {
                    axis.setName(val);
                    redraw();
                }
            });
            row = addPropField(grid, row, "Pas PK (m)", String.format(java.util.Locale.US, "%.1f", axis.getChainageIntervalM()), val -> {
                try {
                    double iv = parseFrenchDouble(val);
                    if (iv > 0.5) {
                        axis.setChainageIntervalM(iv);
                        redraw();
                    }
                } catch (Exception ignored) {}
            });
            row = addPropHeader(grid, row, "Géométrie");
            row = addPropRow(grid, row, "Sommets", String.valueOf(axis.getVertices().size()));
            row = addPropRow(grid, row, "Longueur 2D", String.format(java.util.Locale.US, "%.2f m", axis.getTotalLength2D()));
            row = addPropRow(grid, row, "Chaînage", "PK 0 -> " + ProfileService.formatPK(axis.getTotalLength2D()) + " (" + marks.size() + ")");
            entityInfoBox.getChildren().add(grid);

            Button btnOpenProfile = new Button("📈 Profil en long");
            btnOpenProfile.setOnAction(ev -> showProfileDialog(axis.getVertices(), "Axe : " + axis.getName()));
            Button btnOpenCross = new Button("📊 Travers");
            btnOpenCross.setOnAction(ev -> showCrossSectionsDialog(axis));
            Button btnDelAxis = new Button("🗑️");
            btnDelAxis.setTooltip(new Tooltip("Supprimer cet axe"));
            btnDelAxis.setOnAction(ev -> {
                axes.remove(axis);
                selectEntity(null);
                redraw();
            });
            HBox actions = new HBox(6, btnOpenProfile, btnOpenCross, btnDelAxis);
            entityInfoBox.getChildren().add(actions);
        } else if (selectedEntity instanceof Parcel parcel) {
            TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
            row = addPropHeader(grid, row, "Parcelle Topographique");
            row = addPropField(grid, row, "Nom", parcel.getName(), val -> {
                if (!val.isBlank()) {
                    parcel.setName(val);
                    redraw();
                }
            });
            row = addPropRow(grid, row, "Sommets", String.valueOf(parcel.getVertices().size()));
            row = addPropHeader(grid, row, "Mesures");
            row = addPropRow(grid, row, "Surface 2D", String.format(java.util.Locale.US, "%.2f m² (%.4f ha)", pm.area2DM2(), pm.area2DM2() / 10000.0));
            row = addPropRow(grid, row, "Périmètre 2D", String.format(java.util.Locale.US, "%.2f m", pm.perimeter2DM()));
            row = addPropRow(grid, row, "Périmètre 3D", String.format(java.util.Locale.US, "%.2f m", pm.perimeter3DM()));
            entityInfoBox.getChildren().add(grid);

            Button btnAsBoundary = new Button("🚧 Limite TIN");
            btnAsBoundary.setTooltip(new Tooltip("Découper le TIN selon cette parcelle"));
            btnAsBoundary.setOnAction(ev -> {
                outerBoundary.clear();
                outerBoundary.addAll(parcel.getVertices());
                scheduleTerrainRecalculation(true, "Limite extérieure TIN définie : " + parcel.getName());
            });
            Button btnAsHole = new Button("🕳️ Trou");
            btnAsHole.setTooltip(new Tooltip("Exclure cette parcelle du MNT"));
            btnAsHole.setOnAction(ev -> {
                holePolygons.add(new ArrayList<>(parcel.getVertices()));
                scheduleTerrainRecalculation(true, "Trou d'exclusion TIN ajouté : " + parcel.getName());
            });
            Button btnDelParcel = new Button("🗑️");
            btnDelParcel.setTooltip(new Tooltip("Supprimer cette parcelle"));
            btnDelParcel.setOnAction(ev -> {
                parcels.remove(parcel);
                selectEntity(null);
                redraw();
            });
            entityInfoBox.getChildren().add(new HBox(6, btnAsBoundary, btnAsHole, btnDelParcel));
        } else if (selectedEntity instanceof Triangle t) {
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            double zAvg = (p1.getZ() + p2.getZ() + p3.getZ()) / 3.0;
            double area2D = Math.abs((p1.getX() * (p2.getY() - p3.getY()) + p2.getX() * (p3.getY() - p1.getY()) + p3.getX() * (p1.getY() - p2.getY())) / 2.0);
            double v1x = p2.getX() - p1.getX(), v1y = p2.getY() - p1.getY(), v1z = p2.getZ() - p1.getZ();
            double v2x = p3.getX() - p1.getX(), v2y = p3.getY() - p1.getY(), v2z = p3.getZ() - p1.getZ();
            double nx = v1y * v2z - v1z * v2y;
            double ny = v1z * v2x - v1x * v2z;
            double nz = v1x * v2y - v1y * v2x;
            double area3D = Math.sqrt(nx * nx + ny * ny + nz * nz) / 2.0;
            double pente = (nz != 0) ? (Math.sqrt(nx * nx + ny * ny) / Math.abs(nz)) * 100 : 0;
            double aspect = (Math.toDegrees(Math.atan2(-nx, -ny)) + 360) % 360;

            row = addPropHeader(grid, row, "Triangle TIN");
            row = addPropRow(grid, row, "Sommets", p1.getId() + ", " + p2.getId() + ", " + p3.getId());
            row = addPropRow(grid, row, "Z Moyen", String.format(java.util.Locale.US, "%.4f m", zAvg));
            row = addPropRow(grid, row, "Surface 2D", String.format(java.util.Locale.US, "%.2f m²", area2D));
            row = addPropRow(grid, row, "Surface 3D", String.format(java.util.Locale.US, "%.2f m²", area3D));
            row = addPropRow(grid, row, "Pente", String.format(java.util.Locale.US, "%.1f %%", pente));
            row = addPropRow(grid, row, "Exposition", formatDMS(aspect));
            entityInfoBox.getChildren().add(grid);

            Button btnDeleteTriangle = new Button("🗑️ Exclure ce triangle du TIN");
            btnDeleteTriangle.setMaxWidth(Double.MAX_VALUE);
            btnDeleteTriangle.setOnAction(ev -> {
                deletedTriangleKeys.add(SurfaceModelingService.triangleKey(t));
                selectEntity(null);
                scheduleTerrainRecalculation(true, "Triangle supprimé de la surface TIN");
            });
            entityInfoBox.getChildren().add(btnDeleteTriangle);
        } else if (selectedEntity instanceof ContourSegment s) {
            double len = Math.hypot(s.getX2() - s.getX1(), s.getY2() - s.getY1());
            double azimut = (Math.toDegrees(Math.atan2(s.getX2() - s.getX1(), s.getY2() - s.getY1())) + 360) % 360;
            if (azimut >= 180) azimut -= 180;

            row = addPropHeader(grid, row, "Courbe de niveau");
            row = addPropRow(grid, row, "Altitude (Z)", String.format(java.util.Locale.US, "%.3f m", s.getZ()));
            row = addPropRow(grid, row, "Nature", s.isMajor() ? "Maîtresse" : "Normale");
            row = addPropRow(grid, row, "Longueur", String.format(java.util.Locale.US, "%.2f m", len));
            row = addPropRow(grid, row, "Orientation", formatDMS(azimut));
            entityInfoBox.getChildren().add(grid);
        } else if (selectedEntity instanceof TinEdge e) {
            double dx = e.p2().getX() - e.p1().getX();
            double dy = e.p2().getY() - e.p1().getY();
            double dz = e.p2().getZ() - e.p1().getZ();
            double len2D = Math.hypot(dx, dy);
            double pente = (len2D != 0) ? (Math.abs(dz) / len2D) * 100 : 0;
            double dist3D = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double azimut = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;

            row = addPropHeader(grid, row, "Arête TIN");
            row = addPropRow(grid, row, "Points", e.p1().getId() + " ↔ " + e.p2().getId());
            row = addPropRow(grid, row, "Distance 2D", String.format(java.util.Locale.US, "%.2f m", len2D));
            row = addPropRow(grid, row, "Distance 3D", String.format(java.util.Locale.US, "%.2f m", dist3D));
            row = addPropRow(grid, row, "Pente / ΔZ", String.format(java.util.Locale.US, "%.1f%% (%.3f m)", pente, Math.abs(dz)));
            row = addPropRow(grid, row, "Azimut", formatDMS(azimut));
            entityInfoBox.getChildren().add(grid);

            Button btnSwapEdge = new Button("🔀 Inverser l'arête (Swap)");
            btnSwapEdge.setMaxWidth(Double.MAX_VALUE);
            btnSwapEdge.setOnAction(ev -> {
                String eKey = SurfaceModelingService.edgeKey(e.p1(), e.p2());
                List<Triangle> probe = triangles != null ? new ArrayList<>(triangles) : new ArrayList<>();
                if (!SurfaceModelingService.applyEdgeSwap(probe, eKey)) {
                    if (statusLabel != null) statusLabel.setText("Arête non inversible (bordure ou quadrilatère non convexe).");
                    return;
                }
                swappedEdgeKeys.add(eKey);
                selectEntity(null);
                scheduleTerrainRecalculation(true, "Arête TIN inversée et courbes recalculées");
            });
            entityInfoBox.getChildren().add(btnSwapEdge);
        } else if (selectedEntity instanceof ContourNode n) {
            row = addPropHeader(grid, row, "Nœud d'Interpolation");
            row = addPropRow(grid, row, "Altitude (Z)", String.format(java.util.Locale.US, "%.4f m", n.z()));
            row = addPropRow(grid, row, "Coord X", String.format(java.util.Locale.US, "%.3f m", n.x()));
            row = addPropRow(grid, row, "Coord Y", String.format(java.util.Locale.US, "%.3f m", n.y()));
            if (n.edgeP1() != null && n.edgeP2() != null) {
                Point lowest = n.edgeP1().getZ() < n.edgeP2().getZ() ? n.edgeP1() : n.edgeP2();
                Point highest = lowest == n.edgeP1() ? n.edgeP2() : n.edgeP1();
                double dLow = Math.hypot(n.x() - lowest.getX(), n.y() - lowest.getY());
                double dHigh = Math.hypot(n.x() - highest.getX(), n.y() - highest.getY());
                row = addPropRow(grid, row, "Arête", n.edgeP1().getId() + " ↔ " + n.edgeP2().getId());
                row = addPropRow(grid, row, "Dist. bas (" + lowest.getId() + ")", String.format(java.util.Locale.US, "%.2f m", dLow));
                row = addPropRow(grid, row, "Dist. haut (" + highest.getId() + ")", String.format(java.util.Locale.US, "%.2f m", dHigh));
                row = addPropRow(grid, row, "Position", String.format(java.util.Locale.US, "%.1f %%", (dLow / Math.max(1e-6, dLow + dHigh)) * 100.0));
            }
            entityInfoBox.getChildren().add(grid);
        } else if (selectedEntity instanceof MeasurementResult res) {
            double dx = res.end().x() - res.start().x();
            double dy = res.end().y() - res.start().y();
            double dz = res.end().z() - res.start().z();
            double dist2D = Math.hypot(dx, dy);
            double dist3D = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double pente = (dist2D != 0) ? (Math.abs(dz) / dist2D) * 100 : 0;
            double azimut = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;

            row = addPropHeader(grid, row, "Mesure Topographique");
            row = addPropRow(grid, row, "Distance 2D", String.format(java.util.Locale.US, "%.3f m", dist2D));
            row = addPropRow(grid, row, "Distance 3D", String.format(java.util.Locale.US, "%.3f m", dist3D));
            row = addPropRow(grid, row, "Dénivelé (ΔZ)", String.format(java.util.Locale.US, "%.3f m", Math.abs(dz)));
            row = addPropRow(grid, row, "Pente / Azimut", String.format(java.util.Locale.US, "%.2f%% • %s", pente, formatDMS(azimut)));
            entityInfoBox.getChildren().add(grid);

            Button btnPinDim = new Button("📐 Fixer comme cotation");
            btnPinDim.setMaxWidth(Double.MAX_VALUE);
            btnPinDim.setOnAction(ev -> {
                DimensionAnnotation dim = new DimensionAnnotation(
                        "C" + (dimensions.size() + 1),
                        res.start().x(), res.start().y(), res.start().z(),
                        res.end().x(), res.end().y(), res.end().z()
                );
                dimensions.add(dim);
                selectEntity(dim);
                redraw();
                if (statusLabel != null) statusLabel.setText("Cotation enregistrée : " + dim.getFormattedText());
            });
            entityInfoBox.getChildren().add(btnPinDim);
        } else if (selectedEntity instanceof DimensionAnnotation dim) {
            row = addPropHeader(grid, row, "Cotation");
            row = addPropField(grid, row, "Libellé", dim.getLabel(), val -> {
                dim.setLabel(val);
                redraw();
            });
            row = addPropRow(grid, row, "Distance 2D", String.format(java.util.Locale.US, "%.3f m", dim.getDistance2D()));
            row = addPropRow(grid, row, "Distance 3D", String.format(java.util.Locale.US, "%.3f m", dim.getDistance3D()));
            row = addPropRow(grid, row, "ΔZ / Pente", String.format(java.util.Locale.US, "%+.3f m (%.1f%%)", dim.getDeltaZ(), dim.getSlopePercent()));
            entityInfoBox.getChildren().add(grid);

            Button btnDelDim = new Button("🗑️ Supprimer la cotation");
            btnDelDim.setMaxWidth(Double.MAX_VALUE);
            btnDelDim.setOnAction(ev -> {
                dimensions.remove(dim);
                selectEntity(null);
                redraw();
            });
            entityInfoBox.getChildren().add(btnDelDim);
        }
    }

    private void selectEntity(Object entity) {
        if (selectedEntity == entity) return;
        selectedEntity = entity;
        updateEntityPanel();
        
        // Sync with point table if it's a point
        if (projectExplorerPane != null) projectExplorerPane.setSuppressingPointSelection(true);
        try {
            if (entity instanceof Point pt) {
                if (pointTable != null) {
                    pointTable.getSelectionModel().select(pt);
                    pointTable.scrollTo(pt);
                }
            } else {
                if (pointTable != null) {
                    pointTable.getSelectionModel().clearSelection();
                }
            }
        } finally {
            if (projectExplorerPane != null) projectExplorerPane.setSuppressingPointSelection(false);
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
        btnPin.setTooltip(new Tooltip("Réinitialiser la largeur de la palette"));
        btnPin.setStyle("-fx-background-color: transparent; -fx-padding: 2; -fx-font-size: 10px; -fx-border-color: #999; -fx-border-radius: 2; -fx-cursor: hand;");
        btnPin.setOnAction(e -> {
            if (mainSplitPane != null) {
                mainSplitPane.setDividerPositions(0.75);
            }
        });
        Button btnCloseHeader = new Button("✖");
        btnCloseHeader.setTooltip(new Tooltip("Masquer la palette (Affichage > Afficher la Palette)"));
        btnCloseHeader.setStyle("-fx-background-color: transparent; -fx-padding: 2; -fx-font-size: 10px; -fx-border-color: #999; -fx-border-radius: 2; -fx-cursor: hand;");
        btnCloseHeader.setOnAction(e -> toggleSidebar(false));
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
        eqLabel = new Label("Équidistance: 0.25m");
        eqSlider = new Slider(0.05, 2.0, 0.25);
        eqSlider.setShowTickMarks(true);
        eqSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            equidistance = Math.round(newVal.doubleValue() * 20.0) / 20.0; // Round to 0.05
            eqLabel.setText("Équidistance: " + equidistance + "m");
            if (!isSyncingControls) {
                refreshContours();
            }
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
        altCb = new CheckBox("Afficher Altitudes");
        altCb.setSelected(showAltitudes);
        altCb.selectedProperty().addListener((obs, old, val) -> { showAltitudes = val; if (!isSyncingControls) redraw(); });

        descCb = new CheckBox("Afficher Descriptions");
        descCb.setSelected(showDescriptions);
        descCb.selectedProperty().addListener((obs, old, val) -> { showDescriptions = val; if (!isSyncingControls) redraw(); });

        idCb = new CheckBox("Afficher IDs");
        idCb.setSelected(showPointIds);
        idCb.selectedProperty().addListener((obs, old, val) -> { showPointIds = val; if (!isSyncingControls) redraw(); });
        
        majorCurvesCb = new CheckBox("Afficher Courbes Maîtresses");
        majorCurvesCb.setSelected(showMajorContours);
        majorCurvesCb.selectedProperty().addListener((obs, old, val) -> { showMajorContours = val; if (!isSyncingControls) redraw(); });

        minorCurvesCb = new CheckBox("Afficher Courbes Secondaires");
        minorCurvesCb.setSelected(showMinorContours);
        minorCurvesCb.selectedProperty().addListener((obs, old, val) -> { showMinorContours = val; if (!isSyncingControls) redraw(); });
        
        majorLabelsCb = new CheckBox("Étiquettes Courbes Maîtresses");
        majorLabelsCb.setSelected(showMajorContourLabels);
        majorLabelsCb.selectedProperty().addListener((obs, old, val) -> { showMajorContourLabels = val; if (!isSyncingControls) redraw(); });
        
        minorLabelsCb = new CheckBox("Étiquettes Courbes Secondaires");
        minorLabelsCb.setSelected(showMinorContourLabels);
        minorLabelsCb.selectedProperty().addListener((obs, old, val) -> { showMinorContourLabels = val; if (!isSyncingControls) redraw(); });
        
        interpolationCotesCb = new CheckBox("Coter les points d'interpolation");
        interpolationCotesCb.setSelected(showInterpolationCotes);
        interpolationCotesCb.selectedProperty().addListener((obs, old, val) -> { showInterpolationCotes = val; if (!isSyncingControls) redraw(); });

        blocksCb = new CheckBox("Afficher Blocs Topographiques");
        blocksCb.setSelected(showBlocks);
        blocksCb.selectedProperty().addListener((obs, old, val) -> { showBlocks = val; if (!isSyncingControls) redraw(); });

        dimensionsCb = new CheckBox("Afficher Cotations CAO");
        dimensionsCb.setSelected(showDimensions);
        dimensionsCb.selectedProperty().addListener((obs, old, val) -> { showDimensions = val; if (!isSyncingControls) redraw(); });

        styleBox = new ComboBox<>();
        styleBox.getItems().addAll(DraftingStyle.values());
        styleBox.setValue(currentDraftingStyle);
        styleBox.setMaxWidth(Double.MAX_VALUE);
        styleBox.setOnAction(e -> {
            if (!isSyncingControls && styleBox.getValue() != null) {
                applyDraftingStyle(styleBox.getValue());
            }
        });
        
        displayControls.getChildren().addAll(altCb, descCb, idCb, majorCurvesCb, minorCurvesCb, majorLabelsCb, minorLabelsCb, interpolationCotesCb, blocksCb, dimensionsCb, new Label("📐 Style de Dessin:"), styleBox);

        smoothCb = new CheckBox("Lissage des lignes (Spline)");
        smoothCb.setSelected(useSmoothing);
        smoothCb.selectedProperty().addListener((obs, old, val) -> {
            useSmoothing = val;
            if (!isSyncingControls) redraw();
        });

        TextField searchFilter = new TextField();
        searchFilter.setPromptText("Filtrer les codes...");
        searchFilter.textProperty().addListener((obs, old, val) -> filterLinks(val));

        ScrollPane linksScroll = new ScrollPane(linksContainer);
        linksScroll.setFitToWidth(true);
        linksScroll.setPrefHeight(250);
        linksScroll.setStyle("-fx-background-color: #fafafa; -fx-background-radius: 5;");

        mode3DCb = new CheckBox("🌐 MODE 3D PERSPECTIVE");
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
        if (btn3D != null) {
            btn3D.selectedProperty().bindBidirectional(mode3DCb.selectedProperty());
        }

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

        // Explorateur de projet hiérarchique + Grille d'édition dynamique (style Arborescence + Tableau)
        projectExplorerPane = new ProjectExplorerPane(createExplorerHost());
        pointTable = projectExplorerPane.getPointTable();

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
        paletteBox = new ComboBox<>();
        paletteBox.getItems().addAll("Terrain", "Heatmap", "Gris Technique", "Pentes (%)", "Écarts ΔZ (TN/Projet)");
        paletteBox.setValue("Terrain");
        paletteBox.setMaxWidth(Double.MAX_VALUE);
        paletteBox.setOnAction(e -> { shadingPalette = paletteBox.getValue(); if (!isSyncingControls) redraw(); });

        opacitySlider = new Slider(0, 1, 0.7);
        opacitySlider.valueProperty().addListener((obs, old, val) -> { shadingOpacity = val.doubleValue(); if (!isSyncingControls) redraw(); });

        shadingCb = new CheckBox("Activer Ombrage (Z)");
        shadingCb.setSelected(true);
        shadingCb.selectedProperty().addListener((obs, old, val) -> { showShading = val; if (!isSyncingControls) redraw(); });

        gridCb = new CheckBox("Afficher la Grille");
        gridCb.setSelected(true);
        gridCb.selectedProperty().addListener((obs, old, val) -> { showGrid = val; if (!isSyncingControls) redraw(); });

        tinOpacitySlider = new Slider(0, 1, 0.3);
        tinOpacitySlider.valueProperty().addListener((obs, old, val) -> { tinLineOpacity = val.doubleValue(); if (!isSyncingControls) redraw(); });

        colorSettings.getChildren().addAll(
            new Label("🎨 Palette:"), paletteBox, 
            new Label("🕯️ Opacité Surface TIN:"), opacitySlider, 
            new Label("✏️ Opacité Lignes TIN:"), tinOpacitySlider,
            shadingCb, gridCb
        );

        maxEdgeField = new TextField("0");
        maxEdgeField.setPrefWidth(70);
        maxEdgeField.setPromptText("0 = tout");
        Button btnApplyMaxEdge = new Button("✂️ Filtrer");
        btnApplyMaxEdge.setOnAction(e -> {
            try {
                double val = parseFrenchDouble(maxEdgeField.getText());
                if (val < 0) {
                    statusLabel.setText("Longueur max d'arête invalide (< 0).");
                    return;
                }
                maxTinEdgeLength = val;
                scheduleTerrainRecalculation(true, val > 0
                        ? String.format(java.util.Locale.US, "Détourage TIN appliqué (arête max = %.1f m)", val)
                        : "Détourage TIN désactivé (tous triangles)");
            } catch (Exception ex) {
                statusLabel.setText("Valeur détourage invalide : " + maxEdgeField.getText());
            }
        });
        HBox maxEdgeBox = new HBox(8, maxEdgeField, btnApplyMaxEdge);
        maxEdgeBox.setAlignment(Pos.CENTER_LEFT);

        VBox section1 = new VBox(10, displayControls, mode3DCb, controls3D, new Separator(), colorSettings, new Separator(), eqLabel, eqSlider, new Label("✂️ Détourage TIN (arête max m, 0=tout):"), maxEdgeBox);
        TitledPane paneDisplay = new TitledPane("Affichage & Vue", section1);
        
        VBox section2 = new VBox(10, smoothCb, searchFilter, linksScroll);
        TitledPane paneLinks = new TitledPane("Liaisons & Filtres", section2);

        TitledPane paneExplorer = new TitledPane("Explorateur & Édition", projectExplorerPane);
        paneExplorer.setExpanded(true);

        // --- SECTION GÉORÉFÉRENCEMENT (Expert) ---
        VBox geoBox = new VBox(10);
        CheckBox mapCb = new CheckBox("Activer Fond de Carte (OSM)");
        mapCb.selectedProperty().addListener((obs, old, val) -> { showMap = val; redraw(); });

        latField = new TextField(String.valueOf(originLat));
        lonField = new TextField(String.valueOf(originLon));
        northSlider = new Slider(-180, 180, 0);
        
        latField.setPromptText("Latitude...");
        lonField.setPromptText("Longitude...");
        
        Button btnApplyGeo = new Button("📍 Caler le Projet");
        btnApplyGeo.setMaxWidth(Double.MAX_VALUE);
        btnApplyGeo.setOnAction(e -> {
            try {
                originLat = parseFrenchDouble(latField.getText());
                originLon = parseFrenchDouble(lonField.getText());
                northRotation = northSlider.getValue();
                redraw();
                if (statusLabel != null) {
                    statusLabel.setText("Calage géoréférencé appliqué.");
                }
            } catch (Exception ex) {
                statusLabel.setText("Erreur coordonnées (format numérique invalide)");
            }
        });

        geoBox.getChildren().addAll(mapCb, new Label("Lat Origin (0,0):"), latField, 
                                   new Label("Lon Origin (0,0):"), lonField, 
                                   new Label("🧭 Rotation Nord (°)"), northSlider, btnApplyGeo);
        TitledPane paneGeo = new TitledPane("Géoréférencement", geoBox);
        paneGeo.setExpanded(false);

        Button btnEarthwork = new Button("📊 CUBATURES / STATS MNT");
        btnEarthwork.setMaxWidth(Double.MAX_VALUE);
        btnEarthwork.setStyle("-fx-background-color: #16a085; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 5; -fx-cursor: hand;");
        btnEarthwork.setOnAction(e -> showEarthworkAndStatsDialog());

        Button btnProfileSidebar = new Button("📈 PROFIL EN LONG");
        btnProfileSidebar.setMaxWidth(Double.MAX_VALUE);
        btnProfileSidebar.setStyle("-fx-background-color: #7c3aed; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 5; -fx-cursor: hand;");
        btnProfileSidebar.setOnAction(e -> showProfileDialog(null, "Profil en long"));

        VBox section4 = new VBox(10, measureBtn, btnEarthwork, btnProfileSidebar, new Separator(), btnPdf, btnDxf, btnInter);
        TitledPane paneExport = new TitledPane("Outils & Export", section4);

        accordionContainer.getChildren().addAll(
            stylePane(paneEntityInfo),
            stylePane(paneExplorer),
            stylePane(paneDisplay),
            stylePane(paneLinks),
            stylePane(paneGeo),
            stylePane(paneExport)
        );

        refreshExplorerTree();
        VBox.setVgrow(scrollPane, Priority.ALWAYS);
        sidebar.getChildren().addAll(paletteHeader, scrollPane);
        return sidebar;
    }

    private void refreshExplorerTree() {
        if (projectExplorerPane != null) {
            projectExplorerPane.refresh();
        }
    }

    private ProjectExplorerPane.Host createExplorerHost() {
        return new ProjectExplorerPane.Host() {
            @Override
            public ProjectExplorerPane.Snapshot snapshot() {
                return new ProjectExplorerPane.Snapshot(
                        projectTitle, points, groupedPoints, breaklineDescriptions, closedLoops,
                        triangles, contours, customBreaklines, outerBoundary, holePolygons,
                        axes, parcels, dimensions, layoutConfigs, equidistance, maxTinEdgeLength
                );
            }

            @Override
            public void onSelectEntity(Object entity) {
                selectEntity(entity);
            }

            @Override
            public void onCenterOnPoint(Point val) {
                if (val == null || points == null || canvas == null) return;
                double minX = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getX).min().orElse(0) : spatialIndex.getMinX();
                double minY = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getY).min().orElse(0) : spatialIndex.getMinY();
                offsetX = -((val.getX() - minX) * zoom) + (canvas.getWidth() / 2.0);
                offsetY = -((val.getY() - minY) * zoom) + (canvas.getHeight() / 2.0);
                redraw();
            }

            @Override
            public void onCommitPointField(Point pt, String fieldName, String newValue) {
                if (pt == null || newValue == null) return;
                try {
                    pushUndoSnapshot();
                    switch (fieldName) {
                        case "ID" -> pt.setId(newValue.trim());
                        case "X" -> pt.setX(parseFrenchDouble(newValue));
                        case "Y" -> pt.setY(parseFrenchDouble(newValue));
                        case "Z" -> pt.setZ(parseFrenchDouble(newValue));
                        case "DESC" -> pt.setDescription(newValue.trim());
                        default -> {}
                    }
                    refreshAfterEdit("Point " + pt.getId() + " mis à jour.");
                } catch (Exception ex) {
                    if (statusLabel != null) statusLabel.setText("Valeur invalide : " + newValue);
                    refreshExplorerTree();
                }
            }

            @Override
            public void onDeletePoints(List<Point> toDelete) {
                if (toDelete == null || toDelete.isEmpty() || points == null) return;
                pushUndoSnapshot();
                if (selectedEntity instanceof Point selPt && toDelete.contains(selPt)) {
                    selectEntity(null);
                }
                points.removeAll(toDelete);
                refreshAfterEdit("Point(s) supprimé(s) : " + toDelete.size());
            }

            @Override
            public void onAssignGroup(List<Point> targets, String groupName) {
                if (targets == null || targets.isEmpty() || groupName == null || groupName.isBlank()) {
                    if (statusLabel != null) statusLabel.setText("Aucun point cible pour affecter le groupe.");
                    return;
                }
                pushUndoSnapshot();
                for (Point pt : targets) {
                    pt.setDescription(groupName.trim());
                }
                refreshAfterEdit("Groupe '" + groupName + "' affecté à " + targets.size() + " point(s).");
            }

            @Override
            public void onDeleteAxis(AlignmentAxis axis) {
                axes.remove(axis);
                if (axis.equals(selectedEntity)) selectEntity(null);
                redraw();
                refreshExplorerTree();
            }

            @Override
            public void onOpenAxisProfile(AlignmentAxis axis) {
                showProfileDialog(axis.getVertices(), "Axe : " + axis.getName());
            }

            @Override
            public void onOpenAxisCrossSections(AlignmentAxis axis) {
                showCrossSectionsDialog(axis);
            }

            @Override
            public void onDeleteParcel(Parcel parcel) {
                parcels.remove(parcel);
                if (parcel.equals(selectedEntity)) selectEntity(null);
                redraw();
                refreshExplorerTree();
            }

            @Override
            public void onDeleteDimension(DimensionAnnotation dim) {
                dimensions.remove(dim);
                if (dim.equals(selectedEntity)) selectEntity(null);
                redraw();
                refreshExplorerTree();
            }

            @Override
            public void onActivateLayout(LayoutSheetConfig cfg) {
                Tab t = layoutConfigTabs.get(cfg);
                if (t != null && workspaceTabPane != null) {
                    workspaceTabPane.getSelectionModel().select(t);
                }
            }

            @Override
            public void onOpenPageSetup(LayoutSheetConfig cfg) {
                openPageSetupManager(cfg != null ? cfg : getSelectedLayoutConfigOrFirst());
            }

            @Override
            public void onRebuildSurface() {
                if (points == null || points.size() < 3) {
                    showError("Reconstruction impossible", "Au moins 3 points sont nécessaires.");
                    return;
                }
                scheduleTerrainRecalculation(true, "MNT reconstruit");
            }

            @Override
            public void onRedrawOnly() {
                redraw();
            }

            @Override
            public void setStatus(String message) {
                if (statusLabel != null) statusLabel.setText(message);
            }
        };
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
        
        busyIndicator = new ProgressIndicator();
        busyIndicator.setPrefSize(16, 16);
        busyIndicator.setMaxSize(16, 16);
        busyIndicator.setVisible(false);
        busyIndicator.setManaged(false);

        statusLabel = new Label("✨ SYSTÈME PRÊT");
        statusLabel.setStyle("-fx-text-fill: #38bdf8; -fx-font-weight: bold; -fx-font-family: 'Monospaced';");
        
        statusBar.getChildren().addAll(busyIndicator, statusLabel);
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

            if (isAddPointMode) {
                double minX = (points != null && !points.isEmpty())
                        ? (spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getX).min().orElse(0) : spatialIndex.getMinX())
                        : 0.0;
                double minY = (points != null && !points.isEmpty())
                        ? (spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getY).min().orElse(0) : spatialIndex.getMinY())
                        : 0.0;
                double worldX = (event.getX() - offsetX) / zoom + minX;
                double worldY = (canvas.getHeight() - event.getY() - offsetY) / zoom + minY;
                double zInterp = interpolateZ(worldX, worldY);
                if (Double.isNaN(zInterp)) {
                    zInterp = (points != null && !points.isEmpty())
                            ? points.stream().mapToDouble(Point::getZ).average().orElse(0.0)
                            : 0.0;
                }
                showAddPointDialog(worldX, worldY, zInterp);
                return;
            }

            if (isProfileMode) {
                if (points == null || points.isEmpty()) return;
                double minX = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getX).min().orElse(0) : spatialIndex.getMinX();
                double minY = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getY).min().orElse(0) : spatialIndex.getMinY();
                double worldX = (event.getX() - offsetX) / zoom + minX;
                double worldY = (canvas.getHeight() - event.getY() - offsetY) / zoom + minY;
                if (clicked instanceof Point p) {
                    worldX = p.getX();
                    worldY = p.getY();
                }
                double worldZ = interpolateZ(worldX, worldY);
                if (Double.isNaN(worldZ)) {
                    statusLabel.setText("❌ Profil : cliquez à l'intérieur du maillage TIN.");
                    return;
                }
                if (event.getClickCount() >= 2 && profileAlignment.size() >= 1) {
                    List<Point> finalAlignment = new ArrayList<>(profileAlignment);
                    Point last = finalAlignment.get(finalAlignment.size() - 1);
                    if (Math.hypot(last.getX() - worldX, last.getY() - worldY) > 1e-3) {
                        finalAlignment.add(new Point("PR" + (finalAlignment.size() + 1), worldX, worldY, worldZ, "PROFIL"));
                    }
                    if (finalAlignment.size() >= 2) {
                        AlignmentAxis savedAxis = new AlignmentAxis("Axe " + (axes.size() + 1), finalAlignment);
                        axes.add(savedAxis);
                        isProfileMode = false;
                        profileAlignment.clear();
                        canvas.setCursor(javafx.scene.Cursor.DEFAULT);
                        redraw();
                        showProfileDialog(savedAxis.getVertices(), "Axe : " + savedAxis.getName());
                    }
                } else {
                    profileAlignment.add(new Point("PR" + (profileAlignment.size() + 1), worldX, worldY, worldZ, "PROFIL"));
                    statusLabel.setText("Profil : " + profileAlignment.size() + " sommet(s). Cliquez pour continuer, double-cliquez pour afficher.");
                    redraw();
                }
                return;
            }
            
            if (isBreaklineMode) {
                if (points == null || points.isEmpty()) return;
                Point vertex;
                if (clicked instanceof Point p) {
                    vertex = p;
                } else {
                    double minX = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getX).min().orElse(0) : spatialIndex.getMinX();
                    double minY = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getY).min().orElse(0) : spatialIndex.getMinY();
                    double worldX = (event.getX() - offsetX) / zoom + minX;
                    double worldY = (canvas.getHeight() - event.getY() - offsetY) / zoom + minY;
                    double worldZ = interpolateZ(worldX, worldY);
                    if (Double.isNaN(worldZ)) {
                        statusLabel.setText("❌ Ligne de rupture : cliquez sur un point levé ou à l'intérieur du TIN.");
                        return;
                    }
                    vertex = new Point("RUPT_" + (breaklineDraft.size() + 1), worldX, worldY, worldZ, "RUPTURE");
                }
                if (event.getClickCount() >= 2 && !breaklineDraft.isEmpty()) {
                    List<Point> finalized = new ArrayList<>(breaklineDraft);
                    Point last = finalized.get(finalized.size() - 1);
                    if (Math.hypot(last.getX() - vertex.getX(), last.getY() - vertex.getY()) > 1e-4) {
                        finalized.add(vertex);
                    }
                    if (finalized.size() >= 2) {
                        customBreaklines.add(finalized);
                        breaklineDraft.clear();
                        scheduleTerrainRecalculation(true, "⚡ Ligne de rupture appliquée (" + finalized.size() + " sommets) — TIN contraint recalculé.");
                    } else {
                        breaklineDraft.clear();
                        redraw();
                    }
                } else {
                    if (breaklineDraft.isEmpty() || Math.hypot(
                            breaklineDraft.get(breaklineDraft.size() - 1).getX() - vertex.getX(),
                            breaklineDraft.get(breaklineDraft.size() - 1).getY() - vertex.getY()) > 1e-4) {
                        breaklineDraft.add(vertex);
                    }
                    statusLabel.setText("⚡ Rupture : " + breaklineDraft.size() + " sommet(s). Cliquez pour continuer, double-cliquez pour valider.");
                    redraw();
                }
                return;
            }

            if (isParcelMode) {
                if (points == null || points.isEmpty()) return;
                Point vertex;
                if (clicked instanceof Point p) {
                    vertex = p;
                } else {
                    double minX = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getX).min().orElse(0) : spatialIndex.getMinX();
                    double minY = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getY).min().orElse(0) : spatialIndex.getMinY();
                    double worldX = (event.getX() - offsetX) / zoom + minX;
                    double worldY = (canvas.getHeight() - event.getY() - offsetY) / zoom + minY;
                    double worldZ = interpolateZ(worldX, worldY);
                    vertex = new Point("PAR_" + (parcelDraft.size() + 1), worldX, worldY, Double.isNaN(worldZ) ? 0.0 : worldZ, "PARCELLE");
                }
                if (event.getClickCount() >= 2 && parcelDraft.size() >= 2) {
                    List<Point> finalized = new ArrayList<>(parcelDraft);
                    Point last = finalized.get(finalized.size() - 1);
                    if (Math.hypot(last.getX() - vertex.getX(), last.getY() - vertex.getY()) > 1e-4) {
                        finalized.add(vertex);
                    }
                    if (finalized.size() >= 3) {
                        Parcel parcel = new Parcel("Parcelle " + (parcels.size() + 1), finalized);
                        parcels.add(parcel);
                        parcelDraft.clear();
                        TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
                        selectEntity(parcel);
                        statusLabel.setText(String.format(java.util.Locale.US,
                                "⬠ %s créée : Surface = %.2f m² (%.4f ha) | Périmètre = %.2f m",
                                parcel.getName(), pm.area2DM2(), pm.area2DM2() / 10000.0, pm.perimeter2DM()));
                        redraw();
                    }
                } else {
                    if (parcelDraft.isEmpty() || Math.hypot(
                            parcelDraft.get(parcelDraft.size() - 1).getX() - vertex.getX(),
                            parcelDraft.get(parcelDraft.size() - 1).getY() - vertex.getY()) > 1e-4) {
                        parcelDraft.add(vertex);
                    }
                    statusLabel.setText("⬠ Parcelle : " + parcelDraft.size() + " sommet(s). Cliquez (min 3), double-clic pour fermer.");
                    redraw();
                }
                return;
            }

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
            
            if (isMeasurementMode || isProfileMode || isBreaklineMode || isParcelMode) {
                currentMouseCoords = new MeasurePoint(worldX, worldY, Double.isNaN(worldZ) ? 0 : worldZ);
                if (isMeasurementMode && measureStart != null) {
                    double dist2D = Math.hypot(worldX - measureStart.x(), worldY - measureStart.y());
                    statusLabel.setText(String.format(java.util.Locale.US, "📏 Mesure en cours... Distance 2D: %.2f m", dist2D));
                    redraw();
                } else if (isProfileMode && !profileAlignment.isEmpty()) {
                    Point last = profileAlignment.get(profileAlignment.size() - 1);
                    double seg = Math.hypot(worldX - last.getX(), worldY - last.getY());
                    statusLabel.setText(String.format(java.util.Locale.US, "📈 Axe/Profil (%d sommets) | Tronçon: %.2f m (double-clic pour valider)", profileAlignment.size(), seg));
                    redraw();
                } else if (isBreaklineMode && !breaklineDraft.isEmpty()) {
                    Point last = breaklineDraft.get(breaklineDraft.size() - 1);
                    double seg = Math.hypot(worldX - last.getX(), worldY - last.getY());
                    statusLabel.setText(String.format(java.util.Locale.US, "⚡ Rupture (%d sommets) | Tronçon: %.2f m (double-clic pour contraindre le TIN)", breaklineDraft.size(), seg));
                    redraw();
                } else if (isParcelMode && !parcelDraft.isEmpty()) {
                    Point last = parcelDraft.get(parcelDraft.size() - 1);
                    double seg = Math.hypot(worldX - last.getX(), worldY - last.getY());
                    statusLabel.setText(String.format(java.util.Locale.US, "⬠ Parcelle (%d sommets) | Côté: %.2f m (double-clic pour fermer)", parcelDraft.size(), seg));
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
        List<Triangle> candidates = (!spatialIndex.isEmpty())
                ? spatialIndex.queryTriangles(worldX, worldX, worldY, worldY)
                : triangles;
        if (candidates == null) return Double.NaN;
        for (Triangle t : candidates) {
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
        List<Triangle> candidates = (!spatialIndex.isEmpty())
                ? spatialIndex.queryTriangles(x - 0.05, x + 0.05, y - 0.05, y + 0.05)
                : triangles;
        if (candidates != null) {
            for (Triangle t : candidates) {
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
        if (points == null || points.isEmpty()) return null;
        double sx = event.getX();
        double sy = event.getY();
        boolean isCtrl = event.isControlDown();
        boolean isShift = event.isShiftDown();

        double minX = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getX).min().orElse(0) : spatialIndex.getMinX();
        double minY = spatialIndex.isEmpty() ? points.stream().mapToDouble(Point::getY).min().orElse(0) : spatialIndex.getMinY();
        double w = canvas.getWidth();
        double h = canvas.getHeight();

        boolean useSpatial = !is3DMode && !spatialIndex.isEmpty();
        double worldX = (sx - offsetX) / zoom + minX;
        double worldY = (h - sy - offsetY) / zoom + minY;
        double tolWorld = 12.0 / Math.max(1e-6, zoom);

        List<ContourSegment> candidateContours = useSpatial
                ? spatialIndex.queryContours(worldX - tolWorld, worldX + tolWorld, worldY - tolWorld, worldY + tolWorld)
                : contours;
        List<Triangle> candidateTriangles = useSpatial
                ? spatialIndex.queryTriangles(worldX - tolWorld, worldX + tolWorld, worldY - tolWorld, worldY + tolWorld)
                : triangles;
        List<Point> candidatePoints = useSpatial
                ? spatialIndex.queryPoints(worldX - tolWorld, worldX + tolWorld, worldY - tolWorld, worldY + tolWorld)
                : points;

        // 1. FORÇAGE SHIFT : Nœud d'intersection (Extrémité de contour)
        if (isShift && candidateContours != null) {
            for (ContourSegment s : candidateContours) {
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
        if (isCtrl && candidateTriangles != null) {
            for (Triangle t : candidateTriangles) {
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
        for (Point p : candidatePoints) {
            double[] scr = project(p.getX(), p.getY(), p.getZ(), minX, minY, zoom, w, h);
            double dx = scr[0] - sx;
            double dy = scr[1] - sy;
            if (dx*dx + dy*dy < 100) return p;
        }
        
        // 3b. Cotations CAO
        if (showDimensions) {
            for (DimensionAnnotation dim : dimensions) {
                Point p1 = new Point("", dim.getX1(), dim.getY1(), dim.getZ1(), "");
                Point p2 = new Point("", dim.getX2(), dim.getY2(), dim.getZ2(), "");
                if (checkEdgeHit(sx, sy, p1, p2, minX, minY, zoom, w, h) != null) {
                    return dim;
                }
            }
        }

        // 4. Axes d'alignement (Distance < 6px)
        for (AlignmentAxis axis : axes) {
            List<Point> av = axis.getVertices();
            for (int i = 0; i < av.size() - 1; i++) {
                if (checkEdgeHit(sx, sy, av.get(i), av.get(i + 1), minX, minY, zoom, w, h) != null) {
                    return axis;
                }
            }
        }

        // 4b. Bordures de Parcelles (Distance < 6px)
        for (Parcel parcel : parcels) {
            List<Point> pv = parcel.getVertices();
            for (int i = 0; i < pv.size(); i++) {
                Point a = pv.get(i);
                Point b = pv.get((i + 1) % pv.size());
                if (checkEdgeHit(sx, sy, a, b, minX, minY, zoom, w, h) != null) {
                    return parcel;
                }
            }
        }

        // 4c. Priorité aux Lignes de Contour (Distance < 5px)
        if (candidateContours != null) {
            for (ContourSegment s : candidateContours) {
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
        if (candidateTriangles != null) {
            for (Triangle t : candidateTriangles) {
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
        FileChooser fileChooser = createFileChooser(
            "Importer des points topographiques",
            null,
            new FileChooser.ExtensionFilter("Formats de points (*.csv, *.txt, *.xyz, *.pts, *.asc, *.dat)", "*.csv", "*.txt", "*.xyz", "*.pts", "*.asc", "*.dat"),
            new FileChooser.ExtensionFilter("Fichiers CSV (*.csv)", "*.csv"),
            new FileChooser.ExtensionFilter("Fichiers Texte (*.txt)", "*.txt"),
            new FileChooser.ExtensionFilter("Fichiers XYZ (*.xyz)", "*.xyz"),
            new FileChooser.ExtensionFilter("Tous les fichiers", "*.*")
        );
        File file = fileChooser.showOpenDialog(canvas.getScene().getWindow());
        if (file != null) {
            lastDirectory = file.getParentFile();
            try {
                List<Point> loaded = csvService.readPoints(file.getAbsolutePath());
                if (loaded.isEmpty()) {
                    showError("Importation vide", "Aucun point valide n'a été détecté dans le fichier " + file.getName() + ".");
                    return;
                }
                points = loaded;
                currentProjectFile = null;
                descriptionColors.clear();
                closedLoops.clear();
                breaklineDescriptions.clear();
                customBreaklines.clear();
                breaklineDraft.clear();
                axes.clear();
                parcels.clear();
                parcelDraft.clear();
                outerBoundary.clear();
                holePolygons.clear();
                deletedTriangleKeys.clear();
                swappedEdgeKeys.clear();
                dimensions.clear();
                comparisonTriangles = null;
                comparisonSurfaceName = null;
                lastSurfaceComparison = null;
                clearUndoRedoHistory();
                selectEntity(null);
                refreshAfterEdit("Importé " + points.size() + " points depuis " + file.getName());
                zoomExtents();
            } catch (Exception ex) {
                LOGGER.log(Level.WARNING, "Erreur d'importation CSV: " + file.getAbsolutePath(), ex);
                if (statusLabel != null) {
                    statusLabel.setText("Erreur d'importation: " + ex.getMessage());
                }
                showError("Erreur d'importation", "Impossible de lire le fichier " + file.getName() + " :\n" + ex.getMessage());
            }
        }
    }

    private void refreshAfterEdit() {
        refreshAfterEdit(null);
    }

    private void refreshAfterEdit(String baseStatusMessage) {
        if (points == null) {
            points = new ArrayList<>();
        }
        if (pointTable != null) {
            pointTable.getItems().setAll(points);
            pointTable.refresh();
        }
        groupPointsByDescription();
        updateDescriptionLinks();
        refreshExplorerTree();
        scheduleTerrainRecalculation(true, baseStatusMessage);
    }

    private void refreshData() {
        try {
            Path localPoints = Paths.get("points.csv");
            if (Files.exists(localPoints)) {
                points = csvService.readPoints(localPoints.toString());
            } else {
                try (InputStream sampleStream = getClass().getResourceAsStream("/sample_points.csv")) {
                    if (sampleStream != null) {
                        points = csvService.readPoints(sampleStream);
                    } else {
                        points = new ArrayList<>();
                    }
                }
            }
            if (pointTable != null) {
                pointTable.getItems().setAll(points);
            }
            groupPointsByDescription();
            TriangulationService.TriangulationResult triResult = triangulationService.triangulateWithReport(points);
            triangles = triResult.triangles();
            contours = contourService.generateContours(triangles, groupedPoints, equidistance);
            lastInterpolations = new ArrayList<>(contourService.getLastInterpolations());
            spatialIndex = TopographicSpatialIndex.build(points, triangles, contours);
            updateDescriptionLinks();
            refreshExplorerTree();
            if (statusLabel != null) {
                if (points.isEmpty()) {
                    statusLabel.setText("Prêt. Utilisez Fichier > Importer des points pour commencer.");
                } else if (triResult.duplicateCount() > 0) {
                    statusLabel.setText("Données chargées: " + points.size() + " points (⚠️ " + triResult.duplicateCount() + " doublon(s) XY ignoré(s) pour le TIN).");
                } else {
                    statusLabel.setText("Données chargées: " + points.size() + " points.");
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Erreur lors du chargement initial", e);
            points = new ArrayList<>();
            triangles = new ArrayList<>();
            contours = new ArrayList<>();
            lastInterpolations = new ArrayList<>();
            spatialIndex = TopographicSpatialIndex.empty();
            if (statusLabel != null) {
                statusLabel.setText("Prêt (aucun jeu de points chargé par défaut).");
            }
        }
    }

    private void groupPointsByDescription() {
        groupedPoints.clear();
        groupedPoints.putAll(PointSearchFilter.groupByDescription(points));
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
            cb.setSelected(descriptionColors.containsKey(desc));
            
            ColorPicker cp = new ColorPicker(descriptionColors.getOrDefault(desc, Color.web("#27ae60")));
            cp.getStyleClass().add(ColorPicker.STYLE_CLASS_BUTTON);
            cp.setPrefWidth(40);

            CheckBox loopCb = new CheckBox("Loop");
            loopCb.setTooltip(new Tooltip("Fermer le contour"));
            loopCb.setSelected(closedLoops.contains(desc));

            CheckBox breakCb = new CheckBox("Rupt.");
            breakCb.setTooltip(new Tooltip("Ligne de rupture : contraint les arêtes du TIN le long de cette liaison"));
            breakCb.setSelected(breaklineDescriptions.contains(desc));
            
            cb.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) descriptionColors.put(desc, cp.getValue());
                else descriptionColors.remove(desc);
                redraw();
            });
            
            loopCb.selectedProperty().addListener((obs, old, newVal) -> {
                if (newVal) {
                    closedLoops.add(desc);
                    List<Point> pts = groupedPoints.get(desc);
                    if (pts != null && pts.size() >= 3 && statusLabel != null) {
                        TerrainAnalysisService.PolygonMetrics pm = TerrainAnalysisService.computePolygonMetrics(pts);
                        statusLabel.setText(String.format(java.util.Locale.US,
                                "Boucle %s : Surface = %.2f m² (%.4f ha) | Périmètre = %.2f m",
                                desc, pm.area2DM2(), pm.area2DM2() / 10000.0, pm.perimeter2DM()));
                    }
                } else {
                    closedLoops.remove(desc);
                }
                if (breaklineDescriptions.contains(desc)) {
                    scheduleTerrainRecalculation(true, "Rupture fermée/ouverte mise à jour : " + desc);
                } else {
                    redraw();
                }
            });

            breakCb.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) {
                    breaklineDescriptions.add(desc);
                    if (!descriptionColors.containsKey(desc)) {
                        descriptionColors.put(desc, cp.getValue());
                        cb.setSelected(true);
                    }
                    scheduleTerrainRecalculation(true, "⚡ Ligne de rupture activée : " + desc);
                } else {
                    breaklineDescriptions.remove(desc);
                    scheduleTerrainRecalculation(true, "Ligne de rupture désactivée : " + desc);
                }
            });

            cp.valueProperty().addListener((obs, old, newVal) -> {
                if (cb.isSelected()) {
                    descriptionColors.put(desc, newVal);
                    redraw();
                }
            });

            row.getChildren().addAll(cb, cp, loopCb, breakCb);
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
        scheduleTerrainRecalculation(false, null);
    }

    private List<List<Point>> collectActiveBreaklines() {
        List<List<Point>> active = new ArrayList<>();
        for (String desc : breaklineDescriptions) {
            List<Point> pts = groupedPoints.get(desc);
            if (pts != null && pts.size() >= 2) {
                List<Point> copy = new ArrayList<>(pts);
                if (closedLoops.contains(desc) && pts.size() >= 3) {
                    copy.add(pts.get(0));
                }
                active.add(copy);
            }
        }
        for (List<Point> custom : customBreaklines) {
            if (custom != null && custom.size() >= 2) {
                active.add(new ArrayList<>(custom));
            }
        }
        return active;
    }

    private void scheduleTerrainRecalculation(boolean recomputeTin, String baseStatusMessage) {
        final long version = calculationVersion.incrementAndGet();
        final List<Point> pointsSnapshot = points != null ? copyPoints(points) : new ArrayList<>();
        final List<Triangle> existingTriangles = triangles != null ? new ArrayList<>(triangles) : new ArrayList<>();
        final java.util.Map<String, List<Point>> linksSnapshot = new java.util.HashMap<>();
        groupedPoints.forEach((k, v) -> linksSnapshot.put(k, new ArrayList<>(v)));
        final double interval = equidistance;
        final double maxEdgeSnapshot = maxTinEdgeLength;
        final List<List<Point>> breaklinesSnapshot = collectActiveBreaklines();
        final List<Point> boundarySnapshot = outerBoundary.size() >= 3 ? copyPoints(outerBoundary) : Collections.emptyList();
        final List<List<Point>> holesSnapshot = new ArrayList<>();
        for (List<Point> h : holePolygons) {
            if (h != null && h.size() >= 3) holesSnapshot.add(copyPoints(h));
        }
        final java.util.Set<String> swappedSnapshot = new java.util.LinkedHashSet<>(swappedEdgeKeys);
        final java.util.Set<String> deletedSnapshot = new java.util.LinkedHashSet<>(deletedTriangleKeys);
        final List<Triangle> comparisonSnapshot = comparisonTriangles != null ? new ArrayList<>(comparisonTriangles) : null;

        setBusy(true, recomputeTin ? "Modélisation du MNT et des courbes..." : "Génération des courbes de niveau...");

        Task<TerrainComputationResult> task = new Task<>() {
            @Override
            protected TerrainComputationResult call() {
                List<Triangle> computedTriangles = existingTriangles;
                List<ContourSegment> computedContours;
                List<InterpolationRecord> computedInterpolations;
                TopographicSpatialIndex index;
                int duplicateCount = 0;

                if (recomputeTin) {
                    SurfaceModelingService.SurfaceSpec spec = new SurfaceModelingService.SurfaceSpec(
                            pointsSnapshot, maxEdgeSnapshot, breaklinesSnapshot,
                            boundarySnapshot, holesSnapshot, swappedSnapshot, deletedSnapshot,
                            linksSnapshot, interval
                    );
                    SurfaceModelingService.SurfaceBuildResult buildRes = surfaceModelingService.buildSurface(spec);
                    computedTriangles = buildRes.triangles();
                    computedContours = buildRes.contours();
                    computedInterpolations = buildRes.interpolations();
                    index = buildRes.spatialIndex();
                    duplicateCount = buildRes.duplicateCount();
                } else {
                    computedContours = contourService.generateContours(computedTriangles, linksSnapshot, interval);
                    computedInterpolations = new ArrayList<>(contourService.getLastInterpolations());
                    index = TopographicSpatialIndex.build(pointsSnapshot, computedTriangles, computedContours);
                }

                TerrainAnalysisService.SurfaceComparisonResult compRes = (comparisonSnapshot != null && !comparisonSnapshot.isEmpty())
                        ? terrainAnalysisService.compareSurfaces(computedTriangles, comparisonSnapshot)
                        : null;
                return new TerrainComputationResult(version, computedTriangles, computedContours, computedInterpolations, index, compRes, duplicateCount);
            }
        };

        task.setOnSucceeded(e -> {
            TerrainComputationResult res = task.getValue();
            if (res.version() != calculationVersion.get()) {
                return; // Un calcul plus récent a été lancé
            }
            triangles = res.triangles();
            contours = res.contours();
            lastInterpolations = res.interpolations();
            spatialIndex = res.spatialIndex();
            if (comparisonSnapshot != null) {
                lastSurfaceComparison = res.comparisonResult();
            }
            setBusy(false, null);
            redraw();
            refreshExplorerTree();

            if (statusLabel != null) {
                if (baseStatusMessage != null && res.duplicateCount() > 0) {
                    statusLabel.setText(baseStatusMessage + " | ⚠️ " + res.duplicateCount() + " doublon(s) XY ignoré(s) pour le TIN.");
                } else if (baseStatusMessage != null) {
                    statusLabel.setText(baseStatusMessage);
                } else if (res.duplicateCount() > 0) {
                    statusLabel.setText("⚠️ " + res.duplicateCount() + " doublon(s) XY détecté(s) et ignoré(s) pour le TIN.");
                }
            }
        });

        task.setOnFailed(e -> {
            if (version != calculationVersion.get()) {
                return;
            }
            setBusy(false, null);
            Throwable ex = task.getException();
            LOGGER.log(Level.SEVERE, "Erreur lors du calcul topographique asynchrone", ex);
            if (statusLabel != null && ex != null) {
                statusLabel.setText("Erreur calcul : " + ex.getMessage());
            }
        });

        processingExecutor.submit(task);
    }

    private void setBusy(boolean busy, String message) {
        if (busyIndicator != null) {
            busyIndicator.setVisible(busy);
            busyIndicator.setManaged(busy);
        }
        if (busy && message != null && statusLabel != null) {
            statusLabel.setText(message);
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
        if (canvas == null) return;

        double w = canvas.getWidth();
        double h = canvas.getHeight();
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        if (points == null || points.isEmpty()) {
            drawGrid(gc, w, h);
            return;
        }

        double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
        double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);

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
                    Color baseColor;
                    if ("Écarts ΔZ (TN/Projet)".equals(shadingPalette) && lastSurfaceComparison != null) {
                        Double dz = lastSurfaceComparison.triangleMeanDeltaZ().get(t);
                        baseColor = Color.web(TerrainAnalysisService.deltaZColorHex(dz != null ? dz : Double.NaN));
                    } else if ("Pentes (%)".equals(shadingPalette)) {
                        baseColor = Color.web(TerrainAnalysisService.slopeColorHex(TerrainAnalysisService.slopePercent(t)));
                    } else {
                        baseColor = getHypsometricColor(avgZ, minZ, zRange);
                    }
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
        
        if (contours != null) {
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
        }
        gc.setLineWidth(1.0);

        // Cotes d'implantation (Expert - OPTIMISÉ)
        if (showInterpolationCotes && lastInterpolations != null) {
            double adaptiveFontSize = 4 + (zoom / 20.0);
            if (adaptiveFontSize >= 4) { // Seuil abaissé à 4 pour plus de visibilité
                if (adaptiveFontSize > 8.5) adaptiveFontSize = 8.5;
                gc.setFont(javafx.scene.text.Font.font("Segoe UI", adaptiveFontSize));
                gc.setFill(Color.web("#8e44ad"));
                
                double dotSize = Math.max(1.5, Math.min(3, zoom / 30.0));

                for (InterpolationRecord r : lastInterpolations) {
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

        // Lignes de rupture actives (surbrillance orange tiretée)
        for (String desc : breaklineDescriptions) {
            List<Point> pts = groupedPoints.get(desc);
            if (pts != null && pts.size() >= 2) {
                gc.setStroke(Color.web("#f97316"));
                gc.setLineWidth(2.2);
                gc.setLineDashes(7.0, 4.0);
                gc.beginPath();
                for (int i = 0; i < pts.size(); i++) {
                    Point pt = pts.get(i);
                    double[] scr = project(pt.getX(), pt.getY(), pt.getZ(), minX, minY, zoom, w, h);
                    if (i == 0) gc.moveTo(scr[0], scr[1]);
                    else gc.lineTo(scr[0], scr[1]);
                }
                if (closedLoops.contains(desc) && pts.size() >= 3) gc.closePath();
                gc.stroke();
                gc.setLineDashes(null);
            }
        }
        for (List<Point> line : customBreaklines) {
            if (line == null || line.size() < 2) continue;
            gc.setStroke(Color.web("#ea580c"));
            gc.setLineWidth(2.6);
            gc.setLineDashes(8.0, 4.0);
            gc.beginPath();
            for (int i = 0; i < line.size(); i++) {
                Point pt = line.get(i);
                double[] scr = project(pt.getX(), pt.getY(), pt.getZ(), minX, minY, zoom, w, h);
                if (i == 0) gc.moveTo(scr[0], scr[1]);
                else gc.lineTo(scr[0], scr[1]);
            }
            gc.stroke();
            gc.setLineDashes(null);
            gc.setFill(Color.web("#ea580c"));
            for (Point pt : line) {
                double[] scr = project(pt.getX(), pt.getY(), pt.getZ(), minX, minY, zoom, w, h);
                gc.fillRect(scr[0] - 3, scr[1] - 3, 6, 6);
            }
        }

        // Limite extérieure et trous TIN
        if (outerBoundary.size() >= 3) {
            double[] bx = new double[outerBoundary.size()];
            double[] by = new double[outerBoundary.size()];
            for (int i = 0; i < outerBoundary.size(); i++) {
                double[] scr = project(outerBoundary.get(i).getX(), outerBoundary.get(i).getY(), outerBoundary.get(i).getZ(), minX, minY, zoom, w, h);
                bx[i] = scr[0];
                by[i] = scr[1];
            }
            gc.setStroke(Color.web("#1e3a8a"));
            gc.setLineWidth(2.4);
            gc.setLineDashes(10.0, 5.0);
            gc.strokePolygon(bx, by, outerBoundary.size());
            gc.setLineDashes(null);
        }
        for (List<Point> hole : holePolygons) {
            if (hole == null || hole.size() < 3) continue;
            double[] hx = new double[hole.size()];
            double[] hy = new double[hole.size()];
            double sxSum = 0, sySum = 0;
            for (int i = 0; i < hole.size(); i++) {
                double[] scr = project(hole.get(i).getX(), hole.get(i).getY(), hole.get(i).getZ(), minX, minY, zoom, w, h);
                hx[i] = scr[0];
                hy[i] = scr[1];
                sxSum += scr[0];
                sySum += scr[1];
            }
            gc.setFill(Color.web("#dc2626", 0.14));
            gc.fillPolygon(hx, hy, hole.size());
            gc.setStroke(Color.web("#dc2626"));
            gc.setLineWidth(2.0);
            gc.setLineDashes(6.0, 4.0);
            gc.strokePolygon(hx, hy, hole.size());
            gc.setLineDashes(null);
            gc.setFill(Color.web("#991b1b"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            gc.fillText("TROU (EXCLUSION)", (sxSum / hole.size()) - 40, sySum / hole.size());
        }

        // Parcelles sauvegardées (polygone fermé + surface / périmètre)
        for (Parcel parcel : parcels) {
            List<Point> pv = parcel.getVertices();
            if (pv.size() < 3) continue;
            double[] px = new double[pv.size()];
            double[] py = new double[pv.size()];
            for (int i = 0; i < pv.size(); i++) {
                double[] scr = project(pv.get(i).getX(), pv.get(i).getY(), pv.get(i).getZ(), minX, minY, zoom, w, h);
                px[i] = scr[0];
                py[i] = scr[1];
            }
            boolean selParcel = parcel.equals(selectedEntity);
            gc.setFill(Color.web(selParcel ? "#f59e0b" : "#10b981", selParcel ? 0.28 : 0.16));
            gc.fillPolygon(px, py, pv.size());
            gc.setStroke(Color.web(selParcel ? "#d97706" : "#059669"));
            gc.setLineWidth(selParcel ? 3.0 : 2.0);
            gc.strokePolygon(px, py, pv.size());

            double[] cent = parcel.getCentroid2D();
            double[] cScr = project(cent[0], cent[1], 0.0, minX, minY, zoom, w, h);
            TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
            String pLbl = String.format(java.util.Locale.US, "%s\n%.1f m² | P=%.1f m", parcel.getName(), pm.area2DM2(), pm.perimeter2DM());
            gc.setFill(Color.web("#064e3b"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            gc.fillText(pLbl, cScr[0] - 35, cScr[1]);
        }

        // Axes sauvegardés avec chaînage PK
        for (AlignmentAxis axis : axes) {
            List<Point> av = axis.getVertices();
            if (av.size() < 2) continue;
            boolean selAxis = axis.equals(selectedEntity);
            gc.setStroke(Color.web(selAxis ? "#f59e0b" : "#7c3aed"));
            gc.setLineWidth(selAxis ? 3.5 : 2.5);
            gc.beginPath();
            for (int i = 0; i < av.size(); i++) {
                double[] scr = project(av.get(i).getX(), av.get(i).getY(), av.get(i).getZ(), minX, minY, zoom, w, h);
                if (i == 0) gc.moveTo(scr[0], scr[1]);
                else gc.lineTo(scr[0], scr[1]);
            }
            gc.stroke();
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 9));
            for (ProfileService.ChainageMark mark : ProfileService.computeChainage(axis)) {
                double[] scr = project(mark.x(), mark.y(), 0.0, minX, minY, zoom, w, h);
                gc.setFill(Color.web("#6d28d9"));
                gc.fillOval(scr[0] - 3.5, scr[1] - 3.5, 7, 7);
                gc.fillText(axis.getName() + " PK " + mark.pkLabel(), scr[0] + 5, scr[1] - 4);
            }
        }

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
                TopoBlockType blk = showBlocks ? TopoBlockType.fromDescription(p.getDescription()) : TopoBlockType.NONE;
                if (blk != TopoBlockType.NONE) {
                    drawCanvasBlockSymbol(gc, blk, scr[0], scr[1]);
                } else {
                    gc.setFill(Color.web("#e74c3c")); // Rouge vif pour les points
                    gc.fillOval(scr[0] - 2, scr[1] - 2, 4, 4);
                }
            }
            
        if (showPointIds || showAltitudes || showDescriptions || p.equals(selectedEntity)) {
                StringBuilder label = new StringBuilder();
                if (showPointIds) label.append(p.getId()).append(" ");
                if (showAltitudes) label.append("(").append(String.format("%.4f", p.getZ())).append("m) ");
                if (showDescriptions) label.append("- ").append(p.getDescription());

                gc.setFill(isDark ? Color.web("#cbd5e1") : Color.web("#2c3e50"));
                gc.setFont(Font.font("Arial", 9));
                gc.fillText(label.toString().trim(), scr[0] + 6, scr[1] - 6);
            }
        }

        // Cotations CAO persistantes
        if (showDimensions && !dimensions.isEmpty()) {
            for (DimensionAnnotation dim : dimensions) {
                double[] p1 = project(dim.getX1(), dim.getY1(), dim.getZ1(), minX, minY, zoom, w, h);
                double[] p2 = project(dim.getX2(), dim.getY2(), dim.getZ2(), minX, minY, zoom, w, h);
                boolean selDim = dim.equals(selectedEntity);
                gc.setStroke(selDim ? Color.web("#f59e0b") : Color.web(dim.getColorHex()));
                gc.setLineWidth(selDim ? 2.8 : 1.8);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);

                double seg = Math.hypot(p2[0] - p1[0], p2[1] - p1[1]);
                if (seg > 1e-3) {
                    double nx = -(p2[1] - p1[1]) / seg * 6.0;
                    double ny = (p2[0] - p1[0]) / seg * 6.0;
                    gc.strokeLine(p1[0] - nx, p1[1] - ny, p1[0] + nx, p1[1] + ny);
                    gc.strokeLine(p2[0] - nx, p2[1] - ny, p2[0] + nx, p2[1] + ny);
                }

                double midX = (p1[0] + p2[0]) / 2.0;
                double midY = (p1[1] + p2[1]) / 2.0;
                String txt = dim.getFormattedText();
                double boxW = Math.max(85, txt.length() * 6.2);
                gc.setFill(Color.web("#ffffff", 0.9));
                gc.fillRoundRect(midX - boxW / 2.0, midY - 18, boxW, 15, 4, 4);
                gc.setStroke(Color.web(dim.getColorHex()));
                gc.setLineWidth(0.8);
                gc.strokeRoundRect(midX - boxW / 2.0, midY - 18, boxW, 15, 4, 4);
                gc.setFill(Color.web("#9f1239"));
                gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 9.5));
                gc.fillText(txt, midX - boxW / 2.0 + 5, midY - 7);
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

        // --- DESSIN DE L'AXE DE PROFIL EN COURS ---
        if (isProfileMode && !profileAlignment.isEmpty()) {
            gc.setStroke(Color.web("#7c3aed"));
            gc.setLineWidth(2.5);
            for (int i = 0; i < profileAlignment.size() - 1; i++) {
                Point a = profileAlignment.get(i);
                Point b = profileAlignment.get(i + 1);
                double[] p1 = project(a.getX(), a.getY(), a.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(b.getX(), b.getY(), b.getZ(), minX, minY, zoom, w, h);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            }
            if (currentMouseCoords != null) {
                Point last = profileAlignment.get(profileAlignment.size() - 1);
                double[] p1 = project(last.getX(), last.getY(), last.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(currentMouseCoords.x(), currentMouseCoords.y(), currentMouseCoords.z(), minX, minY, zoom, w, h);
                gc.setLineDashes(5.0);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                gc.setLineDashes(null);
            }
            gc.setFill(Color.web("#7c3aed"));
            for (Point pt : profileAlignment) {
                double[] scr = project(pt.getX(), pt.getY(), pt.getZ(), minX, minY, zoom, w, h);
                gc.fillOval(scr[0] - 4, scr[1] - 4, 8, 8);
            }
        }

        // --- DESSIN DE LA LIGNE DE RUPTURE EN COURS ---
        if (isBreaklineMode && !breaklineDraft.isEmpty()) {
            gc.setStroke(Color.web("#f97316"));
            gc.setLineWidth(2.5);
            for (int i = 0; i < breaklineDraft.size() - 1; i++) {
                Point a = breaklineDraft.get(i);
                Point b = breaklineDraft.get(i + 1);
                double[] p1 = project(a.getX(), a.getY(), a.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(b.getX(), b.getY(), b.getZ(), minX, minY, zoom, w, h);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            }
            if (currentMouseCoords != null) {
                Point last = breaklineDraft.get(breaklineDraft.size() - 1);
                double[] p1 = project(last.getX(), last.getY(), last.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(currentMouseCoords.x(), currentMouseCoords.y(), currentMouseCoords.z(), minX, minY, zoom, w, h);
                gc.setLineDashes(6.0);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                gc.setLineDashes(null);
            }
            gc.setFill(Color.web("#f97316"));
            for (Point pt : breaklineDraft) {
                double[] scr = project(pt.getX(), pt.getY(), pt.getZ(), minX, minY, zoom, w, h);
                gc.fillRect(scr[0] - 4, scr[1] - 4, 8, 8);
            }
        }

        // --- DESSIN DE LA PARCELLE EN COURS ---
        if (isParcelMode && !parcelDraft.isEmpty()) {
            gc.setStroke(Color.web("#059669"));
            gc.setLineWidth(2.2);
            for (int i = 0; i < parcelDraft.size() - 1; i++) {
                Point a = parcelDraft.get(i);
                Point b = parcelDraft.get(i + 1);
                double[] p1 = project(a.getX(), a.getY(), a.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(b.getX(), b.getY(), b.getZ(), minX, minY, zoom, w, h);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            }
            if (currentMouseCoords != null) {
                Point last = parcelDraft.get(parcelDraft.size() - 1);
                double[] p1 = project(last.getX(), last.getY(), last.getZ(), minX, minY, zoom, w, h);
                double[] p2 = project(currentMouseCoords.x(), currentMouseCoords.y(), currentMouseCoords.z(), minX, minY, zoom, w, h);
                gc.setLineDashes(5.0);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                gc.setLineDashes(null);
            }
            gc.setFill(Color.web("#059669"));
            for (Point pt : parcelDraft) {
                double[] scr = project(pt.getX(), pt.getY(), pt.getZ(), minX, minY, zoom, w, h);
                gc.fillOval(scr[0] - 4, scr[1] - 4, 8, 8);
            }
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

        if ("Écarts ΔZ (TN/Projet)".equals(shadingPalette) && lastSurfaceComparison != null && lastSurfaceComparison.overlapAreaM2() > 0) {
            double lx = 14;
            double ly = Math.max(16, h - 108);
            gc.setFill(Color.web("#ffffff", 0.9));
            gc.fillRoundRect(lx, ly, 200, 94, 6, 6);
            gc.setStroke(Color.web("#cbd5e1"));
            gc.setLineWidth(1.0);
            gc.strokeRoundRect(lx, ly, 200, 94, 6, 6);
            gc.setFill(Color.web("#0f172a"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
            gc.fillText("Écarts ΔZ (Projet - TN)", lx + 8, ly + 15);
            String[][] items = {
                {"#dc2626", "Déblai > 0.50 m"},
                {"#fb923c", "Déblai 0.02 – 0.50 m"},
                {"#86efac", "Neutre (± 0.02 m)"},
                {"#60a5fa", "Remblai 0.02 – 0.50 m"},
                {"#2563eb", "Remblai > 0.50 m"}
            };
            gc.setFont(Font.font("Segoe UI", 9.5));
            for (int i = 0; i < items.length; i++) {
                double rowY = ly + 28 + i * 13;
                gc.setFill(Color.web(items[i][0]));
                gc.fillRect(lx + 10, rowY - 8, 10, 9);
                gc.setFill(Color.web("#334155"));
                gc.fillText(items[i][1], lx + 26, rowY);
            }
        }
        refreshActiveLayoutTab();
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
        if (points == null || points.isEmpty()) {
            showError("Export PDF impossible", "Veuillez importer des points avant d'exporter en PDF.");
            return;
        }
        if (showExportSettingsDialog("Configuration PDF Haute Précision")) {
            FileChooser chooser = createFileChooser(
                "Exporter le plan topographique PDF",
                "plan_topo.pdf",
                new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf")
            );
            File dest = chooser.showSaveDialog(canvas.getScene().getWindow());
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                pdfExportService.exportDraftingPdf(points, contours, triangles, groupedPoints, descriptionColors, 
                        closedLoops, collectActiveBreaklines(), axes, parcels,
                        dest.getAbsolutePath(), exportScale, showAltitudes, showDescriptions, showPointIds,
                        exportShowGrid, exportCenterData, exportShowGrads, showShading, shadingPalette, (float)shadingOpacity,
                        projectTitle, surveyorName,
                        exportPaperSize, exportLandscape, exportWatermark, exportCoordSystem,
                        showInterpolationCotes, lastInterpolations,
                        equidistance, exportShowTin, (float)tinLineOpacity,
                        buildDraftingOptions());
                statusLabel.setText("Document PDF généré : " + dest.getName());
                showInfo("Export PDF réussi", "Le plan PDF a été enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Erreur lors de l'export PDF", e);
                statusLabel.setText("Erreur PDF: " + e.getMessage());
                showError("Erreur d'export PDF", e.getMessage());
            }
        }
    }

    private void exportDxf() {
        if (points == null || points.isEmpty()) {
            showError("Export DXF impossible", "Veuillez importer des points avant d'exporter en DXF.");
            return;
        }
        if (showExportSettingsDialog("Configuration DXF")) {
            FileChooser chooser = createFileChooser(
                "Exporter le plan DXF (AutoCAD)",
                "plan_topo.dxf",
                new FileChooser.ExtensionFilter("Fichier DXF (*.dxf)", "*.dxf")
            );
            File dest = chooser.showSaveDialog(canvas.getScene().getWindow());
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                dxfExportService.export(points, contours, triangles, groupedPoints, closedLoops,
                        collectActiveBreaklines(), axes, parcels, dimensions, exportShowTin, dest.getAbsolutePath());
                statusLabel.setText("Plan DXF exporté : " + dest.getName());
                showInfo("Export DXF réussi", "Le fichier DXF a été enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Erreur lors de l'export DXF", e);
                statusLabel.setText("Erreur DXF: " + e.getMessage());
                showError("Erreur d'export DXF", e.getMessage());
            }
        }
    }

    private void exportGeoJson() {
        if (points == null || points.isEmpty()) {
            showError("Export GeoJSON impossible", "Veuillez importer des points avant d'exporter en GeoJSON.");
            return;
        }
        FileChooser chooser = createFileChooser(
                "Exporter les couches en GeoJSON (WGS84 / QGIS)",
                "plan_topo.geojson",
                new FileChooser.ExtensionFilter("GeoJSON (*.geojson, *.json)", "*.geojson", "*.json")
        );
        File dest = chooser.showSaveDialog(canvas.getScene().getWindow());
        if (dest == null) return;
        lastDirectory = dest.getParentFile();
        try {
            gisExportService.exportGeoJson(points, contours, collectActiveBreaklines(), axes, parcels,
                    originLat, originLon, northRotation, dest.getAbsolutePath());
            statusLabel.setText("Export GeoJSON terminé : " + dest.getName());
            showInfo("Export GeoJSON réussi", "Couches SIG enregistrées dans :\n" + dest.getAbsolutePath());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erreur export GeoJSON", e);
            showError("Erreur d'export GeoJSON", e.getMessage());
        }
    }

    private void exportKml() {
        if (points == null || points.isEmpty()) {
            showError("Export KML impossible", "Veuillez importer des points avant d'exporter en KML.");
            return;
        }
        FileChooser chooser = createFileChooser(
                "Exporter le plan en KML (Google Earth)",
                "plan_topo.kml",
                new FileChooser.ExtensionFilter("Google Earth KML (*.kml)", "*.kml")
        );
        File dest = chooser.showSaveDialog(canvas.getScene().getWindow());
        if (dest == null) return;
        lastDirectory = dest.getParentFile();
        try {
            gisExportService.exportKml(points, contours, collectActiveBreaklines(), axes, parcels,
                    originLat, originLon, northRotation, projectTitle, dest.getAbsolutePath());
            statusLabel.setText("Export KML terminé : " + dest.getName());
            showInfo("Export KML réussi", "Fichier Google Earth enregistré dans :\n" + dest.getAbsolutePath());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erreur export KML", e);
            showError("Erreur d'export KML", e.getMessage());
        }
    }

    private void exportInterpolationTable() {
        java.util.List<org.elge.spaceup.model.InterpolationRecord> records = lastInterpolations != null
                ? new ArrayList<>(lastInterpolations)
                : new ArrayList<>();
        if (records == null || records.isEmpty()) {
            statusLabel.setText("Aucune donnée d'interpolation. Générez les courbes d'abord.");
            showError("Carnet d'interpolation vide", "Aucune donnée d'interpolation disponible. Chargez des points et générez les courbes d'abord.");
            return;
        }

        FileChooser chooser = createFileChooser(
            "Exporter le carnet d'interpolation PDF",
            "carnet_report_expert.pdf",
            new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf")
        );
        File dest = chooser.showSaveDialog(canvas.getScene().getWindow());
        if (dest == null) return;
        lastDirectory = dest.getParentFile();

        // Tri "Guide de Marche" : Par Station (p1Id) puis par visée (p2Id)
        records.sort(java.util.Comparator
                .comparing(org.elge.spaceup.model.InterpolationRecord::getP1Id, java.util.Comparator.nullsFirst(String::compareTo))
                .thenComparing(org.elge.spaceup.model.InterpolationRecord::getP2Id, java.util.Comparator.nullsFirst(String::compareTo))
                .thenComparingDouble(org.elge.spaceup.model.InterpolationRecord::getzContour));

        try {
            pdfExportService.exportInterpolationToPdf(records, dest.getAbsolutePath(), projectTitle);
            
            statusLabel.setText(String.format("Carnet PDF généré (%d arêtes) : %s",
                    records.stream().map(org.elge.spaceup.model.InterpolationRecord::getEdgeId).distinct().count(),
                    dest.getName()));
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().open(dest);
            }
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erreur d'export du carnet PDF", e);
            statusLabel.setText("Erreur d'export PDF : " + e.getMessage());
            showError("Erreur d'export du carnet PDF", e.getMessage());
        }
    }

    private void exportPointsCsv() {
        if (points == null || points.isEmpty()) {
            showError("Export CSV impossible", "Aucun point à exporter.");
            return;
        }
        FileChooser chooser = createFileChooser(
            "Exporter les points topographiques (CSV)",
            "points_export.csv",
            new FileChooser.ExtensionFilter("Fichier CSV (*.csv)", "*.csv")
        );
        File dest = chooser.showSaveDialog(canvas.getScene().getWindow());
        if (dest == null) return;
        lastDirectory = dest.getParentFile();
        try {
            List<String> lines = new ArrayList<>(points.size() + 1);
            lines.add("ID,X,Y,Z,Description");
            for (Point p : points) {
                String id = p.getId() != null ? p.getId().replace(",", " ") : "";
                String desc = p.getDescription() != null ? p.getDescription().replace(",", " ") : "";
                lines.add(String.format(java.util.Locale.US, "%s,%.4f,%.4f,%.4f,%s", id, p.getX(), p.getY(), p.getZ(), desc));
            }
            Files.write(dest.toPath(), lines, java.nio.charset.StandardCharsets.UTF_8);
            statusLabel.setText("Points exportés en CSV : " + dest.getName());
            showInfo("Export CSV réussi", points.size() + " points exportés dans :\n" + dest.getAbsolutePath());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erreur d'export CSV", e);
            showError("Erreur d'export CSV", e.getMessage());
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
        paperBox.getItems().addAll("A4", "A3", "A2", "A1");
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
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("User-Agent", "TCG-Topographic-Generator/" + APP_VERSION);
                conn.connect();
                
                if (conn.getResponseCode() == 200) {
                    try (InputStream is = conn.getInputStream()) {
                        javafx.scene.image.Image img = new javafx.scene.image.Image(is);
                        tileCache.put(url, img);
                        javafx.application.Platform.runLater(this::redraw);
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Tuile OSM indisponible: " + url, e);
            } finally {
                loadingTiles.remove(url);
            }
        });
    }

    private void zoomExtents() {
        if (points == null || points.isEmpty() || canvas == null) return;
        double w = canvas.getWidth() > 0 ? canvas.getWidth() : 800;
        double h = canvas.getHeight() > 0 ? canvas.getHeight() : 600;
        double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
        double maxX = points.stream().mapToDouble(Point::getX).max().orElse(0);
        double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
        double maxY = points.stream().mapToDouble(Point::getY).max().orElse(0);
        double spanX = Math.max(1e-3, maxX - minX);
        double spanY = Math.max(1e-3, maxY - minY);
        double pad = 30;
        double scaleX = (w - pad * 2) / spanX;
        double scaleY = (h - pad * 2) / spanY;
        zoom = Math.max(0.01, Math.min(scaleX, scaleY));
        offsetX = (w - spanX * zoom) / 2.0;
        offsetY = (h - spanY * zoom) / 2.0;
        redraw();
    }

    private void saveProject() {
        if (points == null || points.isEmpty()) {
            showError("Enregistrement impossible", "Aucun point chargé dans le projet.");
            return;
        }
        File target = currentProjectFile;
        if (target == null) {
            FileChooser chooser = createFileChooser(
                "Enregistrer le projet topographique",
                "projet_topo.tcg.json",
                new FileChooser.ExtensionFilter("Projet TCG (*.tcg.json, *.json)", "*.tcg.json", "*.json")
            );
            target = chooser.showSaveDialog(canvas.getScene().getWindow());
            if (target == null) return;
        }
        lastDirectory = target.getParentFile();
        try {
            Project project = new Project(projectTitle);
            project.loadPoints(points);
            if (triangles != null) project.setTriangles(triangles);
            if (contours != null) project.setContours(contours);
            if (lastInterpolations != null) {
                project.setInterpolations(lastInterpolations);
            }

            java.util.Map<String, String> colorHex = new java.util.HashMap<>();
            descriptionColors.forEach((k, v) -> colorHex.put(k, String.format(java.util.Locale.US, "#%02X%02X%02X",
                    Math.round(v.getRed() * 255),
                    Math.round(v.getGreen() * 255),
                    Math.round(v.getBlue() * 255))));
            project.setLinkColorHexMap(colorHex);
            project.setClosedLoops(closedLoops);
            project.setBreaklineDescriptions(breaklineDescriptions);
            project.setCustomBreaklines(customBreaklines);
            project.setAxes(axes);
            project.setParcels(parcels);
            project.setOuterBoundary(outerBoundary);
            project.setHolePolygons(holePolygons);
            project.setDeletedTriangleKeys(deletedTriangleKeys);
            project.setSwappedEdgeKeys(swappedEdgeKeys);
            project.setDimensions(dimensions);
            project.setLayouts(layoutConfigs);
            project.setComparisonSurfaceName(comparisonSurfaceName);
            if (comparisonTriangles != null) {
                project.setComparisonTriangles(comparisonTriangles);
            }

            ProjectMetadata meta = project.getMetadata();
            meta.setSurveyorName(surveyorName);
            meta.setCoordinateSystem(exportCoordSystem);
            meta.setScale(exportScale);
            meta.setPaperSize(exportPaperSize);
            meta.setLandscape(exportLandscape);
            meta.setEquidistance(equidistance);
            meta.setWatermark(exportWatermark);
            meta.setOriginLat(originLat);
            meta.setOriginLon(originLon);
            meta.setNorthRotation(northRotation);
            meta.setMaxTinEdgeLength(maxTinEdgeLength);
            meta.setShadingPalette(shadingPalette);
            meta.setShadingOpacity(shadingOpacity);
            meta.setTinLineOpacity(tinLineOpacity);
            meta.setShowShading(showShading);
            meta.setShowGrid(showGrid);
            meta.setShowMajorContours(showMajorContours);
            meta.setShowMinorContours(showMinorContours);
            meta.setShowMajorContourLabels(showMajorContourLabels);
            meta.setShowMinorContourLabels(showMinorContourLabels);
            meta.setShowAltitudes(showAltitudes);
            meta.setShowDescriptions(showDescriptions);
            meta.setShowPointIds(showPointIds);
            meta.setUseSmoothing(useSmoothing);
            meta.setExportShowTin(exportShowTin);
            meta.setExportShowGrid(exportShowGrid);
            meta.setExportCenterData(exportCenterData);
            meta.setExportShowGrads(exportShowGrads);
            meta.setShowBlocks(showBlocks);
            meta.setShowDimensions(showDimensions);
            meta.setDraftingStyle(currentDraftingStyle.name());
            meta.setClientName(clientName);
            meta.setPlanNumber(planNumber);
            meta.setRevision(planRevision);
            meta.setCartoucheNotes(cartoucheNotes);
            meta.setIncludePointTable(includePointTable);
            meta.setIncludeVolumeTable(includeVolumeTable);

            projectMapper.writeValue(target, project);
            currentProjectFile = target;
            if (primaryStageRef != null) {
                primaryStageRef.setTitle("TG - Topographic Generator PRO v" + APP_VERSION + " - " + target.getName());
            }
            statusLabel.setText("Projet enregistré : " + target.getName());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erreur lors de la sauvegarde du projet", e);
            showError("Erreur d'enregistrement", "Impossible d'enregistrer le projet :\n" + e.getMessage());
        }
    }

    private void openProject() {
        FileChooser chooser = createFileChooser(
            "Ouvrir un projet topographique",
            null,
            new FileChooser.ExtensionFilter("Projet TCG (*.tcg.json, *.json)", "*.tcg.json", "*.json")
        );
        File file = chooser.showOpenDialog(canvas.getScene().getWindow());
        if (file == null) return;
        lastDirectory = file.getParentFile();
        try {
            Project project = projectMapper.readValue(file, Project.class);
            points = project.getPoints() != null ? new ArrayList<>(project.getPoints()) : new ArrayList<>();
            projectTitle = project.getName() != null ? project.getName() : "PLAN TOPOGRAPHIQUE";

            ProjectMetadata meta = project.getMetadata();
            if (meta != null) {
                if (meta.getSurveyorName() != null) surveyorName = meta.getSurveyorName();
                if (meta.getCoordinateSystem() != null) exportCoordSystem = meta.getCoordinateSystem();
                if (meta.getScale() > 0) exportScale = meta.getScale();
                if (meta.getPaperSize() != null) exportPaperSize = meta.getPaperSize();
                exportLandscape = meta.isLandscape();
                if (meta.getEquidistance() > 0) equidistance = meta.getEquidistance();
                exportWatermark = meta.getWatermark() != null ? meta.getWatermark() : "";
                originLat = meta.getOriginLat();
                originLon = meta.getOriginLon();
                northRotation = meta.getNorthRotation();
                maxTinEdgeLength = Math.max(0.0, meta.getMaxTinEdgeLength());
                if (meta.getShadingPalette() != null) shadingPalette = meta.getShadingPalette();
                if (meta.getShadingOpacity() >= 0 && meta.getShadingOpacity() <= 1) shadingOpacity = meta.getShadingOpacity();
                if (meta.getTinLineOpacity() >= 0 && meta.getTinLineOpacity() <= 1) tinLineOpacity = meta.getTinLineOpacity();
                showShading = meta.isShowShading();
                showGrid = meta.isShowGrid();
                showMajorContours = meta.isShowMajorContours();
                showMinorContours = meta.isShowMinorContours();
                showMajorContourLabels = meta.isShowMajorContourLabels();
                showMinorContourLabels = meta.isShowMinorContourLabels();
                showAltitudes = meta.isShowAltitudes();
                showDescriptions = meta.isShowDescriptions();
                showPointIds = meta.isShowPointIds();
                useSmoothing = meta.isUseSmoothing();
                exportShowTin = meta.isExportShowTin();
                exportShowGrid = meta.isExportShowGrid();
                exportCenterData = meta.isExportCenterData();
                exportShowGrads = meta.isExportShowGrads();
                showBlocks = meta.isShowBlocks();
                showDimensions = meta.isShowDimensions();
                if (meta.getDraftingStyle() != null) {
                    try {
                        currentDraftingStyle = DraftingStyle.valueOf(meta.getDraftingStyle());
                    } catch (IllegalArgumentException ignored) {}
                }
                if (meta.getClientName() != null) clientName = meta.getClientName();
                if (meta.getPlanNumber() != null) planNumber = meta.getPlanNumber();
                if (meta.getRevision() != null) planRevision = meta.getRevision();
                if (meta.getCartoucheNotes() != null) cartoucheNotes = meta.getCartoucheNotes();
                includePointTable = meta.isIncludePointTable();
                includeVolumeTable = meta.isIncludeVolumeTable();
            }

            descriptionColors.clear();
            if (project.getLinkColorHexMap() != null) {
                project.getLinkColorHexMap().forEach((k, hex) -> {
                    try {
                        descriptionColors.put(k, Color.web(hex));
                    } catch (Exception ignored) {}
                });
            }
            closedLoops.clear();
            if (project.getClosedLoops() != null) {
                closedLoops.addAll(project.getClosedLoops());
            }
            breaklineDescriptions.clear();
            if (project.getBreaklineDescriptions() != null) {
                breaklineDescriptions.addAll(project.getBreaklineDescriptions());
            }
            customBreaklines.clear();
            breaklineDraft.clear();
            if (project.getCustomBreaklines() != null) {
                customBreaklines.addAll(project.getCustomBreaklines());
            }
            axes.clear();
            if (project.getAxes() != null) {
                axes.addAll(project.getAxes());
            }
            parcels.clear();
            parcelDraft.clear();
            if (project.getParcels() != null) {
                parcels.addAll(project.getParcels());
            }
            outerBoundary.clear();
            if (project.getOuterBoundary() != null) {
                outerBoundary.addAll(project.getOuterBoundary());
            }
            holePolygons.clear();
            if (project.getHolePolygons() != null) {
                holePolygons.addAll(project.getHolePolygons());
            }
            deletedTriangleKeys.clear();
            if (project.getDeletedTriangleKeys() != null) {
                deletedTriangleKeys.addAll(project.getDeletedTriangleKeys());
            }
            swappedEdgeKeys.clear();
            if (project.getSwappedEdgeKeys() != null) {
                swappedEdgeKeys.addAll(project.getSwappedEdgeKeys());
            }
            dimensions.clear();
            if (project.getDimensions() != null) {
                dimensions.addAll(project.getDimensions());
            }
            rebuildLayoutTabs(project.getLayouts());
            List<Triangle> savedComp = project.getComparisonTriangles();
            if (savedComp != null && !savedComp.isEmpty()) {
                comparisonTriangles = new ArrayList<>(savedComp);
                comparisonSurfaceName = project.getComparisonSurfaceName();
            } else {
                comparisonTriangles = null;
                comparisonSurfaceName = null;
                lastSurfaceComparison = null;
            }

            currentProjectFile = file;
            clearUndoRedoHistory();
            syncControlsFromState();
            selectEntity(null);

            List<Triangle> savedTris = project.getTriangles();
            List<ContourSegment> savedContours = project.getContours();
            if (savedTris != null && !savedTris.isEmpty()) {
                if (pointTable != null) {
                    pointTable.getItems().setAll(points);
                    pointTable.refresh();
                }
                groupPointsByDescription();
                updateDescriptionLinks();
            refreshExplorerTree();
                triangles = new ArrayList<>(savedTris);
                contours = (savedContours != null && !savedContours.isEmpty())
                        ? new ArrayList<>(savedContours)
                        : contourService.generateContours(triangles, groupedPoints, equidistance);
                lastInterpolations = (project.getInterpolations() != null && !project.getInterpolations().isEmpty())
                        ? new ArrayList<>(project.getInterpolations())
                        : new ArrayList<>(contourService.getLastInterpolations());
                spatialIndex = TopographicSpatialIndex.build(points, triangles, contours);
                if (comparisonTriangles != null && !comparisonTriangles.isEmpty()) {
                    lastSurfaceComparison = terrainAnalysisService.compareSurfaces(triangles, comparisonTriangles);
                }
                redraw();
            } else {
                lastSurfaceComparison = null;
                refreshAfterEdit();
            }
            zoomExtents();
            if (primaryStageRef != null) {
                primaryStageRef.setTitle("TG - Topographic Generator PRO v" + APP_VERSION + " - " + file.getName());
            }
            statusLabel.setText("Projet ouvert : " + file.getName() + " (" + points.size() + " points)");
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Erreur lors de l'ouverture du projet", e);
            showError("Erreur d'ouverture", "Impossible d'ouvrir le projet :\n" + e.getMessage());
        }
    }

    private void syncControlsFromState() {
        isSyncingControls = true;
        try {
            if (eqSlider != null) {
                double clamped = Math.max(eqSlider.getMin(), Math.min(eqSlider.getMax(), equidistance));
                eqSlider.setValue(clamped);
            }
            if (eqLabel != null) {
                eqLabel.setText("Équidistance: " + equidistance + "m");
            }
            if (latField != null) {
                latField.setText(String.valueOf(originLat));
            }
            if (lonField != null) {
                lonField.setText(String.valueOf(originLon));
            }
            if (northSlider != null) {
                northSlider.setValue(northRotation);
            }
            if (maxEdgeField != null) {
                maxEdgeField.setText(maxTinEdgeLength <= 0 ? "0" : String.format(java.util.Locale.US, "%.2f", maxTinEdgeLength));
            }
            if (paletteBox != null && shadingPalette != null) paletteBox.setValue(shadingPalette);
            if (opacitySlider != null) opacitySlider.setValue(shadingOpacity);
            if (tinOpacitySlider != null) tinOpacitySlider.setValue(tinLineOpacity);
            if (shadingCb != null) shadingCb.setSelected(showShading);
            if (gridCb != null) gridCb.setSelected(showGrid);
            if (altCb != null) altCb.setSelected(showAltitudes);
            if (descCb != null) descCb.setSelected(showDescriptions);
            if (idCb != null) idCb.setSelected(showPointIds);
            if (majorCurvesCb != null) majorCurvesCb.setSelected(showMajorContours);
            if (minorCurvesCb != null) minorCurvesCb.setSelected(showMinorContours);
            if (majorLabelsCb != null) majorLabelsCb.setSelected(showMajorContourLabels);
            if (minorLabelsCb != null) minorLabelsCb.setSelected(showMinorContourLabels);
            if (interpolationCotesCb != null) interpolationCotesCb.setSelected(showInterpolationCotes);
            if (smoothCb != null) smoothCb.setSelected(useSmoothing);
            if (blocksCb != null) blocksCb.setSelected(showBlocks);
            if (dimensionsCb != null) dimensionsCb.setSelected(showDimensions);
            if (styleBox != null) styleBox.setValue(currentDraftingStyle);
        } finally {
            isSyncingControls = false;
        }
    }

    private double parseFrenchDouble(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Valeur vide");
        }
        String normalized = raw.trim().replace(",", ".");
        double value = Double.parseDouble(normalized);
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Valeur non finie");
        }
        return value;
    }

    private void pushUndoSnapshot() {
        if (points == null) return;
        if (undoStack.size() >= MAX_UNDO_HISTORY) {
            undoStack.removeLast();
        }
        undoStack.push(copyPoints(points));
        redoStack.clear();
        updateUndoRedoMenuItems();
    }

    private void clearUndoRedoHistory() {
        undoStack.clear();
        redoStack.clear();
        updateUndoRedoMenuItems();
    }

    private void undo() {
        if (undoStack.isEmpty()) return;
        redoStack.push(copyPoints(points));
        points = undoStack.pop();
        selectEntity(null);
        refreshAfterEdit();
        updateUndoRedoMenuItems();
        if (statusLabel != null) {
            statusLabel.setText("Action annulée.");
        }
    }

    private void redo() {
        if (redoStack.isEmpty()) return;
        undoStack.push(copyPoints(points));
        points = redoStack.pop();
        selectEntity(null);
        refreshAfterEdit();
        updateUndoRedoMenuItems();
        if (statusLabel != null) {
            statusLabel.setText("Action rétablie.");
        }
    }

    private void updateUndoRedoMenuItems() {
        if (undoItem != null) undoItem.setDisable(undoStack.isEmpty());
        if (redoItem != null) redoItem.setDisable(redoStack.isEmpty());
    }

    private List<Point> copyPoints(List<Point> source) {
        List<Point> copy = new ArrayList<>();
        if (source == null) return copy;
        for (Point p : source) {
            copy.add(new Point(p.getId(), p.getX(), p.getY(), p.getZ(), p.getDescription()));
        }
        return copy;
    }

    private void toggleSidebar(boolean visible) {
        if (mainSplitPane == null || sidebarPane == null) return;
        if (visible) {
            if (!mainSplitPane.getItems().contains(sidebarPane)) {
                mainSplitPane.getItems().add(sidebarPane);
                mainSplitPane.setDividerPositions(0.75);
            }
        } else {
            mainSplitPane.getItems().remove(sidebarPane);
        }
        if (sidebarMenuItem != null && sidebarMenuItem.isSelected() != visible) {
            sidebarMenuItem.setSelected(visible);
        }
    }

    private FileChooser createFileChooser(String title, String initialFileName, FileChooser.ExtensionFilter... filters) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        if (initialFileName != null) {
            chooser.setInitialFileName(initialFileName);
        }
        if (lastDirectory != null && lastDirectory.isDirectory()) {
            chooser.setInitialDirectory(lastDirectory);
        } else {
            File userHome = new File(System.getProperty("user.home"));
            if (userHome.isDirectory()) {
                chooser.setInitialDirectory(userHome);
            }
        }
        if (filters != null && filters.length > 0) {
            chooser.getExtensionFilters().addAll(filters);
        }
        return chooser;
    }

    private void showUserGuide() {
        showInfo("Guide de l'utilisateur",
            "1. Importez un fichier de points (CSV, TXT, XYZ) via Fichier > Importer.\n" +
            "2. Ajustez l'équidistance, l'ombrage et les liaisons par code dans la palette latérale.\n" +
            "3. Navigation : Molette pour zoomer, clic droit (ou outil Panoramique) pour déplacer, Ctrl+E pour Zoom Étendu.\n" +
            "4. Sélection : Clic pour inspecter un point/courbe/triangle, Ctrl+Clic pour une arête TIN, Shift+Clic pour un nœud de contour.\n" +
            "5. Exportez vos plans en PDF haute précision, DXF AutoCAD ou carnet d'interpolation.");
    }

    private void showAboutDialog() {
        showInfo("À propos de Topographic Generator PRO",
            "Topographic Generator PRO (Point-Courbe-Altitude)\n" +
            "Version : " + APP_VERSION + "\n" +
            "Triangulation de Delaunay (JTS), courbes de niveau, vue 3D, export PDF (PDFBox) et DXF.\n" +
            "Logs applicatifs : " + Paths.get(System.getProperty("user.home"), ".spaceup", "logs"));
    }

    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        if (primaryStageRef != null) alert.initOwner(primaryStageRef);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showInfo(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        if (primaryStageRef != null) alert.initOwner(primaryStageRef);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void checkForUpdates() {
        UpdateService.UpdateConfig config = updateService.loadConfig();
        if (!config.isConfigured()) {
            if (!showUpdateSettingsDialog()) {
                return;
            }
        }

        setBusy(true, "Vérification des mises à jour...");
        Task<UpdateService.UpdateInfo> checkTask = new Task<>() {
            @Override
            protected UpdateService.UpdateInfo call() throws Exception {
                return updateService.checkForUpdate(APP_VERSION);
            }
        };

        checkTask.setOnSucceeded(e -> {
            setBusy(false, null);
            UpdateService.UpdateInfo info = checkTask.getValue();
            if (info.updateAvailable()) {
                statusLabel.setText("Nouvelle version disponible : v" + info.version());
                showUpdateAvailableDialog(info);
            } else {
                statusLabel.setText("Application à jour (v" + APP_VERSION + ").");
                showInfo("Aucune mise à jour",
                        "Vous utilisez déjà la dernière version disponible (v" + APP_VERSION + ").\n" +
                        "Dernière release détectée : v" + info.version());
            }
        });

        checkTask.setOnFailed(e -> {
            setBusy(false, null);
            Throwable ex = checkTask.getException();
            LOGGER.log(Level.WARNING, "Échec de vérification des mises à jour", ex);
            statusLabel.setText("Vérification mise à jour impossible.");
            showError("Erreur de mise à jour",
                    "Impossible de vérifier les mises à jour :\n" + (ex != null ? ex.getMessage() : "Erreur inconnue"));
        });

        processingExecutor.submit(checkTask);
    }

    private boolean showUpdateSettingsDialog() {
        UpdateService.UpdateConfig current = updateService.loadConfig();
        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Configuration des mises à jour");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(20));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label title = new Label("Source des mises à jour automatiques");
        title.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");

        TextField repoField = new TextField(current.githubRepo());
        repoField.setPromptText("Ex: mon-org/Point-Courbe-altitude (GitHub Releases)");

        TextField manifestField = new TextField(current.manifestUrl());
        manifestField.setPromptText("Ou URL JSON manifest personnalisée (optionnel)");

        Label hint = new Label("Priorité à l'URL manifest si renseignée, sinon GitHub Releases (/releases/latest).");
        hint.setStyle("-fx-text-fill: #64748b; -fx-font-size: 11px;");
        hint.setWrapText(true);

        Button btnSaveCfg = new Button("Enregistrer");
        btnSaveCfg.setMaxWidth(Double.MAX_VALUE);
        btnSaveCfg.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");

        final boolean[] saved = {false};
        btnSaveCfg.setOnAction(ev -> {
            UpdateService.UpdateConfig next = new UpdateService.UpdateConfig(repoField.getText(), manifestField.getText());
            if (!next.isConfigured()) {
                showError("Configuration invalide", "Veuillez saisir un dépôt GitHub au format 'owner/repo' ou une URL manifest.");
                return;
            }
            try {
                updateService.saveConfig(next);
                saved[0] = true;
                dialog.close();
            } catch (IOException ex) {
                showError("Erreur", "Impossible d'enregistrer la configuration : " + ex.getMessage());
            }
        });

        layout.getChildren().addAll(
                title,
                new Label("Dépôt GitHub (owner/repo) :"), repoField,
                new Label("URL Manifest JSON (optionnel) :"), manifestField,
                hint,
                btnSaveCfg
        );
        dialog.setScene(new Scene(layout, 440, 290));
        dialog.showAndWait();
        return saved[0];
    }

    private void showUpdateAvailableDialog(UpdateService.UpdateInfo info) {
        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Mise à jour disponible - v" + info.version());

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(20));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label header = new Label("Nouvelle version disponible : v" + info.version() + " (actuelle : v" + APP_VERSION + ")");
        header.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #0f172a;");

        TextArea notesArea = new TextArea(info.notes() != null && !info.notes().isBlank()
                ? info.notes()
                : "Aucune note de version fournie.");
        notesArea.setEditable(false);
        notesArea.setWrapText(true);
        notesArea.setPrefHeight(140);

        ProgressBar progressBar = new ProgressBar(0);
        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.setVisible(false);
        progressBar.setManaged(false);

        Label progressLbl = new Label();
        progressLbl.setVisible(false);
        progressLbl.setManaged(false);

        Button btnInstall = new Button("Télécharger et installer automatiquement");
        btnInstall.setMaxWidth(Double.MAX_VALUE);
        btnInstall.setStyle("-fx-background-color: #2ecc71; -fx-text-fill: white; -fx-font-weight: bold; -fx-cursor: hand;");

        Button btnOpenWeb = new Button("Ouvrir la page de release");
        btnOpenWeb.setMaxWidth(Double.MAX_VALUE);
        btnOpenWeb.setOnAction(ev -> {
            if (java.awt.Desktop.isDesktopSupported() && info.releasePageUrl() != null && !info.releasePageUrl().isBlank()) {
                try {
                    java.awt.Desktop.getDesktop().browse(java.net.URI.create(info.releasePageUrl()));
                } catch (Exception ex) {
                    showError("Navigateur indisponible", ex.getMessage());
                }
            }
        });

        btnInstall.setOnAction(ev -> {
            if (info.downloadUrl() == null || info.downloadUrl().isBlank()) {
                showError("Téléchargement impossible", "Aucun fichier installable trouvé dans cette release.");
                return;
            }
            btnInstall.setDisable(true);
            progressBar.setVisible(true);
            progressBar.setManaged(true);
            progressLbl.setVisible(true);
            progressLbl.setManaged(true);
            progressLbl.setText("Téléchargement en cours...");

            Task<Boolean> downloadTask = new Task<>() {
                @Override
                protected Boolean call() throws Exception {
                    Path downloaded = updateService.downloadUpdate(info.downloadUrl(), pct ->
                            javafx.application.Platform.runLater(() -> progressBar.setProgress(pct)));
                    javafx.application.Platform.runLater(() -> progressLbl.setText("Application de la mise à jour..."));
                    return updateService.applyDownloadedUpdate(downloaded);
                }
            };

            downloadTask.setOnSucceeded(done -> {
                boolean shouldRestart = Boolean.TRUE.equals(downloadTask.getValue());
                if (shouldRestart) {
                    dialog.close();
                    shutdownResources();
                    javafx.application.Platform.exit();
                } else {
                    progressLbl.setText("Mise à jour téléchargée et extraite (mode développement : remplacement manuel requis).");
                    btnInstall.setDisable(false);
                }
            });

            downloadTask.setOnFailed(fail -> {
                Throwable ex = downloadTask.getException();
                LOGGER.log(Level.SEVERE, "Erreur lors du téléchargement de la mise à jour", ex);
                btnInstall.setDisable(false);
                progressLbl.setText("Erreur : " + (ex != null ? ex.getMessage() : "échec"));
                showError("Échec de la mise à jour", ex != null ? ex.getMessage() : "Erreur inconnue");
            });

            processingExecutor.submit(downloadTask);
        });

        layout.getChildren().addAll(header, notesArea, progressBar, progressLbl, btnInstall, btnOpenWeb);
        dialog.setScene(new Scene(layout, 480, 340));
        dialog.showAndWait();
    }

    private void showEarthworkAndStatsDialog() {
        if (triangles == null || triangles.isEmpty()) {
            showError("Analyse MNT impossible", "Veuillez charger au moins 3 points et générer le maillage TIN.");
            return;
        }

        TerrainAnalysisService.TerrainStats stats = terrainAnalysisService.computeStats(points, triangles);
        double initialZ = Math.round(stats.weightedMeanZ() * 1000.0) / 1000.0;
        final TerrainAnalysisService.EarthworkResult[] currentEarthwork = {
                terrainAnalysisService.computeEarthwork(triangles, initialZ)
        };

        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Cubatures (Déblai / Remblai) & Analyse MNT");

        VBox layout = new VBox(14);
        layout.setPadding(new Insets(20));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label title = new Label("Analyse MNT & Calcul des Cubatures");
        title.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #1e293b;");

        // Bloc 1 : Statistiques MNT
        double areaTotal = Math.max(1e-9, stats.totalArea2D());
        GridPane statsGrid = new GridPane();
        statsGrid.setHgap(18);
        statsGrid.setVgap(6);
        statsGrid.setStyle("-fx-background-color: #f8fafc; -fx-padding: 12; -fx-border-color: #e2e8f0; -fx-border-radius: 6; -fx-background-radius: 6;");

        statsGrid.addRow(0, new Label("Points / Triangles :"),
                new Label(stats.pointCount() + " points  |  " + stats.triangleCount() + " triangles TIN"));
        statsGrid.addRow(1, new Label("Surface 2D / 3D :"),
                new Label(String.format(java.util.Locale.US, "%.2f m² (%.4f ha)  |  3D : %.2f m²",
                        stats.totalArea2D(), stats.totalArea2D() / 10000.0, stats.totalArea3D())));
        statsGrid.addRow(2, new Label("Altitudes (Z) :"),
                new Label(String.format(java.util.Locale.US, "Min %.3f m  |  Max %.3f m  |  Moy. pondérée %.3f m",
                        stats.minZ(), stats.maxZ(), stats.weightedMeanZ())));
        statsGrid.addRow(3, new Label("Pentes (%) :"),
                new Label(String.format(java.util.Locale.US, "Min %.1f %%  |  Max %.1f %%  |  Moy. %.1f %%",
                        stats.minSlopePct(), stats.maxSlopePct(), stats.weightedMeanSlopePct())));
        statsGrid.addRow(4, new Label("Classes de pente :"),
                new Label(String.format(java.util.Locale.US, "<5%%: %.1f%%  |  5-15%%: %.1f%%  |  15-30%%: %.1f%%  |  >30%%: %.1f%%",
                        100.0 * stats.areaSlope0To5() / areaTotal,
                        100.0 * stats.areaSlope5To15() / areaTotal,
                        100.0 * stats.areaSlope15To30() / areaTotal,
                        100.0 * stats.areaSlopeAbove30() / areaTotal)));

        // Bloc 2 : Cubatures
        Label lblCut = new Label();
        lblCut.setStyle("-fx-font-weight: bold; -fx-text-fill: #c0392b;");
        Label lblFill = new Label();
        lblFill.setStyle("-fx-font-weight: bold; -fx-text-fill: #2980b9;");
        Label lblNet = new Label();
        lblNet.setStyle("-fx-font-weight: bold; -fx-text-fill: #1e293b;");
        Label lblBalanced = new Label();
        lblBalanced.setStyle("-fx-text-fill: #16a085; -fx-font-weight: bold;");

        Runnable refreshLabels = () -> {
            TerrainAnalysisService.EarthworkResult ew = currentEarthwork[0];
            lblCut.setText(String.format(java.util.Locale.US, "%.2f m³  (surface : %.2f m²)", ew.cutVolumeM3(), ew.cutAreaM2()));
            lblFill.setText(String.format(java.util.Locale.US, "%.2f m³  (surface : %.2f m²)", ew.fillVolumeM3(), ew.fillAreaM2()));
            String netSign = ew.netVolumeM3() >= 0 ? "Excédent déblai" : "Déficit (remblai requis)";
            lblNet.setText(String.format(java.util.Locale.US, "%+.2f m³  (%s)", ew.netVolumeM3(), netSign));
            lblBalanced.setText(String.format(java.util.Locale.US, "%.3f m", ew.balancedZ()));
        };
        refreshLabels.run();

        TextField zRefField = new TextField(String.format(java.util.Locale.US, "%.3f", initialZ));
        zRefField.setPrefWidth(110);

        Button btnCompute = new Button("Calculer");
        btnCompute.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnCompute.setOnAction(ev -> {
            try {
                double zRef = parseFrenchDouble(zRefField.getText());
                currentEarthwork[0] = terrainAnalysisService.computeEarthwork(triangles, zRef);
                refreshLabels.run();
            } catch (Exception ex) {
                showError("Cote invalide", "Veuillez saisir une altitude numérique valide (ex: 189.50).");
            }
        });

        Button btnBalance = new Button("⚖️ Cote d'équilibre");
        btnBalance.setOnAction(ev -> {
            double zEq = currentEarthwork[0].balancedZ();
            zRefField.setText(String.format(java.util.Locale.US, "%.4f", zEq));
            currentEarthwork[0] = terrainAnalysisService.computeEarthwork(triangles, zEq);
            refreshLabels.run();
        });

        HBox refRow = new HBox(10, new Label("Cote projet Z₀ (m) :"), zRefField, btnCompute, btnBalance);
        refRow.setAlignment(Pos.CENTER_LEFT);

        GridPane ewGrid = new GridPane();
        ewGrid.setHgap(18);
        ewGrid.setVgap(8);
        ewGrid.setStyle("-fx-background-color: #f1f5f9; -fx-padding: 12; -fx-border-color: #cbd5e1; -fx-border-radius: 6; -fx-background-radius: 6;");
        ewGrid.addRow(0, new Label("Déblai (Cut) :"), lblCut);
        ewGrid.addRow(1, new Label("Remblai (Fill) :"), lblFill);
        ewGrid.addRow(2, new Label("Bilan net (Déblai - Remblai) :"), lblNet);
        ewGrid.addRow(3, new Label("Cote d'équilibre (Déblai = Remblai) :"), lblBalanced);

        // Exports
        Button btnExportPdf = new Button("📄 Exporter Rapport PDF");
        btnExportPdf.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnExportPdf.setOnAction(ev -> {
            FileChooser chooser = createFileChooser(
                    "Exporter le rapport MNT & Cubatures (PDF)",
                    "rapport_cubatures.pdf",
                    new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf")
            );
            File dest = chooser.showSaveDialog(dialog);
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                pdfExportService.exportEarthworkToPdf(stats, currentEarthwork[0], dest.getAbsolutePath(), projectTitle, surveyorName);
                statusLabel.setText("Rapport cubatures PDF généré : " + dest.getName());
                showInfo("Export PDF réussi", "Rapport enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur export cubatures PDF", ex);
                showError("Erreur d'export PDF", ex.getMessage());
            }
        });

        Button btnExportCsv = new Button("📑 Exporter CSV");
        btnExportCsv.setOnAction(ev -> {
            FileChooser chooser = createFileChooser(
                    "Exporter le bilan MNT & Cubatures (CSV)",
                    "bilan_cubatures.csv",
                    new FileChooser.ExtensionFilter("Fichier CSV (*.csv)", "*.csv")
            );
            File dest = chooser.showSaveDialog(dialog);
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                TerrainAnalysisService.EarthworkResult ew = currentEarthwork[0];
                List<String> lines = List.of(
                        "INDICATEUR;VALEUR;UNITE",
                        "Points;" + stats.pointCount() + ";-",
                        "Triangles;" + stats.triangleCount() + ";-",
                        String.format(java.util.Locale.US, "Surface_2D;%.3f;m2", stats.totalArea2D()),
                        String.format(java.util.Locale.US, "Surface_3D;%.3f;m2", stats.totalArea3D()),
                        String.format(java.util.Locale.US, "Z_Min;%.4f;m", stats.minZ()),
                        String.format(java.util.Locale.US, "Z_Max;%.4f;m", stats.maxZ()),
                        String.format(java.util.Locale.US, "Z_Moyenne_Ponderee;%.4f;m", stats.weightedMeanZ()),
                        String.format(java.util.Locale.US, "Pente_Moyenne;%.2f;%%", stats.weightedMeanSlopePct()),
                        String.format(java.util.Locale.US, "Cote_Reference_Z0;%.4f;m", ew.referenceZ()),
                        String.format(java.util.Locale.US, "Cote_Equilibre;%.4f;m", ew.balancedZ()),
                        String.format(java.util.Locale.US, "Volume_Deblai;%.3f;m3", ew.cutVolumeM3()),
                        String.format(java.util.Locale.US, "Volume_Remblai;%.3f;m3", ew.fillVolumeM3()),
                        String.format(java.util.Locale.US, "Bilan_Net;%.3f;m3", ew.netVolumeM3()),
                        String.format(java.util.Locale.US, "Surface_Deblai;%.3f;m2", ew.cutAreaM2()),
                        String.format(java.util.Locale.US, "Surface_Remblai;%.3f;m2", ew.fillAreaM2())
                );
                Files.write(dest.toPath(), lines, java.nio.charset.StandardCharsets.UTF_8);
                statusLabel.setText("Bilan cubatures CSV exporté : " + dest.getName());
                showInfo("Export CSV réussi", "Bilan enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur export cubatures CSV", ex);
                showError("Erreur d'export CSV", ex.getMessage());
            }
        });

        HBox actions = new HBox(10, btnExportPdf, btnExportCsv);
        actions.setAlignment(Pos.CENTER_RIGHT);

        layout.getChildren().addAll(
                title,
                new Label("1. Synthèse du Modèle Numérique de Terrain (TIN)"),
                statsGrid,
                new Separator(),
                new Label("2. Cubatures par rapport à un plan horizontal"),
                refRow,
                ewGrid,
                actions
        );

        dialog.setScene(new Scene(layout, 580, 520));
        dialog.showAndWait();
    }

    private void showClosedLoopsSummaryDialog() {
        if (groupedPoints.isEmpty()) {
            showError("Aucun code disponible", "Importez des points contenant des codes de liaison.");
            return;
        }
        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Surfaces & Périmètres des Polygones / Codes");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(18));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label header = new Label("Surfaces 2D & Périmètres par Code (≥ 3 points)");
        header.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");

        TextArea areaReport = new TextArea();
        areaReport.setEditable(false);
        areaReport.setStyle("-fx-font-family: 'Consolas', 'Monospaced'; -fx-font-size: 12px;");
        areaReport.setPrefHeight(280);

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-18s | %-6s | %-14s | %-12s | %-13s | %-13s%n",
                "CODE", "POINTS", "SURFACE (m2)", "HECTARES", "PERIM. 2D (m)", "PERIM. 3D (m)"));
        sb.append("-".repeat(88)).append("\n");

        int count = 0;
        for (String desc : groupedPoints.keySet().stream().sorted().toList()) {
            if (desc == null || desc.isBlank()) continue;
            List<Point> pts = groupedPoints.get(desc);
            if (pts == null || pts.size() < 3) continue;
            TerrainAnalysisService.PolygonMetrics pm = TerrainAnalysisService.computePolygonMetrics(pts);
            String tag = closedLoops.contains(desc) ? " [Loop]" : "";
            sb.append(String.format(java.util.Locale.US, "%-18s | %-6d | %14.2f | %12.4f | %13.2f | %13.2f%n",
                    desc + tag, pts.size(), pm.area2DM2(), pm.area2DM2() / 10000.0, pm.perimeter2DM(), pm.perimeter3DM()));
            count++;
        }
        if (count == 0) {
            sb.append("Aucun code ne contient au moins 3 points.\n");
        }
        areaReport.setText(sb.toString());

        Button btnClose = new Button("Fermer");
        btnClose.setOnAction(e -> dialog.close());
        layout.getChildren().addAll(header, areaReport, btnClose);
        dialog.setScene(new Scene(layout, 760, 390));
        dialog.showAndWait();
    }

    private void showProfileDialog(List<Point> initialAlignment, String initialTitle) {
        if (triangles == null || triangles.isEmpty()) {
            showError("Profil impossible", "Veuillez charger au moins 3 points et générer le maillage TIN.");
            return;
        }

        List<String> validCodes = groupedPoints.entrySet().stream()
                .filter(e -> e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null && e.getValue().size() >= 2)
                .map(java.util.Map.Entry::getKey)
                .sorted()
                .toList();

        List<Point> activeAlignment = initialAlignment;
        String activeTitle = initialTitle != null ? initialTitle : "Profil en long";
        if ((activeAlignment == null || activeAlignment.size() < 2) && !axes.isEmpty()) {
            AlignmentAxis firstAxis = axes.get(0);
            activeAlignment = firstAxis.getVertices();
            activeTitle = "Axe : " + firstAxis.getName();
        } else if ((activeAlignment == null || activeAlignment.size() < 2) && !validCodes.isEmpty()) {
            String firstCode = validCodes.get(0);
            activeAlignment = groupedPoints.get(firstCode);
            activeTitle = "Axe : " + firstCode;
        }
        if (activeAlignment == null || activeAlignment.size() < 2) {
            showInfo("Tracer un profil", "Utilisez l'outil '📈 Profil' dans la barre d'outils pour cliquer au moins 2 sommets sur le plan (double-clic pour terminer).");
            return;
        }

        final ProfileService.ProfileResult[] currentProfile = {
                profileService.computeProfile(activeAlignment, triangles, spatialIndex.isEmpty() ? null : spatialIndex)
        };
        final ProfileService.ProfileResult[] projectProfile = {
                (comparisonTriangles != null && !comparisonTriangles.isEmpty())
                        ? profileService.computeProfile(activeAlignment, comparisonTriangles)
                        : null
        };
        final String[] currentTitle = { activeTitle };

        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Profil en Long Topographique");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(18));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label summaryLbl = new Label();
        summaryLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0f172a;");

        Label hoverLbl = new Label("Survolez le graphique pour lire les cotes exactes.");
        hoverLbl.setStyle("-fx-text-fill: #475569; -fx-font-family: 'Consolas', 'Monospaced';");

        Canvas chartCanvas = new Canvas(740, 320);

        Runnable drawProfileChart = () -> {
            ProfileService.ProfileResult prof = currentProfile[0];
            GraphicsContext gc = chartCanvas.getGraphicsContext2D();
            double cw = chartCanvas.getWidth(), ch = chartCanvas.getHeight();
            gc.clearRect(0, 0, cw, ch);
            gc.setFill(Color.web("#f8fafc"));
            gc.fillRect(0, 0, cw, ch);

            if (prof.samples().size() < 2) {
                summaryLbl.setText("Aucun segment du tracé ne croise le maillage TIN.");
                return;
            }
            summaryLbl.setText(String.format(java.util.Locale.US,
                    "%s  |  Longueur 2D : %.2f m  |  3D : %.2f m  |  Z min/max : %.3f / %.3f m  |  Dénivelé : +%.2f / -%.2f m",
                    currentTitle[0], prof.totalLength2D(), prof.totalLength3D(), prof.minZ(), prof.maxZ(), prof.totalAscent(), prof.totalDescent()));

            double padL = 65, padR = 25, padT = 20, padB = 35;
            double plotW = cw - padL - padR, plotH = ch - padT - padB;
            double minD = prof.samples().get(0).distance();
            double maxD = Math.max(minD + 1e-3, prof.samples().get(prof.samples().size() - 1).distance());
            ProfileService.ProfileResult projProf = projectProfile[0];
            boolean hasProj = projProf != null && projProf.samples().size() >= 2;
            double overallMinZ = hasProj ? Math.min(prof.minZ(), projProf.minZ()) : prof.minZ();
            double overallMaxZ = hasProj ? Math.max(prof.maxZ(), projProf.maxZ()) : prof.maxZ();
            double zPad = Math.max(0.5, (overallMaxZ - overallMinZ) * 0.15);
            double zLow = overallMinZ - zPad, zHigh = overallMaxZ + zPad;

            gc.setStroke(Color.web("#e2e8f0"));
            gc.setLineWidth(1.0);
            gc.setFill(Color.web("#64748b"));
            gc.setFont(Font.font("Segoe UI", 10));
            for (int i = 0; i <= 5; i++) {
                double f = i / 5.0;
                double y = padT + (1.0 - f) * plotH;
                gc.strokeLine(padL, y, padL + plotW, y);
                gc.fillText(String.format(java.util.Locale.US, "%.2fm", zLow + f * (zHigh - zLow)), 8, y + 4);

                double x = padL + f * plotW;
                gc.strokeLine(x, padT, x, padT + plotH);
                gc.fillText(String.format(java.util.Locale.US, "%.1fm", minD + f * (maxD - minD)), x - 14, ch - 12);
            }

            // Fill under curve
            double[] xs = new double[prof.samples().size() + 2];
            double[] ys = new double[prof.samples().size() + 2];
            for (int i = 0; i < prof.samples().size(); i++) {
                ProfileService.ProfileSample s = prof.samples().get(i);
                xs[i] = padL + ((s.distance() - minD) / (maxD - minD)) * plotW;
                ys[i] = padT + (1.0 - (s.z() - zLow) / (zHigh - zLow)) * plotH;
            }
            xs[prof.samples().size()] = xs[prof.samples().size() - 1];
            ys[prof.samples().size()] = padT + plotH;
            xs[prof.samples().size() + 1] = xs[0];
            ys[prof.samples().size() + 1] = padT + plotH;

            gc.setFill(Color.web("#0ea5e9", 0.22));
            gc.fillPolygon(xs, ys, xs.length);

            gc.setStroke(Color.web("#0284c7"));
            gc.setLineWidth(2.2);
            for (int i = 0; i < prof.samples().size() - 1; i++) {
                gc.strokeLine(xs[i], ys[i], xs[i + 1], ys[i + 1]);
            }

            gc.setFill(Color.web("#7c3aed"));
            for (int i = 0; i < prof.samples().size(); i++) {
                gc.fillOval(xs[i] - 2.5, ys[i] - 2.5, 5, 5);
            }

            if (hasProj) {
                gc.setStroke(Color.web("#dc2626"));
                gc.setLineWidth(2.0);
                gc.setLineDashes(6.0, 4.0);
                for (int i = 0; i < projProf.samples().size() - 1; i++) {
                    ProfileService.ProfileSample a = projProf.samples().get(i);
                    ProfileService.ProfileSample b = projProf.samples().get(i + 1);
                    double x1 = padL + ((a.distance() - minD) / (maxD - minD)) * plotW;
                    double y1 = padT + (1.0 - (a.z() - zLow) / (zHigh - zLow)) * plotH;
                    double x2 = padL + ((b.distance() - minD) / (maxD - minD)) * plotW;
                    double y2 = padT + (1.0 - (b.z() - zLow) / (zHigh - zLow)) * plotH;
                    gc.strokeLine(x1, y1, x2, y2);
                }
                gc.setLineDashes(null);
                gc.setFill(Color.web("#dc2626"));
                gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));
                gc.fillText("TN (bleu)  vs  Projet : " + (comparisonSurfaceName != null ? comparisonSurfaceName : "Surface Projet") + " (rouge pointillé)", padL + 8, padT + 14);
            }
        };

        chartCanvas.setOnMouseMoved(ev -> {
            ProfileService.ProfileResult prof = currentProfile[0];
            if (prof.samples().size() < 2) return;
            double padL = 65, padR = 25;
            double plotW = chartCanvas.getWidth() - padL - padR;
            double minD = prof.samples().get(0).distance();
            double maxD = Math.max(minD + 1e-3, prof.samples().get(prof.samples().size() - 1).distance());
            double frac = Math.max(0, Math.min(1, (ev.getX() - padL) / plotW));
            double targetD = minD + frac * (maxD - minD);

            ProfileService.ProfileSample nearest = prof.samples().get(0);
            double best = Math.abs(nearest.distance() - targetD);
            for (ProfileService.ProfileSample s : prof.samples()) {
                double diff = Math.abs(s.distance() - targetD);
                if (diff < best) {
                    best = diff;
                    nearest = s;
                }
            }
            hoverLbl.setText(String.format(java.util.Locale.US,
                    "d = %.2f m  |  Z = %.3f m  |  X = %.3f  |  Y = %.3f  |  Pente = %+.2f %%",
                    nearest.distance(), nearest.z(), nearest.x(), nearest.y(), nearest.slopePctFromPrev()));
        });

        HBox topRow = new HBox(10);
        topRow.setAlignment(Pos.CENTER_LEFT);
        ComboBox<String> codeSelector = new ComboBox<>();
        for (AlignmentAxis ax : axes) {
            codeSelector.getItems().add("[Axe] " + ax.getName());
        }
        codeSelector.getItems().addAll(validCodes);
        codeSelector.setPromptText("Choisir un axe...");
        codeSelector.setOnAction(ev -> {
            String sel = codeSelector.getValue();
            if (sel == null) return;
            List<Point> chosenPts = null;
            if (sel.startsWith("[Axe] ")) {
                String axName = sel.substring(6);
                chosenPts = axes.stream().filter(a -> axName.equals(a.getName())).findFirst().map(AlignmentAxis::getVertices).orElse(null);
            } else {
                chosenPts = groupedPoints.get(sel);
            }
            if (chosenPts != null && chosenPts.size() >= 2) {
                currentTitle[0] = sel;
                currentProfile[0] = profileService.computeProfile(chosenPts, triangles, spatialIndex.isEmpty() ? null : spatialIndex);
                projectProfile[0] = (comparisonTriangles != null && !comparisonTriangles.isEmpty())
                        ? profileService.computeProfile(chosenPts, comparisonTriangles)
                        : null;
                drawProfileChart.run();
            }
        });
        topRow.getChildren().addAll(new Label("Axe prédéfini :"), codeSelector, summaryLbl);

        Button btnExportPdf = new Button("📄 Exporter Profil PDF");
        btnExportPdf.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnExportPdf.setOnAction(ev -> {
            FileChooser chooser = createFileChooser("Exporter le profil en long (PDF)", "profil_long.pdf",
                    new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf"));
            File dest = chooser.showSaveDialog(dialog);
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                pdfExportService.exportProfileToPdf(currentProfile[0], projectProfile[0], comparisonSurfaceName,
                        currentTitle[0], dest.getAbsolutePath(), projectTitle, surveyorName);
                statusLabel.setText("Profil PDF exporté : " + dest.getName());
                showInfo("Export PDF réussi", "Profil enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur export profil PDF", ex);
                showError("Erreur d'export PDF", ex.getMessage());
            }
        });

        Button btnExportCsv = new Button("📑 Exporter Profil CSV");
        btnExportCsv.setOnAction(ev -> {
            FileChooser chooser = createFileChooser("Exporter le profil en long (CSV)", "profil_long.csv",
                    new FileChooser.ExtensionFilter("Fichier CSV (*.csv)", "*.csv"));
            File dest = chooser.showSaveDialog(dialog);
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                List<String> lines = new ArrayList<>();
                lines.add("DISTANCE_M;X;Y;Z_M;PENTE_PCT");
                for (ProfileService.ProfileSample s : currentProfile[0].samples()) {
                    lines.add(String.format(java.util.Locale.US, "%.4f;%.4f;%.4f;%.4f;%.2f",
                            s.distance(), s.x(), s.y(), s.z(), s.slopePctFromPrev()));
                }
                Files.write(dest.toPath(), lines, java.nio.charset.StandardCharsets.UTF_8);
                statusLabel.setText("Profil CSV exporté : " + dest.getName());
                showInfo("Export CSV réussi", "Profil enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur export profil CSV", ex);
                showError("Erreur d'export CSV", ex.getMessage());
            }
        });

        HBox actions = new HBox(10, btnExportPdf, btnExportCsv);
        actions.setAlignment(Pos.CENTER_RIGHT);

        drawProfileChart.run();
        layout.getChildren().addAll(topRow, chartCanvas, hoverLbl, actions);
        dialog.setScene(new Scene(layout, 780, 480));
        dialog.showAndWait();
    }

    private void showMntComparisonDialog() {
        if (triangles == null || triangles.isEmpty()) {
            showError("Comparaison impossible", "Chargez d'abord le Terrain Naturel (TN) et calculez son maillage TIN.");
            return;
        }

        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Comparaison de 2 MNT : Terrain Naturel (TN) vs Projet");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(18));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        Label title = new Label("Comparaison Différentielle MNT (TN vs Projet)");
        title.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #1e293b;");

        Label projSurfaceLbl = new Label();
        projSurfaceLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0f172a;");

        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(8);
        grid.setStyle("-fx-background-color: #f8fafc; -fx-padding: 12; -fx-border-color: #cbd5e1; -fx-border-radius: 6; -fx-background-radius: 6;");

        Label lblOverlap = new Label("---");
        Label lblCut = new Label("---");
        lblCut.setStyle("-fx-font-weight: bold; -fx-text-fill: #dc2626;");
        Label lblFill = new Label("---");
        lblFill.setStyle("-fx-font-weight: bold; -fx-text-fill: #2563eb;");
        Label lblNeutral = new Label("---");
        Label lblNet = new Label("---");
        lblNet.setStyle("-fx-font-weight: bold; -fx-text-fill: #0f172a;");
        Label lblDeltaStats = new Label("---");

        grid.addRow(0, new Label("Recouvrement commun :"), lblOverlap);
        grid.addRow(1, new Label("Déblai (TN > Projet) :"), lblCut);
        grid.addRow(2, new Label("Remblai (Projet > TN) :"), lblFill);
        grid.addRow(3, new Label("Surface neutre (± 2 cm) :"), lblNeutral);
        grid.addRow(4, new Label("Bilan net (Déblai - Remblai) :"), lblNet);
        grid.addRow(5, new Label("Écarts ΔZ (min / moy / max) :"), lblDeltaStats);

        Button btnShowDeltaMap = new Button("🎨 Afficher Carte ΔZ");
        Button btnExportPdf = new Button("📄 Exporter Rapport PDF");
        Button btnClear = new Button("✖ Retirer Projet");

        Runnable refreshView = () -> {
            boolean hasComp = lastSurfaceComparison != null && lastSurfaceComparison.overlapAreaM2() > 0;
            btnShowDeltaMap.setDisable(!hasComp);
            btnExportPdf.setDisable(!hasComp);
            btnClear.setDisable(comparisonTriangles == null);
            if (comparisonTriangles == null) {
                projSurfaceLbl.setText("Surface Projet : Aucune chargée (TN actif : " + triangles.size() + " triangles)");
                lblOverlap.setText("---");
                lblCut.setText("---");
                lblFill.setText("---");
                lblNeutral.setText("---");
                lblNet.setText("---");
                lblDeltaStats.setText("---");
                return;
            }
            projSurfaceLbl.setText("Surface Projet : " + comparisonSurfaceName + " (" + comparisonTriangles.size() + " triangles)");
            TerrainAnalysisService.SurfaceComparisonResult r = lastSurfaceComparison;
            if (r == null || r.overlapAreaM2() <= 0) {
                lblOverlap.setText("0.00 m² (aucun recouvrement avec le TN actif)");
                return;
            }
            lblOverlap.setText(String.format(java.util.Locale.US, "%.2f m² (%.4f ha)", r.overlapAreaM2(), r.overlapAreaM2() / 10000.0));
            lblCut.setText(String.format(java.util.Locale.US, "%.2f m³  (surface : %.2f m²)", r.cutVolumeM3(), r.cutAreaM2()));
            lblFill.setText(String.format(java.util.Locale.US, "%.2f m³  (surface : %.2f m²)", r.fillVolumeM3(), r.fillAreaM2()));
            lblNeutral.setText(String.format(java.util.Locale.US, "%.2f m²", r.neutralAreaM2()));
            String netSign = r.netVolumeM3() >= 0 ? "Excédent déblai" : "Apport remblai";
            lblNet.setText(String.format(java.util.Locale.US, "%+.2f m³  (%s)", r.netVolumeM3(), netSign));
            lblDeltaStats.setText(String.format(java.util.Locale.US, "%+.3f m  /  %+.3f m  /  %+.3f m",
                    r.minDeltaZ(), r.meanDeltaZ(), r.maxDeltaZ()));
        };

        Button btnLoadProjectSurface = new Button("📂 Charger Surface Projet (CSV / .tcg.json)...");
        btnLoadProjectSurface.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnLoadProjectSurface.setOnAction(ev -> {
            FileChooser chooser = createFileChooser(
                    "Charger le MNT Projet à comparer au TN",
                    null,
                    new FileChooser.ExtensionFilter("Surfaces (*.csv, *.txt, *.xyz, *.tcg.json, *.json)", "*.csv", "*.txt", "*.xyz", "*.tcg.json", "*.json")
            );
            File file = chooser.showOpenDialog(dialog);
            if (file == null) return;
            lastDirectory = file.getParentFile();
            try {
                List<Triangle> loadedTris;
                if (file.getName().toLowerCase().endsWith(".json")) {
                    Project proj = projectMapper.readValue(file, Project.class);
                    if (proj.getTriangles() != null && !proj.getTriangles().isEmpty()) {
                        loadedTris = proj.getTriangles();
                    } else if (proj.getPoints() != null && proj.getPoints().size() >= 3) {
                        loadedTris = triangulationService.triangulateWithReport(proj.getPoints(), maxTinEdgeLength).triangles();
                    } else {
                        showError("Surface invalide", "Le projet sélectionné ne contient pas assez de points.");
                        return;
                    }
                } else {
                    List<Point> projPts = csvService.readPoints(file.getAbsolutePath());
                    if (projPts.size() < 3) {
                        showError("Surface invalide", "Au moins 3 points sont nécessaires dans " + file.getName());
                        return;
                    }
                    loadedTris = triangulationService.triangulateWithReport(projPts, maxTinEdgeLength).triangles();
                }
                comparisonTriangles = loadedTris;
                comparisonSurfaceName = file.getName();
                lastSurfaceComparison = terrainAnalysisService.compareSurfaces(triangles, comparisonTriangles);
                refreshView.run();
                if (statusLabel != null && lastSurfaceComparison.overlapAreaM2() > 0) {
                    statusLabel.setText(String.format(java.util.Locale.US,
                            "Comparaison TN/%s : Déblai %.2f m³ | Remblai %.2f m³ | Net %+.2f m³",
                            comparisonSurfaceName, lastSurfaceComparison.cutVolumeM3(), lastSurfaceComparison.fillVolumeM3(), lastSurfaceComparison.netVolumeM3()));
                }
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur lors du chargement de la surface Projet", ex);
                showError("Erreur de chargement", ex.getMessage());
            }
        });

        btnShowDeltaMap.setOnAction(ev -> {
            showShading = true;
            shadingPalette = "Écarts ΔZ (TN/Projet)";
            if (paletteBox != null) paletteBox.setValue("Écarts ΔZ (TN/Projet)");
            redraw();
            dialog.close();
        });

        btnExportPdf.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnExportPdf.setOnAction(ev -> {
            FileChooser chooser = createFileChooser(
                    "Exporter le rapport comparatif TN vs Projet (PDF)",
                    "comparaison_mnt.pdf",
                    new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf")
            );
            File dest = chooser.showSaveDialog(dialog);
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                pdfExportService.exportSurfaceComparisonToPdf(lastSurfaceComparison, comparisonSurfaceName, dest.getAbsolutePath(), projectTitle, surveyorName);
                statusLabel.setText("Rapport comparatif MNT exporté : " + dest.getName());
                showInfo("Export PDF réussi", "Rapport enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur export comparaison MNT PDF", ex);
                showError("Erreur d'export PDF", ex.getMessage());
            }
        });

        btnClear.setOnAction(ev -> {
            comparisonTriangles = null;
            comparisonSurfaceName = null;
            lastSurfaceComparison = null;
            if ("Écarts ΔZ (TN/Projet)".equals(shadingPalette)) {
                shadingPalette = "Terrain";
                if (paletteBox != null) paletteBox.setValue("Terrain");
            }
            refreshView.run();
            redraw();
        });

        refreshView.run();
        HBox topActions = new HBox(10, btnLoadProjectSurface, btnClear);
        topActions.setAlignment(Pos.CENTER_LEFT);
        HBox bottomActions = new HBox(10, btnShowDeltaMap, btnExportPdf);
        bottomActions.setAlignment(Pos.CENTER_RIGHT);

        layout.getChildren().addAll(title, projSurfaceLbl, topActions, grid, bottomActions);
        dialog.setScene(new Scene(layout, 620, 420));
        dialog.showAndWait();
    }

    private void showAddPointDialog(double prefillX, double prefillY, double prefillZ) {
        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Ajouter un Point Topographique");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(18));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        int nextNum = (points != null ? points.size() : 0) + 1;
        TextField idField = new TextField("P" + nextNum);
        TextField descField = new TextField("TN");
        TextField xField = new TextField(String.format(java.util.Locale.US, "%.3f", prefillX));
        TextField yField = new TextField(String.format(java.util.Locale.US, "%.3f", prefillY));
        TextField zField = new TextField(String.format(java.util.Locale.US, "%.4f", prefillZ));

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.addRow(0, new Label("ID :"), idField);
        grid.addRow(1, new Label("Code / Groupe :"), descField);
        grid.addRow(2, new Label("X (m) :"), xField);
        grid.addRow(3, new Label("Y (m) :"), yField);
        grid.addRow(4, new Label("Z (Alt m) :"), zField);

        Button btnAdd = new Button("➕ Ajouter au levé");
        btnAdd.setMaxWidth(Double.MAX_VALUE);
        btnAdd.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnAdd.setOnAction(ev -> {
            try {
                double x = parseFrenchDouble(xField.getText());
                double y = parseFrenchDouble(yField.getText());
                double z = parseFrenchDouble(zField.getText());
                String id = idField.getText() != null && !idField.getText().isBlank() ? idField.getText().trim() : "P" + nextNum;
                String desc = descField.getText() != null ? descField.getText().trim() : "";

                if (points == null) points = new ArrayList<>();
                pushUndoSnapshot();
                Point np = new Point(id, x, y, z, desc);
                points.add(np);
                selectEntity(np);
                refreshAfterEdit("Point " + id + " ajouté (Z=" + String.format(java.util.Locale.US, "%.3f", z) + " m).");
                dialog.close();
            } catch (Exception ex) {
                showError("Coordonnées invalides", "Veuillez saisir des valeurs numériques valides pour X, Y et Z.");
            }
        });

        layout.getChildren().addAll(grid, btnAdd);
        dialog.setScene(new Scene(layout, 340, 260));
        dialog.showAndWait();
    }

    private void showQaAuditDialog() {
        if (points == null || points.isEmpty()) {
            showError("Audit impossible", "Aucun point topographique chargé.");
            return;
        }
        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Audit Qualité du Levé (QA / QC)");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(18));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        TextField thresholdField = new TextField("1.50");
        thresholdField.setPrefWidth(70);
        Button btnRecompute = new Button("🔍 Analyser");
        btnRecompute.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");

        TextArea reportArea = new TextArea();
        reportArea.setEditable(false);
        reportArea.setStyle("-fx-font-family: 'Consolas', 'Monospaced'; -fx-font-size: 12px;");
        reportArea.setPrefHeight(300);

        Button btnCleanDuplicates = new Button("🧹 Supprimer les doublons XY");
        btnCleanDuplicates.setStyle("-fx-background-color: #f59e0b; -fx-text-fill: white; -fx-font-weight: bold;");

        final TerrainQaService.QaReport[] currentReport = new TerrainQaService.QaReport[1];
        Runnable runAudit = () -> {
            double thr = 1.5;
            try {
                thr = Math.max(0.1, parseFrenchDouble(thresholdField.getText()));
            } catch (Exception ignored) {}
            TerrainQaService.QaReport rep = terrainQaService.audit(points, triangles, thr, 5.0);
            currentReport[0] = rep;
            btnCleanDuplicates.setDisable(rep.duplicates().isEmpty());

            StringBuilder sb = new StringBuilder();
            sb.append(String.format(java.util.Locale.US, "AUDIT TOPOGRAPHIQUE : %d points  |  %d triangles TIN%n",
                    rep.totalPoints(), rep.totalTriangles()));
            sb.append("===================================================================\n\n");

            sb.append("1. DOUBLONS XY (tolérance <= 1 cm) : ").append(rep.duplicates().size()).append("\n");
            for (TerrainQaService.DuplicatePair dp : rep.duplicates()) {
                sb.append(String.format(java.util.Locale.US, "   - %s vs %s : dist=%.4fm | ΔZ=%+.3fm%n",
                        dp.first().getId(), dp.duplicate().getId(), dp.distanceXY(), dp.deltaZ()));
            }
            if (rep.duplicates().isEmpty()) sb.append("   Aucun doublon XY détecté.\n");

            sb.append("\n2. ANOMALIES ALTIMETRIQUES / OUTLIERS Z (>= ").append(String.format(java.util.Locale.US, "%.2f m", thr)).append(" vs voisins TIN) : ")
                    .append(rep.outliers().size()).append("\n");
            for (TerrainQaService.ElevationOutlier out : rep.outliers()) {
                sb.append(String.format(java.util.Locale.US, "   - Point %s [%s] : Z=%.3fm | Moy. voisins=%.3fm | Écart=%+.3fm (%d voisins)%n",
                        out.point().getId(), out.point().getDescription(), out.point().getZ(),
                        out.neighborMeanZ(), out.deviationZ(), out.neighborCount()));
            }
            if (rep.outliers().isEmpty()) sb.append("   Aucun pic ou trou aberrant détecté.\n");

            sb.append("\n3. TRIANGLES EFFILES / DEGENERES (angle < 5°) : ").append(rep.slivers().size()).append("\n");
            int shown = 0;
            for (TerrainQaService.DegenerateTriangle sl : rep.slivers()) {
                if (shown++ >= 15) {
                    sb.append("   ... et ").append(rep.slivers().size() - 15).append(" autres triangles.\n");
                    break;
                }
                sb.append(String.format(java.util.Locale.US, "   - (%s, %s, %s) : angle min=%.2f° | aire=%.4f m²%n",
                        sl.triangle().getP1().getId(), sl.triangle().getP2().getId(), sl.triangle().getP3().getId(),
                        sl.minAngleDeg(), sl.area2D()));
            }
            if (rep.slivers().isEmpty()) sb.append("   Maillage TIN géométriquement sain.\n");

            reportArea.setText(sb.toString());
        };

        btnRecompute.setOnAction(ev -> runAudit.run());
        btnCleanDuplicates.setOnAction(ev -> {
            TerrainQaService.QaReport rep = currentReport[0];
            if (rep == null || rep.duplicates().isEmpty()) return;
            pushUndoSnapshot();
            java.util.Set<Point> toRemove = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (TerrainQaService.DuplicatePair dp : rep.duplicates()) {
                toRemove.add(dp.duplicate());
            }
            points.removeIf(toRemove::contains);
            selectEntity(null);
            refreshAfterEdit("🧹 " + toRemove.size() + " doublon(s) supprimé(s) du levé.");
            runAudit.run();
        });

        runAudit.run();
        HBox topBar = new HBox(10, new Label("Seuil outlier Z (m) :"), thresholdField, btnRecompute, btnCleanDuplicates);
        topBar.setAlignment(Pos.CENTER_LEFT);
        layout.getChildren().addAll(topBar, reportArea);
        dialog.setScene(new Scene(layout, 700, 420));
        dialog.showAndWait();
    }

    private void applyDraftingStyle(DraftingStyle style) {
        if (style == null) return;
        currentDraftingStyle = style;
        switch (style) {
            case STANDARD -> {
                showShading = true; shadingPalette = "Terrain"; shadingOpacity = 0.7; tinLineOpacity = 0.3;
                showMajorContours = true; showMinorContours = true; showMajorContourLabels = true;
                showAltitudes = true; showDescriptions = true; showPointIds = true;
                showBlocks = true; showDimensions = true;
            }
            case PLAN_MASSE -> {
                showShading = true; shadingPalette = "Gris Technique"; shadingOpacity = 0.25; tinLineOpacity = 0.1;
                showMajorContours = true; showMinorContours = false; showMajorContourLabels = true;
                showAltitudes = true; showDescriptions = false; showPointIds = false;
                showBlocks = true; showDimensions = true;
            }
            case VRD_RECOLEMENT -> {
                showShading = true; shadingPalette = "Pentes (%)"; shadingOpacity = 0.45; tinLineOpacity = 0.25;
                showMajorContours = true; showMinorContours = true; showMajorContourLabels = true;
                showAltitudes = true; showDescriptions = true; showPointIds = true;
                showBlocks = true; showDimensions = true;
            }
            case CADASTRE -> {
                showShading = false; tinLineOpacity = 0.05;
                showMajorContours = true; showMinorContours = false; showMajorContourLabels = false;
                showAltitudes = false; showDescriptions = true; showPointIds = true;
                showBlocks = true; showDimensions = true;
            }
        }
        syncControlsFromState();
        redraw();
        if (statusLabel != null) {
            statusLabel.setText("Style de dessin appliqué : " + style.getDisplayName());
        }
    }

    private void drawCanvasBlockSymbol(GraphicsContext gc, TopoBlockType blk, double sx, double sy) {
        Color col = Color.web(blk.getDefaultHexColor());
        gc.setStroke(col);
        gc.setLineWidth(1.5);
        switch (blk) {
            case BORNE -> {
                gc.setFill(Color.web("#ffffff", 0.85));
                gc.fillRect(sx - 5, sy - 5, 10, 10);
                gc.strokeRect(sx - 5, sy - 5, 10, 10);
                gc.strokeLine(sx - 5, sy, sx + 5, sy);
                gc.strokeLine(sx, sy - 5, sx, sy + 5);
            }
            case REGARD -> {
                gc.setFill(Color.web("#dbeafe", 0.75));
                gc.fillOval(sx - 5, sy - 5, 10, 10);
                gc.strokeOval(sx - 5, sy - 5, 10, 10);
                gc.strokeLine(sx - 3.5, sy - 3.5, sx + 3.5, sy + 3.5);
                gc.strokeLine(sx - 3.5, sy + 3.5, sx + 3.5, sy - 3.5);
            }
            case POTEAU -> {
                gc.strokeOval(sx - 4.5, sy - 4.5, 9, 9);
                gc.setFill(col);
                gc.fillOval(sx - 2, sy - 2, 4, 4);
            }
            case ARBRE -> {
                gc.setFill(Color.web("#bbf7d0", 0.55));
                gc.fillOval(sx - 8, sy - 8, 16, 16);
                gc.strokeOval(sx - 8, sy - 8, 16, 16);
                gc.fillOval(sx - 1.5, sy - 1.5, 3, 3);
            }
            default -> {
                gc.strokePolygon(new double[]{sx, sx - 5, sx + 5}, new double[]{sy - 5, sy + 4, sy + 4}, 3);
            }
        }
    }

    private PdfExportService.DraftingOptions buildDraftingOptions() {
        TerrainAnalysisService.TerrainStats stats = (triangles != null && !triangles.isEmpty())
                ? terrainAnalysisService.computeStats(points, triangles)
                : null;
        TerrainAnalysisService.EarthworkResult ew = (stats != null)
                ? terrainAnalysisService.computeEarthwork(triangles, stats.weightedMeanZ())
                : null;
        return new PdfExportService.DraftingOptions(
                clientName, planNumber, planRevision, cartoucheNotes,
                showBlocks, showDimensions, includePointTable, includeVolumeTable,
                stats, ew, lastSurfaceComparison, dimensions
        );
    }

    private void showLayoutAndPrintDialog() {
        if (workspaceTabPane != null) {
            Tab current = workspaceTabPane.getSelectionModel().getSelectedItem();
            if (current == null || current == modelTab || current == addLayoutTab) {
                for (Tab t : workspaceTabPane.getTabs()) {
                    if (t != modelTab && t != addLayoutTab) {
                        workspaceTabPane.getSelectionModel().select(t);
                        break;
                    }
                }
            }
            Runnable ref = layoutTabRefreshers.get(workspaceTabPane.getSelectionModel().getSelectedItem());
            if (ref != null) ref.run();
        }
    }

    private void initializeDefaultLayoutTabs() {
        layoutConfigs.clear();
        layoutTabRefreshers.clear();
        layoutConfigTabs.clear();
        layoutPaperSpaces.clear();
        layoutToolbarSyncers.clear();
        if (workspaceTabPane != null) {
            workspaceTabPane.getTabs().setAll(modelTab, addLayoutTab);
        }
        addLayoutTabInternal(new LayoutSheetConfig("Mise en page 1", "A3", true, 500.0, "TOPO-01"), false);
        addLayoutTabInternal(new LayoutSheetConfig("Mise en page 2", "A2", true, 200.0, "TOPO-02"), true);
    }

    private void rebuildLayoutTabs(List<LayoutSheetConfig> savedLayouts) {
        if (savedLayouts == null || savedLayouts.isEmpty()) {
            initializeDefaultLayoutTabs();
            return;
        }
        layoutConfigs.clear();
        layoutTabRefreshers.clear();
        layoutConfigTabs.clear();
        layoutPaperSpaces.clear();
        layoutToolbarSyncers.clear();
        if (workspaceTabPane != null) {
            workspaceTabPane.getTabs().setAll(modelTab, addLayoutTab);
        }
        for (int i = 0; i < savedLayouts.size(); i++) {
            addLayoutTabInternal(savedLayouts.get(i), i > 0);
        }
    }

    private void refreshActiveLayoutTab() {
        if (workspaceTabPane == null) return;
        Tab sel = workspaceTabPane.getSelectionModel().getSelectedItem();
        if (sel != null && sel != modelTab && sel != addLayoutTab) {
            Runnable r = layoutTabRefreshers.get(sel);
            if (r != null) r.run();
        }
    }

    private Tab addLayoutTabInternal(LayoutSheetConfig cfg, boolean closable) {
        layoutConfigs.add(cfg);
        Tab tab = new Tab(cfg.getName());
        tab.setClosable(closable);
        layoutConfigTabs.put(cfg, tab);

        BorderPane layoutRoot = new BorderPane();
        layoutRoot.setStyle("-fx-background-color: #e5e7eb; -fx-font-family: 'Segoe UI';");

        PaperSpaceCanvas paperSpace = new PaperSpaceCanvas(cfg);
        layoutPaperSpaces.put(cfg, paperSpace);

        Runnable syncToolbarFromCfg = () -> {
            tab.setText(cfg.getName());
            if (cfg == getSelectedLayoutConfigOrFirst()) {
                syncContextualLayoutRibbon();
            }
        };
        layoutToolbarSyncers.put(cfg, syncToolbarFromCfg);

        Runnable syncAndDraw = () -> {
            paperSpace.setSceneData(buildPaperSpaceSceneData());
            if (cfg == getSelectedLayoutConfigOrFirst()) {
                syncContextualLayoutRibbon();
            }
        };

        // Live TCG Pro HUD status strip at the bottom of the layout sheet
        Button hudModePill = new Button("📄 Vue Feuille");
        hudModePill.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cccccc; -fx-text-fill: #333333; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 2 8;");
        Label hudCoordsLbl = new Label("Feuille: -- , -- mm");
        hudCoordsLbl.setStyle("-fx-text-fill: #333333; -fx-font-family: 'Consolas'; -fx-font-size: 11px;");
        Label hudScaleLbl = new Label("Échelle 1:" + (int) Math.round(cfg.getScale()));
        hudScaleLbl.setStyle("-fx-text-fill: #2980b9; -fx-font-weight: bold; -fx-font-size: 11px;");
        Label hudZoomLbl = new Label("Zoom Feuille: 100%");
        hudZoomLbl.setStyle("-fx-text-fill: #555555; -fx-font-size: 11px;");
        Label hudHintLbl = new Label("Double-clic cadre = Vue Terrain • Glisser bords bleus = Redim. • Molette = Zoom");
        hudHintLbl.setStyle("-fx-text-fill: #666666; -fx-font-size: 11px;");

        HBox hudBar = new HBox(12, hudModePill, hudCoordsLbl, new Separator(javafx.geometry.Orientation.VERTICAL),
                hudScaleLbl, hudZoomLbl, new Separator(javafx.geometry.Orientation.VERTICAL), hudHintLbl);
        hudBar.setAlignment(Pos.CENTER_LEFT);
        hudBar.setPadding(new Insets(5, 10, 5, 10));
        hudBar.setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #cccccc; -fx-border-width: 1 0 0 0;");

        paperSpace.setScaleChangedListener(syncToolbarFromCfg);

        paperSpace.setHudListener(hud -> {
            boolean isObj = hud.mode() == PaperSpaceCanvas.SpaceMode.MODEL_VIEWPORT;
            hudModePill.setText(isObj ? "🗺️ Vue Terrain" : "📄 Vue Feuille");
            hudModePill.setStyle(isObj
                    ? "-fx-background-color: #2980b9; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 2 8;"
                    : "-fx-background-color: #ffffff; -fx-border-color: #cccccc; -fx-text-fill: #333333; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 2 8;");

            if (hud.cursorInViewport()) {
                hudCoordsLbl.setText(String.format(java.util.Locale.US,
                        "Feuille: %.1f, %.1f mm  |  Terrain: X=%.2f m, Y=%.2f m",
                        hud.cursorPaperMmX(), hud.cursorPaperMmY(), hud.cursorWorldX(), hud.cursorWorldY()));
            } else {
                hudCoordsLbl.setText(String.format(java.util.Locale.US,
                        "Feuille: %.1f, %.1f mm  |  Terrain: (hors cadre)",
                        hud.cursorPaperMmX(), hud.cursorPaperMmY()));
            }
            hudScaleLbl.setText("Échelle 1:" + (int) Math.round(hud.viewportScale()) + (hud.locked() ? " 🔒" : ""));
            hudZoomLbl.setText(String.format(java.util.Locale.US, "Zoom Feuille: %.0f%%", hud.paperZoomPercent()));
            if (hud.statusMessage() != null && !hud.statusMessage().isBlank()) {
                hudHintLbl.setText(hud.statusMessage());
            }
            if (cfg == getSelectedLayoutConfigOrFirst()) {
                syncContextualLayoutRibbon();
            }
        });

        hudModePill.setOnAction(e -> {
            PaperSpaceCanvas.SpaceMode next = (paperSpace.getSpaceMode() == PaperSpaceCanvas.SpaceMode.PAPER)
                    ? PaperSpaceCanvas.SpaceMode.MODEL_VIEWPORT
                    : PaperSpaceCanvas.SpaceMode.PAPER;
            paperSpace.setSpaceMode(next);
        });

        layoutTabRefreshers.put(tab, syncAndDraw);

        Runnable renameAction = () -> {
            TextInputDialog tid = new TextInputDialog(cfg.getName());
            tid.setTitle("Renommer la mise en page");
            tid.setHeaderText(null);
            tid.setContentText("Nom de l'onglet :");
            if (primaryStageRef != null) tid.initOwner(primaryStageRef);
            tid.showAndWait().ifPresent(newName -> {
                if (!newName.isBlank()) {
                    cfg.setName(newName.trim());
                    tab.setText(cfg.getName());
                    syncAndDraw.run();
                }
            });
        };

        Runnable duplicateAction = () -> {
            int nextIdx = layoutConfigs.size() + 1;
            LayoutSheetConfig copy = cfg.copy(cfg.getName() + " (copie)", String.format("TOPO-%02d", nextIdx));
            Tab created = addLayoutTabInternal(copy, true);
            workspaceTabPane.getSelectionModel().select(created);
        };

        // Menu contextuel complet sur l'onglet (inclut Activer Modèle & Gestionnaire de mise en page...)
        ContextMenu tabMenu = new ContextMenu();
        MenuItem miActivateModel = new MenuItem("Activer l'onglet Modèle");
        miActivateModel.setOnAction(e -> workspaceTabPane.getSelectionModel().select(modelTab));
        MenuItem miPageSetup = new MenuItem("⚙️ Gestionnaire de mise en page...");
        miPageSetup.setOnAction(e -> openPageSetupManager(cfg));
        MenuItem miRename = new MenuItem("Renommer la mise en page...");
        miRename.setOnAction(e -> renameAction.run());
        MenuItem miDuplicate = new MenuItem("Dupliquer la mise en page");
        miDuplicate.setOnAction(e -> duplicateAction.run());
        MenuItem miNew = new MenuItem("Nouvelle mise en page");
        miNew.setOnAction(e -> {
            int nextIdx = layoutConfigs.size() + 1;
            Tab created = addLayoutTabInternal(
                    new LayoutSheetConfig("Mise en page " + nextIdx, cfg.getPaperSize(), cfg.isLandscape(), cfg.getScale(), String.format("TOPO-%02d", nextIdx)),
                    true);
            workspaceTabPane.getSelectionModel().select(created);
        });
        MenuItem miPdf = new MenuItem("📄 Exporter PDF...");
        miPdf.setOnAction(e -> { syncAndDraw.run(); exportLayoutPdf(cfg); });
        MenuItem miPrint = new MenuItem("🖨️ Imprimer...");
        miPrint.setOnAction(e -> { syncAndDraw.run(); printLayoutCanvas(paperSpace.getCanvas()); });

        tabMenu.getItems().addAll(miActivateModel, new SeparatorMenuItem(), miPageSetup, new SeparatorMenuItem(),
                miNew, miRename, miDuplicate);
        if (closable) {
            MenuItem miDelete = new MenuItem("Supprimer");
            miDelete.setOnAction(e -> {
                workspaceTabPane.getTabs().remove(tab);
                layoutConfigs.remove(cfg);
                layoutTabRefreshers.remove(tab);
                layoutConfigTabs.remove(cfg);
                layoutPaperSpaces.remove(cfg);
                layoutToolbarSyncers.remove(cfg);
            });
            tabMenu.getItems().add(miDelete);
        }
        tabMenu.getItems().addAll(new SeparatorMenuItem(), miPdf, miPrint);
        tab.setContextMenu(tabMenu);

        layoutRoot.setCenter(paperSpace);
        layoutRoot.setBottom(hudBar);
        tab.setContent(layoutRoot);
        tab.setOnClosed(e -> {
            layoutConfigs.remove(cfg);
            layoutTabRefreshers.remove(tab);
            layoutConfigTabs.remove(cfg);
            layoutPaperSpaces.remove(cfg);
            layoutToolbarSyncers.remove(cfg);
        });

        if (workspaceTabPane != null) {
            int insertIdx = Math.max(1, workspaceTabPane.getTabs().size() - 1);
            workspaceTabPane.getTabs().add(insertIdx, tab);
        }
        return tab;
    }

    private LayoutSheetConfig getSelectedLayoutConfigOrFirst() {
        if (workspaceTabPane != null) {
            Tab sel = workspaceTabPane.getSelectionModel().getSelectedItem();
            for (var entry : layoutConfigTabs.entrySet()) {
                if (entry.getValue() == sel) return entry.getKey();
            }
        }
        return layoutConfigs.isEmpty() ? null : layoutConfigs.get(0);
    }

    private void openPageSetupManager(LayoutSheetConfig initialSelection) {
        PageSetupManagerDialog.show(primaryStageRef, initialSelection, new PageSetupManagerDialog.HostCallbacks() {
            @Override
            public List<LayoutSheetConfig> getLayouts() {
                return java.util.Collections.unmodifiableList(layoutConfigs);
            }

            @Override
            public void onLayoutUpdated(LayoutSheetConfig cfg, boolean resetPaperView) {
                Runnable syncTb = layoutToolbarSyncers.get(cfg);
                if (syncTb != null) syncTb.run();
                Tab tab = layoutConfigTabs.get(cfg);
                if (tab != null) {
                    Runnable ref = layoutTabRefreshers.get(tab);
                    if (ref != null) ref.run();
                }
                if (resetPaperView) {
                    PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
                    if (psc != null) psc.zoomToPaperExtents();
                }
            }

            @Override
            public void onActivateLayout(LayoutSheetConfig cfg) {
                Tab tab = layoutConfigTabs.get(cfg);
                if (tab != null && workspaceTabPane != null) {
                    workspaceTabPane.getSelectionModel().select(tab);
                    Runnable ref = layoutTabRefreshers.get(tab);
                    if (ref != null) ref.run();
                }
            }

            @Override
            public LayoutSheetConfig onCreateNewLayout(LayoutSheetConfig template) {
                int nextIdx = layoutConfigs.size() + 1;
                String paper = template != null ? template.getPaperSize() : exportPaperSize;
                boolean land = template != null ? template.isLandscape() : exportLandscape;
                double sc = template != null ? template.getScale() : exportScale;
                LayoutSheetConfig createdCfg = new LayoutSheetConfig(
                        "Mise en page " + nextIdx, paper, land, sc, String.format("TOPO-%02d", nextIdx));
                Tab tab = addLayoutTabInternal(createdCfg, true);
                if (workspaceTabPane != null) workspaceTabPane.getSelectionModel().select(tab);
                return createdCfg;
            }

            @Override
            public LayoutSheetConfig onDuplicateLayout(LayoutSheetConfig source) {
                int nextIdx = layoutConfigs.size() + 1;
                LayoutSheetConfig copy = source.copy(source.getName() + " (copie)", String.format("TOPO-%02d", nextIdx));
                Tab tab = addLayoutTabInternal(copy, true);
                if (workspaceTabPane != null) workspaceTabPane.getSelectionModel().select(tab);
                return copy;
            }

            @Override
            public boolean onDeleteLayout(LayoutSheetConfig target) {
                if (layoutConfigs.size() <= 1) {
                    showError("Suppression impossible", "Le projet doit conserver au moins une mise en page.");
                    return false;
                }
                Tab tab = layoutConfigTabs.remove(target);
                layoutConfigs.remove(target);
                layoutPaperSpaces.remove(target);
                layoutToolbarSyncers.remove(target);
                if (tab != null) {
                    layoutTabRefreshers.remove(tab);
                    if (workspaceTabPane != null) workspaceTabPane.getTabs().remove(tab);
                }
                return true;
            }

            @Override
            public void onFitTerrain(LayoutSheetConfig cfg) {
                PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
                if (psc != null) {
                    psc.fitTerrainInViewport();
                    Runnable syncTb = layoutToolbarSyncers.get(cfg);
                    if (syncTb != null) syncTb.run();
                }
            }

            @Override
            public void onResetViewportFrame(LayoutSheetConfig cfg) {
                PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
                if (psc != null) psc.resetViewportFrame();
            }

            @Override
            public void onExportPdf(LayoutSheetConfig cfg) {
                exportLayoutPdf(cfg);
            }

            @Override
            public void onPrint(LayoutSheetConfig cfg) {
                PaperSpaceCanvas psc = layoutPaperSpaces.get(cfg);
                if (psc != null) printLayoutCanvas(psc.getCanvas());
            }

            @Override
            public void onApplyStyle(DraftingStyle style) {
                applyDraftingStyle(style);
            }
        });
    }

    private PaperSpaceCanvas.SceneData buildPaperSpaceSceneData() {
        TerrainAnalysisService.TerrainStats stats = (triangles != null && !triangles.isEmpty() && points != null && !points.isEmpty())
                ? terrainAnalysisService.computeStats(points, triangles)
                : null;
        TerrainAnalysisService.EarthworkResult ew = (stats != null)
                ? terrainAnalysisService.computeEarthwork(triangles, stats.weightedMeanZ())
                : null;
        return new PaperSpaceCanvas.SceneData(
                points, triangles, contours, groupedPoints, descriptionColors, closedLoops,
                breaklineDescriptions, customBreaklines, outerBoundary, holePolygons, axes, parcels, dimensions,
                projectTitle, surveyorName, exportCoordSystem, shadingPalette, shadingOpacity, tinLineOpacity,
                showPointIds, showAltitudes, showDescriptions,
                stats, ew, lastSurfaceComparison
        );
    }

    private void printLayoutCanvas(Canvas sheetCanvas) {
        javafx.print.PrinterJob job = javafx.print.PrinterJob.createPrinterJob();
        if (job == null) {
            showError("Impression indisponible", "Aucune imprimante système détectée.");
            return;
        }
        if (job.showPrintDialog(primaryStageRef)) {
            javafx.print.PageLayout pageLayout = job.getJobSettings().getPageLayout();
            double scaleX = pageLayout.getPrintableWidth() / sheetCanvas.getWidth();
            double scaleY = pageLayout.getPrintableHeight() / sheetCanvas.getHeight();
            double fit = Math.min(scaleX, scaleY);
            javafx.scene.transform.Scale scaleTransform = new javafx.scene.transform.Scale(fit, fit);
            sheetCanvas.getTransforms().add(scaleTransform);
            boolean ok = job.printPage(pageLayout, sheetCanvas);
            sheetCanvas.getTransforms().remove(scaleTransform);
            if (ok) {
                job.endJob();
                if (statusLabel != null) statusLabel.setText("Plan imprimé avec succès.");
            } else {
                showError("Erreur d'impression", "L'impression de la feuille a échoué.");
            }
        }
    }

    private void exportLayoutPdf(LayoutSheetConfig cfg) {
        if (points == null || points.isEmpty()) {
            showError("Export PDF impossible", "Veuillez charger des points topographiques.");
            return;
        }
        FileChooser chooser = createFileChooser(
                "Exporter " + cfg.getName() + " en PDF",
                cfg.getName().toLowerCase(java.util.Locale.ROOT) + "_" + cfg.getPlanNumber() + ".pdf",
                new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf")
        );
        File dest = chooser.showSaveDialog(primaryStageRef);
        if (dest == null) return;
        lastDirectory = dest.getParentFile();
        try {
            TerrainAnalysisService.TerrainStats stats = (triangles != null && !triangles.isEmpty())
                    ? terrainAnalysisService.computeStats(points, triangles) : null;
            TerrainAnalysisService.EarthworkResult ew = (stats != null)
                    ? terrainAnalysisService.computeEarthwork(triangles, stats.weightedMeanZ()) : null;
            PdfExportService.DraftingOptions opts = new PdfExportService.DraftingOptions(
                    cfg.getClientName(), cfg.getPlanNumber(), cfg.getRevision(), cfg.getNotes(),
                    cfg.isShowBlocks(), cfg.isShowDimensions(), cfg.isIncludePointTable(), cfg.isIncludeVolumeTable(),
                    stats, ew, lastSurfaceComparison, dimensions);
            pdfExportService.exportDraftingPdf(
                    points,
                    cfg.isShowContours() ? contours : java.util.Collections.emptyList(),
                    triangles,
                    groupedPoints,
                    descriptionColors,
                    closedLoops,
                    cfg.isShowBreaklines() ? collectActiveBreaklines() : java.util.Collections.emptyList(),
                    cfg.isShowAxesAndParcels() ? axes : java.util.Collections.emptyList(),
                    cfg.isShowAxesAndParcels() ? parcels : java.util.Collections.emptyList(),
                    dest.getAbsolutePath(),
                    cfg.getScale(),
                    cfg.isShowPointLabels() && showAltitudes,
                    cfg.isShowPointLabels() && showDescriptions,
                    cfg.isShowPointLabels() && showPointIds,
                    cfg.isShowGrid(),
                    exportCenterData,
                    exportShowGrads,
                    cfg.isShowShading(),
                    shadingPalette,
                    (float) shadingOpacity,
                    projectTitle,
                    surveyorName,
                    cfg.getPaperSize(),
                    cfg.isLandscape(),
                    exportWatermark,
                    exportCoordSystem,
                    showInterpolationCotes,
                    lastInterpolations,
                    equidistance,
                    cfg.isShowTin(),
                    (float) tinLineOpacity,
                    opts
            );
            if (statusLabel != null) statusLabel.setText("PDF " + cfg.getName() + " exporté : " + dest.getName());
            showInfo("Export PDF réussi", "Mise en page enregistrée dans :\n" + dest.getAbsolutePath());
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Erreur export PDF Layout", ex);
            showError("Erreur d'export PDF", ex.getMessage());
        }
    }

    private void importCadOrLandXml() {
        FileChooser chooser = createFileChooser(
                "Importer un fichier CAO DXF ou LandXML",
                null,
                new FileChooser.ExtensionFilter("DXF & LandXML (*.dxf, *.xml)", "*.dxf", "*.xml"),
                new FileChooser.ExtensionFilter("AutoCAD DXF (*.dxf)", "*.dxf"),
                new FileChooser.ExtensionFilter("LandXML (*.xml)", "*.xml")
        );
        File file = chooser.showOpenDialog(canvas.getScene().getWindow());
        if (file == null) return;
        lastDirectory = file.getParentFile();
        try {
            LandXmlDxfImportService.ImportResult res = landXmlDxfImportService.importFile(file.getAbsolutePath());
            if (res.points().isEmpty()) {
                showError("Importation vide", "Aucun point topographique exploitable n'a été trouvé dans " + file.getName());
                return;
            }
            points = new ArrayList<>(res.points());
            currentProjectFile = null;
            descriptionColors.clear();
            closedLoops.clear();
            breaklineDescriptions.clear();
            customBreaklines.clear();
            customBreaklines.addAll(res.breaklines());
            breaklineDraft.clear();
            axes.clear();
            parcels.clear();
            parcelDraft.clear();
            outerBoundary.clear();
            holePolygons.clear();
            deletedTriangleKeys.clear();
            swappedEdgeKeys.clear();
            dimensions.clear();
            comparisonTriangles = null;
            comparisonSurfaceName = null;
            lastSurfaceComparison = null;
            clearUndoRedoHistory();
            selectEntity(null);
            refreshAfterEdit(String.format(java.util.Locale.US,
                    "Importé %d points et %d rupture(s) depuis %s",
                    points.size(), customBreaklines.size(), file.getName()));
            zoomExtents();
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Erreur import DXF/LandXML", ex);
            showError("Erreur d'importation", "Impossible d'importer " + file.getName() + " :\n" + ex.getMessage());
        }
    }

    private void showCrossSectionsDialog(AlignmentAxis initialAxis) {
        if (triangles == null || triangles.isEmpty()) {
            showError("Profils en travers impossibles", "Veuillez d'abord générer le maillage TIN.");
            return;
        }
        List<AlignmentAxis> availableAxes = new ArrayList<>(axes);
        if (availableAxes.isEmpty()) {
            for (var entry : groupedPoints.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue().size() >= 2) {
                    availableAxes.add(new AlignmentAxis(entry.getKey(), entry.getValue()));
                }
            }
        }
        if (initialAxis == null && availableAxes.isEmpty()) {
            showInfo("Aucun axe disponible", "Tracez un axe avec l'outil '📈 Axe / Profil' ou importez des points liés par code.");
            return;
        }
        AlignmentAxis chosenAxis = initialAxis != null ? initialAxis : availableAxes.get(0);

        Stage dialog = new Stage();
        if (primaryStageRef != null) dialog.initOwner(primaryStageRef);
        dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        dialog.setTitle("Profils en Travers (Cross-Sections)");

        VBox layout = new VBox(12);
        layout.setPadding(new Insets(18));
        layout.setStyle("-fx-background-color: #ffffff; -fx-font-family: 'Segoe UI';");

        ComboBox<String> axisBox = new ComboBox<>();
        for (AlignmentAxis ax : availableAxes) axisBox.getItems().add(ax.getName());
        axisBox.setValue(chosenAxis.getName());

        TextField halfWidthField = new TextField("15.0");
        halfWidthField.setPrefWidth(65);
        ComboBox<String> pkBox = new ComboBox<>();

        Canvas secCanvas = new Canvas(720, 300);
        Label infoLbl = new Label();
        infoLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0f172a;");

        @SuppressWarnings("unchecked")
        final List<ProfileService.CrossSection>[] currentSections = new List[]{Collections.emptyList()};
        final AlignmentAxis[] activeAxisRef = {chosenAxis};

        Runnable drawSelectedSection = () -> {
            GraphicsContext gc = secCanvas.getGraphicsContext2D();
            double cw = secCanvas.getWidth(), ch = secCanvas.getHeight();
            gc.setFill(Color.web("#f8fafc"));
            gc.fillRect(0, 0, cw, ch);

            int idx = pkBox.getSelectionModel().getSelectedIndex();
            List<ProfileService.CrossSection> secs = currentSections[0];
            if (secs.isEmpty() || idx < 0 || idx >= secs.size()) {
                infoLbl.setText("Aucun profil en travers calculé.");
                return;
            }
            ProfileService.CrossSection sec = secs.get(idx);
            ProfileService.ProfileResult tn = sec.tnProfile();
            ProfileService.ProfileResult proj = sec.projectProfile();
            boolean hasProj = proj != null && proj.samples().size() >= 2;
            infoLbl.setText(String.format(java.util.Locale.US,
                    "Axe : %s  |  PK %s  |  Demi-largeur : ±%.1f m  |  %d points levés sur la coupe",
                    activeAxisRef[0].getName(), sec.mark().pkLabel(), sec.halfWidthM(), tn.samples().size()));
            if (tn.samples().size() < 2) return;

            double padL = 65, padR = 25, padT = 20, padB = 35;
            double plotW = cw - padL - padR, plotH = ch - padT - padB;
            double totalW = sec.halfWidthM() * 2.0;
            double minZ = hasProj ? Math.min(tn.minZ(), proj.minZ()) : tn.minZ();
            double maxZ = hasProj ? Math.max(tn.maxZ(), proj.maxZ()) : tn.maxZ();
            double zPad = Math.max(0.4, (maxZ - minZ) * 0.15);
            double zLow = minZ - zPad, zHigh = maxZ + zPad;

            gc.setStroke(Color.web("#e2e8f0"));
            gc.setFill(Color.web("#64748b"));
            gc.setFont(Font.font("Segoe UI", 10));
            for (int i = 0; i <= 4; i++) {
                double f = i / 4.0;
                double y = padT + (1.0 - f) * plotH;
                gc.strokeLine(padL, y, padL + plotW, y);
                gc.fillText(String.format(java.util.Locale.US, "%.2fm", zLow + f * (zHigh - zLow)), 8, y + 4);
            }
            double centerX = padL + plotW / 2.0;
            gc.setStroke(Color.web("#94a3b8"));
            gc.setLineDashes(5.0, 4.0);
            gc.strokeLine(centerX, padT, centerX, padT + plotH);
            gc.setLineDashes(null);
            gc.fillText("Axe (0.0m)", centerX - 24, ch - 12);

            gc.setStroke(Color.web("#0284c7"));
            gc.setLineWidth(2.2);
            for (int i = 0; i < tn.samples().size() - 1; i++) {
                ProfileService.ProfileSample a = tn.samples().get(i);
                ProfileService.ProfileSample b = tn.samples().get(i + 1);
                gc.strokeLine(
                        padL + (a.distance() / totalW) * plotW,
                        padT + (1.0 - (a.z() - zLow) / (zHigh - zLow)) * plotH,
                        padL + (b.distance() / totalW) * plotW,
                        padT + (1.0 - (b.z() - zLow) / (zHigh - zLow)) * plotH);
            }
            if (hasProj) {
                gc.setStroke(Color.web("#dc2626"));
                gc.setLineWidth(2.0);
                gc.setLineDashes(6.0, 4.0);
                for (int i = 0; i < proj.samples().size() - 1; i++) {
                    ProfileService.ProfileSample a = proj.samples().get(i);
                    ProfileService.ProfileSample b = proj.samples().get(i + 1);
                    gc.strokeLine(
                            padL + (a.distance() / totalW) * plotW,
                            padT + (1.0 - (a.z() - zLow) / (zHigh - zLow)) * plotH,
                            padL + (b.distance() / totalW) * plotW,
                            padT + (1.0 - (b.z() - zLow) / (zHigh - zLow)) * plotH);
                }
                gc.setLineDashes(null);
            }
        };

        Runnable recomputeSections = () -> {
            double hw = 15.0;
            try {
                hw = Math.max(1.0, parseFrenchDouble(halfWidthField.getText()));
            } catch (Exception ignored) {}
            currentSections[0] = profileService.computeCrossSections(activeAxisRef[0], hw, triangles, comparisonTriangles);
            pkBox.getItems().clear();
            for (ProfileService.CrossSection s : currentSections[0]) {
                pkBox.getItems().add("PK " + s.mark().pkLabel());
            }
            if (!pkBox.getItems().isEmpty()) {
                pkBox.getSelectionModel().select(0);
            }
            drawSelectedSection.run();
        };

        axisBox.setOnAction(ev -> {
            String selName = axisBox.getValue();
            availableAxes.stream().filter(a -> a.getName().equals(selName)).findFirst().ifPresent(ax -> {
                activeAxisRef[0] = ax;
                recomputeSections.run();
            });
        });
        pkBox.setOnAction(ev -> drawSelectedSection.run());

        Button btnRecompute = new Button("Actualiser");
        btnRecompute.setOnAction(ev -> recomputeSections.run());

        Button btnExportPdf = new Button("📄 Exporter Cahier PDF");
        btnExportPdf.setStyle("-fx-background-color: #0ea5e9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnExportPdf.setOnAction(ev -> {
            if (currentSections[0].isEmpty()) return;
            FileChooser chooser = createFileChooser("Exporter le cahier de profils en travers (PDF)",
                    "profils_travers.pdf", new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf"));
            File dest = chooser.showSaveDialog(dialog);
            if (dest == null) return;
            lastDirectory = dest.getParentFile();
            try {
                pdfExportService.exportCrossSectionsToPdf(currentSections[0], activeAxisRef[0].getName(),
                        dest.getAbsolutePath(), projectTitle, surveyorName);
                statusLabel.setText("Cahier profils en travers exporté : " + dest.getName());
                showInfo("Export PDF réussi", "Cahier enregistré dans :\n" + dest.getAbsolutePath());
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Erreur export profils en travers", ex);
                showError("Erreur PDF", ex.getMessage());
            }
        });

        HBox toolbarRow = new HBox(10,
                new Label("Axe:"), axisBox,
                new Label("Demi-largeur (m):"), halfWidthField,
                btnRecompute,
                new Label("Station:"), pkBox,
                btnExportPdf
        );
        toolbarRow.setAlignment(Pos.CENTER_LEFT);

        recomputeSections.run();
        layout.getChildren().addAll(toolbarRow, infoLbl, secCanvas);
        dialog.setScene(new Scene(layout, 820, 440));
        dialog.showAndWait();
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
