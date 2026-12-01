package com.controleco.app.util

import com.controleco.app.data.db.TxType.EXPENSE
import com.controleco.app.data.db.TxType.INCOME
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryGuesserTest {

    @Test
    fun `expense guesses`() {
        assertEquals("餐饮", CategoryGuesser.guess(EXPENSE, "美团外卖-黄焖鸡"))
        assertEquals("日用", CategoryGuesser.guess(EXPENSE, "京东商城-京东超市"))
        assertEquals("日用", CategoryGuesser.guess(EXPENSE, "某某超市"))
        assertEquals("住房", CategoryGuesser.guess(EXPENSE, "电费缴费"))
        assertEquals("娱乐", CategoryGuesser.guess(EXPENSE, "腾讯视频会员"))
        assertEquals("医疗", CategoryGuesser.guess(EXPENSE, "康泰药房"))
    }

    @Test
    fun `transport merchants`() {
        // 用户指定：带"出行/打车/地铁/公交"的商户归交通
        assertEquals("交通", CategoryGuesser.guess(EXPENSE, "滴滴出行"))
        assertEquals("交通", CategoryGuesser.guess(EXPENSE, "滴滴打车"))
        assertEquals("交通", CategoryGuesser.guess(EXPENSE, "高德打车"))
        assertEquals("交通", CategoryGuesser.guess(EXPENSE, "地铁乘车码代扣"))
        assertEquals("交通", CategoryGuesser.guess(EXPENSE, "公交一卡通充值"))
    }

    @Test
    fun `medical merchants`() {
        // 用户指定：带"医院/诊所/医务室"的商户归医疗
        assertEquals("医疗", CategoryGuesser.guess(EXPENSE, "市第一人民医院"))
        assertEquals("医疗", CategoryGuesser.guess(EXPENSE, "某某口腔诊所"))
        assertEquals("医疗", CategoryGuesser.guess(EXPENSE, "校医务室"))
    }

    @Test
    fun `income guesses`() {
        assertEquals("工资", CategoryGuesser.guess(INCOME, "工资代发"))
        assertEquals("理财", CategoryGuesser.guess(INCOME, "余额宝-收益发放"))
        assertEquals("红包", CategoryGuesser.guess(INCOME, "微信红包"))
        assertEquals("工资", CategoryGuesser.guess(INCOME, "某某超市", "工资代发"))
    }

    @Test
    fun `fallback to other`() {
        assertEquals("其他", CategoryGuesser.guess(EXPENSE, "某个完全不认识的商户"))
        assertEquals("其他", CategoryGuesser.guess(EXPENSE, ""))
        assertEquals("其他", CategoryGuesser.guess(EXPENSE, "美团", "会员续费"))
        assertEquals("其他", CategoryGuesser.guess(INCOME, "微信支付", "收款码收款"))
    }

    @Test
    fun `latin merchants ignore case`() {
        assertEquals("餐饮", CategoryGuesser.guess(EXPENSE, "LUCKIN COFFEE"))
        assertEquals("娱乐", CategoryGuesser.guess(EXPENSE, "星光 ＫＴＶ"))
        assertEquals("其他", CategoryGuesser.guess(EXPENSE, "steamer"))
    }

    @Test
    fun `specific purchase beats platform names and specific merchant beats incidental note`() {
        assertEquals("通讯", CategoryGuesser.guess(EXPENSE, "京东商城", "手机话费充值"))
        assertEquals("医疗", CategoryGuesser.guess(EXPENSE, "美团外卖", "康泰药房"))
        assertEquals("餐饮", CategoryGuesser.guess(EXPENSE, "淘宝闪购", "黄焖鸡"))
        assertEquals("娱乐", CategoryGuesser.guess(EXPENSE, "星光网咖", "牛肉面"))
        assertEquals("娱乐", CategoryGuesser.guess(EXPENSE, "财付通", "Steam Purchase"))
    }
}
