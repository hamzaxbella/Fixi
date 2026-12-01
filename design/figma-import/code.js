// Fixi — import pixel-perfect des écrans JavaFX dans Figma, avec preuve de fidélité.
//
// 1. L'interface (ui.html) envoie les captures PNG réelles (1x) et leur organisation (screens.json).
// 2. Le plugin crée une page, une section par espace et un cadre par écran, à la taille exacte de la
//    capture, rempli par l'image d'origine (échelle 1:1, coordonnées entières : aucun rééchantillonnage).
// 3. Chaque cadre est ré-exporté par Figma en PNG 1x et renvoyé à l'interface, qui le compare pixel par
//    pixel à la capture d'origine. Le résultat est écrit sur la page (« Preuve de fidélité »).

figma.showUI(__html__, { width: 480, height: 620, themeColors: true });

const COLS = 4;
const GAP_X = 120;
const GAP_Y = 140;
const CAPTION_H = 72;
const PAD = 120;
const SECTION_GAP = 240;

/** Cadres créés pendant cet import : { file, frameId, title, id, width, height, sha256 }. */
let created = [];
let currentPage = null;
let nextY = 0;

figma.ui.onmessage = async (msg) => {
  try {
    if (msg.type === 'import') {
      await importScreens(msg);
    } else if (msg.type === 'verified') {
      await writeProof(msg);
    } else if (msg.type === 'close') {
      figma.closePlugin();
    }
  } catch (e) {
    figma.ui.postMessage({ type: 'error', message: String((e && e.stack) || e) });
  }
};

async function fonts() {
  await Promise.all([
    figma.loadFontAsync({ family: 'Inter', style: 'Regular' }),
    figma.loadFontAsync({ family: 'Inter', style: 'Medium' }),
    figma.loadFontAsync({ family: 'Inter', style: 'Bold' }),
  ]);
}

function text(chars, size, style, color) {
  const t = figma.createText();
  t.fontName = { family: 'Inter', style: style || 'Regular' };
  t.fontSize = size;
  t.characters = chars;
  t.fills = [{ type: 'SOLID', color: color || { r: 0.106, g: 0.078, b: 0.188 } }];
  return t;
}

async function importScreens(msg) {
  await fonts();
  await figma.loadAllPagesAsync();

  let name = msg.pageName;
  if (figma.root.children.some((p) => p.name === name)) {
    name = msg.pageName + ' — ' + msg.generatedAt;
  }
  currentPage = figma.createPage();
  currentPage.name = name;
  await figma.setCurrentPageAsync(currentPage);
  created = [];

  const title = text(msg.pageName, 72, 'Bold');
  title.x = 0;
  title.y = 0;
  const subtitle = text(
    'Source : ' + msg.source + '\nImporté le ' + msg.generatedAt + ' · ' + msg.count +
      ' écrans · cadres à la taille exacte des captures (1x), image d\'origine sans retouche.',
    28, 'Regular', { r: 0.37, g: 0.345, b: 0.463 });
  subtitle.x = 0;
  subtitle.y = 110;
  currentPage.appendChild(title);
  currentPage.appendChild(subtitle);

  let y = 300;
  let done = 0;
  for (const section of msg.sections) {
    const sec = figma.createSection();
    sec.name = section.name;
    currentPage.appendChild(sec);

    const cellW = Math.max(...section.screens.map((s) => s.width));
    const cellH = Math.max(...section.screens.map((s) => s.height)) + CAPTION_H;
    for (let i = 0; i < section.screens.length; i++) {
      const s = section.screens[i];
      const col = i % COLS;
      const row = Math.floor(i / COLS);
      const x = PAD + col * (cellW + GAP_X);
      const top = PAD + row * (cellH + GAP_Y);

      const caption = text(s.id + ' · ' + s.title, 32, 'Medium');
      sec.appendChild(caption);
      caption.x = x;
      caption.y = top;

      const image = figma.createImage(new Uint8Array(s.bytes));
      const frame = figma.createFrame();
      frame.name = s.id + ' · ' + s.title;
      frame.resizeWithoutConstraints(s.width, s.height);
      frame.fills = [{ type: 'IMAGE', imageHash: image.hash, scaleMode: 'FILL' }];
      frame.clipsContent = true;
      frame.cornerRadius = 0;
      frame.strokes = [];
      sec.appendChild(frame);
      frame.x = x;
      frame.y = top + CAPTION_H;
      frame.setPluginData('sourceFile', s.file);
      frame.setPluginData('sha256', s.sha256);
      created.push({ file: s.file, frameId: frame.id, title: s.title, id: s.id, width: s.width, height: s.height,
        sha256: s.sha256 });
      done++;
      figma.ui.postMessage({ type: 'progress', phase: 'import', done, total: msg.count });
    }
    const rows = Math.ceil(section.screens.length / COLS);
    const cols = Math.min(COLS, section.screens.length);
    sec.resizeWithoutConstraints(PAD * 2 + cols * cellW + (cols - 1) * GAP_X,
      PAD * 2 + rows * cellH + (rows - 1) * GAP_Y);
    sec.x = 0;
    sec.y = y;
    y += sec.height + SECTION_GAP;
  }
  nextY = y;
  figma.viewport.scrollAndZoomIntoView(currentPage.children);

  // Ré-export de chaque cadre par Figma, pour la comparaison pixel par pixel dans l'interface.
  let exported = 0;
  for (const c of created) {
    const node = await figma.getNodeByIdAsync(c.frameId);
    const bytes = await node.exportAsync({ format: 'PNG', constraint: { type: 'SCALE', value: 1 } });
    exported++;
    figma.ui.postMessage({ type: 'exported', file: c.file, bytes, done: exported, total: created.length });
  }
  figma.ui.postMessage({ type: 'exportDone', count: created.length });
}

