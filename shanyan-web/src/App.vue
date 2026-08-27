<script setup>
import { computed, onMounted, ref } from 'vue'
import {
  ArrowRight,
  Bike,
  Check,
  CircleAlert,
  ClipboardList,
  Clock3,
  LayoutDashboard,
  LocateFixed,
  LogOut,
  MapPin,
  Navigation,
  PackageCheck,
  Plus,
  Radio,
  RefreshCw,
  Route,
  Search,
  ShieldCheck,
  UserRound,
  WalletCards,
  WifiOff,
  X,
} from '@lucide/vue'
import { api, readToken } from './lib/api'
import { demoAccount, demoOrders, demoRiders } from './data/demo'

const navItems = [
  { id: 'overview', label: '调度总览', icon: LayoutDashboard },
  { id: 'orders', label: '运单中心', icon: ClipboardList },
  { id: 'riders', label: '骑手雷达', icon: Bike },
  { id: 'account', label: '账户信息', icon: WalletCards },
]

const statusMap = {
  0: { label: '待接单', tone: 'waiting' },
  1: { label: '已接单', tone: 'accepted' },
  2: { label: '配送中', tone: 'moving' },
  3: { label: '已完成', tone: 'done' },
  4: { label: '已取消', tone: 'cancelled' },
}

const riderStatusMap = {
  0: { label: '离线', tone: 'offline' },
  1: { label: '在线', tone: 'online' },
  2: { label: '派单中', tone: 'busy' },
}

const loginForm = ref({ username: 'admin', password: 'admin-change-me' })
const loginBusy = ref(false)
const session = ref(null)
const demoMode = ref(false)
const activeView = ref('overview')
const orders = ref([])
const riders = ref([])
const account = ref(null)
const dataBusy = ref(false)
const orderSearch = ref('')
const orderFilter = ref('all')
const showOrderForm = ref(false)
const orderAmount = ref('36.80')
const orderPickup = ref({ longitude: '116.397', latitude: '39.908' })
const showLocationForm = ref(false)
const locationForm = ref({ riderId: '9001', longitude: '116.397', latitude: '39.908' })
const nearbyForm = ref({ longitude: '116.397', latitude: '39.908', distanceKm: '3' })
const nearbyIds = ref([])
const toast = ref(null)

let toastTimer

const pageTitle = computed(() => navItems.find((item) => item.id === activeView.value)?.label || '调度总览')
const filteredOrders = computed(() => {
  const keyword = orderSearch.value.trim().toLowerCase()
  return orders.value.filter((order) => {
    const matchesStatus = orderFilter.value === 'all' || String(order.status) === orderFilter.value
    const matchesKeyword = !keyword || [order.id, order.userId, order.riderId]
      .some((value) => String(value || '').toLowerCase().includes(keyword))
    return matchesStatus && matchesKeyword
  })
})
const movingCount = computed(() => orders.value.filter((order) => order.status === 2).length)
const waitingCount = computed(() => orders.value.filter((order) => order.status === 0).length)
const onlineRiders = computed(() => riders.value.filter((rider) => rider.status !== 0).length)
const completedToday = computed(() => orders.value.filter((order) => order.status === 3).length)

function notify(message, type = 'success') {
  toast.value = { message, type }
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => { toast.value = null }, 3600)
}

function enterDemo() {
  demoMode.value = true
  session.value = { userId: '1001', role: 'ADMIN', username: '演示调度员' }
  orders.value = structuredClone(demoOrders)
  riders.value = structuredClone(demoRiders)
  account.value = { ...demoAccount }
  notify('已进入演示工作台，不会写入真实数据。')
}

async function login() {
  loginBusy.value = true
  try {
    const token = await api.login(loginForm.value.username, loginForm.value.password)
    const claims = readToken(token)
    if (!claims) throw new Error('登录令牌格式无效。')
    sessionStorage.setItem('shanyan_token', token)
    session.value = { ...claims, username: loginForm.value.username }
    demoMode.value = false
    await loadData()
    notify('登录成功，调度数据已同步。')
  } catch (error) {
    notify(error.message, 'error')
  } finally {
    loginBusy.value = false
  }
}

