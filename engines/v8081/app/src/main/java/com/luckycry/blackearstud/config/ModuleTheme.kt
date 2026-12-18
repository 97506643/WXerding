package com.luckycry.blackearstud.config

/** A few restrained accent palettes for the module UI; never changes WeChat's own theme. */
object ModuleTheme {
    const val KEY = "module_theme_id"
    const val DEFAULT = "blue"

    data class Option(
        val id: String,
        val label: String,
        val lightAccent: String,
        val darkAccent: String,
        val lightSelected: String,
        val darkSelected: String
    )

    val options = listOf(
        Option("blue", "经典蓝", "#3480FF", "#84B1FF", "#E8F0FF", "#303D54"),
        Option("purple", "淡紫色", "#7956C5", "#B69BEF", "#F0EAFB", "#3C344F"),
        Option("green", "青绿色", "#21856F", "#75CEB5", "#E5F4EF", "#2F4841"),
        Option("orange", "暖橙色", "#C56828", "#F0AC78", "#FBEEE3", "#514033")
    )

    fun isValid(id: String) = options.any { it.id == id }
    fun option(id: String): Option = options.firstOrNull { it.id == id } ?: options.first()
}
