package com.zh.jianji.data.billimport

/** 账单自动归类：关键词规则优先，其次支付宝分类直映射与平台交易类型规则，最后兜底「其他」。 */
object CategoryClassifier {
    private data class KeywordRule(val slot: CategorySlot, val keywords: List<String>)

    /** 支出关键词规则，按顺序优先匹配（文本已转小写做子串包含）。 */
    private val expenseKeywordRules = listOf(
        KeywordRule(
            CategorySlot.FOOD,
            listOf(
                "食堂", "餐饮", "美团", "饿了么", "麻辣烫", "饭团", "生煎", "炸串", "汉堡", "小火锅",
                "鸭腿饭", "螺蛳粉", "米线", "面馆", "烤鸭", "热卤", "烤面筋", "咖啡", "luckin", "库迪",
                "蜜雪", "奶茶", "海鲜", "冒烤鸭", "谷粮湾", "炖顿湘", "塔斯汀", "肯德基", "美式", "零食", "饭"
            )
        ),
        KeywordRule(
            CategorySlot.TRANSPORT,
            listOf("燕达巴士", "滴滴", "12306", "中铁网络", "地铁", "公交", "停车", "出行", "巴士", "顺风车", "打车", "高铁", "火车", "乘车")
        ),
        KeywordRule(
            CategorySlot.DAILY,
            listOf(
                "超市", "拼多多", "日用", "纸巾", "抽纸", "厕纸", "维达", "金源超市", "永辉", "罗森",
                "赵一鸣", "便利店", "小店", "百货", "京东七鲜", "洗衣", "热水", "充值"
            )
        ),
        KeywordRule(CategorySlot.MEDICAL, listOf("医院", "药房", "药店", "医疗", "诊所", "卫健")),
        KeywordRule(CategorySlot.FUN, listOf("小黑盒", "电影", "游戏", "娱乐", "ktv", "网吧")),
        KeywordRule(CategorySlot.STUDY, listOf("图文", "打印", "书店", "文具", "学费", "课程")),
        KeywordRule(CategorySlot.SHOPPING, listOf("淘宝", "京东", "抖音", "唯品会", "匹克", "服饰", "鞋"))
    )

    /** 支付宝自带交易分类 → 分类槽位（关键词未命中时使用）。 */
    private val alipayCategoryMap = mapOf(
        "餐饮美食" to CategorySlot.FOOD,
        "日用百货" to CategorySlot.DAILY,
        "交通出行" to CategorySlot.TRANSPORT,
        "医疗健康" to CategorySlot.MEDICAL,
        "服饰装扮" to CategorySlot.SHOPPING,
        "数码电器" to CategorySlot.SHOPPING,
        "文化休闲" to CategorySlot.FUN,
        "教育培训" to CategorySlot.STUDY
    )

    /** 微信按交易类型判为「人情」的类型（转账与微信红包已归为转账类型，不再走支出分类）。 */
    private val wechatGiftKinds = setOf("群收款", "扫二维码付款")

    /** 微信归为「转账」类型的交易类型。 */
    private val wechatTransferKinds = setOf("转账", "微信红包")

    /** 支付宝归为「转账」类型的交易分类。 */
    private const val ALIPAY_TRANSFER_KIND = "转账红包"

    /** 收入关键词规则，按顺序匹配。 */
    private val incomeKeywordRules = listOf(
        KeywordRule(CategorySlot.REDPACKET, listOf("红包")),
        KeywordRule(CategorySlot.SALARY, listOf("工资", "薪资")),
        KeywordRule(CategorySlot.BONUS, listOf("奖金")),
        KeywordRule(CategorySlot.PARTTIME, listOf("兼职")),
        KeywordRule(CategorySlot.INVEST, listOf("理财", "收益", "利息"))
    )

    /** 是否属于转账/红包记录：微信 交易类型 ∈ {转账, 微信红包}，支付宝 交易分类 == 转账红包；不分收/支方向。 */
    fun isTransfer(platform: BillPlatform, kind: String): Boolean = when (platform) {
        BillPlatform.WECHAT -> kind in wechatTransferKinds
        BillPlatform.ALIPAY -> kind == ALIPAY_TRANSFER_KIND
    }

    /** 为一条账单记录归类：文本 = 交易类型/分类 + 交易对方 + 商品说明，转小写后匹配。 */
    fun classify(platform: BillPlatform, record: BillRecord): CategorySlot {
        val text = "${record.kind} ${record.party} ${record.goods}".lowercase()
        return if (record.direction == BillDirection.INCOME) {
            classifyIncome(text)
        } else {
            classifyExpense(platform, record.kind, text)
        }
    }

    private fun classifyExpense(platform: BillPlatform, kind: String, text: String): CategorySlot {
        expenseKeywordRules.forEach { rule ->
            if (rule.keywords.any { text.contains(it) }) return rule.slot
        }
        if (platform == BillPlatform.ALIPAY) {
            alipayCategoryMap[kind]?.let { return it }
        }
        if (platform == BillPlatform.WECHAT && kind in wechatGiftKinds) return CategorySlot.GIFT
        if (platform == BillPlatform.ALIPAY && kind == "商业服务") return CategorySlot.GIFT
        return CategorySlot.OTHER_EXPENSE
    }

    private fun classifyIncome(text: String): CategorySlot {
        incomeKeywordRules.forEach { rule ->
            if (rule.keywords.any { text.contains(it) }) return rule.slot
        }
        return CategorySlot.OTHER_INCOME
    }
}
