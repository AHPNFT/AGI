package ai.agi.nativeapp.util

object PinyinMatcher {

    private val PINYIN_MAP: Map<Char, String> by lazy {
        buildPinyinMap()
    }

    fun toPinyin(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            val py = PINYIN_MAP[ch]
            if (py != null) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(py)
            } else if (ch.isLetter()) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    fun matchesPinyin(text: String, keyword: String): Boolean {
        val textPinyin = toPinyin(text)
        val keywordPinyin = toPinyin(keyword)
        if (textPinyin.isEmpty() || keywordPinyin.isEmpty()) return false
        if (text.contains(keyword)) return true
        if (textPinyin.contains(keywordPinyin)) return true
        val textPinyinNoSpace = textPinyin.replace(" ", "")
        val keywordPinyinNoSpace = keywordPinyin.replace(" ", "")
        if (textPinyinNoSpace.contains(keywordPinyinNoSpace)) return true
        val keywordChars = keywordPinyin.split(" ").filter { it.isNotEmpty() }
        if (keywordChars.size >= 2) {
            val allFound = keywordChars.all { kw ->
                textPinyin.split(" ").any { it == kw || it.startsWith(kw) }
            }
            if (allFound) return true
        }
        return false
    }

    @Suppress("LongMethod")
    private fun buildPinyinMap(): Map<Char, String> {
        val data = """
            啊:a 哎:ai 哀:ai 埃:ai 挨:ai 皑:ai 癌:ai 矮:ai 艾:ai 碍:ai 爱:ai
            鞍:an 俺:an 按:an 暗:an 岸:an 案:an 谙:an
            肮:ang 昂:ang
            凹:ao 熬:ao 傲:ao 奥:ao 懊:ao
            八:ba 巴:ba 拔:ba 把:ba 爸:ba 靶:ba 霸:ba 罢:ba
            白:bai 百:bai 柏:bai 摆:bai 败:bai 拜:bai 稗:bai
            班:ban 般:ban 颁:ban 搬:ban 板:ban 版:ban 办:ban 半:ban 伴:ban 扮:ban 拌:ban 瓣:ban
            帮:bang 绑:bang 榜:bang 膀:bang 傍:bang 棒:bang 磅:bang
            包:bao 剥:bao 薄:bao 宝:bao 保:bao 堡:bao 饱:bao 抱:bao 报:bao 暴:bao 爆:bao 豹:bao
            杯:bei 北:bei 贝:bei 备:bei 背:bei 被:bei 悲:bei 碑:bei 卑:bei 辈:bei 倍:bei
            奔:ben 本:ben 笨:ben
            崩:beng 绷:beng 甭:beng 泵:beng 蹦:beng
            逼:bi 比:bi 笔:bi 币:bi 必:bi 毕:bi 闭:bi 壁:bi 避:bi 臂:bi 碧:bi 弊:bi
            边:bian 编:bian 扁:bian 变:bian 便:bian 辨:bian 辩:bian 辫:bian 遍:bian
            标:biao 表:biao 彪:biao
            别:bie 憋:bie
            宾:bin 濒:bin 摈:bin 鬓:bin
            冰:bing 兵:bing 丙:bing 饼:bing 病:bing 并:bing 秉:bing
            拨:bo 波:bo 玻:bo 剥:bo 伯:bo 柏:bo 泊:bo 勃:bo 博:bo 搏:bo 脖:bo 膊:bo 驳:bo
            补:bu 捕:bu 不:bu 布:bu 步:bu 部:bu 怖:bu 簿:bu
            擦:ca 猜:cai 才:cai 财:cai 裁:cai 采:cai 彩:cai 踩:cai 菜:cai 蔡:cai
            参:can 餐:can 残:can 惭:can 惨:can 灿:can
            仓:cang 沧:cang 苍:cang 舱:cang 藏:cang
            操:cao 曹:cao 草:cao
            册:ce 侧:ce 测:ce 策:ce
            层:ceng 曾:ceng 蹭:ceng
            叉:cha 差:cha 茶:cha 查:cha 察:cha 搽:cha
            拆:chai 柴:chai 豺:chai
            产:chan 阐:chan 颤:chan 蝉:chan 缠:chan
            长:chang 常:chang 偿:chang 厂:chang 场:chang 畅:chang 唱:chang 昌:chang 猖:chang
            超:chao 朝:chao 潮:chao 嘲:chao 抄:chao 钞:chao 吵:chao 炒:chao
            车:che 扯:che 撤:che 彻:che
            沉:chen 陈:chen 晨:chen 趁:chen 衬:chen 臣:chen 尘:chen 忱:chen
            称:cheng 撑:cheng 城:cheng 程:cheng 成:cheng 诚:cheng 承:cheng 乘:cheng 惩:cheng 盛:cheng
            吃:chi 池:chi 迟:chi 驰:chi 持:chi 尺:chi 齿:chi 耻:chi 翅:chi 赤:chi 斥:chi 炽:chi
            冲:chong 充:chong 崇:chong 宠:chong 虫:chong 重:chong
            抽:chou 仇:chou 愁:chou 丑:chou 臭:chou 筹:chou 酬:chou 稠:chou 绸:chou
            出:chu 初:chu 除:chu 厨:chu 楚:chu 处:chu 储:chu 触:chu 础:chu 畜:chu
            揣:chuai
            川:chuan 穿:chuan 传:chuan 船:chuan 喘:chuan 串:chuan
            窗:chuang 床:chuang 创:chuang 闯:chuang
            吹:chui 炊:chui 垂:chui 锤:chui 捶:chui
            春:chun 纯:chun 唇:chun 淳:chun 醇:chun 蠢:chun
            绰:chuo 辍:chuo
            词:ci 慈:ci 瓷:ci 辞:ci 磁:ci 雌:ci 此:ci 次:ci 刺:ci 赐:ci
            匆:cong 聪:cong 葱:cong 从:cong 丛:cong 凑:cong
            粗:cu 促:cu 醋:cu 簇:cu 猝:cu
            窜:cuan 篡:cuan 窜:cuan
            催:cui 摧:cui 脆:cui 翠:cui 悴:cui 粹:cui
            村:cun 存:cun 寸:cun
            撮:cuo 挫:cuo 措:cuo 错:cuo
            答:da 达:da 打:da 大:da
            呆:dai 代:dai 带:dai 待:dai 袋:dai 逮:dai 戴:dai 殆:dai 贷:dai 怠:dai
            丹:dan 单:dan 担:dan 胆:dan 旦:dan 但:dan 弹:dan 蛋:dan 淡:dan 诞:dan
            当:dang 党:dang 挡:dang 荡:dang 档:dang
            刀:dao 导:dao 岛:dao 倒:dao 到:dao 道:dao 稻:dao 捣:dao 蹈:dao 盗:dao
            的:de 德:de 得:de
            灯:deng 登:deng 等:deng 邓:deng 凳:deng 瞪:deng 蹬:deng
            低:di 滴:di 敌:di 笛:di 底:di 地:di 第:di 弟:di 递:di 帝:di 抵:di 缔:di
            颠:dian 典:dian 点:dian 电:dian 店:dian 垫:dian 淀:dian 殿:dian 奠:dian
            刀:dia 掉:dia
            叠:die 跌:die 蝶:die 谍:die 叠:die
            丁:ding 叮:ding 顶:ding 钉:ding 定:ding 订:ding 丢:ding
            东:dong 冬:dong 董:dong 懂:dong 动:dong 冻:dong 栋:dong 洞:dong
            兜:dou 斗:dou 豆:dou 逗:dou 陡:dou 抖:dou
            独:du 毒:du 读:du 堵:du 赌:du 杜:du 肚:du 度:du 渡:du 镀:du 炉:du
            端:duan 短:duan 段:duan 断:duan 缎:duan 锻:duan
            堆:dui 对:dui 队:dui 兑:dui
            蹲:dun 吨:dun 顿:dun 盾:dun 钝:dun
            多:duo 夺:duo 朵:duo 躲:duo 堕:duo 舵:duo 惰:duo 跺:duo
            鹅:e 俄:e 娥:e 额:e 恶:e 饿:e 恩:en 儿:er 耳:er 尔:er 二:er
            发:fa 罚:fa 伐:fa 阀:fa 筏:fa 法:fa
            帆:fan 翻:fan 凡:fan 烦:fan 繁:fan 反:fan 返:fan 犯:fan 范:fan 泛:fan 饭:fan 贩:fan 番:fan
            方:fang 房:fang 防:fang 妨:fang 仿:fang 访:fang 放:fang 纺:fang
            飞:fei 肥:fei 匪:fei 诽:fei 废:fei 费:fei 肺:fei 沸:fei 翡:fei
            分:fen 芬:fen 纷:fen 坟:fen 焚:fen 粉:fen 奋:fen 份:fen 愤:fen
            丰:feng 风:feng 封:feng 疯:feng 锋:feng 蜂:feng 逢:feng 缝:feng 凤:feng 奉:feng 佛:feng
            夫:fu 肤:fu 扶:fu 服:fu 浮:fu 福:fu 辐:fu 俯:fu 腑:fu 腐:fu 赴:fu 副:fu 覆:fu 赋:fu 复:fu 傅:fu 付:fu 负:fu 妇:fu 附:fu 富:fu
            该:gai 改:gai 盖:gai 溉:gai 概:gai 钙:gai
            干:gan 甘:gan 肝:gan 赶:gan 敢:gan 感:gan 刚:gang 钢:gang 岗:gang 港:gang 杠:gang 纲:gang
            高:gao 搞:gao 稿:gao 糕:gao 膏:gao 告:gao
            哥:ge 歌:ge 搁:ge 割:ge 革:ge 格:ge 阁:ge 隔:ge 葛:ge 个:ge 各:ge 铬:ge
            给:gei 根:gen 跟:gen
            更:geng 耕:geng
            工:gong 公:gong 功:gong 攻:gong 宫:gong 弓:gong 恭:gong 巩:gong 贡:gong 共:gong 供:gong
            钩:gou 沟:gou 狗:gou 构:gou 购:gou 够:gou 苟:gou
            估:gu 孤:gu 姑:gu 辜:gu 骨:gu 谷:gu 鼓:gu 古:gu 股:gu 固:gu 故:gu 顾:gu 雇:gu
            瓜:gua 刮:gua 寡:gua 挂:gua 褂:gua
            乖:guai 拐:guai 怪:guai
            关:guan 官:guan 冠:guan 观:guan 管:guan 馆:guan 罐:guan 惯:guan 贯:guan 惯:guan
            光:guang 广:guang 狂:guang 逛:guang
            归:gui 规:gui 硅:gui 龟:gui 闺:gui 轨:gui 鬼:gui 柜:gui 贵:gui 桂:gui 跪:gui
            滚:gun 棍:gun
            锅:guo 国:guo 果:guo 裹:guo 过:guo 郭:guo
            哈:ha 骸:hai 孩:hai 海:hai 害:hai 亥:hai 骇:hai
            含:han 寒:han 韩:han 罕:han 喊:han 汉:han 旱:han 汗:han 捍:han 憾:han 焊:han
            行:hang 杭:hang 航:hang
            豪:hao 毫:hao 壕:hao 好:hao 号:hao 耗:hao 浩:hao 豪:hao 呵:he
            喝:he 合:he 何:he 河:he 核:he 荷:he 贺:he 和:he 赫:he 鹤:he 褐:he
            黑:hei 痕:hen 狠:hen 恨:hen
            哼:heng 亨:heng 横:heng 衡:heng
            轰:hong 红:hong 宏:hong 洪:hong 虹:hong 鸿:hong 弘:hong
            哄:hong 烘:hong
            侯:hou 喉:hou 猴:hou 吼:hou 后:hou 厚:hou 候:hou 乎:hu
            呼:hu 忽:hu 葫:hu 狐:hu 狐:hu 胡:hu 壶:hu 湖:hu 蝴:hu 糊:hu 虎:hu 互:hu 户:hu 护:hu
            花:hua 哗:hua 华:hua 猾:hua 滑:hua 画:hua 划:hua 化:hua 话:hua
            怀:huai 淮:huai 坏:huai 欢:huan 环:huan 还:huan 换:huan 唤:huan 患:huan 缓:huan 幻:huan
            荒:huang 慌:huang 皇:huang 凰:huang 黄:huang 晃:huang 谎:huang 煌:huang 恍:huang
            灰:hui 挥:hui 辉:hui 恢:hui 回:hui 悔:hui 汇:hui 会:hui 绘:hui 惠:hui 毁:hui 慧:hui
            婚:hun 浑:hun 魂:hun 混:hun 馄:hun
            豁:huo 活:huo 火:huo 伙:huo 货:huo 获:huo 祸:huo 惑:huo 霍:huo
            几:ji 讥:ji 击:ji 叽:ji 饥:ji 肌:ji 鸡:ji 姬:ji 积:ji 基:ji 绩:ji 缉:ji 激:ji 及:ji 吉:ji 极:ji 急:ji 疾:ji 棘:ji 辑:ji 籍:ji 集:ji 嫉:ji 己:ji 挤:ji 脊:ji 计:ji 记:ji 际:ji 剂:ji 季:ji 既:ji 济:ji 继:ji 寄:ji 祭:ji 妓:ji 纪:ji 迹:ji 忌:ji 技:ji 企:qi
            家:jia 夹:jia 佳:jia 加:jia 嘉:jia 甲:jia 假:jia 价:jia 架:jia 驾:jia 嫁:jia 稼:jia
            坚:jian 间:jian 艰:jian 监:jian 兼:jian 肩:jian 渐:jian 煎:jian 缄:jian 茧:jian 检:jian 拣:jian 简:jian 俭:jian 剪:jian 减:jian 荐:jian 槛:jian 鉴:jian 践:jian 贱:jian 见:jian 键:jian 箭:jian 件:jian 健:jian 舰:jian 建:jian 剑:jian 渐:jian
            江:jiang 姜:jiang 将:jiang 浆:jiang 僵:jiang 疆:jiang 缰:jiang 讲:jiang 奖:jiang 蒋:jiang 匠:jiang 降:jiang 酱:jiang
            交:jiao 郊:jiao 浇:jiao 骄:jiao 娇:jiao 胶:jiao 教:jiao 角:jiao 脚:jiao 搅:jiao 叫:jiao 较:jiao 轿:jiao 窍:jiao 嚼:jiao
            皆:jie 秸:jie 街:jie 阶:jie 节:jie 拦:jie 杰:jie 捷:jie 睫:jie 截:jie 竭:jie 结:jie 解:jie 姐:jie 介:jie 戒:jie 芥:jie 界:jie 借:jie 届:jie 疥:jie
            巾:jin 今:jin 金:jin 津:jin 筋:jin 仅:jin 紧:jin 谨:jin 锦:jin 尽:jin 劲:jin 近:jin 进:jin 浸:jin 禁:jin 晋:jin 荆:jing
            京:jing 经:jing 精:jing 睛:jing 晶:jing 鲸:jing 惊:jing 粳:jing 井:jing 警:jing 景:jing 颈:jing 静:jing 境:jing 镜:jing 径:jing 痉:jing 竞:jing 净:jing 敬:jing 竟:jing 竞:jing
            究:jiu 纠:jiu 鸠:jiu 揪:jiu 九:jiu 久:jiu 玖:jiu 酒:jiu 旧:jiu 救:jiu 就:jiu 舅:jiu 咎:jiu
            居:ju 驹:ju 拘:ju 狙:ju 疽:ju 驹:ju 局:ju 菊:ju 橘:ju 咀:ju 矩:ju 举:ju 沮:ju 聚:ju 拒:ju 据:ju 巨:ju 具:ju 距:ju 惧:ju 飓:ju 锯:ju 剧:ju
            捐:juan 鹃:juan 圈:juan 倦:juan 绢:juan 卷:juan 眷:juan
            撅:jue 决:jue 诀:jue 绝:jue 崛:jue 掘:jue 倔:jue 爵:jue 嚼:jue
            军:jun 均:jun 菌:jun 钧:jun 俊:jun 骏:jun 峻:jun 竣:jun 郡:jun
            卡:ka 咖:ka 喀:ka
            开:kai 揩:kai 凯:kai 楷:kai 慨:kai 刊:kan 堪:kan 勘:kan 砍:kan 看:kan 坎:kan
            康:kang 慷:kang 糠:kang 扛:kang 抗:kang 亢:kang 炕:kang
            拷:kao 烤:kao 靠:kao 尻:kao
            科:ke 棵:ke 颗:ke 壳:ke 咳:ke 可:ke 渴:ke 克:ke 刻:ke 客:ke 课:ke 肯:ken 啃:ken 恳:ken
            坑:keng 吭:keng
            空:kong 孔:kong 恐:kong 控:kong
            口:kou 扣:kou 寇:kou 叩:kou
            枯:ku 哭:ku 窟:ku 苦:ku 酷:ku 库:ku 裤:ku
            夸:kua 垮:kua 挎:kua 跨:kua
            块:kuai 快:kuai 筷:kuai
            宽:kuan 款:kuan
            狂:kuang 况:kuang 旷:kuang 矿:kuang 框:kuang 筐:kuang
            亏:kui 盔:kui 窥:kui 葵:kui 奎:kui 魁:kui 愧:kui 馈:kui
            滚:kun 昆:kun 捆:kun 困:kun
            扩:kuo 阔:kuo 括:kuo 廓:kuo
            拉:la 喇:la 腊:la 蜡:la 辣:la 啦:la
            来:lai 莱:lai 赖:lai
            兰:lan 拦:lan 栏:lan 蓝:lan 婪:lan 阑:lan 篮:lan 览:lan 揽:lan 缆:lan 懒:lan 烂:lan 滥:lan
            郎:lang 狼:lang 廊:lang 朗:lang 浪:lang
            捞:lao 劳:lao 牢:lao 老:lao 佬:lao 姥:lao 涝:lao 烙:lao
            乐:le 勒:le
            雷:lei 累:lei 垒:lei 泪:lei 类:lei 酹:lei
            棱:leng 冷:leng 愣:leng
            离:li 梨:li 犁:li 黎:li 篱:li 理:li 里:li 礼:li 李:li 鲤:li 力:li 历:li 立:li 丽:li 利:li 例:li 厉:li 励:li 砾:li 吏:li 隶:li 莉:li 栗:li 痢:li
            联:lian 莲:lian 连:lian 帘:lian 怜:lian 涟:lian 廉:lian 脸:lian 敛:lian 练:lian 炼:lian 恋:lian 链:lian
            良:liang 凉:liang 梁:liang 粮:liang 梁:liang 量:liang 两:liang 亮:liang 谅:liang 辆:liang 晾:liang
            了:liao 辽:liao 疗:liao 料:liao 僚:liao 撩:liao 了:liao 廖:liao
            列:lie 裂:lie 烈:lie 劣:lie 猎:lie
            林:lin 临:lin 邻:lin 淋:lin 凛:lin 吝:lin 蔺:lin
            灵:ling 铃:ling 零:ling 龄:ling 陵:ling 领:ling 令:ling 另:ling 岭:ling 翎:ling
            留:liu 流:liu 硫:liu 柳:liu 六:liu 溜:liu
            龙:long 笼:long 隆:long 窿:long 拢:long 陇:long
            楼:lou 漏:lou 露:lou
            卢:lu 芦:lu 庐:lu 炉:lu 鲁:lu 鹿:lu 碌:lu 路:lu 露:lu 录:lu 陆:lu 戮:lu 鹭:lu
            驴:lv 旅:lv 履:lv 吕:lv 铝:lv 绿:lv 律:lv 率:lv 滤:lv
            乱:luan 卵:luan 掠:lue
            略:lue
            轮:lun 论:lun 伦:lun
            落:luo 罗:luo 萝:luo 逻:luo 锣:luo 螺:luo 裸:luo 络:luo 骆:luo
            妈:ma 麻:ma 马:ma 码:ma 玛:ma 骂:ma 吗:ma 嘛:ma
            埋:mai 买:mai 麦:mai 卖:mai 迈:mai 脉:mai
            瞒:man 馒:man 满:man 蛮:man 漫:man 慢:man 曼:man
            忙:mang 芒:mang 盲:mang 茫:mang
            猫:mao 毛:mao 矛:mao 茅:mao 锚:mao 卯:mao 冒:mao 貌:mao 贸:mao 帽:mao
            么:me 没:mei 眉:mei 梅:mei 媒:mei 煤:mei 霉:mei 美:mei 镁:mei 妹:mei 昧:mei 媚:mei 寐:mei
            闷:men 门:men 们:men
            蒙:meng 猛:meng 蒙:meng 锰:meng 梦:meng 孟:meng
            眯:mi 迷:mi 谜:mi 米:mi 密:mi 秘:mi 蜜:mi 觅:mi 宓:mi
            绵:mian 棉:mian 免:mian 面:mian 苗:miao 描:miao 秒:miao 喵:miao 庙:miao 妙:miao 蔑:miao
            灭:mie 民:min 皿:min 抿:min 闽:min
            明:ming 名:ming 命:ming 鸣:ming 铭:ming 冥:ming
            摸:mo 模:mo 膜:mo 魔:mo 抹:mo 末:mo 莫:mo 墨:mo 默:mo 漠:mo 没:mo 陌:mo
            谋:mou 某:mou
            母:mu 亩:mu 牡:mu 墓:mu 暮:mu 幕:mu 慕:mu 木:mu 目:mu 穆:mu 牧:mu 沐:mu
            拿:na 哪:na 那:na 纳:na 娜:na
            乃:nai 奶:nai 耐:nai 乃:nai
            男:nan 南:nan 难:nan
            囊:nang
            挠:nao 脑:nao 闹:nao 恼:nao
            呢:ne
            内:nei 嫩:nen
            能:neng
            妮:ni 泥:ni 尼:ni 你:ni 逆:ni 拟:ni 昵:ni 倪:ni
            年:nian 念:nian 粘:nian 捻:nian
            娘:niang 酿:niang
            鸟:niao 尿:niao
            捏:nie 聂:nie 孽:nie
            您:nin
            宁:ning 凝:ning 拧:ning 柠:ning
            牛:niu 扭:niu 纽:niu
            农:nong 浓:nong 弄:nong
            奴:nu 努:nu 怒:nu
            女:nv 暖:nuan
            虐:nue
            挪:nuo 诺:nuo
            哦:o
            欧:ou 鸥:ou 偶:ou 藕:ou 呕:ou
            扑:pu 铺:pu 仆:pu 蒲:pu 葡:pu 普:pu 浦:pu 谱:pu 曝:pu 瀑:pu
            期:qi 七:qi 妻:qi 欺:qi 漆:qi 齐:qi 奇:qi 祈:qi 骑:qi 旗:qi 企:qi 启:qi 起:qi 器:qi 气:qi 弃:qi 汽:qi 泣:qi 契:qi 砌:qi 迄:qi
            掐:qia 恰:qia 千:qian 牵:qian 铅:qian 谦:qian 签:qian 迁:qian 乾:qian 潜:qian 前:qian 钱:qian 钳:qian 浅:qian 欠:qian 歉:qian 嵌:qian
            枪:qiang 腔:qiang 强:qiang 墙:qiang 抢:qiang 锵:qiang
            悄:qiao 桥:qiao 瞧:qiao 巧:qiao 俏:qiao 壳:qiao 翘:qiao 切:qie 茄:qie 且:qie 怯:qie 窃:qie
            亲:qin 钦:qin 侵:qin 琴:qin 芹:qin 秦:qin 勤:qin 擒:qin 寝:qin
            青:qing 轻:qing 氢:qing 倾:qing 清:qing 晴:qing 氰:qing 情:qing 顷:qing 请:qing 庆:qing 亲:qing
            穷:qiong 琼:qiong
            秋:qiu 丘:qiu 求:qiu 球:qiu 囚:qiu 泅:qiu
            区:qu 曲:qu 驱:qu 屈:qu 躯:qu 趋:qu 渠:qu 取:qu 去:qu 娶:qu 趣:qu
            圈:quan 全:quan 权:quan 泉:quan 拳:quan 痊:quan 劝:quan 券:quan
            缺:que 瘸:que 却:que 确:que 雀:que 鹊:que
            裙:qun 群:qun
            然:ran 燃:ran 染:ran
            嚷:rang 让:rang 壤:rang
            绕:rao 扰:rao
            惹:re 热:re
            人:ren 仁:ren 忍:ren 刃:ren 认:ren 任:ren 妊:ren 甚:ren
            扔:reng 仍:reng
            日:ri
            荣:rong 容:rong 融:rong 熔:rong 溶:rong 绒:rong 冗:rong
            柔:rou 肉:rou 揉:rou
            如:ru 茹:ru 儒:ru 孺:ru 辱:ru 乳:ru 入:ru 褥:ru
            软:ruan
            瑞:rui 锐:rui
            闰:run 润:run
            若:ruo 弱:ruo
            撒:sa 酒:sa
            赛:sai 塞:sai
            三:san 伞:san 散:san
            桑:sang 嗓:sang 丧:sang
            扫:sao 骚:sao 嫂:sao
            色:se 涩:se 瑟:se
            森:sen
            杀:sha 沙:sha 纱:sha 煞:sha 傻:sha 筛:sha 晒:sha
            山:shan 删:shan 闪:shan 扇:shan 善:shan 擅:shan 膳:shan 汕:shan
            伤:shang 商:shang 赏:shang 上:shang 尚:shang
            烧:shao 梢:shao 稍:shao 少:shao 勺:shao 邵:shao
            蛇:she 舌:she 舍:she 社:she 射:she 涉:she 设:she
            申:shen 伸:shen 身:shen 深:shen 神:shen 审:shen 婶:shen 肾:shen 甚:shen 渗:shen 慎:shen
            生:sheng 声:sheng 升:sheng 绳:sheng 省:sheng 盛:sheng 剩:sheng 圣:sheng 胜:sheng
            尸:shi 失:shi 师:shi 诗:shi 虱:shi 狮:shi 施:shi 湿:shi 十:shi 石:shi 拾:shi 时:shi 识:shi 实:shi 食:shi 史:shi 使:shi 始:shi 驶:shi 士:shi 氏:shi 世:shi 市:shi 示:shi 式:shi 事:shi 势:shi 是:shi 适:shi 室:shi 释:shi 试:shi 视:shi 誓:shi 逝:shi 噬:shi
            收:shou 手:shou 守:shou 首:shou 寿:shou 受:shou 狩:shou 授:shou 售:shou 兽:shou 瘦:shou 书:shu 梳:shu 舒:shu 疏:shu 输:shu 蔬:shu 叔:shu 淑:shu 枢:shu 殊:shu 抒:shu 淑:shu 熟:shu 暑:shu 曙:shu 鼠:shu 薯:shu 属:shu 术:shu 述:shu 树:shu 束:shu 数:shu 墅:shu
            刷:shua
            摔:shuai 甩:shuai 帅:shuai 衰:shuai
            拴:shuan 栓:shuan
            双:shuang 霜:shuang 爽:shuang
            水:shui 谁:shui 睡:shui 税:shui
            顺:shun 瞬:shun 舜:shun
            说:shuo 硕:shuo
            丝:si 司:si 私:si 思:si 斯:si 撕:si 死:si 四:si 寺:si 似:si 饲:si 嗣:si
            松:song 宋:song 送:song 颂:song 诵:song
            搜:sou
            速:su 俗:su 素:su 宿:su 诉:su 肃:su 塑:su 缩:su 苏:su 酥:su
            酸:suan 蒜:suan 算:suan
            虽:sui 随:sui 岁:sui 碎:sui 穗:sui 隧:sui 遂:sui
            孙:sun 损:sun 笋:sun 荪:sun
            缩:suo 所:suo 索:suo 锁:suo 索:suo
            他:ta 她:ta 它:ta 塔:ta 踏:ta 獭:ta
            台:tai 抬:tai 太:tai 态:tai 泰:tai 胎:tai
            贪:tan 摊:tan 滩:tan 谈:tan 坛:tan 毯:tan 叹:tan 炭:tan 探:tan 坦:tan 碳:tan
            汤:tang 唐:tang 糖:tang 塘:tang 堂:tang 膛:tang 躺:tang 淌:tang 趟:tang 烫:tang
            掏:tao 桃:tao 逃:tao 陶:tao 讨:tao 套:tao
            特:te
            疼:teng 腾:teng
            梯:ti 踢:ti 提:ti 题:ti 体:ti 替:ti 剃:ti 涕:ti
            天:tian 田:tian 甜:tian 填:tian 添:tian
            挑:tiao 条:tiao 跳:tiao 调:tiao
            贴:tie 铁:tie 帖:tie
            听:ting 厅:ting 亭:ting 庭:ting 停:ting 挺:ting
            通:tong 同:tong 铜:tong 桐:tong 童:tong 桶:tong 统:tong 痛:tong
            偷:tou 头:tou 投:tou 透:tou
            突:tu 图:tu 徒:tu 途:tu 涂:tu 土:tu 吐:tu 兔:tu
            团:tuan
            推:tui 腿:tui 退:tui 褪:tui
            吞:tun 屯:tun
            拖:tuo 托:tuo 鸵:tuo 妥:tuo 椭:tuo
            挖:wa 娃:wa 瓦:wa 袜:wa
            歪:wai 外:wai
            弯:wan 湾:wan 丸:wan 完:wan 玩:wan 顽:wan 挽:wan 晚:wan 碗:wan 万:wan 腕:wan
            王:wang 网:wang 往:wang 旺:wang 望:wang 忘:wang 妄:wang
            威:wei 微:wei 巍:wei 危:wei 韦:wei 违:wei 围:wei 桅:wei 唯:wei 惟:wei 维:wei 伟:wei 伪:wei 尾:wei 纬:wei 委:wei 卫:wei 未:wei 位:wei 味:wei 畏:wei 胃:wei 喂:wei 谓:wei 慰:wei 魏:wei
            温:wen 文:wen 纹:wen 闻:wen 稳:wen 问:wen 吻:wen 瘟:wen
            翁:weng 瓮:weng
            窝:wo 我:wo 握:wo 卧:wo 沃:wo
            乌:wu 污:wu 巫:wu 屋:wu 无:wu 毋:wu 吴:wu 五:wu 午:wu 武:wu 舞:wu 务:wu 物:wu 误:wu 悟:wu 雾:wu
            夕:xi 西:xi 吸:xi 希:xi 息:xi 悉:xi 牺:xi 惜:xi 稀:xi 溪:xi 熄:xi 熙:xi 膝:xi 习:xi 席:xi 袭:xi 喜:xi 洗:xi 系:xi 细:xi 戏:xi
            瞎:xia 侠:xia 狭:xia 下:xia 夏:xia 吓:xia
            先:xian 掀:xian 鲜:xian 闲:xian 弦:xian 咸:xian 贤:xian 衔:xian 嫌:xian 显:xian 险:xian 县:xian 现:xian 线:xian 限:xian 宪:xian 献:xian 陷:xian 馅:xian 羡:xian
            相:xiang 香:xiang 乡:xiang 箱:xiang 厢:xiang 湘:xiang 襄:xiang 镶:xiang 详:xiang 享:xiang 响:xiang 想:xiang 向:xiang 象:xiang 像:xiang 项:xiang 巷:xiang 橡:xiang
            消:xiao 销:xiao 宵:xiao 霄:xiao 嚣:xiao 晓:xiao 小:xiao 孝:xiao 校:xiao 笑:xiao 效:xiao 啸:xiao 肖:xiao
            些:xie 歇:xie 鞋:xie 协:xie 斜:xie 携:xie 写:xie 泄:xie 卸:xie 谢:xie 泻:xie 蟹:xie
            心:xin 辛:xin 欣:xin 新:xin 薪:xin 信:xin
            星:xing 腥:xing 刑:xing 行:xing 形:xing 型:xing 醒:xing 兴:xing 幸:xing 性:xing 姓:xing 杏:xing
            兄:xiong 胸:xiong 雄:xiong 熊:xiong
            修:xiu 休:xiu 羞:xiu 朽:xiu 秀:xiu 绣:xiu 锈:xiu 嗅:xiu
            虚:xu 需:xu 须:xu 许:xu 序:xu 叙:xu 绪:xu 续:xu 蓄:xu 畜:xu 婿:xu
            宣:xuan 轩:xuan 喧:xuan 悬:xuan 旋:xuan 玄:xuan 选:xuan 眩:xuan 绚:xuan
            削:xue 穴:xue 学:xue 雪:xue 血:xue
            寻:xun 巡:xun 询:xun 循:xun 训:xun 讯:xun 迅:xun
            丫:ya 压:ya 鸦:ya 鸭:ya 牙:ya 芽:ya 崖:ya 涯:ya 衙:ya 哑:ya 亚:ya 讶:ya
            咽:yan 烟:yan 淹:yan 盐:yan 严:yan 言:yan 颜:yan 炎:yan 沿:yan 研:yan 眼:yan 衍:yan 掩:yan 厌:yan 艳:yan 验:yan 雁:yan 燕:yan 咽:yan 宴:yan
            央:yang 秧:yang 扬:yang 羊:yang 阳:yang 杨:yang 仰:yang 养:yang 样:yang 漾:yang
            邀:yao 腰:yao 妖:yao 摇:yao 遥:yao 窑:yao 谣:yao 咬:yao 药:yao 要:yao 钥:yao 耀:yao
            爷:ye 也:ye 野:ye 业:ye 叶:ye 页:ye 夜:ye 液:ye 腋:ye
            一:yi 衣:yi 医:yi 依:yi 伊:yi 仪:yi 宜:yi 姨:yi 遗:yi 移:yi 疑:yi 乙:yi 已:yi 以:yi 蚁:yi 椅:yi 义:yi 亿:yi 忆:yi 艺:yi 议:yi 译:yi 异:yi 役:yi 抑:yi 易:yi 疫:yi 益:yi 溢:yi 意:yi 毅:yi 忆:yi 翼:yi
            因:yin 阴:yin 音:yin 银:yin 淫:yin 饮:yin 尹:yin 隐:yin 印:yin
            应:ying 英:ying 樱:ying 鹰:ying 迎:ying 盈:ying 营:ying 赢:ying 影:ying 映:ying 硬:ying
            哟:yo
            拥:yong 永:yong 勇:yong 泳:yong 涌:yong 用:yong 佣:yong
            优:you 忧:you 幽:you 尤:you 由:you 犹:you 油:you 邮:you 游:you 友:you 有:you 右:you 佑:you 幼:you 诱:you 又:you
            于:yu 余:yu 鱼:yu 娱:yu 渔:yu 逾:yu 愚:yu 榆:yu 与:yu 予:yu 羽:yu 雨:yu 语:yu 玉:yu 芋:yu 育:yu 郁:yu 浴:yu 预:yu 域:yu 欲:yu 遇:yu 御:yu 寓:yu 裕:yu 誉:yu 驭:yu
            冤:yuan 渊:yuan 元:yuan 园:yuan 原:yuan 圆:yuan 援:yuan 缘:yuan 源:yuan 远:yuan 院:yuan 愿:yuan 怨:yuan
            曰:yue 约:yue 月:yue 阅:yue 悦:yue 越:yue 跃:yue 乐:yue
            晕:yun 云:yun 匀:yun 允:yun 运:yun 酝:yun 孕:yun 韵:yun
            杂:za 砸:za
            灾:zai 栽:zai 宰:zai 载:zai 在:zai 再:zai
            咱:zan 赞:zan 暂:zan 攒:zan
            脏:zang 葬:zang
            遭:zao 糟:zao 早:zao 枣:zao 澡:zao 灶:zao 造:zao 噪:zao 燥:zao
            则:ze 责:ze 择:ze 泽:ze
            贼:zei
            怎:zen
            增:zeng 赠:zeng
            渣:zha 扎:zha 眨:zha 炸:zha 诈:zha
            摘:zhai 窄:zhai 债:zhai 寨:zhai
            沾:zhan 粘:zhan 展:zhan 占:zhan 战:zhan 站:zhan 绽:zhan
            张:zhang 章:zhang 掌:zhang 丈:zhang 杖:zhang 账:zhang 障:zhang 胀:zhang 彰:zhang
            朝:zhao 找:zhao 照:zhao 罩:zhao 兆:zhao 肇:zhao
            折:zhe 遮:zhe 者:zhe 这:zhe 浙:zhe
            针:zhen 侦:zhen 真:zhen 诊:zhen 震:zhen 振:zhen 镇:zhen 阵:zhen
            蒸:zheng 争:zheng 征:zheng 睁:zheng 拯:zheng 整:zheng 正:zheng 证:zheng 政:zheng 症:zheng 郑:zheng
            之:zhi 支:zhi 汁:zhi 知:zhi 织:zhi 脂:zhi 蜘:zhi 执:zhi 直:zhi 侄:zhi 值:zhi 职:zhi 植:zhi 殖:zhi 止:zhi 址:zhi 指:zhi 趾:zhi 只:zhi 旨:zhi 至:zhi 志:zhi 制:zhi 质:zhi 治:zhi 滞:zhi 致:zhi 智:zhi 置:zhi 秩:zhi 痔:zhi
            中:zhong 忠:zhong 钟:zhong 终:zhong 肿:zhong 种:zhong 重:zhong 众:zhong
            周:zhou 粥:zhou 洲:zhou 轴:zhou 肘:zhou 皱:zhou 宙:zhou 昼:zhou
            朱:zhu 珠:zhu 诸:zhu 猪:zhu 竹:zhu 烛:zhu 主:zhu 煮:zhu 嘱:zhu 住:zhu 注:zui 助:zhu 筑:zhu 驻:zhu 柱:zhu 蛀:zhu 祝:zhu 著:zhu 铸:zhu
            抓:zhua
            拽:zhuai
            专:zhuan 砖:zhuan 转:zhuan 赚:zhuan 撰:zhuan
            庄:zhuang 桩:zhuang 装:zhuang 壮:zhuang 撞:zhuang 状:zhuang
            追:zhui 准:zhun
            捉:zhuo 卓:zhuo 着:zhuo 琢:zhuo
            子:zi 字:zi 自:zi 紫:zi 孜:zi 籽:zi 渍:zi
            宗:zong 综:zong 总:zong 纵:zong 棕:zong
            走:zou 奏:zou 揍:zou
            租:zu 足:zu 卒:zu 族:zu 阻:zu 组:zu 祖:zu 诅:zu
            嘴:zui 最:zui 罪:zui 醉:zui
            尊:zun 遵:zun
            昨:zuo 作:zuo 坐:zuo 座:zuo 做:zuo
        """.trimIndent()

        val map = mutableMapOf<Char, String>()
        for (line in data.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val entries = trimmed.split("\\s+".toRegex())
            for (entry in entries) {
                val colonIndex = entry.indexOf(':')
                if (colonIndex > 0) {
                    val chStr = entry.substring(0, colonIndex)
                    val py = entry.substring(colonIndex + 1)
                    if (chStr.isNotEmpty() && py.isNotEmpty()) {
                        val ch = chStr[0]
                        if (!map.containsKey(ch)) {
                            map[ch] = py
                        }
                    }
                }
            }
        }
        return map
    }
}
