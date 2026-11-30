<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
// 【新增】管理员端：处理客服提交的知识入库申请（修改 / 入库 / 驳回）
import {
  acceptKnowledgeApply,
  getKnowledgeApplyList,
  rejectKnowledgeApply,
  updateKnowledgeApply
} from '../../api/apply'
import { getCategoryOptions } from '../../api/admin'
import { formatTime } from '../../utils/format'

const loading = ref(false)
const records = ref([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, state: 0, keyword: '' })

const categoryOptions = ref([])

const stateMap = {
  0: { text: '待审核', type: 'warning' },
  1: { text: '已入库', type: 'success' },
  2: { text: '已驳回', type: 'danger' }
}

function stateOf(state) {
  return stateMap[String(state)] || { text: `状态 ${state ?? '-'}`, type: 'info' }
}

async function loadCategories() {
  try {
    categoryOptions.value = (await getCategoryOptions()) || []
  } catch {
    categoryOptions.value = []
  }
}

async function load() {
  loading.value = true
  try {
    const page = await getKnowledgeApplyList({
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

// ========== 修改：问答可以改，分类/关键词在这里补全 ==========
const editVisible = ref(false)
const saving = ref(false)
const currentRow = ref(null)
const editForm = reactive({ question: '', answer: '', categoryId: null, keywords: '' })

function openEdit(row) {
  currentRow.value = row
  Object.assign(editForm, {
    question: row.question || '',
    answer: row.answer || '',
    categoryId: row.categoryId ?? null,
    keywords: row.keywords || ''
  })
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
    await updateKnowledgeApply({
      knowledgeId: currentRow.value.knowledgeId,
      question,
      answer,
      categoryId: editForm.categoryId,
      keywords: editForm.keywords.trim()
    })
    ElMessage.success('修改成功')
    editVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '修改失败')
  } finally {
    saving.value = false
  }
}

// ========== 入库：分类必填，后端会真的生成向量并把条目置为启用 ==========
const acceptVisible = ref(false)
const accepting = ref(false)
const acceptForm = reactive({ knowledgeId: null, question: '', categoryId: null, keywords: '', priority: 0 })

function openAccept(row) {
  currentRow.value = row
  Object.assign(acceptForm, {
    knowledgeId: row.knowledgeId,
    question: row.question || '',
    categoryId: row.categoryId ?? null,
    keywords: row.keywords || '',
    priority: row.priority ?? 0
  })
  acceptVisible.value = true
}

async function handleAccept() {
  // 【修改 2026-11-08】关键词和分类一样必填；按钮禁用只是第一道门，这里兜底防绕过
  if (!acceptForm.categoryId) {
    ElMessage.warning('入库前必须选择知识分类')
    return
  }
  if (!acceptForm.keywords.trim()) {
    ElMessage.warning('入库前必须填写关键词')
    return
  }
  accepting.value = true
  try {
    await acceptKnowledgeApply({
      knowledgeId: acceptForm.knowledgeId,
      categoryId: acceptForm.categoryId,
      keywords: acceptForm.keywords.trim(),
      priority: acceptForm.priority
    })
    ElMessage.success('已入库，这条知识现在能被 AI 客服检索到了')
    acceptVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '入库失败')
  } finally {
    accepting.value = false
  }
}

// ========== 驳回：理由必填，会原样回传给提交的客服 ==========
const rejectVisible = ref(false)
const rejecting = ref(false)
const rejectReason = ref('')

function openReject(row) {
  currentRow.value = row
  rejectReason.value = ''
  rejectVisible.value = true
}

async function handleReject() {
  const reason = rejectReason.value.trim()
  if (!reason) {
    ElMessage.warning('请填写驳回理由，客服端要看到为什么被驳回')
    return
  }
  rejecting.value = true
  try {
    await rejectKnowledgeApply(currentRow.value.knowledgeId, reason)
    ElMessage.success('已驳回')
    rejectVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '驳回失败')
  } finally {
    rejecting.value = false
  }
}

onMounted(() => {
  loadCategories()
  load()
})
</script>

