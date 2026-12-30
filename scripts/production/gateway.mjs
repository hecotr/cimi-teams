import { randomBytes, randomUUID } from 'node:crypto'
import { createServer as internal, request } from 'node:http'
import { createServer } from 'node:https'
import { readFile, rename, writeFile } from 'node:fs/promises'
import { exportJWK, generateKeyPair, SignJWT } from 'jose'
import { authenticate, identity } from './accounts.mjs'
import { calculateLedger } from './worker/dist/local.js'

const { ISSUER, PORT, MODE, STATE, KEY_PORT, TEAMS_HTTP_PORT, TEAMS_WORKER_TOKEN_FILE } = process.env
const host = '127.0.0.1'
const cookie = '__Host-cimi-' + MODE
const sessions = new Map()
const login = await readFile(new URL('login.html', import.meta.url), 'utf8')
const app = await readFile(new URL('index.html', import.meta.url))
const alg = 'RS256',
  kid = randomUUID()
const { publicKey, privateKey } = await generateKeyPair(alg, { modulusLength: 3072 })
const jwks = JSON.stringify({ keys: [{ ...(await exportJWK(publicKey)), kid, alg, use: 'sig' }] })
const token = (claims) =>
  new SignJWT(claims)
    .setProtectedHeader({ alg, kid, typ: 'JWT' })
    .setIssuer(ISSUER)
    .setAudience('cimi-teams')
    .setIssuedAt()
    .setExpirationTime('90s')
    .sign(privateKey)
internal((req, res) => {
  if (req.url !== '/keys' || req.method !== 'GET') return res.writeHead(404).end()
  res.writeHead(200, { 'content-type': 'application/json' }).end(jwks)
}).listen(Number(KEY_PORT), host)
async function rotate() {
  const jwt = await token({ sub: 'teams-dispatch', scope: 'teams.worker', actor_type: 'AGENT' })
  const next = TEAMS_WORKER_TOKEN_FILE + '.' + randomUUID()
  await writeFile(next, jwt, { flag: 'wx', mode: 0o600 })
  await rename(next, TEAMS_WORKER_TOKEN_FILE)
}
await rotate()
setInterval(rotate, 45000)
let attempts = 0,
  busy = 0
setInterval(() => {
  attempts = 0
  for (const [key, session] of sessions) if (session.until <= Date.now()) sessions.delete(key)
}, 60000)
const tls = {
  cert: await readFile(STATE + '/cert.pem'),
  key: await readFile(STATE + '/key.pem'),
  minVersion: 'TLSv1.2',
}
const headers = [
  'content-type',
  'content-length',
  'accept',
  'if-match',
  'if-none-match',
  'range',
  'idempotency-key',
  'x-request-id',
]
const forwarded = [
  'content-type',
  'content-length',
  'content-disposition',
  'etag',
  'content-range',
  'accept-ranges',
  'x-trace-id',
  'retry-after',
]
const pick = (source, keys) => Object.fromEntries(keys.filter((k) => k in source).map((k) => [k, source[k]]))

