import { request } from './request'

// ==================== 用户管理 ====================

export function getUserList({ pageNum = 1, pageSize = 10, username = '' }) {
  return request('/system/admin/list', { query: { pageNum, pageSize, username } })
}

export function addUser(data) {
  return request('/system/admin/add', { method: 'POST', body: data })
}

export function updateUser(data) {
  return request('/system/admin/update', { method: 'PUT', body: data })
}

export function resetUserPwd(userId) {
  return request(`/system/admin/resetPwd/${userId}`, { method: 'PUT' })
}

// 后端该接口的参数实际通过 query 绑定（方法参数未标注 @PathVariable），
// 因此路径与查询串同时传值，两种绑定方式都能命中
export function updateUserStatus(userId, status) {
  return request(`/system/admin/status/${userId}/${status}`, {
    method: 'PUT',
    query: { userId, status }
  })
}

// ==================== 知识分类管理 ====================

export function getCategoryList({ pageNum = 1, pageSize = 10, status = '' }) {
  return request('/system/admin/knowledge/category/list', { query: { pageNum, pageSize, status } })
}

export function getCategoryOptions() {
  return request('/system/admin/knowledge/category/options')
}

export function addCategory(data) {
  return request('/system/admin/knowledge/category/add', { method: 'POST', body: data })
}

export function updateCategory(data) {
  return request('/system/admin/knowledge/category/update', { method: 'PUT', body: data })
}

export function deleteCategory(id) {
  return request(`/system/admin/knowledge/delete/${id}`, { method: 'DELETE' })
}

// ==================== 知识库管理 ====================

// 后端该接口是 @PostMapping + @RequestBody（早期版本是 GET + body，注释已按现状更正）
export function addKnowledge(data) {
  return request('/system/admin/knowledge/add', { method: 'POST', body: data })
}

export function getKnowledgeList({ pageNum = 1, pageSize = 10, keyword = '', categoryId = '', status = '', embedStatus = '' }) {
  return request('/system/admin/knowledge/list', {
    query: { pageNum, pageSize, keyword, categoryId, status, embedStatus }
  })
}

export function getKnowledgeDetail(id) {
  return request(`/system/admin/knowledge/${id}`)
}

export function updateKnowledge(data) {
  return request('/system/admin/knowledge/update', { method: 'PUT', body: data })
}

export function deleteKnowledge(id) {
  return request(`/system/admin/knowledge/${id}`, { method: 'DELETE' })
}

export function batchDeleteKnowledge(ids) {
  return request('/system/admin/knowledge/batch', { method: 'DELETE', body: { ids } })
}

export function changeKnowledgeStatus(id, status) {
  return request(`/system/admin/knowledge/status/${id}/${status}`, { method: 'PUT' })
}

export function reEmbedKnowledge(id) {
  return request(`/system/admin/knowledge/reEmbed/${id}`, { method: 'PUT', timeout: 120000 })
}

// ==================== 相似问法管理 ====================

export function addSimilarQuestion(data) {
  return request('/system/admin/knowledge/similar/add', { method: 'POST', body: data })
}

export function updateSimilarQuestion(data) {
  return request('/system/admin/knowledge/similar/update', { method: 'PUT', body: data })
}

export function deleteSimilarQuestion(id) {
  return request(`/system/admin/knowledge/similar/${id}`, { method: 'DELETE' })
}
