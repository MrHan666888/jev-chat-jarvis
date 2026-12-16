package com.jev.probe.capture

import android.content.res.Resources
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.jev.probe.core.ChatSnapshot
import com.jev.probe.core.Msg

/**
 * 微信（com.tencent.mm）—— JynTau 专属版（原版 BLOCKED_PKGS 已移除本包名）。
 *
 * 规则来自真机 uiautomator dump（2026-12-16，微信 8.x，平板分栏布局下验证）：
 * - 消息文本：`id/bkl`（聊天气泡 TextView，只在聊天页出现 → 本身就是聊天页判定）
 * - 时间戳/日期条：`id/br1`（独立 id，bkl 白名单天然排除）
 * - 分边：每条消息行的头像 `id/bk1` 位置——头像在左半屏=对方，右半屏=自己
 *   （对方=头像左+文本右；自己=文本左+头像右；平板分栏双方文本都左对齐，
 *   几何中心判定失效，头像位置是唯一可靠信号）
 * - 标题：dump 中标题栏无文本节点（平板布局标题自绘），走 findTitleInActionBar
 *   启发式 fallback；匹配不到标题时联系人档案不生效（骨架阶段可接受）
 *
 * 已知边界（真机 dump 一次一版）：
 * - 混淆 id（bkl/bk1）随微信版本漂移——失效时重新 dump 更新常量即可
 * - 语音模式输入框 `id/bkk`（"可按住 转文字"）；键盘模式输入框 id 未采集，
 *   回复填入（ACTION_SET_TEXT）的微信路径待真机校准
 * - 图片/语音等非文本消息行无 bkl 节点，天然不采集（行为与 QQ 适配一致）
 */
class WeChatAdapter : ChatAppAdapter {
    override val pkg = "com.tencent.mm"

    override fun extract(root: AccessibilityNodeInfo, res: Resources): ChatSnapshot? {
        val width = res.displayMetrics.widthPixels
        val rows = ArrayList<Row>()

        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var guard = 0
        while (stack.isNotEmpty() && guard < 8000) {
            guard++
            val node = stack.removeLast()
            val id = node.viewIdResourceName
            if (id == BODY_ID) {
                val text = node.text?.toString()
                if (!text.isNullOrBlank()) {
                    val b = Rect(); node.getBoundsInScreen(b)
                    val (side, avatarDesc) = avatarInfo(node, width)
                    rows.add(Row(b.top, side, text, avatarDesc))
                }
            }
            for (i in node.childCount - 1 downTo 0) node.getChild(i)?.let { stack.addLast(it) }
        }
        // bkl 只在聊天页出现：没有消息文本 = 列表/朋友圈/设置等，服务什么都不做
        if (rows.isEmpty()) return null

        rows.sortBy { it.top }
        val msgs = rows.map { Msg(it.side, it.text) }
        // 会话名：对方边头像的 content-desc（微信格式「<联系人名>头像」，真机 dump 实锤；
        // 标题栏自绘无文本节点，树里抓不到 title——头像 desc 是唯一可靠的联系人名来源）
        val title = rows.firstOrNull { it.side == "other" && it.avatarDesc != null }
            ?.avatarDesc?.removeSuffix("头像")?.trim()?.takeIf { it.isNotBlank() }
        return ChatSnapshot(title, msgs)
    }

    /**
     * 沿消息文本 bkl 向上找行容器，行内定位头像 bk1：
     * 头像 left 在左半屏 = 对方（other），右半屏 = 自己（me）；
     * 顺带返回头像 content-desc（「<名>头像」——用于提取会话名）。
     * 头像嵌在 bk4 子容器里，向上每层做两级下探；找不到头像时保守按对方处理。
     */
    private fun avatarInfo(body: AccessibilityNodeInfo, width: Int): Pair<String, String?> {
        var node: AccessibilityNodeInfo? = body
        var hops = 0
        while (node != null && hops < 6) {
            hops++
            val found = findAvatarIn(node, width)
            if (found != null) return found
            node = node.parent
        }
        return "other" to null
    }

    /** 在节点及其直接子节点的两层范围内找头像 bk1，返回 (分边, 头像 desc)。 */
    private fun findAvatarIn(node: AccessibilityNodeInfo, width: Int): Pair<String, String?>? {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (child.viewIdResourceName == AVATAR_ID) return sideOf(child, width)
            for (j in 0 until child.childCount) {
                val grand = child.getChild(j) ?: continue
                if (grand.viewIdResourceName == AVATAR_ID) return sideOf(grand, width)
            }
        }
        return null
    }

    private fun sideOf(avatar: AccessibilityNodeInfo, width: Int): Pair<String, String?> {
        val b = Rect(); avatar.getBoundsInScreen(b)
        val side = if (b.left < width / 2) "other" else "me"
        val desc = avatar.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
        return side to desc
    }

    private data class Row(val top: Int, val side: String, val text: String, val avatarDesc: String?)

    companion object {
        private const val BODY_ID = "com.tencent.mm:id/bkl"    // 消息文本 TextView
        private const val AVATAR_ID = "com.tencent.mm:id/bk1"  // 行头像 ImageView
    }
}
