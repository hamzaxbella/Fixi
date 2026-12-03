// Passe Figma (use_figma / Plugin API) appliquée à chaque cadre importé depuis un SVG de SvgExporter.
// Les calques portent des métadonnées « ⟦…⟧ » dans leur nom ; cette passe les transforme en calques Figma natifs :
//   F=x,y,l,h,r1..r4            → rectangle plein (rayons par coin)
//   B=x,y,l,h,r1..r4,ép[,tirets] → rectangle à contour intérieur (comme les bordures JavaFX)
//   T=graisse;L=n,interligne,x,l,align,retour → texte (Plus Jakarta Sans, graisse exacte), paragraphes fusionnés
//   R=x,y,l,h[;S=dx,dy,rayon,couleur,alpha,étalement] → cadre (fond, bordure et ombre de la région JavaFX)
// Coordonnées des métadonnées = coordonnées de scène = coordonnées dans le cadre de l'écran.
// Entrée : JOBS = [{ id, name, x, y }] (cadres d'écran à traiter, nom et position finale sur la page).
const STY = { 400: 'Regular', 500: 'Medium', 600: 'SemiBold', 700: 'Bold', 800: 'ExtraBold' };
const FAM = 'Plus Jakarta Sans';
const MK = /\s*⟦([^⟧]*)⟧\s*$/;
// Métriques verticales de Plus Jakarta Sans (hhea, unités/1000) : la ligne de base Figma est en haut + ASC × taille
// (hauteur de ligne automatique), centrée dans la hauteur de ligne quand celle-ci est fixée.
const ASC = 1.038, DESC = 0.222;
const topFor = (baseline, size, lh) => baseline - ASC * size - (lh > 0 ? (lh - (ASC + DESC) * size) / 2 : 0);
await Promise.all(Object.values(STY).map((s) => figma.loadFontAsync({ family: FAM, style: s })));

function meta(name) {
  const m = name.match(MK);
  if (!m) return null;
  const o = {};
  for (const part of m[1].split(';')) {
    const i = part.indexOf('=');
    o[part.slice(0, i)] = part.slice(i + 1).split(',');
  }
  return o;
}
const strip = (name) => name.replace(MK, '');
const CONTAINERS = new Set(['FRAME', 'COMPONENT', 'INSTANCE', 'SECTION', 'PAGE', 'COMPONENT_SET']);
function box(node) {
  let c = node.parent;
  while (c && !CONTAINERS.has(c.type)) c = c.parent;
  return c && c.type !== 'PAGE' ? [c.absoluteTransform[0][2], c.absoluteTransform[1][2]] : [0, 0];
}
let FX = 0, FY = 0;
function place(node, sx, sy) {
  const [cx, cy] = box(node);
  node.x = FX + sx - cx;
  node.y = FY + sy - cy;
}
const absX = (n) => n.absoluteTransform[0][2] - FX;
const absY = (n) => n.absoluteTransform[1][2] - FY;
const stats = { rect: 0, text: 0, para: 0, frame: 0, shadow: 0, fallback: 0 };

function radii(node, r) {
  node.topLeftRadius = +r[0];
  node.topRightRadius = +r[1];
  node.bottomRightRadius = +r[2];
  node.bottomLeftRadius = +r[3];
}

function rect(v, kind, m) {
  const [x, y, w, h] = m.slice(0, 4).map(Number);
  const r = figma.createRectangle();
  const p = v.parent;
  p.insertChild(p.children.indexOf(v), r);
  r.resize(Math.max(w, 0.01), Math.max(h, 0.01));
  place(r, x, y);
  radii(r, m.slice(4, 8));
  if (kind === 'F') {
    r.fills = v.fills;
    r.name = strip(v.name);
  } else {
    r.fills = [];
    r.strokes = v.strokes;
    r.strokeWeight = +m[8];
    r.strokeAlign = 'INSIDE';
    if (m[9]) r.dashPattern = m[9].split(' ').map(Number);
    r.name = 'border';
  }
  r.opacity = v.opacity;
  v.remove();
  stats.rect++;
  return r;
}

function font(t, wt) {
  t.fontName = { family: FAM, style: STY[wt] || 'Regular' };
}

function paragraph(g, m) {
  const wt = m.T[0];
  const [n, lh, bx, bw, al, wrap] = m.L;
  const lines = g.children.filter((c) => c.type === 'TEXT').sort((a, b) => absY(a) - absY(b));
  if (!lines.length) return;
  const first = lines[0];
  const t = figma.createText();
  const p = g.parent;
  p.insertChild(p.children.indexOf(g), t);
  font(t, wt);
  t.fontSize = first.fontSize;
  t.fills = first.fills;
  t.textDecoration = first.textDecoration;
  t.textAlignHorizontal = { C: 'CENTER', R: 'RIGHT', J: 'JUSTIFIED' }[al] || 'LEFT';
  const pitch = +lh;
  if (pitch > 0) t.lineHeight = { unit: 'PIXELS', value: pitch };
  const firstTop = m.L[6] !== undefined ? topFor(+m.L[6], first.fontSize, pitch)
    : absY(first) - (pitch > 0 ? (pitch - first.height) / 2 : 0);
  const texts = lines.map((l) => l.characters);
  const want = lines.length;
  let ok = false;
  if (wrap === '1') {
    t.characters = texts.join(' ');
    for (const extra of [0, 0.5, 1, 2]) {
      t.textAutoResize = 'HEIGHT';
      t.resize(+bw + extra, t.height);
      if (Math.round(t.height / pitch) === want) {
        ok = true;
        break;
      }
    }
  }
  if (!ok) {
    // Retours à la ligne imposés aux mêmes endroits que JavaFX.
    if (wrap === '1') stats.fallback++;
    t.characters = texts.join('\n');
    t.textAutoResize = 'WIDTH_AND_HEIGHT';
    const w = t.width;
    t.textAutoResize = 'HEIGHT';
    t.resize(Math.max(w, +bw), t.height);
  }
  place(t, +bx, firstTop);
  t.name = strip(g.name);
  t.opacity = g.opacity;
  if (!g.removed) g.remove();
  stats.para++;
}

