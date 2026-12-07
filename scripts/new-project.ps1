<#
.SYNOPSIS
    从 RBAC 脚手架仓库创建一个新项目：克隆、改名、建库、初始化 Git。

.DESCRIPTION
    在脚手架仓库根目录运行，或把本脚本复制到任意位置后通过 -RepoUrl 指定仓库地址。

.EXAMPLE
    .\scripts\new-project.ps1 -Name "订单中心" -Slug order-center `
        -RepoUrl https://github.com/acme/rbac-admin-scaffold.git

.EXAMPLE
    .\scripts\new-project.ps1 -Name "订单中心" -Slug order-center `
        -RepoUrl https://github.com/acme/rbac-admin-scaffold.git `
        -Database order_center -DatabaseUser root -DatabasePassword 123456
#>
[CmdletBinding()]
param(
    # 页面显示名，例如：订单中心
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[\p{L}\p{N} _-]+$')]
    [string]$Name,

    # 应用名 / 目录名 / artifactId，例如：order-center
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[a-z][a-z0-9-]*$')]
    [string]$Slug,

    # 数据库名，默认由 Slug 把 - 换成 _
    [ValidatePattern('^[a-z][a-z0-9_]*$')]
    [string]$Database,

    # 脚手架仓库地址；在脚手架仓库内运行时自动读取 origin
    [string]$RepoUrl,

    # 新项目放到哪个目录，默认：脚手架仓库的同级目录
    [string]$ParentDir,

    [string]$DatabaseHost = 'localhost',
    [int]$DatabasePort = 3306,
    [string]$DatabaseUser = 'root',
    [string]$DatabasePassword = '123456',

    # 只生成项目，不创建数据库
    [switch]$SkipDatabase
)

$ErrorActionPreference = 'Stop'

try {
    [Console]::OutputEncoding = [Text.Encoding]::UTF8
    $OutputEncoding = [Text.Encoding]::UTF8
} catch {
    # 某些宿主不支持修改控制台编码，忽略即可
}

