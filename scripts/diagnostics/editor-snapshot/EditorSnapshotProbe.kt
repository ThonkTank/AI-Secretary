package de.thonktank.autosecretary
import android.os.Bundle
import com.sun.management.ThreadMXBean
import de.thonktank.autosecretary.domain.model.*
import java.lang.management.ManagementFactory
import java.lang.reflect.Modifier
import java.time.LocalDate
private object Sink { @Volatile var value: Any? = null }
private fun canonical(v: Any?): String = when(v) {
    null -> "null"
    is String -> "${v.length}:$v"
    is Number, is Boolean, is LocalDate -> v.toString()
    is Enum<*> -> v.name
    is Bundle -> v.keySet().sorted().joinToString { "$it=${canonical(v.get(it))}" }
    is Iterable<*> -> v.joinToString(prefix="[",postfix="]") { canonical(it) }
    else -> v.javaClass.fields.filter { !Modifier.isStatic(it.modifiers) }.sortedBy { it.name }
        .joinToString(prefix=v.javaClass.simpleName+"{",postfix="}") { "${it.name}=${canonical(it.get(v))}" }
}
private fun draft(size:Int)=TaskEditorDraft("  Aufgabe  ",TaskSlot.MORNING,20,Recurrence.DAILY,2,0,1,
    TaskBoundKind.FOREVER,null,null,null,null,"Notiz",MissedOccurrenceMode.COLLAPSE,
    (1..size).map { EditorStepState.blank(it).withText("Schritt $it") },size+1)
private fun trace(value:TaskEditorDraft) {
    val variants=listOf(value,value.copy(title="Aufgabe"),value.copy(title="Andere"),value.copy(note=""),
        value.copy(estimatedMinutes=null),value.copy(nextDraftIdentity=5000),
        value.copy(missedOccurrenceMode=MissedOccurrenceMode.ACCUMULATE),
        value.copy(boundKind=TaskBoundKind.N_TIMES,remainingCount=0),
        value.copy(recurrence=Recurrence.ONCE,deadlineOn=LocalDate.of(2027,1,2)),
        value.copy(steps=value.steps.reversed()),
        value.copy(steps=value.steps.mapIndexed { i,s -> if(i==0)s.withText("Geändert") else s }))
    for(v in variants) {
        val snapshot=v.snapshot()
        val restored=TaskDraftSnapshot.fromBundle(snapshot.toBundle(),value)
        check(snapshot==restored && snapshot.hashCode()==restored.hashCode())
        val legacy=snapshot.toBundle();legacy.putBoolean("legacy_different",true)
        check(TaskDraftSnapshot.fromBundle(legacy,value)!=snapshot)
        check(TaskDraftSnapshot.fromBundle(null,v)==snapshot)
        println("${snapshot==value.snapshot()}|${snapshot.hasExhaustedCount()}|${canonical(snapshot.toBundle())}|${canonical(snapshot.definition())}")
    }
    val mutable=value.steps.toMutableList();val retained=value.copy(steps=mutable)
    val before=canonical(retained.toBundle());mutable.clear();check(before==canonical(retained.toBundle()))
}
private fun measure(label:String,action:()->Unit) {
    val bean=ManagementFactory.getThreadMXBean() as ThreadMXBean
    bean.isThreadAllocatedMemoryEnabled=true
    repeat(4){action()}
    val samples=(1..7).map {
        val bytes=bean.getThreadAllocatedBytes(Thread.currentThread().id)
        val nanos=System.nanoTime();action()
        (bean.getThreadAllocatedBytes(Thread.currentThread().id)-bytes) to (System.nanoTime()-nanos)
    }
    System.err.println("$label bytes=${samples.map{it.first}.sorted()[3]} nanos=${samples.map{it.second}.sorted()[3]}")
}
fun main() {
    for(size in listOf(0,1,10,20,1000)) {
        val value=draft(size);val baseline=value.snapshot();trace(value)
        measure("steps=$size snapshot_dirty_1000") {
            repeat(1000){val next=value.snapshot();Sink.value=next;check(next==baseline)}
        }
        measure("steps=$size title_edit_dirty_1000") {
            repeat(1000){val edited=value.copy(title="Edit $it");val next=edited.snapshot();Sink.value=next;check(next!=baseline)}
        }
        measure("steps=$size save_restore_100") {
            repeat(100){val next=TaskDraftSnapshot.fromBundle(baseline.toBundle(),value);Sink.value=next;check(next==baseline)}
        }
        measure("steps=$size definition_100") {repeat(100){Sink.value=baseline.definition()}}
    }
}
