# SPDX-License-Identifier: AGPL-3.0-or-later
#
# 開發用：建置模組並以離線帳號啟動 Minecraft 客戶端（Fabric），取代 Loom 的 runClient。
# 需要先執行一次：java tools/McDevSetup.java 26.3 --assets
#
# 用法：
#   .\tools\run-client.ps1 [-Username AdvDummy] [-Server host:port] [-SkipBuild]
#
# 遊戲目錄是 run/（不進版本控制）。模組放在 run/mods：本模組與 Fabric API 由本腳本更新，
# No Chat Reports 也由本腳本下載（固定版本、SHA-512 檢查）；其他模組可以自行放進去。

param(
    [string]$Username = "AdvDummy",
    [string]$Server = "",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$McVersion = "26.3"
$FabricApi = "net.fabricmc.fabric-api:fabric-api:0.169.0+26.3"

Set-Location $Root
if (-not (Test-Path ".mc/repo/com/mojang/minecraft-client/$McVersion")) {
    throw "Minecraft $McVersion not prepared. Run: java tools/McDevSetup.java $McVersion --assets"
}

if (-not $SkipBuild) {
    mvn -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }
}

$RunDir = Join-Path $Root "run"
$Mods = Join-Path $RunDir "mods"
New-Item -ItemType Directory -Force $Mods | Out-Null

# 本模組與 Fabric API
Get-ChildItem $Mods -Filter "abmpt-advanceddummy-*.jar" | Remove-Item -Force
Copy-Item (Get-ChildItem "target" -Filter "abmpt-advanceddummy-*.jar" | Where-Object { $_.Name -notlike "*sources*" } | Select-Object -First 1).FullName $Mods
mvn -q dependency:copy "-Dartifact=$FabricApi" "-DoutputDirectory=$Mods" -f tools/dev-client/pom.xml
if ($LASTEXITCODE -ne 0) { throw "Fabric API download failed" }

# No Chat Reports（Modrinth，固定版本並檢查 SHA-512）
$Ncr = Join-Path $Mods "NoChatReports-FABRIC-MC26.3-v2.21.3.jar"
$NcrUrl = "https://cdn.modrinth.com/data/qQyHxfxd/versions/e3GIS0Ep/NoChatReports-FABRIC-MC26.3-v2.21.3.jar"
$NcrSha512 = "bf0730ff3a9119c4addc97ac09aeda6f14a4c69d477a4f8fcec6cda178bdd1c438b2b165d064e1d0dc1a97ed2de6d1cf791f67446b66bd24544b95acdbf5d0b8"
if (-not (Test-Path $Ncr) -or (Get-FileHash $Ncr -Algorithm SHA512).Hash.ToLower() -ne $NcrSha512) {
    Invoke-WebRequest $NcrUrl -OutFile "$Ncr.part"
    if ((Get-FileHash "$Ncr.part" -Algorithm SHA512).Hash.ToLower() -ne $NcrSha512) {
        Remove-Item "$Ncr.part"
        throw "No Chat Reports SHA-512 mismatch"
    }
    Move-Item -Force "$Ncr.part" $Ncr
}

# 執行期 classpath（Fabric Loader + Minecraft + 函式庫，含目前平台的原生函式庫）
$CpFile = Join-Path $Root "target/dev-client-classpath.txt"
mvn -q dependency:build-classpath "-Dmdep.outputFile=$CpFile" -f tools/dev-client/pom.xml
if ($LASTEXITCODE -ne 0) { throw "Classpath resolution failed" }
$Classpath = (Get-Content $CpFile -Raw).Trim()

$AssetIndex = (Get-Content ".mc/versions/$McVersion.assets" -Raw).Trim()
$Natives = Join-Path $RunDir "natives"
# 離線帳號的 UUID：和伺服器一樣由名稱推導（OfflinePlayer:<name> 的 v3 UUID）
$md5 = [System.Security.Cryptography.MD5]::Create().ComputeHash([System.Text.Encoding]::UTF8.GetBytes("OfflinePlayer:$Username"))
$md5[6] = ($md5[6] -band 0x0f) -bor 0x30
$md5[8] = ($md5[8] -band 0x3f) -bor 0x80
$Uuid = -join ($md5 | ForEach-Object { $_.ToString("x2") })

$JvmArgs = @(
    "-Xmx3G",
    "-XX:StackShadowPages=32",
    "--enable-native-access=ALL-UNNAMED",
    "--add-exports", "java.base/jdk.internal.misc=ALL-UNNAMED",
    "-Djava.library.path=$Natives/java",
    "-Djna.tmpdir=$Natives/jna",
    "-Dorg.lwjgl.system.SharedLibraryExtractPath=$Natives/lwjgl",
    "-Dio.netty.native.workdir=$Natives/netty",
    "-Dfabric.gameVersion=$McVersion",
    "-cp", $Classpath,
    "net.fabricmc.loader.impl.launch.knot.KnotClient"
)
$GameArgs = @(
    "--username", $Username,
    "--version", $McVersion,
    "--gameDir", $RunDir,
    "--assetsDir", (Join-Path $Root ".mc/assets"),
    "--assetIndex", $AssetIndex,
    "--uuid", $Uuid,
    "--accessToken", "0",
    "--versionType", "release"
)
if ($Server -ne "") { $GameArgs += @("--quickPlayMultiplayer", $Server) }

& java @JvmArgs @GameArgs
