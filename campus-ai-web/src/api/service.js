import { request } from './request'

// ==================== 人工客服端：工单处理 ====================

// status: 不传=全部（后端自动排除草稿）；0 待处理 / 1 处理中 / 2 已完结 / 3 已关闭
export function getServiceTicketList({ pageNum = 1, pageSize = 10, status = '' } = {}) {
  return request('/service/ticket/list', { query: { pageNum, pageSize, status } })
}

// 客服回复工单：保存回复并把状态推进到「已完结」
export function replyServiceTicket(ticketId, replyContent) {
  return request(`/service/ticket/${ticketId}/reply`, { method: 'POST', body: { replyContent } })
}

// 客服关闭工单：仅「待处理 / 处理中」可关
export function closeServiceTicket(ticketId) {
  return request(`/service/ticket/${ticketId}/close`, { method: 'POST' })
}
