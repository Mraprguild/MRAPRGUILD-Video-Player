package online.mraprguild.videoplayer
import org.junit.Test
import org.junit.Assert.assertEquals
class PlaybackMathTest {
 @Test fun time(){ assertEquals("01:01:01",PlaybackMath.time(3661000)); assertEquals("00:00:00",PlaybackMath.time(-1)) }
 @Test fun progress(){ assertEquals(50,PlaybackMath.percent(500,1000)); assertEquals(0,PlaybackMath.percent(5,0)); assertEquals(100,PlaybackMath.percent(2000,1000)) }
}