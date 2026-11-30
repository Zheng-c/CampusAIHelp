<script setup>
import { onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from './stores/user'

const router = useRouter()
const userStore = useUserStore()

function onAuthExpired() {
  if (!userStore.isLogin) return
  userStore.clear()
  ElMessage.error('登录状态已失效，请重新登录')
  router.replace({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
}

onMounted(() => window.addEventListener('auth-expired', onAuthExpired))
onUnmounted(() => window.removeEventListener('auth-expired', onAuthExpired))
</script>

<template>
  <router-view />
</template>
