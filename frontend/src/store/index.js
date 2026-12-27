import { createStore } from 'vuex'
import { get, post } from '../api/request'

const readJson = (key, fallback) => {
  try {
    const raw = localStorage.getItem(key)
    return raw ? JSON.parse(raw) : fallback
  } catch (e) {
    return fallback
  }
}

const store = createStore({
  state() {
    return {
      token: localStorage.getItem('yyzx_token') || '',
      user: readJson('yyzx_user', null),
      roleName: localStorage.getItem('yyzx_role') || '',
      menus: readJson('yyzx_menus', []),
      mustChangePassword: localStorage.getItem('yyzx_must_change') === '1'
    }
  },
  getters: {
    roleId: (state) => (state.user ? state.user.roleId : null),
    isAdmin: (state) => !!state.user && state.user.roleId === 1,
    isWorker: (state) => !!state.user && state.user.roleId === 2
  },
  mutations: {
    SET_AUTH(state, payload) {
      state.token = payload.token || state.token
      state.user = payload.user
      state.roleName = payload.roleName || ''
      state.menus = payload.menus || []
      state.mustChangePassword = !!payload.mustChangePassword
      localStorage.setItem('yyzx_must_change', state.mustChangePassword ? '1' : '0')
      localStorage.setItem('yyzx_token', state.token)
      localStorage.setItem('yyzx_user', JSON.stringify(state.user))
      localStorage.setItem('yyzx_role', state.roleName)
      localStorage.setItem('yyzx_menus', JSON.stringify(state.menus))
    },
    CLEAR_AUTH(state) {
      state.token = ''
      state.user = null
      state.roleName = ''
      state.menus = []
      state.mustChangePassword = false
      localStorage.removeItem('yyzx_must_change')
      localStorage.removeItem('yyzx_token')
      localStorage.removeItem('yyzx_user')
      localStorage.removeItem('yyzx_role')
      localStorage.removeItem('yyzx_menus')
    }
  },
  actions: {
    async login({ commit }, form) {
      const data = await post('/auth/login', form)
      commit('SET_AUTH', {
        token: data.token,
        user: data.user,
        roleName: data.roleName,
        menus: data.menus,
        mustChangePassword: data.mustChangePassword
      })
      return data
    },
    async fetchMe({ commit, state }) {
      const data = await get('/auth/me')
      commit('SET_AUTH', {
        token: state.token,
        user: data.user,
        roleName: data.roleName,
        menus: data.menus,
        mustChangePassword: data.mustChangePassword
      })
      return data
    },
    logout({ commit }) {
      commit('CLEAR_AUTH')
    }
  }
})

export default store
