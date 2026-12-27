# 人事考勤事件契约（hr-events，契约 v1）

人事考勤排班系统（sky-hr，后端 8085）与财务系统（sky-finance，8082）通过
Kafka 事件 `hr-events` 联动：HR 月结关闭后按门店/成本中心发出月结人件费，
财务消费生成人件费凭证，门店损益人件费优先取 HR 月结口径。本文是生产者
（sky-hr）与消费者（sky-finance）对齐的唯一口径：字段、金额、幂等、版本、
重试、修正与凭证生成规则以此为准。财务侧摘要见 sky-finance
`docs/事件契约.md` §10；与本文冲突时以本文为准并同步修订财务摘要。

## 1. Topic 清单

| Topic | 生产者 | 消费者 | 契约版本 | 分区 key | 用途 |
|---|---|---|---|---|---|
| `hr-events` | 人事考勤排班（sky-hr，8085） | 财务（人件费凭证/门店损益） | v1（payload `contractVersion=1`） | 门店编码 `storeCode`（同店保序） | 月结人件费按门店/成本中心 |

演示门店编码：`SH001` / `SH002` / `BJ001` / `CK001`（中央厨房），成本中心
随事件 `costCenter` 携带（如 `CC-SH001`），财务主数据按 `storeCode` +
`costCenter` 建档（一店一成本中心）。HR 侧员工所属门店/成本中心口径须与
财务门店映射一致，新增门店先在财务建门店主数据再发月结事件。

## 2. 通用约定

### 2.1 信封

所有事件统一信封（八系统口径）：顶层
`eventId/contractVersion/eventType/aggregateId/aggregateVersion/occurredAt/payload`，
payload 内同步 `contractVersion/aggregateVersion`（修正事件另带
`correctionOf` 两层同值）；消费方顶层优先、兼容 payload 旧位置，
财务校验 contractVersion 顶层优先。

```json
{
  "eventId": "LABOR_COST_CLOSED-2026-12-SH001",
  "contractVersion": 1,
  "eventType": "LABOR_COST_CLOSED",
  "aggregateId": "2026-12:SH001",
  "aggregateVersion": 1,
  "occurredAt": "2026-12-31T23:00:00",
  "payload": { "contractVersion": 1, "aggregateVersion": 1 }
}
```

- `eventId`：确定性生成，禁止随机。首次月结
  `LABOR_COST_CLOSED-{month}-{storeCode}`；解锁重结修正事件追加 `-vN`。
  缺 eventId 的入站事件消费方拒绝进异常队列。
- `aggregateId`：`{month}:{storeCode}`，如 `2026-12:SH001`；
  `aggregateVersion` 首次 1、每次解锁重结递增。
- `occurredAt`：月结关闭时间，ISO 格式 `yyyy-MM-ddTHH:mm:ss`。
  注意它不是业务月归属依据——归属只认 payload `month`（跨月补发、
  锁定期顺延都不串月，见 §4.3）。

### 2.2 金额与人数

- **金额一律字符串**，2 位小数（如 `"36000.00"`），禁止 JSON 浮点传金额；
  消费方按 `BigDecimal` 解析，不按浮点运算。小数位超过 2 位的金额财务
  拒绝记账进异常队列（不静默四舍五入改数），生产者须在月结汇总时
  先按 2 位小数归一（行级人件费 2 位小数四舍五入 HALF_UP，总额 = 行之和，
  尾差以总额为准，财务以事件携带的 `totalLaborCost` 为记账金额，
  不自行重算覆盖）。
- `employeeCount` 为整数（计入该店该月人件费的人数），只作审计与人均
  人件费核对，不参与记账金额；人数口径（在职/兼职/外包是否计入）由 HR
  月结规则定义并在 HR 侧留痕，财务不校验人数与金额的比例关系。

### 2.3 幂等

- 投递语义为**至少一次**：生产者事务性发件箱（Outbox）保证不丢，重复
  投递必然发生，消费方必须幂等。
