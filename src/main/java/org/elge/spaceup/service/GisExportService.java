package org.elge.spaceup.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;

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
 * GIS exporter producing RFC 7946 GeoJSON and OGC KML 2.2 files in WGS84 coordinates,
 * transforming local survey coordinates using project origin (lat, lon) and north rotation.
 */
public class GisExportService {

    private static final double METERS_PER_DEGREE_LAT = 111320.0;
    private final ObjectMapper jsonMapper;

    public GisExportService() {
        this.jsonMapper = new ObjectMapper();
        this.jsonMapper.enable(SerializationFeature.INDENT_OUTPUT);
    }

    public record GeoCoord(double lon, double lat, double z) {}

    public void exportGeoJson(
            List<Point> points,
            List<ContourSegment> contours,
            List<List<Point>> breaklines,
            List<AlignmentAxis> axes,
            List<Parcel> parcels,
            double originLat,
            double originLon,
            double northRotationDeg,
            String filePath) throws IOException {
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("Aucun point à exporter en GeoJSON.");
        }

        double[] originOffset = computeReferenceOffset(points);
        List<Map<String, Object>> features = new ArrayList<>();

        for (Point p : points) {
            GeoCoord gc = toWgs84(p.getX(), p.getY(), p.getZ(), originOffset[0], originOffset[1], originLat, originLon, northRotationDeg);
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("layer", "POINTS");
            props.put("id", p.getId());
            props.put("description", p.getDescription());
            props.put("z", p.getZ());
            props.put("localX", p.getX());
            props.put("localY", p.getY());
            features.add(feature("Point", List.of(gc.lon(), gc.lat(), gc.z()), props));
        }

        if (contours != null) {
            for (ContourSegment s : contours) {
                GeoCoord g1 = toWgs84(s.getX1(), s.getY1(), s.getZ(), originOffset[0], originOffset[1], originLat, originLon, northRotationDeg);
                GeoCoord g2 = toWgs84(s.getX2(), s.getY2(), s.getZ(), originOffset[0], originOffset[1], originLat, originLon, northRotationDeg);
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("layer", s.isMajor() ? "CONTOURS_MAITRESSES" : "CONTOURS_SECONDAIRES");
                props.put("z", s.getZ());
                props.put("major", s.isMajor());
                features.add(feature("LineString", List.of(
                        List.of(g1.lon(), g1.lat(), g1.z()),
                        List.of(g2.lon(), g2.lat(), g2.z())
                ), props));
            }
        }

        if (breaklines != null) {
            int idx = 1;
            for (List<Point> line : breaklines) {
                if (line == null || line.size() < 2) continue;
                List<List<Double>> coords = toCoordArray(line, originOffset, originLat, originLon, northRotationDeg);
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("layer", "RUPTURES");
                props.put("name", "Rupture " + (idx++));
                features.add(feature("LineString", coords, props));
            }
        }

        if (axes != null) {
            for (AlignmentAxis axis : axes) {
                if (axis == null || axis.getVertices().size() < 2) continue;
                List<List<Double>> coords = toCoordArray(axis.getVertices(), originOffset, originLat, originLon, northRotationDeg);
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("layer", "AXES");
                props.put("name", axis.getName());
                props.put("length2D_m", axis.getTotalLength2D());
                features.add(feature("LineString", coords, props));
            }
        }

        if (parcels != null) {
            for (Parcel parcel : parcels) {
                if (parcel == null || parcel.getVertices().size() < 3) continue;
                List<Point> ring = new ArrayList<>(parcel.getVertices());
                ring.add(ring.get(0));
                List<List<Double>> coords = toCoordArray(ring, originOffset, originLat, originLon, northRotationDeg);
                TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("layer", "PARCELLES");
                props.put("name", parcel.getName());
                props.put("area2D_m2", pm.area2DM2());
                props.put("perimeter2D_m", pm.perimeter2DM());
                features.add(feature("Polygon", List.of(coords), props));
            }
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("type", "FeatureCollection");
        root.put("features", features);
        jsonMapper.writeValue(new File(filePath), root);
    }

    public void exportKml(
            List<Point> points,
            List<ContourSegment> contours,
            List<List<Point>> breaklines,
            List<AlignmentAxis> axes,
            List<Parcel> parcels,
            double originLat,
            double originLon,
            double northRotationDeg,
            String projectTitle,
            String filePath) throws IOException {
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("Aucun point à exporter en KML.");
        }

