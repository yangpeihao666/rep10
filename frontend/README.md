# 人事考勤排班前端（勤怠・シフト・給与）

Vue3 + Vite + TS + Element Plus + Vue Router(hash) + Pinia + Axios + Vitest。
中文界面，关键术语附日语（勤怠/シフト/残業/36協定/希望休/給与明細）。

## 运行
```bash
npm install
npm run dev        # http://localhost:5177 ，/api 代理到后端 http://localhost:8085
npm run typecheck && npm test && npm run build
```
后端地址可改：`VITE_PROXY_TARGET=http://host:8085 npm run dev`，或 `VITE_API_BASE` 直连。

## 演示降级
后端未就绪（无响应/404/5xx）时 API 层自动降级演示数据，顶栏与页面标注「演示数据（デモ）」，
可独立预览全部页面。业务错误（code!=0 / 4xx）不降级，正常报错。
演示账号（密码均为 `Hr@123456`）：`admin` 管理员 / `manager1` 店长 / `employee1` 员工（登录直达 H5）。

## 页面
- 管理端（侧栏）：仪表盘（今日出勤/异常/36協定风险/待审批）、组织员工（组织树+表格+编辑弹窗）、
  考勤月报（月选择/锁定状态/修正审批/月结锁定）、シフト排班（周网格 员工×日期、班次色块、
  新增编辑删除、约束校验红黄面板、覆盖率热力表、发布、希望休列表）、
  工资（月集计表+合计、工资条抽屉、CSV 导出）、联动（Outbox/异常/模拟事件）。
- 员工 H5 `#/h5`（移动优先）：大按钮打卡四键（出勤/退勤/休憩開始/休憩終了）、今日记录、
  本周シフト、希望休申请、换班申请、工资明细。员工角色只见 H5+本人（路由守卫+菜单过滤）。

## 契约
统一 `{code,msg,data}`，Bearer token 存 localStorage。接口见 `src/api/hr.ts`，类型见 `src/types.ts`。
