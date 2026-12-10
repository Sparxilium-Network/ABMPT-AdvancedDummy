# 視窗圖示與標題

2026-12-10 ｜ 基於 commit：a2dc51f

## 使用者的決定
- 工作列的草方塊圖示換成本模組的圖示，避免和一般 Minecraft 搞混。
- 圖示用現有的模組圖示；標題加名稱與 MCP 狀態；設定內可關，預設開。

## 做法
- `WindowBrandMixin` 取消 `Window.setIcon(PackMetadataResources, IconSet)`，改用私有的 `setIcon(List)`（`WindowAccessor`）設定 `assets/abmpt-advanceddummy/icon.png`，並記下原版來源，關閉時可即時換回。
- `WindowTitleMixin` 在 `Minecraft.createTitle` 後加上 `· ABMPT Advanced Dummy` 與 `[MCP 執行中]`／`[MCP 模式]`；`WindowBrand.tick` 只在狀態改變時 `updateTitle`。
- 圖示在模組初始化前就設定，設定檔 `window.properties`（`brand`）透過 `Platform.configDir()` 延遲讀取。

## 實測
- 開、關兩種設定啟動後圖示與標題正確。
- 未驗證：遊戲中切換設定的即時效果、按右 Alt 時標題變化。

## 修改：顯示時機與自訂圖示（2026-12-10，基於 135e219）
- 使用者決定：四種時機（一律／MCP 執行中／只在 MCP 模式／關閉），預設一律；圖示和標題分開設定；自訂圖片「拖曳匯入」與「放進設定資料夾」兩種都做。
- `window.properties` 改為 `icon`、`title`；舊的 `brand` 讀成兩項相同。`MCP_RUNNING` 也包含 MCP 模式中。
- 自訂圖示存成 `config/abmpt-advanceddummy/custom-icon.png`：PNG、正方形、16–1024 像素、4 MB 以內；無效時寫 log 並用內建圖示。Minecraft 沒附 LWJGL 的檔案對話框，所以用拖曳（`Screen.onFilesDrop`，和原版資源包相同）與 `Blaze3D.openPath` 開資料夾。
- 設定畫面新增「視窗」分類（客戶端分類已經 8 列，放不下）。
- 實測：舊的 `brand=true` 讀成一律；放入 64x32 的圖片寫 log 並用內建圖示；放入 64x64 紅色方塊後一秒內工作列變成紅色；刪除後恢復；`icon=MCP_MODE`、`title=OFF` 啟動時工作列是草方塊、標題沒有後綴（MCP 有在執行）。
- 未驗證：設定畫面「視窗」分類的外觀與拖曳匯入（我無法對遊戲視窗拖曳檔案）、按右 Alt 進出 MCP 模式時圖示切換。
