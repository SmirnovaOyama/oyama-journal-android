// What the Android app takes from the site, read from the site's own
// sources so the two can't drift apart:
//
//   src/styles/oyama-tokens.css     → gen/Tokens.kt    (colours, radii, motion)
//   src/lib/mix.ts, traits.ts       → gen/MixRules.kt  (what AI makes of a pair)
//   src/lib/mechanisms.ts           → gen/Mechanisms.kt (why a pair is dangerous, at length)
//   src/components/Doodle.tsx,
//   src/components/icons/glyphs.ts  → gen/Drawings.kt  (the hand-drawn icons)
//   src/lib/journal.ts              → gen/Tokens.kt    (the curves' colours)
//   src/lib/care.ts,
//   src/components/CareNote.tsx     → gen/Care.kt      (the kind note, and who to call)
//   src/lib/cnControlled.ts         → gen/CnControlled.kt (what is controlled in mainland China)
//   src/lib/zh-*.ts                 → assets/words/*.json
//   public/app-icon-512-maskable.png → res/drawable-nodpi (the launcher's picture)
//   public/essay-*.jpg              → res/drawable-nodpi (the essay's two pictures)
//   public/data                     → assets/data, and every structure drawn
//                                     by src/lib/molsvg.ts → assets/mol
//
// Run by Gradle before each build (app/build.gradle.kts, syncWeb):
//   node tools/sync.mjs [out dir] [site dir]
// Where the site is looked for: tools/site.mjs.
// Needs Node 22.18 or later, which runs TypeScript as it is.

import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { here, siteRoot } from './site.mjs';

const root = siteRoot(process.argv[3]);
const out = path.resolve(process.argv[2] ?? path.join(here, 'app/build/web'));
const PKG = 'uk.mahiro.journal.gen';
const ktDir = path.join(out, 'kotlin', ...PKG.split('.'));
const assets = path.join(out, 'assets');
fs.rmSync(out, { recursive: true, force: true });
fs.mkdirSync(ktDir, { recursive: true });
fs.mkdirSync(assets, { recursive: true });

const read = p => fs.readFileSync(path.join(root, p), 'utf8');
const load = p => import(pathToFileURL(path.join(root, p)).href);
const kstr = s => JSON.stringify(s).replace(/\$/g, '\\$');

/* ── colours ─────────────────────────────────────────────────────────── */

/** oklch → sRGB, as CSS Color 4 gives it, clipped to the gamut. */
function oklch(L, C, H) {
    const h = (H * Math.PI) / 180;
    const a = C * Math.cos(h);
    const b = C * Math.sin(h);
    const l = (L + 0.3963377774 * a + 0.2158037573 * b) ** 3;
    const m = (L - 0.1055613458 * a - 0.0638541728 * b) ** 3;
    const s = (L - 0.0894841775 * a - 1.291485548 * b) ** 3;
    const lin = [
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
    ];
    return lin.map(v => {
        const c = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.max(v, 0) ** (1 / 2.4) - 0.055;
        return Math.round(Math.min(1, Math.max(0, c)) * 255);
    });
}

