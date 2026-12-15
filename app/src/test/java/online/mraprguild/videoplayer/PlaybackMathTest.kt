package online.mraprguild.videoplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMathTest {
    @Test fun time() {
        assertEquals("01:01:01", PlaybackMath.time(3661000))
        assertEquals("00:00:00", PlaybackMath.time(-1))
    }

    @Test fun progress() {
        assertEquals(50, PlaybackMath.percent(500, 1000))
        assertEquals(0, PlaybackMath.percent(5, 0))
        assertEquals(100, PlaybackMath.percent(2000, 1000))
    }

    @Test fun qualityUsesTheLongSide() {
        assertEquals("4K", PlaybackMath.quality(3840, 2160))
        assertEquals("4K", PlaybackMath.quality(2160, 3840))
        assertEquals("FHD", PlaybackMath.quality(1920, 1080))
        assertEquals("HD", PlaybackMath.quality(1280, 720))
        assertNull(PlaybackMath.quality(640, 360))
        assertNull(PlaybackMath.quality(0, 0))
    }

    @Test fun categoryHeuristics() {
        assertEquals(Category.SERIES, PlaybackMath.category("Show.S01E04.mkv", 2_700_000))
        assertEquals(Category.SERIES, PlaybackMath.category("Show 2x05.mp4", 2_700_000))
        assertEquals(Category.CLIPS, PlaybackMath.category("holiday.mp4", 90_000))
        assertEquals(Category.MOVIES, PlaybackMath.category("Interstellar (2014).mkv", 10_140_000))
        assertEquals(Category.MOVIES, PlaybackMath.category("unknown-duration.mkv", 0))
    }

    @Test fun sizeText() {
        assertEquals("4.8 GB", PlaybackMath.size(5_153_960_755))
        assertEquals("700 MB", PlaybackMath.size(734_003_200))
    }

    @Test fun audioLabels() {
        assertEquals("5.1", PlaybackMath.channels(6))
        assertEquals("Stereo", PlaybackMath.channels(2))
        assertEquals("—", PlaybackMath.channels(0))
        assertEquals("Dolby Digital+", PlaybackMath.audioCodec("audio/eac3"))
        assertEquals("Dolby Atmos (E-AC-3 JOC)", PlaybackMath.audioCodec("audio/eac3-joc"))
        assertEquals("AAC", PlaybackMath.audioCodec("audio/mp4a-latm"))
        assertEquals("—", PlaybackMath.audioCodec(null))
        assertEquals("XYZ", PlaybackMath.audioCodec("audio/xyz"))
    }

    @Test fun bandwidthAndFrequency() {
        assertEquals("24.8 Mbps", PlaybackMath.bandwidth(24_800_000))
        assertEquals("—", PlaybackMath.bandwidth(0))
        assertEquals("60", PlaybackMath.frequency(60))
        assertEquals("4K", PlaybackMath.frequency(4000))
        assertEquals("3.6K", PlaybackMath.frequency(3600))
    }

    @Test fun presetCurvesStayInRangeAndFlatIsZero() {
        for (preset in listOf("Flat", "Music", "Cinema", "Bass", "Vocal")) {
            for (i in 0..9) {
                val v = PlaybackMath.presetCurve(preset, i / 9.0)
                assertTrue("$preset at $i = $v", v in -1.0..1.0)
            }
        }
        assertEquals(0.0, PlaybackMath.presetCurve("Flat", 0.3), 0.0)
        assertTrue(PlaybackMath.presetCurve("Bass", 0.0) > PlaybackMath.presetCurve("Bass", 1.0))
    }
}
