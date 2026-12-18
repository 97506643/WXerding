package com.luckycry.blackearstud.xposed

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Process-local, content-free counters for checking a device report. */
object RuntimeDiagnostics {
    private val counters = ConcurrentHashMap<String, AtomicInteger>()
    fun hit(stage: String) { counters.getOrPut(stage) { AtomicInteger() }.incrementAndGet() }
    fun count(stage: String): Int = counters[stage]?.get() ?: 0
    fun momentsRetentionSummary(): String = "清位入口安装 ${count("sns_retain.installed")} · 原生刷新 ${count("sns_retain.refresh_scope")}\n" +
        "清位入口 ${count("sns_retain.filter_entry")} · 非刷新清理放行 ${count("sns_retain.unscoped")}\n" +
        "扫描元数据行 ${count("sns_retain.snapshot_rows")} · 查询空结果 ${count("sns_retain.snapshot_empty")}\n" +
        "状态排除 ${count("sns_retain.local_state_rejected")} · 内容排除 ${count("sns_retain.content_rejected")} · 类型排除 ${count("sns_retain.type_rejected")}\n" +
        "身份排除 ${count("sns_retain.identity_rejected")} · 无候选批次 ${count("sns_retain.no_candidates")}\n" +
        "找到缓存批次 ${count("sns_retain.cached_found")} · 恢复显示位 ${count("sns_retain.preserved")}\n" +
        "逐条来源位保护准备 ${count("sns_retain.write_source_prepared")} · 原生保护写入成功 ${count("sns_retain.write_preserved")}\n" +
        "超限跳过 ${count("sns_retain.budget_skip")} · 来源位不支持 ${count("sns_retain.source_guard")}\n" +
        "过滤条件不支持 ${count("sns_retain.filter_rejected")} · 并发变更跳过 ${count("sns_retain.cas_skipped")} · 异常 ${count("sns_retain.error")}\n" +
        "提示界面安装 ${count("sns_retain.notice_render_installed")} · 保留标识 ${count("sns_retain.post_notice_recorded")} · 提示渲染 ${count("sns_retain.post_notice_rendered")}\n" +
        "原生回流清提示 ${count("sns_retain.post_notice_cleared")} · 提示异常 ${count("sns_retain.notice_error")}\n" +
        "新正文去内联就绪 ${count("sns_retain.notice_deopt_ready")} · 去内联未完成 ${count("sns_retain.notice_deopt_failed")}\n" +
        "评论事件入口安装 ${count("sns_retain.comment_scope_installed")} · 明确删除事件 ${count("sns_retain.comment_delete_event")}\n" +
        "评论写入检查 ${count("sns_retain.comment_write_entry")} · 事件命中 ${count("sns_retain.comment_event_matched")} · 事件未匹配 ${count("sns_retain.comment_event_unmatched")}\n" +
        "评论保护准备 ${count("sns_retain.comments_prepared")} · 原生写入成功 ${count("sns_retain.comments_preserved")}\n" +
        "不完整计数跳过 ${count("sns_retain.comment_count_rejected")} · 评论身份不支持 ${count("sns_retain.comment_key_rejected")}\n" +
        "本机主动删除放行 ${count("sns_retain.comment_local_skipped")} · 事件不符 ${count("sns_retain.comment_event_mismatch")} · 评论异常 ${count("sns_retain.comment_error")}\n" +
        "本地重绑入口 ${count("sns_retain.ui_refresh_installed")} · 排队 ${count("sns_retain.ui_refresh_queued")} · 合并 ${count("sns_retain.ui_refresh_coalesced")}\n" +
        "本地重绑通知已提交 ${count("sns_retain.ui_refresh_published")} · 缓存缺失 ${count("sns_retain.ui_refresh_missing")} · 状态变化跳过 ${count("sns_retain.ui_refresh_stale")}\n" +
        "重绑超限 ${count("sns_retain.ui_refresh_budget_skip")} · 投递失败 ${count("sns_retain.ui_refresh_post_failed")} · 入口不可用 ${count("sns_retain.ui_refresh_unavailable")} · 异常 ${count("sns_retain.ui_refresh_error")}\n" +
        "评论异作者删除匹配 ${count("sns_retain.comment_owner_action")}"

    fun momentsNotifySummary(): String = "后台同步入口 ${count("sns_notify.sync_entered")} · 新缓存 ${count("sns_notify.cache_new")}\n" +
        "命中所选好友 ${count("sns_notify.selected")} · 进入队列 ${count("sns_notify.queued")}\n" +
        "系统通知已提交 ${count("sns_notify.system_sent")} · 权限/渠道拦截 ${count("sns_notify.system_blocked")}\n" +
        "重复跳过 ${count("sns_notify.duplicate")} · 旧时间跳过 ${count("sns_notify.old")} · 未选好友 ${count("sns_notify.unselected")}\n" +
        "Toast显示 ${count("sns_notify.toast_shown")} · 无前台跳过 ${count("sns_notify.toast_no_foreground")} · 异常 ${count("sns_notify.error")}"

    fun summary(): String = "绑定入口 ${count("row.hook_entered")} · 消息匹配 ${count("row.bound")}\n" +
        "时间显示 ${count("time.applied")} · 原生时间 ${count("time.native_applied")}\n" +
        "缺 holder ${count("row.holder_missing")} · 数据不匹配 ${count("row.data_nomatch")}\n" +
        "缺内容 ${count("row.body_missing")} · 布局不支持 ${count("row.unsupported_layout")} · 缺时间控件 ${count("row.native_time_missing")}\n" +
        "撤回检查 ${count("recall.checked")} · 已保留 ${count("recall.preserved")} · 提示 ${count("recall.rendered")}\n" +
        "布局跳过 ${count("row.skipped")} · 消息行异常 ${count("row.error")}"
}
