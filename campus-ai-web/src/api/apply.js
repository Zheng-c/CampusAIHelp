import { request } from './request'

// ==================== 客服端：知识入库申请 ====================
// 工单处理完结后，把「问题 + 答复」整理成知识条目提交给管理员审批。

// 提交申请：ticketId 必须是已完结(2)或已关闭(3)的工单
export function submitKnowledgeApply({ ticketId, question, answer }) {
  return request('/service/knowledge-apply/submit', { method: 'POST', body: { ticketId, question, answer } })
}

// 我提交的申请：state 不传=全部；0 待审核 / 1 已入库 / 2 已驳回
export function getMyKnowledgeApplyList({ pageNum = 1, pageSize = 10, state = '', keyword = '' } = {}) {
  return request('/service/knowledge-apply/my-list', { query: { pageNum, pageSize, state, keyword } })
}

// 修改自己仍在待审核的申请（分类、关键词由管理员补，这里只改问答）
export function updateMyKnowledgeApply(data) {
  return request('/service/knowledge-apply/update', { method: 'PUT', body: data })
}

// ==================== 管理员端：处理入库申请 ====================

export function getKnowledgeApplyList({ pageNum = 1, pageSize = 10, state = '', keyword = '' } = {}) {
  return request('/system/admin/knowledge-apply/list', { query: { pageNum, pageSize, state, keyword } })
}

export function updateKnowledgeApply(data) {
  return request('/system/admin/knowledge-apply/update', { method: 'PUT', body: data })
}

// 入库：categoryId 必填，后端会真的调嵌入模型生成向量并把条目置为启用
export function acceptKnowledgeApply(data) {
  return request('/system/admin/knowledge-apply/accept', {
    method: 'POST',
    body: data,
    timeout: 120000
  })
}

export function rejectKnowledgeApply(knowledgeId, reason) {
  return request('/system/admin/knowledge-apply/reject', { method: 'POST', body: { knowledgeId, reason } })
}
