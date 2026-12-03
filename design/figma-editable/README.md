# Écrans Fixi en calques Figma éditables

Fichier Figma : page **« page 2 »** de `fixi` (https://www.figma.com/design/uQf0X6NyaWN4QNhtid1277/fixi?node-id=0-1).

Les 33 écrans de l'application (30 en 1320 × 840 et 3 à la fenêtre minimale 1100 × 720) y sont reconstruits en
**calques natifs modifiables**, pas en images :

- chaque conteneur JavaFX (`VBox`, `HBox`, carte, bouton, champ…) devient un **cadre** nommé d'après ses classes CSS
  (`card kpi-card`, `button primary`…), avec son fond, son rayon, sa bordure intérieure et son ombre portée ;
- les fonds et bordures secondaires deviennent des **rectangles** (rayons par coin, tirets) ;
- tous les textes sont des **textes** en Plus Jakarta Sans, avec la graisse exacte (Regular → ExtraBold) ; les
  paragraphes sont un seul bloc à largeur fixe qui se recompose quand on modifie le texte ;
- les icônes Feather, flèches de listes et graphiques (courbes, barres, sparklines) sont des **vecteurs** ;
- seules les vraies images (logo, mascotte, illustrations des métiers) restent des remplissages d'image.

Les écrans sont rangés en sections : Authentification, Espace client, Espace artisan, Administration,
Portail opérateur, Portail opérateur — fenêtre minimale.

## Fonctionnement

1. `ma.fixi.dev.SvgExporter` parcourt le graphe de scène JavaFX affiché et écrit un SVG en coordonnées de scène
   (régions → rectangles, textes avec la ligne de base mesurée par JavaFX, formes, images, découpes). Les
   informations que l'import SVG de Figma perd (graisse exacte, géométrie des régions, ombres, paragraphes) sont
   placées dans le nom des calques sous la forme `⟦…⟧`.
2. `ScreenshotTour` l'appelle pour chaque écran quand `FIXI_SVG=1` :
   ```bash
   FIXI_SVG=1 FIXI_SCREENSHOTS=/tmp/fixi-svg mvn javafx:run
   FIXI_SVG=1 FIXI_WINDOW_SIZE=1100x720 FIXI_SCREENSHOTS=/tmp/fixi-svg-min mvn javafx:run
   ```
   Pendant l'export, ne pas laisser le pointeur sur la fenêtre : un état de survol serait capturé.
3. Les SVG sont importés dans Figma (outil `upload_assets` du serveur MCP Figma, ou glisser-déposer), puis
   `postprocess.js` est exécuté sur chaque cadre importé (outil `use_figma`, Plugin API) avec
   `const JOBS = [{ id, name, x, y }]` en tête : il transforme les calques marqués en cadres, rectangles et textes
   natifs, puis retire les marqueurs.

## Fidélité mesurée

Chaque cadre Figma a été exporté à l'échelle 1 et comparé pixel par pixel à la capture JavaFX prise au même
instant que le SVG.

- « Pixels ≠ » : part des pixels dont une composante diffère de plus de 8/255. Il s'agit presque uniquement du
  lissage des bords des lettres : JavaFX et Figma ne rastérisent pas le texte de la même façon.
- « Écart réel » : pixels sans équivalent (écart > 40/255) dans un voisinage de 1 px. Le reste correspond à une
  dérive inférieure au pixel dans les mots longs (avance des glyphes légèrement différente entre les deux moteurs).
  Aucun fond, bordure, couleur, icône ou bloc n'est déplacé.

| Écran | Pixels ≠ (>8/255) | Écart réel (tolérance 1 px) |
|---|---:|---:|
| 01-login | 2.76 % | 0.17 % |
| 02-register | 2.92 % | 0.20 % |
| 02b-register-errors | 3.34 % | 0.23 % |
| 03-client-home | 3.73 % | 0.24 % |
| 04-search | 3.88 % | 0.37 % |
| 05-artisan-profile | 2.65 % | 0.22 % |
| 06-requests | 3.81 % | 0.26 % |
| 06b-request-to-validate | 4.11 % | 0.29 % |
| 06c-confirm-dialog | 3.76 % | 0.09 % |
| 07-new-request | 3.48 % | 0.20 % |
| 07b-new-request-errors | 4.07 % | 0.23 % |
| 08-messages | 2.80 % | 0.19 % |
| 09-profile | 1.88 % | 0.13 % |
| 10-artisan-dashboard | 3.71 % | 0.29 % |
| 11-artisan-requests | 2.02 % | 0.14 % |
| 12-agenda-placeholder | 1.50 % | 0.12 % |
| 13-admin-trades | 2.10 % | 0.22 % |
| 13b-admin-edit | 2.17 % | 0.22 % |
| 14-operator-overview | 3.23 % | 0.27 % |
| 14b-operator-overview-middle | 3.40 % | 0.26 % |
| 14c-operator-overview-bottom | 3.73 % | 0.28 % |
| 14d-operator-chart-hover | 3.71 % | 0.29 % |
| 14e-operator-advanced-filters | 3.10 % | 0.13 % |
| 14f-operator-overview-filtered | 3.38 % | 0.27 % |
| 15-operator-activity | 4.66 % | 0.38 % |
| 15b-operator-activity-detail | 3.88 % | 0.15 % |
| 16-operator-exports | 3.65 % | 0.23 % |
| 16b-operator-exports-history | 4.21 % | 0.29 % |
| 16c-operator-exports-history-list | 4.50 % | 0.41 % |
| 17-operator-profile | 1.85 % | 0.15 % |
| 1100×720 · 14-operator-overview | 2.92 % | 0.27 % |
| 1100×720 · 14c-operator-overview-bottom | 3.32 % | 0.28 % |
| 1100×720 · 15-operator-activity | 4.63 % | 0.42 % |

Moyenne : 3,3 % de pixels de bord différents, 0,24 % d'écart réel (maximum 0,42 %).

La page « Fixi — Interface (copie pixel-perfect) » (dossier `design/figma-import`) reste la référence raster
identique au pixel près ; cette page-ci est la version éditable.
