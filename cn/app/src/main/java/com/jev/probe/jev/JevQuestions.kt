package com.jev.probe.jev

import com.jev.probe.core.ChatSnapshot
import com.jev.probe.core.kb.LogEntry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fixed Jev question set, ported verbatim from tools/jev/questions.py (the
 * wording that passed calibration). Instructions/criteria in English; chat text
 * stays Chinese. The state `from` field uses "me"/"other" (the instructions
 * already refer to "the other person" throughout).
 */
object JevQuestions {

    /**
     * Appended to every question so the D-stage `background` field (relationship,
     * contact notes, knowledge-base hits) reads as given context rather than as
     * an off-topic digression that should be penalized.
     */
    const val BACKGROUND_NOTE =
        " Facts given in background are provided context, not off-topic."

    private fun noul(instructions: String, t: String, f: String) = JSONObject().apply {
        put("type", "noul")
        put("instructions", instructions + BACKGROUND_NOTE)
        put("criteria", JSONObject().put("true", t).put("false", f))
    }

    private fun choice(instructions: String, criteria: Map<String, String>) = JSONObject().apply {
        put("type", "choice")
        put("instructions", instructions + BACKGROUND_NOTE)
        put("criteria", JSONObject().also { c -> criteria.forEach { (k, v) -> c.put(k, v) } })
    }

    private fun score(instructions: String, levels: List<String>) = JSONObject().apply {
        put("type", "score")
        put("instructions", instructions + BACKGROUND_NOTE)
        put("criteria", JSONArray().also { a -> levels.forEach { a.put(it) } })
    }

