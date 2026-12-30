import { generateKeyPairSync, sign, randomUUID } from 'node:crypto'
import { createServer, request } from 'node:http'
import { readFile, rename, writeFile } from 'node:fs/promises'

const host = '127.0.0.1'
const port = 5186
const users = new Map(Object.entries({ me: '林澈', yan: '陈研', lu: '陆辰', guest: '顾言' }))
const origin = 'http://' + host + ':' + port
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
const kid = randomUUID()
const jwks = { keys: [{ ...publicKey.export({ format: 'jwk' }), kid, alg: 'RS256', use: 'sig' }] }
const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url')
const index = new URL('../../prototype/cimi-teams-v5/dist-live/index.html', import.meta.url)

function identity(claims) {
  const iat = Math.floor(Date.now() / 1000)
  const payload = encode({ ...claims, iat, exp: iat + 90 })
  const input = encode({ kid, alg: 'RS256', typ: 'JWT' }) + '.' + payload
  return input + '.' + sign('RSA-SHA256', Buffer.from(input), privateKey).toString('base64url')
}

const tokenFile = process.env.TEAMS_WORKER_TOKEN_FILE
if (!tokenFile) throw new Error('Set TEAMS_WORKER_TOKEN_FILE to a path in the private run directory')
async function rotateWorkerToken() {
  const token = identity({ sub: 'cimi-dispatch', scope: 'teams.worker', actor_type: 'AGENT' })
  const tmp = tokenFile + '.' + randomUUID()
  await writeFile(tmp, token, { mode: 0o600, flag: 'wx' })
  await rename(tmp, tokenFile)
}
await rotateWorkerToken()
setInterval(rotateWorkerToken, 45000)

createServer(async (req, res) => {
  const send = (status, type, body) => {
    res.writeHead(status, { 'Content-Type': type, 'Cache-Control': 'no-store' })
    res.end(body)
  }
  if (req.headers.host !== host + ':' + port ||
      (req.headers.origin && req.headers.origin !== origin) ||
      req.headers['sec-fetch-site'] === 'cross-site') {
    return send(403, 'text/plain', 'Only the local workbench may use this server.')
  }
  if (req.url === '/local/jwks') return send(200, 'application/json', JSON.stringify(jwks))
  if (req.url.startsWith('/api/v1/')) {
    const sub = req.headers['x-cimi-local-user'] ?? 'me'
    if (!users.has(sub)) return send(403, 'text/plain', 'Unknown local account')
    const roles = sub === 'me' ? ['USER', 'ADMIN'] : ['USER']
    const headers = { ...req.headers, host: host + ':18080', authorization: 'Bearer ' + identity({ sub, name: users.get(sub), roles }) }
    delete headers['x-cimi-local-user']
    const upstream = request({ hostname: host, port: 18080, path: req.url, method: req.method, headers }, response => {
      res.writeHead(response.statusCode, response.headers)
      response.pipe(res)
    })
    upstream.on('error', () => {
      if (res.headersSent) return res.destroy()
      send(502, 'application/json', JSON.stringify({ code: 'OFFLINE', message: 'Java 服务暂时不可用' }))
    })
    return req.pipe(upstream)
  }
  if (!['/', '/index.html'].includes(req.url?.split('?')[0])) return send(404, 'text/plain', 'Not found')
  try {
    send(200, 'text/html; charset=utf-8', await readFile(index))
  } catch {
    send(503, 'text/plain; charset=utf-8', '正在构建 Cimi Teams，请稍后刷新。')
  }
}).listen(port, host, () => console.log('Cimi Teams 本地联调入口 ' + origin))
