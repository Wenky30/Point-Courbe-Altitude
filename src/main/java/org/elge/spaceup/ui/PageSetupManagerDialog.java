package org.elge.spaceup.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.elge.spaceup.model.DraftingStyle;
import org.elge.spaceup.model.LayoutSheetConfig;

import java.util.List;
import java.util.Locale;

/**
 * Structured "Gestionnaire de mise en page" dialog containing all paper,
 * viewport, title-block (cartouche), and layer controls in full readable forms.
 */
public final class PageSetupManagerDialog {

    public interface HostCallbacks {
        List<LayoutSheetConfig> getLayouts();
        void onLayoutUpdated(LayoutSheetConfig cfg, boolean resetPaperView);
        void onActivateLayout(LayoutSheetConfig cfg);
        LayoutSheetConfig onCreateNewLayout(LayoutSheetConfig template);
        LayoutSheetConfig onDuplicateLayout(LayoutSheetConfig source);
        boolean onDeleteLayout(LayoutSheetConfig target);
        void onFitTerrain(LayoutSheetConfig cfg);
        void onResetViewportFrame(LayoutSheetConfig cfg);
        void onExportPdf(LayoutSheetConfig cfg);
        void onPrint(LayoutSheetConfig cfg);
        void onApplyStyle(DraftingStyle style);
    }

    private PageSetupManagerDialog() {}

