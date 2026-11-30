const PREFIX = 'campus.chat.'

// 会话数据结构：{ key: string, label: string, createdAt: number, updatedAt: number, expiresAt?: number }
// 登录用户 key 为数据库 sessionId（字符串化），游客 key 为 UUID v4

/**
 * 【新增·修复游客会话缓存过期】
 * 后端游客消息存在 Redis（chat:visitor:msg:<vid>），TTL 24 小时，且每产生一轮新对话就重新续期 24 小时
 * （见 UserChatServiceImpl#persistStreamExchange 里的 expire(msgKey, 24, TimeUnit.HOURS)）。
 * 而前端会话列表存在 localStorage 里原本永不过期，于是出现"侧边栏还留着标题、点进去已经空了"。
 * 这里给游客会话补一个与服务端同规则的 expiresAt，读取时清理过期项；
 * 登录用户的数据在 MySQL 里永久保留，不写 expiresAt，也就永不被清理。
 */
export const GUEST_SCOPE = 'guest'
export const GUEST_SESSION_TTL = 24 * 60 * 60 * 1000

export function getScope(isLogin, userId) {
  // 【原代码保留】return isLogin ? `user.${userId}` : 'guest'
  return isLogin ? `user.${userId}` : GUEST_SCOPE
}

export function loadSessions(scope) {
  try {
    const list = JSON.parse(localStorage.getItem(PREFIX + scope + '.sessions'))
    // 【原代码保留】return Array.isArray(list) ? list.sort((a, b) => b.updatedAt - a.updatedAt) : []
    if (!Array.isArray(list)) return []
    const now = Date.now()
    let dirty = false
    const alive = []
    for (const item of list) {
      // 兼容旧版本：以前没写 expiresAt，按 updatedAt + 24h 补一次，
      // 让已经躺在 localStorage 里很久的游客会话也能被这次清理带走
      if (scope === GUEST_SCOPE && !item.expiresAt) {
        item.expiresAt = (item.updatedAt || now) + GUEST_SESSION_TTL
        dirty = true
      }
      if (item.expiresAt && item.expiresAt <= now) {
        dirty = true
        continue
      }
      alive.push(item)
    }
    // 有过期项或做过补写，就把清理结果落回 localStorage，避免每次进页面重复过滤一遍
    if (dirty) saveSessions(scope, alive)
    return alive.sort((a, b) => b.updatedAt - a.updatedAt)
  } catch {
    return []
  }
}

export function saveSessions(scope, sessions) {
  localStorage.setItem(PREFIX + scope + '.sessions', JSON.stringify(sessions))
}

export function upsertSession(scope, session) {
  const list = loadSessions(scope)
  // 【新增】游客会话新建时就带上到期时间，和后端 createSession 给 Redis 设 24h TTL 同一时刻
  const next = scope === GUEST_SCOPE ? { ...session, expiresAt: Date.now() + GUEST_SESSION_TTL } : session
  const index = list.findIndex((item) => item.key === next.key)
  // 【原代码保留】list[index] = { ...list[index], ...session }
  if (index >= 0) {
    list[index] = { ...list[index], ...next }
  } else {
    // 【原代码保留】list.unshift(session)
    list.unshift(next)
  }
  saveSessions(scope, list)
  return [...list].sort((a, b) => b.updatedAt - a.updatedAt)
}

export function touchSession(scope, key) {
  const list = loadSessions(scope)
  const index = list.findIndex((item) => item.key === key)
  if (index >= 0) {
    list[index].updatedAt = Date.now()
    // 【新增】每完成一轮对话就续期，对应后端每轮 rightPush 之后重新 expire 24 小时
    if (scope === GUEST_SCOPE) list[index].expiresAt = Date.now() + GUEST_SESSION_TTL
    saveSessions(scope, list)
  }
  return [...list].sort((a, b) => b.updatedAt - a.updatedAt)
}

export function removeSession(scope, key) {
  const list = loadSessions(scope).filter((item) => item.key !== key)
  saveSessions(scope, list)
  return list
}

export function loadCurrentKey(scope) {
  return localStorage.getItem(PREFIX + scope + '.current') || ''
}

export function saveCurrentKey(scope, key) {
  if (key) {
    localStorage.setItem(PREFIX + scope + '.current', key)
  } else {
    localStorage.removeItem(PREFIX + scope + '.current')
  }
}

export function uuidv4() {
  if (window.crypto && typeof window.crypto.randomUUID === 'function') {
    return window.crypto.randomUUID()
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0
    const v = c === 'x' ? r : (r & 0x3) | 0x8
    return v.toString(16)
  })
}
