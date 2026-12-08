# RBAC Admin Scaffold

一个可直接复用的 **RBAC 后台管理脚手架**，基于 Java 8 + Spring Boot 2.6.13 构建，提供组织、用户、角色、权限四个核心模块的完整后端能力，并内置个人中心、登录失败锁定、登录日志、操作审计、批量操作与列表分页。

项目采用 **按功能模块分包（package by feature）** 的结构，每个模块内部自带 `controller / dto / entity / repository / service`，便于按业务裁剪、扩展或直接复制到新项目。

---

## 快速创建新项目

在脚手架仓库根目录运行：

```powershell
.\scripts\new-project.ps1 `
  -Name "订单中心" `
  -Slug order-center `
  -RepoUrl https://github.com/acme/rbac-admin-scaffold.git
```

脚本会自动完成：克隆脚手架、改项目名/应用名/数据库名/品牌文案、生成随机 JWT 密钥、初始化 Git、创建 MySQL 数据库。详见 [`scripts/README.md`](scripts/README.md)。

生成后：

```powershell
cd ..\order-center
mvn spring-boot:run
```

访问 `http://localhost:8080/admin`，默认账号 `admin / admin123`。

---

## 1. 技术栈

| 分类 | 选型 |
| --- | --- |
| 语言 | Java 8 |
| 框架 | Spring Boot 2.6.13 |
| 持久化 | Spring Data JPA + Hibernate |
| 数据库 | MySQL 8 |
| 数据库迁移 | Flyway 8.5.13（启动时自动建表/升级） |
| 安全 | Spring Security + JWT（jjwt 0.9.1） |
| 密码 | BCrypt |
| 权限缓存 | Guava Cache（本地内存） |
| 参数校验 | Bean Validation |
| 构建 | Maven |

---

## 2. 目录结构

```text
rbac_admin_scaffold
├── pom.xml
├── README.md
└── src
    ├── main
    │   ├── java/com/example/rbac
    │   │   ├── RbacAdminApplication.java
    │   │   ├── common                 # 通用能力，与业务模块无关
    │   │   │   ├── api                # ApiResponse / PageResponse
    │   │   │   ├── audit              # @AuditLog 注解与 AOP 切面
    │   │   │   ├── constant           # 系统常量、内置权限定义
    │   │   │   ├── entity             # BaseEntity（创建/更新时间）
    │   │   │   ├── event              # 权限缓存失效事件
    │   │   │   ├── exception          # 统一异常与全局异常处理
    │   │   │   ├── security           # 登录上下文、权限注解、缓存、401/403 处理
    │   │   │   └── util               # RequestUtils（IP / UA 解析）
    │   │   ├── bootstrap              # 启动装配与种子数据
    │   │   │   ├── DataInitializer.java
    │   │   │   ├── config             # SecurityConfig / WebConfig(CORS)
    │   │   │   └── web                # AdminPageController（/admin 入口）
    │   │   └── module                 # 业务模块（按功能分包）
    │   │       ├── auth               # 登录、登出、个人资料、登录日志、失败锁定、JWT
    │   │       ├── user               # 用户管理、角色分配、密码管理、批量操作
    │   │       ├── organization       # 组织管理、组织初始化
    │   │       ├── role               # 角色管理、角色授权
    │   │       ├── permission         # 权限管理、权限校验切面
    │   │       └── audit              # 操作审计日志查询
    │   └── resources
    │       ├── application.properties
    │       ├── application-dev.properties
    │       ├── application-prod.properties
    │       ├── db/migration
    │       │   ├── V1__init.sql          # 核心表
    │       │   ├── V2__password_security.sql
    │       │   └── V3__login_and_audit_log.sql
    │       └── static/admin           # 内置静态管理后台
    │           ├── login.html
    │           ├── index.html
    │           ├── organizations.html
    │           ├── users.html
    │           ├── roles.html
    │           ├── permissions.html
    │           ├── login-logs.html
    │           ├── audit-logs.html
    │           └── assets             # admin.css / common.js / layout.js / page.js / 页面脚本
    └── test
        ├── java/com/example/rbac
        │   ├── AuthIntegrationTest.java
        │   ├── FeatureExpansionIntegrationTest.java
        │   ├── SecurityHardeningIntegrationTest.java
        │   ├── RbacAdminApplicationTests.java
        │   ├── common/api/PageResponseTest.java
        │   └── module/auth/security/JwtTokenProviderTest.java
        └── resources
            └── application.properties  # 测试专用 H2，不连接 MySQL
```