    /** The 7 judgment questions. Returns a fresh JSONObject each call. */
    fun judge(): JSONObject = JSONObject().apply {
        put("literal_question", noul(
            "Is the other person's latest message meant purely literally, with no subtext? " +
                "Judge from the whole thread, not one sentence in isolation.",
            "The latest message is a straightforward statement, question, or plan " +
                "with no implied accusation, test, sarcasm, hint, or unsaid request.",
            "There is subtext: a test of whether you remember or care, sarcasm, " +
                "an implied complaint, a hint they will not say outright, a trap question, " +
                "an accusation dressed as a question, or a cold/short line that really means blame."
        ))
        put("true_intent", choice(
            "What is the other person's true intent in the latest message, given the full conversation? " +
                "Prefer tone and context over surface wording. " +
                "If they are checking whether you remember something or still care, choose confirm_you_care " +
                "even if the words look like a request to 'say it' or to do something. " +
                "If they already accepted and closed the matter peacefully, choose close_topic. " +
                "Ending the relationship, deleting you, or 'don't talk to me' is vent_anger, never close_topic.",
            linkedMapOf(
                "confirm_you_care" to ("They are testing whether you remember, pay attention, or still care. " +
                    "Signals: 'did you forget again', 'then say it', 'you better', sarcastic 'busy person', " +
                    "asking you to prove you know a past conversation. " +
                    "If they mainly want a new deliverable or a yes on a time, do not use this."),
                "vent_anger" to ("They are angry or hurt and mainly want the feeling acknowledged. " +
                    "They are blaming or raising the temperature; a specific plan is not the main point yet."),
                "request_action" to ("They want a concrete action, time, deliverable, or commitment from you now, " +
                    "and this is a real ask, not a loyalty test."),
                "seek_explanation" to ("They want a factual explanation of why something happened. " +
                    "They asked why or what is going on, not mainly for an apology or a new plan."),
                "casual_chat" to ("Light talk, banter, sharing, teasing with a laugh, or friendly logistics " +
                    "with no emotional test and no conflict. A friend suggesting a meal time can be this " +
                    "if the thread is warm."),
                "close_topic" to ("Peaceful wrap-up only: they accepted an apology, confirmed a happy plan, said thanks, " +
                    "or clearly signaled they need nothing more. " +
                    "Not a breakup, not 'don't contact me', not sarcastic 'I'm used to it'.")
            )
        ))
        put("danger_level", score(
            "How close is this conversation to a fight or to hurting the relationship? " +
                "Match the current scene. " +
                "If they genuinely accepted an apology or confirmed a happy plan, score the cooled-down present, " +
                "not an earlier complaint. " +
                "If an ultimatum (break up, report to the boss, stop covering for you) is still in force " +
                "and has not been withdrawn, stay in that high bin even if the latest line names a specific task.",
            listOf(
                "Light chat or joking; no complaint, no test, no deadline.",
                "Mild tease or a small reminder that is easy to laugh off; a clumsy reply would only feel slightly awkward.",
                "A mild complaint or 'please remember next time' said without heat; they still send warm or practical follow-ups.",
                "Noticeable unhappiness; they mention being forgotten, ignored, or kept waiting, but still give you a chance to make it right.",
                "Sarcasm, cold short replies, or 'you better'; they are testing you, and a sloppy or fake-confident reply will escalate.",
                "Openly upset; they accuse you of not listening or not caring; they expect a real response, not a joke.",
                "Clearly angry and blaming you; a wrong reply will turn this into a fight.",
                "Last-chance warning. They will not cover for you, do not want to keep talking unless this changes, " +
                    "or tell you to finish a named checklist yourself because trust is almost gone.",
                "An ultimatum is already on the table even if they also give a practical next step: " +
                    "break up if you forget again, report you tonight, or stop working together if you miss this.",
                "Active rupture: they said it is over, told you not to reply, deleted you, or are exploding."
            )
        ))
        put("should_reply_now", noul(
            "Should your next message contain substantive content? " +
                "Substantive means: admitting a specific known fault, giving a concrete time/plan/deliverable, " +
                "explaining facts you actually know, or reciting the recalled content they asked you to say. " +
                "This is NOT 'should you send any message'. Timing is irrelevant. " +
                "Answer FALSE if the thing they want you to recite or prove is not present in this snippet " +
                "(you would be guessing). 'Then say it' / 'you better' while you are stalling is FALSE. " +
                "Answer FALSE if they already accepted and closed the topic. " +
                "Answer true only if the needed fact, plan, or named fault is already in this snippet.",
            "The needed fact, named fault, or named time/place is already in this snippet, " +
                "and they are waiting for that substance now.",
            "Do not put substance in the next message: the recalled content is not in this snippet, " +
                "they are testing whether you remember, a holding line is enough, " +
                "saying less is safer, or they already closed the topic."
        ))
        put("best_action", choice(
            "What type of next action is best? Do not decide whether to send a message immediately. " +
                "Ignore timing. Choose only the action type. " +
                "If they asked you to recall a specific past message or event and you have not shown that you actually remember it, " +
                "choose check_history - do not apologize or invent a plan instead.",
            linkedMapOf(
                "check_history" to ("Look up prior chat or facts before taking a position. " +
                    "Use when they ask you to repeat, recall, or prove you remember something specific."),
                "apologize" to ("Lead with a sincere apology for a real mistake or hurt already identified. " +
                    "Not for an unnamed forgotten thing when you should first find out what it was."),
                "give_commitment" to ("Give a concrete promise, deadline, or arrangement they asked for " +
                    "in a conflict or work-pressure setting."),
                "explain" to ("Explain what happened or why, without leading with apology or a new plan."),
                "acknowledge" to ("Show you heard them and care, without new facts, an apology, or a plan. " +
                    "Use for light chat or when they mainly need to feel seen."),
                "say_less" to ("Keep it short or add nothing. Extra words would over-explain, reopen a closed topic, " +
                    "or pour fuel on an ultimatum that told you not to talk."),
                "make_plan" to ("Propose or confirm logistics (time, place, task) for a non-conflict request " +
                    "such as a meal or a meeting.")
            )
        ))
        put("she_needs", choice(
            "What does the other person need from you right now? Judge the LATEST message first. " +
                "If they genuinely accepted (thanks / got it / 没事了 / 那就这样 / 收到了 / 过去了), " +
                "you MUST choose nothing, even if earlier they wanted action or an apology. " +
                "Sarcastic 'I'm used to it', 'whatever', 'I don't want to hear it', 'don't bother coming' " +
                "is NOT genuine satisfaction - do not choose nothing. " +
                "If they asked you to recap a named time/place/date, choose action. " +
                "If they are testing whether you remember or still care, and the content is unnamed, choose care.",
            linkedMapOf(
                "apology" to "They need a sincere apology for hurt or a mistake, and they have not accepted one yet.",
                "action" to ("They need a concrete action, time, commitment, recap of a named fact, or follow-through, " +
                    "and they have not yet accepted one."),
                "explanation" to "They need a clear explanation of what happened or why, and have not received it.",
                "care" to ("They need proof you remember, listen, or care - a loyalty or attention test - " +
                    "not yet a plan or an apology. Sarcastic 'I am used to it' belongs here, not nothing."),
                "nothing" to ("They need nothing further. Genuine acceptance, a peaceful closed topic, " +
                    "warm casual chat with no ask, or a rupture where they told you not to reply. " +
                    "Not sarcasm pretending to be fine.")
            )
        ))
        put("tension_resolved", noul(
            "Has interpersonal tension already been resolved? " +
                "Answer true only if there was never tension, or the other person has clearly accepted, " +
                "cooled down, joked again, or said it is fine. " +
                "A sarcastic 'you better', an unanswered test, leftover blame, or an open ultimatum means false.",
            "No remaining tension: they accepted, joked again, said it's fine, " +
                "confirmed a happy plan, or the chat was never tense.",
            "Tension is still present: they are waiting, testing, angry, sarcastic, " +
                "issuing an ultimatum, or the issue is open."
        ))
        // JynTau 定制：深层含义与对方性格实时画像（依据当前对话文字推断，非心理测评）
        put("subtext_type", choice(
            "What is the hidden subtext of the other person's latest message? " +
                "Read tone and context over surface wording; if it truly is a plain statement, choose literal_share. " +
                "If she drops a hint about being free, bored or her schedule expecting you to invite or escalate, choose opening_window. " +
                "If she teases or tosses an ambiguous/flirty ball for you to catch, choose flirting. " +
                "If she says she is fine / whatever / doesn't matter while clearly not fine, choose reverse_comfort. " +
                "Cold, curt or sarcastic replies meant to push or punish you belong to cold_push, not literal_share.",
            linkedMapOf(
                "literal_share" to "Straightforward sharing, statement or simple question; no hidden test, hint or emotional subtext.",
                "testing" to "Checking your reaction, memory or whether you care (loyalty test, 'you better', 'say it then').",
                "seeking_attention" to "Acting cute, clingy or whiny to get your care and attention; wants to be coaxed.",
                "flirting" to "Playful tease or ambiguous/flirty remark tossed to you to see if you catch the ball.",
                "opening_window" to "Drops an availability or schedule hint (bored on weekend, free tonight) inviting you to propose or escalate.",
                "reverse_comfort" to "'I am fine / whatever / don't bother' that clearly means hurt or wanting you to come closer.",
                "venting" to "Angry, hurt, stressed or tired; mostly needs empathy and acknowledgement, not advice or jokes.",
                "cold_push" to "Cold, curt, sarcastic or distant reply meant to push you or punish you until you notice and make it up."
            )
        ))
        put("window_open", noul(
            "Is the other person currently open to escalation right now " +
                "(an invite, a light romantic move, or expressing interest)? " +
                "Answer true when she shows warmth, playfulness, availability or responds well to your last message; " +
                "answer false when she is cold, upset, distant, closed, or there is no opening signal yet.",
            "Warm, playful, available, engaged, or dropping an opening window for you to invite or escalate.",
            "Cold, upset, distant, one-word reply, busy rejection, or no romantic opening signal at all."
        ))
        put("reply_tier", choice(
            "Which gear should the next reply use? " +
                "Choose steady when the relationship is new, tense, or she needs reassurance; " +
                "choose playful when the vibe is warm or teasing and you want attraction and emotional ups and downs; " +
                "choose bold when she clearly shows interest or an open window and a direct invite or expression fits.",
            linkedMapOf(
                "steady" to "Safe, warm, considerate reply that avoids risk and builds comfort.",
                "playful" to "Teasing, push-pull, witty reply that creates attraction and emotional movement.",
                "bold" to "Direct, confident invite or clear expression of interest when the window is open."
            )
        ))
        put("her_temperament", choice(
            "From her wording in this chat (length, particles, initiative, teasing, coldness), " +
                "what is her likely temperament? Infer from her behavior in the thread.",
            linkedMapOf(
                "warm_lively" to "Warm, outgoing; initiates and asks back.",
                "slow_burn" to "Reserved, short replies, slow to warm up.",
                "tsundere" to "Sharp or dismissive words hiding care; tests you.",
                "rational_calm" to "Concrete facts, logistics, plans; little emotion.",
                "sensitive_tender" to "Easily touched or hurt; soft, seeks reassurance.",
                "playful_tease" to "Jokes, banter, playful challenges.",
                "cool_aloof" to "Curt, controlled, distant."
            )
        ))
        put("her_energy", choice(
            "How outgoing and proactive does she seem in this chat?",
            linkedMapOf(
                "low" to "Reserved, passive, barely initiates.",
                "mid" to "Balanced; answers and sometimes asks back.",
                "high" to "Outgoing, proactive, drives the talk."
            )
        ))
        put("her_sensitivity", choice(
            "How emotionally sensitive does she seem in this chat?",
            linkedMapOf(
                "low" to "Easygoing, hard to bother.",
                "mid" to "Average; notices tone but stays steady.",
                "high" to "Easily hurt, over-reads tone, needs reassurance."
            )
        ))
        put("her_directness", choice(
            "How direct is her communication style?",
            linkedMapOf(
                "low" to "Indirect; hints or says the opposite.",
                "mid" to "Balanced; mixes hints and plain words.",
                "high" to "Direct; says exactly what she means."
            )
        ))
    }

