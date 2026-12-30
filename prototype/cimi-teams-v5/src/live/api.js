export const live = import.meta.env?.VITE_CIMI_LIVE === '1'
export const seeded = live && import.meta.env.VITE_CIMI_SEED === '1'

export const standalone = live && !seeded

export const localUser =
  seeded && typeof sessionStorage !== 'undefined' ? sessionStorage.getItem('cimi.local.user') : null

export async function api(path, { method = 'GET', body, signal, headers = {}, binary = false } = {}) {
  const form = body instanceof FormData
  const response = await fetch('/api/v1' + path, {
    method,
    signal: signal ?? AbortSignal.timeout(30000),
    cache: 'no-store',
    headers: {
      ...(body !== undefined && !form ? { 'Content-Type': 'application/json' } : {}),
      ...(localUser && { 'X-Cimi-Local-User': localUser }),
      ...headers,
    },
    body: form ? body : JSON.stringify(body),
  })
  if (binary && response.ok) return response.blob()
  const result = await response.json().catch(() => null)
  if (!response.ok || result?.code !== 'OK') {
    const message = response.status === 401 ? '登录已过期，请重新登录' : '服务请求失败，请稍后重试'
    throw Object.assign(new Error(result?.message || message), {
      status: response.status,
      code: result?.code,
      traceId: result?.traceId,
    })
  }
  return result.data
}

// Limit parallel reads on first load when a project has many tasks or discussions.
export async function loadInGroups(items, read) {
  for (let start = 0; start < items.length; start += 4) {
    await Promise.all(items.slice(start, start + 4).map(read))
  }
}
