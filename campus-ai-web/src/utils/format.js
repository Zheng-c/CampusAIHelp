function pad(n) {
  return String(n).padStart(2, '0')
}

// 兼容后端 LocalDateTime 的两种序列化格式：ISO 字符串 / 数组
export function formatTime(value) {
  if (!value) return '-'
  if (Array.isArray(value)) {
    const [y, m, d, h = 0, min = 0] = value
    return `${y}-${pad(m)}-${pad(d)} ${pad(h)}:${pad(min)}`
  }
  return String(value).replace('T', ' ').slice(0, 16)
}