- 一级幂等：`eventId` 登记表（唯一约束），重复 `eventId` 直接跳过并
  返回成功（不进异常队列）。
- 二级防重（财务凭证）：同一业务月+门店只生成一次人件费凭证——凭证
  `sourceType=LABOR_COST_CLOSED`、`sourceNo={month}:{storeCode}`，
  已有未红冲凭证时跳过。手动重放/模拟时换了新 `eventId`、甚至换了
  `costCenter` 也不会重复记账；一店一月一条是契约前提（见 §3.1），
  按成本中心拆分多条发送会被二级防重挡掉后续条目，生产者不得拆分。

### 2.4 版本兼容

- 只加字段、不改旧字段语义、不删字段；老消费者忽略未知字段。
- 消费方先看 `contractVersion`：v1 事件恒带 `contractVersion=1`，
  缺失或非 1 财务拒绝记账进异常队列（不猜版本口径）。
- 破坏性变更必须升 `contractVersion` 并双写过渡，不允许原地改口径。

### 2.5 异常与重试

- 生产侧：月结关闭事务内只写 Outbox，发布器异步投递；Kafka 关闭/故障时
  事件停留 PENDING 可见，恢复后自动补发，不丢事件。
- 消费侧：解析失败/校验不合规/主数据未映射（门店、成本中心对不上）
  进财务异常队列保留原文，可人工修复主数据/数据后重试；重试沿用原
  `eventId`（幂等登记保证不重复处理已成功部分，失败登记会清除后重放）。
- 财务侧：凭证生成失败不得自动跳过记账——进异常队列并告警，修复后
  重放；业务月期间已锁定时收到跨期事件，挂账到下一开放期间并在凭证
  摘要标注原业务月，不得静默丢弃，损益仍按业务月归属（§4.3）。

### 2.6 手动模拟（无 Kafka 联调）

- HR：月结关闭后 Outbox 页面可查看 `LABOR_COST_CLOSED` 原文
  （Kafka 关时停留 PENDING）。
- 财务：模拟事件页预置 HR 月结样本（topic=`hr-events`），或 REST
  `POST /api/integration/simulate` 传 `{topic:"hr-events", event:{...}}`，
  与 Kafka 同一处理链。验证口径：同 `eventId` 重放验证一级幂等跳过；
  换新 `eventId` + 同业务月/门店验证二级防重；换新 `eventId` + 新
  业务月/门店模拟新月结。

## 3. hr-events（人事考勤 → 财务，v1）

### 3.1 事件类型

| eventType | 触发 | 财务动作 |
|---|---|---|
| `LABOR_COST_CLOSED` | HR 月结关闭：该门店该业务月考勤/排班/请假全部确认，人件费汇总定版 | **人件费凭证**（§4.1），门店损益人件费切 HR 口径（§4.2） |

- **一店一月一条全量月结，不是增量**：一条事件即该门店该业务月全部
  人件费（工资、加班费、各类补贴与社保公积金企业承担部分等是否含入，
  由 HR 月结口径定义并保持跨月一致；口径变更须在 HR 侧公告并评估
  是否升契约版本）。多条事件金额切勿累加——同店同月第二条会被二级
  防重跳过。
- 月结关闭前的数据（排班草稿、考勤未确认、请假待审批）不发事件；
  关闭后发现差错走 §3.3 修正口径，不发增量调整事件。
- 停业/无员工门店当月人件费为零时**不发事件**（财务凭证金额不能为零，
  零/负金额事件会被拒绝进异常队列）；该店该月损益保持手工口径或无数据。

### 3.2 payload 字段

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `contractVersion` | int | 是 | 固定 1 |
| `eventId` / `eventType` / `occurredAt` | string | 是 | 与信封同值；`eventType` 固定 `LABOR_COST_CLOSED`，`occurredAt` ISO 格式 |
| `month` | string | 是 | 业务月 `yyyy-MM`（人件费归属月，损益与二级防重键之一） |
| `storeCode` | string | 是 | 门店编码，如 `SH001`（二级防重键之一、分区 key） |
| `costCenter` | string | 是* | 成本中心，如 `CC-SH001`；*缺失时财务按门店映射补，补不到进异常队列——生产者应恒带 |
| `totalLaborCost` | string | 是 | 月结人件费总额，2 位小数且为正，如 `"36000.00"` |
| `employeeCount` | int | 是 | 计入人数，非负整数（审计/人均核对） |

