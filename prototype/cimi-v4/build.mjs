import { readFileSync as read, writeFileSync as write, readdirSync } from 'node:fs'
import { build } from 'esbuild'
import { fileURLToPath } from 'node:url'
process.chdir(fileURLToPath(new URL('.', import.meta.url)))
const src = [
  'state',
  'components',
  'workbench',
  'chat',
  'threads',
  'builders',
  'tasks',
  'resources',
  'operations',
  'admin',
  'app',
]
  .map((f) => read(f + '.jsx', 'utf8'))
  .join('\n')
const out = await build({
  stdin: { contents: src, loader: 'jsx', resolveDir: process.cwd() },
  bundle: true,
  metafile: true,
  write: false,
  treeShaking: true,
  format: 'iife',
  target: 'es2022',
  define: { 'process.env.NODE_ENV': '"production"' },
  minify: true,
  legalComments: 'inline',
  charset: 'utf8',
})
const data = (f, ty) => 'data:' + ty + ';base64,' + read(f).toString('base64')
const css = ['style', 'tokens', 'base', 'screen', 'compact', 'threads']
  .map((f) => read(f + '.css', 'utf8'))
  .join('\n')
  .replace('INTER_FILE', () =>
    data('node_modules/@fontsource-variable/inter/files/inter-latin-wght-normal.woff2', 'font/woff2'),
  )
  .replace('TEAM_FACES', () => data('../cimi-chat/assets/profiles.png', 'image/png'))
const code = out.outputFiles[0].text.replace(/<\/script/gi, '<\\/script')
const notices = new Map()
for (const file of [...Object.keys(out.metafile.inputs), 'node_modules/@fontsource-variable/inter/fonts']) {
  const pkg = file.match(/^node_modules\/(?:@[^/]+\/)?[^/]+/)?.[0]
  if (!pkg || notices.has(pkg)) continue
  const license = readdirSync(pkg).find((f) => /^licen[cs]e(\..*)?$/i.test(f))
  if (license) notices.set(pkg, read(pkg + '/' + license, 'utf8'))
}
const credits = Array.from(notices, ([pkg, txt]) => pkg.slice(13) + '\n' + txt).join('\n')
const html =
  '<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="#ffffff"><title>Cimi Teams</title><meta name="description" content="Cimi Teams 离线交互原型。与专业 Bot 和小队讨论，查看协作任务，复核并验收成果。"><style>' +
  css +
  '</style></head><body><div id="root"><main class="loading" aria-live="polite">Cimi Teams 正在准备工作台…<noscript>请启用 JavaScript 以体验离线原型。</noscript></main></div><script>' +
  code +
  '</script><script type="text/plain" id="licenses">\n' +
  credits.replace(/<\/script/gi, '<\\/script') +
  '\n</script></body></html>'
write('../Cimi-Teams-V4.html', html)
console.log('Cimi-Teams-V4.html', Buffer.byteLength(html), 'bytes')
