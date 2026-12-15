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

import java.util.UUID
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable internal fun UpdateRow(m:PlayerModel) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface,RoundedCornerShape(18.dp)).padding(9.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(m.updateText,Modifier.weight(1f),fontSize=13.sp)
        Button({m.install()},contentPadding=PaddingValues(10.dp)) { Text(when {
            m.updateBusy -> "Отмена"
            m.update.optBoolean("ready") -> "Установить"
            else -> "Скачать"
        }) }
        IconButton({ m.prefs.edit().putLong("later"+m.update.text("version"),System.currentTimeMillis()+86400000).apply();m.updateVisible=false }) {
            Icon(Icons.Default.Close,"Позже")
        }
    }
}

@Composable private fun Option(name:String, action:()->Unit) {
    Surface(action,Modifier.fillMaxWidth(),shape=RoundedCornerShape(15.dp),color=Color.White.copy(.07f)) {
        Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(name,Modifier.weight(1f),color=Color.White,fontSize=15.sp)
            Icon(Icons.Default.KeyboardArrowRight,null,tint=accent)
        }
    }
}

@Composable private fun Toggle(name:String,checked:Boolean, action:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().clickable {action(!checked)}.padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(name,Modifier.weight(1f),fontSize=15.sp)
        Switch(checked,action)
    }
}
@Composable private fun Header(name:String) {
    Text(name,color=accent,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=10.dp))
}

@Composable internal fun Sheets(m:PlayerModel) {
    val page=m.sheet
    val title=when(page) {
        "settings"->"Настройки"
        "eq"->"Эквалайзер"
        "mix"->m.currentMix?.name.orEmpty()
        "add"->"Медиатека"
        "search"->"Поиск треков"
        "net"->"Музыка из сети"
        "track"->"Текущий трек"
        "import"->"Импорт плейлиста"
        else->"GnomMusic"
    }
    Dialog({m.sheet=""},DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxWidth().padding(12.dp).heightIn(max=760.dp).imePadding(),shape=RoundedCornerShape(26.dp)) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f),fontSize=22.sp,fontWeight=FontWeight.Bold,maxLines=2)
                    IconButton({m.sheet=""}){Icon(Icons.Default.Close,"Закрыть")}
                }
                if(m.progress.isNotBlank()) Text(m.progress,color=accent)
                key(page) {
                    if(page=="search" || page=="mix") Songs(m,page=="mix")
                    else Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                        when(page) {
                            "settings" -> Settings(m)
                            "eq" -> Equalizer(m)
                            "net","import" -> Internet(m,page=="import")
                            "add" -> Add(m)
                            "track" -> TrackActions(m)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun ColumnScope.Songs(m:PlayerModel,mixMode:Boolean) {
    val mix=if(mixMode) m.currentMix else null
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    val tracks=m.lib.songs
    val all=remember(tracks,mix) {
        if (mix==null) tracks else {
            val byKey=tracks.associateBy { it.key }
            mix.keys.mapNotNull { byKey[it] }
        }
    }
    val visible by produceState(all,all,query) {
        value=if(query.isBlank()) all else withContext(Dispatchers.Default) {
            val ids=Engine.search(query).mapNotNullSafe(tracks)
            if(mix==null) ids else ids.filter { it.key in mix.keys }
        }
    }
    if(mix==null) {
        OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Название или исполнитель")},singleLine=true)
        Option("Поиск в интернете") {m.catalog.query=query;m.catalog.target="";m.sheet="net"}
        Option("Импорт плейлиста") {m.sheet="import"}
    } else {
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Button({m.select(mix.id,all.firstOrNull())},enabled=all.isNotEmpty()){Text("Играть")}
            TextButton({editing=!editing}){Text(if(editing) "Готово" else "Изменить")}
        }
        if(editing && mix.id !in listOf(LIKES,DOWNLOADS)) {
            var name by remember {mutableStateOf(mix.name)}
            var art by remember(mix.id) { mutableStateOf(mix.art) }
            OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),singleLine=true)
            ArtPicker(m,art) { art=it }
            Row {
                TextButton({m.editMix(mix.copy(name=name.trim(),art=art));editing=false},enabled=name.isNotBlank()){Text("Сохранить")}
                TextButton({m.editMix(mix,true);m.sheet=""}){Text("Удалить плейлист")}
            }
        }
        if(mix.online.isNotBlank()) {
            val missing=JSONArray(mix.online).rows().filter { it.text("trackId").isBlank() }
            if(missing.isNotEmpty()) {
                Option(if(m.catalog.busy) "Остановить" else "Скачать совпадения · "+missing.size) {
                    if(m.catalog.busy) m.catalog.cancel() else m.catalog.batch(mix)
                }
                if(m.catalog.info.isNotBlank()) Text(m.catalog.info)
                LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    items(missing) { row ->
                        OutlinedButton({ m.catalog.target=mix.id;m.catalog.pendingTitle=row.text("title")
                            m.catalog.query=row.text("title");m.sheet="net";m.catalog.search() }) {
                            Text("Найти · "+row.text("title"))
                        }
                    }
                }
            }
        }
    }
    Text("Треков · "+visible.size,color=accent)
    LazyColumn(Modifier.weight(1f,false)) {
        items(visible,key={it.id}) { song ->
            Row(Modifier.fillMaxWidth().clickable{m.select(mix?.id.orEmpty(),song)}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
                val bitmap by cover(m,song)
                if(bitmap!=null) Image(bitmap!!,null,Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)),contentScale=ContentScale.Crop)
                else Record(false,1f,Modifier.size(42.dp))
                Text(song.title,Modifier.weight(1f).padding(horizontal=9.dp),fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(editing && mix!=null) IconButton({m.include(mix,song)}){Icon(Icons.Default.Close,"Убрать")}
            }
        }
    }
}
private fun IntArray.mapNotNullSafe(rows:List<Song>) = mapNotNullIndex(rows)
private fun IntArray.mapNotNullIndex(rows:List<Song>) = map {rows.getOrNull(it)}.filterNotNull()

