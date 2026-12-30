import { build } from 'vite'
import { mark } from './control-ids.mjs'

for (const mode of ['offline', 'live']) {
  if (process.argv[2] && process.argv[2] !== mode) continue
  const on = mode === 'live'
  await build({
    configFile: 'vite.config.js',
    logLevel: 'warn',
    plugins: [{ name: 'audit-only', enforce: 'pre', transform: mark }],
    define: {
      'import.meta.env.VITE_CIMI_LIVE': JSON.stringify(on ? '1' : '0'),
      'import.meta.env.VITE_CIMI_SEED': JSON.stringify(on ? '1' : '0'),
    },
    build: { outDir: 'test-results/audit/' + mode },
  })
}
