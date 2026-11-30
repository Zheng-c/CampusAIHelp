<script setup>
import { computed } from 'vue'
import { renderMarkdown } from '../../utils/markdown'

const props = defineProps({
  message: { type: Object, required: true },
  showFeedback: { type: Boolean, default: false }
})

const emit = defineEmits(['feedback'])

const isUser = computed(() => props.message.senderType === 1)
const isStaff = computed(() => props.message.senderType === 3)
const rendered = computed(() => renderMarkdown(props.message.content))
</script>

<template>
  <div class="message" :class="isUser ? 'user-msg' : 'ai-msg'">
    <div v-if="!isUser" class="bot-avatar">
      <svg viewBox="0 0 32 32" width="18" height="18" aria-hidden="true">
        <path
          d="M9 12.5a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-2.6l-3.1 2.6a1 1 0 0 1-1.6-.8V20.5H12a3 3 0 0 1-3-3v-5zm4.2 1.2a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm5.6 0a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z"
          fill="currentColor"
        />
      </svg>
    </div>

    <div class="msg-body">
      <div v-if="isStaff" class="staff-tag">人工客服</div>
      <div v-if="isUser" class="user-bubble">{{ message.content }}</div>
      <!-- 【改】流式生成中的回答加 is-streaming，末尾显示闪烁光标 -->
      <!-- <div v-else class="ai-content md-content" v-html="rendered"></div> -->
      <div
        v-else
        class="ai-content md-content"
        :class="{ 'is-streaming': message._streaming }"
        v-html="rendered"
      ></div>

      <div v-if="!isUser && showFeedback && message.id" class="feedback-row">
        <button
          class="feedback-btn"
          :class="{ active: message.feedback === 1 }"
          title="这个回答有用"
          @click="emit('feedback', message, 1)"
        >
          <svg viewBox="0 0 24 24" width="14" height="14" aria-hidden="true">
            <path
              d="M7.5 21v-8.6l2.9-6.3a1.2 1.2 0 0 1 2.3.5v4.4h4.2a2 2 0 0 1 2 2.4l-1.2 5.8a2 2 0 0 1-2 1.8H7.5zm-2 0H3.8a.8.8 0 0 1-.8-.8v-6.6a.8.8 0 0 1 .8-.8h1.7V21z"
              fill="currentColor"
            />
          </svg>
          <span>有用</span>
        </button>
        <button
          class="feedback-btn"
          :class="{ active: message.feedback === 2 }"
          title="这个回答无用"
          @click="emit('feedback', message, 2)"
        >
          <svg viewBox="0 0 24 24" width="14" height="14" aria-hidden="true">
            <path
              d="M16.5 3v8.6l-2.9 6.3a1.2 1.2 0 0 1-2.3-.5v-4.4H7.1a2 2 0 0 1-2-2.4l1.2-5.8a2 2 0 0 1 2-1.8h8.2zm2 0h1.7a.8.8 0 0 1 .8.8v6.6a.8.8 0 0 1-.8.8H18.5V3z"
              fill="currentColor"
            />
          </svg>
          <span>无用</span>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.message {
  display: flex;
  margin-bottom: 26px;
}

.user-msg {
  justify-content: flex-end;
}

.bot-avatar {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: linear-gradient(135deg, #4e6ef2, #7a3ff2);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-right: 12px;
  flex-shrink: 0;
}

.msg-body {
  flex: 1;
  min-width: 0;
}

.user-bubble {
  background: var(--primary-light);
  color: var(--text-primary);
  padding: 10px 16px;
  border-radius: 14px 14px 4px 14px;
  max-width: 78%;
  margin-left: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 15px;
  line-height: 1.65;
}

.ai-content {
  padding-right: 8px;
}

/* 【新增】流式生成中的回答末尾闪烁光标（v-html 内容需要 :deep 穿透） */
.ai-content.is-streaming :deep(p:last-child)::after {
  content: '';
  display: inline-block;
  width: 2px;
  height: 1em;
  margin-left: 3px;
  vertical-align: -2px;
  background: var(--primary);
  animation: caret-blink 0.9s steps(2, start) infinite;
}

@keyframes caret-blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0;
  }
}

.staff-tag {
  display: inline-block;
  font-size: 12px;
  color: #e6a23c;
  background: #fdf6ec;
  border: 1px solid #faecd8;
  border-radius: 4px;
  padding: 1px 8px;
  margin-bottom: 8px;
}

.feedback-row {
  display: flex;
  gap: 4px;
  margin-top: 10px;
}

.feedback-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: none;
  background: transparent;
  color: var(--text-tertiary);
  font-size: 12.5px;
  padding: 4px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.12s;
}

.feedback-btn:hover {
  background: #f2f4f7;
  color: var(--text-secondary);
}

.feedback-btn.active {
  color: var(--primary);
  background: var(--primary-light);
}
</style>