### 模块内部约定

```text
module/<feature>
├── controller        # HTTP 接口，只做参数接收与响应封装
├── dto               # 请求对象，承载 Bean Validation
├── entity            # JPA 实体
├── repository        # Spring Data JPA 仓储
├── service           # 业务逻辑、事务、数据隔离
├── security          # 仅 auth 模块：JWT 相关
├── aspect            # 仅 permission 模块：@RequirePermission 切面
└── listener          # 仅 role 模块：角色权限变更时清缓存
```

---

## 3. 快速开始

### 3.1 环境要求

- JDK 8+
- Maven 3.6+（建议；只要能构建 Spring Boot 2.6 即可）
- MySQL 8.x

### 3.2 创建数据库

Flyway 只负责建表，不负责创建数据库，请先手动创建：

```sql
CREATE DATABASE rbac_admin_scaffold DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
```

### 3.3 启动（默认 dev，MySQL）

```bash
mvn spring-boot:run
```

默认激活 `dev` profile，直接连接本机 MySQL，启动时 Flyway 自动执行 `src/main/resources/db/migration/V1__init.sql` 建表，随后 `DataInitializer` 幂等写入种子数据。

默认连接参数：

| 配置 | 默认值 |
| --- | --- |
| DB_URL | `jdbc:mysql://localhost:3306/rbac_admin_scaffold?...` |
| DB_USERNAME | `root` |
| DB_PASSWORD | `123456` |

可通过环境变量覆盖：

```bash
DB_USERNAME=your_user DB_PASSWORD=your_password mvn spring-boot:run
```

对应配置见 `src/main/resources/application-dev.properties`，也可直接修改其中的默认值。

启动成功后：

- 服务地址：`http://localhost:8080`
- 默认账号：`admin`
- 默认密码：`admin123`

> 默认账号只在第一次启动、数据库中不存在 `admin` 时创建；后续启动不会覆盖已修改的密码。
>
> Flyway 执行记录保存在 `flyway_schema_history` 表中。新增表结构变更时，请新增 `V2__xxx.sql`、`V3__xxx.sql` 等迁移脚本，不要修改已执行过的脚本。

### 3.4 登录示例

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"admin\",\"password\":\"admin123\"}"
```

响应示例：

```json
{
  "code": 200,
  "message": "success",
  "data": {
    "token": "eyJhbGciOiJIUzUxMiJ9...",
    "tokenType": "Bearer",
    "expiresIn": 604800,
    "userInfo": {
      "id": 1,
      "username": "admin",
      "realName": "超级管理员",
      "orgId": 1,
      "orgName": "默认组织",
      "roles": ["SUPER_ADMIN"],
      "permissions": ["user:view", "user:create", "..."],
      "firstLogin": false,
      "createTime": "2026-11-06T16:30:30"
    }
  },
  "timestamp": 1730000000000
}
```

携带令牌访问受保护接口：

```bash
curl http://localhost:8080/api/auth/userinfo \
  -H "Authorization: Bearer <token>"
```

### 3.5 内置管理后台

项目自带一套静态管理后台，无需单独启动前端工程。启动服务后访问：

```text
http://localhost:8080/admin
```

或直接打开 `http://localhost:8080/admin/login.html`，使用默认账号 `admin / admin123` 登录。

管理后台包含以下页面：

| 页面 | 地址 | 说明 |
| --- | --- | --- |
| 登录 | `/admin/login.html` | JWT 登录，记住用户名 |
| 概览 | `/admin/index.html` | 当前账号信息与用户/组织/角色/权限数量 |
| 组织管理 | `/admin/organizations.html` | 组织 CRUD、启停、创建组织时初始化管理员 |
| 用户管理 | `/admin/users.html` | 用户 CRUD、启停、角色分配、重置密码、批量启用/禁用/删除 |
| 角色管理 | `/admin/roles.html` | 角色 CRUD、按模块分组分配权限、分页 |
| 权限管理 | `/admin/permissions.html` | 权限 CRUD、启停、分页 |
| 登录日志 | `/admin/login-logs.html` | 登录成功/失败记录、用户名与结果筛选 |
| 审计日志 | `/admin/audit-logs.html` | 关键写操作记录、模块/操作/用户筛选、参数脱敏 |

