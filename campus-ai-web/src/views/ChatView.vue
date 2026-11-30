<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'
import { createSession, getMessageList, sendChatMessageStream, submitFeedback } from '../api/chat'
// 【改】原先走同步接口 sendChatMessage（整段回答生成完才返回），现改为流式接口；
// import { createSession, getMessageList, sendChatMessage, submitFeedback } from '../api/chat'
import { logout as logoutApi } from '../api/auth'
import {
  getScope,
  loadCurrentKey,
  loadSessions,
  removeSession,
  saveCurrentKey,
  touchSession,
  upsertSession,
  uuidv4
} from '../utils/chat-store'
import MessageItem from '../components/chat/MessageItem.vue'
import ChatInput from '../components/chat/ChatInput.vue'
import Welcome from '../components/chat/Welcome.vue'

const router = useRouter()
const userStore = useUserStore()

const scope = computed(() => getScope(userStore.isLogin, userStore.userId))

const sessions = ref([])
const currentKey = ref('')
const messages = ref([])
// 每个会话独立的生成状态：key -> { question, controller, answer }，互不打断
// answer 为该会话已收到的流式增量文本，为空表示大模型还没吐出第一个 token
const pending = reactive({})
const creatingSession = ref(false)
const loadingHistory = ref(false)
const sidebarOpen = ref(typeof window !== 'undefined' && window.innerWidth > 900)

// 已加载历史消息缓存（非响应式，仅作即时渲染用，切回会话时仍会静默刷新）
const messagesCache = new Map()

// 【新增】判定游客会话"服务端数据已过期"的宽限期，避开刚发第一条就被中断的边界情况
const EXPIRED_GRACE_MS = 60 * 1000

const scrollRef = ref(null)

const currentPending = computed(() => pending[currentKey.value] || null)

// 【改】生成中除了显示"我的提问"，还要显示"正在流式生长的 AI 回答"
// 旧实现：只追加用户提问 + 一个"正在思考"占位
// const displayMessages = computed(() => {
//   if (currentPending.value) {
//     return [
//       ...messages.value,
//       { senderType: 1, content: currentPending.value.question, feedback: null, _local: true }
//     ]
//   }
//   return messages.value
// })
const displayMessages = computed(() => {
  const p = currentPending.value
  if (!p) return messages.value
  const list = [...messages.value, { senderType: 1, content: p.question, feedback: null, _local: true }]
  // 第一个 token 到达前只显示"正在思考"，到达后用一个本地 AI 气泡逐字生长
  if (p.answer) {
    list.push({ senderType: 2, content: p.answer, feedback: null, _local: true, _streaming: true })
  }
  return list
})

const groupedSessions = computed(() => {
  const now = new Date()
  const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const weekStart = todayStart - 6 * 86400000
  const groups = [
    { label: '今天', items: [] },
    { label: '近 7 天', items: [] },
    { label: '更早', items: [] }
  ]
  for (const s of sessions.value) {
    if (s.updatedAt >= todayStart) groups[0].items.push(s)
    else if (s.updatedAt >= weekStart) groups[1].items.push(s)
    else groups[2].items.push(s)
  }
  return groups.filter((g) => g.items.length > 0)
})

const currentSession = computed(() => sessions.value.find((s) => s.key === currentKey.value))

const identity = (key) =>
  userStore.isLogin
    ? { sessionId: Number(key), visitorSessionId: null }
    : { sessionId: null, visitorSessionId: key }

