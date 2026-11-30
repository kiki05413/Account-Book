package com.example.localledger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class LedgerDatabase extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "ledger.db";
    private static final int DATABASE_VERSION = 2;
    static final String[] DEFAULT_CATEGORIES = {
            "餐飲", "交通", "購物", "娛樂", "生活", "醫療", "旅遊", "其他",
            "轉賬", "取現", "手續費", "八達通加值"
    };

    LedgerDatabase(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    static boolean isDefaultCategory(String name) {
        for (String category : DEFAULT_CATEGORIES) {
            if (category.equals(name)) return true;
        }
        return false;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE transactions (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, bank TEXT NOT NULL, currency TEXT NOT NULL, " +
                "type TEXT NOT NULL, category TEXT NOT NULL, merchant TEXT NOT NULL, " +
                "amount_minor INTEGER NOT NULL, transaction_at INTEGER NOT NULL, fingerprint TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE TABLE pending (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, bank TEXT NOT NULL, message TEXT NOT NULL, " +
                "received_at INTEGER NOT NULL, fingerprint TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE TABLE categories (name TEXT PRIMARY KEY NOT NULL)");
        for (String category : DEFAULT_CATEGORIES) {
            ContentValues values = new ContentValues();
            values.put("name", category);
            db.insert("categories", null, values);
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            ContentValues values = new ContentValues();
            values.put("name", "八達通加值");
            db.insertWithOnConflict("categories", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        }
    }

    synchronized boolean addParsed(BankSmsParser.ParsedTransaction parsed, String sourceMessage) {
        String normalizedMessage = sourceMessage == null ? "" : sourceMessage.trim().replaceAll("\\s+", " ");
        String category = parsed.category;
        if (!categories().contains(category)) addCategory(category);
        return insertTransaction(parsed.bank, parsed.currency, parsed.type, category,
                parsed.merchant, parsed.amountMinor, parsed.transactionAt,
                fingerprint(parsed.bank, normalizedMessage));
    }

    synchronized boolean addTransaction(String bank, String currency, String type, String category,
                                        String merchant, long amountMinor, long transactionAt) {
        return insertTransaction(bank, currency, type, category, merchant, amountMinor,
                transactionAt, UUID.randomUUID().toString());
    }

    private boolean insertTransaction(String bank, String currency, String type, String category,
                                      String merchant, long amountMinor, long transactionAt,
                                      String sourceFingerprint) {
        if (amountMinor <= 0) return false;
        ContentValues values = new ContentValues();
        values.put("bank", bank);
        values.put("currency", currency);
        values.put("type", type);
        values.put("category", category);
        values.put("merchant", merchant);
        values.put("amount_minor", amountMinor);
        values.put("transaction_at", transactionAt);
        values.put("fingerprint", sourceFingerprint);
        return getWritableDatabase().insertWithOnConflict(
                "transactions", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    synchronized void updateTransaction(Entry entry) {
        ContentValues values = new ContentValues();
        values.put("bank", entry.bank);
        values.put("currency", entry.currency);
        values.put("type", entry.type);
        values.put("category", entry.category);
        values.put("merchant", entry.merchant);
        values.put("amount_minor", entry.amountMinor);
        values.put("transaction_at", entry.transactionAt);
        getWritableDatabase().update("transactions", values, "id=?", new String[]{String.valueOf(entry.id)});
    }

    synchronized void deleteTransaction(long id) {
        getWritableDatabase().delete("transactions", "id=?", new String[]{String.valueOf(id)});
    }

    synchronized void addPending(String bank, String message, long receivedAt) {
        ContentValues values = new ContentValues();
        values.put("bank", bank);
        values.put("message", message);
        values.put("received_at", receivedAt);
        values.put("fingerprint", fingerprint(bank, message));
        getWritableDatabase().insertWithOnConflict("pending", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    synchronized List<Entry> transactions(Long monthStart, Long monthEnd) {
        List<Entry> result = new ArrayList<>();
        String selection = null;
        String[] selectionArgs = null;
        if (monthStart != null && monthEnd != null) {
            selection = "transaction_at>=? AND transaction_at<?";
            selectionArgs = new String[]{String.valueOf(monthStart), String.valueOf(monthEnd)};
        }
        try (Cursor cursor = getReadableDatabase().query("transactions", null, selection, selectionArgs,
                null, null, "transaction_at DESC, id DESC")) {
            while (cursor.moveToNext()) result.add(entryFrom(cursor));
        }
        return result;
    }

    synchronized List<Entry> searchExpenses(String query) {
        String term = query.trim();
        if (term.isEmpty()) return new ArrayList<>();
        List<Entry> result = new ArrayList<>();
        String selection = "type=? AND (instr(lower(merchant), lower(?))>0 " +
                "OR instr(lower(category), lower(?))>0 OR instr(lower(bank), lower(?))>0)";
        String[] selectionArgs = {
                BankSmsParser.EXPENSE, term, term, term
        };
        try (Cursor cursor = getReadableDatabase().query("transactions", null, selection, selectionArgs,
                null, null, "transaction_at DESC, id DESC")) {
            while (cursor.moveToNext()) result.add(entryFrom(cursor));
        }
        return result;
    }

    synchronized List<Entry> expenses(long start, long end) {
        List<Entry> result = new ArrayList<>();
        String selection = "type=? AND transaction_at>=? AND transaction_at<?";
        String[] selectionArgs = {
                BankSmsParser.EXPENSE, String.valueOf(start), String.valueOf(end)
        };
        try (Cursor cursor = getReadableDatabase().query("transactions", null, selection, selectionArgs,
                null, null, "transaction_at DESC, id DESC")) {
            while (cursor.moveToNext()) result.add(entryFrom(cursor));
        }
        return result;
    }

    synchronized List<Pending> pendingItems() {
        List<Pending> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(
                "pending", null, null, null, null, null, "received_at DESC")) {
            while (cursor.moveToNext()) {
                result.add(new Pending(cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        cursor.getString(cursor.getColumnIndexOrThrow("bank")),
                        cursor.getString(cursor.getColumnIndexOrThrow("message")),
                        cursor.getLong(cursor.getColumnIndexOrThrow("received_at"))));
            }
        }
        return result;
    }

    synchronized void deletePending(long id) {
        getWritableDatabase().delete("pending", "id=?", new String[]{String.valueOf(id)});
    }

    synchronized long total(String currency, long monthStart, long monthEnd) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COALESCE(SUM(amount_minor),0) FROM transactions " +
                        "WHERE currency=? AND transaction_at>=? AND transaction_at<?",
                new String[]{currency, String.valueOf(monthStart), String.valueOf(monthEnd)})) {
            return cursor.moveToFirst() ? cursor.getLong(0) : 0;
        }
    }

    synchronized List<CategoryTotal> categoryTotals(long monthStart, long monthEnd) {
        List<CategoryTotal> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT currency, category, SUM(amount_minor) FROM transactions " +
                        "WHERE transaction_at>=? AND transaction_at<? GROUP BY currency, category " +
                        "ORDER BY currency, SUM(amount_minor) DESC",
                new String[]{String.valueOf(monthStart), String.valueOf(monthEnd)})) {
            while (cursor.moveToNext()) {
                result.add(new CategoryTotal(cursor.getString(0), cursor.getString(1), cursor.getLong(2)));
            }
        }
        return result;
    }

    synchronized List<CategoryTotal> expenseCategoryTotals(long start, long end) {
        List<CategoryTotal> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT currency, category, SUM(amount_minor) FROM transactions " +
                        "WHERE type=? AND transaction_at>=? AND transaction_at<? " +
                        "GROUP BY currency, category ORDER BY currency, SUM(amount_minor) DESC",
                new String[]{BankSmsParser.EXPENSE, String.valueOf(start), String.valueOf(end)})) {
            while (cursor.moveToNext()) {
                result.add(new CategoryTotal(cursor.getString(0), cursor.getString(1), cursor.getLong(2)));
            }
        }
        return result;
    }

    synchronized List<String> categories() {
        List<String> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("categories", new String[]{"name"},
                null, null, null, null, "name COLLATE LOCALIZED")) {
            while (cursor.moveToNext()) result.add(cursor.getString(0));
        }
        return result;
    }

    synchronized boolean addCategory(String name) {
        ContentValues values = new ContentValues();
        values.put("name", name.trim());
        return getWritableDatabase().insertWithOnConflict(
                "categories", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    synchronized void renameCategory(String oldName, String newName) {
        if (isDefaultCategory(oldName)) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues category = new ContentValues();
            category.put("name", newName.trim());
            db.update("categories", category, "name=?", new String[]{oldName});
            ContentValues entries = new ContentValues();
            entries.put("category", newName.trim());
            db.update("transactions", entries, "category=?", new String[]{oldName});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    synchronized void deleteCategory(String name) {
        if (isDefaultCategory(name)) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("category", "其他");
            db.update("transactions", values, "category=?", new String[]{name});
            db.delete("categories", "name=?", new String[]{name});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private Entry entryFrom(Cursor cursor) {
        return new Entry(cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                cursor.getString(cursor.getColumnIndexOrThrow("bank")),
                cursor.getString(cursor.getColumnIndexOrThrow("currency")),
                cursor.getString(cursor.getColumnIndexOrThrow("type")),
                cursor.getString(cursor.getColumnIndexOrThrow("category")),
                cursor.getString(cursor.getColumnIndexOrThrow("merchant")),
                cursor.getLong(cursor.getColumnIndexOrThrow("amount_minor")),
                cursor.getLong(cursor.getColumnIndexOrThrow("transaction_at")));
    }

    private static String fingerprint(Object... values) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Object value : values) {
                digest.update(String.valueOf(value).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            byte[] hash = digest.digest();
            StringBuilder result = new StringBuilder(hash.length * 2);
            for (byte value : hash) result.append(String.format("%02x", value & 0xff));
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static final class Entry {
        final long id;
        String bank;
        String currency;
        String type;
        String category;
        String merchant;
        long amountMinor;
        long transactionAt;

        Entry(long id, String bank, String currency, String type, String category,
              String merchant, long amountMinor, long transactionAt) {
            this.id = id;
            this.bank = bank;
            this.currency = currency;
            this.type = type;
            this.category = category;
            this.merchant = merchant;
            this.amountMinor = amountMinor;
            this.transactionAt = transactionAt;
        }
    }

    static final class Pending {
        final long id;
        final String bank;
        final String message;
        final long receivedAt;

        Pending(long id, String bank, String message, long receivedAt) {
            this.id = id;
            this.bank = bank;
            this.message = message;
            this.receivedAt = receivedAt;
        }
    }

    static final class CategoryTotal {
        final String currency;
        final String category;
        final long amountMinor;

        CategoryTotal(String currency, String category, long amountMinor) {
            this.currency = currency;
            this.category = category;
            this.amountMinor = amountMinor;
        }
    }
}