function Write-Step([string]$Message) {
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Write-Ok([string]$Message) {
    Write-Host "    $Message" -ForegroundColor Green
}

if (-not $Database) {
    $Database = $Slug -replace '-', '_'
}

$scriptRepo = Split-Path $PSScriptRoot -Parent

if (-not $RepoUrl) {
    if (Test-Path (Join-Path $scriptRepo '.git')) {
        $RepoUrl = (& git -C $scriptRepo remote get-url origin 2>$null)
    }
    if (-not $RepoUrl) {
        throw "请通过 -RepoUrl 指定脚手架仓库地址，例如：-RepoUrl https://github.com/acme/rbac-admin-scaffold.git"
    }
}

if (-not $ParentDir) {
    # 在脚手架仓库里运行时，默认创建到同级目录，避免把新项目嵌套进脚手架
    $isScaffold = $false
    $pom = Join-Path $scriptRepo 'pom.xml'
    if (Test-Path $pom) {
        $isScaffold = Select-String -Path $pom -Pattern '<artifactId>rbac-admin-scaffold</artifactId>' -Quiet
    }
    $ParentDir = if ($isScaffold) { Split-Path $scriptRepo -Parent } else { (Get-Location).Path }
}

$target = Join-Path $ParentDir $Slug

if (Test-Path $target) {
    throw "目标目录已存在：$target。请换一个 -Slug，或先删除该目录。"
}

if (-not (Test-Path $ParentDir)) {
    New-Item -ItemType Directory -Force -Path $ParentDir | Out-Null
}

Write-Host "脚手架仓库 : $RepoUrl"
Write-Host "目标目录   : $target"
Write-Host "应用名     : $Slug"
Write-Host "数据库     : $Database"
Write-Host ""

Write-Step "克隆脚手架"
& git clone --depth 1 $RepoUrl $target
if ($LASTEXITCODE -ne 0) {
    throw "git clone 失败，退出码 $LASTEXITCODE"
}
Write-Ok "克隆完成"

Write-Step "替换项目名称 / 数据库名 / 品牌文案"

# 顺序很重要：长字符串必须排在短字符串前面
$secret = -join ((1..64) | ForEach-Object { '{0:x}' -f (Get-Random -Maximum 16) })
$replacements = [ordered]@{
    'rbac-admin-scaffold-default-secret-change-me-please-0123456789abcdef' = $secret
    'RBAC Admin Scaffold' = $Name
    'RBAC 管理后台'        = "$Name 管理后台"
    'RBAC Admin'          = $Name
    'rbac-admin-scaffold' = $Slug
    'rbac_admin_scaffold' = $Database
}

$textExtensions = '\.(java|xml|properties|md|sql|html|js|css|svg|yml|yaml|json|txt)$'
$utf8NoBom = New-Object System.Text.UTF8Encoding -ArgumentList $false
$changed = 0

$files = & git -C $target ls-files
foreach ($rel in $files) {
    # 脚本和文档保留原样，避免把生成器自身改坏
    if ($rel -match '^(scripts|docs)/') { continue }
    if ($rel -notmatch $textExtensions) { continue }

    $path = Join-Path $target $rel
    $text = [IO.File]::ReadAllText($path)
    $new = $text
    foreach ($key in $replacements.Keys) {
        $new = $new.Replace($key, $replacements[$key])
    }
    if ($new -ne $text) {
        [IO.File]::WriteAllText($path, $new, $utf8NoBom)
        $changed++
    }
}

# pom 描述改为项目名
$pomPath = Join-Path $target 'pom.xml'
$pomText = [IO.File]::ReadAllText($pomPath)
$pomText = [regex]::Replace($pomText, '<description>.*?</description>', "<description>$Name</description>")
[IO.File]::WriteAllText($pomPath, $pomText, $utf8NoBom)

Write-Ok "已更新 $changed 个文件"

Write-Step "初始化 Git 仓库"
Remove-Item -Recurse -Force (Join-Path $target '.git')
& git -C $target init -b main 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) {
    & git -C $target init | Out-Null
    & git -C $target branch -M main 2>$null | Out-Null
}
& git -C $target config core.autocrlf false
& git -C $target add -A
& git -C $target -c user.name='scaffold' -c user.email='scaffold@local' `
    commit -m "chore: initialize $Slug from rbac-admin-scaffold" | Out-Null
if ($LASTEXITCODE -eq 0) {
    Write-Ok "已创建初始提交"
} else {
    Write-Warning "初始提交失败（不影响运行），可稍后手动 git commit"
}

if (-not $SkipDatabase) {
    Write-Step "创建数据库 $Database"

    $mysqlPath = $null
    $mysqlCommand = Get-Command mysql -ErrorAction SilentlyContinue
    if ($mysqlCommand) {
        $mysqlPath = $mysqlCommand.Source
    }
    if (-not $mysqlPath) {
        foreach ($candidate in @(
            'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe',
            'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
        )) {
            if (Test-Path $candidate) {
                $mysqlPath = $candidate
                break
            }
        }
    }

    if (-not $mysqlPath) {
        throw "未找到 mysql 客户端。请把 mysql.exe 加入 PATH，或加 -SkipDatabase 跳过建库。"
    }

    $env:MYSQL_PWD = $DatabasePassword
    try {
        $sql = "CREATE DATABASE IF NOT EXISTS ``$Database`` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
        & $mysqlPath --host=$DatabaseHost --port=$DatabasePort --user=$DatabaseUser --connect-timeout=5 --execute=$sql
        if ($LASTEXITCODE -ne 0) {
            throw "建库失败，mysql 退出码 $LASTEXITCODE"
        }
        Write-Ok "数据库已就绪"
    } finally {
        Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    }
}

Write-Host ""
Write-Host "项目已生成" -ForegroundColor Green
Write-Host "  目录   : $target"
Write-Host "  应用名 : $Slug"
Write-Host "  数据库 : $Database"
Write-Host ""
Write-Host "下一步：" -ForegroundColor Cyan
Write-Host "  cd `"$target`""
Write-Host "  mvn spring-boot:run"
Write-Host "  打开 http://localhost:8080/admin  (admin / admin123)"
