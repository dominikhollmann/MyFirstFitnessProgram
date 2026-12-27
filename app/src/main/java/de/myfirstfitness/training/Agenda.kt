package de.myfirstfitness.training

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

private val monthFormat=DateTimeFormatter.ofPattern("MMMM yyyy",Locale.GERMAN)
private val weekdayFormat=DateTimeFormatter.ofPattern("EE",Locale.GERMAN)

internal class AgendaIndex(db:Data) {
    private val sessions=db.plan().items("sessions")
    private val byDay=sessions.groupBy { it.str("date") }
    private val logs=db.logs()
    private val linked=logs.filter { it.isTraining() }.groupBy { it.str("planId") }.mapValues { it.value.first() }
    private val assigned=sessions.mapNotNull { linked[it.str("id")]?.str("id") }.toSet()
    private val extra=logs.filterNot { it.str("id") in assigned }.groupBy { it.str("date") }
    fun dates(today:LocalDate,selected:LocalDate) =
        ((byDay.keys+extra.keys).map { LocalDate.parse(it) }+today+selected).distinct().sorted()
    fun planned(day:LocalDate)=byDay[day.toString()].orEmpty().inPlanOrder()
    fun recorded(session:JSONObject)=linked[session.str("id")]
    fun additional(day:LocalDate)=extra[day.toString()].orEmpty().asReversed()
}

@Composable internal fun Agenda(db:Data,today:LocalDate,modifier:Modifier,
    settings:()->Unit,coach:()->Unit,add:(LocalDate)->Unit,planned:(JSONObject)->Unit,recorded:(JSONObject)->Unit) {
    val index=remember(db) { AgendaIndex(db) }
    var target by rememberSaveable { mutableStateOf(today.toString()) }
    val dates=remember(index,today,target) { index.dates(today,LocalDate.parse(target)) }
    val state=rememberLazyListState(dates.indexOf(today))
    var jumping by remember { mutableStateOf(false) }
    LaunchedEffect(target,jumping) {
        if(jumping) {
            state.scrollToItem(dates.indexOf(LocalDate.parse(target)))
            jumping=false
        }
    }
    val context=LocalContext.current
    val picker=LocalBrand.current.picker
    val visible=dates.getOrNull(state.firstVisibleItemIndex) ?: today
    fun jump(date:LocalDate) { target=date.toString();jumping=true }
    Column(modifier.padding(horizontal=16.dp)) {
        BrandHeader(settings)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Surface(onClick={
                DatePickerDialog(context,picker,{ _,y,m,d -> jump(LocalDate.of(y,m+1,d)) },
                    visible.year,visible.monthValue-1,visible.dayOfMonth).show()
            },color=LocalBrand.current.background,modifier=Modifier.weight(1f)) {
                Column(Modifier.padding(vertical=6.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(visible.format(monthFormat),Modifier.weight(1f,false),style=MaterialTheme.typography.titleLarge)
                        Icon(Icons.Rounded.ArrowDropDown,"Datum auswählen")
                    }
                    Note("Kalenderwoche "+visible.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
                }
            }
            TextButton(onClick={jump(today)}) { Text("Heute") }
            IconButton(onClick=coach) { Icon(Icons.Rounded.EditCalendar,"Plan anpassen") }
        }
        LazyColumn(state=state,contentPadding=PaddingValues(top=8.dp,bottom=24.dp)) {
            items(dates.size,key={dates[it].toString()}) { i ->
                val date=dates[i]
                val previous=dates.getOrNull(i-1)
                val newMonth=previous!=null && YearMonth.from(date)!=YearMonth.from(previous)
                val newWeek=previous!=null && date.minusDays(date.dayOfWeek.value-1L)!=previous.minusDays(previous.dayOfWeek.value-1L)
                val sessions=index.planned(date)
                val extra=index.additional(date)
                if(newMonth || newWeek) {
                    val month=if(newMonth) date.format(monthFormat) else ""
                    val week=if(newWeek) "Kalenderwoche "+date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) else ""
                    Row(Modifier.padding(start=56.dp,top=8.dp,bottom=10.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Note(listOf(month,week).filter(String::isNotEmpty).joinToString(" · "))
                        HorizontalDivider(Modifier.weight(1f),color=LocalBrand.current.line)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    val current=date==today
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        Surface(shape=ControlShape,color=if(current) LocalBrand.current.accent else LocalBrand.current.background,
                            contentColor=if(current) LocalBrand.current.onAccent else LocalBrand.current.muted) {
                            Column(Modifier.widthIn(min=48.dp).padding(vertical=5.dp,horizontal=4.dp),
                                horizontalAlignment=Alignment.CenterHorizontally) {
                                Text(date.dayOfMonth.toString(),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                                Text(date.format(weekdayFormat).removeSuffix("."),style=MaterialTheme.typography.labelMedium)
                            }
                        }
                        if(date<=today) IconButton(onClick={add(date)},modifier=Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Add,"Einheit nachtragen am "+date.format(fullDate),tint=LocalBrand.current.muted)
                        }
                    }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(sessions.isEmpty() && extra.isEmpty()) {
                            Box(Modifier.heightIn(min=56.dp),contentAlignment=Alignment.CenterStart) {
                                Note("Kein Training geplant")
                            }
                        }
                        sessions.forEach { session ->
                            val log=index.recorded(session)
                            if(log!=null) RecordedRow(db,log,recorded)
                            else {
                                val mark=db.unrecordedMark(session)
                                val skipped=mark==DayMark.SKIPPED
                                val subtitle=listOfNotNull(
                                    session.slot().takeUnless { it=="Flexibel" },
                                    session.str("sport").takeUnless { it==session.title() },
                                    if(skipped) "Ausgefallen" else null
                                ).distinct().joinToString(" · ")
                                SportRow(session.str("sport"),session.title(),subtitle,
                                    if(skipped) "" else session.agendaDuration(),mark=mark,bars=session.bars()) { planned(session) }
                            }
                        }
                        extra.forEach { log -> RecordedRow(db,log,recorded) }
                    }
                }
            }
        }
    }
}

@Composable private fun RecordedRow(db:Data,log:JSONObject,open:(JSONObject)->Unit) {
    val result=db.dayResult(log)
    SportRow(log.str("sport"),log.title(),result.label,mark=result.mark,bars=log.bars()) { open(log) }
}
