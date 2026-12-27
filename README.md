# 东软颐养中心后台管理系统（NeusoftElderlyCareCenter）

> ## ⚠️ V2 优化交接摘要（2026-12-27，优先阅读）
>
> 已按 [`docs/优化方案.md`](docs/优化方案.md) 完成面向真实护理中心的五阶段优化（Phase 0–4 完成，Phase 5 可选扩展未做），**未部署线上、未提交/推送 Git**。详细变更、偏差与验证记录见 [`docs/五阶段实施记录.md`](docs/五阶段实施记录.md)；**下文旧章节中与 V2 规则冲突之处，以本节与实施记录为准**。
>
> - **迁移**：启动时 `SchemaUpgrade` → `DataInitializer` → 新增 `DataUpgradeV2`（建/改表、回填 `stay` 与床位占用、权益快照、迁移资金流水、药品批次、初始化权限与菜单、明文密码升级 BCrypt），全部幂等；上线前请先备份数据库。`yyzx.sql` 未改动。
> - **住户生命周期**：新增入住周期 `stay`（`RESERVED/IN_RESIDENCE/OUT/HOSPITAL/DISCHARGED/DEAD/CANCELLED`）；退住结算后档案保留、当前床位清空，不再出现在在住列表/统计/预警/出账中；`GET /api/admin/customers?scope=active|all|discharged`；删除客户=档案归档（须先退住）；入住校验 18 位身份证校验位及生日/性别一致性。
> - **床位**：`BedStateService` 为唯一状态写入口，`bed.current_stay_id` 唯一占用；统一校验性别政策、房间停用、维修/清洁/消毒/停用/报废、预约/保留锁定；释放必须匹配当前入住周期；未来日期入住走预约（锁床不占床），保留床位真实锁床并参与出账，到期由 `StayLifecycleScheduler`（00:05 及启动后每 10 分钟补跑）处理。
> - **生效日**：外出/退住审批只写审批与 `effective_date`，到达生效日才迁移状态（当天生效则立即执行）；回院登记仅限已批已生效未回院申请。
> - **财务**：`finance_transaction` 为唯一资金流水；押金（收取/抵扣/退还）单独记账；`POST /api/finance/billing/run` 月度自动出账（幂等）；退住自动生成结算单 `checkout_settlement` 并抵扣押金、退还余额、留存欠费；退款=财务申请 → 院长审批（仅改状态）→ 财务 `POST /api/finance/refunds/{id}/execute` 生成退款流水（不重新产生应收）；收款可作废（反向流水）；家属在线支付/续费走 `PaymentGateway`（当前 Mock）。
> - **照护**：权益含名称/单价/周期/次数快照；执行校验在住状态/有效期/剩余次数/频次；作废/退回返还次数并留痕；等级变更不再删除已购权益；管理端/护士加项与续费自动出“待收款”账单；护理任务可关联权益并在完成时生成记录。
> - **药事**：新增“药事与给药”菜单与合并页（护士、药师）：医嘱 → 药师审核（自动生成 7 天给药单）→ 护士执行（时间窗、过敏提示、特殊药品双人复核真实账号、批次 FEFO 未过期校验、库存流水、漏服标记）；药品库存不再由档案编辑直改。
> - **权限与账号**：新增 `permission/role_permission` + `@RequirePerm`，`/api/ops/**` 写接口全部动作级鉴权（角色 1 仅主数据/权限配置，角色 11 质控仅感控验收类写权限，特批审批仅角色 5）；审批/验收人≠申请人/执行人；密码 BCrypt、本人改密（顶栏“修改密码”，首次登录/重置后强制）、管理员重置临时密码、5 次失败锁定 15 分钟、登录/登出审计；`PUT /api/ops/stays/{id}`、离线补录、备份手工记录已下线/冻结（返回 410）。
> - **测试**：`src/test` 下 6 个单元测试（`mvn test`）；接口流程与全角色 62 个 GET 冒烟在本地真实 MySQL 验证通过（见实施记录第 6 节）。前端新增/改动后需 `npm run build` 再 `mvn package`（本次已构建，静态产物在 `src/main/resources/static`）。

> 原始更新时间：2026-12-26（已完成基础需求、角色/业务三阶段扩展、运营优化四阶段 P0–P3、线上部署与 GitHub 同步）

## 交接摘要（下一个会话先看这里）

