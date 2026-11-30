<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  addKnowledge,
  addSimilarQuestion,
  batchDeleteKnowledge,
  changeKnowledgeStatus,
  deleteKnowledge,
  deleteSimilarQuestion,
  getCategoryOptions,
  getKnowledgeDetail,
  getKnowledgeList,
  reEmbedKnowledge,
  updateKnowledge,
  updateSimilarQuestion
} from '../../api/admin'
import { formatTime } from '../../utils/format'

const loading = ref(false)
const records = ref([])
const total = ref(0)
const selection = ref([])

const categoryOptions = ref([])

const filters = reactive({ keyword: '', categoryId: '', status: '', embedStatus: '' })
const query = reactive({ pageNum: 1, pageSize: 10 })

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
    const page = await getKnowledgeList({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: filters.keyword.trim(),
      categoryId: filters.categoryId,
      status: filters.status,
      embedStatus: filters.embedStatus
    })
    records.value = page?.records || []
    total.value = page?.total || 0
  } catch (e) {
    ElMessage.error(e.message || '知识库列表加载失败')
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.pageNum = 1
  load()
}

function onReset() {
  Object.assign(filters, { keyword: '', categoryId: '', status: '', embedStatus: '' })
  onSearch()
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

function onSelectionChange(rows) {
  selection.value = rows
}

// ==================== 状态切换 / 重新向量化 / 删除 ====================

async function handleStatusChange(row) {
  const target = row.status === 1 ? 0 : 1
  try {
    await changeKnowledgeStatus(row.id, target)
    row.status = target
    ElMessage.success(target === 1 ? '已启用' : '已停用')
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function handleReEmbed(row) {
  try {
    await ElMessageBox.confirm(
      '重新向量化会调用嵌入模型重新计算向量，耗时较长，确定执行吗？',
      '重新向量化',
      { confirmButtonText: '开始', cancelButtonText: '取消', type: 'info' }
    )
  } catch {
    return
  }
  row._reEmbedding = true
  try {
    await reEmbedKnowledge(row.id)
    ElMessage.success('重新向量化已执行完成')
    load()
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  } finally {
    row._reEmbedding = false
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除该条知识「${row.question}」吗？`, '删除知识', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await deleteKnowledge(row.id)
    ElMessage.success('删除成功')
    load()
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

async function handleBatchDelete() {
  if (selection.value.length === 0) return
  try {
    await ElMessageBox.confirm(`确定批量删除选中的 ${selection.value.length} 条知识吗？`, '批量删除', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await batchDeleteKnowledge(selection.value.map((r) => r.id))
    ElMessage.success('批量删除成功')
    load()
  } catch (e) {
    ElMessage.error(e.message || '批量删除失败')
  }
}

// ==================== 新增 / 编辑 ====================

const dialogVisible = ref(false)
const dialogTitle = ref('新增知识')
const saving = ref(false)
const formRef = ref(null)
const form = reactive({
  id: null,
  question: '',
  answer: '',
  categoryId: null,
  keywords: '',
  priority: 0,
  status: 1
})

const rules = {
  question: [
    { required: true, message: '请输入标准问题', trigger: 'blur' },
    { max: 200, message: '问题不超过 200 个字符', trigger: 'blur' }
  ],
  answer: [
    { required: true, message: '请输入标准答案', trigger: 'blur' },
    { max: 5000, message: '答案不超过 5000 个字符', trigger: 'blur' }
  ],
  categoryId: [{ required: true, message: '请选择所属分类', trigger: 'change' }]
}

function openAddDialog() {
  dialogTitle.value = '新增知识'
  Object.assign(form, {
    id: null,
    question: '',
    answer: '',
    categoryId: null,
    keywords: '',
    priority: 0,
    status: 1
  })
  dialogVisible.value = true
}

function openEditDialog(row) {
  dialogTitle.value = '编辑知识'
  Object.assign(form, {
    id: row.id,
    question: row.question,
    answer: row.answer,
    categoryId: row.categoryId,
    keywords: row.keywords || '',
    priority: row.priority ?? 0,
    status: row.status ?? 1
  })
  dialogVisible.value = true
}

async function handleSave() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = {
      question: form.question,
      answer: form.answer,
      categoryId: form.categoryId,
      keywords: form.keywords,
      priority: form.priority,
      status: form.status
    }
    if (form.id == null) {
      await addKnowledge(payload)
      ElMessage.success('知识库保存成功')
    } else {
      await updateKnowledge({ id: form.id, ...payload })
      ElMessage.success('更新知识库成功')
    }
    dialogVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

// ==================== 详情 + 相似问法 ====================

const drawerVisible = ref(false)
const detail = ref(null)
const detailLoading = ref(false)

const similarInput = reactive({ question: '', status: 1 })
const similarSaving = ref(false)

const similarDialogVisible = ref(false)
const similarDialogTitle = ref('新增相似问法')
const similarForm = reactive({ id: null, question: '', status: 1 })

async function openDetail(row) {
  drawerVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getKnowledgeDetail(row.id)
  } catch (e) {
    ElMessage.error(e.message || '详情加载失败')
    drawerVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

async function handleAddSimilar() {
  const q = similarInput.question.trim()
  if (!q) {
    ElMessage.warning('请输入相似问法内容')
    return
  }
  similarSaving.value = true
  try {
    await addSimilarQuestion({ kbId: detail.value.id, question: q, status: similarInput.status })
    ElMessage.success('相似问法新增成功')
    similarInput.question = ''
    detail.value = await getKnowledgeDetail(detail.value.id)
  } catch (e) {
    ElMessage.error(e.message || '新增失败')
  } finally {
    similarSaving.value = false
  }
}

function openEditSimilar(row) {
  similarDialogTitle.value = '编辑相似问法'
  Object.assign(similarForm, { id: row.id, question: row.question, status: row.status ?? 1 })
  similarDialogVisible.value = true
}

async function handleUpdateSimilar() {
  similarSaving.value = true
  try {
    await updateSimilarQuestion({
      id: similarForm.id,
      kbId: detail.value.id,
      question: similarForm.question,
      status: similarForm.status
    })
    ElMessage.success('相似问法更新成功')
    similarDialogVisible.value = false
    detail.value = await getKnowledgeDetail(detail.value.id)
  } catch (e) {
    ElMessage.error(e.message || '更新失败')
  } finally {
    similarSaving.value = false
  }
}

async function handleDeleteSimilar(row) {
  try {
    await ElMessageBox.confirm(`确定删除相似问法「${row.question}」吗？`, '删除相似问法', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await deleteSimilarQuestion(row.id)
    ElMessage.success('删除成功')
    detail.value = await getKnowledgeDetail(detail.value.id)
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

onMounted(() => {
  loadCategories()
  load()
})
</script>

<template>
  <div>
    <header class="page-header">
      <h2 class="page-title">知识库管理</h2>
      <div class="header-actions">
        <el-button type="danger" plain :disabled="selection.length === 0" @click="handleBatchDelete">
          批量删除{{ selection.length ? `（${selection.length}）` : '' }}
        </el-button>
        <el-button type="primary" @click="openAddDialog">
          <el-icon class="btn-icon"><Plus /></el-icon>新增知识
        </el-button>
      </div>
    </header>

    <el-card shadow="never" class="table-card">
      <div class="toolbar">
        <el-input
          v-model="filters.keyword"
          placeholder="按问题 / 关键词搜索"
          clearable
          style="width: 220px"
          @keyup.enter="onSearch"
          @clear="onSearch"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-select v-model="filters.categoryId" placeholder="全部分类" clearable style="width: 150px" @change="onSearch">
          <el-option v-for="c in categoryOptions" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 130px" @change="onSearch">
          <el-option label="启用" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>
        <el-select v-model="filters.embedStatus" placeholder="向量化状态" clearable style="width: 140px" @change="onSearch">
          <el-option label="已向量化" :value="1" />
          <el-option label="未向量化" :value="0" />
        </el-select>
        <el-button type="primary" plain @click="onSearch">查询</el-button>
        <el-button @click="onReset">重置</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="records"
        stripe
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="question" label="标准问题" min-width="220" show-overflow-tooltip />
        <el-table-column prop="category" label="分类" width="110">
          <template #default="{ row }">
            {{ row.category || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="85" />
        <el-table-column prop="hitCount" label="命中次数" width="95" />
        <el-table-column label="向量化" width="100">
          <template #default="{ row }">
            <el-tag :type="row.embedStatus === 1 ? 'success' : 'info'" effect="light">
              {{ row.embedStatus === 1 ? '已向量化' : '未向量化' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="light">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="160">
          <template #default="{ row }">{{ formatTime(row.updateTime || row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button link type="primary" @click="openEditDialog(row)">编辑</el-button>
            <el-button link type="warning" :loading="row._reEmbedding" @click="handleReEmbed(row)">向量化</el-button>
            <el-button link :type="row.status === 1 ? 'danger' : 'success'" @click="handleStatusChange(row)">
              {{ row.status === 1 ? '停用' : '启用' }}
            </el-button>
            <el-button link type="danger" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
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

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="标准问题" prop="question">
          <el-input v-model="form.question" type="textarea" :rows="2" placeholder="知识库中的标准问法" />
        </el-form-item>
        <el-form-item label="标准答案" prop="answer">
          <el-input v-model="form.answer" type="textarea" :rows="6" placeholder="支持 Markdown 格式" />
        </el-form-item>
        <el-form-item label="所属分类" prop="categoryId">
          <el-select v-model="form.categoryId" style="width: 100%" placeholder="请选择分类">
            <el-option v-for="c in categoryOptions" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="form.keywords" placeholder="多个关键词用逗号分隔" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-input-number v-model="form.priority" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">确定</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="drawerVisible" title="知识详情" size="620px">
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="ID">{{ detail.id }}</el-descriptions-item>
            <el-descriptions-item label="分类">{{ detail.category || '-' }}</el-descriptions-item>
            <el-descriptions-item label="优先级">{{ detail.priority }}</el-descriptions-item>
            <el-descriptions-item label="命中次数">{{ detail.hitCount }}</el-descriptions-item>
            <el-descriptions-item label="向量化状态">
              <el-tag :type="detail.embedStatus === 1 ? 'success' : 'info'" size="small">
                {{ detail.embedStatus === 1 ? '已向量化' : '未向量化' }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag :type="detail.status === 1 ? 'success' : 'danger'" size="small">
                {{ detail.status === 1 ? '启用' : '停用' }}
              </el-tag>
            </el-descriptions-item>
          </el-descriptions>

          <div class="detail-section">
            <div class="section-label">标准问题</div>
            <div class="section-text">{{ detail.question }}</div>
          </div>
          <div class="detail-section">
            <div class="section-label">标准答案</div>
            <div class="section-text md-content">{{ detail.answer }}</div>
          </div>
          <div class="detail-section">
            <div class="section-label">关键词</div>
            <div class="section-text">{{ detail.keywords || '-' }}</div>
          </div>

          <div class="detail-section">
            <div class="section-label">相似问法（{{ detail.similarQuestionList?.length || 0 }}）</div>

            <div class="similar-add">
              <el-input
                v-model="similarInput.question"
                placeholder="输入新的相似问法，如：饭卡怎么补办"
                @keyup.enter="handleAddSimilar"
              />
              <el-select v-model="similarInput.status" style="width: 100px">
                <el-option label="启用" :value="1" />
                <el-option label="停用" :value="0" />
              </el-select>
              <el-button type="primary" :loading="similarSaving" @click="handleAddSimilar">添加</el-button>
            </div>

            <div v-if="detail.similarQuestionList?.length" class="similar-list">
              <div v-for="sq in detail.similarQuestionList" :key="sq.id" class="similar-item">
                <span class="similar-question">{{ sq.question }}</span>
                <el-tag :type="sq.embedStatus === 1 ? 'success' : 'info'" size="small">
                  {{ sq.embedStatus === 1 ? '已向量化' : '未向量化' }}
                </el-tag>
                <el-tag :type="sq.status === 1 ? 'success' : 'info'" size="small">
                  {{ sq.status === 1 ? '启用' : '停用' }}
                </el-tag>
                <span class="similar-actions">
                  <el-button link type="primary" size="small" @click="openEditSimilar(sq)">编辑</el-button>
                  <el-button link type="danger" size="small" @click="handleDeleteSimilar(sq)">删除</el-button>
                </span>
              </div>
            </div>
            <div v-else class="similar-empty">暂无相似问法</div>
          </div>
        </template>
      </div>
    </el-drawer>

    <el-dialog v-model="similarDialogVisible" :title="similarDialogTitle" width="480px" destroy-on-close>
      <el-form label-width="80px">
        <el-form-item label="问法内容">
          <el-input v-model="similarForm.question" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="similarForm.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="similarDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="similarSaving" @click="handleUpdateSimilar">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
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

.header-actions {
  display: flex;
  gap: 10px;
}

.btn-icon {
  margin-right: 4px;
}

.table-card {
  border-radius: 12px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.detail-body {
  min-height: 200px;
  padding: 0 4px;
}

.detail-section {
  margin-top: 18px;
}

.section-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}

.section-text {
  font-size: 14px;
  line-height: 1.7;
  background: #f8f9fc;
  border-radius: 8px;
  padding: 12px 14px;
  white-space: pre-wrap;
  word-break: break-word;
}

.similar-add {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.similar-list {
  border: 1px solid var(--border-color);
  border-radius: 8px;
}

.similar-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--border-color);
}

.similar-item:last-child {
  border-bottom: none;
}

.similar-question {
  flex: 1;
  min-width: 0;
  font-size: 13.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.similar-actions {
  display: flex;
  flex-shrink: 0;
}

.similar-empty {
  color: var(--text-tertiary);
  font-size: 13px;
  text-align: center;
  padding: 18px 0;
}
</style>
