package org.elge.spaceup.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.DimensionAnnotation;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.TopoBlockType;
import org.elge.spaceup.model.Triangle;
import java.awt.Color;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PdfExportService {

    public record DraftingOptions(
            String clientName,
            String planNumber,
            String revision,
            String notes,
            boolean showBlocks,
            boolean showDimensions,
            boolean includePointTable,
            boolean includeVolumeTable,
            TerrainAnalysisService.TerrainStats terrainStats,
            TerrainAnalysisService.EarthworkResult earthworkResult,
            TerrainAnalysisService.SurfaceComparisonResult surfaceComparison,
            List<DimensionAnnotation> dimensions
    ) {
        public static DraftingOptions defaults() {
            return new DraftingOptions("Maître d'Ouvrage", "TOPO-01", "A", "",
                    true, true, false, false, null, null, null, Collections.emptyList());
        }
    }

    public static PDRectangle resolvePageRectangle(String paperSize, boolean landscape) {
        PDRectangle base;
        if ("A1".equalsIgnoreCase(paperSize)) {
            base = new PDRectangle(1683.78f, 2383.94f);
        } else if ("A2".equalsIgnoreCase(paperSize)) {
            base = new PDRectangle(1190.55f, 1683.78f);
        } else if ("A4".equalsIgnoreCase(paperSize)) {
            base = PDRectangle.A4;
        } else {
            base = PDRectangle.A3;
        }
        return landscape ? new PDRectangle(base.getHeight(), base.getWidth()) : base;
    }

    public void exportToPdf(List<Point> points, 
                           List<ContourSegment> contours, 
                           List<Triangle> triangles,
                           Map<String, List<Point>> groupedLinks,
                           Map<String, javafx.scene.paint.Color> linkColors,
                           Set<String> closedLoops,
                           String filename, 
                           double scale,
                           boolean showAlt, boolean showDesc, boolean showId,
                           boolean showGrid, boolean centerData, boolean showGrads,
                           boolean showShading, String palette, float shadingOpacity,
                           String projectTitle, String surveyorName,
                           String paperSize, boolean landscape,
                           String watermark, String coordSystem,
                           boolean showInterpolationCotes, List<InterpolationRecord> records,
                           double equidistance, boolean showTin, float tinOpacity) throws IOException {
        exportToPdf(points, contours, triangles, groupedLinks, linkColors, closedLoops,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                filename, scale, showAlt, showDesc, showId, showGrid, centerData, showGrads,
                showShading, palette, shadingOpacity, projectTitle, surveyorName,
                paperSize, landscape, watermark, coordSystem, showInterpolationCotes, records,
                equidistance, showTin, tinOpacity);
    }

    public void exportToPdf(List<Point> points,
                           List<ContourSegment> contours,
                           List<Triangle> triangles,
                           Map<String, List<Point>> groupedLinks,
                           Map<String, javafx.scene.paint.Color> linkColors,
                           Set<String> closedLoops,
                           List<List<Point>> breaklines,
                           List<AlignmentAxis> axes,
                           List<Parcel> parcels,
                           String filename,
                           double scale,
                           boolean showAlt, boolean showDesc, boolean showId,
                           boolean showGrid, boolean centerData, boolean showGrads,
                           boolean showShading, String palette, float shadingOpacity,
                           String projectTitle, String surveyorName,
                           String paperSize, boolean landscape,
                           String watermark, String coordSystem,
                           boolean showInterpolationCotes, List<InterpolationRecord> records,
                           double equidistance, boolean showTin, float tinOpacity) throws IOException {
        exportDraftingPdf(points, contours, triangles, groupedLinks, linkColors, closedLoops,
                breaklines, axes, parcels, filename, scale, showAlt, showDesc, showId,
                showGrid, centerData, showGrads, showShading, palette, shadingOpacity,
                projectTitle, surveyorName, paperSize, landscape, watermark, coordSystem,
                showInterpolationCotes, records, equidistance, showTin, tinOpacity,
                DraftingOptions.defaults());
    }

    public void exportDraftingPdf(
                           List<Point> points,
                           List<ContourSegment> contours,
                           List<Triangle> triangles,
                           Map<String, List<Point>> groupedLinks,
                           Map<String, javafx.scene.paint.Color> linkColors,
                           Set<String> closedLoops,
                           List<List<Point>> breaklines,
                           List<AlignmentAxis> axes,
                           List<Parcel> parcels,
                           String filename,
                           double scale,
                           boolean showAlt, boolean showDesc, boolean showId,
                           boolean showGrid, boolean centerData, boolean showGrads,
                           boolean showShading, String palette, float shadingOpacity,
                           String projectTitle, String surveyorName,
                           String paperSize, boolean landscape,
                           String watermark, String coordSystem,
                           boolean showInterpolationCotes, List<InterpolationRecord> records,
                           double equidistance, boolean showTin, float tinOpacity,
                           DraftingOptions options) throws IOException {
        
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("Aucun point à exporter en PDF.");
        }
        DraftingOptions safeOptions = options != null ? options : DraftingOptions.defaults();
        List<ContourSegment> safeContours = (contours != null) ? contours : Collections.emptyList();
        Map<String, List<Point>> safeLinks = (groupedLinks != null) ? groupedLinks : Collections.emptyMap();
        Map<String, javafx.scene.paint.Color> safeColors = (linkColors != null) ? linkColors : Collections.emptyMap();
        Set<String> safeClosedLoops = (closedLoops != null) ? closedLoops : Collections.emptySet();
        List<List<Point>> safeBreaklines = (breaklines != null) ? breaklines : Collections.emptyList();
        List<AlignmentAxis> safeAxes = (axes != null) ? axes : Collections.emptyList();
        List<Parcel> safeParcels = (parcels != null) ? parcels : Collections.emptyList();
        List<DimensionAnnotation> safeDimensions = safeOptions.dimensions() != null ? safeOptions.dimensions() : Collections.emptyList();

        try (PDDocument document = new PDDocument()) {
        PDRectangle rectangle = resolvePageRectangle(paperSize, landscape);
        
        PDPage page = new PDPage(rectangle);
        document.addPage(page);

        float pageWidth = page.getMediaBox().getWidth();
        float pageHeight = page.getMediaBox().getHeight();

        try (PDPageContentStream cs = new PDPageContentStream(document, page)) {
            cs.setNonStrokingColor(new Color(255, 253, 247));
            cs.addRect(0, 0, pageWidth, pageHeight);
            cs.fill();

            double minX = points.stream().mapToDouble(Point::getX).min().orElse(0);
            double maxX = points.stream().mapToDouble(Point::getX).max().orElse(0);
            double minY = points.stream().mapToDouble(Point::getY).min().orElse(0);
            double maxY = points.stream().mapToDouble(Point::getY).max().orElse(0);

            double pdfScale = (1.0 / scale) * (72.0 / 0.0254);
            float offsetX = 50, offsetY = 150;

            if (centerData) {
                offsetX = (float) (pageWidth - (maxX - minX) * pdfScale) / 2;
                offsetY = (float) ((pageHeight - (maxY - minY) * pdfScale) / 2) + 40;
            }

            // --- 1. OMBRAGE HYPSOMÉTRIQUE (Triangles) EN PREMIER (Fond) ---
            if (showShading && triangles != null) {
                double minZ = points.stream().mapToDouble(Point::getZ).min().orElse(0);
                double maxZ = points.stream().mapToDouble(Point::getZ).max().orElse(0);
                double zRange = maxZ - minZ;
                
                // Activer la transparence pour l'ombrage
                org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState extGState = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
                extGState.setNonStrokingAlphaConstant(shadingOpacity);
                cs.setGraphicsStateParameters(extGState);

                for (Triangle t : triangles) {
                    Color c;
                    if ("Pentes (%)".equals(palette)) {
                        double slopePct = TerrainAnalysisService.slopePercent(t);
                        javafx.scene.paint.Color fx = javafx.scene.paint.Color.web(TerrainAnalysisService.slopeColorHex(slopePct));
                        c = new Color((float)fx.getRed(), (float)fx.getGreen(), (float)fx.getBlue());
                    } else {
                        double avgZ = (t.getP1().getZ() + t.getP2().getZ() + t.getP3().getZ()) / 3.0;
                        c = getHypsometricColor(avgZ, minZ, zRange, palette, 1.0f); // Opacity is handled by GraphicsState
                    }
                    cs.setNonStrokingColor(c);
                    
                    float x1 = (float)((t.getP1().getX()-minX)*pdfScale+offsetX);
                    float y1 = (float)((t.getP1().getY()-minY)*pdfScale+offsetY);
                    float x2 = (float)((t.getP2().getX()-minX)*pdfScale+offsetX);
                    float y2 = (float)((t.getP2().getY()-minY)*pdfScale+offsetY);
                    float x3 = (float)((t.getP3().getX()-minX)*pdfScale+offsetX);
                    float y3 = (float)((t.getP3().getY()-minY)*pdfScale+offsetY);
                    
                    cs.moveTo(x1, y1);
                    cs.lineTo(x2, y2);
                    cs.lineTo(x3, y3);
                    cs.lineTo(x1, y1);
                    cs.fill();
                }
                
                // Désactiver la transparence pour la suite
                org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState normalGState = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
                normalGState.setNonStrokingAlphaConstant(1.0f);
                cs.setGraphicsStateParameters(normalGState);
            }

            if (showGrid) {
                drawFullPageGrid(cs, pageWidth, pageHeight, minX, minY, pdfScale, offsetX, offsetY, showGrads);
            }

            if (watermark != null && !watermark.isEmpty()) {
                drawWatermark(cs, pageWidth, pageHeight, watermark);
            }

            // --- 0. MAILLAGE TIN (Edges) ---
            if (showTin && triangles != null) {
                // Ligne plus épaisse pour visibilité
                cs.setStrokingColor(new Color(44, 62, 80));
                cs.setLineWidth(0.5f);
                
                org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState tinState = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
                tinState.setStrokingAlphaConstant(Math.min(1.0f, tinOpacity * 1.5f));
                cs.setGraphicsStateParameters(tinState);

                for (Triangle t : triangles) {
                    float x1 = (float)((t.getP1().getX()-minX)*pdfScale+offsetX);
                    float y1 = (float)((t.getP1().getY()-minY)*pdfScale+offsetY);
                    float x2 = (float)((t.getP2().getX()-minX)*pdfScale+offsetX);
                    float y2 = (float)((t.getP2().getY()-minY)*pdfScale+offsetY);
                    float x3 = (float)((t.getP3().getX()-minX)*pdfScale+offsetX);
                    float y3 = (float)((t.getP3().getY()-minY)*pdfScale+offsetY);
                    
                    cs.moveTo(x1, y1); cs.lineTo(x2, y2);
                    cs.lineTo(x3, y3); cs.lineTo(x1, y1);
                    cs.stroke();
                }
                
                org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState normalState = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
                normalState.setStrokingAlphaConstant(1.0f);
                cs.setGraphicsStateParameters(normalState);
            }

            // --- 2. COURBES DE NIVEAU (Colorées) ---
            cs.setLineCapStyle(1); // Extrémités arrondies pour éviter l'effet "haché"
            cs.setLineJoinStyle(1); // Jointures arrondies

            for (ContourSegment s : safeContours) {
                // Couleurs plus appropriées pour la topo (marron / marron clair) ou lissage de l'épaisseur
                Color c = s.isMajor() ? new Color(139, 69, 19) : new Color(205, 133, 63); // Marron et Marron clair
                cs.setStrokingColor(c);
                cs.setLineWidth(s.isMajor() ? 0.6f : 0.3f); // Légèrement affinées pour plus d'élégance
                cs.moveTo((float)((s.getX1()-minX)*pdfScale+offsetX), (float)((s.getY1()-minY)*pdfScale+offsetY));
                cs.lineTo((float)((s.getX2()-minX)*pdfScale+offsetX), (float)((s.getY2()-minY)*pdfScale+offsetY));
                cs.stroke();
            }
            
            // Remise à zéro du style pour la suite
            cs.setLineCapStyle(0);
            cs.setLineJoinStyle(0);

            // --- 3. LIAISONS ---
            for (Map.Entry<String, List<Point>> entry : safeLinks.entrySet()) {
                String desc = entry.getKey();
                if (safeColors.containsKey(desc)) {
                    javafx.scene.paint.Color fxCol = safeColors.get(desc);
                    cs.setStrokingColor(new Color((float)fxCol.getRed(), (float)fxCol.getGreen(), (float)fxCol.getBlue()));
                    cs.setLineWidth(1.2f);
                    List<Point> pts = entry.getValue();
                    for (int i = 0; i < pts.size() - 1; i++) {
                        cs.moveTo((float)((pts.get(i).getX()-minX)*pdfScale+offsetX), (float)((pts.get(i).getY()-minY)*pdfScale+offsetY));
                        cs.lineTo((float)((pts.get(i+1).getX()-minX)*pdfScale+offsetX), (float)((pts.get(i+1).getY()-minY)*pdfScale+offsetY));
                    }
                    if (safeClosedLoops.contains(desc) && pts.size() > 2) {
                        cs.moveTo((float)((pts.get(pts.size()-1).getX()-minX)*pdfScale+offsetX), (float)((pts.get(pts.size()-1).getY()-minY)*pdfScale+offsetY));
                        cs.lineTo((float)((pts.get(0).getX()-minX)*pdfScale+offsetX), (float)((pts.get(0).getY()-minY)*pdfScale+offsetY));
                    }
                    cs.stroke();
                }
            }

            // --- 3b. RUPTURES, PARCELLES & AXES ---
            for (Parcel parcel : safeParcels) {
                List<Point> pv = parcel.getVertices();
                if (pv.size() < 3) continue;
                cs.setNonStrokingColor(new Color(16, 185, 129, 40));
                cs.moveTo((float)((pv.get(0).getX()-minX)*pdfScale+offsetX), (float)((pv.get(0).getY()-minY)*pdfScale+offsetY));
                for (int i = 1; i < pv.size(); i++) {
                    cs.lineTo((float)((pv.get(i).getX()-minX)*pdfScale+offsetX), (float)((pv.get(i).getY()-minY)*pdfScale+offsetY));
                }
                cs.closePath();
                cs.fill();

                cs.setStrokingColor(new Color(5, 150, 105));
                cs.setLineWidth(1.3f);
                cs.moveTo((float)((pv.get(0).getX()-minX)*pdfScale+offsetX), (float)((pv.get(0).getY()-minY)*pdfScale+offsetY));
                for (int i = 1; i < pv.size(); i++) {
                    cs.lineTo((float)((pv.get(i).getX()-minX)*pdfScale+offsetX), (float)((pv.get(i).getY()-minY)*pdfScale+offsetY));
                }
                cs.closePath();
                cs.stroke();

                TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
                double[] cent = parcel.getCentroid2D();
                float cx = (float)((cent[0]-minX)*pdfScale+offsetX);
                float cy = (float)((cent[1]-minY)*pdfScale+offsetY);
                cs.setNonStrokingColor(new Color(6, 95, 70));
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 6);
                cs.newLineAtOffset(cx - 20, cy);
                cs.showText(sanitizePdfText(String.format(java.util.Locale.US, "%s (%.1fm2 / %.1fm)",
                        parcel.getName(), pm.area2DM2(), pm.perimeter2DM())));
                cs.endText();
            }

            for (List<Point> bl : safeBreaklines) {
                if (bl == null || bl.size() < 2) continue;
                cs.setStrokingColor(new Color(234, 88, 12));
                cs.setLineWidth(1.3f);
                cs.setLineDashPattern(new float[]{4, 2}, 0);
                cs.moveTo((float)((bl.get(0).getX()-minX)*pdfScale+offsetX), (float)((bl.get(0).getY()-minY)*pdfScale+offsetY));
                for (int i = 1; i < bl.size(); i++) {
                    cs.lineTo((float)((bl.get(i).getX()-minX)*pdfScale+offsetX), (float)((bl.get(i).getY()-minY)*pdfScale+offsetY));
                }
                cs.stroke();
                cs.setLineDashPattern(new float[]{}, 0);
            }

            for (AlignmentAxis axis : safeAxes) {
                List<Point> av = axis.getVertices();
                if (av.size() < 2) continue;
                cs.setStrokingColor(new Color(124, 58, 237));
                cs.setLineWidth(1.5f);
                cs.moveTo((float)((av.get(0).getX()-minX)*pdfScale+offsetX), (float)((av.get(0).getY()-minY)*pdfScale+offsetY));
                for (int i = 1; i < av.size(); i++) {
                    cs.lineTo((float)((av.get(i).getX()-minX)*pdfScale+offsetX), (float)((av.get(i).getY()-minY)*pdfScale+offsetY));
                }
                cs.stroke();

                for (ProfileService.ChainageMark mark : ProfileService.computeChainage(axis)) {
                    float mx = (float)((mark.x()-minX)*pdfScale+offsetX);
                    float my = (float)((mark.y()-minY)*pdfScale+offsetY);
                    cs.setNonStrokingColor(new Color(109, 40, 217));
                    cs.addRect(mx - 1.5f, my - 1.5f, 3f, 3f);
                    cs.fill();
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 5);
                    cs.newLineAtOffset(mx + 3, my + 3);
                    cs.showText(sanitizePdfText(axis.getName() + " " + mark.pkLabel()));
                    cs.endText();
                }
            }

            // --- 4. POINTS (avec enregistrement des zones occupées) ---
            // On enregistre les BBox (x, y, w, h) de chaque label de point en espace PDF
            // pour ne pas dessiner de cote par-dessus.
            java.util.List<float[]> occupiedBoxes = new java.util.ArrayList<>();
            float CHAR_W = 3.0f;  // Largeur approx d'un caractère à 5pt
            float CHAR_H = 6.0f;  // Hauteur d'une ligne à 5pt
            float NODE_RADIUS = 12.0f; // Zone de protection autour du point lui-même

            cs.setNonStrokingColor(Color.BLACK);
            for (Point p : points) {
                float px = (float)((p.getX()-minX)*pdfScale+offsetX);
                float py = (float)((p.getY()-minY)*pdfScale+offsetY);
                TopoBlockType blk = safeOptions.showBlocks() ? TopoBlockType.fromDescription(p.getDescription()) : TopoBlockType.NONE;
                if (blk != TopoBlockType.NONE) {
                    drawPdfBlockSymbol(cs, blk, px, py);
                } else {
                    cs.setNonStrokingColor(Color.BLACK);
                    cs.addRect(px-1, py-1, 2, 2); cs.fill();
                }
                cs.setNonStrokingColor(Color.BLACK);
                StringBuilder sb = new StringBuilder();
                if (showId && p.getId() != null) sb.append(p.getId()).append(" ");
                if (showAlt) sb.append(String.format(java.util.Locale.US, "%.3f", p.getZ())).append("m ");
                if (showDesc && p.getDescription() != null && !p.getDescription().isEmpty()) sb.append("- ").append(p.getDescription());
                String label = sanitizePdfText(sb.toString().trim());
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 5);
                cs.newLineAtOffset(px+4, py+2); cs.showText(label); cs.endText();
                // Enregistrer le bbox du label
                float lw = label.length() * CHAR_W;
                occupiedBoxes.add(new float[]{px+4, py+2, lw, CHAR_H});
                // Enregistrer aussi une zone de protection autour du point lui-même
                occupiedBoxes.add(new float[]{px - NODE_RADIUS, py - NODE_RADIUS, NODE_RADIUS*2, NODE_RADIUS*2});
            }

            // --- 4b. COTATIONS PERSISTANTES ---
            if (safeOptions.showDimensions() && !safeDimensions.isEmpty()) {
                for (DimensionAnnotation dim : safeDimensions) {
                    if (dim == null) continue;
                    float x1 = (float)((dim.getX1()-minX)*pdfScale+offsetX);
                    float y1 = (float)((dim.getY1()-minY)*pdfScale+offsetY);
                    float x2 = (float)((dim.getX2()-minX)*pdfScale+offsetX);
                    float y2 = (float)((dim.getY2()-minY)*pdfScale+offsetY);
                    cs.setStrokingColor(new Color(225, 29, 72));
                    cs.setLineWidth(1.1f);
                    cs.moveTo(x1, y1); cs.lineTo(x2, y2); cs.stroke();
                    double seg = Math.hypot(x2 - x1, y2 - y1);
                    if (seg > 1e-3) {
                        float nx = (float)(-(y2 - y1) / seg * 4.0);
                        float ny = (float)((x2 - x1) / seg * 4.0);
                        cs.moveTo(x1 - nx, y1 - ny); cs.lineTo(x1 + nx, y1 + ny);
                        cs.moveTo(x2 - nx, y2 - ny); cs.lineTo(x2 + nx, y2 + ny);
                        cs.stroke();
                    }
                    String dTxt = sanitizePdfText(dim.getFormattedText());
                    float mx = (x1 + x2) / 2.0f;
                    float my = (y1 + y2) / 2.0f;
                    cs.setNonStrokingColor(Color.WHITE);
                    cs.addRect(mx - 22, my + 2, 60, 8); cs.fill();
                    cs.setNonStrokingColor(new Color(190, 18, 60));
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 5.5f);
                    cs.newLineAtOffset(mx - 20, my + 4); cs.showText(dTxt); cs.endText();
                }
            }

            // --- 5. COTES D'INTERPOLATION (Anti-collision en espace PDF) ---
            if (showInterpolationCotes && records != null) {
                float COTE_CHAR_W = 2.1f; // Largeur approx d'un caractère à 3.5pt
                float COTE_CHAR_H = 5.0f;

                for (InterpolationRecord r : records) {
                    if ("✅ PASSANT".equals(r.getStatus()) && r.getInterX() != null) {
                        double dLow = r.getDistFromP1();
                        double dHigh = r.getTotalDist() - dLow;

                        float ix = (float)((r.getInterX()-minX)*pdfScale+offsetX);
                        float iy = (float)((r.getInterY()-minY)*pdfScale+offsetY);
                        if (ix < 0 || ix > pageWidth || iy < 0 || iy > pageHeight) continue;

                        String distText = String.format(java.util.Locale.US, "(%.2f ; %.2f)", dLow, dHigh);
                        float cw = distText.length() * COTE_CHAR_W;

                        // FILTRAGE 2 : Vérification de collision en espace PDF
                        float[] candidateBox = new float[]{ix, iy, cw + 4, COTE_CHAR_H};
                        boolean collides = false;
                        for (float[] box : occupiedBoxes) {
                            if (candidateBox[0] < box[0]+box[2] && candidateBox[0]+candidateBox[2] > box[0]
                             && candidateBox[1] < box[1]+box[3] && candidateBox[1]+candidateBox[3] > box[1]) {
                                collides = true;
                                break;
                            }
                        }
                        if (collides) continue;

                        // Calcul de l'angle de l'arête
                        float x1 = (float)((r.getX1()-minX)*pdfScale+offsetX);
                        float y1 = (float)((r.getY1()-minY)*pdfScale+offsetY);
                        float x2 = (float)((r.getX2()-minX)*pdfScale+offsetX);
                        float y2 = (float)((r.getY2()-minY)*pdfScale+offsetY);
                        double angle = Math.atan2(y2 - y1, x2 - x1);
                        if (angle > Math.PI/2 || angle < -Math.PI/2) angle += Math.PI;

                        // Dessin de la cote
                        cs.saveGraphicsState();
                        cs.transform(org.apache.pdfbox.util.Matrix.getRotateInstance(angle, ix, iy));
                        cs.setNonStrokingColor(new Color(142, 68, 173));
                        cs.beginText();
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 3.5f);
                        cs.newLineAtOffset(1, 1);
                        cs.showText(distText);
                        cs.endText();
                        cs.restoreGraphicsState();

                        // Petit point de repère
                        cs.setNonStrokingColor(new Color(142, 68, 173));
                        cs.addRect(ix-0.5f, iy-0.5f, 1, 1); cs.fill();

                        // Enregistrer ce label dans les zones occupées pour éviter les superpositions entre cotes
                        occupiedBoxes.add(candidateBox);
                    }
                }
            }

            // Cadre de feuille professionnel
            cs.setStrokingColor(new Color(30, 41, 59));
            cs.setLineWidth(1.2f);
            cs.addRect(14, 14, pageWidth - 28, pageHeight - 28);
            cs.stroke();

            drawLegend(cs, 28, pageHeight - 36, safeColors);
            drawProfessionalCartouche(cs, pageWidth, scale, projectTitle, surveyorName, coordSystem, safeOptions);
            drawGraphicScaleBar(cs, 260, 28, pdfScale);
            if (safeOptions.includeVolumeTable()) {
                drawVolumeSummaryTable(cs, 24, 24, safeOptions);
            }
            drawNorthArrow(cs, pageWidth - 55, pageHeight - 55);
        }

        // Page(s) annexe(s) : Table des Points Topographiques
        if (safeOptions.includePointTable()) {
            appendPointSchedulePages(document, points, projectTitle, surveyorName, safeOptions);
        }

        document.save(filename);
        }
    }

    private void drawFullPageGrid(PDPageContentStream cs, float w, float h, double minX, double minY, double scale, float offX, float offY, boolean grads) throws IOException {
        double worldLeft = minX - (offX / scale);
        double worldRight = minX + ((w - offX) / scale);
        double worldBottom = minY - (offY / scale);
        double worldTop = minY + ((h - offY) / scale);

        cs.setLineWidth(0.1f); cs.setStrokingColor(new Color(252, 232, 228));
        drawGridLines(cs, worldLeft, worldRight, worldBottom, worldTop, 0.5, minX, minY, scale, offX, offY, false, w, h);
        cs.setLineWidth(0.2f); cs.setStrokingColor(new Color(247, 208, 200));
        drawGridLines(cs, worldLeft, worldRight, worldBottom, worldTop, 1.0, minX, minY, scale, offX, offY, false, w, h);
        cs.setLineWidth(0.4f); cs.setStrokingColor(new Color(239, 176, 163));
        drawGridLines(cs, worldLeft, worldRight, worldBottom, worldTop, 5.0, minX, minY, scale, offX, offY, false, w, h);
        cs.setLineWidth(0.6f); cs.setStrokingColor(new Color(229, 140, 122));
        drawGridLines(cs, worldLeft, worldRight, worldBottom, worldTop, 10.0, minX, minY, scale, offX, offY, grads, w, h);
    }

    private void drawGridLines(PDPageContentStream cs, double left, double right, double bottom, double top, double step, double minX, double minY, double scale, float offX, float offY, boolean grads, float w, float h) throws IOException {
        for (double wx = Math.floor(left / step) * step; wx <= right; wx += step) {
            float sx = (float) ((wx - minX) * scale + offX);
            if (sx >= 0 && sx <= w) {
                cs.moveTo(sx, 0); cs.lineTo(sx, h);
                if (grads && step >= 10 && sx > 5 && sx < w-5) {
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 6); cs.setNonStrokingColor(Color.GRAY);
                    cs.newLineAtOffset(sx + 2, 10); cs.showText(String.format(java.util.Locale.US, "%.0f", wx)); cs.endText();
                }
            }
        }
        for (double wy = Math.floor(bottom / step) * step; wy <= top; wy += step) {
            float sy = (float) ((wy - minY) * scale + offY);
            if (sy >= 0 && sy <= h) {
                cs.moveTo(0, sy); cs.lineTo(w, sy);
                if (grads && step >= 10 && sy > 5 && sy < h-5) {
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 6); cs.setNonStrokingColor(Color.GRAY);
                    cs.newLineAtOffset(10, sy + 2); cs.showText(String.format(java.util.Locale.US, "%.0f", wy)); cs.endText();
                }
            }
        }
        cs.stroke();
    }

    private void drawWatermark(PDPageContentStream cs, float w, float h, String text) throws IOException {
        String safe = sanitizePdfText(text).toUpperCase();
        if (safe.isEmpty()) return;
        cs.beginText();
        cs.setFont(PDType1Font.HELVETICA_BOLD, 80);
        cs.setNonStrokingColor(new Color(230, 230, 230, 60));
        cs.setTextMatrix(org.apache.pdfbox.util.Matrix.getRotateInstance(Math.toRadians(45), w/5, h/5));
        cs.showText(safe);
        cs.endText();
        cs.setNonStrokingColor(Color.BLACK);
    }

    private void drawLegend(PDPageContentStream cs, float x, float y, Map<String, javafx.scene.paint.Color> colors) throws IOException {
        if (colors == null || colors.isEmpty()) return;
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 9);
        cs.newLineAtOffset(x, y); cs.showText("LEGENDE:"); cs.endText();
        float ly = y - 12;
        for (Map.Entry<String, javafx.scene.paint.Color> entry : colors.entrySet()) {
            cs.setNonStrokingColor(new Color((float)entry.getValue().getRed(), (float)entry.getValue().getGreen(), (float)entry.getValue().getBlue()));
            cs.addRect(x, ly, 8, 4); cs.fill();
            cs.setNonStrokingColor(Color.BLACK);
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7);
            cs.newLineAtOffset(x + 12, ly); cs.showText(sanitizePdfText(entry.getKey())); cs.endText();
            ly -= 10;
        }
    }

    private void drawPdfBlockSymbol(PDPageContentStream cs, TopoBlockType blk, float px, float py) throws IOException {
        float r = 3.2f;
        switch (blk) {
            case BORNE -> {
                cs.setStrokingColor(new Color(220, 38, 38));
                cs.setLineWidth(0.9f);
                cs.addRect(px - r, py - r, r * 2, r * 2);
                cs.moveTo(px - r, py); cs.lineTo(px + r, py);
                cs.moveTo(px, py - r); cs.lineTo(px, py + r);
                cs.stroke();
            }
            case REGARD, POTEAU -> {
                cs.setStrokingColor(blk == TopoBlockType.REGARD ? new Color(37, 99, 235) : new Color(124, 58, 237));
                cs.setLineWidth(0.9f);
                cs.addRect(px - r, py - r, r * 2, r * 2);
                cs.moveTo(px - r, py - r); cs.lineTo(px + r, py + r);
                cs.moveTo(px - r, py + r); cs.lineTo(px + r, py - r);
                cs.stroke();
            }
            case ARBRE -> {
                cs.setNonStrokingColor(new Color(22, 163, 74, 90));
                cs.addRect(px - r * 1.3f, py - r * 1.3f, r * 2.6f, r * 2.6f);
                cs.fill();
                cs.setStrokingColor(new Color(21, 128, 61));
                cs.setLineWidth(0.8f);
                cs.addRect(px - r * 1.3f, py - r * 1.3f, r * 2.6f, r * 2.6f);
                cs.stroke();
            }
            default -> {
                cs.setStrokingColor(new Color(234, 88, 12));
                cs.setLineWidth(0.9f);
                cs.moveTo(px, py + r);
                cs.lineTo(px - r, py - r);
                cs.lineTo(px + r, py - r);
                cs.closePath();
                cs.stroke();
            }
        }
    }

    private void drawProfessionalCartouche(
            PDPageContentStream cs, float pageWidth, double scale,
            String title, String surveyor, String coords, DraftingOptions opts) throws IOException {
        String safeTitle = sanitizePdfText(title != null ? title : "PLAN TOPOGRAPHIQUE").toUpperCase();
        String safeSurveyor = sanitizePdfText(surveyor != null ? surveyor : "");
        String safeCoords = sanitizePdfText(coords != null ? coords : "");
        String safeClient = sanitizePdfText(opts.clientName() != null ? opts.clientName() : "Maître d'Ouvrage");
        String safePlanNo = sanitizePdfText(opts.planNumber() != null ? opts.planNumber() : "TOPO-01");
        String safeRev = sanitizePdfText(opts.revision() != null ? opts.revision() : "A");
        String safeNotes = sanitizePdfText(opts.notes() != null ? opts.notes() : "");

        float cw = 260;
        float ch = 122;
        float cx = pageWidth - cw - 20;
        float cy = 20;

        cs.setNonStrokingColor(Color.WHITE);
        cs.addRect(cx, cy, cw, ch);
        cs.fill();
        cs.setStrokingColor(new Color(30, 41, 59));
        cs.setLineWidth(1.2f);
        cs.addRect(cx, cy, cw, ch);
        cs.stroke();

        // Header strip
        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.addRect(cx, cy + ch - 22, cw, 22);
        cs.fill();
        cs.setNonStrokingColor(Color.WHITE);
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 9.5f);
        cs.newLineAtOffset(cx + 8, cy + ch - 15);
        cs.showText(safeTitle);
        cs.endText();

        // Grid separators
        cs.setStrokingColor(new Color(148, 163, 184));
        cs.setLineWidth(0.6f);
        cs.moveTo(cx, cy + 78); cs.lineTo(cx + cw, cy + 78);
        cs.moveTo(cx, cy + 56); cs.lineTo(cx + cw, cy + 56);
        cs.moveTo(cx, cy + 34); cs.lineTo(cx + cw, cy + 34);
        cs.moveTo(cx + 150, cy + 78); cs.lineTo(cx + 150, cy + 100);
        cs.moveTo(cx + 150, cy + 34); cs.lineTo(cx + 150, cy + 56);
        cs.stroke();

        cs.setNonStrokingColor(Color.BLACK);
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7.5f);
        cs.newLineAtOffset(cx + 8, cy + 85); cs.showText("CLIENT: " + safeClient);
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 7.5f);
        cs.newLineAtOffset(cx + 156, cy + 85); cs.showText("PLAN: " + safePlanNo + " | IND: " + safeRev);
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7.5f);
        cs.newLineAtOffset(cx + 8, cy + 63); cs.showText("GEOMETRE: " + safeSurveyor + "  |  CRS: " + safeCoords);
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 7.5f);
        cs.newLineAtOffset(cx + 8, cy + 41); cs.showText("ECHELLE: 1 / " + (int) scale);
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7.5f);
        cs.newLineAtOffset(cx + 156, cy + 41); cs.showText("DATE: " + java.time.LocalDate.now());
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_OBLIQUE, 7.0f);
        cs.newLineAtOffset(cx + 8, cy + 16); cs.showText(safeNotes.isEmpty() ? "Plan genere par Topographic Generator PRO" : safeNotes);
        cs.endText();
    }

    private void drawGraphicScaleBar(PDPageContentStream cs, float x, float y, double pdfScale) throws IOException {
        // Choose clean ground step (5m, 10m, 20m, or 50m) fitting ~80-140pt total width
        double[] steps = {5, 10, 20, 50, 100};
        double chosen = 10.0;
        for (double s : steps) {
            if (s * 2.0 * pdfScale >= 60.0 && s * 2.0 * pdfScale <= 180.0) {
                chosen = s;
                break;
            }
        }
        float segW = (float) Math.max(25.0, Math.min(90.0, chosen * pdfScale));
        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.addRect(x, y, segW, 5);
        cs.fill();
        cs.setNonStrokingColor(Color.WHITE);
        cs.addRect(x + segW, y, segW, 5);
        cs.fill();
        cs.setStrokingColor(new Color(30, 41, 59));
        cs.setLineWidth(0.8f);
        cs.addRect(x, y, segW * 2, 5);
        cs.stroke();

        cs.setNonStrokingColor(Color.BLACK);
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 6.5f);
        cs.newLineAtOffset(x - 2, y + 8); cs.showText("0");
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 6.5f);
        cs.newLineAtOffset(x + segW - 5, y + 8); cs.showText(String.format(java.util.Locale.US, "%.0f", chosen));
        cs.endText();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 6.5f);
        cs.newLineAtOffset(x + segW * 2 - 10, y + 8); cs.showText(String.format(java.util.Locale.US, "%.0f m", chosen * 2));
        cs.endText();
    }

    private void drawVolumeSummaryTable(PDPageContentStream cs, float x, float y, DraftingOptions opts) throws IOException {
        List<String> rows = new java.util.ArrayList<>();
        if (opts.terrainStats() != null) {
            TerrainAnalysisService.TerrainStats st = opts.terrainStats();
            rows.add(String.format(java.util.Locale.US, "Surface 2D/3D : %.1f / %.1f m2", st.totalArea2D(), st.totalArea3D()));
            rows.add(String.format(java.util.Locale.US, "Z Min/Max/Moy : %.2f / %.2f / %.2f m", st.minZ(), st.maxZ(), st.weightedMeanZ()));
            rows.add(String.format(java.util.Locale.US, "Pente Moy/Max : %.1f%% / %.1f%%", st.weightedMeanSlopePct(), st.maxSlopePct()));
        }
        if (opts.surfaceComparison() != null && opts.surfaceComparison().overlapAreaM2() > 0) {
            TerrainAnalysisService.SurfaceComparisonResult c = opts.surfaceComparison();
            rows.add(String.format(java.util.Locale.US, "Deblai (TN>Pr) : %.2f m3 (%.1f m2)", c.cutVolumeM3(), c.cutAreaM2()));
            rows.add(String.format(java.util.Locale.US, "Remblai(Pr>TN) : %.2f m3 (%.1f m2)", c.fillVolumeM3(), c.fillAreaM2()));
            rows.add(String.format(java.util.Locale.US, "Bilan Net      : %+.2f m3", c.netVolumeM3()));
        } else if (opts.earthworkResult() != null) {
            TerrainAnalysisService.EarthworkResult ew = opts.earthworkResult();
            rows.add(String.format(java.util.Locale.US, "Cote Ref Z0    : %.3f m (Eq: %.3f m)", ew.referenceZ(), ew.balancedZ()));
            rows.add(String.format(java.util.Locale.US, "Deblai / Rembl.: %.2f / %.2f m3", ew.cutVolumeM3(), ew.fillVolumeM3()));
            rows.add(String.format(java.util.Locale.US, "Bilan Net      : %+.2f m3", ew.netVolumeM3()));
        }
        if (rows.isEmpty()) return;

        float boxW = 225;
        float boxH = 24 + rows.size() * 11;
        cs.setNonStrokingColor(new Color(255, 255, 255, 235));
        cs.addRect(x, y, boxW, boxH);
        cs.fill();
        cs.setStrokingColor(new Color(30, 41, 59));
        cs.setLineWidth(0.9f);
        cs.addRect(x, y, boxW, boxH);
        cs.stroke();

        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.addRect(x, y + boxH - 16, boxW, 16);
        cs.fill();
        cs.setNonStrokingColor(Color.WHITE);
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 7.5f);
        cs.newLineAtOffset(x + 6, y + boxH - 11); cs.showText("TABLE DES VOLUMES & SYNTHESE MNT");
        cs.endText();

        cs.setNonStrokingColor(Color.BLACK);
        float ry = y + boxH - 27;
        for (String r : rows) {
            cs.beginText(); cs.setFont(PDType1Font.COURIER, 7.0f);
            cs.newLineAtOffset(x + 6, ry); cs.showText(sanitizePdfText(r));
            cs.endText();
            ry -= 11;
        }
    }

    private void appendPointSchedulePages(
            PDDocument doc, List<Point> points,
            String projectTitle, String surveyorName, DraftingOptions opts) throws IOException {
        if (points == null || points.isEmpty()) return;
        PDPage page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        PDPageContentStream cs = new PDPageContentStream(doc, page);
        float pageH = PDRectangle.A4.getHeight();
        float y = pageH - 45;
        try {
            y = drawPointTableHeader(cs, y, projectTitle, surveyorName, opts);
            int idx = 1;
            for (Point p : points) {
                if (y < 45) {
                    cs.close();
                    page = new PDPage(PDRectangle.A4);
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    y = drawPointTableHeader(cs, pageH - 45, projectTitle, surveyorName, opts);
                }
                TopoBlockType blk = TopoBlockType.fromDescription(p.getDescription());
                String codeStr = (p.getDescription() != null ? p.getDescription() : "")
                        + (blk != TopoBlockType.NONE ? " [" + blk.name() + "]" : "");
                cs.setNonStrokingColor(Color.BLACK);
                cs.beginText(); cs.setFont(PDType1Font.COURIER, 8.0f);
                cs.newLineAtOffset(42, y);
                cs.showText(sanitizePdfText(String.format(java.util.Locale.US,
                        "%-4d | %-10s | %12.3f | %12.3f | %9.3f | %-18s",
                        idx++,
                        p.getId() != null ? p.getId() : "-",
                        p.getX(), p.getY(), p.getZ(),
                        codeStr)));
                cs.endText();
                y -= 12;
            }
        } finally {
            cs.close();
        }
    }

    private float drawPointTableHeader(PDPageContentStream cs, float y, String title, String surveyor, DraftingOptions opts) throws IOException {
        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.addRect(36, y - 6, 522, 24);
        cs.fill();
        cs.setNonStrokingColor(Color.WHITE);
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 10);
        cs.newLineAtOffset(44, y + 2);
        cs.showText(sanitizePdfText("TABLE DES POINTS - " + (title != null ? title : "") + " (" + (opts.planNumber() != null ? opts.planNumber() : "TOPO-01") + ")"));
        cs.endText();

        y -= 22;
        cs.setNonStrokingColor(new Color(226, 232, 240));
        cs.addRect(36, y - 4, 522, 15);
        cs.fill();
        cs.setNonStrokingColor(Color.BLACK);
        cs.beginText(); cs.setFont(PDType1Font.COURIER_BOLD, 8.0f);
        cs.newLineAtOffset(42, y);
        cs.showText("N°   | ID         |        X (m) |        Y (m) |     Z (m) | CODE / BLOC");
        cs.endText();
        return y - 16;
    }
    private void drawNorthArrow(PDPageContentStream cs, float x, float y) throws IOException {
        cs.setStrokingColor(Color.BLACK); cs.setLineWidth(1.5f);
        cs.moveTo(x, y-20); cs.lineTo(x, y+20); // Axe
        cs.moveTo(x-10, y+10); cs.lineTo(x, y+20); cs.lineTo(x+10, y+10); // Pointe
        cs.stroke();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 12);
        cs.newLineAtOffset(x-4, y+25); cs.showText("N"); cs.endText();
    }

    private Color getHypsometricColor(double z, double minZ, double range, String palette, float opacity) {
        double norm = (range <= 0.001) ? 0 : (z - minZ) / range;
        javafx.scene.paint.Color fx;
        if ("Heatmap".equals(palette)) fx = javafx.scene.paint.Color.hsb((1.0 - norm) * 240, 0.8, 0.9);
        else if ("Gris Technique".equals(palette)) fx = javafx.scene.paint.Color.gray(0.3 + norm * 0.6);
        else {
            if (norm < 0.2) fx = javafx.scene.paint.Color.web("#27ae60");
            else if (norm < 0.4) fx = javafx.scene.paint.Color.web("#2ecc71");
            else if (norm < 0.6) fx = javafx.scene.paint.Color.web("#f1c40f");
            else if (norm < 0.8) fx = javafx.scene.paint.Color.web("#e67e22");
            else fx = javafx.scene.paint.Color.web("#ecf0f1");
        }
        return new Color((float)fx.getRed(), (float)fx.getGreen(), (float)fx.getBlue(), opacity);
    }

    /**
     * Exports a formatted PDF report containing TIN surface statistics and Cut/Fill earthwork volumes.
     */
    public void exportEarthworkToPdf(
            TerrainAnalysisService.TerrainStats stats,
            TerrainAnalysisService.EarthworkResult earthwork,
            String filePath,
            String projectTitle,
            String surveyorName) throws IOException {
        if (stats == null || earthwork == null) {
            throw new IllegalArgumentException("Statistiques MNT et cubatures requises.");
        }
        String safeTitle = sanitizePdfText(projectTitle != null ? projectTitle : "PLAN TOPOGRAPHIQUE").toUpperCase();
        String safeSurveyor = sanitizePdfText(surveyorName != null ? surveyorName : "");
        java.util.Locale fr = java.util.Locale.FRANCE;

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = 780;

                cs.setNonStrokingColor(new Color(44, 62, 80));
                cs.addRect(45, y - 8, 505, 32);
                cs.fill();
                cs.setNonStrokingColor(Color.WHITE);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14);
                cs.newLineAtOffset(55, y + 4);
                cs.showText("RAPPORT TECHNIQUE MNT & CUBATURES (DEBLAI / REMBLAI)");
                cs.endText();

                y -= 35;
                cs.setNonStrokingColor(Color.BLACK);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 10);
                cs.newLineAtOffset(50, y);
                cs.showText("PROJET : " + safeTitle + "   |   GEOMETRE : " + safeSurveyor + "   |   DATE : " + java.time.LocalDate.now());
                cs.endText();

                y -= 30;
                y = drawSectionHeader(cs, 50, y, "1. STATISTIQUES DU MODELE NUMERIQUE DE TERRAIN (TIN)");
                y = drawReportLine(cs, 55, y, String.format(fr, "Points leves : %d    |    Triangles TIN : %d", stats.pointCount(), stats.triangleCount()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Surface 2D projetee : %.2f m2 (%.4f ha)    |    Surface 3D reelle : %.2f m2", stats.totalArea2D(), stats.totalArea2D() / 10000.0, stats.totalArea3D()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Altitudes (Z) : Min = %.3f m  |  Max = %.3f m  |  Moyenne ponderee = %.3f m", stats.minZ(), stats.maxZ(), stats.weightedMeanZ()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Pentes (%%) : Min = %.1f %%  |  Max = %.1f %%  |  Moyenne ponderee = %.1f %%", stats.minSlopePct(), stats.maxSlopePct(), stats.weightedMeanSlopePct()));

                y -= 10;
                double areaTotal = Math.max(1e-9, stats.totalArea2D());
                y = drawSectionHeader(cs, 50, y, "2. REPARTITION DES PENTES");
                y = drawReportLine(cs, 55, y, String.format(fr, "Pente faible (< 5 %%)       : %10.2f m2  (%.1f %%)", stats.areaSlope0To5(), 100.0 * stats.areaSlope0To5() / areaTotal));
                y = drawReportLine(cs, 55, y, String.format(fr, "Pente moderee (5 - 15 %%)  : %10.2f m2  (%.1f %%)", stats.areaSlope5To15(), 100.0 * stats.areaSlope5To15() / areaTotal));
                y = drawReportLine(cs, 55, y, String.format(fr, "Pente forte (15 - 30 %%)   : %10.2f m2  (%.1f %%)", stats.areaSlope15To30(), 100.0 * stats.areaSlope15To30() / areaTotal));
                y = drawReportLine(cs, 55, y, String.format(fr, "Pente escarpee (> 30 %%)   : %10.2f m2  (%.1f %%)", stats.areaSlopeAbove30(), 100.0 * stats.areaSlopeAbove30() / areaTotal));

                y -= 10;
                y = drawSectionHeader(cs, 50, y, "3. BILAN DES CUBATURES (METHODE ANALYTIQUE PAR PRISMES)");
                y = drawReportLine(cs, 55, y, String.format(fr, "Cote projet de reference (Z0) : %.3f m", earthwork.referenceZ()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Cote d'equilibre (Deblai = Remblai) : %.3f m", earthwork.balancedZ()));
                y -= 6;
                y = drawReportLine(cs, 55, y, String.format(fr, "Volume DEBLAI (terres a evacuer)   : %.2f m3   (Surface : %.2f m2)", earthwork.cutVolumeM3(), earthwork.cutAreaM2()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Volume REMBLAI (terres a apporter) : %.2f m3   (Surface : %.2f m2)", earthwork.fillVolumeM3(), earthwork.fillAreaM2()));
                String bilanLabel = earthwork.netVolumeM3() >= 0 ? "EXCEDENT (Deblai > Remblai)" : "DEFICIT (Remblai > Deblai)";
                drawReportLine(cs, 55, y, String.format(fr, "BILAN NET (Deblai - Remblai)       : %+.2f m3  [%s]", earthwork.netVolumeM3(), bilanLabel));
            }
            doc.save(filePath);
        }
    }

    private float drawSectionHeader(PDPageContentStream cs, float x, float y, String title) throws IOException {
        cs.setNonStrokingColor(new Color(230, 236, 244));
        cs.addRect(x, y - 5, 500, 18);
        cs.fill();
        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.beginText();
        cs.setFont(PDType1Font.HELVETICA_BOLD, 10);
        cs.newLineAtOffset(x + 6, y);
        cs.showText(sanitizePdfText(title));
        cs.endText();
        cs.setNonStrokingColor(Color.BLACK);
        return y - 22;
    }

    private float drawReportLine(PDPageContentStream cs, float x, float y, String text) throws IOException {
        cs.beginText();
        cs.setFont(PDType1Font.HELVETICA, 10);
        cs.newLineAtOffset(x, y);
        cs.showText(sanitizePdfText(text));
        cs.endText();
        return y - 16;
    }

    /**
     * Exports a comparative TN vs Projet surface earthwork & ΔZ summary report to PDF.
     */
    public void exportSurfaceComparisonToPdf(
            TerrainAnalysisService.SurfaceComparisonResult comp,
            String projectSurfaceName,
            String filePath,
            String projectTitle,
            String surveyorName) throws IOException {
        if (comp == null || comp.overlapAreaM2() <= 0) {
            throw new IllegalArgumentException("Aucune zone de recouvrement valide entre le TN et la surface Projet.");
        }
        String safeTitle = sanitizePdfText(projectTitle != null ? projectTitle : "PLAN TOPOGRAPHIQUE").toUpperCase();
        String safeSurveyor = sanitizePdfText(surveyorName != null ? surveyorName : "");
        String safeProjName = sanitizePdfText(projectSurfaceName != null ? projectSurfaceName : "Surface Projet");
        java.util.Locale fr = java.util.Locale.FRANCE;

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = 780;
                cs.setNonStrokingColor(new Color(44, 62, 80));
                cs.addRect(45, y - 8, 505, 32);
                cs.fill();
                cs.setNonStrokingColor(Color.WHITE);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14);
                cs.newLineAtOffset(55, y + 4);
                cs.showText("RAPPORT COMPARATIF MNT : TERRAIN NATUREL VS PROJET");
                cs.endText();

                y -= 35;
                cs.setNonStrokingColor(Color.BLACK);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 10);
                cs.newLineAtOffset(50, y);
                cs.showText("PROJET : " + safeTitle + "   |   GEOMETRE : " + safeSurveyor + "   |   DATE : " + java.time.LocalDate.now());
                cs.endText();

                y -= 28;
                y = drawSectionHeader(cs, 50, y, "1. SURFACES COMPAREES");
                y = drawReportLine(cs, 55, y, "Surface de reference (Terrain Naturel) : MNT actif");
                y = drawReportLine(cs, 55, y, "Surface comparee (Projet)              : " + safeProjName);
                y = drawReportLine(cs, 55, y, String.format(fr, "Zone de recouvrement commune           : %.2f m2 (%.4f ha)", comp.overlapAreaM2(), comp.overlapAreaM2() / 10000.0));

                y -= 10;
                y = drawSectionHeader(cs, 50, y, "2. BILAN DES CUBATURES DIFFERENTIELLES (Z_PROJET - Z_TN)");
                y = drawReportLine(cs, 55, y, String.format(fr, "Volume DEBLAI (TN > Projet)  : %10.2f m3   (Surface : %.2f m2)", comp.cutVolumeM3(), comp.cutAreaM2()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Volume REMBLAI (Projet > TN) : %10.2f m3   (Surface : %.2f m2)", comp.fillVolumeM3(), comp.fillAreaM2()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Surface neutre (+/- 2 cm)    : %10.2f m2", comp.neutralAreaM2()));
                String signLabel = comp.netVolumeM3() >= 0 ? "EXCEDENT DEBLAI" : "DEFICIT (APPORT REMBLAI)";
                y = drawReportLine(cs, 55, y, String.format(fr, "BILAN NET (Deblai - Remblai) : %+10.2f m3   [%s]", comp.netVolumeM3(), signLabel));

                y -= 10;
                y = drawSectionHeader(cs, 50, y, "3. DISTRIBUTION DES ECARTS ALTIMETRIQUES (DELTA Z)");
                y = drawReportLine(cs, 55, y, String.format(fr, "Ecart minimal (Delta Z min)  : %+.3f m", comp.minDeltaZ()));
                y = drawReportLine(cs, 55, y, String.format(fr, "Ecart moyen pondere          : %+.3f m", comp.meanDeltaZ()));
                drawReportLine(cs, 55, y, String.format(fr, "Ecart maximal (Delta Z max)  : %+.3f m", comp.maxDeltaZ()));
            }
            doc.save(filePath);
        }
    }

    /**
     * Exports a longitudinal topographic profile chart and sample table to an A4 landscape PDF.
     */
    public void exportProfileToPdf(
            ProfileService.ProfileResult profile,
            String profileTitle,
            String filePath,
            String projectTitle,
            String surveyorName) throws IOException {
        exportProfileToPdf(profile, null, null, profileTitle, filePath, projectTitle, surveyorName);
    }

    /**
     * Exports a longitudinal topographic profile chart (with optional Projet comparison overlay) to A4 landscape PDF.
     */
    public void exportProfileToPdf(
            ProfileService.ProfileResult profile,
            ProfileService.ProfileResult projectProfile,
            String projectSurfaceName,
            String profileTitle,
            String filePath,
            String projectTitle,
            String surveyorName) throws IOException {
        if (profile == null || profile.samples().size() < 2) {
            throw new IllegalArgumentException("Le profil doit contenir au moins 2 points valides sur le TIN.");
        }
        boolean hasOverlay = projectProfile != null && projectProfile.samples().size() >= 2;
        String safeProject = sanitizePdfText(projectTitle != null ? projectTitle : "PLAN TOPOGRAPHIQUE").toUpperCase();
        String safeProfile = sanitizePdfText(profileTitle != null ? profileTitle : "Profil en long");
        String safeSurveyor = sanitizePdfText(surveyorName != null ? surveyorName : "");
        java.util.Locale fr = java.util.Locale.FRANCE;

        PDRectangle landscapeA4 = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
        float pageW = landscapeA4.getWidth();
        float pageH = landscapeA4.getHeight();

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(landscapeA4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            try {
                // Header
                cs.setNonStrokingColor(new Color(44, 62, 80));
                cs.addRect(40, pageH - 65, pageW - 80, 32);
                cs.fill();
                cs.setNonStrokingColor(Color.WHITE);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14);
                cs.newLineAtOffset(50, pageH - 53);
                cs.showText((hasOverlay ? "PROFIL COMPARATIF TN / PROJET - " : "PROFIL EN LONG TOPOGRAPHIQUE - ") + safeProfile.toUpperCase());
                cs.endText();

                cs.setNonStrokingColor(Color.BLACK);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 9);
                cs.newLineAtOffset(45, pageH - 82);
                cs.showText(String.format(fr,
                        "PROJET : %s  |  GEOMETRE : %s  |  Longueur 2D : %.2f m  |  3D : %.2f m  |  Z min/max : %.3f / %.3f m  |  +%.2f / -%.2f m",
                        safeProject, safeSurveyor, profile.totalLength2D(), profile.totalLength3D(),
                        profile.minZ(), profile.maxZ(), profile.totalAscent(), profile.totalDescent()));
                cs.endText();

                // Chart Area
                float chartX = 70, chartY = 230, chartW = pageW - 115, chartH = pageH - 340;
                cs.setNonStrokingColor(new Color(248, 250, 252));
                cs.addRect(chartX, chartY, chartW, chartH);
                cs.fill();
                cs.setStrokingColor(new Color(148, 163, 184));
                cs.setLineWidth(1.0f);
                cs.addRect(chartX, chartY, chartW, chartH);
                cs.stroke();

                double minD = profile.samples().get(0).distance();
                double maxD = Math.max(minD + 1e-3, profile.samples().get(profile.samples().size() - 1).distance());
                double overallMinZ = hasOverlay ? Math.min(profile.minZ(), projectProfile.minZ()) : profile.minZ();
                double overallMaxZ = hasOverlay ? Math.max(profile.maxZ(), projectProfile.maxZ()) : profile.maxZ();
                double zPad = Math.max(0.5, (overallMaxZ - overallMinZ) * 0.15);
                double zLow = overallMinZ - zPad;
                double zHigh = overallMaxZ + zPad;

                // Horizontal Z grid lines
                cs.setLineWidth(0.4f);
                for (int i = 0; i <= 5; i++) {
                    double frac = i / 5.0;
                    float gy = (float) (chartY + frac * chartH);
                    double zVal = zLow + frac * (zHigh - zLow);
                    cs.setStrokingColor(new Color(226, 232, 240));
                    cs.moveTo(chartX, gy);
                    cs.lineTo(chartX + chartW, gy);
                    cs.stroke();

                    cs.setNonStrokingColor(Color.DARK_GRAY);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 7);
                    cs.newLineAtOffset(chartX - 42, gy - 2);
                    cs.showText(String.format(java.util.Locale.US, "%.2fm", zVal));
                    cs.endText();
                }

                // Terrain fill under curve
                cs.setNonStrokingColor(new Color(14, 165, 233, 45));
                float firstX = (float) (chartX + ((profile.samples().get(0).distance() - minD) / (maxD - minD)) * chartW);
                float lastX = (float) (chartX + ((profile.samples().get(profile.samples().size() - 1).distance() - minD) / (maxD - minD)) * chartW);
                cs.moveTo(firstX, chartY);
                for (ProfileService.ProfileSample s : profile.samples()) {
                    float px = (float) (chartX + ((s.distance() - minD) / (maxD - minD)) * chartW);
                    float py = (float) (chartY + ((s.z() - zLow) / (zHigh - zLow)) * chartH);
                    cs.lineTo(px, py);
                }
                cs.lineTo(lastX, chartY);
                cs.closePath();
                cs.fill();

                // Profile line (TN)
                cs.setStrokingColor(new Color(2, 132, 199));
                cs.setLineWidth(1.8f);
                boolean started = false;
                for (ProfileService.ProfileSample s : profile.samples()) {
                    float px = (float) (chartX + ((s.distance() - minD) / (maxD - minD)) * chartW);
                    float py = (float) (chartY + ((s.z() - zLow) / (zHigh - zLow)) * chartH);
                    if (!started) {
                        cs.moveTo(px, py);
                        started = true;
                    } else {
                        cs.lineTo(px, py);
                    }
                }
                cs.stroke();

                // Optional Projet overlay line (dashed crimson)
                if (hasOverlay) {
                    cs.setStrokingColor(new Color(220, 38, 38));
                    cs.setLineWidth(1.6f);
                    cs.setLineDashPattern(new float[]{6, 3}, 0);
                    boolean pStarted = false;
                    for (ProfileService.ProfileSample s : projectProfile.samples()) {
                        float px = (float) (chartX + ((s.distance() - minD) / (maxD - minD)) * chartW);
                        float py = (float) (chartY + ((s.z() - zLow) / (zHigh - zLow)) * chartH);
                        if (!pStarted) {
                            cs.moveTo(px, py);
                            pStarted = true;
                        } else {
                            cs.lineTo(px, py);
                        }
                    }
                    cs.stroke();
                    cs.setLineDashPattern(new float[]{}, 0);

                    String overlayLabel = sanitizePdfText("TN (bleu)  vs  Projet : " + (projectSurfaceName != null ? projectSurfaceName : "Surface Projet") + " (rouge pointille)");
                    cs.setNonStrokingColor(new Color(185, 28, 28));
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 8);
                    cs.newLineAtOffset(chartX + 10, chartY + chartH - 14);
                    cs.showText(overlayLabel);
                    cs.endText();
                }

                // Distance ticks
                for (int i = 0; i <= 5; i++) {
                    double frac = i / 5.0;
                    float gx = (float) (chartX + frac * chartW);
                    double dVal = minD + frac * (maxD - minD);
                    cs.setNonStrokingColor(Color.DARK_GRAY);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 7);
                    cs.newLineAtOffset(gx - 10, chartY - 12);
                    cs.showText(String.format(java.util.Locale.US, "%.1fm", dVal));
                    cs.endText();
                }

                // Sample table summary
                float tableY = chartY - 35;
                cs.setNonStrokingColor(Color.BLACK);
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA_BOLD, 9);
                cs.newLineAtOffset(45, tableY);
                cs.showText("POINTS CARACTERISTIQUES DU PROFIL (Distance | X | Y | Z | Pente %)");
                cs.endText();
                tableY -= 14;

                for (ProfileService.ProfileSample s : profile.samples()) {
                    if (tableY < 35) {
                        cs.close();
                        page = new PDPage(landscapeA4);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        tableY = pageH - 50;
                    }
                    cs.setNonStrokingColor(Color.BLACK);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 8);
                    cs.newLineAtOffset(50, tableY);
                    cs.showText(String.format(java.util.Locale.US,
                            "d = %8.2f m   |   X = %11.3f   |   Y = %11.3f   |   Z = %8.3f m   |   Pente = %+6.2f %%",
                            s.distance(), s.x(), s.y(), s.z(), s.slopePctFromPrev()));
                    cs.endText();
                    tableY -= 12;
                }
            } finally {
                cs.close();
            }
            doc.save(filePath);
        }
    }

    public void exportInterpolationToPdf(List<InterpolationRecord> records, String filePath, String projectTitle) throws IOException {
        if (records == null || records.isEmpty()) {
            throw new IllegalArgumentException("Aucune donnée d'interpolation à exporter.");
        }
        String safeTitle = sanitizePdfText(projectTitle != null ? projectTitle : "PLAN TOPOGRAPHIQUE").toUpperCase();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            try {
            float y = 750;
            java.util.Locale fr = java.util.Locale.FRANCE;

            cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 16);
            cs.newLineAtOffset(50, y); cs.showText("CARNET DE REPORT D'INTERPOLATION"); cs.endText();
            y -= 20;
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10);
            cs.newLineAtOffset(50, y); cs.showText("PROJET : " + safeTitle + " | Date : " + java.time.LocalDate.now()); cs.endText();
            y -= 30;

            String lastStationId = "";
            String lastEdgeId = "";
            int stationCounter = 0;
            
            for (InterpolationRecord rec : records) {
                if (y < 100) { // Plus de marge pour les en-têtes
                    cs.close();
                    page = new PDPage(PDRectangle.A4); doc.addPage(page);
                    cs = new PDPageContentStream(doc, page); y = 750;
                }

                // NOUVELLE STATION (Point de départ)
                if (!rec.getP1Id().equals(lastStationId)) {
                    stationCounter++;
                    y -= 25;
                    cs.setNonStrokingColor(new Color(44, 62, 80)); // Bleu foncé pro
                    cs.addRect(50, y - 5, 500, 20); cs.fill();
                    cs.setNonStrokingColor(Color.WHITE);
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 12); cs.newLineAtOffset(55, y);
                    cs.showText(sanitizePdfText(String.format(fr, "STATION n°%d : Point %s [%s] (Z=%.3f m)  |  X: %.3f, Y: %.3f", 
                               stationCounter, rec.getP1Id(), rec.getDesc1(), rec.getZ1(), rec.getX1(), rec.getY1())));
                    cs.endText();
                    y -= 25;
                    lastStationId = rec.getP1Id();
                    lastEdgeId = ""; // Reset visée quand on change de station
                }

                // NOUVELLE VISÉE (Direction)
                if (!rec.getEdgeId().equals(lastEdgeId)) {
                    y -= 5;
                    cs.setNonStrokingColor(new Color(230, 235, 245)); 
                    cs.addRect(60, y - 5, 490, 15); cs.fill();
                    cs.setNonStrokingColor(Color.BLACK);
                    
                    // Calcul du gisement (Azimut en grades)
                    double dx = rec.getX2() - rec.getX1();
                    double dy = rec.getY2() - rec.getY1();
                    double angleGrad = Math.atan2(dx, dy) * (200.0 / Math.PI);
                    if (angleGrad < 0) angleGrad += 400.0;

                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 9); cs.newLineAtOffset(65, y);
                    cs.showText(sanitizePdfText(String.format(fr, "VISEE VERS : Point %s [%s] (Z=%.3f m) | Dist. Horiz: %.3f m | Gisement: %.2f g", 
                               rec.getP2Id(), rec.getDesc2(), rec.getZ2(), rec.getTotalDist(), angleGrad)));
                    cs.endText();
                    y -= 15;
                    
                    // En-tête colonnes
                    cs.setFont(PDType1Font.HELVETICA_OBLIQUE, 8); cs.beginText(); cs.newLineAtOffset(80, y);
                    cs.showText("Altitude a marquer           Distances (BAS ; HAUT)                      Statut");
                    cs.endText();
                    y -= 12;
                    lastEdgeId = rec.getEdgeId();
                }

                // Données de report - Mise en valeur des points à tracer
                boolean isPassant = rec.getStatus() != null && rec.getStatus().contains("PASSANT");
                if (isPassant) {
                    cs.setNonStrokingColor(new Color(0, 100, 0)); // Vert foncé
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 9);
                } else {
                    cs.setNonStrokingColor(new Color(150, 150, 150)); // Gris clair pour ne pas polluer l'oeil
                    cs.setFont(PDType1Font.HELVETICA, 9);
                }
                
                cs.beginText(); cs.newLineAtOffset(85, y);
                String distStr;
                if (rec.getDistFromP1() != null) {
                    double dLow = rec.getDistFromP1();
                    double dHigh = rec.getTotalDist() - dLow;
                    distStr = String.format(fr, "(%.3f ; %.3f) m", dLow, dHigh);
                } else {
                    distStr = "---";
                }
                
                String statusClean = sanitizePdfText(rec.getStatus() != null ? rec.getStatus() : "");
                cs.showText(sanitizePdfText(String.format(fr, "%.2f m                      %s                                           %s", 
                           rec.getzContour(), distStr, statusClean)));
                cs.endText();
                y -= 12;
            }
            } finally {
                cs.close();
            }
            doc.save(filePath);
        }
    }

    /**
     * Exports a multi-page Cross-Sections booklet (Cahier des Profils en Travers) to PDF.
     */
    public void exportCrossSectionsToPdf(
            List<ProfileService.CrossSection> sections,
            String axisName,
            String filePath,
            String projectTitle,
            String surveyorName) throws IOException {
        if (sections == null || sections.isEmpty()) {
            throw new IllegalArgumentException("Aucun profil en travers à exporter.");
        }
        String safeTitle = sanitizePdfText(projectTitle != null ? projectTitle : "PLAN TOPOGRAPHIQUE").toUpperCase();
        String safeAxis = sanitizePdfText(axisName != null ? axisName : "Axe");
        String safeSurveyor = sanitizePdfText(surveyorName != null ? surveyorName : "");
        java.util.Locale fr = java.util.Locale.FRANCE;

        try (PDDocument doc = new PDDocument()) {
            int perPage = 3;
            for (int pageStart = 0; pageStart < sections.size(); pageStart += perPage) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                float pw = PDRectangle.A4.getWidth();
                float ph = PDRectangle.A4.getHeight();
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.setNonStrokingColor(new Color(44, 62, 80));
                    cs.addRect(36, ph - 52, pw - 72, 26);
                    cs.fill();
                    cs.setNonStrokingColor(Color.WHITE);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 12);
                    cs.newLineAtOffset(44, ph - 43);
                    cs.showText("CAHIER DES PROFILS EN TRAVERS - " + safeAxis.toUpperCase() + " (" + safeTitle + ")");
                    cs.endText();

                    cs.setNonStrokingColor(Color.DARK_GRAY);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 8);
                    cs.newLineAtOffset(40, ph - 65);
                    cs.showText("GEOMETRE : " + safeSurveyor + "  |  DATE : " + java.time.LocalDate.now());
                    cs.endText();

                    float slotTop = ph - 85;
                    float slotH = 225;
                    for (int k = 0; k < perPage && (pageStart + k) < sections.size(); k++) {
                        ProfileService.CrossSection sec = sections.get(pageStart + k);
                        float boxY = slotTop - k * (slotH + 15) - slotH;
                        float chartX = 75, chartY = boxY + 25, chartW = pw - 120, chartH = slotH - 55;

                        cs.setNonStrokingColor(new Color(248, 250, 252));
                        cs.addRect(chartX, chartY, chartW, chartH);
                        cs.fill();
                        cs.setStrokingColor(new Color(148, 163, 184));
                        cs.setLineWidth(0.8f);
                        cs.addRect(chartX, chartY, chartW, chartH);
                        cs.stroke();

                        cs.setNonStrokingColor(Color.BLACK);
                        cs.beginText();
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 9);
                        cs.newLineAtOffset(chartX, chartY + chartH + 8);
                        ProfileService.ProfileResult tn = sec.tnProfile();
                        cs.showText(sanitizePdfText(String.format(fr, "PK %s  |  Demi-largeur +/-%.1fm  |  Z min/max : %.3f / %.3f m",
                                sec.mark().pkLabel(), sec.halfWidthM(),
                                tn.samples().isEmpty() ? 0 : tn.minZ(),
                                tn.samples().isEmpty() ? 0 : tn.maxZ())));
                        cs.endText();

                        if (tn.samples().size() >= 2) {
                            ProfileService.ProfileResult proj = sec.projectProfile();
                            boolean hasProj = proj != null && proj.samples().size() >= 2;
                            double minZ = hasProj ? Math.min(tn.minZ(), proj.minZ()) : tn.minZ();
                            double maxZ = hasProj ? Math.max(tn.maxZ(), proj.maxZ()) : tn.maxZ();
                            double pad = Math.max(0.4, (maxZ - minZ) * 0.15);
                            double zLow = minZ - pad, zHigh = maxZ + pad;
                            double totalW = sec.halfWidthM() * 2.0;

                            // Center axis vertical line
                            float axisX = chartX + chartW / 2.0f;
                            cs.setStrokingColor(new Color(148, 163, 184));
                            cs.setLineDashPattern(new float[]{3, 3}, 0);
                            cs.moveTo(axisX, chartY); cs.lineTo(axisX, chartY + chartH); cs.stroke();
                            cs.setLineDashPattern(new float[]{}, 0);

                            // TN curve
                            cs.setStrokingColor(new Color(2, 132, 199));
                            cs.setLineWidth(1.5f);
                            boolean first = true;
                            for (ProfileService.ProfileSample s : tn.samples()) {
                                float px = (float) (chartX + (s.distance() / totalW) * chartW);
                                float py = (float) (chartY + ((s.z() - zLow) / (zHigh - zLow)) * chartH);
                                if (first) { cs.moveTo(px, py); first = false; }
                                else cs.lineTo(px, py);
                            }
                            cs.stroke();

                            // Projet curve
                            if (hasProj) {
                                cs.setStrokingColor(new Color(220, 38, 38));
                                cs.setLineWidth(1.4f);
                                cs.setLineDashPattern(new float[]{5, 3}, 0);
                                boolean pFirst = true;
                                for (ProfileService.ProfileSample s : proj.samples()) {
                                    float px = (float) (chartX + (s.distance() / totalW) * chartW);
                                    float py = (float) (chartY + ((s.z() - zLow) / (zHigh - zLow)) * chartH);
                                    if (pFirst) { cs.moveTo(px, py); pFirst = false; }
                                    else cs.lineTo(px, py);
                                }
                                cs.stroke();
                                cs.setLineDashPattern(new float[]{}, 0);
                            }

                            cs.setNonStrokingColor(Color.DARK_GRAY);
                            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7);
                            cs.newLineAtOffset(chartX - 36, chartY + chartH - 6); cs.showText(String.format(java.util.Locale.US, "%.2fm", zHigh));
                            cs.endText();
                            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7);
                            cs.newLineAtOffset(chartX - 36, chartY + 2); cs.showText(String.format(java.util.Locale.US, "%.2fm", zLow));
                            cs.endText();
                        }
                    }
                }
            }
            doc.save(filePath);
        }
    }

    /**
     * Filters/normalizes strings so PDFBox Type1 WinAnsi fonts never throw IllegalArgumentException on unsupported characters.
     */
    private String sanitizePdfText(String text) {
        if (text == null || text.isEmpty()) return "";
        String normalized = text.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').trim();
        try {
            PDType1Font.HELVETICA.encode(normalized);
            return normalized;
        } catch (IllegalArgumentException | IOException ignored) {
            StringBuilder sb = new StringBuilder(normalized.length());
            for (int i = 0; i < normalized.length(); i++) {
                String ch = String.valueOf(normalized.charAt(i));
                try {
                    PDType1Font.HELVETICA.encode(ch);
                    sb.append(ch);
                } catch (IllegalArgumentException | IOException unsupported) {
                    // Skip characters outside WinAnsiEncoding (e.g., emojis)
                }
            }
            return sb.toString().trim();
        }
    }
}
