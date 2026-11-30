<script setup>
// 【新增】管理员只读工单列表页：管理员只看工单，不处理工单
// （处理工单是人工客服的工作，复用同一个查询接口 /service/ticket/list，权限由后端 @PreAuthorize 控制）
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getServiceTicketList } from '../../api/service'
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

onMounted(load)
</script>

<template>
  <div class="admin-tickets">
    <header class="page-header">
      <h2 class="page-title">工单列表</h2>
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
        <el-table-column label="客服回复" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.adminReply">{{ row.adminReply }}</span>
            <span v-else class="muted">暂无回复</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无工单" />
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
  </div>
</template>

<style scoped>
.admin-tickets {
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

.muted {
  color: var(--text-tertiary);
}
</style>