完整样本（财务模拟页预置样本同此）：

```json
{
  "eventId": "hr-demo-1",
  "eventType": "LABOR_COST_CLOSED",
  "aggregateId": "laborCost:2026-12:SH001",
  "occurredAt": "2026-12-31T23:00:00",
  "payload": {
    "contractVersion": 1,
    "month": "2026-12",
    "storeCode": "SH001",
    "costCenter": "CC-SH001",
    "totalLaborCost": "36000.00",
    "employeeCount": 12,
    "occurredAt": "2026-12-31T23:00:00"
  }
}
```

校验（不合规进财务异常队列，修复主数据/数据后同 `eventId` 重试，
不静默改数）：

- `contractVersion` 缺失或不为 1；
- `month` 缺失或不是合法 `yyyy-MM`；
- `storeCode` 缺失；`costCenter` 缺失且财务无该门店映射（门店未映射）；
- `totalLaborCost` 缺失、非数字字符串、小数位超过 2 位、为零或为负；
- `employeeCount` 缺失、非整数或为负。

未知字段忽略（向前兼容）；未来如需明细（按员工/费用项拆分）只加字段，
财务仍以 `totalLaborCost` 总额记账，明细作审计留存。

### 3.3 修正口径（月结后发现差错）

已定口径：**修正事件自动红冲重记，不做差额调整**。HR 解锁重结时
自动生成修正事件：新 `eventId`（`-vN`）、`aggregateVersion` 递增、
带 `correctionOf` 指向上一版 eventId、金额为修正后全量。财务收到
带 correctionOf 的事件时，先红冲同业务键（`{month}:{storeCode}`）
未红冲旧凭证，再按新版全量重记；损益净额只认修正后金额。
无 correctionOf 的同键重发仍被二级防重跳过（防重复记账）。
业务月期间已锁定时红冲与重记一并落下一开放期，已締め期间不回改，
损益按业务月归属不变。人工红冲后同键重发（无 correctionOf）亦可，
红冲后原凭证不挡重发。

## 4. 财务凭证与损益口径

### 4.1 人件费凭证（月末计提）

科目选型（财务现有科目表最贴近，无新科目）：

- 借：人工费用 `6101` `totalLaborCost`（损益人件费科目，
  门店+成本中心辅助核算必填，进门店损益人件费率/FL 比率）；
- 贷：应付职工薪酬 `2211` `totalLaborCost`（未付工资负债，
  同带门店+成本中心辅助核算）。

口径说明：

- 本事件只做**月末计提**，不做发薪支付；实际发薪时财务借 `2211`
  贷银行存款 `1002` 核销（人工凭证/付款流程，不在本契约内）。
  `2211` 余额即已计提未发放的职工薪酬，可按门店/成本中心对账。
- 凭证 `sourceType=LABOR_COST_CLOSED`、`sourceNo={month}:{storeCode}`，
  直接过账（SYSTEM），借贷平衡与期间锁定两闸照常；摘要含业务月/
  门店/人数（如「人件费月结 2026-12 SH001（12人）」）。
- 记账期间 = 业务月；业务月已锁定时顺延下一开放期挂账，摘要标注
  原业务月（见 §4.3）。

### 4.2 门店损益人件费取数与防双算

- 优先 HR 口径：业务月+门店 `6101` 月结凭证借-贷净额（含红冲冲回，
  手工 `6101` 凭证不混入）。考勤排班算出的人件费比手工整月录入更
  可信，且与 `2211` 计提同源对账。
