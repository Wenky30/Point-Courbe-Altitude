# Topographic Contour Generator (Point-Courbe-Altitude)

Application desktop JavaFX 21 de traitement topographique : import de semis de points, triangulation de Delaunay (JTS), génération de courbes de niveau, vue 3D, mesure, géoréférencement OSM et exports PDF/DXF/Carnet d'interpolation.

## Prérequis

* **JDK 21** (avec `jpackage` inclus)
* **Maven 3.9+**
* *(Optionnel)* **WiX Toolset** (`wix` / `candle` + `light`) pour générer un installateur Windows `.exe` unique (sinon `build_exe.bat` produit un dossier portable autonome via `jpackage --type app-image`).

## Lancer en développement

```bash
mvn clean javafx:run
```

## Exécuter les tests

```bash
mvn test
```

## Générer le package et l'installateur Windows (`.exe`)

Exécuter depuis une invite de commande Windows standard :

```bat
build_exe.bat
```

Le résultat est généré dans `output_exe\Point-Courbe-Altitude\` (et un installateur `output_exe\Point-Courbe-Altitude-Setup-*.exe` si **Inno Setup 6** ou **WiX Toolset v3** est installé).
Sur GitHub Actions ([ci.yml](.github/workflows/ci.yml)), chaque push de tag `v*` génère et publie automatiquement les deux fichiers (`Point-Courbe-Altitude-win64.zip` et `Point-Courbe-Altitude-Setup-<version>.exe`) dans **GitHub Releases**.

## Raccourcis principaux

* `Ctrl+O` : Importer un fichier de points (`.csv`, `.txt`, `.xyz`, `.pts`, `.asc`, `.dat`)
* `Ctrl+Shift+O` / `Ctrl+S` : Ouvrir / Enregistrer un projet (`.tcg.json`)
* `Ctrl+Z` / `Ctrl+Y` : Annuler / Rétablir une modification de point
* `Ctrl+E` : Zoom Étendu
* `Ctrl+P` / `Ctrl+D` : Exporter en PDF / DXF
* `Ctrl+Clic` : Inspecter une arête TIN | `Shift+Clic` : Inspecter un nœud d'interpolation

## Logs applicatifs

En mode desktop installé, les logs sont enregistrés dans `%USERPROFILE%\.spaceup\logs\tcg.log`.
