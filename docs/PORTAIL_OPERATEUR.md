# Portail opérateur (interface seule)

Espace de pilotage de la plateforme : indicateurs clés, graphiques, filtres avancés et exports de documents.
**Aucun service serveur n'a été ajouté** : les chiffres viennent d'un jeu de démonstration généré côté écran
(`ma.fixi.view.operator.OpsDataset`, graine fixe, deux ans d'historique).

## Accès

```bash
FIXI_MODE=demo mvn javafx:run
```

Sur l'écran de connexion, cliquer **Opérateur** (compte `operateur@fixi.ma`, mot de passe `fixi1234`).
Sans `FIXI_MODE=demo`, l'application reste branchée sur MySQL comme avant ; le rôle `OPERATOR` n'existe pas
encore dans la table `user_role` (voir « Pour brancher le serveur »).

## Écrans

| Menu | Contenu |
|---|---|
| Vue d'ensemble | période (7 j, 30 j, 90 j, 12 mois), ville, métier, filtres avancés ; 6 indicateurs comparés à la période précédente avec mini-courbe ; évolution des demandes, répartition par statut, volume d'affaires, demandes par métier, entonnoir de conversion, performance par ville |
| Interventions | panneau de filtres avancés (dates, recherche, villes, métiers, statuts, urgence, type de client, montant, note, artisans vérifiés), synthèse, tableau trié, fiche détaillée (double-clic), export CSV / PDF |
| Exports | périmètre (filtres courants), 4 modèles de documents en PDF ou CSV, historique de la session |

Les filtres sont partagés entre les trois pages. Sous 1000 px de largeur utile, la vue d'ensemble passe sur
2 colonnes et le panneau de filtres des interventions s'ouvre en dialogue.

## Exports

- **CSV** : séparateur `;`, BOM UTF-8, décimales françaises — s'ouvre directement dans Excel.
- **PDF** : A4 portrait, pages mises en page avec les composants de l'application puis assemblées par
  `PdfWriter` (sans dépendance ajoutée). La liste des interventions en PDF est limitée à 300 lignes (le CSV
  contient tout).

## Pour brancher le serveur

1. Ajouter `OPERATOR` à l'énumération `user_role.role_code` (`db/schema.sql`) et créer un compte opérateur.
2. Créer un service d'analyse qui renvoie des `OpsRecord` (ou directement les agrégats d'`OpsAnalytics`)
   et remplacer l'appel à `OpsDataset.generate` dans `OpsState.records()`.

## Code

| Paquet | Rôle |
|---|---|
| `ma.fixi.view.operator` | données de démonstration, filtre, calculs, exports, panneau de filtres |
| `ma.fixi.view.chart` | courbes, histogramme, barres classées, barre segmentée, entonnoir, mini-courbes |
| `ma.fixi.controller.Ops*Controller` | les trois pages |

Couleurs des graphiques : violet Fixi puis orange, turquoise, jaune, rose (ordre fixe), palette vérifiée
pour le contraste et le daltonisme.