实现说明：

- 页面位于 `src/main/resources/static/admin`，由 Spring Boot 直接作为静态资源提供；
- 页面通过 REST API 与 JWT 交互，所有 `/api/**` 仍然需要登录与对应权限；
- 页面外壳（侧边栏、顶栏、修改密码入口、无权限提示）由 `assets/layout.js` 统一渲染，各页面 HTML 只保留内容区，并通过 `<body>` 上的 `data-title`、`data-eyebrow`、`data-note-*`、`data-permission` 声明自身信息；
- `/admin/**` 静态页面本身放行，未登录访问业务页面会被前端跳转到登录页；
- 侧边栏菜单按“概览 / 系统管理 / 安全审计”分组，组内菜单全部无权限时整组隐藏；
- 菜单与操作按钮根据当前账号权限动态显示（`data-any-permission`）；
- 登录后可在任意页面顶部“个人资料”修改自己的姓名；“修改密码”需校验当前密码，修改成功后会吊销旧 Token 并跳转登录页；个人资料弹窗中还可“退出所有设备”，立即使全部已签发 Token 失效；
- 超级管理员可在用户/角色页按组织筛选，并可在选中组织下创建用户/角色；
- 前端 JS 命名空间为 `window.RBAC`，localStorage key 使用 `rbac.admin.*`，便于与宿主项目区分；
- `assets/common.js` 会自动解包后端统一的 `ApiResponse`，页面代码直接使用 `data`。

> 该控制台是可裁剪的示例 UI。如果宿主项目已有前端，可保留后端接口，删除 `static/admin` 后按自己的技术栈实现页面。

### 3.6 打包运行

```bash
mvn clean package
java -jar target/rbac-admin-scaffold-0.0.1-SNAPSHOT.jar
```

默认仍使用 `dev` profile；生产环境显式指定：

```bash
java -jar target/rbac-admin-scaffold-0.0.1-SNAPSHOT.jar --spring.profiles.active=prod
```

---

## 4. 配置说明

### 4.1 Profile

| Profile | 数据库 | 用途 |
| --- | --- | --- |
| `dev` | MySQL | 默认 profile，本地开发与联调 |
| `prod` | MySQL | 生产环境，数据库连接与密钥全部由环境变量提供 |

默认 profile 由 `application.properties` 指定为 `dev`：

```properties
spring.profiles.active=${SPRING_PROFILES_ACTIVE:dev}
```

### 4.2 主要环境变量

| 环境变量 | 说明 | 默认值 |
| --- | --- | --- |
| `SERVER_PORT` | 服务端口 | `8080` |
| `SPRING_PROFILES_ACTIVE` | 激活的 profile | `dev` |
| `JWT_SECRET` | JWT 签名密钥，生产必须替换 | 内置开发密钥 |
| `JWT_EXPIRATION` | Token 有效期（秒） | `604800`（7 天） |
| `SESSION_CACHE_SECONDS` | JWT 鉴权账号快照缓存时间（秒），越小吊销越及时 | `30` |
| `LOGIN_MAX_FAILURES` | 连续登录失败多少次后临时锁定账号 | `5` |
| `LOGIN_LOCK_SECONDS` | 登录失败锁定时长（秒） | `300` |
| `DEV_BYPASS_TOKEN` | 开发免登录令牌，空值表示关闭 | 空 |
| `CORS_ALLOWED_ORIGINS` | 允许的跨域来源，逗号分隔 | `*` |
| `DB_URL` | JDBC 连接串 | dev 有默认值，prod 必填 |
| `DB_USERNAME` | 数据库用户名 | dev 默认 `root`，prod 必填 |
| `DB_PASSWORD` | 数据库密码 | dev 默认 `123456`，prod 必填 |
| `JPA_SHOW_SQL` | 是否打印 SQL | `false` |

### 4.3 Flyway 配置

表结构由 Flyway 管理，Hibernate 不再自动建表：

```properties
spring.jpa.hibernate.ddl-auto=none

spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
spring.flyway.baseline-on-migrate=true
spring.flyway.baseline-version=0
spring.flyway.clean-disabled=true
spring.flyway.validate-on-migrate=true
```

