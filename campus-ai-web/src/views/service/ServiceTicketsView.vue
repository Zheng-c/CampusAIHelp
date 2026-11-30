<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { closeServiceTicket, getServiceTicketList, replyServiceTicket } from '../../api/service'
// 【新增】工单完结后把「问题 + 答复」提交成知识入库申请
import { submitKnowledgeApply } from '../../api/apply'
import { formatTime } from '../../utils/format'

const loading = ref(false)
const records = ref([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, status: '' })

const statusMap = {
  '0': { text: '待处理', type: 'warning' },
  '1': { text: '处理中', type: 'primary' },
  '2': { text: '已完结', type: 'success' },
  '3': { text: '已关闭', type: 'info' }
}

function statusOf(status) {
  return statusMap[String(status)] || { text: `状态 ${status ?? '-'}`, type: 'info' }
}

function userLabel(row) {
  const name = row.nickname || row.username || `用户${row.userId ?? ''}`
  return row.username && row.username !== row.nickname ? `${name}（${row.username}）` : name
}

async function load() {
  loading.value = true
  try {
    const page = await getServiceTicketList({ pageNum: query.pageNum, pageSize: query.pageSize, status: query.status })
    records.value = page?.records || []
    total.value = page?.total || 0
  } catch (e) {
    ElMessage.error(e.message || '工单列表加载失败')
  } finally {
    loading.value = false
  }
}

function onFilterChange(status) {
  query.status = status
  query.pageNum = 1
  load()
}

function onPageChange(page) {
  query.pageNum = page
  load()
}

function onSizeChange(size) {
  query.pageSize = size
  query.pageNum = 1
  load()
}

// ========== 回复弹窗 ==========
const replyVisible = ref(false)
const replying = ref(false)
const replyFormRef = ref()
const currentRow = ref(null)
const replyContent = ref('')

function openReply(row) {
  currentRow.value = row
  replyContent.value = ''
  replyVisible.value = true
}

async function handleReplySubmit() {
  const content = replyContent.value.trim()
  if (!content) {
    ElMessage.warning('请先填写回复内容')
    return
  }
  replying.value = true
  try {
    await replyServiceTicket(currentRow.value.id, content)
    ElMessage.success('已回复，工单状态更新为「已完结」')
    replyVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '回复失败')
  } finally {
    replying.value = false
  }
}

