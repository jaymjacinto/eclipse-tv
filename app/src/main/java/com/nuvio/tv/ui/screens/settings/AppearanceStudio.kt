package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.*
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.collection.*
import com.nuvio.tv.ui.screens.home.EclipseCustomize
import com.nuvio.tv.ui.screens.home.Look
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.ui.rememberArtworkAttempt

import com.nuvio.tv.ui.screens.home.ArtStyle
import com.nuvio.tv.ui.screens.home.CinemaSettings
import com.nuvio.tv.ui.screens.home.HomeSizes
import com.nuvio.tv.ui.screens.home.FILMS
import com.nuvio.tv.ui.screens.home.SHOWS
import com.nuvio.tv.ui.screens.home.resolveSize
import com.nuvio.tv.ui.screens.home.rememberHomeSizes
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.saveable.rememberSaveable

private val sections=listOf("Home Screen","Collections","Navigation Bar","Theme")
private val scales=listOf("Small","Medium","Large")
private val soft=Color(0xffb8cbdc)

@Composable
internal fun AppearanceStudio(entry: Modifier, further:()->Unit) {
    val style=LocalStyle.current
    val prefs=style.prefs
    val homeSizes = rememberHomeSizes()
    val art = homeSizes.art
    val bar=navigationLook()
    val background=sceneValue(false)
    val tint=sceneValue(false,true)
    val size=prefs.getInt("collection_scale",1).coerceIn(0,2)
    val banner=prefs.getInt("collection_banner",size).coerceIn(0,2)
    val vm:CollectionManagementViewModel=hiltViewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val groups=remember(state.collections) {
        state.collections.associateBy{it.id}.values.filter{it.folders.isNotEmpty()}
    }
    val ids=groups.map{it.id}
    val layout=collectionLayout(ids)
    val mode=layout.mode
    var chosen by remember(style){mutableStateOf<String?>(null)}
    val row=rowIndex(ids,chosen)
    val group=groups.getOrNull(row)
    val rowLayout=layout.displayRow(group?.id.orEmpty(),size)
    val alphabetical=Look.read("sort")==1
    val covers=remember(group,alphabetical){
        val items=group?.folders.orEmpty()
        if(alphabetical) items.sortedBy{it.title.trim().lowercase()} else items
    }
    var cinema by remember(style) { mutableStateOf(false) }
    val cinemaLink = remember { FocusRequester() }
    var restoreLink by remember(style) { mutableStateOf(false) }
    var custom by remember{mutableStateOf(false)}
    var more by remember{mutableStateOf(false)}
    var section by rememberSaveable(style.id){mutableIntStateOf(0)}
    val tabs=remember { List(sections.size){ FocusRequester() } }
    val first=remember { FocusRequester() }
    fun rotate(k:String,default:Int,count:Int,dir:Int) {
        prefs.edit().putInt(k,(prefs.getInt(k,default)+count+dir)%count).apply()
    }
    Column(Modifier.fillMaxSize().background(Color(0x990F0F12),RoundedCornerShape(20.dp)).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Appearance",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("Settings   /   "+sections[section],color=soft,fontSize=14.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)){
            sections.forEachIndexed { i,title ->
                var focus by remember { mutableStateOf(false) }
                val active=i==section
                val shape=RoundedCornerShape(12.dp)
                Row(Modifier.weight(1f).height(44.dp).focusRequester(tabs[i])
                    .then(if(active) entry else Modifier)
                    .onFocusChanged {focus=it.isFocused; if(focus) section=i}
                    .onPreviewKeyEvent { e ->
                        if(e.key==Key.DirectionDown) {
                            if(e.type==KeyEventType.KeyDown) first.trySettingsFocus()
                            true
                        } else false
                    }
                    .clip(shape).background(if(focus) settingsFocusFillColor() else if(active) androidx.compose.ui.graphics.lerp(settingsCharcoal,Lagoon,.12f) else settingsCharcoal).border(1.5.dp,if(focus) Lagoon else Color.Transparent,shape)
                    .clickable { if(active) first.trySettingsFocus() else section=i },
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                    val fg=if(focus) Color.White else if(active) Lagoon else soft
                    Icon(listOf(Icons.Outlined.Home,Icons.Outlined.ViewCarousel,Icons.Outlined.Menu,Icons.Outlined.Palette)[i],
                        null,Modifier.size(18.dp),tint=fg)
                    Spacer(Modifier.width(8.dp))
                    Text(title,color=fg,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=1)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(20.dp)) {
            val start=Modifier.focusRequester(first).onPreviewKeyEvent { e->
                if(e.key==Key.DirectionUp){
                    if(e.type==KeyEventType.KeyDown) tabs[section].trySettingsFocus()
                    true
                } else false
            }
            key(section) {
                Column(Modifier.weight(.44f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
                    when(section) {
                        0 -> {
                            Picker("Artwork Style",art.mode.label,start){ rotate("art_style",art.mode.ordinal,ArtStyle.entries.size,it) }
                            Picker("Banner Size",art.size(true)?.label ?: "Row settings"){ rotate("art_banner",art.banner,6,it) }
                            Picker("Poster Size",art.size(false)?.label ?: "Row settings"){ rotate("art_poster",art.poster,6,it) }
                            StudioButton("Cinematic Home", Modifier.fillMaxWidth().focusRequester(cinemaLink)) { cinema = true }
                            Hint(when(art.mode) {
                                ArtStyle.ROWS -> "Use existing row settings. Choose a style to apply it to all movie and series catalogs."
                                ArtStyle.MIXED -> "Movies use banners. Series use posters."
                                ArtStyle.REVERSE -> "Movies use posters. Series use banners."
                                ArtStyle.POSTERS -> "Movies and series use portrait artwork."
                                ArtStyle.BANNERS -> "Movies and series use wide artwork."
                            })
                        }
                        1 -> {
                            val perRow=mode==CardFormat.CUSTOM
                            Picker("Collection Banner Size",if(perRow) "Per row" else scales[banner],start){
                                if(perRow) custom=true else rotate("collection_banner",size,3,it)
                            }
                            Picker("Card format",mode.label) { step->
                                val current=CardFormat.entries.indexOfFirst{it.name==prefs.getString("layout",null)}.coerceAtLeast(0)
                                prefs.edit().putString("layout",CardFormat.entries[(current+step+4)%4].name).apply()
                            }
                            Picker("Poster size",if(perRow) "Per row" else scales[size]){
                                if(perRow) custom=true else prefs.edit().putInt("collection_banner",banner)
                                    .putInt("collection_scale",(size+it+3)%3).apply()
                            }
                            if(ids.size>1) Picker("Preview row","${row+1} / ${ids.size}"){
                                chosen=ids[(rowIndex(ids,chosen)+it+ids.size)%ids.size]
                            }
                            StudioButton("Edit rows",Modifier.fillMaxWidth()){custom=true}
                        }
                        2 -> {
                            Picker("Navigation Bar Style", bar.style.label, start) {
                                rotate("nav_style", NavStyle.default.ordinal, NavStyle.entries.size, it)
                            }
                            if(bar.style.adjustable) {
                                Picker("Background Opacity","${bar.opacity}%"){ dir->
                                    val current=prefs.getInt("nav_opacity",86)
                                    val next=if(dir>0) (current/5+1)*5 else ((current+4)/5-1)*5
                                    prefs.edit().putInt("nav_opacity",next.coerceIn(0,100)).apply()
                                }
                                Box(Modifier.fillMaxWidth().padding(horizontal=6.dp).height(4.dp).background(soft.copy(.18f),CircleShape)){
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(bar.opacity/100f).background(Lagoon,CircleShape))
                                }
                            }
                            Hint(when(bar.style){
                                NavStyle.TRANSPARENT -> "Only the selected tab is highlighted. The backdrop stays visible behind the labels."
                                NavStyle.GLASS -> "A translucent surface tinted with your accent color."
                                NavStyle.SOLID -> "An opaque surface for consistent contrast."
                                NavStyle.ADAPTIVE -> "Bright artwork makes the bar darker. Opacity sets the maximum."
                            })
                        }
                        else -> {
                            Picker("Accent Color",accentNames[accents.indexOf(Lagoon).coerceAtLeast(0)],start,Lagoon){
                                rotate("accent",0,accents.size,it)
                            }
                            Picker("Background Selection",sceneName(background)){
                                val index=sceneOrder.indexOf(prefs.getInt("gradient_collections",5))
                                prefs.edit().putInt("gradient_collections",sceneOrder[(index+it+sceneOrder.size)%sceneOrder.size]).apply()
                            }
                            Picker("Background tint",tintNames[tint]){
                                rotate("gradient_collections_tint",0,tintNames.size,it)
                            }
                            Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                StudioButton("Themes",Modifier.weight(1f),further)
                                StudioButton("More options",Modifier.weight(1f)){more=true}
                            }
                        }
                    }
                }
                Column(Modifier.weight(.56f)) {
                    val frame=RoundedCornerShape(15.dp)
                    Box(Modifier.fillMaxWidth().aspectRatio(if(section==3) 2.25f else 16f/9).clip(frame).border(1.dp,Color.White.copy(.2f),frame)) {
                        EclipseScene(background)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            0f to Color(0x710C0C0F),.34f to Color(0x330C0C0F),1f to Color(0xde141416))))
                        when(section){
                            0 -> ArtPreview(homeSizes)
                            2 -> BarPreview(bar)
                            1 -> {
                                Column(Modifier.padding(16.dp)){
                                    Text(group?.let{rowHeading(it.title,row)} ?: "Sample cards",color=Color.White,
                                        fontSize=19.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    Text(rowLayout.format.label,color=soft,fontSize=14.sp)
                                }
                                val wideSize=if(mode==CardFormat.CUSTOM) rowLayout.size else CardSize.entries[banner]
                                Row(Modifier.align(Alignment.Center).offset(y=16.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
                                    verticalAlignment=Alignment.CenterVertically){
                                    repeat(if(covers.isEmpty()) 3 else minOf(3,covers.size)){ i->
                                        val folder=covers.getOrNull(i)
                                        key(group?.id,folder?.id,i){
                                            StudioCover(folder,group?.backdropImageUrl,rowLayout,i,wideSize,group?.title)
                                        }
                                    }
                                }
                            }
                            else ->Text(sceneName(background)+"   ·   "+tintNames[tint],Modifier.align(Alignment.BottomStart).padding(14.dp),
                                color=Color.White,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                        }
                    }
                    if(section==3) {
                        Spacer(Modifier.height(7.dp))
                        listOf(sceneOrder.take(4),sceneOrder.drop(4)).forEach { choices ->
                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                choices.forEach { n->StudioSwatch(n,background,Modifier.weight(1f).height(if(n>=5) 48.dp else 33.dp)){
                                    prefs.edit().putInt("gradient_collections",n).apply()
                                }}
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    } else Hint("Use left and right to change a setting.")
                }
            }
        }
    }
    if (cinema) CinemaSettings { cinema = false; restoreLink = true }
    LaunchedEffect(restoreLink, cinema, section) {
        if (restoreLink && !cinema) {
            withFrameNanos { }
            if (section == 0) cinemaLink.trySettingsFocus()
            restoreLink = false
        }
    }
    if(custom) CollectionLayoutDialog { custom=false }
    if(more) EclipseCustomize { more=false }
}

@Composable
private fun Hint(text:String)=Text(text,Modifier.padding(6.dp),fontSize=14.sp,lineHeight=20.sp,color=soft)

@Composable
private fun Picker(name:String,value:String,modifier:Modifier=Modifier,chip:Color?=null,change:(Int)->Unit) {
    var focus by remember {mutableStateOf(false)}
    val fg=Color.White
    Row(modifier.fillMaxWidth().height(51.dp).onFocusChanged{focus=it.isFocused}.onPreviewKeyEvent {
        when(it.key){
            Key.DirectionLeft,Key.DirectionRight -> {
                if(it.type==KeyEventType.KeyDown) change(if(it.key==Key.DirectionLeft) -1 else 1)
                true
            }
            else -> false
        }
    }.clip(RoundedCornerShape(12.dp)).background(if(focus) settingsFocusFillColor() else settingsCharcoal).border(1.5.dp,if(focus) Lagoon else Color.Transparent,RoundedCornerShape(12.dp))
        .clickable { change(1) }.padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
        Text(name,Modifier.weight(1f),color=fg,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        if(chip!=null) { Box(Modifier.size(15.dp).background(chip,CircleShape).border(1.dp,fg.copy(.5f),CircleShape))
            Spacer(Modifier.width(6.dp)) }
        Text(value,color=fg,fontSize=14.sp,maxLines=1)
        Icon(Icons.Outlined.ChevronRight,null,Modifier.size(17.dp),tint=fg)
    }
}

@Composable
private fun BarPreview(bar:BarLook) {
    Column(Modifier.padding(14.dp)){
        Row(Modifier.fillMaxWidth().barSurface(bar,.68f,Lagoon).padding(horizontal=8.dp,vertical=9.dp),
            horizontalArrangement=Arrangement.SpaceEvenly) {
            listOf("Home","Collections","Discover","Search","Library","Settings","Profiles").forEachIndexed { i,n->
                Text(n,color=if(i==0) Lagoon else Color.White,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ArtPreview(sizes: HomeSizes){
    val art = sizes.art
    val images=listOf(R.drawable.b3_corona,R.drawable.b3_pines,R.drawable.b3_aurora,R.drawable.b3_orb)
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
        listOf("Movies","Series").forEachIndexed{ index,title ->
            val wide=art.mode.landscape(if(index==0)"movie" else "series",index==0)
            val group = if (index == 0) FILMS else SHOWS
            val zoom = art.resolveSize(group, group, wide, sizes.rows).factor
            Column(Modifier.weight(1f)){
                Text(title,color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    repeat(if(wide) 4 else 8){ n ->
                        val height=(if(wide) 39.dp else 55.dp)*zoom
                        Box(Modifier.size(height*(if(wide)16f/9 else 2f/3),height).clip(RoundedCornerShape(6.dp))){
                            Wallpaper(images[(n+index*2)%4])
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioButton(name: String, modifier: Modifier, click: ()->Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape=RoundedCornerShape(12.dp)
    Box(modifier.height(46.dp).onFocusChanged { focused=it.isFocused }.clip(shape)
        .background(if(focused) settingsFocusFillColor() else settingsCharcoal).border(1.5.dp,if(focused) Lagoon else Color.Transparent,shape)
        .border(1.dp,Color.White.copy(.16f),shape).clickable(onClick=click),contentAlignment=Alignment.Center) {
        Text(name,fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=Color.White,
            maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
private fun StudioCover(folder:CollectionFolder?,groupArt:String?,row:RowLayout,i:Int,bannerSize:CardSize,group:String?) {
    val art=remember(folder,groupArt) { CollectionArt(folder?.coverImageUrl,folder?.heroBackdropUrl,groupArt,folder?.titleLogoUrl) }
    val service=remember(folder,group){folder?.let{serviceMark(group,it.title,it.titleLogoUrl)}}
    val options=if(row.format==CardFormat.BANNER && art.logo!=null) art.ambient else art.cards
    var attempt by rememberArtworkAttempt(options,folder?.id)
    val url=options.getOrNull(attempt)
    val fallback=folder?.tileShape?.aspectRatio() ?: if(i==1) 2f/3 else 16f/9
    var ratio by remember(url,fallback) { mutableFloatStateOf(fallback) }
    val aspect=when(row.format){
        CardFormat.BANNER -> 16f/9
        CardFormat.AUTO -> if(service!=null || ratio>1.3f)16f/9 else ratio
        else -> 2f/3
    }
    val height=if(aspect>1.3f) 77.dp*bannerSize.scale*bannerSize.bannerRatio else 103.dp*row.size.scale
    val width=(height*aspect).coerceAtMost(144.dp)
    val shape=RoundedCornerShape(9.dp)
    Box(Modifier.size(width,width/aspect).clip(shape).background(Color(0xFF1B1B1E))
        .border(if(i==0) 2.dp else 1.dp,if(i==0) Lagoon else Color.White.copy(.65f),shape),contentAlignment=Alignment.Center){
        if(service!=null) ServicePlate(service,folder?.title.orEmpty()) else if(folder==null) {
            Wallpaper(listOf(R.drawable.b3_corona,R.drawable.b3_pines,R.drawable.b3_aurora,R.drawable.b3_orb)[i])
        } else {
            val logo=art.logo?.takeUnless {it==url}
            var logoLoaded by remember(logo){ mutableStateOf(false) }
            if(url!=null) key(url){
                Art(url,290,290,Modifier.fillMaxSize(),ContentScale.Fit,dimensions={ w,h -> ratio=artworkRatio(w,h,fallback) },
                    failed={ if(options.getOrNull(attempt)==url) attempt++ })
            }
            if(url==null || url!=art.cover || logo!=null) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(.35f)))
                if(logo!=null) key(logo) { Art(logo,210,100,Modifier.fillMaxWidth(.86f).fillMaxHeight(.6f),
                    ContentScale.Fit,ready={logoLoaded=true}) }
                if(!logoLoaded) Text(folder.title,Modifier.padding(6.dp),fontSize=12.sp,lineHeight=14.sp,
                    fontWeight=FontWeight.Bold,color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StudioSwatch(id: Int, selected: Int, modifier: Modifier, choose: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape=RoundedCornerShape(9.dp)
    val stroke=if(focused) Lagoon else if(id==selected) Color.White else Color.White.copy(.28f)
    Box(modifier.onFocusChanged { focused=it.isFocused }.clip(shape)
        .border(if(focused) 3.dp else if(id==selected) 2.dp else 1.dp,stroke,shape)
        .clickable(onClick=choose),contentAlignment=Alignment.Center) {
        EclipseScene(id)
        if(id>=5) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color(0xDC0C0C0F)))))
        if(focused) Box(Modifier.fillMaxSize().background(Lagoon.copy(.22f)))
        if(id==selected && id>=5) Icon(Icons.Outlined.Check,"Selected",Modifier.align(Alignment.TopEnd)
            .padding(5.dp).size(17.dp).background(Color.Black.copy(.65f),CircleShape),tint=Color.White)
        Text(sceneName(id),Modifier.align(if(id>=5) Alignment.BottomCenter else Alignment.Center)
            .padding(bottom=if(id>=5) 5.dp else 0.dp),color=Color.White,fontSize=13.sp,
            fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