- 迁移脚本位置：`src/main/resources/db/migration`
- 当前版本：
  - `V1__init.sql`：创建 6 张核心表及索引；
  - `V2__password_security.sql`：为 `t_user` 增加 `must_change_password`、`token_version`；
  - `V3__login_and_audit_log.sql`：创建 `t_login_log`、`t_audit_log` 及查询索引
- 执行记录：`flyway_schema_history`
- 新增变更：添加 `V4__xxx.sql`，启动时自动执行
- 已执行过的迁移脚本不要修改，否则校验会失败

> 测试环境使用 `src/test/resources/application.properties`，启用测试专用 H2 并关闭 Flyway，不依赖本机 MySQL。

---

## 5. 数据模型与权限模型

### 5.1 核心表

| 表名 | 说明 |
| --- | --- |
| `t_organization` | 组织 |
| `t_user` | 用户（属于一个组织） |
| `t_role` | 角色（可属于某个组织，也可为全局角色） |
| `t_user_role` | 用户-角色关联 |
| `t_permission` | 权限（以权限编码作为校验依据） |
| `t_role_permission` | 角色-权限关联 |
| `t_login_log` | 登录日志（成功与失败尝试） |
| `t_audit_log` | 操作审计日志（`@AuditLog` 标注的方法） |

建表脚本由 Flyway 管理，见 `src/main/resources/db/migration/V1__init.sql`。应用启动时先执行迁移建表，再由 `DataInitializer` 幂等补齐权限、默认组织、系统角色和默认账号。

### 5.2 角色模型

| 角色编码 | 作用域 | 说明 |
| --- | --- | --- |
| `SUPER_ADMIN` | 全局（`org_id = null`） | 超级管理员，可跨组织管理数据 |
| `ORG_ADMIN_{orgId}` | 单个组织 | 组织管理员，可管理本组织用户、角色 |
| `ORG_USER_{orgId}` | 单个组织 | 组织普通用户，默认只有 `org:view` |

- 创建组织时，会自动创建该组织的 `ORG_ADMIN_{orgId}` 与 `ORG_USER_{orgId}` 两个系统角色，并创建组织管理员账号。
- `SUPER_ADMIN`、`ORG_ADMIN_*`、`ORG_USER_*` 为系统角色，接口层禁止创建、删除或改名冒用。
- 只有全局 `SUPER_ADMIN`（`org_id = null` 且启用）才拥有跨组织权限；组织内角色即使编码相同也不会被识别为超级管理员。
- 用户只能被分配其所属组织下的角色。
- 非超级管理员只能授予自己已持有的权限，也只能分配权限范围不超过自己的角色，防止组织管理员自我提权。
- 禁用角色不再授予任何权限；禁用状态变化会清理该角色下所有用户的权限缓存。

### 5.3 权限编码

权限采用 `资源:动作` 命名，内置权限如下：

| 资源 | 权限编码 |
| --- | --- |
| 用户 | `user:view` `user:create` `user:update` `user:delete` `user:assign-role` `user:reset-password` |
| 组织 | `org:view` `org:create` `org:update` `org:delete` |
| 角色 | `role:view` `role:create` `role:update` `role:delete` `role:assign-permission` |
| 权限 | `permission:view` `permission:create` `permission:update` `permission:delete` |
| 登录日志 | `login-log:view` |
| 审计日志 | `audit-log:view` |

> `ORG_ADMIN_*` 默认包含 `login-log:view`、`audit-log:view`，但查询结果自动限制在本组织范围内；超级管理员可跨组织查看。

### 5.4 权限校验流程

1. 客户端在 `Authorization: Bearer <token>` 中携带 JWT。
2. `JwtAuthenticationFilter` 只解析一次 token，从同一份 claims 中取出 `sub`、`userId`、`orgId`、`tokenVersion`，同时校验：
   - 用户仍然存在；
   - 用户状态为启用；
   - 用户所属组织状态为启用；
   - token 中的 `tokenVersion` 与用户当前版本一致。修改密码、重置密码、启用/禁用账号、退出所有设备都会递增版本，从而吊销旧 Token。
