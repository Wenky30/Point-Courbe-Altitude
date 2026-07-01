package org.elge.spaceup.service;

import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Point;

import java.io.FileWriter;
import java.io.IOException;
import java.util.List;
import java.util.Map;

public class ExportService {

    public void export(List<Point> points, 
                       List<ContourSegment> contours, 
                       Map<String, List<Point>> groupedLinks,
                       String filename) throws IOException {
        
        try (FileWriter writer = new FileWriter(filename)) {
            writer.write("0\nSECTION\n2\nENTITIES\n");

            // 1. Export des Points (Calque POINTS)
            for (Point p : points) {
                writePoint(writer, p);
            }

            // 2. Export des Courbes de Niveau (Calque CONTOURS)
            for (ContourSegment s : contours) {
                writeLine(writer, s.getX1(), s.getY1(), s.getZ(), s.getX2(), s.getY2(), s.getZ(), "CONTOURS", 1);
            }

            // 3. Export des Liaisons par Description (Calques dédiés)
            if (groupedLinks != null) {
                for (Map.Entry<String, List<Point>> entry : groupedLinks.entrySet()) {
                    String desc = entry.getKey();
                    List<Point> pts = entry.getValue();
                    for (int i = 0; i < pts.size() - 1; i++) {
                        Point p1 = pts.get(i);
                        Point p2 = pts.get(i + 1);
                        writeLine(writer, p1.getX(), p1.getY(), p1.getZ(), p2.getX(), p2.getY(), p2.getZ(), "OBJET_" + desc, 3);
                    }
                }
            }

            writer.write("0\nENDSEC\n0\nEOF\n");
        }
    }

    private void writePoint(FileWriter writer, Point p) throws IOException {
        writer.write("0\nPOINT\n8\nPOINTS\n");
        writer.write("10\n" + p.getX() + "\n20\n" + p.getY() + "\n30\n" + p.getZ() + "\n");
        
        // Texte d'altitude à côté du point
        writer.write("0\nTEXT\n8\nPOINTS_TEXT\n");
        writer.write("10\n" + (p.getX() + 0.5) + "\n20\n" + (p.getY() + 0.5) + "\n30\n" + p.getZ() + "\n");
        writer.write("40\n0.2\n1\n" + String.format("%.4f", p.getZ()) + "\n");
    }

    private void writeLine(FileWriter writer, double x1, double y1, double z1, double x2, double y2, double z2, String layer, int color) throws IOException {
        writer.write("0\nLINE\n8\n" + layer + "\n62\n" + color + "\n");
        writer.write("10\n" + x1 + "\n20\n" + y1 + "\n30\n" + z1 + "\n");
        writer.write("11\n" + x2 + "\n21\n" + y2 + "\n31\n" + z2 + "\n");
    }
}
