package org.elge.spaceup.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.Properties;
import java.util.function.DoubleConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Checks for application updates (GitHub Releases API or custom JSON manifest),
 * downloads the release asset, and launches an automatic in-place update on Windows.
 */
public class UpdateService {

    public record UpdateInfo(
            String version,
            String downloadUrl,
            String releasePageUrl,
            String notes,
            boolean updateAvailable
    ) {}

    public record UpdateConfig(String githubRepo, String manifestUrl) {
        public boolean isConfigured() {
            return (manifestUrl != null && !manifestUrl.isBlank())
                    || (githubRepo != null && !githubRepo.isBlank() && githubRepo.contains("/"));
        }
    }

    public static final String DEFAULT_GITHUB_REPO = "Wenky30/Point-Courbe-Altitude";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Path configFile;

    public UpdateService() {
        this(Paths.get(System.getProperty("user.home"), ".spaceup", "update.properties"));
    }

    public UpdateService(Path configFile) {
        this.configFile = configFile;
    }

    public UpdateConfig loadConfig() {
        String sysRepo = System.getProperty("tcg.update.repo", "");
        String sysManifest = System.getProperty("tcg.update.manifest.url", "");
        if (!sysRepo.isBlank() || !sysManifest.isBlank()) {
            return new UpdateConfig(sysRepo.trim(), sysManifest.trim());
        }
        if (configFile != null && Files.exists(configFile)) {
            Properties props = new Properties();
            try (InputStream is = Files.newInputStream(configFile)) {
                props.load(is);
                String repo = props.getProperty("update.repo", "").trim();
                String manifest = props.getProperty("update.manifest.url", "").trim();
                if (!repo.isBlank() || !manifest.isBlank()) {
                    return new UpdateConfig(repo, manifest);
                }
            } catch (IOException ignored) {
                // Fall back to default repo
            }
        }
        return new UpdateConfig(DEFAULT_GITHUB_REPO, "");
    }

    public void saveConfig(UpdateConfig config) throws IOException {
        if (configFile == null) return;
        if (configFile.getParent() != null) {
            Files.createDirectories(configFile.getParent());
        }
        Properties props = new Properties();
        props.setProperty("update.repo", config.githubRepo() != null ? config.githubRepo().trim() : "");
        props.setProperty("update.manifest.url", config.manifestUrl() != null ? config.manifestUrl().trim() : "");
        try (OutputStream os = Files.newOutputStream(configFile)) {
            props.store(os, "TCG Topographic Generator Update Configuration");
        }
    }

    /**
     * Checks the configured GitHub repository or JSON manifest for a newer version.
     */
    public UpdateInfo checkForUpdate(String currentVersion) throws IOException {
        UpdateConfig config = loadConfig();
        if (!config.isConfigured()) {
            throw new IllegalStateException("Aucune source de mise à jour configurée (dépôt GitHub owner/repo ou URL manifest).");
        }
        if (config.manifestUrl() != null && !config.manifestUrl().isBlank()) {
            String json = fetchText(config.manifestUrl());
            return parseManifestJson(json, currentVersion);
        }
        String apiUrl = "https://api.github.com/repos/" + config.githubRepo().trim() + "/releases/latest";
        String json = fetchText(apiUrl);
        return parseGitHubReleaseJson(json, currentVersion);
    }

    public UpdateInfo parseGitHubReleaseJson(String json, String currentVersion) throws IOException {
        JsonNode root = MAPPER.readTree(json);
        String tag = root.path("tag_name").asText("");
        String cleanVersion = normalizeVersion(tag);
        if (cleanVersion.isEmpty()) {
            throw new IOException("Réponse GitHub invalide : tag_name manquant.");
        }
        String htmlUrl = root.path("html_url").asText("");
        String body = root.path("body").asText("");
        String downloadUrl = selectWindowsAssetUrl(root.path("assets")).orElse(htmlUrl);
        boolean newer = isNewerVersion(cleanVersion, currentVersion);
        return new UpdateInfo(cleanVersion, downloadUrl, htmlUrl, body, newer);
    }

