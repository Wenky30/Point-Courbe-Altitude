package org.elge.spaceup.service;

import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ExportService {

    public void export(List<Point> points,
                       List<ContourSegment> contours,
                       Map<String, List<Point>> groupedLinks,
                       String filename) throws IOException {
        export(points, contours, null, groupedLinks, Collections.emptySet(), false, filename);
    }

    /**
     * Exports topographic points, major/minor contours, closed/open feature links, and optional TIN mesh to DXF R12.
     */
    public void export(List<Point> points,
                       List<ContourSegment> contours,
                       List<Triangle> triangles,
                       Map<String, List<Point>> groupedLinks,
                       Set<String> closedLoops,
                       boolean includeTin,
                       String filename) throws IOException {
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("Aucun point à exporter en DXF.");
        }

        Set<String> safeClosedLoops = closedLoops != null ? closedLoops : Collections.emptySet();
        Set<String> objectLayers = new LinkedHashSet<>();
        if (groupedLinks != null) {
            for (String key : groupedLinks.keySet()) {
                objectLayers.add("OBJET_" + sanitizeLayerName(key));
            }
        }

        try (FileWriter writer = new FileWriter(filename, StandardCharsets.UTF_8)) {
            writeHeader(writer);
            writeLayerTable(writer, objectLayers, includeTin && triangles != null && !triangles.isEmpty());

            writer.write("0\nSECTION\n2\nENTITIES\n");

            // 1. Export du maillage TIN (Calque TIN, optionnel)
            if (includeTin && triangles != null) {
                for (Triangle t : triangles) {
                    writeLine(writer, t.getP1().getX(), t.getP1().getY(), t.getP1().getZ(),
                            t.getP2().getX(), t.getP2().getY(), t.getP2().getZ(), "TIN", 8);
                    writeLine(writer, t.getP2().getX(), t.getP2().getY(), t.getP2().getZ(),
                            t.getP3().getX(), t.getP3().getY(), t.getP3().getZ(), "TIN", 8);
                    writeLine(writer, t.getP3().getX(), t.getP3().getY(), t.getP3().getZ(),
                            t.getP1().getX(), t.getP1().getY(), t.getP1().getZ(), "TIN", 8);
                }
            }

            // 2. Export des Points (Calques POINTS & POINTS_TEXT)
            for (Point p : points) {
                writePoint(writer, p);
            }

            // 3. Export des Courbes de Niveau (Maîtresses / Secondaires séparées)
            if (contours != null) {
                for (ContourSegment s : contours) {
                    String layer = s.isMajor() ? "CONTOURS_MAITRESSES" : "CONTOURS_SECONDAIRES";
                    int color = s.isMajor() ? 30 : 5; // 30: orange/marron, 5: bleu
                    writeLine(writer, s.getX1(), s.getY1(), s.getZ(), s.getX2(), s.getY2(), s.getZ(), layer, color);
                }
            }

            // 4. Export des Liaisons par Description (avec fermeture des boucles)
            if (groupedLinks != null) {
                for (Map.Entry<String, List<Point>> entry : groupedLinks.entrySet()) {
                    String rawDesc = entry.getKey();
                    String layer = "OBJET_" + sanitizeLayerName(rawDesc);
                    List<Point> pts = entry.getValue();
                    if (pts == null || pts.size() < 2) continue;
                    for (int i = 0; i < pts.size() - 1; i++) {
                        Point p1 = pts.get(i);
                        Point p2 = pts.get(i + 1);
                        writeLine(writer, p1.getX(), p1.getY(), p1.getZ(), p2.getX(), p2.getY(), p2.getZ(), layer, 3);
                    }
                    if (safeClosedLoops.contains(rawDesc) && pts.size() > 2) {
                        Point last = pts.get(pts.size() - 1);
                        Point first = pts.get(0);
                        writeLine(writer, last.getX(), last.getY(), last.getZ(), first.getX(), first.getY(), first.getZ(), layer, 3);
                    }
                }
            }

            writer.write("0\nENDSEC\n0\nEOF\n");
        }
    }

    private void writeHeader(FileWriter writer) throws IOException {
        writer.write("0\nSECTION\n2\nHEADER\n");
        writer.write("9\n$ACADVER\n1\nAC1009\n");
        writer.write("9\n$INSUNITS\n70\n6\n");
        writer.write("0\nENDSEC\n");
    }

    private void writeLayerTable(FileWriter writer, Set<String> objectLayers, boolean hasTin) throws IOException {
        int layerCount = 4 + (hasTin ? 1 : 0) + objectLayers.size();
        writer.write("0\nSECTION\n2\nTABLES\n");
        writer.write("0\nTABLE\n2\nLAYER\n70\n" + layerCount + "\n");
        writeLayerDef(writer, "POINTS", 7);
        writeLayerDef(writer, "POINTS_TEXT", 7);
        writeLayerDef(writer, "CONTOURS_MAITRESSES", 30);
        writeLayerDef(writer, "CONTOURS_SECONDAIRES", 5);
        if (hasTin) {
            writeLayerDef(writer, "TIN", 8);
        }
        for (String layer : objectLayers) {
            writeLayerDef(writer, layer, 3);
        }
        writer.write("0\nENDTAB\n0\nENDSEC\n");
    }

    private void writeLayerDef(FileWriter writer, String name, int color) throws IOException {
        writer.write("0\nLAYER\n2\n" + name + "\n70\n0\n62\n" + color + "\n6\nCONTINUOUS\n");
    }

    private String sanitizeLayerName(String raw) {
        if (raw == null || raw.isBlank()) return "DEFAUT";
        return raw.trim().replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private void writePoint(FileWriter writer, Point p) throws IOException {
        writer.write("0\nPOINT\n8\nPOINTS\n");
        writer.write("10\n" + p.getX() + "\n20\n" + p.getY() + "\n30\n" + p.getZ() + "\n");
        
        // Texte d'altitude à côté du point
        writer.write("0\nTEXT\n8\nPOINTS_TEXT\n");
        writer.write("10\n" + (p.getX() + 0.5) + "\n20\n" + (p.getY() + 0.5) + "\n30\n" + p.getZ() + "\n");
        writer.write("40\n0.2\n1\n" + String.format(Locale.US, "%.4f", p.getZ()) + "\n");
    }

    private void writeLine(FileWriter writer, double x1, double y1, double z1, double x2, double y2, double z2, String layer, int color) throws IOException {
        writer.write("0\nLINE\n8\n" + layer + "\n62\n" + color + "\n");
        writer.write("10\n" + x1 + "\n20\n" + y1 + "\n30\n" + z1 + "\n");
        writer.write("11\n" + x2 + "\n21\n" + y2 + "\n31\n" + z2 + "\n");
    }
}
