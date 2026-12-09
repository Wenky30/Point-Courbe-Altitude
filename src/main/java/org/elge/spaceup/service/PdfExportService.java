package org.elge.spaceup.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.model.Point;

import org.elge.spaceup.model.Triangle;
import java.awt.Color;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PdfExportService {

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
        
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("Aucun point à exporter en PDF.");
        }
        List<ContourSegment> safeContours = (contours != null) ? contours : java.util.Collections.emptyList();
        Map<String, List<Point>> safeLinks = (groupedLinks != null) ? groupedLinks : java.util.Collections.emptyMap();
        Map<String, javafx.scene.paint.Color> safeColors = (linkColors != null) ? linkColors : java.util.Collections.emptyMap();
        Set<String> safeClosedLoops = (closedLoops != null) ? closedLoops : java.util.Collections.emptySet();

        try (PDDocument document = new PDDocument()) {
        PDRectangle rectangle = "A4".equalsIgnoreCase(paperSize) ? PDRectangle.A4 : PDRectangle.A3;
        if (landscape) rectangle = new PDRectangle(rectangle.getHeight(), rectangle.getWidth());
        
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
                    double avgZ = (t.getP1().getZ() + t.getP2().getZ() + t.getP3().getZ()) / 3.0;
                    Color c = getHypsometricColor(avgZ, minZ, zRange, palette, 1.0f); // Opacity is handled by GraphicsState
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
                cs.addRect(px-1, py-1, 2, 2); cs.fill();
                StringBuilder sb = new StringBuilder();
                if (showId && p.getId() != null) sb.append(p.getId()).append(" ");
                if (showAlt) sb.append(String.format(java.util.Locale.US, "%.3f", p.getZ())).append("m ");
                if (showDesc && p.getDescription() != null && !p.getDescription().isEmpty()) sb.append("- ").append(p.getDescription());
                String label = sanitizePdfText(sb.toString().trim());
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 5);
                cs.newLineAtOffset(px+2, py+2); cs.showText(label); cs.endText();
                // Enregistrer le bbox du label
                float lw = label.length() * CHAR_W;
                occupiedBoxes.add(new float[]{px+2, py+2, lw, CHAR_H});
                // Enregistrer aussi une zone de protection autour du point lui-même
                occupiedBoxes.add(new float[]{px - NODE_RADIUS, py - NODE_RADIUS, NODE_RADIUS*2, NODE_RADIUS*2});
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

            drawLegend(cs, 30, pageHeight - 40, safeColors);
            drawCartouche(cs, pageWidth, pageHeight, scale, projectTitle, surveyorName, coordSystem);
            drawNorthArrow(cs, pageWidth - 60, pageHeight - 60);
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

    private void drawCartouche(PDPageContentStream cs, float w, float h, double scale, String title, String surveyor, String coords) throws IOException {
        String safeTitle = sanitizePdfText(title != null ? title : "PLAN TOPOGRAPHIQUE").toUpperCase();
        String safeSurveyor = sanitizePdfText(surveyor != null ? surveyor : "");
        String safeCoords = sanitizePdfText(coords != null ? coords : "");
        float cw = 220; float ch = 100; float cx = w - cw - 20; float cy = 20;
        cs.setNonStrokingColor(Color.WHITE); cs.addRect(cx, cy, cw, ch); cs.fill();
        cs.setStrokingColor(Color.BLACK); cs.setLineWidth(1.0f); cs.addRect(cx, cy, cw, ch); cs.stroke();
        cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 10); cs.newLineAtOffset(cx+10, cy+ch-20);
        cs.showText("PROJET: " + safeTitle);
        cs.setFont(PDType1Font.HELVETICA, 8);
        cs.newLineAtOffset(0, -15); cs.showText("GEOMETRE: " + safeSurveyor);
        cs.newLineAtOffset(0, -15); cs.showText("SYSTEME: " + safeCoords);
        cs.newLineAtOffset(0, -15); cs.showText("ECHELLE: 1 / " + (int)scale);
        cs.newLineAtOffset(0, -15); cs.showText("DATE: " + java.time.LocalDate.now());
        cs.endText();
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
