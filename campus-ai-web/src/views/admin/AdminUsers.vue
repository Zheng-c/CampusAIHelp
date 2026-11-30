<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { addUser, getUserList, resetUserPwd, updateUser, updateUserStatus } from '../../api/admin'
import { formatTime } from '../../utils/format'

const loading = ref(false)
const records = ref([])
const total = ref(0)
const searchUsername = ref('')
const query = reactive({ pageNum: 1, pageSize: 10 })

// 角色约定与 sys_role 表一致：1=普通用户(USER) 2=人工客服(CUSTOMER) 3=管理员(ADMIN)。
// 后端无角色字典接口，用已知约定 + 表格数据中出现的 roleId 动态补全
const roleOptions = ref([
  { id: 1, label: '普通用户' },
  { id: 2, label: '人工客服' },
  { id: 3, label: '管理员' }
])

const roleCodeLabels = { USER: '普通用户', CUSTOMER: '人工客服', ADMIN: '管理员' }

function ensureRoleOption(row) {
  if (row.roleId == null) return
  if (!roleOptions.value.some((o) => o.id === row.roleId)) {
    roleOptions.value.push({
      id: row.roleId,
      label: roleCodeLabels[row.roleCode] || `角色 ${row.roleId}`
    })
  }
}

async function load() {
  loading.value = true
  try {
    const page = await getUserList({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      username: searchUsername.value.trim()
    })
    records.value = page?.records || []
    total.value = page?.total || 0
    records.value.forEach(ensureRoleOption)
  } catch (e) {
    ElMessage.error(e.message || '用户列表加载失败')
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.pageNum = 1
  load()
}

function onReset() {
  searchUsername.value = ''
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

// ==================== 新增 ====================

const addDialogVisible = ref(false)
const addLoading = ref(false)
const addFormRef = ref(null)
const addForm = reactive({ username: '', password: '', nickname: '', phone: '' })

const addRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 20, message: '用户名长度为 3 - 20 个字符', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度为 6 - 20 个字符', trigger: 'blur' }
  ],
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }
  ]
}

function openAddDialog() {
  Object.assign(addForm, { username: '', password: '', nickname: '', phone: '' })
  addDialogVisible.value = true
}

async function handleAdd() {
  await addFormRef.value.validate()
  addLoading.value = true
  try {
    await addUser({ ...addForm })
    ElMessage.success('新增用户成功')
    addDialogVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '新增失败')
  } finally {
    addLoading.value = false
  }
}

// ==================== 编辑 ====================

const editDialogVisible = ref(false)
const editLoading = ref(false)
const editFormRef = ref(null)
const editForm = reactive({ id: null, roleId: null, status: 1, nickname: '', phone: '' })

const editRules = {
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }
  ]
}

function openEditDialog(row) {
  ensureRoleOption(row)
  Object.assign(editForm, {
    id: row.id,
    roleId: row.roleId,
    status: row.status,
    nickname: row.nickname || '',
    phone: ''
  })
  editDialogVisible.value = true
}

async function handleEdit() {
  await editFormRef.value.validate()
  editLoading.value = true
  try {
    await updateUser({
      id: editForm.id,
      roleId: editForm.roleId,
      status: editForm.status,
      nickname: editForm.nickname,
      phone: editForm.phone
    })
    ElMessage.success('更新成功')
    editDialogVisible.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message || '更新失败')
  } finally {
    editLoading.value = false
  }
}

// ==================== 重置密码 / 状态 ====================

async function handleResetPwd(row) {
  try {
    await ElMessageBox.confirm(
      `确定将用户「${row.username}」的密码重置为系统默认密码吗？`,
      '重置密码',
      { confirmButtonText: '重置', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await resetUserPwd(row.id)
    ElMessage.success('密码已重置为默认密码')
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function handleStatusChange(row) {
  const target = row.status === 1 ? 0 : 1
  try {
    await updateUserStatus(row.id, target)
    row.status = target
    ElMessage.success(target === 1 ? '已启用' : '已禁用')
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  }
}

onMounted(load)
</script>

<template>
  <div>
    <header class="page-header">
      <h2 class="page-title">用户管理</h2>
      <el-button type="primary" @click="openAddDialog">
        <el-icon class="btn-icon"><Plus /></el-icon>新增用户
      </el-button>
    </header>

    <el-card shadow="never" class="table-card">
      <div class="toolbar">
        <el-input
          v-model="searchUsername"
          placeholder="按用户名搜索"
          clearable
          style="width: 240px"
          @keyup.enter="onSearch"
          @clear="onSearch"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button @click="onSearch">查询</el-button>
        <el-button @click="onReset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="records" stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="username" label="用户名" min-width="120" />
        <el-table-column prop="nickname" label="昵称" min-width="120">
          <template #default="{ row }">
            {{ row.nickname || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="角色" width="110">
          <template #default="{ row }">
            <el-tag :type="row.roleCode === 'ADMIN' ? 'danger' : row.roleCode === 'CUSTOMER' ? 'warning' : 'info'" effect="light">
              {{ roleCodeLabels[row.roleCode] || `角色 ${row.roleId}` }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="light">
              {{ row.status === 1 ? '正常' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="250" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEditDialog(row)">编辑</el-button>
            <el-button link type="warning" @click="handleResetPwd(row)">重置密码</el-button>
            <el-button link :type="row.status === 1 ? 'danger' : 'success'" @click="handleStatusChange(row)">
              {{ row.status === 1 ? '禁用' : '启用' }}
            </el-button>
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

    <el-dialog v-model="addDialogVisible" title="新增用户" width="440px" destroy-on-close>
      <el-form ref="addFormRef" :model="addForm" :rules="addRules" label-width="80px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="addForm.username" placeholder="3 - 20 个字符" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="addForm.password" type="password" show-password placeholder="6 - 20 个字符" />
        </el-form-item>
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="addForm.nickname" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="addForm.phone" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="addLoading" @click="handleAdd">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editDialogVisible" title="编辑用户" width="440px" destroy-on-close>
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-width="80px">
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="editForm.nickname" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="editForm.phone" placeholder="请填写新的手机号" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="editForm.roleId" style="width: 100%">
            <el-option v-for="o in roleOptions" :key="o.id" :label="o.label" :value="o.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="editForm.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="editLoading" @click="handleEdit">确定</el-button>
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

.btn-icon {
  margin-right: 4px;
}

.table-card {
  border-radius: 12px;
}

.toolbar {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
}

.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