createServer(tls, async (req, res) => {
  res.setHeader('Cache-Control', 'no-store')
  res.setHeader('X-Content-Type-Options', 'nosniff')
  res.setHeader('Referrer-Policy', 'same-origin')
  res.setHeader(
    'Content-Security-Policy',
    "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; font-src 'self' data:; img-src 'self' data: blob:; connect-src 'self'; object-src 'none'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'",
  )
  const html = (status, content) =>
    res.writeHead(status, { 'content-type': 'text/html; charset=utf-8' }).end(content)
  const fail = (status, message) => {
    if (res.headersSent) return res.destroy()
    res
      .writeHead(status, { 'content-type': 'application/json' })
      .end(JSON.stringify({ code: 'GATEWAY_' + status, message }))
  }
  try {
    const { method, url, headers: h } = req
    if (
      h.host !== host + ':' + PORT ||
      (h.origin && h.origin !== ISSUER) ||
      (!['GET', 'HEAD'].includes(method) && h.origin !== ISSUER) ||
      h['sec-fetch-site'] === 'cross-site' ||
      h['x-cimi-local-user'] ||
      h.authorization
    )
      return fail(403, '请从当前工作区操作')
    const sid = (h.cookie || '')
      .split(';')
      .map((c) => c.trim())
      .find((c) => c.startsWith(cookie + '='))
      ?.slice(cookie.length + 1)
    const setCookie = (value, seconds) =>
      res.setHeader(
        'Set-Cookie',
        cookie + '=' + value + '; Path=/; Secure; HttpOnly; SameSite=Strict; Max-Age=' + seconds,
      )
    if (url === '/auth/logout' && method === 'POST') {
      sessions.delete(sid)
      setCookie('', 0)
      return res.writeHead(204).end()
    }
    if (url === '/auth/login' && method === 'POST') {
      if (!h['content-type']?.startsWith('application/x-www-form-urlencoded'))
        return fail(415, '登录表单格式错误')
      if (Number(h['content-length']) > 4096) return fail(413, '表单过长')
      let data = ''
      for await (const chunk of req) {
        data += chunk
        if (data.length > 4096) return fail(413, '表单过长')
      }
      if (++attempts > 40 || busy >= 3) return html(429, login.replace('<!--error-->', '请稍后重试'))
      const form = new URLSearchParams(data)
      busy++
      const session = await authenticate(form.get('username'), form.get('password') || '').finally(
        () => busy--,
      )
      if (!session) return html(401, login.replace('<!--error-->', '账号或密码有误，或账号已停用'))
      sessions.delete(sid)
      const key = randomBytes(32).toString('base64url')
      sessions.set(key, session)
      setCookie(key, 28800)
      return res.writeHead(303, { location: '/' }).end()
    }
    const profile = await identity(sessions.get(sid))
    if (method === 'GET' && ['/', '/index.html'].includes(url.split('?')[0]))
      return html(200, profile ? app : login)
    if (url === '/auth/status' && method === 'GET' && profile) {
      const [health, heartbeat, revision] = await Promise.all([
        fetch('http://127.0.0.1:' + TEAMS_HTTP_PORT + '/actuator/health', {
          signal: AbortSignal.timeout(4000),
        })
          .then((r) => r.ok)
          .catch(() => false),
        readFile(STATE + '/heartbeat', 'utf8')
          .then(Number)
          .catch(() => 0),
        readFile(STATE + '/ready', 'utf8').catch(() => ''),
      ])
      const up = Boolean(heartbeat) && Date.now() - heartbeat < 35000
      return res.writeHead(200, { 'content-type': 'application/json' }).end(
        JSON.stringify({
          name: profile.name,
          health,
          heartbeat,
          worker: up,
          revision: revision.trim(),
          mode: MODE,
        }),
      )
    }
    if (!url.startsWith('/api/v1/') || !['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD'].includes(method))
      return fail(404, '找不到资源')
    if (!profile) return fail(401, '请重新登录')
    if (url === '/api/v1/agents:draft-trial') {
      if (method !== 'POST') return fail(405, '请提交试聊明细')
      if (h['content-type']?.split(';')[0].trim() !== 'application/json')
        return fail(415, '请使用 JSON 提交试聊明细')
      const chunks = []
      let length = 0
      for await (const chunk of req) {
        length += chunk.length
        if (length > 32768) return fail(413, '试聊明细过长，请分批核算')
        chunks.push(chunk)
      }
      let text
      try {
        text = JSON.parse(Buffer.concat(chunks).toString('utf8'))?.text
      } catch {
        return fail(400, '试聊请求格式错误')
      }
      if (typeof text !== 'string' || !text.trim()) return fail(400, '请先输入试聊明细')
      if (text.length > 8192) return fail(413, '试聊明细过长，请分批核算')
      const answer = calculateLedger(text)
      if (!answer) return fail(422, '未识别表头，请按提示粘贴退货台账或支付流水。')
      return res
        .writeHead(200, { 'content-type': 'application/json; charset=utf-8' })
        .end(JSON.stringify({ code: 'OK', data: { answer } }))
    }
    const upstream = request(
      {
        hostname: host,
        port: Number(TEAMS_HTTP_PORT),
        method,
        path: url,
        headers: { ...pick(h, headers), authorization: 'Bearer ' + (await token(profile)) },
      },
      (response) => {
        res.writeHead(response.statusCode, pick(response.headers, forwarded))
        response.on('error', () => res.destroy()).pipe(res)
      },
    )
    upstream.setTimeout(60000, () => upstream.destroy(new Error('timeout')))
    upstream.on('error', () => fail(502, 'Teams 服务暂时不可用'))
    res.on('close', () => upstream.destroy())
    req.pipe(upstream)
  } catch (error) {
    console.error('Gateway request failed', error.code || error.name)
    fail(503, '服务暂时不可用，请稍后重试')
  }
}).listen(Number(PORT), host, () => console.log('Teams listening at ' + ISSUER))
