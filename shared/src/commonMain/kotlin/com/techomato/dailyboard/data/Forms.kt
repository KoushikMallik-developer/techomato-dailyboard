// The add/edit forms: which fields each kind of item has, how they are checked and what saving or deleting does.
package com.techomato.dailyboard.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

enum class Kind { Text, Num, Date, Time, Sel, Area, Days, Rep }

/** o: options as (value, label) for Sel. d: the default; an Int default means the stored value is a number. */
data class Field(val n: String, val l: String, val t: Kind = Kind.Text, val req: Boolean = false, val o: List<Pair<Any, String>> = emptyList(), val d: Any? = null)

private class Coll<T : Item>(val serializer: KSerializer<T>, val list: (State, String) -> MutableList<T>?, val new: () -> T)

private fun <T : Item> coll(serializer: KSerializer<T>, new: () -> T, list: (State, String) -> MutableList<T>?) = Coll(serializer, list, new)

private val Colls: Map<String, Coll<*>> = mapOf(
    "task" to coll(Task.serializer(), { Task(c = todayKey()) }) { s, c -> s.taskList(c) },
    "habit" to coll(Habit.serializer(), { Habit() }) { s, _ -> s.habits },
    "spend" to coll(Spend.serializer(), { Spend() }) { s, _ -> s.spend },
    "goal" to coll(Goal.serializer(), { Goal() }) { s, _ -> s.goals },
    "journal" to coll(Journal.serializer(), { Journal() }) { s, _ -> s.journal },
    "event" to coll(CalEvent.serializer(), { CalEvent() }) { s, _ -> s.events },
    "learn" to coll(Learn.serializer(), { Learn() }) { s, _ -> s.learn },
    "proj" to coll(Project.serializer(), { Project(c = todayKey()) }) { s, _ -> s.proj },
    "ptask" to coll(ProjTask.serializer(), { ProjTask() }) { s, c -> s.project(c)?.tasks },
    "pms" to coll(Milestone.serializer(), { Milestone() }) { s, c -> s.project(c)?.ms },
    "ptime" to coll(TimeLog.serializer(), { TimeLog() }) { s, c -> s.project(c)?.time },
    "plink" to coll(Link.serializer(), { Link() }) { s, c -> s.project(c)?.links },
    "watch" to coll(Watch.serializer(), { Watch(c = todayKey()) }) { s, _ -> s.watch },
    "alarm" to coll(Alarm.serializer(), { Alarm() }) { s, _ -> s.alarms },
    "date" to coll(YDate.serializer(), { YDate() }) { s, _ -> s.dates },
    "bill" to coll(Bill.serializer(), { Bill(from = monthKey()) }) { s, _ -> s.bills },
    "sub" to coll(Sub.serializer(), { Sub() }) { s, _ -> s.subs },
    "doc" to coll(Doc.serializer(), { Doc(seen = todayKey()) }) { s, _ -> s.docs },
    "trip" to coll(Trip.serializer(), { Trip() }) { s, _ -> s.trips },
    "titem" to coll(TripItem.serializer(), { TripItem() }) { s, c -> s.trips.find { it.id.toString() == c }?.items },
    "med" to coll(Med.serializer(), { Med() }) { s, _ -> s.meds },
    "shop" to coll(ShopItem.serializer(), { ShopItem() }) { s, _ -> s.shop },
    "weight" to coll(Weight.serializer(), { Weight() }) { s, _ -> s.weight },
)

private fun State.project(id: String) = proj.find { it.id.toString() == id }

private val Prios = listOf<Pair<Any, String>>("h" to "High", "m" to "Medium", "l" to "Low")
private fun same(vararg v: String): List<Pair<Any, String>> = v.map { it to it }

private val Names = mapOf(
    "task" to "Task", "habit" to "Habit", "spend" to "Entry", "goal" to "Goal", "glog" to "Log progress", "journal" to "Journal entry",
    "event" to "Event", "learn" to "Learning item", "llog" to "Log session", "proj" to "Project", "ptask" to "Project task", "pms" to "Milestone",
    "ptime" to "Time spent", "plink" to "Link", "watch" to "Movie or series", "alarm" to "Alarm", "date" to "Yearly date", "bill" to "Bill",
    "sub" to "Subscription", "doc" to "Document", "trip" to "Trip", "titem" to "Packing item", "med" to "Medicine", "shop" to "Item",
    "weight" to "Weight (kg)", "sleep" to "Sleep",
)

fun hasForm(type: String) = type in Names

