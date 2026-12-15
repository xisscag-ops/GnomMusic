package com.musicgnom.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

import android.graphics.BitmapFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle

internal val accent @Composable get() = MaterialTheme.colorScheme.primary
internal val glassMode = staticCompositionLocalOf { true }
internal fun Modifier.panel(color:Color, glass:Boolean,r:Int=24) = clip(RoundedCornerShape(r.dp))
    .background(if(glass) Brush.linearGradient(listOf(Color.White.copy(.20f),color.copy(.64f),color.copy(.84f))) else Brush.linearGradient(listOf(color,color)))
    .border(1.dp,Color.White.copy(if(glass) .23f else .05f),RoundedCornerShape(r.dp))

@Composable internal fun GnomPlayer(m:PlayerModel) {
    val theme = m.options.text("theme")
    val glass = m.options.text("appearance")!="plain"
    val (tint,bg,texture) = when(theme) {
        "sand" -> Triple(Color(0xFFFFCB93),Color(0xFF2C241E),R.drawable.glass_sand)
        "taupe" -> Triple(Color(0xFFE0C8B6),Color(0xFF282527),R.drawable.glass_taupe)
        "lavender" -> Triple(Color(0xFFCFBAFF),Color(0xFF242135),R.drawable.glass_lavender)
        else -> Triple(if(glass) Color(0xFF65F4D1) else Color(0xFF93CFBA),Color(0xFF18292B),R.drawable.glass_green)
    }
    val colors = darkColorScheme(primary=tint,onPrimary=Color(0xFF0B1C20),surface=bg,background=bg,
        onSurface=Color(0xFFEAF2F3),onBackground=Color(0xFFEAF2F3),secondary=tint)
    MaterialTheme(colorScheme=colors) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, glassMode provides glass) {
            Box(Modifier.fillMaxSize().background(bg)) {
                if (glass) Image(painterResource(texture),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                if (!m.ready) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                    return@Box
                }
                Row(Modifier.fillMaxSize().safeDrawingPadding().padding(10.dp),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if(m.feed.isEmpty()) Column(Modifier.fillMaxSize().panel(bg,glass),Arrangement.Center,Alignment.CenterHorizontally) {
                                Record(false,1f,Modifier.size(118.dp))
                                Text("GnomMusic",fontSize=24.sp,fontWeight=FontWeight.Bold)
                                Text("Добавьте музыку на телефон",fontSize=13.sp)
                                Button({m.sheet="add"},Modifier.padding(top=16.dp)){ Text("Добавить треки") }
                            } else Deck(m)
                            if(m.updateVisible) UpdateRow(m)
                        }
                        Transport(m)
                        Shelf(m)
                    }
                    Column(Modifier.width(46.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                        Column(Modifier.panel(bg,glass)) {
                            IconButton({m.sheet="search"},Modifier.height(38.dp)){ Icon(Icons.Default.Search,"Поиск") }
                            IconButton({m.sheet="eq"},Modifier.height(38.dp)){ Bars() }
                            IconButton({m.sheet="settings"},Modifier.height(38.dp)){ Icon(Icons.Default.Settings,"Настройки") }
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().panel(bg,glass).padding(vertical=16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Text((100f*m.volume/m.maxVolume).roundToInt().toString(),fontWeight=FontWeight.Bold)
                            Rail(m.volume.toFloat()/m.maxVolume,Modifier.weight(1f).padding(top=10.dp)) {
                                val level = (it*m.maxVolume).roundToInt()
                                if (level!=m.volume) { m.audio.setStreamVolume(3,level,0);m.volume=level }
                            }
                        }
                    }
                }
                if(m.sheet.isNotEmpty()) Sheets(m)
            }
        }
    }
}

@Composable private fun Bars() {
    val color = LocalContentColor.current
    Canvas(Modifier.size(21.dp)) {
        listOf(.5f,.82f,.35f,.7f).forEachIndexed { i,h ->
            val x = size.width*(i+.5f)/4
            drawLine(color, Offset(x,size.height*.84f),Offset(x,size.height*(.84f-h)),3.dp.toPx(),StrokeCap.Round)
        }
        drawLine(color,Offset(0f,size.height),Offset(size.width,size.height),2.dp.toPx())
    }
}

