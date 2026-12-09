// What the site's own code answers, written down for the Kotlin port to be
// checked against (app/src/test/.../PortTest.kt):
//
//   node tools/expected.mjs build/expected.json [site dir]
//   ./gradlew :app:testDebugUnitTest -Pexpected=$PWD/build/expected.json
//
// Where the site is looked for: tools/site.mjs.
// Needs Node 22.18 or later, which runs TypeScript as it is.

import fs from 'node:fs';
import path from 'node:path';
import { registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';
import { siteRoot } from './site.mjs';

// The site's imports leave the ".ts" off.
registerHooks({
    resolve(specifier, context, nextResolve) {
        try {
            return nextResolve(specifier, context);
        } catch (e) {
            if (specifier.startsWith('.') || specifier.startsWith('/')) return nextResolve(specifier + '.ts', context);
            throw e;
        }
    },
});

const root = siteRoot(process.argv[3]);
const lib = name => import(pathToFileURL(path.join(root, 'src/lib', name)).href);
const { checkPair, mixRows } = await lib('mix.ts');
const { resolveName, search, describe, fmtAmount, fmtDose } = await lib('data.ts');
const { courseOf, formatSpan, formatMinutes } = await lib('time.ts');
const { railOf } = await lib('doseBands.ts');

const D = path.join(root, 'public/data');
const index = JSON.parse(fs.readFileSync(path.join(D, 'index.json'), 'utf8'));
const matrix = JSON.parse(fs.readFileSync(path.join(D, 'combos.json'), 'utf8'));
const byId = new Map(index.map(e => [e.id, e]));
const detail = id => {
    try {
        return JSON.parse(fs.readFileSync(path.join(D, 'substances', `${id}.json`), 'utf8'));
    } catch {
        return undefined;
    }
};

// What people take most, and the medicines the rules were written for.
const known = 'alcohol caffeine cocaine mdma lsd ketamine tramadol heroin alprazolam sertraline moclobemide metformin cannabis nicotine amphetamine methamphetamine dxm ghb gbl psilocybin-mushrooms dmt 2c-b diazepam oxycodone fentanyl nitrous mescaline ayahuasca fluoxetine venlafaxine amitriptyline lithium ibuprofen paracetamol sildenafil propranolol verapamil digoxin lisinopril coffee tea monster-energy water estradiol-valerate melatonin diphenhydramine zolpidem pregabalin gabapentin methylphenidate modafinil bupropion quetiapine olanzapine mxe pcp salvia kratom codeine morphine buprenorphine naloxone disulfiram warfarin aspirin clonidine guanfacine spironolactone finasteride cyproterone-acetate'
    .split(' ')
    .filter(id => byId.has(id));

// The same pairs every run.
let seed = 12345;
const rnd = () => (seed = (seed * 1103515245 + 12345) & 0x7fffffff) / 0x7fffffff;
const any = () => index[Math.floor(rnd() * index.length)].id;
const pairs = [];
for (let i = 0; i < known.length; i++) for (let j = i + 1; j < known.length; j++) pairs.push([known[i], known[j]]);
for (let k = 0; k < 4000; k++) pairs.push([any(), any()]);
for (let k = 0; k < 2500; k++) pairs.push([known[Math.floor(rnd() * known.length)], any()]);

const out = { pairs: [], rows: {}, search: {}, describe: {}, course: {}, rail: {}, fmt: [] };
for (const [a, b] of pairs) {
    if (a === b) continue;
    const r = checkPair(byId.get(a), byId.get(b), detail(a), detail(b), matrix);
    out.pairs.push([a, b, r.verdict, r.source ?? null, r.note ?? null]);
}
for (const id of known) {
    const d = detail(id);
    if (d) out.rows[id] = mixRows(byId.get(id), d, matrix, byId, n => resolveName(index, n)).map(r => [r.entry?.id ?? null, r.name, r.verdict, r.source ?? null]);
}
for (const q of ['ket', 'mdma', 'k', 'molly', 'acid', '6740-88-1', 'tryptamine', 'benzo', 'xan', '愷他命', '氯胺酮', 'coffee', 'lsd', 'estr', '2c'])
    out.search[q] = search(index, q, 20).map(h => [h.entry.id, h.via ?? null, h.cas ?? null]);
for (const e of index.slice(0, 400)) out.describe[e.id] = describe(e);
for (const id of new Set([...known, ...index.slice(0, 600).map(e => e.id)])) {
    const d = detail(id);
    if (!d) continue;
    out.course[id] = d.durationRows.map(r => {
        const c = courseOf(r);
        return c ? [r.roa, c.firstEffects, c.peakStart, c.peakEnd, c.over, c.afterEnd, !!c.guessed, formatMinutes(c.over), c.total ? formatSpan(c.total) : null] : [r.roa, null];
    });
    out.rail[id] = d.doseRows.map(r => {
        const x = railOf(r);
        return [r.roa, x.lo, x.hi, x.step, x.breakFrom ?? null, x.threshold ?? null, x.domain[0]];
    });
}
out.fmt = [0.004, 0.05, 0.125, 0.5, 1, 1.25, 7.5, 12.34, 99.5, 100, 150.4, 1234.5, 25000].map(v => [v, fmtAmount(v), fmtDose(v)]);

const to = path.resolve(process.argv[2] ?? 'build/expected.json');
fs.mkdirSync(path.dirname(to), { recursive: true });
fs.writeFileSync(to, JSON.stringify(out));
console.log(`${out.pairs.length} pairs, ${Object.keys(out.rows).length} mix lists, ${Object.keys(out.course).length} substances' times → ${to}`);
