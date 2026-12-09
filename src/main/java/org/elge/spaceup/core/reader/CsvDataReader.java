package org.elge.spaceup.core.reader;

import org.elge.spaceup.model.Point;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * CSV Data Reader implementation.
 * Reads topographic points from CSV files with intelligent column detection.
 * 
 * @author Expert Architecture
 */
public class CsvDataReader implements DataReader {

    private static final Logger LOGGER = Logger.getLogger(CsvDataReader.class.getName());
    
    @Override
    public List<Point> read(String filePath) throws IOException {
        Path path = Paths.get(filePath);
        byte[] bytes = Files.readAllBytes(path);
        return parseLines(decodeLines(bytes));
    }

    /**
     * Reads topographic points from an input stream (UTF-8 with Windows-1252 fallback),
     * useful for bundled classpath resources and station exports.
     */
    public List<Point> read(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            throw new IOException("Input stream cannot be null");
        }
        byte[] bytes = inputStream.readAllBytes();
        return parseLines(decodeLines(bytes));
    }

    private List<String> decodeLines(byte[] bytes) throws IOException {
        String content;
        try {
            CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            CharBuffer decoded = utf8Decoder.decode(ByteBuffer.wrap(bytes));
            content = decoded.toString();
        } catch (CharacterCodingException ex) {
            // Repli courant pour les exports de stations totales encodés en Windows-1252 / ISO-8859-1
            Charset win1252 = Charset.forName("windows-1252");
            content = new String(bytes, win1252);
        }
        return Arrays.asList(content.split("\\R"));
    }

    /**
     * Parses lines of topographic point records.
     */
    public List<Point> parseLines(List<String> lines) {
        List<Point> points = new ArrayList<>();
        if (lines == null || lines.isEmpty()) return points;

        // Strip UTF-8 BOM on first line if present
        String firstLine = stripBom(lines.get(0));
        
        // Détection du séparateur sur les 5 premières lignes pour plus de robustesse
        String sep = detectSeparator(lines);
        
        // Si le séparateur est un espace, on utilisera une regex pour gérer les espaces multiples
        String splitRegex = sep.equals(" ") ? "\\s+" : Pattern.quote(sep);
        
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
            String[] firstCols = firstLine.trim().split(splitRegex);
            if (firstCols.length >= 3) {
                try {
                    double v0 = parseCoordStrict(firstCols[0]);
                    double v1 = parseCoordStrict(firstCols[1]);
                    if (firstCols.length > 2) parseCoordStrict(firstCols[2]);
                    
                    // Cas 1 : ID, X, Y, Z (v0 est petit, v1 et v2 sont grands)
                    if (firstCols.length >= 4 && v0 < 500000 && (v1 > 10000 || parseCoordStrict(firstCols[2]) > 10000)) {
                        idxId = 0; idxX = 1; idxY = 2; idxZ = 3;
                        if (firstCols.length > 4) idxDesc = 4;
                        double v2 = parseCoordStrict(firstCols[2]);
                        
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
                        if (firstCols.length > 4) idxDesc = 4;
                    }
                } catch (Exception e) {
                    // Si la première colonne n'est pas un nombre, c'est forcément un ID
                    idxId = 0; idxX = 1; idxY = 2; idxZ = 3;
                    if (firstCols.length > 4) idxDesc = 4;
                }
            }
        }
        
        int startLine = hasHeader ? 1 : 0;
        int skippedLines = 0;
        for (int i = startLine; i < lines.size(); i++) {
            String raw = (i == 0) ? firstLine : lines.get(i);
            String line = raw.trim();
            if (line.isEmpty()) continue;
            
            String[] cols = line.split(splitRegex);
            if (cols.length < 3) {
                skippedLines++;
                continue;
            }
            
            try {
                String id = (idxId >= 0 && idxId < cols.length) ? cols[idxId].trim() : "P" + (i + 1);
                double x = (idxX >= 0 && idxX < cols.length) ? parseCoordStrict(cols[idxX]) : 0.0;
                double y = (idxY >= 0 && idxY < cols.length) ? parseCoordStrict(cols[idxY]) : 0.0;
                double z = (idxZ >= 0 && idxZ < cols.length) ? parseCoordStrict(cols[idxZ]) : 0.0;
                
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
                skippedLines++;
                LOGGER.fine("Ligne CSV ignorée (" + (i + 1) + "): " + e.getMessage());
            }
        }

        if (skippedLines > 0) {
            LOGGER.warning(skippedLines + " ligne(s) invalide(s) ignorée(s) lors de la lecture CSV.");
        }
        
        return points;
    }

    private String stripBom(String s) {
        if (s != null && !s.isEmpty() && s.charAt(0) == '\uFEFF') {
            return s.substring(1);
        }
        return s;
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
        int commas = 0, semis = 0, tabs = 0;
        
        for (int i = 0; i < maxLines; i++) {
            String line = lines.get(i);
            commas += count(line, ',');
            semis += count(line, ';');
            tabs += count(line, '\t');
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
    
    private double parseCoordStrict(String val) {
        if (val == null || val.trim().isEmpty()) {
            throw new IllegalArgumentException("Valeur numérique vide");
        }
        String clean = val.trim().replace(",", ".");
        if (clean.contains(" ") && clean.indexOf(".") > clean.indexOf(" ")) {
            clean = clean.replace(" ", "");
        }
        double parsed = Double.parseDouble(clean);
        if (!Double.isFinite(parsed)) {
            throw new IllegalArgumentException("Valeur non finie: " + val);
        }
        return parsed;
    }
}
