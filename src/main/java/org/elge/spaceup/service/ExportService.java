package org.elge.spaceup.service;

import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.DimensionAnnotation;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.TopoBlockType;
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
        export(points, contours, null, groupedLinks, Collections.emptySet(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), false, filename);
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
        export(points, contours, triangles, groupedLinks, closedLoops,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), includeTin, filename);
    }

    /**
     * Full CAD DXF R12 export including points, contours (+ Z elevation annotations), optional TIN,
     * coded feature links, breaklines, axes with PK stationing, and parcels with verified areas.
     */
    public void export(List<Point> points,
                       List<ContourSegment> contours,
                       List<Triangle> triangles,
                       Map<String, List<Point>> groupedLinks,
                       Set<String> closedLoops,
                       List<List<Point>> breaklines,
                       List<AlignmentAxis> axes,
                       List<Parcel> parcels,
                       boolean includeTin,
                       String filename) throws IOException {
        export(points, contours, triangles, groupedLinks, closedLoops, breaklines, axes, parcels,
                Collections.emptyList(), includeTin, filename);
    }

    /**
     * Full CAD DXF R12 export including points, blocks (INSERT), cotations, continuous POLYLINE contours (+ Z annotations),
     * optional TIN, coded feature links, breaklines, axes with PK stationing, and parcels.
     */
    public void export(List<Point> points,
                       List<ContourSegment> contours,
                       List<Triangle> triangles,
                       Map<String, List<Point>> groupedLinks,
                       Set<String> closedLoops,
                       List<List<Point>> breaklines,
                       List<AlignmentAxis> axes,
                       List<Parcel> parcels,
                       List<DimensionAnnotation> dimensions,
                       boolean includeTin,
                       String filename) throws IOException {
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("Aucun point à exporter en DXF.");
        }

        Set<String> safeClosedLoops = closedLoops != null ? closedLoops : Collections.emptySet();
        List<List<Point>> safeBreaklines = breaklines != null ? breaklines : Collections.emptyList();
        List<AlignmentAxis> safeAxes = axes != null ? axes : Collections.emptyList();
        List<Parcel> safeParcels = parcels != null ? parcels : Collections.emptyList();
        List<DimensionAnnotation> safeDimensions = dimensions != null ? dimensions : Collections.emptyList();

        Set<String> objectLayers = new LinkedHashSet<>();
        if (groupedLinks != null) {
            for (String key : groupedLinks.keySet()) {
                objectLayers.add("OBJET_" + sanitizeLayerName(key));
            }
        }
        if (!safeBreaklines.isEmpty()) objectLayers.add("RUPTURES");
        if (!safeAxes.isEmpty()) {
            objectLayers.add("AXES");
            objectLayers.add("AXES_PK");
        }
        if (!safeParcels.isEmpty()) {
            objectLayers.add("PARCELLES");
            objectLayers.add("PARCELLES_TEXT");
        }
        boolean hasBlocks = points.stream().anyMatch(p -> TopoBlockType.fromDescription(p.getDescription()) != TopoBlockType.NONE);
        if (hasBlocks) objectLayers.add("BLOCS");
        if (!safeDimensions.isEmpty()) objectLayers.add("COTATIONS");

        try (FileWriter writer = new FileWriter(filename, StandardCharsets.UTF_8)) {
            writeHeader(writer);
            writeLayerTable(writer, objectLayers, includeTin && triangles != null && !triangles.isEmpty());
            writeBlocksSection(writer);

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

            // 2. Export des Points (Calques POINTS, POINTS_TEXT & INSERT BLOCS)
            for (Point p : points) {
                writePoint(writer, p);
                TopoBlockType blk = TopoBlockType.fromDescription(p.getDescription());
                if (blk != TopoBlockType.NONE) {
                    writeInsert(writer, blk.getDxfBlockName(), p.getX(), p.getY(), p.getZ(), "BLOCS");
                }
            }

            // 3. Export des Courbes de Niveau (POLYLINE continues + étiquettes Z)
            if (contours != null && !contours.isEmpty()) {
                exportContoursAsPolylines(writer, contours);
            }

            // 4. Export des Liaisons par Description (avec fermeture des boucles)
            if (groupedLinks != null) {
                for (Map.Entry<String, List<Point>> entry : groupedLinks.entrySet()) {
                    String rawDesc = entry.getKey();
                    String layer = "OBJET_" + sanitizeLayerName(rawDesc);
                    List<Point> pts = entry.getValue();
                    if (pts == null || pts.size() < 2) continue;
                    writePolylineSegments(writer, pts, safeClosedLoops.contains(rawDesc) && pts.size() > 2, layer, 3);
                }
            }

            // 5. Export des Lignes de Rupture
            for (List<Point> line : safeBreaklines) {
                writePolylineSegments(writer, line, false, "RUPTURES", 1);
            }

            // 6. Export des Axes & Chaînage PK
            for (AlignmentAxis axis : safeAxes) {
                if (axis == null || axis.getVertices().size() < 2) continue;
                writePolylineSegments(writer, axis.getVertices(), false, "AXES", 6);
                for (ProfileService.ChainageMark mark : ProfileService.computeChainage(axis)) {
                    writeText(writer, mark.x(), mark.y(), 0.0, axis.getName() + " PK " + mark.pkLabel(), 0.35, "AXES_PK", 6);
                }
            }

            // 7. Export des Parcelles & Annotations Surface / Périmètre
            for (Parcel parcel : safeParcels) {
                if (parcel == null || parcel.getVertices().size() < 3) continue;
                writePolylineSegments(writer, parcel.getVertices(), true, "PARCELLES", 2);
                TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
                double[] centroid = parcel.getCentroid2D();
                String label = String.format(Locale.US, "%s | S=%.2fm2 | P=%.2fm",
                        parcel.getName(), pm.area2DM2(), pm.perimeter2DM());
                writeText(writer, centroid[0], centroid[1], 0.0, label, 0.4, "PARCELLES_TEXT", 2);
            }

            // 8. Export des Cotations CAO (Calque COTATIONS)
            for (DimensionAnnotation dim : safeDimensions) {
                if (dim == null) continue;
                writeLine(writer, dim.getX1(), dim.getY1(), dim.getZ1(), dim.getX2(), dim.getY2(), dim.getZ2(), "COTATIONS", 1);
                double len = dim.getDistance2D();
                if (len > 1e-6) {
                    double nx = -(dim.getY2() - dim.getY1()) / len * 0.35;
                    double ny = (dim.getX2() - dim.getX1()) / len * 0.35;
                    writeLine(writer, dim.getX1() - nx, dim.getY1() - ny, dim.getZ1(),
                            dim.getX1() + nx, dim.getY1() + ny, dim.getZ1(), "COTATIONS", 1);
                    writeLine(writer, dim.getX2() - nx, dim.getY2() - ny, dim.getZ2(),
                            dim.getX2() + nx, dim.getY2() + ny, dim.getZ2(), "COTATIONS", 1);
                }
                double mx = (dim.getX1() + dim.getX2()) / 2.0;
                double my = (dim.getY1() + dim.getY2()) / 2.0;
                double mz = (dim.getZ1() + dim.getZ2()) / 2.0;
                writeText(writer, mx, my, mz, dim.getFormattedText(), 0.35, "COTATIONS", 1);
            }

            writer.write("0\nENDSEC\n0\nEOF\n");
        }
    }

    private void writePolylineSegments(FileWriter writer, List<Point> pts, boolean closed, String layer, int color) throws IOException {
        if (pts == null || pts.size() < 2) return;
        for (int i = 0; i < pts.size() - 1; i++) {
            Point p1 = pts.get(i);
            Point p2 = pts.get(i + 1);
            writeLine(writer, p1.getX(), p1.getY(), p1.getZ(), p2.getX(), p2.getY(), p2.getZ(), layer, color);
        }
        if (closed && pts.size() > 2) {
            Point last = pts.get(pts.size() - 1);
            Point first = pts.get(0);
            writeLine(writer, last.getX(), last.getY(), last.getZ(), first.getX(), first.getY(), first.getZ(), layer, color);
        }
    }

    private void writeHeader(FileWriter writer) throws IOException {
        writer.write("0\nSECTION\n2\nHEADER\n");
        writer.write("9\n$ACADVER\n1\nAC1009\n");
        writer.write("9\n$INSUNITS\n70\n6\n");
        writer.write("0\nENDSEC\n");
    }

    private void writeLayerTable(FileWriter writer, Set<String> objectLayers, boolean hasTin) throws IOException {
        int layerCount = 5 + (hasTin ? 1 : 0) + objectLayers.size();
        writer.write("0\nSECTION\n2\nTABLES\n");
        writer.write("0\nTABLE\n2\nLAYER\n70\n" + layerCount + "\n");
        writeLayerDef(writer, "POINTS", 7);
        writeLayerDef(writer, "POINTS_TEXT", 7);
        writeLayerDef(writer, "CONTOURS_MAITRESSES", 30);
        writeLayerDef(writer, "CONTOURS_SECONDAIRES", 5);
        writeLayerDef(writer, "CONTOURS_TEXT", 30);
        if (hasTin) {
            writeLayerDef(writer, "TIN", 8);
        }
        for (String layer : objectLayers) {
            writeLayerDef(writer, layer, 3);
        }
        writer.write("0\nENDTAB\n0\nENDSEC\n");
    }

    private void writeText(FileWriter writer, double x, double y, double z, String text, double height, String layer, int color) throws IOException {
        writer.write("0\nTEXT\n8\n" + layer + "\n62\n" + color + "\n");
        writer.write("10\n" + x + "\n20\n" + y + "\n30\n" + z + "\n");
        writer.write("40\n" + height + "\n1\n" + text + "\n");
    }

    private void writeInsert(FileWriter writer, String blockName, double x, double y, double z, String layer) throws IOException {
        writer.write("0\nINSERT\n8\n" + layer + "\n2\n" + blockName + "\n");
        writer.write("10\n" + x + "\n20\n" + y + "\n30\n" + z + "\n");
    }

    private void writeBlocksSection(FileWriter writer) throws IOException {
        writer.write("0\nSECTION\n2\nBLOCKS\n");
        writeSimpleSquareBlock(writer, TopoBlockType.BORNE.getDxfBlockName(), 0.35, 1);
        writeSimpleCircleBlock(writer, TopoBlockType.REGARD.getDxfBlockName(), 0.35, 5);
        writeSimpleCircleBlock(writer, TopoBlockType.POTEAU.getDxfBlockName(), 0.25, 6);
        writeSimpleCircleBlock(writer, TopoBlockType.ARBRE.getDxfBlockName(), 0.70, 3);
        writeSimpleSquareBlock(writer, TopoBlockType.REPERE.getDxfBlockName(), 0.30, 30);
        writer.write("0\nENDSEC\n");
    }

    private void writeSimpleSquareBlock(FileWriter writer, String name, double r, int color) throws IOException {
        writer.write("0\nBLOCK\n8\n0\n2\n" + name + "\n70\n0\n10\n0.0\n20\n0.0\n30\n0.0\n");
        writeLine(writer, -r, -r, 0, r, -r, 0, "0", color);
        writeLine(writer, r, -r, 0, r, r, 0, "0", color);
        writeLine(writer, r, r, 0, -r, r, 0, "0", color);
        writeLine(writer, -r, r, 0, -r, -r, 0, "0", color);
        writer.write("0\nENDBLK\n");
    }

    private void writeSimpleCircleBlock(FileWriter writer, String name, double r, int color) throws IOException {
        writer.write("0\nBLOCK\n8\n0\n2\n" + name + "\n70\n0\n10\n0.0\n20\n0.0\n30\n0.0\n");
        writer.write("0\nCIRCLE\n8\n0\n62\n" + color + "\n10\n0.0\n20\n0.0\n30\n0.0\n40\n" + r + "\n");
        writeLine(writer, -r, 0, 0, r, 0, 0, "0", color);
        writeLine(writer, 0, -r, 0, 0, r, 0, "0", color);
        writer.write("0\nENDBLK\n");
    }

    private void exportContoursAsPolylines(FileWriter writer, List<ContourSegment> contours) throws IOException {
        java.util.Map<String, List<ContourSegment>> buckets = new java.util.LinkedHashMap<>();
        for (ContourSegment s : contours) {
            if (s == null) continue;
            long qz = Math.round(s.getZ() * 10000.0);
            String bucketKey = (s.isMajor() ? "M_" : "m_") + qz;
            buckets.computeIfAbsent(bucketKey, k -> new java.util.ArrayList<>()).add(s);
        }

        java.util.Map<Double, double[]> lastLabel = new java.util.HashMap<>();
        for (List<ContourSegment> segs : buckets.values()) {
            boolean major = segs.get(0).isMajor();
            double z = segs.get(0).getZ();
            String layer = major ? "CONTOURS_MAITRESSES" : "CONTOURS_SECONDAIRES";
            int color = major ? 30 : 5;

            List<List<double[]>> chains = chainSegments(segs);
            for (List<double[]> chain : chains) {
                if (chain.size() < 2) continue;
                double[] first = chain.get(0);
                double[] last = chain.get(chain.size() - 1);
                boolean closed = chain.size() >= 4 && Math.hypot(first[0] - last[0], first[1] - last[1]) < 1e-3;
                int limit = closed ? chain.size() - 1 : chain.size();

                int flag = closed ? 9 : 8; // 8 = 3D polyline, 1 = closed
                writer.write("0\nPOLYLINE\n8\n" + layer + "\n62\n" + color + "\n66\n1\n70\n" + flag + "\n");
                writer.write("10\n0.0\n20\n0.0\n30\n" + z + "\n");
                for (int i = 0; i < limit; i++) {
                    double[] pt = chain.get(i);
                    writer.write("0\nVERTEX\n8\n" + layer + "\n70\n32\n");
                    writer.write("10\n" + pt[0] + "\n20\n" + pt[1] + "\n30\n" + z + "\n");
                }
                writer.write("0\nSEQEND\n");

                if (major && chain.size() >= 2) {
                    int mid = chain.size() / 2;
                    double mx = chain.get(mid)[0];
                    double my = chain.get(mid)[1];
                    double[] prev = lastLabel.get(z);
                    if (prev == null || Math.hypot(mx - prev[0], my - prev[1]) > 25.0) {
                        writeText(writer, mx, my, z, String.format(Locale.US, "%.2f", z), 0.35, "CONTOURS_TEXT", 30);
                        lastLabel.put(z, new double[]{mx, my});
                    }
                }
            }
        }
    }

    private List<List<double[]>> chainSegments(List<ContourSegment> segs) {
        boolean[] used = new boolean[segs.size()];
        java.util.Map<String, List<Integer>> byEndpoint = new java.util.HashMap<>();
        for (int i = 0; i < segs.size(); i++) {
            ContourSegment s = segs.get(i);
            byEndpoint.computeIfAbsent(ptKey(s.getX1(), s.getY1()), k -> new java.util.ArrayList<>()).add(i);
            byEndpoint.computeIfAbsent(ptKey(s.getX2(), s.getY2()), k -> new java.util.ArrayList<>()).add(i);
        }

        List<List<double[]>> chains = new java.util.ArrayList<>();
        for (int i = 0; i < segs.size(); i++) {
            if (used[i]) continue;
            used[i] = true;
            ContourSegment seed = segs.get(i);
            java.util.LinkedList<double[]> deque = new java.util.LinkedList<>();
            deque.add(new double[]{seed.getX1(), seed.getY1()});
            deque.add(new double[]{seed.getX2(), seed.getY2()});

            // Extend forward from tail
            boolean extended;
            do {
                extended = false;
                double[] tail = deque.getLast();
                List<Integer> cands = byEndpoint.getOrDefault(ptKey(tail[0], tail[1]), Collections.emptyList());
                for (int idx : cands) {
                    if (used[idx]) continue;
                    ContourSegment c = segs.get(idx);
                    if (Math.hypot(c.getX1() - tail[0], c.getY1() - tail[1]) < 1e-3) {
                        used[idx] = true;
                        deque.addLast(new double[]{c.getX2(), c.getY2()});
                        extended = true;
                        break;
                    } else if (Math.hypot(c.getX2() - tail[0], c.getY2() - tail[1]) < 1e-3) {
                        used[idx] = true;
                        deque.addLast(new double[]{c.getX1(), c.getY1()});
                        extended = true;
                        break;
                    }
                }
            } while (extended);

            // Extend backward from head
            do {
                extended = false;
                double[] head = deque.getFirst();
                List<Integer> cands = byEndpoint.getOrDefault(ptKey(head[0], head[1]), Collections.emptyList());
                for (int idx : cands) {
                    if (used[idx]) continue;
                    ContourSegment c = segs.get(idx);
                    if (Math.hypot(c.getX2() - head[0], c.getY2() - head[1]) < 1e-3) {
                        used[idx] = true;
                        deque.addFirst(new double[]{c.getX1(), c.getY1()});
                        extended = true;
                        break;
                    } else if (Math.hypot(c.getX1() - head[0], c.getY1() - head[1]) < 1e-3) {
                        used[idx] = true;
                        deque.addFirst(new double[]{c.getX2(), c.getY2()});
                        extended = true;
                        break;
                    }
                }
            } while (extended);

            chains.add(new java.util.ArrayList<>(deque));
        }
        return chains;
    }

    private static String ptKey(double x, double y) {
        return String.format(Locale.US, "%.3f,%.3f", x, y);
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
