package app.pequenos.passos.android

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * Relógio do aparelho que lê o fuso atual a cada uso. `Clock.systemDefaultZone()` fixa o fuso no momento em
 * que é criado; como repositórios e o agendador vivem o processo inteiro, uma mudança de fuso (viagem,
 * `TIMEZONE_CHANGED`) continuaria usando o fuso antigo para datas de registro e próximos lembretes.
 */
object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
}
