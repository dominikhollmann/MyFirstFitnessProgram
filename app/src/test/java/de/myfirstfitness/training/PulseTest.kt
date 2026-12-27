package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PulseTest {
    private fun sample(time:Long,bpm:Int=145)=Pulse("run",100000+time,time,0,bpm,100,130)

    @Test fun bluetoothFormatsAndContact() {
        assertEquals(49,parsePulse(byteArrayOf(6,49)))
        assertEquals(165,parsePulse(byteArrayOf(0,165.toByte())))
        assertEquals(257,parsePulse(byteArrayOf(1,1,1)))
        assertEquals(80,parsePulse(byteArrayOf(0x16,80,5,0)))
        for(data in listOf(byteArrayOf(),byteArrayOf(1,70),byteArrayOf(4,70),
            byteArrayOf(0,0),byteArrayOf(1,0,2))) assertNull(parsePulse(data))
    }

    @Test fun delayedAndRateLimited() {
        val guard=PulseGuard(5)
        for(i in 0L..65L) {
            val result=guard.accept(sample(i*1000))
            if(i==5L || i==65L) assertEquals("Puls über dem Zielbereich",result)
            else assertNull(result)
        }
        assertEquals("Wieder im Zielbereich",guard.accept(sample(66000,130)))
        for(i in 67L..71L) assertNull(guard.accept(sample(i*1000,90)))
        assertEquals("Puls unter dem Zielbereich",guard.accept(sample(72000,90)))
    }

    @Test fun noWarningAfterGapPauseStepChangeOrWhenDisabled() {
        val guard=PulseGuard(5)
        guard.accept(sample(0))
        assertNull(guard.accept(sample(5000)))
        assertNull(guard.accept(sample(8000)))
        assertNull(guard.accept(sample(10000).copy(step=1)))
        guard.reset()
        assertNull(guard.accept(sample(12000).copy(step=1)))
        val disabled=PulseGuard(0)
        for(i in 0L..10L) {
            assertNull(disabled.accept(sample(i*1000)))
            assertNull(guard.accept(sample(i*1000).copy(low=0,high=0)))
        }
    }

    @Test fun coverageAndTargetBoundaries() {
        assertNull(pulseSummary(emptyList(),500))
        val values=listOf(sample(0,90),sample(1000,100),sample(2000,130),sample(3000,140),sample(18000,140))
        val s=pulseSummary(values,19000)!!
        assertEquals(120,s.getInt("avgBpm"))
        assertEquals(140,s.getInt("maxBpm"))
        assertEquals(6,s.getInt("measuredSeconds"))
        assertEquals(1,s.getInt("belowSeconds"))
        assertEquals(2,s.getInt("inTargetSeconds"))
        assertEquals(3,s.getInt("aboveSeconds"))
        assertFalse(pulseSummary(listOf(sample(0).copy(low=0,high=0)),1000)!!.has("inTargetSeconds"))
    }

    @Test fun driveOnlyReceivesSummary() {
        val day=LocalDate.of(2028,2,29)
        val log=newLog(JSONObject().put("sport","Laufen"),day)
            .put("heartRate",pulseSummary(listOf(sample(0)),1000)!!.put("raw","secret"))
        val context=mapOf("log:x" to log).trainingContext(day)
        assertEquals(145,context.items("activities").single().getJSONObject("heartRate").getInt("avgBpm"))
        assertFalse(context.toString().contains("secret"))
    }
}