async function handleClose(row) {
  try {
    await ElMessageBox.confirm(
      `确定关闭工单「${row.title}」吗？关闭后学生端将显示「已关闭」，无法再回复。`,
      '关闭工单',
      { confirmButtonText: '确定关闭', cancelButtonText: '再想想', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await closeServiceTicket(row.id)
    ElMessage.success('工单已关闭')
    load()
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  }
}

// ========== 【新增】提交知识库：把已完结/已关闭的工单沉淀成入库申请 ==========
const applyVisible = ref(false)
const applying = ref(false)
const applyRow = ref(null)
const applyForm = reactive({ question: '', answer: '' })

function openApply(row) {
  applyRow.value = row
  // 学生原话可能超过 200 字（后端限长），超了就用工单标题兜底，让客服自己润色成标准问法
  const raw = (row.questionContent || '').trim()
  applyForm.question = raw.length > 0 && raw.length <= 200 ? raw : row.title || ''
  applyForm.answer = row.adminReply || ''
  applyVisible.value = true
}

async function handleApplySubmit() {
  const question = applyForm.question.trim()
  const answer = applyForm.answer.trim()
  if (!question || !answer) {
    ElMessage.warning('问题和答案都要填完整')
    return
  }
  applying.value = true
  try {
    await submitKnowledgeApply({ ticketId: applyRow.value.id, question, answer })
    ElMessage.success('已提交，等待管理员在后台审批入库')
    applyVisible.value = false
  } catch (e) {
    ElMessage.error(e.message || '提交失败')
  } finally {
    applying.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="service-tickets">
    <header class="page-header">
      <h2 class="page-title">工单处理</h2>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </header>

    <el-card shadow="never" class="table-card">
      <div class="filter-bar">
        <span class="filter-label">状态筛选：</span>
        <el-radio-group v-model="query.status" @change="onFilterChange">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button :value="'0'">待处理</el-radio-button>
          <el-radio-button :value="'2'">已完结</el-radio-button>
          <el-radio-button :value="'3'">已关闭</el-radio-button>
        </el-radio-group>
      </div>

      <el-table v-loading="loading" :data="records" stripe>
        <el-table-column prop="id" label="工单号" width="90" />
        <el-table-column prop="title" label="标题" min-width="140" show-overflow-tooltip />
        <el-table-column label="提交人" width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ userLabel(row) }}</template>
        </el-table-column>
        <el-table-column prop="questionContent" label="问题描述" min-width="200" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusOf(row.status).type" effect="light">
              {{ statusOf(row.status).text }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="客服回复" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.adminReply">{{ row.adminReply }}</span>
            <span v-else class="muted">暂无回复</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === 0 || row.status === 1">
              <el-button link type="primary" @click="openReply(row)">回复</el-button>
              <el-button link type="danger" @click="handleClose(row)">关闭</el-button>
            </template>
            <!-- 【新增】已完结/已关闭的工单可以一键把问答提交成知识入库申请 -->
            <template v-else-if="row.status === 2">
              <el-button link @click="openReply(row)">补充回复</el-button>
              <el-button link type="success" @click="openApply(row)">提交知识库</el-button>
            </template>
            <template v-else-if="row.status === 3">
              <el-button link type="success" @click="openApply(row)">提交知识库</el-button>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无工单。学生确认提交后，工单会出现在这里等待处理。" />
        </template>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          background
          layout="total, prev, pager, next, sizes"
          :total="total"
          :current-page="query.pageNum"
          :page-size="query.pageSize"
          :page-sizes="[10, 20, 50]"
          @current-change="onPageChange"
          @size-change="onSizeChange"
        />
      </div>
    </el-card>

    <el-dialog v-model="replyVisible" title="回复工单" width="640px" destroy-on-close>
      <template v-if="currentRow">
        <el-descriptions :column="1" border size="small" class="reply-info">
          <el-descriptions-item label="工单号">#{{ currentRow.id }}</el-descriptions-item>
          <el-descriptions-item label="标题">{{ currentRow.title }}</el-descriptions-item>
          <el-descriptions-item label="提交人">{{ userLabel(currentRow) }}</el-descriptions-item>
          <el-descriptions-item label="问题描述">{{ currentRow.questionContent }}</el-descriptions-item>
        </el-descriptions>
        <el-form ref="replyFormRef" label-width="0" class="reply-form">
          <el-form-item>
            <el-input
              v-model="replyContent"
              type="textarea"
              :rows="5"
              maxlength="2000"
              show-word-limit
              placeholder="写下回复内容，学生会在「我的工单」里看到"
            />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="replyVisible = false">取消</el-button>
        <el-button type="primary" :loading="replying" @click="handleReplySubmit">发送回复</el-button>
      </template>
    </el-dialog>

    <!-- 【新增】知识入库申请弹窗：原文取自工单问答，客服整理成标准问答后提交 -->
    <el-dialog v-model="applyVisible" title="提交知识入库申请" width="640px" destroy-on-close>
      <template v-if="applyRow">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          class="apply-tip"
          title="提交后进入管理员审批队列，通过入库才会被 AI 客服检索到；分类和关键词由管理员补全。"
        />
        <el-descriptions :column="1" border size="small" class="reply-info">
          <el-descriptions-item label="工单号">#{{ applyRow.id }}</el-descriptions-item>
          <el-descriptions-item label="标题">{{ applyRow.title }}</el-descriptions-item>
          <el-descriptions-item label="提交人">{{ userLabel(applyRow) }}</el-descriptions-item>
          <el-descriptions-item label="学生原话">{{ applyRow.questionContent || '—' }}</el-descriptions-item>
          <el-descriptions-item label="我的答复">{{ applyRow.adminReply || '—' }}</el-descriptions-item>
        </el-descriptions>
        <el-form label-width="90px" class="reply-form">
          <el-form-item label="标准问题">
            <el-input
              v-model="applyForm.question"
              type="textarea"
              :rows="2"
              maxlength="200"
              show-word-limit
              placeholder="把学生问法整理成知识条目里的标准问题"
            />
          </el-form-item>
          <el-form-item label="标准答案">
            <el-input
              v-model="applyForm.answer"
              type="textarea"
              :rows="6"
              maxlength="5000"
              show-word-limit
              placeholder="整理后的正式答复，别带「你好、稍等」这类寒暄"
            />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="applyVisible = false">取消</el-button>
        <el-button type="primary" :loading="applying" @click="handleApplySubmit">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.service-tickets {
  min-height: 100%;
}

.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
}

.table-card {
  border-radius: 12px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.filter-label {
  font-size: 13px;
  color: var(--text-secondary, #606266);
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.reply-info {
  margin-bottom: 14px;
}

/* 【新增】入库申请弹窗顶部的说明条 */
.apply-tip {
  margin-bottom: 14px;
}

.reply-form {
  margin-top: 4px;
}

.muted {
  color: var(--text-tertiary);
}
</style>
