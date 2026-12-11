package org.elge.spaceup.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import org.elge.spaceup.core.PointSearchFilter;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.DimensionAnnotation;
import org.elge.spaceup.model.LayoutSheetConfig;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.service.ProfileService;
import org.elge.spaceup.service.TerrainAnalysisService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Civil-style Project Explorer & Inline Editor:
 * - Top: hierarchical TreeView (Project -> Points, Point Groups, Surfaces, Axes, Breaklines, Parcels, Dimensions, Layouts)
 * - Bottom: dynamic context-aware inline-editable TableView synchronized with the selected tree node
 */
public class ProjectExplorerPane extends BorderPane {

    public enum NodeKind {
        ROOT_PROJECT,
        POINTS_ALL,
        POINT_GROUPS,
        POINT_GROUP_ITEM,
        SURFACES_FOLDER,
        SURFACE_TIN,
        SURFACE_CONTOURS,
        SURFACE_BREAKLINES,
        SURFACE_BOUNDARIES,
        AXES_FOLDER,
        AXIS_ITEM,
        PARCELS_FOLDER,
        PARCEL_ITEM,
        DIMENSIONS_FOLDER,
        DIMENSION_ITEM,
        LAYOUTS_FOLDER,
        LAYOUT_ITEM
    }

    public record ExplorerNode(NodeKind kind, String label, String key, Object entity) {
        @Override
        public String toString() {
            return label;
        }
    }

    public record Snapshot(
            String projectTitle,
            List<Point> points,
            Map<String, List<Point>> groupedPoints,
            Set<String> breaklineDescriptions,
            Set<String> closedLoops,
            List<Triangle> triangles,
            List<ContourSegment> contours,
            List<List<Point>> customBreaklines,
            List<Point> outerBoundary,
            List<List<Point>> holePolygons,
            List<AlignmentAxis> axes,
            List<Parcel> parcels,
            List<DimensionAnnotation> dimensions,
            List<LayoutSheetConfig> layouts,
            double equidistance,
            double maxTinEdgeLength
    ) {}

    public interface Host {
        Snapshot snapshot();
        void onSelectEntity(Object entity);
        void onCenterOnPoint(Point point);
        void onCommitPointField(Point point, String fieldName, String newValue);
        void onDeletePoints(List<Point> toDelete);
        void onAssignGroup(List<Point> targets, String groupName);
        void onDeleteAxis(AlignmentAxis axis);
        void onOpenAxisProfile(AlignmentAxis axis);
        void onOpenAxisCrossSections(AlignmentAxis axis);
        void onDeleteParcel(Parcel parcel);
        void onDeleteDimension(DimensionAnnotation dim);
        void onActivateLayout(LayoutSheetConfig cfg);
        void onOpenPageSetup(LayoutSheetConfig cfg);
        void onRebuildSurface();
        void onRedrawOnly();
        void setStatus(String message);
    }

    public record InfoRow(String prop, String detail, String value) {}
    public record GroupSummaryRow(String name, int count, boolean breakline, boolean closedLoop) {}

    private final Host host;
    private final TreeView<ExplorerNode> treeView = new TreeView<>();
    private final BorderPane bottomHost = new BorderPane();

    // Points editor (exposed cleanly via getPointTable() for existing selection/sync logic)
    private final TableView<Point> pointTable = new TableView<>();
    private final TextField pointSearchField = new TextField();
    private final VBox pointEditorContainer;
    private String activePointGroupFilter = null;
    private boolean suppressingPointSelection = false;

    // Context-aware secondary table for non-Point tree nodes
    private final TableView<Object> dynamicTable = new TableView<>();
    private final Label contextHeaderLbl = new Label("Points du projet");

    public ProjectExplorerPane(Host host) {
        this.host = host;
        setPrefHeight(450);
        setMinHeight(300);
        setStyle("-fx-background-color: #ffffff; -fx-border-color: #cbd5e1; -fx-border-width: 1;");

        configureTreeView();
        configurePointTable();
        this.pointEditorContainer = buildPointEditorBox();

        dynamicTable.getStyleClass().add("tcg-explorer-table");
        dynamicTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        dynamicTable.setEditable(true);

        VBox bottomWrapper = new VBox(2);
        contextHeaderLbl.setStyle("-fx-background-color: #eef2f6; -fx-text-fill: #2c3e50; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 4 8 4 8;");
        contextHeaderLbl.setMaxWidth(Double.MAX_VALUE);
        VBox.setVgrow(bottomHost, Priority.ALWAYS);
        bottomWrapper.getChildren().addAll(contextHeaderLbl, bottomHost);
        bottomHost.setCenter(pointEditorContainer);

        SplitPane split = new SplitPane(treeView, bottomWrapper);
        split.setOrientation(Orientation.VERTICAL);
        split.setDividerPositions(0.46);
        setCenter(split);
    }

    public TableView<Point> getPointTable() {
        return pointTable;
    }

    public void setSuppressingPointSelection(boolean suppress) {
        this.suppressingPointSelection = suppress;
    }

