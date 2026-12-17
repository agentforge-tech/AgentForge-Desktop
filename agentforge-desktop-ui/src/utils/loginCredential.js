const REMEMBER_KEY = 'agentforge.account.remember-password'
const LOCAL_KEY = 'agentforge.account.remembered'

export function getRememberPasswordPreference() {
  try {
    return window.localStorage.getItem(REMEMBER_KEY) === '1'
  } catch (_error) {
    return false
  }
}

export function setRememberPasswordPreference(remember) {
  try {
    if (remember) window.localStorage.setItem(REMEMBER_KEY, '1')
    else window.localStorage.removeItem(REMEMBER_KEY)
  } catch (_error) {
    // 忽略本地存储不可用
  }
}

export async function loadSavedCredential() {
  if (window.electronAPI && window.electronAPI.readLoginCredential) {
    try {
      const saved = await window.electronAPI.readLoginCredential()
      if (saved && saved.username) return saved
    } catch (_error) {
      // 回退本地存储
    }
  }
  try {
    const raw = window.localStorage.getItem(LOCAL_KEY)
    return raw ? JSON.parse(raw) : null
  } catch (_error) {
    return null
  }
}

export async function saveCredential(username, password) {
  if (window.electronAPI && window.electronAPI.saveLoginCredential) {
    try {
      await window.electronAPI.saveLoginCredential({ username, password })
      return
    } catch (_error) {
      // 回退本地存储
    }
  }
  try {
    window.localStorage.setItem(LOCAL_KEY, JSON.stringify({ username, password }))
  } catch (_error) {
    // 忽略本地存储不可用
  }
}

export async function clearSavedCredential() {
  if (window.electronAPI && window.electronAPI.clearLoginCredential) {
    try {
      await window.electronAPI.clearLoginCredential()
    } catch (_error) {
      // 忽略
    }
  }
  try {
    window.localStorage.removeItem(LOCAL_KEY)
  } catch (_error) {
    // 忽略
  }
}
