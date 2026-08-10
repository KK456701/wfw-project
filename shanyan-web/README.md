# 闪燕调度前端

Vue 3 + Vite 构建的配送调度工作台，包含：

- JWT 登录和显式演示模式；
- 调度总览与实时运力信号；
- 运单创建、搜索和状态筛选；
- 骑手位置上报与附近在线骑手查询；
- 账户身份和余额展示；
- 桌面与移动端响应式布局。

## 本地运行

```powershell
npm ci
npm run dev
```

默认地址为 `http://127.0.0.1:5173`。Vite 将 `/api` 代理到 `http://localhost:8080`，因此真实数据模式需要先启动项目网关和后端服务。

## 构建

```powershell
npm run build
```

构建产物位于 `dist`。前端不保存密码，JWT 只写入 `sessionStorage`，关闭浏览器会话后失效。
