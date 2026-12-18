/*
 * Adapted from Hchat alt-entry b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors. MIT License; see LICENSE-HCHAT-MIT.
 * BlackEarStud: result-only feedback, offline TTS voice, bounded dedupe, account/epoch guards.
 */
package com.luckycry.blackearstud.payment

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.widget.Toast
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** Invoked only by real result callbacks; never interprets a submission as funds received. */
internal class PaymentFeedbackRuntime(
    private val context: Application,
    private val prefs: SharedPreferences,
    private val loader: ClassLoader,
    private val report: (String, Throwable?) -> Unit,
    private val sendText: ((String, String) -> Boolean)? = null,
    private val sendAt: ((String, String, String) -> Boolean)? = null,
    private val sendWish: ((String, String, String, String, String) -> Boolean)? = null,
    private val sendMedia: ((String,String,Int,String,String,()->Boolean)->PaymentMediaReply80.Outcome)? = null,
    private val sendImageObserved: ((String,String,String,String,()->Boolean,(PaymentMediaReply80.Outcome)->Unit)->Unit)? = null,
    private val sendVoiceObserved: ((String,String,String,String,()->Boolean,(PaymentMediaReply80.Outcome)->Unit)->Unit)? = null
) {
    private data class Guard(val account: String, val epoch: Long)
    private data class Notice(val system: Boolean, val toast: Boolean, val sound: Boolean,
                              val soundMode: Int, val vibrate: Boolean, val uri: String,
                              val text: String, val toastText: String, val announce: Boolean,
                              val announceText: String)
    private data class Speech(val text: String, val guard: Guard)
    private val main = Handler(Looper.getMainLooper())
    private val mediaWorker = java.util.concurrent.ThreadPoolExecutor(1,1,20,java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.ArrayBlockingQueue(4),
        { task -> Thread(task,"BlackEarStud-payment-reply-media").apply { isDaemon=true } },
        java.util.concurrent.ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val epoch = AtomicLong()
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    // Only fixed diagnostic labels, scoped to the current account hash. Never store raw callbacks.
    private val lastIssues = ConcurrentHashMap<String,String>()
    private data class ReplyTrace(val owner:String,val token:Long,val rule:String,val count:Int,val status:String)
    private val replySerial = AtomicLong()
    @Volatile private var lastReply:ReplyTrace? = null
    @Synchronized private fun beginReply(guard:Guard, rule:RedPacketEffectiveRule, count:Int):Long {
        val token=replySerial.incrementAndGet()
        lastReply=ReplyTrace(hash(guard.account),token,if(rule.sourceName=="旧版全局设置") "全局设置" else "会话模板或覆盖规则",count,"等待结果判定")
        return token
    }
    @Synchronized private fun replyNote(guard:Guard, token:Long, status:String) {
        val previous=lastReply ?: return
        if(previous.token==token && previous.owner==hash(guard.account) && !disposed &&
            runCatching { services.account()==guard.account }.getOrDefault(false)) lastReply=previous.copy(status=status)
    }
    private val statisticsPrefs = context.getSharedPreferences("blackearstud_payment_feedback_stats_v1", Context.MODE_PRIVATE)
    private val services by lazy { PaymentServices80(loader) }
    private val displayNames by lazy { PaymentDisplayNames80(loader) }
    @Volatile private var disposed = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsStarting = false
    private val speeches = ArrayDeque<Speech>()
    private val rings = HashSet<Ringtone>()
    private var lastSound = -1200L
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || ((key.startsWith("hb_") || key.startsWith("transfer_")) &&
                    !key.startsWith("hb_stats_") && !key.startsWith("transfer_stats_") &&
                    key != RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN)) {
            epoch.incrementAndGet()
            main.post { speeches.clear(); runCatching { tts?.stop() } }
        }
    }
    init { prefs.registerOnSharedPreferenceChangeListener(changes) }

    fun onPacket(result: PaymentPacketRuntime.PacketResult) {
        val guard = guard() ?: return
        if (result.account.isBlank() || result.account != guard.account) { failure("packet_result_account_mismatch", null); return }
        if (!bit(RedPacketSettings.KEY_ENABLE) || !result.rule.enabled) return
        val rule = result.rule
        val steps = if (group(result.talker)) rule.groupReplySteps else rule.replySteps
        val replyToken=beginReply(guard,rule,steps.size)
        if (!record("packet", guard, result.sendId.ifBlank { result.nativeUrl }, if (result.outcomeUnknown) null else result.success,
                amountFen(result.amount), false, packetReason(result.error))) {
            replyNote(guard,replyToken,"防重命中或统计未确认，未发送"); return
        }
        if(!result.success || result.outcomeUnknown) replyNote(guard,replyToken,"领取未确认成功，未启动回复")
        else if(result.sender==guard.account) replyNote(guard,replyToken,"自己发出的红包，不自动致谢")
        val success = result.success
        val notice = Notice(
            if (success) rule.notifySystemEnabled else rule.notifyFailedSystemEnabled,
            if (success) rule.notifyToastEnabled else rule.notifyFailedToastEnabled,
            success && rule.notifySoundEnabled, rule.notifySoundMode, success && rule.notifyVibrateEnabled,
            rule.notifySoundUri,
            if (success) rule.notifyText else rule.notifyFailedText,
            if (success) rule.notifyToastText else rule.notifyFailedToastText,
            success && rule.announceEnabled, rule.announceText)
        feedback("packet", if (success) string(RedPacketSettings.KEY_NOTIFY_TITLE, "红包提醒")
            else string(RedPacketSettings.KEY_NOTIFY_FAILED_TITLE, "红包未领取"), notice,
            result.amount, result.talker, result.sender, result.error, guard)
        if (success && bit(RedPacketSettings.KEY_WISH_ENABLE)) wish(result,guard)
        // Effective template/group steps already encode whether replies were enabled.
        if (success && !result.outcomeUnknown && result.sender != guard.account) {
            replies("packet", result.talker, result.sender, result.amount, steps, guard,replyToken)
        }
    }

    private fun wish(result: PaymentPacketRuntime.PacketResult, guard: Guard) {
        val json=result.response ?: return
        val id=json.optString("sendId").ifBlank { json.optString("sendid") }.ifBlank { result.sendId }
        val receive=json.optString("receiveId").ifBlank { json.optString("receiveid") }.ifBlank { json.optString("receive_id") }
        if (id.isBlank() || receive.isBlank()) { failure("wish_receipt_unavailable",null); return }
        val version=json.optString("ver").ifBlank { json.optString("hbVer") }.ifBlank { "v1.0" }
        val fixed=string(RedPacketSettings.KEY_WISH_TEXT,"谢谢老板")
        val candidates=string(RedPacketSettings.KEY_WISH_TEMPLATES,"").split('|').map { it.trim() }.filter { it.isNotBlank() }
        val text=if (bit(RedPacketSettings.KEY_WISH_RANDOM) && candidates.isNotEmpty()) candidates[Random.nextInt(candidates.size)] else fixed
        if (text.isBlank()) return
        main.post {
            if (!valid("packet",guard) || !bit(RedPacketSettings.KEY_WISH_ENABLE)) return@post
            try {
                val sender=sendWish
                if (sender == null) failure("wish_sender_unavailable",null)
                else if (!sender(guard.account,id,receive,version,text)) failure("wish_not_confirmed",null)
            } catch (error: Throwable) { failure("wish_submission_unknown",error) }
        }
    }

    fun onTransfer(result: PaymentTransferRuntime.TransferResult) {
        val guard = guard() ?: return
        if (result.account.isBlank() || result.account != guard.account) { failure("transfer_result_account_mismatch", null); return }
        if (!bit(AutoTransferSettings.KEY_ENABLE) || !result.rule.enabled) return
        if (!record("transfer", guard, result.info.transactionId.ifBlank { result.info.transId },
                if (result.outcomeUnknown) null else result.success, result.info.totalFee.toLong().coerceAtLeast(0L), result.refunded)) return
        // Refund acknowledgements are not incoming amounts and must not trigger thank-you replies.
        if (!result.success || result.refunded) return
        val rule = result.rule
        val amount = BigDecimal.valueOf(result.info.totalFee.toLong(), 2).toPlainString()
        val notice = Notice(rule.notifySystemEnabled, rule.notifyToastEnabled, rule.notifySoundEnabled,
            rule.notifySoundMode, rule.notifyVibrateEnabled, rule.notifySoundUri, rule.notifyText,
            rule.notifyToastText, rule.announceEnabled, rule.announceText)
        feedback("transfer", string("transfer_notify_title", "转账提醒"), notice,
            amount, result.talker, result.sender, result.error, guard)
        replies("transfer", result.talker, result.sender,
            amount, rule.replyStepsFor(group(result.talker)), guard)
    }

    fun onGift(result: PaymentGiftRuntime.GiftResult) {
        val guard = guard() ?: return
        if (result.account.isBlank() || result.account != guard.account) { failure("gift_result_account_mismatch", null); return }
        // A submitted gift request with unknown business outcome is explicitly not success.
        record("gift", guard, result.orderId, result.success, 0L, false)
    }

    private fun feedback(kind: String, title: String, notice: Notice, amount: String,
                         talker: String, sender: String, error: String, guard: Guard) {
        val text = format(notice.text, amount, talker, sender, error,kind)
        val toast = format(notice.toastText, amount, talker, sender, error,kind)
        val speech = format(notice.announceText, amount, talker, sender, error,kind)
        main.post {
            if (!valid(kind, guard)) return@post
            if (notice.toast && toast.isNotBlank()) runCatching {
                Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
            }.onFailure { failure("toast", it) }
            if (notice.system) systemNotice(kind, title, text, notice, guard)
            // Independent audio setting: a toast-only rule may still request sound.
            if (notice.sound) playSound(notice, kind, guard)
            if (notice.announce && speech.isNotBlank()) queueSpeech(Speech(speech, guard))
        }
    }

    private fun systemNotice(kind: String, title: String, text: String, notice: Notice, guard: Guard) {
        if (!valid(kind, guard)) return
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            failure("notification_permission", null); return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) { failure("notifications_disabled", null); return }
        try {
            val vibrate = notice.vibrate && context.checkSelfPermission(Manifest.permission.VIBRATE) == PackageManager.PERMISSION_GRANTED
            if (notice.vibrate && !vibrate) failure("vibration_permission", null)
            val channelId = "blackearstud_payment_result_v1_${if (vibrate) 1 else 0}"
            val channel = NotificationChannel(channelId, "黑耳钉红包转账提醒", NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(null, null)
            channel.enableVibration(vibrate)
            if (vibrate) channel.vibrationPattern = longArrayOf(0, 180, 80, 180)
            nm.createNotificationChannel(channel)
            if (nm.getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE) {
                failure("notification_channel_disabled", null); return
            }
            val builder = Notification.Builder(context, channelId)
                .setSmallIcon(context.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info)
                .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            // Only use the platform-provided launch intent; do not guess private payment routes.
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (launch != null) builder.setContentIntent(PendingIntent.getActivity(context, 9913,
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            nm.notify("blackearstud_payment", (SystemClock.elapsedRealtime() and 0x7fffffff).toInt(), builder.build())
        } catch (error: Throwable) { failure("notification", error) }
    }

    private fun playSound(notice: Notice, kind: String, guard: Guard) {
        if (!valid(kind, guard)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSound < 1200L) return
        var uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        if (notice.soundMode == RedPacketSettings.NOTIFY_SOUND_MODE_CUSTOM && notice.uri.isNotBlank()) {
            val custom = runCatching { Uri.parse(notice.uri) }.getOrNull()
            // Never open arbitrary filesystem paths or implicitly request external permissions.
            if (custom?.scheme == "content" && context.checkUriPermission(custom, Process.myPid(), Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED) uri = custom
            else if (custom?.scheme == "android.resource" && custom.authority == context.packageName) uri = custom
            else failure("custom_sound_permission", null) // documented system-tone fallback
        }
        try {
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            ringtone.play(); rings.add(ringtone); lastSound = now
            main.postDelayed({ runCatching { ringtone.stop() }; rings.remove(ringtone) }, 3500L)
        } catch (error: Throwable) { failure("sound", error) }
    }

    private fun queueSpeech(speech: Speech) {
        if (disposed || !validAny(speech.guard)) return
        if (speeches.size >= 16) { failure("tts_queue_full", null); return }
        speeches.addLast(speech)
        if (ttsReady) { drainSpeech(); return }
        if (ttsStarting) return
        ttsStarting = true
        try {
            tts = TextToSpeech(context) { status -> main.post {
                ttsStarting = false
                if (disposed) { runCatching { tts?.shutdown() }; return@post }
                if (status != TextToSpeech.SUCCESS) { failure("tts_initialize", null); speeches.clear(); return@post }
                val engine = tts ?: return@post
                try {
                    val voice = engine.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == Locale.CHINESE.language }
                    if (voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS) {
                        failure("tts_offline_chinese_unavailable", null); speeches.clear(); return@post
                    }
                    engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    ttsReady = true; drainSpeech()
                } catch (error: Throwable) { speeches.clear(); ttsReady = false; failure("tts_configure", error) }
            } }
        } catch (error: Throwable) { ttsStarting = false; speeches.clear(); failure("tts_initialize", error) }
    }

    private fun drainSpeech() {
        val engine = tts ?: return
        while (ttsReady && speeches.isNotEmpty()) {
            val item = speeches.removeFirst()
            if (!validAny(item.guard)) continue
            try {
                if (engine.speak(item.text, TextToSpeech.QUEUE_ADD, null, "blackearstud_${SystemClock.elapsedRealtime()}") == TextToSpeech.ERROR)
                    failure("tts_speak", null)
            } catch (error: Throwable) { failure("tts_speak", error) }
        }
    }

    private fun replies(kind: String, talker: String, sender: String, amount: String,
                        steps: List<RedPacketReplyStep>, guard: Guard, trace:Long?=null) {
        fun note(status:String) { if(trace!=null) replyNote(guard,trace,status) }
        if (steps.isEmpty()) { note("有效回复为0步：检查普通模式、自定义空列表或模板"); return }
        if (talker.isBlank()) { note("会话信息缺失，未发送"); return }
        fun schedule(index: Int) {
            if (index >= steps.size) { note("本地流程已接受全部步骤，非送达回执"); return }
            if (!replyValid(kind, guard)) { note("配置或功能状态已变化，已停止"); return }
            note("等待第${index+1}步延迟或主线程执行")
            val step = steps[index]
            if (step.mode in setOf(3,4,5,6,7,8,9)) {
                note("当前步骤为媒体，等待本地处理或结果；不是普通文字")
                val task=Runnable {
                    if (!replyValid(kind,guard)) return@Runnable
                    try { mediaWorker.execute {
                        if (!replyValid(kind,guard)) return@execute
                        val payload=if(step.mode==8)format(step.content,amount,talker,sender,"",kind)else step.content
                        val observed=when(step.mode) { 3->sendImageObserved;4->sendVoiceObserved;else->null }
                        if(observed!=null) {
                            // Async image/voice completion resumes only once on the same still-current rule.
                            val once=java.util.concurrent.atomic.AtomicBoolean()
                            fun finish(outcome:PaymentMediaReply80.Outcome) {
                                if(!once.compareAndSet(false,true))return
                                main.post {
                                    if(!replyValid(kind,guard))return@post
                                    if(outcome==PaymentMediaReply80.Outcome.ACCEPTED)schedule(index+1)
                                    else { note("媒体结果未确认，后续已停止且未重试"); failure("observed_media_result_unconfirmed_sequence_stopped",null) }
                                }
                            }
                            try { observed(talker,sender,payload,guard.account,{replyValid(kind,guard)},::finish) }
                            catch(error:Throwable) { failure("observed_media_reply_outcome_unknown",error);finish(PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN) }
                            return@execute
                        }
                        val outcome=try { sendMedia?.invoke(talker,sender,step.mode,payload,guard.account) { replyValid(kind,guard) }
                            ?: PaymentMediaReply80.Outcome.NOT_SUBMITTED
                        } catch (error:Throwable) {
                            failure("media_outcome_unknown",error); PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
                        }
                        main.post {
                            if (!replyValid(kind,guard)) return@post
                            when(outcome) {
                                PaymentMediaReply80.Outcome.ACCEPTED -> schedule(index+1)
                                PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN -> { note("媒体已提交但结果未知，后续已停止"); failure("media_submitted_outcome_unconfirmed_sequence_stopped",null) }
                                PaymentMediaReply80.Outcome.NOT_SUBMITTED -> { note("媒体未提交，后续已停止"); failure("media_not_submitted_sequence_stopped",null) }
                            }
                        }
                    } } catch(error:RuntimeException) { failure("media_queue_full",error) }
                }
                main.postDelayed(task,step.nextDelayMillis().coerceIn(0L,600_000L))
                return
            }
            if (step.mode !in 1..2) {
                note("回复模式未支持，未发送"); failure("reply_mode_${step.mode}_unsupported", null); return
            }
            val atTokens = listOf("{@发红包的人}", "{@sender}", "{@成员}")
            val mentions = step.mode == 2 || atTokens.any { step.content.contains(it) }
            val variants = if(step.id==RedPacketRuleConfig.SIMPLE_REPLY_ID && step.mode==1)
                listOf(step.content).filter { it.isNotBlank() }
            else step.content.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            if (variants.isEmpty()) { note("实际文字候选为空，未发送"); return }
            var selected = variants[Random.nextInt(variants.size)]
            if (mentions) atTokens.forEach { selected = selected.replace(it,"") }
            val text = format(selected, amount, talker, sender, "",kind)
            val task = Runnable {
                if (!replyValid(kind, guard)) { note("账号、配置或功能状态已变化，已停止"); return@Runnable }
                if (sendText == null || (mentions && group(talker) && sendAt == null)) {
                    note("文字发送桥不可用，请查看模块初始化日志")
                    failure("reply_text_sender_unavailable", null); return@Runnable
                }
                // Unknown outcome is never automatically retried, nor followed by the next step.
                try {
                    val accepted = if (mentions && group(talker)) sendAt!!.invoke(talker,sender,text)
                        else sendText!!.invoke(talker,text)
                    if (!accepted) { note("文字本地记录或队列未接受，未重试"); failure("reply_not_accepted", null); return@Runnable }
                } catch (error: Throwable) { note("文字提交异常，结果未知且未重试"); failure("reply_outcome_unknown", error); return@Runnable }
                if (replyValid(kind, guard)) schedule(index + 1)
            }
            if(!main.postDelayed(task, step.nextDelayMillis().coerceIn(0L, 86_400_000L))) note("主线程队列未接受，未发送")
        }
        schedule(0)
    }

    private fun format(template: String, amount: String, talker: String, sender: String, reason: String, kind: String): String {
        val key=if(kind == "transfer") AutoTransferSettings.KEY_TIME_FORMAT else RedPacketSettings.KEY_TIME_FORMAT
        val time = PaymentTemplateTimeFormatter.format(string(key, PaymentTemplateTimeFormatter.DEFAULT_PATTERN), System.currentTimeMillis())
        val chatName=runCatching { displayNames.display(talker,talker) }.getOrDefault(talker)
        val memberName=runCatching { displayNames.display(talker,sender) }.getOrDefault(sender)
        val values = mapOf("{amount}" to amount, "{金额}" to amount, "{talker}" to chatName,
            "{会话}" to chatName, "{sender}" to memberName, "{member}" to memberName, "{成员}" to memberName, "{time}" to time,
            "{reason}" to reason, "{原因}" to reason, "{@发红包的人}" to "@$sender\u2005",
            "{@sender}" to "@$sender\u2005", "{@成员}" to "@$sender\u2005")
        var text = template
        for ((token, value) in values) text = text.replace(token, value)
        return text
    }

    private fun guard(): Guard? {
        if (disposed) return null
        val account = runCatching { services.account() }.getOrDefault("")
        if (account.isBlank()) { failure("account_unavailable", null); return null }
        return Guard(account, epoch.get())
    }
    private fun validAny(guard: Guard) = !disposed && epoch.get() == guard.epoch &&
        runCatching { services.account() == guard.account }.getOrDefault(false)
    private fun valid(kind: String, guard: Guard) = validAny(guard) && bit(if (kind == "packet") RedPacketSettings.KEY_ENABLE else AutoTransferSettings.KEY_ENABLE)
    // Setting changes invalidate epoch, including template edits and reply toggles. Do not add
    // the legacy global reply flag again: an effective template may have its own enabled steps.
    private fun replyValid(kind: String, guard: Guard) = valid(kind, guard)
    private fun bit(key: String) = runCatching { prefs.getBoolean(key, false) }.getOrDefault(false)
    private fun string(key: String, fallback: String) = runCatching { prefs.getString(key, fallback) ?: fallback }.getOrDefault(fallback)
    private fun group(talker: String) = talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")
    private fun amountFen(value: String): Long? = runCatching { BigDecimal(value.replace("元", "").trim())
        .movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact().takeIf { it >= 0L } }.getOrNull()
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun day() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(java.util.Date())

    private fun packetReason(reason:String):String = when(reason) {
        "微信要求额外页面或身份确认，未计成功" -> "需要额外页面或身份确认"
        "未取得明确的领取状态" -> "领取状态缺失或类型不明确"
        "微信未确认本人已领取" -> "本人领取状态尚未确认"
        "未取得明确的本人实收金额", "未取得正数的本人实收金额" -> "本人实收金额未确认"
        "领取响应超时，资金结果未知；没有自动重发", "页面领取响应未确认；没有自动重发" -> "等待领取回调超时"
        "领取提交结果未确认；没有自动重发" -> "领取提交结果未确认"
        else -> "业务结果未确认"
    }

    @Synchronized private fun record(kind: String, guard: Guard, id: String, success: Boolean?, fen: Long?, refunded: Boolean, reason:String="业务结果未确认"): Boolean {
        if (!validAny(guard) || id.isBlank()) return false
        val prefix = hash(guard.account) + "." + kind
        val key = hash(id)
        return try {
            val json = JSONObject(statisticsPrefs.getString(prefix, "{}") ?: "{}")
            val recent = json.optJSONArray("recent") ?: org.json.JSONArray()
            if ((0 until recent.length()).any { recent.optString(it) == key }) return false
            recent.put(key)
            while (recent.length() > 512) recent.remove(0)
            json.put("recent", recent)
            val field = when { success == null -> "unknown"; !success -> "failed"; refunded -> "refunded"; else -> "success" }
            json.put(field, Math.addExact(json.optLong(field), 1L))
            json.put("last_result", when(field) {
                "success" -> "已确认成功"; "failed" -> "已知失败"; "refunded" -> "已确认退回"; else -> "结果未知"
            })
            json.put("last_reason", if(success == null) reason else "")
            if (success == true && !refunded) {
                if (fen != null) json.put("fen", Math.addExact(json.optLong("fen"), fen))
                else json.put("amount_unknown", Math.addExact(json.optLong("amount_unknown"), 1L))
                if (json.optString("day") != day()) { json.put("day", day()); json.put("today", 0L) }
                json.put("today", Math.addExact(json.optLong("today"), 1L))
            }
            if (!statisticsPrefs.edit().putString(prefix, json.toString()).commit()) {
                lastIssues.clear(); lastIssues[prefix]="统计保存失败，未继续通知或回复"; failure("statistics_commit", null); false
            } else { lastIssues.remove(prefix); true }
        } catch (error: Throwable) {
            lastIssues.clear(); lastIssues[prefix]="统计数据不可用，未继续通知或回复"; failure("statistics", error); false
        }
    }

    @Synchronized fun statistics(feature: String): Map<String, String> {
        val guard = guard() ?: return mapOf("统计状态" to "当前账号不可用")
        val kind = when { feature.contains("gift", true) || feature.contains("礼物") -> "gift"
            feature.contains("transfer", true) || feature.contains("收款") || feature.contains("转账") -> "transfer"
            else -> "packet" }
        return try {
            val prefix = hash(guard.account) + "." + kind
            val json = JSONObject(statisticsPrefs.getString(prefix, "{}") ?: "{}")
            val trace=lastReply?.takeIf { kind=="packet" && it.owner==hash(guard.account) }
            linkedMapOf("最近回复规则" to (trace?.rule ?: "本次进程暂无红包反馈"),
                "最近有效回复" to (trace?.let { "${it.count} 步" } ?: "—"),
                "回复执行状态" to (trace?.status ?: "等待新的领取结果；不会补发旧回复"),
                "统计范围" to "当前账号 · 按业务结果分类",
                "反馈状态" to (lastIssues[prefix] ?: "统计存储可读取"),
                "最近结果" to json.optString("last_result", "暂无新结果"),
                "最近判定" to json.optString("last_reason", "").ifBlank { "—" },
                "成功次数" to json.optLong("success").toString(),
                "已知成功金额" to BigDecimal.valueOf(json.optLong("fen"), 2).toPlainString(),
                "金额未知次数" to json.optLong("amount_unknown").toString(),
                "失败次数" to json.optLong("failed").toString(), "结果未知" to json.optLong("unknown").toString(),
                "已退回" to json.optLong("refunded").toString(),
                "今日成功" to (if (json.optString("day") == day()) json.optLong("today") else 0L).toString())
        } catch (error: Throwable) { failure("statistics_read", error); mapOf("统计状态" to "统计文件不可读") }
    }

    fun dispose() {
        disposed = true; epoch.incrementAndGet()
        mediaWorker.shutdownNow()
        prefs.unregisterOnSharedPreferenceChangeListener(changes)
        main.removeCallbacksAndMessages(null)
        main.post {
            speeches.clear(); rings.forEach { runCatching { it.stop() } }; rings.clear()
            runCatching { tts?.stop(); tts?.shutdown() }; tts = null; ttsReady = false
        }
    }
    private fun failure(stage: String, error: Throwable?) {
        if (warnings.add(stage)) runCatching { report("payment_feedback.$stage", error?.let { IllegalStateException(it.javaClass.name) }) }
    }
}
