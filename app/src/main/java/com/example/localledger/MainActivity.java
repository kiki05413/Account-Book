package com.example.localledger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.Manifest;
import android.content.ComponentName;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import android.util.TypedValue;

import java.io.OutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class MainActivity extends Activity {
    private static final int EXPORT_REQUEST = 41;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 42;
    private static final int SUMMARY_IMAGE_REQUEST = 43;
    static final String ACTION_OPEN_HOME = "com.example.localledger.OPEN_HOME";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DecimalFormat MONEY_FORMAT =
            new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
    private LedgerDatabase database;
    private LinearLayout root;
    private YearMonth selectedMonth = YearMonth.now();
    private boolean refreshSettingsOnResume;
    private Bitmap pendingSummaryBitmap;
    private Bitmap summaryPreviewBitmap;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE);
        database = new LedgerDatabase(this);
        showHome();
        requestNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (refreshSettingsOnResume) {
            refreshSettingsOnResume = false;
            showSettings();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (ACTION_OPEN_HOME.equals(intent.getAction())) {
            refreshSettingsOnResume = false;
            showHome();
        }
    }

    @Override
    protected void onDestroy() {
        if (summaryPreviewBitmap != null && !summaryPreviewBitmap.isRecycled()) {
            summaryPreviewBitmap.recycle();
            summaryPreviewBitmap = null;
        }
        if (pendingSummaryBitmap != null && !pendingSummaryBitmap.isRecycled()) {
            pendingSummaryBitmap.recycle();
            pendingSummaryBitmap = null;
        }
        if (database != null) database.close();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        showHome();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == EXPORT_REQUEST && resultCode == RESULT_OK && data != null) {
            exportCsv(data.getData());
        } else if (requestCode == SUMMARY_IMAGE_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null
                    && pendingSummaryBitmap != null) {
                saveSummaryImage(data.getData());
            }
            if (pendingSummaryBitmap != null && !pendingSummaryBitmap.isRecycled()) {
                pendingSummaryBitmap.recycle();
            }
            pendingSummaryBitmap = null;
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
        }
    }

    private void showHome() {
        beginPage("本地記帳", false);
        addBody("港幣・人民幣分開管理，資料只保存在此裝置");

        LinearLayout monthCard = addPanel();
        LinearLayout monthRow = horizontal();
        Button previous = iconButton("‹");
        previous.setContentDescription("上一個月");
        previous.setOnClickListener(v -> {
            selectedMonth = selectedMonth.minusMonths(1);
            showHome();
        });
        monthRow.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView month = text(selectedMonth.format(DateTimeFormatter.ofPattern("yyyy 年 M 月")), 19);
        month.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        month.setGravity(Gravity.CENTER);
        monthRow.addView(month, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button next = iconButton("›");
        next.setContentDescription("下一個月");
        next.setOnClickListener(v -> {
            selectedMonth = selectedMonth.plusMonths(1);
            showHome();
        });
        monthRow.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        monthCard.addView(monthRow);

        long start = monthStart(selectedMonth);
        long end = monthStart(selectedMonth.plusMonths(1));
        addSectionTitle("本月支出");
        LinearLayout summaryRow = horizontal();
        summaryRow.addView(summaryCard("港幣 HKD", "HKD",
                database.total("HKD", start, end), R.color.ledger_green_soft),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View gap = new View(this);
        summaryRow.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
        summaryRow.addView(summaryCard("人民幣 CNY", "CNY",
                database.total("CNY", start, end), R.color.ledger_gold_soft),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(summaryRow);

        addSectionTitle("類別統計");
        List<LedgerDatabase.CategoryTotal> categoryTotals = database.categoryTotals(start, end);
        LinearLayout categoryPanel = addPanel();
        if (categoryTotals.isEmpty()) {
            addEmptyState(categoryPanel, "這個月還沒有記錄", "新增一筆帳目，月度概覽就會顯示在這裡。");
        } else {
            for (int i = 0; i < categoryTotals.size(); i++) {
                LedgerDatabase.CategoryTotal total = categoryTotals.get(i);
                addKeyValueRow(categoryPanel, total.category + " · " + currencyName(total.currency),
                        money(total.amountMinor), i < categoryTotals.size() - 1,
                        () -> showTransactions(total.category, total.currency));
            }
        }

        addSectionTitle("快速操作");
        addActionGrid(
                new String[]{"記錄明細", "待確認短信", "新增記錄", "設定與匯出",
                        "搜尋商戶／商品", "分享消費總結"},
                new Runnable[]{this::showTransactions, this::showPending,
                        () -> editEntry(null, -1), this::showSettings,
                        () -> showSearch(""), this::showSummaryChooser});
    }

    private void showTransactions() {
        showTransactions(null, null);
    }

    private void showTransactions(String categoryFilter, String currencyFilter) {
        boolean filtered = categoryFilter != null && currencyFilter != null;
        beginPage(filtered ? categoryFilter + "記錄" : "記錄明細", true);
        if (filtered) {
            addBody(selectedMonth.format(DateTimeFormatter.ofPattern("yyyy 年 M 月"))
                    + " · " + categoryFilter + " · " + currencyName(currencyFilter));
        }
        addPrimaryAction("＋  新增記錄", () -> editEntry(null, -1));
        long start = monthStart(selectedMonth);
        long end = monthStart(selectedMonth.plusMonths(1));
        List<LedgerDatabase.Entry> entries = database.transactions(start, end);
        int visibleCount = 0;
        for (LedgerDatabase.Entry entry : entries) {
            if (filtered && (!categoryFilter.equals(entry.category)
                    || !currencyFilter.equals(entry.currency))) continue;
            visibleCount++;
            addTransactionCard(entry);
        }
        if (visibleCount == 0) {
            LinearLayout empty = addPanel();
            addEmptyState(empty, "沒有符合的記錄",
                    filtered ? "這個月份沒有此類別的記錄。" : "本月新增的消費和轉賬會顯示在這裡。");
        }
    }

    private void addTransactionCard(LedgerDatabase.Entry entry) {
        LinearLayout card = addPanel();
        LinearLayout row = horizontal();
        TextView merchant = text(entry.merchant, 17);
        merchant.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(merchant, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView amount = text(currencySymbol(entry.currency) + money(entry.amountMinor), 17);
        amount.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        amount.setTextColor(color(R.color.ledger_green_dark));
        row.addView(amount);
        card.addView(row);

        LinearLayout metadata = horizontal();
        TextView tag = chip(typeName(entry.type) + " · " + entry.category);
        metadata.addView(tag, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView date = text(formatDateTime(entry.transactionAt), 13);
        date.setTextColor(color(R.color.ledger_muted));
        metadata.addView(date);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(8);
        card.addView(metadata, metaParams);
        TextView source = text(entry.bank, 12);
        source.setTextColor(color(R.color.ledger_muted));
        card.addView(source);
        card.setOnClickListener(v -> editEntry(entry, -1));
    }

    private void showSearch(String initialQuery) {
        beginPage("搜尋消費", true);
        addBody("搜尋已保存的商戶／對象、類別與交易來源；只列出消費，金額按幣種分開。");
        EditText searchField = field("輸入商戶或商品關鍵字", InputType.TYPE_CLASS_TEXT);
        searchField.setText(initialQuery);
        addField(root, "關鍵字", searchField);
        addPrimaryAction("搜尋", () -> {
            String query = searchField.getText().toString().trim();
            if (query.isEmpty()) {
                searchField.setError("請輸入商戶或商品關鍵字");
                return;
            }
            showSearch(query);
        });

        if (initialQuery.isEmpty()) {
            LinearLayout hint = addPanel();
            addEmptyState(hint, "搜尋商戶或商品", "例如輸入商戶名稱、類別或銀行名稱。");
            return;
        }

        List<LedgerDatabase.Entry> matches = database.searchExpenses(initialQuery);
        addSectionTitle("「" + initialQuery + "」的消費");
        if (matches.isEmpty()) {
            LinearLayout empty = addPanel();
            addEmptyState(empty, "沒有符合的消費記錄", "可試試較短的商戶或商品關鍵字。");
            return;
        }
        long hkd = 0;
        long cny = 0;
        for (LedgerDatabase.Entry entry : matches) {
            if ("HKD".equals(entry.currency)) hkd += entry.amountMinor;
            else if ("CNY".equals(entry.currency)) cny += entry.amountMinor;
        }
        LinearLayout totals = addPanel();
        addKeyValueRow(totals, "港幣消費總額", "HK$ " + money(hkd), true);
        addKeyValueRow(totals, "人民幣消費總額", "¥ " + money(cny), true);
        addKeyValueRow(totals, "消費筆數", String.valueOf(matches.size()) + " 筆", false);
        addSectionTitle("消費明細");
        for (LedgerDatabase.Entry entry : matches) addTransactionCard(entry);
    }

    private void showSummaryChooser() {
        beginPage("消費總結", true);
        addBody("選擇日期、週或月份查看支出摘要；港幣與人民幣分開統計，不作匯率換算。");
        addActionGrid(
                new String[]{"本日消費總結", "本週消費總結", "本月消費總結"},
                new Runnable[]{
                        () -> showSummary(SummaryPeriod.dayContaining(LocalDate.now())),
                        () -> showSummary(SummaryPeriod.weekContaining(LocalDate.now())),
                        () -> showSummary(SummaryPeriod.monthContaining(LocalDate.now()))
                });
    }

    private void showSummary(SummaryPeriod period) {
        beginPage(period.displayTitle(), true);
        LinearLayout periodPanel = addPanel();
        LinearLayout navigation = horizontal();
        Button previous = iconButton("‹");
        previous.setContentDescription("上一個期間");
        previous.setOnClickListener(v -> showSummary(period.previous()));
        navigation.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView range = text(period.rangeLabel(), 16);
        range.setGravity(Gravity.CENTER);
        range.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        navigation.addView(range, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button next = iconButton("›");
        next.setContentDescription("下一個期間");
        next.setOnClickListener(v -> showSummary(period.next()));
        navigation.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        periodPanel.addView(navigation);

        ZoneId zone = ZoneId.systemDefault();
        long start = period.startMillis(zone);
        long end = period.endMillis(zone);
        SummaryPeriod previousPeriod = period.previous();
        long previousStart = previousPeriod.startMillis(zone);
        long previousEnd = previousPeriod.endMillis(zone);
        List<LedgerDatabase.Entry> expenses = database.expenses(start, end);
        List<LedgerDatabase.Entry> previousExpenses = database.expenses(previousStart, previousEnd);
        summaryPreviewBitmap = createSummaryBitmap(period, expenses, previousExpenses);
        ImageView preview = new ImageView(this);
        preview.setImageBitmap(summaryPreviewBitmap);
        preview.setAdjustViewBounds(true);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setContentDescription(period.displayTitle() + "圖片預覽");
        LinearLayout.LayoutParams previewParams = wrapMatch();
        previewParams.bottomMargin = dp(12);
        root.addView(preview, previewParams);
        addPrimaryAction("分享總結圖片",
                () -> shareSummaryImage(period, expenses, previousExpenses));
        addAction("下載總結圖片",
                () -> chooseSummaryImageLocation(period, expenses, previousExpenses));
    }

    private Bitmap createSummaryBitmap(SummaryPeriod period, List<LedgerDatabase.Entry> expenses,
                                       List<LedgerDatabase.Entry> previousExpenses) {
        return SummaryImageRenderer.render(period.imageTitle(), period.comparisonLabel(),
                expenses, previousExpenses, period.days());
    }

    private void shareSummaryImage(SummaryPeriod period, List<LedgerDatabase.Entry> expenses,
                                   List<LedgerDatabase.Entry> previousExpenses) {
        File directory = new File(getCacheDir(), "summary-shares");
        if (!directory.exists() && !directory.mkdirs()) {
            Toast.makeText(this, "無法建立分享圖片", Toast.LENGTH_LONG).show();
            return;
        }
        File image = new File(directory, UUID.randomUUID().toString() + ".png");
        Bitmap bitmap = createSummaryBitmap(period, expenses, previousExpenses);
        try (FileOutputStream output = new FileOutputStream(image)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("無法編碼圖片");
            }
        } catch (IOException exception) {
            image.delete();
            Toast.makeText(this, "建立分享圖片失敗：" + exception.getMessage(), Toast.LENGTH_LONG).show();
            return;
        } finally {
            bitmap.recycle();
        }

        Uri imageUri = SummaryImageProvider.uriFor(this, image);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, imageUri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newUri(getContentResolver(), "消費總結", imageUri));
        startActivity(Intent.createChooser(send, "分享消費總結"));
    }

    private void chooseSummaryImageLocation(SummaryPeriod period, List<LedgerDatabase.Entry> expenses,
                                            List<LedgerDatabase.Entry> previousExpenses) {
        pendingSummaryBitmap = createSummaryBitmap(period, expenses, previousExpenses);
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/png");
        intent.putExtra(Intent.EXTRA_TITLE, "消費總結_" + period.startDate + ".png");
        startActivityForResult(intent, SUMMARY_IMAGE_REQUEST);
    }

    private void saveSummaryImage(Uri uri) {
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException("無法建立圖片檔案");
            if (!pendingSummaryBitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("無法編碼圖片");
            }
            Toast.makeText(this, "總結圖片已下載", Toast.LENGTH_SHORT).show();
        } catch (IOException exception) {
            Toast.makeText(this, "下載圖片失敗：" + exception.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showPending() {
        beginPage("待確認短信", true);
        addBody("無法確認的通知已遮蔽敏感資料，只保存在本機，不會自動計入支出。");
        List<LedgerDatabase.Pending> items = database.pendingItems();
        if (items.isEmpty()) {
            LinearLayout empty = addPanel();
            addEmptyState(empty, "目前沒有待確認項目", "收到無法可靠辨識的財務通知時，會列在這裡。");
        }
        for (LedgerDatabase.Pending item : items) {
            LinearLayout card = addPanel();
            TextView subtitle = text(item.bank + "  ·  " + formatDateTime(item.receivedAt), 13);
            subtitle.setTextColor(color(R.color.ledger_muted));
            card.addView(subtitle);
            TextView message = text(item.message, 15);
            LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            messageParams.topMargin = dp(8);
            card.addView(message, messageParams);
            Button create = secondaryButton("手動建立記錄");
            create.setOnClickListener(v -> editEntry(null, item.id));
            card.addView(create, wrapMatch());
            Button discard = textButton("忽略此通知");
            discard.setOnClickListener(v -> {
                database.deletePending(item.id);
                showPending();
            });
            card.addView(discard, wrapMatch());
        }
    }

    private void showSettings() {
        beginPage("設定與匯出", true);
        String smsPackage = Telephony.Sms.getDefaultSmsPackage(this);
        addSectionTitle("通知診斷");
        LinearLayout diagnostics = addPanel();
        addKeyValueRow(diagnostics, "通知使用權", hasNotificationAccess() ? "已授權" : "未授權", true);
        addKeyValueRow(diagnostics, "服務連線回報", MonitoringState.isConnected(this)
                ? "最近回報已連線" : "未連線／尚無記錄", true);
        addKeyValueRow(diagnostics, "最後連線時間", formatLastSeen(MonitoringState.lastConnected(this)), true);
        addKeyValueRow(diagnostics, "最近收到任何通知", formatLastSeen(
                MonitoringState.lastNotificationCallback(this)), true);
        addKeyValueRow(diagnostics, "預設短信 App", smsPackage == null ? "未設定" : smsPackage, true);
        addKeyValueRow(diagnostics, "最近短信通知", formatLastSeen(MonitoringState.lastSms(this)), true);
        addKeyValueRow(diagnostics, "最近八達通通知", formatLastSeen(MonitoringState.lastOctopus(this)), true);
        addKeyValueRow(diagnostics, "成功通知", notificationsEnabled() ? "已開啟" : "未開啟", false);
        addBody(diagnostics, "只檢查預設短信 App 的財務通知及八達通通知；其他 App 通知不保存。格式未知的內容會先遮蔽敏感資料，再放入待確認。");
        addBody(diagnostics, "服務連線狀態是最後回報值；若時間較舊，請重新開啟通知使用權設定，或重新啟動手機。");
        if (smsPackage == null) {
            addBody(diagnostics, "銀行短信無法記錄：手機目前未設定預設短信 App。請選擇平常收短信的 App；本地記帳不需要、也不應設為預設短信 App。");
            addAction(diagnostics, "設定預設短信 App", this::openDefaultSmsSettings);
        } else {
            addAction(diagnostics, "檢查短信 App 通知與正文設定",
                    () -> openAppNotificationSettings(smsPackage));
        }
        addAction(diagnostics, "開啟通知使用權設定", () -> {
            refreshSettingsOnResume = true;
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        });
        addAction(diagnostics, "開啟通知顯示權限設定", this::requestNotificationPermission);

        addSectionTitle("背景執行");
        LinearLayout background = addPanel();
        addBody(background, "MagicOS 可能暫停背景通知監聽。請在「設定 → 電池 → 應用程式啟動管理」允許本地記帳自動啟動、關聯啟動及背景活動。不同版本設定名稱可能不同。");
        addBody(background, "通知服務由 Android 管理；App 不使用常駐前景服務，也無法保證系統永不暫停。");
        addAction(background, "開啟本 App 系統設定", () -> {
            refreshSettingsOnResume = true;
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });

        addSectionTitle("資料與隱私");
        LinearLayout data = addPanel();
        addBody(data, "資料只存在此手機，系統雲端備份已停用。App 不要求解鎖；任何能操作手機的人都可以查看記錄。");
        addBody(data, "成功通知包含交易明細，鎖定畫面會隱藏內容。請在系統設定允許通知，並開啟短信正文預覽。");
        addAction(data, "管理消費類別", this::showCategories);
        addAction(data, "匯出全部記錄為 CSV", this::startCsvExport);
    }

    private void openDefaultSmsSettings() {
        refreshSettingsOnResume = true;
        startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }

    private void openAppNotificationSettings(String packageName) {
        refreshSettingsOnResume = true;
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName);
        startActivity(intent);
    }

    private void showCategories() {
        beginPage("管理類別", true);
        addPrimaryAction("＋  新增類別", () -> categoryDialog(null));
        for (String category : database.categories()) {
            boolean builtIn = LedgerDatabase.isDefaultCategory(category);
            LinearLayout item = addPanel();
            TextView name = text(category, 16);
            name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            item.addView(name);
            TextView hint = text(builtIn ? "內建類別" : "點擊修改 · 長按刪除", 13);
            hint.setTextColor(color(R.color.ledger_muted));
            item.addView(hint);
            item.setOnClickListener(v -> {
                if (builtIn) Toast.makeText(this, "內建類別不可改名", Toast.LENGTH_SHORT).show();
                else categoryDialog(category);
            });
            item.setOnLongClickListener(v -> {
                if (!builtIn) {
                    new AlertDialog.Builder(this).setTitle("刪除類別")
                            .setMessage("刪除後，使用此類別的記錄會改歸「其他」。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("刪除", (dialog, which) -> {
                                database.deleteCategory(category);
                                showCategories();
                            }).show();
                } else Toast.makeText(this, "內建類別不可刪除", Toast.LENGTH_SHORT).show();
                return true;
            });
        }
        addBody("可新增、改名及刪除自訂類別；內建類別會保留。");
    }

    private void categoryDialog(String oldName) {
        if (oldName != null && LedgerDatabase.isDefaultCategory(oldName)) {
            Toast.makeText(this, "內建類別不可改名", Toast.LENGTH_SHORT).show();
            return;
        }
        EditText input = field("類別名稱", InputType.TYPE_CLASS_TEXT);
        if (oldName != null) input.setText(oldName);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(oldName == null ? "新增類別" : "修改類別")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("儲存", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                input.setError("請輸入類別名稱");
                return;
            }
            if (oldName == null) {
                if (!database.addCategory(name)) {
                    input.setError("類別已存在");
                    return;
                }
            } else if (!oldName.equals(name)) {
                if (database.categories().contains(name)) {
                    input.setError("類別已存在");
                    return;
                }
                database.renameCategory(oldName, name);
            }
            dialog.dismiss();
            showCategories();
        }));
        dialog.show();
    }

    private void editEntry(LedgerDatabase.Entry existing, long pendingId) {
        LinearLayout form = vertical();
        EditText amount = field("金額，例如 25.50", InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText merchant = field("商戶／對象", InputType.TYPE_CLASS_TEXT);
        EditText date = field("日期 yyyy-MM-dd", InputType.TYPE_CLASS_DATETIME);
        Spinner currency = spinner(new String[]{"HKD 港幣", "CNY 人民幣"});
        Spinner type = spinner(new String[]{"消費", "轉賬", "取現", "手續費", "八達通加值"});
        Spinner category = spinner(database.categories().toArray(new String[0]));
        if (existing != null) {
            amount.setText(money(existing.amountMinor));
            merchant.setText(existing.merchant);
            date.setText(formatDate(existing.transactionAt));
            currency.setSelection(existing.currency.equals("CNY") ? 1 : 0);
            type.setSelection(typePosition(existing.type));
            category.setSelection(Math.max(0, database.categories().indexOf(existing.category)));
        } else {
            date.setText(LocalDate.now().format(DATE_FORMAT));
            if (pendingId >= 0) merchant.setText("");
        }
        addField(form, "金額", amount);
        addField(form, "商戶／對象", merchant);
        addField(form, "日期", date);
        if (existing != null) addBody(form, "只修改日期，原本的時分會保留。");
        addField(form, "幣種", currency);
        addField(form, "類型", type);
        addField(form, "類別", category);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "新增記錄" : "編輯記錄")
                .setView(form)
                .setNegativeButton("取消", null)
                .setPositiveButton("儲存", null);
        if (existing != null) builder.setNeutralButton("刪除", null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                try {
                    long cents = new java.math.BigDecimal(amount.getText().toString().trim())
                            .setScale(2).movePointRight(2).longValueExact();
                    if (cents <= 0) throw new IllegalArgumentException();
                    LocalDate localDate = LocalDate.parse(date.getText().toString().trim(), DATE_FORMAT);
                    long timestamp = existing == null
                            ? localDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            : TransactionDateTime.onDatePreservingTime(
                                    localDate, existing.transactionAt, ZoneId.systemDefault());
                    String typeValue = typeValue(type.getSelectedItemPosition());
                    String categoryValue = category.getSelectedItem().toString();
                    String currencyValue = currency.getSelectedItemPosition() == 0 ? "HKD" : "CNY";
                    String merchantValue = merchant.getText().toString().trim();
                    if (merchantValue.isEmpty()) merchantValue = "未提供商戶";
                    if (existing == null) {
                        if (database.addTransaction("手動", currencyValue, typeValue, categoryValue,
                                merchantValue, cents, timestamp)) {
                            LedgerNotifications.showSaved(this, "手動", currencyValue, cents, merchantValue);
                        }
                    } else {
                        existing.currency = currencyValue;
                        existing.type = typeValue;
                        existing.category = categoryValue;
                        existing.merchant = merchantValue;
                        existing.amountMinor = cents;
                        existing.transactionAt = timestamp;
                        database.updateTransaction(existing);
                    }
                    if (pendingId >= 0) database.deletePending(pendingId);
                    dialog.dismiss();
                    showHome();
                } catch (RuntimeException exception) {
                    amount.setError("請確認金額與日期格式");
                }
            });
            if (existing != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                        new AlertDialog.Builder(this).setTitle("刪除此記錄？")
                                .setNegativeButton("取消", null)
                                .setPositiveButton("刪除", (confirmation, which) -> {
                                    database.deleteTransaction(existing.id);
                                    dialog.dismiss();
                                    showHome();
                                }).show());
            }
        });
        dialog.show();
    }

    private void startCsvExport() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/csv");
        intent.putExtra(Intent.EXTRA_TITLE, "本地記帳.csv");
        startActivityForResult(intent, EXPORT_REQUEST);
    }

    private void exportCsv(Uri uri) {
        if (uri == null) return;
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IllegalStateException("無法建立匯出檔案");
            StringBuilder csv = new StringBuilder("\uFEFF日期時間,銀行,類型,類別,幣種,金額,商戶或對象\r\n");
            for (LedgerDatabase.Entry entry : database.transactions(null, null)) {
                csv.append(csv(formatDateTime(entry.transactionAt))).append(',')
                        .append(csv(entry.bank)).append(',')
                        .append(csv(typeName(entry.type))).append(',')
                        .append(csv(entry.category)).append(',')
                        .append(csv(entry.currency)).append(',')
                        .append(csv(money(entry.amountMinor))).append(',')
                        .append(csv(entry.merchant)).append("\r\n");
            }
            output.write(csv.toString().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, "CSV 已匯出", Toast.LENGTH_SHORT).show();
        } catch (Exception exception) {
            Toast.makeText(this, "匯出失敗：" + exception.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String csv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private boolean hasNotificationAccess() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return manager != null && manager.isNotificationListenerAccessGranted(
                new ComponentName(this, SmsNotificationListener.class));
    }

    private boolean notificationsEnabled() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    private void beginPage(String title, boolean showBack) {
        root = vertical();
        root.setPadding(dp(20), dp(14), dp(20), dp(24));
        root.setBackgroundColor(color(R.color.ledger_background));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                view.setPadding(dp(20) + bars.left, dp(14) + bars.top,
                        dp(20) + bars.right, dp(24) + bars.bottom);
            }
            return insets;
        });
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        if (summaryPreviewBitmap != null) {
            if (!summaryPreviewBitmap.isRecycled()) summaryPreviewBitmap.recycle();
            summaryPreviewBitmap = null;
        }
        if (showBack) {
            Button back = secondaryButton("‹  返回");
            back.setOnClickListener(v -> showHome());
            root.addView(back, wrapMatch());
        }
        TextView heading = text(title, 24);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(color(R.color.ledger_green_dark));
        heading.setPadding(0, dp(10), 0, dp(2));
        root.addView(heading);
    }

    private void addAction(String label, Runnable action) {
        Button actionButton = secondaryButton(label);
        actionButton.setOnClickListener(v -> action.run());
        root.addView(actionButton, wrapMatch());
    }

    private void addPrimaryAction(String label, Runnable action) {
        Button actionButton = button(label);
        actionButton.setOnClickListener(v -> action.run());
        root.addView(actionButton, wrapMatch());
    }

    private void addSectionTitle(String value) {
        TextView title = text(value, 18);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(0, dp(22), 0, dp(10));
        root.addView(title);
    }

    private void addBody(String value) {
        TextView body = text(value, 14);
        body.setTextColor(color(R.color.ledger_muted));
        body.setPadding(0, dp(4), 0, dp(8));
        root.addView(body);
    }

    private void addBody(LinearLayout container, String value) {
        TextView body = text(value, 14);
        body.setTextColor(color(R.color.ledger_muted));
        LinearLayout.LayoutParams params = wrapMatch();
        params.topMargin = dp(8);
        container.addView(body, params);
    }

    private void addAction(LinearLayout container, String label, Runnable action) {
        Button actionButton = secondaryButton(label);
        actionButton.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = wrapMatch();
        params.topMargin = dp(10);
        container.addView(actionButton, params);
    }

    private LinearLayout addPanel() {
        LinearLayout panel = vertical();
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setBackground(rounded(color(R.color.ledger_card), dp(20),
                color(R.color.ledger_outline), dp(1)));
        panel.setElevation(dp(2));
        LinearLayout.LayoutParams params = wrapMatch();
        params.bottomMargin = dp(12);
        root.addView(panel, params);
        return panel;
    }

    private View summaryCard(String label, String currency, long amountMinor, int backgroundColor) {
        LinearLayout card = vertical();
        card.setPadding(dp(15), dp(15), dp(12), dp(16));
        card.setBackground(rounded(color(backgroundColor), dp(20), Color.TRANSPARENT, 0));
        TextView title = text(label, 13);
        title.setTextColor(color(R.color.ledger_muted));
        card.addView(title);
        TextView amount = text(currencySymbol(currency) + money(amountMinor), 20);
        amount.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        amount.setTextColor(color(R.color.ledger_green_dark));
        LinearLayout.LayoutParams params = wrapMatch();
        params.topMargin = dp(8);
        card.addView(amount, params);
        return card;
    }

    private void addKeyValueRow(LinearLayout container, String label, String value, boolean divider) {
        addKeyValueRow(container, label, value, divider, null);
    }

    private void addKeyValueRow(LinearLayout container, String label, String value,
                                boolean divider, Runnable action) {
        LinearLayout row = horizontal();
        TextView left = text(label, 14);
        left.setTextColor(color(R.color.ledger_muted));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView right = text(value, 15);
        right.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(right);
        if (action != null) {
            TextView arrow = text("›", 22);
            arrow.setTextColor(color(R.color.ledger_muted));
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            arrowParams.leftMargin = dp(8);
            row.addView(arrow, arrowParams);
            row.setContentDescription("查看" + label + "記錄");
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            row.setOnClickListener(v -> action.run());
        }
        container.addView(row, wrapMatch());
        if (divider) {
            View separator = new View(this);
            separator.setBackgroundColor(color(R.color.ledger_outline));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            params.topMargin = dp(11);
            params.bottomMargin = dp(11);
            container.addView(separator, params);
        }
    }

    private void addEmptyState(LinearLayout container, String title, String subtitle) {
        TextView emptyTitle = text(title, 17);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        container.addView(emptyTitle, wrapMatch());
        TextView emptySubtitle = text(subtitle, 14);
        emptySubtitle.setGravity(Gravity.CENTER);
        emptySubtitle.setTextColor(color(R.color.ledger_muted));
        LinearLayout.LayoutParams params = wrapMatch();
        params.topMargin = dp(7);
        container.addView(emptySubtitle, params);
    }

    private void addActionGrid(String[] labels, Runnable[] actions) {
        for (int i = 0; i < labels.length; i += 2) {
            LinearLayout row = horizontal();
            for (int column = 0; column < 2 && i + column < labels.length; column++) {
                final int index = i + column;
                Button tile = secondaryButton(labels[index]);
                tile.setMinHeight(dp(62));
                tile.setOnClickListener(v -> actions[index].run());
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                params.setMargins(column == 0 ? 0 : dp(7), dp(3), column == 0 ? dp(7) : 0, dp(3));
                row.addView(tile, params);
            }
            root.addView(row, wrapMatch());
        }
    }

    private TextView chip(String label) {
        TextView view = text(label, 12);
        view.setTextColor(color(R.color.ledger_green_dark));
        view.setPadding(dp(10), dp(5), dp(10), dp(5));
        view.setBackground(rounded(color(R.color.ledger_green_soft), dp(20), Color.TRANSPARENT, 0));
        return view;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView text(String value, int sizeSp) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color(R.color.ledger_ink));
        return view;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setMinHeight(dp(48));
        button.setPadding(dp(16), dp(10), dp(16), dp(10));
        button.setBackground(rounded(color(R.color.ledger_green), dp(16), Color.TRANSPARENT, 0));
        button.setTextColor(Color.WHITE);
        return button;
    }

    private Button secondaryButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setMinHeight(dp(48));
        button.setPadding(dp(14), dp(9), dp(14), dp(9));
        button.setBackground(rounded(color(R.color.ledger_green_soft), dp(16),
                color(R.color.ledger_outline), dp(1)));
        button.setTextColor(color(R.color.ledger_green_dark));
        return button;
    }

    private Button textButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setTextColor(color(R.color.ledger_muted));
        button.setBackgroundColor(Color.TRANSPARENT);
        return button;
    }

    private Button iconButton(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25);
        button.setTextColor(color(R.color.ledger_green_dark));
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setPadding(0, 0, 0, dp(3));
        button.setBackground(rounded(color(R.color.ledger_green_soft), dp(16), Color.TRANSPARENT, 0));
        return button;
    }

    private EditText field(String hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setInputType(inputType);
        field.setTextColor(color(R.color.ledger_ink));
        field.setHintTextColor(color(R.color.ledger_muted));
        field.setPadding(dp(14), dp(11), dp(14), dp(11));
        field.setBackground(rounded(color(R.color.ledger_card), dp(14),
                color(R.color.ledger_outline), dp(1)));
        return field;
    }

    private Spinner spinner(String[] options) {
        Spinner spinner = new Spinner(this);
        spinner.setPadding(dp(10), dp(8), dp(10), dp(8));
        spinner.setBackground(rounded(color(R.color.ledger_card), dp(14),
                color(R.color.ledger_outline), dp(1)));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    private void addField(LinearLayout form, String label, View field) {
        TextView title = text(label, 13);
        title.setTextColor(color(R.color.ledger_muted));
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(dp(4), dp(8), 0, dp(2));
        form.addView(title);
        LinearLayout.LayoutParams params = wrapMatch();
        params.bottomMargin = dp(4);
        form.addView(field, params);
    }

    private GradientDrawable rounded(int fillColor, int radius, int strokeColor, int strokeWidth) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) drawable.setStroke(strokeWidth, strokeColor);
        return drawable;
    }

    private int color(int resource) {
        return getResources().getColor(resource);
    }

    private LinearLayout.LayoutParams wrapMatch() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private long monthStart(YearMonth month) {
        return month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private String formatDate(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().format(DATE_FORMAT);
    }

    private String formatDateTime(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DATE_TIME_FORMAT);
    }

    private String formatLastSeen(long millis) {
        return millis <= 0 ? "尚未收到" : formatDateTime(millis);
    }

    private String money(long minorUnits) {
        return MONEY_FORMAT.format(minorUnits / 100.0);
    }

    private String currencyName(String currency) {
        return currency.equals("HKD") ? "港幣" : "人民幣";
    }

    private String currencySymbol(String currency) {
        return currency.equals("HKD") ? "HK$ " : "¥ ";
    }

    private String typeName(String type) {
        switch (type) {
            case BankSmsParser.TRANSFER: return "轉賬";
            case BankSmsParser.WITHDRAWAL: return "取現";
            case BankSmsParser.FEE: return "手續費";
            case BankSmsParser.OCTOPUS_TOPUP: return "八達通加值";
            default: return "消費";
        }
    }

    private String typeValue(int position) {
        switch (position) {
            case 1: return BankSmsParser.TRANSFER;
            case 2: return BankSmsParser.WITHDRAWAL;
            case 3: return BankSmsParser.FEE;
            case 4: return BankSmsParser.OCTOPUS_TOPUP;
            default: return BankSmsParser.EXPENSE;
        }
    }

    private int typePosition(String type) {
        if (type.equals(BankSmsParser.TRANSFER)) return 1;
        if (type.equals(BankSmsParser.WITHDRAWAL)) return 2;
        if (type.equals(BankSmsParser.FEE)) return 3;
        if (type.equals(BankSmsParser.OCTOPUS_TOPUP)) return 4;
        return 0;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