@Composable private fun ArtPicker(m:PlayerModel,art:String,change:(String)->Unit) {
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) m.job { change(withContext(Dispatchers.IO) { encodeArt(m.host.contentResolver,uri) }) }
    }
    Row {
        TextButton({picker.launch("image/*")}) { Text(if(art.isBlank()) "Выбрать обложку" else "Заменить обложку") }
        if(art.isNotBlank()) TextButton({change("")}) { Text("Убрать") }
    }
}

@Composable private fun Add(m:PlayerModel) {
    var name by remember {mutableStateOf("")}
    var include by remember {mutableStateOf(m.song!=null)}
    OutlinedTextField(name,{name=it.take(40)},Modifier.fillMaxWidth(),label={Text("Название плейлиста")},singleLine=true)
    var art by remember { mutableStateOf("") }
    ArtPicker(m,art) { art=it }
    if(m.song!=null) Toggle("Добавить текущий трек",include){include=it}
    Button({m.editMix(Mix(UUID.randomUUID().toString(),name.trim(),if(include) listOfNotNull(m.song?.key) else emptyList(),art));m.sheet=""},Modifier.fillMaxWidth(),enabled=name.isNotBlank()){Text("Создать плейлист")}
    Option("Выбрать аудиофайлы") {m.job{ val res=call(action=m.host.files::pickAudioFiles);m.importTracks(res);m.sheet="" }}
    Option("Найти все MP3") {m.job {m.scan();m.sheet=""}}
    Option("Импорт из интернета"){m.sheet="import"}
    if(m.song!=null) Option("Поделиться треком"){share(m)}
    if(m.selected!=null) Option("Показать все треки"){m.select("",m.song)}
}
private fun share(m:PlayerModel) {
    val s=m.song?:return
    m.job {call(json("path" to s.path,"contentUri" to s.uri,"title" to s.title,"target" to "share"),m.host.files::shareTrack)}
}

@Composable private fun TrackActions(m:PlayerModel) {
    val song=m.song?:return
    var name by remember(song){ mutableStateOf(song.title) }
    var confirm by remember { mutableStateOf(false) }
    OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),label={Text("Название")})
    Button({m.rename(song,name);m.sheet=""}){Text("Сохранить")}
    Option("Поделиться треком"){share(m)}
    Option("Добавить в плейлист"){m.sheet="";m.adding=true}
    Option(if(confirm) "Подтвердить удаление из медиатеки" else "Убрать из медиатеки") {
        if(confirm){m.remove(song);m.sheet=""} else confirm=true
    }
}

@Composable private fun Equalizer(m:PlayerModel) {
    val presets=mapOf("Сброс" to listOf(0,0,0,0,0),"Бас" to listOf(9,5,-1,-2,2),"Панк" to listOf(6,3,-3,5,7),"Вокал" to listOf(-4,1,7,5,1))
    LazyRow { items(presets.keys.toList()){name-> TextButton({m.set("eqBands",JSONArray(presets[name]))}){Text(name)}} }
    listOf("60 Гц","230 Гц","910 Гц","3,6 кГц","14 кГц").forEachIndexed { i,label ->
        val bands=m.bands
        var gain by remember(bands[i]) {mutableFloatStateOf(bands[i].toFloat())}
        Text(label+"  ·  "+gain.roundToInt()+" дБ")
        Slider(gain,{gain=it},valueRange=-12f..12f,onValueChangeFinished={
            bands[i]=gain.roundToInt();m.set("eqBands",JSONArray(bands.toList()))
        })
    }
}

