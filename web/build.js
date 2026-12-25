// Bundles the results page into the app's assets: Yomitan's lookup and rendering code from the
// submodule, plus the glue in src/. Run it with `npm run build`; Gradle does so before each build.
import {build, context} from 'esbuild';
import {cp, mkdir, rm} from 'node:fs/promises';
import {basename} from 'node:path';
import {fileURLToPath} from 'node:url';

const resolvePath = (path) => fileURLToPath(new URL(path, import.meta.url));
const yomitan = resolvePath('../third_party/yomitan/ext');
const output = resolvePath('../app/src/main/assets/web');

/** Resolves Yomitan's absolute URLs, and replaces the modules that need the extension or its build. */
const yomitanPaths = {
    name: 'yomitan-paths',
    setup({onResolve}) {
        onResolve({filter: /^\/images\//}, ({path}) => ({path: yomitan + path}));
        // a 10 MB font with the stroke order of kanji; the phone's font replaces it
        onResolve({filter: /^\/data\/fonts\//}, ({path}) => ({path, external: true}));
        // Yomitan's build creates ext/lib from dev/lib
        onResolve({filter: /\/lib\/(hangul-js|kanji-processor)\.js$/}, ({path}) => ({path: `${yomitan}/../dev/lib/${basename(path)}`}));
        onResolve({filter: /\/simple-dom-parser\.js$/}, () => ({path: resolvePath('src/shims/simple-dom-parser.js')}));
        onResolve({filter: /\/fetch-utilities\.js$/}, () => ({path: resolvePath('src/shims/fetch-utilities.js')}));
    },
};

/** @type {import('esbuild').BuildOptions} */
export const options = {
    entryPoints: {bundle: resolvePath('src/main.js'), style: resolvePath('src/style.css')},
    bundle: true,
    format: 'iife',
    minify: true,
    // features newer than this are rewritten, so the page also runs in the WebView of older phones
    target: 'chrome100',
    alias: {'yomitan': yomitan},
    // the libraries that files in dev/lib import
    nodePaths: [resolvePath('node_modules')],
    loader: {'.html': 'text', '.svg': 'dataurl'},
    plugins: [yomitanPaths],
    legalComments: 'none',
    outdir: output,
};

/** Bundles into `output` and copies the page next to it. */
async function run() {
    await rm(output, {recursive: true, force: true});
    await mkdir(output, {recursive: true});
    await cp(resolvePath('index.html'), `${output}/index.html`);

    if (process.argv.includes('--watch')) {
        await (await context(options)).watch();
        return;
    }
    await build(options);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) { await run(); }
