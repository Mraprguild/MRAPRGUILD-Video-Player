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
 private val prefs by lazy { getSharedPreferences("playback", MODE_PRIVATE) }
 private val picker=registerForActivityResult(ActivityResultContracts.OpenDocument()){ uri -> uri?.let { runCatching { contentResolver.takePersistableUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION) }; open(it) } }
 private val subPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){ uri -> uri?.let { subtitle=it; current?.let { source -> val pos=player.currentPosition; load(source,pos) } } }
 private val tick=object:Runnable { override fun run(){ if(!::player.isInitialized)return; val v=player.videoFormat; val a=player.audioFormat; stats.text=""+PlaybackMath.time(player.currentPosition)+" / "+PlaybackMath.time(player.duration)+"  •  "+PlaybackMath.percent(player.currentPosition,player.duration)+"%\nBuffer "+player.bufferedPercentage+"%  •  "+(v?.let { "${it.width} × ${it.height} / ${it.frameRate} fps" } ?: "Audio / loading")+"\nAudio: "+(a?.let { "${it.channelCount} ch • ${it.sampleRate} Hz • ${it.sampleMimeType}" } ?: "—")+"\nEstimated bandwidth: "+(bandwidth/1000)+" kbps"; handler.postDelayed(this,500) } }
 override fun onCreate(state:Bundle?){ super.onCreate(state)
  player=ExoPlayer.Builder(this).build()
  player.addAnalyticsListener(object: androidx.media3.exoplayer.analytics.AnalyticsListener { override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs:Int,totalBytesLoaded:Long,bitrateEstimate:Long){bandwidth=bitrateEstimate} })
  player.setAudioAttributes(AudioAttributes.DEFAULT,true)
  player.setHandleAudioBecomingNoisy(true)
  player.addListener(object:Player.Listener { override fun onPlayerError(error:PlaybackException){ Toast.makeText(this@MainActivity,error.errorCodeName,Toast.LENGTH_LONG).show() } })
  root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(16,19,27)) }
  val title=TextView(this).apply { text="MRAPRGUILD  /  VIDEO PRO"; textSize=20f; setTextColor(Color.rgb(255,65,80)); setPadding(20,16,20,16) }
  root.addView(title)
  view=PlayerView(this).apply { player=this@MainActivity.player; controllerShowTimeoutMs=5000; setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS) }
  root.addView(view,LinearLayout.LayoutParams(-1,0,1f))
  panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
  val scroll=ScrollView(this); val controls=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }; scroll.addView(controls)
  stats=TextView(this).apply { setTextColor(Color.WHITE); setPadding(16,12,16,12) }; panel.addView(stats)
  fun row(vararg items:Pair<String,()->Unit>){ val r=LinearLayout(this); items.forEach { (label,action)-> r.addView(Button(this).apply { text=label; setOnClickListener { action() } },LinearLayout.LayoutParams(0,-2,1f)) }; controls.addView(r) }
  row("Local" to {picker.launch(arrayOf("video/*","audio/*"))},"Online URL" to {urlDialog()},"Resume" to {prefs.getString("last",null)?.let {open(Uri.parse(it))}})
  row("−10s" to {player.seekTo((player.currentPosition-10000).coerceAtLeast(0))},"+10s" to {player.seekTo(player.currentPosition+10000)},"Speed" to {speed()})
  row("Audio" to {tracks(C.TRACK_TYPE_AUDIO)},"Subtitles" to {tracks(C.TRACK_TYPE_TEXT)},"Quality" to {tracks(C.TRACK_TYPE_VIDEO)})
  row("Add subtitle" to {subPicker.launch(arrayOf("*/*"))},"Equalizer" to {equalizer()},"Fit / zoom" to {view.resizeMode=if(view.resizeMode==AspectRatioFrameLayout.RESIZE_MODE_FIT) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT})
  row("Cinema" to {cinema()},"PiP" to {if(Build.VERSION.SDK_INT>=26 && packageManager.hasSystemFeature("android.software.picture_in_picture")) enterPictureInPictureMode(PictureInPictureParams.Builder().build())},"Sleep" to {sleep()})
  panel.addView(scroll,LinearLayout.LayoutParams(-1,dp(200))); root.addView(panel); setContentView(root)
  intent.data?.let {open(it)}; handler.post(tick)
 }
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun urlDialog(){ val input=EditText(this).apply { hint="https://… or rtsp://…"; inputType=17 }; AlertDialog.Builder(this).setTitle("Online stream").setView(input).setPositiveButton("Play"){_,_-> val uri=Uri.parse(input.text.toString().trim()); if(uri.scheme in listOf("https","rtsp") && !uri.host.isNullOrBlank()) open(uri) else Toast.makeText(this,"Use HTTPS or RTSP",Toast.LENGTH_SHORT).show() }.setNegativeButton("Cancel",null).show() }
 private fun save(){ current?.let {prefs.edit().putString("last",it.toString()).putLong("pos:"+it.toString(),player.currentPosition).apply()} }
 private fun open(uri:Uri){save(); subtitle=null; current=uri; load(uri,prefs.getLong("pos:"+uri.toString(),0))}
 private fun load(uri:Uri,pos:Long){ val b=MediaItem.Builder().setUri(uri); subtitle?.let { val type=when(it.toString().substringAfterLast('.').lowercase()){ "vtt"->MimeTypes.TEXT_VTT; "ass","ssa"->MimeTypes.TEXT_SSA; else->MimeTypes.APPLICATION_SUBRIP }; b.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(it).setMimeType(type).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build())) }; player.setMediaItem(b.build()); player.prepare(); player.seekTo(pos); player.play() }
 private fun speed(){ val values=floatArrayOf(.25f,.5f,.75f,1f,1.25f,1.5f,2f,3f,4f); AlertDialog.Builder(this).setTitle("Playback speed").setItems(values.map{"${it}x"}.toTypedArray()){_,i->player.setPlaybackSpeed(values[i])}.show() }
 private fun tracks(type:Int){ val options=mutableListOf<Pair<String,TrackSelectionOverride?>>("Auto" to null); player.currentTracks.groups.filter{it.type==type}.forEach{g-> for(i in 0 until g.length){ if(g.isTrackSupported(i)){val f=g.getTrackFormat(i); options.add((f.label?:f.language?:if(type==C.TRACK_TYPE_VIDEO) "${f.height}p" else "Track ${i+1}") to TrackSelectionOverride(g.mediaTrackGroup,i)) } } }; if(type==C.TRACK_TYPE_TEXT)options.add("Off" to null); AlertDialog.Builder(this).setTitle("Select track").setItems(options.map{it.first}.toTypedArray()){_,i-> val b=player.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,options[i].first=="Off"); options[i].second?.let{b.addOverride(it)}; player.trackSelectionParameters=b.build() }.show() }
 private fun equalizer(){ try { if(eq==null)eq=Equalizer(0,player.audioSessionId); val e=eq!!; e.enabled=true; val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}; val range=e.bandLevelRange; for(i in 0 until e.numberOfBands.toInt()){val band=i.toShort(); layout.addView(TextView(this).apply{text="${e.getCenterFreq(band)/1000} Hz"}); layout.addView(SeekBar(this).apply{max=range[1]-range[0];progress=e.getBandLevel(band)-range[0];setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean){if(user)runCatching{e.setBandLevel(band,(p+range[0]).toShort())}};override fun onStartTrackingTouch(s:SeekBar){};override fun onStopTrackingTouch(s:SeekBar){}})})}; val sc=ScrollView(this);sc.addView(layout); AlertDialog.Builder(this).setTitle("Device equalizer").setView(sc).setPositiveButton("Done",null).setNeutralButton("Disable"){_,_->e.enabled=false}.show() }catch(e:Exception){Toast.makeText(this,"Equalizer unavailable",Toast.LENGTH_SHORT).show()} }
 private fun cinema(){full=!full; panel.visibility=if(full)View.GONE else View.VISIBLE; root.getChildAt(0).visibility=if(full)View.GONE else View.VISIBLE; window.decorView.systemUiVisibility=if(full)5894 else 0; requestedOrientation=if(full)ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; if(full) view.setOnLongClickListener{cinema();true} else view.setOnLongClickListener(null) }
 private val stopPlayback=Runnable{player.pause()}
 private fun sleep(){val mins=intArrayOf(0,15,30,60,90);AlertDialog.Builder(this).setTitle("Sleep timer").setItems(mins.map{if(it==0)"Off" else "$it minutes"}.toTypedArray()){_,i->handler.removeCallbacks(stopPlayback);if(mins[i]>0)handler.postDelayed(stopPlayback,mins[i]*60000L)}.show()}
 override fun onPictureInPictureModeChanged(inPip:Boolean,newConfig:android.content.res.Configuration){super.onPictureInPictureModeChanged(inPip,newConfig);panel.visibility=if(inPip||full)View.GONE else View.VISIBLE;root.getChildAt(0).visibility=panel.visibility;view.useController=!inPip}
 override fun onStop(){super.onStop();save();if(Build.VERSION.SDK_INT<24||!isInPictureInPictureMode)player.pause()}
 override fun onDestroy(){handler.removeCallbacksAndMessages(null);save();eq?.release();view.player=null;player.release();super.onDestroy()}
}