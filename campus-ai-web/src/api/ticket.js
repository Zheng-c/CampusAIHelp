import { request } from './request'

export function getTicketList({ pageNum = 1, pageSize = 10 }) {
  return request('/user/ticket/list', { query: { pageNum, pageSize } })
}

export function confirmTicket(ticketId) {
  return request(`/user/ticket/${ticketId}/confirm`, { method: 'POST' })
}

export function cancelTicket(ticketId) {
  return request(`/user/ticket/${ticketId}/cancel`, { method: 'POST' })
}

// 【新增】用户手动编写工单：自己填标题+问题描述，提交后直接进入「待处理」
// 返回 data 是新工单号
export function createTicket({ title, questionContent }) {
  return request('/user/ticket/create', { method: 'POST', body: { title, questionContent } })
}

// 【新增】用户手动修改 AI 自动创建的工单草稿（仅草稿态可改，改完仍是草稿）
export function updateTicket(ticketId, { title, questionContent }) {
  return request(`/user/ticket/${ticketId}/update`, { method: 'POST', body: { title, questionContent } })
}