async function loadData() {
  if (demoMode.value || !session.value) return
  dataBusy.value = true
  try {
    const [orderData, accountData] = await Promise.all([
      api.listOrders(),
      api.getAccount(session.value.userId),
    ])
    orders.value = orderData || []
    account.value = accountData

    if (session.value.role === 'ADMIN') {
      riders.value = await api.listRiders()
    } else if (session.value.role === 'RIDER') {
      const rider = await api.getRider(session.value.userId)
      riders.value = rider ? [rider] : []
    } else {
      riders.value = []
    }
  } catch (error) {
    notify(error.message, 'error')
  } finally {
    dataBusy.value = false
  }
}

function logout() {
  sessionStorage.removeItem('shanyan_token')
  session.value = null
  demoMode.value = false
  activeView.value = 'overview'
  orders.value = []
  riders.value = []
  account.value = null
}

async function createOrder() {
  const amount = Number(orderAmount.value)
  const pickupLongitude = Number(orderPickup.value.longitude)
  const pickupLatitude = Number(orderPickup.value.latitude)
  if (!Number.isFinite(amount) || amount <= 0 || amount > 100000) {
    notify('订单金额必须在 0.01 到 100000 元之间。', 'error')
    return
  }
  if (!Number.isFinite(pickupLongitude) || !Number.isFinite(pickupLatitude)
    || pickupLongitude < -180 || pickupLongitude > 180
    || pickupLatitude < -90 || pickupLatitude > 90) {
    notify('请填写合法的取件经纬度。', 'error')
    return
  }

  dataBusy.value = true
  try {
    if (demoMode.value) {
      orders.value.unshift({
        id: String(Date.now()),
        userId: session.value.userId,
        riderId: null,
        status: 0,
        amount,
        pickupLongitude,
        pickupLatitude,
        createTime: new Date().toISOString(),
      })
    } else {
      await api.createOrder(amount.toFixed(2), pickupLongitude.toFixed(6), pickupLatitude.toFixed(6))
      orders.value = await api.listOrders()
    }
    showOrderForm.value = false
    notify(`已创建 ¥${amount.toFixed(2)} 的配送订单。`)
  } catch (error) {
    notify(error.message, 'error')
  } finally {
    dataBusy.value = false
  }
}

async function uploadLocation() {
  const riderId = locationForm.value.riderId.trim()
  const longitude = Number(locationForm.value.longitude)
  const latitude = Number(locationForm.value.latitude)
  if (!riderId || longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90) {
    notify('请填写合法的骑手 ID 和经纬度。', 'error')
    return
  }

  dataBusy.value = true
  try {
    if (demoMode.value) {
      const rider = riders.value.find((item) => String(item.id) === riderId)
      if (rider) Object.assign(rider, { longitude, latitude, status: 1 })
    } else {
      await api.uploadLocation(riderId, longitude, latitude)
    }
    showLocationForm.value = false
    notify(`骑手 ${riderId} 的位置已更新。`)
  } catch (error) {
    notify(error.message, 'error')
  } finally {
    dataBusy.value = false
  }
}

async function searchNearby() {
  const longitude = Number(nearbyForm.value.longitude)
  const latitude = Number(nearbyForm.value.latitude)
  const distanceKm = Number(nearbyForm.value.distanceKm)
  if (longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90 || distanceKm <= 0 || distanceKm > 50) {
    notify('请填写合法坐标，搜索半径应在 0 到 50 公里之间。', 'error')
    return
  }

  dataBusy.value = true
  try {
    if (demoMode.value) {
      nearbyIds.value = riders.value
        .filter((rider) => rider.status !== 0 && rider.longitude && distanceBetween(latitude, longitude, rider.latitude, rider.longitude) <= distanceKm)
        .map((rider) => String(rider.id))
    } else {
      nearbyIds.value = await api.nearbyRiders(longitude, latitude, distanceKm)
    }
    notify(nearbyIds.value.length ? `找到 ${nearbyIds.value.length} 名在线骑手。` : '范围内暂无在线骑手。', nearbyIds.value.length ? 'success' : 'info')
  } catch (error) {
    notify(error.message, 'error')
  } finally {
    dataBusy.value = false
  }
}

function distanceBetween(lat1, lon1, lat2, lon2) {
  const radians = (value) => value * Math.PI / 180
  const dLat = radians(lat2 - lat1)
  const dLon = radians(lon2 - lon1)
  const value = Math.sin(dLat / 2) ** 2 + Math.cos(radians(lat1)) * Math.cos(radians(lat2)) * Math.sin(dLon / 2) ** 2
  return 6371 * 2 * Math.atan2(Math.sqrt(value), Math.sqrt(1 - value))
}