| 项目 | 当前状态 |
| --- | --- |
| 线上地址 | <https://care.audience.ink/> |
| 服务自检 | <https://care.audience.ink/api/ping> |
| GitHub 仓库 | <https://github.com/Audience333/NeusoftElderlyCareCenter>（`main` 分支，公开） |
| 技术栈 | Spring Boot 3.5.16 + MyBatis-Plus 3.5.19 + MySQL 8 + JWT + Vue 3 + Element Plus + Vuex + Vite |
| 本地开发目录 | `E:\NeusoftElderlyCareCenter` |
| 线上部署 | 阿里云 ECS（Ubuntu 24.04）+ Caddy（自动 HTTPS）+ systemd `elderly-care.service` + MySQL 8（库名 `yyzx`） |
| 前端形态 | 管理端为 Vue SPA；家属端/长者端为同一 SPA 内的 H5 响应式页面（`/#/family/home`），不依赖微信开发者工具或 AppID |
| 默认管理员 | `admin / admin`（另有 `admin1`、`admin2`，密码与账号相同；**上线后建议修改默认密码**） |
| 数据库初始化 | `SchemaUpgrade` 启动时幂等扩表、补角色/菜单/演示数据；`yyzx.sql` 保持原始脚本，不手工改表 |
| 部署配置 | 仓库 `deploy/` 目录（`README.md`、`elderly-care.service`、`Caddyfile.care.audience.ink`） |
| 敏感信息 | 线上数据库密码、JWT 密钥只存在服务器 `/srv/elderly-care/.env`（权限 600）；SSH 私钥不进入仓库 |

---

## 一、项目概览

根据《东软颐养中心-需求规格说明书》完成的颐养中心后台管理系统，覆盖老人从入住评估、入住登记、床位分配、护理计划与执行、日常照护、外出/就医/退住、费用合同、家属沟通、感染控制、物资设备、应急管理到审计与经营分析的完整业务闭环。

- **后端**：Spring Boot 3.5、MyBatis-Plus、JdbcTemplate（扩展模块）、MySQL、自实现 HS256 JWT、参数校验、统一响应与异常处理、操作日志拦截器
- **前端**：Vue 3、Vue Router（Hash 模式）、Vuex（登录状态持久化）、Element Plus、Axios、Vite
- **前端静态产物**：已构建到 `src/main/resources/static`，由 Spring Boot 直接托管；`frontend/` 保留完整源码

---

## 二、已完成功能

### 2.1 系统管理员（角色 1）

| 模块 | 已实现功能 |
| --- | --- |
| 登录 | 登录编码 + 密码登录，JWT 鉴权，按角色返回数据库菜单树；内置 `admin`、`admin1`、`admin2` |
| 入住登记 | 默认查询自理老人，按姓名模糊/老人类型（自理/护理）查询；新增入住（出生日期自动算年龄、楼栋固定 606、房间按楼层分组、床位随房间联动空闲床位、合同到期不得早于入住）；编辑客户（合同到期时间变更同步当前床位使用结束时间）；删除客户（逻辑删除、释放床位进入待清洁、隐藏当前床位详情） |
| 退住登记 | 按客户姓名模糊查询退住申请；审批通过/不通过并记录审批人、审批时间；正常退住/死亡退住通过后更新居住状态并释放床位（进入待清洁/待终末消毒），保留床位不变；向家属发送通知 |
| 外出登记 | 按客户姓名模糊查询外出申请；审批通过/不通过并记录审批信息；通过后床位置“外出”并同步居住状态；展示实际回院时间 |
| 床位示意图 | 统计总床位、可用空闲、有人、外出、待清洁/消毒、维修/停用；按楼层展示房间类型、床位类型、住客姓名及维修/消毒等服务状态 |
| 床位管理 | 按客户姓名、入住日期、使用状态（正在使用/使用历史/全部）查询床位使用详情；仅修改结束时间；床位调换（只允许空闲可用床、当天办理、旧记录失效、新记录从当天开始、旧床进入待清洁、客户信息同步） |
| 护理级别 | 默认查询启用状态，支持状态筛选；添加级别；仅修改状态；配置护理项目（已配置移除、启用未配置项批量添加） |
| 护理项目 | 默认查询启用状态，按状态/名称模糊查询；添加、修改、逻辑删除；停用或删除自动从级别配置剔除，不影响客户已有项目 |
| 客户护理设置 | 查询客户；无级别客户可设置级别；选择级别后展示级别内全部项目并批量添加购买数量（默认 1）、购买日期（当天）、到期日期（默认 3 个月后）；移除级别时级联移除该级别下客户护理项目 |
| 护理记录 | 按客户查询护理记录；逻辑移除 |
| 设置服务对象 | 按管家姓名模糊查询健康管家；查看/添加/移除管家服务客户；仅无管家客户可添加；移除不影响护理记录 |
| 服务关注 | 查看客户已购护理项目及状态（到期/未到期、欠费/数量正常）；续费（总数量 = 原有 + 新增、更新到期时间）；移除项目；购买项目（仅未拥有启用项目，数量默认 1、到期默认当天） |
| 基础数据维护 | 查询用户、角色；新增/编辑/删除用户、分配角色；新增员工密码留空默认手机号后 6 位；删除健康管家自动释放服务客户 |
| 运营中心 | 管理员可进入 `/ops/center` 使用四阶段运营优化全部模块（详见 2.6） |

