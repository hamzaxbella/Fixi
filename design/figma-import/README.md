# Import pixel-perfect des écrans dans Figma

Plugin Figma local : il crée une page **« Fixi — Interface (copie pixel-perfect) »** à partir des captures réelles
de l'application JavaFX (`docs/screenshots`), puis **prouve** que chaque cadre Figma est identique au pixel près
à sa capture.

## Ce que crée le plugin

| Section | Écrans |
|---|---|
| 1 · Authentification | connexion, inscription, erreurs |
| 2 · Espace client | accueil, recherche, profil artisan, demandes, nouvelle demande, messages, profil |
| 3 · Espace artisan | tableau de bord, demandes reçues, agenda |
| 4 · Administration | métiers (liste, modification) |
| 5 · Portail opérateur | vue d'ensemble, survol, filtres avancés, vue filtrée, interventions, fiche, exports, profil |
| 6 · Portail opérateur — 1100 × 720 | mise en page étroite (fenêtre minimale) |
| 7 · Preuve de fidélité | tableau : écran, fichier, taille, SHA-256, pixels différents, résultat |

Chaque écran est un cadre à la taille exacte de la capture (1320 × 840 ou 1100 × 720), nommé
`01 · Connexion`, `14 · Vue d'ensemble — indicateurs clés`… et rempli par l'image d'origine à l'échelle 1:1.

## Lancer l'import

1. Ouvrir le fichier Figma voulu dans **Figma Desktop**.
2. Menu **Plugins → Development → Import plugin from manifest…** et choisir `design/figma-import/manifest.json`.
3. Lancer **Plugins → Development → Fixi — import pixel-perfect**, puis **Importer dans Figma et vérifier**.

## La preuve

Après l'import, le plugin ré-exporte chaque cadre depuis Figma (PNG, échelle 1) et le compare pixel par pixel
(R, G, B, A) à la capture d'origine. Il recalcule aussi l'empreinte SHA-256 de chaque capture et la compare à
`screens.sha256.json`. Le résultat est écrit sur la page (section 7) et peut être copié en JSON.
« 33 / 33 identiques, 0 pixel différent » signifie que la page Figma est une copie exacte de l'interface.

## Mettre à jour après un changement d'interface

```bash
FIXI_SCREENSHOTS=docs/screenshots mvn javafx:run    # recapture tous les écrans (mode démonstration)
python3 design/figma-import/build.py                # régénère ui.html et screens.sha256.json
```

`ui.html` est généré (captures intégrées, environ 6 Mo) : ne pas le modifier à la main, modifier
`ui.template.html`.

Remarque : ce sont des copies **raster** exactes, pas des calques vectoriels éditables. Elles servent de
référence fidèle pour la conception ; pour retoucher un écran dans Figma, dessiner par-dessus le cadre.
