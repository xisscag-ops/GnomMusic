package com.musicgnom.app

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.ByteArrayInputStream

private const val origin = "https://taiga.invalid/"
private val green = Color(0xff18392e)
private val amber = Color(0xffffd477)
private val paper = Color(0xfffff1cc)

private class LocalPanel : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val path = request.url.toString().removePrefix(origin)
        val type = when(path) {
            "index.html" -> "text/html"
            "controls.js","transport.js","player.js" -> "application/javascript"
            "deck.png","Taiga.png" -> "image/png"
            else -> return WebResourceResponse("text/plain","utf-8",ByteArrayInputStream(byteArrayOf()))
        }
        return WebResourceResponse(type, null, view.context.assets.open(path))
    }
}

private class PanelInput(private val callback: (String,Float)->Unit) {
    @JavascriptInterface fun send(key:String,value:Float) {
        if(value.isFinite()) callback(key,value)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TaigaPlayer(m:PlayerModel) {
    var drawer by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = remember(m) {
        WebView(m.host).apply {
            setBackgroundColor(0xff18392e.toInt())
            settings.apply {
                allowFileAccess=false
                allowContentAccess=false
                blockNetworkLoads=true
                javaScriptEnabled=true
            }
            webViewClient=LocalPanel()
            addJavascriptInterface(PanelInput { key,v ->
                scope.launch {
                    val song=m.song
                    when(key) {
                        "ready" -> loaded=true
                        "lists" -> drawer=true
                        "settings","search","eq" -> m.sheet=key
                        "track" -> m.sheet=if(song==null) "add" else "track"
                        "toggle" -> m.toggle()
                        "next","prev" -> if(song==null) m.sheet="add" else m.play(m.index+if(key=="next") 1 else -1)
                        "shuffle" -> m.toggleShuffle()
                        "repeat" -> m.set("repeat",!m.options.optBoolean("repeat"))
                        "like" -> if(song!=null) m.lib.mixes.find { it.id==LIKES }?.let { m.include(it,song) }
                        "volume" -> m.musicVolume.state.adjust(v.coerceIn(0f,1f))
                        "rate","saveRate" -> m.setLiveSpeed(v,key=="saveRate")
                        "seek" -> if(m.duration>0) {
                            m.position=(m.duration*v.coerceIn(0f,1f)).toLong()
                            m.command(MediaPlaybackService.ACTION_SEEK_NATIVE,m.position)
                        }
                    }
                }
            },"Taiga")
            loadUrl(origin+"index.html")
        }
    }
    DisposableEffect(view) {
        onDispose { view.removeJavascriptInterface("Taiga");view.destroy() }
    }
    Box(Modifier.fillMaxSize().background(green).safeDrawingPadding(),contentAlignment=Alignment.Center) {
        AndroidView(factory={view},modifier=Modifier.widthIn(max=530.dp).fillMaxSize())
        if(!loaded) {
            CircularProgressIndicator(color=amber)
            TextButton(onClick={m.set("taigaPanel",false)},modifier=Modifier.align(Alignment.BottomCenter)){
                Text("Открыть обычный плеер",color=paper)
            }
        }
    }
    val liked=remember(m.lib.mixes){m.lib.mixes.find{it.id==LIKES}?.keys?.toHashSet().orEmpty()}
    LaunchedEffect(view,loaded,liked) {
        if(!loaded)return@LaunchedEffect
        m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            view.onResume()
            var previous=""
            try {
                while(true) {
                    val s=m.song
                    val name=s?.title.orEmpty().split(" - ",limit=2)
                    SpectrumAudioProcessor.observing=m.playing && !drawer && m.sheet.isEmpty()
                    if (drawer || m.sheet.isNotEmpty()) { delay(100); continue }
                    val data=json("id" to s?.id.orEmpty(),
                        "title" to if(s==null)"Добавить музыку" else name.last(),
                        "artist" to if(s==null)"Нажмите на кассету" else if(name.size>1)name.first() else "Тайга",
                        "name" to (m.selected?.name?:"Все треки"),
                        "speed" to m.liveSpeed, "volume" to (100*m.musicVolume.state.fraction).toInt(),
                        "run" to m.playing,"liked" to (s?.key in liked),
                        "seconds" to m.position/1000.0, "duration" to (if(m.duration>0)m.duration/1000.0 else s?.seconds?:0.0),
                        "repeat" to m.options.optBoolean("repeat"),"shuffle" to m.options.optBoolean("shuffle"),
                        "levels" to if(m.playing) JSONArray(SpectrumAudioProcessor.levels) else JSONArray()
                    ).toString()
                    if(data!=previous){view.evaluateJavascript("window.updatePlayer($data)",null);previous=data}
                    delay(if(m.playing) 50 else 80)
                }
            } finally { SpectrumAudioProcessor.observing=false;view.onPause() }
        }
    }
    if(drawer) TaigaDrawer(m){drawer=false}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaigaDrawer(m:PlayerModel,close:()->Unit){
    val panel=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    val scope=rememberCoroutineScope()
    var browse by remember{mutableStateOf<String?>(null)}
    val mix=m.shelfMixes.find{it.id==browse}
    val songs=playlistRows(m, mix)
    fun finish(action:()->Unit){scope.launch{panel.hide();close();action()}}
    ModalBottomSheet(onDismissRequest=close,sheetState=panel,containerColor=green,contentColor=paper,
        dragHandle={BottomSheetDefaults.DragHandle(color=amber)}) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.72f).padding(horizontal=16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                if(browse!=null)TextButton(onClick={browse=null}){Text("←",color=amber)}
                Text(if(browse==null)"Плейлисты" else mix?.name?:"Все треки",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                if (mix != null && mix.id != FREQUENT) {
                    TextButton(onClick={m.pickForPlaylist(mix.id)}){Text("+ С телефона",color=amber)}
                } else TextButton(onClick={finish{m.sheet="add"}}){Text("+ Добавить",color=amber)}
            }
            if(browse==null){
                LazyColumn {
                    item{TaigaRow("Все треки",m.lib.songs.size.toString(),m.lib.selected.isEmpty()){browse=""}}
                    items(m.shelfMixes,key={it.id}) { row ->
                        TaigaRow(row.name,row.keys.size.toString(),m.lib.selected==row.id){browse=row.id}
                    }
                }
            }else{
                if(mix!=null)TextButton(onClick={finish{m.openMixSettings(mix.id)}}){Text("Настроить плейлист",color=amber)}
                if(songs.isEmpty())Text("Здесь пока нет треков",Modifier.padding(16.dp))
                LazyColumn {
                    items(songs){song->
                        val seconds=song.seconds.toInt()
                        TaigaRow(song.title,"%d:%02d".format(seconds/60,seconds%60),m.song?.id==song.id){
                            finish{m.select(mix?.id.orEmpty(),song)}
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaigaRow(title:String,detail:String,active:Boolean,click:()->Unit){
    Row(Modifier.fillMaxWidth().padding(vertical=2.dp)
        .background(if(active)Color(0xff3d5137) else Color(0xff244638),MaterialTheme.shapes.medium)
        .clickable(onClick=click).heightIn(min=68.dp).padding(14.dp),verticalAlignment=Alignment.CenterVertically){
        Text(if(active)"▶" else "♫",color=amber)
        Text(title,Modifier.weight(1f).padding(horizontal=14.dp),fontWeight=FontWeight.Bold,
            maxLines=2,overflow=TextOverflow.Ellipsis,color=if(active)amber else paper)
        Text(detail,color=paper)
    }
}
