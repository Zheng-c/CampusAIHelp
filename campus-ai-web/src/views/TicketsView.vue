<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cancelTicket, confirmTicket, createTicket, getTicketList, updateTicket } from '../api/ticket'
import { formatTime } from '../utils/format'

const router = useRouter()

const loading = ref(false)
const records = ref([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })

const statusMap = {
  '-1': { text: '草稿待确认', type: 'warning' },
  '0': { text: '待处理', type: 'info' },
  '1': { text: '处理中', type: 'primary' },
  '2': { text: '已回复', type: 'success' },
  '3': { text: '已关闭', type: 'info' }
}

function statusOf(status) {
  return statusMap[String(status)] || { text: `状态 ${status ?? '-'}`, type: 'info' }
}

async function load() {
  loading.value = true
  try {
    const page = await getTicketList({ pageNum: query.pageNum, pageSize: query.pageSize })
    records.value = page?.records || []
    // 后端没注册 MyBatis-Plus 的 PaginationInnerInterceptor，实测 total 恒为 0，
    // 分页条会显示「共 0 条」；这里用实际返回条数兜底，等他加上拦截器后自动恢复真实总数。
    total.value = page?.total || records.value.length
  } catch (e) {
    ElMessage.error(e.message || '工单列表加载失败')
  } finally {
    loading.value = false
  }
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

async function handleConfirm(row) {
  try {
    await ElMessageBox.confirm(
      `确认提交工单「${row.title}」吗？提交后将由人工客服处理。`,
      '确认提交',
      { confirmButtonText: '确认提交', cancelButtonText: '再想想', type: 'info' }
    )
  } catch {
    return
  }
  try {
    await confirmTicket(row.id)
    ElMessage.success('工单已提交')
    load()
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function handleCancel(row) {
  try {
    await ElMessageBox.confirm(`确定取消工单「${row.title}」吗？取消后不可恢复。`, '取消工单', {
      confirmButtonText: '确定取消',
      cancelButtonText: '保留',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await cancelTicket(row.id)
    ElMessage.success('工单已取消')
    load()
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  }
}

// ========== 【新增】工单表单弹窗：既能改 AI 建的草稿，也能自己从零写一单 ==========
const dialogVisible = ref(false)
const dialogMode = ref('create') // 'create' = 用户手写新建，'edit' = 修改 AI 草稿
const saving = ref(false)
const formRef = ref()
const form = reactive({ id: null, title: '', questionContent: '' })

const rules = {
  title: [
    { required: true, message: '请填写工单标题', trigger: 'blur' },
    { max: 200, message: '标题不能超过 200 字', trigger: 'blur' }
  ],
  questionContent: [
    { required: true, message: '请填写问题描述', trigger: 'blur' },
    { max: 2000, message: '问题描述不能超过 2000 字', trigger: 'blur' }
  ]
}

const dialogTitle = computed(() => (dialogMode.value === 'edit' ? '修改工单草稿' : '新建工单'))

// 新建：空白表单
function openCreate() {
  dialogMode.value = 'create'
  form.id = null
  form.title = ''
  form.questionContent = ''
  dialogVisible.value = true
}

// 编辑：把列表行里的 AI 草稿回填，用户改了再存回去
function openEdit(row) {
  dialogMode.value = 'edit'
  form.id = row.id
  form.title = row.title || ''
  form.questionContent = row.questionContent || ''
  dialogVisible.value = true
}

async function handleSave() {
  try {
    await formRef.value.validate()
  } catch {
    return // 校验不通过，输入框下方已有红字提示
  }
  saving.value = true
  const payload = { title: form.title.trim(), questionContent: form.questionContent.trim() }
  try {
    if (dialogMode.value === 'edit') {
      await updateTicket(form.id, payload)
      ElMessage.success('草稿已保存，还需要点「确认提交」才会转给人工客服')
    } else {
      const ticketId = await createTicket(payload)
      ElMessage.success(`工单 #${ticketId} 已提交，客服会尽快处理`)
    }
    dialogVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="tickets-page">
    <header class="page-header">
      <el-button text @click="router.push('/chat')">
        <el-icon class="btn-icon"><ArrowLeft /></el-icon>返回对话
      </el-button>
      <h2 class="page-title">我的工单</h2>
      <!-- 【新增】不依赖 AI，用户自己写一单 -->
      <el-button type="primary" class="create-btn" @click="openCreate">新建工单</el-button>
    </header>

    <el-card shadow="never" class="table-card">
      <el-table v-loading="loading" :data="records" stripe>
        <el-table-column prop="id" label="工单号" width="90" />
        <el-table-column prop="title" label="标题" min-width="140" show-overflow-tooltip />
        <el-table-column prop="questionContent" label="问题描述" min-width="200" show-overflow-tooltip />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusOf(row.status).type" effect="light">
              {{ statusOf(row.status).text }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="adminReply" label="客服回复" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.adminReply">{{ row.adminReply }}</span>
            <span v-else class="muted">暂无回复</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === -1">
              <!-- 【新增】草稿态可先改再提交：AI 生成的标题/描述不一定准确，给用户一个手动修正的入口 -->
              <el-button link @click="openEdit(row)">编辑</el-button>
              <el-button link type="primary" @click="handleConfirm(row)">确认提交</el-button>
              <el-button link type="danger" @click="handleCancel(row)">取消</el-button>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无工单。与 AI 对话中涉及需要人工处理的问题时，AI 会为你创建工单草稿。">
            <!-- 空数据态也要留一个可点的入口，不能只有一段说明文字 -->
            <el-button type="primary" @click="openCreate">新建工单</el-button>
          </el-empty>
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

    <!-- 【新增】工单表单弹窗：新建 与 修改 AI 草稿 复用同一个表单 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="工单标题" prop="title">
          <el-input
            v-model="form.title"
            maxlength="200"
            show-word-limit
            placeholder="一句话概括你的问题，例如：宿舍热水器故障"
          />
        </el-form-item>
        <el-form-item label="问题描述" prop="questionContent">
          <el-input
            v-model="form.questionContent"
            type="textarea"
            :rows="8"
            maxlength="2000"
            show-word-limit
            placeholder="写清楚问题发生的位置、时间、已经试过的处理方式，方便客服快速定位"
          />
        </el-form-item>
      </el-form>
      <p v-if="dialogMode === 'edit'" class="dialog-tip">
        这是 AI 为你创建的草稿。保存后仍然是草稿，需要回到列表点「确认提交」才会转给人工客服。
      </p>
      <p v-else class="dialog-tip">提交后工单直接进入人工队列（状态：待处理），可在列表里查看客服回复。</p>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">
          {{ dialogMode === 'edit' ? '保存修改' : '提交工单' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.tickets-page {
  min-height: 100%;
  background: #f5f6f8;
  padding: 20px 24px 32px;
  max-width: 1200px;
  margin: 0 auto;
}

.page-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.btn-icon {
  margin-right: 4px;
}

/* 【新增】把「新建工单」顶到标题行最右侧 */
.create-btn {
  margin-left: auto;
}

.dialog-tip {
  margin: 4px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--text-tertiary);
}

.page-title {
  font-size: 18px;
  font-weight: 600;
}

.table-card {
  border-radius: 12px;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.muted {
  color: var(--text-tertiary);
}
</style>