### 2.2 健康管家 / 护工（角色 2）

| 模块 | 已实现功能 |
| --- | --- |
| 登录 | 登录编码 + 密码登录，仅访问健康管家接口与菜单 |
| 日常护理 | 查询自己服务客户（姓名模糊）；查看客户护理项目及状态；对项目进行护理（护理时间、数量、内容），生成护理记录并同步扣减剩余数量 |
| 服务对象护理记录 | 查询自己服务客户，查看客户护理记录并逻辑移除 |
| 外出申请 | 为自己服务客户提交外出申请（外出事由、外出/预计回院时间、陪同人信息、外出类型，审批状态默认已提交）；查询申请列表；回院后登记实际回院时间，恢复床位“有人”并通知家属 |
| 退住申请 | 为自己服务客户提交退住申请（退住类型、原因、时间，审批状态默认已提交）；查询申请列表 |

### 2.3 第一阶段扩展角色

| 角色 | 已实现功能 |
| --- | --- |
| 家属/监护人（角色 3） | 独立 H5 移动端 `/#/family/home`：查看老人概况、护理项目/记录、外出退住动态、合同到期提醒、账单与支付记录、通知提醒；在线支付账单；在线续费（自动生成已支付账单）；提交探视/外出/退住意向；投诉/建议/评价；查看申请与服务单进度 |
| 护士/护士长（角色 4） | 工作台 `/nurse/workbench`；按账号数据范围（`scope_type=ALL/FLOOR` + `scope_value`）查看负责楼层客户；调整护理计划（添加/移除护理项目）；审核护理记录（通过/退回 + 意见）；上报/处置异常事件；合同到期、异常护理项目、待跟进事件提醒 |
| 院长/运营主管（角色 5） | 运营看板（床位使用率、客户、月度入住/退住/外出/护理记录/收费、应收、逾期账单、欠费项目、趋势、护理级别分布、待办）；异常事件审核/关闭；退费申请审批（通过后自动冲减账单已付金额与状态） |
| 前台/客服（角色 6） | 工作台 `/reception/workbench`；客户基本资料查询（身份证脱敏）；探视登记与状态流转（受探视限制拦截）；服务工单（呼叫/投诉/建议/评价/工单）新建与处理；家属申请意向处理；活动排期与报名/签到管理 |

### 2.4 第二阶段扩展角色

| 角色 | 已实现功能 |
| --- | --- |
| 营养师/膳食管理员（角色 7） | 饮食偏好与忌口查看/新增/编辑（复用 `customerpreference`）；菜品库增删改查（复用 `food`）；膳食日历按星期/餐次/口味编排与移除（复用 `meal`） |
| 财务/收费员（角色 8） | 财务汇总（账单数、待收、本月实收、退款、按费用类型统计）；账单筛选/新建/批量生成/取消；部分或全额收款、自动生成发票号、收款记录；退款申请提交；退款记录查询 |
| 入住评估师/销售顾问（角色 9） | 意向客户跟进 CRUD（来源、意向等级、状态、下次跟进、备注）；入住评估 CRUD（自理/认知/行动/风险评分、推荐护理级别，自动把线索状态更新为“已评估”）；空余床位、合同到期与待跟进提醒 |

### 2.5 第三阶段扩展角色

| 角色 | 已实现功能 |
| --- | --- |
| 药房/用药管理员（角色 10） | 药品库存/效期 CRUD 与库存不足/近效期/已过期预警；查看客户过敏/注意事项；按医嘱制定用药计划、停用计划；发药执行自动扣减库存；特殊药品强制填写复核人（双人复核）；用药记录查询 |
| 质量/审计/感控员（角色 11） | 只读查看操作日志（非 GET 业务操作自动记录）、护理记录抽查（含审核信息/隐藏状态）、审批记录（退住/外出/退费）、异常事件；导出操作日志/护理记录 CSV 审计报表（带 BOM） |
| 志愿者/活动人员（角色 12） | 查看活动排期；为老人报名活动、活动签到并记录服务时长；查看个人累计服务时长与明细；账号带 `expire_time` 有效期，过期禁止登录 |
| 老人本人（角色 13） | H5 长者自助端 `/#/family/home`：仅查看本人信息、一键呼叫护工、评价/服务单；后端限制长者账号不可续费、提交申请或支付账单 |

### 2.6 运营优化四阶段（P0–P3，运营中心 `/ops/center`）

“运营中心”对角色 1/4/5/6/8/11/14 开放；后勤/维修员仅展示床位运维与设备/应急模块。