@Composable private fun Rail(value:Float,mod:Modifier,change:(Float)->Unit) {
    val latest by rememberUpdatedState(change)
    val color=accent
    Canvas(mod.fillMaxWidth().pointerInput(Unit) {
        awaitEachGesture {
            val down=awaitFirstDown()
            fun move(y:Float) { latest((1f-(y-10.dp.toPx())/(size.height-20.dp.toPx()).coerceAtLeast(1f)).coerceIn(0f,1f)) }
            move(down.position.y)
            drag(down.id) { move(it.position.y);it.consume() }
        }
    }) {
        val x=size.width/2;val end=size.height-10.dp.toPx()
        val y=end-(end-10.dp.toPx())*value
        drawLine(Color.Black.copy(.4f),Offset(x,10.dp.toPx()),Offset(x,end),11.dp.toPx(),StrokeCap.Round)
        drawLine(color.copy(.42f),Offset(x,y),Offset(x,end),11.dp.toPx(),StrokeCap.Round)
        drawCircle(color, min(size.width*.35f,11.dp.toPx()), Offset(x,y))
    }
}

@Composable private fun Deck(m:PlayerModel) {
    val feed=m.feed
    val count=feed.size
    val base=if(count==1) 0 else (500000/count)*count
    val pager=rememberPagerState(initialPage=base+m.index) { if(count==1) 1 else max(1000000,count*3) }
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(feed,m.index) {
        if(pager.currentPage%count!=m.index || count==1 && pager.currentPage!=0) {
            moving=true
            try {
                val d=m.index-pager.currentPage%count
                val delta=listOf(d,d+count,d-count).minBy { abs(it) }
                if(count>1 && abs(delta)==1 && pager.currentPage+delta in 0 until pager.pageCount)
                    pager.animateScrollToPage(pager.currentPage+delta,animationSpec=tween(330))
                else pager.scrollToPage(base+m.index)
            } finally { moving=false }
        }
    }
    LaunchedEffect(pager,feed) {
        snapshotFlow { pager.settledPage }.drop(1).collect {
            if(!moving && it%count!=m.index) m.play(it%count,m.options.optBoolean("autoPlayOnScroll",true))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val peek=if(count==1) 0.dp else minOf(114.dp,maxHeight*.21f)
        VerticalPager(pager,Modifier.fillMaxSize(),pageSpacing=9.dp,contentPadding=PaddingValues(top=peek),
            userScrollEnabled=count>1) { page ->
            val song=feed[page%count]
            TrackCard(m,song,page==pager.currentPage)
        }
    }
}

@Composable private fun TrackCard(m:PlayerModel,s:Song,active:Boolean) {
    val bg=MaterialTheme.colorScheme.surface
    val art by cover(m,s)
    Column(Modifier.fillMaxSize().panel(bg,glassMode.current).padding(6.dp).clip(RoundedCornerShape(19.dp)).background(Color.Black.copy(.25f))) {
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(s.id) {
            detectTapGestures(onLongPress={ m.sheet="track" },onDoubleTap={ m.lib.mixes.find { it.id==LIKES }?.let { m.include(it,s) } })
        }) {
            if(art!=null) Image(art!!,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            Record(active && m.playing && m.sheet.isEmpty(),m.speed,if(art==null) Modifier.align(Alignment.Center).fillMaxSize(.75f)
                else Modifier.align(Alignment.BottomStart).fillMaxSize(.32f))
            IconButton({m.sheet="track"},Modifier.padding(8.dp).size(34.dp).background(Color.Black.copy(.55f),CircleShape)){
                Icon(Icons.Default.MoreVert,"Действия с треком")
            }
            if(active) Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight(.67f).padding(end=6.dp).width(43.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                var value by remember(m.speed){ mutableFloatStateOf(m.speed) }
                Text(((value-1)*100).roundToInt().toString()+"%",Modifier.background(Color.Black.copy(.6f),CircleShape)
                    .clickable { m.set("playbackRate",1f) }.padding(4.dp),color=accent,fontSize=11.sp)
                Rail(value-.5f,Modifier.weight(1f)) { value=(it*100).roundToInt()/100f+.5f }
                LaunchedEffect(value) { delay(100); if(value!=m.speed) m.set("playbackRate",value) }
            }
        }
        Box(Modifier.fillMaxWidth().height(40.dp).background(bg.copy(.88f)).clickable {m.sheet="track"},Alignment.Center) {
            Text(s.title,Modifier.padding(horizontal=10.dp),maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
        }
    }
}

@Composable internal fun Record(playing:Boolean,speed:Float,mod:Modifier) {
    val tint=accent
    val lifecycle=LocalLifecycleOwner.current
    var angle by remember { mutableFloatStateOf(0f) }
    val arm=animateFloatAsState(if(playing) 0f else -28f,tween(1400),label="needle")
    LaunchedEffect(playing,speed,lifecycle) {
        if(playing) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var time=android.os.SystemClock.elapsedRealtime()
            while(isActive) {
                delay(34)
                val now=android.os.SystemClock.elapsedRealtime()
                angle=(angle+(now-time)*.04f*speed)%360
                time=now
            }
        }
    }
    Box(mod) {
        Canvas(Modifier.fillMaxSize().graphicsLayer {rotationZ=angle}) {
            val r=size.minDimension*.42f
            drawCircle(Color(0xFF0A2025),r)
            for(i in 4..10) drawCircle(tint.copy(if(i==10) .54f else .24f),r*i/10,style=Stroke(r*.016f))
            drawCircle(tint,r*.32f);drawCircle(Color(0xFF135654),r*.16f);drawCircle(tint,r*.054f)
            for(a in listOf(202f,22f)) drawArc(tint.copy(.65f),a,42f,false,center-Offset(r*.84f,r*.84f),Size(r*1.68f,r*1.68f),style=Stroke(r*.04f,cap=StrokeCap.Round))
        }
        Canvas(Modifier.fillMaxSize()) {
            val r=size.minDimension*.42f
            val pivot=center+Offset(r*.94f,r*.84f)
            drawCircle(Color(0xFF172E32),r*.15f,pivot);drawCircle(tint,r*.1f,pivot)
            rotate(arm.value,pivot) {
                val end=center+Offset(r*.4f,r*.5f)
                val path=Path().apply { moveTo(pivot.x,pivot.y);quadraticTo(pivot.x-r*.36f,pivot.y+r*.2f,end.x,end.y) }
                drawPath(path,tint,style=Stroke(r*.045f,cap=StrokeCap.Round));drawCircle(tint,r*.073f,end)
            }
        }
    }
}

private val artCache=android.util.LruCache<String,ImageBitmap>(6)
@Composable internal fun cover(m:PlayerModel,s:Song):State<ImageBitmap?> {
    val enabled=!m.options.optBoolean("noCovers")
    val online=m.options.optBoolean("onlineCovers")
    val key=remember(s.id,s.title){ JSONArray(listOf(s.id,s.title)).toString() }
    return produceState<ImageBitmap?>(if(enabled) artCache.get(key) else null,key,enabled,online) {
        value=if(enabled) artCache.get(key) else null
        if(!enabled || value!=null) return@produceState
        val args=json("key" to key,"path" to s.path,"contentUri" to s.uri)
        try {
            var file=call(args,m.host.covers::loadCover).text("path")
            if(file.isBlank() && online) {
                delay(480)
                val url=m.catalog.image(s.title)
                if(url.isNotBlank()) file=call(args.put("url",url),m.host.covers::loadCover).text("path")
            }
            if(file.isNotBlank()) value=withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(file)?.asImageBitmap()?.also { artCache.put(key,it) }
            }
        } catch (_:Exception) {}
    }
}

