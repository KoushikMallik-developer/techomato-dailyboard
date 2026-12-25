// The board. Field names are the sync format shared with the server, so do not rename them.
package com.techomato.dailyboard.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt
import kotlinx.serialization.json.jsonPrimitive

/** A number that older saves write as "" when empty. */
object BlankInt : KSerializer<Int?> {
    override val descriptor = PrimitiveSerialDescriptor("BlankInt", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): Int? = (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.content.toDoubleOrNull()?.roundToInt()
    override fun serialize(encoder: Encoder, value: Int?) = (encoder as JsonEncoder).encodeJsonElement(value?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
}

/** A whole number the Expo app let people type with a fraction ("30.5" minutes). */
object Rounded : KSerializer<Int> {
    override val descriptor = PrimitiveSerialDescriptor("Rounded", PrimitiveKind.INT)
    override fun deserialize(decoder: Decoder): Int = decoder.decodeDouble().roundToInt()
    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}

interface Item { var id: Long }

@Serializable data class Habit(override var id: Long = 0, var n: String = "", var rt: String = "", var done: MutableMap<String, Int> = mutableMapOf()) : Item
@Serializable data class Task(override var id: Long = 0, var t: String = "", var p: String = "m", var due: String = "", var c: String = "", var x: Int = 0, var f: String? = null, var cal: String = "", var time: String = "", var rep: String? = null, var nx: Long? = null, var dom: Int? = null) : Item
@Serializable data class CalEvent(override var id: Long = 0, var t: String = "", var d: String = "", var time: String = "", var cat: String = "Personal", var tid: Long? = null, var tk: String? = null, var rep: String? = null, var dur: Int? = null, var dom: Int? = null) : Item
@Serializable data class Spend(override var id: Long = 0, var k: String = "x", var a: Double = 0.0, var l: String = "", var c: String = "Other", var d: String = "", var bid: Long? = null) : Item
// Entries without an id of their own list (logs, checklist lines) get one so that two equal ones stay two when synced. Older ones have none.
@Serializable data class GoalLog(var d: String = "", var v: Double = 0.0, var id: Long? = null)
@Serializable data class Goal(override var id: Long = 0, var t: String = "", var target: Double = 0.0, var cur: Double = 0.0, var unit: String = "", var due: String = "", var log: MutableList<GoalLog> = mutableListOf()) : Item
@Serializable data class Journal(override var id: Long = 0, var d: String = "", var mood: Int = 0, var txt: String = "") : Item
@Serializable data class Watch(
    override var id: Long = 0, var t: String = "", var type: String = "Movie", var plat: String = "", var st: String = "todo",
    @Serializable(BlankInt::class) var se: Int? = null, @Serializable(BlankInt::class) var ep: Int? = null,
    var rate: Int = 0, var plan: String = "", var note: String = "", var c: String = "", var f: String? = null,
) : Item
@Serializable data class NoteItem(var t: String = "", var x: Int = 0, var id: Long? = null)
@Serializable data class Note(override var id: Long = 0, var t: String = "", var body: String = "", var items: MutableList<NoteItem> = mutableListOf(), var lab: String = "Notes", var pin: Int = 0, var st: String = "on", var rem: String = "", var m: Long = 0, var tr: Long = 0, var pid: Long? = null, var tkid: Long? = null) : Item
@Serializable data class LearnLog(var d: String = "", var v: Double = 0.0, @Serializable(Rounded::class) var m: Int = 0, var id: Long? = null)
@Serializable data class Learn(override var id: Long = 0, var t: String = "", var kind: String = "", var src: String = "", var total: Double = 0.0, var done: Double = 0.0, var unit: String = "", var due: String = "", var st: String = "active", var f: String? = null, var note: String = "", var log: MutableList<LearnLog> = mutableListOf()) : Item
@Serializable data class ProjTask(override var id: Long = 0, var t: String = "", var x: Int = 0, var p: String = "m", var due: String = "", var f: String? = null, var ptid: Long? = null) : Item
@Serializable data class Milestone(override var id: Long = 0, var t: String = "", var x: Int = 0, var due: String = "") : Item
@Serializable data class Update(var d: String = "", var t: String = "", var id: Long? = null)
@Serializable data class TimeLog(override var id: Long = 0, var d: String = "", var h: Double = 0.0, var t: String = "") : Item
@Serializable data class Link(override var id: Long = 0, var t: String = "", var u: String = "") : Item
@Serializable data class Project(
    override var id: Long = 0, var t: String = "", var desc: String = "", var st: String = "idea", var pr: String = "m", var cat: String = "Other", var start: String = "", var due: String = "", var c: String = "",
    var tasks: MutableList<ProjTask> = mutableListOf(), var ms: MutableList<Milestone> = mutableListOf(), var ups: MutableList<Update> = mutableListOf(), var time: MutableList<TimeLog> = mutableListOf(), var links: MutableList<Link> = mutableListOf(),
) : Item
@Serializable data class Armed(var at: Long = 0, var t: String = "")
@Serializable data class Alarm(override var id: Long = 0, var t: String = "07:00", var label: String = "", var days: MutableList<Int> = mutableListOf(), var snooze: Int = 5, var on: Int = 1, var armed: Armed? = null) : Item
@Serializable data class YDate(override var id: Long = 0, var n: String = "", var kind: String = "Other", var d: String = "", var hy: String = "", var rem: Int = 1) : Item
@Serializable data class Bill(override var id: Long = 0, var n: String = "", var a: Double = 0.0, @Serializable(Rounded::class) var day: Int = 1, var paid: String = "", var from: String? = null) : Item
@Serializable data class Sub(override var id: Long = 0, var n: String = "", var a: Double = 0.0, var cycle: String = "m", var next: String = "", var act: Int = 1, var dom: Int? = null) : Item
@Serializable data class Doc(override var id: Long = 0, var n: String = "", var kind: String = "", var exp: String = "", var lead: Int = 30, var seen: String? = null) : Item
@Serializable data class TripItem(override var id: Long = 0, var t: String = "", var x: Int = 0) : Item
@Serializable data class Trip(override var id: Long = 0, var n: String = "", var from: String = "", var to: String = "", var budget: Double = 0.0, var spent: Double = 0.0, var items: MutableList<TripItem> = mutableListOf()) : Item
@Serializable data class Med(override var id: Long = 0, var n: String = "", var dose: String = "", var t1: String = "", var t2: String = "", var t3: String = "", var act: Int = 1, var taken: MutableMap<String, MutableList<String>> = mutableMapOf()) : Item
@Serializable data class ShopItem(override var id: Long = 0, var t: String = "", var q: String = "", var x: Int = 0) : Item
@Serializable data class Weight(override var id: Long = 0, var d: String = "", var v: Double = 0.0) : Item
@Serializable data class RingItem(var kind: String = "alarm", var title: String = "", var time: String = "", var pre: Int? = null, var snooze: Int = 5, var snoozed: Int? = null)
@Serializable data class Snooze(var at: Long = 0, var item: RingItem = RingItem())
@Serializable data class Alerts(var on: Int = 1, var lead: Int = 15)
@Serializable data class Health(var water: MutableMap<String, Int> = mutableMapOf(), var sleep: MutableMap<String, Double> = mutableMapOf())

val AllWidgets = listOf(
    "habits", "personal", "office", "calendar", "alarms", "dates", "spend", "goals", "learn", "proj",
    "health", "journal", "notes", "watch", "bills", "shop", "subs", "docs", "trips", "meds",
)

@Serializable
data class State(
    var nid: Long = 100, var name: String = "", var cur: String = "₹", var theme: String = "dark", var palette: String = "orange",
    var order: MutableList<String> = AllWidgets.toMutableList(), var on: MutableMap<String, Boolean> = AllWidgets.associateWith { true }.toMutableMap(),
    var budget: Double = 0.0, var waterTarget: Int = 8,
    var habits: MutableList<Habit> = mutableListOf(), var personal: MutableList<Task> = mutableListOf(), var office: MutableList<Task> = mutableListOf(),
    var spend: MutableList<Spend> = mutableListOf(), var goals: MutableList<Goal> = mutableListOf(), var journal: MutableList<Journal> = mutableListOf(),
    var events: MutableList<CalEvent> = mutableListOf(), var watch: MutableList<Watch> = mutableListOf(), var notes: MutableList<Note> = mutableListOf(),
    var nfold: MutableList<String> = mutableListOf("Notes", "Work", "Personal", "Ideas", "Travel", "Learning"),
    var learn: MutableList<Learn> = mutableListOf(), var proj: MutableList<Project> = mutableListOf(), var alarms: MutableList<Alarm> = mutableListOf(),
    var fired: MutableMap<String, String> = mutableMapOf(), var snz: MutableList<Snooze> = mutableListOf(), var alerts: Alerts = Alerts(),
    var dates: MutableList<YDate> = mutableListOf(), var bills: MutableList<Bill> = mutableListOf(), var shop: MutableList<ShopItem> = mutableListOf(),
    var subs: MutableList<Sub> = mutableListOf(), var docs: MutableList<Doc> = mutableListOf(), var trips: MutableList<Trip> = mutableListOf(),
    var meds: MutableList<Med> = mutableListOf(), var catBudgets: MutableMap<String, Double> = mutableMapOf(), var weight: MutableList<Weight> = mutableListOf(),
    var notif: MutableMap<String, Boolean> = mutableMapOf(), var health: Health = Health(),
) {
    fun newId() = nid++
}