<template>
  <div class="admin-apply">
    <header class="page-header">
      <h2 class="page-title">入库申请审批</h2>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </header>

    <el-card shadow="never" class="table-card">
      <div class="filter-bar">
        <span class="filter-label">状态筛选：</span>
        <el-radio-group v-model="query.state" @change="onFilterChange">
          <el-radio-button :value="0">待审核</el-radio-button>
          <el-radio-button :value="1">已入库</el-radio-button>
          <el-radio-button :value="2">已驳回</el-radio-button>
          <el-radio-button value="">全部</el-radio-button>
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

      <el-table v-loading="loading" :data="records" stripe>
        <el-table-column prop="knowledgeId" label="条目号" width="90" />
        <el-table-column prop="question" label="标准问题" min-width="180" show-overflow-tooltip />
        <el-table-column prop="answer" label="标准答案" min-width="220" show-overflow-tooltip />
        <el-table-column label="提交客服" width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.applyUserName || `用户${row.applyUserId ?? ''}` }}</template>
        </el-table-column>
        <el-table-column label="来源工单" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.sourceTicketId">#{{ row.sourceTicketId }} {{ row.sourceTicketTitle }}</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="分类 / 关键词" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.categoryName">{{ row.categoryName }}{{ row.keywords ? ` / ${row.keywords}` : '' }}</span>
            <span v-else class="muted">未填</span>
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
        <el-table-column label="处理情况" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.applyState === 2" class="reject">{{ row.rejectReason || '未填写理由' }}</span>
            <span v-else-if="row.applyState === 1">
              {{ row.handleUserName || '管理员' }} 于 {{ formatTime(row.handleTime) }} 入库
            </span>
            <span v-else class="muted">待处理</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <template v-if="row.applyState === 0">
              <el-button link type="primary" @click="openEdit(row)">修改</el-button>
              <el-button link type="success" @click="openAccept(row)">入库</el-button>
              <el-button link type="danger" @click="openReject(row)">驳回</el-button>
            </template>
            <span v-else-if="row.applyState === 1" class="muted">已入库，去知识库维护</span>
            <span v-else class="muted">已驳回，等客服改完重新提交</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty
            v-if="query.state === 0"
            description="没有待审核的入库申请。客服在工单完结后提交申请会出现在这里。"
          />
          <el-empty v-else description="该条件下暂无入库申请" />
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

    <!-- 修改申请 -->
    <el-dialog v-model="editVisible" title="修改入库申请" width="640px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="标准问题">
          <el-input v-model="editForm.question" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="标准答案">
          <el-input v-model="editForm.answer" type="textarea" :rows="6" maxlength="5000" show-word-limit />
        </el-form-item>
        <el-form-item label="知识分类">
          <el-select v-model="editForm.categoryId" clearable style="width: 100%" placeholder="暂不分类">
            <el-option v-for="c in categoryOptions" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="editForm.keywords" placeholder="多个关键词用逗号分隔" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 入库：确认分类和关键词后立即向量化并上线 -->
    <el-dialog v-model="acceptVisible" title="通过并入库" width="640px" destroy-on-close>
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        class="apply-tip"
        title="入库会调用嵌入模型生成向量，条目随即参与 AI 客服检索，请确认答案准确且有权威来源。"
      />
      <el-descriptions :column="1" border size="small" class="apply-info">
        <el-descriptions-item label="来源工单">
          <span v-if="currentRow && currentRow.sourceTicketId">
            #{{ currentRow.sourceTicketId }} {{ currentRow.sourceTicketTitle }}
          </span>
          <span v-else>—</span>
        </el-descriptions-item>
        <el-descriptions-item label="标准问题">{{ acceptForm.question }}</el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="知识分类" required>
          <el-select v-model="acceptForm.categoryId" style="width: 100%" placeholder="入库前必须选一个分类">
            <el-option v-for="c in categoryOptions" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词" required>
          <el-input v-model="acceptForm.keywords" placeholder="多个关键词用逗号分隔，入库必填" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-input-number v-model="acceptForm.priority" :min="0" :max="9999" />
        </el-form-item>
      </el-form>
      <!-- 【新增 2026-11-08】分类/关键词没填时按钮置灰，用一行字说明原因，别让管理员猜 -->
      <div v-if="!acceptForm.categoryId || !acceptForm.keywords.trim()" class="accept-hint">
        {{ !acceptForm.categoryId ? '请先选择知识分类' : '请先填写关键词' }}，填写后才能点「确认入库」
      </div>
      <template #footer>
        <el-button @click="acceptVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="accepting"
          :disabled="!acceptForm.categoryId || !acceptForm.keywords.trim()"
          @click="handleAccept"
        >确认入库</el-button>
      </template>
    </el-dialog>

    <!-- 驳回 -->
    <el-dialog v-model="rejectVisible" title="驳回入库申请" width="520px" destroy-on-close>
      <el-descriptions :column="1" border size="small" class="apply-info">
        <el-descriptions-item label="标准问题">
          {{ currentRow ? currentRow.question : '' }}
        </el-descriptions-item>
      </el-descriptions>
      <el-form label-width="90px">
        <el-form-item label="驳回理由" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="写清楚为什么不能入库，客服端会看到这条理由"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejecting" @click="handleReject">确认驳回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-apply {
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

.apply-info {
  margin-bottom: 14px;
}

.accept-hint {
  padding-left: 90px;
  margin: -6px 0 10px;
  font-size: 13px;
  color: var(--el-color-warning);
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