3. 用户/组织快照从 `UserSessionCache` 读取（默认 30 秒，`SESSION_CACHE_SECONDS` 可调，设为 `0` 关闭）。本实例在事务提交后立即清理相关缓存；其他实例最迟在 TTL 到期后拒绝旧 Token。
4. 权限编码从 `UserPermissionCache`（Guava 本地缓存）读取；缓存未命中时查库并回填。
5. Controller 方法上的 `@RequirePermission("xxx")` 由 `PermissionAspect` 拦截校验。
6. 只有启用的角色和启用的权限才参与鉴权；禁用角色不会继续授予权限。
7. 角色授权变更、用户角色变更、删除用户、权限编码或状态变更、角色启停等操作会发布事件，清理相关用户权限缓存。

### 5.5 组织数据隔离

- 非超级管理员只能查看/操作本组织内的用户、角色和组织信息。
- 用户、角色、组织相关接口均带有组织归属校验。
- 超级管理员可通过可选参数 `orgId` 查看其他组织的用户列表/角色列表。
- 禁止非超级管理员操作超级管理员账号或全局角色。
- 默认组织 `DEFAULT_ORG` 不允许删除。

---

## 6. API 一览

所有接口统一返回：

```json
{
  "code": 200,
  "message": "success",
  "data": {},
  "timestamp": 1730000000000
}
```

分页接口的 `data` 结构：

```json
{
  "items": [],
  "pageNumber": 0,
  "pageSize": 10,
  "totalElements": 0,
  "totalPages": 0,
  "first": true,
  "last": true,
  "empty": true
}
```

### 6.1 认证

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/auth/login` | 公开 | 登录，返回 token 与用户信息；连续失败会临时锁定 |
| GET | `/api/auth/userinfo` | 登录 | 当前用户信息、角色、权限 |
| GET | `/api/auth/profile` | 登录 | 当前用户个人资料 |
| PUT | `/api/auth/profile` | 登录 | 修改自己的姓名（不涉及组织、状态、角色） |
| POST | `/api/auth/logout` | 登录 | 登出，将 token 加入本地黑名单 |
| POST | `/api/auth/logout-all` | 登录 | 递增 `tokenVersion`，吊销该账号全部已签发 Token |

登录失败锁定默认连续 `5` 次失败锁定 `300` 秒，可通过 `LOGIN_MAX_FAILURES`、`LOGIN_LOCK_SECONDS` 调整；计数保存在进程内存，多实例部署建议替换为 Redis。

### 6.2 用户

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/users` | `user:create` | 创建用户 |
| GET | `/api/users?page=0&size=10&realname=&status=&orgId=` | `user:view` | 分页查询用户 |
| GET | `/api/users/{id}` | `user:view` | 用户详情 |
| PUT | `/api/users/{id}` | `user:update` | 更新姓名/状态 |
| PUT | `/api/users/{id}/status?status=1` | `user:update` | 启用/禁用用户 |
| POST | `/api/users/batch/status` | `user:update` | 批量启用/禁用，请求体 `{"ids":[1,2],"status":1}` |
| POST | `/api/users/batch/delete` | `user:delete` | 批量删除，请求体 `{"ids":[1,2]}` |
| PUT | `/api/users/{id}/password` | 本人 | 修改自己的密码 |
| PUT | `/api/users/{id}/reset-password` | `user:reset-password` | 重置为系统默认密码 |
| PUT | `/api/users/{id}/first-login-password` | 本人 | 首次登录/重置后设置新密码 |
| DELETE | `/api/users/{id}` | `user:delete` | 删除用户 |
| POST | `/api/users/{id}/roles` | `user:assign-role` | 分配角色 |
| GET | `/api/users/{id}/roles` | `user:view` | 查看用户角色 |

创建用户请求示例：

```json
{
  "username": "zhangsan",
  "password": "123456",
  "realName": "张三",
  "orgId": 1,
  "roleIds": [2]
}
```

- `orgId` 可省略，省略时创建到当前登录账号所属组织；仅超级管理员可指定其他组织。
- `roleIds` 可省略，省略时自动分配该组织的 `ORG_USER_{orgId}` 角色。
- 用户列表额外返回 `orgName`、`roleIds`、`roleNames`，方便管理后台直接展示角色徽标。

