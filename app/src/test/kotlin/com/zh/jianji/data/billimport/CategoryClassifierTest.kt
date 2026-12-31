package com.zh.jianji.data.billimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 账单自动归类规则测试：转账判定、关键词优先、支付宝分类直映射、平台交易类型规则与兜底。 */
class CategoryClassifierTest {
    private fun record(
        direction: BillDirection = BillDirection.EXPENSE,
        kind: String,
        party: String,
        goods: String
    ) = BillRecord(
        occurredAt = 0L,
        direction = direction,
        amountCents = 100L,
        kind = kind,
        party = party,
        goods = goods,
        status = "交易成功",
        orderId = "o1"
    )

    private fun classifyExpense(
        platform: BillPlatform = BillPlatform.WECHAT,
        kind: String = "商户消费",
        party: String,
        goods: String
    ) = CategoryClassifier.classify(platform, record(kind = kind, party = party, goods = goods))

    private fun classifyIncome(
        platform: BillPlatform = BillPlatform.WECHAT,
        kind: String,
        party: String,
        goods: String
    ) = CategoryClassifier.classify(platform, record(direction = BillDirection.INCOME, kind = kind, party = party, goods = goods))

    @Test
    fun isTransfer_matchesPlatformKindsOnly() {
        // 微信：交易类型 转账 / 微信红包 → 转账
        assertTrue(CategoryClassifier.isTransfer(BillPlatform.WECHAT, "转账"))
        assertTrue(CategoryClassifier.isTransfer(BillPlatform.WECHAT, "微信红包"))
        // 支付宝：交易分类 转账红包 → 转账
        assertTrue(CategoryClassifier.isTransfer(BillPlatform.ALIPAY, "转账红包"))
        // 其余类型不算转账
        assertFalse(CategoryClassifier.isTransfer(BillPlatform.WECHAT, "群收款"))
        assertFalse(CategoryClassifier.isTransfer(BillPlatform.WECHAT, "扫二维码付款"))
        assertFalse(CategoryClassifier.isTransfer(BillPlatform.WECHAT, "转账-退款"))
        assertFalse(CategoryClassifier.isTransfer(BillPlatform.WECHAT, "商户消费"))
        assertFalse(CategoryClassifier.isTransfer(BillPlatform.ALIPAY, "商业服务"))
        assertFalse(CategoryClassifier.isTransfer(BillPlatform.ALIPAY, "转账"))
    }

    @Test
    fun expense_keywordRulesHitExpectedSlots() {
        assertEquals(CategorySlot.FOOD, classifyExpense(party = "石家庄金融职业学院", goods = "食堂一楼麻辣烫"))
        assertEquals(CategorySlot.FOOD, classifyExpense(party = "美团", goods = "谷粮湾鸭腿饭"))
        assertEquals(CategorySlot.FOOD, classifyExpense(party = "抖音生活服务商家", goods = "小黄油美式(加浓)"))
        assertEquals(CategorySlot.TRANSPORT, classifyExpense(party = "燕达巴士", goods = "巴士乘车"))
        assertEquals(CategorySlot.TRANSPORT, classifyExpense(party = "滴滴出行", goods = "滴滴快车"))
        assertEquals(CategorySlot.DAILY, classifyExpense(party = "拼多多平台商户", goods = "维达抽纸"))
        assertEquals(CategorySlot.MEDICAL, classifyExpense(party = "石药大药房", goods = "药品"))
        // 真实账单文本（Sapphire Entertainment 的「小黑盒-商品购买」），注意不能用「游戏充值」——会被「日用」的“充值”关键词先命中
        assertEquals(CategorySlot.FUN, classifyExpense(party = "Sapphire Entertainment (HK) Co., Limited", goods = "小黑盒-商品购买"))
        assertEquals(CategorySlot.STUDY, classifyExpense(party = "图文快印", goods = "打印资料"))
        assertEquals(CategorySlot.SHOPPING, classifyExpense(party = "淘宝平台商户", goods = "匹克运动鞋"))
    }

    @Test
    fun expense_wechatKindRulesAndFallback() {
        // 群收款与扫二维码付款仍归人情（转账/微信红包已由 isTransfer 归为转账类型，不走这里）
        assertEquals(CategorySlot.GIFT, classifyExpense(kind = "群收款", party = "某宿舍群", goods = "群收款"))
        assertEquals(CategorySlot.GIFT, classifyExpense(kind = "扫二维码付款", party = "雨水河", goods = "收款方备注:二维码收款"))
        // 关键词优先于交易类型规则：扫二维码付款给饭团 → 餐饮
        assertEquals(CategorySlot.FOOD, classifyExpense(kind = "扫二维码付款", party = "台湾饭团", goods = "收款方备注:二维码收款"))
        assertEquals(CategorySlot.OTHER_EXPENSE, classifyExpense(party = "独领美发", goods = "/"))
    }

    @Test
    fun expense_alipayKeywordOverridesAndCategoryMap() {
        // 关键词优先于支付宝自带分类：库迪咖啡被平台标为医疗健康、好想来零食乐园被标为教育培训
        assertEquals(CategorySlot.FOOD, classifyExpense(BillPlatform.ALIPAY, "医疗健康", "库迪咖啡", "【库迪咖啡】人气爆品10选1"))
        assertEquals(CategorySlot.FOOD, classifyExpense(BillPlatform.ALIPAY, "教育培训", "好想来零食乐园", "石家庄井陉县金融学院店"))
        assertEquals(CategorySlot.MEDICAL, classifyExpense(BillPlatform.ALIPAY, "医疗健康", "河北以岭医院", "医保支付(不含自费)"))
        // 支付宝自带分类直映射
        assertEquals(CategorySlot.STUDY, classifyExpense(BillPlatform.ALIPAY, "教育培训", "某考试中心", "报名费"))
        assertEquals(CategorySlot.FUN, classifyExpense(BillPlatform.ALIPAY, "文化休闲", "某茶室", "休闲服务"))
        assertEquals(CategorySlot.SHOPPING, classifyExpense(BillPlatform.ALIPAY, "数码电器", "某旗舰店", "数据线"))
        // 支付宝交易分类 == 商业服务 → 人情
        assertEquals(CategorySlot.GIFT, classifyExpense(BillPlatform.ALIPAY, "商业服务", "白泽", "收钱码收款"))
        assertEquals(CategorySlot.OTHER_EXPENSE, classifyExpense(BillPlatform.ALIPAY, "宠物", "力狼旗舰店", "狗粮"))
    }

    @Test
    fun income_keywordRulesAndFallback() {
        // 非转账收入按关键词归类（转账/转账红包已由 isTransfer 归为转账类型，不走这里）
        assertEquals(CategorySlot.SALARY, classifyIncome(kind = "其他", party = "某公司", goods = "工资"))
        assertEquals(CategorySlot.BONUS, classifyIncome(kind = "其他", party = "某公司", goods = "奖金"))
        assertEquals(CategorySlot.PARTTIME, classifyIncome(kind = "其他", party = "某同学", goods = "兼职报酬"))
        assertEquals(CategorySlot.INVEST, classifyIncome(kind = "其他", party = "某平台", goods = "理财收益"))
        assertEquals(CategorySlot.REDPACKET, classifyIncome(kind = "其他", party = "某平台", goods = "活动红包返现"))
        assertEquals(CategorySlot.OTHER_INCOME, classifyIncome(kind = "二维码收款", party = "雨水河", goods = "收款方备注:二维码收款"))
        assertEquals(CategorySlot.OTHER_INCOME, classifyIncome(BillPlatform.ALIPAY, kind = "其他", party = "某商家", goods = "收款"))
    }
}
