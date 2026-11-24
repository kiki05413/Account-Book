# 本地記帳

一個只在 Android 手機本機運作的記帳 App，將中銀香港與工商銀行短信通知中的消費、轉賬、取現及手續費整理成記錄。港幣與人民幣分開按月統計，不做匯率換算；退款及撤銷通知不計入支出。

## 功能

- 依交易日期按月統計港幣與人民幣，並按類別列出金額。
- 自動記錄可辨識的銀行扣款；消費會按商戶關鍵字分配常見類別，轉賬、取現與手續費分開列示。
- 無法可靠辨識的扣款進入待確認清單；可手動新增、編輯與刪除記錄，也可管理自訂類別。
- 將全部記錄匯出為 CSV。

## 隱私與權限

- App 不宣告 `INTERNET` 或短信讀取權限，也不讀取短信收件箱。
- 自動記錄需要使用者在 Android 系統設定中授予「通知使用權」。這項系統授權可能讓服務收到其他 App 的通知，但程式只檢查目前預設短信 App 的通知，其他通知不保存。
- 可辨識的交易只保存必要欄位；待確認短信會先遮蔽帳戶資訊及餘額，再存入本機資料庫。
- Android 雲端備份與裝置轉移備份已停用。CSV 只會在使用者明確選擇匯出位置後產生。
- 開啟 App 時使用指紋或手機螢幕鎖驗證。

## 使用限制

只處理授權後收到的通知，不會回讀歷史短信。短信 App 必須顯示短信正文預覽；若正文被隱藏，App 無法解析。銀行短信格式變更或無法確認交易類型時，訊息會列入待確認，不會計入統計。部分 Android 廠牌可能需要將 App 設為允許背景執行。

## 建置

使用支援 Android Gradle Plugin 8.6.1 的 Android Studio 開啟此資料夾，安裝 JDK 17 與 Android SDK 35 後同步 Gradle 並建置 App。專案已附 Gradle Wrapper；在 Windows 可於專案根目錄執行 `.\gradlew.bat testDebugUnitTest assembleDebug`，其他平台執行 `./gradlew testDebugUnitTest assembleDebug`。Debug APK 會產生於 `app/build/outputs/apk/debug/app-debug.apk`。最低支援 Android 9（API 28）。
