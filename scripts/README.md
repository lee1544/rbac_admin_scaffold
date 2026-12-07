# 新建项目脚本

一条命令完成：**克隆脚手架 → 改项目名/应用名/数据库名/品牌文案 → 生成随机 JWT 密钥 → 初始化 Git → 创建 MySQL 数据库**。

## 用法

在脚手架仓库根目录运行：

```powershell
.\scripts\new-project.ps1 `
  -Name "订单中心" `
  -Slug order-center `
  -RepoUrl https://github.com/acme/rbac-admin-scaffold.git
```

默认会创建到脚手架仓库的同级目录：`..\order-center`。

也可以把脚本复制到任意位置，只要传 `-RepoUrl`：

```powershell
.\new-project.ps1 -Name "订单中心" -Slug order-center `
  -RepoUrl https://github.com/acme/rbac-admin-scaffold.git
```

## 参数

| 参数 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `-Name` | 是 | | 页面显示名，如 `订单中心` |
| `-Slug` | 是 | | 应用名/目录名，如 `order-center` |
| `-Database` | 否 | `Slug` 的 `-` 换成 `_` | 数据库名，如 `order_center` |
| `-RepoUrl` | 否 | 自动读取当前仓库 `origin` | 脚手架仓库地址 |
| `-ParentDir` | 否 | 脚手架同级目录 | 新项目放到哪里 |
| `-DatabaseHost` | 否 | `localhost` | MySQL 地址 |
| `-DatabasePort` | 否 | `3306` | MySQL 端口 |
| `-DatabaseUser` | 否 | `root` | MySQL 用户 |
| `-DatabasePassword` | 否 | `123456` | MySQL 密码 |
| `-SkipDatabase` | 否 | | 只生成项目，不建库 |

## 脚本做了什么

1. `git clone --depth 1` 拉取脚手架；
2. 替换以下内容：
   - `rbac-admin-scaffold` → `Slug`
   - `rbac_admin_scaffold` → `Database`
   - `RBAC Admin Scaffold` / `RBAC 管理后台` / `RBAC Admin` → 项目显示名
   - 默认 JWT 密钥 → 随机 64 位十六进制
3. 初始化新的 Git 仓库并提交；
4. 用 `mysql` 客户端创建数据库（失败则报错退出；加 `-SkipDatabase` 可跳过）。

Java 包名保持 `com.example.rbac` 不变，功能上没有任何影响。

脚本只负责生成项目，不会执行 `mvn compile` 或 `mvn spring-boot:run`。

## 生成后启动

```powershell
cd ..\order-center
mvn spring-boot:run
```

访问 `http://localhost:8080/admin`，账号 `admin`，密码 `admin123`。

## 常见问题

**目标目录已存在**：换一个 `-Slug`，或先删除目录。

**找不到 mysql 客户端**：脚本会报错退出。把 `mysql.exe` 加入 PATH，或加 `-SkipDatabase` 自己建库。

**MySQL 密码不是 123456**：

```powershell
.\scripts\new-project.ps1 -Name "订单中心" -Slug order-center `
  -RepoUrl https://github.com/acme/rbac-admin-scaffold.git `
  -DatabasePassword "你的密码"
```

**端口冲突**：启动时用环境变量：

```powershell
$env:SERVER_PORT=8081
mvn spring-boot:run
```