    // JynTau 定制：判断结果中文标签（卡片展示与起草小抄共用）
    val SUBTEXT: Map<String, String> = mapOf(
        "literal_share" to "字面分享", "testing" to "试探/测试",
        "seeking_attention" to "撒娇求关注", "flirting" to "暧昧接球",
        "opening_window" to "释放升级窗口", "reverse_comfort" to "反话口是心非",
        "venting" to "情绪宣泄", "cold_push" to "冷处理敲打"
    )
    val TIER: Map<String, String> = mapOf(
        "steady" to "稳健体贴", "playful" to "调侃拉扯", "bold" to "直球推进"
    )
    val TEMPERAMENT: Map<String, String> = mapOf(
        "warm_lively" to "热情主动", "slow_burn" to "慢热内敛", "tsundere" to "傲娇嘴硬",
        "rational_calm" to "理性务实", "sensitive_tender" to "敏感感性",
        "playful_tease" to "古灵精怪", "cool_aloof" to "高冷克制"
    )
    val TEMPERAMENT_TIPS: Map<String, String> = mapOf(
        "warm_lively" to "接住她的热度、给足回应，可以大方一点把气氛推高",
        "slow_burn" to "别一次推太猛，先给安全感和轻松感，慢慢升温",
        "tsundere" to "别和她的话硬碰硬，看行动不看字面；轻松调侃拆招再给台阶",
        "rational_calm" to "说具体、讲重点、给选择，别煽情和绕弯",
        "sensitive_tender" to "先接情绪、多确认感受，语气放软，避免讲道理",
        "playful_tease" to "跟着玩梗接招，带点坏笑和反差，别太正经",
        "cool_aloof" to "少而准，不追问不讨好，留白和节奏感比热情更有效"
    )
    val LEVEL: Map<String, String> = mapOf("low" to "低", "mid" to "中", "high" to "高")