    public UpdateInfo parseManifestJson(String json, String currentVersion) throws IOException {
        JsonNode root = MAPPER.readTree(json);
        String version = normalizeVersion(root.path("version").asText(""));
        if (version.isEmpty()) {
            throw new IOException("Manifest invalide : champ 'version' manquant.");
        }
        String downloadUrl = root.path("downloadUrl").asText("");
        String pageUrl = root.path("releasePageUrl").asText(downloadUrl);
        String notes = root.path("notes").asText("");
        boolean newer = isNewerVersion(version, currentVersion);
        return new UpdateInfo(version, downloadUrl, pageUrl, notes, newer);
    }

    private Optional<String> selectWindowsAssetUrl(JsonNode assets) {
        if (!assets.isArray()) return Optional.empty();
        String zipCandidate = null;
        for (JsonNode asset : assets) {
            String name = asset.path("name").asText("").toLowerCase();
            String url = asset.path("browser_download_url").asText("");
            if (url.isBlank()) continue;
            if (name.endsWith(".exe")) {
                return Optional.of(url);
            }
            if (name.endsWith(".zip") && name.contains("win")) {
                zipCandidate = url;
            } else if (zipCandidate == null && name.endsWith(".zip")) {
                zipCandidate = url;
            }
        }
        return Optional.ofNullable(zipCandidate);
    }

    /**
     * Compares dotted semantic versions (e.g. "1.0.1" > "1.0.0", "v1.10.0" > "1.2.0").
     */
    public static boolean isNewerVersion(String remoteVersion, String currentVersion) {
        int[] remote = parseVersionParts(remoteVersion);
        int[] current = parseVersionParts(currentVersion);
        int len = Math.max(remote.length, current.length);
        for (int i = 0; i < len; i++) {
            int r = i < remote.length ? remote[i] : 0;
            int c = i < current.length ? current[i] : 0;
            if (r != c) return r > c;
        }
        return false;
    }