    public void refresh() {
        Snapshot snap = host.snapshot();
        if (snap == null) return;

        // Preserve expanded folders and current selection
        Set<String> expandedKeys = new HashSet<>();
        collectExpandedKeys(treeView.getRoot(), expandedKeys);
        TreeItem<ExplorerNode> selected = treeView.getSelectionModel().getSelectedItem();
        String selectedKey = (selected != null && selected.getValue() != null) ? selected.getValue().key() : "POINTS_ALL";

        String projLabel = (snap.projectTitle() != null && !snap.projectTitle().isBlank())
                ? snap.projectTitle() : "Projet Topographique";
        TreeItem<ExplorerNode> root = makeItem(NodeKind.ROOT_PROJECT, projLabel, "ROOT", null, true);

        int ptCount = snap.points() != null ? snap.points().size() : 0;
        TreeItem<ExplorerNode> ptsItem = makeItem(NodeKind.POINTS_ALL, "Points (" + ptCount + ")", "POINTS_ALL", null, false);

        Map<String, List<Point>> groups = snap.groupedPoints() != null ? snap.groupedPoints() : Collections.emptyMap();
        List<String> groupNames = new ArrayList<>(groups.keySet());
        Collections.sort(groupNames);
        TreeItem<ExplorerNode> groupsItem = makeItem(
                NodeKind.POINT_GROUPS, "Groupes de points (" + groupNames.size() + ")", "POINT_GROUPS", null,
                expandedKeys.contains("POINT_GROUPS") || expandedKeys.isEmpty());
        for (String g : groupNames) {
            List<Point> gPts = groups.get(g);
            int c = gPts != null ? gPts.size() : 0;
            groupsItem.getChildren().add(makeItem(NodeKind.POINT_GROUP_ITEM, g + " (" + c + ")", "GRP:" + g, g, false));
        }

        int triCount = snap.triangles() != null ? snap.triangles().size() : 0;
        int contCount = snap.contours() != null ? snap.contours().size() : 0;
        int brkCount = (snap.breaklineDescriptions() != null ? snap.breaklineDescriptions().size() : 0)
                + (snap.customBreaklines() != null ? snap.customBreaklines().size() : 0);
        int bndCount = ((snap.outerBoundary() != null && snap.outerBoundary().size() >= 3) ? 1 : 0)
                + (snap.holePolygons() != null ? snap.holePolygons().size() : 0);

        TreeItem<ExplorerNode> surfItem = makeItem(
                NodeKind.SURFACES_FOLDER, "Surfaces MNT", "SURFACES", null, expandedKeys.contains("SURFACES"));
        surfItem.getChildren().addAll(
                makeItem(NodeKind.SURFACE_TIN, "Maillage TIN (" + triCount + ")", "SURF_TIN", null, false),
                makeItem(NodeKind.SURFACE_CONTOURS, "Courbes de niveau (" + contCount + ")", "SURF_CONTOURS", null, false),
                makeItem(NodeKind.SURFACE_BREAKLINES, "Lignes de rupture (" + brkCount + ")", "SURF_BREAKLINES", null, false),
                makeItem(NodeKind.SURFACE_BOUNDARIES, "Limites & Trous (" + bndCount + ")", "SURF_BOUNDARIES", null, false)
        );

        List<AlignmentAxis> axes = snap.axes() != null ? snap.axes() : Collections.emptyList();
        TreeItem<ExplorerNode> axesItem = makeItem(
                NodeKind.AXES_FOLDER, "Axes d'alignement (" + axes.size() + ")", "AXES", null, expandedKeys.contains("AXES"));
        for (AlignmentAxis a : axes) {
            axesItem.getChildren().add(makeItem(
                    NodeKind.AXIS_ITEM,
                    String.format(Locale.US, "%s (%.1f m)", a.getName(), a.getTotalLength2D()),
                    "AXIS:" + a.getId(), a, false));
        }

        List<Parcel> parcels = snap.parcels() != null ? snap.parcels() : Collections.emptyList();
        TreeItem<ExplorerNode> parcelsItem = makeItem(
                NodeKind.PARCELS_FOLDER, "Parcelles (" + parcels.size() + ")", "PARCELS", null, expandedKeys.contains("PARCELS"));
        for (Parcel p : parcels) {
            TerrainAnalysisService.PolygonMetrics pm = p.computeMetrics();
            parcelsItem.getChildren().add(makeItem(
                    NodeKind.PARCEL_ITEM,
                    String.format(Locale.US, "%s (%.0f m²)", p.getName(), pm.area2DM2()),
                    "PARCEL:" + p.getId(), p, false));
        }

        List<DimensionAnnotation> dims = snap.dimensions() != null ? snap.dimensions() : Collections.emptyList();
        TreeItem<ExplorerNode> dimsItem = makeItem(
                NodeKind.DIMENSIONS_FOLDER, "Cotations (" + dims.size() + ")", "DIMS", null, expandedKeys.contains("DIMS"));
        for (DimensionAnnotation d : dims) {
            dimsItem.getChildren().add(makeItem(
                    NodeKind.DIMENSION_ITEM,
                    (d.getLabel() != null && !d.getLabel().isBlank() ? d.getLabel() + " : " : "")
                            + String.format(Locale.US, "%.2f m", d.getDistance2D()),
                    "DIM:" + d.getId(), d, false));
        }

        List<LayoutSheetConfig> layouts = snap.layouts() != null ? snap.layouts() : Collections.emptyList();
        TreeItem<ExplorerNode> layoutsItem = makeItem(
                NodeKind.LAYOUTS_FOLDER, "Mises en page (" + layouts.size() + ")", "LAYOUTS", null, expandedKeys.contains("LAYOUTS"));
        for (LayoutSheetConfig l : layouts) {
            layoutsItem.getChildren().add(makeItem(
                    NodeKind.LAYOUT_ITEM,
                    l.getName() + " (" + l.getPaperSize() + " 1:" + (int) Math.round(l.getScale()) + ")",
                    "LAYOUT:" + l.getId(), l, false));
        }

        root.getChildren().addAll(ptsItem, groupsItem, surfItem, axesItem, parcelsItem, dimsItem, layoutsItem);
        treeView.setRoot(root);

        TreeItem<ExplorerNode> match = findByKey(root, selectedKey);
        if (match == null) match = ptsItem;
        treeView.getSelectionModel().select(match);
        renderBottomForNode(match.getValue(), snap);
    }

