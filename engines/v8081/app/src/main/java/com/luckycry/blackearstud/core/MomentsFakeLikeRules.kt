package com.luckycry.blackearstud.core

/** Presentation-only policy. No server/API/WeChat storage mutation. */
internal object MomentsFakeLikeRules {
    const val MAX_LIKES = 500
    data class Like(val id: String, val name: String, val friend: Boolean = true)
    fun id(value: String) = value.length in 1..256 && value.all { it.code < 128 && (it.isLetterOrDigit() || it in "_-.@") } &&
        !value.endsWith("@chatroom") && !value.endsWith("@im.chatroom") && !value.startsWith("gh_")
    fun select(candidates: List<Like>, selected: Set<String>, excluded: Set<String>, self: String,
               nonFriends: Boolean, random: Boolean, automatic: Boolean, count: Int): List<Like> {
        val eligible = candidates.asSequence().filter { id(it.id) && it.id != self && it.id !in excluded && (nonFriends || it.friend) }
            .distinctBy { it.id }.take(5000).toList()
        val chosen = if (automatic) eligible.shuffled().take(count.coerceIn(1, MAX_LIKES)) else eligible.filter { it.id in selected }.take(MAX_LIKES)
        return if (random) chosen.shuffled() else chosen
    }
    fun added(real: Set<String>, fake: List<Like>, excluded: Set<String>, self: String): List<Like> =
        fake.asSequence().filter { id(it.id) && it.id != self && it.id !in excluded && it.id !in real }
            .distinctBy { it.id }.take(MAX_LIKES).toList()
}
