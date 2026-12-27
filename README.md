# sky-hr 餐饮集团人事考勤排班系统（后端）

Java 17 + Spring Boot 2.7.3 + MyBatis 注解 + Oracle，端口 **8085**。
组织/员工/打卡/排班约束/工时集计/割増工资/月结锁定，与订货/财务事件联动。
设计口径见 [docs/设计说明.md](docs/设计说明.md)，建库脚本 [docs/schema.sql](docs/schema.sql)。

## 快速启动（demo 内存模式，无 Oracle）

```bash
export JAVA_HOME=~/workspace/integration-test/tools/jdk17
~/workspace/integration-test/tools/maven/bin/mvn -o -Dmaven.repo.local=$HOME/.m2/repository package -DskipTests
$JAVA_HOME/bin/java -jar target/sky-hr-1.0-SNAPSHOT.jar --spring.profiles.active=demo
```

演示账号（口令均为 `Hr@123456`，仅本地演示）：

| 账号 | 角色 | 范围 |
|---|---|---|
| `admin` | HR 人事 | 全集团 |
| `manager1` | STORE_MANAGER 店长 | SH001 新宿店 |
| `employee1` | EMPLOYEE 员工 | 本人（高橋美咲） |

种子：3 门店（SH001 新宿/SH002 池袋/SH003 横浜）+ 部门、20 员工混合雇用形态
（正社员/パート/アルバイト，含 1 名 17 岁）、本周排班、上月全月打卡与已月结工资样本、
本月至今打卡、待审批修正/希望休/代班。数据重启重置。

冒烟：

```bash
TOKEN=$(curl -s -X POST localhost:8085/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"Hr@123456"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["data"]["token"])')
curl -s localhost:8085/api/portal/todos -H "Authorization: Bearer $TOKEN"
curl -s localhost:8085/api/org/tree -H "Authorization: Bearer $TOKEN"
```

## Oracle 模式

先执行 `docs/schema.sql`，再注入环境变量启动（密钥缺省拒绝启动）：

```bash
HR_DB_URL=jdbc:oracle:thin:@localhost:1521/FREEPDB1 HR_DB_USERNAME=sky_hr HR_DB_PASSWORD=... \
HR_JWT_SECRET=<长随机串> java -jar target/sky-hr-1.0-SNAPSHOT.jar
```

可选开关（默认全关）：`HR_OIDC_ENABLED=true` + `HR_OIDC_ISSUER_URI`（Keycloak JWKS 验签）；
`HR_KAFKA_ENABLED=true`（Outbox 投递 hr-events + 消费 store-events）。
割増/36協定/覆盖率参数见 `application.yml` 的 `sky.hr.payroll.*` / `sky.hr.shift.*`。

## 测试

```bash
mvn -o -Dmaven.repo.local=$HOME/.m2/repository test
```

纯逻辑（工时分类/排班约束/割増）+ 服务层（内存仓储假 Mapper：隔离/打卡/修正/月结锁定/事件幂等）+ 认证逻辑。

## API 一览（统一响应 {code,msg,data}，字段 camelCase）

- `POST /api/auth/login` `{username,password}` → `{token,user:{id,username,name,role,storeCode,employeeId}}`
- `GET /api/org/tree` → `[{code,name,type,children}]`
- `GET /api/employees?storeCode=&keyword=&page=&size=` → `{total,records:[...]}`；`POST/PUT /api/employees[/{id}]`（人事）
- `GET /api/attendance/today?employeeId=`；`POST /api/attendance/punch` `{employeeId,type}`
- `GET /api/attendance/monthly?storeCode=&month=yyyy-MM`
- `POST/GET /api/attendance/corrections`，`POST /api/attendance/corrections/{id}/approve|reject`
- `POST /api/attendance/close` `{month}` 月结锁定+发成本事件；`POST /api/attendance/unlock-request` / `unlock-approve`
- `GET /api/shifts?storeCode=&weekStart=`；`POST/PUT/DELETE /api/shifts[/{id}]`
- `POST /api/shifts/validate` `{storeCode,weekStart}` → `{violations,coverage}`；`POST /api/shifts/publish`
- `POST/GET /api/shifts/dayoff-requests`；`POST/GET /api/shifts/swap-requests`
- `GET /api/payroll?storeCode=&month=`；`POST /api/payroll/calculate` `{month}`；
  `GET /api/payroll/{employeeId}/payslip?month=`；`GET /api/payroll/export?month=`（text/csv）
- `GET /api/portal/todos` → `{total,items:[{type,title,count,link}]}`
- `POST /api/integration/simulate` `{topic,eventType,payload}`；`GET /api/integration/outbox|exceptions`；
  `POST /api/integration/exceptions/{id}/retry`