@Composable private fun Transport(m:PlayerModel) {
    Column(Modifier.fillMaxWidth().panel(MaterialTheme.colorScheme.surface,glassMode.current).padding(horizontal=10.dp,vertical=7.dp)) {
        Timeline(m)
        Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically) {
            val repeat=m.options.optBoolean("repeat")
            val shuffle=m.options.optBoolean("shuffle")
            IconButton({m.set("repeat",!repeat)}){ Icon(Icons.Default.Refresh,"Повтор",tint=if(repeat) accent else Color.White) }
            IconButton({m.play(m.index-1)}) { Icon(Icons.Default.KeyboardArrowLeft,"Назад",Modifier.size(32.dp)) }
            Box(Modifier.size(62.dp).clip(CircleShape).background(accent).clickable{m.toggle()},Alignment.Center) {
                if(m.playing) Text("Ⅱ",color=Color(0xFF112323),fontWeight=FontWeight.Black,fontSize=28.sp)
                else Icon(Icons.Default.PlayArrow,"Играть",Modifier.size(38.dp),tint=Color(0xFF112323))
            }
            IconButton({m.play(m.index+1)}) { Icon(Icons.Default.KeyboardArrowRight,"Далее",Modifier.size(32.dp)) }
            IconButton({m.set("shuffle",!shuffle)}) { Text("⤨",fontSize=26.sp,color=if(shuffle) accent else Color.White) }
        }
    }
}