function scrollToBottom() {
  nextTick(() => {
    const el = scrollRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

watch([displayMessages, currentPending], scrollToBottom, { deep: true })

async function loadMessages(key) {
  if (!key) {
    messages.value = []
    return
  }
  const cached = messagesCache.get(key)
  messages.value = cached || []
  if (!cached) loadingHistory.value = true
  try {
    const list = (await getMessageList(identity(key))) || []
    // 【新增·自愈】游客会话能出现在侧边栏，说明它至少有过一轮对话；服务端却返回空列表，
    // 只可能是 Redis 里的消息已过期（24h TTL）或被清空（例如后端重启且没开持久化）。
    // 这时把这条"有标题没内容"的僵尸会话直接清掉，而不是让用户对着空白页困惑。
    // 60 秒宽限期：刚发出第一条就被中断、后端按规则未落库的会话不算过期。
    if (!userStore.isLogin && list.length === 0) {
      const local = sessions.value.find((s) => s.key === key)
      if (local && Date.now() - local.updatedAt > EXPIRED_GRACE_MS) {
        messagesCache.delete(key)
        sessions.value = removeSession(scope.value, key)
        if (currentKey.value === key) newConversation()
        ElMessage.info('该会话的记录已过期，已自动清除')
        return
      }
    }
    messagesCache.set(key, list)
    if (currentKey.value === key) messages.value = list
  } catch (e) {
    if (!cached) {
      messages.value = []
      ElMessage.error(e.message || '历史消息加载失败')
    }
  } finally {
    loadingHistory.value = false
  }
}

function selectConversation(key) {
  currentKey.value = key || ''
  saveCurrentKey(scope.value, key || '')
  loadMessages(key)
}

function newConversation() {
  selectConversation('')
}

function removeConversation(key) {
  // 正在生成的会话被删除时，中断其请求
  if (pending[key]) {
    pending[key].controller?.abort()
    delete pending[key]
  }
  messagesCache.delete(key)
  sessions.value = removeSession(scope.value, key)
  if (key === currentKey.value) {
    newConversation()
  }
}

async function ensureSession(firstQuestion) {
  let key
  if (userStore.isLogin) {
    const vo = await createSession({})
    key = String(vo.sessionId)
  } else {
    const vid = uuidv4()
    await createSession({ visitorSessionId: vid })
    key = vid
  }
  currentKey.value = key
  saveCurrentKey(scope.value, key)
  sessions.value = upsertSession(scope.value, {
    key,
    label: firstQuestion.slice(0, 30),
    createdAt: Date.now(),
    updatedAt: Date.now()
  })
  return key
}

async function onSend(question) {
  const text = (question || '').trim()
  if (!text) return

  let key = currentKey.value
  if (key && pending[key]) return

  if (!key) {
    if (creatingSession.value) return
    creatingSession.value = true
    try {
      key = await ensureSession(text)
    } catch (e) {
      ElMessage.error(e.message || '会话创建失败，请稍后重试')
      return
    } finally {
      creatingSession.value = false
    }
  }
  if (pending[key]) return

  const controller = new AbortController()
  // 【改】多存一个 answer 字段，用于承接流式增量文本
  pending[key] = { question: text, controller, answer: '' }

  // 【改】原同步调用（整段生成完才返回，期间只有"正在思考"占位）：
  // await sendChatMessage({ ...identity(key), question: text, signal: controller.signal })
  try {
    await sendChatMessageStream({
      ...identity(key),
      question: text,
      signal: controller.signal,
      // 收到增量文本就累积到该会话上，界面上的 AI 气泡随之逐字生长
      onDelta: (t) => {
        const p = pending[key]
        if (p) p.answer += t
      }
    })
    const list = (await getMessageList(identity(key))) || []
    messagesCache.set(key, list)
    if (currentKey.value === key) messages.value = list
    sessions.value = touchSession(scope.value, key)
  } catch (e) {
    if (e.code === 499) {
      // 【改】用户点了"停止生成"：连接已断开，后端 doOnCancel 会把"提问 + 已生成的部分回答"落库。
      // 这里先在本地补上这两条，界面不至于回退；下次进入该会话会用服务端数据覆盖。
      // 旧逻辑只保留提问，并提示"稍后重新进入可查看后端完成的回答"——
      // 那是因为旧接口断开后后端仍会把整段跑完，现在断开即真停止，不再需要这句话。
      // const local = [...(messagesCache.get(key) || []), { senderType: 1, content: text, feedback: null, _local: true }]
      const partial = pending[key] ? pending[key].answer : ''
      const local = [...(messagesCache.get(key) || []), { senderType: 1, content: text, feedback: null, _local: true }]
      if (partial) local.push({ senderType: 2, content: partial, feedback: null, _local: true })
      messagesCache.set(key, local)
      if (currentKey.value === key) messages.value = local
      // ElMessage.info('已停止生成。稍后重新进入该会话，可查看后端完成的回答')
      ElMessage.info('已停止生成')
    } else {
      ElMessage.error(e.message || '发送失败，请稍后重试')
      if (!(messagesCache.get(key) || []).length) {
        sessions.value = removeSession(scope.value, key)
        messagesCache.delete(key)
        if (currentKey.value === key) newConversation()
      }
    }
  } finally {
    delete pending[key]
  }
}

function stopGeneration() {
  const p = currentPending.value
  if (p && p.controller) p.controller.abort()
}

async function onFeedback(message, value) {
  if (!message.id || message.feedback === value || message._feedbackLoading) return
  message._feedbackLoading = true
  try {
    await submitFeedback(message.id, value)
    message.feedback = value
  } catch (e) {
    ElMessage.error(e.message || '反馈提交失败')
  } finally {
    message._feedbackLoading = false
  }
}

async function handleLogout() {
  try {
    await logoutApi()
  } catch {
    // token 已过期时忽略，本地状态照样清理
  }
  userStore.clear()
  ElMessage.success('已退出登录')
}

function init() {
  sessions.value = loadSessions(scope.value)
  const saved = loadCurrentKey(scope.value)
  // 【原代码保留】currentKey.value = saved
  // 【原代码保留】loadMessages(saved)
  // 【新增】loadSessions 已经把过期的游客会话清掉了，这里不能再无条件恢复上次选中的 key，
  // 否则会出现 header 显示旧标题、正文却是空的（本次 bug 的现象）；
  // 恢复前先用清理后的列表校验一次，校验不过就回到"新建对话"的空状态。
  currentKey.value = sessions.value.some((s) => s.key === saved) ? saved : ''
  if (!currentKey.value && saved) saveCurrentKey(scope.value, '')
  loadMessages(currentKey.value)
}

watch(scope, () => {
  // 切换登录身份时中断所有进行中的请求并清空缓存
  Object.values(pending).forEach((p) => p.controller?.abort())
  Object.keys(pending).forEach((k) => delete pending[k])
  messagesCache.clear()
  init()
})

onMounted(init)
</script>

<template>
  <div class="chat-page">
    <div v-if="sidebarOpen" class="sidebar-mask" @click="sidebarOpen = false"></div>

    <aside class="sidebar" :class="{ open: sidebarOpen }">
      <div class="sidebar-scroll">
        <div class="brand">
          <div class="brand-logo">
            <svg viewBox="0 0 32 32" width="22" height="22" aria-hidden="true">
              <path
                d="M9 12.5a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-2.6l-3.1 2.6a1 1 0 0 1-1.6-.8V20.5H12a3 3 0 0 1-3-3v-5zm4.2 1.2a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm5.6 0a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z"
                fill="currentColor"
              />
            </svg>
          </div>
          <span class="brand-name">校园智能客服</span>
        </div>

        <button class="new-chat-btn" @click="newConversation">
          <el-icon><Plus /></el-icon>
          <span>新建对话</span>
        </button>

        <div class="session-groups">
          <div v-for="group in groupedSessions" :key="group.label" class="session-group">
            <div class="group-label">{{ group.label }}</div>
            <div
              v-for="s in group.items"
              :key="s.key"
              class="session-item"
              :class="{ active: s.key === currentKey }"
              @click="selectConversation(s.key)"
            >
              <el-icon class="session-icon"><ChatDotRound /></el-icon>
              <span class="session-title">{{ s.label || '新对话' }}</span>
              <span v-if="pending[s.key]" class="session-generating" title="正在生成回答"></span>
              <span class="session-del" title="删除会话" @click.stop="removeConversation(s.key)">
                <el-icon><Delete /></el-icon>
              </span>
            </div>
          </div>
          <div v-if="sessions.length === 0" class="session-empty">暂无历史会话</div>
        </div>
      </div>

      <div class="sidebar-bottom">
        <template v-if="userStore.isLogin">
          <div class="user-chip">
            <div class="avatar">{{ userStore.displayName.slice(0, 1) }}</div>
            <div class="user-meta">
              <div class="user-nick">{{ userStore.displayName }}</div>
              <div class="user-sub">{{ userStore.username }}</div>
            </div>
          </div>
          <div class="sidebar-links">
            <router-link v-if="userStore.isAdmin" to="/admin" class="side-link">
              <el-icon><Setting /></el-icon><span>管理后台</span>
            </router-link>
            <router-link to="/tickets" class="side-link">
              <el-icon><Tickets /></el-icon><span>我的工单</span>
            </router-link>
            <button class="side-link" @click="handleLogout">
              <el-icon><SwitchButton /></el-icon><span>退出登录</span>
            </button>
          </div>
        </template>
        <template v-else>
          <div class="user-chip">
            <div class="avatar guest">游</div>
            <div class="user-meta">
              <div class="user-nick">游客模式</div>
              <div class="user-sub">历史记录保留 24 小时</div>
            </div>
          </div>
          <div class="sidebar-links">
            <button class="side-link" @click="router.push('/login')">
              <el-icon><User /></el-icon><span>登录 / 注册</span>
            </button>
          </div>
        </template>
      </div>
    </aside>

    <main class="chat-main">
      <header class="chat-header">
        <button class="collapse-btn" @click="sidebarOpen = !sidebarOpen">
          <el-icon><Fold v-if="sidebarOpen" /><Expand v-else /></el-icon>
        </button>
        <div class="chat-title">{{ currentSession?.label || '新对话' }}</div>
      </header>

      <div ref="scrollRef" class="chat-scroll">
        <div v-if="loadingHistory" class="history-loading" v-loading="true" element-loading-text="加载中"></div>
        <Welcome v-else-if="displayMessages.length === 0 && !currentPending" @select="onSend" />
        <div v-else class="msg-list">
          <MessageItem
            v-for="(m, i) in displayMessages"
            :key="i"
            :message="m"
            :show-feedback="userStore.isLogin"
            @feedback="onFeedback"
          />
          <!-- 【改】加上 !currentPending.answer：流式首个 token 到达后才隐藏"正在思考"，改由气泡逐字显示 -->
          <!-- <div v-if="currentPending" class="thinking"> -->
          <div v-if="currentPending && !currentPending.answer" class="thinking">
            <div class="bot-avatar small">
              <svg viewBox="0 0 32 32" width="18" height="18" aria-hidden="true">
                <path
                  d="M9 12.5a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-2.6l-3.1 2.6a1 1 0 0 1-1.6-.8V20.5H12a3 3 0 0 1-3-3v-5zm4.2 1.2a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm5.6 0a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z"
                  fill="currentColor"
                />
              </svg>
            </div>
            <span class="thinking-text">
              正在思考
              <span class="dots"><i></i><i></i><i></i></span>
            </span>
          </div>
        </div>
      </div>

      <div class="input-area">
        <ChatInput
          :disabled="creatingSession"
          :generating="!!currentPending"
          @send="onSend"
          @stop="stopGeneration"
        />
        <div class="input-tip">内容由 AI 生成，仅供参考</div>
      </div>
    </main>
  </div>
</template>

<style scoped>
.chat-page {
  display: flex;
  height: 100%;
  overflow: hidden;
}

/* ==================== 侧边栏 ==================== */

.sidebar {
  width: 272px;
  background: var(--bg-sidebar);
  border-right: 1px solid var(--border-color);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  transition: margin-left 0.25s ease;
}

.sidebar:not(.open) {
  margin-left: -272px;
}

.sidebar-mask {
  display: none;
}

.sidebar-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 16px 12px 8px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 8px 14px;
}

.brand-logo {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: linear-gradient(135deg, #4e6ef2, #7a3ff2);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.brand-name {
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.new-chat-btn {
  width: 100%;
  height: 40px;
  border: 1px solid var(--border-color);
  border-radius: 10px;
  background: #fff;
  color: var(--text-primary);
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  cursor: pointer;
  transition: all 0.15s;
}

.new-chat-btn:hover {
  border-color: var(--primary);
  color: var(--primary);
  background: var(--primary-light);
}

.session-groups {
  margin-top: 18px;
}

.group-label {
  font-size: 12px;
  color: var(--text-tertiary);
  padding: 8px 10px 6px;
}

.session-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 10px;
  border-radius: 10px;
  cursor: pointer;
  color: var(--text-secondary);
  font-size: 13.5px;
  transition: background 0.12s;
}

.session-item:hover {
  background: #eceef2;
}

.session-item.active {
  background: #e6e9f7;
  color: var(--primary);
  font-weight: 500;
}

.session-icon {
  flex-shrink: 0;
  font-size: 15px;
}

.session-title {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-generating {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--primary);
  flex-shrink: 0;
  animation: pulse 1.2s infinite;
}

@keyframes pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.25;
  }
}

.session-del {
  flex-shrink: 0;
  opacity: 0;
  color: var(--text-tertiary);
  display: flex;
  transition: opacity 0.12s;
}

.session-item:hover .session-del {
  opacity: 1;
}

.session-del:hover {
  color: #f56c6c;
}

.session-empty {
  text-align: center;
  color: var(--text-tertiary);
  font-size: 13px;
  padding: 24px 0;
}

.sidebar-bottom {
  border-top: 1px solid var(--border-color);
  padding: 12px;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 8px 10px;
}

.avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: linear-gradient(135deg, #4e6ef2, #7a3ff2);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  flex-shrink: 0;
}

.avatar.guest {
  background: #c9cdd6;
}

.user-meta {
  overflow: hidden;
}

.user-nick {
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.user-sub {
  font-size: 12px;
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-links {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.side-link {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  color: var(--text-secondary);
  font-size: 13.5px;
  cursor: pointer;
  border: none;
  background: transparent;
  width: 100%;
  transition: background 0.12s;
}

.side-link:hover {
  background: #eceef2;
  color: var(--text-primary);
}

/* ==================== 主区域 ==================== */

.chat-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--bg-page);
}

.chat-header {
  height: 56px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 20px;
  border-bottom: 1px solid var(--border-color);
}

.collapse-btn {
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--text-secondary);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 17px;
}

.collapse-btn:hover {
  background: #f2f4f7;
}

.chat-title {
  font-size: 14.5px;
  font-weight: 500;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat-scroll {
  flex: 1;
  overflow-y: auto;
  scroll-behavior: smooth;
}

.history-loading {
  height: 320px;
}

.msg-list {
  max-width: 840px;
  margin: 0 auto;
  padding: 28px 24px 20px;
}

.thinking {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 4px 0 12px;
}

.thinking-text {
  font-size: 14px;
  color: var(--text-tertiary);
}

.dots {
  display: inline-flex;
  align-items: center;
  margin-left: 4px;
}

.dots i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--text-tertiary);
  display: inline-block;
  margin: 0 2.5px;
  animation: dot-blink 1.2s infinite;
}

.dots i:nth-child(2) {
  animation-delay: 0.2s;
}

.dots i:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes dot-blink {
  0%,
  60%,
  100% {
    opacity: 0.25;
  }
  30% {
    opacity: 1;
  }
}

.input-area {
  flex-shrink: 0;
  padding: 8px 24px 18px;
}

.input-tip {
  max-width: 820px;
  margin: 10px auto 0;
  text-align: center;
  font-size: 12px;
  color: var(--text-tertiary);
}

/* ==================== 响应式 ==================== */

@media (max-width: 900px) {
  .sidebar {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    z-index: 20;
    margin-left: 0;
    transform: translateX(0);
    transition: transform 0.25s ease;
  }

  .sidebar:not(.open) {
    margin-left: 0;
    transform: translateX(-100%);
  }

  .sidebar-mask {
    display: block;
    position: fixed;
    inset: 0;
    background: rgba(31, 35, 41, 0.35);
    z-index: 19;
  }

  .msg-list {
    padding: 20px 16px;
  }

  .input-area {
    padding: 8px 14px 14px;
  }
}
</style>