private fun fieldsOf(type: String, day: String, slot: String): List<Field> {
    val today = todayKey()
    return when (type) {
        "task" -> listOf(Field("t", "Task", req = true), Field("p", "Priority", Kind.Sel, o = Prios, d = "m"), Field("due", "Due date", Kind.Date), Field("rep", "Repeat", Kind.Rep, d = ""), Field("cal", "Calendar", Kind.Sel, o = listOf("" to "Not on calendar", "1" to "Show on calendar on its due date"), d = ""), Field("time", "Event time (optional)", Kind.Time))
        "habit" -> listOf(Field("n", "Habit name", req = true), Field("rt", "Reminder time (optional)", Kind.Time))
        "spend" -> listOf(Field("k", "Type", Kind.Sel, o = listOf("x" to "Expense", "i" to "Income"), d = "x"), Field("a", "Amount", Kind.Num, req = true), Field("l", "Description"), Field("c", "Category", Kind.Sel, o = Cats.map { it to it }, d = "Food"), Field("d", "Date", Kind.Date, d = today))
        "goal" -> listOf(Field("t", "Goal", req = true), Field("target", "Target", Kind.Num, req = true), Field("cur", "Progress so far", Kind.Num, d = 0), Field("unit", "Unit, e.g. km or books"), Field("due", "Target date", Kind.Date))
        "glog" -> listOf(Field("v", "Amount to add", Kind.Num, req = true), Field("d", "Date", Kind.Date, d = today))
        "journal" -> listOf(Field("d", "Date", Kind.Date, d = today), Field("mood", "Mood", Kind.Sel, o = listOf(1 to "1 · Rough", 2 to "2 · Low", 3 to "3 · Okay", 4 to "4 · Good", 5 to "5 · Great"), d = 3), Field("txt", "What happened today?", Kind.Area))
        "event" -> listOf(Field("t", "Title", req = true), Field("d", "Date", Kind.Date, req = true, d = day), Field("time", "Time", Kind.Time, d = slot.ifEmpty { "09:00" }), Field("dur", "Length", Kind.Sel, o = listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 90 to "1.5 hours", 120 to "2 hours", 180 to "3 hours"), d = 60), Field("rep", "Repeat", Kind.Rep, d = ""), Field("cat", "Type", Kind.Sel, o = same("Personal", "Office", "Other"), d = "Personal"))
        "learn" -> listOf(Field("t", "What are you learning?", req = true), Field("kind", "Type", Kind.Sel, o = listOf("Course" to "Course", "Book" to "Book", "Skill" to "Skill or practice", "Video series" to "Video series"), d = "Course"), Field("src", "Platform or author (optional)"), Field("total", "Total amount", Kind.Num, req = true), Field("unit", "Unit, e.g. lessons or pages", d = "lessons"), Field("done", "Done so far", Kind.Num, d = 0), Field("due", "Finish by (optional)", Kind.Date), Field("st", "Status", Kind.Sel, o = listOf("active" to "In progress", "paused" to "Paused", "done" to "Finished"), d = "active"), Field("note", "Note (optional)"))
        "llog" -> listOf(Field("v", "Amount done (lessons, pages...)", Kind.Num, req = true), Field("m", "Minutes studied", Kind.Num, d = 0), Field("d", "Date", Kind.Date, d = today))
        "proj" -> listOf(Field("t", "Project name", req = true), Field("desc", "What is it about? (optional)", Kind.Area), Field("cat", "Category", Kind.Sel, o = Pcat.map { it to it }, d = "Tech"), Field("pr", "Priority", Kind.Sel, o = Prios, d = "m"), Field("st", "Status", Kind.Sel, o = Pst.map { it.first to it.second }, d = "active"), Field("start", "Start date (optional)", Kind.Date), Field("due", "Target date (optional)", Kind.Date))
        "ptask" -> listOf(Field("t", "Task", req = true), Field("p", "Priority", Kind.Sel, o = Prios, d = "m"), Field("due", "Due date (optional)", Kind.Date))
        "pms" -> listOf(Field("t", "Milestone", req = true), Field("due", "Date (optional)", Kind.Date))
        "ptime" -> listOf(Field("h", "Hours", Kind.Num, req = true), Field("d", "Date", Kind.Date, d = today), Field("t", "What did you work on? (optional)"))
        "plink" -> listOf(Field("t", "Label"), Field("u", "Web address, starting with https://", req = true))
        "watch" -> listOf(Field("t", "Title", req = true), Field("type", "Type", Kind.Sel, o = listOf("Movie" to "Movie", "Series" to "Web series"), d = "Movie"), Field("plat", "Where to watch", Kind.Sel, o = listOf<Pair<Any, String>>("" to "Not set") + same("Netflix", "Prime Video", "Disney+ Hotstar", "JioCinema", "YouTube", "Cinema", "Other"), d = ""), Field("st", "Status", Kind.Sel, o = listOf("todo" to "To watch", "doing" to "Watching", "done" to "Watched"), d = "todo"), Field("se", "Season (series)", Kind.Num, d = ""), Field("ep", "Episode reached (series)", Kind.Num, d = ""), Field("rate", "Your rating", Kind.Sel, o = listOf(0 to "Not rated", 1 to "1 of 5", 2 to "2 of 5", 3 to "3 of 5", 4 to "4 of 5", 5 to "5 of 5"), d = 0), Field("plan", "Plan to watch on (optional)", Kind.Date), Field("note", "Note (optional)"))
        "alarm" -> listOf(Field("t", "Time", Kind.Time, req = true, d = "07:00"), Field("label", "Label"), Field("days", "Repeat", Kind.Days), Field("snooze", "Snooze for", Kind.Sel, o = listOf(5 to "5 minutes", 10 to "10 minutes", 15 to "15 minutes"), d = 5))
        "date" -> listOf(Field("n", "Name or occasion", req = true), Field("kind", "Type", Kind.Sel, o = same("Birthday", "Anniversary", "Other"), d = "Birthday"), Field("d", "Date", Kind.Date, req = true, d = today), Field("hy", "Year", Kind.Sel, o = listOf("1" to "Year is known (show age or years)", "" to "Ignore the year"), d = "1"), Field("rem", "Remind me", Kind.Sel, o = listOf(0 to "On the day", 1 to "1 day before", 3 to "3 days before", 7 to "1 week before", 14 to "2 weeks before"), d = 3))
        "bill" -> listOf(Field("n", "Bill name", req = true), Field("a", "Amount", Kind.Num, req = true), Field("day", "Due day of month (1-31)", Kind.Num, req = true, d = 1))
        "sub" -> listOf(Field("n", "Service name", req = true), Field("a", "Price", Kind.Num, req = true), Field("cycle", "Billed", Kind.Sel, o = listOf("w" to "Every week", "m" to "Every month", "y" to "Every year"), d = "m"), Field("next", "Next renewal", Kind.Date, req = true, d = today), Field("act", "Status", Kind.Sel, o = listOf(1 to "Active", 0 to "Cancelled"), d = 1))
        "doc" -> listOf(Field("n", "Name, e.g. Car insurance", req = true), Field("kind", "Type", Kind.Sel, o = same("Insurance", "Licence", "PUC", "Warranty", "Passport", "Other"), d = "Insurance"), Field("exp", "Expiry date", Kind.Date, req = true, d = today), Field("lead", "Remind me", Kind.Sel, o = listOf(7 to "7 days before", 15 to "15 days before", 30 to "30 days before", 60 to "60 days before"), d = 30))
        "trip" -> listOf(Field("n", "Trip name", req = true), Field("from", "Start date", Kind.Date, req = true, d = today), Field("to", "End date", Kind.Date, req = true, d = today), Field("budget", "Budget (optional)", Kind.Num, d = 0), Field("spent", "Spent so far", Kind.Num, d = 0))
        "titem" -> listOf(Field("t", "Item", req = true))
        "med" -> listOf(Field("n", "Medicine", req = true), Field("dose", "Dose, e.g. 1 tablet (optional)"), Field("t1", "First dose", Kind.Time, req = true, d = "08:00"), Field("t2", "Second dose (optional)", Kind.Time), Field("t3", "Third dose (optional)", Kind.Time), Field("act", "Status", Kind.Sel, o = listOf(1 to "Taking", 0 to "Paused"), d = 1))
        "shop" -> listOf(Field("t", "Item", req = true), Field("q", "Quantity (optional)"))
        "weight" -> listOf(Field("v", "Weight in kg", Kind.Num, req = true), Field("d", "Date", Kind.Date, d = today))
        "sleep" -> listOf(Field("h", "Hours slept", Kind.Num, req = true), Field("d", "Night ending on", Kind.Date, d = today))
        else -> emptyList()
    }
}