- 防双算：该店该月已有 HR 月结凭证（含红冲后净额为零）时，人件费 =
  HR 净额，手工录入 `pnl_entry` LABOR 整月额一律不计入并在损益页
  回显剔除额；无 HR 月结时人件费 = 手工 LABOR（HR 上线前口径不变）。
  红冲后未重发期间手工额不复活，避免口径跳变——修正须走 §3.3。
- 损益页与 `GET /api/store-pnl` 标注来源（HR月结/手工/无）及
  HR/手工计入/剔除拆分；人件费率 = 人件费/营业额、
  FL 比率 =（食材成本+损耗+人件费）/营业额，随 HR 口径完整；
  预算 LABOR 实际额同口径。

### 4.3 期间与归属

- 损益归属只认 payload `month`（业务月）：凭证记账期间因锁定期
  顺延到下一开放期时，损益仍计入业务月，不串到挂账月；试算平衡/
  明细账按记账期间列示，与损益的业务月口径差异以凭证摘要的
  原业务月标注为准对账。
- 跨月补发（如 1 月补发 12 月月结）同理：`month` 写业务月，
  `occurredAt` 写实际关闭时间，财务按业务月归属、按开放期挂账。

## 5. 时序（文字图）

```
员工考勤/排班/请假 ──▶ HR 月结关闭（一店一月汇总定版，Outbox 同事务）
                              │ LABOR_COST_CLOSED（hr-events）
                              ▼
财务：eventId 幂等登记 ──▶ 业务月+门店二级防重 ──▶ 人件费凭证
      借 人工费用 6101 / 贷 应付职工薪酬 2211（门店+成本中心辅助）
                              │
                              ▼
门店损益：人件费切 HR 口径（手工 LABOR 防双算剔除回显，标注来源）
          人件费率 / FL 比率随之完整
实际发薪 ──▶ 财务借 2211 / 贷 银行存款 1002 核销（人工流程，不发事件）
月结差错 ──▶ HR 修正留痕 ──▶ 财务红冲旧凭证 ──▶ HR 同业务键重发（新 eventId）
校验/主数据失败 ──▶ 财务异常队列保留原文 ──▶ 修复后同 eventId 重试
```

## 6. 已知口径与遗留

- 人件费构成口径（工资/加班/补贴/社保公积金企业承担部分是否含入、
  兼职与外包人数是否计入 `employeeCount`）由 HR 月结规则定义，
  财务只认总额；口径变更须跨月一致并公告，破坏性变更升契约版本。
- 发薪支付、个税与社保代扣代缴不在本契约内：`2211` 核销走财务
  人工凭证/付款流程；如需 HR 发薪事件自动核销，后续按本契约同构
  新增事件类型（如 `PAYROLL_PAID`），不改本事件口径。
- 一店一成本中心是 v1 前提：若将来一店多成本中心拆分人件费，
  须升契约版本并把二级防重键改为业务月+门店+成本中心，双写过渡。
- 财务消费开关 `FINANCE_KAFKA_ENABLED` 默认关，topic 可用
  `FINANCE_HR_TOPIC` 改名（默认 `hr-events`）；无 Kafka 时用模拟
  入口走同一处理链联调（§2.6）。

## 7. 集成可靠性（八系统统一口径）

- 幂等先登记唯一键再处理；Kafka ack-mode manual、max-poll-records 50。
- Outbox 发布批量上限 50、失败指数退避封顶 300s、达 8 次转 DEAD 死信，
  `POST /api/integration/outbox/{id}/replay` 重放。
- 解析失败/校验失败进异常队列保留原文；异常自动重试退避封顶 30 分钟、
  单轮上限 20、达 5 次转 DEAD，人工 retry/close 保留。
- 健康端点 `GET /api/integration/health`：Outbox 积压/死信/最旧待发、
  异常 OPEN/DEAD 计数（有死信为 DEGRADED）。
- 契约测试：生产端原文由 `HrIntegrationContractTest#契约原文落盘` 生成，
  财务 `ContractFeedTest` 原文喂消费链（禁止手搓样本）。