function orderStatus(status) {
  return statusMap[status] || { label: '未知', tone: 'offline' }
}

function riderStatus(status) {
  return riderStatusMap[status] || { label: '未知', tone: 'offline' }
}

function formatMoney(value) {
  return new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' }).format(Number(value || 0))
}

function formatTime(value) {
  if (!value) return '—'
  return new Intl.DateTimeFormat('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(value))
}

onMounted(async () => {
  const token = sessionStorage.getItem('shanyan_token')
  const claims = token ? readToken(token) : null
  if (claims) {
    session.value = { ...claims, username: '当前用户' }
    await loadData()
  } else if (token) {
    sessionStorage.removeItem('shanyan_token')
  }
})
</script>

<template>
  <div v-if="!session" class="login-page">
    <section class="login-story" aria-label="闪燕配送介绍">
      <div class="brand brand-light">
        <span class="brand-mark"><Navigation :size="21" /></span>
        <span>SHANYAN / 闪燕</span>
      </div>

      <div class="story-copy">
        <p class="eyebrow">CITY DELIVERY CONTROL</p>
        <h1>一张运单，<br><span>穿过整座城。</span></h1>
        <p>把订单、运力与资金流放在同一条调度轨迹上。每个节点都有回应，每次配送都可追踪。</p>
      </div>

      <div class="route-signature" aria-hidden="true">
        <div class="route-path"></div>
        <span class="route-node route-node-a"></span>
        <span class="route-node route-node-b"></span>
        <span class="route-node route-node-c"></span>
        <span class="route-bird"><Navigation :size="22" /></span>
        <span class="route-label label-a">取件</span>
        <span class="route-label label-b">调度</span>
        <span class="route-label label-c">送达</span>
      </div>

      <div class="story-foot">
        <span>4 个微服务协同</span>
        <span>Redis GEO 实时运力</span>
        <span>消息驱动调度</span>
      </div>
    </section>

    <main class="login-panel">
      <div class="login-box">
        <p class="eyebrow dark">DISPATCHER ACCESS</p>
        <h2>登录调度工作台</h2>
        <p class="login-hint">使用项目测试账号，或进入不会写入真实数据的演示模式。</p>

        <form @submit.prevent="login" class="login-form">
          <label>
            <span>账号</span>
            <input v-model.trim="loginForm.username" autocomplete="username" required maxlength="50" aria-label="账号">
          </label>
          <label>
            <span>密码</span>
            <input v-model="loginForm.password" type="password" autocomplete="current-password" required maxlength="100" aria-label="密码">
          </label>
          <button class="primary-button login-button" type="submit" :disabled="loginBusy">
            <RefreshCw v-if="loginBusy" class="spin" :size="18" />
            <span>{{ loginBusy ? '正在连接网关' : '登录并同步数据' }}</span>
            <ArrowRight v-if="!loginBusy" :size="18" />
          </button>
        </form>

        <div class="or"><span>后端尚未启动</span></div>
        <button class="demo-button" type="button" @click="enterDemo">
          <Route :size="18" />
          进入演示工作台
        </button>

        <p class="security-note"><ShieldCheck :size="15" /> JWT 仅保存在当前浏览器会话中</p>
      </div>
    </main>
  </div>

  <div v-else class="app-shell">
    <aside class="sidebar">
      <div class="brand">
        <span class="brand-mark"><Navigation :size="21" /></span>
        <span>SHANYAN</span>
      </div>

      <nav aria-label="主导航">
        <button
          v-for="item in navItems"
          :key="item.id"
          :class="['nav-item', { active: activeView === item.id }]"
          type="button"
          @click="activeView = item.id"
        >
          <component :is="item.icon" :size="19" />
          <span>{{ item.label }}</span>
        </button>
      </nav>

      <div class="sidebar-status">
        <span class="pulse"></span>
        <div>
          <strong>{{ demoMode ? '演示数据在线' : '网关会话在线' }}</strong>
          <small>{{ demoMode ? '不连接真实中间件' : 'localhost:8080' }}</small>
        </div>
      </div>

      <button class="logout-button" type="button" @click="logout">
        <LogOut :size="18" />退出登录
      </button>
    </aside>

    <div class="workspace">
      <header class="topbar">
        <div>
          <p class="crumb">闪燕配送 / {{ pageTitle }}</p>
          <h1>{{ pageTitle }}</h1>
        </div>
        <div class="topbar-actions">
          <span v-if="demoMode" class="demo-chip"><WifiOff :size="15" />演示模式</span>
          <button class="icon-button" type="button" title="刷新数据" aria-label="刷新数据" :disabled="dataBusy || demoMode" @click="loadData">
            <RefreshCw :size="18" :class="{ spin: dataBusy }" />
          </button>
          <div class="user-badge">
            <span>{{ session.username?.slice(0, 1).toUpperCase() }}</span>
            <div><strong>{{ session.username }}</strong><small>{{ session.role }}</small></div>
          </div>
        </div>
      </header>

      <main class="content">
        <section v-if="activeView === 'overview'" class="view-stack overview-view">
          <article class="dispatch-hero">
            <div class="hero-copy">
              <p class="eyebrow">LIVE DISPATCH RAIL</p>
              <h2>城市正在流动，<br>调度保持清醒。</h2>
              <p>待接订单进入运力池后，骑手定位与消息队列共同推动配送节点向前。</p>
              <button class="primary-button" type="button" @click="showOrderForm = true">
                <Plus :size="18" />创建配送订单
              </button>
            </div>
            <div class="live-rail" aria-label="配送流程：订单进入、骑手响应、配送完成">
              <div class="rail-line"><span class="rail-progress"></span></div>
              <div class="rail-stop completed"><span><Check :size="16" /></span><div><small>08:42</small><strong>订单进入</strong></div></div>
              <div class="rail-stop current"><span><Bike :size="17" /></span><div><small>实时</small><strong>骑手响应</strong></div></div>
              <div class="rail-stop"><span><PackageCheck :size="17" /></span><div><small>预计 18 分</small><strong>完成送达</strong></div></div>
              <div class="moving-courier"><Navigation :size="20" /></div>
            </div>
          </article>

          <section class="metric-strip" aria-label="调度指标">
            <div><span>等待接单</span><strong>{{ String(waitingCount).padStart(2, '0') }}</strong><small>需要关注</small></div>
            <div><span>正在配送</span><strong>{{ String(movingCount).padStart(2, '0') }}</strong><small>轨迹正常</small></div>
            <div><span>在线骑手</span><strong>{{ String(onlineRiders).padStart(2, '0') }}</strong><small>可参与调度</small></div>
            <div><span>今日完成</span><strong>{{ String(completedToday).padStart(2, '0') }}</strong><small>已闭环运单</small></div>
          </section>

          <div class="overview-grid">
            <section class="panel recent-panel">
              <div class="panel-head">
                <div><p class="section-kicker">RECENT ORDERS</p><h3>最新运单</h3></div>
                <button class="text-button" type="button" @click="activeView = 'orders'">查看全部 <ArrowRight :size="16" /></button>
              </div>
              <div class="compact-orders">
                <button v-for="order in orders.slice(0, 4)" :key="order.id" type="button" @click="activeView = 'orders'">
                  <span class="package-icon"><PackageCheck :size="18" /></span>
                  <span class="order-identity"><strong>#{{ String(order.id).slice(-6) }}</strong><small>{{ formatTime(order.createTime) }}</small></span>
                  <span :class="['status-pill', orderStatus(order.status).tone]">{{ orderStatus(order.status).label }}</span>
                  <strong class="order-money">{{ formatMoney(order.amount) }}</strong>
                </button>
                <div v-if="!orders.length" class="empty-inline">还没有运单，先创建第一单。</div>
              </div>
            </section>

            <section class="panel radar-panel">
              <div class="panel-head"><div><p class="section-kicker">RIDER SIGNAL</p><h3>运力信号</h3></div><Radio :size="20" /></div>
              <div class="radar-visual" aria-hidden="true">
                <span class="radar-ring ring-one"></span><span class="radar-ring ring-two"></span><span class="radar-ring ring-three"></span>
                <span class="radar-sweep"></span><span class="radar-center"><MapPin :size="18" /></span>
                <span v-for="(rider, index) in riders.filter((item) => item.status !== 0).slice(0, 3)" :key="rider.id" :class="`rider-dot dot-${index + 1}`"></span>
              </div>
              <div class="radar-summary"><strong>{{ onlineRiders }} 名骑手有信号</strong><span>Redis 心跳有效期 10 秒</span></div>
            </section>
          </div>
        </section>

        <section v-else-if="activeView === 'orders'" class="view-stack">
          <div class="action-row">
            <div class="search-box"><Search :size="18" /><input v-model="orderSearch" placeholder="搜索运单、用户或骑手 ID" aria-label="搜索运单"></div>
            <select v-model="orderFilter" aria-label="按状态筛选">
              <option value="all">全部状态</option>
              <option v-for="(value, key) in statusMap" :key="key" :value="key">{{ value.label }}</option>
            </select>
            <button class="primary-button" type="button" @click="showOrderForm = true"><Plus :size="18" />创建订单</button>
          </div>

          <section class="panel orders-panel">
            <div class="panel-head"><div><p class="section-kicker">ORDER LEDGER</p><h3>{{ filteredOrders.length }} 张运单</h3></div><span class="data-caption">金额 / CNY</span></div>
            <div class="order-table-wrap">
              <table>
                <thead><tr><th>运单</th><th>状态</th><th>用户</th><th>骑手</th><th>创建时间</th><th class="align-right">金额</th></tr></thead>
                <tbody>
                  <tr v-for="order in filteredOrders" :key="order.id">
                    <td data-label="运单"><strong>#{{ order.id }}</strong></td>
                    <td data-label="状态"><span :class="['status-pill', orderStatus(order.status).tone]">{{ orderStatus(order.status).label }}</span></td>
                    <td data-label="用户" class="mono">{{ order.userId }}</td>
                    <td data-label="骑手" class="mono">{{ order.riderId || '待分配' }}</td>
                    <td data-label="创建时间">{{ formatTime(order.createTime) }}</td>
                    <td data-label="金额" class="align-right order-money">{{ formatMoney(order.amount) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-if="!filteredOrders.length" class="empty-state"><ClipboardList :size="28" /><strong>没有符合条件的运单</strong><span>调整筛选条件，或创建一张新运单。</span></div>
          </section>
        </section>

        <section v-else-if="activeView === 'riders'" class="view-stack">
          <div class="action-row rider-actions">
            <div><p class="section-kicker">LIVE GEO POOL</p><h2 class="section-title">骑手位置与在线心跳</h2></div>
            <button class="secondary-button" type="button" @click="showLocationForm = true"><LocateFixed :size="18" />上报骑手位置</button>
          </div>

          <section class="nearby-console panel">
            <div class="nearby-copy"><span class="signal-icon"><Radio :size="22" /></span><div><h3>搜索附近在线骑手</h3><p>按 Redis GEO 距离升序返回，最多显示 20 名。</p></div></div>
            <form class="nearby-form" @submit.prevent="searchNearby">
              <label><span>经度</span><input v-model="nearbyForm.longitude" type="number" step="0.000001" required></label>
              <label><span>纬度</span><input v-model="nearbyForm.latitude" type="number" step="0.000001" required></label>
              <label><span>半径 km</span><input v-model="nearbyForm.distanceKm" type="number" min="0.1" max="50" step="0.1" required></label>
              <button class="primary-button" type="submit" :disabled="dataBusy"><Search :size="18" />开始搜索</button>
            </form>
            <div v-if="nearbyIds.length" class="nearby-results">
              <span v-for="id in nearbyIds" :key="id"><Bike :size="15" />骑手 {{ id }}</span>
            </div>
          </section>

          <div class="rider-grid">
            <article v-for="rider in riders" :key="rider.id" class="rider-card">
              <div class="rider-card-top">
                <span class="rider-avatar">{{ rider.name?.slice(0, 1) || '骑' }}</span>
                <span :class="['status-pill', riderStatus(rider.status).tone]">{{ riderStatus(rider.status).label }}</span>
              </div>
              <h3>{{ rider.name || `骑手 ${rider.id}` }}</h3>
              <p class="mono">ID {{ rider.id }}</p>
              <div class="rider-details">
                <span><UserRound :size="16" />{{ rider.phone || '未登记手机号' }}</span>
                <span><MapPin :size="16" />{{ rider.longitude ? `${rider.longitude}, ${rider.latitude}` : '等待位置上报' }}</span>
              </div>
            </article>
            <div v-if="!riders.length" class="empty-state panel"><Bike :size="28" /><strong>当前角色没有骑手列表权限</strong><span>管理员可以查看全部骑手，骑手只能查看自己。</span></div>
          </div>
        </section>

        <section v-else class="view-stack account-view">
          <article class="account-ticket">
            <div class="ticket-edge">SHANYAN · ACCOUNT · {{ account?.userId || session.userId }}</div>
            <div class="ticket-main">
              <span class="account-avatar"><UserRound :size="30" /></span>
              <div><p class="section-kicker">CURRENT IDENTITY</p><h2>{{ account?.username || session.username }}</h2><span class="role-tag">{{ account?.role || session.role }}</span></div>
              <div class="balance-block"><span>可用余额</span><strong>{{ formatMoney(account?.balance) }}</strong><small>账户资金服务实时数据</small></div>
            </div>
            <div class="ticket-foot"><span><ShieldCheck :size="16" />JWT 身份已验证</span><span class="mono">USER / {{ account?.userId || session.userId }}</span></div>
          </article>

          <section class="account-notes panel">
            <div><h3>会话与权限</h3><p>普通用户只能查看自己的订单和账户；骑手可上报自己的位置；管理员可以查看完整调度数据。</p></div>
            <button class="secondary-button" type="button" @click="logout"><LogOut :size="17" />结束当前会话</button>
          </section>
        </section>
      </main>

      <nav class="mobile-nav" aria-label="移动端导航">
        <button v-for="item in navItems" :key="item.id" :class="{ active: activeView === item.id }" type="button" @click="activeView = item.id">
          <component :is="item.icon" :size="19" /><span>{{ item.label.slice(0, 2) }}</span>
        </button>
      </nav>
    </div>

    <div v-if="showOrderForm || showLocationForm" class="drawer-backdrop" @click.self="showOrderForm = false; showLocationForm = false">
      <aside class="form-drawer" role="dialog" aria-modal="true" :aria-label="showOrderForm ? '创建配送订单' : '上报骑手位置'">
        <button class="drawer-close icon-button" type="button" aria-label="关闭" @click="showOrderForm = false; showLocationForm = false"><X :size="20" /></button>
        <template v-if="showOrderForm">
          <p class="eyebrow dark">NEW DELIVERY</p><h2>创建配送订单</h2><p>订单创建后会完成账户扣款，并写入本地消息等待 RabbitMQ 调度。</p>
          <form class="drawer-form" @submit.prevent="createOrder">
            <label><span>配送金额</span><div class="money-input"><b>¥</b><input v-model="orderAmount" type="number" min="0.01" max="100000" step="0.01" required autofocus></div><small>单笔金额上限 ¥100,000.00</small></label>
            <div class="field-pair"><label><span>取件经度</span><input v-model="orderPickup.longitude" type="number" min="-180" max="180" step="0.000001" required></label><label><span>取件纬度</span><input v-model="orderPickup.latitude" type="number" min="-90" max="90" step="0.000001" required></label></div>
            <small>坐标会随订单事件发送给骑手调度服务，不再使用固定演示坐标。</small>
            <button class="primary-button" type="submit" :disabled="dataBusy">确认创建订单 <ArrowRight :size="18" /></button>
          </form>
        </template>
        <template v-else>
          <p class="eyebrow dark">GPS HEARTBEAT</p><h2>上报骑手位置</h2><p>位置写入 Redis GEO，同时刷新 10 秒在线心跳。</p>
          <form class="drawer-form" @submit.prevent="uploadLocation">
            <label><span>骑手 ID</span><input v-model.trim="locationForm.riderId" required></label>
            <div class="field-pair"><label><span>经度</span><input v-model="locationForm.longitude" type="number" min="-180" max="180" step="0.000001" required></label><label><span>纬度</span><input v-model="locationForm.latitude" type="number" min="-90" max="90" step="0.000001" required></label></div>
            <button class="primary-button" type="submit" :disabled="dataBusy">写入位置心跳 <LocateFixed :size="18" /></button>
          </form>
        </template>
      </aside>
    </div>
  </div>

  <Transition name="toast">
    <div v-if="toast" :class="['toast', toast.type]" role="status">
      <CircleAlert v-if="toast.type === 'error'" :size="19" />
      <Check v-else-if="toast.type === 'success'" :size="19" />
      <Clock3 v-else :size="19" />
      <span>{{ toast.message }}</span>
      <button type="button" aria-label="关闭提示" @click="toast = null"><X :size="16" /></button>
    </div>
  </Transition>
</template>