private fun <T : Item> Coll<T>.find(s: State, ctx: String, id: String): JsonObject? =
    list(s, ctx)?.find { it.id.toString() == id }?.let { AppJson.encodeToJsonElement(serializer, it).jsonObject }

/** Larger than any real amount, and well under where whole numbers stop being exact and would be re-sent for ever. */
const val MaxAmount = 1e12

/** A number as it is typed: no trailing ".0", and never "1.0E7". */
private fun plain(text: String): String {
    if ('E' !in text) return text.removeSuffix(".0")
    val cents = kotlin.math.round(text.toDouble() * 100).toLong()
    return "${cents / 100}" + if (cents % 100 == 0L) "" else "." + pad((cents % 100).toInt())
}

/** The form being filled in. values holds text for every field except days (a list of weekday numbers). */
class Form(val type: String, val ctx: String, val id: String, val fields: List<Field>, val values: Map<String, Any>, private val linked: Boolean) {
    val title = if (type == "task") (if (ctx == "office") "Office task" else "Personal task") else Names.getValue(type)
    val custom = type == "glog" || type == "llog" || type == "sleep"
    val heading = if (id.isNotEmpty()) "Edit " + title.lowercase() else if (custom) title else "New " + title.lowercase()
    val canDelete = id.isNotEmpty() && type in Colls
    /** An event made from a task: changes go to the task too. */
    val isTaskEvent get() = type == "event" && linked

