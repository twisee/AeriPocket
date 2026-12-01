package com.controleco.app.data.model

import com.controleco.app.capture.MerchantRules
import com.controleco.app.data.db.CategoryEntity
import com.controleco.app.data.db.CategoryRules
import com.controleco.app.data.db.MerchantRuleEntity
import com.controleco.app.data.db.RefundCategory
import com.controleco.app.data.db.RefundMark
import com.controleco.app.data.db.TxType
import com.controleco.app.util.CategoryGuesser

/** 账单来源（阶段一：CSV 导出文件；后续阶段扩展通知、短信等） */
enum class BillSource(val displayName: String) {
    WECHAT("微信支付"),
    ALIPAY("支付宝"),
}

/** 解析后待确认的单条账单 */
data class ImportedBillRow(
    val type: TxType,
    val amountCents: Long,
    val timestamp: Long,
    val counterparty: String,
    val goods: String,
    val note: String,
    val payMethod: String,
    val externalId: String?,
    val guessedCategoryName: String,
    val refundMark: RefundMark = RefundMark.NONE,
    val refundedCents: Long = 0,
)

internal fun ImportedBillRow.resolveCategoryId(categories: List<CategoryEntity>, rules: List<MerchantRuleEntity>): Long? {
    if (refundMark == RefundMark.REFUND_INCOME) return RefundCategory.incomeCategoryId(categories)
    return MerchantRules.categoryIdFrom(rules, categories, type, counterparty, note)
        ?: CategoryGuesser.findCategory(categories, type, guessedCategoryName)
            ?.takeUnless { CategoryRules.isRefundIncome(it.type, it.name) }?.id
        ?: categories.firstOrNull { it.type == type && CategoryRules.isFallbackName(it.name) }?.id
        ?: categories.firstOrNull { it.type == type && !CategoryRules.isRefundIncome(it.type, it.name) }?.id
}

/** 一个账单文件的解析结果 */
data class ParsedBill(
    val source: BillSource,
    val rows: List<ImportedBillRow>,
    /** 不计收支（如零钱充值、提现、理财申购）跳过的条数 */
    val skippedOtherType: Int,
    /** 状态未完成（如等待付款）而跳过的条数 */
    val skippedStatus: Int,
    /** 退款相关记录数（始终入库） */
    val refundCount: Int,
)

data class ImportCommitResult(val inserted: Int, val duplicated: Int)
