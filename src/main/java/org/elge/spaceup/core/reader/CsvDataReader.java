package org.elge.spaceup.core.reader;

import org.elge.spaceup.model.Point;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * CSV Data Reader implementation.
 * Reads topographic points from CSV files with intelligent column detection.
 * 
 * @author Expert Architecture
 */
public class CsvDataReader implements DataReader {
    
    @Override
    public List<Point> read(String filePath) throws IOException {
        List<Point> points = new ArrayList<>();
        
        Path path = Paths.get(filePath);
        List<String> lines = Files.readAllLines(path);
        if (lines.isEmpty()) return points;
        
        // Détection du séparateur sur les 5 premières lignes pour plus de robustesse
        String sep = detectSeparator(lines);
        
        // Si le séparateur est un espace, on utilisera une regex pour gérer les espaces multiples
        String splitRegex = sep.equals(" ") ? "\\s+" : Pattern.quote(sep);
        
        String firstLine = lines.get(0);
        String[] headers = firstLine.split(splitRegex);
        int idxId = -1, idxX = -1, idxY = -1, idxZ = -1, idxDesc = -1;
        
        // Mapping intelligent des colonnes par mots-clés (Expert Topographie)
        for (int i = 0; i < headers.length; i++) {
            String h = headers[i].trim().toLowerCase();
            if (h.equals("id") || h.equals("p") || h.equals("point") || h.equals("nom") || h.equals("n°")) idxId = i;
            else if (h.contains("x") || h.contains("east") || h.contains("est") || h.equals("e")) idxX = i;
            else if (h.contains("y") || h.contains("north") || h.contains("nord") || h.equals("n")) idxY = i;
            else if (h.contains("z") || h.contains("alt") || h.contains("elev") || h.equals("h") || h.equals("el")) idxZ = i;
            else if (h.contains("desc") || h.contains("code") || h.contains("nature") || h.contains("rem")) idxDesc = i;
        }
        
        // Si aucun header reconnu, on assume l'ordre standard ID, X, Y, Z, D
        // Ou X, Y, Z si seulement 3 colonnes
        boolean hasHeader = (idxId != -1 || idxX != -1 || idxY != -1 || idxZ != -1);
        if (!hasHeader) {
            String[] firstCols = firstLine.split(splitRegex);
            if (firstCols.length >= 3) {
                try {
                    double v0 = parseCoord(firstCols[0]);
                    double v1 = parseCoord(firstCols[1]);
                    double v2 = (firstCols.length > 2) ? parseCoord(firstCols[2]) : 0;
                    double v3 = (firstCols.length > 3) ? parseCoord(firstCols[3]) : 0;
                    
                    // Cas 1 : ID, X, Y, Z (v0 est petit, v1 et v2 sont grands)
                    if (firstCols.length >= 4 && v0 < 500000 && (v1 > 10000 || v2 > 10000)) {
                        idxId = 0; idxX = 1; idxY = 2; idxZ = 3;
                        if (firstCols.length > 4) idxDesc = 4;
                        
                        // Détection Inversion Nord/Est (En France Nord > 1,000,000, Est < 1,000,000)
                        if (v1 > 1000000 && v2 < 1000000) { // v1=Nord(Y), v2=Est(X)
                            idxX = 2; idxY = 1;
                        }
                    } 
                    // Cas 2 : X, Y, Z, D (v0 et v1 sont grands)
                    else if (v0 > 10000 || v1 > 10000) {
                        idxId = -1; idxX = 0; idxY = 1; idxZ = 2;
                        if (firstCols.length > 3) idxDesc = 3;
                        
                        if (v0 > 1000000 && v1 < 1000000) { // v0=Nord, v1=Est
                            idxX = 1; idxY = 0;
                        }
                    }
                    // Par défaut si on ne sait pas
                    else {
                        idxId = 0; idxX = 1; idxY = 2; idxZ = 3;
                    }
                } catch (Exception e) {
                    // Si la première colonne n'est pas un nombre, c'est forcément un ID
                    idxId = 0; idxX = 1; idxY = 2; idxZ = 3;
                    if (firstCols.length > 4) idxDesc = 4;
                }
            }
        }
        
        int startLine = hasHeader ? 1 : 0;
        for (int i = startLine; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) continue;
            
            String[] cols = line.split(splitRegex);
            if (cols.length < 3) continue;
            
            try {
                String id = (idxId >= 0 && idxId < cols.length) ? cols[idxId].trim() : "P" + (i + 1);
                double x = parseCoord(idxX >= 0 && idxX < cols.length ? cols[idxX] : "0");
                double y = parseCoord(idxY >= 0 && idxY < cols.length ? cols[idxY] : "0");
                double z = parseCoord(idxZ >= 0 && idxZ < cols.length ? cols[idxZ] : "0");
                
                // Pour la description, on prend tout ce qui reste si idxDesc est à la fin ou non défini
                String desc = "";
                if (idxDesc >= 0 && idxDesc < cols.length) {
                    desc = cols[idxDesc].trim();
                } else if (cols.length > Math.max(idxX, idxY)) {
                    // Si on a des colonnes en trop non mappées, on les met dans la description
                    int maxIdx = Math.max(idxId, Math.max(idxX, Math.max(idxY, idxZ)));
                    if (cols.length > maxIdx + 1) {
                        StringBuilder sb = new StringBuilder();
                        for (int j = maxIdx + 1; j < cols.length; j++) {
                            sb.append(cols[j]).append(" ");
                        }
                        desc = sb.toString().trim();
                    }
                }
                
                points.add(Point.builder()
                        .id(id)
                        .x(x)
                        .y(y)
                        .z(z)
                        .description(desc)
                        .build());
            } catch (Exception e) {
                // Sauter la ligne en cas d'erreur de parsing
            }
        }
        
        return points;
    }
    
    @Override
    public boolean supports(String format) {
        return format != null && format.equalsIgnoreCase("csv");
    }
    
    @Override
    public String getFormatName() {
        return "CSV";
    }
    
    private String detectSeparator(List<String> lines) {
        int maxLines = Math.min(lines.size(), 5);
        int commas = 0, semis = 0, tabs = 0, spaces = 0;
        
        for (int i = 0; i < maxLines; i++) {
            String line = lines.get(i);
            commas += count(line, ',');
            semis += count(line, ';');
            tabs += count(line, '\t');
            // Pour les espaces, on compte les blocs de blancs
            spaces += line.trim().split("\\s+").length - 1;
        }
        
        if (tabs >= maxLines) return "\t";
        if (semis >= maxLines) return ";";
        if (commas >= maxLines) return ",";
        return " ";
    }
    
    private int count(String s, char c) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) count++;
        }
        return count;
    }
    
    private double parseCoord(String val) {
        if (val == null || val.trim().isEmpty()) return 0;
        try {
            String clean = val.trim().replace(",", ".");
            // Gérer les cas comme "1 234.56" (espace comme séparateur de milliers)
            if (clean.contains(" ") && clean.indexOf(".") > clean.indexOf(" ")) {
                clean = clean.replace(" ", "");
            }
            return Double.parseDouble(clean);
        } catch (Exception e) {
            return 0;
        }
    }
}