    private TreeItem<ExplorerNode> makeItem(NodeKind kind, String label, String key, Object entity, boolean expanded) {
        TreeItem<ExplorerNode> item = new TreeItem<>(new ExplorerNode(kind, label, key, entity));
        item.setExpanded(expanded);
        return item;
    }

    private void collectExpandedKeys(TreeItem<ExplorerNode> item, Set<String> out) {
        if (item == null || item.getValue() == null) return;
        if (item.isExpanded()) out.add(item.getValue().key());
        for (TreeItem<ExplorerNode> ch : item.getChildren()) {
            collectExpandedKeys(ch, out);
        }
    }

    private TreeItem<ExplorerNode> findByKey(TreeItem<ExplorerNode> item, String key) {
        if (item == null || item.getValue() == null) return null;
        if (key.equals(item.getValue().key())) return item;
        for (TreeItem<ExplorerNode> ch : item.getChildren()) {
            TreeItem<ExplorerNode> found = findByKey(ch, key);
            if (found != null) return found;
        }
        return null;
    }

    private void configureTreeView() {
        treeView.getStyleClass().add("tcg-explorer-tree");
        treeView.setShowRoot(true);
        treeView.setCellFactory(tv -> new TreeCell<>() {
            @Override
            protected void updateItem(ExplorerNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    setContextMenu(null);
                } else {
                    setText(item.label());
                    setGraphic(createTreeIcon(item.kind()));
                    setTooltip(new Tooltip(item.label()));
                    setContextMenu(buildNodeContextMenu(item));
                }
            }
        });