### 6.3 组织

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/api/organizations` | `org:create` | 创建组织并初始化管理员 |
| GET | `/api/organizations?page=0&size=10&orgName=` | `org:view` | 分页查询组织 |
| GET | `/api/organizations/{id}` | `org:view` | 组织详情 |
| PUT | `/api/organizations/{id}` | `org:update` | 更新组织 |
| DELETE | `/api/organizations/{id}` | `org:delete` | 删除组织及其数据 |

创建组织请求示例：

```json
{
  "orgCode": "ACME",
  "orgName": "示例公司",
  "description": "示例组织",
  "adminUsername": "acme_admin",
  "adminPassword": "admin123",
  "adminRealName": "示例管理员"
}
```

### 6.4 角色

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/roles?page=0&size=10&roleName=&orgId=` | `role:view` | 分页查询角色（超级管理员可指定组织） |
| GET | `/api/roles/{id}` | `role:view` | 角色详情（含权限） |
| POST | `/api/roles` | `role:create` | 创建角色 |
| PUT | `/api/roles/{id}` | `role:update` | 更新角色 |
| DELETE | `/api/roles/{id}` | `role:delete` | 删除角色 |
| POST | `/api/roles/{id}/permissions` | `role:assign-permission` | 全量覆盖角色权限 |
| GET | `/api/roles/{id}/permissions` | `role:view` | 查看角色权限 |

创建角色请求示例：

```json
{
  "roleCode": "REPORT_VIEWER",
  "roleName": "报表查看者",
  "description": "只读报表权限",
  "orgId": 1
}
```

- `orgId` 可省略，省略时创建到当前登录账号所属组织；仅超级管理员可指定其他组织。

角色授权请求示例：

```json
{
  "permissionIds": [1, 2, 3]
}
```

### 6.5 权限

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/permissions?page=0&size=10&keyword=&code=&name=&status=` | `permission:view` | 分页查询权限（`keyword` 同时匹配编码与名称） |
| GET | `/api/permissions/{id}` | `permission:view` | 权限详情 |
| POST | `/api/permissions` | `permission:create` | 创建权限 |
| PUT | `/api/permissions/{id}` | `permission:update` | 更新权限（编码或状态变化会清理相关用户权限缓存） |
| PUT | `/api/permissions/{id}/status?status=1` | `permission:update` | 启用/禁用权限并清理相关用户权限缓存 |
| DELETE | `/api/permissions/{id}` | `permission:delete` | 删除权限（已分配时拒绝） |

### 6.6 登录日志与审计日志

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/login-logs?page=0&size=10&username=&success=&orgId=` | `login-log:view` | 分页查询登录日志，`success=true/false` |
| GET | `/api/audit-logs?page=0&size=10&module=&action=&username=&success=&orgId=` | `audit-log:view` | 分页查询操作审计日志 |

- 非超级管理员查询时强制限制在当前组织，`orgId` 参数只对超级管理员生效；
- 登录日志记录用户名、用户/组织、IP、User-Agent、成功与否及失败原因；
- 审计日志由 `@AuditLog(module, action)` 注解 + `AuditLogAspect` 自动写入，记录操作人、请求方法/路径、耗时、结果与错误信息；
- 请求参数中的 `password`、`token`、`secret` 字段会被脱敏为 `***`；
- 审计记录使用独立事务写入，即使业务操作失败并回滚，也会留下失败记录。

---

## 7. 扩展指南

### 7.1 新增业务模块

以 `module/product` 为例：

```text
module/product
├── controller/ProductController.java
├── dto/CreateProductRequest.java
├── entity/Product.java
├── repository/ProductRepository.java
└── service/ProductService.java
```

如果新模块需要新表，在 `src/main/resources/db/migration` 下新增迁移脚本（例如 `V4__product.sql`），应用启动时 Flyway 会自动执行。不要修改已经执行过的迁移脚本。

在 `SystemConstants.BASE_PERMISSIONS` 中登记权限编码，例如：

```java
permissions.put("product:view", "查看商品");
permissions.put("product:create", "创建商品");
```

重启后 `DataInitializer` 会自动补齐缺失权限，并把缺失的基础权限补给 `SUPER_ADMIN`；通过管理后台额外授予的权限会被保留，不会被覆盖。

在接口上声明所需权限：

```java
@RequirePermission("product:create")
@PostMapping
public ApiResponse<Product> create(@Valid @RequestBody CreateProductRequest request) {
    // ...
}
```

### 7.2 新增接口权限