| 阶段 | 已实现功能 |
| --- | --- |
| **P0 安全底座** | 床位双状态模型：使用状态（空闲/有人/外出）+ 服务状态（NORMAL/CLEANING/DISINFECTING/FAULT_PENDING/MAINTENANCE/DISABLED/SCRAPPED），可用床位统一判定“空闲 + 服务正常 + 已启用”；故障报修→受理→维修完成→验收→清洁消毒→恢复可用/报废闭环；在用床故障自动标记 `FAULT_PENDING`、生成护理异常事件、通知家属、应急调换到可用床；退住/删除客户/床位调换后旧床进入待清洁/待终末消毒，不直接可分配；调换与入住/空床查询统一排除不可用床 |
| **P1 精细化运营** | 房间能力档案（房间类型/容量/隔离能力/负压/性别政策/照护分区/价格档位/状态）；床位类型字典（标准/电动/防压疮/加宽承重/隔离床）；隔离评估（空气传播→负压隔离单人房；飞沫/接触/保护性/耐药菌/发热→单人房），不满足时阻止并支持院长审批特批；隔离解除/退住触发终末消毒；居住状态与居住类型（试住/短租/喘息/临时等）；保留床位/短住/喘息/预约登记与释放；评估复评（入院/定期/返院/变更，风险等级、下次复评日期，可同步调整护理级别）；风险标签；护理计划；护理任务（负责人、截止时间、逾期标记、完成/取消）；交接班；员工排班；合同台账/续签（同步客户合同到期日）；房型价目规则与按天费用试算；家属联系人绑定/授权接送/紧急联系人/优先级；知情同意书（待签署/已签署/作废）；探视限制（生效期间前台创建探视被拦截）；通知记录；服务工单满意度回访 |
| **P2 应急与协同** | 设备资产与借出/归还/逾期标记；个人物品登记/归还/处置；个人自带药登记/退回/销毁/过期标记；应急预案库；演练与整改记录；应急物资库存不足/临期/过期预警；应急事件上报与结束；离线应急登记与恢复后同步补录；数据备份记录与恢复演练记录 |
| **P3 智能运营** | 统一预警中心 `/api/ops/alerts`：故障超时/待验收、清洁消毒超时/不合格、近 90 天重复故障预防性维护建议、隔离到期、合同到期（30 天）、逾期账单、外出超期、保留床位到期、护理任务逾期、复评到期、设备借用逾期、应急物资不足/临期/过期、服务工单超时、特批/退费待审批、知情同意待签署；运营分析 `/api/ops/analytics`：床位状态汇总、故障未闭环/平均维修时长/验收合格率/重复故障床、清洁待办与平均周转、隔离房与隔离人数、任务逾期/完成、应收/逾期账单/待审批退款、满意度/工单、设备借还/物资、应急计划演练事件/离线待同步/恢复演练、平均住养天数/本月入住退住、预警数；预警中心页面 `/ops/center` → 预警分析 |

### 2.7 公共能力

- JWT 登录鉴权、账号启用状态与 `expire_time` 校验
- 角色接口前缀隔离（见“接口约定”）
- 非 GET 业务操作自动写入 `operation_log`（操作日志/审计）
- 关键业务动作向家属端写入 `notification_record`（床位调整、隔离安排/解除、退住办理、回院等）
- 数据范围：护士按楼层（`user.scope_type/scope_value`）、家属按 `family_customer` 绑定、健康管家按 `customer.user_id`
- 统一异常处理、参数校验、敏感字段脱敏（前台身份证、家属端不展示诊断）
- `SchemaUpgrade` 自动幂等升级数据库结构、角色、菜单与演示数据

---

## 三、目录结构