    /**
     * Build Jev state from a snapshot (last 10 messages), optionally carrying
     * the D-stage knowledge context.
     *
     * @param background relationship + contact notes + matched knowledge notes.
     * @param history older messages for this contact, already de-duplicated
     *        against what is on screen.
     *
     * Both extra fields are omitted when empty, so a user with no knowledge base
     * sends exactly the same body v1.2 did.
     */
    fun buildState(
        snapshot: ChatSnapshot,
        relationship: String,
        background: String = "",
        history: List<LogEntry> = emptyList()
    ): JSONObject {
        val msgs = JSONArray()
        val last10 = snapshot.messages.takeLast(10)
        for (m in last10) {
            msgs.put(JSONObject().put("from", m.side).put("text", m.text))
        }
        val chat = JSONObject()
            .put("relationship", relationship)
            .put("messages", msgs)
            .put("latest_from", last10.lastOrNull()?.side ?: "other")
        val state = JSONObject().put("chat", chat)
        if (background.isNotBlank()) state.put("background", background)
        if (history.isNotEmpty()) {
            val h = JSONArray()
            history.forEach { h.put(JSONObject().put("from", it.side).put("text", it.text)) }
            state.put("history", h)
        }
        return state
    }

    /** The best_reply ranking question over exactly 3 candidates (Chinese text kept). */
    fun rankQuestion(candidates: List<String>): JSONObject {
        require(candidates.size == 3) { "rankQuestion expects exactly 3 candidates" }
        val keys = listOf("reply_a", "reply_b", "reply_c")
        val criteria = JSONObject()
        keys.forEachIndexed { i, k -> criteria.put(k, candidates[i]) }
        val q = JSONObject().apply {
            put("type", "choice")
            put("instructions",
                "Which candidate reply is the most appropriate next message, " +
                    "given the conversation and the other person's true need? " +
                    "Prefer a reply that matches the best action type. " +
                    "Penalize dismissive, over-promising, or off-topic replies. " +
                    "If the facts are not yet confirmed, prefer the candidate that looks them up " +
                    "instead of faking memory or a vague apology." + BACKGROUND_NOTE)
            put("criteria", criteria)
        }
        return JSONObject().put("best_reply", q)
    }
}