/** A CSS colour as 0xAARRGGBB, or null when it isn't one. */
function argb(value) {
    const v = value.trim();
    let m;
    if ((m = v.match(/^#([0-9a-f]{6})$/i))) return 0xff000000 + parseInt(m[1], 16);
    if ((m = v.match(/^#([0-9a-f]{3})$/i))) return 0xff000000 + parseInt([...m[1]].map(c => c + c).join(''), 16);
    if ((m = v.match(/^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:[,/\s]+([\d.]+))?\s*\)$/))) {
        const al = m[4] == null ? 255 : Math.round(parseFloat(m[4]) * 255);
        return al * 0x1000000 + (Math.round(+m[1]) << 16) + (Math.round(+m[2]) << 8) + Math.round(+m[3]);
    }
    if ((m = v.match(/^oklch\(\s*([\d.]+)%\s+([\d.]+)\s+([\d.]+)(?:\s*\/\s*([\d.]+%?))?\s*\)$/))) {
        const [r, g, b] = oklch(parseFloat(m[1]) / 100, parseFloat(m[2]), parseFloat(m[3]));
        const al = m[4] == null ? 255 : Math.round((m[4].endsWith('%') ? parseFloat(m[4]) / 100 : parseFloat(m[4])) * 255);
        return al * 0x1000000 + (r << 16) + (g << 8) + b;
    }
    return null;
}
const hex = n => '0x' + n.toString(16).toUpperCase().padStart(8, '0');

function tokens() {
    const css = read('src/styles/oyama-tokens.css').replace(/\/\*[\s\S]*?\*\//g, '');
    const block = sel => {
        const at = css.indexOf(sel + ' {');
        if (at < 0) throw new Error(`no ${sel} block in oyama-tokens.css`);
        const body = css.slice(css.indexOf('{', at) + 1, css.indexOf('\n}', at));
        const vars = new Map();
        for (const m of body.matchAll(/--([\w-]+)\s*:\s*([^;]+);/g)) vars.set(m[1], m[2].trim());
        return vars;
    };
    const light = block(':root');
    const dark = new Map([...light, ...block('.dark')]);
    const resolve = (vars, v, depth = 0) =>
        depth > 8 ? v : v.replace(/var\(--([\w-]+)\)/g, (_, k) => resolve(vars, vars.get(k) ?? '', depth + 1));
    const camel = k => k.replace(/[-_]+(\w)/g, (_, c) => c.toUpperCase());

    const colours = [...light.keys()].filter(k => !k.startsWith('pixel-') && argb(resolve(light, light.get(k))) != null);
    const palette = vars => colours.map(k => `    ${camel(k)} = Color(${hex(argb(resolve(vars, vars.get(k))) ?? argb(resolve(light, light.get(k))))}),`).join('\n');

    const px = k => parseFloat(light.get(k));
    const dims = [...light.keys()].filter(k => /^(space|radius|control-height|field-height|row-min)/.test(k) && /^[\d.]+px$/.test(light.get(k)));
    const sizes = [...light.keys()].filter(k => /^text-.*-size$/.test(k) && /^[\d.]+px$/.test(light.get(k)));
    const eases = [...light.keys()].filter(k => /^ease-/.test(k) && /cubic-bezier/.test(light.get(k)));
    const durations = [...light.keys()].filter(k => /^duration-/.test(k) && /^[\d.]+ms$/.test(light.get(k)));

    const curves = read('src/lib/journal.ts').match(/export const PALETTE = \[([\s\S]*?)\];/);
    if (!curves) throw new Error('no PALETTE in src/lib/journal.ts');
    const curveColours = [...curves[1].matchAll(/'([^']+)'/g)].map(m => m[1]);

    const spring = read('src/lib/spring.ts');
    const stiffness = spring.match(/\b(?:W|w|OMEGA|omega)\s*=\s*([\d.]+)/)?.[1] ?? '11';

    return `// Generated by tools/sync.mjs from src/styles/oyama-tokens.css. Not edited by hand.
package ${PKG}

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color

/** Oyama's colour tokens, one field per custom property. */
class Palette(
${colours.map(k => `    val ${camel(k)}: Color,`).join('\n')}
)

val LightPalette = Palette(
${palette(light)}
)

val DarkPalette = Palette(
${palette(dark)}
)

/** Spacing, radii, type sizes and motion, in dp, sp and ms. */
object Tok {
${dims.map(k => `    const val ${camel(k)} = ${px(k)}f`).join('\n')}
${sizes.map(k => `    const val ${camel(k)} = ${px(k)}f`).join('\n')}
${durations.map(k => `    const val ${camel(k)} = ${parseInt(light.get(k), 10)}`).join('\n')}
${eases.map(k => `    val ${camel(k)} = CubicBezierEasing(${light.get(k).match(/\(([^)]+)\)/)[1].split(',').map(n => `${parseFloat(n)}f`).join(', ')})`).join('\n')}
    /** lib/spring.ts: critically damped, so it settles and never bounces. */
    const val springOmega = ${parseFloat(stiffness)}f
    /** lib/journal.ts PALETTE: the colours handed out to a journal's substances, in order. */
    val curves = listOf(${curveColours.map(c => `Color(${hex(argb(c))})`).join(', ')})
    val curveNames = listOf(${curveColours.map(c => kstr(c)).join(', ')})
}
`;
}

/* ── the mix checker's rules and traits ──────────────────────────────── */

async function mixRules() {
    const src = read('src/lib/mix.ts');
    const start = src.indexOf('const RULES');
    const end = src.indexOf('\n];', start);
    if (start < 0 || end < 0) throw new Error('no RULES in src/lib/mix.ts');
    const body = src.slice(src.indexOf('[', src.indexOf('=', start)) + 1, end);
    const rules = [];
    // One rule: when (an expression, or a block with one helper), verdict, note.
    const re = /when:\s*\(x,\s*y\)\s*=>\s*([\s\S]*?),\s*\n\s*verdict:\s*'([^']+)',\s*\n\s*note:\s*\(\)\s*=>\s*tr\(\s*('(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*")\s*,?\s*\)/g;
    for (const m of body.matchAll(re)) {
        let when = m[1].trim();
        if (when.startsWith('{')) {
            const helper = when.match(/const (\w+) = \(t: Set<Trait>\) => ([^;]+);\s*return ([^;]+);/);
            if (!helper) throw new Error(`a rule in mix.ts has a shape sync.mjs can't read:\n${when}`);
            when = `run { val ${helper[1]} = { t: Set<String> -> ${helper[2]} }; ${helper[3]} }`;
        }
        const kt = when
            .replace(/^\[x, y\]\.some\(\(?(\w+)\)? => (.*)\)$/s, 'listOf(x, y).any { $1 -> $2 }')
            .replace(/'([a-z0-9]+)'/g, '"$1"')
            .replace(/\.has\(/g, '.contains(');
        if (/=>|\[/.test(kt)) throw new Error(`a rule in mix.ts has a shape sync.mjs can't read:\n${when}`);
        // eslint-disable-next-line no-eval
        const note = (0, eval)(m[3]);
        rules.push(`    Rule({ x, y -> ${kt} }, ${kstr(m[2])}, ${kstr(note)}),`);
    }
    const expected = (body.match(/\bwhen:/g) ?? []).length;
    if (rules.length !== expected) throw new Error(`read ${rules.length} of mix.ts's ${expected} rules`);

    const { AI_TRAITS } = await load('src/lib/traits.ts');
    return `// Generated by tools/sync.mjs from src/lib/mix.ts and src/lib/traits.ts. Not edited by hand.
package ${PKG}

/** What AI makes of a pair no source covers. The first rule that fits is the most serious. */
class Rule(val applies: (x: Set<String>, y: Set<String>) -> Boolean, val verdict: String, val note: String)

val MIX_RULES: List<Rule> = listOf(
${rules.join('\n')}
)

/** What each of these does in the body, where the catalogue's own judgement is replaced. */
val AI_TRAITS: Map<String, List<String>> = mapOf(
${Object.entries(AI_TRAITS).map(([k, v]) => `    ${kstr(k)} to listOf(${v.map(kstr).join(', ')}),`).join('\n')}
)
`;
}

/* ── why a pair is dangerous ─────────────────────────────────────────── */

function mechanisms() {
    const src = read('src/lib/mechanisms.ts');
    const texts = literal(src, 'M', { tr: s => s });

    const at = src.indexOf('const MATCH');
    const from = src.indexOf('return [', at);
    const end = src.indexOf('\n    ];', from);
    if (at < 0 || from < 0 || end < 0) throw new Error('no MATCH in src/lib/mechanisms.ts');
    const body = src.slice(from, end + 1);
    // What the rules call. The three that look at two sets are written out below; one that looks at a single set is read from the source.
    const asides = [...src.slice(at, from).matchAll(/const (\w+) = \(t: Set<Trait>\) => ([^;]+);/g)].map(m => [m[1], m[2]]);
    const calls = ['both', 'pair', 'either', 'listOf', ...asides.map(([name]) => name)];

    // A condition in Kotlin. Whatever is left in it but those calls, the sets and their traits wouldn't
    // compile, so it stops here, said by the rule's own name.
    const kotlin = (id, ts) => {
        const kt = ts
            .replace(/\s+/g, ' ')
            .replace(/^\(x, y\) => (.*)$/, '{ x, y -> $1 }')
            .replace(/'([a-z0-9]+)'/g, '"$1"')
            .replace(/\[/g, 'listOf(')
            .replace(/\]/g, ')')
            .replace(/\.has\(/g, '.contains(');
        const left = kt
            .replace(/"[a-z0-9]+"/g, ' ')
            .replace(new RegExp(`\\b(?:${calls.join('|')})(?=\\()|\\b[xyt]\\.contains(?=\\()|\\b[xy]\\b`, 'g'), ' ')
            .replace(/->|&&|\|\||[!(){},]/g, ' ')
            .trim();
        if (left) throw new Error(`the rule “${id}” in mechanisms.ts has something sync.mjs can't read (${left.replace(/\s+/g, ' ')}):\n${ts}`);
        return kt;
    };

    // One rule: which mechanism, and when.
    const rules = [...body.matchAll(/\{ id: '([^']+)', when: ([\s\S]*?) \},\n/g)].map(m => `    Cause(${kstr(m[1])}, ${kotlin(m[1], m[2])}),`);
    const expected = (body.match(/\bwhen:/g) ?? []).length;
    if (!expected || rules.length !== expected) throw new Error(`read ${rules.length} of mechanisms.ts's ${expected} rules`);

    return `// Generated by tools/sync.mjs from src/lib/mechanisms.ts. Not edited by hand.
package ${PKG}

/** Why a pair is dangerous, at length: what it's called, the pharmacology, how it presents, what raises
 *  the risk, what to watch for, and where it's described. Each line is in English: a key for \`tr\`. */
class Mechanism(val id: String, val title: String, val why: String, val signs: String, val worse: String, val watch: String, val sources: List<String>)

/** Which mechanism two sets of traits run into. The first that fits is the most serious. */
class Cause(val id: String, val applies: (x: Set<String>, y: Set<String>) -> Boolean)

// Either way round, so each rule is written once.
private fun both(t: String) = { x: Set<String>, y: Set<String> -> t in x && t in y }
private fun pair(p: String, q: String) = { x: Set<String>, y: Set<String> -> (p in x && q in y) || (p in y && q in x) }
private fun either(p: String, qs: List<String>) = { x: Set<String>, y: Set<String> -> (p in x && qs.any { it in y }) || (p in y && qs.any { it in x }) }
${asides.map(([name, ts]) => `private fun ${name}(t: Set<String>) = ${kotlin(name, ts)}`).join('\n')}

val CAUSES: List<Cause> = listOf(
${rules.join('\n')}
)

val MECHANISMS: Map<String, Mechanism> = listOf(
${texts
    .map(
        t => `    Mechanism(
        id = ${kstr(t.id)},
${['title', 'why', 'signs', 'worse', 'watch'].map(k => `        ${k} = ${kstr(t[k]())},`).join('\n')}
        sources = listOf(${t.sources.map(kstr).join(', ')}),
    ),`,
    )
    .join('\n')}
).associateBy { it.id }
`;
}

/* ── the drawings ────────────────────────────────────────────────────── */

async function drawings() {
    const { GLYPHS } = await load('src/components/icons/glyphs.ts');
    const glyph = s =>
        typeof s === 'string'
            ? `Stroke(${kstr(s)})`
            : `Stroke(${kstr(s.d)}${s.fill ? ', fill = INK, stroke = true' : ''}${s.tint ? ', fill = TINT, stroke = false' : ''}${s.dot ? ', w = 1.5f' : ''}${s.thin ? ', w = 0.6f' : ''})`;

    const src = read('src/components/Doodle.tsx');
    const from = src.indexOf('const DRAWINGS');
    const body = src.slice(from, src.indexOf('\n};', from));
    const doodles = [];
    const entry = /\n {4}(\[Route\.(\w+)\]|\w+): \(\n([\s\S]*?)\n {4}\),/g;
    for (const m of body.matchAll(entry)) {
        const name = m[2] ?? m[1];
        const jsx = m[3];
        if (/<g\b|<circle|<ellipse|<rect|<Glint|\{[A-Z]\w*\./.test(jsx)) continue; // drawn with more than paths: not needed here
        const strokes = [];
        for (const el of jsx.matchAll(/<(path|Line)\b([\s\S]*?)\/>/g)) {
            const attrs = el[2];
            const d = attrs.match(/\bd=(?:"([^"]+)"|\{'([^']+)'\})/);
            if (!d) continue;
            const fill = attrs.match(/className=\{(WASH|SHADE|DEEP)\}/)?.[1];
            const w = attrs.match(/\bw=\{([\d.]+)\}/)?.[1];
            const stroked = el[1] === 'Line' || !/stroke="none"/.test(attrs);
            strokes.push(`Stroke(${kstr(d[1] ?? d[2])}${fill ? `, fill = ${fill}` : ''}${stroked ? '' : ', stroke = false'}${w ? `, w = ${w}f` : ''})`);
        }
        if (strokes.length) doodles.push(`    ${kstr(name)} to listOf(${strokes.join(', ')}),`);
    }
    if (doodles.length < 10) throw new Error(`read only ${doodles.length} drawings from Doodle.tsx`);

    return `// Generated by tools/sync.mjs from src/components/icons/glyphs.ts and src/components/Doodle.tsx. Not edited by hand.
package ${PKG}

const val NONE = 0
const val WASH = 1
const val SHADE = 2
const val DEEP = 3
const val INK = 4
const val TINT = 5

/** One pen stroke: SVG path data, what it's filled with, whether its line is drawn,
 *  and its own width (a doodle's, in its 40-unit frame; a glyph's, as a share of the pen's). */
class Stroke(val d: String, val fill: Int = NONE, val stroke: Boolean = true, val w: Float = 0f)

/** The line icons, on a 24-unit grid. */
val GLYPHS: Map<String, List<Stroke>> = mapOf(
${Object.entries(GLYPHS).map(([k, v]) => `    ${kstr(k)} to listOf(${v.map(glyph).join(', ')}),`).join('\n')}
)

/** The washed drawings, on a 40-unit grid. */
val DOODLES: Map<String, List<Stroke>> = mapOf(
${doodles.join('\n')}
)
`;
}

/* ── words ───────────────────────────────────────────────────────────── */

// A top-level `const NAME = <literal>;` of a source file, read as JavaScript; `given` is what it calls.
function literal(src, name, given = {}) {
    const at = src.search(new RegExp(`^(?:export )?const ${name}\\b`, 'm'));
    if (at < 0) throw new Error(`no ${name}`);
    const from = src.indexOf(' = ', at) + 3;
    let depth = 0;
    let quote = '';
    for (let i = from; i < src.length; i++) {
        const ch = src[i];
        if (quote) {
            if (ch === '\\') i++;
            else if (ch === quote) quote = '';
        } else if (ch === "'" || ch === '"' || ch === '`') quote = ch;
        else if ('([{'.includes(ch)) depth++;
        else if (')]}'.includes(ch)) depth--;
        else if (ch === ';' && depth === 0) return new Function(...Object.keys(given), `return (${src.slice(from, i)})`)(...Object.values(given));
    }
    throw new Error(`no end to ${name}`);
}

/** The substances controlled in mainland China, by id: the set the site's own script writes into lib/cnControlled.ts. */
function cnControlled() {
    const ids = JSON.parse(read('src/lib/cnControlled.ts').match(/CN_CONTROLLED[^=]*=\s*new Set\((\[[^\]]*\])\)/)[1]);
    if (!ids.length) throw new Error('no substances in src/lib/cnControlled.ts');
    return `// Made by tools/sync.mjs from src/lib/cnControlled.ts. Don't edit.
package uk.mahiro.journal.gen

/** Substances controlled in mainland China (${ids.length}). */
val CN_CONTROLLED: Set<String> = setOf(
${ids.map(id => `    ${kstr(id)},`).join('\n')}
)
`;
}

function care() {
    const lib = read('src/lib/care.ts');
    const note = read('src/components/CareNote.tsx');
    const list = xs => `listOf(${[...xs].map(kstr).join(', ')})`;
    const copy = literal(note, 'COPY');
    const opt = v => (v == null ? 'null' : kstr(v));
    const said = t => `CareCopy(title = ${kstr(t.title)}, body = ${list(t.body)}, urgent = ${kstr(t.urgent)}, heading = ${kstr(t.heading)})`;
    return `// Made by tools/sync.mjs from src/lib/care.ts and src/components/CareNote.tsx. Don't edit.
package ${PKG}

class CareLine(val where: String, val name: String, val number: String, val tel: String?, val href: String?, val zhOnly: Boolean, val hantWhere: String?, val hantName: String?, val hantNumber: String?)
class CareCopy(val title: String, val body: List<String>, val urgent: String, val heading: String)

object Care {
    val anywhere = ${list(literal(lib, 'ANYWHERE'))}
    val whole = setOf(${[...literal(lib, 'WHOLE')].map(kstr).join(', ')})
    val helpAnywhere = ${list(literal(lib, 'HELP_ANYWHERE'))}
    val helpWhole = setOf(${[...literal(lib, 'HELP_WHOLE')].map(kstr).join(', ')})
    val nearHant = ${list(literal(note, 'NEAR_HANT'))}
    val lines = listOf(
${literal(note, 'LINES').map(l => `        CareLine(where = ${kstr(l.where)}, name = ${kstr(l.name)}, number = ${kstr(l.number ?? '')}, tel = ${opt(l.tel)}, href = ${opt(l.href)}, zhOnly = ${!!l.zhOnly}, hantWhere = ${opt(l.hant?.where)}, hantName = ${opt(l.hant?.name)}, hantNumber = ${opt(l.hant?.number)}),`).join('\n')}
    )
    val en = ${said(copy.en)}
    val zh = ${said(copy.zh)}
    val zhHant = ${said(copy.zhHant)}
}
`;
}

async function words() {
    fs.mkdirSync(path.join(assets, 'words'), { recursive: true });
    for (const lang of ['zh-Hant', 'zh-Hans']) {
        const ui = (await load(`src/lib/${lang}.ts`)).default;
        const data = await load(`src/lib/${lang}-data.ts`);
        fs.writeFileSync(path.join(assets, 'words', `${lang}.json`), JSON.stringify({ ui, data: data.default, terms: data.terms ?? [] }));
    }
}

/* ── the catalogue, and its structures drawn ─────────────────────────── */

async function catalogue() {
    const from = path.join(root, 'public/data');
    const to = path.join(assets, 'data');
    fs.mkdirSync(to, { recursive: true });
    for (const f of ['index.json', 'combos.json']) fs.copyFileSync(path.join(from, f), path.join(to, f));
    fs.cpSync(path.join(from, 'substances'), path.join(to, 'substances'), { recursive: true });
    // Each compound's shape in space (scripts/shapes.py), for the structure page.
    fs.cpSync(path.join(from, 'shapes'), path.join(assets, 'shapes'), { recursive: true });

    // Each structure as lib/molsvg.ts draws it, kept as what's left to do:
    // lines, filled wedges and letters, in a frame fitted as Molecule.tsx fits it.
    const { molToSvg } = await load('src/lib/molsvg.ts');
    const MIN_FRAME = 120;
    const MARGIN = 30 * 0.3; // molsvg's own margin round its drawing (BL × 0.3)
    const n = s => Math.round(parseFloat(s) * 10) / 10;
    fs.mkdirSync(path.join(assets, 'mol'), { recursive: true });
    for (const file of fs.readdirSync(path.join(from, 'structures'))) {
        if (!file.endsWith('.json')) continue;
        const all = JSON.parse(fs.readFileSync(path.join(from, 'structures', file), 'utf8'));
        const drawn = {};
        for (const [id, s] of Object.entries(all)) {
            if (!s) continue;
            let svg = '';
            try {
                svg = molToSvg(s);
            } catch {
                continue;
            }
            if (!/<line|<polygon/.test(svg)) continue;
            const vb = svg.match(/viewBox="([^"]+)"/)[1].split(' ').map(Number);
            const bw = vb[2] - 2 * MARGIN;
            const bh = vb[3] - 2 * MARGIN;
            const m = Math.max(2, Math.max(bw, bh) * 0.04);
            const w = Math.max(bw + 2 * m, MIN_FRAME);
            const h = Math.max(bh + 2 * m, MIN_FRAME);
            const lines = [...svg.matchAll(/<line x1="([^"]+)" y1="([^"]+)" x2="([^"]+)" y2="([^"]+)"\/>/g)].flatMap(l => l.slice(1, 5).map(n));
            const wedges = [...svg.matchAll(/<polygon points="([^"]+)"\/>/g)].map(p => p[1].split(/[ ,]/).map(n));
            const texts = [...svg.matchAll(/<text x="([^"]+)" y="([^"]+)"( text-anchor="(middle|end)")? dy="([\d.]+)em"( font-size="([\d.]+)")?>([^<]*)(?:<tspan[^>]*>([^<]*)<\/tspan>)?<\/text>/g)].map(t => [
                n(t[1]),
                n(t[2]),
                t[4] === 'middle' ? 1 : t[4] === 'end' ? 2 : 0,
                t[7] ? n(t[7]) : 0,
                t[8],
                t[9] ?? '',
            ]);
            drawn[id] = {
                v: [n(vb[0] + vb[2] / 2 - w / 2), n(vb[1] + vb[3] / 2 - h / 2), n(w), n(h)],
                l: lines,
                ...(wedges.length ? { p: wedges } : {}),
                ...(texts.length ? { t: texts } : {}),
                n: s.name ?? '',
                r: s.role ?? 'self',
                ...(s.cid ? { c: s.cid } : {}),
            };
        }
        fs.writeFileSync(path.join(assets, 'mol', file), JSON.stringify(drawn));
    }
}

fs.writeFileSync(path.join(ktDir, 'Tokens.kt'), tokens());
fs.writeFileSync(path.join(ktDir, 'MixRules.kt'), await mixRules());
fs.writeFileSync(path.join(ktDir, 'Mechanisms.kt'), mechanisms());
fs.writeFileSync(path.join(ktDir, 'Drawings.kt'), await drawings());
fs.writeFileSync(path.join(ktDir, 'Care.kt'), care());
fs.writeFileSync(path.join(ktDir, 'CnControlled.kt'), cnControlled());
// The site's own icon, drawn to the edges: res/mipmap-anydpi-v26 sets it
// inside the launcher's mask.
fs.mkdirSync(path.join(out, 'res/drawable-nodpi'), { recursive: true });
fs.copyFileSync(path.join(root, 'public/app-icon-512-maskable.png'), path.join(out, 'res/drawable-nodpi/ic_launcher_art.png'));
for (const p of ['rain', 'autumn']) fs.copyFileSync(path.join(root, `public/essay-${p}.jpg`), path.join(out, `res/drawable-nodpi/essay_${p}.jpg`));
await words();
await catalogue();
console.log(`${root} → ${path.relative(here, out)}`);