```
NeusoftElderlyCareCenter
├── pom.xml
├── yyzx.sql                                  # 原始数据库脚本（库名 yyzx），保持不动
├── README.md                                 # 本交接文档
├── deploy/
│   ├── README.md                             # 线上部署结构与更新流程
│   ├── elderly-care.service                  # systemd 服务模板
│   └── Caddyfile.care.audience.ink           # Caddy 站点配置片段
├── src/main/java/com/neusoft/elderlycare
│   ├── ElderlyCareApplication.java
│   ├── common/                               # Result、BusinessException、GlobalExceptionHandler、RowUtil
│   ├── config/                               # AuthInterceptor、WebConfig(CORS)、DataInitializer、SchemaUpgrade
│   ├── controller/                           # Auth/Customer/Bed/Nurse/User/HealthWorker/Family/NurseWork/Director/Reception/Diet/Finance/Assessor/Pharmacist/Audit/Volunteer/Ops/Health
│   ├── dto/                                  # 请求 DTO
│   ├── entity/                               # MyBatis-Plus 实体（含 @TableField(exist=false) 展示字段）
│   ├── mapper/                               # MyBatis-Plus BaseMapper
│   ├── service/
│   │   ├── AuthService / CustomerService / BedService / BedOpsService / NurseService
│   │   ├── HealthService / UserService / FamilyService / NurseWorkService / DirectorService
│   │   ├── ReceptionService / ActivityService / DietService / FinanceService / AssessorService
│   │   ├── PharmacistService / AuditService / OperationLogService
│   │   └── OpsBedService / OpsCareService / OpsSupportService / OpsInsightService
│   └── util/                                 # JwtUtil、UserContext
├── src/main/resources
│   ├── application.yml                       # 本地默认端口 8080、root/123456（线上由环境变量覆盖）
│   └── static/                               # 前端构建产物（Vite 生成，提交到仓库）
└── frontend                                  # Vue 3 + Element Plus 源码
    ├── package.json / package-lock.json / vite.config.js
    ├── public/favicon.ico
    └── src
        ├── api/request.js                    # Axios、Token、统一错误提示
        ├── store/index.js                    # Vuex 登录态持久化
        ├── router/index.js                   # 路由、角色守卫、defaultPath(roleId)
        ├── layout/MainLayout.vue             # 管理端布局、动态菜单
        ├── utils/format.js
        └── views
            ├── Login.vue / BedMap.vue / BedManage.vue / CheckIn.vue / CheckOut.vue / OutRecords.vue
            ├── NurseLevel.vue / NurseItem.vue / NurseSetting.vue / NurseRecords.vue / ServiceSetting.vue / ServiceCare.vue / UserList.vue
            ├── DailyNurse.vue / WorkerRecords.vue
            ├── admin/AdminCheckOut.vue、AdminOutRecords.vue
            ├── worker/WorkerBackdown.vue、WorkerOutward.vue
            ├── family/FamilyPortal.vue       # 家属/老人 H5 端
            ├── NurseWorkbench.vue / DirectorDashboard.vue / ReceptionWorkbench.vue
            ├── DietManage.vue / FinanceBills.vue / AssessorWorkbench.vue
            ├── PharmacistWorkbench.vue / AuditWorkbench.vue / VolunteerActivities.vue
            ├── OpsCenter.vue                 # 运营中心主容器（按角色显示模块）
            └── ops/OpsAlerts.vue、OpsBed.vue、OpsCare.vue、OpsResident.vue、OpsSupport.vue
```

---

## 四、环境版本

| 组件 | 本地开发 | 线上服务器 |
| --- | --- | --- |
| JDK | Temurin 17 | OpenJDK 17 JRE Headless |
| Maven | 3.9.16（`E:\Maven\apache-maven-3.9.16-bin\apache-maven-3.9.16`，用户配置 `C:\Users\Audience\.m2\settings.xml`） | 不上传 Maven，仅运行 jar |
| Spring Boot | 3.5.16 | 同左 |
| MyBatis-Plus | 3.5.19 | 同左 |
| MySQL | 本机 8.x，`yyzx` | MySQL 8.0，库 `yyzx`，仅本机账号 `yyzx_user` |
| Node.js | 24.x | 不需要（静态文件随 jar 打包） |
| 反向代理 | 无（Vite 代理 `/api` → 8080） | Caddy（自动 HTTPS / Let's Encrypt） |
| 进程管理 | `mvn spring-boot:run` 或 `java -jar` | systemd `elderly-care.service`，`-Xms256m -Xmx512m`，监听 `127.0.0.1:18088` |
| 服务器 | — | 阿里云 ECS Ubuntu 24.04，1.6GB 内存（已配置 1GB Swap），40GB 磁盘 |

---

## 五、本地运行与构建

### 1. 数据库

1. 在本地 MySQL 执行 `yyzx.sql`（创建 `yyzx` 库与初始数据）。
2. 确认 `src/main/resources/application.yml` 数据源（默认 `root / 123456`），或启动时用环境变量覆盖。

### 2. 启动后端

```bash
cd E:\NeusoftElderlyCareCenter
mvn spring-boot:run
# 或
mvn -DskipTests package
java -jar target\elderly-care-center-1.0.0.jar
```

- 系统页面：<http://localhost:8080/>
- 服务自检：<http://localhost:8080/api/ping>
- 首次启动或数据库为空时，`SchemaUpgrade` 会初始化扩展表和演示数据（约十几到二十几秒），等待日志出现“数据库扩展结构与初始数据（第一至第四阶段）检查完成”后再登录。

### 3. 修改前端

```bash
cd frontend
npm install
npm run dev      # http://localhost:5173，/api 代理到 8080
npm run build    # 输出到 ../src/main/resources/static
```

> **重要**：修改前端后必须先 `npm run build`，再执行 `mvn -DskipTests package`，否则 jar 内仍是旧静态资源。修改后端后可直接 `mvn -DskipTests package`。

---

## 六、线上部署

