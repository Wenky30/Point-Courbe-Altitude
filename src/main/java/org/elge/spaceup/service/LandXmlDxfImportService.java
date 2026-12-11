package org.elge.spaceup.service;

import org.elge.spaceup.model.Point;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CAD/BIM Interoperability importer for LandXML (.xml) and AutoCAD DXF (.dxf) topographic files.
 * Extracts 3D survey points and breakline polylines cleanly without external dependencies.
 */
public class LandXmlDxfImportService {

    public record ImportResult(
            List<Point> points,
            List<List<Point>> breaklines,
            int ignoredCount
    ) {}

    public ImportResult importFile(String filePath) throws Exception {
        if (filePath == null || filePath.isBlank()) {
            throw new IllegalArgumentException("Chemin de fichier invalide.");
        }
        String lower = filePath.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xml")) {
            return importLandXml(filePath);
        } else if (lower.endsWith(".dxf")) {
            return importDxf(filePath);
        }
        throw new IllegalArgumentException("Format non supporté pour l'import CAO/LandXML : " + filePath);
    }

    /**
     * Imports LandXML 1.x <Pnts>/<P> (Northing Easting Elevation = Y X Z) and optional <Breaklines>.
     */
    public ImportResult importLandXml(String filePath) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document doc = dbf.newDocumentBuilder().parse(new File(filePath));
        doc.getDocumentElement().normalize();

        List<Point> points = new ArrayList<>();
        Map<String, Point> byId = new LinkedHashMap<>();
        int ignored = 0;

        // 1. Parse Surface/CgPoints <P> elements (Northing=Y, Easting=X, Z=Elevation)
        NodeList pNodes = doc.getElementsByTagName("P");
        int seq = 1;
        for (int i = 0; i < pNodes.getLength(); i++) {
            Node n = pNodes.item(i);
            if (!(n instanceof Element el)) continue;
            String id = el.getAttribute("id");
            if (id == null || id.isBlank()) id = "LXML_" + (seq++);
            String desc = el.getAttribute("desc");
            if (desc == null || desc.isBlank()) desc = "LANDXML";
            String[] tokens = el.getTextContent().trim().split("\\s+");
            if (tokens.length >= 3) {
                try {
                    double northingY = Double.parseDouble(tokens[0].replace(",", "."));
                    double eastingX = Double.parseDouble(tokens[1].replace(",", "."));
                    double elevZ = Double.parseDouble(tokens[2].replace(",", "."));
                    if (Double.isFinite(eastingX) && Double.isFinite(northingY) && Double.isFinite(elevZ)) {
                        Point pt = new Point(id, eastingX, northingY, elevZ, desc);
                        if (!byId.containsKey(id)) {
                            points.add(pt);
                            byId.put(id, pt);
                        }
                    } else {
                        ignored++;
                    }
                } catch (NumberFormatException ex) {
                    ignored++;
                }
            }
        }

        // Also parse <CgPoint> elements if present
        NodeList cgNodes = doc.getElementsByTagName("CgPoint");
        for (int i = 0; i < cgNodes.getLength(); i++) {
            Node n = cgNodes.item(i);
            if (!(n instanceof Element el)) continue;
            String id = el.getAttribute("name");
            if (id == null || id.isBlank()) id = "CG_" + (seq++);
            String desc = el.getAttribute("desc");
            if (desc == null || desc.isBlank()) desc = el.getAttribute("code");
            if (desc == null || desc.isBlank()) desc = "CGPOINT";
            String[] tokens = el.getTextContent().trim().split("\\s+");
            if (tokens.length >= 3) {
                try {
                    double northingY = Double.parseDouble(tokens[0].replace(",", "."));
                    double eastingX = Double.parseDouble(tokens[1].replace(",", "."));
                    double elevZ = Double.parseDouble(tokens[2].replace(",", "."));
                    if (Double.isFinite(eastingX) && Double.isFinite(northingY) && Double.isFinite(elevZ)) {
                        Point pt = new Point(id, eastingX, northingY, elevZ, desc);
                        if (!byId.containsKey(id)) {
                            points.add(pt);
                            byId.put(id, pt);
                        }
                    }
                } catch (NumberFormatException ex) {
                    ignored++;
                }
            }
        }

        // 2. Parse <Breakline> <PntList3D> (Northing Easting Elev triples)
        List<List<Point>> breaklines = new ArrayList<>();
        NodeList brNodes = doc.getElementsByTagName("Breakline");
        int bIdx = 1;
        for (int i = 0; i < brNodes.getLength(); i++) {
            Node n = brNodes.item(i);
            if (!(n instanceof Element el)) continue;
            NodeList list3D = el.getElementsByTagName("PntList3D");
            if (list3D.getLength() == 0) continue;
            String[] coords = list3D.item(0).getTextContent().trim().split("\\s+");
            List<Point> poly = new ArrayList<>();
            for (int c = 0; c + 2 < coords.length; c += 3) {
                try {
                    double y = Double.parseDouble(coords[c].replace(",", "."));
                    double x = Double.parseDouble(coords[c + 1].replace(",", "."));
                    double z = Double.parseDouble(coords[c + 2].replace(",", "."));
                    if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                        poly.add(new Point("BL" + bIdx + "_" + (poly.size() + 1), x, y, z, "RUPTURE"));
                    }
                } catch (NumberFormatException ignoredEx) {}
            }
            if (poly.size() >= 2) {
                breaklines.add(poly);
                bIdx++;
            }
        }

        return new ImportResult(points, breaklines, ignored);
    }

    /**
     * Imports ASCII DXF POINT and 3D POLYLINE/LWPOLYLINE entities into survey points and breaklines.
     */
    public ImportResult importDxf(String filePath) throws IOException {
        List<String> lines = Files.readAllLines(Path.of(filePath), StandardCharsets.UTF_8);
        List<Point> points = new ArrayList<>();
        List<List<Point>> polylines = new ArrayList<>();
        int ignored = 0;

        boolean inEntities = false;
        String currentEntity = "";
        String currentLayer = "DXF";
        Double cx = null, cy = null, cz = null, defaultElev = 0.0;
        List<Point> activePoly = null;
        int ptSeq = 1;

        for (int i = 0; i + 1 < lines.size(); i += 2) {
            String codeStr = lines.get(i).trim();
            String val = lines.get(i + 1).trim();
            int code;
            try {
                code = Integer.parseInt(codeStr);
            } catch (NumberFormatException ex) {
                continue;
            }

            if (code == 2 && "SECTION".equalsIgnoreCase(currentEntity)) {
                inEntities = "ENTITIES".equalsIgnoreCase(val);
                currentEntity = "";
                continue;
            }

            if (!inEntities) {
                if (code == 0) currentEntity = val;
                continue;
            }

            if (code == 0) {
                // Flush previous POINT or LWPOLYLINE/VERTEX
                if ("POINT".equalsIgnoreCase(currentEntity) && cx != null && cy != null) {
                    double zVal = cz != null ? cz : 0.0;
                    if (Double.isFinite(cx) && Double.isFinite(cy) && Double.isFinite(zVal)) {
                        points.add(new Point("DXF_" + (ptSeq++), cx, cy, zVal, currentLayer));
                    } else {
                        ignored++;
                    }
                } else if ("VERTEX".equalsIgnoreCase(currentEntity) && activePoly != null && cx != null && cy != null) {
                    double zVal = cz != null ? cz : defaultElev;
                    Point vp = new Point("V_" + (ptSeq++), cx, cy, zVal, currentLayer);
                    activePoly.add(vp);
                } else if ("SEQEND".equalsIgnoreCase(currentEntity) && activePoly != null) {
                    if (activePoly.size() >= 2) {
                        polylines.add(activePoly);
                    }
                    activePoly = null;
                }

                cx = null; cy = null; cz = null;
                currentEntity = val;
                if ("POLYLINE".equalsIgnoreCase(val) || "LWPOLYLINE".equalsIgnoreCase(val)) {
                    activePoly = new ArrayList<>();
                    defaultElev = 0.0;
                }
                continue;
            }

            if (code == 8) {
                currentLayer = val.isEmpty() ? "DXF" : val;
            } else if (code == 10) {
                if ("LWPOLYLINE".equalsIgnoreCase(currentEntity) && cx != null && cy != null && activePoly != null) {
                    activePoly.add(new Point("V_" + (ptSeq++), cx, cy, defaultElev, currentLayer));
                }
                cx = parseDxfDouble(val);
            } else if (code == 20) {
                cy = parseDxfDouble(val);
            } else if (code == 30) {
                cz = parseDxfDouble(val);
                if ("POLYLINE".equalsIgnoreCase(currentEntity) && cz != null) defaultElev = cz;
            } else if (code == 38 && "LWPOLYLINE".equalsIgnoreCase(currentEntity)) {
                Double eVal = parseDxfDouble(val);
                if (eVal != null) defaultElev = eVal;
            }

            if ("LWPOLYLINE".equalsIgnoreCase(currentEntity) && code == 20 && cx != null && cy != null && activePoly != null) {
                activePoly.add(new Point("V_" + (ptSeq++), cx, cy, defaultElev, currentLayer));
                cx = null;
                cy = null;
            }
        }

        if ("POINT".equalsIgnoreCase(currentEntity) && cx != null && cy != null) {
            points.add(new Point("DXF_" + (ptSeq++), cx, cy, cz != null ? cz : 0.0, currentLayer));
        }
        if (activePoly != null && activePoly.size() >= 2) {
            polylines.add(activePoly);
        }

        // Split out breaklines from layers named RUPTURE* vs general polylines, and ensure points include polyline vertices if no standalone points
        List<List<Point>> breaklines = new ArrayList<>();
        for (List<Point> poly : polylines) {
            String layer = poly.get(0).getDescription();
            if (layer != null && layer.toUpperCase(Locale.ROOT).contains("RUPT")) {
                breaklines.add(poly);
            }
            if (points.isEmpty()) {
                points.addAll(poly);
            }
        }

        return new ImportResult(points, breaklines, ignored);
    }

    private static Double parseDxfDouble(String raw) {
        try {
            double d = Double.parseDouble(raw.replace(",", "."));
            return Double.isFinite(d) ? d : null;
        } catch (Exception ex) {
            return null;
        }
    }
}
