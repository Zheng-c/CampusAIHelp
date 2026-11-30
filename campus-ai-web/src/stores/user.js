import { defineStore } from 'pinia'

export const TOKEN_KEY = 'campus.token'
export const USER_KEY = 'campus.user'

function readStoredUser() {
  try {
    return JSON.parse(localStorage.getItem(USER_KEY)) || {}
  } catch {
    return {}
  }
}

// 登录后按角色决定落地页：管理员→管理后台，人工客服→客服工作台，其余→AI 聊天页
export function homePathFor(roleCode) {
  if (roleCode === 'ADMIN') return '/admin'
  if (roleCode === 'CUSTOMER') return '/service'
  return '/chat'
}

export const useUserStore = defineStore('user', {
  state: () => {
    const token = localStorage.getItem(TOKEN_KEY) || ''
    const stored = token ? readStoredUser() : {}
    return {
      token,
      userId: stored.userId ?? null,
      username: stored.username || '',
      nickname: stored.nickname || '',
      roleCode: stored.roleCode || ''
    }
  },
  getters: {
    isLogin: (state) => !!state.token,
    isAdmin: (state) => state.roleCode === 'ADMIN',
    isCustomer: (state) => state.roleCode === 'CUSTOMER',
    // 管理员和人工客服都属于"员工"，不进 AI 客服前端
    isStaff: (state) => state.roleCode === 'ADMIN' || state.roleCode === 'CUSTOMER',
    displayName: (state) => state.nickname || state.username || '用户'
  },
  actions: {
    setLogin(loginVO) {
      this.token = loginVO.token || ''
      this.userId = loginVO.userId ?? null
      this.username = loginVO.username || ''
      this.nickname = loginVO.nickname || ''
      this.roleCode = loginVO.roleCode || ''
      localStorage.setItem(TOKEN_KEY, this.token)
      localStorage.setItem(USER_KEY, JSON.stringify(loginVO))
    },
    clear() {
      this.token = ''
      this.userId = null
      this.username = ''
      this.nickname = ''
      this.roleCode = ''
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
    }
  }
})