@Composable private fun Settings(m:PlayerModel) {
    val options=m.options
    val cloud=m.cloud
    var exporting by remember {mutableStateOf(false)}
    Header("Оформление")
    Toggle("Жидкое стекло",options.text("appearance")!="plain"){m.set("appearance",if(it)"glass" else "plain")}
    Row(Modifier.fillMaxWidth(),Arrangement.SpaceEvenly) {
        listOf("green" to 0xFF73E9C9,"taupe" to 0xFFDABAA6,"sand" to 0xFFFFC384,"lavender" to 0xFFD1B1FF).forEach { (id,color) ->
            Box(Modifier.size(46.dp).clip(CircleShape).background(Color(color)).clickable{m.set("theme",id)},Alignment.Center) {
                if(options.text("theme").ifBlank{"green"}==id) Icon(Icons.Default.Check,id,tint=Color.Black)
            }
        }
    }
    Header("Плеер и лента")
    Toggle("Винил вместо обложек",options.optBoolean("noCovers")){m.set("noCovers",it)}
    Toggle("Обложки из интернета",options.optBoolean("onlineCovers")){m.set("onlineCovers",it)}
    Toggle("Автозапуск при прокрутке",options.optBoolean("autoPlayOnScroll",true)){m.set("autoPlayOnScroll",it)}
    Toggle("Смена трека кнопками громкости",options.optBoolean("volumeKeyControls",true)){m.set("volumeKeyControls",it)}
    Header("Медиатека")
    val auto=options.optBoolean("autoImportMp3")
    Toggle("Автодобавление MP3",auto){m.set("autoImportMp3",it)}
    Text((if(auto)"Активно" else "Выключено")+" · треков "+m.lib.songs.size,fontSize=13.sp)
    Option("Найти MP3"){m.job{m.scan()}}
    Option("Показать все треки"){m.select("",m.song)}
    Header("Личное облако · Nextcloud")
    if(cloud.busy) Option("Отменить"){cloud.run("cancel")}
    else if(cloud.user.isBlank()) {
        OutlinedTextField(cloud.server,{cloud.server=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Адрес сервера HTTPS")})
        Row { Button({cloud.run("connect")}){Text("Войти")};TextButton({cloud.run("signup")}){Text("Регистрация")} }
    } else {
        Text(cloud.user)
        Toggle("Автосохранение",cloud.enabled){cloud.run("auto")}
        Text(cloud.status,fontSize=13.sp)
        if(cloud.confirm.isNotBlank()) {
            Text(if(cloud.confirm=="backup")"Заменить копию в облаке?" else "Заменить медиатеку на телефоне?")
            Row { Button({cloud.run("yes")}){Text("Продолжить")};TextButton({cloud.confirm=""}){Text("Отмена")} }
        } else {
            Option("Сохранить"){cloud.run("backup")}
            Option("Восстановить"){cloud.run("restore")}
            TextButton({cloud.run("logout")}){Text("Выйти из аккаунта")}
        }
    }
    Header("Резервная копия")
    if(exporting) Option("Отменить сборку"){m.job {call(action=m.host.files::cancelExport)}}
    else {
        for(target in listOf("share","telegram")) Option(if(target=="share") "Поделиться" else "В Telegram"){
            m.job {
                exporting=true
                try {
                    val raw=withContext(Dispatchers.IO){m.lib.copy(options=m.options.toString()).export()}
                    call(json("json" to raw,"target" to target),m.host.files::exportBackup)
                } finally {exporting=false;m.progress=""}
            }
        }
        Option("Импортировать копию"){m.job {
            val res=call(action=m.host.files::importBackupFile)
            if(!res.optBoolean("cancelled")) m.restore(res.getString("json"))
            m.progress=""
        }}
    }
    Header("GnomMusic 2.0.0")
    if(m.update.text("version").isNotEmpty()) UpdateRow(m)
    else {Text(m.updateText);Option("Проверить обновления"){m.checkUpdate(true)}}
}

@Composable private fun Internet(m:PlayerModel,importing:Boolean) {
    val c=m.catalog
    val file=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) m.job { c.link=withContext(Dispatchers.IO) {
            m.host.contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                val chars=CharArray(500001);val size=reader.read(chars);require(size in 1..500000)
                String(chars,0,size)
            }
        } }
    }
    if(importing) {
        OutlinedTextField(c.link,{c.link=it},Modifier.fillMaxWidth(),label={Text("Ссылка или список песен")},maxLines=5)
        Text("Яндекс Музыка, Deezer, Spotify или по одной песне на строку.",fontSize=13.sp)
        TextButton({file.launch(arrayOf("*/*"))}){Text("TXT / M3U")}
        Button({if(c.busy)c.cancel() else c.importList()}){Text(if(c.busy)"Остановить" else "Импортировать")}
        Option("Поиск трека"){c.target="";m.sheet="net"}
    } else {
        OutlinedTextField(c.query,{c.query=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Исполнитель или трек")})
        Text("Полные записи с открытым скачиванием на Audius",fontSize=13.sp)
        Button({if(c.busy)c.cancel() else c.search()}){Text(if(c.busy)"Остановить" else "Найти")}
        Text(c.info)
        c.songs.forEach { track -> Option(track.title+" · "+track.format+" ↓"){c.save(track)} }
    }
}
