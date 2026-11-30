<script setup>
import { useUserStore } from '../../stores/user'

const emit = defineEmits(['select'])
const userStore = useUserStore()

const suggestions = [
  '校园卡丢了怎么挂失补办？',
  '奖学金的评定标准是什么？',
  '宿舍网络故障如何报修？',
  '期末考试可以申请缓考吗？'
]
</script>

<template>
  <div class="welcome">
    <div class="welcome-logo">
      <svg viewBox="0 0 32 32" width="38" height="38" aria-hidden="true">
        <path
          d="M9 12.5a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-2.6l-3.1 2.6a1 1 0 0 1-1.6-.8V20.5H12a3 3 0 0 1-3-3v-5zm4.2 1.2a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm5.6 0a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z"
          fill="currentColor"
        />
      </svg>
    </div>
    <h1 class="welcome-title">你好{{ userStore.isLogin ? '，' + userStore.displayName : '' }}，我是校园智能助手</h1>
    <p class="welcome-sub">关于校园学习、生活中的任何问题，都可以直接问我</p>
    <div class="suggest-grid">
      <button v-for="s in suggestions" :key="s" class="suggest-card" @click="emit('select', s)">
        {{ s }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.welcome {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 48px 24px;
}

.welcome-logo {
  width: 76px;
  height: 76px;
  border-radius: 22px;
  background: linear-gradient(135deg, #4e6ef2, #7a3ff2);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 12px 32px rgba(78, 110, 242, 0.25);
}

.welcome-title {
  margin-top: 28px;
  font-size: 26px;
  font-weight: 600;
  color: var(--text-primary);
}

.welcome-sub {
  margin-top: 12px;
  font-size: 15px;
  color: var(--text-secondary);
}

.suggest-grid {
  margin-top: 40px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0px, 250px));
  gap: 14px;
}

.suggest-card {
  border: 1px solid var(--border-color);
  border-radius: 12px;
  padding: 15px 18px;
  font-size: 14px;
  color: var(--text-secondary);
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: all 0.15s;
}

.suggest-card:hover {
  border-color: var(--primary);
  color: var(--primary);
  background: var(--primary-light);
}

@media (max-width: 640px) {
  .suggest-grid {
    grid-template-columns: 1fr;
    width: 100%;
    max-width: 320px;
  }

  .welcome-title {
    font-size: 21px;
    text-align: center;
  }
}
</style>
