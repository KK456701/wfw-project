const API_ROOT = '/api'

async function request(path, options = {}) {
  const headers = new Headers(options.headers)
  const token = sessionStorage.getItem('shanyan_token')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (options.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  let response
  try {
    response = await fetch(`${API_ROOT}${path}`, { ...options, headers })
  } catch {
    throw new Error('无法连接后端网关，请确认 8080 端口已启动，或使用演示模式。')
  }

  const payload = await response.json().catch(() => null)
  if (!response.ok || !payload || payload.code !== 200) {
    throw new Error(payload?.message || `请求失败（HTTP ${response.status}）`)
  }
  return payload.data
}

function query(values) {
  return new URLSearchParams(values).toString()
}

export const api = {
  login(username, password) {
    return request('/account/api/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: query({ username, password }),
    })
  },
  listOrders() {
    return request('/order/api/list')
  },
  createOrder(amount, pickupLongitude, pickupLatitude) {
    return request('/order/api/create', {
      method: 'POST',
      body: JSON.stringify({ amount, pickupLongitude, pickupLatitude }),
    })
  },
  listRiders() {
    return request('/rider/api/list')
  },
  getRider(id) {
    return request(`/rider/api/${id}`)
  },
  uploadLocation(riderId, longitude, latitude) {
    return request(`/rider/api/uploadLocation?${query({ riderId, longitude, latitude })}`, { method: 'POST' })
  },
  nearbyRiders(longitude, latitude, distanceKm) {
    return request(`/rider/api/nearby?${query({ longitude, latitude, distanceKm })}`)
  },
  getAccount(userId) {
    return request(`/account/api/${userId}`)
  },
}

export function readToken(token) {
  try {
    const base64 = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const json = decodeURIComponent(
      atob(base64)
        .split('')
        .map((char) => `%${char.charCodeAt(0).toString(16).padStart(2, '0')}`)
        .join(''),
    )
    const claims = JSON.parse(json)
    return { userId: claims.sub, role: claims.role || 'USER' }
  } catch {
    return null
  }
}