1. 在 `SystemConstants.BASE_PERMISSIONS` 增加权限编码与名称。
2. 给 Controller 方法或整个 Controller 类加 `@RequirePermission("资源:动作")`；类级注解覆盖该类所有方法，方法级注解优先级更高。
3. 通过角色授权接口把新权限分配给需要的角色。
4. 用户权限缓存会在角色权限变更时自动失效，无需手动清理。

### 7.3 扩展组织级角色

- 组织系统角色编码使用 `ORG_ADMIN_{orgId}`、`ORG_USER_{orgId}` 约定；
- 新建业务角色时由 `RoleService.createRole(orgId, request)` 绑定组织；
- 用户角色分配会校验角色与用户属于同一组织。

### 7.4 替换本地缓存 / 黑名单

脚手架默认使用 Guava 本地缓存，适合单机或开发环境。多实例部署时建议替换：

- `UserPermissionCache` → Redis；
- `UserSessionCache` → Redis（或关闭缓存，改为每请求查库）；
- `JwtTokenBlacklist` → Redis；
- 权限变更事件 → Redis Pub/Sub 或消息队列，保证多实例缓存一致。

### 7.5 列表查询性能

- 用户列表按页批量加载组织与角色（固定 4 条查询/页），不再逐行查询组织和角色；
- 角色列表一次性加载整页角色的权限关联（2 条查询），不再逐角色查询；
- 角色、权限、登录日志、审计日志均服务端分页，避免全量返回；
- JWT 每个请求只解析一次 claims，避免重复验签；账号/组织状态走 `UserSessionCache`。

---

## 8. 安全注意事项

> 这是脚手架，不是开箱即用的生产系统。上线前请至少完成以下事项。

1. **修改默认账号密码**：不要在生产环境保留 `admin / admin123`。
2. **替换 `JWT_SECRET`**：使用足够长、随机的密钥，并通过环境变量注入，不要提交到仓库。
3. **关闭开发绕过**：生产环境确保 `DEV_BYPASS_TOKEN` 为空；`prod` profile 已默认置空。
4. **使用 HTTPS**：JWT 通过 Authorization 头传输，必须部署在 HTTPS 之后。
5. **限制 CORS**：生产环境将 `CORS_ALLOWED_ORIGINS` 配置为明确的域名，不要使用 `*`。
6. **管理数据库账号**：生产环境使用最小权限数据库账号，并通过环境变量提供连接信息。
7. **管理表结构**：生产环境通过 Flyway 新增 `V4__xxx.sql` 等迁移脚本升级表结构，不要修改已执行过的脚本。
8. **审计与限流**：内置登录失败锁定与操作审计（均为单机内存/本地表实现）；生产环境建议将失败计数替换为 Redis，并将日志表归档到独立日志存储，接口限流需按实际业务补充。
9. **Token 吊销**：修改/重置密码、账号启停和“退出所有设备”都会通过 `token_version` 吊销旧 Token；本实例立即生效，其他实例最迟在 `SESSION_CACHE_SECONDS`（默认 30 秒）后生效，安全要求更高时可调小或关闭该缓存。登出黑名单仍保存在进程内存，多实例场景请替换为 Redis。
10. **权限缓存一致性**：跨实例部署时，角色权限变更需要广播失效事件。

---

## 9. 测试

```bash
mvn test
```

单元/集成测试使用 `src/test/resources/application.properties` 中的测试专用 H2 内存库，并关闭 Flyway，因此执行测试不需要 MySQL。测试覆盖：

- Spring 上下文启动；
- 默认账号登录并获取用户信息；
- 匿名访问受保护接口返回 401；
- JWT 生成、解析与篡改拒绝；
- 分页响应元数据计算；
- 修改密码后旧 Token 失效，首次登录改密接口仅对 `must_change_password` 账号开放；
- 系统保留角色编码禁止通过接口创建；
- 角色禁用后其权限立即失效；
- 用户列表返回组织名与角色名，角色/权限列表按页返回并附带完整分页元数据；
- 个人资料只能修改姓名，不能修改组织或状态；
- 批量启用/禁用/删除会先校验整批用户，任一目标非法时不产生部分更新；
- 登录失败会写入登录日志，连续失败会触发临时锁定；
- 审计日志记录关键写操作，密码等敏感参数不会以明文落库；
- `logout-all` 后同一账号的全部旧 Token 立即失效。

---

## 10. 许可

本脚手架可自由用于内部项目与二次开发，请根据实际项目补充许可证声明。