    companion object {
        fun open(s: State, type: String, ctx: String, id: String, day: String, slot: String): Form {
            val item = if (id.isEmpty()) null else Colls[type]?.find(s, ctx, id)
            val linked = item?.get("tid") != null
            val fields = fieldsOf(type, day, slot).filterNot { linked && (it.n == "rep" || it.n == "dur") } // a linked event repeats through the task
            val values = fields.associate { f ->
                val had = item?.get(f.n)
                f.n to when {
                    f.t == Kind.Days -> (had as? JsonArray)?.map { (it as JsonPrimitive).content.toInt() } ?: emptyList<Int>()
                    had is JsonPrimitive -> if (had.isString) had.content else plain(had.content)
                    else -> f.d?.toString() ?: ""
                }
            }
            return Form(type, ctx, id, fields, values, linked)
        }
    }

    /** What is wrong, as (field, message), or null when [values] were saved onto [s]. */
    fun save(s: State, values: Map<String, Any>): Pair<String, String>? {
        val v = LinkedHashMap<String, Any>()
        for (f in fields) {
            val value = values[f.n] ?: ""
            if (f.t == Kind.Days || f.t == Kind.Rep) { v[f.n] = value; continue }
            val raw = value.toString().trim()
            when (f.t) {
                Kind.Num -> {
                    val n: Any? = if (raw.isEmpty()) f.d ?: 0 else raw.toDoubleOrNull()
                    val number = (n as? Number)?.toDouble()
                    if (n != "" && (number == null || !number.isFinite() || number < 0 || (f.req && number <= 0)))
                        return f.n to "${f.l}: enter a number" + if (f.req) " above 0" else ", not negative"
                    if (number != null && number > MaxAmount) return f.n to "${f.l}: that number is too large"
                    v[f.n] = number ?: ""
                }
                Kind.Sel -> v[f.n] = f.o.find { it.first.toString() == raw }?.first ?: raw
                else -> {
                    if (f.req && raw.isEmpty()) return f.n to "${f.l} is required"
                    if (f.t == Kind.Date && raw.isNotEmpty() && !isDate(raw)) return f.n to "${f.l}: use YYYY-MM-DD"
                    if (f.t == Kind.Time && raw.isNotEmpty() && !Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(raw)) return f.n to "${f.l}: use 24-hour HH:MM"
                    v[f.n] = raw
                }
            }
        }
        fun text(k: String) = v[k]?.toString().orEmpty()
        if (type == "trip" && text("to") < text("from")) return "to" to "End date is before the start date"
        if (type == "bill") v["day"] = (v["day"] as Double).let { kotlin.math.round(it) }.coerceIn(1.0, 31.0)
        if (type == "task" && (text("cal") == "1" || text("rep").isNotEmpty()) && text("due").isEmpty()) v["due"] = todayKey() // a calendar event or a repeat needs a date
        val rep = text("rep")
        // the first date has to be one of the chosen days
        fun first(d: String) = if (rep.startsWith("D") && fromKey(d).sunday0.digitToChar() !in rep) addRep(d, rep) else d
        if (type == "task" && text("due").isNotEmpty()) v["due"] = first(text("due"))
        if (type == "event" && !linked) v["d"] = first(text("d"))
        if (type == "plink" && text("u").isNotEmpty() && !Regex("(?i)^https?://.*").matches(text("u"))) return "u" to "Web address must start with https://"
        val edited = fields.map { it.n }.filterTo(mutableSetOf()) { values[it]?.toString() != this.values[it]?.toString() }
        if ("rep" in edited || "cal" in edited) edited.addAll(listOf("due", "d")) // these can move the date
        apply(s, v, edited)
        return null
    }