    private static String normalizeVersion(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.startsWith("v") || trimmed.startsWith("V")) {
            trimmed = trimmed.substring(1);
        }
        int dash = trimmed.indexOf('-');
        return dash > 0 ? trimmed.substring(0, dash) : trimmed;
    }

    private static int[] parseVersionParts(String raw) {
        String norm = normalizeVersion(raw);
        if (norm.isEmpty()) return new int[]{0};
        String[] parts = norm.split("\\.");
        int[] nums = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                nums[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (NumberFormatException e) {
                nums[i] = 0;
            }
        }
        return nums;
    }

    public Path downloadUpdate(String downloadUrl, DoubleConsumer progressCallback) throws IOException {
        if (downloadUrl == null || downloadUrl.isBlank()) {
            throw new IOException("URL de téléchargement vide.");
        }
        String fileName = downloadUrl.toLowerCase().endsWith(".exe")
                ? "Point-Courbe-Altitude-Setup.exe"
                : "Point-Courbe-Altitude-update.zip";
        Path tempDir = Files.createTempDirectory("tcg-update-");
        Path destFile = tempDir.resolve(fileName);

        HttpURLConnection conn = openConnection(downloadUrl);
        int status = conn.getResponseCode();
        if (status >= 300 && status < 400) {
            String redirect = conn.getHeaderField("Location");
            if (redirect != null && !redirect.isBlank()) {
                conn.disconnect();
                conn = openConnection(redirect);
                status = conn.getResponseCode();
            }
        }
        if (status != 200) {
            throw new IOException("Échec du téléchargement (HTTP " + status + ")");
        }

        long totalBytes = conn.getContentLengthLong();
        try (InputStream in = conn.getInputStream();
             OutputStream out = Files.newOutputStream(destFile)) {
            byte[] buffer = new byte[8192];
            long downloaded = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                downloaded += read;
                if (progressCallback != null && totalBytes > 0) {
                    progressCallback.accept(Math.min(1.0, (double) downloaded / totalBytes));
                }
            }
        } finally {
            conn.disconnect();
        }
        if (progressCallback != null) {
            progressCallback.accept(1.0);
        }
        return destFile;
    }

    /**
     * Applies a downloaded .exe installer or .zip portable app-image update.
     * Returns true if the application should immediately exit to complete replacement.
     */
    public boolean applyDownloadedUpdate(Path downloadedFile) throws IOException {
        String name = downloadedFile.getFileName().toString().toLowerCase();
        if (name.endsWith(".exe")) {
            new ProcessBuilder(downloadedFile.toAbsolutePath().toString()).start();
            return true;
        }
        if (name.endsWith(".zip")) {
            Path extractDir = downloadedFile.getParent().resolve("extracted");
            unzip(downloadedFile, extractDir);

            Optional<Path> appRootOpt = detectInstalledAppDirectory();
            if (appRootOpt.isPresent() && Files.isWritable(appRootOpt.get())) {
                Path appRoot = appRootOpt.get();
                Path sourceRoot = resolveZipPayloadRoot(extractDir);
                launchWindowsZipSwapScript(sourceRoot, appRoot, ProcessHandle.current().pid());
                return true;
            }
            return false;
        }
        return false;
    }

    private Optional<Path> detectInstalledAppDirectory() {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path exe = Paths.get(appPath);
            if (Files.exists(exe) && exe.getParent() != null) {
                return Optional.of(exe.getParent());
            }
        }
        return Optional.empty();
    }

    private Path resolveZipPayloadRoot(Path extractDir) throws IOException {
        Path nested = extractDir.resolve("Point-Courbe-Altitude");
        if (Files.isDirectory(nested)) {
            return nested;
        }
        return extractDir;
    }

    private void launchWindowsZipSwapScript(Path sourceDir, Path targetDir, long currentPid) throws IOException {
        Path script = sourceDir.getParent().resolve("apply_update.ps1");
        String exePath = targetDir.resolve("Point-Courbe-Altitude.exe").toAbsolutePath().toString();
        String ps = String.join("\r\n",
                "param([int]$PidToWait, [string]$Src, [string]$Dst, [string]$Exe)",
                "try { Wait-Process -Id $PidToWait -ErrorAction SilentlyContinue } catch {}",
                "Start-Sleep -Milliseconds 800",
                "Copy-Item -Path (Join-Path $Src '*') -Destination $Dst -Recurse -Force",
                "if (Test-Path $Exe) { Start-Process -FilePath $Exe }"
        );
        Files.writeString(script, ps, StandardCharsets.UTF_8);

        new ProcessBuilder(
                "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
                "-File", script.toAbsolutePath().toString(),
                "-PidToWait", String.valueOf(currentPid),
                "-Src", sourceDir.toAbsolutePath().toString(),
                "-Dst", targetDir.toAbsolutePath().toString(),
                "-Exe", exePath
        ).start();
    }

    private void unzip(Path zipFile, Path destDir) throws IOException {
        Files.createDirectories(destDir);
        Path normalizedDest = destDir.toAbsolutePath().normalize();
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                Path target = normalizedDest.resolve(entry.getName()).normalize();
                if (!target.startsWith(normalizedDest)) {
                    throw new IOException("Entrée ZIP hors répertoire cible : " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.copy(zis, target, StandardCopyOption.REPLACE_EXISTING);
                }
                zis.closeEntry();
            }
        }
    }

    private String fetchText(String url) throws IOException {
        HttpURLConnection conn = openConnection(url);
        try {
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code + " lors de la vérification sur " + url);
            }
            try (InputStream is = conn.getInputStream()) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    private HttpURLConnection openConnection(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setRequestProperty("User-Agent", "TCG-Topographic-Generator/1.0");
        conn.setRequestProperty("Accept", "application/vnd.github+json, application/json, application/octet-stream");
        return conn;
    }
}