/** Écrit le rapport de vérification sur la page, sous les écrans. */
async function writeProof(msg) {
  await fonts();
  const results = msg.results;
  const identical = results.filter((r) => r.diffPixels === 0 && r.sameSize && r.hashOk).length;
  const ok = identical === results.length;

  const sec = figma.createSection();
  sec.name = '7 · Preuve de fidélité';
  currentPage.appendChild(sec);

  const card = figma.createFrame();
  card.name = 'Rapport de vérification';
  card.layoutMode = 'VERTICAL';
  card.primaryAxisSizingMode = 'AUTO';
  card.counterAxisSizingMode = 'AUTO';
  card.itemSpacing = 0;
  card.paddingTop = card.paddingBottom = 56;
  card.paddingLeft = card.paddingRight = 64;
  card.cornerRadius = 24;
  card.fills = [{ type: 'SOLID', color: { r: 1, g: 1, b: 1 } }];
  card.strokes = [{ type: 'SOLID', color: { r: 0.906, g: 0.882, b: 0.953 } }];
  sec.appendChild(card);

  const green = { r: 0.082, g: 0.502, b: 0.239 };
  const red = { r: 0.706, g: 0.137, b: 0.094 };
  const muted = { r: 0.37, g: 0.345, b: 0.463 };
  const h = text('Preuve de fidélité pixel-perfect', 48, 'Bold');
  const verdict = text((ok ? '✓ ' : '✗ ') + identical + ' / ' + results.length +
    ' écrans identiques au pixel près à la capture d\'origine', 32, 'Bold', ok ? green : red);
  const method = text(
    'Méthode : chaque cadre a été ré-exporté par Figma (PNG, échelle 1) puis comparé pixel par pixel (R, G, B, A) ' +
    'à la capture JavaFX d\'origine. L\'empreinte SHA-256 de chaque capture a été recalculée dans le plugin et ' +
    'comparée à celle du dépôt (docs/screenshots). Vérifié le ' + msg.verifiedAt + '.',
    22, 'Regular', muted);
  method.resize(2200, method.height);
  method.textAutoResize = 'HEIGHT';
  card.appendChild(h);
  spacer(card, 16);
  card.appendChild(verdict);
  spacer(card, 12);
  card.appendChild(method);
  spacer(card, 36);

  const cols = [
    ['Écran', 520], ['Fichier source', 560], ['Taille', 180], ['SHA-256 (16 premiers)', 360],
    ['Pixels différents', 240], ['Écart max', 160], ['Résultat', 200],
  ];
  card.appendChild(row(cols.map((c) => [c[0], c[1], 'Bold', muted]), true));
  for (const r of results) {
    const pass = r.diffPixels === 0 && r.sameSize && r.hashOk;
    card.appendChild(row([
      [r.id + ' · ' + r.title, 520, 'Medium'],
      [r.file, 560, 'Regular', muted],
      [r.width + ' × ' + r.height, 180, 'Regular'],
      [r.sha256.slice(0, 16) + (r.hashOk ? '' : ' (≠)'), 360, 'Regular', muted],
      [r.sameSize ? r.diffPixels.toLocaleString('fr-FR') + ' / ' + (r.width * r.height).toLocaleString('fr-FR') : 'taille différente', 240, 'Regular'],
      [String(r.maxDelta), 160, 'Regular'],
      [pass ? '✓ Identique' : '✗ Différent', 200, 'Bold', pass ? green : red],
    ], false));
  }

  sec.resizeWithoutConstraints(card.width + PAD * 2, card.height + PAD * 2);
  card.x = PAD;
  card.y = PAD;
  sec.x = 0;
  sec.y = nextY;
  currentPage.setPluginData('fidelityProof', JSON.stringify({ verifiedAt: msg.verifiedAt, identical, total: results.length, results }));
  figma.viewport.scrollAndZoomIntoView([sec]);
  figma.notify(ok ? 'Preuve : ' + identical + '/' + results.length + ' écrans identiques au pixel près.'
    : 'Attention : ' + (results.length - identical) + ' écran(s) différent(s). Voir le rapport.', { timeout: 8000 });
  figma.ui.postMessage({ type: 'proofWritten', ok, identical, total: results.length });
}

function spacer(parent, h) {
  const s = figma.createFrame();
  s.name = 'espace';
  s.resize(10, h);
  s.fills = [];
  parent.appendChild(s);
}

function row(cells, header) {
  const r = figma.createFrame();
  r.name = header ? 'en-tête' : 'ligne';
  r.layoutMode = 'HORIZONTAL';
  r.primaryAxisSizingMode = 'AUTO';
  r.counterAxisSizingMode = 'AUTO';
  r.paddingTop = r.paddingBottom = 14;
  r.itemSpacing = 0;
  r.fills = header ? [{ type: 'SOLID', color: { r: 0.937, g: 0.910, b: 0.992 } }] : [];
  r.strokes = [{ type: 'SOLID', color: { r: 0.945, g: 0.929, b: 0.973 } }];
  r.strokeTopWeight = 0;
  r.strokeLeftWeight = 0;
  r.strokeRightWeight = 0;
  r.strokeBottomWeight = 1;
  for (const [value, width, style, color] of cells) {
    const t = text(value, 22, style, color);
    t.resize(width, t.height);
    t.textAutoResize = 'HEIGHT';
    r.appendChild(t);
  }
  return r;
}
