<script setup>
import { nextTick, ref, watch } from 'vue'

const props = defineProps({
  disabled: { type: Boolean, default: false },
  generating: { type: Boolean, default: false }
})

const emit = defineEmits(['send', 'stop'])

const text = ref('')
const textareaRef = ref(null)

const canSend = () => !props.disabled && !props.generating && text.value.trim().length > 0

function autoResize() {
  const el = textareaRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 180) + 'px'
}

watch(text, () => nextTick(autoResize))

function submit() {
  if (!canSend()) return
  emit('send', text.value.trim())
  text.value = ''
  nextTick(autoResize)
}

function onKeydown(e) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    if (props.generating) return
    submit()
  }
}
</script>

<template>
  <div class="chat-input-card">
    <textarea
      ref="textareaRef"
      v-model="text"
      rows="1"
      placeholder="输入你的问题…"
      @keydown="onKeydown"
    ></textarea>
    <div class="input-footer">
      <span class="input-hint">Enter 发送 · Shift + Enter 换行</span>
      <button
        v-if="generating"
        class="round-btn stop"
        title="停止生成"
        @click="emit('stop')"
      >
        <svg viewBox="0 0 24 24" width="14" height="14" aria-hidden="true">
          <rect x="7" y="7" width="10" height="10" rx="2" fill="currentColor" />
        </svg>
      </button>
      <button
        v-else
        class="round-btn send"
        :disabled="!canSend()"
        title="发送"
        @click="submit"
      >
        <svg viewBox="0 0 24 24" width="17" height="17" aria-hidden="true">
          <path
            d="M12 19V6.4l-5.1 5.2L5 10.2l7-7 7 7-1.9 1.4-5.1-5.2V19h-1z"
            fill="currentColor"
          />
        </svg>
      </button>
    </div>
  </div>
</template>

<style scoped>
.chat-input-card {
  max-width: 820px;
  margin: 0 auto;
  background: #fff;
  border: 1px solid var(--border-color);
  border-radius: 20px;
  padding: 14px 16px 12px;
  box-shadow: 0 6px 28px rgba(31, 35, 41, 0.06);
  transition: border-color 0.15s, box-shadow 0.15s;
}

.chat-input-card:focus-within {
  border-color: var(--primary);
  box-shadow:
    0 0 0 3px rgba(78, 110, 242, 0.1),
    0 6px 28px rgba(31, 35, 41, 0.06);
}

textarea {
  display: block;
  width: 100%;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  font-family: inherit;
  font-size: 15px;
  line-height: 1.6;
  color: var(--text-primary);
  max-height: 180px;
  overflow-y: auto;
}

textarea::placeholder {
  color: var(--text-tertiary);
}

.input-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
}

.input-hint {
  font-size: 12px;
  color: var(--text-tertiary);
  user-select: none;
}

.round-btn {
  width: 34px;
  height: 34px;
  border: none;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  flex-shrink: 0;
  transition: all 0.15s;
}

.send {
  background: var(--primary);
  color: #fff;
}

.send:hover:not(:disabled) {
  background: var(--primary-hover);
  transform: translateY(-1px);
}

.send:disabled {
  background: #eceef2;
  color: #b8bec9;
  cursor: not-allowed;
}

.stop {
  background: var(--text-primary);
  color: #fff;
}

.stop:hover {
  background: #000;
}
</style>
