package online.mraprguild.videoplayer
object PlaybackMath {
 fun time(ms: Long): String { val s = ms.coerceAtLeast(0)/1000; return "%02d:%02d:%02d".format(java.util.Locale.US,s/3600,s/60%60,s%60) }
 fun percent(position: Long, duration: Long): Int = if(duration<=0) 0 else (position.toDouble()/duration*100).coerceIn(0.0,100.0).toInt()
}