import { defineStore } from 'pinia'
import { api } from '../api/hr'
import { demoState } from '../api/client'
import type { UserInfo } from '../types'
import { isEmployeeRole } from '../utils/format'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('hr-token') || '',
    user: JSON.parse(localStorage.getItem('hr-user') || 'null') as UserInfo | null,
  }),
  getters: {
    isLoggedIn: s => !!s.token && !!s.user,
    isEmployee: s => isEmployeeRole(s.user?.role),
    storeCode: s => s.user?.storeCode || 'S001',
  },
  actions: {
    async login(username: string, password: string) {
      const r = await api.login(username, password)
      this.token = r.token; this.user = r.user
      localStorage.setItem('hr-token', r.token)
      localStorage.setItem('hr-user', JSON.stringify(r.user))
      return r.user
    },
    logout() {
      this.token = ''; this.user = null
      localStorage.removeItem('hr-token'); localStorage.removeItem('hr-user')
      demoState.active = false
    },
  },
})