    private fun apply(s: State, v: Map<String, Any>, edited: Set<String>) {
        fun num(k: String) = (v[k] as? Double) ?: 0.0
        fun text(k: String) = v[k]?.toString().orEmpty()
        when (type) {
            "glog" -> s.goals.find { it.id.toString() == ctx }?.let { it.cur += num("v"); it.log.add(GoalLog(text("d"), num("v"), s.newId())) }
            "llog" -> s.learn.find { it.id.toString() == ctx }?.let {
                it.done += num("v"); it.log.add(LearnLog(text("d"), num("v"), num("m").toInt(), s.newId()))
                if (it.done >= it.total) { it.st = "done"; it.f = text("d") }
            }
            "sleep" -> s.health.sleep[text("d")] = num("h")
            else -> saveItem(Colls.getValue(type), s, v, edited)
        }
    }

    private fun <T : Item> saveItem(coll: Coll<T>, s: State, v: Map<String, Any>, edited: Set<String>) {
        val list = coll.list(s, ctx) ?: return
        // one journal entry per day
        val same = if (type == "journal" && id.isEmpty()) list.indexOfFirst { (it as Journal).d == v["d"] } else -1
        val at = if (id.isNotEmpty()) list.indexOfFirst { it.id.toString() == id } else same
        if (id.isNotEmpty() && at < 0) return // removed meanwhile by another device
        val old = if (at >= 0) list[at] else coll.new().also { it.id = s.newId() }
        // Onto an existing item goes only what was changed here: the rest may be newer (another device), or blank in a second journal entry.
        val had = (list.getOrNull(same) as? Journal)?.txt.orEmpty() // a second entry for a day adds to the first
        val all = if (had.isNotBlank() && "txt" in edited) v + ("txt" to "$had\n${v["txt"]}") else v
        val json = all.filterKeys { at < 0 || it in edited }.mapValues { (_, x) -> toJson(x) }
        val item = AppJson.decodeFromJsonElement(coll.serializer, JsonObject(AppJson.encodeToJsonElement(coll.serializer, old).jsonObject + json))
        if (at >= 0) list[at] = item else list.add(0, item)
        // a date picked here replaces the day of month the repeat was remembering
        when (item) {
            is Task -> if (item.due != (old as Task).due) item.dom = null
            is Sub -> if (item.next != (old as Sub).next) item.dom = null
            is CalEvent -> if (item.d != (old as CalEvent).d) { item.dom = null; s.taskOf(item)?.dom = null }
            else -> {}
        }
        when (item) {
            is Bill -> s.spend.forEach { if (it.bid == item.id && it.d.take(7) == monthKey()) { it.a = item.a; it.l = item.n } } // keep the linked payment in step
            is Task -> s.syncTaskEvent(item, ctx)
            is ProjTask -> item.ptid?.let { p -> s.personal.find { it.id == p }?.let { it.t = item.t; it.due = item.due } }
            is Watch -> item.f = if (item.st == "done") item.f ?: todayKey() else null // watched date follows the status
            is CalEvent -> if (item.tid != null) s.taskOf(item)?.let { it.t = item.t; it.due = item.d; it.time = item.time }
            else -> {}
        }
    }

    fun delete(s: State) { Colls[type]?.let { remove(it, s) } }

    private fun <T : Item> remove(coll: Coll<T>, s: State) {
        val list = coll.list(s, ctx) ?: return
        val i = list.indexOfFirst { it.id.toString() == id }
        if (i < 0) return
        val gone: Item = list.removeAt(i)
        if (gone is CalEvent && gone.tid != null) s.taskOf(gone)?.cal = ""
        if (gone is Spend && gone.bid != null) { // deleting a bill payment marks the bill unpaid
            s.bills.find { it.id == gone.bid }?.let { if (it.paid == monthKey() && gone.d.take(7) == it.paid) it.paid = "" }
        }
    }
}

private fun isDate(v: String) = Regex("\\d{4}-\\d{2}-\\d{2}").matches(v) && runCatching { kotlinx.datetime.LocalDate.parse(v) }.isSuccess

private fun toJson(x: Any): JsonElement = when (x) {
    is Int -> JsonPrimitive(x)
    is Double -> if (x % 1.0 == 0.0 && x < 9e15) JsonPrimitive(x.toLong()) else JsonPrimitive(x)
    is List<*> -> JsonArray(x.map { JsonPrimitive(it as Int) })
    else -> JsonPrimitive(x.toString())
}
