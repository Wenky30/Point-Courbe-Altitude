package org.elge.spaceup.ui;

import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.DimensionAnnotation;
import org.elge.spaceup.model.LayoutSheetConfig;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.TopoBlockType;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.service.ProfileService;
import org.elge.spaceup.service.TerrainAnalysisService;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Interactive AutoCAD-grade Paper Space ("Espace Papier") canvas supporting:
 * - Independent Paper Space pan/zoom (zooming to cartouche, margins, details in mm)
 * - Embedded MVIEW Viewport with PAPIER / OBJET (MSPACE) mode switching
 * - Real millimeter-to-meter scale mapping, viewport pan/zoom, twist rotation, and lock
 * - Interactive AutoCAD blue grips to move and resize the viewport directly on the sheet
 */
public class PaperSpaceCanvas extends Pane {

    public enum SpaceMode {
        PAPER,
        MODEL_VIEWPORT
    }

    private enum DragAction {
        NONE,
        PAN_PAPER,
        PAN_VIEWPORT_MODEL,
        MOVE_VIEWPORT,
        RESIZE_TL,
        RESIZE_TR,
        RESIZE_BL,
        RESIZE_BR
    }

    public record SceneData(
            List<Point> points,
            List<Triangle> triangles,
            List<ContourSegment> contours,
            Map<String, List<Point>> groupedPoints,
            Map<String, Color> descriptionColors,
            Set<String> closedLoops,
            Set<String> breaklineDescriptions,
            List<List<Point>> customBreaklines,
            List<Point> outerBoundary,
            List<List<Point>> holePolygons,
            List<AlignmentAxis> axes,
            List<Parcel> parcels,
            List<DimensionAnnotation> dimensions,
            String projectTitle,
            String surveyorName,
            String coordSystem,
            String shadingPalette,
            double shadingOpacity,
            double tinOpacity,
            boolean showPointIds,
            boolean showAltitudes,
            boolean showDescriptions,
            TerrainAnalysisService.TerrainStats terrainStats,
            TerrainAnalysisService.EarthworkResult earthworkResult,
            TerrainAnalysisService.SurfaceComparisonResult surfaceComparison
    ) {}

    public record HudState(
            SpaceMode mode,
            boolean locked,
            double paperZoomPercent,
            double viewportScale,
            double rotationDeg,
            double cursorPaperMmX,
            double cursorPaperMmY,
            boolean cursorInViewport,
            double cursorWorldX,
            double cursorWorldY,
            String statusMessage
    ) {}

    private final Canvas canvas = new Canvas(900, 620);
    private final LayoutSheetConfig config;

    private SceneData data;
    private Consumer<HudState> hudListener;
    private Runnable scaleChangedListener;

    // Camera 1: Paper Space (pixels per mm + origin of sheet (0,0) on screen)
    private double paperZoom = 2.0;
    private double paperOriginX = 40.0;
    private double paperOriginY = 30.0;
    private boolean initializedExtents = false;

    // Mode & Interaction
    private SpaceMode spaceMode = SpaceMode.PAPER;
    private boolean viewportSelected = false;
    private DragAction dragAction = DragAction.NONE;
    private double lastMouseX;
    private double lastMouseY;
    private double dragStartVpX;
    private double dragStartVpY;
    private double dragStartVpW;
    private double dragStartVpH;

    // Cursor tracking for HUD
    private double lastPaperMmX = 0.0;
    private double lastPaperMmY = 0.0;
    private boolean lastCursorInVp = false;
    private double lastWorldX = 0.0;
    private double lastWorldY = 0.0;
    private String transientMessage = null;

    public PaperSpaceCanvas(LayoutSheetConfig config) {
        this.config = config;
        getChildren().add(canvas);
        setStyle("-fx-background-color: #e5e7eb;");
        setFocusTraversable(true);

        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        widthProperty().addListener((o, ov, nv) -> {
            if (!initializedExtents && nv.doubleValue() > 40 && getHeight() > 40) {
                zoomToPaperExtents();
            } else {
                render();
            }
        });
        heightProperty().addListener((o, ov, nv) -> {
            if (!initializedExtents && getWidth() > 40 && nv.doubleValue() > 40) {
                zoomToPaperExtents();
            } else {
                render();
            }
        });

        installInteractions();
    }

    public Canvas getCanvas() {
        return canvas;
    }

    public SpaceMode getSpaceMode() {
        return spaceMode;
    }

    public void setSpaceMode(SpaceMode targetMode) {
        if (targetMode == SpaceMode.MODEL_VIEWPORT && config.isViewportLocked()) {
            this.spaceMode = SpaceMode.PAPER;
            this.transientMessage = "Cadre figé : débloquez-le pour naviguer dans le terrain.";
        } else {
            this.spaceMode = targetMode;
            this.transientMessage = (targetMode == SpaceMode.MODEL_VIEWPORT)
                    ? "Navigation terrain active dans le cadre : molette = zoom, glisser = déplacer (Échap = Vue Feuille)."
                    : "Vue Feuille active : molette = zoom feuille, double-clic dans le cadre = naviguer dans le terrain.";
            if (targetMode == SpaceMode.MODEL_VIEWPORT) {
                viewportSelected = false;
                requestFocus();
            }
        }
        updateCursor(lastMouseX, lastMouseY);
        render();
        emitHud();
    }

    public void setSceneData(SceneData data) {
        this.data = data;
        if (config.getViewportCenterX() == null || config.getViewportCenterY() == null) {
            ensureDefaultViewportCenter();
        }
        render();
        emitHud();
    }

    public void setHudListener(Consumer<HudState> hudListener) {
        this.hudListener = hudListener;
    }

    public void setScaleChangedListener(Runnable scaleChangedListener) {
        this.scaleChangedListener = scaleChangedListener;
    }

    public void zoomToPaperExtents() {
        double cw = canvas.getWidth();
        double ch = canvas.getHeight();
        if (cw <= 40 || ch <= 40) return;

        double swMm = config.getPaperWidthMm();
        double shMm = config.getPaperHeightMm();
        double pad = 28.0;
        double fit = Math.min((cw - pad * 2) / swMm, (ch - pad * 2) / shMm);
        this.paperZoom = Math.max(0.25, fit);
        this.paperOriginX = (cw - swMm * paperZoom) / 2.0;
        this.paperOriginY = (ch - shMm * paperZoom) / 2.0;
        this.initializedExtents = true;
        this.transientMessage = "Feuille ajustée (" + (int) swMm + "×" + (int) shMm + " mm).";
        render();
        emitHud();
    }

    public void fitTerrainInViewport() {
        if (data == null || data.points() == null || data.points().isEmpty()) return;
        double[] b = computeWorldBounds(data.points());
        double spanX = Math.max(1.0, b[1] - b[0]);
        double spanY = Math.max(1.0, b[3] - b[2]);
        config.setViewportCenterX((b[0] + b[1]) / 2.0);
        config.setViewportCenterY((b[2] + b[3]) / 2.0);

        double vpWMm = Math.max(10.0, config.getViewportW() * config.getPaperWidthMm() * 0.88);
        double vpHMm = Math.max(10.0, config.getViewportH() * config.getPaperHeightMm() * 0.88);

        // Rotate bounding box extents conservatively if rotated
        double rad = Math.toRadians(config.getViewportRotationDeg());
        double cos = Math.abs(Math.cos(rad));
        double sin = Math.abs(Math.sin(rad));
        double effW = spanX * cos + spanY * sin;
        double effH = spanX * sin + spanY * cos;

        double neededScaleX = (effW * 1000.0) / vpWMm;
        double neededScaleY = (effH * 1000.0) / vpHMm;
        double rawScale = Math.max(neededScaleX, neededScaleY);
        config.setScale(Math.max(50.0, Math.round(rawScale / 10.0) * 10.0));
        if (scaleChangedListener != null) scaleChangedListener.run();
        this.transientMessage = "Terrain ajusté au cadre (1:" + (int) Math.round(config.getScale()) + ").";
        render();
        emitHud();
    }

    public void centerViewportOn(double worldX, double worldY) {
        config.setViewportCenterX(worldX);
        config.setViewportCenterY(worldY);
        this.transientMessage = String.format(Locale.US, "Fenêtre centrée sur X=%.2f, Y=%.2f", worldX, worldY);
        render();
        emitHud();
    }