        treeView.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            if (newItem == null || newItem.getValue() == null) return;
            Snapshot snap = host.snapshot();
            if (snap != null) {
                renderBottomForNode(newItem.getValue(), snap);
            }
        });
    }

    private ContextMenu buildNodeContextMenu(ExplorerNode node) {
        ContextMenu cm = new ContextMenu();
        switch (node.kind()) {
            case SURFACES_FOLDER, SURFACE_TIN, SURFACE_CONTOURS, SURFACE_BREAKLINES, SURFACE_BOUNDARIES -> {
                MenuItem miRebuild = new MenuItem("🔄 Reconstruire le MNT");
                miRebuild.setOnAction(e -> host.onRebuildSurface());
                cm.getItems().add(miRebuild);
            }
            case AXIS_ITEM -> {
                if (node.entity() instanceof AlignmentAxis axis) {
                    MenuItem miSel = new MenuItem("🎯 Sélectionner sur le plan");
                    miSel.setOnAction(e -> host.onSelectEntity(axis));
                    MenuItem miProf = new MenuItem("📈 Ouvrir le Profil en long");
                    miProf.setOnAction(e -> host.onOpenAxisProfile(axis));
                    MenuItem miCross = new MenuItem("📊 Ouvrir les Profils en travers");
                    miCross.setOnAction(e -> host.onOpenAxisCrossSections(axis));
                    MenuItem miDel = new MenuItem("🗑️ Supprimer l'axe");
                    miDel.setOnAction(e -> host.onDeleteAxis(axis));
                    cm.getItems().addAll(miSel, miProf, miCross, new SeparatorMenuItem(), miDel);
                }
            }
            case PARCEL_ITEM -> {
                if (node.entity() instanceof Parcel parcel) {
                    MenuItem miSel = new MenuItem("🎯 Sélectionner sur le plan");
                    miSel.setOnAction(e -> host.onSelectEntity(parcel));
                    MenuItem miDel = new MenuItem("🗑️ Supprimer la parcelle");
                    miDel.setOnAction(e -> host.onDeleteParcel(parcel));
                    cm.getItems().addAll(miSel, new SeparatorMenuItem(), miDel);
                }
            }
            case LAYOUTS_FOLDER -> {
                MenuItem miMgr = new MenuItem("⚙️ Gestionnaire de mise en page...");
                miMgr.setOnAction(e -> host.onOpenPageSetup(null));
                cm.getItems().add(miMgr);
            }
            case LAYOUT_ITEM -> {
                if (node.entity() instanceof LayoutSheetConfig cfg) {
                    MenuItem miAct = new MenuItem("✅ Activer cette feuille");
                    miAct.setOnAction(e -> host.onActivateLayout(cfg));
                    MenuItem miCfg = new MenuItem("⚙️ Configurer...");
                    miCfg.setOnAction(e -> host.onOpenPageSetup(cfg));
                    cm.getItems().addAll(miAct, miCfg);
                }
            }
            default -> { return null; }
        }
        return cm.getItems().isEmpty() ? null : cm;
    }

    private void configurePointTable() {
        pointTable.getStyleClass().add("tcg-explorer-table");
        pointTable.setEditable(true);
        pointTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        TableColumn<Point, String> colId = new TableColumn<>("ID");
        colId.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getId() != null ? d.getValue().getId() : ""));
        colId.setCellFactory(TextFieldTableCell.forTableColumn());
        colId.setOnEditCommit(ev -> host.onCommitPointField(ev.getRowValue(), "ID", ev.getNewValue()));
        colId.setPrefWidth(56);

        TableColumn<Point, String> colX = new TableColumn<>("Est (X)");
        colX.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.3f", d.getValue().getX())));
        colX.setCellFactory(TextFieldTableCell.forTableColumn());
        colX.setOnEditCommit(ev -> host.onCommitPointField(ev.getRowValue(), "X", ev.getNewValue()));
        colX.setPrefWidth(82);

        TableColumn<Point, String> colY = new TableColumn<>("Nord (Y)");
        colY.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.3f", d.getValue().getY())));
        colY.setCellFactory(TextFieldTableCell.forTableColumn());
        colY.setOnEditCommit(ev -> host.onCommitPointField(ev.getRowValue(), "Y", ev.getNewValue()));
        colY.setPrefWidth(82);

        TableColumn<Point, String> colZ = new TableColumn<>("Altitude (Z)");
        colZ.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.4f", d.getValue().getZ())));
        colZ.setCellFactory(TextFieldTableCell.forTableColumn());
        colZ.setOnEditCommit(ev -> host.onCommitPointField(ev.getRowValue(), "Z", ev.getNewValue()));
        colZ.setPrefWidth(76);

        TableColumn<Point, String> colDesc = new TableColumn<>("Code / Groupe");
        colDesc.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getDescription() != null ? d.getValue().getDescription() : ""));
        colDesc.setCellFactory(TextFieldTableCell.forTableColumn());
        colDesc.setOnEditCommit(ev -> host.onCommitPointField(ev.getRowValue(), "DESC", ev.getNewValue()));
        colDesc.setPrefWidth(100);

        pointTable.getColumns().addAll(colId, colX, colY, colZ, colDesc);

        pointTable.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, val) -> {
            if (suppressingPointSelection) return;
            host.onSelectEntity(val);
            if (val != null) {
                host.onCenterOnPoint(val);
            }
        });
    }

    private VBox buildPointEditorBox() {
        pointSearchField.setPromptText("🔍 Filtrer points (ID, code, z>100...)");
        pointSearchField.textProperty().addListener((obs, old, val) -> applyPointFilterAndSearch());

        TextField groupField = new TextField();
        groupField.setPromptText("Groupe (ex: TALUS)");
        HBox.setHgrow(groupField, Priority.ALWAYS);

        Button btnAssignGrp = new Button("🏷️ Affecter");
        btnAssignGrp.setTooltip(new Tooltip("Affecter ce groupe au point sélectionné ou aux points filtrés"));
        btnAssignGrp.setOnAction(e -> {
            String grp = groupField.getText() != null ? groupField.getText().trim() : "";
            if (grp.isEmpty()) {
                host.setStatus("Veuillez saisir un nom de groupe valide.");
                return;
            }
            Point sel = pointTable.getSelectionModel().getSelectedItem();
            List<Point> targets = sel != null ? List.of(sel) : new ArrayList<>(pointTable.getItems());
            host.onAssignGroup(targets, grp);
        });

        Button btnDelPt = new Button("🗑️");
        btnDelPt.setTooltip(new Tooltip("Supprimer le point sélectionné"));
        btnDelPt.setOnAction(e -> {
            Point sel = pointTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                host.onDeletePoints(List.of(sel));
            }
        });

        HBox toolsRow = new HBox(4, groupField, btnAssignGrp, btnDelPt);
        toolsRow.setAlignment(Pos.CENTER_LEFT);
        toolsRow.setPadding(new Insets(3, 4, 4, 4));

        VBox box = new VBox(3, pointSearchField, pointTable, toolsRow);
        box.setPadding(new Insets(3));
        VBox.setVgrow(pointTable, Priority.ALWAYS);
        return box;
    }

    private void applyPointFilterAndSearch() {
        Snapshot snap = host.snapshot();
        if (snap == null) return;
        List<Point> base = snap.points() != null ? snap.points() : Collections.emptyList();
        if (activePointGroupFilter != null && snap.groupedPoints() != null) {
            base = snap.groupedPoints().getOrDefault(activePointGroupFilter, Collections.emptyList());
        }
        String query = pointSearchField.getText();
        try {
            List<Point> filtered = (query != null && !query.isBlank())
                    ? PointSearchFilter.filter(base, query)
                    : base;
            suppressingPointSelection = true;
            pointTable.getItems().setAll(filtered);
            suppressingPointSelection = false;
        } catch (Exception ignored) {
            // Ignore partial query syntax while typing
        }
    }

    private void renderBottomForNode(ExplorerNode node, Snapshot snap) {
        if (node == null) return;
        switch (node.kind()) {
            case ROOT_PROJECT, POINTS_ALL -> {
                activePointGroupFilter = null;
                contextHeaderLbl.setText("Liste des Points — Édition directe (double-clic cellule)");
                applyPointFilterAndSearch();
                bottomHost.setCenter(pointEditorContainer);
            }
            case POINT_GROUP_ITEM -> {
                activePointGroupFilter = node.entity() instanceof String s ? s : null;
                contextHeaderLbl.setText("Groupe « " + activePointGroupFilter + " » — Édition directe");
                applyPointFilterAndSearch();
                bottomHost.setCenter(pointEditorContainer);
            }
            case POINT_GROUPS -> {
                contextHeaderLbl.setText("Groupes de points — Double-clic pour filtrer");
                showGroupOverviewTable(snap);
                bottomHost.setCenter(dynamicTable);
            }
            case SURFACES_FOLDER, SURFACE_TIN, SURFACE_CONTOURS, SURFACE_BREAKLINES, SURFACE_BOUNDARIES -> {
                contextHeaderLbl.setText(node.label());
                showSurfaceSummaryTable(node.kind(), snap);
                bottomHost.setCenter(dynamicTable);
            }
            case AXES_FOLDER, AXIS_ITEM -> {
                contextHeaderLbl.setText("Axes d'alignement — Édition directe & Profils");
                showAxesTable(snap, node.entity() instanceof AlignmentAxis a ? a : null);
                bottomHost.setCenter(dynamicTable);
            }
            case PARCELS_FOLDER, PARCEL_ITEM -> {
                contextHeaderLbl.setText("Parcelles — Édition directe & Surfaces");
                showParcelsTable(snap, node.entity() instanceof Parcel p ? p : null);
                bottomHost.setCenter(dynamicTable);
            }
            case DIMENSIONS_FOLDER, DIMENSION_ITEM -> {
                contextHeaderLbl.setText("Cotations CAO — Édition directe");
                showDimensionsTable(snap, node.entity() instanceof DimensionAnnotation d ? d : null);
                bottomHost.setCenter(dynamicTable);
            }
            case LAYOUTS_FOLDER, LAYOUT_ITEM -> {
                contextHeaderLbl.setText("Mises en page — Double-clic pour activer");
                showLayoutsTable(snap, node.entity() instanceof LayoutSheetConfig l ? l : null);
                bottomHost.setCenter(dynamicTable);
            }
        }
    }

    private void showGroupOverviewTable(Snapshot snap) {
        dynamicTable.getColumns().clear();
        dynamicTable.setOnMouseClicked(null);

        TableColumn<Object, String> cName = new TableColumn<>("Groupe");
        cName.setCellValueFactory(d -> new SimpleStringProperty(((GroupSummaryRow) d.getValue()).name()));
        cName.setPrefWidth(110);

        TableColumn<Object, String> cCount = new TableColumn<>("Points");
        cCount.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(((GroupSummaryRow) d.getValue()).count())));
        cCount.setPrefWidth(60);

        TableColumn<Object, String> cBrk = new TableColumn<>("Rupture");
        cBrk.setCellValueFactory(d -> new SimpleStringProperty(((GroupSummaryRow) d.getValue()).breakline() ? "Oui" : "Non"));
        cBrk.setPrefWidth(65);

        TableColumn<Object, String> cLoop = new TableColumn<>("Fermé");
        cLoop.setCellValueFactory(d -> new SimpleStringProperty(((GroupSummaryRow) d.getValue()).closedLoop() ? "Oui" : "Non"));
        cLoop.setPrefWidth(60);

        dynamicTable.getColumns().addAll(cName, cCount, cBrk, cLoop);

        List<Object> rows = new ArrayList<>();
        if (snap.groupedPoints() != null) {
            List<String> keys = new ArrayList<>(snap.groupedPoints().keySet());
            Collections.sort(keys);
            for (String g : keys) {
                int cnt = snap.groupedPoints().get(g).size();
                boolean isBrk = snap.breaklineDescriptions() != null && snap.breaklineDescriptions().contains(g);
                boolean isLoop = snap.closedLoops() != null && snap.closedLoops().contains(g);
                rows.add(new GroupSummaryRow(g, cnt, isBrk, isLoop));
            }
        }
        dynamicTable.getItems().setAll(rows);
        dynamicTable.setRowFactory(tv -> {
            TableRow<Object> r = new TableRow<>();
            r.setOnMouseClicked(ev -> {
                if (ev.getClickCount() == 2 && !r.isEmpty() && r.getItem() instanceof GroupSummaryRow gs) {
                    TreeItem<ExplorerNode> grpNode = findByKey(treeView.getRoot(), "GRP:" + gs.name());
                    if (grpNode != null) treeView.getSelectionModel().select(grpNode);
                }
            });
            return r;
        });
    }

    private void showSurfaceSummaryTable(NodeKind kind, Snapshot snap) {
        dynamicTable.getColumns().clear();
        dynamicTable.setRowFactory(null);

        TableColumn<Object, String> cProp = new TableColumn<>("Propriété / Élément");
        cProp.setCellValueFactory(d -> new SimpleStringProperty(((InfoRow) d.getValue()).prop()));
        cProp.setPrefWidth(135);

        TableColumn<Object, String> cDet = new TableColumn<>("Détail");
        cDet.setCellValueFactory(d -> new SimpleStringProperty(((InfoRow) d.getValue()).detail()));
        cDet.setPrefWidth(110);

        TableColumn<Object, String> cVal = new TableColumn<>("Valeur");
        cVal.setCellValueFactory(d -> new SimpleStringProperty(((InfoRow) d.getValue()).value()));
        cVal.setPrefWidth(110);

        dynamicTable.getColumns().addAll(cProp, cDet, cVal);

        List<Object> rows = new ArrayList<>();
        if (kind == NodeKind.SURFACE_BREAKLINES) {
            if (snap.breaklineDescriptions() != null) {
                for (String desc : snap.breaklineDescriptions()) {
                    int n = snap.groupedPoints() != null && snap.groupedPoints().containsKey(desc)
                            ? snap.groupedPoints().get(desc).size() : 0;
                    rows.add(new InfoRow("Code liaison", desc, n + " sommets"));
                }
            }
            if (snap.customBreaklines() != null) {
                for (int i = 0; i < snap.customBreaklines().size(); i++) {
                    rows.add(new InfoRow("Ligne tracée #" + (i + 1), "Contrainte TIN", snap.customBreaklines().get(i).size() + " sommets"));
                }
            }
            if (rows.isEmpty()) {
                rows.add(new InfoRow("Aucune rupture", "Outil ⚡ Rupture", "0"));
            }
        } else if (kind == NodeKind.SURFACE_BOUNDARIES) {
            int obPts = snap.outerBoundary() != null ? snap.outerBoundary().size() : 0;
            rows.add(new InfoRow("Limite extérieure", obPts >= 3 ? "Active" : "Non définie", obPts + " sommets"));
            int hCount = snap.holePolygons() != null ? snap.holePolygons().size() : 0;
            rows.add(new InfoRow("Trous d'exclusion", "Zones exclues", hCount + " polygone(s)"));
        } else {
            int pts = snap.points() != null ? snap.points().size() : 0;
            int tris = snap.triangles() != null ? snap.triangles().size() : 0;
            int cnts = snap.contours() != null ? snap.contours().size() : 0;
            rows.add(new InfoRow("Points du levé", "Actifs", String.valueOf(pts)));
            rows.add(new InfoRow("Triangles TIN", "Delaunay contraint", String.valueOf(tris)));
            rows.add(new InfoRow("Courbes de niveau", "Équidistance", String.format(Locale.US, "%d seg. (%.2f m)", cnts, snap.equidistance())));
            rows.add(new InfoRow("Arête max TIN", "Détourage", snap.maxTinEdgeLength() > 0 ? String.format(Locale.US, "%.1f m", snap.maxTinEdgeLength()) : "Illimitée"));
            if (snap.triangles() != null && !snap.triangles().isEmpty() && snap.points() != null && !snap.points().isEmpty()) {
                TerrainAnalysisService svc = new TerrainAnalysisService();
                TerrainAnalysisService.TerrainStats st = svc.computeStats(snap.points(), snap.triangles());
                rows.add(new InfoRow("Altitudes Z", "Min / Max", String.format(Locale.US, "%.2f .. %.2f m", st.minZ(), st.maxZ())));
                rows.add(new InfoRow("Surface totale", "2D / 3D", String.format(Locale.US, "%.1f / %.1f m²", st.totalArea2D(), st.totalArea3D())));
                rows.add(new InfoRow("Pente moyenne", "Pondérée", String.format(Locale.US, "%.1f %%", st.weightedMeanSlopePct())));
            }
        }
        dynamicTable.getItems().setAll(rows);
    }

    private void showAxesTable(Snapshot snap, AlignmentAxis focusAxis) {
        dynamicTable.getColumns().clear();

        TableColumn<Object, String> cName = new TableColumn<>("Nom Axe");
        cName.setCellValueFactory(d -> new SimpleStringProperty(((AlignmentAxis) d.getValue()).getName()));
        cName.setCellFactory(TextFieldTableCell.forTableColumn());
        cName.setOnEditCommit(ev -> {
            if (ev.getNewValue() != null && !ev.getNewValue().isBlank()) {
                ((AlignmentAxis) ev.getRowValue()).setName(ev.getNewValue().trim());
                host.onRedrawOnly();
                refresh();
            }
        });
        cName.setPrefWidth(100);

        TableColumn<Object, String> cPts = new TableColumn<>("Sommets");
        cPts.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(((AlignmentAxis) d.getValue()).getVertices().size())));
        cPts.setPrefWidth(65);

        TableColumn<Object, String> cLen = new TableColumn<>("Longueur 2D");
        cLen.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.2f m", ((AlignmentAxis) d.getValue()).getTotalLength2D())));
        cLen.setPrefWidth(85);

        TableColumn<Object, String> cPk = new TableColumn<>("Pas PK (m)");
        cPk.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.1f", ((AlignmentAxis) d.getValue()).getChainageIntervalM())));
        cPk.setCellFactory(TextFieldTableCell.forTableColumn());
        cPk.setOnEditCommit(ev -> {
            try {
                double val = Double.parseDouble(ev.getNewValue().replace(',', '.').trim());
                if (val > 0.5) {
                    ((AlignmentAxis) ev.getRowValue()).setChainageIntervalM(val);
                    host.onRedrawOnly();
                }
            } catch (Exception ignored) {}
        });
        cPk.setPrefWidth(75);

        dynamicTable.getColumns().addAll(cName, cPts, cLen, cPk);
        List<AlignmentAxis> axes = snap.axes() != null ? snap.axes() : Collections.emptyList();
        dynamicTable.getItems().setAll(axes);
        if (focusAxis != null) dynamicTable.getSelectionModel().select(focusAxis);

        dynamicTable.setRowFactory(tv -> {
            TableRow<Object> r = new TableRow<>();
            r.setOnMouseClicked(ev -> {
                if (!r.isEmpty() && r.getItem() instanceof AlignmentAxis ax) {
                    host.onSelectEntity(ax);
                    if (ev.getClickCount() == 2) host.onOpenAxisProfile(ax);
                }
            });
            return r;
        });
    }

    private void showParcelsTable(Snapshot snap, Parcel focusParcel) {
        dynamicTable.getColumns().clear();

        TableColumn<Object, String> cName = new TableColumn<>("Parcelle");
        cName.setCellValueFactory(d -> new SimpleStringProperty(((Parcel) d.getValue()).getName()));
        cName.setCellFactory(TextFieldTableCell.forTableColumn());
        cName.setOnEditCommit(ev -> {
            if (ev.getNewValue() != null && !ev.getNewValue().isBlank()) {
                ((Parcel) ev.getRowValue()).setName(ev.getNewValue().trim());
                host.onRedrawOnly();
                refresh();
            }
        });
        cName.setPrefWidth(100);

        TableColumn<Object, String> cPts = new TableColumn<>("Sommets");
        cPts.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(((Parcel) d.getValue()).getVertices().size())));
        cPts.setPrefWidth(60);

        TableColumn<Object, String> cArea = new TableColumn<>("Surface (m²)");
        cArea.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.2f", ((Parcel) d.getValue()).computeMetrics().area2DM2())));
        cArea.setPrefWidth(95);

        TableColumn<Object, String> cPer = new TableColumn<>("Périmètre (m)");
        cPer.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.2f", ((Parcel) d.getValue()).computeMetrics().perimeter2DM())));
        cPer.setPrefWidth(90);

        dynamicTable.getColumns().addAll(cName, cPts, cArea, cPer);
        List<Parcel> parcels = snap.parcels() != null ? snap.parcels() : Collections.emptyList();
        dynamicTable.getItems().setAll(parcels);
        if (focusParcel != null) dynamicTable.getSelectionModel().select(focusParcel);

        dynamicTable.setRowFactory(tv -> {
            TableRow<Object> r = new TableRow<>();
            r.setOnMouseClicked(ev -> {
                if (!r.isEmpty() && r.getItem() instanceof Parcel p) {
                    host.onSelectEntity(p);
                }
            });
            return r;
        });
    }

    private void showDimensionsTable(Snapshot snap, DimensionAnnotation focusDim) {
        dynamicTable.getColumns().clear();

        TableColumn<Object, String> cLbl = new TableColumn<>("Libellé");
        cLbl.setCellValueFactory(d -> new SimpleStringProperty(((DimensionAnnotation) d.getValue()).getLabel()));
        cLbl.setCellFactory(TextFieldTableCell.forTableColumn());
        cLbl.setOnEditCommit(ev -> {
            ((DimensionAnnotation) ev.getRowValue()).setLabel(ev.getNewValue() != null ? ev.getNewValue().trim() : "");
            host.onRedrawOnly();
            refresh();
        });
        cLbl.setPrefWidth(95);

        TableColumn<Object, String> cD2 = new TableColumn<>("Dist 2D");
        cD2.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.3f m", ((DimensionAnnotation) d.getValue()).getDistance2D())));
        cD2.setPrefWidth(80);

        TableColumn<Object, String> cD3 = new TableColumn<>("Dist 3D");
        cD3.setCellValueFactory(d -> new SimpleStringProperty(String.format(Locale.US, "%.3f m", ((DimensionAnnotation) d.getValue()).getDistance3D())));
        cD3.setPrefWidth(80);

        TableColumn<Object, String> cSlope = new TableColumn<>("ΔZ / Pente");
        cSlope.setCellValueFactory(d -> {
            DimensionAnnotation dim = (DimensionAnnotation) d.getValue();
            return new SimpleStringProperty(String.format(Locale.US, "%+.2fm (%.1f%%)", dim.getDeltaZ(), dim.getSlopePercent()));
        });
        cSlope.setPrefWidth(100);

        dynamicTable.getColumns().addAll(cLbl, cD2, cD3, cSlope);
        List<DimensionAnnotation> dims = snap.dimensions() != null ? snap.dimensions() : Collections.emptyList();
        dynamicTable.getItems().setAll(dims);
        if (focusDim != null) dynamicTable.getSelectionModel().select(focusDim);

        dynamicTable.setRowFactory(tv -> {
            TableRow<Object> r = new TableRow<>();
            r.setOnMouseClicked(ev -> {
                if (!r.isEmpty() && r.getItem() instanceof DimensionAnnotation d) {
                    host.onSelectEntity(d);
                }
            });
            return r;
        });
    }

    private void showLayoutsTable(Snapshot snap, LayoutSheetConfig focusLayout) {
        dynamicTable.getColumns().clear();

        TableColumn<Object, String> cName = new TableColumn<>("Feuille");
        cName.setCellValueFactory(d -> new SimpleStringProperty(((LayoutSheetConfig) d.getValue()).getName()));
        cName.setPrefWidth(105);

        TableColumn<Object, String> cFmt = new TableColumn<>("Format");
        cFmt.setCellValueFactory(d -> {
            LayoutSheetConfig l = (LayoutSheetConfig) d.getValue();
            return new SimpleStringProperty(l.getPaperSize() + (l.isLandscape() ? " Pays." : " Port."));
        });
        cFmt.setPrefWidth(85);

        TableColumn<Object, String> cScale = new TableColumn<>("Échelle");
        cScale.setCellValueFactory(d -> new SimpleStringProperty("1:" + (int) Math.round(((LayoutSheetConfig) d.getValue()).getScale())));
        cScale.setPrefWidth(65);

        TableColumn<Object, String> cPlan = new TableColumn<>("Plan N°");
        cPlan.setCellValueFactory(d -> new SimpleStringProperty(((LayoutSheetConfig) d.getValue()).getPlanNumber()));
        cPlan.setPrefWidth(75);

        dynamicTable.getColumns().addAll(cName, cFmt, cScale, cPlan);
        List<LayoutSheetConfig> layouts = snap.layouts() != null ? snap.layouts() : Collections.emptyList();
        dynamicTable.getItems().setAll(layouts);
        if (focusLayout != null) dynamicTable.getSelectionModel().select(focusLayout);

        dynamicTable.setRowFactory(tv -> {
            TableRow<Object> r = new TableRow<>();
            r.setOnMouseClicked(ev -> {
                if (ev.getClickCount() == 2 && !r.isEmpty() && r.getItem() instanceof LayoutSheetConfig cfg) {
                    host.onActivateLayout(cfg);
                }
            });
            return r;
        });
    }

    private javafx.scene.Node createTreeIcon(NodeKind kind) {
        SVGPath svg = new SVGPath();
        String path;
        String fill = "#2980b9";
        switch (kind) {
            case ROOT_PROJECT -> { path = "M2 3h6l2 2h8v10H2V3z"; fill = "#475569"; }
            case POINTS_ALL, POINT_GROUPS, POINT_GROUP_ITEM -> { path = "M8 1v14M1 8h14M8 4a4 4 0 1 1 0 8 4 4 0 0 1 0-8"; fill = "#0284c7"; }
            case SURFACES_FOLDER, SURFACE_TIN, SURFACE_CONTOURS -> { path = "M2 13L7 3l4 6 3-3 3 7z"; fill = "#059669"; }
            case SURFACE_BREAKLINES -> { path = "M2 12L6 4l4 5 5-6"; fill = "#ea580c"; }
            case SURFACE_BOUNDARIES -> { path = "M2 2h12v12H2V2zm3 3v6h6V5H5z"; fill = "#1e3a8a"; }
            case AXES_FOLDER, AXIS_ITEM -> { path = "M2 13Q7 2 14 5"; fill = "#7c3aed"; }
            case PARCELS_FOLDER, PARCEL_ITEM -> { path = "M3 4l6-2 5 5-3 6-7-1z"; fill = "#10b981"; }
            case DIMENSIONS_FOLDER, DIMENSION_ITEM -> { path = "M2 8h12M4 5l-2 3 2 3M12 5l2 3-2 3"; fill = "#e11d48"; }
            case LAYOUTS_FOLDER, LAYOUT_ITEM -> { path = "M3 2h10v12H3V2zm2 3h6M5 8h6M5 11h4"; fill = "#334155"; }
            default -> { path = "M4 4h8v8H4z"; }
        }
        svg.setContent(path);
        svg.setStyle("-fx-fill: transparent; -fx-stroke: " + fill + "; -fx-stroke-width: 1.4;");
        svg.setScaleX(0.85);
        svg.setScaleY(0.85);
        return svg;
    }
}