- 线上地址：<https://care.audience.ink/>（DNS A 记录已指向阿里云 ECS，Caddy 自动签发/续期 HTTPS 证书）
- 后端 systemd：`elderly-care.service`，程序 `/srv/elderly-care/app.jar`，运行用户 `elderly`
- 线上环境变量：`/srv/elderly-care/.env`（`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`、`SERVER_ADDRESS=127.0.0.1`、`SERVER_PORT=18088`、`APP_JWT_SECRET`，权限 600，仅服务器维护）
- 数据库：`yyzx`，专用账号 `yyzx_user`（仅本机访问）；初始化由首次部署完成，数据目录在 MySQL 默认位置
- Caddy：`/etc/caddy/Caddyfile` 追加 `care.audience.ink` 站点，修改前自动备份为 `Caddyfile.bak.*`；原有 `audience.ink`、`admin.audience.ink`、`comment.audience.ink` 不受影响
- 部署/更新步骤、systemd 模板、Caddy 片段见 [`deploy/README.md`](deploy/README.md)
- 仓库不保存任何生产密钥或 SSH 私钥；`deploy/README.md` 中使用占位符 `<SSH私钥路径>`、`<服务器IP>`

---

## 七、初始账号（演示/本地/线上初始化通用）

| 角色 | 角色 ID | 账号 | 密码 | 说明 |
| --- | --- | --- | --- | --- |
| 系统管理员 | 1 | `admin` / `admin1` / `admin2` | 与账号相同 | `admin1/admin2` 启动时自动补充 |
| 健康管家 | 2 | `wuwei`、`chenxiaoming`、`zhangxing`、`wangnianhua`、`wuyou` | 与账号相同 | 原 SQL 数据 |
| 家属/监护人 | 3 | `family_liu`（刘茂元）、`family_sun`（孙瑞英） | `123456` | H5 家属端 |
| 护士/护士长 | 4 | `nurse_li` | `123456` | 数据范围：一楼 |
| 院长/运营主管 | 5 | `director` | `123456` | 看板 + 审批 |
| 前台/客服 | 6 | `reception` | `123456` | 前台工作台 |
| 营养师/膳食管理员 | 7 | `dietitian` | `123456` | 膳食管理 |
| 财务/收费员 | 8 | `finance` | `123456` | 财务管理 |
| 入住评估师/销售顾问 | 9 | `assessor` | `123456` | 评估工作台 |
| 药房/用药管理员 | 10 | `pharmacist` | `123456` | 药房工作台 |
| 质量/审计/感控员 | 11 | `auditor` | `123456` | 只读监督 + CSV 导出 |
| 志愿者/活动人员 | 12 | `volunteer` | `123456` | 临时有效期账号（6 个月） |
| 老人本人 | 13 | `elder_sun`（孙瑞英） | `123456` | 自助端仅查看/呼叫/评价 |
| 后勤/维修员 | 14 | `maintenance` | `123456` | 运营中心床位运维、设备/应急 |

> 员工不能自行注册；健康管家/家属等账号由管理员在“用户管理/基础数据维护”维护。**线上为演示环境默认密码，建议正式使用前修改。**

---

## 八、接口约定

- 除 `POST /api/auth/login`、`GET /api/ping` 外，所有 `/api/**` 需请求头 `Authorization: Bearer <token>`
- 统一响应：`{ "code": 200, "msg": "操作成功", "data": {} }`；业务错误使用 HTTP 400/401/403/404 并返回对应 `{code,msg}`
- 角色路径前缀：

| 前缀 | 允许角色 |
| --- | --- |
| `/api/admin/**` | 1 系统管理员 |
| `/api/health/**` | 2 健康管家 |
| `/api/family/**` | 3 家属/监护人、13 老人本人 |
| `/api/nurse/**` | 4 护士/护士长 |
| `/api/director/**` | 5 院长/运营主管 |
| `/api/reception/**` | 6 前台/客服 |
| `/api/diet/**` | 7 营养师/膳食管理员 |
| `/api/finance/**` | 8 财务/收费员 |
| `/api/assessor/**` | 9 入住评估师/销售顾问 |
| `/api/pharmacist/**` | 10 药房/用药管理员 |
| `/api/audit/**` | 11 质量/审计/感控员（GET 为主） |
| `/api/volunteer/**` | 12 志愿者/活动人员 |
| `/api/ops/**` | 1、4、5、6、8、11、14 |
| `/api/auth/me`、`/api/auth/logout`、`/api/ping` | 任意/公开 |

- 主要接口分组：
  - 基础：`/api/auth`、`/api/admin/**`、`/api/health/**`
  - 三阶段角色：`/api/family/**`、`/api/nurse/**`、`/api/director/**`、`/api/reception/**`、`/api/diet/**`、`/api/finance/**`、`/api/assessor/**`、`/api/pharmacist/**`、`/api/audit/**`、`/api/volunteer/**`
  - 四阶段运营中心 `/api/ops/**`：床位类型/房间/床位档案、故障报修/受理/维修/验收/报废/应急调换、清洁消毒/验收、隔离评估/解除、特批申请/审批、居住状态、保留床位、评估、风险标签、护理计划、护理任务、交接班、排班/员工选项、价目/试算、合同/续签、家属联系人/授权、知情同意、探视限制、通知、工单回访、设备/借还、个人物品/自带药、应急预案/演练/物资/事件、离线登记/同步、备份/恢复演练、`/alerts`、`/analytics`

