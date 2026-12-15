package online.mraprguild.videoplayer
import android.app.*
import android.content.*
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.*
import android.graphics.Color
import android.view.*
import android.widget.*
import android.media.audiofx.Equalizer
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
@UnstableApi
class MainActivity: ComponentActivity() {
 private lateinit var player: ExoPlayer
 private lateinit var view: PlayerView
 private lateinit var stats: TextView
 private lateinit var panel: LinearLayout
 private lateinit var root: LinearLayout
 private val handler=Handler(Looper.getMainLooper())
 private var current: Uri?=null
 private var subtitle: Uri?=null
 private var eq: Equalizer?=null
 private var full=false
 private var bandwidth=0L
 private lateinit var library:LinearLayout
 private lateinit var list:ListView
 private lateinit var libraryStatus:TextView
 private lateinit var dashboard:LinearLayout
 private lateinit var search:EditText
 private var entries:List<Entry> = emptyList()
 private var favoritesOnly=false
 private val favorites get()=prefs.getStringSet("favorites",emptySet())?.toSet()?:emptySet()
 private fun home(){if(full)cinema();player.pause();save();view.visibility=View.GONE;library.visibility=View.GONE;dashboard.visibility=View.VISIBLE;mediaTitle.text="YOUR PERSONAL CINEMA"}
 private fun renderEntries(){val q=search.text.toString().trim();val rows=entries.filter{it.name.contains(q,true)&&(!favoritesOnly||it.uri.toString() in favorites)};list.adapter=object:ArrayAdapter<Entry>(this,android.R.layout.simple_list_item_1,rows){override fun getView(position:Int,convertView:View?,parent:android.view.ViewGroup):View{val item=getItem(position)!!;val row=LinearLayout(this@MainActivity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(8),dp(8),dp(8),dp(8))};val icon=label(if(audioTab)"♫" else "▶",24f,accent).apply{gravity=Gravity.CENTER;background=surface(Color.rgb(35,39,53))};row.addView(icon,LinearLayout.LayoutParams(dp(66),dp(54)));val info=LinearLayout(this@MainActivity).apply{orientation=LinearLayout.VERTICAL};info.addView(label(item.name,15f));info.addView(label(PlaybackMath.time(item.duration)+"  •  "+String.format(java.util.Locale.US,"%.1f MB",item.size/1048576.0),12f,Color.LTGRAY));row.addView(info,LinearLayout.LayoutParams(0,-2,1f));row.addView(label(if(item.uri.toString() in favorites)"♥" else "♡",22f,accent));return row}};list.setOnItemClickListener{_,_,position,_->val item=rows[position];open(item.uri);mediaTitle.text=item.name};list.setOnItemLongClickListener{_,_,position,_->val item=rows[position];val next=favorites.toMutableSet();if(!next.add(item.uri.toString()))next.remove(item.uri.toString());prefs.edit().putStringSet("favorites",next).apply();renderEntries();true}}
 private var audioTab=false
 private var libraryGeneration=0
 private val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
 private data class Entry(val uri:Uri,val name:String,val duration:Long,val size:Long)
 private fun granted(p:String)=checkSelfPermission(p)==android.content.pm.PackageManager.PERMISSION_GRANTED
 private fun permissions():Array<String> = if(Build.VERSION.SDK_INT>=34) arrayOf("android.permission.READ_MEDIA_VIDEO","android.permission.READ_MEDIA_AUDIO","android.permission.READ_MEDIA_VISUAL_USER_SELECTED") else if(Build.VERSION.SDK_INT>=33) arrayOf("android.permission.READ_MEDIA_VIDEO","android.permission.READ_MEDIA_AUDIO") else arrayOf("android.permission.READ_EXTERNAL_STORAGE")
 private val permissionRequest=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){refreshLibrary()}
 private fun requestLibrary(){val missing=permissions().filterNot{granted(it)};if(missing.isEmpty()){refreshLibrary();return};AlertDialog.Builder(this).setTitle("Import mobile media").setMessage("Allow access to videos and audio to list and play files on your device. Files stay on your phone. You can also choose individual files without granting library access.").setPositiveButton("Continue"){_,_->permissionRequest.launch(missing.toTypedArray())}.setNegativeButton("Not now"){_,_->refreshLibrary()}.show()}
 private fun showLibrary(audio:Boolean){entries=emptyList();list.adapter=null;search.setText("");if(full)cinema();player.pause();save();audioTab=audio;dashboard.visibility=View.GONE;view.visibility=View.GONE;library.visibility=View.VISIBLE;mediaTitle.text=if(audio)"AUDIO LIBRARY" else "VIDEO LIBRARY";refreshLibrary()}
 private fun refreshLibrary(){if(!::library.isInitialized)return;val generation=++libraryGeneration;val audio=audioTab;val allowed=if(Build.VERSION.SDK_INT>=33) granted(if(audio)"android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_MEDIA_VIDEO") || (!audio && Build.VERSION.SDK_INT>=34 && granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")) else granted("android.permission.READ_EXTERNAL_STORAGE");if(!allowed){libraryStatus.text="Media access required • Tap Import";entries=emptyList();list.adapter=null;return};libraryStatus.text="Scanning device media…";executor.execute{val rows=mutableListOf<Entry>();val base=if(audio)android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI;val cols=arrayOf("_id","_display_name","duration","_size");val result=runCatching{contentResolver.query(base,cols,null,null,"date_added DESC")?.use{c->while(c.moveToNext()){rows.add(Entry(ContentUris.withAppendedId(base,c.getLong(0)),c.getString(1)?:"Media",c.getLong(2),c.getLong(3)))}}};runOnUiThread{if(isDestroyed||generation!=libraryGeneration)return@runOnUiThread;libraryStatus.text=if(result.isFailure)"Unable to scan media" else "${rows.size} "+if(audio)"audio files" else "videos";entries=rows;renderEntries()}}}
 private fun settingsMenu(){val names=arrayOf("Playback speed","Audio tracks","Subtitles","Video quality","External subtitle","Audio studio","Fit / zoom","Cinema fullscreen","Picture-in-picture","Sleep timer","Themes","Playback information","Recent media","Choose file","Media permissions","Android app settings");AlertDialog.Builder(this).setTitle("Player settings").setItems(names){_,i->when(i){0->speed();1->tracks(C.TRACK_TYPE_AUDIO);2->tracks(C.TRACK_TYPE_TEXT);3->tracks(C.TRACK_TYPE_VIDEO);4->subPicker.launch(arrayOf("*/*"));5->effects();6->view.resizeMode=if(view.resizeMode==AspectRatioFrameLayout.RESIZE_MODE_FIT)AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT;7->if(current!=null){dashboard.visibility=View.GONE;library.visibility=View.GONE;view.visibility=View.VISIBLE;cinema()};8->if(current!=null&&Build.VERSION.SDK_INT>=26&&packageManager.hasSystemFeature("android.software.picture_in_picture")){dashboard.visibility=View.GONE;library.visibility=View.GONE;view.visibility=View.VISIBLE;enterPictureInPictureMode(PictureInPictureParams.Builder().build())};9->sleep();10->theme();11->AlertDialog.Builder(this).setTitle("Playback information").setMessage(if(current==null)"No media playing" else stats.text).setPositiveButton("Close",null).show();12->history();13->picker.launch(arrayOf("video/*","audio/*"));14->requestLibrary();15->startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+packageName)))}}.show()}

 private var accent=Color.rgb(255,53,72)
 private lateinit var heading:TextView
 private lateinit var mediaTitle:TextView
 private val chips=mutableListOf<TextView>()
 private fun surface(color:Int,radius:Int=18)=android.graphics.drawable.GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
 private fun label(value:String,size:Float,color:Int=Color.WHITE)=TextView(this).apply{text=value;textSize=size;setTextColor(color);setPadding(dp(12),dp(8),dp(12),dp(8))}
 private fun theme(){val colors=IntArray(30){i->Color.HSVToColor(floatArrayOf(i*12f,.72f,1f))};AlertDialog.Builder(this).setTitle("Cinema themes").setItems(Array(30){"Theme "+(it+1)}){_,i->accent=colors[i];prefs.edit().putInt("accent",accent).apply();applyTheme()}.show()}
 private fun applyTheme(){heading.setTextColor(accent);chips.forEach{it.setTextColor(accent)}}
 private fun history(){val entries=prefs.getString("history","[]")?.let{runCatching{org.json.JSONArray(it)}.getOrNull()}?:org.json.JSONArray();val urls=(0 until entries.length()).map{entries.getString(it)};if(urls.isEmpty()){Toast.makeText(this,"No recent videos",Toast.LENGTH_SHORT).show();return};AlertDialog.Builder(this).setTitle("Continue watching").setItems(urls.map{Uri.parse(it).lastPathSegment?.takeLast(65)?:"Video"}.toTypedArray()){_,i->open(Uri.parse(urls[i]))}.show()}
 private fun remember(uri:Uri){val old=runCatching{org.json.JSONArray(prefs.getString("history","[]"))}.getOrDefault(org.json.JSONArray());val next=org.json.JSONArray().put(uri.toString());for(i in 0 until old.length()){if(next.length()>=30)break;if(old.optString(i)!=uri.toString())next.put(old.optString(i))};prefs.edit().putString("history",next.toString()).apply()}
 private fun audioOnly(){val b=player.trackSelectionParameters.buildUpon();val disabled=player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO);player.trackSelectionParameters=b.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,!disabled).build();Toast.makeText(this,if(disabled)"Video enabled" else "Audio only",Toast.LENGTH_SHORT).show()}
 private fun effects(){val options=arrayOf("Equalizer","Bass boost","Audio only","Volume");AlertDialog.Builder(this).setTitle("Audio studio").setItems(options){_,i->when(i){0->equalizer();1->bass();2->audioOnly();3->volume()}}.show()}
 private var bassEffect:android.media.audiofx.BassBoost?=null
 private fun bass(){try{if(bassEffect==null)bassEffect=android.media.audiofx.BassBoost(0,player.audioSessionId);val effect=bassEffect!!;if(!effect.strengthSupported){Toast.makeText(this,"Bass strength unavailable",Toast.LENGTH_SHORT).show();return};effect.enabled=true;val bar=SeekBar(this).apply{max=1000;progress=effect.roundedStrength.toInt();setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean){if(user)runCatching{effect.setStrength(p.toShort())}};override fun onStartTrackingTouch(s:SeekBar){};override fun onStopTrackingTouch(s:SeekBar){}})};AlertDialog.Builder(this).setTitle("Bass boost").setView(bar).setPositiveButton("Done",null).setNeutralButton("Off"){_,_->effect.enabled=false}.show()}catch(e:Exception){Toast.makeText(this,"Bass boost unavailable",Toast.LENGTH_SHORT).show()}}
 private fun volume(){val bar=SeekBar(this).apply{max=100;progress=(player.volume*100).toInt();setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean){if(user)player.volume=p/100f};override fun onStartTrackingTouch(s:SeekBar){};override fun onStopTrackingTouch(s:SeekBar){}})};AlertDialog.Builder(this).setTitle("Playback volume").setView(bar).setPositiveButton("Done",null).show()}

 private val prefs by lazy { getSharedPreferences("playback", MODE_PRIVATE) }
 private val picker=registerForActivityResult(ActivityResultContracts.OpenDocument()){ uri -> uri?.let { runCatching { contentResolver.takePersistableUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION) }; open(it) } }
 private val subPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){ uri -> uri?.let { subtitle=it; current?.let { source -> val pos=player.currentPosition; load(source,pos) } } }
 private val tick=object:Runnable { override fun run(){ if(!::player.isInitialized)return; val v=player.videoFormat; val a=player.audioFormat; stats.text=""+PlaybackMath.time(player.currentPosition)+" / "+PlaybackMath.time(player.duration)+"  •  "+PlaybackMath.percent(player.currentPosition,player.duration)+"%\nBuffer "+player.bufferedPercentage+"%  •  "+(v?.let { "${it.width} × ${it.height} / ${it.frameRate} fps" } ?: "Audio / loading")+"\nAudio: "+(a?.let { "${it.channelCount} ch • ${it.sampleRate} Hz • ${it.sampleMimeType}" } ?: "—")+"\nEstimated bandwidth: "+(bandwidth/1000)+" kbps"; handler.postDelayed(this,500) } }
 override fun onCreate(state:Bundle?){ super.onCreate(state)
  player=ExoPlayer.Builder(this).build()
  player.addAnalyticsListener(object: androidx.media3.exoplayer.analytics.AnalyticsListener { override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs:Int,totalBytesLoaded:Long,bitrateEstimate:Long){bandwidth=bitrateEstimate} })
  player.setAudioAttributes(AudioAttributes.DEFAULT,true)
  player.setHandleAudioBecomingNoisy(true)
  player.addListener(object:Player.Listener { override fun onPlayerError(error:PlaybackException){ if(!isFinishing)AlertDialog.Builder(this@MainActivity).setTitle("Playback unavailable").setMessage(error.errorCodeName).setPositiveButton("Retry"){_,_->player.prepare();player.play()}.setNegativeButton("Close",null).show() } })
  root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(16,19,27)) }
  accent=prefs.getInt("accent",accent)
  val header=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(6),dp(8),dp(6))}
  heading=label("MRAPRGUILD  /  CINEMA",22f,accent).apply{typeface=android.graphics.Typeface.DEFAULT_BOLD}
  header.addView(heading)
  mediaTitle=label("YOUR PERSONAL CINEMA  •  VIDEO PRO",12f,Color.LTGRAY)
  header.addView(mediaTitle)
  root.addView(header)
  view=PlayerView(this).apply { player=this@MainActivity.player; controllerShowTimeoutMs=5000; setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS) }
  root.addView(view,LinearLayout.LayoutParams(-1,0,1f))
  library=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(8),dp(8),dp(8))}
  libraryStatus=label("Device media",15f,Color.LTGRAY);library.addView(libraryStatus)
  val actions=LinearLayout(this)
  fun chip(name:String,action:()->Unit):TextView=label(name,13f,accent).apply{gravity=Gravity.CENTER;minHeight=dp(48);background=surface(Color.rgb(31,36,48));isClickable=true;isFocusable=true;setOnClickListener{action()};chips.add(this)}
  fun addChip(row:LinearLayout,name:String,action:()->Unit){row.addView(chip(name,action),LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(3),dp(3),dp(3),dp(3))})}
  addChip(actions,"Import"){requestLibrary()};addChip(actions,"Refresh"){refreshLibrary()};addChip(actions,"Browse"){picker.launch(arrayOf("video/*","audio/*"))};library.addView(actions)
  search=EditText(this).apply{hint="Search media";setSingleLine(true);setTextColor(Color.WHITE);setHintTextColor(Color.LTGRAY);addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){if(::list.isInitialized)renderEntries()};override fun afterTextChanged(s:android.text.Editable?){}})};library.addView(search)
  list=ListView(this);library.addView(list,LinearLayout.LayoutParams(-1,0,1f));root.addView(library,LinearLayout.LayoutParams(-1,0,1f))
  dashboard=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(12),dp(12),dp(12))}
  val homeScroll=ScrollView(this);val homeContent=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};homeScroll.addView(homeContent);dashboard.addView(homeScroll,LinearLayout.LayoutParams(-1,0,1f))
  val hero=label("CINEMA EDITION\nYour media. Your cinema.",26f).apply{setPadding(dp(20),dp(24),dp(20),dp(24));background=android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(160,20,45),Color.rgb(23,25,37))).apply{cornerRadius=dp(22).toFloat()}}
  homeContent.addView(hero)
  fun tiles(vararg items:Pair<String,()->Unit>){val row=LinearLayout(this);items.forEach{(name,action)->val tile=chip(name,action).apply{textSize=18f;minHeight=dp(100)};row.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(4),dp(8),dp(4),dp(4))})};homeContent.addView(row)}
  tiles("▶  Videos" to {favoritesOnly=false;showLibrary(false)},"♫  Audio" to {favoritesOnly=false;showLibrary(true)})
  tiles("◎  Online" to {urlDialog()},"♥  Favorites" to {AlertDialog.Builder(this).setTitle("Favorites").setItems(arrayOf("Videos","Audio")){_,i->favoritesOnly=true;showLibrary(i==1)}.show()})
  homeContent.addView(label("CONTINUE WATCHING",14f,Color.LTGRAY))
  tiles("Recent media" to {history()},"Resume last" to {prefs.getString("last",null)?.let{open(Uri.parse(it))}})
  homeContent.addView(label("DEVICE LIBRARY",14f,Color.LTGRAY))
  tiles("Import media" to {requestLibrary()},"Browse files" to {picker.launch(arrayOf("video/*","audio/*"))})
  root.addView(dashboard,LinearLayout.LayoutParams(-1,0,1f))
  panel=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(dp(4),dp(4),dp(4),dp(4))}
  stats=label("",13f)
  addChip(panel,"Home"){home()};addChip(panel,"Videos"){favoritesOnly=false;showLibrary(false)};addChip(panel,"Audio"){favoritesOnly=false;showLibrary(true)};addChip(panel,"Online"){urlDialog()};addChip(panel,"Settings"){settingsMenu()}
  root.addView(panel);setContentView(root);view.visibility=View.GONE;library.visibility=View.GONE
  onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){if(full)cinema() else if(dashboard.visibility!=View.VISIBLE)home() else {isEnabled=false;onBackPressedDispatcher.onBackPressed()}}})
  refreshLibrary()
  if(!prefs.getBoolean("permissionExplained",false)){prefs.edit().putBoolean("permissionExplained",true).apply();requestLibrary()}
  intent.data?.let {open(it)}; handler.post(tick)
 }
 private fun displayName(uri:Uri):String=if(uri.scheme=="content") runCatching{contentResolver.query(uri,arrayOf("_display_name"),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}}.getOrNull()?:uri.lastPathSegment.orEmpty() else uri.lastPathSegment.orEmpty()
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun urlDialog(){ val input=EditText(this).apply { hint="https://… or rtsp://…"; inputType=17 }; AlertDialog.Builder(this).setTitle("Online stream").setView(input).setPositiveButton("Play"){_,_-> val uri=Uri.parse(input.text.toString().trim()); if(uri.scheme in listOf("https","rtsp") && !uri.host.isNullOrBlank()) open(uri) else Toast.makeText(this,"Use HTTPS or RTSP",Toast.LENGTH_SHORT).show() }.setNegativeButton("Cancel",null).show() }
 private fun save(){ current?.let {prefs.edit().putString("last",it.toString()).putLong("pos:"+it.toString(),player.currentPosition).apply()} }
 private fun open(uri:Uri){if(full)cinema();save();bandwidth=0; subtitle=null; current=uri; dashboard.visibility=View.GONE; library.visibility=View.GONE; view.visibility=View.VISIBLE; player.trackSelectionParameters=player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,false).build(); remember(uri); mediaTitle.text=displayName(uri).takeLast(70).ifBlank{"Online video"}; load(uri,prefs.getLong("pos:"+uri.toString(),0))}
 private fun load(uri:Uri,pos:Long){ val b=MediaItem.Builder().setUri(uri); subtitle?.let { val type=when(displayName(it).substringAfterLast('.').lowercase()){ "vtt"->MimeTypes.TEXT_VTT; "ass","ssa"->MimeTypes.TEXT_SSA; else->MimeTypes.APPLICATION_SUBRIP }; b.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(it).setMimeType(type).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build())) }; player.setMediaItem(b.build(),pos.coerceAtLeast(0)); player.prepare(); player.play() }
 private fun speed(){ val values=floatArrayOf(.25f,.5f,.75f,1f,1.25f,1.5f,2f,3f,4f); AlertDialog.Builder(this).setTitle("Playback speed").setItems(values.map{"${it}x"}.toTypedArray()){_,i->player.setPlaybackSpeed(values[i])}.show() }
 private fun tracks(type:Int){ val options=mutableListOf<Pair<String,TrackSelectionOverride?>>("Auto" to null); player.currentTracks.groups.filter{it.type==type}.forEach{g-> for(i in 0 until g.length){ if(g.isTrackSupported(i)){val f=g.getTrackFormat(i); options.add((f.label?:f.language?:if(type==C.TRACK_TYPE_VIDEO) "${f.height}p" else "Track ${i+1}") to TrackSelectionOverride(g.mediaTrackGroup,i)) } } }; if(type==C.TRACK_TYPE_TEXT)options.add("Off" to null); AlertDialog.Builder(this).setTitle("Select track").setItems(options.map{it.first}.toTypedArray()){_,i-> val b=player.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,options[i].first=="Off"); options[i].second?.let{b.addOverride(it)}; player.trackSelectionParameters=b.build() }.show() }
 private fun equalizer(){ try { if(eq==null)eq=Equalizer(0,player.audioSessionId); val e=eq!!; e.enabled=true; val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}; val range=e.bandLevelRange; for(i in 0 until e.numberOfBands.toInt()){val band=i.toShort(); layout.addView(TextView(this).apply{text="${e.getCenterFreq(band)/1000} Hz"}); layout.addView(SeekBar(this).apply{max=range[1]-range[0];progress=e.getBandLevel(band)-range[0];setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean){if(user)runCatching{e.setBandLevel(band,(p+range[0]).toShort())}};override fun onStartTrackingTouch(s:SeekBar){};override fun onStopTrackingTouch(s:SeekBar){}})})}; val sc=ScrollView(this);sc.addView(layout); AlertDialog.Builder(this).setTitle("Device equalizer").setView(sc).setPositiveButton("Done",null).setNeutralButton("Disable"){_,_->e.enabled=false}.show() }catch(e:Exception){Toast.makeText(this,"Equalizer unavailable",Toast.LENGTH_SHORT).show()} }
 private fun cinema(){full=!full; panel.visibility=if(full)View.GONE else View.VISIBLE; root.getChildAt(0).visibility=if(full)View.GONE else View.VISIBLE; window.decorView.systemUiVisibility=if(full)5894 else 0; requestedOrientation=if(full)ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; if(full) view.setOnLongClickListener{cinema();true} else view.setOnLongClickListener(null) }
 private val stopPlayback=Runnable{player.pause()}
 private fun sleep(){val mins=intArrayOf(0,15,30,60,90);AlertDialog.Builder(this).setTitle("Sleep timer").setItems(mins.map{if(it==0)"Off" else "$it minutes"}.toTypedArray()){_,i->handler.removeCallbacks(stopPlayback);if(mins[i]>0)handler.postDelayed(stopPlayback,mins[i]*60000L)}.show()}
 override fun onPictureInPictureModeChanged(inPip:Boolean,newConfig:android.content.res.Configuration){super.onPictureInPictureModeChanged(inPip,newConfig);panel.visibility=if(inPip||full)View.GONE else View.VISIBLE;root.getChildAt(0).visibility=panel.visibility;view.useController=!inPip}
 override fun onResume(){super.onResume();if(::library.isInitialized&&library.visibility==View.VISIBLE)refreshLibrary()}
 override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);intent.data?.let{open(it)}}
 override fun onStop(){super.onStop();save();if(Build.VERSION.SDK_INT<24||!isInPictureInPictureMode)player.pause()}
 override fun onDestroy(){handler.removeCallbacksAndMessages(null);executor.shutdownNow();save();eq?.release();bassEffect?.release();view.player=null;player.release();super.onDestroy()}
}