package org.elge.spaceup;

import org.elge.spaceup.app.ApplicationContext;
import org.elge.spaceup.app.ProjectManager;
import org.elge.spaceup.core.PointSearchFilter;
import org.elge.spaceup.core.TopographicSpatialIndex;
import org.elge.spaceup.core.processor.TriangulationProcessor;
import org.elge.spaceup.core.repository.FileProjectRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.DimensionAnnotation;
import org.elge.spaceup.model.DraftingStyle;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.model.LayoutSheetConfig;
import org.elge.spaceup.model.Parcel;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.TopoBlockType;
import org.elge.spaceup.model.Project;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.service.ContourService;
import org.elge.spaceup.service.CsvReaderService;
import org.elge.spaceup.service.ExportService;
import org.elge.spaceup.service.GisExportService;
import org.elge.spaceup.service.LandXmlDxfImportService;
import org.elge.spaceup.service.PdfExportService;
import org.elge.spaceup.service.ProfileService;
import org.elge.spaceup.service.SurfaceModelingService;
import org.elge.spaceup.service.TerrainAnalysisService;
import org.elge.spaceup.service.TerrainQaService;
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

    @Test
    void terrainAnalysisComputesExactStatsSlopesAndCutFillVolumes(@TempDir Path tempDir) throws Exception {
        // Rampe plane linéaire z = 0.3 * x sur un carré [0, 10] x [0, 10] (pente exacte = 30%)
        Point p00 = new Point("1", 0, 0, 0.0, "R");
        Point p10 = new Point("2", 10, 0, 3.0, "R");
        Point p01 = new Point("3", 0, 10, 0.0, "R");
        Point p11 = new Point("4", 10, 10, 3.0, "R");
        List<Point> pts = List.of(p00, p10, p01, p11);
        List<Triangle> triangles = List.of(new Triangle(p00, p10, p11), new Triangle(p00, p11, p01));

        TerrainAnalysisService analysis = new TerrainAnalysisService();
        TerrainAnalysisService.TerrainStats stats = analysis.computeStats(pts, triangles);

        assertEquals(100.0, stats.totalArea2D(), 1e-6);
        assertEquals(1.5, stats.weightedMeanZ(), 1e-6);
        assertEquals(30.0, stats.weightedMeanSlopePct(), 1e-6);
        assertEquals(100.0, stats.areaSlopeAbove30(), 1e-6);

        // À la cote d'équilibre Z_0 = 1.5m, Déblai == Remblai == 37.5 m3 exact
        TerrainAnalysisService.EarthworkResult balanced = analysis.computeEarthwork(triangles, 1.5);
        assertEquals(1.5, balanced.balancedZ(), 1e-4);
        assertEquals(37.5, balanced.cutVolumeM3(), 1e-6);
        assertEquals(37.5, balanced.fillVolumeM3(), 1e-6);
        assertEquals(0.0, balanced.netVolumeM3(), 1e-6);
        assertEquals(50.0, balanced.cutAreaM2(), 1e-6);
        assertEquals(50.0, balanced.fillAreaM2(), 1e-6);

        // Conservation algébrique du volume à Z_0 = 1.0m : net = 100 * (1.5 - 1.0) = +50.0 m3
        TerrainAnalysisService.EarthworkResult atOne = analysis.computeEarthwork(triangles, 1.0);
        assertEquals(50.0, atOne.netVolumeM3(), 1e-6);

        // Export du rapport PDF cubatures
        PdfExportService pdfService = new PdfExportService();
        Path ewPdf = tempDir.resolve("rapport_cubatures.pdf");
        pdfService.exportEarthworkToPdf(stats, atOne, ewPdf.toString(), "Chantier Rampe", "Expert");
        assertTrue(Files.size(ewPdf) > 1000);
    }

    @Test
    void profileServiceTinPruningAndPolygonMetricsWorkAccurately(@TempDir Path tempDir) throws Exception {
        // 1. Profil en long sur rampe z = 0.2 * x (de x=0 à x=10 -> Z=0 à Z=2, pente 20%)
        Point p00 = new Point("1", 0, 0, 0.0, "R");
        Point p10 = new Point("2", 10, 0, 2.0, "R");
        Point p01 = new Point("3", 0, 10, 0.0, "R");
        Point p11 = new Point("4", 10, 10, 2.0, "R");
        List<Triangle> triangles = List.of(new Triangle(p00, p10, p11), new Triangle(p00, p11, p01));

        ProfileService profileService = new ProfileService();
        List<Point> axis = List.of(
                new Point("A", 0, 2, 0, "AXE"),
                new Point("B", 10, 8, 0, "AXE")
        );
        ProfileService.ProfileResult prof = profileService.computeProfile(axis, triangles);
        // L'axe traverse la diagonale (0,0)-(10,10) -> au moins 3 échantillons exacts (départ, intersection diagonale, fin)
        assertTrue(prof.samples().size() >= 3);
        assertEquals(0.0, prof.minZ(), 1e-6);
        assertEquals(2.0, prof.maxZ(), 1e-6);
        assertEquals(2.0, prof.totalAscent(), 1e-6);
        assertEquals(0.0, prof.totalDescent(), 1e-6);
        assertEquals(Math.hypot(10.0, 6.0), prof.totalLength2D(), 1e-6);

        PdfExportService pdfService = new PdfExportService();
        Path profPdf = tempDir.resolve("profil.pdf");
        pdfService.exportProfileToPdf(prof, "Axe Test", profPdf.toString(), "Chantier Profil", "Expert");
        assertTrue(Files.size(profPdf) > 1000);

        // 2. Détourage TIN : un point éloigné crée de longues arêtes filtrées par maxEdgeLength
        List<Point> concave = List.of(
                new Point("1", 0, 0, 10, "T"),
                new Point("2", 10, 0, 10, "T"),
                new Point("3", 5, 8, 10, "T"),
                new Point("4", 50, 0, 10, "T")
        );
        TriangulationService triService = new TriangulationService();
        assertEquals(2, triService.triangulateWithReport(concave, 0.0).triangles().size());
        assertEquals(1, triService.triangulateWithReport(concave, 15.0).triangles().size());

        // 3. Aire & périmètre polygone (rectangle 10m x 5m = 50 m², périmètre 30 m)
        List<Point> rect = List.of(
                new Point("R1", 0, 0, 10, "B"),
                new Point("R2", 10, 0, 10, "B"),
                new Point("R3", 10, 5, 10, "B"),
                new Point("R4", 0, 5, 10, "B")
        );
        TerrainAnalysisService.PolygonMetrics pm = TerrainAnalysisService.computePolygonMetrics(rect);
        assertEquals(50.0, pm.area2DM2(), 1e-6);
        assertEquals(30.0, pm.perimeter2DM(), 1e-6);
        assertEquals(30.0, pm.perimeter3DM(), 1e-6);
    }

    @Test
    void constrainedTinRespectsBreaklinesAndPersistsInProject(@TempDir Path tempDir) throws Exception {
        // Losange dont la petite diagonale P1-P3 (longueur 6) est préférée par Delaunay standard,
        // alors que la ligne de rupture P4-P2 (longueur 10) représente une crête haute (Z=20 -> Z=30).
        Point p1 = new Point("P1", 5, 0, 10.0, "BAS");
        Point p2 = new Point("P2", 10, 3, 30.0, "CRETE");
        Point p3 = new Point("P3", 5, 6, 10.0, "BAS");
        Point p4 = new Point("P4", 0, 3, 20.0, "CRETE");
        List<Point> diamond = List.of(p1, p2, p3, p4);

        TriangulationService triService = new TriangulationService();
        ProfileService profileService = new ProfileService();

        // 1. Sans contrainte : la crête P4-P2 franchit l'arête P1-P3 à (5,3) où Z chute à 10.0 m
        List<Triangle> unconstrained = triService.triangulateWithReport(diamond, 0.0).triangles();
        ProfileService.ProfileResult profUnconstrained = profileService.computeProfile(List.of(p4, p2), unconstrained);
        assertEquals(10.0, profUnconstrained.minZ(), 1e-5);

        // 2. Avec ligne de rupture [P4, P2] : aucun triangle ne traverse P4-P2, Z varie linéairement de 20 à 30
        List<List<Point>> breaklines = List.of(List.of(p4, p2));
        List<Triangle> constrained = triService.triangulateWithReport(diamond, 0.0, breaklines).triangles();
        assertTrue(constrained.size() >= 2);
        TerrainAnalysisService.TerrainStats stats = new TerrainAnalysisService().computeStats(diamond, constrained);
        assertEquals(30.0, stats.totalArea2D(), 1e-5);

        ProfileService.ProfileResult profConstrained = profileService.computeProfile(List.of(p4, p2), constrained);
        assertEquals(20.0, profConstrained.minZ(), 1e-5);
        assertEquals(30.0, profConstrained.maxZ(), 1e-5);
        assertEquals(0.0, profConstrained.totalDescent(), 1e-5);
        assertEquals(10.0, profConstrained.totalAscent(), 1e-5);

        // 3. Vérification de persistance JSON des lignes de rupture et du détourage
        Project project = new Project("Test Rupture");
        project.loadPoints(diamond);
        project.setTriangles(constrained);
        project.setBreaklineDescriptions(java.util.Set.of("CRETE"));
        project.setCustomBreaklines(breaklines);
        project.getMetadata().setMaxTinEdgeLength(25.0);

        FileProjectRepository repo = new FileProjectRepository(tempDir.toString());
        repo.save(project);
        Project reloaded = repo.findById(project.getId()).orElseThrow();
        assertTrue(reloaded.getBreaklineDescriptions().contains("CRETE"));
        assertEquals(1, reloaded.getCustomBreaklines().size());
        assertEquals(2, reloaded.getCustomBreaklines().get(0).size());
        assertEquals(25.0, reloaded.getMetadata().getMaxTinEdgeLength(), 1e-6);
    }

    @Test
    void surfaceComparisonComputesExactCutFillAndExportsReports(@TempDir Path tempDir) throws Exception {
        // TN plat 10m x 10m à Z = 10.0 m
        Point tn00 = new Point("T1", 0, 0, 10.0, "TN");
        Point tn10 = new Point("T2", 10, 0, 10.0, "TN");
        Point tn01 = new Point("T3", 0, 10, 10.0, "TN");
        Point tn11 = new Point("T4", 10, 10, 10.0, "TN");
        List<Triangle> tn = List.of(new Triangle(tn00, tn10, tn11), new Triangle(tn00, tn11, tn01));

        // Projet incliné de Z = 8.0 (x=0) à Z = 12.0 (x=10) : 50 m³ Déblai (x<5) et 50 m³ Remblai (x>5)
        Point pr00 = new Point("P1", 0, 0, 8.0, "PR");
        Point pr10 = new Point("P2", 10, 0, 12.0, "PR");
        Point pr01 = new Point("P3", 0, 10, 8.0, "PR");
        Point pr11 = new Point("P4", 10, 10, 12.0, "PR");
        List<Triangle> proj = List.of(new Triangle(pr00, pr10, pr11), new Triangle(pr00, pr11, pr01));

        TerrainAnalysisService analysis = new TerrainAnalysisService();
        TerrainAnalysisService.SurfaceComparisonResult comp = analysis.compareSurfaces(tn, proj);
        assertEquals(100.0, comp.overlapAreaM2(), 1e-5);
        assertEquals(50.0, comp.cutVolumeM3(), 1.5);
        assertEquals(50.0, comp.fillVolumeM3(), 1.5);
        assertEquals(0.0, comp.netVolumeM3(), 1.5);
        assertEquals(0.0, comp.meanDeltaZ(), 0.05);
        assertEquals(2, comp.triangleMeanDeltaZ().size());

        // Export PDF comparatif + Profil comparatif TN/Projet
        PdfExportService pdfService = new PdfExportService();
        Path compPdf = tempDir.resolve("comparaison_mnt.pdf");
        pdfService.exportSurfaceComparisonToPdf(comp, "projet.csv", compPdf.toString(), "Comparaison Test", "Expert");
        assertTrue(Files.size(compPdf) > 1000);

        ProfileService profileService = new ProfileService();
        List<Point> axis = List.of(new Point("A", 0, 5, 10, "AXE"), new Point("B", 10, 5, 10, "AXE"));
        ProfileService.ProfileResult profTn = profileService.computeProfile(axis, tn);
        ProfileService.ProfileResult profProj = profileService.computeProfile(axis, proj);
        Path dualProfPdf = tempDir.resolve("profil_comparatif.pdf");
        pdfService.exportProfileToPdf(profTn, profProj, "projet.csv", "Axe 1", dualProfPdf.toString(), "Comparaison Test", "Expert");
        assertTrue(Files.size(dualProfPdf) > 1000);
    }

    @Test
    void fullAcceptanceMatrixAll13ScenariosEndToEnd(@TempDir Path tempDir) throws Exception {
        // 1. Importer un relevé
        Path csv = tempDir.resolve("releve.csv");
        Files.writeString(csv, """
                ID;X;Y;Z;DESC
                P1;0;0;10.0;TN
                P2;20;0;10.0;TN
                P3;20;20;12.0;TN
                P4;0;20;12.0;TN
                P5;10;10;14.0;CRETE
                P6;10;0;11.0;CRETE
                """);
        CsvReaderService csvService = new CsvReaderService();
        List<Point> points = csvService.readPoints(csv.toString());
        assertEquals(6, points.size());

        // 2. Créer des groupes & filtrer
        points.get(0).setDescription("BORNE");
        Map<String, List<Point>> groups = PointSearchFilter.groupByDescription(points);
        assertTrue(groups.containsKey("BORNE"));
        assertTrue(groups.containsKey("CRETE"));
        assertEquals(2, PointSearchFilter.filter(points, "code:CRETE").size());

        // 3 & 4. Construire une surface contrainte par breakline
        List<List<Point>> breaklines = List.of(groups.get("CRETE"));
        TriangulationService triService = new TriangulationService();
        List<Triangle> tin = triService.triangulateWithReport(points, 0.0, breaklines).triangles();
        assertTrue(tin.size() >= 4);

        // 5. Générer des contours
        ContourService contourService = new ContourService();
        List<ContourSegment> contours = contourService.generateContours(tin, groups, 0.5);
        assertFalse(contours.isEmpty());

        // 6. Sélectionner / modifier un point (propriétés accessibles)
        Point edited = points.get(0);
        edited.setZ(10.25);
        assertEquals(10.25, edited.getZ(), 1e-6);

        // 7 & 8. Créer un axe avec chaînage PK et générer un profil cohérent
        AlignmentAxis axis = new AlignmentAxis("Axe Principal", List.of(
                new Point("A0", 0, 5, 10, "AXE"),
                new Point("A1", 20, 5, 10, "AXE")
        ), 5.0, "#7c3aed");
        assertEquals(20.0, axis.getTotalLength2D(), 1e-6);
        List<ProfileService.ChainageMark> pks = ProfileService.computeChainage(axis);
        assertEquals(5, pks.size()); // PK 0, 5, 10, 15, 20
        assertEquals("0+000.00", pks.get(0).pkLabel());
        assertEquals("0+020.00", pks.get(pks.size() - 1).pkLabel());

        ProfileService profileService = new ProfileService();
        ProfileService.ProfileResult prof = profileService.computeProfile(axis.getVertices(), tin);
        assertTrue(prof.samples().size() >= 2);
        assertTrue(prof.minZ() >= 10.0 && prof.maxZ() <= 14.0);

        // 9. Créer une parcelle (surface & périmètre vérifiés)
        Parcel parcel = new Parcel("Lot A", List.of(
                new Point("V1", 0, 0, 10, "PAR"),
                new Point("V2", 10, 0, 10, "PAR"),
                new Point("V3", 10, 10, 10, "PAR"),
                new Point("V4", 0, 10, 10, "PAR")
        ));
        TerrainAnalysisService.PolygonMetrics pm = parcel.computeMetrics();
        assertEquals(100.0, pm.area2DM2(), 1e-6);
        assertEquals(40.0, pm.perimeter2DM(), 1e-6);

        // 10. Comparer deux terrains (déblais / remblais séparés)
        List<Triangle> designSurface = List.of(
                new Triangle(new Point("D1", 0, 0, 11.5, "P"), new Point("D2", 20, 0, 11.5, "P"), new Point("D3", 20, 20, 11.5, "P")),
                new Triangle(new Point("D1", 0, 0, 11.5, "P"), new Point("D3", 20, 20, 11.5, "P"), new Point("D4", 0, 20, 11.5, "P"))
        );
        TerrainAnalysisService analysis = new TerrainAnalysisService();
        TerrainAnalysisService.SurfaceComparisonResult comp = analysis.compareSurfaces(tin, designSurface);
        assertTrue(comp.cutVolumeM3() > 0 && comp.fillVolumeM3() > 0);

        // 11 & 13. Enregistrer et réouvrir le projet (résultats & styles restaurés)
        Project project = new Project("Acceptation 13");
        project.loadPoints(points);
        project.setTriangles(tin);
        project.setContours(contours);
        project.setBreaklineDescriptions(java.util.Set.of("CRETE"));
        project.setCustomBreaklines(breaklines);
        project.setAxes(List.of(axis));
        project.setParcels(List.of(parcel));
        project.setComparisonSurfaceName("projet_plateforme.csv");
        project.setComparisonTriangles(designSurface);
        project.getMetadata().setShadingPalette("Écarts ΔZ (TN/Projet)");
        project.getMetadata().setShadingOpacity(0.55);
        project.getMetadata().setUseSmoothing(true);

        FileProjectRepository repo = new FileProjectRepository(tempDir.toString());
        repo.save(project);
        Project reopened = repo.findById(project.getId()).orElseThrow();
        assertEquals(tin.size(), reopened.getTriangles().size());
        assertEquals(contours.size(), reopened.getContours().size());
        assertEquals(1, reopened.getAxes().size());
        assertEquals("Axe Principal", reopened.getAxes().get(0).getName());
        assertEquals(1, reopened.getParcels().size());
        assertEquals(2, reopened.getComparisonTriangles().size());
        assertEquals("Écarts ΔZ (TN/Projet)", reopened.getMetadata().getShadingPalette());
        assertEquals(0.55, reopened.getMetadata().getShadingOpacity(), 1e-6);
        assertTrue(reopened.getMetadata().isUseSmoothing());

        // 12. Exporter un plan PDF & DXF avec géométrie & annotations conservées
        Path pdfOut = tempDir.resolve("plan_complet.pdf");
        new PdfExportService().exportToPdf(
                points, contours, tin, groups, Collections.emptyMap(), Collections.emptySet(),
                breaklines, List.of(axis), List.of(parcel),
                pdfOut.toString(), 500, true, true, true, true, true, true,
                true, "Terrain", 0.7f, "Acceptation 13", "Expert", "A3", true,
                "", "Lambert 93", false, Collections.emptyList(), 0.5, true, 0.3f);
        assertTrue(Files.size(pdfOut) > 1500);

        Path dxfOut = tempDir.resolve("plan_complet.dxf");
        new ExportService().export(points, contours, tin, groups, Collections.emptySet(),
                breaklines, List.of(axis), List.of(parcel), true, dxfOut.toString());
        String dxfText = Files.readString(dxfOut);
        assertTrue(dxfText.contains("RUPTURES"));
        assertTrue(dxfText.contains("AXES_PK"));
        assertTrue(dxfText.contains("PK 0+000.00"));
        assertTrue(dxfText.contains("PARCELLES_TEXT"));
        assertTrue(dxfText.contains("S=100.00m2"));
    }

    @Test
    void surfaceModelingEngineHandlesBoundariesHolesEditsAndReconstruction(@TempDir Path tempDir) throws Exception {
        // Grille [0..20] x [0..20] + point lointain à (60, 10) hors limite
        List<Point> pts = new java.util.ArrayList<>();
        Point p00 = new Point("S1", 0, 0, 10.0, "TN");
        Point p20 = new Point("S2", 20, 0, 14.0, "TN");
        Point p22 = new Point("S3", 20, 20, 18.0, "TN");
        Point p02 = new Point("S4", 0, 20, 14.0, "TN");
        Point pFar = new Point("FAR", 60, 10, 10.0, "TN");
        pts.addAll(List.of(p00, p20, p22, p02, pFar));

        // Limite extérieure restreinte au carré [0..20] x [0..20]
        List<Point> outerBoundary = List.of(p00, p20, p22, p02);
        // Trou central (bâtiment) [7..13] x [7..13]
        List<Point> hole = List.of(
                new Point("H1", 7, 7, 13.0, "BATI"),
                new Point("H2", 13, 7, 14.0, "BATI"),
                new Point("H3", 13, 13, 15.0, "BATI"),
                new Point("H4", 7, 13, 14.0, "BATI")
        );

        SurfaceModelingService engine = new SurfaceModelingService(new TriangulationService(), new ContourService());
        SurfaceModelingService.SurfaceBuildResult initial = engine.buildSurface(
                new SurfaceModelingService.SurfaceSpec(
                        pts, 0.0, Collections.emptyList(), outerBoundary, List.of(hole),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptyMap(), 0.5));

        assertTrue(initial.clippedByBoundaryCount() > 0, "Les triangles hors limite doivent être exclus");
        assertTrue(initial.excludedByHolesCount() > 0, "Les triangles dans le trou doivent être exclus");
        assertFalse(initial.contours().isEmpty(), "Des courbes de niveau doivent être générées autour du trou");
        for (Triangle t : initial.triangles()) {
            double cx = (t.getP1().getX() + t.getP2().getX() + t.getP3().getX()) / 3.0;
            double cy = (t.getP1().getY() + t.getP2().getY() + t.getP3().getY()) / 3.0;
            assertTrue(cx <= 20.0 + 1e-6, "Aucun triangle ne doit dépasser la limite extérieure");
            assertFalse(SurfaceModelingService.containsPoint2D(hole, cx, cy), "Aucun triangle ne doit subsister dans le trou");
        }

        // Édition de surface : basculement d'arête sur un losange convexe [p00, p20, p22, p02] sans trou
        List<Point> square = List.of(p00, p20, p22, p02);
        SurfaceModelingService.SurfaceBuildResult sqRes = engine.buildSurface(
                new SurfaceModelingService.SurfaceSpec(
                        square, 0.0, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptyMap(), 0.5));
        assertEquals(2, sqRes.triangles().size());

        // Trouver l'arête diagonale partagée et l'inverser lors d'une reconstruction
        Triangle sq0 = sqRes.triangles().get(0);
        String diagKey = null;
        for (String candidate : List.of(
                SurfaceModelingService.edgeKey(sq0.getP1(), sq0.getP2()),
                SurfaceModelingService.edgeKey(sq0.getP2(), sq0.getP3()),
                SurfaceModelingService.edgeKey(sq0.getP3(), sq0.getP1()))) {
            List<Triangle> probe = new java.util.ArrayList<>(sqRes.triangles());
            if (SurfaceModelingService.applyEdgeSwap(probe, candidate)) {
                diagKey = candidate;
                break;
            }
        }
        assertNotNull(diagKey, "Une arête intérieure convexe doit pouvoir être inversée");

        SurfaceModelingService.SurfaceBuildResult swappedRes = engine.buildSurface(
                new SurfaceModelingService.SurfaceSpec(
                        square, 0.0, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                        java.util.Set.of(diagKey), Collections.emptySet(), Collections.emptyMap(), 0.5));
        assertEquals(1, swappedRes.swappedEdgesApplied());

        // Suppression manuelle d'un triangle persistée lors de la reconstruction
        String deletedKey = SurfaceModelingService.triangleKey(swappedRes.triangles().get(0));
        SurfaceModelingService.SurfaceBuildResult delRes = engine.buildSurface(
                new SurfaceModelingService.SurfaceSpec(
                        square, 0.0, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                        java.util.Set.of(diagKey), java.util.Set.of(deletedKey), Collections.emptyMap(), 0.5));
        assertEquals(1, delRes.manuallyDeletedCount());
        assertEquals(1, delRes.triangles().size());

        // Persistance JSON des limites, trous et éditions de surface
        Project project = new Project("Phase 3 Surface Modeling");
        project.loadPoints(pts);
        project.setOuterBoundary(outerBoundary);
        project.setHolePolygons(List.of(hole));
        project.setSwappedEdgeKeys(java.util.Set.of(diagKey));
        project.setDeletedTriangleKeys(java.util.Set.of(deletedKey));

        FileProjectRepository repo = new FileProjectRepository(tempDir.toString());
        repo.save(project);
        Project loaded = repo.findById(project.getId()).orElseThrow();
        assertEquals(4, loaded.getOuterBoundary().size());
        assertEquals(1, loaded.getHolePolygons().size());
        assertTrue(loaded.getSwappedEdgeKeys().contains(diagKey));
        assertTrue(loaded.getDeletedTriangleKeys().contains(deletedKey));
    }

    @Test
    void qaAuditContinuousDxfPolylinesAndGisExportsWork(@TempDir Path tempDir) throws Exception {
        // 1. Audit QA/QC : doublon XY avec ΔZ + pic aberrant Z au centre + triangle effilé
        List<Point> pts = List.of(
                new Point("C1", 0, 0, 10.0, "TN"),
                new Point("C2", 20, 0, 10.0, "TN"),
                new Point("C3", 20, 20, 10.0, "TN"),
                new Point("C4", 0, 20, 10.0, "TN"),
                new Point("SPIKE", 10, 10, 28.0, "ERR"), // Outlier +18m vs voisins à 10m
                new Point("C1_DUP", 0.002, 0.001, 10.8, "DUP"), // Doublon XY < 1cm
                new Point("SLV", 10, 0.05, 10.0, "TN") // Crée des triangles effilés (< 5°)
        );
        TriangulationService triService = new TriangulationService();
        List<Triangle> tris = triService.triangulate(pts);

        TerrainQaService qa = new TerrainQaService();
        TerrainQaService.QaReport report = qa.audit(pts, tris, 2.0, 5.0);
        assertEquals(1, report.duplicates().size());
        assertEquals("C1_DUP", report.duplicates().get(0).duplicate().getId());
        assertEquals(1, report.outliers().size());
        assertEquals("SPIKE", report.outliers().get(0).point().getId());
        assertTrue(report.outliers().get(0).deviationZ() > 10.0);
        assertFalse(report.slivers().isEmpty());

        // 2. Courbes continues POLYLINE dans DXF
        List<ContourSegment> contours = new ContourService().generateContours(tris, Collections.emptyMap(), 2.0);
        Path dxfPath = tempDir.resolve("polylines.dxf");
        new ExportService().export(pts, contours, tris, Collections.emptyMap(), Collections.emptySet(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), true, dxfPath.toString());
        String dxfContent = Files.readString(dxfPath);
        assertTrue(dxfContent.contains("\nPOLYLINE\n"));
        assertTrue(dxfContent.contains("\nVERTEX\n"));
        assertTrue(dxfContent.contains("\nSEQEND\n"));

        // 3. Export SIG GeoJSON & KML en WGS84
        AlignmentAxis axis = new AlignmentAxis("Axe 1", List.of(pts.get(0), pts.get(2)));
        Parcel parcel = new Parcel("Parcelle 1", List.of(pts.get(0), pts.get(1), pts.get(2), pts.get(3)));
        GisExportService gis = new GisExportService();

        Path geojsonPath = tempDir.resolve("plan.geojson");
        gis.exportGeoJson(pts, contours, Collections.emptyList(), List.of(axis), List.of(parcel),
                48.8584, 2.2945, 0.0, geojsonPath.toString());
        String geoJson = Files.readString(geojsonPath);
        assertTrue(geoJson.contains("\"FeatureCollection\""));
        assertTrue(geoJson.contains("\"PARCELLES\""));
        assertTrue(geoJson.contains("\"AXES\""));

        Path kmlPath = tempDir.resolve("plan.kml");
        gis.exportKml(pts, contours, Collections.emptyList(), List.of(axis), List.of(parcel),
                48.8584, 2.2945, 0.0, "Levé GIS Test", kmlPath.toString());
        String kml = Files.readString(kmlPath);
        assertTrue(kml.contains("<kml"));
        assertTrue(kml.contains("<Polygon>"));
        assertTrue(kml.contains("Parcelle 1"));
    }

    @Test
    void professionalDraftingBlocksCotationsCartoucheLayoutsAndTablesWork(@TempDir Path tempDir) throws Exception {
        // 1. Blocs topographiques & Styles de dessin
        assertEquals(TopoBlockType.BORNE, TopoBlockType.fromDescription("BORNE"));
        assertEquals(TopoBlockType.REGARD, TopoBlockType.fromDescription("REGARD_EP"));
        assertEquals(TopoBlockType.ARBRE, TopoBlockType.fromDescription("ARBRE"));
        assertEquals(TopoBlockType.REPERE, TopoBlockType.fromDescription("REPERE_NGF"));
        assertTrue(DraftingStyle.values().length >= 4);

        List<Point> pts = List.of(
                new Point("B1", 0, 0, 10.0, "BORNE"),
                new Point("R1", 20, 0, 10.5, "REGARD"),
                new Point("A1", 20, 20, 12.0, "ARBRE"),
                new Point("N1", 0, 20, 11.0, "REPERE_NGF")
        );
        List<Triangle> tris = new TriangulationService().triangulate(pts);
        List<ContourSegment> contours = new ContourService().generateContours(tris, Collections.emptyMap(), 0.5);

        // 2. Cotation CAO
        DimensionAnnotation dim = new DimensionAnnotation("Facade Sud", 0, 0, 10.0, 20, 0, 10.5);
        assertEquals(20.0, dim.getDistance2D(), 1e-6);
        assertEquals(0.5, dim.getDeltaZ(), 1e-6);
        assertTrue(dim.getFormattedText().contains("20.00m"));

        // 3. Export DXF avec SECTION BLOCKS, INSERT et calque COTATIONS
        Path dxfPath = tempDir.resolve("drafting.dxf");
        new ExportService().export(pts, contours, tris, Collections.emptyMap(), Collections.emptySet(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), List.of(dim), true, dxfPath.toString());
        String dxfText = Files.readString(dxfPath);
        assertTrue(dxfText.contains("BLOCKS"));
        assertTrue(dxfText.contains("BLK_BORNE"));
        assertTrue(dxfText.contains("INSERT"));
        assertTrue(dxfText.contains("COTATIONS"));
        assertTrue(dxfText.contains("Facade Sud"));

        // 4. Layout PDF A2 avec Cartouche pro, Blocs, Cotations, Table de Volumes & Table de Points paginée
        TerrainAnalysisService analysis = new TerrainAnalysisService();
        TerrainAnalysisService.TerrainStats stats = analysis.computeStats(pts, tris);
        TerrainAnalysisService.EarthworkResult ew = analysis.computeEarthwork(tris, 10.8);
        PdfExportService.DraftingOptions opts = new PdfExportService.DraftingOptions(
                "Commune Alpha", "PLN-2026-07", "B", "Plan d'execution valide",
                true, true, true, true, stats, ew, null, List.of(dim));

        Path pdfLayout = tempDir.resolve("layout_a2.pdf");
        new PdfExportService().exportDraftingPdf(
                pts, contours, tris, Collections.emptyMap(), Collections.emptyMap(), Collections.emptySet(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                pdfLayout.toString(), 200, true, true, true, true, true, true,
                true, "Terrain", 0.6f, "Lotissement Nord", "Cabinet Topo",
                "A2", true, "", "Lambert 93", false, Collections.emptyList(), 0.5, true, 0.3f, opts);
        assertTrue(Files.size(pdfLayout) > 2000);

        try (PDDocument doc = PDDocument.load(pdfLayout.toFile())) {
            assertTrue(doc.getNumberOfPages() >= 2, "La table des points doit generer au moins une page annexe");
            String text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains("PLN-2026-07"));
            assertTrue(text.contains("Commune Alpha"));
            assertTrue(text.contains("TABLE DES VOLUMES"));
            assertTrue(text.contains("TABLE DES POINTS"));
        }

        // 5. Persistance Projet (Cotations + Style + Cartouche + Layouts multiples + Tables)
        Project proj = new Project("Drafting Save");
        proj.loadPoints(pts);
        proj.setDimensions(List.of(dim));
        LayoutSheetConfig l1 = new LayoutSheetConfig("Layout1", "A3", true, 500.0, "TOPO-01");
        assertEquals(420.0, l1.getPaperWidthMm(), 0.01);
        assertEquals(297.0, l1.getPaperHeightMm(), 0.01);

        LayoutSheetConfig l2 = new LayoutSheetConfig("Layout2", "A1", false, 200.0, "TOPO-02");
        l2.setViewportCenterX(125.5);
        l2.setViewportCenterY(340.2);
        l2.setViewportRotationDeg(22.5);
        l2.setViewportLocked(true);
        l2.setViewportW(0.80);
        LayoutSheetConfig l2Copy = l2.copy("Layout2-Copy", "TOPO-03");
        assertEquals(22.5, l2Copy.getViewportRotationDeg(), 0.01);
        assertTrue(l2Copy.isViewportLocked());

        proj.setLayouts(List.of(l1, l2));
        proj.getMetadata().setDraftingStyle(DraftingStyle.PLAN_MASSE.name());
        proj.getMetadata().setClientName("Commune Alpha");
        proj.getMetadata().setPlanNumber("PLN-2026-07");
        proj.getMetadata().setRevision("B");
        proj.getMetadata().setIncludePointTable(true);
        proj.getMetadata().setIncludeVolumeTable(true);

        FileProjectRepository repo = new FileProjectRepository(tempDir.toString());
        repo.save(proj);
        Project reloaded = repo.findById(proj.getId()).orElseThrow();
        assertEquals(1, reloaded.getDimensions().size());
        assertEquals("Facade Sud", reloaded.getDimensions().get(0).getLabel());
        assertEquals(2, reloaded.getLayouts().size());
        LayoutSheetConfig r2 = reloaded.getLayouts().get(1);
        assertEquals("Layout2", r2.getName());
        assertEquals("A1", r2.getPaperSize());
        assertEquals(125.5, r2.getViewportCenterX(), 0.01);
        assertEquals(340.2, r2.getViewportCenterY(), 0.01);
        assertEquals(22.5, r2.getViewportRotationDeg(), 0.01);
        assertTrue(r2.isViewportLocked());
        assertEquals(0.80, r2.getViewportW(), 0.001);
        assertEquals("PLAN_MASSE", reloaded.getMetadata().getDraftingStyle());
        assertEquals("PLN-2026-07", reloaded.getMetadata().getPlanNumber());
    }

    @Test
    void crossSectionsAndLandXmlDxfImportsWork(@TempDir Path tempDir) throws Exception {
        // 1. Profils en travers perpendiculaires à un axe TN + Projet + Export PDF
        List<Point> tnPts = List.of(
                new Point("T1", 0, 0, 10.0, "TN"),
                new Point("T2", 40, 0, 10.0, "TN"),
                new Point("T3", 40, 40, 12.0, "TN"),
                new Point("T4", 0, 40, 12.0, "TN")
        );
        List<Point> prPts = List.of(
                new Point("P1", 0, 0, 11.0, "PR"),
                new Point("P2", 40, 0, 11.0, "PR"),
                new Point("P3", 40, 40, 11.0, "PR"),
                new Point("P4", 0, 40, 11.0, "PR")
        );
        TriangulationService tri = new TriangulationService();
        List<Triangle> tnTris = tri.triangulate(tnPts);
        List<Triangle> prTris = tri.triangulate(prPts);

        AlignmentAxis axis = new AlignmentAxis("Voirie 1", List.of(
                new Point("A0", 20, 5, 10.0, "AXE"),
                new Point("A1", 20, 35, 10.0, "AXE")
        ), 10.0, "#7c3aed");

        ProfileService profSvc = new ProfileService();
        List<ProfileService.CrossSection> sections = profSvc.computeCrossSections(axis, 12.0, tnTris, prTris);
        assertEquals(4, sections.size()); // PK 0, 10, 20, 30
        assertFalse(sections.get(0).tnProfile().samples().isEmpty());
        assertNotNull(sections.get(0).projectProfile());

        Path crossPdf = tempDir.resolve("profils_travers.pdf");
        new PdfExportService().exportCrossSectionsToPdf(sections, "Voirie 1", crossPdf.toString(), "Chantier Route", "Expert");
        assertTrue(Files.size(crossPdf) > 1500);

        // 2. Import LandXML (.xml) : Northing Easting Elev (Y X Z) + Breaklines
        Path xmlPath = tempDir.resolve("surface.xml");
        Files.writeString(xmlPath, """
                <?xml version="1.0" encoding="UTF-8"?>
                <LandXML xmlns="http://www.landxml.org/schema/LandXML-1.2">
                  <Surfaces><Surface name="TN"><Definition surfType="TIN">
                    <Pnts>
                      <P id="1">100.0 200.0 15.25</P>
                      <P id="2">120.0 200.0 16.50</P>
                      <P id="3">120.0 220.0 17.00</P>
                    </Pnts>
                    <Breaklines><Breakline name="Cr1"><PntList3D>100.0 200.0 15.25 120.0 220.0 17.00</PntList3D></Breakline></Breaklines>
                  </Definition></Surface></Surfaces>
                </LandXML>
                """);
        LandXmlDxfImportService importer = new LandXmlDxfImportService();
        LandXmlDxfImportService.ImportResult xmlRes = importer.importFile(xmlPath.toString());
        assertEquals(3, xmlRes.points().size());
        assertEquals(200.0, xmlRes.points().get(0).getX(), 1e-6); // Easting -> X
        assertEquals(100.0, xmlRes.points().get(0).getY(), 1e-6); // Northing -> Y
        assertEquals(15.25, xmlRes.points().get(0).getZ(), 1e-6);
        assertEquals(1, xmlRes.breaklines().size());

        // 3. Round-trip Export DXF -> Import DXF
        Path dxfRoundtrip = tempDir.resolve("roundtrip.dxf");
        new ExportService().export(tnPts, Collections.emptyList(), tnTris, Collections.emptyMap(), Collections.emptySet(), false, dxfRoundtrip.toString());
        LandXmlDxfImportService.ImportResult dxfRes = importer.importFile(dxfRoundtrip.toString());
        assertEquals(4, dxfRes.points().size());
    }
}
