import axios from 'axios'
import { ElMessage } from 'element-plus'

const service = axios.create({
  baseURL: '/api',
  timeout: 20000
})

service.interceptors.request.use((config) => {
  const token = localStorage.getItem('yyzx_token')
  if (token) {
    config.headers.Authorization = 'Bearer ' + token
  }
  return config
})

service.interceptors.response.use(
  (response) => {
    const res = response.data
    if (res && res.code !== undefined && res.code !== 200) {
      ElMessage.error(res.msg || '操作失败')
      return Promise.reject(new Error(res.msg || '操作失败'))
    }
    return res
  },
  (error) => {
    const status = error.response && error.response.status
    const data = error.response && error.response.data
    const msg = (data && data.msg) || error.message || '网络异常，请稍后重试'
    if (status === 401) {
      localStorage.removeItem('yyzx_token')
      localStorage.removeItem('yyzx_user')
      localStorage.removeItem('yyzx_role')
      localStorage.removeItem('yyzx_menus')
      if (!window.location.hash.startsWith('#/login')) {
        window.location.hash = '#/login'
      }
    }
    ElMessage.error(msg)
    return Promise.reject(error)
  }
)

export const get = (url, params) => service.get(url, { params }).then((res) => res.data)
export const post = (url, data) => service.post(url, data).then((res) => res.data)
export const put = (url, data) => service.put(url, data).then((res) => res.data)
export const del = (url) => service.delete(url).then((res) => res.data)

export default service
