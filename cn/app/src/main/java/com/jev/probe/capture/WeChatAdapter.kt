package com.jev.probe.capture

import android.content.res.Resources
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.jev.probe.core.ChatSnapshot
import com.jev.probe.core.Msg

/**
 * 微信（com.tencent.mm）—— JynTau 专属版（原版 BLOCKED_PKGS 已移除本包名）。
 *
 * 微信 view id 混淆且跨版本漂移，本适配器先用「启发式」规则而非硬编码 id：
 * - 聊天页判定：存在「按住说话」按钮（微信聊天页专属信号，比 EditText 稳——
 *   列表页的搜索框也是可编辑节点，单靠输入框会误判，参见 XAdapter 的教训）
 * - 消息体：消息区带内（标题栏之下、输入区之上）的非空 TextView，
 *   排除时间戳、长度异常的系统/公告长文
 * - 分边：几何——微信气泡左对方、右自己；自己的气泡中心恒在右半屏，
 *   用 0.55 宽度阈值而非 0.5，给居中的系统条留出容错
 *
 * TODO(真机校准)：`adb shell uiautomator dump` 微信聊天页后，参照 QQAdapter 的
 * companion 常量模式，把消息体/输入框/标题栏的 resource-id 精确化（id 混淆
 * 形如 com.tencent.mm:id/xxxx，随版本变化，dump 才是真源），并补：
 * - 标题栏 id 直接取（现在靠 findTitleInActionBar 启发式）
 * - 语音/图片消息的占位文本过滤
 * - 群聊昵称行的排除
 */
class WeChatAdapter : ChatAppAdapter {
    override val pkg = "com.tencent.mm"

    /** 时间戳/日期判定（与上游 ChatAppAdapter.kt 同逻辑；原函数 file-private 无法复用） */
    private fun isTimestampLike(t: String): Boolean =
        Regex("""\d{1,2}[:：]\d{2}""").containsMatchIn(t) ||
            Regex("""\d+月\d+日""").containsMatchIn(t) ||
            t == "昨天" || t == "今天"

    override fun extract(root: AccessibilityNodeInfo, res: Resources): ChatSnapshot? {
        val width = res.displayMetrics.widthPixels
        val height = res.displayMetrics.heightPixels
        val topBand = (height * 0.10).toInt()      // 标题栏
        val bottomBand = (height * 0.84).toInt()   // 输入框 + 键盘

        var isChat = false
        var title: String? = null
        val items = ArrayList<Triple<Int, Int, String>>() // top, centerX, text

        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var guard = 0
        while (stack.isNotEmpty() && guard < 6000) {
            guard++
            val node = stack.removeLast()
            val text = node.text?.toString()
            // 聊天页专属信号：语音输入按钮（聊天列表页不会有）
            if (!isChat && text != null && (text == "按住说话" || text == "Hold to Talk")) isChat = true

            if (!text.isNullOrBlank() && node.className?.toString() == "android.widget.TextView" &&
                !isTimestampLike(text) && text.length <= 500
            ) {
                val b = Rect(); node.getBoundsInScreen(b)
                if (b.top > topBand && b.bottom < bottomBand) {
                    items.add(Triple(b.top, b.centerX(), text.trim()))
                }
            }
            for (i in node.childCount - 1 downTo 0) node.getChild(i)?.let { stack.addLast(it) }
        }
        // 不在聊天窗口（列表/朋友圈/设置…）——服务什么都不做
        if (!isChat) return null

        if (items.isEmpty()) return ChatSnapshot(title, emptyList())  // OCR fallback 的触发条件

        if (title == null) {
            title = findTitleInActionBar(root, items.minOf { it.first }, width, res, 0.15, 0.85)
        }
        items.sortBy { it.first }
        val msgs = items.map { (_, cx, text) ->
            Msg(if (cx > width * 0.55) "me" else "other", text)
        }
        return ChatSnapshot(title, msgs)
    }
}