---

## 九、关键业务规则与实现说明

1. **逻辑删除**：客户/床位详情/退住/外出/护理记录/用户用 `is_deleted=1` 隐藏；护理级别、护理项目、客户护理项目用 `is_deleted is null or 0` 表示有效，删除置 `1`。
2. **数据表拼写兼容**：`customernurseitem.custormer_id` 历史拼写，由 `CustomerNurseItem.customerId` 上的 `@TableField("custormer_id")` 映射，不要直接改列名。
3. **年龄**：后端根据 `birthday` 与当天日期实时计算，前端选择日期即时显示。
4. **床位可用性与清洁拦截（重要）**：
   - 床位可用 = `bed_status=1` 且 `service_status='NORMAL'` 且 `is_active=1`。
   - 退住审批通过（正常/死亡）、删除客户、普通床位调换后，旧床进入 `CLEANING`（曾隔离客户退住/删除进入 `DISINFECTING` 终末消毒），并生成 `bed_cleaning_record` 待执行记录；必须在“运营中心 → 床位运维 → 清洁与终末消毒”完成（待执行→待验收→合格）后，床位才恢复 `NORMAL` 可用。
   - 故障维修验收合格后也会进入待清洁流程，不能跳过清洁直接分配。
   - 空闲床报修立即进入 `MAINTENANCE`；在用床报修进入 `FAULT_PENDING` 并生成护理异常事件与家属通知；应急调换后旧床保留故障状态，维修验收后进入清洁。
5. **外出/回院**：管理员审核通过外出后床位 `bed_status=3`（外出），客户 `stay_status` 根据 `out_type` 更新为 `OUT/HOSPITAL`；健康管家登记实际回院后床位恢复 `2`，`stay_status` 恢复 `IN_RESIDENCE`。
6. **隔离规则**：`AIRBORNE` 需要负压且容量 1 的房间（种子房间 1018 为负压隔离房）；`DROPLET/CONTACT/PROTECTIVE/MDRO/FEVER` 需要容量 1 的单人房（种子 1016、2016 为隔离单间）；房间能力不满足时接口返回 400，需先调床或提交 `ISOLATION` 特批并由院长审批通过后放行。
7. **家属端/长者端**：同一 SPA 内 H5 页面 `/#/family/home`，角色 3 可办理支付/续费/意向/投诉，角色 13 被后端限制只能查看、呼叫（生成紧急服务工单）和评价；均只能访问 `family_customer` 绑定的老人。
8. **账单/退款**：账单状态未支付/部分支付/已支付/已退款/已取消；退款申请由财务提交、院长审批通过后冲减 `paid_amount` 并更新状态；家属在线支付/续费自动写入已支付账单与支付记录（模拟在线支付，未接真实支付渠道）。
9. **服务工单回访**：`service_ticket` 扩展 `satisfaction/follow_up_*`，运营中心可对投诉/工单回访；运营预警对超 24 小时未处理或紧急工单提醒。
10. **操作日志**：`AuthInterceptor.afterCompletion` 对所有非 GET/OPTIONS 业务请求写入 `operation_log`（登录接口在拦截器之外，不记录登录）。
11. **SchemaUpgrade 顺序**：启动时先 `createTables()` 再 `upgradeColumns()` 再 `seedRolesAndAccounts()/seedDemoData()`；所有操作幂等，兼容旧库升级。若新增表/字段/角色/菜单，请继续在 `SchemaUpgrade` 中以幂等方式追加，并同步更新 README。
12. **前端静态资源**：构建产物已纳入 Git（`src/main/resources/static`）；`frontend/node_modules`、`target`、`.idea`、`.env`、`*.pem` 已忽略。
13. **菜单说明**：数据库原始 `menu` 中额外存在“膳食管理/膳食日历”（原脚本历史数据）不在初始需求文本中，前端管理端侧边栏未展示这些旧路径；营养师角色使用 `/diet/manage` 独立页面。
14. **数据范围**：`user.scope_type/scope_value` 目前用于护士角色楼层范围；其他角色一般为 `ALL` 或按绑定关系（家属/老人）过滤。健康管家服务关系仍由 `customer.user_id` 维护。
15. **测试脚本**：开发期间的接口与无头浏览器测试为临时脚本，未纳入仓库；后续可补充正式自动化测试。

---

## 十、已完成验证记录