@Composable private fun Timeline(m:PlayerModel) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val fraction=drag ?: (m.position.toFloat()/m.duration.coerceAtLeast(1)).coerceIn(0f,1f)
    fun time(ms:Long):String { val s=(ms/1000/m.speed).toInt();return (s/60).toString()+":"+(s%60).toString().padStart(2,'0') }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(time((fraction*m.duration).toLong()),fontSize=12.sp)
        Slider(fraction,{drag=it},Modifier.weight(1f).height(36.dp),onValueChangeFinished={
            m.position=(fraction*m.duration).toLong()
            if(MediaPlaybackService.isUsingNativePlayer) m.command(MediaPlaybackService.ACTION_SEEK_NATIVE,m.position)
            drag=null
        })
        Text(time(m.duration),fontSize=12.sp)
    }
}

@Composable private fun Shelf(m:PlayerModel) {
    Column(Modifier.fillMaxWidth().panel(MaterialTheme.colorScheme.surface,glassMode.current).padding(9.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).height(34.dp).clip(CircleShape).background(Color.White.copy(.09f)).clickable {
                if(m.adding) m.adding=false else m.sheet="add"
            },Alignment.Center) { Text(if(m.adding) "Выберите плейлист" else "Создать плейлист",fontWeight=FontWeight.SemiBold,fontSize=14.sp) }
            IconButton({if(m.song!=null) m.adding=!m.adding else m.sheet="add"},Modifier.size(34.dp).background(Color.White.copy(.13f),CircleShape)) {
                Icon(if(m.adding) Icons.Default.Close else Icons.Default.Add,"Добавить")
            }
        }
        LazyRow(Modifier.padding(top=7.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            items(m.lib.mixes,key={it.id}) { mix ->
                val keys=remember(mix.keys) { if(mix.keys.size>128) mix.keys.toHashSet() else mix.keys }
                val contains=m.song?.key in keys
                Column(Modifier.width(82.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(.16f)).border(1.dp,if(mix.id==m.lib.selected) accent else Color.White.copy(.1f),RoundedCornerShape(16.dp))
                    .clickable {
                        if(m.adding) m.song?.let {m.include(mix,it)}
                        else {m.mixId=mix.id;m.sheet="mix"}
                    }.padding(5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.size(40.dp).background(accent.copy(.12f),RoundedCornerShape(12.dp)),Alignment.Center) {
                        val art by produceState<ImageBitmap?>(null,mix.art) {
                            value=withContext(Dispatchers.Default) { mixThumbnail(mix.art) }
                        }
                        if(art!=null) Image(art!!,null,Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),contentScale=ContentScale.Crop)
                        else if(mix.id==LIKES) Icon(Icons.Default.Favorite,"Избранное",tint=accent)
                        else Record(false,1f,Modifier.fillMaxSize())
                        if(contains) Icon(Icons.Default.Check,"В плейлисте",Modifier.align(Alignment.TopEnd).size(16.dp).background(accent,CircleShape),tint=Color.Black)
                    }
                    Text(mix.name,maxLines=1,fontSize=12.sp,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
