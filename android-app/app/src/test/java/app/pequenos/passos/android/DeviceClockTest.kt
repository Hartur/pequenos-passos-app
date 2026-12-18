package app.pequenos.passos.android

import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** O fuso do relógio do aparelho acompanha mudanças feitas depois de criado (viagem, `TIMEZONE_CHANGED`). */
class DeviceClockTest {
    private val original = TimeZone.getDefault()

    @After fun restore() = TimeZone.setDefault(original)

    @Test fun followsTheDefaultTimeZoneWhenItChanges() {
        val clock = DeviceClock
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"))
        assertEquals(ZoneId.of("America/Sao_Paulo"), clock.zone)
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertEquals(ZoneId.of("Asia/Tokyo"), clock.zone)
    }
}