        double[] originOffset = computeReferenceOffset(points);
        StringBuilder kml = new StringBuilder(16384);
        kml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        kml.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n");
        kml.append("<Document>\n");
        kml.append("  <name>").append(escapeXml(projectTitle != null ? projectTitle : "Plan Topographique")).append("</name>\n");

        // Styles
        kml.append("  <Style id=\"ptStyle\"><IconStyle><scale>0.6</scale></IconStyle></Style>\n");
        kml.append("  <Style id=\"majorContour\"><LineStyle><color>ff0054d3</color><width>2.2</width></LineStyle></Style>\n");
        kml.append("  <Style id=\"minorContour\"><LineStyle><color>ffdb9834</color><width>1.2</width></LineStyle></Style>\n");
        kml.append("  <Style id=\"breakStyle\"><LineStyle><color>ff1673f9</color><width>2.5</width></LineStyle></Style>\n");
        kml.append("  <Style id=\"axisStyle\"><LineStyle><color>ffed3a7c</color><width>3.0</width></LineStyle></Style>\n");
        kml.append("  <Style id=\"parcelStyle\"><LineStyle><color>ff699605</color><width>2.0</width></LineStyle><PolyStyle><color>4081b910</color></PolyStyle></Style>\n");

        // Points folder
        kml.append("  <Folder><name>Points Topographiques</name>\n");
        for (Point p : points) {
            GeoCoord gc = toWgs84(p.getX(), p.getY(), p.getZ(), originOffset[0], originOffset[1], originLat, originLon, northRotationDeg);
            kml.append("    <Placemark><name>").append(escapeXml(p.getId())).append("</name>");
            kml.append("<description>").append(escapeXml(String.format(Locale.US, "Z=%.3fm | %s", p.getZ(), p.getDescription() != null ? p.getDescription() : ""))).append("</description>");
            kml.append("<styleUrl>#ptStyle</styleUrl><Point><coordinates>")
                    .append(formatCoordTuple(gc))
                    .append("</coordinates></Point></Placemark>\n");
        }
        kml.append("  </Folder>\n");

        // Contours folder
        if (contours != null && !contours.isEmpty()) {
            kml.append("  <Folder><name>Courbes de Niveau</name>\n");
            for (ContourSegment s : contours) {
                GeoCoord g1 = toWgs84(s.getX1(), s.getY1(), s.getZ(), originOffset[0], originOffset[1], originLat, originLon, northRotationDeg);
                GeoCoord g2 = toWgs84(s.getX2(), s.getY2(), s.getZ(), originOffset[0], originOffset[1], originLat, originLon, northRotationDeg);
                kml.append("    <Placemark><name>").append(String.format(Locale.US, "%.2fm", s.getZ())).append("</name>");
                kml.append("<styleUrl>").append(s.isMajor() ? "#majorContour" : "#minorContour").append("</styleUrl>");
                kml.append("<LineString><tessellate>1</tessellate><coordinates>")
                        .append(formatCoordTuple(g1)).append(" ").append(formatCoordTuple(g2))
                        .append("</coordinates></LineString></Placemark>\n");
            }
            kml.append("  </Folder>\n");
        }

        // Breaklines
        if (breaklines != null && !breaklines.isEmpty()) {
            kml.append("  <Folder><name>Lignes de Rupture</name>\n");
            int idx = 1;
            for (List<Point> line : breaklines) {
                if (line == null || line.size() < 2) continue;
                kml.append("    <Placemark><name>Rupture ").append(idx++).append("</name><styleUrl>#breakStyle</styleUrl><LineString><tessellate>1</tessellate><coordinates>");
                appendKmlLineCoords(kml, line, originOffset, originLat, originLon, northRotationDeg);
                kml.append("</coordinates></LineString></Placemark>\n");
            }
            kml.append("  </Folder>\n");
        }

        // Axes
        if (axes != null && !axes.isEmpty()) {
            kml.append("  <Folder><name>Axes</name>\n");
            for (AlignmentAxis axis : axes) {
                if (axis == null || axis.getVertices().size() < 2) continue;
                kml.append("    <Placemark><name>").append(escapeXml(axis.getName())).append("</name><styleUrl>#axisStyle</styleUrl><LineString><tessellate>1</tessellate><coordinates>");
                appendKmlLineCoords(kml, axis.getVertices(), originOffset, originLat, originLon, northRotationDeg);
                kml.append("</coordinates></LineString></Placemark>\n");
            }
            kml.append("  </Folder>\n");
        }

