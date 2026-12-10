// Prerender the public landing page into dist/index.html at build time.
// Renders LandingPage with react-dom/server and injects the static HTML
// into #root, so crawlers see the landing content without running JS.
// The client app still mounts with createRoot and takes over exactly as
// before — no hydration, the static markup is replaced on mount.
//
// Bundling uses vite itself (vite build --ssr): this repo runs Vite 8,
// which bundles with rolldown and ships no esbuild binary.
import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const root = process.cwd()
const viteBin = join(root, 'node_modules', '.bin', 'vite')
const ssrDir = join(root, 'node_modules', '.tmp', 'ssr-prerender')
const distHtml = join(root, 'dist', 'index.html')

// 1. SSR-bundle the prerender entry with vite.
execFileSync(
  viteBin,
  [
    'build',
    '--ssr',
    'scripts/prerender-entry.tsx',
    '--outDir',
    ssrDir,
    '--emptyOutDir',
    '--logLevel',
    'warn',
  ],
  { stdio: 'inherit' },
)

// 2. Render to static HTML.
const html = execFileSync('node', [join(ssrDir, 'prerender-entry.js')], {
  encoding: 'utf8',
})
if (!html.includes('Lose weight together')) {
  throw new Error('prerender: rendered landing HTML is missing the hero copy')
}
if (!html.includes('How is the winner decided?')) {
  throw new Error('prerender: rendered landing HTML is missing the FAQ')
}

// 3. Inject into dist/index.html.
const marker = '<div id="root"></div>'
const dist = readFileSync(distHtml, 'utf8')
if (!dist.includes(marker)) {
  throw new Error('prerender: dist/index.html has no empty #root div to inject into')
}
writeFileSync(distHtml, dist.replace(marker, `<div id="root">${html}</div>`))
console.log(`prerender: injected ${html.length} chars of landing HTML into dist/index.html`)
