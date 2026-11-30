import { TOKEN_KEY } from '../stores/user'

const BASE = '/api'
const DEFAULT_TIMEOUT = 30000

export { BASE }

export class ApiError extends Error {
  constructor(code, msg) {
    super(msg)
    this.code = code
  }
}

function buildQuery(query) {
  if (!query) return ''
  const params = new URLSearchParams()
  Object.entries(query).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      params.append(key, String(value))
    }
  })
  const qs = params.toString()
  return qs ? `?${qs}` : ''
}

// 使用 XMLHttpRequest 以兼容后端"GET + JSON body"的接口（fetch 不允许 GET 携带 body）
// signal: 传入 AbortSignal 可主动中断请求（如停止 AI 生成）
export function request(path, options = {}) {
  const { method = 'GET', body = null, query = null, timeout = DEFAULT_TIMEOUT, signal = null } = options
  const url = `${BASE}${path}${buildQuery(query)}`
  const token = localStorage.getItem(TOKEN_KEY)

  return new Promise((resolve, reject) => {
    if (signal && signal.aborted) {
      reject(new ApiError(499, '已停止生成'))
      return
    }

    const xhr = new XMLHttpRequest()
    const cleanup = () => {
      if (signal) signal.removeEventListener('abort', onAbort)
    }
    const onAbort = () => xhr.abort()
    if (signal) signal.addEventListener('abort', onAbort, { once: true })

    xhr.open(method, url, true)
    xhr.timeout = timeout
    xhr.setRequestHeader('Accept', 'application/json')
    if (token) {
      xhr.setRequestHeader('Authorization', `Bearer ${token}`)
    }
    if (body !== null && body !== undefined) {
      xhr.setRequestHeader('Content-Type', 'application/json;charset=UTF-8')
    }

    xhr.onload = () => {
      cleanup()
      let json = null
      try {
        json = JSON.parse(xhr.responseText)
      } catch {
        json = null
      }
      if (xhr.status >= 200 && xhr.status < 300) {
        if (json && typeof json === 'object' && 'code' in json) {
          if (json.code === 200) {
            resolve(json.data)
          } else if (json.code === 401) {
            window.dispatchEvent(new CustomEvent('auth-expired'))
            reject(new ApiError(401, json.msg || '登录状态已失效，请重新登录'))
          } else {
            reject(new ApiError(json.code, json.msg || '操作失败'))
          }
        } else {
          reject(new ApiError(-1, '服务响应格式异常'))
        }
      } else if (json && json.msg) {
        reject(new ApiError(xhr.status, json.msg))
      } else {
        reject(
          new ApiError(
            xhr.status,
            xhr.status === 404
              ? '接口不存在（HTTP 404）'
              : '服务暂不可用，请确认后端服务是否已启动'
          )
        )
      }
    }
    xhr.onerror = () => {
      cleanup()
      reject(new ApiError(-1, '网络异常，请检查网络或后端服务是否启动'))
    }
    xhr.ontimeout = () => {
      cleanup()
      reject(new ApiError(408, '请求超时，请稍后重试'))
    }
    xhr.onabort = () => {
      cleanup()
      reject(new ApiError(499, '已停止生成'))
    }

    xhr.send(body === null || body === undefined ? null : JSON.stringify(body))
  })
}
