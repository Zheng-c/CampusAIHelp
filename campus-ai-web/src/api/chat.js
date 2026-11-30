import { ApiError, BASE, request } from './request'
import { TOKEN_KEY } from '../stores/user'

// 后端 /chat/send 为同步阻塞调用大模型，需较长超时
const CHAT_TIMEOUT = 120000

export function createSession(data = {}) {
  return request('/user/chat/session/create', { method: 'POST', body: data })
}

/**
 * 【已停用，保留备用】同步发送：整段回答生成完才返回。
 * 现改走 sendChatMessageStream（后端 POST /user/chat/send/stream，SSE 逐字返回），
 * 这样能看到实时生成过程，且"停止生成"会真正断开到大模型的请求。
 */
// export function sendChatMessage({ sessionId = null, visitorSessionId = null, question, signal = null }) {
//   return request('/user/chat/send', {
//     method: 'POST',
//     body: { sessionId, visitorSessionId, question },
//     timeout: CHAT_TIMEOUT,
//     signal
//   })
// }

/**
 * 【新增】流式发送提问。
 *
 * 后端返回 text/event-stream，事件约定：
 *   delta -> {"text":"增量文本"}
 *   done  -> ChatSendVO 的 JSON（messageId / visitorMessageIndex / aiAnswer / knowledgeBaseId）
 *   error -> {"msg":"错误提示"}
 *
 * 这里不能用 EventSource：它只支持 GET。必须用 fetch + ReadableStream 手工拆 SSE 帧。
 * signal 由调用方传入 AbortController 的 signal，abort() 会立即关闭连接，
 * 后端的 doOnCancel 随即停止转发并保存已生成的部分回答。
 */
export async function sendChatMessageStream({
  sessionId = null,
  visitorSessionId = null,
  question,
  signal = null,
  onDelta = () => {}
}) {
  const token = localStorage.getItem(TOKEN_KEY)
  const headers = {
    'Content-Type': 'application/json;charset=UTF-8',
    Accept: 'text/event-stream'
  }
  if (token) headers.Authorization = `Bearer ${token}`

  let response
  try {
    response = await fetch(`${BASE}/user/chat/send/stream`, {
      method: 'POST',
      headers,
      body: JSON.stringify({ sessionId, visitorSessionId, question }),
      signal
    })
  } catch (e) {
    if (e.name === 'AbortError') throw new ApiError(499, '已停止生成')
    throw new ApiError(-1, '网络异常，请检查网络或后端服务是否启动')
  }

  if (!response.ok) {
    // 例如 403 / 404，或后端在建立 SSE 之前就抛了异常返回 JSON
    let msg = '服务暂不可用，请确认后端服务是否已启动'
    try {
      const json = await response.json()
      if (json && json.msg) msg = json.msg
    } catch {
      /* 忽略 */
    }
    if (response.status === 401) window.dispatchEvent(new CustomEvent('auth-expired'))
    throw new ApiError(response.status, msg)
  }
  if (!response.body) throw new ApiError(-1, '当前浏览器不支持流式读取')

  const contentType = response.headers.get('content-type') || ''
  if (!contentType.includes('text/event-stream')) {
    // 说明这次请求并没有真的进入 SSE 流程（全局异常处理器返回了普通 JSON）
    let msg = '服务响应格式异常'
    try {
      const json = await response.json()
      if (json && json.msg) msg = json.msg
    } catch {
      /* 忽略 */
    }
    throw new ApiError(-1, msg)
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let done = null

  try {
    while (true) {
      let chunk
      try {
        chunk = await reader.read()
      } catch (e) {
        if (signal && signal.aborted) throw new ApiError(499, '已停止生成')
        throw new ApiError(-1, '回答过程中断，请重试')
      }
      if (chunk.done) break
      // stream:true 保证被拆开的多字节中文字符不会乱码
      buffer += decoder.decode(chunk.value, { stream: true })

      // SSE 帧之间用空行分隔，兼容 \n\n 与 \r\n\r\n
      let idx
      while ((idx = findFrameEnd(buffer)) !== -1) {
        const rawFrame = buffer.slice(0, idx)
        buffer = buffer.slice(idx + 2)
        const evt = parseFrame(rawFrame)
        if (!evt) continue
        if (evt.event === 'delta') {
          onDelta(evt.payload?.text || '')
        } else if (evt.event === 'done') {
          done = evt.payload
        } else if (evt.event === 'error') {
          throw new ApiError(500, evt.payload?.msg || 'AI 服务异常，请稍后重试')
        }
      }
    }
  } finally {
    reader.releaseLock()
  }

  if (done) return done
  // 流结束却没有收到 done：连接被中途切断
  throw new ApiError(499, '已停止生成')
}

function findFrameEnd(buf) {
  const a = buf.indexOf('\n\n')
  const b = buf.indexOf('\r\n\r\n')
  if (a === -1) return b === -1 ? -1 : b + 2
  if (b === -1) return a
  return a < b ? a : b + 2
}

function parseFrame(frame) {
  let event = 'message'
  const dataLines = []
  for (const line of frame.split(/\r?\n/)) {
    if (!line || line.startsWith(':')) continue // 空行与注释行
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      // 按 SSE 规范，同帧内多个 data 行以换行拼接
      dataLines.push(line.slice(5).replace(/^ /, ''))
    }
  }
  if (dataLines.length === 0) return null
  const data = dataLines.join('\n')
  let payload = null
  try {
    payload = JSON.parse(data)
  } catch {
    payload = {}
  }
  return { event, payload }
}

export function getMessageList({ sessionId = null, visitorSessionId = null }) {
  return request('/user/chat/message/list', { query: { sessionId, visitorSessionId } })
}

export function submitFeedback(messageId, feedback) {
  return request('/user/chat/message/feedback', {
    method: 'PUT',
    body: { messageId, feedback }
  })
}