- **后端接口**：分三批脚本验证全部通过
  - 基础+三阶段：登录/权限隔离、入住/修改/删除、床位调换、退住/外出审批与联动、护理级别/项目/客户护理配置、服务关注续费/购买/移除、健康管家日常护理扣减、家属端查看/支付/续费/意向/呼叫、护士工作台与楼层范围/记录审核/异常事件、院长看板/审批、前台客户脱敏/探视/工单/活动、膳食偏好/菜品/日历、财务账单/收款/退款与院长审批、评估/线索/提醒、药房库存/计划/发药/特殊药品双人复核、审计日志/导出、志愿报名/签到/时长、老人端限制等
  - 四阶段运营优化（P0–P3）：床位档案/房间能力、免费床故障维修→清洁→恢复、报废、在用床故障→应急调换→维修→清洁、隔离校验（单间/负压/特批）、退住/调换后待清洁拦截、评估复评/风险标签/护理计划/任务逾期/交接班/排班、合同续签/价目试算、家属授权/知情同意/探视限制拦截/工单回访、设备借还/个人物品/自带药/应急预案演练物资/应急事件/离线补录/备份恢复、预警与运营分析等
- **前端页面**：使用无头 Chromium 对全部角色页面、运营中心 5 个模块（预警分析、床位运维、照护闭环、居住/合同/家属、设备/物资/应急）及主要弹窗完成冒烟与流程测试，无控制台错误、无失败请求
- **线上验证**：`https://care.audience.ink/` 首页 200、静态资源 200、`/api/ping` 正常、admin 登录 200、`/api/ops/analytics` 200；`elderly-care.service`、`mysql`、`caddy` 均 active；原 `audience.ink` 仍 200

---

## 十一、下一个会话继续工作指引

### 快速接手

1. 先读本 README 的“交接摘要”“关键业务规则”“下一步建议”。
2. 本地改动前先 `git pull`；线上部署目录与配置见 `deploy/README.md`；服务器密钥不在仓库中（本地 SSH 私钥需从原位置获取，勿提交）。
3. 改动后标准发布顺序：

```bash
# 前端有改动时
cd frontend && npm run build
# 后端/前端构建，生成 jar
cd .. && mvn -DskipTests package
# 提交 GitHub
git add -A && git commit -m "..." && git push
# 上传并重启线上（使用本地 SSH 私钥与服务器 IP）
scp -i <SSH私钥路径> target\elderly-care-center-1.0.0.jar root@<服务器IP>:/tmp/elderly-care-center.jar
ssh -i <SSH私钥路径> root@<服务器IP> "cp /tmp/elderly-care-center.jar /srv/elderly-care/app.jar && chown elderly:elderly /srv/elderly-care/app.jar && systemctl restart elderly-care"
```

4. 发布后验证：`https://care.audience.ink/`、`/api/ping`、管理员登录；查看 `journalctl -u elderly-care -n 50 --no-pager` 是否有 `SchemaUpgrade ... 检查完成` 及无异常。

### 建议的后续优化（尚未做）

1. **安全**：修改线上默认管理员/演示账号密码；生产环境关闭或限制演示账号；将 `application.yml` 中本地默认密码改为纯环境变量占位。
2. **数据库备份**：当前 `backup_record` 仅记录备份/恢复演练元数据，尚未真正自动 `mysqldump` 定时备份与异地保存，建议增加 cron 备份脚本与恢复验证。
3. **支付渠道**：家属端支付/续费为模拟在线支付，可接入微信/支付宝并增加支付回调、对账、发票下载。
4. **微信小程序（可选）**：当前家属/老人端为 H5，可直接复用 `/api/family/**`；若要做原生小程序需引入 AppID 与微信开发者工具并处理登录态。
5. **文件上传**：头像、故障照片、合同/知情同意附件目前主要是路径/文本字段，可增加对象存储上传与预览。
6. **消息通知**：当前通知仅写入 `notification_record` 并在家属端展示，可扩展短信/微信模板消息/站内未读红点。
7. **自动化测试与 CI**：将接口回归与前端冒烟脚本正式纳入仓库并配置 GitHub Actions；可补充 Flyway/Liquibase 取代/辅助手工幂等 `SchemaUpgrade`。
8. **功能细节**：合同/账单 Excel/PDF 导出、护理任务模板自动生成、隔离房占用与终末消毒看板增强、物联网设备接入（离床/呼叫器/电动床状态）、预警预测模型等。
9. **代码维护**：`OpsCenter` 相关页面与 Service 较集中，如继续扩展可按子域拆分组件；`BedService` 中存在用于读取床位类型名称的字段注入 JdbcTemplate，可重构为构造器注入或 Mapper 查询。

---

## 十二、许可与说明

本项目为课程/实训项目，需求文档归东软睿道教育信息技术有限公司所有；代码仅用于学习与演示。线上演示环境包含初始化演示数据，请勿录入真实老人敏感信息。
