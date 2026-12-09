package org.elge.spaceup.core;

import org.elge.spaceup.model.Point;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure filtering and grouping helpers for topographic point sets.
 */
public final class PointSearchFilter {

    private PointSearchFilter() {}

    /**
     * Filters points using expert query syntax:
     * {@code z>100}, {@code z<50}, {@code x>...}, {@code y>...}, {@code code:BORNE},
     * comma-separated OR terms, or substring match on ID/description.
     */
    public static List<Point> filter(List<Point> points, String rawQuery) {
        if (points == null || points.isEmpty()) {
            return Collections.emptyList();
        }
        if (rawQuery == null || rawQuery.trim().isEmpty()) {
            return new ArrayList<>(points);
        }
        String filter = rawQuery.trim().toLowerCase();

        if (filter.startsWith("z>") || filter.startsWith("z<")) {
            double threshold = parseThreshold(filter.substring(2));
            boolean isGreater = filter.startsWith("z>");
            return points.stream().filter(p -> isGreater ? p.getZ() > threshold : p.getZ() < threshold).toList();
        }
        if (filter.startsWith("x>") || filter.startsWith("x<")) {
            double threshold = parseThreshold(filter.substring(2));
            boolean isGreater = filter.startsWith("x>");
            return points.stream().filter(p -> isGreater ? p.getX() > threshold : p.getX() < threshold).toList();
        }
        if (filter.startsWith("y>") || filter.startsWith("y<")) {
            double threshold = parseThreshold(filter.substring(2));
            boolean isGreater = filter.startsWith("y>");
            return points.stream().filter(p -> isGreater ? p.getY() > threshold : p.getY() < threshold).toList();
        }
        if (filter.startsWith("code:") || filter.startsWith("c:")) {
            String codePart = filter.substring(filter.indexOf(':') + 1).trim();
            return points.stream()
                    .filter(p -> safeLower(p.getDescription()).contains(codePart))
                    .toList();
        }
        if (filter.contains(",")) {
            String[] parts = filter.split(",");
            return points.stream().filter(p -> {
                String id = safeLower(p.getId());
                String desc = safeLower(p.getDescription());
                for (String part : parts) {
                    String pTrim = part.trim();
                    if (!pTrim.isEmpty() && (id.contains(pTrim) || desc.contains(pTrim))) {
                        return true;
                    }
                }
                return false;
            }).toList();
        }

        return points.stream()
                .filter(p -> safeLower(p.getId()).contains(filter) || safeLower(p.getDescription()).contains(filter))
                .toList();
    }

    /**
     * Groups points by description and sorts each group by point ID.
     */
    public static Map<String, List<Point>> groupByDescription(List<Point> points) {
        Map<String, List<Point>> grouped = new HashMap<>();
        if (points == null) {
            return grouped;
        }
        for (Point p : points) {
            if (p == null) continue;
            String key = p.getDescription() != null ? p.getDescription() : "";
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }
        grouped.values().forEach(list -> list.sort(Comparator.comparing(p -> p.getId() != null ? p.getId() : "")));
        return grouped;
    }

    private static double parseThreshold(String s) {
        return Double.parseDouble(s.trim().replace(",", "."));
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.toLowerCase();
    }
}