        // Parcels
        if (parcels != null && !parcels.isEmpty()) {
            kml.append("  <Folder><name>Parcelles</name>\n");
            for (Parcel parcel : parcels) {
                if (parcel == null || parcel.getVertices().size() < 3) continue;
                TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
                List<Point> ring = new ArrayList<>(parcel.getVertices());
                ring.add(ring.get(0));
                kml.append("    <Placemark><name>").append(escapeXml(parcel.getName())).append("</name>");
                kml.append("<description>").append(String.format(Locale.US, "Surface=%.2f m2 | Perimetre=%.2f m", pm.area2DM2(), pm.perimeter2DM())).append("</description>");
                kml.append("<styleUrl>#parcelStyle</styleUrl><Polygon><tessellate>1</tessellate><outerBoundaryIs><LinearRing><coordinates>");
                appendKmlLineCoords(kml, ring, originOffset, originLat, originLon, northRotationDeg);
                kml.append("</coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark>\n");
            }
            kml.append("  </Folder>\n");
        }

        kml.append("</Document>\n</kml>\n");
        Files.writeString(Path.of(filePath), kml.toString(), StandardCharsets.UTF_8);
    }

    public static GeoCoord toWgs84(
            double x, double y, double z,
            double refX, double refY,
            double originLat, double originLon, double northRotationDeg) {
        double lx = x - refX;
        double ly = y - refY;
        double rad = Math.toRadians(northRotationDeg);
        double rx = lx * Math.cos(rad) - ly * Math.sin(rad);
        double ry = lx * Math.sin(rad) + ly * Math.cos(rad);

        double lat = originLat + (ry / METERS_PER_DEGREE_LAT);
        double lonScale = METERS_PER_DEGREE_LAT * Math.max(1e-6, Math.cos(Math.toRadians(originLat)));
        double lon = originLon + (rx / lonScale);
        return new GeoCoord(lon, lat, z);
    }

    private static double[] computeReferenceOffset(List<Point> points) {
        double minX = points.stream().mapToDouble(Point::getX).min().orElse(0.0);
        double minY = points.stream().mapToDouble(Point::getY).min().orElse(0.0);
        // When coordinates appear to be large projected meters (e.g. UTM/Lambert), anchor minX/minY to originLat/Lon
        double refX = Math.abs(minX) > 10000.0 ? minX : 0.0;
        double refY = Math.abs(minY) > 10000.0 ? minY : 0.0;
        return new double[]{refX, refY};
    }

    private List<List<Double>> toCoordArray(List<Point> pts, double[] offset, double oLat, double oLon, double rot) {
        List<List<Double>> coords = new ArrayList<>(pts.size());
        for (Point p : pts) {
            GeoCoord gc = toWgs84(p.getX(), p.getY(), p.getZ(), offset[0], offset[1], oLat, oLon, rot);
            coords.add(List.of(gc.lon(), gc.lat(), gc.z()));
        }
        return coords;
    }

    private void appendKmlLineCoords(StringBuilder sb, List<Point> pts, double[] offset, double oLat, double oLon, double rot) {
        for (int i = 0; i < pts.size(); i++) {
            Point p = pts.get(i);
            GeoCoord gc = toWgs84(p.getX(), p.getY(), p.getZ(), offset[0], offset[1], oLat, oLon, rot);
            if (i > 0) sb.append(' ');
            sb.append(formatCoordTuple(gc));
        }
    }

    private static String formatCoordTuple(GeoCoord gc) {
        return String.format(Locale.US, "%.8f,%.8f,%.3f", gc.lon(), gc.lat(), gc.z());
    }

    private static Map<String, Object> feature(String geomType, Object coordinates, Map<String, Object> properties) {
        Map<String, Object> geom = new LinkedHashMap<>();
        geom.put("type", geomType);
        geom.put("coordinates", coordinates);

        Map<String, Object> feat = new LinkedHashMap<>();
        feat.put("type", "Feature");
        feat.put("geometry", geom);
        feat.put("properties", properties);
        return feat;
    }

    private static String escapeXml(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