    public void resetViewportFrame() {
        config.setViewportX(0.045);
        config.setViewportY(0.055);
        config.setViewportW(0.910);
        config.setViewportH(0.690);
        this.transientMessage = "Cadre de fenêtre réinitialisé.";
        render();
        emitHud();
    }

    private void ensureDefaultViewportCenter() {
        if (data == null || data.points() == null || data.points().isEmpty()) return;
        double[] b = computeWorldBounds(data.points());
        if (config.getViewportCenterX() == null) config.setViewportCenterX((b[0] + b[1]) / 2.0);
        if (config.getViewportCenterY() == null) config.setViewportCenterY((b[2] + b[3]) / 2.0);
    }

    private double[] computeWorldBounds(List<Point> pts) {
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Point p : pts) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getY() < minY) minY = p.getY();
            if (p.getY() > maxY) maxY = p.getY();
        }
        return new double[]{minX, maxX, minY, maxY};
    }

    private void installInteractions() {
        setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE && spaceMode == SpaceMode.MODEL_VIEWPORT) {
                setSpaceMode(SpaceMode.PAPER);
                e.consume();
            }
        });

        canvas.setOnMouseMoved(e -> {
            lastMouseX = e.getX();
            lastMouseY = e.getY();
            updateHoverTracking(e.getX(), e.getY());
            updateCursor(e.getX(), e.getY());
            emitHud();
        });

        canvas.setOnMousePressed(e -> {
            requestFocus();
            lastMouseX = e.getX();
            lastMouseY = e.getY();

            if (e.getButton() == MouseButton.MIDDLE && e.getClickCount() == 2) {
                if (spaceMode == SpaceMode.MODEL_VIEWPORT && !config.isViewportLocked()) {
                    fitTerrainInViewport();
                } else {
                    zoomToPaperExtents();
                }
                return;
            }

            if (e.getClickCount() == 2 && e.getButton() == MouseButton.PRIMARY) {
                if (isInsideViewportScreen(e.getX(), e.getY())) {
                    if (spaceMode == SpaceMode.PAPER) {
                        setSpaceMode(SpaceMode.MODEL_VIEWPORT);
                        return;
                    }
                } else if (spaceMode == SpaceMode.MODEL_VIEWPORT) {
                    setSpaceMode(SpaceMode.PAPER);
                    return;
                }
            }

            if (e.getButton() == MouseButton.MIDDLE) {
                dragAction = (spaceMode == SpaceMode.MODEL_VIEWPORT && !config.isViewportLocked())
                        ? DragAction.PAN_VIEWPORT_MODEL
                        : DragAction.PAN_PAPER;
                canvas.setCursor(Cursor.CLOSED_HAND);
                return;
            }

            if (e.getButton() == MouseButton.PRIMARY) {
                if (spaceMode == SpaceMode.MODEL_VIEWPORT && !config.isViewportLocked()) {
                    if (isInsideViewportScreen(e.getX(), e.getY())) {
                        dragAction = DragAction.PAN_VIEWPORT_MODEL;
                        canvas.setCursor(Cursor.CLOSED_HAND);
                    } else {
                        dragAction = DragAction.PAN_PAPER;
                        canvas.setCursor(Cursor.CLOSED_HAND);
                    }
                    return;
                }

                // PAPIER mode: check viewport grips if selected, or border click to select
                DragAction gripHit = hitTestViewportGrips(e.getX(), e.getY());
                if (gripHit != DragAction.NONE) {
                    dragAction = gripHit;
                    dragStartVpX = config.getViewportX();
                    dragStartVpY = config.getViewportY();
                    dragStartVpW = config.getViewportW();
                    dragStartVpH = config.getViewportH();
                    return;
                }

                if (isNearViewportBorder(e.getX(), e.getY())) {
                    viewportSelected = true;
                    dragAction = DragAction.MOVE_VIEWPORT;
                    dragStartVpX = config.getViewportX();
                    dragStartVpY = config.getViewportY();
                    dragStartVpW = config.getViewportW();
                    dragStartVpH = config.getViewportH();
                    transientMessage = "Cadre sélectionné : tirez les poignées bleues pour ajuster.";
                    render();
                    emitHud();
                    return;
                }

                viewportSelected = false;
                dragAction = DragAction.PAN_PAPER;
                canvas.setCursor(Cursor.CLOSED_HAND);
                render();
            }
        });

        canvas.setOnMouseDragged(e -> {
            double dx = e.getX() - lastMouseX;
            double dy = e.getY() - lastMouseY;
            lastMouseX = e.getX();
            lastMouseY = e.getY();

            double swMm = config.getPaperWidthMm();
            double shMm = config.getPaperHeightMm();

            switch (dragAction) {
                case PAN_PAPER -> {
                    paperOriginX += dx;
                    paperOriginY += dy;
                    render();
                }
                case PAN_VIEWPORT_MODEL -> {
                    ensureDefaultViewportCenter();
                    double mmPerMeter = 1000.0 / Math.max(10.0, config.getScale());
                    double pxPerMeter = mmPerMeter * paperZoom;
                    double rad = Math.toRadians(config.getViewportRotationDeg());
                    // Screen drag (+dx right, +dy down) moves terrain under cursor in same direction,
                    // so viewport center shifts in opposite rotated world vector
                    double rx = -dx / pxPerMeter;
                    double ry = dy / pxPerMeter;
                    double wxShift = rx * Math.cos(rad) + ry * Math.sin(rad);
                    double wyShift = -rx * Math.sin(rad) + ry * Math.cos(rad);
                    config.setViewportCenterX((config.getViewportCenterX() != null ? config.getViewportCenterX() : 0.0) + wxShift);
                    config.setViewportCenterY((config.getViewportCenterY() != null ? config.getViewportCenterY() : 0.0) + wyShift);
                    render();
                }
                case MOVE_VIEWPORT -> {
                    double dNormX = (dx / paperZoom) / swMm;
                    double dNormY = (dy / paperZoom) / shMm;
                    double nx = Math.max(0.02, Math.min(0.98 - config.getViewportW(), config.getViewportX() + dNormX));
                    double ny = Math.max(0.02, Math.min(0.98 - config.getViewportH(), config.getViewportY() + dNormY));
                    config.setViewportX(nx);
                    config.setViewportY(ny);
                    render();
                }
                case RESIZE_TL -> resizeViewport(dx / (paperZoom * swMm), dy / (paperZoom * shMm), true, true);
                case RESIZE_TR -> resizeViewport(dx / (paperZoom * swMm), dy / (paperZoom * shMm), false, true);
                case RESIZE_BL -> resizeViewport(dx / (paperZoom * swMm), dy / (paperZoom * shMm), true, false);
                case RESIZE_BR -> resizeViewport(dx / (paperZoom * swMm), dy / (paperZoom * shMm), false, false);
                default -> {}
            }
            updateHoverTracking(e.getX(), e.getY());
            emitHud();
        });

        canvas.setOnMouseReleased(e -> {
            dragAction = DragAction.NONE;
            updateCursor(e.getX(), e.getY());
        });

        canvas.setOnScroll(e -> {
            double delta = e.getDeltaY();
            if (Math.abs(delta) < 1e-6) return;
            double factor = delta > 0 ? 1.14 : (1.0 / 1.14);

            if (spaceMode == SpaceMode.MODEL_VIEWPORT && !config.isViewportLocked()) {
                // Zoom Model inside active viewport centered under mouse cursor!
                ensureDefaultViewportCenter();
                double[] beforeWorld = screenToWorld(e.getX(), e.getY());
                double newScale = Math.max(20.0, Math.min(25000.0, config.getScale() / factor));
                config.setScale(newScale);

                double[] mmMouse = screenToPaperMm(e.getX(), e.getY());
                double vpCenterMmX = (config.getViewportX() + config.getViewportW() / 2.0) * config.getPaperWidthMm();
                double vpCenterMmY = (config.getViewportY() + config.getViewportH() / 2.0) * config.getPaperHeightMm();
                double newMmPerMeter = 1000.0 / newScale;
                double rx = (mmMouse[0] - vpCenterMmX) / newMmPerMeter;
                double ry = -(mmMouse[1] - vpCenterMmY) / newMmPerMeter;
                double rad = Math.toRadians(config.getViewportRotationDeg());
                double dx = rx * Math.cos(rad) + ry * Math.sin(rad);
                double dy = -rx * Math.sin(rad) + ry * Math.cos(rad);
                config.setViewportCenterX(beforeWorld[0] - dx);
                config.setViewportCenterY(beforeWorld[1] - dy);

                if (scaleChangedListener != null) scaleChangedListener.run();
            } else {
                // Zoom Paper Space around cursor
                double[] mmBefore = screenToPaperMm(e.getX(), e.getY());
                double nextZoom = Math.max(0.20, Math.min(25.0, paperZoom * factor));
                paperZoom = nextZoom;
                paperOriginX = e.getX() - mmBefore[0] * paperZoom;
                paperOriginY = e.getY() - mmBefore[1] * paperZoom;
            }
            updateHoverTracking(e.getX(), e.getY());
            render();
            emitHud();
            e.consume();
        });
    }

    private void resizeViewport(double dNormX, double dNormY, boolean anchorLeft, boolean anchorTop) {
        double x = config.getViewportX();
        double y = config.getViewportY();
        double w = config.getViewportW();
        double h = config.getViewportH();

        if (anchorLeft) {
            double maxMove = w - 0.16;
            double shift = Math.min(maxMove, Math.max(0.02 - x, dNormX));
            x += shift;
            w -= shift;
        } else {
            w = Math.max(0.16, Math.min(0.98 - x, w + dNormX));
        }
        if (anchorTop) {
            double maxMove = h - 0.16;
            double shift = Math.min(maxMove, Math.max(0.02 - y, dNormY));
            y += shift;
            h -= shift;
        } else {
            h = Math.max(0.16, Math.min(0.96 - y, h + dNormY));
        }

        config.setViewportX(x);
        config.setViewportY(y);
        config.setViewportW(w);
        config.setViewportH(h);
        render();
    }

    private void updateHoverTracking(double sx, double sy) {
        double[] mm = screenToPaperMm(sx, sy);
        lastPaperMmX = mm[0];
        lastPaperMmY = mm[1];
        lastCursorInVp = isInsideViewportScreen(sx, sy);
        if (lastCursorInVp) {
            double[] w = screenToWorld(sx, sy);
            lastWorldX = w[0];
            lastWorldY = w[1];
        }
    }

    private void updateCursor(double sx, double sy) {
        if (dragAction != DragAction.NONE) return;
        if (spaceMode == SpaceMode.MODEL_VIEWPORT && !config.isViewportLocked()) {
            canvas.setCursor(isInsideViewportScreen(sx, sy) ? Cursor.CROSSHAIR : Cursor.DEFAULT);
            return;
        }
        DragAction grip = hitTestViewportGrips(sx, sy);
        switch (grip) {
            case RESIZE_TL, RESIZE_BR -> canvas.setCursor(Cursor.NW_RESIZE);
            case RESIZE_TR, RESIZE_BL -> canvas.setCursor(Cursor.NE_RESIZE);
            default -> canvas.setCursor(isNearViewportBorder(sx, sy) ? Cursor.MOVE : Cursor.DEFAULT);
        }
    }

    private double[] viewportScreenRect() {
        double swMm = config.getPaperWidthMm();
        double shMm = config.getPaperHeightMm();
        double x = paperOriginX + (config.getViewportX() * swMm) * paperZoom;
        double y = paperOriginY + (config.getViewportY() * shMm) * paperZoom;
        double w = (config.getViewportW() * swMm) * paperZoom;
        double h = (config.getViewportH() * shMm) * paperZoom;
        return new double[]{x, y, w, h};
    }

    private boolean isInsideViewportScreen(double sx, double sy) {
        double[] vr = viewportScreenRect();
        return sx >= vr[0] && sx <= vr[0] + vr[2] && sy >= vr[1] && sy <= vr[1] + vr[3];
    }

    private boolean isNearViewportBorder(double sx, double sy) {
        double[] vr = viewportScreenRect();
        double tol = 7.0;
        boolean inOuter = sx >= vr[0] - tol && sx <= vr[0] + vr[2] + tol && sy >= vr[1] - tol && sy <= vr[1] + vr[3] + tol;
        boolean inInner = sx > vr[0] + tol && sx < vr[0] + vr[2] - tol && sy > vr[1] + tol && sy < vr[1] + vr[3] - tol;
        return inOuter && !inInner;
    }

    private DragAction hitTestViewportGrips(double sx, double sy) {
        if (!viewportSelected || spaceMode != SpaceMode.PAPER) return DragAction.NONE;
        double[] vr = viewportScreenRect();
        double tol = 8.0;
        if (Math.hypot(sx - vr[0], sy - vr[1]) <= tol) return DragAction.RESIZE_TL;
        if (Math.hypot(sx - (vr[0] + vr[2]), sy - vr[1]) <= tol) return DragAction.RESIZE_TR;
        if (Math.hypot(sx - vr[0], sy - (vr[1] + vr[3])) <= tol) return DragAction.RESIZE_BL;
        if (Math.hypot(sx - (vr[0] + vr[2]), sy - (vr[1] + vr[3])) <= tol) return DragAction.RESIZE_BR;
        return DragAction.NONE;
    }

    private double[] paperMmToScreen(double mmX, double mmY) {
        return new double[]{paperOriginX + mmX * paperZoom, paperOriginY + mmY * paperZoom};
    }

    private double[] screenToPaperMm(double sx, double sy) {
        return new double[]{(sx - paperOriginX) / paperZoom, (sy - paperOriginY) / paperZoom};
    }

    private double[] worldToScreen(double wx, double wy) {
        double swMm = config.getPaperWidthMm();
        double shMm = config.getPaperHeightMm();
        double vpCenterMmX = (config.getViewportX() + config.getViewportW() / 2.0) * swMm;
        double vpCenterMmY = (config.getViewportY() + config.getViewportH() / 2.0) * shMm;
        double cx = config.getViewportCenterX() != null ? config.getViewportCenterX() : 0.0;
        double cy = config.getViewportCenterY() != null ? config.getViewportCenterY() : 0.0;
        double mmPerMeter = 1000.0 / Math.max(10.0, config.getScale());
        double rad = Math.toRadians(config.getViewportRotationDeg());

        double dx = wx - cx;
        double dy = wy - cy;
        double rx = dx * Math.cos(rad) - dy * Math.sin(rad);
        double ry = dx * Math.sin(rad) + dy * Math.cos(rad);

        double mmX = vpCenterMmX + rx * mmPerMeter;
        double mmY = vpCenterMmY - ry * mmPerMeter;
        return paperMmToScreen(mmX, mmY);
    }

    private double[] screenToWorld(double sx, double sy) {
        double[] mm = screenToPaperMm(sx, sy);
        double swMm = config.getPaperWidthMm();
        double shMm = config.getPaperHeightMm();
        double vpCenterMmX = (config.getViewportX() + config.getViewportW() / 2.0) * swMm;
        double vpCenterMmY = (config.getViewportY() + config.getViewportH() / 2.0) * shMm;
        double cx = config.getViewportCenterX() != null ? config.getViewportCenterX() : 0.0;
        double cy = config.getViewportCenterY() != null ? config.getViewportCenterY() : 0.0;
        double mmPerMeter = 1000.0 / Math.max(10.0, config.getScale());
        double rad = Math.toRadians(config.getViewportRotationDeg());

        double rx = (mm[0] - vpCenterMmX) / mmPerMeter;
        double ry = -(mm[1] - vpCenterMmY) / mmPerMeter;
        double dx = rx * Math.cos(rad) + ry * Math.sin(rad);
        double dy = -rx * Math.sin(rad) + ry * Math.cos(rad);
        return new double[]{cx + dx, cy + dy};
    }

    private void emitHud() {
        if (hudListener == null) return;
        double baseFitZoom = Math.max(0.25, Math.min(
                (Math.max(400, canvas.getWidth()) - 56.0) / config.getPaperWidthMm(),
                (Math.max(300, canvas.getHeight()) - 56.0) / config.getPaperHeightMm()));
        double zoomPct = (paperZoom / baseFitZoom) * 100.0;
        hudListener.accept(new HudState(
                spaceMode,
                config.isViewportLocked(),
                zoomPct,
                config.getScale(),
                config.getViewportRotationDeg(),
                lastPaperMmX,
                lastPaperMmY,
                lastCursorInVp,
                lastWorldX,
                lastWorldY,
                transientMessage
        ));
    }

    public void render() {
        double cw = canvas.getWidth();
        double ch = canvas.getHeight();
        if (cw <= 20 || ch <= 20) return;

        GraphicsContext gc = canvas.getGraphicsContext2D();

        // 1. TCG Pro Light Drafting Desk Backdrop + Subtle Grid
        gc.setFill(Color.web("#e5e7eb"));
        gc.fillRect(0, 0, cw, ch);
        drawDeskGrid(gc, cw, ch);

        double swMm = config.getPaperWidthMm();
        double shMm = config.getPaperHeightMm();
        double sx0 = paperOriginX;
        double sy0 = paperOriginY;
        double swPx = swMm * paperZoom;
        double shPx = shMm * paperZoom;

        // 2. Soft drop shadow + Paper Sheet
        gc.setFill(Color.web("#64748b", 0.22));
        gc.fillRect(sx0 + 5, sy0 + 5, swPx, shPx);
        gc.setFill(Color.web("#fffdf7"));
        gc.fillRect(sx0, sy0, swPx, shPx);
        gc.setStroke(Color.web("#9ca3af"));
        gc.setLineWidth(1.0);
        gc.strokeRect(sx0, sy0, swPx, shPx);

        // Header label above sheet matching app typography
        gc.setFill(Color.web("#2c3e50"));
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 11));
        gc.fillText(String.format(Locale.US, "%s  •  %s %s (%.0f × %.0f mm)  •  Échelle 1:%.0f",
                config.getName(),
                config.getPaperSize(),
                config.isLandscape() ? "Paysage" : "Portrait",
                swMm, shMm, config.getScale()), sx0, sy0 - 7);

        // Printable Margin Frame (dashed) & Inner Border (8 mm)
        double marginPx = 5.0 * paperZoom;
        double framePx = 8.0 * paperZoom;
        gc.save();
        gc.setStroke(Color.web("#93c5fd"));
        gc.setLineWidth(0.75);
        gc.setLineDashes(4, 3);
        gc.strokeRect(sx0 + marginPx, sy0 + marginPx, swPx - marginPx * 2, shPx - marginPx * 2);
        gc.restore();

        gc.setStroke(Color.web("#2c3e50"));
        gc.setLineWidth(Math.max(1.0, 0.45 * paperZoom));
        gc.strokeRect(sx0 + framePx, sy0 + framePx, swPx - framePx * 2, shPx - framePx * 2);

        drawFoldingMarks(gc, sx0, sy0, swMm, shMm);

        // 3. Plan Frame Viewport Rendering
        double[] vr = viewportScreenRect();
        double vpX = vr[0], vpY = vr[1], vpW = vr[2], vpH = vr[3];
        renderViewportContents(gc, vpX, vpY, vpW, vpH);

        // Viewport coordinate ticks (Carroyage X/Y along frame)
        if (config.isShowGrid()) {
            drawViewportBorderTicks(gc, vpX, vpY, vpW, vpH);
        }

        // Viewport Frame Border + Active/Selected Indicator
        if (spaceMode == SpaceMode.MODEL_VIEWPORT) {
            gc.setStroke(Color.web("#2980b9"));
            gc.setLineWidth(2.6);
            gc.strokeRect(vpX, vpY, vpW, vpH);

            gc.setFill(Color.web("#2980b9"));
            gc.fillRoundRect(vpX + 8, vpY - 17, 270, 16, 3, 3);
            gc.setFill(Color.WHITE);
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 9.5));
            gc.fillText("VUE TERRAIN ACTIVE (Molette = Zoom • Échap = Feuille)", vpX + 14, vpY - 5);
        } else {
            gc.setStroke(viewportSelected ? Color.web("#2980b9") : Color.web("#64748b"));
            gc.setLineWidth(viewportSelected ? 1.8 : 0.9);
            if (viewportSelected) gc.setLineDashes(5, 3);
            gc.strokeRect(vpX, vpY, vpW, vpH);
            gc.setLineDashes(null);

            if (viewportSelected) {
                drawBlueGrip(gc, vpX, vpY);
                drawBlueGrip(gc, vpX + vpW, vpY);
                drawBlueGrip(gc, vpX, vpY + vpH);
                drawBlueGrip(gc, vpX + vpW, vpY + vpH);
                drawBlueGrip(gc, vpX + vpW / 2.0, vpY);
            }
        }

        // Lock badge on top-right corner of frame
        if (config.isViewportLocked()) {
            gc.setFill(Color.web("#f59e0b"));
            gc.fillRoundRect(vpX + vpW - 76, vpY + 5, 70, 16, 3, 3);
            gc.setFill(Color.web("#1e293b"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 9));
            gc.fillText("🔒 FIGÉ", vpX + vpW - 68, vpY + 16);
        }

        // 4. Paper-Space Overlays (in mm coordinates on the sheet)
        if (config.isShowNorthArrow()) {
            drawNorthArrow(gc, swMm - 20.0, 22.0, -config.getViewportRotationDeg());
        }
        if (config.isShowScaleBar()) {
            drawGraphicScaleBar(gc, 14.0, shMm - 15.0);
        }
        drawCartouche(gc, swMm, shMm);
        drawBottomLeftPanels(gc, swMm, shMm);
    }

    private void drawDeskGrid(GraphicsContext gc, double cw, double ch) {
        double stepMm = 20.0;
        if (paperZoom < 0.7) stepMm = 50.0;
        else if (paperZoom > 5.0) stepMm = 10.0;
        double stepPx = stepMm * paperZoom;
        if (stepPx < 10.0) return;

        gc.setStroke(Color.web("#cbd5e1", 0.65));
        gc.setLineWidth(0.6);
        double startX = paperOriginX % stepPx;
        if (startX > 0) startX -= stepPx;
        for (double x = startX; x <= cw; x += stepPx) {
            gc.strokeLine(x, 0, x, ch);
        }
        double startY = paperOriginY % stepPx;
        if (startY > 0) startY -= stepPx;
        for (double y = startY; y <= ch; y += stepPx) {
            gc.strokeLine(0, y, cw, y);
        }
    }

    private void drawFoldingMarks(GraphicsContext gc, double sx0, double sy0, double swMm, double shMm) {
        gc.setStroke(Color.web("#94a3b8"));
        gc.setLineWidth(0.8);
        double tick = 3.5 * paperZoom;
        for (double x = 210.0; x < swMm - 5.0; x += 190.0) {
            double px = sx0 + x * paperZoom;
            gc.strokeLine(px, sy0, px, sy0 + tick);
            gc.strokeLine(px, sy0 + shMm * paperZoom, px, sy0 + shMm * paperZoom - tick);
        }
        for (double y = 297.0; y < shMm - 5.0; y += 297.0) {
            double py = sy0 + y * paperZoom;
            gc.strokeLine(sx0, py, sx0 + tick, py);
            gc.strokeLine(sx0 + swMm * paperZoom, py, sx0 + swMm * paperZoom - tick, py);
        }
    }

    private void drawBlueGrip(GraphicsContext gc, double x, double y) {
        gc.setFill(Color.web("#2563eb"));
        gc.fillRect(x - 4, y - 4, 8, 8);
        gc.setStroke(Color.WHITE);
        gc.setLineWidth(1.0);
        gc.strokeRect(x - 4, y - 4, 8, 8);
    }

    private void renderViewportContents(GraphicsContext gc, double vpX, double vpY, double vpW, double vpH) {
        gc.save();
        gc.beginPath();
        gc.rect(vpX, vpY, vpW, vpH);
        gc.clip();

        gc.setFill(Color.WHITE);
        gc.fillRect(vpX, vpY, vpW, vpH);

        if (data == null || data.points() == null || data.points().isEmpty()) {
            gc.setFill(Color.web("#64748b"));
            gc.setFont(Font.font("Segoe UI", 12));
            gc.fillText("Aucun point chargé dans le Modèle Terrain.", vpX + 18, vpY + 32);
            gc.restore();
            return;
        }

        ensureDefaultViewportCenter();

        // Viewport Metric Grid (clipped inside viewport)
        if (config.isShowGrid()) {
            drawViewportMetricGrid(gc, vpX, vpY, vpW, vpH);
        }

        // 1. Triangles: Hypsometric / Slope / DeltaZ Shading & TIN
        if (data.triangles() != null && (config.isShowShading() || config.isShowTin())) {
            double minZ = data.points().stream().mapToDouble(Point::getZ).min().orElse(0);
            double maxZ = data.points().stream().mapToDouble(Point::getZ).max().orElse(1);
            double zRange = maxZ - minZ;

            for (Triangle t : data.triangles()) {
                double[] p1 = worldToScreen(t.getP1().getX(), t.getP1().getY());
                double[] p2 = worldToScreen(t.getP2().getX(), t.getP2().getY());
                double[] p3 = worldToScreen(t.getP3().getX(), t.getP3().getY());
                if (isTriangleOutside(p1, p2, p3, vpX, vpY, vpW, vpH)) continue;

                double[] xs = {p1[0], p2[0], p3[0]};
                double[] ys = {p1[1], p2[1], p3[1]};

                if (config.isShowShading()) {
                    Color baseColor;
                    if ("Écarts ΔZ (TN/Projet)".equals(data.shadingPalette()) && data.surfaceComparison() != null) {
                        Double dz = data.surfaceComparison().triangleMeanDeltaZ().get(t);
                        baseColor = Color.web(TerrainAnalysisService.deltaZColorHex(dz != null ? dz : Double.NaN));
                    } else if ("Pentes (%)".equals(data.shadingPalette())) {
                        baseColor = Color.web(TerrainAnalysisService.slopeColorHex(TerrainAnalysisService.slopePercent(t)));
                    } else {
                        double avgZ = (t.getP1().getZ() + t.getP2().getZ() + t.getP3().getZ()) / 3.0;
                        baseColor = hypsometricColor(avgZ, minZ, zRange, data.shadingPalette());
                    }
                    gc.setFill(Color.color(baseColor.getRed(), baseColor.getGreen(), baseColor.getBlue(), data.shadingOpacity() * 0.8));
                    gc.fillPolygon(xs, ys, 3);
                }

                if (config.isShowTin()) {
                    gc.setStroke(Color.web("#475569", Math.min(0.85, data.tinOpacity() + 0.15)));
                    gc.setLineWidth(Math.max(0.4, 0.22 * paperZoom));
                    gc.strokePolygon(xs, ys, 3);
                }
            }
        }

        // 2. Contours + Labels
        if (config.isShowContours() && data.contours() != null) {
            Map<Double, double[]> lastLabel = new HashMap<>();
            double labelSize = Math.max(6.5, Math.min(11.0, 2.4 * paperZoom));
            for (ContourSegment s : data.contours()) {
                double[] p1 = worldToScreen(s.getX1(), s.getY1());
                double[] p2 = worldToScreen(s.getX2(), s.getY2());
                gc.setStroke(s.isMajor() ? Color.web("#c2410c") : Color.web("#0284c7"));
                gc.setLineWidth(s.isMajor() ? Math.max(1.0, 0.45 * paperZoom) : Math.max(0.5, 0.22 * paperZoom));
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);

                if (s.isMajor() && paperZoom >= 1.0) {
                    double mx = (p1[0] + p2[0]) / 2.0;
                    double my = (p1[1] + p2[1]) / 2.0;
                    if (mx >= vpX + 10 && mx <= vpX + vpW - 10 && my >= vpY + 10 && my <= vpY + vpH - 10) {
                        double[] prev = lastLabel.get(s.getZ());
                        if (prev == null || Math.hypot(mx - prev[0], my - prev[1]) > 140) {
                            double ang = Math.toDegrees(Math.atan2(p2[1] - p1[1], p2[0] - p1[0]));
                            if (ang > 90 || ang < -90) ang += 180;
                            String txt = String.format(Locale.US, "%.2f", s.getZ());
                            gc.save();
                            gc.translate(mx, my);
                            gc.rotate(ang);
                            gc.setFill(Color.web("#ffffff", 0.8));
                            gc.fillRect(-txt.length() * labelSize * 0.3, -labelSize * 0.85, txt.length() * labelSize * 0.6, labelSize);
                            gc.setFill(Color.web("#9a3412"));
                            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, labelSize));
                            gc.fillText(txt, -txt.length() * labelSize * 0.28, 0);
                            gc.restore();
                            lastLabel.put(s.getZ(), new double[]{mx, my});
                        }
                    }
                }
            }
        }

        // 3. Links, Breaklines, Outer Boundary, Holes
        if (data.descriptionColors() != null && data.groupedPoints() != null) {
            data.descriptionColors().forEach((desc, col) -> {
                List<Point> pts = data.groupedPoints().get(desc);
                if (pts == null || pts.size() < 2) return;
                gc.setStroke(col != null ? col : Color.web("#64748b"));
                gc.setLineWidth(Math.max(0.8, 0.35 * paperZoom));
                gc.beginPath();
                for (int i = 0; i < pts.size(); i++) {
                    double[] p = worldToScreen(pts.get(i).getX(), pts.get(i).getY());
                    if (i == 0) gc.moveTo(p[0], p[1]);
                    else gc.lineTo(p[0], p[1]);
                }
                if (data.closedLoops() != null && data.closedLoops().contains(desc) && pts.size() >= 3) {
                    gc.closePath();
                }
                gc.stroke();
            });
        }

        if (config.isShowBreaklines()) {
            if (data.breaklineDescriptions() != null && data.groupedPoints() != null) {
                for (String desc : data.breaklineDescriptions()) {
                    strokePolyline(gc, data.groupedPoints().get(desc), Color.web("#ea580c"), 1.6, true);
                }
            }
            if (data.customBreaklines() != null) {
                for (List<Point> line : data.customBreaklines()) {
                    strokePolyline(gc, line, Color.web("#ea580c"), 1.8, true);
                }
            }
        }

        if (data.outerBoundary() != null && data.outerBoundary().size() >= 3) {
            strokePolygon(gc, data.outerBoundary(), null, Color.web("#1e3a8a"), 1.6, true);
        }
        if (data.holePolygons() != null) {
            for (List<Point> hole : data.holePolygons()) {
                if (hole != null && hole.size() >= 3) {
                    strokePolygon(gc, hole, Color.web("#dc2626", 0.12), Color.web("#dc2626"), 1.3, true);
                }
            }
        }

        // 4. Parcels & Alignment Axes
        if (config.isShowAxesAndParcels()) {
            if (data.parcels() != null) {
                for (Parcel parcel : data.parcels()) {
                    List<Point> pv = parcel.getVertices();
                    if (pv.size() < 3) continue;
                    strokePolygon(gc, pv, Color.web("#10b981", 0.14), Color.web("#059669"), 1.4, false);
                    double[] cent = parcel.getCentroid2D();
                    double[] cScr = worldToScreen(cent[0], cent[1]);
                    if (paperZoom >= 0.85) {
                        TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
                        gc.setFill(Color.web("#065f46"));
                        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, Math.max(7.5, Math.min(11, 2.5 * paperZoom))));
                        gc.fillText(String.format(Locale.US, "%s (%.0f m²)", parcel.getName(), pm.area2DM2()), cScr[0] - 28, cScr[1]);
                    }
                }
            }
            if (data.axes() != null) {
                for (AlignmentAxis axis : data.axes()) {
                    strokePolyline(gc, axis.getVertices(), Color.web("#7c3aed"), 1.8, false);
                    if (paperZoom >= 0.9) {
                        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, Math.max(7.0, Math.min(10, 2.3 * paperZoom))));
                        for (ProfileService.ChainageMark mark : ProfileService.computeChainage(axis)) {
                            double[] ms = worldToScreen(mark.x(), mark.y());
                            gc.setFill(Color.web("#6d28d9"));
                            gc.fillOval(ms[0] - 2.5, ms[1] - 2.5, 5, 5);
                            gc.fillText(mark.pkLabel(), ms[0] + 4, ms[1] - 3);
                        }
                    }
                }
            }
        }

        // 5. Points, Blocks, Labels
        double lblSize = Math.max(6.5, Math.min(10.5, 2.2 * paperZoom));
        gc.setFont(Font.font("Segoe UI", lblSize));
        for (Point p : data.points()) {
            double[] scr = worldToScreen(p.getX(), p.getY());
            if (scr[0] < vpX - 15 || scr[0] > vpX + vpW + 15 || scr[1] < vpY - 15 || scr[1] > vpY + vpH + 15) continue;
            TopoBlockType blk = config.isShowBlocks() ? TopoBlockType.fromDescription(p.getDescription()) : TopoBlockType.NONE;
            if (blk != TopoBlockType.NONE) {
                drawBlockSymbol(gc, blk, scr[0], scr[1], Math.max(0.7, Math.min(1.4, paperZoom * 0.45)));
            } else {
                gc.setFill(Color.web("#dc2626"));
                gc.fillOval(scr[0] - 1.8, scr[1] - 1.8, 3.6, 3.6);
            }

            if (config.isShowPointLabels() && paperZoom >= 1.1) {
                StringBuilder lbl = new StringBuilder();
                if (data.showPointIds() && p.getId() != null) lbl.append(p.getId()).append(" ");
                if (data.showAltitudes()) lbl.append(String.format(Locale.US, "%.2f", p.getZ()));
                if (data.showDescriptions() && p.getDescription() != null && !p.getDescription().isBlank()) {
                    lbl.append(" ").append(p.getDescription());
                }
                String text = lbl.toString().trim();
                if (!text.isEmpty()) {
                    gc.setFill(Color.web("#1e293b"));
                    gc.fillText(text, scr[0] + 4, scr[1] - 3);
                }
            }
        }

        // 6. Dimensions (Cotations)
        if (config.isShowDimensions() && data.dimensions() != null) {
            for (DimensionAnnotation dim : data.dimensions()) {
                double[] p1 = worldToScreen(dim.getX1(), dim.getY1());
                double[] p2 = worldToScreen(dim.getX2(), dim.getY2());
                gc.setStroke(Color.web(dim.getColorHex()));
                gc.setLineWidth(1.3);
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                double midX = (p1[0] + p2[0]) / 2.0;
                double midY = (p1[1] + p2[1]) / 2.0;
                String dTxt = dim.getFormattedText();
                gc.setFill(Color.web("#ffffff", 0.9));
                gc.fillRect(midX - 30, midY - 12, 60, 12);
                gc.setFill(Color.web("#9f1239"));
                gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, Math.max(7, Math.min(10, 2.3 * paperZoom))));
                gc.fillText(dTxt, midX - 26, midY - 3);
            }
        }

        gc.restore();
    }

    private void drawViewportMetricGrid(GraphicsContext gc, double vpX, double vpY, double vpW, double vpH) {
        double[] c00 = screenToWorld(vpX, vpY);
        double[] c10 = screenToWorld(vpX + vpW, vpY);
        double[] c01 = screenToWorld(vpX, vpY + vpH);
        double[] c11 = screenToWorld(vpX + vpW, vpY + vpH);
        double minWx = Math.min(Math.min(c00[0], c10[0]), Math.min(c01[0], c11[0]));
        double maxWx = Math.max(Math.max(c00[0], c10[0]), Math.max(c01[0], c11[0]));
        double minWy = Math.min(Math.min(c00[1], c10[1]), Math.min(c01[1], c11[1]));
        double maxWy = Math.max(Math.max(c00[1], c10[1]), Math.max(c01[1], c11[1]));

        double stepM = chooseMetricGridStep(Math.max(maxWx - minWx, maxWy - minWy));
        if ((maxWx - minWx) / stepM > 60 || (maxWy - minWy) / stepM > 60) return;

        gc.setStroke(Color.web("#cbd5e1", 0.45));
        gc.setLineWidth(0.5);
        for (double wx = Math.floor(minWx / stepM) * stepM; wx <= maxWx; wx += stepM) {
            double[] a = worldToScreen(wx, minWy);
            double[] b = worldToScreen(wx, maxWy);
            gc.strokeLine(a[0], a[1], b[0], b[1]);
        }
        for (double wy = Math.floor(minWy / stepM) * stepM; wy <= maxWy; wy += stepM) {
            double[] a = worldToScreen(minWx, wy);
            double[] b = worldToScreen(maxWx, wy);
            gc.strokeLine(a[0], a[1], b[0], b[1]);
        }
    }

    private void drawViewportBorderTicks(GraphicsContext gc, double vpX, double vpY, double vpW, double vpH) {
        if (data == null || data.points() == null || data.points().isEmpty()) return;
        double[] c00 = screenToWorld(vpX, vpY);
        double[] c10 = screenToWorld(vpX + vpW, vpY);
        double[] c01 = screenToWorld(vpX, vpY + vpH);
        double[] c11 = screenToWorld(vpX + vpW, vpY + vpH);
        double minWx = Math.min(Math.min(c00[0], c10[0]), Math.min(c01[0], c11[0]));
        double maxWx = Math.max(Math.max(c00[0], c10[0]), Math.max(c01[0], c11[0]));
        double minWy = Math.min(Math.min(c00[1], c10[1]), Math.min(c01[1], c11[1]));
        double maxWy = Math.max(Math.max(c00[1], c10[1]), Math.max(c01[1], c11[1]));

        double stepM = chooseMetricGridStep(Math.max(maxWx - minWx, maxWy - minWy));
        if ((maxWx - minWx) / stepM > 40) return;

        gc.setFill(Color.web("#334155"));
        gc.setStroke(Color.web("#334155"));
        gc.setLineWidth(0.8);
        gc.setFont(Font.font("Consolas", Math.max(7.0, Math.min(9.5, 2.2 * paperZoom))));

        double lastX = -1e9;
        for (double wx = Math.floor(minWx / stepM) * stepM; wx <= maxWx; wx += stepM) {
            double[] sTop = worldToScreen(wx, maxWy);
            if (sTop[0] >= vpX + 18 && sTop[0] <= vpX + vpW - 18 && sTop[0] - lastX > 46) {
                gc.strokeLine(sTop[0], vpY, sTop[0], vpY - 4);
                gc.fillText(String.format(Locale.US, "E %.0f", wx), sTop[0] - 12, vpY - 6);
                lastX = sTop[0];
            }
        }
        double lastY = -1e9;
        for (double wy = Math.floor(minWy / stepM) * stepM; wy <= maxWy; wy += stepM) {
            double[] sLeft = worldToScreen(minWx, wy);
            if (sLeft[1] >= vpY + 14 && sLeft[1] <= vpY + vpH - 14 && Math.abs(sLeft[1] - lastY) > 28) {
                gc.strokeLine(vpX, sLeft[1], vpX + 4, sLeft[1]);
                gc.fillText(String.format(Locale.US, "N %.0f", wy), vpX + 6, sLeft[1] + 3);
                lastY = sLeft[1];
            }
        }
    }

    private double chooseMetricGridStep(double spanM) {
        double target = Math.max(1.0, spanM / 7.0);
        double[] steps = {1, 2, 5, 10, 20, 25, 50, 100, 200, 500, 1000};
        for (double s : steps) {
            if (s >= target) return s;
        }
        return 1000.0;
    }

    private void drawNorthArrow(GraphicsContext gc, double mmX, double mmY, double angleDeg) {
        double[] c = paperMmToScreen(mmX, mmY);
        double r = 7.0 * paperZoom;
        gc.save();
        gc.translate(c[0], c[1]);
        gc.rotate(angleDeg);

        gc.setFill(Color.web("#ffffff", 0.9));
        gc.fillOval(-r, -r, r * 2, r * 2);
        gc.setStroke(Color.web("#0f172a"));
        gc.setLineWidth(Math.max(0.8, 0.35 * paperZoom));
        gc.strokeOval(-r, -r, r * 2, r * 2);

        // Filled half-compass arrow
        gc.setFill(Color.web("#0f172a"));
        gc.fillPolygon(new double[]{0, 0, -r * 0.42}, new double[]{-r * 0.85, r * 0.55, r * 0.25}, 3);
        gc.setFill(Color.WHITE);
        gc.fillPolygon(new double[]{0, r * 0.42, 0}, new double[]{-r * 0.85, r * 0.25, r * 0.55}, 3);
        gc.strokePolygon(new double[]{0, r * 0.42, 0, -r * 0.42}, new double[]{-r * 0.85, r * 0.25, r * 0.55, r * 0.25}, 4);

        gc.setFill(Color.web("#0f172a"));
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, Math.max(7.5, 3.2 * paperZoom)));
        gc.fillText("N", -3.0 * paperZoom * 0.4, -r - 2.0);
        gc.restore();
    }

    private void drawGraphicScaleBar(GraphicsContext gc, double mmX, double mmY) {
        double scaleDenom = Math.max(10.0, config.getScale());
        double mmPerMeter = 1000.0 / scaleDenom;
        // Pick neat world step so total 4-segment bar is between 25 mm and 65 mm on paper
        double[] worldSteps = {0.5, 1, 2, 5, 10, 20, 25, 50, 100, 250, 500};
        double segM = 5.0;
        for (double cand : worldSteps) {
            double totalMm = cand * 4.0 * mmPerMeter;
            if (totalMm >= 24.0 && totalMm <= 65.0) {
                segM = cand;
                break;
            }
        }
        double segPx = segM * mmPerMeter * paperZoom;
        double barH = Math.max(3.5, 2.2 * paperZoom);
        double[] origin = paperMmToScreen(mmX, mmY);

        gc.setFill(Color.web("#0f172a"));
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, Math.max(7.0, 2.3 * paperZoom)));
        gc.fillText(String.format(Locale.US, "ÉCHELLE 1:%.0f", scaleDenom), origin[0], origin[1] - barH - 2);

        for (int i = 0; i < 4; i++) {
            double x = origin[0] + i * segPx;
            gc.setFill(i % 2 == 0 ? Color.web("#0f172a") : Color.WHITE);
            gc.fillRect(x, origin[1], segPx, barH);
            gc.setStroke(Color.web("#0f172a"));
            gc.setLineWidth(0.7);
            gc.strokeRect(x, origin[1], segPx, barH);
        }
        gc.setFill(Color.web("#0f172a"));
        gc.setFont(Font.font("Segoe UI", Math.max(6.5, 2.0 * paperZoom)));
        for (int i = 0; i <= 4; i += 2) {
            double x = origin[0] + i * segPx;
            double valM = i * segM;
            String lbl = (valM == Math.rint(valM)) ? String.format(Locale.US, "%.0fm", valM) : String.format(Locale.US, "%.1fm", valM);
            gc.fillText(lbl, x - 3, origin[1] + barH + Math.max(8, 2.8 * paperZoom));
        }
    }

    private void drawCartouche(GraphicsContext gc, double swMm, double shMm) {
        double cWMm = Math.min(138.0, swMm * 0.40);
        double cHMm = 46.0;
        double cXMm = swMm - cWMm - 10.0;
        double cYMm = shMm - cHMm - 10.0;

        double[] tl = paperMmToScreen(cXMm, cYMm);
        double w = cWMm * paperZoom;
        double h = cHMm * paperZoom;
        double hdrH = 9.0 * paperZoom;

        gc.setFill(Color.WHITE);
        gc.fillRect(tl[0], tl[1], w, h);
        gc.setStroke(Color.web("#0f172a"));
        gc.setLineWidth(Math.max(1.0, 0.4 * paperZoom));
        gc.strokeRect(tl[0], tl[1], w, h);

        // Header bar
        gc.setFill(Color.web("#1e293b"));
        gc.fillRect(tl[0], tl[1], w, hdrH);
        gc.setFill(Color.WHITE);
        double fTitle = Math.max(7.5, 2.9 * paperZoom);
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, fTitle));
        String title = (data != null && data.projectTitle() != null ? data.projectTitle() : "PLAN TOPOGRAPHIQUE")
                + " [" + config.getName() + "]";
        gc.fillText(title, tl[0] + 3 * paperZoom, tl[1] + hdrH * 0.72);

        // Grid cells
        double bodyY = tl[1] + hdrH;
        double rowH = (h - hdrH) / 4.0;
        gc.setStroke(Color.web("#64748b"));
        gc.setLineWidth(0.7);
        for (int r = 1; r <= 3; r++) {
            gc.strokeLine(tl[0], bodyY + rowH * r, tl[0] + w, bodyY + rowH * r);
        }
        double splitX = tl[0] + w * 0.60;
        gc.strokeLine(splitX, bodyY, splitX, tl[1] + h);

        double fBody = Math.max(6.5, 2.3 * paperZoom);
        gc.setFill(Color.web("#0f172a"));
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, fBody));
        String client = config.getClientName() != null ? config.getClientName() : "";
        String surv = data != null && data.surveyorName() != null ? data.surveyorName() : "Expert TCG";
        String sys = data != null && data.coordSystem() != null ? data.coordSystem() : "";

        gc.fillText("Client: " + client, tl[0] + 2.5 * paperZoom, bodyY + rowH * 0.72);
        gc.fillText("Plan: " + config.getPlanNumber() + "-" + config.getRevision(), splitX + 2.5 * paperZoom, bodyY + rowH * 0.72);

        gc.setFont(Font.font("Segoe UI", fBody));
        gc.fillText("Géomètre: " + surv, tl[0] + 2.5 * paperZoom, bodyY + rowH * 1.72);
        gc.fillText("Éch. 1:" + (int) Math.round(config.getScale()), splitX + 2.5 * paperZoom, bodyY + rowH * 1.72);

        gc.fillText("Système: " + sys, tl[0] + 2.5 * paperZoom, bodyY + rowH * 2.72);
        gc.fillText(config.getPaperSize() + (config.isLandscape() ? " Pays." : " Port."), splitX + 2.5 * paperZoom, bodyY + rowH * 2.72);

        String notesTxt = (config.getNotes() != null && !config.getNotes().isBlank())
                ? config.getNotes()
                : ((data != null && data.points() != null ? data.points().size() : 0) + " points levés");
        gc.fillText(notesTxt, tl[0] + 2.5 * paperZoom, bodyY + rowH * 3.72);
        gc.fillText(LocalDate.now().toString(), splitX + 2.5 * paperZoom, bodyY + rowH * 3.72);
    }

    private void drawBottomLeftPanels(GraphicsContext gc, double swMm, double shMm) {
        double curXMm = 14.0;
        double topYMm = shMm - 56.0;
        double fSize = Math.max(6.2, 2.05 * paperZoom);

        if (config.isShowLegend()) {
            double wMm = 54.0, hMm = 34.0;
            double[] tl = paperMmToScreen(curXMm, topYMm);
            gc.setFill(Color.WHITE);
            gc.fillRect(tl[0], tl[1], wMm * paperZoom, hMm * paperZoom);
            gc.setStroke(Color.web("#334155"));
            gc.setLineWidth(0.75);
            gc.strokeRect(tl[0], tl[1], wMm * paperZoom, hMm * paperZoom);

            gc.setFill(Color.web("#0f172a"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, fSize));
            gc.fillText("LÉGENDE", tl[0] + 2.5 * paperZoom, tl[1] + 5.0 * paperZoom);

            drawLegendLine(gc, tl[0] + 2.5 * paperZoom, tl[1] + 10.5 * paperZoom, Color.web("#c2410c"), "Courbe maîtresse", fSize);
            drawLegendLine(gc, tl[0] + 2.5 * paperZoom, tl[1] + 16.0 * paperZoom, Color.web("#0284c7"), "Courbe normale", fSize);
            drawLegendLine(gc, tl[0] + 2.5 * paperZoom, tl[1] + 21.5 * paperZoom, Color.web("#ea580c"), "Ligne de rupture", fSize);
            drawLegendLine(gc, tl[0] + 2.5 * paperZoom, tl[1] + 27.0 * paperZoom, Color.web("#059669"), "Parcelle / Limite", fSize);
            drawLegendLine(gc, tl[0] + 2.5 * paperZoom, tl[1] + 32.0 * paperZoom, Color.web("#7c3aed"), "Axe / Profil PK", fSize);
            curXMm += wMm + 4.0;
        }

        if (config.isIncludeVolumeTable()) {
            double wMm = 68.0, hMm = 34.0;
            double[] tl = paperMmToScreen(curXMm, topYMm);
            gc.setFill(Color.WHITE);
            gc.fillRect(tl[0], tl[1], wMm * paperZoom, hMm * paperZoom);
            gc.setStroke(Color.web("#334155"));
            gc.setLineWidth(0.75);
            gc.strokeRect(tl[0], tl[1], wMm * paperZoom, hMm * paperZoom);

            gc.setFill(Color.web("#0f172a"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, fSize));
            gc.fillText("VOLUMES & MNT", tl[0] + 2.5 * paperZoom, tl[1] + 5.0 * paperZoom);

            gc.setFont(Font.font("Segoe UI", fSize));
            int nPts = data != null && data.points() != null ? data.points().size() : 0;
            int nTri = data != null && data.triangles() != null ? data.triangles().size() : 0;
            gc.fillText("Pts: " + nPts + "  |  TIN: " + nTri, tl[0] + 2.5 * paperZoom, tl[1] + 11.5 * paperZoom);

            if (data != null && data.terrainStats() != null) {
                gc.fillText(String.format(Locale.US, "Z: %.2f .. %.2f m", data.terrainStats().minZ(), data.terrainStats().maxZ()),
                        tl[0] + 2.5 * paperZoom, tl[1] + 17.5 * paperZoom);
                gc.fillText(String.format(Locale.US, "Surface 2D: %.1f m²", data.terrainStats().totalArea2D()),
                        tl[0] + 2.5 * paperZoom, tl[1] + 23.5 * paperZoom);
            }
            if (data != null && data.earthworkResult() != null) {
                gc.fillText(String.format(Locale.US, "Déblai %.0f / Remblai %.0f m³",
                        data.earthworkResult().cutVolumeM3(), data.earthworkResult().fillVolumeM3()),
                        tl[0] + 2.5 * paperZoom, tl[1] + 29.5 * paperZoom);
            }
            curXMm += wMm + 4.0;
        }

        if (config.isIncludePointTable() && curXMm + 64.0 < swMm - 148.0) {
            double wMm = 76.0, hMm = 34.0;
            double[] tl = paperMmToScreen(curXMm, topYMm);
            gc.setFill(Color.WHITE);
            gc.fillRect(tl[0], tl[1], wMm * paperZoom, hMm * paperZoom);
            gc.setStroke(Color.web("#334155"));
            gc.setLineWidth(0.75);
            gc.strokeRect(tl[0], tl[1], wMm * paperZoom, hMm * paperZoom);

            gc.setFill(Color.web("#0f172a"));
            gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, fSize));
            gc.fillText("EXTRAIT TABLE POINTS (Annexe PDF)", tl[0] + 2.5 * paperZoom, tl[1] + 5.0 * paperZoom);
            gc.setFont(Font.font("Consolas", Math.max(5.8, fSize * 0.9)));
            if (data != null && data.points() != null) {
                int maxRows = Math.min(4, data.points().size());
                for (int i = 0; i < maxRows; i++) {
                    Point p = data.points().get(i);
                    String id = p.getId() != null ? p.getId() : ("P" + (i + 1));
                    String row = String.format(Locale.US, "%-5s %.1f  %.1f  Z=%.2f", id, p.getX(), p.getY(), p.getZ());
                    gc.fillText(row, tl[0] + 2.5 * paperZoom, tl[1] + (11.0 + i * 5.2) * paperZoom);
                }
            }
        }
    }

    private void drawLegendLine(GraphicsContext gc, double x, double y, Color color, String label, double fontSize) {
        gc.setStroke(color);
        gc.setLineWidth(Math.max(1.2, 0.5 * paperZoom));
        gc.strokeLine(x, y - fontSize * 0.3, x + 7.5 * paperZoom, y - fontSize * 0.3);
        gc.setFill(Color.web("#1e293b"));
        gc.setFont(Font.font("Segoe UI", fontSize));
        gc.fillText(label, x + 9.5 * paperZoom, y);
    }

    private void strokePolyline(GraphicsContext gc, List<Point> pts, Color color, double width, boolean dashed) {
        if (pts == null || pts.size() < 2) return;
        gc.setStroke(color);
        gc.setLineWidth(width);
        if (dashed) gc.setLineDashes(6, 3);
        gc.beginPath();
        for (int i = 0; i < pts.size(); i++) {
            double[] s = worldToScreen(pts.get(i).getX(), pts.get(i).getY());
            if (i == 0) gc.moveTo(s[0], s[1]);
            else gc.lineTo(s[0], s[1]);
        }
        gc.stroke();
        if (dashed) gc.setLineDashes(null);
    }

    private void strokePolygon(GraphicsContext gc, List<Point> pts, Color fill, Color stroke, double width, boolean dashed) {
        if (pts == null || pts.size() < 3) return;
        double[] xs = new double[pts.size()];
        double[] ys = new double[pts.size()];
        for (int i = 0; i < pts.size(); i++) {
            double[] s = worldToScreen(pts.get(i).getX(), pts.get(i).getY());
            xs[i] = s[0];
            ys[i] = s[1];
        }
        if (fill != null) {
            gc.setFill(fill);
            gc.fillPolygon(xs, ys, pts.size());
        }
        if (stroke != null) {
            gc.setStroke(stroke);
            gc.setLineWidth(width);
            if (dashed) gc.setLineDashes(6, 4);
            gc.strokePolygon(xs, ys, pts.size());
            if (dashed) gc.setLineDashes(null);
        }
    }

    private boolean isTriangleOutside(double[] p1, double[] p2, double[] p3, double x, double y, double w, double h) {
        double maxX = Math.max(p1[0], Math.max(p2[0], p3[0]));
        double minX = Math.min(p1[0], Math.min(p2[0], p3[0]));
        double maxY = Math.max(p1[1], Math.max(p2[1], p3[1]));
        double minY = Math.min(p1[1], Math.min(p2[1], p3[1]));
        return maxX < x || minX > x + w || maxY < y || minY > y + h;
    }

    private static void drawBlockSymbol(GraphicsContext gc, TopoBlockType blk, double sx, double sy, double k) {
        Color col = Color.web(blk.getDefaultHexColor());
        gc.setStroke(col);
        gc.setLineWidth(1.2 * k);
        switch (blk) {
            case BORNE -> {
                gc.setFill(Color.web("#ffffff", 0.9));
                gc.fillRect(sx - 4 * k, sy - 4 * k, 8 * k, 8 * k);
                gc.strokeRect(sx - 4 * k, sy - 4 * k, 8 * k, 8 * k);
                gc.strokeLine(sx - 4 * k, sy, sx + 4 * k, sy);
                gc.strokeLine(sx, sy - 4 * k, sx, sy + 4 * k);
            }
            case REGARD -> {
                gc.setFill(Color.web("#dbeafe", 0.75));
                gc.fillOval(sx - 4 * k, sy - 4 * k, 8 * k, 8 * k);
                gc.strokeOval(sx - 4 * k, sy - 4 * k, 8 * k, 8 * k);
            }
            case ARBRE -> {
                gc.setFill(Color.web("#bbf7d0", 0.55));
                gc.fillOval(sx - 6 * k, sy - 6 * k, 12 * k, 12 * k);
                gc.strokeOval(sx - 6 * k, sy - 6 * k, 12 * k, 12 * k);
            }
            default -> gc.strokePolygon(new double[]{sx, sx - 4 * k, sx + 4 * k}, new double[]{sy - 4 * k, sy + 3 * k, sy + 3 * k}, 3);
        }
    }

    private static Color hypsometricColor(double z, double minZ, double range, String palette) {
        if (range <= 0.001) return Color.web("#2ecc71");
        double norm = Math.max(0.0, Math.min(1.0, (z - minZ) / range));
        if ("Heatmap".equals(palette)) return Color.hsb((1.0 - norm) * 240, 0.8, 0.9);
        if ("Gris Technique".equals(palette)) return Color.gray(0.3 + norm * 0.6);
        if (norm < 0.2) return Color.web("#27ae60");
        if (norm < 0.4) return Color.web("#2ecc71");
        if (norm < 0.6) return Color.web("#f1c40f");
        if (norm < 0.8) return Color.web("#e67e22");
        return Color.web("#ecf0f1");
    }
}
