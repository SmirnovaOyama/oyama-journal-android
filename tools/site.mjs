// Where the site is. The app is built from the site's own sources
// (https://github.com/SmirnovaOyama/journal-mahiro-uk), read from a checkout
// of it on this machine:
//
//   1. the folder given: ./gradlew -Psite=<dir>, or as the scripts' last argument
//   2. the folder OYAMA_SITE names
//   3. journal-mahiro-uk beside this repository
//
// The checkout needs its packages (npm install): the site's code is run as it is.

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

/** This repository's own folder. */
export const here = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');

export function siteRoot(given) {
    const tried = [given, process.env.OYAMA_SITE, path.join(here, '../journal-mahiro-uk')].filter(Boolean).map(p => path.resolve(here, p));
    const found = tried.find(p => fs.existsSync(path.join(p, 'src/styles/oyama-tokens.css')));
    if (found) return found;
    console.error(`The site's sources weren't found. Looked in:\n${tried.map(p => `  ${p}`).join('\n')}\nClone https://github.com/SmirnovaOyama/journal-mahiro-uk beside this repository, or pass -Psite=<dir>.`);
    process.exit(1);
}
