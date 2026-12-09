package org.elge.spaceup;

import org.elge.spaceup.app.ApplicationContext;
import org.elge.spaceup.app.ProjectManager;
import org.elge.spaceup.core.PointSearchFilter;
import org.elge.spaceup.core.TopographicSpatialIndex;
import org.elge.spaceup.core.processor.TriangulationProcessor;
import org.elge.spaceup.core.repository.FileProjectRepository;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Project;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.service.ContourService;
import org.elge.spaceup.service.CsvReaderService;
import org.elge.spaceup.service.ExportService;
import org.elge.spaceup.service.PdfExportService;
import org.elge.spaceup.service.TriangulationService;
import org.elge.spaceup.service.UpdateService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TopographicPipelineTest {

    @Test
    void csvReaderParsesBundledSampleAndSkipsMalformedRows(@TempDir Path tempDir) throws Exception {
        CsvReaderService csvService = new CsvReaderService();

        try (InputStream is = getClass().getResourceAsStream("/sample_points.csv")) {
            assertNotNull(is, "sample_points.csv doit être embarqué dans les ressources");
            List<Point> sample = csvService.readPoints(is);
            assertTrue(sample.size() > 100, "Le jeu d'exemple doit contenir plus de 100 points");
        }

        Path customCsv = tempDir.resolve("custom.csv");
        Files.writeString(customCsv, """
                ID;X;Y;Z;DESC
                P1;100.0;200.0;10.0;TN
                BAD_ROW;not_a_num;200.0;10.0;ERR
                P2;110.0;200.0;12.0;TN
                P3;105.0;210.0;11.0;TN
                """);
        List<Point> points = csvService.readPoints(customCsv.toString());
        assertEquals(3, points.size());
        assertEquals("P1", points.get(0).getId());
        assertEquals(10.0, points.get(0).getZ(), 1e-6);

        // Vérifier le repli Windows-1252 pour les fichiers accentués issus de stations totales
        Path win1252Csv = tempDir.resolve("win1252.csv");
        Files.writeString(win1252Csv, "ID;X;Y;Z;DESC\n1;100;200;15.5;Clôture Béton\n", java.nio.charset.Charset.forName("windows-1252"));
        List<Point> winPts = csvService.readPoints(win1252Csv.toString());
        assertEquals(1, winPts.size());
        assertEquals("Clôture Béton", winPts.get(0).getDescription());
    }

    @Test
    void triangulationAndContoursHandleNormalAndNegativeElevations() {
        TriangulationService triService = new TriangulationService();
        ContourService contourService = new ContourService();

        // Moins de 3 points -> liste vide sans exception
        assertTrue(triService.triangulate(List.of(new Point("1", 0, 0, 1, ""))).isEmpty());

        List<Point> pts = List.of(
                new Point("1", 0, 0, -5.0, "A"),
                new Point("2", 10, 0, -1.0, "A"),
                new Point("3", 0, 10, -3.0, "A"),
                new Point("4", 10, 10, 0.0, "A")
        );

        List<Triangle> triangles = triService.triangulate(pts);
        assertEquals(2, triangles.size());

        List<ContourSegment> contours = contourService.generateContours(triangles, Collections.emptyMap(), 1.0);
        assertFalse(contours.isEmpty(), "Les courbes doivent être générées même avec des altitudes négatives");
        assertFalse(contourService.getLastInterpolations().isEmpty());
    }

    @Test
    void dxfAndPdfExportsWriteValidNonEmptyFiles(@TempDir Path tempDir) throws Exception {
        TriangulationService triService = new TriangulationService();
        ContourService contourService = new ContourService();
        ExportService dxfService = new ExportService();
        PdfExportService pdfService = new PdfExportService();

        List<Point> pts = List.of(
                new Point("P1", 1000.0, 2000.0, 100.0, "BORNE"),
                new Point("P2", 1020.0, 2000.0, 105.0, "BORNE"),
                new Point("P3", 1010.0, 2020.0, 102.5, "TN"),
                new Point("P4", 1030.0, 2020.0, 107.0, "TN")
        );
        List<Triangle> triangles = triService.triangulate(pts);
        List<ContourSegment> contours = contourService.generateContours(triangles, Collections.emptyMap(), 1.0);
        List<InterpolationRecord> records = contourService.getLastInterpolations();

        Map<String, List<Point>> grouped = new HashMap<>();
        grouped.put("BORNE", List.of(pts.get(0), pts.get(1), pts.get(2)));

        Path dxfFile = tempDir.resolve("test_plan.dxf");
        dxfService.export(pts, contours, triangles, grouped, java.util.Set.of("BORNE"), true, dxfFile.toString());
        assertTrue(Files.size(dxfFile) > 100);
        String dxfContent = Files.readString(dxfFile);
        assertTrue(dxfContent.contains("TABLES"));
        assertTrue(dxfContent.contains("LAYER"));
        assertTrue(dxfContent.contains("CONTOURS_MAITRESSES"));
        assertTrue(dxfContent.contains("TIN"));
        assertTrue(dxfContent.contains("OBJET_BORNE"));
        assertTrue(dxfContent.contains("100.0000"), "Le DXF doit utiliser le point décimal (Locale.US)");
        // Vérifier que OBJET_BORNE apparaît 1 fois dans TABLES/LAYER + 3 fois pour les 3 segments LINE de la boucle fermée
        long borneLines = dxfContent.lines().filter(l -> l.equals("OBJET_BORNE")).count();
        assertEquals(4, borneLines, "1 définition de calque + 3 segments DXF attendus pour une boucle fermée à 3 points");

        Path pdfFile = tempDir.resolve("test_plan.pdf");
        pdfService.exportToPdf(
                pts, contours, triangles, grouped, Collections.emptyMap(), Collections.emptySet(),
                pdfFile.toString(), 500, true, true, true,
                true, true, true, true, "Terrain", 0.7f,
                "Test 🚀", "Géomètre", "A3", true, "TEST ✅", "WGS84",
                true, records, 1.0, true, 0.3f
        );
        assertTrue(Files.size(pdfFile) > 1000);

        Path carnetFile = tempDir.resolve("carnet.pdf");
        pdfService.exportInterpolationToPdf(records, carnetFile.toString(), "Test 🚀");
        assertTrue(Files.size(carnetFile) > 1000);
    }

    @Test
    void fileProjectRepositoryRoundTripsProject(@TempDir Path tempDir) throws Exception {
        FileProjectRepository repo = new FileProjectRepository(tempDir.toString());
        ProjectManager pm = new ProjectManager(ApplicationContext.getInstance(), repo);

        Project created = pm.createProject("Chantier Alpha");
        created.loadPoints(List.of(
                new Point("1", 0, 0, 10, "TN"),
                new Point("2", 10, 0, 12, "TN"),
                new Point("3", 5, 10, 11, "TN")
        ));
        pm.triangulate();
        pm.generateContours();
        pm.saveCurrentProject();

        Project reloaded = repo.findById(created.getId()).orElseThrow();
        assertEquals("Chantier Alpha", reloaded.getName());
        assertEquals(3, reloaded.getPoints().size());
        assertEquals(1, reloaded.getTriangles().size());
        assertFalse(reloaded.getContours().isEmpty());
        assertTrue(reloaded.isReadyForExport());
    }

    @Test
    void triangulationDetectsAndDeduplicatesIdenticalXYPoints() throws Exception {
        TriangulationService triService = new TriangulationService();
        TriangulationProcessor triProcessor = new TriangulationProcessor();

        List<Point> ptsWithDuplicates = List.of(
                new Point("1", 0.0, 0.0, 10.0, "A"),
                new Point("1_DUP", 0.0000001, 0.0, 99.0, "DUP"),
                new Point("2", 10.0, 0.0, 12.0, "A"),
                new Point("3", 0.0, 10.0, 11.0, "A"),
                new Point("3_DUP", 0.0, 10.0, 15.0, "DUP")
        );

        TriangulationService.TriangulationResult result = triService.triangulateWithReport(ptsWithDuplicates);
        assertEquals(2, result.duplicateCount(), "2 doublons XY doivent être signalés");
        assertEquals(1, result.triangles().size(), "3 points uniques doivent former 1 triangle");
        Triangle t = result.triangles().get(0);
        java.util.Set<Double> vertexZs = java.util.Set.of(t.getP1().getZ(), t.getP2().getZ(), t.getP3().getZ());
        assertEquals(java.util.Set.of(10.0, 12.0, 11.0), vertexZs, "Les premiers points uniques doivent être conservés");
        assertEquals(1, triProcessor.process(ptsWithDuplicates).size());
    }

    @Test
    void spatialIndexQueriesLargeSurveyEfficiently() {
        TriangulationService triService = new TriangulationService();
        ContourService contourService = new ContourService();

        List<Point> grid = new java.util.ArrayList<>(2500);
        int id = 1;
        for (int gx = 0; gx < 50; gx++) {
            for (int gy = 0; gy < 50; gy++) {
                double z = 100.0 + Math.sin(gx * 0.2) * 3.0 + Math.cos(gy * 0.2) * 2.0;
                grid.add(new Point("G" + (id++), gx * 5.0, gy * 5.0, z, "GRID"));
            }
        }

        List<Triangle> triangles = triService.triangulate(grid);
        List<ContourSegment> contours = contourService.generateContours(triangles, Collections.emptyMap(), 0.5);
        TopographicSpatialIndex index = TopographicSpatialIndex.build(grid, triangles, contours);

        assertFalse(index.isEmpty());
        assertEquals(0.0, index.getMinX(), 1e-6);
        assertEquals(245.0, index.getMaxX(), 1e-6);

        List<Point> localPoints = index.queryPoints(48.0, 52.0, 48.0, 52.0);
        assertFalse(localPoints.isEmpty());
        assertTrue(localPoints.size() < 10, "La requête spatiale doit cibler une petite zone locale");

        List<Triangle> localTriangles = index.queryTriangles(50.0, 51.0, 50.0, 51.0);
        assertFalse(localTriangles.isEmpty());
        assertTrue(localTriangles.size() < triangles.size() / 10);

        List<ContourSegment> localContours = index.queryContours(40.0, 60.0, 40.0, 60.0);
        assertTrue(localContours.size() < contours.size());
    }

    @Test
    void pointSearchFilterAndProjectManagerExportsWorkEndToEnd(@TempDir Path tempDir) throws Exception {
        List<Point> pts = List.of(
                new Point("P1", 10.0, 20.0, 100.0, "BORNE"),
                new Point("P2", 30.0, 20.0, 105.0, "CLO"),
                new Point("P3", 20.0, 40.0, 110.0, "TN")
        );

        assertEquals(2, PointSearchFilter.filter(pts, "z>102").size());
        assertEquals(1, PointSearchFilter.filter(pts, "code:borne").size());
        assertEquals(2, PointSearchFilter.filter(pts, "borne, tn").size());
        assertEquals(3, PointSearchFilter.groupByDescription(pts).size());

        ApplicationContext ctx = ApplicationContext.getInstance();
        assertNotNull(ctx.get(CsvReaderService.class));
        assertNotNull(ctx.get(ExportService.class));

        FileProjectRepository repo = new FileProjectRepository(tempDir.toString());
        ProjectManager pm = new ProjectManager(ctx, repo);
        Project project = pm.createProject("Export Test");
        project.loadPoints(pts);
        project.setClosedLoops(java.util.Set.of("BORNE"));
        pm.triangulate();
        pm.generateContours();

        Path pdfOut = tempDir.resolve("pm_out.pdf");
        Path dxfOut = tempDir.resolve("pm_out.dxf");
        pm.export("pdf", pdfOut);
        pm.export("dxf", dxfOut);

        assertTrue(Files.size(pdfOut) > 1000);
        assertTrue(Files.size(dxfOut) > 100);
    }

    @Test
    void updateServiceParsesReleasesComparesVersionsAndPersistsConfig(@TempDir Path tempDir) throws Exception {
        assertTrue(UpdateService.isNewerVersion("1.0.1", "1.0.0"));
        assertTrue(UpdateService.isNewerVersion("v1.10.0", "1.2.0"));
        assertFalse(UpdateService.isNewerVersion("1.0.0", "1.0.0"));
        assertFalse(UpdateService.isNewerVersion("0.9.9", "1.0.0"));

        UpdateService updateService = new UpdateService(tempDir.resolve("update.properties"));
        assertEquals(UpdateService.DEFAULT_GITHUB_REPO, updateService.loadConfig().githubRepo());
        updateService.saveConfig(new UpdateService.UpdateConfig("elge/Point-Courbe-altitude", ""));
        UpdateService.UpdateConfig loaded = updateService.loadConfig();
        assertEquals("elge/Point-Courbe-altitude", loaded.githubRepo());
        assertTrue(loaded.isConfigured());

        String ghJson = """
                {
                  "tag_name": "v1.2.0",
                  "html_url": "https://github.com/elge/Point-Courbe-altitude/releases/tag/v1.2.0",
                  "body": "Améliorations DXF et perf",
                  "assets": [
                    {"name": "source.tar.gz", "browser_download_url": "https://example.com/src.tar.gz"},
                    {"name": "Point-Courbe-Altitude-win64.zip", "browser_download_url": "https://example.com/win64.zip"}
                  ]
                }
                """;
        UpdateService.UpdateInfo ghInfo = updateService.parseGitHubReleaseJson(ghJson, "1.0.0");
        assertTrue(ghInfo.updateAvailable());
        assertEquals("1.2.0", ghInfo.version());
        assertEquals("https://example.com/win64.zip", ghInfo.downloadUrl());

        String manifestJson = """
                {"version": "1.0.0", "downloadUrl": "https://example.com/app.exe", "notes": "RAS"}
                """;
        UpdateService.UpdateInfo manifestInfo = updateService.parseManifestJson(manifestJson, "1.0.0");
        assertFalse(manifestInfo.updateAvailable());
    }
}
