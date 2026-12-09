# SPDX-License-Identifier: AGPL-3.0-or-later
#
# 開發用：建置模組並以離線帳號啟動 NeoForge 客戶端。
# 需要先用 NeoForge 官方安裝器安裝一次客戶端到 .mc/neoforge（不進版本控制）：
#   Set-Content .mc\neoforge\launcher_profiles.json '{"profiles":{}}'
#   java -jar <neoforge-installer.jar> --install-client .mc\neoforge
# 原版資源檔沿用 Fabric 開發環境的 .mc/assets（java tools/McDevSetup.java 26.3 --assets）。
#
# 用法：
#   .\tools\run-neoforge.ps1 [-Username AdvDummy] [-Server host:port] [-Port 3411] [-SkipBuild]
#
# 遊戲目錄是 run/neoforge/（不進版本控制）。本腳本會在該目錄的設定檔開啟 MCP（模組預設關閉）並寫入埠號，
# 預設 3411，避免和自己平常玩的遊戲（3410）衝突。

param(
    [string]$Username = "AdvDummy",
    [string]$Server = "",
    [int]$Port = 3411,
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$McVersion = "26.3"
$NeoVersion = "26.3.0.119"
$Install = Join-Path $Root ".mc/neoforge"
$Libraries = Join-Path $Install "libraries"
$VanillaJson = Join-Path $Install "versions/$McVersion/$McVersion.json"
$NeoJson = Join-Path $Install "versions/neoforge-$NeoVersion/neoforge-$NeoVersion.json"

Set-Location $Root
if (-not (Test-Path $NeoJson) -or -not (Test-Path $VanillaJson)) {
    throw "NeoForge $NeoVersion not installed in .mc/neoforge (see the header of this script)"
}

if (-not $SkipBuild) {
    mvn -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }
}

$RunDir = Join-Path $Root "run/neoforge"
$Mods = Join-Path $RunDir "mods"
New-Item -ItemType Directory -Force $Mods | Out-Null
Get-ChildItem $Mods -Filter "abmpt-advanceddummy-*.jar" | Remove-Item -Force
Copy-Item (Get-ChildItem "target" -Filter "abmpt-advanceddummy-*.jar" | Where-Object { $_.Name -notlike "*sources*" } | Select-Object -First 1).FullName $Mods

# 開發用客戶端一律開啟 MCP（模組預設關閉）並使用指定的埠；其他設定保留（token 由模組自己產生）
$CfgDir = Join-Path $RunDir "config/abmpt-advanceddummy"
$Cfg = Join-Path $CfgDir "config.properties"
New-Item -ItemType Directory -Force $CfgDir | Out-Null
if (Test-Path $Cfg) {
    $lines = @(Get-Content $Cfg | Where-Object { $_ -notmatch '^(port|mcpEnabled)=' })
    Set-Content $Cfg ($lines + "port=$Port" + "mcpEnabled=true")
} else {
    Set-Content $Cfg @("port=$Port", "mcpEnabled=true")
}

# 判斷函式庫規則是否允許 Windows
function Test-Allowed($lib) {
    if (-not $lib.rules) { return $true }
    $allowed = $false
    foreach ($r in $lib.rules) {
        $match = (-not $r.os) -or ($r.os.name -eq "windows")
        if ($match) { $allowed = ($r.action -eq "allow") }
    }
    return $allowed
}

# 執行期 classpath：原版 + NeoForge 版本檔列出的函式庫，再加上原版客戶端 jar
$Seen = @{}
$Cp = New-Object System.Collections.Generic.List[string]
foreach ($jsonFile in @($NeoJson, $VanillaJson)) {
    $json = Get-Content $jsonFile -Raw | ConvertFrom-Json
    foreach ($lib in $json.libraries) {
        if (-not (Test-Allowed $lib)) { continue }
        $art = $lib.downloads.artifact
        if (-not $art) { continue }
        if ($Seen.ContainsKey($lib.name)) { continue }
        $Seen[$lib.name] = $true
        $path = Join-Path $Libraries $art.path
        if (-not (Test-Path $path)) {
            # Fabric 開發環境的 .mc/repo 是同樣的 Maven 目錄結構
            $alt = Join-Path $Root ".mc/repo/$($art.path)"
            if (Test-Path $alt) { $path = $alt } else { throw "Missing library: $($lib.name)" }
        }
        $Cp.Add($path)
    }
}
$Cp.Add((Join-Path $Install "versions/$McVersion/$McVersion.jar"))
$Classpath = $Cp -join ";"

$Neo = Get-Content $NeoJson -Raw | ConvertFrom-Json
$Vanilla = Get-Content $VanillaJson -Raw | ConvertFrom-Json
$Natives = Join-Path $RunDir "natives"

# 離線帳號的 UUID：和伺服器一樣由名稱推導（OfflinePlayer:<name> 的 v3 UUID）
$md5 = [System.Security.Cryptography.MD5]::Create().ComputeHash([System.Text.Encoding]::UTF8.GetBytes("OfflinePlayer:$Username"))
$md5[6] = ($md5[6] -band 0x0f) -bor 0x30
$md5[8] = ($md5[8] -band 0x3f) -bor 0x80
$Uuid = -join ($md5 | ForEach-Object { $_.ToString("x2") })

# NeoForge 版本檔的 JVM 參數只有少數變數，這裡直接代換
$NeoJvm = @($Neo.arguments.jvm | ForEach-Object { $_ -replace '\$\{library_directory\}', $Libraries })

$JvmArgs = @(
    "-Xmx3G",
    "-XX:StackShadowPages=32",
    "--enable-native-access=ALL-UNNAMED",
    "-Djava.library.path=$Natives/java",
    "-Djna.tmpdir=$Natives/jna",
    "-Dorg.lwjgl.system.SharedLibraryExtractPath=$Natives/lwjgl",
    "-Dio.netty.native.workdir=$Natives/netty"
) + $NeoJvm + @(
    "-cp", $Classpath,
    $Neo.mainClass
)
$GameArgs = @(
    "--username", $Username,
    "--version", "neoforge-$NeoVersion",
    "--gameDir", $RunDir,
    "--assetsDir", (Join-Path $Root ".mc/assets"),
    "--assetIndex", $Vanilla.assetIndex.id,
    "--uuid", $Uuid,
    "--accessToken", "0",
    "--versionType", "release"
) + @($Neo.arguments.game)
if ($Server -ne "") { $GameArgs += @("--quickPlayMultiplayer", $Server) }

& java @JvmArgs @GameArgs
