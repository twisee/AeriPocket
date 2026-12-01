package com.controleco.app.util

import com.controleco.app.data.db.CategoryEntity
import com.controleco.app.data.db.TxType
import java.text.Normalizer
import java.util.Locale

/** 根据交易方向和交易信息推测分类，供自动记账和导入共用。 */
object CategoryGuesser {

    private val expenseKeywords = keywords(
        "餐饮" to listOf("餐饮", "餐厅", "餐馆", "饭店", "食堂", "小吃", "快餐", "奶茶", "咖啡", "食品", "早餐",
            "肯德基", "麦当劳", "星巴克", "瑞幸", "luckin", "coffee", "黄焖鸡", "盖浇饭", "牛肉面", "麻辣烫"),
        "交通" to listOf("交通", "打车", "滴滴", "高德", "地铁", "公交", "出行", "加油", "高铁", "火车", "机票", "12306", "单车", "货拉拉", "停车", "乘车"),
        "购物" to listOf("外套", "卫衣", "工装裤", "运动鞋", "手机壳", "耳机", "键盘", "显示器"),
        "日用" to listOf("日用", "超市", "便利店", "百货", "抽纸", "洗衣液", "牙膏", "垃圾袋"),
        "住房" to listOf("房租", "水电", "水费", "电费", "燃气", "物业", "供暖"),
        "通讯" to listOf("话费", "宽带", "手机充值", "流量包", "通信费", "通讯费"),
        "娱乐" to listOf("娱乐", "网吧", "网咖", "电竞馆", "游戏", "电影", "影院", "腾讯视频", "爱奇艺", "网易云音乐", "演出", "steam", "ktv"),
        "医疗" to listOf("医疗", "药房", "药店", "医院", "医务室", "卫生院", "门诊", "挂号", "诊所", "体检"),
        "学习" to listOf("教材", "教辅", "学费", "培训费", "考试报名费"),
        "运动" to listOf("健身房", "健身卡", "游泳馆", "羽毛球馆", "篮球馆", "体育馆"),
        "旅行" to listOf("酒店", "民宿", "景区门票", "住宿费"),
    )
    // 平台可以卖很多种商品，只在商户或明细均没有明确线索时采用渠道默认值。
    private val platformKeywords = keywords(
        "餐饮" to listOf("外卖", "饿了么"),
        "购物" to listOf("淘宝", "京东", "拼多多", "天猫", "购物", "商城", "唯品会"),
    )
    private val incomeKeywords = keywords(
        "工资" to listOf("工资", "薪酬", "薪资", "奖金"),
        "理财" to listOf("理财", "基金", "收益", "利息", "余额宝", "零钱通", "赎回", "分红"),
        "红包" to listOf("红包"),
    )

    fun guess(type: TxType, counterparty: String, detail: String = ""): String =
        guesses(type, counterparty, detail).firstOrNull() ?: "其他"

    internal fun guesses(type: TxType, counterparty: String, detail: String): Sequence<String> = sequence {
        val merchant = normalize(counterparty)
        val description = normalize(detail)
        val primary = if (type == TxType.INCOME) incomeKeywords else expenseKeywords
        match(primary, merchant)?.let { yield(it) }
        match(primary, description)?.let { yield(it) }
        if (type == TxType.EXPENSE) {
            match(platformKeywords, merchant)?.let { yield(it) }
            match(platformKeywords, description)?.let { yield(it) }
        }
    }

    /** 分类用当前预设名，兼容旧账本中的分类。 */
    internal fun findCategory(categories: List<CategoryEntity>, type: TxType, name: String): CategoryEntity? {
        val aliases = when (name) {
            "日用" -> listOf("日用", "日常")
            "住房", "通讯" -> listOf(name, "居住")
            else -> listOf(name)
        }
        return aliases.firstNotNullOfOrNull { alias -> categories.firstOrNull { it.type == type && it.name == alias } }
    }

    private data class Keyword(val category: String, val text: String, val wholeWord: Regex?) {
        fun matches(value: String): Boolean = wholeWord?.containsMatchIn(value) ?: value.contains(text)
    }

    private fun keywords(vararg groups: Pair<String, List<String>>): List<Keyword> =
        groups.flatMap { (category, terms) ->
            terms.map { term ->
                val wholeWord = if (term.all { it in 'a'..'z' || it in '0'..'9' }) {
                    Regex("(?<![a-z0-9])${Regex.escape(term)}(?![a-z0-9])")
                } else null
                Keyword(category, term, wholeWord)
            }
        }.sortedByDescending { it.text.length }

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    private fun match(keywords: List<Keyword>, value: String): String? =
        keywords.firstOrNull { it.matches(value) }?.category

    /**
     * 支付宝 2026 版账单新增"交易分类"列（如 餐饮美食/日用百货/文化休闲），
     * 直接映射到本应用分类；未命中返回 null，由调用方回退到关键词猜测。
     */
    fun fromAlipayCategory(raw: String, type: TxType): String? {
        val text = raw.trim()
        if (text.isEmpty() || text == "/") return null
        if (type == TxType.INCOME) return when {
            text.contains("工资") -> "工资"
            text.contains("理财") || text.contains("投资") -> "理财"
            text.contains("人情") || text.contains("红包") -> "红包"
            else -> null
        }
        return when {
            text.contains("餐饮") -> "餐饮"
            text.contains("交通") || text.contains("出行") -> "交通"
            text.contains("日用") || text.contains("百货") || text.contains("超市") -> "日用"
            text.contains("服饰") || text.contains("美妆") || text.contains("购物") || text.contains("数码") -> "购物"
            text.contains("运动") || text.contains("体育") -> "运动"
            text.contains("文化") || text.contains("休闲") || text.contains("娱乐") -> "娱乐"
            text.contains("医疗") || text.contains("健康") -> "医疗"
            text.contains("通讯") || text.contains("通信") -> "通讯"
            text.contains("住房") || text.contains("水电") -> "住房"
            text.contains("教育") || text.contains("学习") -> "学习"
            text.contains("旅行") || text.contains("住宿") -> "旅行"
            text.contains("人情") || text.contains("红包") -> "人情"
            else -> null
        }
    }
}
