package org.elge.spaceup.service;

import org.elge.spaceup.core.reader.CsvDataReader;
import org.elge.spaceup.model.Point;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Legacy-compatible facade delegating to CsvDataReader.
 */
public class CsvReaderService {

    private final CsvDataReader delegate = new CsvDataReader();

    public List<Point> readPoints(String filePath) throws IOException {
        return delegate.read(filePath);
    }

    public List<Point> readPoints(InputStream inputStream) throws IOException {
        return delegate.read(inputStream);
    }
}
