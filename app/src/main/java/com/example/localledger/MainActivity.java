package com.example.localledger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;

import java.io.OutputStream;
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
import java.util.concurrent.Executor;

public final class MainActivity extends Activity {
    private static final int EXPORT_REQUEST = 41;
    private static final int DEVICE_CREDENTIAL_REQUEST = 42;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DecimalFormat MONEY_FORMAT =
            new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
    private LedgerDatabase database;
    private LinearLayout root;
    private YearMonth selectedMonth = YearMonth.now();
    private boolean unlocked;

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
        unlocked = false;
        showHome();
        requestUnlock();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (unlocked && hasBeenPaused) {
            hasBeenPaused = false;
            unlocked = false;
            requestUnlock();
        } else if (root != null && unlocked) {
            showHome();
        }
    }

    private boolean hasBeenPaused;

    @Override
    protected void onPause() {
        super.onPause();
        if (unlocked) hasBeenPaused = true;
    }

    @Override
    protected void onDestroy() {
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
        if (requestCode == DEVICE_CREDENTIAL_REQUEST) {
            unlocked = resultCode == RESULT_OK;
            if (unlocked) showHome();
            else showLockedMessage();
        } else if (requestCode == EXPORT_REQUEST && resultCode == RESULT_OK && data != null) {
            exportCsv(data.getData());
        }
    }

    private void requestUnlock() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            int authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("解鎖本地記帳")
                    .setSubtitle("使用指紋或手機螢幕鎖驗證")
                    .setAllowedAuthenticators(authenticators)
                    .build();
            Executor executor = command -> new Handler(Looper.getMainLooper()).post(command);
            prompt.authenticate(new CancellationSignal(), executor,
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            unlocked = true;
                            showHome();
                        }

                        @Override
                        public void onAuthenticationError(int errorCode, CharSequence errString) {
                            unlocked = false;
                            showLockedMessage();
                        }
                    });
            return;
        }

        KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (keyguard != null && keyguard.isDeviceSecure()) {
            Intent credential = keyguard.createConfirmDeviceCredentialIntent(
                    "解鎖本地記帳", "使用手機螢幕鎖驗證");
            if (credential != null) {
                startActivityForResult(credential, DEVICE_CREDENTIAL_REQUEST);
                return;
            }
        }
        unlocked = false;
        showLockedMessage();
    }

    private void showLockedMessage() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        TextView message = text("請先設定手機螢幕鎖，才能使用本地記帳。", 18);
        root.addView(message);
        Button retry = button("重新驗證");
        retry.setOnClickListener(v -> requestUnlock());
        root.addView(retry);
        setContentView(root);
    }

    private void showHome() {
        if (!unlocked) {
            if (root == null) showLockedMessage();
            return;
        }
        beginPage("本地記帳", false);

        LinearLayout monthRow = horizontal();
        Button previous = button("‹");
        previous.setOnClickListener(v -> {
            selectedMonth = selectedMonth.minusMonths(1);
            showHome();
        });
        monthRow.addView(previous, new LinearLayout.LayoutParams(dp(54), dp(48)));
        TextView month = text(selectedMonth.format(DateTimeFormatter.ofPattern("yyyy 年 M 月")), 20);
        month.setGravity(Gravity.CENTER);
        monthRow.addView(month, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button next = button("›");
        next.setOnClickListener(v -> {
            selectedMonth = selectedMonth.plusMonths(1);
            showHome();
        });
        monthRow.addView(next, new LinearLayout.LayoutParams(dp(54), dp(48)));
        root.addView(monthRow);

        long start = monthStart(selectedMonth);
        long end = monthStart(selectedMonth.plusMonths(1));
        addSectionTitle("月度支出");
        addBody("港幣 HKD  " + money(database.total("HKD", start, end)));
        addBody("人民幣 CNY  " + money(database.total("CNY", start, end)));

        addSectionTitle("類別統計");
        List<LedgerDatabase.CategoryTotal> totals = database.categoryTotals(start, end);
        if (totals.isEmpty()) addBody("本月暫無記錄");
        for (LedgerDatabase.CategoryTotal total : totals) {
            addBody(total.category + " · " + currencyName(total.currency) + " " + money(total.amountMinor));
        }

        addSectionTitle("功能");
        addAction("記錄明細", this::showTransactions);
        addAction("待確認短信", this::showPending);
        addAction("新增記錄", () -> editEntry(null, -1));
        addAction("設定與匯出", this::showSettings);
    }

    private void showTransactions() {
        beginPage("記錄明細", true);
        addAction("新增記錄", () -> editEntry(null, -1));
        long start = monthStart(selectedMonth);
        long end = monthStart(selectedMonth.plusMonths(1));
        List<LedgerDatabase.Entry> entries = database.transactions(start, end);
        if (entries.isEmpty()) addBody("本月暫無記錄");
        for (LedgerDatabase.Entry entry : entries) {
            LinearLayout row = verticalCard();
            row.addView(text(entry.merchant + " · " + entry.category, 16));
            row.addView(text(formatDateTime(entry.transactionAt) + " · " + entry.bank + " · "
                    + currencyName(entry.currency) + " " + money(entry.amountMinor), 14));
            row.addView(text(typeName(entry.type), 13));
            row.setOnClickListener(v -> editEntry(entry, -1));
            root.addView(row);
        }
    }

    private void showPending() {
        beginPage("待確認短信", true);
        addBody("無法可靠辨識的銀行短信已遮蔽帳戶及餘額，只保存在本機，不計入統計。");
        List<LedgerDatabase.Pending> items = database.pendingItems();
        if (items.isEmpty()) addBody("目前沒有待確認記錄");
        for (LedgerDatabase.Pending item : items) {
            LinearLayout card = verticalCard();
            card.addView(text(item.bank + " · " + formatDate(item.receivedAt), 14));
            card.addView(text(item.message, 15));
            Button create = button("手動建立記錄");
            create.setOnClickListener(v -> editEntry(null, item.id));
            card.addView(create);
            Button discard = button("忽略此短信");
            discard.setOnClickListener(v -> {
                database.deletePending(item.id);
                showPending();
            });
            card.addView(discard);
            root.addView(card);
        }
    }

    private void showSettings() {
        beginPage("設定與匯出", true);
        String smsPackage = Telephony.Sms.getDefaultSmsPackage(this);
        addSectionTitle("短信通知");
        addBody("預設短信 App：" + (smsPackage == null ? "未設定" : smsPackage));
        addBody("只處理預設短信 App 中可見的銀行通知；不讀取短信收件箱。");
        addBody("通知使用權可接收所有 App 通知，但本 App 只檢查此短信 App，其他通知不儲存。");
        addAction("開啟通知使用權設定", () ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        addBody("授權狀態：" + (hasNotificationAccess() ? "已開啟" : "尚未開啟"));

        addSectionTitle("資料");
        addAction("匯出全部記錄為 CSV", this::startCsvExport);
        addAction("管理消費類別", this::showCategories);
        addBody("資料只存在此手機；系統雲端備份已停用。CSV 僅在你選擇匯出位置時建立。");
        addBody("如通知未顯示短信正文，請在短信 App 開啟通知內容預覽，並允許本 App 在背景執行。");
    }

    private void showCategories() {
        beginPage("管理類別", true);
        addAction("新增類別", () -> categoryDialog(null));
        for (String category : database.categories()) {
            boolean builtIn = LedgerDatabase.isDefaultCategory(category);
            TextView item = text(category + (builtIn ? "（內建）" : ""), 16);
            item.setPadding(dp(12), dp(14), dp(12), dp(14));
            item.setBackgroundResource(android.R.drawable.list_selector_background);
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
            root.addView(item);
        }
        addBody("可新增、改名及刪除自訂類別；內建類別會保留。");
    }

    private void categoryDialog(String oldName) {
        if (oldName != null && LedgerDatabase.isDefaultCategory(oldName)) {
            Toast.makeText(this, "內建類別不可改名", Toast.LENGTH_SHORT).show();
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("類別名稱");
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
        Spinner type = spinner(new String[]{"消費", "轉賬", "取現", "手續費"});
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
                    long timestamp = localDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    String typeValue = typeValue(type.getSelectedItemPosition());
                    String categoryValue = category.getSelectedItem().toString();
                    String currencyValue = currency.getSelectedItemPosition() == 0 ? "HKD" : "CNY";
                    String merchantValue = merchant.getText().toString().trim();
                    if (merchantValue.isEmpty()) merchantValue = "未提供商戶";
                    if (existing == null) {
                        database.addTransaction("手動", currencyValue, typeValue, categoryValue,
                                merchantValue, cents, timestamp);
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

    private void beginPage(String title, boolean showBack) {
        root = vertical();
        root.setPadding(dp(16), dp(16), dp(16), dp(20));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                view.setPadding(dp(16) + bars.left, dp(16) + bars.top,
                        dp(16) + bars.right, dp(20) + bars.bottom);
            }
            return insets;
        });
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        if (showBack) {
            Button back = button("‹  返回");
            back.setOnClickListener(v -> showHome());
            root.addView(back);
        }
        TextView heading = text(title, 24);
        heading.setPadding(0, dp(8), 0, dp(16));
        root.addView(heading);
    }

    private void addAction(String label, Runnable action) {
        Button button = button(label);
        button.setOnClickListener(v -> action.run());
        root.addView(button);
    }

    private void addSectionTitle(String value) {
        TextView title = text(value, 18);
        title.setPadding(0, dp(18), 0, dp(4));
        root.addView(title);
    }

    private void addBody(String value) {
        TextView body = text(value, 15);
        body.setPadding(0, dp(6), 0, dp(6));
        root.addView(body);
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

    private LinearLayout verticalCard() {
        LinearLayout card = vertical();
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.setBackgroundResource(android.R.drawable.dialog_holo_light_frame);
        return card;
    }

    private TextView text(String value, int sizeSp) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        return view;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        return button;
    }

    private EditText field(String hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setInputType(inputType);
        return field;
    }

    private Spinner spinner(String[] options) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    private void addField(LinearLayout form, String label, View field) {
        TextView title = text(label, 13);
        title.setPadding(dp(4), dp(6), 0, 0);
        form.addView(title);
        form.addView(field);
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

    private String money(long minorUnits) {
        return MONEY_FORMAT.format(minorUnits / 100.0);
    }

    private String currencyName(String currency) {
        return currency.equals("HKD") ? "港幣" : "人民幣";
    }

    private String typeName(String type) {
        switch (type) {
            case BankSmsParser.TRANSFER: return "轉賬";
            case BankSmsParser.WITHDRAWAL: return "取現";
            case BankSmsParser.FEE: return "手續費";
            default: return "消費";
        }
    }

    private String typeValue(int position) {
        switch (position) {
            case 1: return BankSmsParser.TRANSFER;
            case 2: return BankSmsParser.WITHDRAWAL;
            case 3: return BankSmsParser.FEE;
            default: return BankSmsParser.EXPENSE;
        }
    }

    private int typePosition(String type) {
        if (type.equals(BankSmsParser.TRANSFER)) return 1;
        if (type.equals(BankSmsParser.WITHDRAWAL)) return 2;
        if (type.equals(BankSmsParser.FEE)) return 3;
        return 0;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
