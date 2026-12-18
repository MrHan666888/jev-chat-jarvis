package com.jev.probe.jev

import com.jev.probe.core.AdvisorProfile
import com.jev.probe.core.Analysis
import com.jev.probe.core.ChatSnapshot
import com.jev.probe.core.Prefs
import com.jev.probe.core.kb.ChatContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * The generative route: any OpenAI-compatible `/chat/completions` endpoint.
 * Drafts the 3 candidate replies, and (D stage) summarizes text. Reads
 * replyBaseUrl / replyKey / replyModel from [Prefs].
 */
class ReplyClient(private val prefs: Prefs) {

    /**
     * [count] varied candidate replies (1..3), in the language of the other
     * person's latest message (English chats get English replies). [avoid] holds
     * replies already shown for this chat ("换一组"), which the model must not repeat.
     *
     * @param ctx D-stage knowledge context. When present its background and
     *        history are prepended to the prompt with an instruction to stay
     *        consistent with them and invent nothing beyond them.
     */
    fun draft(
        snapshot: ChatSnapshot,
        relationship: String,
        ctx: ChatContext? = null,
        count: Int = 3,
        avoid: List<String> = emptyList(),
        analysis: Analysis? = null,
        instruction: String = ""
    ): List<String> {
        val n = count.coerceIn(1, 3)
        val convo = snapshot.messages.takeLast(15).joinToString("\n") {
            (if (it.side == "me") "我" else "对方") + "：" + it.text
        }
        // JynTau 专属版：军师人格档案前置（AdvisorProfile 由 deliverables 档案生成，
        // ProfileFetcher 在线拉取优先/内嵌版兜底），原 JSON 输出契约保持不变——
        // 档案管风格与判断，契约管输出格式。
        val sys = AdvisorProfile.effective() + "\n\n【输出契约（最高优先级）】" +
            "只输出一个 JSON 数组，含且仅含 $n 条候选回复文本，" +
            (if (n > 1) "各条策略要有区别（例如：一条稳妥承接、一条给具体行动或承诺、一条简短低姿态）。"
             else "给出最稳妥、最自然的一条。") +
            "回复语言跟随对方最近一条消息：对方用英文就用自然的英文回复，用中文就用中文回复。" +
            "每条不超过 40 字（英文不超过 30 个单词），口语、自然、像真人在聊天软件里发消息。不要解释，不要加引号以外的内容，直接输出 JSON 数组。"
        // 判断结论注入（JynTau 版联动）：起草不再蒙眼——候选必须与判断一致
        val judgeLine = analysis?.let { a ->
            buildString {
                append("【判断结论（三条候选必须与之一致，不得另起炉灶）】")
                a.trueIntent?.let { append("对方真实意图=${it.choice}；") }
                a.dangerLevel?.let { append("危险等级=${it.score.toInt()}/9；") }
                a.sheNeeds?.let { append("她现在需要=${it.choice}；") }
                a.bestAction?.let { append("最佳动作=${it.choice}；") }
                // JynTau 定制：深层含义 + 对方性格，自动指导起草语气与策略
                a.subtextType?.let { append("潜台词=${JevQuestions.SUBTEXT[it.choice] ?: it.choice}；") }
                a.windowOpen?.let { w -> if (!w.isNaN()) append("升级窗口=${if (w >= 0.5) "是" else "否"}；") }
                a.replyTier?.let { append("建议档位=${JevQuestions.TIER[it.choice] ?: it.choice}；") }
                a.herTemperament?.let { t ->
                    val label = JevQuestions.TEMPERAMENT[t.choice] ?: t.choice
                    val dims = ArrayList<String>()
                    a.herEnergy?.let { c -> dims.add("外向 ${JevQuestions.LEVEL[c.choice] ?: c.choice}") }
                    a.herSensitivity?.let { c -> dims.add("敏感 ${JevQuestions.LEVEL[c.choice] ?: c.choice}") }
                    a.herDirectness?.let { c -> dims.add("直接 ${JevQuestions.LEVEL[c.choice] ?: c.choice}") }
                    append("对方性格=${label}")
                    if (dims.isNotEmpty()) append("（${dims.joinToString("、")}）")
                    JevQuestions.TEMPERAMENT_TIPS[t.choice]?.let { append(" → 应对：${it}") }
                    append("；")
                }
                append('\n')
            }
        } ?: ""
        val rewriteLine = if (instruction.isBlank()) "" else
            "【这次重写的额外要求（所有候选都要体现这个方向，但回复里不要提这个要求本身）】${instruction.trim()}\n"
        val user = judgeLine + knowledgeBlock(relationship, ctx) +
            "关系：$relationship\n\n最近对话：\n$convo\n\n" +
            (if (avoid.isEmpty()) "" else
                "下面这些回复已经给过，不要重复，也不要只是换个说法：\n" + avoid.joinToString("\n") { "- $it" } + "\n\n") +
            rewriteLine +
            "请给出 $n 条候选回复。"
        return parseN(chat(sys, user, temperature = if (avoid.isEmpty()) 0.8 else 0.95), n)
    }

