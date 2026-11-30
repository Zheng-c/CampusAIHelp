<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
// 【新增】客服端：我提交的知识入库申请（状态与驳回理由回传）
import { getMyKnowledgeApplyList, updateMyKnowledgeApply } from '../../api/apply'
import { formatTime } from '../../utils/format'

const loading = ref(false)
const records = ref([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, state: '', keyword: '' })

const stateMap = {
  0: { text: '待审核', type: 'warning' },
  1: { text: '已入库', type: 'success' },
  2: { text: '已驳回', type: 'danger' }
}

function stateOf(state) {
  return stateMap[String(state)] || { text: `状态 ${state ?? '-'}`, type: 'info' }
}

async function load() {
  loading.value = true
  try {
    const page = await getMyKnowledgeApplyList({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      state: query.state,
      keyword: query.keyword.trim()
    })
    records.value = page?.records || []
    total.value = page?.total || 0
  } catch (e) {
    ElMessage.error(e.message || '入库申请列表加载失败')
  } finally {
    loading.value = false
  }
}

function onFilterChange(state) {
  query.state = state
  query.pageNum = 1
  load()
}

function onSearch() {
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

// ========== 修改待审核的申请（只有没被处理过的才能改） ==========
const editVisible = ref(false)
const saving = ref(false)
const currentRow = ref(null)
const editForm = reactive({ question: '', answer: '' })

function openEdit(row) {
  currentRow.value = row
  editForm.question = row.question || ''
  editForm.answer = row.answer || ''
  editVisible.value = true
}

async function handleSave() {
  const question = editForm.question.trim()
  const answer = editForm.answer.trim()
  if (!question || !answer) {
    ElMessage.warning('问题和答案都要填完整')
    return
  }
  saving.value = true
  try {
    await updateMyKnowledgeApply({ knowledgeId: currentRow.value.knowledgeId, question, answer })
    ElMessage.success('修改成功，仍在管理员的待审核队列里')
    editVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '修改失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="service-apply">
    <header class="page-header">
      <h2 class="page-title">入库申请</h2>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </header>

    <el-card shadow="never" class="table-card">
      <div class="filter-bar">
        <span class="filter-label">状态筛选：</span>
        <el-radio-group v-model="query.state" @change="onFilterChange">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button :value="0">待审核</el-radio-button>
          <el-radio-button :value="1">已入库</el-radio-button>
          <el-radio-button :value="2">已驳回</el-radio-button>
        </el-radio-group>
        <el-input
          v-model="query.keyword"
          placeholder="按问题搜索"
          clearable
          style="width: 220px"
          @keyup.enter="onSearch"
          @clear="onSearch"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button type="primary" plain @click="onSearch">查询</el-button>
      </div>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="apply-tip"
        title="在「工单处理」里把已完结的工单点「提交知识库」就会生成申请；管理员审批通过后，这条问答才会被 AI 客服检索到。"
      />

      <el-table v-loading="loading" :data="records" stripe>
        <el-table-column prop="knowledgeId" label="条目号" width="90" />
        <el-table-column prop="question" label="标准问题" min-width="180" show-overflow-tooltip />
        <el-table-column prop="answer" label="标准答案" min-width="200" show-overflow-tooltip />
        <el-table-column label="来源工单" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.sourceTicketId">#{{ row.sourceTicketId }} {{ row.sourceTicketTitle }}</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="分类 / 关键词" width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.categoryName">{{ row.categoryName }}{{ row.keywords ? ` / ${row.keywords}` : '' }}</span>
            <span v-else class="muted">待管理员补全</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="stateOf(row.applyState).type" effect="light">{{ stateOf(row.applyState).text }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="提交时间" width="160">
          <template #default="{ row }">{{ formatTime(row.applyTime) }}</template>
        </el-table-column>
        <el-table-column label="处理情况" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.applyState === 2" class="reject">
              {{ row.handleUserName || '管理员' }}：{{ row.rejectReason || '未填写理由' }}
            </span>
            <span v-else-if="row.applyState === 1">
              {{ row.handleUserName || '管理员' }} 于 {{ formatTime(row.handleTime) }} 入库
            </span>
            <span v-else class="muted">等待管理员审核</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.applyState === 0" link type="primary" @click="openEdit(row)">修改</el-button>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="还没有提交过入库申请。到「工单处理」里把已完结的工单点「提交知识库」即可。" />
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

    <el-dialog v-model="editVisible" title="修改入库申请" width="640px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="标准问题">
          <el-input v-model="editForm.question" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="标准答案">
          <el-input v-model="editForm.answer" type="textarea" :rows="6" maxlength="5000" show-word-limit />
        </el-form-item>
        <el-form-item label="说明">
          <span class="muted">分类和关键词由管理员审批时补全，这里只改问答内容。</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.service-apply {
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

.apply-tip {
  margin-bottom: 14px;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.reject {
  color: var(--el-color-danger);
}

.muted {
  color: var(--text-tertiary);
}
</style>
