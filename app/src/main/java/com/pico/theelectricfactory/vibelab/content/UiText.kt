package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.staticCompositionLocalOf
import com.pico.theelectricfactory.vibelab.game.Ingredient
import com.pico.theelectricfactory.vibelab.game.Shift
import com.pico.theelectricfactory.vibelab.game.Tip

/**
 * Every piece of text the panels show, in one language: [English] and [Chinese] (Simplified). Each is
 * built with every parameter named and none defaulted, so a string missing from either one does not
 * compile. Game data (tips, ingredients, shifts, recipes) carries no text of its own: it is turned
 * into words here, with exhaustive `when`s (recipes by their id, [Recipe.name][com.pico.theelectricfactory.vibelab.game.Recipe.name]).
 *
 * Panels read it from [LocalUiText], which `DeliStage` provides to every panel from the player's
 * [Language]; changing it recomposes the panels in place. Money keeps its £ in both languages
 * ([money]).
 */
internal class UiText(
    // Name of the game, as written on the panels.
    val brand: String,

    // Table choice.
    val whereCooking: String,
    val whereCookingBody: String,
    val lookingForTable: String,
    val noTableYet: String,
    val lookAtTable: String,
    val tableFound: String,
    val tableFoundSmall: String,
    val tableFoundBody: String,
    val playOnThisTable: String,
    val useVirtualInstead: String,
    val useRealTable: String,
    val useVirtual: String,
    val keepTable: String,

    // Shift card.
    val shifts: String,
    val locked: String,
    val chillMode: String,
    val chillTag: String,
    val chillLocked: String,
    val rushMode: String,
    val rushTag: String,
    val rushLocked: String,
    val settings: String,
    val leaveGame: String,
    val todaysShift: String,
    val shift: (Int) -> String,
    val goal: String,
    val time: String,
    val bestRating: String,
    val bestTill: String,
    val customersAtOnce: (Int) -> String,
    val startShift: String,
    val howLong: String,
    val endless: String,
    val longest: String,
    val mostOrders: String,
    val rushBody: String,
    val startRush: String,
    val takeYourTime: String,
    val freePlay: String,
    val chillBody: String,
    val startChill: String,
    /** A career shift's name, by its number. */
    val shiftName: (Int) -> String,

    // Orders and order cards.
    val orders: String,
    val noCustomers: String,
    val waiting: (Int) -> String,
    val vip: String,
    val servedStamp: String,
    val walkedOutStamp: String,
    val ticketLostStamp: String,
    val addedToTill: String,
    val noRush: String,

    // Ticket.
    val boardRight: String,
    val boardLeft: String,
    val order: String,
    val orderNumber: (Int) -> String,
    val waitingDots: String,
    val nextCustomer: String,
    val addNext: String,
    val topItFooter: String,

    // Takings panel.
    val takings: String,
    val servedCount: (Int) -> String,
    val bestAmount: (String) -> String,
    val noRecordYet: String,
    val setOne: String,
    val newBest: String,
    val toBeat: (String) -> String,
    val goalAmount: (String) -> String,
    val goalReached: String,
    val toGo: (String) -> String,
    val endShiftEarly: String,

    // Pause.
    val paused: String,
    val pausedBody: String,
    val resume: String,
    val restartShift: String,
    val shiftMenu: String,

    // Result receipt.
    val shiftComplete: String,
    val thanks: String,
    val paidStamp: String,
    val totalTakings: String,
    val replay: String,
    val nextShift: String,
    val shiftsButton: String,
    val shiftOver: String,
    val soClose: String,
    val shortStamp: String,
    val outOfStars: String,
    val customersUnhappy: String,
    val shortOfGoal: String,
    val youTook: (till: String, goal: String) -> String,
    val retry: String,
    val ordersServed: String,
    val walkedOut: String,
    val shiftGoal: String,
    val rushOver: String,
    val newRecord: String,
    val whatARush: String,
    val onTheClock: String,
    val yourRecords: String,

    // Tutorial.
    val howToPlay: String,
    val timePaused: String,
    val gotIt: String,
    val go: String,
    val tipTitle: (Tip) -> String,
    val tipText: (Tip) -> String,

    // Stickers, and the ticket's footer after a bread mistake.
    val dreamSandwich: String,
    val wow: String,
    val yummy: String,
    val delivered: String,
    val startWithBread: String,
    val breadFirst: String,
    val finishWithBread: String,
    val topItWithBread: String,
    val neededBreadOnTop: String,
    val wrongIngredient: String,
    val notQuite: String,
    val tooSlow: String,
    val shuffle: String,
    val faster: String,
    val notFinishedYet: String,

    // Settings.
    val music: String,
    val on: String,
    val off: String,
    val soundEffects: String,
    val language: String,
    val resetTutorial: String,
    val tutorialNext: String,
    val changeTable: String,
    val done: String,

    // Leave.
    val leaveDeli: String,
    val progressSaved: String,
    val leave: String,
    val stay: String,

    // Game data.
    val ingredient: (Ingredient) -> String,
    /** A recipe's name, from its id ([com.pico.theelectricfactory.vibelab.game.Recipe.name]). */
    val recipe: (String) -> String,
) {
    /** What closes a tip that waits for its button: "Go!" on the last tutorial step. */
    fun tipButton(tip: Tip): String = if (tip == Tip.PATIENCE) go else gotIt

    /** The name shown for any shift, Rush and Chill mode included. */
    fun shiftTitle(shift: Shift): String =
        when {
            shift.isRush -> rushMode
            shift.chill -> chillMode
            else -> shiftName(shift.number)
        }

    /** "Snack Stack Deli · Shift 2": the result receipt's kicker. */
    fun receiptKicker(shift: Shift): String = "$brand · " + if (shift.endless) shiftTitle(shift) else shift(shift.number)

    companion object {
        val English = UiText(
            brand = "Snack Stack Deli",
            whereCooking = "Where are we cooking?",
            whereCookingBody = "Set the deli up on a real table in your room, or use the virtual counter.",
            lookingForTable = "Looking for a table…",
            noTableYet = "No table yet. Look at the table you want to use, and check it is part of your room setup in the headset's settings.",
            lookAtTable = "Look at the table you want to use.",
            tableFound = "Table found!",
            tableFoundSmall = "It is lit up in the room. It is smaller than the counter: some things may hang over its edge.",
            tableFoundBody = "It is lit up in the room, with the counter's place marked.",
            playOnThisTable = "Play on this table",
            useVirtualInstead = "Use the virtual counter instead",
            useRealTable = "Use a real table",
            useVirtual = "Use the virtual counter",
            keepTable = "Keep the current table",
            shifts = "Shifts",
            locked = "Locked",
            chillMode = "Chill mode",
            chillTag = "No rush at all",
            chillLocked = "Pass shift 1 to unlock",
            rushMode = "Rush mode",
            rushTag = "Endless challenge",
            rushLocked = "Pass shift 2 to unlock",
            settings = "Settings",
            leaveGame = "Leave game",
            todaysShift = "Today's shift",
            shift = { "Shift $it" },
            goal = "Goal",
            time = "Time",
            bestRating = "Best rating",
            bestTill = "Best till",
            customersAtOnce = { "Up to $it customers at once. Keep them smiling!" },
            startShift = "Start shift",
            howLong = "How long can you last?",
            endless = "Endless",
            longest = "Longest",
            mostOrders = "Most orders",
            rushBody = "It gets harder the longer you last. Lose all three stars and it's over.",
            startRush = "Start rush",
            takeYourTime = "Take your time",
            freePlay = "Free play",
            chillBody = "No patience, no clock, no stars to lose: every recipe you have unlocked, at your own pace. Pause to leave.",
            startChill = "Start chilling",
            shiftName = {
                when (it) {
                    1 -> "Opening day"
                    2 -> "Morning crowd"
                    3 -> "Lunch rush"
                    4 -> "Afternoon"
                    5 -> "Dinner rush"
                    else -> "Shift $it"
                }
            },
            orders = "Orders",
            noCustomers = "No customers",
            waiting = { "$it waiting" },
            vip = "VIP",
            servedStamp = "Served!",
            walkedOutStamp = "Walked out!",
            ticketLostStamp = "Ticket lost!",
            addedToTill = "added to the till",
            noRush = "No rush",
            boardRight = " · Right ▶",
            boardLeft = " · ◀ Left",
            order = "Order",
            orderNumber = { "Order #$it" },
            waitingDots = "Waiting…",
            nextCustomer = "The next customer is on their way.",
            addNext = "Add ↓",
            topItFooter = "Top it with bread, then ring the bell!",
            takings = "Takings",
            servedCount = { "$it served" },
            bestAmount = { "Best $it" },
            noRecordYet = "No record yet",
            setOne = "Set one!",
            newBest = "New best!",
            toBeat = { "$it to beat" },
            goalAmount = { "Goal $it" },
            goalReached = "Goal reached!",
            toGo = { "$it to go" },
            endShiftEarly = "End shift early",
            paused = "Paused",
            pausedBody = "The customers will wait. Promise.",
            resume = "Resume",
            restartShift = "Restart shift",
            shiftMenu = "Shift menu",
            shiftComplete = "Shift complete!",
            thanks = "Thanks for stacking!",
            paidStamp = "Paid",
            totalTakings = "Total takings",
            replay = "Replay",
            nextShift = "Next shift",
            shiftsButton = "Shifts",
            shiftOver = "Shift over",
            soClose = "So close!",
            shortStamp = "Short",
            outOfStars = "Out of stars",
            customersUnhappy = "The customers left unhappy.",
            shortOfGoal = "Short of the goal",
            youTook = { till, goal -> "You took $till of $goal" },
            retry = "Retry",
            ordersServed = "Orders served",
            walkedOut = "Walked out",
            shiftGoal = "Shift goal",
            rushOver = "Rush over",
            newRecord = "A new record!",
            whatARush = "What a rush!",
            onTheClock = "on the clock",
            yourRecords = "Your records",
            howToPlay = "How to play",
            timePaused = "Time is paused until you do it.",
            gotIt = "Got it",
            go = "Go!",
            tipTitle = {
                when (it) {
                    Tip.WELCOME -> "Welcome to the deli!"
                    Tip.ORDERS -> "Orders"
                    Tip.BREAD_FIRST -> "Bread first"
                    Tip.FILLINGS -> "Stack it up"
                    Tip.BREAD_ON_TOP -> "Bread on top"
                    Tip.BELL -> "Serve it!"
                    Tip.PATIENCE -> "Ready?"
                    Tip.SAUCE -> "Sauces"
                    Tip.RUN -> "Two in a row"
                    Tip.MIDDLE_BREAD -> "Double decker"
                    Tip.THIRD_ROW -> "New ingredients!"
                    Tip.SHUFFLE -> "Shuffle!"
                    Tip.BREAD_RULE -> "Mind the bread"
                    Tip.DOUBLE_BOARD -> "Two boards!"
                    Tip.VIP -> "VIP!"
                    Tip.GOAL -> "Goal reached!"
                    Tip.NOT_QUITE -> "Not finished!"
                    Tip.WALKED_OUT -> "They walked out!"
                }
            },
            tipText = {
                when (it) {
                    Tip.WELCOME -> "We'll make your first sandwich together! The clock is frozen until you finish it."
                    Tip.ORDERS -> "Customers' orders arrive here. Make the one on the right first."
                    Tip.BREAD_FIRST -> "Every sandwich starts with bread. Drag a slice from the basket onto the board."
                    Tip.FILLINGS -> "Add the fillings in the ticket's order, bottom to top."
                    Tip.BREAD_ON_TOP -> "Finish it with a slice of bread on top."
                    Tip.BELL -> "Ring the bell to serve the sandwich."
                    Tip.PATIENCE -> "Reach the goal before the shift ends. The clock starts ticking now!"
                    Tip.SAUCE -> "Pick up the bottle and pour it over the sandwich."
                    Tip.RUN -> "x2 means that ingredient goes on twice, one right after the other."
                    Tip.MIDDLE_BREAD -> "Big sandwiches can have bread in the middle too!"
                    Tip.THIRD_ROW -> "A third row of ingredients has arrived at the back of the tray."
                    Tip.SHUFFLE -> "The ingredients swapped places! Find them before they go back — it only lasts a few seconds."
                    Tip.BREAD_RULE -> "Every sandwich starts and ends with a slice of bread."
                    Tip.DOUBLE_BOARD ->
                        "Make two orders at once: the 1st on the right board, the 2nd on the left. The bell serves every finished sandwich."
                    Tip.VIP -> "A golden order pays double, but this customer won't wait long. Be quick!"
                    Tip.GOAL -> "You can end the shift now, or keep serving to beat your best takings."
                    Tip.NOT_QUITE ->
                        "Ringing the bell before the sandwich is done loses the order and half a star. Finish it, bread on top included, then ring."
                    Tip.WALKED_OUT ->
                        "When a customer's patience runs out they leave, and you lose half a star. Lose them all and the shift is over."
                }
            },
            dreamSandwich = "Dream sandwich!",
            wow = "Wow!",
            yummy = "Yummy!",
            delivered = "Delivered!",
            startWithBread = "Start with bread!",
            breadFirst = "Bread first!",
            finishWithBread = "Finish with bread on top!",
            topItWithBread = "Top it with bread!",
            neededBreadOnTop = "It needed bread on top!",
            wrongIngredient = "Wrong ingredient!",
            notQuite = "Not quite!",
            tooSlow = "Too slow!",
            shuffle = "Shuffle!",
            faster = "Faster!",
            notFinishedYet = "Not finished yet!",
            music = "Music",
            on = "On",
            off = "Off",
            soundEffects = "Sound effects",
            language = "Language",
            resetTutorial = "Reset tutorial",
            tutorialNext = "The tutorial plays when you start a shift.",
            changeTable = "Change table",
            done = "Done",
            leaveDeli = "Leave the deli?",
            progressSaved = "Your progress is saved.",
            leave = "Leave",
            stay = "Stay",
            ingredient = {
                when (it) {
                    Ingredient.BREAD -> "Bread"
                    Ingredient.HAM -> "Ham"
                    Ingredient.SALAMI -> "Salami"
                    Ingredient.BACON -> "Bacon"
                    Ingredient.CHICKEN -> "Grilled chicken"
                    Ingredient.PATTY -> "Patty"
                    Ingredient.EGG -> "Egg"
                    Ingredient.CHEESE -> "Cheese"
                    Ingredient.LETTUCE -> "Lettuce"
                    Ingredient.TOMATO -> "Tomato"
                    Ingredient.ONION -> "Onion"
                    Ingredient.PICKLES -> "Pickles"
                    Ingredient.AVOCADO -> "Avocado"
                    Ingredient.PEPPER -> "Pepper"
                    Ingredient.PINEAPPLE -> "Pineapple"
                    Ingredient.ANCHOVIES -> "Anchovies"
                    Ingredient.MUSHROOM -> "Mushroom"
                    Ingredient.KIWI -> "Kiwi"
                    Ingredient.CUCUMBER -> "Cucumber"
                    Ingredient.KETCHUP -> "Ketchup"
                    Ingredient.MAYO -> "Mayo"
                    Ingredient.MUSTARD -> "Mustard"
                    Ingredient.BBQ -> "BBQ"
                }
            },
            // Recipe ids are their English names.
            recipe = { it },
        )

        val Chinese = UiText(
            brand = "三明治叠叠乐",
            whereCooking = "在哪儿开店？",
            whereCookingBody = "把熟食店摆在房间里的真实桌子上，或者使用虚拟柜台。",
            lookingForTable = "正在寻找桌子…",
            noTableYet = "还没找到桌子。请看向你想用的桌子，并确认它已加入头显设置里的房间布局。",
            lookAtTable = "请看向你想用的桌子。",
            tableFound = "找到桌子了！",
            tableFoundSmall = "桌子已在房间里亮起。它比柜台小，有些东西可能会超出桌边。",
            tableFoundBody = "桌子已在房间里亮起，柜台的位置也标好了。",
            playOnThisTable = "就用这张桌子",
            useVirtualInstead = "改用虚拟柜台",
            useRealTable = "使用真实桌子",
            useVirtual = "使用虚拟柜台",
            keepTable = "保留当前桌子",
            shifts = "班次",
            locked = "未解锁",
            chillMode = "休闲模式",
            chillTag = "完全不赶时间",
            chillLocked = "通过第 1 班解锁",
            rushMode = "高峰模式",
            rushTag = "无尽挑战",
            rushLocked = "通过第 2 班解锁",
            settings = "设置",
            leaveGame = "退出游戏",
            todaysShift = "今日班次",
            shift = { "第 $it 班" },
            goal = "目标",
            time = "时间",
            bestRating = "最佳评分",
            bestTill = "最高营业额",
            customersAtOnce = { "最多同时有 $it 位顾客。让他们开开心心！" },
            startShift = "开始营业",
            howLong = "你能坚持多久？",
            endless = "无尽",
            longest = "最长时间",
            mostOrders = "最多订单",
            rushBody = "坚持越久越难。三颗星全丢就结束了。",
            startRush = "开始高峰",
            takeYourTime = "慢慢来",
            freePlay = "自由游玩",
            chillBody = "没有耐心条，没有时钟，也不会丢星：已解锁的所有食谱，按你的节奏来做。暂停即可离开。",
            startChill = "开始放松",
            shiftName = {
                when (it) {
                    1 -> "开张日"
                    2 -> "早间人潮"
                    3 -> "午餐高峰"
                    4 -> "午后时光"
                    5 -> "晚餐高峰"
                    else -> "第 $it 班"
                }
            },
            orders = "订单",
            noCustomers = "暂无顾客",
            waiting = { "$it 位等待中" },
            vip = "VIP",
            servedStamp = "已上菜！",
            walkedOutStamp = "走掉了！",
            ticketLostStamp = "订单丢了！",
            addedToTill = "已入账",
            noRush = "不着急",
            boardRight = " · 右 ▶",
            boardLeft = " · ◀ 左",
            order = "订单",
            orderNumber = { "订单 #$it" },
            waitingDots = "等待中…",
            nextCustomer = "下一位顾客正在路上。",
            addNext = "放 ↓",
            topItFooter = "盖上面包，再按铃！",
            takings = "营业额",
            servedCount = { "已完成 $it 单" },
            bestAmount = { "最高 $it" },
            noRecordYet = "暂无纪录",
            setOne = "创个纪录！",
            newBest = "新纪录！",
            toBeat = { "还差 $it 破纪录" },
            goalAmount = { "目标 $it" },
            goalReached = "达成目标！",
            toGo = { "还差 $it" },
            endShiftEarly = "提前下班",
            paused = "已暂停",
            pausedBody = "顾客会等你的，保证。",
            resume = "继续",
            restartShift = "重新开始本班",
            shiftMenu = "班次菜单",
            shiftComplete = "营业完成！",
            thanks = "辛苦啦，叠得漂亮！",
            paidStamp = "已付",
            totalTakings = "总营业额",
            replay = "再玩一次",
            nextShift = "下一班",
            shiftsButton = "班次",
            shiftOver = "营业结束",
            soClose = "差一点！",
            shortStamp = "未达标",
            outOfStars = "星星用光了",
            customersUnhappy = "顾客们不高兴地走了。",
            shortOfGoal = "未达成目标",
            youTook = { till, goal -> "你赚了 $till，目标 $goal" },
            retry = "重试",
            ordersServed = "完成订单",
            walkedOut = "走掉的顾客",
            shiftGoal = "本班目标",
            rushOver = "高峰结束",
            newRecord = "新纪录诞生！",
            whatARush = "好一场高峰！",
            onTheClock = "坚持时间",
            yourRecords = "你的纪录",
            howToPlay = "玩法",
            timePaused = "完成之前，时间暂停。",
            gotIt = "知道了",
            go = "开始！",
            tipTitle = {
                when (it) {
                    Tip.WELCOME -> "欢迎来到熟食店！"
                    Tip.ORDERS -> "订单"
                    Tip.BREAD_FIRST -> "先放面包"
                    Tip.FILLINGS -> "叠起来"
                    Tip.BREAD_ON_TOP -> "盖上面包"
                    Tip.BELL -> "上菜！"
                    Tip.PATIENCE -> "准备好了吗？"
                    Tip.SAUCE -> "酱料"
                    Tip.RUN -> "连放两份"
                    Tip.MIDDLE_BREAD -> "双层三明治"
                    Tip.THIRD_ROW -> "新食材！"
                    Tip.SHUFFLE -> "大洗牌！"
                    Tip.BREAD_RULE -> "注意面包"
                    Tip.DOUBLE_BOARD -> "两块砧板！"
                    Tip.VIP -> "VIP！"
                    Tip.GOAL -> "达成目标！"
                    Tip.NOT_QUITE -> "还没做完！"
                    Tip.WALKED_OUT -> "顾客走了！"
                }
            },
            tipText = {
                when (it) {
                    Tip.WELCOME -> "我们一起做第一个三明治吧！做完之前，时钟不会走。"
                    Tip.ORDERS -> "顾客的订单会出现在这里。先做最右边那一单。"
                    Tip.BREAD_FIRST -> "每个三明治都从面包开始。从篮子里拿一片面包，放到砧板上。"
                    Tip.FILLINGS -> "按小票上的顺序，从下往上放馅料。"
                    Tip.BREAD_ON_TOP -> "最后在顶上盖一片面包。"
                    Tip.BELL -> "按铃，把三明治端给顾客。"
                    Tip.PATIENCE -> "在营业结束前达成目标。时钟现在开始走啦！"
                    Tip.SAUCE -> "拿起酱瓶，淋在三明治上。"
                    Tip.RUN -> "x2 表示这种食材要连着放两次。"
                    Tip.MIDDLE_BREAD -> "大号三明治中间也可以夹一片面包！"
                    Tip.THIRD_ROW -> "托盘后面新增了一排食材。"
                    Tip.SHUFFLE -> "食材换位置了！趁它们换回去之前找到它们——只持续几秒钟。"
                    Tip.BREAD_RULE -> "每个三明治都以面包开始，也以面包结束。"
                    Tip.DOUBLE_BOARD -> "同时做两单：第 1 单在右边砧板，第 2 单在左边。按铃会送出所有做好的三明治。"
                    Tip.VIP -> "金色订单付双倍，但这位顾客可没什么耐心。动作要快！"
                    Tip.GOAL -> "现在就可以下班，也可以继续做，刷新最高营业额。"
                    Tip.NOT_QUITE -> "三明治没做完就按铃，会丢掉这单和半颗星。先做完（包括顶上的面包）再按铃。"
                    Tip.WALKED_OUT -> "顾客耐心耗尽就会离开，你会丢半颗星。星星全丢，本班就结束了。"
                }
            },
            dreamSandwich = "梦幻三明治！",
            wow = "哇哦！",
            yummy = "好吃！",
            delivered = "送达！",
            startWithBread = "先放面包！",
            breadFirst = "面包先放！",
            finishWithBread = "最后盖上面包！",
            topItWithBread = "盖上面包！",
            neededBreadOnTop = "顶上少了面包！",
            wrongIngredient = "放错食材了！",
            notQuite = "还差一点！",
            tooSlow = "太慢了！",
            shuffle = "大洗牌！",
            faster = "加速！",
            notFinishedYet = "还没做完！",
            music = "音乐",
            on = "开",
            off = "关",
            soundEffects = "音效",
            language = "语言",
            resetTutorial = "重置教程",
            tutorialNext = "开始营业时会播放教程。",
            changeTable = "更换桌子",
            done = "完成",
            leaveDeli = "要离开熟食店吗？",
            progressSaved = "你的进度已保存。",
            leave = "离开",
            stay = "留下",
            ingredient = {
                when (it) {
                    Ingredient.BREAD -> "面包"
                    Ingredient.HAM -> "火腿"
                    Ingredient.SALAMI -> "萨拉米"
                    Ingredient.BACON -> "培根"
                    Ingredient.CHICKEN -> "烤鸡肉"
                    Ingredient.PATTY -> "肉饼"
                    Ingredient.EGG -> "鸡蛋"
                    Ingredient.CHEESE -> "芝士"
                    Ingredient.LETTUCE -> "生菜"
                    Ingredient.TOMATO -> "番茄"
                    Ingredient.ONION -> "洋葱"
                    Ingredient.PICKLES -> "酸黄瓜"
                    Ingredient.AVOCADO -> "牛油果"
                    Ingredient.PEPPER -> "甜椒"
                    Ingredient.PINEAPPLE -> "菠萝"
                    Ingredient.ANCHOVIES -> "凤尾鱼"
                    Ingredient.MUSHROOM -> "蘑菇"
                    Ingredient.KIWI -> "猕猴桃"
                    Ingredient.CUCUMBER -> "黄瓜"
                    Ingredient.KETCHUP -> "番茄酱"
                    Ingredient.MAYO -> "蛋黄酱"
                    Ingredient.MUSTARD -> "芥末酱"
                    Ingredient.BBQ -> "烧烤酱"
                }
            },
            recipe = { CHINESE_RECIPES[it] ?: it },
        )

        /** Recipe names in Chinese, by id: every recipe needs one. */
        val CHINESE_RECIPES: Map<String, String> = mapOf(
            "BLT Deluxe" to "豪华 BLT",
            "Ham & Cheese" to "火腿芝士",
            "Egg Mayo" to "鸡蛋沙拉",
            "Bacon & Egg" to "培根鸡蛋",
            "Ploughman's" to "农夫三明治",
            "Chicken Mayo" to "蛋黄酱鸡肉",
            "Italian" to "意式风味",
            "Burger" to "汉堡",
            "Double Burger" to "双层汉堡",
            "Egg-stra Breakfast" to "加蛋早餐",
            "Chicken Club" to "鸡肉总汇",
            "Garden Stack" to "田园叠叠",
            "Deli Classic" to "熟食经典",
            "Salami Double" to "双份萨拉米",
            "Avo Toastie" to "牛油果吐司",
            "Cheese Lover" to "芝士控",
            "Big Breakfast" to "丰盛早餐",
            "Triple Club" to "三层总汇",
            "BBQ Chicken Deluxe" to "豪华烧烤鸡",
            "The Works" to "全都要",
            "Pickle Party" to "酸黄瓜派对",
            "Bacon Lover" to "培根控",
            "Super Deli" to "超级熟食",
            "Double Decker" to "双层巴士",
            "Hawaiian" to "夏威夷",
            "Garden Party" to "花园派对",
            "Mushroom Melt" to "蘑菇芝士融",
            "Sailor's Stack" to "水手叠叠",
            "Tropical Chicken" to "热带鸡肉",
            "Spicy Deli" to "香辣熟食",
            "Veggie Tower" to "蔬菜塔",
            "Fruit Stack" to "水果叠叠",
            "Mega Club" to "巨无霸总汇",
            "Mediterranean" to "地中海风",
            "Breakfast Tower" to "早餐塔",
            "Hawaiian Deluxe" to "豪华夏威夷",
            "Kitchen Sink" to "大杂烩",
            "Triple Mushroom" to "三重蘑菇",
        )
    }
}

/** The text every panel reads; `DeliStage` provides the player's language. */
internal val LocalUiText = staticCompositionLocalOf { UiText.English }
