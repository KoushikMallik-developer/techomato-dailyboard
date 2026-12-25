// Weekly and monthly review: this period against the one before it, plus a few things worth acting on.
package com.techomato.dailyboard.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** good: null = no change or no basis to compare. */
data class Metric(val label: String, val value: String, val delta: String, val good: Boolean?)
data class Review(val metrics: List<Metric>, val focus: List<String>)

private fun avg(a: List<Double>) = if (a.isEmpty()) 0.0 else a.sum() / a.size

fun State.review(n: Int): Review {
    val cur = (0 until n).map { ago(it) }
    val prev = (0 until n).map { ago(n + it) }
    val curSet = cur.toSet()
    val prevSet = prev.toSet()
    fun rate(ks: List<String>) = if (habits.isEmpty()) 0.0 else (habits.sumOf { h -> ks.count { h.done.containsKey(it) } } * 100.0 / (habits.size * ks.size)).roundToInt().toDouble()
    fun tasks(set: Set<String>) = allTasks().count { it.x != 0 && it.f != null && it.f in set }.toDouble()
    fun mood(set: Set<String>) = avg(journal.filter { it.d in set && it.mood > 0 }.map { it.mood.toDouble() })
    fun sleep(ks: List<String>) = avg(ks.mapNotNull { health.sleep[it] }.filter { it > 0 })
    fun hit(ks: List<String>) = ks.count { water(it) >= waterTarget }.toDouble()
    fun whole(x: Double) = x.roundToInt().toString()

    fun m(label: String, a: Double, b: Double, fmt: (Double) -> String, unit: String, higherIsBetter: Boolean = true, hasBasis: Boolean = true): Metric {
        val d = a - b
        return Metric(label, fmt(a), if (!hasBasis) "" else if (d == 0.0) "no change" else "${if (d > 0) "up" else "down"} ${fmt(abs(d))}$unit", if (!hasBasis || d == 0.0) null else (d > 0) == higherIsBetter)
    }
    val spCur = cur.sumOf { spentOn(it) }
    val spPrev = prev.sumOf { spentOn(it) }
    val metrics = mutableListOf(
        m("Habits done", rate(cur), rate(prev), { whole(it) + "%" }, " pts", true, habits.isNotEmpty()),
        m("Tasks finished", tasks(curSet), tasks(prevSet), ::whole, ""),
        m("Spent", spCur, spPrev, { money(this, it) }, "", false, spPrev > 0),
        m("Learning", cur.sumOf { lmin(it) }.toDouble(), prev.sumOf { lmin(it) }.toDouble(), { whole(it) + " min" }, "", true, learn.isNotEmpty()),
        m("Water goal met", hit(cur), hit(prev), { "${whole(it)}/$n days" }, ""),
    )
    if (sleep(cur) > 0) metrics.add(m("Average sleep", sleep(cur), sleep(prev), { num(it) + " h" }, "", true, sleep(prev) > 0))
    if (mood(curSet) > 0) metrics.add(m("Average mood", mood(curSet), mood(prevSet), { num(it) + "/5" }, "", true, mood(prevSet) > 0))

    val focus = mutableListOf<String>()
    val weakest = habits.map { h -> h to cur.count { h.done.containsKey(it) } }.minByOrNull { it.second }
    if (weakest != null && weakest.second.toDouble() / n < 0.5) focus.add("${weakest.first.n}: done ${weakest.second} of $n days. Try a fixed time or a reminder.")
    if (spPrev > 0 && spCur > spPrev * 1.2) focus.add("Spending is up ${((spCur - spPrev) / spPrev * 100).roundToInt()}% on the previous period.")
    if (budget > 0 && monthSum("x") > budget) focus.add("This month's spending is over your ${money(this, budget)} budget.")
    val late = allTasks().count { isLate(it) }
    if (late > 0) focus.add("$late overdue task${if (late > 1) "s" else ""}. Finish them or move the dates.")
    if (sleep(cur) > 0 && sleep(cur) < 7) focus.add("Sleep averaged ${num(sleep(cur))} h. Aim for 7 or more.")
    if (hit(cur) < n / 2.0) focus.add("Water goal met on ${whole(hit(cur))} of $n days.")
    if (journal.none { it.d in curSet }) focus.add("No journal entries in this period.")
    return Review(metrics, focus.take(4))
}