    public static void show(Window owner, LayoutSheetConfig initialSelection, HostCallbacks host) {
        Stage stage = new Stage();
        stage.setTitle("Gestionnaire de mise en page");
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #f0f0f0; -fx-font-family: 'Segoe UI', sans-serif; -fx-font-size: 12px;");

        // --- Left column: Layout Sheets List ---
        ListView<LayoutSheetConfig> layoutList = new ListView<>();
        layoutList.setPrefWidth(240);
        layoutList.getItems().setAll(host.getLayouts());
        layoutList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(LayoutSheetConfig item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(String.format(Locale.US, "%s\n%s %s • 1:%.0f • %s",
                            item.getName(),
                            item.getPaperSize(),
                            item.isLandscape() ? "Paysage" : "Portrait",
                            item.getScale(),
                            item.getPlanNumber()));
                }
            }
        });

        Button btnNew = new Button("➕ Nouvelle");
        Button btnDup = new Button("📋 Dupliquer");
        Button btnRen = new Button("✏️ Renommer");
        Button btnDel = new Button("🗑️ Supprimer");
        Button btnActivate = new Button("✅ Activer l'onglet");
        btnActivate.setStyle("-fx-background-color: #2980b9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnActivate.setMaxWidth(Double.MAX_VALUE);

        HBox listActions1 = new HBox(6, btnNew, btnDup);
        HBox listActions2 = new HBox(6, btnRen, btnDel);
        btnNew.setMaxWidth(Double.MAX_VALUE);
        btnDup.setMaxWidth(Double.MAX_VALUE);
        btnRen.setMaxWidth(Double.MAX_VALUE);
        btnDel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(btnNew, Priority.ALWAYS);
        HBox.setHgrow(btnDup, Priority.ALWAYS);
        HBox.setHgrow(btnRen, Priority.ALWAYS);
        HBox.setHgrow(btnDel, Priority.ALWAYS);

        Label listHeader = new Label("Mises en page du projet");
        listHeader.setStyle("-fx-font-weight: bold; -fx-text-fill: #2c3e50;");
        VBox leftPane = new VBox(8, listHeader, layoutList, listActions1, listActions2, btnActivate);
        leftPane.setPadding(new Insets(12));
        leftPane.setStyle("-fx-background-color: #ffffff; -fx-border-color: #cccccc; -fx-border-width: 0 1 0 0;");
        VBox.setVgrow(layoutList, Priority.ALWAYS);

        // --- Right panel: Structured Settings Forms ---
        ComboBox<String> cbPaper = new ComboBox<>();
        cbPaper.getItems().addAll("A4", "A3", "A2", "A1");
        cbPaper.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> cbOrient = new ComboBox<>();
        cbOrient.getItems().addAll("Paysage", "Portrait");
        cbOrient.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> cbScale = new ComboBox<>();
        cbScale.setEditable(true);
        cbScale.getItems().addAll("100", "200", "250", "500", "1000", "2000", "2500");
        cbScale.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> cbRot = new ComboBox<>();
        cbRot.setEditable(true);
        cbRot.getItems().addAll("0", "45", "90", "180", "270");
        cbRot.setMaxWidth(Double.MAX_VALUE);

        CheckBox chkLockVp = new CheckBox("Figer l'échelle et le cadrage du terrain");
        Button btnFitTerrain = new Button("🎯 Ajuster terrain");
        Button btnResetFrame = new Button("⊞ Réinit. cadre");
        HBox frameActions = new HBox(8, btnFitTerrain, btnResetFrame);

        GridPane paperGrid = createTwoColGrid();
        paperGrid.addRow(0, new Label("Format papier :"), cbPaper, new Label("Orientation :"), cbOrient);
        paperGrid.addRow(1, new Label("Échelle (1:N) :"), cbScale, new Label("Rotation vue (°) :"), cbRot);
        paperGrid.add(chkLockVp, 0, 2, 2, 1);
        paperGrid.add(frameActions, 2, 2, 2, 1);

        TitledPane tpPaper = new TitledPane("Papier, Échelle & Cadre terrain", paperGrid);
        tpPaper.setCollapsible(false);

        // 2. Cartouche & Style
        ComboBox<DraftingStyle> cbStyle = new ComboBox<>();
        cbStyle.getItems().addAll(DraftingStyle.values());
        cbStyle.setMaxWidth(Double.MAX_VALUE);

        TextField fPlanNo = new TextField();
        TextField fRev = new TextField();
        TextField fClient = new TextField();
        TextField fNotes = new TextField();
        fNotes.setPromptText("Notes techniques affichées dans le cartouche...");

        GridPane cartoucheGrid = createTwoColGrid();
        cartoucheGrid.addRow(0, new Label("Style de dessin :"), cbStyle, new Label("N° de Plan :"), fPlanNo);
        cartoucheGrid.addRow(1, new Label("Client / Maître :"), fClient, new Label("Indice :"), fRev);
        cartoucheGrid.add(new Label("Notes cartouche :"), 0, 2);
        cartoucheGrid.add(fNotes, 1, 2, 3, 1);

        TitledPane tpCartouche = new TitledPane("Style & Cartouche du plan", cartoucheGrid);
        tpCartouche.setCollapsible(false);

        // 3. Calques & Habillage (2 readable columns, zero truncation)
        CheckBox chkContours = new CheckBox("Courbes de niveau");
        CheckBox chkShading = new CheckBox("Ombrage hypsométrique");
        CheckBox chkTin = new CheckBox("Maillage TIN");
        CheckBox chkBlocks = new CheckBox("Blocs topographiques");
        CheckBox chkPtLabels = new CheckBox("Étiquettes des points");
        CheckBox chkDims = new CheckBox("Cotations CAO");
        CheckBox chkBreaklines = new CheckBox("Lignes de rupture");
        CheckBox chkAxesParc = new CheckBox("Axes & Parcelles");
        CheckBox chkGrid = new CheckBox("Carroyage / Grille");

        CheckBox chkNorth = new CheckBox("Flèche Nord");
        CheckBox chkScaleBar = new CheckBox("Échelle graphique");
        CheckBox chkLegend = new CheckBox("Légende technique");
        CheckBox chkPtTable = new CheckBox("Table des points (annexe PDF)");
        CheckBox chkVolTable = new CheckBox("Table des volumes & MNT");

        GridPane layersGrid = new GridPane();
        layersGrid.setHgap(24);
        layersGrid.setVgap(8);
        layersGrid.setPadding(new Insets(10));
        Label col1Hdr = new Label("Calques terrain");
        col1Hdr.setStyle("-fx-font-weight: bold; -fx-text-fill: #2c3e50;");
        Label col2Hdr = new Label("Habillage de la feuille");
        col2Hdr.setStyle("-fx-font-weight: bold; -fx-text-fill: #2c3e50;");

        layersGrid.add(col1Hdr, 0, 0);
        layersGrid.add(chkContours, 0, 1);
        layersGrid.add(chkShading, 0, 2);
        layersGrid.add(chkTin, 0, 3);
        layersGrid.add(chkBlocks, 0, 4);
        layersGrid.add(chkPtLabels, 0, 5);
        layersGrid.add(chkDims, 1, 1);
        layersGrid.add(chkBreaklines, 1, 2);
        layersGrid.add(chkAxesParc, 1, 3);
        layersGrid.add(chkGrid, 1, 4);

        layersGrid.add(col2Hdr, 2, 0);
        layersGrid.add(chkNorth, 2, 1);
        layersGrid.add(chkScaleBar, 2, 2);
        layersGrid.add(chkLegend, 2, 3);
        layersGrid.add(chkPtTable, 2, 4);
        layersGrid.add(chkVolTable, 2, 5);

        TitledPane tpLayers = new TitledPane("Affichage des calques & habillage", layersGrid);
        tpLayers.setCollapsible(false);

        VBox formContainer = new VBox(12, tpPaper, tpCartouche, tpLayers);
        formContainer.setPadding(new Insets(12));
        ScrollPane rightScroll = new ScrollPane(formContainer);
        rightScroll.setFitToWidth(true);
        rightScroll.setStyle("-fx-background-color: #f0f0f0; -fx-background: #f0f0f0;");

        final LayoutSheetConfig[] activeCfg = {
                initialSelection != null ? initialSelection
                        : (layoutList.getItems().isEmpty() ? null : layoutList.getItems().get(0))
        };

        Runnable loadFormFromConfig = () -> {
            LayoutSheetConfig cfg = activeCfg[0];
            if (cfg == null) return;
            cbPaper.setValue(cfg.getPaperSize());
            cbOrient.setValue(cfg.isLandscape() ? "Paysage" : "Portrait");
            String scStr = String.valueOf((int) Math.round(cfg.getScale()));
            cbScale.setValue(scStr);
            cbScale.getEditor().setText(scStr);
            String rotStr = String.valueOf((int) Math.round(cfg.getViewportRotationDeg()));
            cbRot.setValue(rotStr);
            cbRot.getEditor().setText(rotStr);
            chkLockVp.setSelected(cfg.isViewportLocked());

            try {
                cbStyle.setValue(DraftingStyle.valueOf(cfg.getDraftingStyle()));
            } catch (Exception ex) {
                cbStyle.setValue(DraftingStyle.STANDARD);
            }
            fPlanNo.setText(cfg.getPlanNumber());
            fRev.setText(cfg.getRevision());
            fClient.setText(cfg.getClientName());
            fNotes.setText(cfg.getNotes());

            chkContours.setSelected(cfg.isShowContours());
            chkShading.setSelected(cfg.isShowShading());
            chkTin.setSelected(cfg.isShowTin());
            chkBlocks.setSelected(cfg.isShowBlocks());
            chkPtLabels.setSelected(cfg.isShowPointLabels());
            chkDims.setSelected(cfg.isShowDimensions());
            chkBreaklines.setSelected(cfg.isShowBreaklines());
            chkAxesParc.setSelected(cfg.isShowAxesAndParcels());
            chkGrid.setSelected(cfg.isShowGrid());
            chkNorth.setSelected(cfg.isShowNorthArrow());
            chkScaleBar.setSelected(cfg.isShowScaleBar());
            chkLegend.setSelected(cfg.isShowLegend());
            chkPtTable.setSelected(cfg.isIncludePointTable());
            chkVolTable.setSelected(cfg.isIncludeVolumeTable());
        };

        Runnable applyFormToConfig = () -> {
            LayoutSheetConfig cfg = activeCfg[0];
            if (cfg == null) return;
            boolean paperChanged = !cfg.getPaperSize().equals(cbPaper.getValue())
                    || cfg.isLandscape() != "Paysage".equals(cbOrient.getValue());

            cfg.setPaperSize(cbPaper.getValue());
            cfg.setLandscape("Paysage".equals(cbOrient.getValue()));

            String scTxt = cbScale.getEditor().getText();
            if (scTxt == null || scTxt.isBlank()) scTxt = cbScale.getValue();
            if (scTxt != null) {
                try {
                    double parsed = Double.parseDouble(scTxt.replace(",", ".").replaceAll("[^0-9.]", ""));
                    if (parsed >= 10.0) cfg.setScale(parsed);
                } catch (NumberFormatException ignored) {}
            }

            String rotTxt = cbRot.getEditor().getText();
            if (rotTxt == null || rotTxt.isBlank()) rotTxt = cbRot.getValue();
            if (rotTxt != null) {
                try {
                    cfg.setViewportRotationDeg(Double.parseDouble(rotTxt.replace(",", ".")));
                } catch (NumberFormatException ignored) {}
            }

            cfg.setViewportLocked(chkLockVp.isSelected());
            if (cbStyle.getValue() != null) {
                cfg.setDraftingStyle(cbStyle.getValue().name());
                host.onApplyStyle(cbStyle.getValue());
            }
            cfg.setPlanNumber(fPlanNo.getText());
            cfg.setRevision(fRev.getText());
            cfg.setClientName(fClient.getText());
            cfg.setNotes(fNotes.getText());

            cfg.setShowContours(chkContours.isSelected());
            cfg.setShowShading(chkShading.isSelected());
            cfg.setShowTin(chkTin.isSelected());
            cfg.setShowBlocks(chkBlocks.isSelected());
            cfg.setShowPointLabels(chkPtLabels.isSelected());
            cfg.setShowDimensions(chkDims.isSelected());
            cfg.setShowBreaklines(chkBreaklines.isSelected());
            cfg.setShowAxesAndParcels(chkAxesParc.isSelected());
            cfg.setShowGrid(chkGrid.isSelected());
            cfg.setShowNorthArrow(chkNorth.isSelected());
            cfg.setShowScaleBar(chkScaleBar.isSelected());
            cfg.setShowLegend(chkLegend.isSelected());
            cfg.setIncludePointTable(chkPtTable.isSelected());
            cfg.setIncludeVolumeTable(chkVolTable.isSelected());

            host.onLayoutUpdated(cfg, paperChanged);
            layoutList.refresh();
        };

        layoutList.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            if (newItem != null && newItem != activeCfg[0]) {
                applyFormToConfig.run();
                activeCfg[0] = newItem;
                loadFormFromConfig.run();
            }
        });

        if (activeCfg[0] != null) {
            layoutList.getSelectionModel().select(activeCfg[0]);
            loadFormFromConfig.run();
        }

        btnFitTerrain.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) {
                host.onFitTerrain(activeCfg[0]);
                loadFormFromConfig.run();
                layoutList.refresh();
            }
        });

        btnResetFrame.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) {
                host.onResetViewportFrame(activeCfg[0]);
            }
        });

        btnNew.setOnAction(e -> {
            applyFormToConfig.run();
            LayoutSheetConfig created = host.onCreateNewLayout(activeCfg[0]);
            if (created != null) {
                layoutList.getItems().setAll(host.getLayouts());
                activeCfg[0] = created;
                layoutList.getSelectionModel().select(created);
                loadFormFromConfig.run();
            }
        });

        btnDup.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) {
                LayoutSheetConfig copy = host.onDuplicateLayout(activeCfg[0]);
                if (copy != null) {
                    layoutList.getItems().setAll(host.getLayouts());
                    activeCfg[0] = copy;
                    layoutList.getSelectionModel().select(copy);
                    loadFormFromConfig.run();
                }
            }
        });

        btnRen.setOnAction(e -> {
            LayoutSheetConfig target = activeCfg[0];
            if (target == null) return;
            TextInputDialog tid = new TextInputDialog(target.getName());
            tid.setTitle("Renommer la mise en page");
            tid.setHeaderText(null);
            tid.setContentText("Nom de la présentation :");
            tid.initOwner(stage);
            tid.showAndWait().ifPresent(newName -> {
                if (!newName.isBlank()) {
                    target.setName(newName.trim());
                    host.onLayoutUpdated(target, false);
                    layoutList.refresh();
                }
            });
        });

        btnDel.setOnAction(e -> {
            LayoutSheetConfig target = activeCfg[0];
            if (target == null) return;
            if (host.onDeleteLayout(target)) {
                layoutList.getItems().setAll(host.getLayouts());
                if (!layoutList.getItems().isEmpty()) {
                    activeCfg[0] = layoutList.getItems().get(0);
                    layoutList.getSelectionModel().select(0);
                    loadFormFromConfig.run();
                }
            }
        });

        btnActivate.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) {
                host.onActivateLayout(activeCfg[0]);
            }
        });

        // --- Footer Bar ---
        Button btnExportPdf = new Button("📄 Exporter PDF");
        btnExportPdf.setStyle("-fx-background-color: #2980b9; -fx-text-fill: white; -fx-font-weight: bold;");
        btnExportPdf.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) host.onExportPdf(activeCfg[0]);
        });

        Button btnPrint = new Button("🖨️ Imprimer");
        btnPrint.setStyle("-fx-background-color: #2c3e50; -fx-text-fill: white; -fx-font-weight: bold;");
        btnPrint.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) host.onPrint(activeCfg[0]);
        });

        Button btnApply = new Button("Appliquer");
        btnApply.setOnAction(e -> applyFormToConfig.run());

        Button btnOk = new Button("Enregistrer et fermer");
        btnOk.setStyle("-fx-background-color: #10b981; -fx-text-fill: white; -fx-font-weight: bold;");
        btnOk.setOnAction(e -> {
            applyFormToConfig.run();
            if (activeCfg[0] != null) host.onActivateLayout(activeCfg[0]);
            stage.close();
        });

        Button btnCancel = new Button("Fermer");
        btnCancel.setOnAction(e -> stage.close());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(8, btnExportPdf, btnPrint, spacer, btnApply, btnOk, btnCancel);
        footer.setPadding(new Insets(10, 14, 10, 14));
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setStyle("-fx-background-color: #e5e5e5; -fx-border-color: #cccccc; -fx-border-width: 1 0 0 0;");

        root.setLeft(leftPane);
        root.setCenter(rightScroll);
        root.setBottom(footer);

        stage.setScene(new Scene(root, 960, 620));
        stage.showAndWait();
    }

    private static GridPane createTwoColGrid() {
        GridPane gp = new GridPane();
        gp.setHgap(12);
        gp.setVgap(10);
        gp.setPadding(new Insets(10));
        ColumnConstraints c0 = new ColumnConstraints(115);
        ColumnConstraints c1 = new ColumnConstraints(170);
        c1.setHgrow(Priority.ALWAYS);
        ColumnConstraints c2 = new ColumnConstraints(115);
        ColumnConstraints c3 = new ColumnConstraints(170);
        c3.setHgrow(Priority.ALWAYS);
        gp.getColumnConstraints().addAll(c0, c1, c2, c3);
        return gp;
    }
}
