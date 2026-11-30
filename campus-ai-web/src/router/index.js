import { createRouter, createWebHashHistory } from 'vue-router'
import { useUserStore, homePathFor } from '../stores/user'

const routes = [
  { path: '/', redirect: '/chat' },
  { path: '/chat', name: 'chat', component: () => import('../views/ChatView.vue'), meta: { userOnly: true } },
  { path: '/login', name: 'login', component: () => import('../views/LoginView.vue') },
  { path: '/tickets', name: 'tickets', component: () => import('../views/TicketsView.vue'), meta: { requiresAuth: true, userOnly: true } },
  {
    path: '/admin',
    component: () => import('../views/admin/AdminLayout.vue'),
    meta: { requiresAdmin: true },
    redirect: '/admin/users',
    children: [
      { path: 'users', name: 'adminUsers', component: () => import('../views/admin/AdminUsers.vue') },
      { path: 'categories', name: 'adminCategories', component: () => import('../views/admin/AdminCategories.vue') },
      { path: 'knowledge', name: 'adminKnowledge', component: () => import('../views/admin/AdminKnowledge.vue') },
      // 【新增】管理员审批客服提交的知识入库申请：修改 / 入库 / 驳回
      { path: 'knowledge-apply', name: 'adminKnowledgeApply', component: () => import('../views/admin/AdminKnowledgeApply.vue') },
      // 【修改】管理员只看工单列表，不做处理（处理工单是人工客服的工作）
      { path: 'tickets', name: 'adminTickets', component: () => import('../views/admin/AdminTicketsView.vue') }
    ]
  },
  {
    // 【修改】人工客服工作台：工单处理 + 我提交的知识入库申请
    path: '/service',
    component: () => import('../views/service/ServiceLayout.vue'),
    meta: { requiresCustomer: true },
    redirect: '/service/tickets',
    children: [
      { path: 'tickets', name: 'serviceTickets', component: () => import('../views/service/ServiceTicketsView.vue') },
      { path: 'apply', name: 'serviceApply', component: () => import('../views/service/ServiceApplyView.vue') }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/chat' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to) => {
  const userStore = useUserStore()
  const loggedIn = userStore.isLogin
  const staff = loggedIn && userStore.isStaff

  // 员工（管理员/人工客服）不需要 AI 客服前端，访问聊天页或我的工单直接弹回各自后台
  if (staff && to.meta.userOnly) {
    return homePathFor(userStore.roleCode)
  }

  if (to.meta.requiresAuth && !loggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (to.meta.requiresAdmin && (!loggedIn || !userStore.isAdmin)) {
    return loggedIn ? homePathFor(userStore.roleCode) : { path: '/login', query: { redirect: to.fullPath } }
  }

  // 客服工作台只对人工客服开放；管理员看工单走自己后台的「工单列表」页
  if (to.meta.requiresCustomer && (!loggedIn || !userStore.isCustomer)) {
    return loggedIn ? homePathFor(userStore.roleCode) : { path: '/login', query: { redirect: to.fullPath } }
  }

  if (to.path === '/login' && loggedIn) {
    return homePathFor(userStore.roleCode)
  }
})

export default router