function frame(g, m) {
  const [x, y, w, h] = m.R.map(Number);
  const f = figma.createFrame();
  const p = g.parent;
  p.insertChild(p.children.indexOf(g), f);
  f.name = strip(g.name);
  f.fills = [];
  f.clipsContent = false;
  f.resize(Math.max(w, 0.01), Math.max(h, 0.01));
  place(f, x, y);
  f.opacity = g.opacity;
  const fx = f.absoluteTransform[0][2];
  const fy = f.absoluteTransform[1][2];
  for (const c of [...g.children]) {
    const ax = c.absoluteTransform[0][2];
    const ay = c.absoluteTransform[1][2];
    f.appendChild(c);
    c.x = ax - fx;
    c.y = ay - fy;
  }
  if (!g.removed) g.remove(); // un groupe vidé est supprimé automatiquement par Figma
  // Fond et bordure de la région absorbés par le cadre lorsqu'ils couvrent exactement ses limites.
  const same = (r) => r && r.type === 'RECTANGLE' && Math.abs(r.x) < 0.01 && Math.abs(r.y) < 0.01 &&
    Math.abs(r.width - f.width) < 0.01 && Math.abs(r.height - f.height) < 0.01 && r.opacity === 1;
  let k = f.children[0];
  if (same(k) && k.name === 'fill' && k.strokes.length === 0) {
    f.fills = k.fills;
    f.topLeftRadius = k.topLeftRadius;
    f.topRightRadius = k.topRightRadius;
    f.bottomRightRadius = k.bottomRightRadius;
    f.bottomLeftRadius = k.bottomLeftRadius;
    k.remove();
    k = f.children[0];
    if (same(k) && k.name === 'border' && k.topLeftRadius === f.topLeftRadius &&
        k.bottomRightRadius === f.bottomRightRadius && k.topRightRadius === f.topRightRadius &&
        k.bottomLeftRadius === f.bottomLeftRadius) {
      f.strokes = k.strokes;
      f.strokeWeight = k.strokeWeight;
      f.strokeAlign = 'INSIDE';
      f.dashPattern = k.dashPattern;
      k.remove();
    }
  }
  if (m.S) {
    const [dx, dy, rad, hex, a, spread] = m.S;
    const c = parseInt(hex, 16);
    f.effects = [{
      type: 'DROP_SHADOW', visible: true, blendMode: 'NORMAL', showShadowBehindNode: false,
      color: { r: ((c >> 16) & 255) / 255, g: ((c >> 8) & 255) / 255, b: (c & 255) / 255, a: +a },
      offset: { x: +dx, y: +dy }, radius: (2 * +rad) / 3, spread: 0,
    }];
    stats.shadow++;
  }
  stats.frame++;
}

function walk(node) {
  if ('children' in node) for (const c of [...node.children]) walk(c);
  const m = meta(node.name);
  if (!m) return;
  if (node.type === 'VECTOR' || node.type === 'RECTANGLE') {
    if (m.F) rect(node, 'F', m.F);
    else if (m.B) rect(node, 'B', m.B);
  } else if (node.type === 'TEXT' && m.T) {
    font(node, m.T[0]);
    if (m.L && m.L[6] !== undefined) {
      // Hauteur de ligne = ascendante + descendante (126 %) : la ligne de base tombe exactement à ASC × taille.
      node.lineHeight = { unit: 'PERCENT', value: (ASC + DESC) * 100 };
      place(node, absX(node), topFor(+m.L[6], node.fontSize, 0));
    }
    node.name = strip(node.name);
    stats.text++;
  } else if (node.type === 'GROUP' && m.T) {
    paragraph(node, m);
  } else if (node.type === 'GROUP' && m.R) {
    frame(node, m);
  }
}

const out = [];
for (const job of JOBS) {
  const s = await figma.getNodeByIdAsync(job.id);
  if (!s || s.type !== 'FRAME') {
    out.push({ id: job.id, error: 'not found' });
    continue;
  }
  FX = s.absoluteTransform[0][2];
  FY = s.absoluteTransform[1][2];
  for (const c of [...s.children]) walk(c);
  s.name = job.name;
  s.x = job.x;
  s.y = job.y;
  s.clipsContent = true;
  out.push({ id: s.id, name: s.name, left: s.findAll((n) => MK.test(n.name)).length });
}
return { out, stats };
