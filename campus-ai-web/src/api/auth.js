import { request } from './request'

export function login(data) {
  return request('/system/login', { method: 'POST', body: data })
}

export function register(data) {
  return request('/system/register', { method: 'POST', body: data })
}

export function logout() {
  return request('/system/logout', { method: 'POST' })
}
