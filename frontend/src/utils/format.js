const pad = (n) => String(n).padStart(2, '0')

export const dateToStr = (date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`

export const todayStr = () => dateToStr(new Date())

export const addDaysStr = (dateStr, days) => {
  const [y, m, d] = dateStr.split('-').map(Number)
  const dt = new Date(y, m - 1, d + days)
  return dateToStr(dt)
}

export const addMonthsStr = (dateStr, months) => {
  const [y, m, d] = dateStr.split('-').map(Number)
  const target = new Date(y, m - 1 + months, 1)
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  target.setDate(Math.min(d, lastDay))
  return dateToStr(target)
}

export const formatDateTime = (value) => {
  if (!value) return ''
  return String(value).replace('T', ' ').slice(0, 19)
}

export const genderText = (v) => (v === 0 ? '男' : v === 1 ? '女' : '')

// 系统用户表性别：0女 1男
export const userSexText = (v) => (v === 0 ? '女' : v === 1 ? '男' : '')

export const bedStatusText = (s) => ({ 1: '空闲', 2: '有人', 3: '外出' }[s] || '未知')
export const bedStatusTag = (s) => ({ 1: 'success', 2: 'danger', 3: 'warning' }[s] || 'info')

export const auditText = (s) => ({ 0: '已提交', 1: '通过', 2: '不通过' }[s] || '未知')
export const auditTag = (s) => ({ 0: 'warning', 1: 'success', 2: 'danger' }[s] || 'info')

export const retreatTypeText = (t) => ({ 0: '正常退住', 1: '死亡退住', 2: '保留床位' }[t] || '未知')

export const statusText = (s) => (s === 1 ? '启用' : s === 2 ? '停用' : '')

export const cleanParams = (obj) => {
  const result = {}
  Object.keys(obj).forEach((key) => {
    const val = obj[key]
    if (val !== '' && val !== null && val !== undefined) {
      result[key] = val
    }
  })
  return result
}
