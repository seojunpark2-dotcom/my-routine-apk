package com.example.myroutine

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.toSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.UUID

private val homeDark @Composable get() = card.luminance() < .5f
private val countInk @Composable get() = if (homeDark) Color(0xFF676C74) else muted
private val selectedChip @Composable get() = if (homeDark) Color(0xFFFEFEFE) else ink
private fun Routine.flexible(date: LocalDate) = occursOn(date) && forDate(date).mode == "any" && remainingDays(date) > 0

internal fun LocalDate.weekStart(day: Int) = minusDays(Math.floorMod(dayOfWeek.value - day,7).toLong())

internal fun RoutineData.fraction(date: LocalDate, today: LocalDate, includeTasks: Boolean): Float {
    if (date > today) return 0f
    val daily = routines.mapNotNull { routine ->
        val due = routine.listDue(date, today, checks) ?: return@mapNotNull null
        val key = routine.completionKey(due)
        if (date != today && routine.forDate(due).mode == "any" && key !in checks) null else key
    }
    val tasks = if (includeTasks) tasksFor(date, today) else emptyList()
    val count = daily.size + tasks.size
    if (count == 0) return 0f
    return (daily.count { it in checks } + tasks.count { it.key in checks }).toFloat()/count
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RoutineHome(
    data: RoutineData, date: LocalDate, today: LocalDate, tags: List<String>,
    select: (LocalDate)->Unit, addTodo: (Todo)->Unit, showTodo: (String)->Unit,
    addRoutine: ()->Unit, edit: (Routine)->Unit, delete: (Routine)->Unit,
    change: (Routine)->Unit, toggle: (String, LocalDate)->Unit, checkTask: (Todo)->Unit, organize: (String)->Unit,
    reorder: (RowOrder) -> Unit, widgetRequested: Boolean, widgetAdd: Boolean, onWidgetHandled: () -> Unit,
) {
    val settings = LocalSettings.current
    var layout by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(true) }
    var group by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable(date) { mutableStateOf("") }
    var options by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<Pair<String,Int>?>(null) }
    var goal by remember(date) { mutableStateOf<String?>(null) }
    val feedback = remember(date,layout,group,filter) { CompletionFeedback() }
    var goalOrigin by remember(date) { mutableStateOf(Offset.Unspecified) }
    val tasks = data.tasksFor(date, today).homeOrder(completedLast = true) { it.key in data.checks }
    val checkedTasks = tasks.count { it.key in data.checks }
    val dueDates = remember(data, date, today) {
        data.routines.mapNotNull { r -> r.listDue(date,today,data.checks)?.let { r.id to it } }.toMap()
    }
    val eligible = data.routines.filter { it.id in dueDates }
    fun due(r: Routine) = dueDates.getValue(r.id)
    fun done(r: Routine) = r.completionKey(due(r)) in data.checks
    val checked = eligible.count(::done)
    val prefix = if(date==today) "오늘의" else "${date.monthValue}월 ${date.dayOfMonth}일"
    val choices = linkedMapOf("" to "전체 ${eligible.size}", "#open" to "미완료 ${eligible.size-checked}", "#done" to "완료 ${checked}")
    tags.forEach { t ->
        val total = eligible.count { it.tag==t }
        if(total>0) choices["tag:$t"] = "$t $total"
    }
    if (filter !in choices) LaunchedEffect(filter) { filter="" }
    val groups = when(group) {
        0 -> listOf("🗓️ 꼭 오늘이 아니어도 돼요" to eligible.filter { it.flexible(date) },
            "🔥 $prefix 루틴" to eligible.filter { !it.flexible(date) })
        1 -> (tags+"").map { tag -> tag.ifBlank { "태그 없음" } to eligible.filter { it.tag==tag } }
        else -> listOf("🔥 $prefix 루틴" to eligible)
    }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    val monthHeight = with(LocalDensity.current) { 49.dp.toPx() }
    var hiddenMonth by remember(date, monthHeight) { mutableFloatStateOf(0f) }
    val collapse = remember(scroll, date, monthHeight) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f || !scroll.canScrollForward || available.x != 0f) return Offset.Zero
                val before = hiddenMonth
                hiddenMonth = (before - available.y).coerceAtMost(monthHeight)
                return Offset(0f, before - hiddenMonth)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || scroll.canScrollBackward) return Offset.Zero
                val before = hiddenMonth
                hiddenMonth = (before - available.y).coerceAtLeast(0f)
                return Offset(0f, before - hiddenMonth)
            }
        }
    }
    val entry = remember(date) { HomeTodoEntry(date) }
    DisposableEffect(entry) { onDispose { entry.dismiss() } }
    LaunchedEffect(date, widgetRequested) {
        if (widgetRequested) {
            hiddenMonth = 0f
            goal = null
            detail = null
            options = null
            if (widgetAdd) {
                expanded = true
                entry.open()
            }
            onWidgetHandled()
        }
        scroll.scrollToItem(0)
    }
    fun complete(r:Routine, origin:Offset) {
        val key = r.completionKey(due(r))
        if (!done(r) && r.forDate(due(r)).goal>1) { goalOrigin=origin; goal=r.id; return }
        feedback.record(key,origin,r.tint,!done(r))
        if (!done(r) && r.quickNote) detail=r.id to 3
        toggle(key, date)
    }
    Box(Modifier.fillMaxSize()) {
        Column {
            DateHeader(data,date,today,layout,group,widgetRequested,{hiddenMonth},select,
                { entry.dismiss(); layout=(layout+1)%4; expanded=layout==0 }, {group=it},organize)
            LazyColumn(Modifier.fillMaxSize().nestedScroll(collapse), state=scroll,contentPadding=PaddingValues(bottom=90.dp)) {
                if(settings.showTodos || entry.text != null) item("tasks") {
                    Column(Modifier.padding(horizontal=12.dp).fillMaxWidth().clip(RoundedCornerShape(23.dp))
                        .background(card).padding(vertical=4.dp)) {
                        Header("✅ $prefix 할 일",checkedTasks,tasks.size,expanded) {
                            entry.dismiss()
                            expanded=!expanded
                        }
                        AnimatedVisibility(expanded,enter=expandVertically(expandFrom=Alignment.Top)+fadeIn(),exit=shrinkVertically(shrinkTowards=Alignment.Top)+fadeOut()) {
                            Column {
                                InlineTodoEntry(entry, today, settings.assignDate, addTodo)
                                OrderSection(tasks, Todo::id, true, data, scroll, reorder,
                                    split = tasks.size - checkedTasks) { _, task ->
                                    HorizontalDivider(Modifier.padding(horizontal=16.dp),color=line)
                                    CheckLine(task.title,task.key in data.checks,accent,clockText(task.time), { origin ->
                                        feedback.record(task.key,origin,accent,task.key !in data.checks)
                                        checkTask(task)
                                    }, {showTodo(task.id)})
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                item("panel") {
                    val shape=RoundedCornerShape(topStart=32.dp,topEnd=32.dp)
                    Spacer(Modifier.fillMaxWidth().height(27.dp).background(
                        if(homeDark) Color(0xFF121517) else card.copy(alpha=.29f),shape))
                }
                stickyHeader(key="filters") {
                    Row(Modifier.fillMaxWidth().background(if(homeDark) Color(0xFF121517) else paper)
                        .horizontalScroll(rememberScrollState()).padding(start=14.dp,end=14.dp,bottom=6.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        choices.forEach { (key,title) ->
                            val active=filter==key
                            Box(Modifier.heightIn(min=30.dp).clip(CircleShape).background(if(active) selectedChip else card)
                                .clickable { filter=key }.padding(horizontal=10.dp),contentAlignment=Alignment.Center) {
                                Text(title,color=if(active) card else if(homeDark) Color(0xFFA0A2A7) else muted,fontSize=12.sp,letterSpacing=0.sp,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                }
                item("filter-gap") { Spacer(Modifier.height(10.dp)) }
                if(eligible.isEmpty()) item { Text("＋ 루틴 추가",Modifier.fillMaxWidth().clickable { addRoutine() }.padding(24.dp),color=muted) }
                groups.forEachIndexed { i,(title,all) ->
                    val visible=all.filter { when(filter) {
                        "" -> true
                        "#open" -> !done(it)
                        "#done" -> done(it)
                        else -> "tag:${it.tag}"==filter
                    } }.homeOrder(settings.completedLast, ::done)
                    if (visible.isNotEmpty()) item("group$i") {
                        Column(Modifier.fillMaxWidth().padding(start=12.dp,end=12.dp,bottom=12.dp)
                            .clip(RoundedCornerShape(if(layout==0) 23.dp else 0.dp))
                            .background(if(layout==0) card else Color.Transparent).padding(vertical=5.dp).animateContentSize()) {
                            Header(title,all.count(::done),all.size,null) {}
                            val cols=if(layout==2 || (layout==1 && all.all { it.flexible(date) })) 2 else 1
                            OrderSection(visible, Routine::id, false, data, scroll, reorder,
                                split = if (settings.completedLast) visible.count { !done(it) } else visible.size,
                                tiles = layout != 0, columns = cols) { pos, r ->
                                if (layout == 0) {
                                    if(pos>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=line)
                                    CheckLine(r.title,done(r),r.tint,r.homeDeadline(date).ifBlank { clockText(r.forDate(due(r)).time) },
                                        { complete(r,it) },{options=r.id})
                                } else {
                                    RoutineTile(r,date,due(r),data.checks,layout,Modifier.fillMaxWidth(),{complete(r,it)},{options=r.id})
                                }
                            }
                        }
                    }
                }
                if (eligible.isNotEmpty() && (filter=="#open" && eligible.size==checked || filter=="#done" && checked==0))
                    item { Text("해당하는 루틴이 없어요",Modifier.padding(24.dp),color=muted) }
            }
        }
        Surface(onClick=addRoutine, modifier=Modifier.align(Alignment.BottomEnd).padding(18.dp).size(52.dp)
            .semantics { contentDescription="루틴 추가" },shape=RoundedCornerShape(21.dp),color=selectedChip,shadowElevation=4.dp) {
            val color=card
            Canvas(Modifier.padding(15.5.dp)) {
                drawLine(color,Offset(0f,center.y),Offset(size.width,center.y),3.dp.toPx(),StrokeCap.Round)
                drawLine(color,Offset(center.x,0f),Offset(center.x,size.height),3.dp.toPx(),StrokeCap.Round)
            }
        }
        CompletionOverlay(feedback)
    }
    data.routines.find { it.id==options }?.let { r ->
        RoutineActions(r,change,edit,delete,{options=null}) { detail=r.id to it }
    }
    detail?.let { (id,tab) -> data.routines.find { it.id==id }?.let { r ->
        RoutineDetail(r,data.checks,change,edit,delete,toggle,{detail=null},tab,date)
    } }
    eligible.find { it.id==goal }?.let { r ->
        val key = r.completionKey(due(r))
        val day=key.substringAfter(':')
        val target = r.forDate(due(r)).goal
        val n=(r.counts[day] ?: 0).coerceIn(0,target-1)
        var count by remember(r.id) { mutableIntStateOf(n+1) }
        AlertDialog(onDismissRequest={goal=null},title={ Text(r.title) },text={
            Column { Text("진행 횟수  $count / ${target}")
                Row { TextButton({count=(count-1).coerceAtLeast(0)}) { Text("−") }
                    TextButton({count=(count+1).coerceAtMost(target)}) { Text("＋") }
                    TextButton({count=target}) { Text("목표 달성") } }
            }
        },confirmButton={ TextButton(onClick={
            change(r.copy(counts=if(count==0 || count==target) r.counts-day else r.counts+(day to count)))
            if(count==target && !done(r)) {
                feedback.record(key,goalOrigin,r.tint,true)
                toggle(key, date)
                if(r.quickNote) detail=r.id to 3
            }
            goal=null
        }) { Text("저장") } })
    }
}

@Composable
private fun DateHeader(data:RoutineData,date:LocalDate,today:LocalDate,layout:Int,group:Int,widgetRequested:Boolean,
    hiddenMonth: () -> Float, select:(LocalDate)->Unit,view:()->Unit,setGroup:(Int)->Unit,organize:(String)->Unit) {
    val settings=LocalSettings.current
    val first=remember(settings.weekStart) { LocalDate.of(1,1,1).weekStart(settings.weekStart) }
    fun index(day:LocalDate)=ChronoUnit.WEEKS.between(first,day).toInt()
    val pager=key(first) { rememberPagerState(initialPage=index(date)) { index(LocalDate.of(9999,12,31))+1 } }
    val scope=rememberCoroutineScope()
    var calendar by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val week=first.plusWeeks(pager.currentPage.toLong())
    val month=if (index(date)==pager.currentPage) date else week.plusDays(3)
    val thisWeek=index(today)
    LaunchedEffect(today,widgetRequested) {
        if (widgetRequested) {
            calendar = false
            menu = false
        }
        if (widgetRequested || (date==today && pager.currentPage==index(today.minusDays(1)))) {
            pager.requestScrollToPage(thisWeek)
        }
    }
    fun reveal(value:LocalDate) {
        select(value)
        scope.launch { pager.animateScrollToPage(index(value)) }
    }
    Row(Modifier.fillMaxWidth().clipToBounds().layout { child, constraints ->
        val row = child.measure(constraints)
        val hidden = hiddenMonth().toInt().coerceIn(0,row.height)
        layout(row.width,row.height-hidden) { row.placeRelative(0,-hidden) }
    }.height(49.dp).padding(start=20.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.clickable { calendar=true }.height(48.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("${month.year}년 ${month.monthValue}월",color=ink,fontSize=21.sp,fontWeight=FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Chevron(ink)
        }
        Spacer(Modifier.weight(1f))
        if (thisWeek!=pager.currentPage) TextButton(onClick={reveal(today)}) {
            Text(if (pager.currentPage>thisWeek) "‹ 오늘" else "오늘 ›",color=accent,fontWeight=FontWeight.Bold)
        } else {
            IconButton(onClick=view) { ViewGlyph(layout) }
            Box {
                IconButton(onClick={menu=true}) { ViewGlyph(4) }
                DropdownMenu(expanded=menu,onDismissRequest={menu=false},modifier=Modifier.width(250.dp),containerColor=card) {
                    listOf("기본" to "오늘의 루틴과 중장기 루틴으로 모아보세요.",
                        "태그" to "설정한 태그별로 루틴을 모아보세요.",
                        "통합" to "모든 루틴을 한 번에 볼 수 있어요.").forEachIndexed { i,(name,sub) ->
                        DropdownMenuItem(text={ Column(Modifier.padding(vertical=6.dp)) {
                            Text((if(i==group)"✓  " else "    ")+"그룹: $name",color=ink,fontSize=14.sp)
                            Text(sub,Modifier.padding(start=18.dp),color=muted,fontSize=12.sp,lineHeight=16.sp)
                        } },onClick={ setGroup(i); menu=false })
                        HorizontalDivider(color=line)
                    }
                    DropdownMenuItem(text={Text("태그 관리")},onClick={ menu=false;organize("tags") })
                    DropdownMenuItem(text={Text("루틴 정렬")},onClick={ menu=false;organize("sort") })
                }
            }
        }
    }
    HorizontalPager(state=pager,modifier=Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=2.dp)) { page ->
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { i ->
                val d=first.plusWeeks(page.toLong()).plusDays(i.toLong())
                val marked=d==date
                val progress=remember(d,data,today,settings.showTodos) { data.fraction(d,today,settings.showTodos) }
                val ring=if(marked) Color.White else accent
                val bg=if(marked) Color.White.copy(alpha=.24f) else line
                val fg=if(marked) Color.White else if (d==today) accent else ink
                if (d.year !in 1..9999) Spacer(Modifier.weight(1f)) else
                Column(Modifier.weight(1f).padding(horizontal=2.dp).clip(CircleShape)
                    .background(if(marked) accent else Color.Transparent)
                    .then(if(!marked && d==today) Modifier.border(1.dp,accent,CircleShape) else Modifier)
                    .semantics { selected=marked;contentDescription="${d.monthValue}월 ${d.dayOfMonth}일" }
                    .clickable { select(d) }.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(days[d.dayOfWeek.value-1],color=fg,fontWeight=FontWeight.SemiBold,fontSize=12.sp,lineHeight=16.sp)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.size(40.dp),contentAlignment=Alignment.Center) {
                        val fraction by animateFloatAsState(progress,animationSpec=tween(280),label="날짜별 진행률")
                        Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                            val stroke=Stroke(3.5.dp.toPx(),cap=StrokeCap.Round)
                            if(marked || d<=today) drawCircle(bg,style=stroke)
                            if(fraction>0f) drawArc(ring,-90f,360f*fraction,false,style=stroke)
                        }
                        Text(d.dayOfMonth.toString(),color=fg,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    if(calendar) TodoCalendarDialog(date,{calendar=false},{reveal(it);calendar=false},
        progress={ data.fraction(it,today,settings.showTodos) })
}

@Composable
private fun ViewGlyph(type:Int) {
    val c=ink
    Canvas(Modifier.size(22.dp).semantics { contentDescription=if(type==4) "그룹 설정" else "보기 방식 전환" }) {
        val u=size.width/24f
        val stroke=Stroke(width=1.9f*u,cap=StrokeCap.Round)
        fun edge(x:Int,y:Int,b:Int,d:Int) = drawLine(c,Offset(u*x,u*y),Offset(u*b,u*d),stroke.width,StrokeCap.Round)
        when(type) {
            0 -> for(y in listOf(7,17)) { edge(2,y,4,y+2);edge(4,y+2,9,y-3);edge(13,y,22,y) }
            4 -> {
                edge(12,2,7,10);edge(7,10,17,10);edge(17,10,12,2)
                drawRoundRect(c,Offset(u,14*u),Size(8*u,8*u),CornerRadius(2*u),style=stroke)
                drawCircle(c,4*u,Offset(18*u,18*u),style=stroke)
            }
            else -> {
                drawRoundRect(c,Offset(2*u,2*u),Size(20*u,20*u),CornerRadius(3*u),style=stroke)
                if(type==1) edge(2,12,22,12) else { edge(2,9,22,9);edge(2,15,22,15) }
                if(type==2) edge(12,2,12,22)
            }
        }
    }
}

@Composable
private fun Header(title:String,complete:Int,total:Int,expanded:Boolean?,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().then(if(expanded==null) Modifier else Modifier.clickable { onClick() })
        .padding(horizontal=14.dp).heightIn(min=41.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment=Alignment.CenterVertically) {
            Text(title,color=ink,fontWeight=FontWeight.Bold,fontSize=15.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
                modifier=Modifier.weight(1f,fill=false))
            Text("  $complete/$total",color=countInk,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
        }
        if(expanded!=null) {
            val angle by animateFloatAsState(if(expanded)180f else 0f,label="목록 펼치기")
            Chevron(ink,modifier=Modifier.rotate(angle))
        }
    }
}

internal fun Routine.homeDeadline(date: LocalDate) = if (flexible(date)) deadline(date) else ""

internal fun Routine.deadline(date:LocalDate):String {
    if(forDate(date).mode!="any") return ""
    val n=remainingDays(date)
    return if(n==0L) "D-Day" else "D-$n"
}

@Composable
internal fun clockText(value:String):String {
    if(value.isBlank() || LocalSettings.current.use24Hour) return value
    return LocalTime.parse(value).format(DateTimeFormatter.ofPattern("a h:mm",java.util.Locale.KOREAN))
}

@Composable
private fun Dots(name:String,color:Color,action:()->Unit) {
    Box(Modifier.width(42.dp).height(40.dp).semantics { contentDescription="$name 더보기" }
        .clickable(role=Role.Button,onClick=action),contentAlignment=Alignment.Center) {
        Canvas(Modifier.size(15.dp)) {
            for (f in listOf(.1f,.5f,.9f)) drawCircle(color,1.4.dp.toPx(),Offset(center.x,size.height*f))
        }
    }
}

@Composable
private fun CheckLine(name:String,done:Boolean,tint:Color,badge:String,toggle:(Offset)->Unit,more:()->Unit) {
    val fg=if(done) muted else ink
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    val base=card
    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=3.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min=40.dp).semantics { stateDescription=if(done)"완료" else "미완료" }
            .clickable(interactionSource=remember { MutableInteractionSource() },indication=null,role=Role.Checkbox) {
                toggle(origin)
            },verticalAlignment=Alignment.CenterVertically) {
            Canvas(Modifier.size(22.dp).onGloballyPositioned {
                origin=it.positionInRoot()+it.size.toSize().center
            }) {
                if(done) {
                    drawCircle(tint)
                    drawLine(base,Offset(size.width*.26f,size.height*.52f),Offset(size.width*.44f,size.height*.7f),1.7.dp.toPx(),StrokeCap.Round)
                    drawLine(base,Offset(size.width*.44f,size.height*.7f),Offset(size.width*.76f,size.height*.34f),1.7.dp.toPx(),StrokeCap.Round)
                } else drawCircle(tint,radius=center.x-.7.dp.toPx(),style=Stroke(1.4.dp.toPx()))
            }
            Text(name,Modifier.weight(1f).padding(horizontal=12.dp),color=fg,fontWeight=FontWeight.Medium,fontSize=15.sp,letterSpacing=0.sp,
                textDecoration=if(done) TextDecoration.LineThrough else TextDecoration.None,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(badge.isNotBlank()) Text(badge,Modifier.background(line,CircleShape).padding(horizontal=6.dp,vertical=1.dp),
                color=muted,fontSize=11.sp,lineHeight=14.sp)
        }
        Dots(name,countInk,more)
    }
}

@Composable
private fun RoutineTile(r:Routine,date:LocalDate,due:LocalDate,checks:Set<String>,layout:Int,modifier:Modifier,
    action:(Offset)->Unit,more:()->Unit) {
    val done=r.completionKey(due) in checks
    val color=if(done) Color.White else ink
    val secondary=if(done) Color.White.copy(.85f) else muted
    val bg=if(done) r.tint else card
    val time=r.homeDeadline(date).ifBlank { clockText(r.forDate(due).time) }
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(bg).onGloballyPositioned {
        origin=it.positionInRoot()+it.size.toSize().center
    }.clickable { action(origin) }) {
        Box(Modifier.padding(top=14.dp).width(3.dp).height(28.dp).background(if(done)Color.White else r.tint,CircleShape))
        Column(Modifier.fillMaxWidth().padding(start=13.dp,end=10.dp,top=11.dp,bottom=12.dp)) {
            if(layout!=3) Text(r.frequencyLabel()+"  "+time,Modifier.padding(end=24.dp),fontSize=11.sp,lineHeight=15.sp,color=secondary,maxLines=1)
            Row(Modifier.padding(end=24.dp).heightIn(min=if(layout==3) 26.dp else 22.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(r.title,Modifier.weight(1f),fontSize=15.sp,color=color,fontWeight=FontWeight.SemiBold,
                    maxLines=2,overflow=TextOverflow.Ellipsis)
                if(layout==3) Text(time,fontSize=11.sp,color=secondary)
            }
            if(layout==1) {
                val monday=date.weekStart(LocalSettings.current.weekStart)
                val recorded = remember(r, checks) { r.recordedDates(checks) }
                Row(Modifier.padding(top=14.dp)) {
                    repeat(7) { n ->
                        val d=monday.plusDays(n.toLong())
                        val yes=d in recorded
                        Text(if(yes)"✓" else "×",Modifier.width(22.dp),fontSize=17.sp,
                            color=if(yes) color else secondary.copy(alpha=.45f))
                    }
                }
            } else if(layout==2) Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.align(Alignment.TopEnd)) { Dots(r.title,secondary,more) }
    }
}

internal fun Todo.belongsToEntry(day: LocalDate, session: String, currentSession: String) =
    date == day.toString() && session == currentSession

internal class HomeTodoEntry(private val date: LocalDate) {
    var text by mutableStateOf<String?>(null)
        private set

    fun open() { if (text == null) text = "" }
    fun update(value: String) { if (text != null) text = value }
    fun dismiss() { text = null }

    fun submit(today: LocalDate, assignDate: Boolean): Todo? {
        val title = text?.trim() ?: return null
        dismiss()
        if (title.isEmpty()) return null
        return Todo(UUID.randomUUID().toString(), title, date.toString(), dateAssigned = assignDate || date != today)
    }
}

@Composable
private fun InlineTodoEntry(entry: HomeTodoEntry, today: LocalDate, assignDate: Boolean, onAdd: (Todo) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val value = entry.text
    val ring = muted.copy(alpha = .42f)
    val style = TextStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    fun submit() {
        entry.submit(today, assignDate)?.let(onAdd)
        keyboard?.hide()
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).clickable(role = Role.Button) {
        if (value == null) entry.open() else {
            focus.requestFocus()
            keyboard?.show()
        }
    }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(22.dp)) { drawCircle(ring, radius=center.x-.7.dp.toPx(), style = Stroke(1.4.dp.toPx())) }
        Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (value == null) Text("+ 할 일 추가", style = style, color = muted)
            if (value != null) {
                BasicTextField(
                    value = value, onValueChange = entry::update,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        .semantics { contentDescription = "할 일 입력" }
                        .onPreviewKeyEvent { event ->
                            if (event.key != Key.Enter && event.key != Key.NumPadEnter) false
                            else {
                                if (event.type == KeyEventType.KeyUp) submit()
                                true
                            }
                        },
                    singleLine = true, textStyle = style, cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                LaunchedEffect(entry) {
                    focus.requestFocus()
                    keyboard?.show()
                }
                BackHandler { entry.dismiss() }
            }
        }
    }
}
