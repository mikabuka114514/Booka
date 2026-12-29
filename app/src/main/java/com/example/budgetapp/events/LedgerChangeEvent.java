package com.example.budgetapp.events;

/**
 * 统一账本数据变更事件。所有写入账本数据的入口都应发布对应事件，
 * 由界面层统一失效缓存与手动刷新信号，避免各页面各自判断。
 */
public enum LedgerChangeEvent {
    TRANSACTION,
    ASSET,
    GOAL,
    BIG_ITEM,
    CATEGORY_CATALOG,
    LEDGER_SCOPE,
    RECURRING,
    FUND_LOG,
    SAVINGS_PLAN,
    REIMBURSEMENT,
    INVESTMENT,
    IMPORT_BATCH,
    AA
}