    /** The background + history preamble; empty string when there is no context. */
    private fun knowledgeBlock(relationship: String, ctx: ChatContext?): String {
        ctx ?: return ""
        val background = ctx.background(relationship)
        val history = ctx.history
        if (background.isBlank() && history.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("以下是关于我和对方的背景与知识库，回复必须与之一致，")
            .append("可以直接引用其中事实，不要编造知识库里没有的事实。\n")
        if (background.isNotBlank()) sb.append(background).append('\n')
        if (history.isNotEmpty()) {
            sb.append("\n更早的聊天记录（越靠下越新）：\n")
            history.takeLast(prefs.contextHistoryCount.coerceIn(0, 100)).forEach {
                sb.append(if (it.side == "me") "我：" else "对方：").append(it.text).append('\n')
            }
        }
        sb.append('\n')
        return sb.toString()
    }

    /**
     * One plain chat round trip for the settings connectivity test. Deliberately
     * NOT [summarize]: the test should exercise the ordinary path, not whatever
     * the summary prompt happens to be.
     */
    fun ping(): String =
        chat("你是连通性测试助手，只按要求回答，不要解释。", "请只回复两个字：收到", temperature = 0.0).trim()

    /** Condense a block of text (used by the D-stage contact auto-summary). */
    fun summarize(text: String): String {
        if (text.isBlank()) return ""
        val sys = "你是中文摘要助手。把给到的聊天记录压缩成不超过 120 字的第三人称要点摘要，" +
            "只保留事实、偏好、承诺和待办，不要评论，不要编造。直接输出摘要正文。"
        return chat(sys, text, temperature = 0.2).trim()
    }

    /** One chat-completions round trip; returns the assistant message content. */
    private fun chat(system: String, user: String, temperature: Double): String {
        val url = prefs.replyEndpoint()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject()
            .put("model", prefs.replyModel)
            .put("messages", messages)
            .put("temperature", temperature)
            .put("stream", false)
        val resp = HttpJson.post(url, prefs.effectiveReplyKey(), body, Route.REPLY, HttpJson.headersFor(url))
        return resp.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content") ?: ""
    }

    /** Up to [n] non-blank replies; fewer when the model gave fewer (never padded with filler). */
    private fun parseN(content: String, n: Int): List<String> {
        val start = content.indexOf('[')
        val end = content.lastIndexOf(']')
        if (start >= 0 && end > start) {
            try {
                val arr = JSONArray(content.substring(start, end + 1))
                val out = ArrayList<String>()
                for (i in 0 until arr.length()) arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
                if (out.isNotEmpty()) return out.take(n)
            } catch (_: Exception) { }
        }
        // Fallback: split lines.
        return content.split("\n").map { it.trim().trimStart('-', '*', '1', '2', '3', '.', ' ', '"').trimEnd('"', ',') }
            .filter { it.isNotBlank() && it != "[" && it != "]" }
            .take(n)
    }
}
