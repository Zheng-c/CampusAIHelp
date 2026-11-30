<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../../stores/user'
import { logout as logoutApi } from '../../api/auth'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const activeMenu = computed(() => route.path)

async function handleLogout() {
  try {
    await logoutApi()
  } catch {
    // token 已过期时忽略
  }
  userStore.clear()
  ElMessage.success('已退出登录')
  router.replace('/login')
}
</script>

<template>
  <div class="admin-layout">
    <aside class="admin-aside">
      <div class="admin-brand">
        <div class="brand-logo">
          <svg viewBox="0 0 32 32" width="20" height="20" aria-hidden="true">
            <path
              d="M9 12.5a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-2.6l-3.1 2.6a1 1 0 0 1-1.6-.8V20.5H12a3 3 0 0 1-3-3v-5zm4.2 1.2a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm5.6 0a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z"
              fill="currentColor"
            />
          </svg>
        </div>
        <div class="brand-text">
          <div class="brand-name">校园智能客服</div>
          <div class="brand-sub">管理后台</div>
        </div>
      </div>

      <el-menu :default-active="activeMenu" router class="admin-menu">
        <el-menu-item index="/admin/users">
          <el-icon><UserFilled /></el-icon>
          <span>用户管理</span>
        </el-menu-item>
        <el-menu-item index="/admin/categories">
          <el-icon><Files /></el-icon>
          <span>知识分类</span>
        </el-menu-item>
        <el-menu-item index="/admin/knowledge">
          <el-icon><Collection /></el-icon>
          <span>知识库管理</span>
        </el-menu-item>
        <!-- 【新增】审批客服提交的知识入库申请 -->
        <el-menu-item index="/admin/knowledge-apply">
          <el-icon><DocumentChecked /></el-icon>
          <span>入库申请审批</span>
        </el-menu-item>
        <!-- 【修改】管理员只看工单列表，不做处理；处理工单是人工客服在 /service 工作台做的事 -->
        <el-menu-item index="/admin/tickets">
          <el-icon><Tickets /></el-icon>
          <span>工单列表</span>
        </el-menu-item>
      </el-menu>

      <div class="aside-bottom">
        <div class="user-chip">
          <div class="avatar">{{ userStore.displayName.slice(0, 1) }}</div>
          <div class="user-meta">
            <div class="user-nick">{{ userStore.displayName }}</div>
            <div class="user-sub">管理员</div>
          </div>
        </div>
        <el-button class="logout-btn" size="small" @click="handleLogout">退出登录</el-button>
      </div>
    </aside>

    <main class="admin-main">
      <router-view />
    </main>
  </div>
</template>

<style scoped>
.admin-layout {
  display: flex;
  height: 100%;
  overflow: hidden;
}

.admin-aside {
  width: 232px;
  flex-shrink: 0;
  background: #fff;
  border-right: 1px solid var(--border-color);
  display: flex;
  flex-direction: column;
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 20px 16px 16px;
}

.brand-logo {
  width: 38px;
  height: 38px;
  border-radius: 11px;
  background: linear-gradient(135deg, #4e6ef2, #7a3ff2);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.brand-name {
  font-size: 15px;
  font-weight: 600;
}

.brand-sub {
  font-size: 12px;
  color: var(--text-tertiary);
  margin-top: 1px;
}

.admin-menu {
  border-right: none;
  flex: 1;
  padding: 6px 10px;
}

.aside-bottom {
  border-top: 1px solid var(--border-color);
  padding: 14px 16px;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 10px;
}

.avatar {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: linear-gradient(135deg, #4e6ef2, #7a3ff2);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  flex-shrink: 0;
}

.user-nick {
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.user-sub {
  font-size: 12px;
  color: var(--text-tertiary);
}

.logout-btn {
  width: 100%;
  margin-top: 12px;
}

.admin-main {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  background: #f5f6f8;
  padding: 22px 26px 32px;
}
</style>
